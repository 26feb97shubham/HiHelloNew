package com.app.hihlo.ui.HomeNew.utility

import com.app.hihlo.utils.UiScale
import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentResolver
import android.content.ContentUris
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.format.DateUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.core.view.isVisible
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentNewPostPickerBinding
import com.app.hihlo.imageVideoConverter.ImageVideoConverter1
import com.app.hihlo.preferences.UserPreference
import com.app.hihlo.ui.HomeNew.model.MediaModel
import com.app.hihlo.utils.RTVariable
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Instagram-style "New post" picker, full screen.
 *
 * Top: X, title, Next. Then a big preview of the picked photo/video, the
 * album dropdown ("Recents" -> Select album sheet with the phone's albums)
 * and a "Select" button for multi-select. The grid starts with a camera tile
 * and shows a date bubble while scrolling. At the bottom: POST / STORY / REEL.
 *
 * Tapping a tile only previews it; Next continues. Photos go to the photo
 * editor through [OnMultiMediaSelectedListener] (one or many), a video goes
 * through the video editor as before.
 */
class NewPostPickerBottomsheet : BottomSheetDialogFragment() {

    private var _binding: FragmentNewPostPickerBinding? = null
    private val binding get() = _binding!!

    private lateinit var recyclerView: RecyclerView
    private val mediaList = ArrayList<MediaModel>()
    private val PAGE_SIZE = 60
    private var currentPage = 0
    private var isLoadingMore = false
    private var hasMoreMedia = true

    private var listener: OnMediaSelectedListener? = null
    private var multiListener: OnMultiMediaSelectedListener? = null
    private var videoListener: OnVideoPickedListener? = null
    private var onDismissListener: (() -> Unit)? = null

    /** POST / STORY / REEL. Null hides the tabs (e.g. when adding photos). */
    var onTabSelected: ((String) -> Unit)? = null

    private var mediaAdapter: MediaAdapter? = null

    // Multi-select
    private val selectedUris = mutableListOf<Uri>()
    /** Picked videos (a post can mix photos and videos, like Instagram). */
    private val selectedVideoUris = mutableSetOf<Uri>()

    /** Max photos in one post (Instagram allows 10). Lowered when adding to a post. */
    var maxSelection = 10

    /**
     * Opened from the post editor's "+" to add more items: photos and videos
     * (Instagram mixes them in one post), and every pick goes to the
     * multi-media listener.
     */
    var addingToPost = false

    /**
     * Profile cover (Ajay, 2026-12-08): same picker as upload, but photos only and
     * one pick. The picked photo goes to the multi-media listener (one item).
     */
    var coverMode = false

    private var isMultiSelectMode = false

    /**
     * Which upload this picker is for: "post" (default), "status" (Story) or
     * "reel" (shown as "Video" in the app). Story and Video open the same
     * editor as before (ImageVideoConverter) and return through
     * [setOnEditedMediaListener].
     */
    var pickerMode = MODE_POST

    /** Story / Video: let the editor hand video rendering to BackgroundUploadManager (Home). */
    var backgroundConvert = false

    fun interface OnEditedMediaListener {
        fun onEditedMedia(uri: String, type: String, headline: String)
    }

    private var editedListener: OnEditedMediaListener? = null

    fun setOnEditedMediaListener(listener: OnEditedMediaListener) {
        editedListener = listener
    }

    private val isPostMode get() = pickerMode == MODE_POST
    private val videosOnly get() = pickerMode == MODE_REEL

    /** The camera tile is only in the Post picker. */
    private val cameraOffset get() = if (isPostMode && !addingToPost) 1 else 0

    /** The item shown in the big preview (what Next uses in single mode). */
    private var previewItem: MediaModel? = null

    // Album filter: type filter + optional album (MediaStore bucket).
    private enum class MediaTypeFilter { RECENTS, FAVORITES, PHOTOS, VIDEOS }

    private var currentFilter = MediaTypeFilter.RECENTS
    private var currentBucketId: String? = null

    private var pendingCameraUri: Uri? = null
    private val hideBubble = Runnable { _binding?.tvDateBubble?.isVisible = false }
    private val mainHandler = Handler(Looper.getMainLooper())

    // ---------------------------------------------------------
    // Callbacks
    // ---------------------------------------------------------

    /** Single media callback */
    fun interface OnMediaSelectedListener {
        fun onMediaSelected(uri: String, type: String, ratio: Int)
    }

    /** Photos callback (one or many) */
    fun interface OnMultiMediaSelectedListener {
        fun onMultiMediaSelected(uris: List<Uri>)
    }

    /** Video callback */
    fun interface OnVideoPickedListener {
        fun onVideoPicked(uri: Uri, headline: String)
    }

    fun setOnMediaSelectedListener(listener: OnMediaSelectedListener) {
        this.listener = listener
    }

    fun setOnMultiMediaSelectedListener(listener: OnMultiMediaSelectedListener) {
        this.multiListener = listener
    }

    fun setOnVideoPickedListener(listener: OnVideoPickedListener) {
        this.videoListener = listener
    }

    fun setOnDismissListener(listener: () -> Unit) {
        onDismissListener = listener
    }

    // ---------------------------------------------------------
    // Launchers
    // ---------------------------------------------------------

    private val converterLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult

            val returnedUri = result.data?.getStringExtra("uri") ?: ""
            val returnedType = result.data?.getStringExtra("type") ?: ""
            val headlineCaption = result.data?.getStringExtra("headline_caption") ?: ""
            val coverPath = result.data?.getStringExtra("cover_path") ?: ""
            val coverUri = result.data?.getStringExtra("cover_uri") ?: ""

            if (coverPath.isNotEmpty()) RTVariable.COVER_PHOTO_PATH = coverPath
            if (coverUri.isNotEmpty()) RTVariable.COVER_PHOTO_URI = coverUri

            if (returnedUri.isNotEmpty()) {
                val uri = returnedUri.toUri()
                // Existing Post video flow.
                videoListener?.onVideoPicked(uri, headlineCaption)
                // ImageVideoConverter can also return an image.
                if (returnedType == "image") {
                    listener?.onMediaSelected(returnedUri, returnedType, 1)
                }
                dismiss()
            }
        }

    // ----- Several videos: each one goes through the trimmer, in order ---------

    /** Picked videos as chosen, and the trimmed result of each one done so far. */
    private var trimSources: List<Uri> = emptyList()
    /** The whole selection in order (photos stay as they are, videos get swapped for their trim). */
    private var trimSelection: List<Uri> = emptyList()
    private val trimResults = mutableListOf<Uri>()

    private val multiTrimLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (_binding == null || trimSources.isEmpty()) return@registerForActivityResult
            val returned = result.data?.getStringExtra("uri").orEmpty()
            if (result.resultCode == Activity.RESULT_OK && returned.isNotEmpty()) {
                trimResults.add(com.app.hihlo.utils.PostTrimRegistry.record(result.data) ?: returned.toUri())
                if (trimResults.size < trimSources.size) {
                    launchTrimmer(trimResults.size)
                } else {
                    val trimmed = trimSources.zip(trimResults).toMap()
                    val done = trimSelection.map { trimmed[it] ?: it }
                    trimSources = emptyList()
                    trimSelection = emptyList()
                    trimResults.clear()
                    saveScrollPosition()
                    multiListener?.onMultiMediaSelected(done)
                    dismiss()
                }
            } else if (trimResults.isNotEmpty()) {
                // Back on video N: trim the previous one again (like going back a step).
                trimResults.removeAt(trimResults.lastIndex)
                launchTrimmer(trimResults.size)
            } else {
                // Back on the first video: stay in the picker with the selection kept.
                trimSources = emptyList()
            }
        }

    private fun startMultiTrim(selection: List<Uri>, videos: Set<Uri> = selectedVideoUris) {
        UserPreference.selectedMediaToUpload = "post"
        trimSelection = selection
        trimSources = selection.filter { it in videos }
        trimResults.clear()
        launchTrimmer(0)
    }

    private fun launchTrimmer(index: Int) {
        val uri = trimSources.getOrNull(index) ?: return
        val intent = android.content.Intent(requireContext(), ImageVideoConverter1::class.java).apply {
            putExtra("uri", uri.toString())
            putExtra("isVideo", true)
            putExtra(ImageVideoConverter1.EXTRA_TRIM_INDEX, index)
            putExtra(ImageVideoConverter1.EXTRA_TRIM_TOTAL, trimSources.size)
        }
        multiTrimLauncher.launch(intent)
    }

    /** Story / Video: result of the existing editor (ImageVideoConverter). */
    private val editorLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
            val data = result.data
            val returnedUri = data?.getStringExtra(com.app.hihlo.ui.profile.fragment.ProfileFragment.EXTRA_CROPPED_URI)
                ?: data?.getStringExtra("uri") ?: ""
            val returnedType = data?.getStringExtra("type") ?: ""
            val headline = data?.getStringExtra("headline_caption") ?: ""
            val coverPath = data?.getStringExtra("cover_path") ?: ""
            val coverUri = data?.getStringExtra("cover_uri") ?: ""
            if (coverPath.isNotEmpty()) RTVariable.COVER_PHOTO_PATH = coverPath
            if (coverUri.isNotEmpty()) RTVariable.COVER_PHOTO_URI = coverUri
            if (returnedUri.isNotEmpty()) {
                editedListener?.onEditedMedia(returnedUri, returnedType, headline)
            }
            dismissAllowingStateLoss()
        }

    private val takePictureLauncher =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
            val uri = pendingCameraUri
            pendingCameraUri = null
            if (!saved || uri == null || _binding == null) return@registerForActivityResult
            if (isMultiSelectMode) {
                if (selectedUris.size < maxSelection) selectedUris.add(uri)
                showPreview(MediaModel(uri, "", "image", 1, 0))
                mediaAdapter?.notifyDataSetChanged()
                updateSelectionUI()
            } else {
                // Like Instagram: a new photo goes straight to the editor.
                saveScrollPosition()
                multiListener?.onMultiMediaSelected(listOf(uri))
                dismiss()
            }
        }

    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) launchCamera()
            else Toast.makeText(requireContext(), "Camera permission is needed", Toast.LENGTH_SHORT).show()
        }

    // ---------------------------------------------------------
    // View
    // ---------------------------------------------------------

    override fun getTheme(): Int = R.style.FilePickerTheme

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentNewPostPickerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        recyclerView = binding.recyclerView
        recyclerView.layoutManager = GridLayoutManager(requireContext(), GRID_COLUMNS)
        recyclerView.itemAnimator = null

        binding.tvPickerTitle.text = when {
            coverMode -> "Cover photo"
            addingToPost -> "Add to post"
            // Picker title names what is being added (Ajay 2026-12-18).
            pickerMode == MODE_STATUS -> "Add a new story"
            pickerMode == MODE_REEL -> "Add a new clip"
            else -> "Add a new post"
        }
        // Story and Video pick one item, like before.
        binding.btnSelectMulti.isVisible = isPostMode && !coverMode
        if (coverMode) {
            currentFilter = MediaTypeFilter.PHOTOS
            binding.titleTextView.text = "Photos"
        }
        if (videosOnly) {
            currentFilter = MediaTypeFilter.VIDEOS
            binding.titleTextView.text = "Videos"
        }
        setupPreviewCarousel()
        binding.btnClose.setOnClickListener { dismiss() }
        binding.btnNext.setOnClickListener { onNextClicked() }
        binding.filterDropdownLayout.setOnClickListener { showAlbumSheet() }
        binding.btnSelectMulti.setOnClickListener {
            if (isMultiSelectMode) exitMultiSelectMode() else enterMultiSelectMode(previewItem)
        }
        setupTabs()
        setupFastScroller()

        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                val lm = recyclerView.layoutManager as? GridLayoutManager ?: return
                if (dy != 0) showDateBubble(lm.findFirstVisibleItemPosition())
                if (dy <= 0) return
                if (lm.findLastVisibleItemPosition() >= lm.itemCount - 12 && !isLoadingMore && hasMoreMedia) {
                    loadNextPage()
                }
            }

            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    mainHandler.removeCallbacks(hideBubble)
                    mainHandler.postDelayed(hideBubble, 900)
                }
            }
        })

        updateSelectionUI()
        checkPermission()
    }

    override fun onStart() {
        super.onStart()
        // Full screen, not draggable (the grid scrolls instead).
        dialog?.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val sheet = dialog?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
        sheet?.let {
            it.setBackgroundColor(Color.TRANSPARENT)
            it.layoutParams = it.layoutParams.apply { height = ViewGroup.LayoutParams.MATCH_PARENT }
            val behavior = BottomSheetBehavior.from(it)
            behavior.skipCollapsed = true
            behavior.isDraggable = false
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
        }
        dialog?.findViewById<View>(com.google.android.material.R.id.container)?.apply {
            setBackgroundColor(Color.TRANSPARENT)
            background = null
        }
        paintStatusBar()
    }

    /** Activity status bar colour before the picker painted it, put back on close. */
    private var activityStatusBarBefore: Int? = null

    /**
     * Status bar = the picker page colour, not black (Ajay 2026-12-18). Both the sheet's own
     * window and the activity under it are painted (the bar shows whichever draws it), white
     * icons. Every phone: only colours change, no size or inset.
     */
    private fun paintStatusBar() {
        val color = PAGE_COLOR
        dialog?.window?.let { w ->
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            @Suppress("DEPRECATION")
            w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
            @Suppress("DEPRECATION")
            w.statusBarColor = color
            androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).isAppearanceLightStatusBars = false
            // Our own strip too: Android 15+ ignores statusBarColor, so it stayed black on
            // Ajay's phone (2026-12-18). Grey from the very top, like the other upload pages.
            com.app.hihlo.utils.StatusBarPaint.apply(w, color)
        }
        activity?.window?.let { w ->
            @Suppress("DEPRECATION")
            if (activityStatusBarBefore == null) activityStatusBarBefore = w.statusBarColor
            @Suppress("DEPRECATION")
            w.statusBarColor = color
        }
    }


    // ---------------------------------------------------------
    // Tabs: POST / STORY / REEL
    // ---------------------------------------------------------

    private fun setupTabs() {
        val callback = onTabSelected
        binding.tabsBar.isVisible = callback != null && !addingToPost
        // Current one is the pink pill.
        binding.tabPost.isSelected = pickerMode == MODE_POST
        binding.tabStory.isSelected = pickerMode == MODE_STATUS
        binding.tabReel.isSelected = pickerMode == MODE_REEL
        fun go(mode: String) {
            if (mode == pickerMode) return
            dismiss()
            callback?.invoke(if (mode == MODE_STATUS) "story" else if (mode == MODE_REEL) "reel" else "post")
        }
        binding.tabPost.setOnClickListener { go(MODE_POST) }
        binding.tabStory.setOnClickListener { go(MODE_STATUS) }
        binding.tabReel.setOnClickListener { go(MODE_REEL) }
    }

    // ---------------------------------------------------------
    // Fast scroller (right edge, same as the Story / Video pickers)
    // ---------------------------------------------------------

    private var draggingFastScroller = false

    @SuppressLint("ClickableViewAccessibility")
    private fun setupFastScroller() {
        val handle = binding.ivFastScroller
        var grabOffset = 0f
        handle.setOnTouchListener { view, event ->
            val rv = binding.recyclerView
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    draggingFastScroller = true
                    grabOffset = view.y - event.rawY
                    // Give the grid the room while scrubbing.
                    binding.pickerAppBar.setExpanded(false, false)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val minY = rv.y
                    val maxY = rv.y + rv.height - view.height
                    if (maxY <= minY) return@setOnTouchListener true
                    val y = (event.rawY + grabOffset).coerceIn(minY, maxY)
                    view.y = y
                    val proportion = (y - minY) / (maxY - minY)
                    // Jump straight to the row (no scrolling through every row in between),
                    // so dragging to the bottom is instant even with thousands of photos.
                    val lm = rv.layoutManager as? GridLayoutManager
                    val count = rv.adapter?.itemCount ?: 0
                    if (lm != null && count > 0) {
                        val target = (proportion * (count - 1)).toInt().coerceIn(0, count - 1)
                        rv.stopScroll()
                        lm.scrollToPositionWithOffset(target - target % GRID_COLUMNS, 0)
                        showDateBubble(target)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    draggingFastScroller = false
                    mainHandler.removeCallbacks(hideBubble)
                    mainHandler.postDelayed(hideBubble, 900)
                    view.performClick()
                    true
                }
                else -> false
            }
        }
        binding.recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                updateFastScroller()
            }
        })
        binding.pickerAppBar.addOnOffsetChangedListener { _, _ -> updateFastScroller() }
    }

    /** Puts the handle at the grid's scroll position; hidden when the grid can't scroll. */
    private fun updateFastScroller() {
        val b = _binding ?: return
        if (draggingFastScroller) return
        val rv = b.recyclerView
        val handle = b.ivFastScroller
        val range = rv.computeVerticalScrollRange() - rv.computeVerticalScrollExtent()
        if (range <= 0 || rv.height <= handle.height) {
            handle.visibility = View.INVISIBLE
            return
        }
        handle.visibility = View.VISIBLE
        val proportion = rv.computeVerticalScrollOffset().toFloat() / range
        val minY = rv.y
        val maxY = rv.y + rv.height - handle.height
        handle.y = minY + (maxY - minY) * proportion.coerceIn(0f, 1f)
    }

    // ---------------------------------------------------------
    // Next
    // ---------------------------------------------------------

    private fun onNextClicked() {
        if (!isPostMode) {
            val item = previewItem ?: return
            val isVideo = item.mediaType == "video"
            UserPreference.selectedMediaToUpload = pickerMode
            saveScrollPosition()
            val intent = android.content.Intent(
                requireContext(), com.app.hihlo.imageVideoConverter.ImageVideoConverter::class.java
            ).apply {
                putExtra("uri", item.uri.toString())
                putExtra("isVideo", isVideo)
                putExtra(com.app.hihlo.imageVideoConverter.ImageVideoConverter.EXTRA_BACKGROUND_CONVERT, backgroundConvert)
            }
            editorLauncher.launch(intent)
            return
        }
        if (isMultiSelectMode && selectedUris.isNotEmpty()) {
            // Every picked video goes through the trimmer first, like a single video
            // (Ajay, 2026-12-07); photos skip it and keep their place in the post.
            if (selectedUris.any { it in selectedVideoUris }) {
                startMultiTrim(selectedUris.toList())
                return
            }
            saveScrollPosition()
            multiListener?.onMultiMediaSelected(selectedUris.toList())
            dismiss()
            return
        }
        val item = previewItem ?: return
        // One video: trimmer, then the same post editor as several items (strip with "+",
        // scissors Edit), like Instagram (Ajay, 2026-12-07).
        if (item.mediaType == "video" && multiListener != null) {
            saveScrollPosition()
            startMultiTrim(listOf(item.uri), setOf(item.uri))
            return
        }
        if (coverMode) {
            if (item.mediaType != "image") return
            saveScrollPosition()
            multiListener?.onMultiMediaSelected(listOf(item.uri))
            dismiss()
            return
        }
        if (item.mediaType == "image" || addingToPost) {
            UserPreference.selectedMediaToUpload = "post"
            saveScrollPosition()
            multiListener?.onMultiMediaSelected(listOf(item.uri))
            dismiss()
        } else {
            UserPreference.selectedMediaToUpload = "post"
            saveScrollPosition()
            val intent = android.content.Intent(requireContext(), ImageVideoConverter1::class.java).apply {
                putExtra("uri", item.uri.toString())
                putExtra("isVideo", true)
            }
            converterLauncher.launch(intent)
        }
    }

    // ---------------------------------------------------------
    // Preview
    // ---------------------------------------------------------

    private fun showPreview(item: MediaModel?) {
        previewItem = item
        val b = _binding ?: return
        refreshPreviewCarousel(item?.uri)
        // Bring the full preview back if the grid had shrunk it.
        if (item != null) b.pickerAppBar.setExpanded(true, true)
    }

    /** One card of the preview carousel. */
    private class PreviewCard(val uri: Uri, val isVideo: Boolean)

    private val previewCards = mutableListOf<PreviewCard>()
    private var previewAdapter: PreviewAdapter? = null

    /**
     * Carousel like the design: the middle card is about 62% of the screen
     * width and the photos next to it peek in from both sides. Sizes come
     * from the screen size, so it looks the same on every phone.
     */
    private fun setupPreviewCarousel() {
        val b = binding
        val dm = resources.displayMetrics
        val screenW = dm.widthPixels
        val screenH = dm.heightPixels
        val cardW = (screenW * 0.62f).toInt()
        val sidePad = (screenW - cardW) / 2
        val cardH = (cardW * 1.2f).toInt()
        // Card + dots + top padding, but never more than 45% of the screen.
        val fullH = (cardH + dp(28)).coerceAtMost((screenH * 0.45f).toInt())
        b.previewContainer.layoutParams = b.previewContainer.layoutParams.apply { height = fullH }
        // Scrolling the grid up shrinks the preview to half (3 -> 4 -> 5 rows of the grid).
        b.previewContainer.minimumHeight = fullH / 2

        val pager = b.previewPager
        previewAdapter = PreviewAdapter()
        pager.adapter = previewAdapter
        pager.offscreenPageLimit = 1
        pager.setPadding(sidePad, 0, sidePad, 0)
        (pager.getChildAt(0) as? RecyclerView)?.apply {
            clipToPadding = false
            clipChildren = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val gap = dp(12)
        pager.setPageTransformer { page, position ->
            // Gap between cards, and the side cards a bit shorter.
            page.translationX = position * gap
            val r = 1f - kotlin.math.abs(position).coerceAtMost(1f)
            page.scaleY = 0.86f + 0.14f * r
        }
        com.app.hihlo.utils.SwipePager.attach(pager) // Home-feed swipe feel
        pager.registerOnPageChangeCallback(object : androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updatePreviewChrome()
            }
        })

        // Shrink the whole preview from its bottom edge as the app bar scrolls,
        // so it always fills exactly the part that is still on screen.
        b.pickerAppBar.addOnOffsetChangedListener { _, offset ->
            val content = _binding?.previewContent ?: return@addOnOffsetChangedListener
            val h = content.height.takeIf { it > 0 } ?: fullH
            val scale = ((h + offset).toFloat() / h).coerceIn(0.5f, 1f)
            content.pivotX = content.width / 2f
            content.pivotY = h.toFloat()
            content.scaleX = scale
            content.scaleY = scale
        }
        refreshPreviewCarousel(null)
    }

    /** Shows the picked photos (multi-select) or the previewed item, and moves to [focus]. */
    @SuppressLint("NotifyDataSetChanged")
    private fun refreshPreviewCarousel(focus: Uri?) {
        val b = _binding ?: return
        previewCards.clear()
        if (isMultiSelectMode && selectedUris.isNotEmpty()) {
            selectedUris.forEach { previewCards.add(PreviewCard(it, it in selectedVideoUris)) }
        } else {
            previewItem?.let { previewCards.add(PreviewCard(it.uri, it.mediaType == "video")) }
        }
        previewAdapter?.notifyDataSetChanged()
        val index = previewCards.indexOfFirst { it.uri == focus }
        if (index >= 0) b.previewPager.setCurrentItem(index, true)
        b.previewPager.post { updatePreviewChrome() }
        updatePreviewChrome()
    }

    /** "3 Selected (1/3)" pill and the dots under the carousel. */
    private fun updatePreviewChrome() {
        val b = _binding ?: return
        val count = previewCards.size
        val current = b.previewPager.currentItem.coerceIn(0, (count - 1).coerceAtLeast(0))
        val showCount = isMultiSelectMode && selectedUris.isNotEmpty()
        b.selectedPill.isVisible = showCount
        if (showCount) b.tvSelectedPill.text = "$count Selected (${current + 1}/$count)"

        val dots = b.previewDots
        dots.removeAllViews()
        if (count > 1) {
            val size = dp(7)
            for (i in 0 until count) {
                dots.addView(View(requireContext()).apply {
                    setBackgroundResource(R.drawable.bg_picker_dot)
                    isSelected = i == current
                }, LinearLayout.LayoutParams(size, size).apply {
                    marginStart = dp(3)
                    marginEnd = dp(3)
                })
            }
        }
    }

    private inner class PreviewAdapter : RecyclerView.Adapter<PreviewAdapter.Holder>() {
        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val image: ImageView = view.findViewById(R.id.ivPage)
            val play: ImageView = view.findViewById(R.id.ivPagePlay)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_picker_preview_page, parent, false)
            view.layoutParams = RecyclerView.LayoutParams(-1, -1)
            return Holder(view)
        }

        override fun getItemCount(): Int = previewCards.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val card = previewCards[position]
            Glide.with(holder.image).load(card.uri).centerCrop().into(holder.image)
            holder.play.isVisible = card.isVideo
        }
    }

    // ---------------------------------------------------------
    // Multi-select
    // ---------------------------------------------------------

    private fun updateSelectionUI() {
        val b = _binding ?: return
        b.btnSelectMulti.isSelected = isMultiSelectMode
        b.tvSelectMulti.text = if (isMultiSelectMode) "Cancel" else "Select Multiple"
        val count = selectedUris.size
        val canGo = if (isMultiSelectMode) count > 0 else previewItem != null
        b.btnNext.alpha = if (canGo) 1f else 0.4f
        b.btnNext.isEnabled = canGo
    }

    private fun enterMultiSelectMode(first: MediaModel?) {
        isMultiSelectMode = true
        selectedUris.clear()
        selectedVideoUris.clear()
        // Start with the previewed photo or video, like Instagram.
        if (first != null && maxSelection > 0) {
            selectedUris.add(first.uri)
            if (first.mediaType == "video") selectedVideoUris.add(first.uri)
        }
        refreshSelectionBadges()
        updateSelectionUI()
        refreshPreviewCarousel(first?.uri)
    }

    private fun exitMultiSelectMode() {
        isMultiSelectMode = false
        selectedUris.clear()
        selectedVideoUris.clear()
        refreshSelectionBadges()
        updateSelectionUI()
        refreshPreviewCarousel(previewItem?.uri)
    }

    /**
     * Redraws only the selection border / number of each tile (payload bind), so the
     * grid keeps its scroll position. A full notifyDataSetChanged() relaid every row.
     */
    private fun refreshSelectionBadges() {
        val adapter = mediaAdapter ?: return
        adapter.notifyItemRangeChanged(0, adapter.itemCount, PAYLOAD_SELECTION)
    }

    // ---------------------------------------------------------
    // Albums
    // ---------------------------------------------------------

    private class Album(val id: String?, val name: String, val cover: Uri?, var count: Int, val type: MediaTypeFilter)

    /** Phone albums (MediaStore buckets) with photo/video counts, biggest first after the fixed ones. */
    private fun loadAlbums(): List<Album> {
        val buckets = LinkedHashMap<String, Album>()
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.MediaColumns.BUCKET_ID,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME
        )
        val selection = if (videosOnly) {
            "${MediaStore.Files.FileColumns.MEDIA_TYPE}=${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO}"
        } else {
            "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (" +
                    "${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE}," +
                    "${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO})"
        }
        try {
            requireContext().contentResolver.query(
                MediaStore.Files.getContentUri("external"),
                projection, selection, null,
                "${MediaStore.Files.FileColumns.DATE_ADDED} DESC"
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val typeCol = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
                val bIdCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
                val bNameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                while (c.moveToNext()) {
                    val bucketId = c.getString(bIdCol) ?: continue
                    val album = buckets[bucketId]
                    if (album != null) {
                        album.count++
                        continue
                    }
                    val isImage = c.getInt(typeCol) == MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE
                    val cover = ContentUris.withAppendedId(
                        if (isImage) MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                        else MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        c.getLong(idCol)
                    )
                    buckets[bucketId] = Album(
                        bucketId, c.getString(bNameCol) ?: "Other", cover, 1, MediaTypeFilter.RECENTS
                    )
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return buckets.values.sortedByDescending { it.count }
    }

    private fun showAlbumSheet() {
        val ctx = requireContext()
        val dialog = BottomSheetDialog(ctx, R.style.FilePickerTheme)
        // Ajay 2026-12-14: sheet colour runs down behind the phone's nav buttons (no gap).
        com.app.hihlo.utils.SheetChrome.flushToBottom(dialog)
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#17181C"))
            setPadding(dp(16), dp(12), dp(16), dp(16))
        }
        val header = FrameLayout(ctx)
        header.addView(TextView(ctx).apply {
            text = "Cancel"
            setTextColor(Color.WHITE)
            textSize = 16f
            setOnClickListener { dialog.dismiss() }
        }, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL))
        header.addView(TextView(ctx).apply {
            text = "Select album"
            setTextColor(Color.WHITE)
            textSize = 15.5f
            typeface = androidx.core.content.res.ResourcesCompat.getFont(context, com.app.hihlo.R.font.app_font_bold) ?: android.graphics.Typeface.DEFAULT_BOLD
        }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        root.addView(header, LinearLayout.LayoutParams(-1, dp(44)))

        fun choose(album: Album) {
            dialog.dismiss()
            currentBucketId = album.id
            currentFilter = album.type
            binding.titleTextView.text = album.name
            if (isMultiSelectMode) exitMultiSelectMode()
            currentPage = 0
            hasMoreMedia = true
            isLoadingMore = false
            previewItem = null
            loadAllMedia()
            recyclerView.scrollToPosition(0)
        }

        // Quick filters as round icons, like Instagram's top row.
        val quick = mutableListOf(
            Album(null, "Recents", null, 0, MediaTypeFilter.RECENTS) to R.drawable.ic_picker_recents,
            Album(null, "Favorites", null, 0, MediaTypeFilter.FAVORITES) to R.drawable.ic_picker_heart,
            Album(null, "Photos", null, 0, MediaTypeFilter.PHOTOS) to R.drawable.ic_picker_photos
        )
        if (videosOnly) quick.removeAll { it.first.type == MediaTypeFilter.PHOTOS }
        if (!coverMode) {
            quick.add(Album(null, "Videos", null, 0, MediaTypeFilter.VIDEOS) to R.drawable.ic_picker_videos)
        }
        val quickRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        quick.forEach { (album, icon) ->
            val cell = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setOnClickListener { choose(album) }
            }
            cell.addView(ImageView(ctx).apply {
                setImageResource(icon)
                scaleType = ImageView.ScaleType.CENTER
                setBackgroundResource(R.drawable.bg_post_tool_circle)
            }, LinearLayout.LayoutParams(dp(56), dp(56)))
            cell.addView(TextView(ctx).apply {
                text = album.name
                setTextColor(Color.WHITE)
                textSize = 13.5f
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6) })
            quickRow.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(quickRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

        root.addView(TextView(ctx).apply {
            text = "Albums"
            setTextColor(Color.WHITE)
            textSize = 15.5f
            typeface = androidx.core.content.res.ResourcesCompat.getFont(context, com.app.hihlo.R.font.app_font_bold) ?: android.graphics.Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(18); bottomMargin = dp(8) })

        val albums = loadAlbums()
        val grid = RecyclerView(ctx).apply {
            layoutManager = GridLayoutManager(ctx, 3)
            adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                override fun getItemCount() = albums.size
                override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                    val cell = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(4), dp(4), dp(4), dp(8))
                        layoutParams = RecyclerView.LayoutParams(-1, -2)
                    }
                    val side = (resources.displayMetrics.widthPixels - dp(32)) / 3 - dp(8)
                    cell.addView(ImageView(ctx).apply {
                        id = R.id.imgThumb
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        clipToOutline = true
                        setBackgroundResource(R.drawable.bg_post_add_tile)
                    }, LinearLayout.LayoutParams(-1, side))
                    cell.addView(TextView(ctx).apply {
                        id = R.id.txtType
                        setTextColor(Color.WHITE)
                        textSize = 16f
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                    }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
                    cell.addView(TextView(ctx).apply {
                        id = R.id.txtDuration
                        setTextColor(Color.parseColor("#99FFFFFF"))
                        textSize = 13.5f
                    })
                    return object : RecyclerView.ViewHolder(cell) {}
                }

                override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                    val album = albums[position]
                    val img = holder.itemView.findViewById<ImageView>(R.id.imgThumb)
                    Glide.with(img).load(album.cover).centerCrop().into(img)
                    holder.itemView.findViewById<TextView>(R.id.txtType).text = album.name
                    holder.itemView.findViewById<TextView>(R.id.txtDuration).text = album.count.toString()
                    holder.itemView.setOnClickListener { choose(album) }
                }
            }
        }
        root.addView(grid, LinearLayout.LayoutParams(-1, resources.displayMetrics.heightPixels * 2 / 3))

        dialog.setContentView(root)
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.show()
    }

    // ---------------------------------------------------------
    // Camera
    // ---------------------------------------------------------

    private fun openCamera() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            launchCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun launchCamera() {
        try {
            val dir = File(requireContext().cacheDir, "camera").apply { mkdirs() }
            val file = File(dir, "post_camera_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(
                requireContext(), "${requireContext().packageName}.provider", file
            )
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(requireContext(), "Can't open the camera", Toast.LENGTH_SHORT).show()
        }
    }

    // ---------------------------------------------------------
    // Permissions
    // ---------------------------------------------------------

    private fun checkPermission() {
        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        val missing = permissions.filter {
            ContextCompat.checkSelfPermission(requireContext(), it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            @Suppress("DEPRECATION")
            requestPermissions(missing.toTypedArray(), 100)
        } else {
            loadAllMedia()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        @Suppress("DEPRECATION")
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != 100) return
        if (grantResults.any { it == PackageManager.PERMISSION_GRANTED }) {
            loadAllMedia()
        } else {
            Toast.makeText(requireContext(), "Permissions required to show media", Toast.LENGTH_SHORT).show()
            dismiss()
        }
    }

    // ---------------------------------------------------------
    // Media loading
    // ---------------------------------------------------------

    private fun loadAllMedia() {
        if (currentPage == 0) {
            mediaList.clear()
            loadGeneration++ // drop a background load for the previous album
        }

        val image = MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString()
        val video = MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString()
        val typeCol = MediaStore.Files.FileColumns.MEDIA_TYPE
        val filter = when {
            // Video picker: only videos, from any album.
            videosOnly && currentFilter != MediaTypeFilter.FAVORITES -> MediaTypeFilter.VIDEOS
            // Cover picker: only photos, from any album.
            coverMode && currentFilter != MediaTypeFilter.FAVORITES -> MediaTypeFilter.PHOTOS
            else -> currentFilter
        }

        val clauses = mutableListOf<String>()
        val args = mutableListOf<String>()
        when (filter) {
            MediaTypeFilter.RECENTS -> {
                clauses.add("($typeCol=? OR $typeCol=?)"); args.add(image); args.add(video)
            }
            MediaTypeFilter.FAVORITES -> {
                if (videosOnly) {
                    clauses.add("$typeCol=?"); args.add(video)
                } else if (coverMode) {
                    clauses.add("$typeCol=?"); args.add(image)
                } else {
                    clauses.add("($typeCol=? OR $typeCol=?)"); args.add(image); args.add(video)
                }
                // IS_FAVORITE exists from Android 11; on Android 10 this simply shows everything.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    clauses.add("${MediaStore.MediaColumns.IS_FAVORITE}=1")
                }
            }
            MediaTypeFilter.PHOTOS -> {
                clauses.add("$typeCol=?"); args.add(image)
            }
            MediaTypeFilter.VIDEOS -> {
                clauses.add("$typeCol=?"); args.add(video)
            }
        }
        currentBucketId?.let {
            clauses.add("${MediaStore.MediaColumns.BUCKET_ID}=?"); args.add(it)
        }
        // Videos: only 1 s to 10 min. Longer ones don't show up at all.
        clauses.add(
            "($typeCol=$image OR (${MediaStore.MediaColumns.DURATION} > $MIN_VIDEO_MS " +
                    "AND ${MediaStore.MediaColumns.DURATION} <= $MAX_VIDEO_MS))"
        )

        val selection = clauses.joinToString(" AND ")
        val selectionArgs = args.toTypedArray()
        val (pageItems, pageItemCount) = queryMedia(requireContext(), selection, selectionArgs, currentPage * PAGE_SIZE, PAGE_SIZE)
        mediaList.addAll(pageItems)
        if (pageItemCount < PAGE_SIZE) hasMoreMedia = false
        isLoadingMore = false

        val adapter = mediaAdapter
        if (adapter == null) {
            mediaAdapter = MediaAdapter(mediaList)
            recyclerView.adapter = mediaAdapter
        } else {
            adapter.notifyDataSetChanged()
        }
        if (previewItem == null) {
            showPreview(mediaList.firstOrNull())
            updateSelectionUI()
        }
        restoreScrollPosition()
        binding.recyclerView.post { updateFastScroller() }
        // The first page shows right away; everything else is read in the background so the
        // fast scroller can jump to the very bottom at once (no page-by-page loading).
        if (hasMoreMedia) loadRestInBackground(selection, selectionArgs, (currentPage + 1) * PAGE_SIZE)
    }

    /** Bumped whenever the album / filter changes, so an old background load is dropped. */
    private var loadGeneration = 0

    private fun loadRestInBackground(selection: String, selectionArgs: Array<String>, offset: Int) {
        val generation = ++loadGeneration
        isLoadingMore = true
        val ctx = requireContext().applicationContext
        val resolverQuery = { queryMedia(ctx, selection, selectionArgs, offset, null).first }
        Thread {
            val rest = try { resolverQuery() } catch (e: Exception) { emptyList() }
            mainHandler.post {
                if (_binding == null || generation != loadGeneration) return@post
                val start = mediaList.size + cameraOffset
                mediaList.addAll(rest)
                hasMoreMedia = false
                isLoadingMore = false
                mediaAdapter?.notifyItemRangeInserted(start, rest.size)
                binding.recyclerView.post { updateFastScroller() }
            }
        }.start()
    }

    /** Reads one slice of the gallery (newest first). [limit] null = everything after [offset]. */
    private fun queryMedia(
        ctx: android.content.Context,
        selection: String,
        selectionArgs: Array<String>,
        offset: Int,
        limit: Int?
    ): Pair<List<MediaModel>, Int> {
        val out = ArrayList<MediaModel>()
        var rows = 0
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Video.VideoColumns.DURATION,
            MediaStore.Files.FileColumns.DATE_ADDED
        )
        try {
            val queryArgs = Bundle().apply {
                putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, selectionArgs)
                putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "${MediaStore.Files.FileColumns.DATE_ADDED} DESC")
                if (limit != null) putInt(ContentResolver.QUERY_ARG_LIMIT, limit)
                else putInt(ContentResolver.QUERY_ARG_LIMIT, Int.MAX_VALUE)
                putInt(ContentResolver.QUERY_ARG_OFFSET, offset)
            }
            ctx.contentResolver.query(
                MediaStore.Files.getContentUri("external"), projection, queryArgs, null
            )?.use {
                val idCol = it.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val tCol = it.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
                val sizeCol = it.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                val durationCol = it.getColumnIndexOrThrow(MediaStore.Video.VideoColumns.DURATION)
                val dateCol = it.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_ADDED)
                while (it.moveToNext()) {
                    rows++
                    val type = it.getInt(tCol)
                    val size = it.getLong(sizeCol)
                    val duration = it.getLong(durationCol)
                    if (size <= 0L) continue
                    if (type == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO &&
                        (duration <= MIN_VIDEO_MS || duration > MAX_VIDEO_MS)
                    ) continue
                    val isImage = type == MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE
                    val contentUri = ContentUris.withAppendedId(
                        if (isImage) MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                        else MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        it.getLong(idCol)
                    )
                    out.add(
                        MediaModel(
                            uri = contentUri,
                            actualPath = "",
                            mediaType = if (isImage) "image" else "video",
                            fileSize = size,
                            duration = duration,
                            dateAdded = it.getLong(dateCol)
                        )
                    )
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return out to rows
    }

    private fun loadNextPage() {
        if (isLoadingMore || !hasMoreMedia) return
        isLoadingMore = true
        currentPage++
        loadAllMedia()
    }

    // ---------------------------------------------------------
    // Date bubble
    // ---------------------------------------------------------

    private fun showDateBubble(adapterPosition: Int) {
        val b = _binding ?: return
        val item = mediaList.getOrNull(adapterPosition - cameraOffset) ?: return
        if (item.dateAdded <= 0L) return
        val millis = item.dateAdded * 1000L
        b.tvDateBubble.text = when {
            DateUtils.isToday(millis) -> "Today"
            DateUtils.isToday(millis + DateUtils.DAY_IN_MILLIS) -> "Yesterday"
            else -> {
                val sameYear = SimpleDateFormat("yyyy", Locale.getDefault()).let {
                    it.format(Date(millis)) == it.format(Date())
                }
                SimpleDateFormat(if (sameYear) "MMM d" else "MMM d, yyyy", Locale.getDefault())
                    .format(Date(millis))
            }
        }
        b.tvDateBubble.isVisible = true
        mainHandler.removeCallbacks(hideBubble)
    }

    // ---------------------------------------------------------
    // Grid adapter (camera tile first)
    // ---------------------------------------------------------

    inner class MediaAdapter(
        private val list: ArrayList<MediaModel>
    ) : RecyclerView.Adapter<MediaAdapter.ViewHolder>() {

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val imgThumb: ImageView = view.findViewById(R.id.imgThumb)
            val imgCamera: ImageView = view.findViewById(R.id.imgCamera)
            val txtDuration: TextView = view.findViewById(R.id.txtDuration)
            val selectionOverlay: View = view.findViewById(R.id.selectionOverlay)
            val selectionNumber: TextView = view.findViewById(R.id.selectionNumber)
            val mediaType: ImageView = view.findViewById(R.id.ivMediaType)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_new_post_picker_media, parent, false)
            // 3 columns. Tile width = (grid width - side padding) / 3 minus the 3dp margin on each
            // side; the height is 7/6 of that width (a little taller than wide, as in the design).
            val gridW = parent.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
            val tileW = (gridW - parent.paddingLeft - parent.paddingRight) / GRID_COLUMNS - dp(6)
            view.layoutParams = view.layoutParams.apply { height = tileW * 7 / 6 }
            tileWidthPx = tileW
            return ViewHolder(view)
        }

        /** Tile size, so Glide decodes small thumbnails instead of full photos (smooth fast scroll). */
        private var tileWidthPx = 0

        override fun onBindViewHolder(holder: ViewHolder, position: Int, payloads: MutableList<Any>) {
            if (payloads.contains(PAYLOAD_SELECTION) && position >= cameraOffset) {
                bindSelection(holder, list[position - cameraOffset])
            } else {
                onBindViewHolder(holder, position)
            }
        }

        private fun bindSelection(holder: ViewHolder, item: MediaModel) {
            val pickIndex = if (isMultiSelectMode) selectedUris.indexOf(item.uri) else -1
            // Pink border + pink number on picked photos (design); in single mode
            // the border marks the photo shown in the preview.
            holder.selectionOverlay.isVisible =
                if (isMultiSelectMode) pickIndex >= 0 else previewItem?.uri == item.uri
            holder.selectionNumber.isVisible = pickIndex >= 0
            if (pickIndex >= 0) holder.selectionNumber.text = (pickIndex + 1).toString()
        }

        override fun getItemCount(): Int = list.size + cameraOffset

        @SuppressLint("NotifyDataSetChanged")
        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            if (position < cameraOffset) {
                holder.imgCamera.isVisible = true
                holder.imgThumb.setImageDrawable(null)
                holder.txtDuration.isVisible = false
                holder.selectionOverlay.isVisible = false
                holder.selectionNumber.isVisible = false
                holder.mediaType.isVisible = false
                holder.itemView.setOnClickListener { openCamera() }
                holder.itemView.setOnLongClickListener(null)
                return
            }
            holder.imgCamera.isVisible = false
            val item = list[position - cameraOffset]

            val size = tileWidthPx.takeIf { it > 0 } ?: dp(120)
            Glide.with(holder.imgThumb).load(item.uri)
                .override(size, size * 7 / 6)
                .centerCrop()
                .dontAnimate()
                .into(holder.imgThumb)

            val isVideo = item.mediaType == "video"
            holder.txtDuration.isVisible = isVideo
            // Grey circle, top-left: play for videos, picture for photos.
            holder.mediaType.isVisible = true
            holder.mediaType.setImageResource(
                if (isVideo) R.drawable.ic_picker_type_video else R.drawable.ic_picker_type_image
            )
            if (isVideo) holder.txtDuration.text = formatDuration(item.duration)
            holder.itemView.alpha = 1f

            bindSelection(holder, item)

            holder.itemView.setOnClickListener {
                if (isMultiSelectMode) {
                    val idx = selectedUris.indexOf(item.uri)
                    if (idx >= 0) {
                        selectedUris.removeAt(idx)
                        selectedVideoUris.remove(item.uri)
                    } else {
                        if (selectedUris.size >= maxSelection) {
                            Toast.makeText(requireContext(), "Max $maxSelection items", Toast.LENGTH_SHORT).show()
                            return@setOnClickListener
                        }
                        selectedUris.add(item.uri)
                        if (isVideo) selectedVideoUris.add(item.uri)
                    }
                }
                if (isMultiSelectMode) {
                    // Picking several: only the borders / numbers change. The grid stays where
                    // it is (no jump down from the preview opening again).
                    previewItem = item
                    refreshPreviewCarousel(item.uri)
                } else {
                    showPreview(item)
                }
                notifyItemRangeChanged(0, itemCount, PAYLOAD_SELECTION)
                updateSelectionUI()
            }

            holder.itemView.setOnLongClickListener {
                if (isPostMode && !isMultiSelectMode && !coverMode) {
                    // Long press turns on multi-select where the finger is. It used to call
                    // showPreview(), which re-expanded the preview (setExpanded) and rebound
                    // the whole grid, so the grid slid down by itself (Ajay). Now only the
                    // borders / numbers change and the grid stays exactly where it is.
                    recyclerView.stopScroll()
                    previewItem = item
                    enterMultiSelectMode(item)
                }
                true
            }
        }

        private fun formatDuration(milliseconds: Long): String {
            val seconds = milliseconds / 1000
            return String.format(Locale.getDefault(), "%d:%02d", seconds / 60, seconds % 60)
        }
    }

    // ---------------------------------------------------------
    // Scroll restore
    // ---------------------------------------------------------

    private fun saveScrollPosition() {
        val lm = recyclerView.layoutManager as? GridLayoutManager ?: return
        val position = lm.findFirstVisibleItemPosition()
        if (position == RecyclerView.NO_POSITION) return
        RTVariable.IMAGE_PICKER_SCROLL_POSITION = position
        RTVariable.IMAGE_PICKER_SCROLL_OFFSET = lm.findViewByPosition(position)?.top ?: 0
        RTVariable.RESTORE_IMAGE_PICKER_SCROLL = true
    }

    private fun restoreScrollPosition() {
        if (!RTVariable.RESTORE_IMAGE_PICKER_SCROLL) return
        recyclerView.post {
            (recyclerView.layoutManager as? GridLayoutManager)?.scrollToPositionWithOffset(
                RTVariable.IMAGE_PICKER_SCROLL_POSITION,
                RTVariable.IMAGE_PICKER_SCROLL_OFFSET
            )
            RTVariable.RESTORE_IMAGE_PICKER_SCROLL = false
        }
    }

    // ---------------------------------------------------------
    // Utils / lifecycle
    // ---------------------------------------------------------

    private fun dp(value: Int): Int =
        (TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics) * UiScale.factor()).toInt()

    override fun onDismiss(dialog: android.content.DialogInterface) {
        super.onDismiss(dialog)
        onDismissListener?.invoke()
    }

    override fun onDestroyView() {
        mainHandler.removeCallbacks(hideBubble)
        activityStatusBarBefore?.let { c ->
            @Suppress("DEPRECATION")
            activity?.window?.statusBarColor = c
        }
        activityStatusBarBefore = null
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val GRID_COLUMNS = 3
        /** Picker page background (fragment_new_post_picker pickerRoot), also the status bar. */
        private val PAGE_COLOR = Color.parseColor("#1C1C1C")
        private const val PAYLOAD_SELECTION = "selection"
        const val MODE_POST = "post"
        const val MODE_STATUS = "status"
        const val MODE_REEL = "reel"
        const val MIN_VIDEO_MS = 1_000L
        const val MAX_VIDEO_MS = 10 * 60 * 1_000L
    }
}
