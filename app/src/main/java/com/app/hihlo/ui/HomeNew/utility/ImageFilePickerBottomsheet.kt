package com.app.hihlo.ui.HomeNew.utility

import com.app.hihlo.utils.UiScale
import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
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
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.isVisible
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.FilePickerForStatusBinding
import com.app.hihlo.ui.HomeNew.model.MediaModel
import com.app.hihlo.ui.profile.fragment.ProfileFragment
import com.app.hihlo.ui.trim_video.TrimVideoActivity
import com.app.hihlo.utils.RTVariable
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel

class ImageFilePickerBottomsheet : BottomSheetDialogFragment() {

    private var _binding: FilePickerForStatusBinding? = null
    private val binding get() = _binding!!

    private lateinit var recyclerView: RecyclerView
    private val mediaList = ArrayList<MediaModel>()
    private var listener: OnMediaSelectedListener? = null
    private var multiListener: OnMultiMediaSelectedListener? = null
    private var videoListener: OnVideoPickedListener? = null
    private var dY = 0f

    // Multi-select state: list of selected URIs in order
    private val selectedUris = mutableListOf<Uri>()
    private val MAX_SELECTION = 10

    override fun getTheme(): Int = R.style.FilePickerTheme

    /** Single-image callback */
    fun interface OnMediaSelectedListener {
        fun onMediaSelected(uri: String, type: String, ratio: Int)
    }

    /** Multi-image callback */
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

    private val converterLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val returnedUri = result.data?.getStringExtra("uri") ?: ""
            val headline_caption = result.data?.getStringExtra("headline_caption") ?: ""
            if (returnedUri.isNotEmpty()) {
                val uri = returnedUri.toUri()
                videoListener?.onVideoPicked(uri, headline_caption)
                dismiss()
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FilePickerForStatusBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.titleTextView.text = "Post"
        recyclerView = binding.recyclerView
        recyclerView.layoutManager = GridLayoutManager(requireContext(), 3)

        val cornerRadius = 25f.toPx(requireContext())
        val shapeDrawable = MaterialShapeDrawable(
            ShapeAppearanceModel.Builder()
                .setTopLeftCorner(CornerFamily.ROUNDED, cornerRadius)
                .setTopRightCorner(CornerFamily.ROUNDED, cornerRadius)
                .build()
        )
        shapeDrawable.fillColor = ColorStateList.valueOf(
            ContextCompat.getColor(requireContext(), R.color.bottom_sheet_color)
        )
        binding.root.background = shapeDrawable
        dialog?.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        // "Next" button — handles single AND multi
        binding.btnNext.setOnClickListener {
            if (selectedUris.isEmpty()) return@setOnClickListener
            saveScrollPosition()
            multiListener?.onMultiMediaSelected(selectedUris.toList())
            dismiss()
        }

        binding.multiSelectBanner.setOnClickListener { exitMultiSelectMode() }

        checkPermission()
        fastScrollerHandle()

        binding.ivDropdownArrow.visibility = View.GONE
    }

    private fun updateSelectionUI() {
        val count = selectedUris.size
        if (count > 0) {
            binding.selectionCountBadge.text = "$count/$MAX_SELECTION"
            binding.selectionCountBadge.isVisible = true
            binding.btnNext.isVisible = true
        } else {
            binding.selectionCountBadge.isVisible = false
            binding.btnNext.isVisible = false
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun fastScrollerHandle() {
        binding.ivFastScroller.setOnTouchListener { view, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    dY = view.y - event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val recyclerTop = binding.recyclerView.top.toFloat()
                    val recyclerBottom = binding.recyclerView.bottom.toFloat()
                    val newY = event.rawY + dY
                    val finalY = newY.coerceIn(recyclerTop, recyclerBottom - view.height)
                    view.y = finalY
                    val proportion = (finalY - recyclerTop) / (recyclerBottom - view.height - recyclerTop)
                    val scrollRange = binding.recyclerView.computeVerticalScrollRange() -
                            binding.recyclerView.computeVerticalScrollExtent()
                    binding.recyclerView.scrollBy(
                        0,
                        (proportion * scrollRange).toInt() - binding.recyclerView.computeVerticalScrollOffset()
                    )
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.performClick()
                    true
                }
                else -> false
            }
        }

        binding.recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                updateFastScrollerPosition()
            }
        })
    }

    private fun updateFastScrollerPosition() {
        val scrollRange = binding.recyclerView.computeVerticalScrollRange() -
                binding.recyclerView.computeVerticalScrollExtent()
        if (scrollRange <= 0) return
        val proportion = binding.recyclerView.computeVerticalScrollOffset().toFloat() / scrollRange
        val recyclerTop = binding.recyclerView.top.toFloat()
        val maxY = binding.recyclerView.bottom.toFloat() - binding.ivFastScroller.height
        binding.ivFastScroller.y = recyclerTop + ((maxY - recyclerTop) * proportion)
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val bottomSheet = dialog?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
        bottomSheet?.apply {
            setBackgroundColor(Color.TRANSPARENT)
            background = null
            clipToOutline = false
        }
    }

    fun Float.toPx(context: android.content.Context): Float =
        (TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, this, context.resources.displayMetrics) * UiScale.factor())

    private fun checkPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val permissionsToRequest = mutableListOf<String>()
            if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED) {
                permissionsToRequest.add(Manifest.permission.READ_MEDIA_IMAGES)
            }
            if (permissionsToRequest.isNotEmpty()) {
                requestPermissions(permissionsToRequest.toTypedArray(), 100)
            } else {
                loadMedia()
            }
        } else {
            if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), 100)
            } else {
                loadMedia()
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100) {
            if (grantResults.isNotEmpty() && grantResults.any { it == PackageManager.PERMISSION_GRANTED }) {
                loadMedia()
            } else {
                Toast.makeText(requireContext(), "Permission required to show media", Toast.LENGTH_SHORT).show()
                dismiss()
            }
        }
    }

    private fun loadMedia() {
        mediaList.clear()

        // Query ONLY Images
        val imgCollection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val imgProjection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_ADDED
        )
        try {
            requireContext().contentResolver.query(
                imgCollection, imgProjection, null, null, null
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val size = cursor.getLong(sizeCol)
                    val date = cursor.getLong(dateCol)
                    val contentUri = ContentUris.withAppendedId(imgCollection, id)
                    mediaList.add(MediaModel(uri = contentUri, actualPath = "", mediaType = "image", fileSize = size, duration = 0L, dateAdded = date))
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        // Sort images: newest first
        mediaList.sortByDescending { it.dateAdded }
        recyclerView.adapter = MediaAdapter(mediaList)
        if (RTVariable.RESTORE_IMAGE_PICKER_SCROLL) {
            recyclerView.post {
                (recyclerView.layoutManager as? GridLayoutManager)?.scrollToPositionWithOffset(
                    RTVariable.IMAGE_PICKER_SCROLL_POSITION,
                    RTVariable.IMAGE_PICKER_SCROLL_OFFSET
                )
                RTVariable.RESTORE_IMAGE_PICKER_SCROLL = false
            }
        }
    }

    // ── Multi-select mode flag ────────────────────────────────────────────
    private var isMultiSelectMode = false

    private fun enterMultiSelectMode(firstUri: Uri) {
        isMultiSelectMode = true
        selectedUris.clear()
        selectedUris.add(firstUri)
        binding.multiSelectBanner.isVisible = true
        recyclerView.adapter?.notifyDataSetChanged()
        updateSelectionUI()
        updateThumbnailStrip()
    }

    private fun exitMultiSelectMode() {
        isMultiSelectMode = false
        selectedUris.clear()
        binding.multiSelectBanner.isVisible = false
        recyclerView.adapter?.notifyDataSetChanged()
        updateSelectionUI()
        updateThumbnailStrip()
    }

    private fun updateThumbnailStrip() {
        val strip = binding.rvSelectedThumbnails
        if (selectedUris.isEmpty()) {
            strip.isVisible = false
            return
        }
        strip.isVisible = true
        if (strip.adapter == null) {
            strip.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(
                requireContext(), androidx.recyclerview.widget.LinearLayoutManager.HORIZONTAL, false
            )
            strip.adapter = ThumbnailStripAdapter(selectedUris)
        } else {
            (strip.adapter as ThumbnailStripAdapter).notifyDataSetChanged()
        }
    }

    /** Tiny horizontal thumbnail adapter for the bottom strip */
    inner class ThumbnailStripAdapter(private val uris: MutableList<Uri>) :
        RecyclerView.Adapter<ThumbnailStripAdapter.VH>() {

        inner class VH(view: View) : RecyclerView.ViewHolder(view) {
            val img: ImageView = view.findViewById(R.id.imgThumb)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_thumbnail_strip, parent, false)
            return VH(v)
        }

        override fun getItemCount() = uris.size
        override fun onBindViewHolder(holder: VH, position: Int) {
            Glide.with(holder.itemView.context).load(uris[position]).centerCrop().into(holder.img)
        }
    }

    /** Main grid adapter */
    inner class MediaAdapter(private val list: ArrayList<MediaModel>) :
        RecyclerView.Adapter<MediaAdapter.ViewHolder>() {

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val imgThumb: ImageView = view.findViewById(R.id.imgThumb)
            val txtType: TextView = view.findViewById(R.id.txtType)
            val txtDuration: TextView = view.findViewById(R.id.txtDuration)
            val selectionOverlay: View = view.findViewById(R.id.selectionOverlay)
            val selectionNumber: TextView = view.findViewById(R.id.selectionNumber)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.file_picker_for_status_item, parent, false)
            return ViewHolder(view)
        }

        override fun getItemCount(): Int = list.size

        @SuppressLint("NotifyDataSetChanged", "ClickableViewAccessibility")
        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = list[position]
            Glide.with(holder.itemView.context).load(item.uri).centerCrop().into(holder.imgThumb)

            holder.txtType.isVisible = false
            holder.txtDuration.isVisible = false

            // Selection overlay (only visible in multi-select mode)
            val selectedIndex = if (isMultiSelectMode) selectedUris.indexOf(item.uri) else -1
            val isSelected = selectedIndex >= 0
            holder.selectionOverlay.isVisible = isSelected
            holder.selectionNumber.isVisible = isSelected
            if (isSelected) holder.selectionNumber.text = (selectedIndex + 1).toString()

            // Single tap
            holder.itemView.setOnClickListener {
                if (isMultiSelectMode) {
                    // Multi-select: toggle
                    val idx = selectedUris.indexOf(item.uri)
                    if (idx >= 0) {
                        selectedUris.removeAt(idx)
                        if (selectedUris.isEmpty()) {
                            exitMultiSelectMode()
                            return@setOnClickListener
                        }
                    } else {
                        if (selectedUris.size >= MAX_SELECTION) {
                            Toast.makeText(requireContext(), "Max $MAX_SELECTION images", Toast.LENGTH_SHORT).show()
                            return@setOnClickListener
                        }
                        selectedUris.add(item.uri)
                    }
                    notifyDataSetChanged()
                    updateSelectionUI()
                    updateThumbnailStrip()
                } else {
                    // Single image: go directly to AddReelFragment
                    com.app.hihlo.preferences.UserPreference.selectedMediaToUpload = "post"
                    saveScrollPosition()
                    multiListener?.onMultiMediaSelected(listOf(item.uri))
                    dismiss()
                }
            }

            // Long press → enter multi-select mode
            holder.itemView.setOnLongClickListener {
                if (!isMultiSelectMode) {
                    enterMultiSelectMode(item.uri)
                    Toast.makeText(requireContext(), "Multi-select enabled", Toast.LENGTH_SHORT).show()
                }
                true
            }
        }
    }

    private fun saveScrollPosition() {
        val layoutManager = recyclerView.layoutManager as? GridLayoutManager ?: return
        RTVariable.IMAGE_PICKER_SCROLL_POSITION = layoutManager.findFirstVisibleItemPosition()
        RTVariable.IMAGE_PICKER_SCROLL_OFFSET =
            layoutManager.findViewByPosition(RTVariable.IMAGE_PICKER_SCROLL_POSITION)?.top
                ?: 0
        RTVariable.RESTORE_IMAGE_PICKER_SCROLL = true
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}