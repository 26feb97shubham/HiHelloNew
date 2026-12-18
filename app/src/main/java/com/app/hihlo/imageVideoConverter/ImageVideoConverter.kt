package com.app.hihlo.imageVideoConverter

import com.app.hihlo.utils.uiDensity
import com.app.hihlo.upload.BackgroundUploadManager
import com.app.hihlo.upload.VideoExportSpec
import androidx.media3.effect.Presentation
import kotlin.coroutines.resume

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.view.TextureView
import androidx.core.graphics.createBitmap
import android.media.*
import android.net.Uri
import android.os.*
import android.text.*
import android.util.Log
import android.util.TypedValue
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import android.graphics.BitmapFactory
import androidx.cardview.widget.CardView
import com.app.hihlo.utils.MediaUtils
import com.app.hihlo.utils.RTVariable
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import androidx.appcompat.widget.AppCompatEditText
import androidx.appcompat.widget.AppCompatImageView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import android.content.res.ColorStateList
import androidx.viewpager2.widget.ViewPager2
import androidx.core.view.isVisible
import androidx.core.view.doOnNextLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.app.hihlo.R
import com.bumptech.glide.Glide
import ja.burhanrashid52.photoeditor.PhotoEditorView
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import androidx.core.net.toUri
import com.app.hihlo.utils.CommonUtils
import com.app.hihlo.utils.VideoConvertingPercentageDialog
import androidx.core.graphics.toColorInt
import com.app.hihlo.utils.getString
import com.app.hihlo.utils.logD
import androidx.core.graphics.drawable.toDrawable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.lifecycleScope
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import android.graphics.drawable.GradientDrawable
import androidx.palette.graphics.Palette

class ImageVideoConverter : AppCompatActivity() {

    companion object {
        /** Gap between the trimmer and Next under it (dp). */
        private const val TRIM_ABOVE_NEXT_DP = 18
        /** Story/Clip edit page: card -> Next and Next -> nav bar (the button has ~6dp inset each side). */
        private const val EDIT_NEXT_GAP_DP = 4
        private const val EDIT_NEXT_BOTTOM_DP = 4
        /** Story pages: grey around the black 9:16 card (Ajay screenshot 2026-12-17). */
        private val STORY_PAGE_GREY = 0xFF1C1C1C.toInt()
        /** Tag on sticker overlays (emoji with no background). */
        private const val STICKER_TAG = "story_sticker"

        /** Boolean extra: hand video rendering to BackgroundUploadManager. */
        const val EXTRA_BACKGROUND_CONVERT = "background_convert"

        /**
         * Result when back is pressed on the post video ratio page: the caller reopens
         * the post picker, like the photo post flow does (Ajay, 2026-12-07), instead of
         * dropping the user on Home.
         */
        const val RESULT_BACK_TO_PICKER = android.app.Activity.RESULT_FIRST_USER + 7

        /** Longest story video that can be kept after trimming (1:00). */
        private const val STORY_MAX_CLIP_MS = 60_000L

        /** Longest post / reel video that can be kept after trimming (2:30). */
        private const val POST_MAX_CLIP_MS = 150_000L
    }
    private var customMusicUrl: String? = null
    private var customMusicLocalFile: java.io.File? = null

    // Set by Home: render the edited video in the background (Converting... on
    // the Home avatar) instead of replaying it on this screen.
    private var backgroundConvert = false

    // Story editor (Instagram style): extra tools on the right rail and the
    // "Your story / Close friends / ->" bar at the bottom.
    private var isStory = false

    /**
     * A video from Home's "Post": already trimmed on the page before, so the
     * editor shows it like the feed will (its own shape, closest feed ratio),
     * not in the tall 9:16 reel/story card, and has no second trim bar.
     */
    private var isPostVideo = false

    /**
     * Clip / Video upload (Ajay 2026-12-16): only one size, 9:16. Page 1 = Trim, the video in
     * its own size (no zoom). Next = adjust page: a 9:16 frame drawn with a thin line, pinch
     * zoom in / out and drag to place the video. The video always reaches the left and right
     * sides of the frame (never smaller than the frame width); where it is shorter than the
     * frame it can slide up / down inside it and black shows above and below. "Add audio" pill
     * at the top and the Back arrow like the Post editor. The Clip is uploaded exactly as
     * placed (rendered into the 9:16 frame), and the caption page shows it the same way.
     */
    private val isClipVideo: Boolean
        get() = isVideoMedia && !isStory && !isPostVideo && isVideoUpload()
    private var drawView: StoryDrawView? = null
    private var moreToolsOpen = false

    // Instagram "Mute volume" and "Label AI" tools.
    private var audioMuted = false
    private var aiLabelOn = false

    /**
     * Gap between the media card and the crop frame. Like Instagram, every
     * upload (story, post, reel) uses the whole rounded 9:16 card as its
     * frame from the start: no separate trim page, no white crop border.
     */
    private val cropInsetPx: Float
        get() = 0f


    // Views
    private lateinit var mediaContainer: FrameLayout
    private lateinit var overlayContainer: FrameLayout
    private lateinit var photoEditorView: PhotoEditorView
    private lateinit var playerView: PlayerView
    private lateinit var videoTextureView: TextureView
    private lateinit var filterOverlay: ImageView
    private lateinit var rvFilters: RecyclerView
    private lateinit var llTopTools: LinearLayout
    private lateinit var btnText: Button
    private lateinit var btnSticker: ImageView
    private lateinit var btnMusic: ImageView
    // New toolbar tap targets
    private lateinit var toolText: View
    private lateinit var toolSticker: View
    private lateinit var toolMusic: View
    private lateinit var btnDone: Button
    private lateinit var btnOk: Button
    private lateinit var btnNext: View
    private lateinit var btnNextVideo: View
    private lateinit var btnNextEdit: View

    // Pinch-to-zoom state (video only)
    private var currentVideoScale = 1f
    private var videoTransX = 0f
    private var videoTransY = 0f
    private var cropVideoScale = -1f
    private var cropVideoTransX = 0f
    private var cropVideoTransY = 0f
    private var hasUserPickedCustomCover = false
    /** Minimum scale so the video always fills the 9:16 crop frame (no black bars visible). */
    private var minVideoScale = 1f
    /** Actual size (px) of the video content inside the PlayerView under RESIZE_MODE_FIT. */
    private var videoContentW = 1f
    private var videoContentH = 1f
    /** Rotation degrees in the source video file metadata (0, 90, 180, or 270). */
    private var videoSourceRotation: Int = 0
    private var videoFrameOverlay: View? = null

    private lateinit var tvShare: TextView
    private lateinit var ivBack: ImageView
    private lateinit var videoTrimmerView: VideoTrimmerView
    private lateinit var tvTime: TextView
    private lateinit var btnPlayPause: ImageView
    private lateinit var btnMuteUnmute: ImageView
    private lateinit var rotationTooltip: TextView
    private lateinit var rotationClose: TextView
    private var statusMediaPlayer: MediaPlayer? = null
    private var selectedView: View? = null
    private var player: ExoPlayer? = null
    private var isVideoMedia = false
    private var editingTextView: TextView? = null
    private var mediaRecorder: MediaRecorder? = null
    private var isRecording = false
    private var savedUri: Uri? = null
    private var mediaType: String = ""
    private var trimStartMs = 0L
    private var trimEndMs = Long.MAX_VALUE
    private var originalVideoDurationMs = 0L
    private var originalVideoUri: Uri? = null
    private var headlineCaption: String = ""
    private var selectedCoverBitmap: Bitmap? = null
    private var customCoverFile: File? = null
    private var onCoverImagePickedCallback: ((Uri) -> Unit)? = null
    private val coverGalleryLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { onCoverImagePickedCallback?.invoke(it) }
    }
    private var tempCameraUri: Uri? = null
    private val coverCameraLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { success: Boolean ->
        if (success) {
            tempCameraUri?.let { onCoverImagePickedCallback?.invoke(it) }
        }
    }

    private enum class MediaStep {
        TRIM, TEXT_OVERLAY, HEADLINE
    }

    private var currentStep = MediaStep.TEXT_OVERLAY
    private val progressHandler = Handler(Looper.getMainLooper())
    private val autoHideHandler = Handler(Looper.getMainLooper())
    private val autoHideRunnable = Runnable { hidePlayPauseButton() }
    private val autoHideDelayMs = 5000L
    private var wasPlayingBeforeBackground = false
    private var wasMutedBeforeBackground = false
    private var recordingTriggered = false
    private var isEditingEnabled = true
    private var mediaThumbnailBitmap: android.graphics.Bitmap? = null
    private var videoConvertingPercentageDialog: VideoConvertingPercentageDialog? = null
    private var renderThread: HandlerThread? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Edge-to-edge: video fills full screen, status + nav bars transparent
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.apply {
            addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            statusBarColor = Color.TRANSPARENT
            navigationBarColor = Color.TRANSPARENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                isNavigationBarContrastEnforced = false
            }
        }
        setContentView(R.layout.image_video_converter)

        Log.d("VIDEO_FLOW", ">>> OLD ImageVideoConverter OPENED")

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.rootLayout)) { _, insets ->
            // Same top as the story viewer: the cutout can be taller than the status bar.
            val statusBarInset = maxOf(
                insets.getInsets(WindowInsetsCompat.Type.statusBars()).top,
                insets.getInsets(WindowInsetsCompat.Type.displayCutout()).top
            )
            val navBarInset = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            storyNavBarInset = navBarInset
            storyStatusBarInset = statusBarInset
            if (isStory || isClipVideo) matchStoryViewerCardPosition()

            // Semi-transparent scrim over status bar so system icons are readable
            findViewById<View>(R.id.statusBarBackground)?.let { bar ->
                bar.layoutParams.height = if (statusBarInset > 0) statusBarInset else dpToPx(32)
                bar.setBackgroundColor(if (isStory || isClipVideo) STORY_PAGE_GREY else Color.argb(160, 0, 0, 0))
                bar.requestLayout()
            }

            // Story + Clip (Ajay 2026-12-18): the grey page runs down behind the phone's nav
            // buttons on every page, buttons still visible on it. A grey strip of the nav
            // bar's height sits over everything there, so nothing black can show through.
            findViewById<View>(R.id.bottomBarBackground)?.let { strip ->
                val greyBottom = (isStory || isClipVideo) && navBarInset > 0
                strip.isVisible = greyBottom
                if (greyBottom) {
                    strip.setBackgroundColor(STORY_PAGE_GREY)
                    strip.elevation = 70f * resources.displayMetrics.uiDensity
                    strip.outlineProvider = null // no shadow over the card
                    if (strip.layoutParams.height != navBarInset) {
                        strip.layoutParams = strip.layoutParams.apply { height = navBarInset }
                    }
                }
            }

            // The trim bar sits in one row with Next (see placeTrimBar), so it follows
            // Next above the navigation bar. It used to get its own 92dp bottom margin
            // here, which landed after the first placeTrimBar() and pushed the bar out
            // of its row, so it was missing on the first page until you came back to it.

            val nextBottomMargin = dpToPx(48) + navBarInset
            listOf(
                findViewById<View>(R.id.btnNext),
                findViewById<View>(R.id.btnNextEdit)
            ).forEach { nextButton ->
                (nextButton.layoutParams as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams)?.let { lp ->
                    lp.bottomMargin = nextBottomMargin
                    nextButton.requestLayout()
                }
            }

            // tvTime sits above trimmer — let it follow naturally via constraint
            // btnNextVideo is anchored top_toBottomOf trimmer, so it moves up automatically

            insets
        }

        initViews()
        // isDrawingCacheEnabled is deprecated — removed to avoid rendering overhead
        val uri = intent.getStringExtra("uri") ?: ""
        originalVideoUri = uri.toUri()
        isVideoMedia = intent.getBooleanExtra("isVideo", false)
        backgroundConvert = intent.getBooleanExtra(EXTRA_BACKGROUND_CONVERT, false)
        isStory = com.app.hihlo.preferences.UserPreference.selectedMediaToUpload
            .let { it == "status" || it == "story" }
        isPostVideo = isVideoMedia && !isStory &&
            com.app.hihlo.preferences.UserPreference.selectedMediaToUpload == "post"
        // Clip (Ajay 2026-12-17): the same full-width 9:16 card as Story, so the
        // frame is exactly 9:16 with no black gaps at the sides on Trim and adjust pages.
        if (isStory || isClipVideo) {
            matchStoryViewerCardPosition()
            // The card size comes from the real window size: redo it once it is known.
            findViewById<View>(R.id.rootLayout).addOnLayoutChangeListener { v, l, t, r, b, oldL, oldT, oldR, oldB ->
                if (r - l != oldR - oldL || b - t != oldB - oldT) v.post { matchStoryViewerCardPosition() }
            }
        }
        // Story (Ajay 2026-12-17, his screenshot): the 9:16 card stays black and the page
        // around it (status bar strip above, the area under it behind the nav buttons) is
        // dark grey #1C1C1C, so the rounded card shows as a frame. Clip the same (Ajay's
        // Clip screenshots, same day). Post unchanged.
        if (isStory || isClipVideo) {
            findViewById<View>(R.id.rootLayout).setBackgroundColor(STORY_PAGE_GREY)
            // Window too (Ajay 2026-12-18): grey behind the phone's nav buttons, never black.
            window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(STORY_PAGE_GREY))
            window.navigationBarColor = STORY_PAGE_GREY
            // The app-wide 70% black strip over the nav buttons sits above the page; make it
            // the page grey so no dark band shows on any phone (Ajay 2026-12-18).
            com.app.hihlo.utils.NavBarGlass.setPageColor(this, STORY_PAGE_GREY)
        }
        setupRotationTooltip()
        setupRotationClose()
        if (isVideoMedia) {
            if (isPostVideo) applyPostVideoFrame(uri)
            else if (isClipVideo) applyClipFrame()
            setupVideo(uri)
            // Story video: 3 steps (1 trim, 2 edit, 3 caption). Reels / posts keep the
            // trim bar inside the editor. Photos: edit, then caption.
            if (isStory || isClipVideo) {
                // Fresh start on step 1: no edit-step crop state to save yet.
                currentStep = MediaStep.TRIM
                goToStep(MediaStep.TRIM)
            } else {
                goToStep(MediaStep.TEXT_OVERLAY)
            }
        } else {
            setupImage(uri)
            goToStep(MediaStep.TEXT_OVERLAY)
        }
        setupListeners()
        setupEditor()
        setupBackPress()
    }

    private val storyFrameOutline = object : android.view.ViewOutlineProvider() {
        override fun getOutline(view: View, outline: android.graphics.Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, com.app.hihlo.utils.StoryCardLayout.RADIUS_DP * view.resources.displayMetrics.uiDensity)
        }
    }

    private fun initViews() {
        mediaContainer = findViewById(R.id.mediaContainer)
        // Clip the scaled PlayerView to the mediaContainer's exact bounds.
        // With playerView.scaleX/Y applied for landscape fill-zoom, the visual overflows
        // the layout bounds. clipChildren alone doesn't clip hardware-accelerated transforms;
        // clipToOutline with BOUNDS outline provider does.
        // The story frame is a rounded 9:16 card (same as the story viewer).
        mediaContainer.clipToOutline = true
        mediaContainer.outlineProvider = storyFrameOutline
        mediaContainer.clipChildren = true

        overlayContainer = findViewById(R.id.overlayContainer)
        // The photo, text and stickers live in overlayContainer: clip them to
        // the same rounded card. Its elevation must not cast a shadow.
        overlayContainer.outlineProvider = storyFrameOutline
        overlayContainer.clipToOutline = true
        overlayContainer.outlineAmbientShadowColor = Color.TRANSPARENT
        overlayContainer.outlineSpotShadowColor = Color.TRANSPARENT
        photoEditorView = findViewById(R.id.photoEditorView)
        playerView = findViewById(R.id.playerView)
        videoTextureView = TextureView(this).apply { visibility = View.GONE }
        filterOverlay = findViewById(R.id.filterOverlay)
        rvFilters = findViewById(R.id.rvFilters)
        llTopTools = findViewById(R.id.llTopTools)
        llTopTools.elevation = 35f * resources.displayMetrics.uiDensity
        btnText = findViewById(R.id.btnText)
        btnSticker = findViewById(R.id.btnSticker)
        btnMusic = findViewById(R.id.btnMusic)
        toolText = findViewById(R.id.toolText)
        toolSticker = findViewById(R.id.toolSticker)
        toolMusic = findViewById(R.id.toolMusic)
        btnDone = findViewById(R.id.btnDone)
        btnOk = findViewById(R.id.btnOk)
        btnNext = findViewById(R.id.btnNext)
        btnNextVideo = findViewById(R.id.btnNextVideo)
        btnNextEdit = findViewById(R.id.btnNextEdit)
        tvShare = findViewById(R.id.tvShare)
        ivBack = findViewById(R.id.ivBack)
        videoTrimmerView = findViewById(R.id.videoTrimmerView)
        tvTime = findViewById(R.id.tvTime)
        btnPlayPause = findViewById(R.id.btnPlayPause)
        btnMuteUnmute = findViewById(R.id.btnMuteUnmute)
        // Ensure back & next always appear above the image overlay (elevation 60dp > overlayContainer 25dp)
        val chromElevation = 60f * resources.displayMetrics.uiDensity
        ivBack.elevation = chromElevation
        btnNext.elevation = chromElevation
        btnNextVideo.elevation = chromElevation
        btnNextEdit.elevation = chromElevation
        ivBack.bringToFront()
        btnNext.bringToFront()
        btnNextVideo.bringToFront()
        btnNextEdit.bringToFront()
        mediaContainer.addView(
            videoTextureView,
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        )
    }

    private fun bringEditingControlsToFront() {
        val controlElevation = 70f * resources.displayMetrics.uiDensity
        listOf(ivBack, btnNext, btnNextVideo, btnNextEdit).forEach { control ->
            control.elevation = controlElevation
            control.translationZ = controlElevation
            control.bringToFront()
        }
    }

    private fun setupRotationTooltip() {
        rotationTooltip = findViewById(R.id.rotationTooltip)
    }

    private fun setupRotationClose() {
        rotationClose = findViewById(R.id.rotationClose)
        rotationClose.setOnClickListener {
            selectedView?.let { view ->
                view.rotation = 0f
                hideRotationTooltip(0f)
            }
        }
    }

    private fun setupListeners() {
        val nextClickAction: () -> Unit = {
            when (currentStep) {
                MediaStep.TRIM -> {
                    trimStartMs = videoTrimmerView.getTrimStartMs()
                    trimEndMs = videoTrimmerView.getTrimEndMs()
                    // Move to Step 2: Cropping & Editing
                    goToStep(MediaStep.TEXT_OVERLAY)
                }
                MediaStep.TEXT_OVERLAY -> {
                    // Save latest crop state so it can be restored when going back
                    cropVideoScale = currentVideoScale
                    cropVideoTransX = videoTransX
                    cropVideoTransY = videoTransY
                    if (!hasUserPickedCustomCover) {
                        selectedCoverBitmap = null
                    }
                    // Move to Step 3: Show Preview with Caption & Upload (convert when upload is clicked)
                    goToStep(MediaStep.HEADLINE)
                }
                MediaStep.HEADLINE -> {}
            }
        }
        btnNext.setOnClickListener { nextClickAction() }
        btnNextVideo.setOnClickListener { nextClickAction() }
        btnNextEdit.setOnClickListener { nextClickAction() }

        btnDone.setOnClickListener {
            rotationTooltip.visibility = View.GONE
            rotationClose.visibility = View.GONE
            goToStep(MediaStep.HEADLINE)
        }

        btnOk.setOnClickListener {
            btnOk.visibility = View.GONE
            CommonUtils.hideKeyboard(this)
        }

        ivBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        btnPlayPause.setOnClickListener { togglePlayback() }
        playerView.setOnClickListener { togglePlayback() }
        btnMuteUnmute.setOnClickListener {
            player?.let { exoPlayer -> checkVolume(exoPlayer, btnMuteUnmute) }
        }
    }

    private fun onNextFromCropAndEdit() {
        player?.pause()
        if (tryFinishWithBackgroundExport()) return
        if (customMusicUrl != null && customMusicLocalFile == null) {
            downloadCustomMusicAndProcess()
        } else {
            if (!isRecording && !recordingTriggered) {
                startRecordingWithTrimRange()
            }
        }
    }

    private fun togglePlayback() {
        player?.let { p ->
            if (p.isPlaying) {
                p.pause()
            } else {
                p.play()
            }
            showPlayPauseButton()
        }
    }

    private fun setupBackPress() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (btnOk.visibility == View.VISIBLE) {
                    btnOk.visibility = View.GONE
                    CommonUtils.hideKeyboard(this@ImageVideoConverter)
                    return
                }
                if (drawView?.drawingEnabled == true) {
                    stopDrawing()
                    return
                }
                when (currentStep) {
                    MediaStep.HEADLINE -> {
                        captionDialog?.dismiss()
                        goToStep(MediaStep.TEXT_OVERLAY)
                    }
                    MediaStep.TEXT_OVERLAY -> {
                        // Story video: back to step 1 (trim). Otherwise editing is
                        // the first page (Instagram): back closes it.
                        if ((isStory || isClipVideo) && isVideoMedia) goToStep(MediaStep.TRIM)
                        else {
                            // Post video: back to the gallery picker, like photo posts.
                            if (isPostVideo) setResult(RESULT_BACK_TO_PICKER)
                            finish()
                        }
                    }
                    MediaStep.TRIM -> finish()
                }
            }
        })
    }

    private fun goToStep(step: MediaStep) {
        val previousStep = currentStep
        currentStep = step
        when (step) {
            MediaStep.TRIM -> {
                if (previousStep == MediaStep.TEXT_OVERLAY) {
                    cropVideoScale = currentVideoScale
                    cropVideoTransX = videoTransX
                    cropVideoTransY = videoTransY
                }
                // ── Step 1: Video Trimming Only ──
                findViewById<View>(R.id.postRatioRow)?.isVisible = false
                // Trim bar and Next in one row at the bottom, as in the editor.
                videoTrimmerView.visibility = View.VISIBLE
                placeTrimBar()
                // Total / Selected / Max are drawn by the trimmer itself now.
                tvTime.visibility = View.GONE
                btnNextVideo.visibility = View.GONE
                btnNextEdit.visibility = View.VISIBLE
                btnNext.visibility = View.GONE
                // Hide editing tools and 9:16 crop frame on first page
                llTopTools.isVisible = false
                rvFilters.isVisible = false
                videoFrameOverlay?.visibility = View.GONE
                btnDone.visibility = View.GONE
                tvShare.visibility = View.GONE
                btnOk.visibility = View.GONE
                val pClose = (10 * resources.displayMetrics.uiDensity).toInt()
                ivBack.setPadding(pClose, pClose, pClose, pClose)
                ivBack.setImageResource(R.drawable.ic_close)
                ivBack.setBackgroundResource(R.drawable.bg_close_button)
                findViewById<View>(R.id.clipMusicPill)?.isVisible = false
                if (isClipVideo) styleClipBack()
                showPlayPauseButton()
                if (isStory || isClipVideo) matchStoryViewerCardPosition() // shorter card above the trimmer
                if (isVideoMedia) {
                    // Whole video, fitted in the (shorter) trim card. A story's step-2 framing
                    // was saved in cropVideoScale above and comes back on step 2.
                    currentVideoScale = 1f
                    videoTransX = 0f
                    videoTransY = 0f
                    clampVideoTranslation()
                    player?.play()
                }
            }

            MediaStep.TEXT_OVERLAY -> {
                // ── Step 2: Cropping & Editing ──
                if ((isStory || isClipVideo) && isVideoMedia && previousStep == MediaStep.TRIM &&
                    ::mediaContainer.isInitialized
                ) {
                    // Back to the full 9:16 card (the trim card was shorter). The framing
                    // below reads the card's size, so run this step once it is laid out.
                    val before = mediaContainer.layoutParams.height
                    matchStoryViewerCardPosition()
                    if (mediaContainer.layoutParams.height != before) {
                        mediaContainer.doOnNextLayout {
                            if (currentStep == MediaStep.TEXT_OVERLAY) goToStep(MediaStep.TEXT_OVERLAY)
                        }
                        return
                    }
                }
                // Video trims right here, in one row with Next (post, reel). A story
                // video was already trimmed in step 1, so only Next shows here.
                // A Clip was trimmed on page 1 (Ajay 2026-12-16), so it has no trim bar here.
                val trimHere = isVideoMedia && !isStory && !isPostVideo && !isClipVideo
                placeMuteAboveTrimmer(false) // back to its usual spot after the trim page
                placeNextUnderTrimmer(false)
                // Post video: this is the ratio page (chips under the card).
                findViewById<View>(R.id.postRatioRow)?.isVisible = isPostVideo
                videoTrimmerView.visibility = if (trimHere) View.VISIBLE else View.GONE
                if (trimHere) placeTrimBar()
                tvTime.visibility = View.GONE
                btnNextVideo.visibility = View.GONE
                btnNextEdit.visibility = if (isVideoMedia) View.VISIBLE else View.GONE
                btnNext.visibility = if (!isVideoMedia) View.VISIBLE else View.GONE
                // Show editing tools and 9:16 crop frame on second page
                llTopTools.isVisible = true
                llTopTools.bringToFront()
                rvFilters.isVisible = false
                videoFrameOverlay?.visibility = View.VISIBLE
                btnDone.visibility = View.GONE
                tvShare.visibility = View.GONE
                btnOk.visibility = View.GONE
                // Instagram: round back arrow at the top left of the card.
                val pBack = (10 * resources.displayMetrics.uiDensity).toInt()
                ivBack.setPadding(pBack, pBack, pBack, pBack)
                ivBack.setImageResource(R.drawable.ic_story_back_arrow)
                ivBack.setBackgroundResource(R.drawable.bg_close_button)
                // Add audio pill above the card on Story too (Ajay 2026-12-18), same as Clip.
                findViewById<View>(R.id.clipMusicPill)?.isVisible = isClipVideo || isStory
                if (isClipVideo) styleClipBack()
                showPlayPauseButton()
                if (isVideoMedia) {
                    val viewW = playerView.width.toFloat()
                    val viewH = playerView.height.toFloat()
                    if (viewW > 0f && viewH > 0f && videoContentW > 0f && videoContentH > 0f) {
                        val inset = cropInsetPx
                        val frameW = (viewW - 2 * inset).coerceAtLeast(1f)
                        val frameH = (viewH - 2 * inset).coerceAtLeast(1f)
                        val fitWidthScale = frameW / videoContentW
                        val fillScale = maxOf(fitWidthScale, frameH / videoContentH)
                        // Whole video in the frame, nothing cut (Ajay 2026-12-17): a tall video fits the height.
                        val wholeScale = minOf(fitWidthScale, if (videoContentH > 0f) frameH / videoContentH else 1f)
                        minVideoScale = fillScale

                        if (cropVideoScale > 0f) {
                            // RETAIN USER'S PREVIOUS EDITING: scale, position, translation
                            currentVideoScale = cropVideoScale
                            videoTransX = cropVideoTransX
                            videoTransY = cropVideoTransY
                        } else {
                            // First time initialization: Fit exactly till white border right and left side lines
                            // (post video: fill the whole frame, no black bars).
                            // Every video fills the 9:16 frame (Ajay), no black bars.
                            // Clip (Ajay 2026-12-16): starts as wide as the frame, whole video
                            // seen, black above / below; pinch in to fill.
                            // Story: the whole video, as wide as the card (Ajay 2026-12-17).
                            currentVideoScale = if (isClipVideo || isStory) wholeScale else fillScale
                            videoTransX = 0f
                            videoTransY = 0f
                            cropVideoScale = currentVideoScale
                            cropVideoTransX = videoTransX
                            cropVideoTransY = videoTransY
                        }
                    } else if (cropVideoScale > 0f) {
                        currentVideoScale = cropVideoScale
                        videoTransX = cropVideoTransX
                        videoTransY = cropVideoTransY
                    } else {
                        currentVideoScale = 1f
                        videoTransX = 0f
                        videoTransY = 0f
                    }
                    clampVideoTranslation()
                    if (previousStep != MediaStep.HEADLINE) {
                        player?.seekTo(trimStartMs)
                    }
                    player?.play()
                }
            }

            MediaStep.HEADLINE -> {
                player?.pause()
                // Every upload uses the new caption page (the old full-screen caption screen is removed).
                showStoryCaptionPage()
            }
        }
        btnNext.bringToFront()
        btnNextVideo.bringToFront()
        btnNextEdit.bringToFront()
        if ((isStory || isClipVideo) && step == MediaStep.TEXT_OVERLAY) {
            matchStoryViewerCardPosition()
            placeEditTopRow()
        } else if (isStory) placeStoryTopRow()
        ivBack.bringToFront()
        bringEditingControlsToFront()
        showPlayPauseButton()
        updateStoryShareBar()
    }

    private fun showPlayPauseButton() {
        if (!isVideoMedia) {
            btnPlayPause.visibility = View.GONE
            return
        }
        autoHideHandler.removeCallbacks(autoHideRunnable)
        btnPlayPause.visibility = View.VISIBLE
        autoHideHandler.postDelayed(autoHideRunnable, autoHideDelayMs)
    }

    private fun hidePlayPauseButton() {
        btnPlayPause.visibility = View.GONE
    }

    private fun clampVideoTranslation() {
        // Video size not known yet (set in onVideoSizeChanged): don't zoom to
        // a placeholder size, which made the player thousands of times bigger.
        if (videoContentW <= 1f || videoContentH <= 1f) {
            if (currentVideoScale <= 0f || currentVideoScale > 50f) currentVideoScale = 1f
            videoTransX = 0f
            videoTransY = 0f
            applyVideoTransform()
            return
        }
        val inset = cropInsetPx
        val viewW = if (playerView.width > 0) playerView.width.toFloat() else resources.displayMetrics.widthPixels.toFloat()
        val viewH = if (playerView.height > 0) playerView.height.toFloat() else resources.displayMetrics.heightPixels.toFloat()
        val frameW = (viewW - 2 * inset).coerceAtLeast(1f)
        val frameH = (viewH - 2 * inset).coerceAtLeast(1f)

        val fitWidthScale = if (videoContentW > 0f) frameW / videoContentW else 1f
        val fillScale = maxOf(fitWidthScale, if (videoContentH > 0f) frameH / videoContentH else 1f)
        // Whole video in the frame, nothing cut (Ajay 2026-12-17): a tall video fits the height.
        val wholeScale = minOf(fitWidthScale, if (videoContentH > 0f) frameH / videoContentH else 1f)

        // When in Step 2: zoom out stops at the white border side lines (fitWidthScale)
        // Post video (Ajay 2026-12-11; whole-video for Post undone 2026-12-17): like a post photo,
        // the video always covers the whole card. Story / Clip: never smaller than the whole
        // video, and start there, so nothing is cut until the user zooms in.
        val minScale = when {
            isPostVideo -> fillScale
            currentStep == MediaStep.TEXT_OVERLAY || isStory -> wholeScale
            else -> 1f
        }
        val maxScale = maxOf(fillScale * 2.5f, 4f)

        currentVideoScale = if (maxScale >= minScale) currentVideoScale.coerceIn(minScale, maxScale) else minScale
        val maxTransX = maxOf(0f, (videoContentW * currentVideoScale - frameW) / 2f)
        // Clip adjust page: a video shorter than the frame may slide up / down inside it
        // (black above / below), but never past the frame's top or bottom line.
        // Ajay 2026-12-17: Clip zoom / move now works exactly like Story (no free slide).
        val clipAdjust = false
        val maxTransY = if (clipAdjust) Math.abs(videoContentH * currentVideoScale - frameH) / 2f
            else maxOf(0f, (videoContentH * currentVideoScale - frameH) / 2f)
        if (currentVideoScale <= minScale + 0.005f && !clipAdjust) {
            videoTransX = 0f
            videoTransY = 0f
        } else {
            videoTransX = videoTransX.coerceIn(-maxTransX, maxTransX)
            videoTransY = videoTransY.coerceIn(-maxTransY, maxTransY)
        }
        applyVideoTransform()
    }

    /**
     * Applies zoom + pan by scaling and translating the entire PlayerView.
     * This approach works correctly with RESIZE_MODE_FIT for landscape videos:
     * the TextureView (225dp tall for 16:9) is inside the 800dp PlayerView, so
     * scaling the PlayerView makes the letterboxed video fill the visible frame.
     */
    private fun applyVideoTransform() {
        // Reset any leftover TextureView matrix — we no longer use it
        (playerView.videoSurfaceView as? android.view.TextureView)?.setTransform(null)

        playerView.scaleX = currentVideoScale
        playerView.scaleY = currentVideoScale
        playerView.translationX = videoTransX
        playerView.translationY = videoTransY
    }

    private fun extractEdgeColorGradient(bitmap: Bitmap): GradientDrawable {
        return try {
            val palette = try { Palette.from(bitmap).generate() } catch (e: Exception) { null }
            val defaultTop = palette?.getVibrantColor(0)
                ?: palette?.getLightVibrantColor(0)
                ?: palette?.getDominantColor(0xFF334155.toInt())
                ?: 0xFF334155.toInt()

            val defaultBtm = palette?.getDarkVibrantColor(0)
                ?: palette?.getMutedColor(0)
                ?: palette?.getDarkMutedColor(0xFF1E293B.toInt())
                ?: 0xFF1E293B.toInt()

            val sampleW = 60
            val sampleH = 60
            val scaled = Bitmap.createScaledBitmap(bitmap, sampleW, sampleH, true)

            // Extract TOP region color - search in top 40% for non-black pixels
            var topR = 0L
            var topG = 0L
            var topB = 0L
            var topCount = 0

            val topLimit = (sampleH * 0.40).toInt().coerceIn(1, sampleH / 2)
            for (y in 0 until topLimit) {
                for (x in 0 until sampleW) {
                    val pixel = scaled.getPixel(x, y)
                    val r = Color.red(pixel)
                    val g = Color.green(pixel)
                    val b = Color.blue(pixel)
                    val brightness = (r + g + b) / 3
                    val alpha = Color.alpha(pixel)
                    if (alpha > 40 && brightness > 40) {
                        topR += r
                        topG += g
                        topB += b
                        topCount++
                    }
                }
            }

            // Extract BOTTOM region color - search in bottom 40% for non-black pixels
            var btmR = 0L
            var btmG = 0L
            var btmB = 0L
            var btmCount = 0

            val btmStart = (sampleH * 0.60).toInt().coerceIn(sampleH / 2, sampleH - 1)
            for (y in btmStart until sampleH) {
                for (x in 0 until sampleW) {
                    val pixel = scaled.getPixel(x, y)
                    val r = Color.red(pixel)
                    val g = Color.green(pixel)
                    val b = Color.blue(pixel)
                    val brightness = (r + g + b) / 3
                    val alpha = Color.alpha(pixel)
                    if (alpha > 40 && brightness > 40) {
                        btmR += r
                        btmG += g
                        btmB += b
                        btmCount++
                    }
                }
            }

            val topColor = if (topCount > 10) {
                Color.rgb((topR / topCount).toInt().coerceIn(0, 255), (topG / topCount).toInt().coerceIn(0, 255), (topB / topCount).toInt().coerceIn(0, 255))
            } else {
                if (defaultTop != 0) defaultTop else 0xFF334155.toInt()
            }

            val btmColor = if (btmCount > 10) {
                Color.rgb((btmR / btmCount).toInt().coerceIn(0, 255), (btmG / btmCount).toInt().coerceIn(0, 255), (btmB / btmCount).toInt().coerceIn(0, 255))
            } else {
                if (defaultBtm != 0) defaultBtm else 0xFF1E293B.toInt()
            }

            GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(topColor, btmColor)
            )
        } catch (e: Exception) {
            GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xFF334155.toInt(), 0xFF1E293B.toInt())
            )
        }
    }

    private fun applyGradientBackground(bitmap: Bitmap) {
        if (isVideoMedia) {
            findViewById<View>(R.id.bgView)?.setBackgroundColor(Color.BLACK)
            findViewById<View>(R.id.rootLayout)?.setBackgroundColor(if (isStory || isClipVideo) STORY_PAGE_GREY else Color.BLACK)
            return
        }
        val gradient = extractEdgeColorGradient(bitmap)
        // Gradient only inside the 9:16 story card; outside it stays black.
        findViewById<View>(R.id.bgView)?.background = gradient
        findViewById<View>(R.id.rootLayout)?.setBackgroundColor(if (isStory || isClipVideo) STORY_PAGE_GREY else Color.BLACK)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupVideo(uri: String) {
        btnMuteUnmute.isVisible = true
        photoEditorView.visibility = View.GONE
        playerView.visibility = View.VISIBLE

        // Reset zoom state
        minVideoScale = 1f
        videoContentW = 1f
        videoContentH = 1f
        currentVideoScale = 1f
        videoTransX = 0f
        videoTransY = 0f
        videoSourceRotation = 0

        // Read source video rotation so the export render can compensate.
        // For videos recorded in landscape with 90°/270° metadata, the codec may deliver
        // landscape frames; we rotate the canvas at export time to correct the output.
        try {
            val retriever = android.media.MediaMetadataRetriever()
            retriever.setDataSource(this, uri.toUri())
            videoSourceRotation = retriever
                .extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            retriever.release()
        } catch (_: Exception) { /* non-fatal, rotation correction simply won't apply */ }

        findViewById<View>(R.id.bgView)?.setBackgroundColor(Color.BLACK)
        findViewById<View>(R.id.rootLayout)?.setBackgroundColor(if (isStory || isClipVideo) STORY_PAGE_GREY else Color.BLACK)
        playerView.resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
        playerView.rotation = 0f
        playerView.scaleX = 1f
        playerView.scaleY = 1f
        playerView.translationX = 0f
        playerView.translationY = 0f
        (playerView.videoSurfaceView as? android.view.TextureView)?.setTransform(null)
        // No hardware layer needed
        playerView.setLayerType(View.LAYER_TYPE_NONE, null)
        findViewById<View>(R.id.llRotationContainer)?.visibility = View.GONE

        // ── Pinch-to-zoom + pan on video crop overlay ───────────────────────
        val scaleDetector = ScaleGestureDetector(this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                private var prevFocusX = 0f
                private var prevFocusY = 0f

                override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                    prevFocusX = detector.focusX
                    prevFocusY = detector.focusY
                    return true
                }

                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val factor = detector.scaleFactor
                    if (java.lang.Float.isNaN(factor) || java.lang.Float.isInfinite(factor)) return false
                    if (Math.abs(factor - 1.0f) < 0.001f) return true

                    val inset = cropInsetPx
                    val overlayView = videoFrameOverlay ?: playerView
                    val viewW = if (overlayView.width > 0) overlayView.width.toFloat() else resources.displayMetrics.widthPixels.toFloat()
                    val viewH = if (overlayView.height > 0) overlayView.height.toFloat() else resources.displayMetrics.heightPixels.toFloat()
                    val frameW = (viewW - 2 * inset).coerceAtLeast(1f)
                    val frameH = (viewH - 2 * inset).coerceAtLeast(1f)
                    val fitWidthScale = if (videoContentW > 0f) frameW / videoContentW else 1f
                    val fillScale = maxOf(fitWidthScale, if (videoContentH > 0f) frameH / videoContentH else 1f)
                    // Whole video in the frame, nothing cut (Ajay 2026-12-17): a tall video fits the height.
                    val wholeScale = minOf(fitWidthScale, if (videoContentH > 0f) frameH / videoContentH else 1f)
                    val minScale = if (isPostVideo) fillScale else wholeScale
                    val maxScale = maxOf(fillScale * 2.5f, 4f)

                    val oldScale = currentVideoScale
                    val newScale = (oldScale * factor).coerceIn(minScale, maxScale)
                    currentVideoScale = newScale

                    val focusX = detector.focusX
                    val focusY = detector.focusY
                    val cx = overlayView.width / 2f
                    val cy = overlayView.height / 2f

                    if (oldScale > 0f) {
                        val actualFactor = newScale / oldScale
                        videoTransX += (focusX - cx - videoTransX) * (1f - actualFactor) + (focusX - prevFocusX)
                        videoTransY += (focusY - cy - videoTransY) * (1f - actualFactor) + (focusY - prevFocusY)
                    }

                    prevFocusX = focusX
                    prevFocusY = focusY

                    clampVideoTranslation()
                    return true
                }

                override fun onScaleEnd(detector: ScaleGestureDetector) {
                    clampVideoTranslation()
                }
            })

        var activePointerId = MotionEvent.INVALID_POINTER_ID
        var lastX = 0f
        var lastY = 0f
        var isDragging = false

        val overlayTouchListener = View.OnTouchListener { _, event ->
            scaleDetector.onTouchEvent(event)
            val isScaling = scaleDetector.isInProgress

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    activePointerId = event.getPointerId(0)
                    lastX = event.x
                    lastY = event.y
                    isDragging = false
                }

                MotionEvent.ACTION_POINTER_DOWN -> {
                    val index = event.actionIndex
                    activePointerId = event.getPointerId(index)
                    lastX = event.getX(index)
                    lastY = event.getY(index)
                }

                MotionEvent.ACTION_MOVE -> {
                    if (!isScaling && event.pointerCount == 1) {
                        val pointerIndex = event.findPointerIndex(activePointerId)
                        if (pointerIndex != -1) {
                            val x = event.getX(pointerIndex)
                            val y = event.getY(pointerIndex)
                            val dx = x - lastX
                            val dy = y - lastY
                            if (Math.abs(dx) > 3 || Math.abs(dy) > 3) {
                                isDragging = true
                            }
                            // Post video: always movable; the clamp keeps the card covered.
                            if (isDragging && (isPostVideo || currentVideoScale > 1.01f)) {
                                videoTransX += dx
                                videoTransY += dy
                                clampVideoTranslation()
                            }
                            lastX = x
                            lastY = y
                        }
                    } else {
                        val pointerIndex = event.findPointerIndex(activePointerId)
                        if (pointerIndex != -1) {
                            lastX = event.getX(pointerIndex)
                            lastY = event.getY(pointerIndex)
                        }
                    }
                }

                MotionEvent.ACTION_POINTER_UP -> {
                    val pointerIndex = event.actionIndex
                    val pointerId = event.getPointerId(pointerIndex)
                    if (pointerId == activePointerId) {
                        val newPointerIndex = if (pointerIndex == 0) 1 else 0
                        activePointerId = event.getPointerId(newPointerIndex)
                        lastX = event.getX(newPointerIndex)
                        lastY = event.getY(newPointerIndex)
                    }
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    activePointerId = MotionEvent.INVALID_POINTER_ID
                    if (!isDragging && !isScaling) {
                        togglePlayback()
                    }
                    isDragging = false
                }
            }
            true
        }

        playerView.setOnTouchListener { _, event ->
            if (currentStep != MediaStep.TEXT_OVERLAY) {
                if (event.action == MotionEvent.ACTION_UP) {
                    togglePlayback()
                }
                return@setOnTouchListener true
            }
            false
        }

        // ── 9:16 crop frame overlay ───────────────────────────────────────────
        // Frame is computed dynamically in onDraw so it's always correct even
        // when mediaContainer resizes (e.g. tvTime becomes visible after layout)
        playerView.post {
            videoFrameOverlay?.let { mediaContainer.removeView(it) }

            val overlay = object : View(this@ImageVideoConverter) {
                private val dimPaint = android.graphics.Paint().apply {
                    color = android.graphics.Color.argb(140, 0, 0, 0)
                    style = android.graphics.Paint.Style.FILL
                }
                private val borderPaint = android.graphics.Paint().apply {
                    color = android.graphics.Color.WHITE
                    style = android.graphics.Paint.Style.STROKE
                    strokeWidth = 3f * resources.displayMetrics.uiDensity
                    isAntiAlias = true
                }
                private val cornerPaint = android.graphics.Paint().apply {
                    color = android.graphics.Color.WHITE
                    style = android.graphics.Paint.Style.STROKE
                    strokeWidth = 5f * resources.displayMetrics.uiDensity
                    strokeCap = android.graphics.Paint.Cap.ROUND
                    isAntiAlias = true
                }
                private val frameR = android.graphics.RectF()
                private val clipLinePaint = android.graphics.Paint().apply {
                    color = Color.parseColor("#8CFFFFFF")
                    style = android.graphics.Paint.Style.STROKE
                    strokeWidth = 1f * resources.displayMetrics.uiDensity
                }
                private val cornerLen = 28f * resources.displayMetrics.uiDensity

                init { setLayerType(LAYER_TYPE_SOFTWARE, null) }

                override fun onDraw(canvas: android.graphics.Canvas) {
                    super.onDraw(canvas)
                    val cw = width.toFloat()
                    val ch = height.toFloat()
                    if (cw <= 0f || ch <= 0f) return
                    // Story: the rounded 9:16 card itself is the frame. The
                    // overlay only takes the pinch / drag gestures.
                    // The rounded 9:16 card itself is the frame (Instagram);
                    // this overlay only takes the pinch / drag gestures.
                    // Clip adjust page (Ajay 2026-12-16): the 9:16 frame is one thin line.
                    // Ajay 2026-12-17: Clip = Story here too, the rounded card is the frame (no line).
                    if (isClipVideo) return
                    if (cropInsetPx == 0f) return

                    // Crop frame: equal 16dp dim strips on all 4 sides
                    // RESIZE_MODE_ZOOM fills the view → dim areas show real video content,
                    // making it clear what portion is inside vs outside the crop.
                    val inset = cropInsetPx
                    frameR.set(inset, inset, cw - inset, ch - inset)

                    // Dim the strips outside the frame (all 4 sides)
                    canvas.drawRect(0f, 0f, frameR.left, ch, dimPaint)            // left strip
                    canvas.drawRect(frameR.right, 0f, cw, ch, dimPaint)           // right strip
                    canvas.drawRect(frameR.left, 0f, frameR.right, frameR.top, dimPaint) // top strip
                    canvas.drawRect(frameR.left, frameR.bottom, frameR.right, ch, dimPaint) // bottom strip

                    // White border around the reel crop area
                    canvas.drawRect(frameR, borderPaint)
                    // Corner handles at all 4 corners
                    with(frameR) {
                        canvas.drawLine(left, top, left + cornerLen, top, cornerPaint)
                        canvas.drawLine(left, top, left, top + cornerLen, cornerPaint)
                        canvas.drawLine(right, top, right - cornerLen, top, cornerPaint)
                        canvas.drawLine(right, top, right, top + cornerLen, cornerPaint)
                        canvas.drawLine(left, bottom, left + cornerLen, bottom, cornerPaint)
                        canvas.drawLine(left, bottom, left, bottom - cornerLen, cornerPaint)
                        canvas.drawLine(right, bottom, right - cornerLen, bottom, cornerPaint)
                        canvas.drawLine(right, bottom, right, bottom - cornerLen, cornerPaint)
                    }
                }
            }.apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
                elevation = 4f * resources.displayMetrics.uiDensity
                visibility = View.GONE  // shown in goToStep(TRIM)
                setOnTouchListener(overlayTouchListener)
            }
            mediaContainer.addView(overlay)
            videoFrameOverlay = overlay
            // Only show crop frame on TEXT_OVERLAY (Step 2: Cropping & Editing)
            if (currentStep == MediaStep.TEXT_OVERLAY) {
                overlay.visibility = View.VISIBLE
            } else {
                overlay.visibility = View.GONE
            }
        }


        // Load thumbnail for filters, keeping background purely solid black
        Glide.with(this)
            .asBitmap()
            .load(uri)
            .into(object : com.bumptech.glide.request.target.CustomTarget<android.graphics.Bitmap>() {
                override fun onResourceReady(
                    bitmap: android.graphics.Bitmap,
                    transition: com.bumptech.glide.request.transition.Transition<in android.graphics.Bitmap>?
                ) {
                    val softwareBitmap = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
                        && bitmap.config == android.graphics.Bitmap.Config.HARDWARE) {
                        bitmap.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                    } else bitmap

                    val thumbnail = android.graphics.Bitmap.createScaledBitmap(softwareBitmap, 150, 150, true)
                    mediaThumbnailBitmap = thumbnail
                    (findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rvFilters).adapter as? FilterAdapter)?.updateThumbnail(thumbnail)
                }

                override fun onLoadCleared(placeholder: android.graphics.drawable.Drawable?) {}
            })

        player = ExoPlayer.Builder(this).build()
        playerView.player = player
        player?.repeatMode = Player.REPEAT_MODE_OFF
        player?.setMediaItem(MediaItem.fromUri(uri.toUri()))
        player?.prepare()
        player?.play()
        originalVideoDurationMs = getVideoDuration(uri)

        // Longest clip that can be kept: 1 min for a story, 2:30 for posts and reels.
        videoTrimmerView.setMaxTrimDurationMs(maxClipMs())
        videoTrimmerView.setVideoUri(uri.toUri(), originalVideoDurationMs)
        trimStartMs = 0L
        trimEndMs = minOf(originalVideoDurationMs, maxClipMs())

        videoTrimmerView.setOnScrubChangedListener { ms ->
            player?.seekTo(ms)
        }

        videoTrimmerView.setOnTrimChangedListener { start, end ->
            trimStartMs = start
            trimEndMs = end
            player?.pause()
            player?.seekTo(start)
            progressHandler.removeCallbacksAndMessages(null)
            startProgressLoop()
        }

        player?.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                runOnUiThread {
                    btnPlayPause.setImageResource(
                        if (isPlaying) R.drawable.play_icon else R.drawable.pause_icon
                    )
                }
            }

            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                val vw = videoSize.width.toFloat()
                val vh = videoSize.height.toFloat()
                if (vw <= 0f || vh <= 0f) return
                // Wait for layout so playerView has real dimensions
                playerView.post {
                    val viewW = playerView.width.toFloat()
                    val viewH = playerView.height.toFloat()
                    if (viewW <= 0f || viewH <= 0f) return@post

                    val videoAspect = vw / vh
                    val viewAspect = viewW / viewH

                    // Compute actual displayed video size under RESIZE_MODE_FIT
                    // so pan clamping never reveals black bars even when zoomed in
                    if (videoAspect > viewAspect) {
                        videoContentW = viewW
                        videoContentH = viewW * vh / vw
                    } else {
                        videoContentH = viewH
                        videoContentW = viewH * vw / vh
                    }

                    // Compute scale so the video fits inside the white borders
                    val inset = cropInsetPx
                    val frameW = (viewW - 2 * inset).coerceAtLeast(1f)
                    val frameH = (viewH - 2 * inset).coerceAtLeast(1f)
                    val fitWidthScale = if (videoContentW > 0f) frameW / videoContentW else 1f
                    val fillScale = maxOf(fitWidthScale, if (videoContentH > 0f) frameH / videoContentH else 1f)
                    // Whole video in the frame, nothing cut (Ajay 2026-12-17): a tall video fits the height.
                    val wholeScale = minOf(fitWidthScale, if (videoContentH > 0f) frameH / videoContentH else 1f)

                    minVideoScale = fillScale
                    // Post video: fill the post's frame (crop the overflow, like Instagram).
                    // At 1f it was fitted inside the frame, so the uploaded video had black
                    // bars left and right in the feed (Ajay).
                    // Ajay: every video is uploaded in 9:16 (Post, Video and Story), so it
                    // always fills the 9:16 frame; the overflow is cropped, no black bars.
                    // Clip (Ajay 2026-12-16): the Trim page shows the video in its own size
                    // (no zoom); the adjust page starts as wide as the 9:16 frame.
                    // A Story keeps the user's pinch / drag if the size is reported again.
                    val keepClipPlace = (isClipVideo && currentStep != MediaStep.TRIM || isStory) && cropVideoScale > 0f
                    currentVideoScale = when {
                        keepClipPlace -> cropVideoScale
                        // Story (Ajay 2026-12-17 recording): the WHOLE video shows,
                        // as wide as the 9:16 card, black above / below for a wide video (a
                        // 16:9 video was zoomed to full height and lost its sides). A 9:16
                        // video still fills the card exactly. Pinch in to fill.
                        isStory -> wholeScale
                        !isClipVideo -> fillScale
                        currentStep == MediaStep.TRIM -> 1f
                        else -> wholeScale
                    }
                    videoTransX = if (keepClipPlace) cropVideoTransX else 0f
                    videoTransY = if (keepClipPlace) cropVideoTransY else 0f
                    clampVideoTranslation()
                }
            }
        })
        startProgressLoop()
    }

    private fun startProgressLoop() {
        progressHandler.post(object : Runnable {
            override fun run() {
                val p = player ?: return
                val current = p.currentPosition
                videoTrimmerView.updateProgress(current)
                if (current >= trimEndMs) {
                    p.seekTo(trimStartMs)
                    p.play()
                }
                val startTime = formatTime(player?.currentPosition ?: 0)
                val endTime = formatTime(trimEndMs)
                tvTime.text = "${startTime}min - ${endTime}min"

                logD("Progress Time: ${startTime}sec - ${endTime}sec")
                progressHandler.postDelayed(this, 10)
            }
        })
    }

    private fun getVideoDuration(uriString: String): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(this, uriString.toUri())
            val time = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            time?.toLong() ?: 5000L
        } catch (e: Exception) {
            5000L
        } finally {
            retriever.release()
        }
    }

    private fun setupImage(uri: String) {
        btnMuteUnmute.isVisible = false
        // Show photoEditorView (transparent, for drawing overlay only)
        photoEditorView.visibility = View.VISIBLE
        photoEditorView.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        playerView.visibility = View.GONE
        videoTextureView.visibility = View.GONE
        videoTrimmerView.visibility = View.GONE
        tvTime.visibility = View.GONE

        // Remove any previous main image view from overlay
        val prevMain = overlayContainer.findViewWithTag<View>("main_image")
        if (prevMain != null) overlayContainer.removeView(prevMain)

        Glide.with(this)
            .asBitmap()
            .load(uri)
            .into(object : com.bumptech.glide.request.target.CustomTarget<android.graphics.Bitmap>() {
                override fun onResourceReady(
                    bitmap: android.graphics.Bitmap,
                    transition: com.bumptech.glide.request.transition.Transition<in android.graphics.Bitmap>?
                ) {
                    val softwareBitmap = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O
                        && bitmap.config == android.graphics.Bitmap.Config.HARDWARE) {
                        bitmap.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                    } else bitmap

                    applyGradientBackground(softwareBitmap)
                    // Size the photo against the real 9:16 card, never the full
                    // screen, so it sits in the card from the first frame.
                    if (overlayContainer.width == 0 || overlayContainer.height == 0) {
                        overlayContainer.post { onResourceReady(bitmap, transition) }
                        return
                    }

                    // --- Build draggable image view in overlay ---
                    // Use FULL bitmap dimensions + FIT_CENTER so nothing is ever cropped during
                    // pinch zoom. The initial scale is set programmatically to fill the usable area.
                    val containerW = overlayContainer.width.takeIf { it > 0 }
                        ?: (resources.displayMetrics.widthPixels)
                    val containerH = overlayContainer.height.takeIf { it > 0 }
                        ?: (resources.displayMetrics.heightPixels)

                    // Calculate initial scale for Aspect Fit ratio (entire image visible with gradient background)
                    val scaleW = containerW.toFloat() / bitmap.width
                    val scaleH = containerH.toFloat() / bitmap.height
                    val initialViewScale = minOf(scaleW, scaleH)

                    val iv = androidx.appcompat.widget.AppCompatImageView(this@ImageVideoConverter).apply {
                        tag = "main_image"
                        setImageBitmap(softwareBitmap)
                        // FIT_CENTER with Aspect Fit scale ensures full image visibility + zoom support
                        scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                        layoutParams = FrameLayout.LayoutParams(bitmap.width, bitmap.height).apply {
                            gravity = android.view.Gravity.CENTER
                        }
                        scaleX = initialViewScale
                        scaleY = initialViewScale
                    }
                    overlayContainer.addView(iv)
                    bringEditingControlsToFront()
                    // Attach smooth gestures
                    attachGesturesToView(iv, isText = false)
                    
                    // --- Update filters with thumbnail ---
                    val thumbnail = android.graphics.Bitmap.createScaledBitmap(softwareBitmap, 150, 150, true)
                    mediaThumbnailBitmap = thumbnail
                    (findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rvFilters).adapter as? FilterAdapter)?.updateThumbnail(thumbnail)
                }

                override fun onLoadCleared(placeholder: android.graphics.drawable.Drawable?) {
                    val prev = overlayContainer.findViewWithTag<View>("main_image")
                    if (prev != null) overlayContainer.removeView(prev)
                }
            })
    }

    private fun checkVolume(exoPlayer: ExoPlayer, muteVolumeButton: ImageView) {
        val isCurrentlyMuted = exoPlayer.volume == 0f
        if (isCurrentlyMuted) {
            exoPlayer.volume = 1f
            wasMutedBeforeBackground = false
            muteVolumeButton.setImageResource(R.drawable.volume_mute)
        } else {
            exoPlayer.volume = 0f
            wasMutedBeforeBackground = true
            muteVolumeButton.setImageResource(R.drawable.volume_unmute)
        }
    }

    private fun setupEditor() {
        btnText.setOnClickListener {
            editingTextView = null
            showFullscreenTextDialog()
        }
        toolText.setOnClickListener {
            editingTextView = null
            showFullscreenTextDialog()
        }

        btnSticker.setOnClickListener {
            val stickerSheet = StickerPickerBottomSheet()
            stickerSheet.onStickerSelected = { stickerText -> addStickerOverlay(stickerText) }
            stickerSheet.show(supportFragmentManager, "StickerPicker")
        }
        toolSticker.setOnClickListener {
            val stickerSheet = StickerPickerBottomSheet()
            stickerSheet.onStickerSelected = { stickerText -> addStickerOverlay(stickerText) }
            stickerSheet.show(supportFragmentManager, "StickerPicker")
        }

        btnMusic.setOnClickListener {
            val musicSheet = MusicPickerBottomSheet()
            musicSheet.onMusicSelected = { musicName, streamUrl ->
                customMusicUrl = streamUrl
                Toast.makeText(this, "Playing: $musicName", Toast.LENGTH_SHORT).show()
                addTextOverlay("🎵 $musicName", Color.WHITE, Typeface.DEFAULT_BOLD, Gravity.CENTER)
                
                try {
                    statusMediaPlayer?.release()
                    statusMediaPlayer = MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .build()
                        )
                        setDataSource(streamUrl)
                        prepareAsync()
                        setOnPreparedListener { it.start() }
                        setOnErrorListener { _, _, _ ->
                            Toast.makeText(this@ImageVideoConverter, "Failed to stream audio", Toast.LENGTH_SHORT).show()
                            true
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            musicSheet.show(supportFragmentManager, "MusicPicker")
        }
        toolMusic.setOnClickListener {
            val musicSheet = MusicPickerBottomSheet()
            musicSheet.onMusicSelected = { musicName, streamUrl ->
                customMusicUrl = streamUrl
                Toast.makeText(this, "Playing: $musicName", Toast.LENGTH_SHORT).show()
                addTextOverlay("🎵 $musicName", Color.WHITE, Typeface.DEFAULT_BOLD, Gravity.CENTER)
                // Clip (Ajay 2026-12-16): the right-side tools work exactly as before; the
                // top "Add audio" pill also shows the picked song's name.
                if (isClipVideo || isStory) {
                    findViewById<TextView>(R.id.tvClipMusicPillName)?.apply {
                        text = musicName
                        isSelected = true
                    }
                }
                try {
                    statusMediaPlayer?.release()
                    statusMediaPlayer = MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .build()
                        )
                        setDataSource(streamUrl)
                        prepareAsync()
                        setOnPreparedListener { it.start() }
                        setOnErrorListener { _, _, _ ->
                            Toast.makeText(this@ImageVideoConverter, "Failed to stream audio", Toast.LENGTH_SHORT).show()
                            true
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            musicSheet.show(supportFragmentManager, "MusicPicker")
        }

        tvShare.setOnClickListener {
            rotationTooltip.visibility = View.GONE
            rotationClose.visibility = View.GONE
            if (isVideoMedia) {
                if (tryFinishWithBackgroundExport()) return@setOnClickListener
                if (!isRecording && !recordingTriggered) startRecordingWithTrimRange()
            } else {
                saveFinalImage()
            }
        }

        setupFilters()
        setupStoryTools()
    }

    // ───────────── Instagram-style story tools ─────────────

    private fun setupStoryTools() {
        // Effects: Instagram's effects tray. Here it opens the colour filters.
        findViewById<View>(R.id.toolEffects).setOnClickListener {
            rvFilters.isVisible = !rvFilters.isVisible
            if (rvFilters.isVisible) rvFilters.bringToFront()
        }
        findViewById<View>(R.id.toolLabelAi).setOnClickListener { toggleAiLabel() }
        findViewById<View>(R.id.toolMute).setOnClickListener { toggleMute() }
        findViewById<View>(R.id.toolMention).setOnClickListener { showMentionDialog() }
        findViewById<View>(R.id.toolDraw).setOnClickListener { startDrawing() }
        findViewById<View>(R.id.toolSave).setOnClickListener { saveStoryToGallery() }
        findViewById<View>(R.id.toolMoreMenu).setOnClickListener { showMoreToolsMenu() }

        // Only the six tools from the design, labels always on.
        setMoreToolsOpen(true)

        // Keep the speaker button (bottom right of a video) and the rail in sync.
        btnMuteUnmute.setOnClickListener { toggleMute() }

        // Bottom share bar (stories only).
        findViewById<View>(R.id.btnYourStory).setOnClickListener { shareStoryNow() }
        findViewById<View>(R.id.btnStoryArrow).setOnClickListener { showShareSheet() }
        findViewById<View>(R.id.btnCloseFriends).setOnClickListener { closeFriendsNotReady() }
        loadMyAvatar(findViewById(R.id.ivYourStoryAvatar))

        // Caption: "Done" on the keyboard just closes it.
        findViewById<EditText>(R.id.etStoryCaption).setOnEditorActionListener { v, _, _ ->
            v.clearFocus()
            hideKeyboard(v)
            true
        }

        // Draw controls
        findViewById<View>(R.id.btnDrawUndo).setOnClickListener { drawView?.undo() }
        findViewById<View>(R.id.btnDrawDone).setOnClickListener { stopDrawing() }
        buildDrawColors()
    }

    private val railTools = intArrayOf(
        R.id.toolText, R.id.toolSticker, R.id.toolMusic, R.id.toolEffects, R.id.toolLabelAi,
        R.id.toolMute, R.id.toolMention, R.id.toolDraw, R.id.toolSave, R.id.toolMoreMenu
    )
    private val railLabels = intArrayOf(
        R.id.toolTextLabel, R.id.toolStickerLabel, R.id.toolMusicLabel, R.id.toolEffectsLabel,
        R.id.toolLabelAiLabel, R.id.toolMuteLabel, R.id.toolMentionLabel, R.id.toolDrawLabel,
        R.id.toolSaveLabel, R.id.toolMoreMenuLabel
    )

    /**
     * Ajay (2026-12-06): the rail shows only Text, Stickers, Music, Effects, Draw and Save,
     * always with their labels. Label AI, Mute volume, Mention, More and the chevron are gone
     * (a video's mute is still on the speaker button).
     */
    private val keptTools = intArrayOf(
        R.id.toolText, R.id.toolSticker, R.id.toolMusic, R.id.toolEffects, R.id.toolDraw, R.id.toolSave
    )
    private val keptLabels = intArrayOf(
        R.id.toolTextLabel, R.id.toolStickerLabel, R.id.toolMusicLabel, R.id.toolEffectsLabel,
        R.id.toolDrawLabel, R.id.toolSaveLabel
    )

    @Suppress("UNUSED_PARAMETER")
    private fun setMoreToolsOpen(open: Boolean) {
        moreToolsOpen = true
        railTools.forEach { id -> findViewById<View>(id)?.isVisible = id in keptTools }
        railLabels.forEach { id -> findViewById<View>(id)?.isVisible = id in keptLabels }
        findViewById<View>(R.id.toolMore)?.isVisible = false
    }

    private fun loadMyAvatar(into: ImageView?, circle: Boolean = false) {
        into ?: return
        try {
            val payload = com.app.hihlo.preferences.Preferences
                .getCustomModelPreference<com.app.hihlo.ui.signUpToHome.LoginResponse>(
                    this, com.app.hihlo.preferences.LOGIN_DATA
                )?.payload
            var req = Glide.with(this)
                .load(payload?.profileImage)
                .placeholder(R.drawable.profile_placeholder)
                .error(R.drawable.profile_placeholder)
            if (circle) req = req.circleCrop()
            req.into(into)
        } catch (e: Exception) {
            Log.w("ImageVideoConverter", "avatar load failed", e)
        }
    }

    private fun maxClipMs(): Long = if (isStory) STORY_MAX_CLIP_MS else POST_MAX_CLIP_MS

    /**
     * Clip pages (Ajay 2026-12-16): the 9:16 card sits under the top row (Back + Add audio) and
     * above Next, with square corners, the same size on Trim and adjust so the video keeps its
     * place between the two pages.
     */
    private fun applyClipFrame() {
        val d = resources.displayMetrics.uiDensity
        // Ajay 2026-12-17 (screenshots): very slight curve on all 4 corners, the same rounded
        // black card as Story, on the grey page.
        mediaContainer.outlineProvider = storyFrameOutline
        overlayContainer.outlineProvider = storyFrameOutline
        mediaContainer.setBackgroundResource(R.drawable.bg_story_frame)
        // Ajay 2026-12-17: the card used to sit between the top row and
        // Next, so on a tall phone it was height-limited and NARROWER than the screen, with
        // black gaps at both sides. Now it is the Story card: full screen width, exactly 9:16
        // (StoryCardLayout, placed by matchStoryViewerCardPosition); Back / Add audio and Next
        // float over it like on the Story pages.
        matchStoryViewerCardPosition()
        // The tool rail stays under the Back / Add audio row (the card now starts higher).
        (llTopTools.layoutParams as? ConstraintLayout.LayoutParams)?.let { lp ->
            lp.topToTop = ConstraintLayout.LayoutParams.UNSET
            lp.topToBottom = R.id.topActionBarBg
            lp.topMargin = (4 * d).toInt()
            llTopTools.layoutParams = lp
        }
        // Back sits in the top row, left, like the Post editor.
        (ivBack.layoutParams as? ConstraintLayout.LayoutParams)?.let { lp ->
            lp.topToTop = R.id.topActionBarBg
            lp.bottomToBottom = R.id.topActionBarBg
            lp.topMargin = 0
            lp.marginStart = (6 * d).toInt()
            ivBack.layoutParams = lp
        }
        findViewById<View>(R.id.clipMusicPill)?.setOnClickListener { toolMusic.performClick() }
    }

    /**
     * Story Trim + edit pages (Ajay video 2026-12-17: "cross ka button niche ho gaya hai"):
     * X / Back and the Text, Stickers, Music... rail used to hang from the TOP OF THE CARD
     * (card top = status bar + 10dp, then 18sdp / 12sdp more), so they sat about 20dp lower
     * than the X on the New Story page and the Back on the caption page. Now both sit in the
     * top row right under the status bar (topActionBarBg, placed by the status-bar inset), the
     * same row as every other upload page, on every phone. The first rail button (Text) is
     * centred on the same line as Back. The card itself does not move.
     */
    private fun placeStoryTopRow() {
        // Ajay 2026-12-17: after PR 212 the row sat a little too high; about 1% of the
        // screen height lower, same on every phone.
        val drop = Math.round(resources.displayMetrics.heightPixels * 0.01f)
        val rowH = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._43sdp)
        val btnH = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._34sdp)
        (ivBack.layoutParams as? ConstraintLayout.LayoutParams)?.let { lp ->
            if (lp.topToTop == R.id.topActionBarBg && lp.bottomToBottom == ConstraintLayout.LayoutParams.UNSET && lp.topMargin == maxOf(0, (rowH - ivBack.layoutParams.height) / 2) + drop) return@let
            lp.topToTop = R.id.topActionBarBg
            lp.topToBottom = ConstraintLayout.LayoutParams.UNSET
            lp.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
            lp.topMargin = maxOf(0, (rowH - ivBack.layoutParams.height) / 2) + drop
            ivBack.layoutParams = lp
        }
        (llTopTools.layoutParams as? ConstraintLayout.LayoutParams)?.let { lp ->
            val m = maxOf(0, (rowH - btnH) / 2) + drop
            if (lp.topToTop == R.id.topActionBarBg && lp.topMargin == m) return@let
            lp.topToTop = R.id.topActionBarBg
            lp.topToBottom = ConstraintLayout.LayoutParams.UNSET
            lp.topMargin = m
            llTopTools.layoutParams = lp
        }
    }

    /** Post editor's Back: plain white arrow (back_button_pink_small), no extra circle. */
    private fun styleClipBack() {
        ivBack.setPadding(0, 0, 0, 0)
        ivBack.scaleType = ImageView.ScaleType.CENTER
        ivBack.background = null
        ivBack.setImageResource(R.drawable.back_button_pink_small)
    }

    /** Ratio code (PostRatio) picked on the post video ratio page. */
    private var postRatioCode = com.app.hihlo.utils.PostRatio.PORTRAIT_4_5

    /**
     * Post video ratio page (Ajay, 2026-12-07): trimmer -> ratio page -> caption, like
     * photos. The card starts at the ratio closest to the video's own shape, and the
     * same 6 chips as the photo editor (16:9, 4:3, 1:1, 4:5, 3:4, 5:7) change it. The
     * video fills the card (no black bars) and the export is cut to the card, so the
     * post is uploaded in the picked ratio; that ratio is sent as postHeightSize and
     * the feed shows the post in it.
     */
    private fun applyPostVideoFrame(uri: String) {
        val retriever = MediaMetadataRetriever()
        val aspect = try {
            retriever.setDataSource(this, uri.toUri())
            val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toFloatOrNull() ?: 0f
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toFloatOrNull() ?: 0f
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (w <= 0f || h <= 0f) 0f
            else if (rotation == 90 || rotation == 270) h / w else w / h
        } catch (e: Exception) {
            0f
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
        // Square corners like the photo ratio page, so the card is exactly what is uploaded.
        mediaContainer.outlineProvider = android.view.ViewOutlineProvider.BOUNDS
        overlayContainer.outlineProvider = android.view.ViewOutlineProvider.BOUNDS
        postRatioCode = com.app.hihlo.utils.PostRatio.closestTo(aspect)
        Log.d("ImageVideoConverter", "Post video aspect $aspect -> ratio code $postRatioCode")
        applyPostRatioFrame(postRatioCode, refit = false)
        setupPostRatioChips()
    }

    /** Shapes the editor card to [code] and saves it as the post's ratio. */
    private fun applyPostRatioFrame(code: Int, refit: Boolean) {
        com.app.hihlo.preferences.UserPreference.selectedCropRatio = code
        val d = resources.displayMetrics.uiDensity
        (mediaContainer.layoutParams as? ConstraintLayout.LayoutParams)?.let { lp ->
            lp.dimensionRatio = com.app.hihlo.utils.PostRatio.ratioText(code)
            // The card sits between the top bar and the ratio chips.
            lp.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
            lp.bottomToTop = R.id.postRatioRow
            lp.bottomMargin = (12 * d).toInt()
            // A wide card sits a bit lower, a tall one at the top (like Instagram).
            lp.verticalBias = if (com.app.hihlo.utils.PostRatio.aspect(code) >= 1f) 0.3f else 0f
            mediaContainer.layoutParams = lp
        }
        if (refit) {
            // Fill the new card once it has its new size.
            mediaContainer.post { playerView.post { refitPostVideoToCard() } }
        }
    }

    /** After a ratio change: the video fills the new card again, centred. */
    private fun refitPostVideoToCard() {
        val size = player?.videoSize ?: return
        val vw = size.width.toFloat()
        val vh = size.height.toFloat()
        val viewW = playerView.width.toFloat()
        val viewH = playerView.height.toFloat()
        if (vw <= 0f || vh <= 0f || viewW <= 0f || viewH <= 0f) return
        // Displayed size under RESIZE_MODE_FIT (same as onVideoSizeChanged).
        if (vw / vh > viewW / viewH) {
            videoContentW = viewW
            videoContentH = viewW * vh / vw
        } else {
            videoContentH = viewH
            videoContentW = viewH * vw / vh
        }
        val inset = cropInsetPx
        val frameW = (viewW - 2 * inset).coerceAtLeast(1f)
        val frameH = (viewH - 2 * inset).coerceAtLeast(1f)
        val fillScale = maxOf(frameW / videoContentW, frameH / videoContentH)
        minVideoScale = fillScale
        currentVideoScale = fillScale
        videoTransX = 0f
        videoTransY = 0f
        cropVideoScale = currentVideoScale
        cropVideoTransX = 0f
        cropVideoTransY = 0f
        clampVideoTranslation()
        videoFrameOverlay?.invalidate()
    }

    /** The 6 ratio chips under the card, built like the photo editor's (bg_post_ratio_chip). */
    private fun setupPostRatioChips() {
        val row = findViewById<LinearLayout>(R.id.postRatioRow) ?: return
        row.removeAllViews()
        val d = resources.displayMetrics.uiDensity
        fun px(v: Int) = (v * d).toInt()
        // Small box drawn in each chip, in dp (same sizes as fragment_add_reel.xml).
        val boxes = mapOf(
            com.app.hihlo.utils.PostRatio.WIDE_16_9 to (16 to 9),
            com.app.hihlo.utils.PostRatio.LANDSCAPE_4_3 to (14 to 11),
            com.app.hihlo.utils.PostRatio.SQUARE to (12 to 12),
            com.app.hihlo.utils.PostRatio.PORTRAIT_4_5 to (11 to 14),
            com.app.hihlo.utils.PostRatio.PORTRAIT_3_4 to (11 to 14),
            com.app.hihlo.utils.PostRatio.PORTRAIT_5_7 to (10 to 14)
        )
        val codes = com.app.hihlo.utils.PostRatio.ALL
        codes.forEachIndexed { index, code ->
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER
                setBackgroundResource(R.drawable.bg_post_ratio_chip)
                isClickable = true
                isFocusable = true
                tag = code
                isSelected = code == postRatioCode
            }
            val (bw, bh) = boxes[code] ?: (12 to 12)
            val boxHolder = FrameLayout(this)
            boxHolder.addView(
                View(this).apply { setBackgroundResource(R.drawable.bg_post_ratio_box) },
                FrameLayout.LayoutParams(px(bw), px(bh), android.view.Gravity.CENTER)
            )
            chip.addView(boxHolder, LinearLayout.LayoutParams(px(20), px(16)))
            chip.addView(TextView(this).apply {
                text = com.app.hihlo.utils.PostRatio.ratioText(code)
                setTextColor(Color.WHITE)
                textSize = 14f
                includeFontPadding = false
                typeface = androidx.core.content.res.ResourcesCompat.getFont(this@ImageVideoConverter, R.font.app_font_semibold)
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = px(2) })
            chip.setOnClickListener {
                if (code == postRatioCode) return@setOnClickListener
                postRatioCode = code
                for (i in 0 until row.childCount) {
                    row.getChildAt(i).isSelected = row.getChildAt(i).tag == code
                }
                applyPostRatioFrame(code, refit = true)
            }
            row.addView(chip, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                if (index < codes.size - 1) marginEnd = px(6)
            })
        }
        row.isVisible = currentStep == MediaStep.TEXT_OVERLAY
        row.bringToFront()
    }

    /**
     * Story editor: put the 9:16 card exactly where the story viewer shows it
     * (PlayStatusActivity storyFrame: see StoryCardLayout for the gaps above
     * and below), so a story sits in the same place while adding it and while
     * watching it.
     */
    private var storyNavBarInset = 0
    private var storyStatusBarInset = 0

    /**
     * Full screen width, exactly 9:16, at the same top as the viewer (StoryCardLayout.compute).
     * The card used to be squeezed between fixed gaps, which made it narrower than the
     * screen (side margins) on many phones; the captured photo / video then had the
     * size of that narrower card too.
     */
    private fun matchStoryViewerCardPosition() {
        if (!::mediaContainer.isInitialized) return
        val root = findViewById<View>(R.id.rootLayout) ?: return
        if (root.width <= 0 || root.height <= 0) return
        val f = com.app.hihlo.utils.StoryCardLayout.compute(
            root.width, root.height, storyStatusBarInset, storyNavBarInset, resources.displayMetrics.uiDensity
        )
        // Story + Clip edit page (Ajay 2026-12-18: "add audio button frame ke upar, next button
        // humesha frame ke niche, kuch bhi overlap na ho"): top to bottom on the grey page =
        // Back / Add audio row, the 9:16 card right under it, then Next under the card, then
        // the nav bar. All from this phone's real size. The card is full screen width
        // whenever that fits; on a phone too short for it the card keeps exactly 9:16 and
        // gets a little smaller (centred), so the row and Next never sit on it.
        val editRowBottom = storyStatusBarInset + resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._43sdp)
        val editW: Int
        val editH: Int
        run {
            val d = resources.displayMetrics.uiDensity
            val nextH = editNextButton()?.height?.takeIf { it > 0 } ?: Math.round(48 * d)
            val room = root.height - storyNavBarInset - editRowBottom -
                Math.round(EDIT_NEXT_GAP_DP * d) - nextH - Math.round(EDIT_NEXT_BOTTOM_DP * d)
            if (room in 1 until f.height) {
                editH = room
                editW = Math.round(room * 9f / 16f).coerceAtMost(f.width)
            } else {
                editH = f.height
                editW = f.width
            }
        }
        val top = editRowBottom
        // Trim page = the Post trim page (Ajay 2026-12-18: "trim page teeno me same", and
        // "trimmer humesha frame ke niche, koi bhi device"): full-width 5:7 box starting under
        // the X row, the whole trimmer below it, then Next. On a phone too short for 5:7 the
        // box keeps the full width and gets shorter, so box, trimmer and Next never overlap.
        // All from this phone's real size. Whole video in it (trim step: scale 1 = fit).
        // The edit step goes back to the 9:16 card.
        val onTrim = currentStep == MediaStep.TRIM && isVideoMedia
        val cardTop = if (onTrim) {
            val drop = Math.round(resources.displayMetrics.heightPixels * 0.01f)
            storyStatusBarInset + drop + resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._43sdp) +
                Math.round(6 * resources.displayMetrics.uiDensity)
        } else top
        val h = if (onTrim) {
            val d = resources.displayMetrics.uiDensity
            val nextH = (if (::btnNextEdit.isInitialized) btnNextEdit.height else 0)
                .takeIf { it > 0 } ?: Math.round(48 * d)
            val trimH = videoTrimmerView.layoutParams?.height?.takeIf { it > 0 }
                ?: resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._103sdp)
            // Stacked under the box exactly like the Post trim page: 8dp, trimmer, 10sdp, Next,
            // 10dp, nav bar.
            val below = Math.round(8 * d) + trimH +
                resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._10sdp) + nextH + Math.round(10 * d)
            minOf(Math.round(f.width * 7f / 5f), root.height - storyNavBarInset - cardTop - below).coerceAtLeast(1)
        } else editH
        val w = if (onTrim) f.width else editW
        (mediaContainer.layoutParams as? ConstraintLayout.LayoutParams)?.let { lp ->
            if (lp.width == w && lp.height == h && lp.topMargin == cardTop &&
                lp.topToTop == ConstraintLayout.LayoutParams.PARENT_ID &&
                lp.bottomToTop == ConstraintLayout.LayoutParams.UNSET
            ) return
            lp.dimensionRatio = null
            lp.width = w
            lp.height = h
            lp.topToBottom = ConstraintLayout.LayoutParams.UNSET
            lp.topToTop = ConstraintLayout.LayoutParams.PARENT_ID
            lp.bottomToBottom = ConstraintLayout.LayoutParams.UNSET
            // Top only (no chain to the trimmer below it).
            lp.bottomToTop = ConstraintLayout.LayoutParams.UNSET
            lp.topMargin = cardTop
            lp.bottomMargin = 0
            mediaContainer.layoutParams = lp
        }
    }

    /**
     * Every video (post, reel, story): the trimmer (Total / Selected / Max row,
     * time bubbles and the frame strip) runs full width right above Next, as in
     * the design. It is anchored to Next, which already sits above the
     * navigation bar, so it is on screen from the first open.
     */
    /** Story/Clip trim: Next right under the trimmer (like Post); otherwise at the bottom. */
    private fun placeNextUnderTrimmer(under: Boolean) {
        if (!::btnNextEdit.isInitialized) return
        val lp = btnNextEdit.layoutParams as? ConstraintLayout.LayoutParams ?: return
        val unset = ConstraintLayout.LayoutParams.UNSET
        if (under) {
            if (lp.topToBottom == R.id.videoTrimmerView && lp.bottomToBottom == unset) return
            lp.bottomToBottom = unset
            lp.topToBottom = R.id.videoTrimmerView
            lp.topMargin = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._10sdp)
        } else {
            if (lp.topToBottom == unset && lp.bottomToBottom == ConstraintLayout.LayoutParams.PARENT_ID) return
            lp.topToBottom = unset
            lp.topMargin = 0
            lp.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
        }
        btnNextEdit.layoutParams = lp
    }

    /** The Next button of the edit page: btnNextEdit for a video, btnNext for a photo. */
    private fun editNextButton(): View? = when {
        isVideoMedia && ::btnNextEdit.isInitialized -> btnNextEdit
        !isVideoMedia && ::btnNext.isInitialized -> btnNext
        else -> null
    }

    /**
     * Story + Clip edit page (Ajay 2026-12-18): Next ALWAYS right under the card, never on
     * it, on every phone (the card is sized so it fits, see matchStoryViewerCardPosition).
     */
    private fun placeNextUnderCard() {
        val next = editNextButton() ?: return
        val lp = next.layoutParams as? ConstraintLayout.LayoutParams ?: return
        val unset = ConstraintLayout.LayoutParams.UNSET
        val m = Math.round(EDIT_NEXT_GAP_DP * resources.displayMetrics.uiDensity)
        if (lp.topToBottom == R.id.mediaContainer && lp.bottomToBottom == unset && lp.topMargin == m) return
        lp.bottomToBottom = unset
        lp.bottomToTop = unset
        lp.topToBottom = R.id.mediaContainer
        lp.topMargin = m
        next.layoutParams = lp
    }

    /**
     * Story + Clip edit page (Ajay 2026-12-18): Back left and the Add audio pill in the
     * middle, both in the top row on the grey ABOVE the card; the Text, Stickers, Music...
     * rail starts under that row (top right of the card). Same on Story and Clip.
     */
    private fun placeEditTopRow() {
        val d = resources.displayMetrics.uiDensity
        (ivBack.layoutParams as? ConstraintLayout.LayoutParams)?.let { lp ->
            val unset = ConstraintLayout.LayoutParams.UNSET
            val ms = (6 * d).toInt()
            if (lp.topToTop == R.id.topActionBarBg && lp.bottomToBottom == R.id.topActionBarBg &&
                lp.topMargin == 0 && lp.marginStart == ms
            ) return@let
            lp.topToTop = R.id.topActionBarBg
            lp.topToBottom = unset
            lp.bottomToBottom = R.id.topActionBarBg
            lp.topMargin = 0
            lp.marginStart = ms
            ivBack.layoutParams = lp
        }
        (llTopTools.layoutParams as? ConstraintLayout.LayoutParams)?.let { lp ->
            val m = (4 * d).toInt()
            if (lp.topToBottom == R.id.topActionBarBg && lp.topMargin == m &&
                lp.endToEnd == R.id.mediaContainer
            ) return@let
            // Right edge of the card (same as the screen edge when the card is full width).
            lp.endToEnd = R.id.mediaContainer
            lp.topToTop = ConstraintLayout.LayoutParams.UNSET
            lp.topToBottom = R.id.topActionBarBg
            lp.topMargin = m
            llTopTools.layoutParams = lp
        }
        findViewById<View>(R.id.clipMusicPill)?.let { pill ->
            pill.isVisible = true
            pill.setOnClickListener { toolMusic.performClick() }
            pill.bringToFront()
        }
        placeNextUnderCard()
        // Mute inside the card, bottom right (like the trim page), so it can never reach
        // the rail or Next on a short phone.
        if (isVideoMedia) placeMuteAboveTrimmer(true)
    }

    /** Story/Clip trim: the mute button sits inside the card, at its bottom-right. */
    private fun placeMuteAboveTrimmer(inCard: Boolean) {
        val mute = findViewById<View>(R.id.btnMuteUnmute) ?: return
        val lp = mute.layoutParams as? ConstraintLayout.LayoutParams ?: return
        val unset = ConstraintLayout.LayoutParams.UNSET
        if (inCard) {
            lp.bottomToTop = unset
            lp.bottomToBottom = R.id.mediaContainer
            lp.bottomMargin = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._8sdp)
        } else {
            lp.bottomToTop = unset
            lp.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
            lp.bottomMargin = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._206sdp)
        }
        mute.layoutParams = lp
    }

    private fun placeTrimBar() {
        val d = resources.displayMetrics.uiDensity
        val unset = ConstraintLayout.LayoutParams.UNSET
        (videoTrimmerView.layoutParams as? ConstraintLayout.LayoutParams)?.let { lp ->
            lp.startToStart = ConstraintLayout.LayoutParams.PARENT_ID
            lp.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
            lp.marginStart = (20 * d).toInt()
            lp.marginEnd = (20 * d).toInt()
            lp.endToStart = unset
            lp.topToTop = unset
            lp.topToBottom = unset
            val stacked = (isStory || isClipVideo) && currentStep == MediaStep.TRIM
            if (stacked) {
                // Same as the Post trim page: box, then the whole trimmer 8dp under it, then
                // Next 10sdp under the trimmer (right), on every phone.
                val m = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._15sdp)
                lp.marginStart = m
                lp.marginEnd = m
                lp.bottomToBottom = unset
                lp.bottomToTop = unset
                lp.bottomMargin = 0
                lp.topToBottom = R.id.mediaContainer
                lp.topMargin = (8 * d).toInt()
            } else {
                lp.topMargin = 0
                lp.bottomToBottom = unset
                lp.bottomToTop = R.id.btnNextEdit
                lp.bottomMargin = TRIM_ABOVE_NEXT_DP.let { (it * d).toInt() }
            }
            videoTrimmerView.layoutParams = lp
            placeNextUnderTrimmer(stacked)
            placeMuteAboveTrimmer(stacked)
        }
    }

    /**
     * Stories use only Next (like posts): Next opens the caption page, then
     * Upload. The Your story / Close Friends bar and the in-card caption are
     * kept hidden.
     */
    private fun updateStoryShareBar() {
        findViewById<View>(R.id.storyShareBar)?.isVisible = false
        findViewById<View>(R.id.etStoryCaption)?.isVisible = false
    }

    private fun storyCaption(): String =
        findViewById<EditText>(R.id.etStoryCaption)?.text?.toString()?.trim().orEmpty()

    /** "Your story" / Share: share straight away, like Instagram (no caption page). */
    private fun shareStoryNow() {
        if (isRecording || recordingTriggered) return
        rotationTooltip.visibility = View.GONE
        rotationClose.visibility = View.GONE
        if (drawView?.drawingEnabled == true) stopDrawing()
        findViewById<View>(R.id.etStoryCaption)?.let { hideKeyboard(it) }
        cropVideoScale = currentVideoScale
        cropVideoTransX = videoTransX
        cropVideoTransY = videoTransY
        headlineCaption = storyCaption()
        if (isVideoMedia) onNextFromCropAndEdit() else saveFinalImage()
    }

    private fun closeFriendsNotReady() {
        Toast.makeText(
            this,
            "Close Friends needs a server update first. Your story will go to everyone.",
            Toast.LENGTH_SHORT
        ).show()
    }

    /** Instagram "Share" sheet (the arrow): Your story, Close Friends, Message, Custom list. */
    private fun showShareSheet() {
        val sheet = com.google.android.material.bottomsheet.BottomSheetDialog(this)
        // Ajay 2026-12-14: sheet colour runs down behind the phone's nav buttons (no gap).
        com.app.hihlo.utils.SheetChrome.flushToBottom(sheet)
        val v = layoutInflater.inflate(R.layout.dialog_story_share, null)
        sheet.setContentView(v)
        sheet.window?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            ?.setBackgroundColor(Color.TRANSPARENT)
        sheet.behavior.state = com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true

        v.findViewById<ImageView>(R.id.ivSharePreview).setImageBitmap(storyPreviewBitmap())
        loadMyAvatar(v.findViewById(R.id.rowYourStoryIcon), circle = true)
        v.findViewById<RadioButton>(R.id.rbYourStory).isChecked = true
        v.findViewById<RadioButton>(R.id.rbCloseFriends).isChecked = false

        v.findViewById<View>(R.id.rowYourStory).setOnClickListener {
            v.findViewById<RadioButton>(R.id.rbYourStory).isChecked = true
        }
        v.findViewById<View>(R.id.tvSharingOptions).setOnClickListener {
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Sharing options")
                .setMessage(
                    "Your story is visible to everyone who can see your profile for 24 hours.\n\n" +
                        "Hiding it from people and allowing replies or reshares need a server update first."
                )
                .setPositiveButton("OK", null)
                .show()
        }
        v.findViewById<View>(R.id.rowCloseFriends).setOnClickListener { closeFriendsNotReady() }
        v.findViewById<View>(R.id.rowMessage).setOnClickListener {
            sheet.dismiss()
            sendStoryAsMessage()
        }
        v.findViewById<View>(R.id.rowCustomList).setOnClickListener {
            Toast.makeText(
                this,
                "Custom lists and highlights need a server update first.",
                Toast.LENGTH_SHORT
            ).show()
        }
        v.findViewById<View>(R.id.btnShareStory).setOnClickListener {
            sheet.dismiss()
            shareStoryNow()
        }
        sheet.show()
    }

    /** Small picture of the story (media + text + stickers) for the share sheet. */
    private fun storyPreviewBitmap(): Bitmap? = try {
        val w = mediaContainer.width
        val h = mediaContainer.height
        if (w <= 0 || h <= 0) null else {
            val scale = 0.4f
            val bmp = Bitmap.createBitmap((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.scale(scale, scale)
            c.drawColor(Color.BLACK)
            if (isVideoMedia) {
                (playerView.videoSurfaceView as? TextureView)?.bitmap?.let { frame ->
                    c.save()
                    c.translate(playerView.translationX + (1 - playerView.scaleX) * w / 2f,
                        playerView.translationY + (1 - playerView.scaleY) * h / 2f)
                    c.scale(playerView.scaleX, playerView.scaleY)
                    val tv = playerView.videoSurfaceView!!
                    c.drawBitmap(frame, null, android.graphics.RectF(
                        tv.left.toFloat(), tv.top.toFloat(), tv.right.toFloat(), tv.bottom.toFloat()), null)
                    c.restore()
                }
            } else {
                findViewById<View>(R.id.bgView)?.draw(c)
            }
            overlayContainer.draw(c)
            bmp
        }
    } catch (e: Exception) {
        Log.w("ImageVideoConverter", "preview failed", e)
        null
    }

    /**
     * "Message": the app's chat has no API for sending a story yet, so this
     * hands the photo / video to Android's share sheet (WhatsApp etc.).
     */
    private fun sendStoryAsMessage() {
        lifecycleScope.launch {
            try {
                val file: File = if (isVideoMedia) {
                    val src = originalVideoUri ?: return@launch
                    withContext(Dispatchers.IO) { MediaUtils.uriToFile(src, this@ImageVideoConverter) }
                } else {
                    val bmp = captureStoryCard() ?: return@launch
                    withContext(Dispatchers.IO) {
                        File(cacheDir, "HiHlo_share_${System.currentTimeMillis()}.jpg").also { f ->
                            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                            bmp.recycle()
                        }
                    }
                }
                val uri = FileProvider.getUriForFile(
                    this@ImageVideoConverter, "$packageName.provider", file
                )
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = if (isVideoMedia) "video/*" else "image/*"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    storyCaption().takeIf { it.isNotEmpty() }?.let { putExtra(Intent.EXTRA_TEXT, it) }
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(send, "Send to"))
            } catch (e: Exception) {
                Log.e("ImageVideoConverter", "send failed", e)
                Toast.makeText(this@ImageVideoConverter, "Couldn't open sharing", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** Mute volume: silences the video's sound (and music) here and in the upload. */
    private fun toggleMute() {
        audioMuted = !audioMuted
        player?.volume = if (audioMuted) 0f else 1f
        statusMediaPlayer?.setVolume(if (audioMuted) 0f else 1f, if (audioMuted) 0f else 1f)
        wasMutedBeforeBackground = audioMuted
        btnMuteUnmute.setImageResource(if (audioMuted) R.drawable.volume_unmute else R.drawable.volume_mute)
        findViewById<ImageView>(R.id.toolMuteIcon)?.setImageResource(
            if (audioMuted) R.drawable.ic_tool_volume_off else R.drawable.ic_tool_volume_on
        )
        findViewById<TextView>(R.id.toolMuteLabel)?.text = if (audioMuted) "Unmute volume" else "Mute volume"
        if (!isVideoMedia && customMusicUrl == null) {
            Toast.makeText(this, if (audioMuted) "Muted" else "Unmuted", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Label AI: marks the story as made with AI by putting Instagram's
     * "AI info" label on it. (Saving the flag on the post needs a server field.)
     */
    private fun toggleAiLabel() {
        aiLabelOn = !aiLabelOn
        val existing = overlayContainer.findViewWithTag<View>("ai_label")
        if (aiLabelOn && existing == null) {
            val chip = TextView(this).apply {
                tag = "ai_label"
                text = "✦ AI info"
                setTextColor(Color.WHITE)
                textSize = 14f
                typeface = ResourcesCompat.getFont(this@ImageVideoConverter, R.font.app_font_semibold)
                setBackgroundResource(R.drawable.bg_ai_label_chip)
                setPadding(dpToPx(10), dpToPx(4), dpToPx(10), dpToPx(4))
            }
            overlayContainer.addView(chip, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                leftMargin = dpToPx(16)
                topMargin = dpToPx(72)
            })
        } else if (!aiLabelOn && existing != null) {
            overlayContainer.removeView(existing)
        }
        findViewById<ImageView>(R.id.toolLabelAiIcon)?.backgroundTintList =
            ColorStateList.valueOf(if (aiLabelOn) ContextCompat.getColor(this, R.color.theme) else "#55000000".toColorInt())
        Toast.makeText(this, if (aiLabelOn) "AI label added" else "AI label removed", Toast.LENGTH_SHORT).show()
    }

    /** More (…): the remaining editor actions. */
    private fun showMoreToolsMenu() {
        val labels = mutableListOf<String>()
        val actions = mutableListOf<() -> Unit>()
        fun add(label: String, action: () -> Unit) {
            labels.add(label)
            actions.add(action)
        }
        add("Filters") {
            rvFilters.isVisible = true
            rvFilters.bringToFront()
        }
        if (drawView?.hasStrokes == true) add("Undo last drawing") { drawView?.undo() }
        add("Remove all text and stickers") {
            for (i in overlayContainer.childCount - 1 downTo 0) {
                val child = overlayContainer.getChildAt(i)
                if (child.tag != "main_image" && child !is StoryDrawView) overlayContainer.removeView(child)
            }
            aiLabelOn = false
            findViewById<ImageView>(R.id.toolLabelAiIcon)?.backgroundTintList =
                ColorStateList.valueOf("#55000000".toColorInt())
        }
        if (isVideoMedia) add("Reset zoom") {
            currentVideoScale = 0f
            videoTransX = 0f
            videoTransY = 0f
            clampVideoTranslation()
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setItems(labels.toTypedArray()) { _, which -> actions[which]() }
            .show()
    }

    private val drawPalette = intArrayOf(
        Color.WHITE, Color.BLACK, "#E1306C".toColorInt(), "#FFD60A".toColorInt(),
        "#19D9F7".toColorInt(), "#34C759".toColorInt(), "#FF3B30".toColorInt(),
        "#9B30FF".toColorInt()
    )

    private fun buildDrawColors() {
        val row = findViewById<LinearLayout>(R.id.drawColors) ?: return
        row.removeAllViews()
        val size = dpToPx(26)
        drawPalette.forEach { color ->
            val dot = View(this).apply {
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(color)
                    setStroke(dpToPx(2), Color.WHITE)
                }
                setOnClickListener { pickDrawColor(color, this) }
            }
            row.addView(dot, LinearLayout.LayoutParams(size, size).apply {
                marginStart = dpToPx(5)
                marginEnd = dpToPx(5)
            })
        }
        row.getChildAt(0)?.let { pickDrawColor(Color.WHITE, it) }
    }

    private fun pickDrawColor(color: Int, dot: View) {
        drawView?.color = color
        pendingDrawColor = color
        val row = findViewById<LinearLayout>(R.id.drawColors) ?: return
        for (i in 0 until row.childCount) {
            val v = row.getChildAt(i)
            val selected = v === dot
            v.scaleX = if (selected) 1.25f else 1f
            v.scaleY = if (selected) 1.25f else 1f
        }
    }

    private var pendingDrawColor = Color.WHITE

    private fun startDrawing() {
        val view = drawView ?: StoryDrawView(this).also {
            drawView = it
            overlayContainer.addView(
                it,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }
        view.color = pendingDrawColor
        view.drawingEnabled = true
        view.bringToFront()
        rvFilters.isVisible = false
        llTopTools.isVisible = false
        videoTrimmerView.visibility = View.GONE
        findViewById<View>(R.id.storyShareBar)?.isVisible = false
        findViewById<View>(R.id.etStoryCaption)?.isVisible = false
        btnNext.visibility = View.GONE
        btnNextEdit.visibility = View.GONE
        ivBack.visibility = View.INVISIBLE
        findViewById<View>(R.id.drawControls)?.let {
            it.isVisible = true
            it.bringToFront()
        }
    }

    private fun stopDrawing() {
        drawView?.let { view ->
            view.drawingEnabled = false
            if (!view.hasStrokes) {
                // Keep the overlay layer empty so a plain video isn't re-rendered.
                overlayContainer.removeView(view)
                drawView = null
            }
        }
        findViewById<View>(R.id.drawControls)?.isVisible = false
        ivBack.visibility = View.VISIBLE
        // A story video trims only on step 1, not in the editor.
        if (isVideoMedia && !isStory && !isPostVideo) videoTrimmerView.visibility = View.VISIBLE
        llTopTools.isVisible = true
        llTopTools.bringToFront()
        btnNextEdit.visibility = if (isVideoMedia) View.VISIBLE else View.GONE
        btnNext.visibility = if (!isVideoMedia) View.VISIBLE else View.GONE
        ivBack.bringToFront()
        updateStoryShareBar()
    }

    /** Mention: adds an "@username" sticker (no notification: needs a backend API). */
    private fun showMentionDialog() {
        val input = EditText(this).apply {
            hint = "username"
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PERSON_NAME
        }
        val box = FrameLayout(this).apply {
            setPadding(dpToPx(20), dpToPx(8), dpToPx(20), 0)
            addView(input)
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Mention")
            .setView(box)
            .setPositiveButton("Add") { _, _ ->
                val name = input.text.toString().trim().removePrefix("@")
                    .replace(" ", "")
                if (name.isNotEmpty()) {
                    addTextOverlay("@$name", Color.WHITE, Typeface.DEFAULT_BOLD, Gravity.CENTER)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** Save (download icon): saves the story to the phone's gallery. */
    private fun saveStoryToGallery() {
        lifecycleScope.launch {
            try {
                if (isVideoMedia) {
                    val src = originalVideoUri ?: throw Exception("no video")
                    withContext(Dispatchers.IO) { copyVideoToGallery(src) }
                    Toast.makeText(
                        this@ImageVideoConverter,
                        "Video saved (without the stickers and text)",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    val bmp = captureStoryCard() ?: throw Exception("capture failed")
                    withContext(Dispatchers.IO) { saveBitmapToGallery(bmp) }
                    bmp.recycle()
                    Toast.makeText(this@ImageVideoConverter, "Saved to gallery", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Log.e("ImageVideoConverter", "save to gallery failed", e)
                Toast.makeText(this@ImageVideoConverter, "Couldn't save", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** Captures the 9:16 card (photo, text, stickers, drawing) without the editor buttons. */
    private suspend fun captureStoryCard(): Bitmap? {
        val chrome = storyChromeViews()
        val vis = chrome.map { it.visibility }
        chrome.forEach { it.visibility = View.INVISIBLE }
        kotlinx.coroutines.delay(150)
        mediaContainer.clipToOutline = false
        overlayContainer.clipToOutline = false
        kotlinx.coroutines.delay(50)
        return try {
            captureViewWithPixelCopy(mediaContainer)
        } finally {
            mediaContainer.clipToOutline = true
            overlayContainer.clipToOutline = true
            chrome.forEachIndexed { i, v -> v.visibility = vis[i] }
        }
    }

    private fun storyChromeViews(): List<View> = listOfNotNull(
        findViewById(R.id.llRotationContainer), rotationTooltip, rotationClose, llTopTools,
        tvShare, btnNext, btnNextEdit, btnNextVideo, ivBack, rvFilters, btnOk, btnDone,
        btnPlayPause, tvTime, videoTrimmerView,
        findViewById(R.id.statusBarBackground), findViewById(R.id.bottomBarBackground),
        findViewById(R.id.topActionBarBg), findViewById(R.id.storyShareBar),
        findViewById(R.id.drawControls), findViewById(R.id.etStoryCaption), btnMuteUnmute
    )

    private fun saveBitmapToGallery(bmp: Bitmap) {
        val name = "HiHlo_${System.currentTimeMillis()}.jpg"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name)
                put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/HiHlo")
                put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(
                android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
            ) ?: throw Exception("insert failed")
            contentResolver.openOutputStream(uri)?.use {
                bmp.compress(Bitmap.CompressFormat.JPEG, 95, it)
            }
            values.clear()
            values.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)
        } else {
            @Suppress("DEPRECATION")
            android.provider.MediaStore.Images.Media.insertImage(contentResolver, bmp, name, null)
                ?: throw Exception("insert failed")
        }
    }

    private fun copyVideoToGallery(src: Uri) {
        val name = "HiHlo_${System.currentTimeMillis()}.mp4"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Video.Media.DISPLAY_NAME, name)
                put(android.provider.MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(android.provider.MediaStore.Video.Media.RELATIVE_PATH, "Movies/HiHlo")
                put(android.provider.MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(
                android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values
            ) ?: throw Exception("insert failed")
            val input = if (src.scheme == "file" || src.scheme == null) {
                File(src.path ?: "").inputStream()
            } else {
                contentResolver.openInputStream(src) ?: throw Exception("open failed")
            }
            input.use { inp ->
                contentResolver.openOutputStream(uri)?.use { out -> inp.copyTo(out) }
            }
            values.clear()
            values.put(android.provider.MediaStore.Video.Media.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)
        } else {
            throw Exception("Saving videos needs Android 10+")
        }
    }

    private fun setupFilters() {
        val filters = listOf(
            FilterItem("Normal", null),
            FilterItem("Grayscale", android.graphics.ColorMatrix().apply { setSaturation(0f) }),
            FilterItem("Sepia", android.graphics.ColorMatrix().apply {
                set(floatArrayOf(
                    0.393f, 0.769f, 0.189f, 0f, 0f,
                    0.349f, 0.686f, 0.168f, 0f, 0f,
                    0.272f, 0.534f, 0.131f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                ))
            }),
            FilterItem("Cool", android.graphics.ColorMatrix().apply {
                set(floatArrayOf(
                    1f, 0f, 0f, 0f, 0f,
                    0f, 1f, 0f, 0f, 0f,
                    0f, 0f, 1.5f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                ))
            }),
            FilterItem("Warm", android.graphics.ColorMatrix().apply {
                set(floatArrayOf(
                    1.5f, 0f, 0f, 0f, 0f,
                    0f, 1f, 0f, 0f, 0f,
                    0f, 0f, 0.8f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                ))
            })
        )

        val adapter = FilterAdapter(filters) { filter ->
            val mainImage = overlayContainer.findViewWithTag<ImageView>("main_image")
            val colorFilter = if (filter.colorMatrix != null) android.graphics.ColorMatrixColorFilter(filter.colorMatrix) else null
            
            mainImage?.colorFilter = colorFilter
            filterOverlay.colorFilter = colorFilter
            
            if (filter.colorMatrix != null) {
                filterOverlay.setBackgroundColor(Color.TRANSPARENT)
            } else {
                filterOverlay.background = null
            }
        }
        mediaThumbnailBitmap?.let { adapter.updateThumbnail(it) }
        rvFilters.adapter = adapter
    }

    private fun createPillBackground(textColor: Int = Color.WHITE): GradientDrawable {
        val bgColor = if (textColor == Color.BLACK || textColor == Color.parseColor("#000000")) {
            Color.WHITE
        } else {
            Color.parseColor("#CC000000")
        }
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(bgColor)
            cornerRadius = dpToPx(14).toFloat()
        }
    }

    private fun showFullscreenTextDialog(onTextAdded: ((String, Int, Typeface, Float) -> Unit)? = null) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_fullscreen_text, null)
        val dialog = Dialog(this, R.style.FullWidthDialog2).apply {
            setContentView(dialogView)
        }
        val window = dialog.window
        window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawableResource(android.R.color.transparent)
            statusBarColor = "#000000".toColorInt()
            navigationBarColor = "#000000".toColorInt()
            // Push controls above keyboard
            setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        val mainRoot = dialogView.findViewById<ConstraintLayout>(R.id.main_root)
        val etText = dialogView.findViewById<EditText>(R.id.etFullscreenText)
        val btnClose = dialogView.findViewById<AppCompatImageView>(R.id.ivBack)
        val tvDoneDialog = dialogView.findViewById<AppCompatButton>(R.id.btnDone)
        val seekTextSize = dialogView.findViewById<com.google.android.material.slider.Slider>(R.id.seekTextSize)
        var selectedTextColor = Color.WHITE
        var selectedGravity = Gravity.CENTER

        etText.gravity = Gravity.CENTER
        etText.textAlignment = View.TEXT_ALIGNMENT_CENTER
        etText.setPadding(dpToPx(16), dpToPx(8), dpToPx(16), dpToPx(8))
        etText.setTextColor(selectedTextColor)
        etText.textCursorDrawable = null
        etText.includeFontPadding = false
        etText.setLineSpacing(0f, 1.15f)
        etText.background = createPillBackground(selectedTextColor)

        // Setup Rich Font Preview Carousel
        val fontItems = listOf(
            FontItem("Classic", ResourcesCompat.getFont(this, R.font.app_font_bold) ?: Typeface.DEFAULT_BOLD),
            FontItem("Signature", Typeface.create("cursive", Typeface.NORMAL)),
            FontItem("Editor", Typeface.MONOSPACE),
            FontItem("Poster", Typeface.create("serif", Typeface.BOLD)),
            FontItem("Bubble", Typeface.create("casual", Typeface.BOLD)),
            FontItem("Modern", Typeface.create("sans-serif", Typeface.BOLD)),
            FontItem("Neon", Typeface.create("sans-serif-condensed", Typeface.BOLD)),
            FontItem("Elegant", Typeface.create("serif", Typeface.ITALIC)),
            FontItem("Heavy", Typeface.create("sans-serif-black", Typeface.BOLD)),
            FontItem("Tech", Typeface.create("monospace", Typeface.BOLD)),
            FontItem("Script", Typeface.create("casual", Typeface.ITALIC)),
            FontItem("Light", ResourcesCompat.getFont(this, R.font.app_font_light) ?: Typeface.create("sans-serif-light", Typeface.NORMAL))
        )

        fun updateEditTextWidth(text: CharSequence = etText.text) {
            val maxAvailableWidth = resources.displayMetrics.widthPixels - dpToPx(64)
            val exactWidth = calculateExactTextWidth(etText, text, maxAvailableWidth)
            val lp = etText.layoutParams
            if (lp != null && lp.width != exactWidth) {
                lp.width = exactWidth
                etText.layoutParams = lp
            }
        }

        var selectedTypeface: Typeface = fontItems[0].typeface
        val rvFontPicker = dialogView.findViewById<RecyclerView>(R.id.rvFontPicker)
        val fontPickerAdapter = FontPickerAdapter(this, fontItems, 0) { fontItem ->
            selectedTypeface = fontItem.typeface
            etText.typeface = selectedTypeface
            updateEditTextWidth()
        }
        rvFontPicker.adapter = fontPickerAdapter
        etText.typeface = selectedTypeface

        var isEditingExisting = false
        editingTextView?.let { originalTv ->
            isEditingExisting = true
            originalTv.visibility = View.INVISIBLE
            val plainText = originalTv.text.toString()
            selectedTextColor = originalTv.currentTextColor
            etText.gravity = Gravity.CENTER
            etText.textAlignment = View.TEXT_ALIGNMENT_CENTER
            etText.setText(plainText)
            etText.setTextColor(selectedTextColor)
            etText.background = createPillBackground(selectedTextColor)
            etText.setPadding(dpToPx(16), dpToPx(8), dpToPx(16), dpToPx(8))
            etText.includeFontPadding = false
            etText.setLineSpacing(0f, 1.15f)

            val currentSpSize = originalTv.textSize / resources.displayMetrics.scaledDensity
            seekTextSize.value = currentSpSize.coerceIn(10f, 50f)
            etText.textSize = currentSpSize

            originalTv.typeface?.let { originalTf ->
                selectedTypeface = originalTf
                etText.typeface = selectedTypeface
                val index = fontItems.indexOfFirst { it.typeface == originalTf }
                if (index >= 0) {
                    fontPickerAdapter.setSelectedIndex(index)
                    rvFontPicker.scrollToPosition(index)
                }
            }
            etText.setSelection(plainText.length)
            updateEditTextWidth(plainText)
        }

        // Setup 4 Multi-Page Color Palettes
        val colorPages = listOf(
            listOf(
                Color.parseColor("#FFFFFF"),
                Color.parseColor("#000000"),
                Color.parseColor("#3897F0"),
                Color.parseColor("#58C322"),
                Color.parseColor("#FFD600"),
                Color.parseColor("#FF8500"),
                Color.parseColor("#ED4956"),
                Color.parseColor("#B90A66"),
                Color.parseColor("#A307BA")
            ),
            listOf(
                Color.parseColor("#FFCAD4"),
                Color.parseColor("#B5E2FA"),
                Color.parseColor("#FDFD96"),
                Color.parseColor("#C1FBA4"),
                Color.parseColor("#E2AFF7"),
                Color.parseColor("#FFC6A5"),
                Color.parseColor("#90E0EF"),
                Color.parseColor("#F49097"),
                Color.parseColor("#D8E2DC")
            ),
            listOf(
                Color.parseColor("#00F5D4"),
                Color.parseColor("#00BBF9"),
                Color.parseColor("#F15BB5"),
                Color.parseColor("#FEE440"),
                Color.parseColor("#9B5DE5"),
                Color.parseColor("#39FF14"),
                Color.parseColor("#FF0055"),
                Color.parseColor("#FF6B35"),
                Color.parseColor("#00F0FF")
            ),
            listOf(
                Color.parseColor("#264653"),
                Color.parseColor("#2A9D8F"),
                Color.parseColor("#E76F51"),
                Color.parseColor("#F4A261"),
                Color.parseColor("#E9C46A"),
                Color.parseColor("#6D597A"),
                Color.parseColor("#355070"),
                Color.parseColor("#8D99AE"),
                Color.parseColor("#D90429")
            )
        )

        val vpColorPages = dialogView.findViewById<ViewPager2>(R.id.vpColorPages)
        val llColorPageIndicator = dialogView.findViewById<LinearLayout>(R.id.llColorPageIndicator)
        val colorPagesAdapter = ColorPagesAdapter(this, colorPages, selectedTextColor) { selectedColor ->
            selectedTextColor = selectedColor
            etText.setTextColor(selectedColor)
            etText.background = createPillBackground(selectedColor)
        }
        vpColorPages.adapter = colorPagesAdapter
        setupColorPageIndicator(vpColorPages, llColorPageIndicator, colorPages.size)

        val initialPageIndex = colorPages.indexOfFirst { page -> page.contains(selectedTextColor) }
        if (initialPageIndex >= 0) {
            vpColorPages.setCurrentItem(initialPageIndex, false)
        }

        seekTextSize.addOnChangeListener { _, value, _ ->
            etText.textSize = value
            updateEditTextWidth()
        }

        etText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                etText.gravity = Gravity.CENTER
                etText.textAlignment = View.TEXT_ALIGNMENT_CENTER
                updateEditTextWidth(s ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        dialog.setOnShowListener {
            updateEditTextWidth()
            etText.postDelayed({
                etText.requestFocus()
                if (etText.text.isEmpty()) {
                    etText.setSelection(0)
                }
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showSoftInput(etText, InputMethodManager.SHOW_IMPLICIT)
            }, 250)
        }

        btnClose.setOnClickListener {
            dialog.dismiss()
        }

        tvDoneDialog.setOnClickListener {
            hideKeyboard(etText)
            val userText = etText.text.toString().trim()
            val currentSpSize = etText.textSize / resources.displayMetrics.scaledDensity

            if (isEditingExisting) {
                editingTextView?.let { targetTv ->
                    val parentContainer = targetTv.parent as? View
                    if (userText.isEmpty()) {
                        if (parentContainer != null) {
                            (parentContainer.parent as? ViewGroup)?.removeView(parentContainer)
                        }
                    } else {
                        targetTv.text = userText
                        targetTv.typeface = selectedTypeface
                        targetTv.setTextColor(selectedTextColor)
                        targetTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, currentSpSize)
                        targetTv.background = createPillBackground(selectedTextColor)
                        targetTv.setPadding(dpToPx(16), dpToPx(8), dpToPx(16), dpToPx(8))
                        targetTv.gravity = Gravity.CENTER
                        targetTv.textAlignment = View.TEXT_ALIGNMENT_CENTER
                        targetTv.includeFontPadding = false
                        targetTv.setLineSpacing(0f, 1.15f)
                        val maxW = (targetTv.parent as? View)?.let { (it.parent as? View)?.width } ?: (resources.displayMetrics.widthPixels - dpToPx(64))
                        val exactWidth = calculateExactTextWidth(targetTv, userText, maxW)
                        targetTv.layoutParams = FrameLayout.LayoutParams(
                            exactWidth,
                            FrameLayout.LayoutParams.WRAP_CONTENT
                        ).apply {
                            gravity = Gravity.CENTER
                        }
                        targetTv.visibility = View.VISIBLE
                    }
                }
            } else {
                if (userText.isNotEmpty()) {
                    if (onTextAdded != null) {
                        onTextAdded(userText, selectedTextColor, selectedTypeface, currentSpSize)
                    } else {
                        addTextOverlay(userText, selectedTextColor, selectedTypeface, Gravity.CENTER, currentSpSize)
                    }
                }
            }
            editingTextView = null
            dialog.dismiss()
        }

        dialog.setOnDismissListener {
            editingTextView?.visibility = View.VISIBLE
            editingTextView = null
            if (currentStep == MediaStep.TEXT_OVERLAY && findViewById<View>(R.id.llTopTools) != null) {
                llTopTools?.visibility = View.VISIBLE
                llTopTools?.bringToFront()
            }
        }

        // Hide vertical toolbar so it doesn't show through dialog
        findViewById<View>(R.id.llTopTools)?.visibility = View.GONE
        dialog.show()
    }

    private fun addCoverTextOverlay(
        targetContainer: FrameLayout,
        text: String,
        selectedTextColor: Int = Color.WHITE,
        selectedTypeface: Typeface = Typeface.DEFAULT_BOLD,
        textSizeSp: Float = 16f
    ) {
        val maxAvailableWidth = (targetContainer.width.takeIf { it > 0 } ?: dpToPx(180)) - dpToPx(24)
        val tv = TextView(this).apply {
            this.text = text
            this.typeface = selectedTypeface
            setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            setTextColor(selectedTextColor)
            background = createPillBackground(selectedTextColor)
            setPadding(dpToPx(12), dpToPx(6), dpToPx(12), dpToPx(6))
            includeFontPadding = false
            setLineSpacing(0f, 1.15f)
            maxWidth = maxAvailableWidth
        }
        val exactWidth = calculateExactTextWidth(tv, text, maxAvailableWidth)
        val container = FrameLayout(this).apply {
            setPadding(0, 0, 0, 0)
            isClickable = true
            isLongClickable = false
        }
        container.addView(tv, FrameLayout.LayoutParams(
            exactWidth,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.CENTER
        })
        val params = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.CENTER
        }
        targetContainer.addView(container, params)
        attachGesturesToView(container, isText = true)
    }

    private fun setupColorPageIndicator(
        viewPager: ViewPager2,
        llIndicator: LinearLayout,
        totalPages: Int
    ) {
        llIndicator.removeAllViews()
        val pinkColor = ContextCompat.getColor(this, R.color.color_B90A66)
        val inactiveColor = Color.parseColor("#66FFFFFF")
        val dotViews = mutableListOf<ImageView>()

        for (i in 0 until totalPages) {
            val dot = ImageView(this).apply {
                val size = if (i == 0) dpToPx(7) else dpToPx(5)
                val lp = LinearLayout.LayoutParams(size, size).apply {
                    marginStart = dpToPx(3)
                    marginEnd = dpToPx(3)
                }
                layoutParams = lp
                setImageResource(R.drawable.dot_indicator)
                imageTintList = ColorStateList.valueOf(if (i == 0) pinkColor else inactiveColor)
                alpha = if (i == 0) 1.0f else 0.6f
                setOnClickListener {
                    viewPager.setCurrentItem(i, true)
                }
            }
            dotViews.add(dot)
            llIndicator.addView(dot)
        }

        viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                dotViews.forEachIndexed { index, dot ->
                    val isSelected = (index == position)
                    val size = if (isSelected) dpToPx(7) else dpToPx(5)
                    val lp = dot.layoutParams as LinearLayout.LayoutParams
                    lp.width = size
                    lp.height = size
                    dot.layoutParams = lp
                    dot.imageTintList = ColorStateList.valueOf(if (isSelected) pinkColor else inactiveColor)
                    dot.alpha = if (isSelected) 1.0f else 0.6f
                }
            }
        })
    }

    private var captionDialog: Dialog? = null

    // ---------------------------------------------------------------------
    // New Story caption page (client design 2026-12-05): 9:16 card with a
    // gradient ring, duration pill and play/pause; a caption box that opens
    // StoryCaptionEditor full screen; gradient Upload button.
    // ---------------------------------------------------------------------
    private var storyCaptionText: String = ""
    private var storyCaptionEditor: Dialog? = null
    private var storyPreviewPlayerView: PlayerView? = null
    private var storyPreviewListener: Player.Listener? = null

    /** Moves the shared player back to the editor's PlayerView (needed for export/recording). */
    private fun releaseStoryPreviewPlayer() {
        val p = player
        val target = storyPreviewPlayerView
        storyPreviewListener?.let { p?.removeListener(it) }
        storyPreviewListener = null
        if (p != null && target != null && target.player === p) {
            p.pause()
            PlayerView.switchTargetView(p, target, playerView)
            applyVideoTransform()
        }
        storyPreviewPlayerView = null
    }

    /** See showStoryCaptionPage: Story + Clip caption page look from Ajay's screenshot. */
    private fun styleStoryClipCaptionPage(page: View, title: TextView) {
        val res = resources
        fun sdp(id: Int) = res.getDimensionPixelSize(id)
        CaptionPageStyle.titleIcon(title, when {
            isStory -> CaptionPageStyle.Kind.STORY
            isClipVideo -> CaptionPageStyle.Kind.CLIP
            else -> CaptionPageStyle.Kind.POST
        })
        page.findViewById<View>(R.id.previewBorder)?.let { border ->
            border.background = null
            border.setPadding(0, 0, 0, 0)
        }
        page.findViewById<CardView>(R.id.previewCard)?.radius = sdp(com.intuit.sdp.R.dimen._5sdp).toFloat()
        // Post (Ajay 2026-12-18) asked only for title, no pink border and grey page: its
        // duration pill and play button stay as they were.
        // Post video too (Ajay 2026-12-18): the pill shows only the length, no video icon.
        page.findViewById<TextView>(R.id.tvDuration)?.let { CaptionPageStyle.durationPill(it) }
        page.findViewById<View>(R.id.btnEditCover)?.let { CaptionPageStyle.editCoverPill(it) }
    }

    /**
     * Caption pages with the Story look (grey page, icon + "Add a new ..." title, no pink
     * ring): Story, Clip, and Post (Ajay 2026-12-18). The old "New Video" upload keeps its page.
     */
    private val greyCaptionPage: Boolean
        get() = isStory || isClipVideo || !isVideoUpload()

    /** Video upload (called "reel" in code, "Video" in the app). */
    private fun isVideoUpload(): Boolean {
        val type = com.app.hihlo.preferences.UserPreference.selectedMediaToUpload
        return type == "reel" || type == "video"
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showStoryCaptionPage() {
        captionDialog?.dismiss()
        val dialogView = LayoutInflater.from(this).inflate(R.layout.pop_up_story_caption, null)
        val dialog = androidx.activity.ComponentDialog(this, R.style.FullWidthDialog2).apply { setContentView(dialogView) }
        captionDialog = dialog
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawableResource(android.R.color.black)
            addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
            clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
            statusBarColor = if (greyCaptionPage) STORY_PAGE_GREY else Color.BLACK
            navigationBarColor = if (greyCaptionPage) STORY_PAGE_GREY else Color.BLACK
            setDimAmount(0f)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        }
        // Story + Clip: grey page, the preview card stays black (same look as their editors;
        // Clip added 2026-12-17 with Ajay's "Add a new clip" screenshot).
        // Post too (Ajay 2026-12-18: "background entire gray jaise story me").
        if (greyCaptionPage) {
            dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(STORY_PAGE_GREY))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) dialog.window?.isNavigationBarContrastEnforced = false
            dialogView.setBackgroundColor(STORY_PAGE_GREY)
        }
        ViewCompat.setOnApplyWindowInsetsListener(dialogView) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }

        val ivDialogBack = dialogView.findViewById<View>(R.id.ivBack)
        val tvTitle = dialogView.findViewById<TextView>(R.id.tvTitle)
        val previewCard = dialogView.findViewById<CardView>(R.id.previewCard)
        val liveFrame = dialogView.findViewById<FrameLayout>(R.id.liveFrame)
        val storyPlayerView = dialogView.findViewById<PlayerView>(R.id.storyPlayerView)
        val ivOverlayLayer = dialogView.findViewById<ImageView>(R.id.ivOverlayLayer)
        val ivImage = dialogView.findViewById<ImageView>(R.id.ivImage)
        val tvDuration = dialogView.findViewById<TextView>(R.id.tvDuration)
        val btnPlay = dialogView.findViewById<ImageView>(R.id.btnStoryPlayPause)
        val tvCount = dialogView.findViewById<TextView>(R.id.tvCaptionCount)
        val tvCaptionPreview = dialogView.findViewById<TextView>(R.id.tvCaptionPreview)
        val captionBox = dialogView.findViewById<View>(R.id.captionBox)
        val btnUpload = dialogView.findViewById<AppCompatButton>(R.id.btnUpload)

        // "Turn off commenting" (Ajay 2026-12-15): Post and Video / Clip uploads only. Story
        // replies are DMs, so the row is hidden there and nothing is sent.
        dialogView.findViewById<View>(R.id.rowCommentsOff)?.let { row ->
            row.visibility = if (isStory) View.GONE else View.VISIBLE
            com.app.hihlo.utils.CommentsOff.bindCaptionRow(row)
        }

        tvTitle.text = when {
            isStory -> "Add a new story"
            isClipVideo -> "Add a new clip"
            isVideoUpload() -> "New Video"
            else -> "Add a new post"
        }
        // Story + Clip caption page per Ajay's screenshot (2026-12-17), design only: the
        // Story / Clip icon before the title, no pink gradient ring around the preview (a
        // plain black card with small rounded corners), duration pill = length only on a
        // dark grey pill. Story still has no "Edit cover". Post keeps its page as it was.
        if (greyCaptionPage) styleStoryClipCaptionPage(dialogView, tvTitle)
        if (storyCaptionText.isEmpty()) storyCaptionText = headlineCaption

        // Small preview card (Ajay: the big top card looked bad): at most 60% of the
        // screen width and a 9:16 card of that width tall, centred, with Caption and
        // Upload right under it (packed chain in the layout). Story and Video are 9:16,
        // a post video keeps the post's ratio (from the editor frame). On small phones
        // the free height is the limit, so Upload always stays on screen.
        dialogView.findViewById<View>(R.id.previewBorder)?.let { border ->
            val fw = mediaContainer.width
            val fh = mediaContainer.height
            // Ajay 2026-12-16: EVERY video (Clip, Post video, Story) previews in a fixed 9:16
            // frame, whatever its ratio; only post photos keep the post's own shape here.
            val ratio = if (!isStory && !isVideoUpload() && !isVideoMedia && fw > 0 && fh > 0) fw.toFloat() / fh else 9f / 16f
            border.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    border.viewTreeObserver.removeOnPreDrawListener(this)
                    // On this first pass the 0dp card fills all the free height.
                    val freeH = border.height.takeIf { it > 0 } ?: Int.MAX_VALUE
                    // Ajay 2026-12-13: Story and Clip caption pages = the Post caption page.
                    // Same preview area as a single post (the height of a full-width 4:3 card,
                    // capped by the free space); the card keeps its own ratio (9:16) at that
                    // height, centred. Caption box like the post page: ~200dp, smaller only
                    // when the phone has no room above Upload.
                    val d = resources.displayMetrics.uiDensity
                    val screenW = resources.displayMetrics.widthPixels
                    // Grey pages have no pink ring: no room for it, the media fills the card.
                    val ring = if (greyCaptionPage) 0f else 2 * (3 * d)
                    val areaW = screenW - 2 * (12 * d)
                    val zoneH = minOf(((areaW - ring) * 3f / 4f + ring).toInt(), freeH)
                    var h = zoneH.toFloat()
                    var w = (h - ring) * ratio + ring
                    if (w > areaW) {
                        w = areaW
                        h = (w - ring) / ratio + ring
                    }
                    (border.layoutParams as? ConstraintLayout.LayoutParams)?.let { lp ->
                        lp.dimensionRatio = null
                        lp.width = w.toInt()
                        lp.height = h.toInt()
                        border.layoutParams = lp
                    }
                    val box = dialogView.findViewById<View>(R.id.captionBox)
                    // Room ends at the "Turn off commenting" row when it shows (Ajay 2026-12-15).
                    val up = dialogView.findViewById<View>(R.id.rowCommentsOff)
                        ?.takeIf { it.visibility == View.VISIBLE }
                        ?: dialogView.findViewById<View>(R.id.btnUpload)
                    box?.post {
                        if (up == null) return@post
                        val a = IntArray(2); val b = IntArray(2)
                        box.getLocationOnScreen(a); up.getLocationOnScreen(b)
                        val room = b[1] - (16 * d).toInt() - a[1]
                        val want = minOf((200 * d).toInt(), room).coerceAtLeast((88 * d).toInt())
                        if (box.layoutParams.height != want) box.layoutParams = box.layoutParams.apply { height = want }
                    }
                    return false
                }
            })
        }

        fun renderCaption() {
            tvCaptionPreview.text = storyCaptionText
            tvCount.text = StoryCaptionEditor.countText(storyCaptionText.length)
        }
        renderCaption()

        // Cover: the current frame/photo with text and stickers baked in.
        val cover = buildStoryCover()
        // Video: the whole edited frame sits inside the 9:16 card (fitCenter, black around a
        // post video's 16:9 / 1:1 / 4:5 shape); a 9:16 frame fills it exactly as before.
        if (isVideoMedia) ivImage.scaleType = ImageView.ScaleType.FIT_CENTER
        if (cover != null) ivImage.setImageBitmap(cover) else originalVideoUri?.let {
            if (isVideoMedia) Glide.with(this).asBitmap().load(it).fitCenter().into(ivImage)
            else Glide.with(this).asBitmap().load(it).centerCrop().into(ivImage)
        }
        // Ajay 2026-12-18: no thin gap between the video and the card at the sides.
        if (isVideoMedia) {
            ivImage.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> CaptionPageStyle.fillWhenClose(v as ImageView) }
            ivImage.post { CaptionPageStyle.fillWhenClose(ivImage) }
        }

        // Video (reel): keep "Edit cover" from the old Video caption page.
        dialogView.findViewById<View>(R.id.btnEditCover)?.let { btnEditCover ->
            // Clip and Post video (Ajay 2026-12-18): only "Edit cover" on the preview.
            if (isVideoMedia && !isStory) {
                btnEditCover.visibility = View.VISIBLE
                btnEditCover.setOnClickListener {
                    showEditCoverDialog { updated ->
                        selectedCoverBitmap = updated
                        ivImage.setImageBitmap(updated)
                        CaptionPageStyle.fillWhenClose(ivImage)
                    }
                }
            }
        }

        // Video: duration pill + play/pause on the live preview.
        if (isVideoMedia && player != null) {
            val end = if (trimEndMs in 1 until Long.MAX_VALUE) minOf(trimEndMs, originalVideoDurationMs) else originalVideoDurationMs
            val clipMs = (end - trimStartMs).coerceAtLeast(0L)
            tvDuration.text = formatTime(clipMs + 500L)
            tvDuration.visibility = View.VISIBLE
            // Story (Ajay 2026-12-17): no play icon on the preview, the pill shows only the
            // length (no video icon). A tap on the preview still plays / pauses it.
            // Clip (Ajay 2026-12-18): no play icon and the video never plays here; only
            // "Edit cover" works on the preview.
            // Post video (Ajay 2026-12-18): same as Clip, no play, only Edit cover.
            val noPlayback = isClipVideo || isPostVideo
            val showPlayIcon = !isStory && !noPlayback
            if (!showPlayIcon) tvDuration.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0)
            btnPlay.visibility = if (showPlayIcon) View.VISIBLE else View.GONE
            btnPlay.setImageResource(R.drawable.ic_story_caption_play)

            // Same size as the editor's story frame, scaled down to the card, so the
            // video zoom/pan and the text/sticker layer line up exactly as edited.
            previewCard.post {
                val fw = mediaContainer.width.takeIf { it > 0 } ?: return@post
                val fh = mediaContainer.height.takeIf { it > 0 } ?: return@post
                liveFrame.layoutParams = FrameLayout.LayoutParams(fw, fh)
                liveFrame.pivotX = 0f
                liveFrame.pivotY = 0f
                // One scale for both sides, centred: the edited frame keeps its shape inside
                // the fixed 9:16 card (a post video's 16:9 frame is no longer stretched).
                val sx = previewCard.width / fw.toFloat()
                val sy = previewCard.height / fh.toFloat()
                val s = minOf(sx, sy)
                // Same shape within 4%: fill the card exactly, no thin side gap (Ajay 2026-12-18).
                val close = kotlin.math.abs(sx / sy - 1f) < 0.04f
                liveFrame.scaleX = if (close) sx else s
                liveFrame.scaleY = if (close) sy else s
                liveFrame.translationX = (previewCard.width - fw * liveFrame.scaleX) / 2f
                liveFrame.translationY = (previewCard.height - fh * liveFrame.scaleY) / 2f
                storyPlayerView.scaleX = currentVideoScale
                storyPlayerView.scaleY = currentVideoScale
                storyPlayerView.translationX = videoTransX
                storyPlayerView.translationY = videoTransY
                ivOverlayLayer.setImageBitmap(buildStoryOverlayLayer(fw, fh))
            }

            var hideRunnable: Runnable? = null
            fun scheduleHide() {
                hideRunnable?.let { btnPlay.removeCallbacks(it) }
                val r = Runnable { if (player?.isPlaying == true) btnPlay.visibility = View.GONE }
                hideRunnable = r
                btnPlay.postDelayed(r, 1200L)
            }
            val listener = object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    btnPlay.setImageResource(
                        if (isPlaying) R.drawable.ic_story_caption_pause else R.drawable.ic_story_caption_play
                    )
                    if (!showPlayIcon) return
                    btnPlay.visibility = View.VISIBLE
                    if (isPlaying) scheduleHide()
                }
            }
            storyPreviewListener?.let { player?.removeListener(it) }
            storyPreviewListener = listener
            player?.addListener(listener)

            val toggle: () -> Unit = {
                val p = player
                if (p != null && !isRecording && !recordingTriggered) {
                    if (storyPreviewPlayerView == null) {
                        PlayerView.switchTargetView(p, playerView, storyPlayerView)
                        storyPreviewPlayerView = storyPlayerView
                        liveFrame.visibility = View.VISIBLE
                        ivImage.visibility = View.GONE
                    }
                    if (p.isPlaying) {
                        p.pause()
                    } else {
                        if (p.currentPosition >= trimEndMs || p.currentPosition < trimStartMs) p.seekTo(trimStartMs)
                        p.play()
                    }
                }
            }
            if (noPlayback) {
                btnPlay.setOnClickListener(null)
                previewCard.setOnClickListener(null)
                previewCard.isClickable = false
            } else btnPlay.setOnClickListener { toggle() }
            if (!noPlayback) previewCard.setOnClickListener {
                if (!showPlayIcon) {
                    toggle()
                } else if (btnPlay.visibility != View.VISIBLE) {
                    btnPlay.visibility = View.VISIBLE
                    if (player?.isPlaying == true) scheduleHide()
                } else {
                    toggle()
                }
            }
        } else {
            tvDuration.visibility = View.GONE
            btnPlay.visibility = View.GONE
        }

        fun openEditor(action: StoryCaptionEditor.StartAction) {
            if (storyCaptionEditor?.isShowing == true) return
            storyCaptionEditor = StoryCaptionEditor.open(this, tvTitle.text.toString(), storyCaptionText, action, greyPage = greyCaptionPage) { text ->
                storyCaptionText = text
                headlineCaption = text
                renderCaption()
            }
        }
        captionBox.setOnClickListener { openEditor(StoryCaptionEditor.StartAction.NONE) }
        tvCaptionPreview.setOnClickListener { openEditor(StoryCaptionEditor.StartAction.NONE) }
        dialogView.findViewById<View>(R.id.btnCaptionEmoji).setOnClickListener { openEditor(StoryCaptionEditor.StartAction.EMOJI) }
        dialogView.findViewById<View>(R.id.btnCaptionMention).setOnClickListener { openEditor(StoryCaptionEditor.StartAction.MENTION) }
        dialogView.findViewById<View>(R.id.btnCaptionHash).setOnClickListener { openEditor(StoryCaptionEditor.StartAction.HASHTAG) }

        fun backToEditor() {
            if (isRecording || recordingTriggered) return
            releaseStoryPreviewPlayer()
            dialog.dismiss()
            goToStep(MediaStep.TEXT_OVERLAY)
        }
        ivDialogBack.setOnClickListener { backToEditor() }
        com.app.hihlo.utils.DialogBack.handle(dialog) { backToEditor() }
        dialog.setOnDismissListener {
            releaseStoryPreviewPlayer()
            storyCaptionEditor?.dismiss()
        }

        btnUpload.setOnClickListener {
            if (isRecording || recordingTriggered) return@setOnClickListener
            btnUpload.isEnabled = false
            rotationTooltip.visibility = View.GONE
            rotationClose.visibility = View.GONE
            headlineCaption = storyCaptionText
            // Export/recording reads the editor's PlayerView, so give the player back first.
            releaseStoryPreviewPlayer()
            liveFrame.visibility = View.INVISIBLE
            ivImage.visibility = View.VISIBLE
            btnPlay.visibility = View.GONE
            if (isVideoMedia) onNextFromCropAndEdit() else saveFinalImage()
        }

        dialog.show()
    }

    /** Current frame (video) or photo with filter, text and stickers, like the old caption cover. */
    private fun buildStoryCover(): Bitmap? {
        selectedCoverBitmap?.let { return it }
        return try {
            if (isVideoMedia) {
                val frame = (playerView.videoSurfaceView as? TextureView)?.bitmap ?: return null
                compositeOverlaysOnFrame(frame).also {
                    selectedCoverBitmap = it
                    saveCoverBitmapToCache(it)
                }
            } else {
                val w = overlayContainer.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
                val h = overlayContainer.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                canvas.drawColor(Color.BLACK)
                findViewById<View>(R.id.bgView)?.draw(canvas)
                photoEditorView.draw(canvas)
                if (filterOverlay.colorFilter != null) {
                    val filterPaint = Paint().apply { colorFilter = filterOverlay.colorFilter }
                    canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), filterPaint)
                }
                overlayContainer.draw(canvas)
                selectedCoverBitmap = bmp
                saveCoverBitmapToCache(bmp)
                bmp
            }
        } catch (e: Exception) {
            Log.e("ImageVideoConverter", "Story cover failed", e)
            null
        }
    }

    /** Filter tint + text + stickers on a transparent layer, drawn over the playing video. */
    private fun buildStoryOverlayLayer(w: Int, h: Int): Bitmap? = try {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        if (filterOverlay.colorFilter != null) {
            val filterPaint = Paint().apply { colorFilter = filterOverlay.colorFilter }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), filterPaint)
        }
        overlayContainer.draw(canvas)
        bmp
    } catch (e: Exception) {
        null
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * Resources.getSystem().displayMetrics.uiDensity).toInt()
    }

    private fun calculateExactTextWidth(tv: TextView, text: CharSequence, maxAvailableWidth: Int): Int {
        val paint = tv.paint
        val paddingHorizontal = tv.paddingLeft + tv.paddingRight
        val availableTextWidth = (maxAvailableWidth - paddingHorizontal).coerceAtLeast(1)

        val staticLayout = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            StaticLayout.Builder.obtain(text, 0, text.length, paint, availableTextWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(false)
                .setLineSpacing(0f, 1.15f)
                .build()
        } else {
            @Suppress("DEPRECATION")
            StaticLayout(text, paint, availableTextWidth, Layout.Alignment.ALIGN_CENTER, 1.15f, 0f, false)
        }

        var maxLineWidth = 0f
        for (i in 0 until staticLayout.lineCount) {
            val lineWidth = staticLayout.getLineWidth(i)
            if (lineWidth > maxLineWidth) {
                maxLineWidth = lineWidth
            }
        }

        val exactWidth = Math.ceil(maxLineWidth.toDouble()).toInt() + paddingHorizontal + dpToPx(4)
        return exactWidth.coerceAtMost(maxAvailableWidth)
    }

    private fun addTextOverlay(
        text: String,
        selectedTextColor: Int = Color.WHITE,
        selectedTypeface: Typeface = Typeface.DEFAULT_BOLD,
        selectedGravity: Int = Gravity.CENTER,
        textSizeSp: Float = 24f
    ) {
        val maxAvailableWidth = resources.displayMetrics.widthPixels - dpToPx(64)
        val tv = TextView(this).apply {
            this.text = text
            this.typeface = selectedTypeface
            setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
            gravity = Gravity.CENTER
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            setTextColor(selectedTextColor)
            background = createPillBackground(selectedTextColor)
            setPadding(dpToPx(16), dpToPx(8), dpToPx(16), dpToPx(8))
            includeFontPadding = false
            setLineSpacing(0f, 1.15f)
            maxWidth = maxAvailableWidth
        }
        val exactWidth = calculateExactTextWidth(tv, text, maxAvailableWidth)
        val container = FrameLayout(this).apply {
            setPadding(0, 0, 0, 0)
            isClickable = true
            isLongClickable = false
        }
        container.addView(tv, FrameLayout.LayoutParams(
            exactWidth,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.CENTER
        })
        val params = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.CENTER
        }
        overlayContainer.addView(container, params)
        attachGesturesToView(container, isText = true)
    }

    /**
     * Sticker from the design: just the emoji with a soft shadow (no box or pill behind it),
     * in the middle of the photo. One finger moves it, two fingers resize / rotate it, and
     * dragging it onto the bin at the bottom deletes it.
     */
    private fun addStickerOverlay(emoji: String) {
        val tv = TextView(this).apply {
            text = emoji
            // Emoji take their alpha from the text colour: the theme's default grey
            // text colour made them look dimmed, like an overlay. Opaque = normal emoji.
            setTextColor(android.graphics.Color.WHITE)
            background = null
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 64f)
            includeFontPadding = false
            gravity = Gravity.CENTER
            setShadowLayer(dpToPx(6).toFloat(), 0f, dpToPx(3).toFloat(), 0x47000000)
            // Room for the shadow so it isn't clipped.
            setPadding(dpToPx(8), dpToPx(8), dpToPx(8), dpToPx(8))
        }
        val container = FrameLayout(this).apply {
            tag = STICKER_TAG
            isClickable = true
            clipChildren = false
            clipToPadding = false
        }
        container.addView(tv, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ))
        overlayContainer.addView(container, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ))
        attachGesturesToView(container, isText = true)
        container.alpha = 0f
        container.scaleX = 0.6f
        container.scaleY = 0.6f
        container.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200).start()
    }

    private var stickerTrash: ImageView? = null
    private var stickerTrashHot = false

    /** Bin shown at the bottom while a sticker is being dragged. */
    private fun stickerTrashView(): ImageView {
        stickerTrash?.let { return it }
        val content = findViewById<FrameLayout>(android.R.id.content)
        val size = dpToPx(64)
        val bin = ImageView(this).apply {
            setImageResource(R.drawable.ic_sheet_trash)
            setColorFilter(Color.WHITE)
            setPadding(dpToPx(18), dpToPx(18), dpToPx(18), dpToPx(18))
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(0x59000000)
                setStroke(dpToPx(2), 0xCCFFFFFF.toInt())
            }
            elevation = dpToPx(40).toFloat()
            visibility = View.GONE
        }
        content.addView(bin, FrameLayout.LayoutParams(size, size, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dpToPx(110)
        })
        stickerTrash = bin
        return bin
    }

    private fun updateStickerTrash(sticker: View, rawX: Float, rawY: Float) {
        val bin = stickerTrashView()
        if (bin.visibility != View.VISIBLE) {
            bin.visibility = View.VISIBLE
            bin.alpha = 0f
            bin.animate().alpha(1f).setDuration(150).start()
        }
        val loc = IntArray(2).also { bin.getLocationOnScreen(it) }
        val cx = loc[0] + bin.width / 2f
        val cy = loc[1] + bin.height / 2f
        val hot = kotlin.math.hypot(rawX - cx, rawY - cy) < dpToPx(72)
        if (hot != stickerTrashHot) {
            stickerTrashHot = hot
            bin.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            (bin.background as? android.graphics.drawable.GradientDrawable)?.apply {
                setColor(if (hot) 0xFFE5484D.toInt() else 0x59000000)
                setStroke(dpToPx(2), if (hot) 0xFFE5484D.toInt() else 0xCCFFFFFF.toInt())
            }
            bin.animate().scaleX(if (hot) 1.18f else 1f).scaleY(if (hot) 1.18f else 1f).setDuration(120).start()
            sticker.alpha = if (hot) 0.5f else 1f
        }
    }

    /** Hides the bin; returns true when the sticker was dropped on it (and removes it). */
    private fun finishStickerDrag(sticker: View): Boolean {
        val dropped = stickerTrashHot
        stickerTrashHot = false
        stickerTrash?.apply {
            visibility = View.GONE
            scaleX = 1f
            scaleY = 1f
            (background as? android.graphics.drawable.GradientDrawable)?.apply {
                setColor(0x59000000)
                setStroke(dpToPx(2), 0xCCFFFFFF.toInt())
            }
        }
        sticker.alpha = 1f
        if (dropped) {
            (sticker.parent as? ViewGroup)?.removeView(sticker)
            if (selectedView === sticker) selectedView = null
        }
        return dropped
    }

    private fun hideKeyboard(view: View) {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(view.windowToken, 0)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachGesturesToView(view: View, isText: Boolean) {
        var mode = 0
        var initialX = 0f
        var initialY = 0f
        var initialTranslationX = 0f
        var initialTranslationY = 0f
        var initialScaleX = 1f
        var initialScaleY = 1f
        var initialRotation = 0f
        var initialDistance = 0f
        var initialAngle = 0f
        val touchSlop = ViewConfiguration.get(this@ImageVideoConverter).scaledTouchSlop
        var downX = 0f
        var downY = 0f

        view.setOnTouchListener { v, event ->
            if (!isEditingEnabled) {
                return@setOnTouchListener false
            }

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    selectedView = v
                    if (!isText) showPlayPauseButton()
                    mode = 1
                    initialX = event.rawX
                    initialY = event.rawY
                    initialTranslationX = v.translationX
                    initialTranslationY = v.translationY
                    // Enable hardware layer for smooth movement
                    v.setLayerType(View.LAYER_TYPE_HARDWARE, null)
                    if (isText) {
                        v.bringToFront()
                        downX = event.rawX
                        downY = event.rawY
                    }
                    hideRotationTooltip(v.rotation)
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    when (mode) {
                        1 -> {
                            val translationX = initialTranslationX + (event.rawX - initialX)
                            val translationY = initialTranslationY + (event.rawY - initialY)
                            if (isText) {
                                v.translationX = translationX
                                v.translationY = translationY
                                if (v.tag == STICKER_TAG) updateStickerTrash(v, event.rawX, event.rawY)
                            } else {
                                val clampedTranslation = clampImageTranslation(v, translationX, translationY)
                                v.translationX = clampedTranslation.first
                                v.translationY = clampedTranslation.second
                            }
                        }

                        2 -> {
                            if (event.pointerCount >= 2) {
                                val currentDistance = getRawDistance(event)
                                val currentAngle = getRawAngle(event)
                                val scaleFactor = currentDistance / initialDistance
                                v.scaleX = initialScaleX * scaleFactor
                                v.scaleY = initialScaleY * scaleFactor
                                v.rotation = com.app.hihlo.utils.RotationSnap.snap(initialRotation + (currentAngle - initialAngle))
                                if (abs(currentAngle - initialAngle) > 0.5f) {
                                    showRotationTooltip(v.rotation)
                                }
                            }
                        }
                    }
                    true
                }

                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (v.tag == STICKER_TAG) {
                        // Pinching, not deleting.
                        stickerTrashHot = false
                        finishStickerDrag(v)
                    }
                    if (event.pointerCount == 2) {
                        mode = 2
                        initialDistance = getRawDistance(event)
                        initialAngle = getRawAngle(event)
                        initialScaleX = v.scaleX
                        initialScaleY = v.scaleY
                        initialRotation = v.rotation
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                    if (v.tag == STICKER_TAG) {
                        // Stickers: no text editor on tap; dropping on the bin deletes it.
                        if (event.actionMasked == MotionEvent.ACTION_UP && finishStickerDrag(v)) {
                            mode = 0
                            return@setOnTouchListener true
                        }
                        if (event.actionMasked == MotionEvent.ACTION_POINTER_UP) {
                            stickerTrash?.visibility = View.GONE
                        }
                    } else if (isText) {
                        if (event.actionMasked == MotionEvent.ACTION_UP && mode == 1) {
                            val dx = abs(event.rawX - downX)
                            val dy = abs(event.rawY - downY)
                            if (dx < touchSlop && dy < touchSlop) {
                                val tv = (v as? ViewGroup)?.getChildAt(0) as? TextView
                                if (tv != null) {
                                    editingTextView = tv
                                    showFullscreenTextDialog()
                                }
                            }
                        }
                    } else if (event.actionMasked == MotionEvent.ACTION_UP && mode == 1) {
                        // single finger tap — toggle play/pause
                        val dx = abs(event.rawX - initialX)
                        val dy = abs(event.rawY - initialY)
                        if (dx < touchSlop && dy < touchSlop) {
                            togglePlayback()
                        }
                    }
                    // Restore default layer type after gesture ends
                    v.setLayerType(View.LAYER_TYPE_NONE, null)
                    mode = 0
                    hideRotationTooltip(v.rotation)
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    if (v.tag == STICKER_TAG) {
                        stickerTrashHot = false
                        finishStickerDrag(v)
                    }
                    v.setLayerType(View.LAYER_TYPE_NONE, null)
                    mode = 0
                    hideRotationTooltip(v.rotation)
                    true
                }

                else -> false
            }
        }
    }

    private fun clampImageTranslation(view: View, translationX: Float, translationY: Float): Pair<Float, Float> {
        val parent = view.parent as? ViewGroup ?: return translationX to translationY
        if (view.width <= 0 || view.height <= 0 || parent.width <= 0 || parent.height <= 0) {
            return translationX to translationY
        }

        val scaleX = abs(view.scaleX)
        val scaleY = abs(view.scaleY)
        val radians = Math.toRadians(view.rotation.toDouble())
        val halfWidth = (
            abs(cos(radians)).toFloat() * view.width * scaleX +
                abs(sin(radians)).toFloat() * view.height * scaleY
            ) / 2f
        val halfHeight = (
            abs(sin(radians)).toFloat() * view.width * scaleX +
                abs(cos(radians)).toFloat() * view.height * scaleY
            ) / 2f

        val parentCenterX = parent.width / 2f
        val parentCenterY = parent.height / 2f
        val viewCenterX = view.left + view.width / 2f + translationX
        val viewCenterY = view.top + view.height / 2f + translationY
        val edgeOverlap = resources.displayMetrics.uiDensity

        val clampedCenterX = if (halfWidth * 2f < parent.width) {
            parentCenterX
        } else {
            viewCenterX.coerceIn(
                parent.width - halfWidth - edgeOverlap,
                halfWidth + edgeOverlap
            )
        }
        val clampedCenterY = if (halfHeight * 2f < parent.height) {
            parentCenterY
        } else {
            viewCenterY.coerceIn(
                parent.height - halfHeight - edgeOverlap,
                halfHeight + edgeOverlap
            )
        }

        return (clampedCenterX - view.left - view.width / 2f) to
            (clampedCenterY - view.top - view.height / 2f)
    }

    @SuppressLint("NewApi")
    private fun getRawDistance(event: MotionEvent): Float {
        val dx = event.getRawX(0) - event.getRawX(1)
        val dy = event.getRawY(0) - event.getRawY(1)
        return hypot(dx.toDouble(), dy.toDouble()).toFloat()
    }

    @SuppressLint("NewApi")
    private fun getRawAngle(event: MotionEvent): Float {
        val dx = (event.getRawX(1) - event.getRawX(0)).toDouble()
        val dy = (event.getRawY(1) - event.getRawY(0)).toDouble()
        return Math.toDegrees(atan2(dy, dx)).toFloat()
    }

    private fun showRotationTooltip(rotation: Float) {
        val degree = com.app.hihlo.utils.RotationSnap.label(rotation)
        rotationTooltip.text = degree
        findViewById<View>(R.id.llRotationContainer)?.apply {
            visibility = View.VISIBLE
            bringToFront()
        }
        rotationTooltip.visibility = View.VISIBLE
        rotationClose.visibility = View.VISIBLE
    }

    private fun hideRotationTooltip(rotation: Float) {
        val container = findViewById<View>(R.id.llRotationContainer)
        if (com.app.hihlo.utils.RotationSnap.isStraight(rotation)) {
            container?.visibility = View.GONE
            rotationTooltip.visibility = View.GONE
            rotationClose.visibility = View.GONE
        } else {
            container?.apply {
                visibility = View.VISIBLE
                bringToFront()
            }
            rotationTooltip.visibility = View.VISIBLE
            rotationClose.visibility = View.VISIBLE
        }
    }

    private fun trimVideoDirectly(sourceFile: File, outputFile: File, startMs: Long, endMs: Long): Boolean {
        var extractor: MediaExtractor? = null
        var muxer: MediaMuxer? = null
        try {
            extractor = MediaExtractor()
            extractor.setDataSource(sourceFile.absolutePath)
            val trackCount = extractor.trackCount
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val indexMap = HashMap<Int, Int>()
            for (i in 0 until trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                    val muxerTrack = muxer.addTrack(format)
                    indexMap[i] = muxerTrack
                }
            }
            muxer.start()

            val buffer = ByteBuffer.allocate(1024 * 1024)
            val bufferInfo = MediaCodec.BufferInfo()
            val startUs = startMs * 1000L
            val endUs = endMs * 1000L

            for ((extractorTrack, muxerTrack) in indexMap) {
                extractor.selectTrack(extractorTrack)
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                var firstSampleUs = -1L
                while (true) {
                    bufferInfo.size = extractor.readSampleData(buffer, 0)
                    if (bufferInfo.size < 0) break
                    val sampleTimeUs = extractor.sampleTime
                    if (sampleTimeUs < startUs) {
                        extractor.advance()
                        continue
                    }
                    if (endUs > startUs && sampleTimeUs > endUs) break
                    if (firstSampleUs == -1L) {
                        firstSampleUs = sampleTimeUs
                    }
                    bufferInfo.presentationTimeUs = (sampleTimeUs - firstSampleUs).coerceAtLeast(0L)
                    bufferInfo.flags = getSampleFlags(extractor)
                    muxer.writeSampleData(muxerTrack, buffer, bufferInfo)
                    extractor.advance()
                }
                extractor.unselectTrack(extractorTrack)
            }
            muxer.stop()
            return true
        } catch (e: Exception) {
            Log.e("ImageVideoConverter", "Direct trim failed: ${e.message}", e)
            return false
        } finally {
            extractor?.release()
            try { muxer?.release() } catch (_: Exception) {}
        }
    }

    /**
     * Background mode (Home's Story / Video upload): if the video needs to be
     * re-rendered, capture the edit as a [VideoExportSpec], hand it to
     * [BackgroundUploadManager] and close this screen right away. Home then
     * converts and uploads it while showing progress on the My Story avatar.
     * Returns false when nothing was handed over (normal flow continues).
     */
    private fun tryFinishWithBackgroundExport(): Boolean {
        if (!backgroundConvert || !isVideoMedia || isRecording || recordingTriggered) return false
        val sourceUri = originalVideoUri ?: return false

        val hasTextOrStickers = overlayContainer.childCount > 0
        val hasFilter = filterOverlay.colorFilter != null
        val hasCustomMusic = customMusicLocalFile != null || customMusicUrl != null
        val isTrimmed = trimStartMs > 0L || (trimEndMs > 0L && trimEndMs < originalVideoDurationMs && (originalVideoDurationMs - trimEndMs) > 1000L)
        // A Clip is always rendered into the 9:16 frame exactly as placed (Ajay 2026-12-16).
        val hasVideoZoom = currentVideoScale != 1f || videoTransX != 0f || videoTransY != 0f || minVideoScale > 1f ||
            isClipVideo
        // A phone camera video (15-50 Mbps) is far too big to upload as it is,
        // even with no edits: the server answered 413 "file too large" for a
        // 1:00 story. Re-encode it at ~3.5 Mbps like Instagram.
        val needsCompression = com.app.hihlo.upload.VideoExporter.needsCompression(this, sourceUri)
        if (!hasTextOrStickers && !hasFilter && !hasVideoZoom && !isTrimmed && !hasCustomMusic && !audioMuted &&
            !needsCompression
        ) {
            // Nothing to render: the existing flow just returns the file.
            return false
        }

        // Same crop frame as the on-screen recorder: mediaContainer inset by 16dp.
        val insetPx = cropInsetPx.toInt()
        val cropW = (mediaContainer.width - 2 * insetPx)
        val cropH = (mediaContainer.height - 2 * insetPx)
        if (cropW <= 0 || cropH <= 0) return false

        val outW = 1080
        val k = outW.toFloat() / cropW
        val outH = (((cropH * k).toInt()) / 2) * 2

        // Displayed (RESIZE_MODE_FIT) size of the video inside the PlayerView.
        val surface = playerView.videoSurfaceView
        val contentW = if (videoContentW > 1f) videoContentW else (surface?.width ?: 0).toFloat()
        val contentH = if (videoContentH > 1f) videoContentH else (surface?.height ?: 0).toFloat()
        if (contentW <= 0f || contentH <= 0f) return false

        // Media3 first fits the video into the output frame; scale that up to
        // the on-screen size (content size x pinch zoom, in output pixels).
        val videoAspect = contentW / contentH
        val outAspect = outW.toFloat() / outH
        val fittedW = if (videoAspect > outAspect) outW.toFloat() else outH * videoAspect
        val scale = (contentW * currentVideoScale * k) / fittedW

        val colorMatrix = (filterOverlay.colorFilter as? android.graphics.ColorMatrixColorFilter)
            ?.let { filter -> android.graphics.ColorMatrix().also { filter.getColorMatrix(it) } }

        val overlayBitmap: Bitmap? = if (hasTextOrStickers) {
            try {
                Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888).also { bmp ->
                    val canvas = Canvas(bmp)
                    canvas.scale(k, k)
                    // Overlay positions are in mediaContainer coordinates.
                    canvas.translate(-insetPx.toFloat(), -insetPx.toFloat())
                    overlayContainer.draw(canvas)
                }
            } catch (e: Exception) {
                Log.e("ImageVideoConverter", "Overlay capture failed", e)
                null
            }
        } else {
            null
        }

        val clipEnd = if (trimEndMs > trimStartMs && trimEndMs < originalVideoDurationMs) trimEndMs else 0L

        val spec = VideoExportSpec(
            sourceUri = sourceUri,
            outWidth = outW,
            outHeight = outH,
            layout = Presentation.LAYOUT_SCALE_TO_FIT,
            scale = scale,
            translateX = videoTransX * k,
            translateY = videoTransY * k,
            colorMatrix = colorMatrix,
            overlayBitmap = overlayBitmap,
            clipStartMs = trimStartMs.coerceAtLeast(0L),
            clipEndMs = clipEnd,
            musicFile = if (audioMuted) null else customMusicLocalFile,
            musicUrl = if (audioMuted) null else customMusicUrl,
            muteAudio = audioMuted
        )

        BackgroundUploadManager.setPendingExport(spec)
        player?.pause()
        savedUri = sourceUri
        mediaType = "video"
        finalizeData()
        return true
    }

    private fun startRecordingWithTrimRange() {
        if (recordingTriggered) return
        recordingTriggered = true
        progressHandler.removeCallbacksAndMessages(null)

        val hasTextOrStickers = overlayContainer.childCount > 0
        val hasFilter = filterOverlay.colorFilter != null
        val hasCustomMusic = customMusicLocalFile != null
        val isTrimmed = trimStartMs > 0L || (trimEndMs > 0L && trimEndMs < originalVideoDurationMs && (originalVideoDurationMs - trimEndMs) > 1000L)
        // If the user zoomed/panned the video, skip the clean path so the scale transform is baked in
        // Also force recording path when video is not natively portrait (minVideoScale > 1f),
        // so the letterboxed crop is baked in rather than uploading the raw landscape file.
        // A Clip is always rendered into the 9:16 frame exactly as placed (Ajay 2026-12-16).
        val hasVideoZoom = currentVideoScale != 1f || videoTransX != 0f || videoTransY != 0f || minVideoScale > 1f ||
            isClipVideo

        // Clean video upload (no overlays, filters, or zoom)
        if (!hasTextOrStickers && !hasFilter && !hasVideoZoom) {
            val sourceFile = if (originalVideoUri?.scheme == "file" || originalVideoUri?.path?.startsWith("/") == true) {
                val f = File(originalVideoUri?.path ?: "")
                if (f.exists() && f.length() > 0) f else MediaUtils.uriToFile(originalVideoUri!!, this)
            } else {
                MediaUtils.uriToFile(originalVideoUri!!, this)
            }

            if (isTrimmed) {
                showVideoConvertingPercentage(true)
                val trimmedFile = File(cacheDir, "HiHlo_Trim_${System.currentTimeMillis()}.mp4")
                val success = trimVideoDirectly(sourceFile, trimmedFile, trimStartMs, trimEndMs)
                val finalFile = if (success && trimmedFile.exists() && trimmedFile.length() > 0) trimmedFile else sourceFile

                if (hasCustomMusic) {
                    muxVideoWithCustomAudio(finalFile, customMusicLocalFile!!)
                } else {
                    showVideoConvertingPercentage(false)
                    useFinalFile(finalFile)
                }
                return
            } else {
                if (hasCustomMusic) {
                    showVideoConvertingPercentage(true)
                    muxVideoWithCustomAudio(sourceFile, customMusicLocalFile!!)
                } else {
                    useFinalFile(sourceFile)
                }
                return
            }
        }

        var segmentDurationMs = trimEndMs - trimStartMs
        if (segmentDurationMs <= 0L) {
            trimStartMs = 0L
            if (originalVideoDurationMs <= 0L) {
                originalVideoDurationMs = player?.duration?.takeIf { it > 0 } ?: 5000L
            }
            trimEndMs = minOf(originalVideoDurationMs, maxClipMs())
            segmentDurationMs = trimEndMs
        }
        player?.repeatMode = Player.REPEAT_MODE_OFF
        player?.volume = 0f
        player?.seekTo(trimStartMs)
        player?.playWhenReady = true
        player?.play()

        mediaContainer.post {
            waitForValidDimensions(segmentDurationMs)
        }
    }

    private fun waitForValidDimensions(durationMs: Long) {
        if (mediaContainer.width > 0 && mediaContainer.height > 0 &&
            overlayContainer.width > 0 && overlayContainer.height > 0
        ) {
            startAndAutoSaveVideo(durationMs)
        } else {
            mediaContainer.post {
                waitForValidDimensions(durationMs)
            }
        }
    }

    private fun startAndAutoSaveVideo(durationMs: Long) {
        showVideoConvertingPercentage(true)
        // Record only the inner crop frame (16dp inset from each side of mediaContainer).
        // This ensures the exported video matches exactly what the white frame shows.
        val insetPx = cropInsetPx.toInt()
        val cropW = (mediaContainer.width - 2 * insetPx).coerceAtLeast(4)
        val cropH = (mediaContainer.height - 2 * insetPx).coerceAtLeast(4)
        val width = (cropW / 2) * 2   // must be even for H.264 encoding
        val height = (cropH / 2) * 2
        if (width <= 0 || height <= 0) {
            showVideoConvertingPercentage(false)
            Toast.makeText(this, "Invalid view size. Please try again.", Toast.LENGTH_SHORT).show()
            recordingTriggered = false
            return
        }
        val videoFile = File(cacheDir, "HiHlo_${System.currentTimeMillis()}.mp4")
        try {
            mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else MediaRecorder()
            mediaRecorder?.apply {
                setVideoSource(MediaRecorder.VideoSource.SURFACE)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                setVideoSize(width, height)
                setVideoFrameRate(30)
                setVideoEncodingBitRate(com.app.hihlo.upload.VideoExporter.TARGET_VIDEO_BITRATE)
                setOutputFile(videoFile.absolutePath)
                prepare()
                start()
            }
        } catch (e: Exception) {
            Log.e("ImageVideoConverter", "MediaRecorder start failed", e)
            showVideoConvertingPercentage(false)
            Toast.makeText(this, "Cannot start recording: ${e.message}", Toast.LENGTH_LONG).show()
            cleanupRecorder()
            recordingTriggered = false
            return
        }

        isRecording = true
        tvShare.isEnabled = false
        tvShare.text = "Converting"

        val recordingSurface = mediaRecorder!!.surface
        renderThread = HandlerThread("VideoRenderThread")
        renderThread?.start()
        val renderHandler = Handler(renderThread!!.looper)
        val frameInterval = 1000L / 30L // 30 FPS

        val textureView = playerView.videoSurfaceView as? TextureView
        val filterPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            if (filterOverlay.colorFilter != null) {
                colorFilter = filterOverlay.colorFilter
            }
        }

        var lastValidVideoBmp: Bitmap? = null

        val renderRunnable = object : Runnable {
            override fun run() {
                if (!isRecording) return
                try {
                    val canvas = recordingSurface.lockHardwareCanvas()
                    if (canvas != null) {
                        canvas.drawColor(Color.BLACK)

                        val bg = findViewById<View>(R.id.bgView)
                        bg?.setBackgroundColor(Color.BLACK)
                        bg?.draw(canvas)

                        val currentBmp = textureView?.bitmap
                        if (currentBmp != null) {
                            lastValidVideoBmp?.recycle()
                            lastValidVideoBmp = currentBmp
                        }

                        val drawBmp = currentBmp ?: lastValidVideoBmp
                        if (drawBmp != null) {
                            val bmpW = drawBmp.width.toFloat()
                            val bmpH = drawBmp.height.toFloat()

                            // Detect if the bitmap needs rotation correction.
                            // When the hardware codec delivers landscape frames for a "portrait"
                            // video with rotation metadata, bmpW > bmpH but the display is portrait.
                            // Rotate the canvas so the export frames match the correct orientation.
                            val rotDeg = if (bmpW > bmpH && videoSourceRotation != 0)
                                videoSourceRotation.toFloat() else 0f
                            val isSwapped = rotDeg == 90f || rotDeg == 270f

                            // Effective bitmap dimensions after applying rotation
                            val effW = if (isSwapped) bmpH else bmpW
                            val effH = if (isSwapped) bmpW else bmpH

                            // Mirror the display transform exactly:
                            //   currentVideoScale = playerView.scaleX/scaleY in the display
                            //   videoTransX/Y     = playerView.translationX/Y in the display
                            // The TextureView bitmap is the playerView content at RESIZE_MODE_FIT
                            // (unaffected by scaleX/scaleY). Drawing it at currentVideoScale on the
                            // crop-frame canvas clips the 16dp border strips automatically.
                            val scale = currentVideoScale

                            val drawBmpW = if (isSwapped) effH * scale else effW * scale
                            val drawBmpH = if (isSwapped) effW * scale else effH * scale

                            val cx = width / 2f   // center of crop-frame canvas
                            val cy = height / 2f

                            canvas.save()
                            canvas.translate(cx + videoTransX, cy + videoTransY)
                            if (rotDeg != 0f) canvas.rotate(rotDeg)
                            canvas.drawBitmap(
                                drawBmp, null,
                                RectF(-drawBmpW / 2f, -drawBmpH / 2f, drawBmpW / 2f, drawBmpH / 2f),
                                filterPaint
                            )
                            canvas.restore()
                        } else {
                            // Fallback: direct view draw on crop-frame-sized canvas
                            canvas.save()
                            playerView.draw(canvas)
                            canvas.restore()
                        }

                        if (overlayContainer.childCount > 0) {
                            // Shift by -inset so sticker/text positions (in mediaContainer coords)
                            // align correctly with the smaller crop-frame canvas.
                            canvas.save()
                            canvas.translate(-insetPx.toFloat(), -insetPx.toFloat())
                            overlayContainer.draw(canvas)
                            canvas.restore()
                        }

                        recordingSurface.unlockCanvasAndPost(canvas)
                    }
                } catch (e: Exception) {
                    Log.e("ImageVideoConverter", "Frame drawing error", e)
                }
                renderHandler.postDelayed(this, frameInterval)
            }
        }
        renderHandler.post(renderRunnable)

        Handler(Looper.getMainLooper()).postDelayed({
            stopVideoRecording(videoFile, durationMs)
        }, durationMs.coerceAtLeast(1000L))
    }

    private fun stopVideoRecording(videoFile: File, originalDurationMs: Long) {
        if (!isRecording) return
        isRecording = false
        renderThread?.quitSafely()
        renderThread = null

        try {
            mediaRecorder?.stop()
        } catch (_: Exception) {
        }
        cleanupRecorder()
        player?.playWhenReady = false
        Handler(Looper.getMainLooper()).postDelayed({
            if (customMusicLocalFile != null) {
                muxVideoWithCustomAudio(videoFile, customMusicLocalFile!!)
            } else {
                muxVideoWithOriginalAudio(videoFile, originalDurationMs)
            }
        }, 100)
    }

    private fun cleanupRecorder() {
        try {
            mediaRecorder?.release()
        } catch (_: Exception) {
        }
        mediaRecorder = null
    }

    private fun muxVideoWithOriginalAudio(silentVideoFile: File, durationMs: Long) {
        val outputFile = File(cacheDir, "HiHlo_Final_${System.currentTimeMillis()}.mp4")
        var muxer: MediaMuxer? = null
        var videoExtractor: MediaExtractor? = null
        var audioExtractor: MediaExtractor? = null
        try {
            if (originalVideoUri == null) throw Exception("Original video URI is null")
            videoExtractor = MediaExtractor()
            videoExtractor.setDataSource(silentVideoFile.absolutePath)
            val videoTrackIndex = (0 until videoExtractor.trackCount).firstOrNull { index ->
                val format = videoExtractor.getTrackFormat(index)
                format.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: throw Exception("No video track found in recorded file")
            audioExtractor = MediaExtractor()
            try {
                val fd = contentResolver.openFileDescriptor(originalVideoUri!!, "r")
                if (fd != null) {
                    audioExtractor.setDataSource(fd.fileDescriptor)
                } else {
                    audioExtractor.setDataSource(this@ImageVideoConverter, originalVideoUri!!, null)
                }
            } catch (e: Exception) {
                audioExtractor.setDataSource(this@ImageVideoConverter, originalVideoUri!!, null)
            }
            val audioTrackIndex = (0 until audioExtractor.trackCount).firstOrNull { index ->
                val format = audioExtractor.getTrackFormat(index)
                format.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            }
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val videoFormat = videoExtractor.getTrackFormat(videoTrackIndex)
            val videoTrack = muxer.addTrack(videoFormat)
            videoExtractor.selectTrack(videoTrackIndex)
            var audioTrack = -1
            if (audioTrackIndex != null) {
                val audioFormat = audioExtractor.getTrackFormat(audioTrackIndex)
                audioTrack = muxer.addTrack(audioFormat)
                audioExtractor.selectTrack(audioTrackIndex)
            }
            muxer.start()
            val buffer = ByteBuffer.allocate(1024 * 1024)
            val bufferInfo = MediaCodec.BufferInfo()
            while (true) {
                bufferInfo.size = videoExtractor.readSampleData(buffer, 0)
                if (bufferInfo.size < 0) break
                bufferInfo.presentationTimeUs = videoExtractor.sampleTime
                bufferInfo.flags = getSampleFlags(videoExtractor)
                muxer.writeSampleData(videoTrack, buffer, bufferInfo)
                videoExtractor.advance()
            }
            if (audioTrack != -1) {
                val startUs = trimStartMs * 1000L
                val endUs = trimEndMs * 1000L
                audioExtractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                var firstAudioSampleTimeUs = -1L
                while (true) {
                    bufferInfo.size = audioExtractor.readSampleData(buffer, 0)
                    if (bufferInfo.size < 0) break
                    val currentSampleTime = audioExtractor.sampleTime
                    if (currentSampleTime < startUs) {
                        audioExtractor.advance()
                        continue
                    }
                    if (endUs > startUs && currentSampleTime > endUs) break
                    if (firstAudioSampleTimeUs == -1L) {
                        firstAudioSampleTimeUs = currentSampleTime
                    }
                    bufferInfo.presentationTimeUs = (currentSampleTime - firstAudioSampleTimeUs).coerceAtLeast(0L)
                    bufferInfo.flags = getSampleFlags(audioExtractor)
                    muxer.writeSampleData(audioTrack, buffer, bufferInfo)
                    audioExtractor.advance()
                }
            }
            muxer.stop()
            useFinalFile(outputFile)
        } catch (e: Exception) {
            Log.e("ImageVideoConverter", "Muxing failed", e)
            Toast.makeText(this, "Failed to add audio: ${e.message}", Toast.LENGTH_LONG).show()
            useFinalFile(silentVideoFile)
        } finally {
            videoExtractor?.release()
            audioExtractor?.release()
            try {
                muxer?.release()
            } catch (_: Exception) {
            }
            silentVideoFile.delete()
        }
    }

    private fun getSampleFlags(extractor: MediaExtractor): Int {
        return try {
            extractor.sampleFlags
        } catch (e: Exception) {
            0
        }
    }

    private fun useFinalFile(videoFile: File) {
        try {
            if (!videoFile.exists() || videoFile.length() == 0L) {
                throw Exception("Video file is empty")
            }
            val authority = "${packageName}.provider"
            val contentUri = FileProvider.getUriForFile(this, authority, videoFile)
            savedUri = contentUri
            mediaType = "video"
            recordingTriggered = false
            showVideoConvertingPercentage(false)
            tvShare.isEnabled = true
            tvShare.text = "Share"
            Handler(Looper.getMainLooper()).post {
                finalizeData()
            }
        } catch (e: Exception) {
            Log.e("ImageVideoConverter", "File provider error", e)
            showVideoConvertingPercentage(false)
            recordingTriggered = false
            tvShare.isEnabled = true
            tvShare.text = "Share"
            Toast.makeText(this, "Failed to save video", Toast.LENGTH_LONG).show()
        }
    }

    private suspend fun captureViewWithPixelCopy(view: View): Bitmap? = kotlin.coroutines.suspendCoroutine { cont ->
        val window = window ?: run {
            cont.resume(null)
            return@suspendCoroutine
        }
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val location = IntArray(2)
        view.getLocationInWindow(location)
        val rect = android.graphics.Rect(location[0], location[1], location[0] + view.width, location[1] + view.height)

        android.view.PixelCopy.request(window, rect, bitmap, { copyResult ->
            if (copyResult == android.view.PixelCopy.SUCCESS) {
                cont.resume(bitmap)
            } else {
                bitmap.recycle()
                cont.resume(null)
            }
        }, Handler(Looper.getMainLooper()))
    }

    private fun saveFinalImage() {
        showVideoConvertingPercentage(true)
        tvShare.text = "Converting"
        tvShare.isEnabled = false

        lifecycleScope.launch {
            try {
                val contentUri = withContext(Dispatchers.Main) {
                    // 1. Temporarily hide UI chrome that must NOT appear in the saved image
                    val chromViews = listOfNotNull(
                        findViewById(R.id.llRotationContainer), rotationTooltip, rotationClose, llTopTools, 
                        tvShare, btnNext, ivBack, rvFilters, btnOk, btnDone, btnPlayPause, tvTime, videoTrimmerView,
                        findViewById(R.id.statusBarBackground), findViewById(R.id.bottomBarBackground),
                        findViewById(R.id.topActionBarBg), findViewById(R.id.storyShareBar),
                        findViewById(R.id.drawControls), btnNextEdit, btnNextVideo,
                        findViewById(R.id.etStoryCaption), btnMuteUnmute
                    )
                    val originalVisibilities = chromViews.map { it.visibility }
                    chromViews.forEach { it.visibility = View.INVISIBLE }
                    
                    // Wait for the views to be fully hidden on screen
                    kotlinx.coroutines.delay(150)

                    // 2. Capture exactly the 9:16 story card (photo + text + stickers),
                    //    without its rounded clip so the corners aren't black.
                    mediaContainer.clipToOutline = false
                    overlayContainer.clipToOutline = false
                    kotlinx.coroutines.delay(50)
                    val captured: Bitmap? = try {
                        captureViewWithPixelCopy(mediaContainer)
                    } finally {
                        mediaContainer.clipToOutline = true
                        overlayContainer.clipToOutline = true
                    }
                    val bmp = captured ?: throw Exception("PixelCopy failed")

                    // 3. Restore chrome
                    chromViews.forEachIndexed { index, view -> 
                        view.visibility = originalVisibilities[index]
                    }

                    // 4. Save to file on IO thread
                    val imageFile = withContext(Dispatchers.IO) {
                        val file = File(cacheDir, "HiHlo_${System.currentTimeMillis()}.jpg")
                        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 100, it) }
                        bmp.recycle()
                        file
                    }

                    FileProvider.getUriForFile(this@ImageVideoConverter, "${packageName}.provider", imageFile)
                }

                savedUri = contentUri
                mediaType = "image"
                tvShare.text = "Share"
                tvShare.isEnabled = true
                recordingTriggered = false
                finalizeData()
            } catch (e: Exception) {
                Log.e("ImageVideoConverter", "saveFinalImage error", e)
                showVideoConvertingPercentage(false)
                tvShare.text = "Share"
                tvShare.isEnabled = true
                Toast.makeText(this@ImageVideoConverter, "Failed to save image", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun finalizeData() {
        if (selectedCoverBitmap != null) {
            try {
                val coverFile = File(cacheDir, "cover_HiHlo_${System.currentTimeMillis()}.jpg")
                val fos = FileOutputStream(coverFile)
                selectedCoverBitmap?.compress(Bitmap.CompressFormat.JPEG, 95, fos)
                fos.flush()
                fos.close()
                customCoverFile = coverFile
                RTVariable.COVER_PHOTO_PATH = coverFile.absolutePath
                val authority = "${packageName}.provider"
                val coverUri = FileProvider.getUriForFile(this@ImageVideoConverter, authority, coverFile)
                RTVariable.COVER_PHOTO_URI = coverUri.toString()
            } catch (e: Exception) {
                Log.e("ImageVideoConverter", "Error saving cover file in finalizeData", e)
            }
        }
        setResult(RESULT_OK, Intent().apply {
            putExtra("uri", savedUri?.toString() ?: "")
            putExtra("type", mediaType)
            putExtra("headline_caption", headlineCaption)
            customCoverFile?.let { coverFile ->
                val authority = "${packageName}.provider"
                val coverUri = FileProvider.getUriForFile(this@ImageVideoConverter, authority, coverFile)
                putExtra("cover_uri", coverUri.toString())
                putExtra("cover_path", coverFile.absolutePath)
                RTVariable.COVER_PHOTO_PATH = coverFile.absolutePath
                RTVariable.COVER_PHOTO_URI = coverUri.toString()
            }
        })
        captionDialog?.dismiss()
        finish()
    }

    private fun showEditCoverDialog(onCoverConfirmed: (Bitmap) -> Unit) {
        val editCoverDialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val view = layoutInflater.inflate(R.layout.pop_up_edit_cover, null)
        editCoverDialog.setContentView(view)
        editCoverDialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.BLACK))
        }

        val navBarSpacer = view.findViewById<View>(R.id.navBarSpacer)
        val applyDialogInsets: (WindowInsetsCompat) -> Unit = { insets ->
            val navInsets = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            val sysInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val bottomInset = maxOf(navInsets.bottom, sysInsets.bottom)
            val lp = navBarSpacer?.layoutParams
            if (lp != null && lp.height != bottomInset) {
                lp.height = bottomInset
                navBarSpacer.layoutParams = lp
            }
        }
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            applyDialogInsets(insets)
            insets
        }
        ViewCompat.requestApplyInsets(view)
        ViewCompat.getRootWindowInsets(window.decorView)?.let { applyDialogInsets(it) }
        view.post {
            ViewCompat.getRootWindowInsets(view)?.let { applyDialogInsets(it) }
        }

        val ivBack = view.findViewById<ImageView>(R.id.ivBack)
        val tvDone = view.findViewById<TextView>(R.id.tvDone)
        val ivCoverPreview = view.findViewById<ImageView>(R.id.ivCoverPreview)
        val coverOverlayContainer = view.findViewById<FrameLayout>(R.id.coverOverlayContainer)
        val btnCoverAddText = view.findViewById<TextView>(R.id.btnCoverAddText)
        val filmstripContainer = view.findViewById<FrameLayout>(R.id.filmstripContainer)
        val llThumbnails = view.findViewById<LinearLayout>(R.id.llThumbnails)
        val selectionIndicator = view.findViewById<View>(R.id.selectionIndicator)
        val btnCameraRoll = view.findViewById<TextView>(R.id.btnCameraRoll)

        var tempSelectedCover: Bitmap? = selectedCoverBitmap

        if (tempSelectedCover != null) {
            ivCoverPreview.setImageBitmap(tempSelectedCover)
        }

        btnCoverAddText?.setOnClickListener {
            showFullscreenTextDialog { userText, color, typeface, spSize ->
                addCoverTextOverlay(coverOverlayContainer, userText, color, typeface, spSize)
            }
        }

        val getFinalCoverBitmap: () -> Bitmap? = {
            val base = tempSelectedCover ?: selectedCoverBitmap
            if (base != null && coverOverlayContainer != null && coverOverlayContainer.childCount > 0) {
                val result = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(result)
                canvas.drawBitmap(base, 0f, 0f, null)

                val cw = coverOverlayContainer.width.toFloat()
                val ch = coverOverlayContainer.height.toFloat()
                if (cw > 0f && ch > 0f) {
                    canvas.save()
                    canvas.scale(base.width.toFloat() / cw, base.height.toFloat() / ch)
                    coverOverlayContainer.draw(canvas)
                    canvas.restore()
                }
                result
            } else {
                base
            }
        }

        ivBack.setOnClickListener {
            editCoverDialog.dismiss()
        }

        tvDone.setOnClickListener {
            val finalBmp = getFinalCoverBitmap()
            if (finalBmp != null) {
                selectedCoverBitmap = finalBmp
                onCoverConfirmed(finalBmp)
                saveCoverBitmapToCache(finalBmp)
            }
            editCoverDialog.dismiss()
        }

        if (isVideoMedia && originalVideoUri != null) {
            filmstripContainer.visibility = View.VISIBLE
            val numFrames = 8

            lifecycleScope.launch(Dispatchers.IO) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(this@ImageVideoConverter, originalVideoUri)
                    val startUs = trimStartMs * 1000L
                    val endUs = if (trimEndMs > trimStartMs && trimEndMs < originalVideoDurationMs) {
                        trimEndMs * 1000L
                    } else {
                        (originalVideoDurationMs * 1000L).coerceAtLeast(startUs + 1000L)
                    }
                    val stepUs = ((endUs - startUs) / numFrames).coerceAtLeast(1L)
                    val frames = mutableListOf<Bitmap>()

                    for (i in 0 until numFrames) {
                        val timeUs = startUs + i * stepUs
                        val frame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        if (frame != null) {
                            frames.add(frame)
                        }
                    }

                    withContext(Dispatchers.Main) {
                        llThumbnails.removeAllViews()
                        val totalW = filmstripContainer.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
                        val indW = totalW / numFrames
                        selectionIndicator.layoutParams = FrameLayout.LayoutParams(indW, FrameLayout.LayoutParams.MATCH_PARENT)

                        frames.forEachIndexed { index, bmp ->
                            val iv = ImageView(this@ImageVideoConverter).apply {
                                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                                scaleType = ImageView.ScaleType.CENTER_CROP
                                setImageBitmap(bmp)
                                setOnClickListener {
                                    val indX = (index * (filmstripContainer.width.toFloat() / numFrames)).coerceAtLeast(0f)
                                    selectionIndicator.animate().translationX(indX).setDuration(120).start()

                                    val composite = compositeOverlaysOnFrame(bmp)
                                    tempSelectedCover = composite
                                    ivCoverPreview.setImageBitmap(composite)
                                }
                            }
                            llThumbnails.addView(iv)
                        }
                    }
                } catch (e: Exception) {
                    Log.e("ImageVideoConverter", "Error generating filmstrip", e)
                } finally {
                    try { retriever.release() } catch (_: Exception) {}
                }
            }

            filmstripContainer.setOnTouchListener { _, event ->
                val totalW: Float = filmstripContainer.width.toFloat()
                if (totalW <= 0f) return@setOnTouchListener false
                val indW: Float = if (selectionIndicator.width > 0) selectionIndicator.width.toFloat() else (totalW / numFrames.toFloat())
                val maxTranslation: Float = (totalW - indW).coerceAtLeast(0f)

                when (event.action) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                        val clampedX: Float = (event.x - indW / 2f).coerceIn(0f, maxTranslation)
                        selectionIndicator.translationX = clampedX

                        val fraction: Float = if (maxTranslation > 0f) (clampedX / maxTranslation).coerceIn(0f, 1f) else 0f
                        val startUs = trimStartMs * 1000L
                        val endUs = if (trimEndMs > trimStartMs && trimEndMs < originalVideoDurationMs) {
                            trimEndMs * 1000L
                        } else {
                            (originalVideoDurationMs * 1000L).coerceAtLeast(startUs + 1000L)
                        }
                        val targetTimeUs = startUs + (fraction * (endUs - startUs).toFloat()).toLong()

                        lifecycleScope.launch(Dispatchers.IO) {
                            val r = MediaMetadataRetriever()
                            try {
                                r.setDataSource(this@ImageVideoConverter, originalVideoUri)
                                val frame = r.getFrameAtTime(targetTimeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                                if (frame != null) {
                                    val composite = compositeOverlaysOnFrame(frame)
                                    withContext(Dispatchers.Main) {
                                        tempSelectedCover = composite
                                        ivCoverPreview.setImageBitmap(composite)
                                    }
                                }
                            } catch (_: Exception) {} finally {
                                try { r.release() } catch (_: Exception) {}
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
                    else -> false
                }
            }
        } else {
            filmstripContainer.visibility = View.GONE
        }

        btnCameraRoll.setOnClickListener {
            showCoverSourceChooser { source ->
                if (source == "camera") {
                    try {
                        val cameraFile = File(cacheDir, "camera_cover_${System.currentTimeMillis()}.jpg")
                        val uri = FileProvider.getUriForFile(this@ImageVideoConverter, "${packageName}.provider", cameraFile)
                        tempCameraUri = uri
                        onCoverImagePickedCallback = { pickedUri ->
                            loadPickedCoverImage(pickedUri) { composite ->
                                tempSelectedCover = composite
                                ivCoverPreview.setImageBitmap(composite)
                            }
                        }
                        coverCameraLauncher.launch(uri)
                    } catch (e: Exception) {
                        Toast.makeText(this@ImageVideoConverter, "Cannot open camera: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    onCoverImagePickedCallback = { pickedUri ->
                        loadPickedCoverImage(pickedUri) { composite ->
                            tempSelectedCover = composite
                            ivCoverPreview.setImageBitmap(composite)
                        }
                    }
                    coverGalleryLauncher.launch("image/*")
                }
            }
        }

        editCoverDialog.show()
    }

    private fun showCoverSourceChooser(onSourceSelected: (String) -> Unit) {
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_cover_source_chooser, null)
        val dialog = Dialog(this).apply {
            setContentView(dialogView)
            setCancelable(true)
            setCanceledOnTouchOutside(true)
        }

        val btnTakePhoto = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnTakePhoto)
        val btnChooseGallery = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnChooseGallery)
        val btnCancel = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnCancel)

        btnTakePhoto?.setOnClickListener {
            dialog.dismiss()
            onSourceSelected("camera")
        }

        btnChooseGallery?.setOnClickListener {
            dialog.dismiss()
            onSourceSelected("gallery")
        }

        btnCancel?.setOnClickListener {
            dialog.dismiss()
        }

        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            val displayMetrics = resources.displayMetrics
            val width = (displayMetrics.widthPixels * 0.88).toInt()
            setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.CENTER)
        }

        dialog.show()
    }

    private fun loadPickedCoverImage(uri: Uri, onLoaded: (Bitmap) -> Unit) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val inputStream = contentResolver.openInputStream(uri)
                val bmp = BitmapFactory.decodeStream(inputStream)
                inputStream?.close()
                if (bmp != null) {
                    val composite = compositeOverlaysOnFrame(bmp)
                    withContext(Dispatchers.Main) {
                        onLoaded(composite)
                    }
                }
            } catch (e: Exception) {
                Log.e("ImageVideoConverter", "Failed to load picked cover image", e)
            }
        }
    }

    private fun compositeOverlaysOnFrame(baseBmp: Bitmap): Bitmap {
        val container = overlayContainer
        val w = container.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val h = container.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels

        val resultBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(resultBmp)
        canvas.drawColor(Color.BLACK)

        val bmpW = baseBmp.width.toFloat()
        val bmpH = baseBmp.height.toFloat()
        val baseScale = maxOf(w.toFloat() / bmpW, h.toFloat() / bmpH)
        // Clip (Ajay 2026-12-16): the cover is the frame exactly as placed in the 9:16 frame
        // (its on-screen size, black above / below), the same as the uploaded video.
        // Clip and Story (Ajay 2026-12-17): the TextureView frame is the on-screen (fit) size of
        // the video, so its on-screen size x pinch zoom is exactly what the editor shows. The
        // old fill-scale x zoom applied the zoom twice: a Story's caption preview / cover was
        // a much bigger zoom than the editor and ignored a pinch-out (Ajay's recording).
        val scale = if ((isClipVideo || isStory) && isVideoMedia && videoContentW > 1f) (videoContentW / bmpW) * currentVideoScale
            else baseScale * (if (isVideoMedia) currentVideoScale else 1f)
        val scaledW = bmpW * scale
        val scaledH = bmpH * scale
        val cx = w / 2f + (if (isVideoMedia) videoTransX else 0f)
        val cy = h / 2f + (if (isVideoMedia) videoTransY else 0f)

        val destRect = RectF(cx - scaledW / 2f, cy - scaledH / 2f, cx + scaledW / 2f, cy + scaledH / 2f)
        canvas.drawBitmap(baseBmp, null, destRect, Paint(Paint.FILTER_BITMAP_FLAG))

        if (filterOverlay.colorFilter != null) {
            val filterPaint = Paint().apply { colorFilter = filterOverlay.colorFilter }
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), filterPaint)
        }

        container.draw(canvas)
        return resultBmp
    }

    private fun saveCoverBitmapToCache(bmp: Bitmap) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val coverFile = File(cacheDir, "cover_HiHlo_${System.currentTimeMillis()}.jpg")
                val fos = FileOutputStream(coverFile)
                bmp.compress(Bitmap.CompressFormat.JPEG, 90, fos)
                fos.close()
                customCoverFile = coverFile
                RTVariable.COVER_PHOTO_PATH = coverFile.absolutePath
                val authority = "${packageName}.provider"
                val coverUri = FileProvider.getUriForFile(this@ImageVideoConverter, authority, coverFile)
                RTVariable.COVER_PHOTO_URI = coverUri.toString()
            } catch (e: Exception) {
                Log.e("ImageVideoConverter", "Error saving cover file", e)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        player?.let {
            wasPlayingBeforeBackground = it.isPlaying
            wasMutedBeforeBackground = it.volume == 0f
            if (it.isPlaying) it.pause()
        }
    }

    override fun onResume() {
        super.onResume()
        // The app sets every status bar to black on resume; Story / Clip pages keep the
        // page grey behind the clock and battery (Ajay 2026-12-18).
        if (isStory || isClipVideo) window.statusBarColor = STORY_PAGE_GREY
        player?.let {
            if (wasMutedBeforeBackground) {
                it.volume = 0f
                btnMuteUnmute.setImageResource(R.drawable.volume_unmute)
            } else {
                it.volume = 1f
                btnMuteUnmute.setImageResource(R.drawable.volume_mute)
            }
            if (isVideoMedia && wasPlayingBeforeBackground && !isRecording) {
                it.play()
            }
        }
        wasPlayingBeforeBackground = false
    }

    override fun onStop() {
        super.onStop()
        player?.let {
            wasPlayingBeforeBackground = it.isPlaying
            wasMutedBeforeBackground = it.volume == 0f
            if (it.isPlaying) it.pause()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        progressHandler.removeCallbacksAndMessages(null)
        autoHideHandler.removeCallbacksAndMessages(null)
        player?.release()
        try {
            statusMediaPlayer?.release()
            statusMediaPlayer = null
        } catch (e: Exception) {
            e.printStackTrace()
        }
        cleanupRecorder()
        showVideoConvertingPercentage(false)
    }

    private fun showVideoConvertingPercentage(visible: Boolean) {
        if (visible) {
            videoConvertingPercentageDialog?.dismiss()
            videoConvertingPercentageDialog =
                VideoConvertingPercentageDialog(this, originalVideoDurationMs, true)
            videoConvertingPercentageDialog?.setCancelable(false)
            videoConvertingPercentageDialog?.show()
        } else {
            videoConvertingPercentageDialog?.dismiss()
            val btnUpload = captionDialog?.findViewById<AppCompatButton>(R.id.btnUpload)
            btnUpload?.isEnabled = true
        }
    }

    private fun formatTime(ms: Long): String {
        val totalSeconds = ms / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60

        return if (hours > 0) {
            String.format("%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%02d:%02d", minutes, seconds)
        }
    }

    private fun downloadCustomMusicAndProcess() {
        showVideoConvertingPercentage(true)
        tvShare.text = "Downloading audio..."
        tvShare.isEnabled = false
        val request = Request.Builder().url(customMusicUrl!!).build()
        val client = OkHttpClient()
        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                runOnUiThread {
                    showVideoConvertingPercentage(false)
                    tvShare.text = "Share"
                    tvShare.isEnabled = true
                    Toast.makeText(this@ImageVideoConverter, "Failed to download music", Toast.LENGTH_SHORT).show()
                }
            }

            override fun onResponse(call: Call, response: Response) {
                if (!response.isSuccessful) {
                    runOnUiThread {
                        showVideoConvertingPercentage(false)
                        tvShare.text = "Share"
                        tvShare.isEnabled = true
                        Toast.makeText(this@ImageVideoConverter, "Failed to download music", Toast.LENGTH_SHORT).show()
                    }
                    return
                }
                try {
                    val tempAudioFile = java.io.File(cacheDir, "temp_custom_audio_${System.currentTimeMillis()}.mp3")
                    val inputStream = response.body?.byteStream()
                    val outputStream = java.io.FileOutputStream(tempAudioFile)
                    inputStream?.copyTo(outputStream)
                    inputStream?.close()
                    outputStream.close()

                    runOnUiThread {
                        tvShare.text = "Converting..."
                        customMusicLocalFile = tempAudioFile
                        if (isVideoMedia) {
                            if (!isRecording && !recordingTriggered) startRecordingWithTrimRange()
                        } else {
                            if (!isRecording && !recordingTriggered) startAndAutoSaveVideo(15000L)
                        }
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        showVideoConvertingPercentage(false)
                        tvShare.text = "Share"
                        tvShare.isEnabled = true
                        Toast.makeText(this@ImageVideoConverter, "Error saving audio", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        })
    }

    private fun muxVideoWithCustomAudio(silentVideoFile: java.io.File, audioFile: java.io.File) {
        val outputFile = java.io.File(cacheDir, "HiHlo_Final_${System.currentTimeMillis()}.mp4")
        try {
            // Build video-only edited item (strip original audio if any)
            val videoItem = EditedMediaItem.Builder(
                androidx.media3.common.MediaItem.fromUri(android.net.Uri.fromFile(silentVideoFile))
            ).setRemoveAudio(true).build()

            // Clip custom audio to video duration so it never extends past the video
            val videoDurationUs = getVideoDuration(silentVideoFile.absolutePath) * 1000L
            val audioMediaItem = androidx.media3.common.MediaItem.Builder()
                .setUri(android.net.Uri.fromFile(audioFile))
                .setClippingConfiguration(
                    androidx.media3.common.MediaItem.ClippingConfiguration.Builder()
                        .setEndPositionUs(videoDurationUs)
                        .build()
                )
                .build()
            val audioItem = EditedMediaItem.Builder(audioMediaItem)
                .setRemoveVideo(true)
                .build()

            /*val composition = Composition.Builder(
                EditedMediaItemSequence(videoItem),
                EditedMediaItemSequence(audioItem)
            ).build()*/

            //added later
            val composition = Composition.Builder(
                EditedMediaItemSequence.Builder(videoItem).build(),
                EditedMediaItemSequence.Builder(audioItem).build()
            ).build()

            val transformer = Transformer.Builder(this)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        runOnUiThread {
                            audioFile.delete()
                            silentVideoFile.delete()
                            useFinalFile(outputFile)
                        }
                    }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        Log.e("ImageVideoConverter", "Transformer failed: ${exportException.message}")
                        runOnUiThread {
                            audioFile.delete()
                            Toast.makeText(this@ImageVideoConverter, "Failed to mux audio", Toast.LENGTH_LONG).show()
                            useFinalFile(silentVideoFile)
                        }
                    }
                })
                .build()
            transformer.start(composition, outputFile.absolutePath)
        } catch (e: Exception) {
            Log.e("ImageVideoConverter", "Mux error: ${e.message}")
            audioFile.delete()
            useFinalFile(silentVideoFile)
        }
    }
}

class PillInputFilter : InputFilter {
    override fun filter(
        source: CharSequence?,
        start: Int,
        end: Int,
        dest: Spanned?,
        dstart: Int,
        dend: Int,
    ): CharSequence? {
        return null
    }
}
