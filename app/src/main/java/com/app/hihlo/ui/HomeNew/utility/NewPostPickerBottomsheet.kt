package com.app.hihlo.ui.HomeNew.utility

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.isVisible
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.FilePickerForStatusBinding
import com.app.hihlo.imageVideoConverter.ImageVideoConverter
import com.app.hihlo.imageVideoConverter.ImageVideoConverter1
import com.app.hihlo.preferences.UserPreference
import com.app.hihlo.ui.HomeNew.model.MediaModel
import com.app.hihlo.utils.RTVariable
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel

class NewPostPickerBottomsheet : BottomSheetDialogFragment() {

    private var _binding: FilePickerForStatusBinding? = null
    private val binding get() = _binding!!

    private lateinit var recyclerView: RecyclerView

    private val mediaList = ArrayList<MediaModel>()

    private val PAGE_SIZE = 50
    private var currentPage = 0
    private var isLoadingMore = false
    private var hasMoreMedia = true

    private var listener: OnMediaSelectedListener? = null
    private var multiListener: OnMultiMediaSelectedListener? = null
    private var videoListener: OnVideoPickedListener? = null

    private var onDismissListener: (() -> Unit)? = null

    private lateinit var mediaAdapter: MediaAdapter

    private var dY = 0f

    // ---------------------------------------------------------
    // Multi-select
    // ---------------------------------------------------------

    private val selectedUris = mutableListOf<Uri>()

    /** Max photos in one post (Instagram allows 10). Lowered when adding to a post. */
    var maxSelection = 10

    /**
     * Opened from the photo editor's "+" to add more photos: videos can't be
     * picked, and every pick goes to the multi-media listener.
     */
    var imagesOnly = false

    private var isMultiSelectMode = false

    // ---------------------------------------------------------
    // Callbacks
    // ---------------------------------------------------------

    /** Single media callback */
    fun interface OnMediaSelectedListener {
        fun onMediaSelected(
            uri: String,
            type: String,
            ratio: Int
        )
    }

    /** Multiple image callback */
    fun interface OnMultiMediaSelectedListener {
        fun onMultiMediaSelected(
            uris: List<Uri>
        )
    }

    /** Video callback */
    fun interface OnVideoPickedListener {
        fun onVideoPicked(
            uri: Uri,
            headline: String
        )
    }

    fun setOnMediaSelectedListener(
        listener: OnMediaSelectedListener
    ) {
        this.listener = listener
    }

    fun setOnMultiMediaSelectedListener(
        listener: OnMultiMediaSelectedListener
    ) {
        this.multiListener = listener
    }

    fun setOnVideoPickedListener(
        listener: OnVideoPickedListener
    ) {
        this.videoListener = listener
    }

    fun setOnDismissListener(listener: () -> Unit) {
        onDismissListener = listener
    }

    // ---------------------------------------------------------
    // Media converter
    // ---------------------------------------------------------

    private val converterLauncher =
        registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->

            if (result.resultCode != Activity.RESULT_OK) {
                return@registerForActivityResult
            }

            val returnedUri =
                result.data?.getStringExtra("uri") ?: ""

            val returnedType =
                result.data?.getStringExtra("type") ?: ""

            val headlineCaption =
                result.data?.getStringExtra("headline_caption")
                    ?: ""

            val coverPath =
                result.data?.getStringExtra("cover_path")
                    ?: ""

            val coverUri =
                result.data?.getStringExtra("cover_uri")
                    ?: ""

            if (coverPath.isNotEmpty()) {
                RTVariable.COVER_PHOTO_PATH = coverPath
            }

            if (coverUri.isNotEmpty()) {
                RTVariable.COVER_PHOTO_URI = coverUri
            }

            if (returnedUri.isNotEmpty()) {

                val uri = returnedUri.toUri()

                /*
                 * This callback is mainly for the existing
                 * Post video flow.
                 */
                videoListener?.onVideoPicked(
                    uri,
                    headlineCaption
                )

                /*
                 * ImageVideoConverter can also return an image.
                 * Keep the single-media callback available.
                 */
                if (returnedType == "image") {
                    listener?.onMediaSelected(
                        returnedUri,
                        returnedType,
                        1
                    )
                }

                dismiss()
            }
        }

    // ---------------------------------------------------------
    // View
    // ---------------------------------------------------------

    override fun getTheme(): Int =
        R.style.FilePickerTheme

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {

        _binding =
            FilePickerForStatusBinding.inflate(
                inflater,
                container,
                false
            )

        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?
    ) {
        super.onViewCreated(
            view,
            savedInstanceState
        )

        binding.titleTextView.text = "Recents"

        recyclerView = binding.recyclerView

        recyclerView.layoutManager =
            GridLayoutManager(
                requireContext(),
                3
            )

        setupBottomSheetAppearance()

        setupDropdownFilter()

        setupNextButton()

        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)

                if (dy <= 0) return

                val layoutManager = recyclerView.layoutManager as? GridLayoutManager ?: return
                val lastVisiblePosition = layoutManager.findLastVisibleItemPosition()
                val totalItemCount = layoutManager.itemCount
                if (lastVisiblePosition >= totalItemCount - 10 && !isLoadingMore && hasMoreMedia) {
                    loadNextPage()
                }
            }
        })

        binding.multiSelectBanner.setOnClickListener {
            exitMultiSelectMode()
        }

        checkPermission()

        fastScrollerHandle()
    }

    // ---------------------------------------------------------
    // Bottom sheet appearance
    // ---------------------------------------------------------

    private fun setupBottomSheetAppearance() {

        val cornerRadius =
            25f.toPx(requireContext())

        val shapeDrawable =
            MaterialShapeDrawable(
                ShapeAppearanceModel.Builder()
                    .setTopLeftCorner(
                        CornerFamily.ROUNDED,
                        cornerRadius
                    )
                    .setTopRightCorner(
                        CornerFamily.ROUNDED,
                        cornerRadius
                    )
                    .build()
            )

        shapeDrawable.fillColor =
            ColorStateList.valueOf(
                ContextCompat.getColor(
                    requireContext(),
                    R.color.bottom_sheet_color
                )
            )

        binding.root.background =
            shapeDrawable

        dialog?.window?.setBackgroundDrawable(
            ColorDrawable(Color.TRANSPARENT)
        )
    }

    override fun onStart() {

        super.onStart()

        dialog?.window?.setBackgroundDrawable(
            ColorDrawable(Color.TRANSPARENT)
        )

        val bottomSheet =
            dialog?.findViewById<View>(
                com.google.android.material.R.id.design_bottom_sheet
            )

        bottomSheet?.apply {

            setBackgroundColor(Color.TRANSPARENT)

            background = null

            clipToOutline = false
        }

        val container =
            dialog?.findViewById<View>(
                com.google.android.material.R.id.container
            )

        container?.setBackgroundColor(
            Color.TRANSPARENT
        )

        container?.background = null
    }

    // ---------------------------------------------------------
    // Dropdown
    // ---------------------------------------------------------

    private enum class MediaTypeFilter {
        RECENTS,
        PHOTOS,
        VIDEOS
    }

    private var currentFilter =
        MediaTypeFilter.RECENTS

    private fun setupDropdownFilter() {

        binding.filterSpinner.visibility =
            View.GONE

        binding.titleTextView.visibility =
            View.VISIBLE

        binding.ivDropdownArrow.visibility =
            View.VISIBLE

        binding.titleTextView.text =
            "Recents"

        val filterOptions =
            arrayOf(
                "Recents",
                "Photos",
                "Videos"
            )

        val popup =
            androidx.appcompat.widget.ListPopupWindow(
                requireContext()
            )

        val adapter =
            ArrayAdapter(
                requireContext(),
                R.layout.spinner_dropdown_item_dark,
                filterOptions
            )

        popup.setAdapter(adapter)

        popup.anchorView =
            binding.filterDropdownLayout

        popup.setBackgroundDrawable(
            ContextCompat.getDrawable(
                requireContext(),
                R.color.bottom_sheet_color
            )
        )

        popup.width =
            androidx.appcompat.widget.ListPopupWindow.WRAP_CONTENT

        popup.height =
            androidx.appcompat.widget.ListPopupWindow.WRAP_CONTENT

        popup.isModal = true

        popup.setOnItemClickListener {
                _,
                _,
                position,
                _ ->

            val label =
                filterOptions[position]

            binding.titleTextView.text =
                label

            currentFilter =
                when (position) {

                    0 ->
                        MediaTypeFilter.RECENTS

                    1 ->
                        MediaTypeFilter.PHOTOS

                    else ->
                        MediaTypeFilter.VIDEOS
                }

            popup.dismiss()

            /*
             * If filter changes while selecting,
             * clear current selection to avoid mixing
             * different media states.
             */
            if (isMultiSelectMode) {
                exitMultiSelectMode()
            }

            currentPage = 0
            hasMoreMedia = true
            isLoadingMore = false

            loadAllMedia()
        }

        binding.filterDropdownLayout.setOnClickListener {
            popup.show()
        }
    }

    // ---------------------------------------------------------
    // Next button
    // ---------------------------------------------------------

    private fun setupNextButton() {

        binding.btnNext.setOnClickListener {

            if (selectedUris.isEmpty()) {
                return@setOnClickListener
            }

            saveScrollPosition()

            multiListener?.onMultiMediaSelected(
                selectedUris.toList()
            )

            dismiss()
        }
    }

    // ---------------------------------------------------------
    // Selection UI
    // ---------------------------------------------------------

    private fun updateSelectionUI() {

        val count =
            selectedUris.size

        if (count > 0) {

            binding.selectionCountBadge.text =
                "$count/$maxSelection"

            binding.selectionCountBadge.isVisible =
                true

            binding.btnNext.isVisible =
                true

        } else {

            binding.selectionCountBadge.isVisible =
                false

            binding.btnNext.isVisible =
                false
        }
    }

    private fun enterMultiSelectMode(
        firstUri: Uri
    ) {

        /*
         * Only images can be selected
         * for a multi-image Post.
         */
        val firstItem =
            mediaList.firstOrNull {
                it.uri == firstUri
            }

        if (firstItem?.mediaType != "image") {

            Toast.makeText(
                requireContext(),
                "Only images can be selected for a post",
                Toast.LENGTH_SHORT
            ).show()

            return
        }

        isMultiSelectMode = true

        selectedUris.clear()

        selectedUris.add(firstUri)

        binding.multiSelectBanner.isVisible =
            true

        recyclerView.adapter?.notifyDataSetChanged()

        updateSelectionUI()

        updateThumbnailStrip()
    }

    private fun exitMultiSelectMode() {

        isMultiSelectMode = false

        selectedUris.clear()

        binding.multiSelectBanner.isVisible =
            false

        recyclerView.adapter?.notifyDataSetChanged()

        updateSelectionUI()

        updateThumbnailStrip()
    }

    // ---------------------------------------------------------
    // Thumbnail strip
    // ---------------------------------------------------------

    private fun updateThumbnailStrip() {

        val strip =
            binding.rvSelectedThumbnails

        if (selectedUris.isEmpty()) {

            strip.isVisible = false

            return
        }

        strip.isVisible = true

        if (strip.adapter == null) {

            strip.layoutManager =
                LinearLayoutManager(
                    requireContext(),
                    LinearLayoutManager.HORIZONTAL,
                    false
                )

            strip.adapter =
                ThumbnailStripAdapter(
                    selectedUris
                )

        } else {

            (
                    strip.adapter
                            as ThumbnailStripAdapter
                    ).notifyDataSetChanged()
        }
    }

    inner class ThumbnailStripAdapter(
        private val uris: MutableList<Uri>
    ) : RecyclerView.Adapter<ThumbnailStripAdapter.VH>() {

        inner class VH(
            view: View
        ) : RecyclerView.ViewHolder(view) {

            val img: ImageView =
                view.findViewById(
                    R.id.imgThumb
                )
        }

        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int
        ): VH {

            val view =
                LayoutInflater.from(
                    parent.context
                ).inflate(
                    R.layout.item_thumbnail_strip,
                    parent,
                    false
                )

            return VH(view)
        }

        override fun getItemCount(): Int =
            uris.size

        override fun onBindViewHolder(
            holder: VH,
            position: Int
        ) {

            Glide.with(
                holder.itemView.context
            )
                .load(uris[position])
                .centerCrop()
                .into(holder.img)
        }
    }

    // ---------------------------------------------------------
    // Permissions
    // ---------------------------------------------------------

    private fun checkPermission() {

        if (Build.VERSION.SDK_INT >=
            Build.VERSION_CODES.TIRAMISU
        ) {

            val permissions =
                arrayOf(
                    Manifest.permission.READ_MEDIA_IMAGES,
                    Manifest.permission.READ_MEDIA_VIDEO
                )

            val missingPermissions =
                permissions.filter {
                    ContextCompat.checkSelfPermission(
                        requireContext(),
                        it
                    ) != PackageManager.PERMISSION_GRANTED
                }

            if (missingPermissions.isNotEmpty()) {

                requestPermissions(
                    missingPermissions.toTypedArray(),
                    100
                )

            } else {

                loadAllMedia()
            }

        } else {

            if (
                ContextCompat.checkSelfPermission(
                    requireContext(),
                    Manifest.permission.READ_EXTERNAL_STORAGE
                ) != PackageManager.PERMISSION_GRANTED
            ) {

                requestPermissions(
                    arrayOf(
                        Manifest.permission.READ_EXTERNAL_STORAGE
                    ),
                    100
                )

            } else {

                loadAllMedia()
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {

        super.onRequestPermissionsResult(
            requestCode,
            permissions,
            grantResults
        )

        if (requestCode != 100) {
            return
        }

        if (
            grantResults.isNotEmpty() &&
            grantResults.any {
                it == PackageManager.PERMISSION_GRANTED
            }
        ) {

            loadAllMedia()

        } else {

            Toast.makeText(
                requireContext(),
                "Permissions required to show media",
                Toast.LENGTH_SHORT
            ).show()

            dismiss()
        }
    }

    // ---------------------------------------------------------
    // Media loading
    // ---------------------------------------------------------

    private fun loadAllMedia() {

//        mediaList.clear()
        if (currentPage == 0) {
            mediaList.clear()
        }

        val collection =
            MediaStore.Files.getContentUri(
                "external"
            )

        val projection =
            arrayOf(
                MediaStore.Files.FileColumns._ID,
                MediaStore.Files.FileColumns.MEDIA_TYPE,
                MediaStore.Files.FileColumns.SIZE,
                MediaStore.Video.VideoColumns.DURATION,
                MediaStore.Files.FileColumns.DATE_ADDED
            )

        val selection: String

        val args: Array<String>

        when (currentFilter) {

            MediaTypeFilter.RECENTS -> {

                selection = """
                    ${MediaStore.Files.FileColumns.MEDIA_TYPE}=? 
                    OR 
                    ${MediaStore.Files.FileColumns.MEDIA_TYPE}=?
                """.trimIndent()

                args =
                    arrayOf(
                        MediaStore.Files.FileColumns
                            .MEDIA_TYPE_IMAGE
                            .toString(),

                        MediaStore.Files.FileColumns
                            .MEDIA_TYPE_VIDEO
                            .toString()
                    )
            }

            MediaTypeFilter.PHOTOS -> {

                selection =
                    "${MediaStore.Files.FileColumns.MEDIA_TYPE}=?"

                args =
                    arrayOf(
                        MediaStore.Files.FileColumns
                            .MEDIA_TYPE_IMAGE
                            .toString()
                    )
            }

            MediaTypeFilter.VIDEOS -> {

                selection =
                    "${MediaStore.Files.FileColumns.MEDIA_TYPE}=?"

                args =
                    arrayOf(
                        MediaStore.Files.FileColumns
                            .MEDIA_TYPE_VIDEO
                            .toString()
                    )
            }
        }

        val sortOrder = "${MediaStore.Files.FileColumns.DATE_ADDED} DESC"

        var pageItemCount = 0

        try {

//            val cursor =
//                requireContext().contentResolver.query(
//                        collection,
//                        projection,
//                        selection,
//                        args,
//                        sortOrder
//                    )

            val queryArgs = Bundle().apply {
                putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
                putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, sortOrder)
                putInt(ContentResolver.QUERY_ARG_LIMIT, PAGE_SIZE)
                putInt(ContentResolver.QUERY_ARG_OFFSET, currentPage * PAGE_SIZE)
            }

            val cursor =
                requireContext()
                    .contentResolver
                    .query(
                        collection,
                        projection,
                        queryArgs,
                        null
                    )

            cursor?.use {

                val idCol = it.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val typeCol = it.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
                val sizeCol = it.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                val durationCol = it.getColumnIndexOrThrow(MediaStore.Video.VideoColumns.DURATION)
                val dateCol = it.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_ADDED)

                while (it.moveToNext()) {
                    val id = it.getLong(idCol)
                    val type = it.getInt(typeCol)
                    val size = it.getLong(sizeCol)
                    val duration = it.getLong(durationCol)
                    val dateAdded = it.getLong(dateCol)

                    if (size <= 0L) {
                        continue
                    }

                    if (type == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO && duration in 0..1000) {
                        continue
                    }

                    val contentUri =
                        when (type) {
                            MediaStore.Files.FileColumns
                                .MEDIA_TYPE_IMAGE ->

                                ContentUris.withAppendedId(
                                    MediaStore.Images.Media
                                        .EXTERNAL_CONTENT_URI,
                                    id
                                )

                            MediaStore.Files.FileColumns
                                .MEDIA_TYPE_VIDEO ->

                                ContentUris.withAppendedId(
                                    MediaStore.Video.Media
                                        .EXTERNAL_CONTENT_URI,
                                    id
                                )

                            else -> continue
                        }

                    val mediaType =
                        if (
                            type ==
                            MediaStore.Files.FileColumns
                                .MEDIA_TYPE_IMAGE
                        ) {
                            "image"
                        } else {
                            "video"
                        }

                    mediaList.add(
                        MediaModel(
                            uri = contentUri,
                            actualPath = "",
                            mediaType = mediaType,
                            fileSize = size,
                            duration = duration,
                            dateAdded = dateAdded
                        )
                    )

                    pageItemCount++
                }
            }

            isLoadingMore = false

            if (pageItemCount < PAGE_SIZE) {
                hasMoreMedia = false
            }

        } catch (e: Exception) {
            isLoadingMore = false
            e.printStackTrace()
        }

//        Log.d(
//            "MEDIA_PICKER",
//            "Total media loaded = ${mediaList.size}, filter=$currentFilter"
//        )

//        recyclerView.adapter = MediaAdapter(mediaList)

        if (!::mediaAdapter.isInitialized) {
            mediaAdapter = MediaAdapter(mediaList)
            recyclerView.adapter = mediaAdapter
        } else {
            mediaAdapter.notifyDataSetChanged()
        }

        restoreScrollPosition()
    }

    private fun loadNextPage() {
        if (isLoadingMore || !hasMoreMedia) return

        isLoadingMore = true
        currentPage++

        loadAllMedia()
    }

    // ---------------------------------------------------------
    // Main adapter
    // ---------------------------------------------------------

    inner class MediaAdapter(
        private val list: ArrayList<MediaModel>
    ) : RecyclerView.Adapter<MediaAdapter.ViewHolder>() {

        inner class ViewHolder(
            view: View
        ) : RecyclerView.ViewHolder(view) {

            val imgThumb: ImageView =
                view.findViewById(
                    R.id.imgThumb
                )

            val txtType: TextView =
                view.findViewById(
                    R.id.txtType
                )

            val txtDuration: TextView =
                view.findViewById(
                    R.id.txtDuration
                )

            val selectionOverlay: View =
                view.findViewById(
                    R.id.selectionOverlay
                )

            val selectionNumber: TextView =
                view.findViewById(
                    R.id.selectionNumber
                )
        }

        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int
        ): ViewHolder {

            val view =
                LayoutInflater.from(
                    parent.context
                ).inflate(
                    R.layout.file_picker_for_status_item,
                    parent,
                    false
                )

            return ViewHolder(view)
        }

        override fun getItemCount(): Int =
            list.size

        @SuppressLint(
            "NotifyDataSetChanged",
            "ClickableViewAccessibility"
        )
        override fun onBindViewHolder(
            holder: ViewHolder,
            position: Int
        ) {

            val item =
                list[position]

            Glide.with(
                holder.itemView.context
            )
                .load(item.uri)
                .centerCrop()
                .into(holder.imgThumb)

            holder.txtType.text =
                item.mediaType
                    .replaceFirstChar {
                        it.uppercase()
                    }

            if (item.mediaType == "video") {

                holder.txtDuration.text =
                    formatDuration(
                        item.duration
                    )

                holder.txtDuration.isVisible =
                    true

            } else {

                holder.txtDuration.isVisible =
                    false
            }

            // -------------------------------------------------
            // Selection UI
            // -------------------------------------------------

            val selectedIndex =
                if (isMultiSelectMode) {
                    selectedUris.indexOf(
                        item.uri
                    )
                } else {
                    -1
                }

            val isSelected =
                selectedIndex >= 0

            holder.selectionOverlay.isVisible =
                isSelected

            holder.selectionNumber.isVisible =
                isSelected

            if (isSelected) {

                holder.selectionNumber.text =
                    (selectedIndex + 1).toString()
            }

            // -------------------------------------------------
            // Click
            // -------------------------------------------------

            holder.itemView.setOnClickListener {

                if (isMultiSelectMode) {

                    /*
                     * Multi-select supports images only.
                     */
                    if (item.mediaType != "image") {

                        Toast.makeText(
                            requireContext(),
                            "Only images can be selected for a post",
                            Toast.LENGTH_SHORT
                        ).show()

                        return@setOnClickListener
                    }

                    val index =
                        selectedUris.indexOf(
                            item.uri
                        )

                    if (index >= 0) {

                        selectedUris.removeAt(
                            index
                        )

                        if (selectedUris.isEmpty()) {

                            exitMultiSelectMode()

                            return@setOnClickListener
                        }

                    } else {

                        if (
                            selectedUris.size >=
                            maxSelection
                        ) {

                            Toast.makeText(
                                requireContext(),
                                "Max $maxSelection images",
                                Toast.LENGTH_SHORT
                            ).show()

                            return@setOnClickListener
                        }

                        selectedUris.add(
                            item.uri
                        )
                    }

                    notifyDataSetChanged()

                    updateSelectionUI()

                    updateThumbnailStrip()

                } else {

                    // -----------------------------------------
                    // Single image
                    // -----------------------------------------

                    if (item.mediaType == "image") {

                        /*
                         * Keep Post behavior:
                         * directly return the selected
                         * image to HomeNewFragment.
                         */
                        UserPreference
                            .selectedMediaToUpload =
                            "post"

                        saveScrollPosition()

                        multiListener?.onMultiMediaSelected(
                            listOf(item.uri)
                        )

                        dismiss()

                    } else if (imagesOnly) {

                        Toast.makeText(
                            requireContext(),
                            "Only photos can be added to this post",
                            Toast.LENGTH_SHORT
                        ).show()

                    } else {

                        // -------------------------------------
                        // Video
                        // -------------------------------------

                        UserPreference.selectedMediaToUpload = "post"

//                        val intent = Intent(requireContext(), ImageVideoConverter::class.java).apply {
//                                putExtra("uri", item.uri.toString())
//                                putExtra("isVideo", true)
//                            }

                        val intent = Intent(requireContext(), ImageVideoConverter1::class.java).apply {
                            putExtra("uri", item.uri.toString())
                            putExtra("isVideo", true)
                        }

                        converterLauncher.launch(intent)
                    }
                }
            }

            // -------------------------------------------------
            // Long press
            // -------------------------------------------------

            holder.itemView.setOnLongClickListener {

                if (
                    !isMultiSelectMode &&
                    item.mediaType == "image"
                ) {

                    enterMultiSelectMode(
                        item.uri
                    )

                    Toast.makeText(
                        requireContext(),
                        "Multi-select enabled",
                        Toast.LENGTH_SHORT
                    ).show()
                }

                true
            }
        }

        private fun formatDuration(
            milliseconds: Long
        ): String {

            val seconds =
                milliseconds / 1000

            val minutes =
                seconds / 60

            val remainingSeconds =
                seconds % 60

            return String.format(
                "%02d:%02d",
                minutes,
                remainingSeconds
            )
        }
    }

    // ---------------------------------------------------------
    // Fast scroller
    // ---------------------------------------------------------

    @SuppressLint(
        "ClickableViewAccessibility"
    )
    private fun fastScrollerHandle() {

        binding.ivFastScroller.setOnTouchListener {
                view,
                event ->

            when (event.action) {

                MotionEvent.ACTION_DOWN -> {

                    dY =
                        view.y - event.rawY

                    true
                }

                MotionEvent.ACTION_MOVE -> {

                    val recyclerTop =
                        binding.recyclerView
                            .top
                            .toFloat()

                    val recyclerBottom =
                        binding.recyclerView
                            .bottom
                            .toFloat()

                    val newY =
                        event.rawY + dY

                    val minY =
                        recyclerTop

                    val maxY =
                        recyclerBottom -
                                view.height

                    val finalY =
                        newY.coerceIn(
                            minY,
                            maxY
                        )

                    view.y =
                        finalY

                    val range =
                        maxY - minY

                    if (range > 0f) {

                        val proportion =
                            (finalY - minY) /
                                    range

                        val scrollRange =
                            binding.recyclerView
                                .computeVerticalScrollRange() -
                                    binding.recyclerView
                                        .computeVerticalScrollExtent()

                        val targetScroll =
                            (
                                    proportion *
                                            scrollRange
                                    ).toInt()

                        binding.recyclerView.scrollBy(
                            0,
                            targetScroll -
                                    binding.recyclerView
                                        .computeVerticalScrollOffset()
                        )
                    }

                    true
                }

                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> {

                    view.performClick()

                    true
                }

                else -> false
            }
        }

        binding.recyclerView.addOnScrollListener(
            object :
                RecyclerView.OnScrollListener() {

                override fun onScrolled(
                    recyclerView: RecyclerView,
                    dx: Int,
                    dy: Int
                ) {

                    super.onScrolled(
                        recyclerView,
                        dx,
                        dy
                    )

                    updateFastScrollerPosition()
                }
            }
        )
    }

    private fun updateFastScrollerPosition() {

        val verticalRange =
            binding.recyclerView
                .computeVerticalScrollRange()

        val verticalOffset =
            binding.recyclerView
                .computeVerticalScrollOffset()

        val verticalExtent =
            binding.recyclerView
                .computeVerticalScrollExtent()

        val scrollRange =
            verticalRange - verticalExtent

        if (scrollRange <= 0) {
            return
        }

        val proportion =
            verticalOffset.toFloat() /
                    scrollRange

        val recyclerTop =
            binding.recyclerView
                .top
                .toFloat()

        val recyclerBottom =
            binding.recyclerView
                .bottom
                .toFloat()

        val maxY =
            recyclerBottom -
                    binding.ivFastScroller.height

        binding.ivFastScroller.y =
            recyclerTop +
                    (
                            (maxY - recyclerTop) *
                                    proportion
                            )
    }

    // ---------------------------------------------------------
    // Scroll restore
    // ---------------------------------------------------------

    private fun saveScrollPosition() {

        val layoutManager =
            recyclerView.layoutManager
                    as? GridLayoutManager
                ?: return

        val position =
            layoutManager
                .findFirstVisibleItemPosition()

        if (position == RecyclerView.NO_POSITION) {
            return
        }

        RTVariable.IMAGE_PICKER_SCROLL_POSITION =
            position

        RTVariable.IMAGE_PICKER_SCROLL_OFFSET =
            layoutManager
                .findViewByPosition(position)
                ?.top
                ?: 0

        RTVariable.RESTORE_IMAGE_PICKER_SCROLL =
            true
    }

    private fun restoreScrollPosition() {

        if (
            !RTVariable.RESTORE_IMAGE_PICKER_SCROLL
        ) {
            return
        }

        recyclerView.post {

            (
                    recyclerView.layoutManager
                            as? GridLayoutManager
                    )?.scrollToPositionWithOffset(
                    RTVariable.IMAGE_PICKER_SCROLL_POSITION,
                    RTVariable.IMAGE_PICKER_SCROLL_OFFSET
                )

            RTVariable.RESTORE_IMAGE_PICKER_SCROLL =
                false
        }
    }

    // ---------------------------------------------------------
    // Utils
    // ---------------------------------------------------------

    private fun Float.toPx(
        context: android.content.Context
    ): Float {

        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            this,
            context.resources.displayMetrics
        )
    }


    override fun onDismiss(dialog: android.content.DialogInterface) {
        super.onDismiss(dialog)
        onDismissListener?.invoke()
    }

    // ---------------------------------------------------------
    // Destroy
    // ---------------------------------------------------------

    override fun onDestroyView() {

        super.onDestroyView()

        _binding = null
    }
}