package com.app.hihlo.ui.reels.fragment

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.text.method.ScrollingMovementMethod
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.TextureView
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.AppCompatButton
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.toColorInt
import androidx.core.view.isVisible
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import com.app.hihlo.upload.UploaderFactory
import com.app.hihlo.upload.BackgroundUploadManager
import com.app.hihlo.upload.VideoExportSpec
import com.app.hihlo.upload.VideoExporter
import androidx.media3.effect.Presentation
import com.app.hihlo.network_call.repository.ApiRepository
import androidx.media3.common.MediaItem
import android.graphics.drawable.GradientDrawable
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.amazonaws.auth.BasicAWSCredentials
import com.amazonaws.services.s3.AmazonS3Client
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentAddReelBinding
import com.app.hihlo.imageVideoConverter.ColorPagesAdapter
import com.app.hihlo.imageVideoConverter.FilterAdapter
import com.app.hihlo.imageVideoConverter.FilterItem
import com.app.hihlo.imageVideoConverter.FontItem
import com.app.hihlo.imageVideoConverter.FontPickerAdapter
import com.app.hihlo.imageVideoConverter.MusicPickerBottomSheet
import com.app.hihlo.imageVideoConverter.StickerPickerBottomSheet
import com.app.hihlo.model.add_post.request.AddPostRequest
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.preferences.UserPreference
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.reels.adapter.PostImagePagerAdapter
import com.app.hihlo.ui.reels.view_model.AddReelViewModel
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.CommonUtils
import com.app.hihlo.utils.ImageThumbnailUtils
import com.app.hihlo.utils.MediaUtils
import com.app.hihlo.utils.MultipartUtils
import com.app.hihlo.utils.ProgressPercentageDialog
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.network_utils.Status
import com.bumptech.glide.Glide
import java.io.File
import java.nio.ByteBuffer

class AddReelFragment : Fragment() {
    private val viewModel: AddReelViewModel by viewModels()
    private lateinit var binding: FragmentAddReelBinding
    private var globalLayoutListener: ViewTreeObserver.OnGlobalLayoutListener? = null
    private var isKeyboardOpen = false
    var progressPercentageDialog: ProgressPercentageDialog? = null

    // multi-image upload tracking
    // Map from upload index → S3 URL so multi-image URLs are always joined in pick order
    private val uploadedUrls = mutableMapOf<Int, String>()
    private var totalToUpload = 0

    // current selected ratio: 1=1:1, 2=4:5, 3=3:4, 4=4:3
    private var selectedRatioIndex = 1 // default 1:1
    private var multiRatioInitialised = false

    // Video player state
    private var videoPlayer: ExoPlayer? = null
    private var mediaRecorder: MediaRecorder? = null
    private var renderThread: HandlerThread? = null
    private var isRecording = false

    // True from tapping Upload until the upload is handed to
    // BackgroundUploadManager (a post video is re-rendered first).
    private var isPreparingUpload = false

    // Creative editing state
    private var activeColorFilter: ColorMatrixColorFilter? = null
    private var customMusicUrl: String? = null
    private var statusMediaPlayer: MediaPlayer? = null
    private var selectedView: View? = null
    private var editingTextView: TextView? = null
    private var isEditingEnabled = true

    private var postOriginalBitmapBeforeCrop: Bitmap? = null

    // ================= NEW MULTI-PHOTO CROP CODE =================
    private val multiPhotoCropRects = mutableMapOf<Int, RectF>()

    private var preparedMultiPhotoFiles: List<File> = emptyList()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        binding = FragmentAddReelBinding.inflate(layoutInflater)
        setUI()
        onClick()
        setupCreativeTools()
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setObserver()
        CommonUtils.touchHideKeyBoard(view, requireActivity())

        binding.caption.movementMethod = ScrollingMovementMethod.getInstance()
        binding.caption.setOnTouchListener { v, event ->
            v.parent.requestDisallowInterceptTouchEvent(true)
            if (event.action == MotionEvent.ACTION_UP || event.action == MotionEvent.ACTION_CANCEL) {
                v.parent.requestDisallowInterceptTouchEvent(false)
            }
            false
        }
        binding.clCaptain.setOnTouchListener { v, event ->
            v.parent.requestDisallowInterceptTouchEvent(true)
            if (event.action == MotionEvent.ACTION_UP || event.action == MotionEvent.ACTION_CANCEL) {
                v.parent.requestDisallowInterceptTouchEvent(false)
            }
            false
        }

        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val statusBarInset = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            val navBarInset = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val imeInset = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom

            (binding.headerLayout.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.topMargin = statusBarInset.coerceAtLeast(dpToPx(16))
                binding.headerLayout.layoutParams = lp
            }

            val bottomPadding = if (imeInset > 0) imeInset else (navBarInset + dpToPx(16))
            binding.scrollContent.setPadding(0, 0, 0, bottomPadding)

            if (imeInset > 0) {
                binding.btnOk.visibility = View.VISIBLE
                isKeyboardOpen = true
                if (binding.clCaptain.visibility == View.VISIBLE) {
                    binding.scrollContent.post {
                        if (isAdded) {
                            binding.scrollContent.smoothScrollTo(0, binding.tvCaption.top)
                        }
                    }
                }
            } else {
                binding.btnOk.visibility = View.GONE
                if (isKeyboardOpen) {
                    isKeyboardOpen = false
                    if (binding.clCaptain.visibility == View.VISIBLE) {
                        binding.scrollContent.post {
                            if (isAdded) {
                                binding.scrollContent.smoothScrollTo(0, 0)
                            }
                        }
                    }
                }
            }

            insets
        }

        binding.caption.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus && binding.clCaptain.visibility == View.VISIBLE) {
                binding.scrollContent.postDelayed({
                    if (isAdded) {
                        binding.scrollContent.smoothScrollTo(0, binding.tvCaption.top)
                    }
                }, 100)
            }
        }
        binding.caption.setOnClickListener {
            if (binding.clCaptain.visibility == View.VISIBLE) {
                binding.scrollContent.postDelayed({
                    if (isAdded) {
                        binding.scrollContent.smoothScrollTo(0, binding.tvCaption.top)
                    }
                }, 100)
            }
        }

        if (isAdded) {
            (requireActivity() as HomeActivity).setOnlineStatusVisibility(true)
            requireActivity().window.navigationBarColor =
                ContextCompat.getColor(requireContext(), R.color.black)
        }

        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner,
            object : androidx.activity.OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    // The post video render uses this screen's player; leaving
                    // now would break it.
                    if (isPreparingUpload) return

                    val isKeyboardUp = isKeyboardOpen ||
                            binding.btnOk.visibility == View.VISIBLE ||
                            binding.caption.hasFocus()

                    if (isKeyboardUp) {
                        isKeyboardOpen = false
                        binding.btnOk.visibility = View.GONE
                        binding.caption.clearFocus()
                        binding.root.clearFocus()
                        CommonUtils.hideKeyboard(requireActivity())
                        binding.scrollContent.postDelayed({
                            if (isAdded) {
                                binding.scrollContent.smoothScrollTo(0, 0)
                            }
                        }, 50)
                        return
                    }

                    if (binding.clCaptain.visibility == View.VISIBLE) {
                        binding.scrollContent.scrollTo(0, 0)
                        binding.btnOk.visibility = View.GONE
                        binding.clCaptain.visibility = View.GONE
                        binding.tvCaption.visibility = View.GONE
                        binding.uploadButton.visibility = View.GONE
                        binding.view.visibility = View.GONE

                        // ================= NEW POST CROP RESTORE =================
                        if (UserPreference.selectedMediaToUpload == "post" && UserPreference.selectedMediaType == "I" && UserPreference.selectedMediaList.size <= 1) {
                            postOriginalBitmapBeforeCrop?.let { originalBitmap ->
                                binding.selectedImageView.setImageBitmap(originalBitmap)
                                // Restore the same crop rectangle
                                binding.cropOverlayView.visibility = View.VISIBLE
                            }
                        }

                        // ================= NEW MULTI-PHOTO POST CROP RESTORE =================
                        if (UserPreference.selectedMediaToUpload == "post" && UserPreference.selectedMediaType == "I" && UserPreference.selectedMediaList.size > 1) {
                            val positionToRestore = binding.imageViewPager.currentItem
                            val originalMediaList = UserPreference.selectedMediaList
                            // Restore ORIGINAL images
                            binding.imageViewPager.adapter =
                                PostImagePagerAdapter(originalMediaList)
                            binding.imageViewPager.isVisible = true
                            // Show white crop box again
                            binding.cropOverlayView.visibility = View.VISIBLE
                            binding.imageViewPager.post {
                                if (positionToRestore < originalMediaList.size) {
                                    binding.imageViewPager.currentItem = positionToRestore
                                }
                                val savedRect = multiPhotoCropRects[positionToRestore]
                                if (savedRect != null) {
                                    binding.cropOverlayView.setCropRect(savedRect)
                                } else {
                                    binding.cropOverlayView.resetCropForCurrentImage()
                                }
                            }
                        }

                        val isReel = UserPreference.selectedMediaToUpload == "reel"
                        val isVideo = isReel || UserPreference.selectedMediaType == "V"
                        if (!isReel) {
                            binding.ratioScrollView.visibility = View.VISIBLE
                        }

//                    if (!isVideo) {
//                        binding.belowPhotoToolsRow.visibility = View.VISIBLE
//                    }

                        if (!isReel) {
                            binding.belowPhotoToolsRow.visibility = View.VISIBLE
                        }

                        val mediaList = UserPreference.selectedMediaList
                        if (!isVideo && mediaList.size > 1) {
                            binding.rvThumbnailStrip.visibility = View.VISIBLE
                            binding.dotIndicator.visibility = View.VISIBLE
                            binding.tvImageCounter.visibility = View.VISIBLE
                        } else {
                            binding.rvThumbnailStrip.visibility = View.GONE
                            binding.dotIndicator.visibility = View.GONE
                            binding.tvImageCounter.visibility = View.GONE
                        }
                        binding.llTopTools.visibility = View.VISIBLE
                        binding.btnNext.visibility = View.VISIBLE
                        isEditingEnabled = true
                        binding.selectedImageView.isEditingEnabled = true
//                    binding.videoPlayerView.isEditingEnabled = true
                        binding.videoPlayerView.isEditingEnabled = isReel
                        val pagerAdapter = binding.imageViewPager.adapter as? PostImagePagerAdapter
                        pagerAdapter?.viewMap?.values?.forEach { it.isEditingEnabled = true }
                    } else {
                        isEnabled = false
                        RTVariable.REOPEN_GALLERY_ON_BACK = true
                        RTVariable.REOPEN_GALLERY_TYPE = UserPreference.selectedMediaToUpload
                        findNavController().popBackStack()
                    }
                }
            })

        globalLayoutListener = ViewTreeObserver.OnGlobalLayoutListener {
            if (!isAdded) return@OnGlobalLayoutListener
            val rect = Rect()
            val decorView = activity?.window?.decorView ?: return@OnGlobalLayoutListener
            decorView.getWindowVisibleDisplayFrame(rect)
            val screenHeight = decorView.height
            if (screenHeight <= 0) return@OnGlobalLayoutListener
            val keyboardHeight = screenHeight - rect.bottom
            val isKeyboardVisible = keyboardHeight > screenHeight * 0.15

            if (isKeyboardVisible) {
                if (!isKeyboardOpen) {
                    isKeyboardOpen = true
                    binding.btnOk.visibility = View.VISIBLE
                    if (binding.scrollContent.paddingBottom < keyboardHeight) {
                        binding.scrollContent.setPadding(0, 0, 0, keyboardHeight)
                    }
                    if (binding.clCaptain.visibility == View.VISIBLE) {
                        binding.scrollContent.post {
                            if (isAdded) {
                                binding.scrollContent.smoothScrollTo(0, binding.tvCaption.top)
                            }
                        }
                    }
                }
            } else {
                if (isKeyboardOpen) {
                    isKeyboardOpen = false
                    binding.btnOk.visibility = View.GONE
                    val navBarInset = ViewCompat.getRootWindowInsets(binding.root)
                        ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
                    binding.scrollContent.setPadding(0, 0, 0, navBarInset + dpToPx(16))
                    binding.scrollContent.post {
                        if (isAdded) {
                            binding.scrollContent.smoothScrollTo(0, 0)
                        }
                    }
                }
            }
        }
        activity?.window?.decorView?.viewTreeObserver?.addOnGlobalLayoutListener(
            globalLayoutListener
        )
    }

    override fun onPause() {
        super.onPause()
        statusMediaPlayer?.pause()
        videoPlayer?.pause()
    }

//    override fun onResume() {
//        super.onResume()
//        val isReel = UserPreference.selectedMediaToUpload == "reel"
//        val isVideo = isReel || UserPreference.selectedMediaType == "V"
//        if (isVideo && !isRecording) {
//            if (binding.videoPlayerView.player == null) {
//                binding.videoPlayerView.player = videoPlayer
//            }
//            videoPlayer?.play()
//        }
//    }

    override fun onResume() {
        super.onResume()

        val isReel = UserPreference.selectedMediaToUpload == "reel"
        val isVideo = isReel || UserPreference.selectedMediaType == "V"

        if (isVideo && !isRecording) {
            if (binding.videoPlayerView.player == null) {
                binding.videoPlayerView.player = videoPlayer
            }

            if (isReel) {
                videoPlayer?.play()
            } else {
                videoPlayer?.pause()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        statusMediaPlayer?.stop()
        statusMediaPlayer?.release()
        statusMediaPlayer = null
        videoPlayer?.stop()
        videoPlayer?.release()
        videoPlayer = null
        globalLayoutListener?.let {
            activity?.window?.decorView?.viewTreeObserver?.removeOnGlobalLayoutListener(it)
        }
        globalLayoutListener = null
    }

    private fun dpToPx(dp: Int): Int = (dp * Resources.getSystem().displayMetrics.density).toInt()

    private fun setObserver() {
        viewModel.getAddReelLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    showProgressPercentage(false)
                    if (it.data?.status == 1 && it.data.code == 200) {
                        RTVariable.IS_MEDIA_UPLOADED = true
                        Toast.makeText(
                            requireContext(),
                            "Your Video Uploaded Successfully",
                            Toast.LENGTH_SHORT
                        ).show()
//                        (requireActivity() as? HomeActivity)?.popBackToHome()
                        if (UserPreference.mediaUploadSource == "profile") {
                            findNavController().popBackStack(R.id.profileFragment, false)
                        } else {
                            (requireActivity() as? HomeActivity)?.popBackToHome()
                        }
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT)
                            .show()
                    }
                }

                Status.LOADING -> {}
                Status.ERROR -> {
                    showProgressPercentage(false)
                    Log.e("TAG", "Reel upload failed: ${it.message}")
                    Toast.makeText(requireContext(), "Upload failed. Please try again.", Toast.LENGTH_SHORT)
                        .show()
                }
            }
        }
        viewModel.getAddPostLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    showProgressPercentage(false)
                    if (it.data?.status == 1 && it.data.code == 200) {
                        Log.e("POST>>>", "Response>> ${it.toString()}")
                        RTVariable.IS_MEDIA_UPLOADED = true
                        Toast.makeText(
                            requireContext(),
                            "Your Post Uploaded Successfully",
                            Toast.LENGTH_SHORT
                        ).show()
//                        (requireActivity() as? HomeActivity)?.popBackToHome()

                        if (UserPreference.mediaUploadSource == "profile") {
                            findNavController().popBackStack(R.id.profileFragment, false)
                        } else {
                            (requireActivity() as? HomeActivity)?.popBackToHome()
                        }

                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT)
                            .show()
                    }
                }

                Status.LOADING -> {}
                Status.ERROR -> {
                    showProgressPercentage(false)
                    Log.e("TAG", "Post upload failed: ${it.message}")
                    Toast.makeText(requireContext(), "Upload failed. Please try again.", Toast.LENGTH_SHORT)
                        .show()
                }
            }
        }
    }

    private fun onClick() {
        binding.apply {
            backButton.setOnClickListener {
                if (isPreparingUpload) return@setOnClickListener

                val isKeyboardUp = isKeyboardOpen ||
                        btnOk.visibility == View.VISIBLE ||
                        caption.hasFocus()

                if (isKeyboardUp) {
                    isKeyboardOpen = false
                    btnOk.visibility = View.GONE
                    caption.clearFocus()
                    root.clearFocus()
                    CommonUtils.hideKeyboard(requireActivity())
                    scrollContent.postDelayed({
                        if (isAdded) {
                            scrollContent.smoothScrollTo(0, 0)
                        }
                    }, 50)
                    return@setOnClickListener
                }

                if (clCaptain.visibility == View.VISIBLE) {
                    scrollContent.scrollTo(0, 0)
                    btnOk.visibility = View.GONE
                    clCaptain.visibility = View.GONE
                    tvCaption.visibility = View.GONE
                    uploadButton.visibility = View.GONE
                    view.visibility = View.GONE

                    // ================= NEW POST CROP RESTORE =================
                    if (UserPreference.selectedMediaToUpload == "post" && UserPreference.selectedMediaType == "I" && UserPreference.selectedMediaList.size <= 1) {
                        postOriginalBitmapBeforeCrop?.let { originalBitmap ->
                            // Restore the original image
                            selectedImageView.setImageBitmap(originalBitmap)
                            // Show the same crop box again.
                            // CropOverlayView has already kept its previous cropRect.
                            cropOverlayView.visibility = View.VISIBLE
                        }
                    }

                    // ================= NEW MULTI-PHOTO POST CROP RESTORE =================
                    if (UserPreference.selectedMediaToUpload == "post" && UserPreference.selectedMediaType == "I" && UserPreference.selectedMediaList.size > 1) {
                        val positionToRestore = imageViewPager.currentItem
                        // Restore ORIGINAL images
                        val originalMediaList = UserPreference.selectedMediaList
                        imageViewPager.adapter = PostImagePagerAdapter(originalMediaList)
                        imageViewPager.isVisible = true
                        // Show white crop box again
                        cropOverlayView.visibility = View.VISIBLE
                        // Restore previous photo position and its crop rectangle
                        imageViewPager.post {
                            if (positionToRestore < originalMediaList.size) {
                                imageViewPager.currentItem = positionToRestore
                            }
                            val savedRect = multiPhotoCropRects[positionToRestore]
                            if (savedRect != null) {
                                cropOverlayView.setCropRect(savedRect)
                            } else {
                                cropOverlayView.resetCropForCurrentImage()
                            }
                        }
                    }

                    val isReel = UserPreference.selectedMediaToUpload == "reel"
                    val isVideo = isReel || UserPreference.selectedMediaType == "V"
                    if (!isReel) {
                        ratioScrollView.visibility = View.VISIBLE
                    }

//                    if (!isVideo) {
//                        belowPhotoToolsRow.visibility = View.VISIBLE
//                    }

                    if (!isReel) {
                        binding.belowPhotoToolsRow.visibility = View.VISIBLE
                    }

                    val mediaList = UserPreference.selectedMediaList
                    if (!isVideo && mediaList.size > 1) {
                        rvThumbnailStrip.visibility = View.VISIBLE
                        dotIndicator.visibility = View.VISIBLE
                        tvImageCounter.visibility = View.VISIBLE
                    } else {
                        rvThumbnailStrip.visibility = View.GONE
                        dotIndicator.visibility = View.GONE
                        tvImageCounter.visibility = View.GONE
                    }
                    llTopTools.visibility = View.VISIBLE
                    btnNext.visibility = View.VISIBLE
                    isEditingEnabled = true
                    selectedImageView.isEditingEnabled = true
//                    videoPlayerView.isEditingEnabled = true
                    videoPlayerView.isEditingEnabled = isReel
                    val pagerAdapter = imageViewPager.adapter as? PostImagePagerAdapter
                    pagerAdapter?.viewMap?.values?.forEach { it.isEditingEnabled = true }
                } else {
                    RTVariable.REOPEN_GALLERY_ON_BACK = true
                    RTVariable.REOPEN_GALLERY_TYPE = UserPreference.selectedMediaToUpload
                    findNavController().popBackStack()
                }
            }

            btnOk.setOnClickListener {
                isKeyboardOpen = false
                btnOk.visibility = View.GONE
                caption.clearFocus()
                root.clearFocus()
                CommonUtils.hideKeyboard(requireActivity())
                scrollContent.postDelayed({
                    if (isAdded) {
                        scrollContent.smoothScrollTo(0, 0)
                    }
                }, 100)
            }

            // ─── Rotate mode toggle ─────────────────────────────────────────
            var isRotationModeOn = false
            btnRotateToggle.setOnClickListener {
                isRotationModeOn = !isRotationModeOn
                // Update all ZoomableImageViews
                selectedImageView.isRotationEnabled = isRotationModeOn
                videoPlayerView.isRotationEnabled = isRotationModeOn
                val pagerAdapter = imageViewPager.adapter as? PostImagePagerAdapter
                pagerAdapter?.viewMap?.values?.forEach { v ->
                    v.isRotationEnabled = isRotationModeOn
                }
                // Visual feedback on toggle
                val activeColor = 0xFFE91E8C.toInt() // pink
                val inactiveColor = 0xFF2A2A2A.toInt() // dark gray
                btnRotateToggle.backgroundTintList = android.content.res.ColorStateList.valueOf(
                    if (isRotationModeOn) activeColor else inactiveColor
                )
                tvRotateLabel.setTextColor(
                    if (isRotationModeOn) 0xFFFFFFFF.toInt() else 0xFFAAAAAA.toInt()
                )
                ivRotateIcon.setColorFilter(
                    if (isRotationModeOn) 0xFFFFFFFF.toInt() else 0xFFAAAAAA.toInt(),
                    android.graphics.PorterDuff.Mode.SRC_IN
                )
                // Hide degree indicator when rotation is disabled
                if (!isRotationModeOn) {
                    angleIndicatorRow.visibility = View.INVISIBLE
                }
            }

            // ─── Next: show caption step ────────────────────────────────────
//            btnNext.setOnClickListener {
//                // Hide ratio bar, angle indicator, creative toolbar, and thumbnail strip
//                ratioScrollView.visibility = View.GONE
//                angleIndicatorRow.visibility = View.GONE
//                belowPhotoToolsRow.visibility = View.GONE
//                llTopTools.visibility = View.GONE
//                rvFilters.visibility = View.GONE
//                rvThumbnailStrip.visibility = View.GONE
//                dotIndicator.visibility = View.GONE
//                tvImageCounter.visibility = View.GONE
//                // Disable rotation when moving to caption step
//                isRotationModeOn = false
//                selectedImageView.isRotationEnabled = false
//                videoPlayerView.isRotationEnabled = false
//
//                // Show caption / upload section (step 2)
//                view.visibility = View.VISIBLE
//                tvCaption.visibility = View.VISIBLE
//                clCaptain.visibility = View.VISIBLE
//                uploadButton.visibility = View.VISIBLE
//
//                // Replace "Next" with "Upload"
//                btnNext.visibility = View.GONE
//
//                // Ensure scroll position remains at top on landing so media preview is fully visible
//                scrollContent.post {
//                    if (isAdded) {
//                        scrollContent.scrollTo(0, 0)
//                    }
//                }
//
//                // ── Lock zoom/pan/rotate and text movement ────────────────────
//                isEditingEnabled = false
//                selectedImageView.isEditingEnabled = false
//                videoPlayerView.isEditingEnabled = false
//                val pagerAdapter = imageViewPager.adapter as? PostImagePagerAdapter
//                pagerAdapter?.viewMap?.values?.forEach { it.isEditingEnabled = false }
//            }

            btnNext.setOnClickListener {

                // ============================================================
                // NEW MULTI-PHOTO POST CROP CODE
                // Do NOT affect single image or video/reel
                // ============================================================
                if (UserPreference.selectedMediaToUpload == "post" && UserPreference.selectedMediaType == "I" && UserPreference.selectedMediaList.size > 1) {
                    // Save crop rectangle of the currently selected photo
                    val currentPosition = imageViewPager.currentItem

                    multiPhotoCropRects[currentPosition] = binding.cropOverlayView.getCropRect()

                    // Prepare REAL cropped files for all photos
                    val pagerAdapter = imageViewPager.adapter as? PostImagePagerAdapter

                    preparedMultiPhotoFiles = pagerAdapter?.getCroppedFiles(
                        context = requireContext(),
                        cropRects = multiPhotoCropRects,
                        overlayWidth = binding.cropOverlayView.width.toFloat(),
                        overlayHeight = binding.cropOverlayView.height.toFloat()
                    ) ?: emptyList()

                    preparedMultiPhotoFiles.forEachIndexed { index, file ->
                        Log.d(
                            "MULTI_CROP",
                            "Photo $index cropped file = ${file.absolutePath}, size=${file.length()}"
                        )
                    }

                    if (preparedMultiPhotoFiles.size != UserPreference.selectedMediaList.size) {
                        Toast.makeText(
                            requireContext(),
                            "Error preparing images",
                            Toast.LENGTH_SHORT
                        ).show()
                        return@setOnClickListener
                    }

                    // ============================================================
                    // SHOW CROPPED FILES IN VIEWPAGER
                    // ============================================================
                    val croppedUris = preparedMultiPhotoFiles.map {
                        Uri.fromFile(it)
                    }
                    imageViewPager.adapter = PostImagePagerAdapter(croppedUris)

                    // White crop box is no longer needed
                    cropOverlayView.visibility = View.GONE
                }

                // ------------------------------------------------------------
                // Apply crop ONLY for single Post image
                // Video/Reel remains unchanged
                // Multi-image Post remains unchanged
                // ------------------------------------------------------------
                if (UserPreference.selectedMediaToUpload == "post" && UserPreference.selectedMediaType == "I" && UserPreference.selectedMediaList.size <= 1) {
                    if (selectedImageView.width > 0 && selectedImageView.height > 0 && cropOverlayView.visibility == View.VISIBLE) {
                        // Get the image exactly as it is currently displayed
//                        val originalBitmap = selectedImageView.getCroppedBitmap()

                        // Crop using the user's white crop rectangle
//                        val croppedBitmap = cropBitmapUsingOverlay(originalBitmap)

                        // Save original image so it can be restored when user presses Back
                        val originalBitmap = selectedImageView.getCroppedBitmap()
                        postOriginalBitmapBeforeCrop = originalBitmap.copy(
                            originalBitmap.config ?: Bitmap.Config.ARGB_8888,
                            false
                        )

                        // Crop using the user's white crop rectangle
                        val croppedBitmap = cropBitmapUsingOverlay(originalBitmap)

                        // Show the cropped image in the same pink frame
                        selectedImageView.setImageBitmap(croppedBitmap)

                        // Reset any previous transformations
                        selectedImageView.scaleX = 1f
                        selectedImageView.scaleY = 1f
                        selectedImageView.translationX = 0f
                        selectedImageView.translationY = 0f
                        selectedImageView.rotation = 0f

                        // White crop box is no longer needed
                        cropOverlayView.visibility = View.GONE
                    }
                }


                // ------------------------------------------------------------
                // Existing Next -> Caption screen logic
                // ------------------------------------------------------------

                // Hide ratio bar, angle indicator, creative toolbar, and thumbnail strip
                ratioScrollView.visibility = View.GONE
                angleIndicatorRow.visibility = View.GONE
                belowPhotoToolsRow.visibility = View.GONE
                llTopTools.visibility = View.GONE
                rvFilters.visibility = View.GONE
                rvThumbnailStrip.visibility = View.GONE
                dotIndicator.visibility = View.GONE
                tvImageCounter.visibility = View.GONE

                // Disable rotation when moving to caption step
                isRotationModeOn = false
                selectedImageView.isRotationEnabled = false
                videoPlayerView.isRotationEnabled = false

                // Show caption / upload section (step 2)
                view.visibility = View.VISIBLE
                tvCaption.visibility = View.VISIBLE
                clCaptain.visibility = View.VISIBLE
                uploadButton.visibility = View.VISIBLE

                // Replace "Next" with "Upload"
                btnNext.visibility = View.GONE

                // Ensure scroll position remains at top on landing
                scrollContent.post {
                    if (isAdded) {
                        scrollContent.scrollTo(0, 0)
                    }
                }

                // Lock zoom/pan/rotate and text movement
                isEditingEnabled = false
                selectedImageView.isEditingEnabled = false
                videoPlayerView.isEditingEnabled = false

//            // But keep image/video editing disabled
//                selectedImageView.isEditingEnabled = false
//                videoPlayerView.isEditingEnabled = false

                val pagerAdapter = imageViewPager.adapter as? PostImagePagerAdapter
                pagerAdapter?.viewMap?.values?.forEach {
                    it.isEditingEnabled = false
                }
            }

            uploadButton.setOnClickListener {
                if (isPreparingUpload) return@setOnClickListener
                // If another upload is running this one is queued after it.
                // Instagram-style: no progress pop-up here. The button says
                // "Uploading..." until the upload moves to the background and
                // the app returns to Home, where the My Story ring shows it.
                setPreparingUpload(true)

                val mediaList = UserPreference.selectedMediaList
                if (mediaList.size <= 1) {
                    // Single upload (Image or Video)
                    if (UserPreference.selectedMediaType == "I") {
                        if (selectedImageView.width > 0 && selectedImageView.height > 0) {
                            val baseBitmap = selectedImageView.getCroppedBitmap()
//
                            val compositeBitmap = Bitmap.createBitmap(
                                baseBitmap.width,
                                baseBitmap.height,
                                Bitmap.Config.ARGB_8888
                            )
                            val canvas = Canvas(compositeBitmap)
                            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                            if (activeColorFilter != null) {
                                paint.colorFilter = activeColorFilter
                            }
                            canvas.drawBitmap(baseBitmap, 0f, 0f, paint)

                            if (overlayContainer.childCount > 0 && overlayContainer.width > 0 && overlayContainer.height > 0) {
                                val scaleX =
                                    compositeBitmap.width.toFloat() / overlayContainer.width.toFloat()
                                val scaleY =
                                    compositeBitmap.height.toFloat() / overlayContainer.height.toFloat()
                                canvas.save()
                                canvas.scale(scaleX, scaleY)
                                overlayContainer.draw(canvas)
                                canvas.restore()
                            }

                            val file = File(
                                requireContext().cacheDir,
                                "cropped_post_${System.currentTimeMillis()}.jpg"
                            )
                            val out = java.io.FileOutputStream(file)
                            compositeBitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                            out.flush()
                            out.close()
                            compositeBitmap.recycle()
                            uploadImage(imageFile = file, UserPreference.selectedMediaType)
                        } else {
                            val file =
                                MediaUtils.uriToFile(UserPreference.seletedUri, requireActivity())
                            uploadImage(imageFile = file, UserPreference.selectedMediaType)
                        }
                    } else {

                        if (UserPreference.selectedMediaToUpload == "post") {
                            // Post Video must always be rendered so the selected
                            // ratio is physically applied to the uploaded MP4.
                            // This now happens in the background (Converting... on
                            // the Home avatar) instead of replaying it on screen.
                            exportPostVideoInBackground(UserPreference.seletedUri)
                        } else {
                            // Keep existing Reel behavior unchanged.
                            val hasTransformations =
                                Math.abs(binding.videoPlayerView.scaleX - 1f) > 0.01f ||
                                        Math.abs(binding.videoPlayerView.rotation) > 0.5f ||
                                        Math.abs(binding.videoPlayerView.translationX) > 1f ||
                                        Math.abs(binding.videoPlayerView.translationY) > 1f

                            val hasOverlays =
                                overlayContainer.childCount > 0 || activeColorFilter != null || hasTransformations

                            if (hasOverlays) {
                                renderVideoWithOverlaysAndUpload(UserPreference.seletedUri)
                            } else {
                                val file =
                                    if (UserPreference.seletedUri.scheme == "file" || UserPreference.seletedUri.path?.startsWith(
                                            "/"
                                        ) == true
                                    ) {
                                        val f = File(UserPreference.seletedUri.path ?: "")

                                        if (f.exists() && f.length() > 0) {
                                            f
                                        } else {
                                            MediaUtils.uriToFile(
                                                UserPreference.seletedUri,
                                                requireActivity()
                                            )
                                        }
                                    } else {
                                        MediaUtils.uriToFile(
                                            UserPreference.seletedUri,
                                            requireActivity()
                                        )
                                    }
                                uploadImage(imageFile = file, UserPreference.selectedMediaType)
                            }
                        }
                    }
                } else {
                    // Multi-image upload
                    val croppedFiles = preparedMultiPhotoFiles
                    if (croppedFiles.size == mediaList.size) {
                        uploadedUrls.clear()
                        totalToUpload = croppedFiles.size
                        uploadImageToS3ForMulti(croppedFiles)
                        /*croppedFiles.forEachIndexed { index, file ->
                            uploadImageToS3ForMulti(requireContext(), file, index)
                        }*/
                    } else {
                        setPreparingUpload(false)
                        Toast.makeText(
                            requireContext(),
                            "Error preparing images",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }

            // Ratio selector
            setupRatioButtons()
        }
    }


    // ================= OLD CROP CODE =================
// private fun cropBitmapUsingOverlay(bitmap: Bitmap): Bitmap {
//
//     val cropRect = binding.cropOverlayView.getCropRect()
//
//     val viewWidth = binding.selectedImageView.width.toFloat()
//     val viewHeight = binding.selectedImageView.height.toFloat()
//
//     if (viewWidth <= 0f || viewHeight <= 0f) {
//         return bitmap
//     }
//
//     val scaleX = bitmap.width.toFloat() / viewWidth
//     val scaleY = bitmap.height.toFloat() / viewHeight
//
//     val left = (cropRect.left * scaleX).toInt().coerceIn(0, bitmap.width - 1)
//     val top = (cropRect.top * scaleY).toInt().coerceIn(0, bitmap.height - 1)
//
//     val right = (cropRect.right * scaleX).toInt().coerceIn(left + 1, bitmap.width)
//     val bottom = (cropRect.bottom * scaleY).toInt().coerceIn(top + 1, bitmap.height)
//
//     return Bitmap.createBitmap(
//         bitmap,
//         left,
//         top,
//         right - left,
//         bottom - top
//     )
// }


    // ================= NEW CROP CODE =================
    private fun cropBitmapUsingOverlay(bitmap: Bitmap): Bitmap {

        val cropRect = binding.cropOverlayView.getCropRect()

        val overlayWidth = binding.cropOverlayView.width.toFloat()
        val overlayHeight = binding.cropOverlayView.height.toFloat()

        if (overlayWidth <= 0f || overlayHeight <= 0f) {
            return bitmap
        }

        // Convert CropOverlayView coordinates
        // into the coordinates of getCroppedBitmap()
        val scaleX = bitmap.width.toFloat() / overlayWidth
        val scaleY = bitmap.height.toFloat() / overlayHeight

        val left = (cropRect.left * scaleX)
            .toInt()
            .coerceIn(0, bitmap.width - 1)

        val top = (cropRect.top * scaleY)
            .toInt()
            .coerceIn(0, bitmap.height - 1)

        val right = (cropRect.right * scaleX)
            .toInt()
            .coerceIn(left + 1, bitmap.width)

        val bottom = (cropRect.bottom * scaleY)
            .toInt()
            .coerceIn(top + 1, bitmap.height)

        return Bitmap.createBitmap(
            bitmap,
            left,
            top,
            right - left,
            bottom - top
        )
    }

//    private fun renderVideoWithOverlaysAndUpload(sourceUri: Uri) {
//        val durationMs = getVideoDuration(sourceUri)
//        showProgressPercentage(true)
//        val width = (binding.pagerContainer.width / 2) * 2
//        val height = (binding.pagerContainer.height / 2) * 2
//        if (width <= 0 || height <= 0) {
//            showProgressPercentage(false)
//            val file = if (sourceUri.scheme == "file" || sourceUri.path?.startsWith("/") == true) {
//                val f = File(sourceUri.path ?: "")
//                if (f.exists() && f.length() > 0) f else MediaUtils.uriToFile(sourceUri, requireActivity())
//            } else {
//                MediaUtils.uriToFile(sourceUri, requireActivity())
//            }
//            uploadImage(file, "V")
//            return
//        }
//
//        val videoFile = File(requireContext().cacheDir, "HiHlo_post_${System.currentTimeMillis()}.mp4")
//        try {
//            mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
//                MediaRecorder(requireContext())
//            } else {
//                @Suppress("DEPRECATION")
//                MediaRecorder()
//            }
//            mediaRecorder?.apply {
//                setVideoSource(MediaRecorder.VideoSource.SURFACE)
//                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
//                setVideoEncoder(MediaRecorder.VideoEncoder.H264)
//                setVideoSize(width, height)
//                setVideoFrameRate(30)
//                setVideoEncodingBitRate(8000000)
//                setOutputFile(videoFile.absolutePath)
//                prepare()
//                start()
//            }
//        } catch (e: Exception) {
//            Log.e("AddReelFragment", "MediaRecorder start failed", e)
//            showProgressPercentage(false)
//            val file = if (sourceUri.scheme == "file" || sourceUri.path?.startsWith("/") == true) {
//                val f = File(sourceUri.path ?: "")
//                if (f.exists() && f.length() > 0) f else MediaUtils.uriToFile(sourceUri, requireActivity())
//            } else {
//                MediaUtils.uriToFile(sourceUri, requireActivity())
//            }
//            uploadImage(file, "V")
//            return
//        }
//
//        isRecording = true
//        val recordingSurface = mediaRecorder!!.surface
//        renderThread = HandlerThread("VideoRenderThread")
//        renderThread?.start()
//        val renderHandler = Handler(renderThread!!.looper)
//        val frameInterval = 1000L / 30L
//
//        // Seek video to 0 and play
//        videoPlayer?.repeatMode = Player.REPEAT_MODE_OFF
//        videoPlayer?.volume = 0f
//        videoPlayer?.seekTo(0)
//        videoPlayer?.play()
//
//        val textureView = binding.videoPlayerView.videoSurfaceView as? TextureView
//        val filterPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
//            if (activeColorFilter != null) {
//                colorFilter = activeColorFilter
//            }
//        }
//
//        var lastValidVideoBmp: Bitmap? = null
//
//        val renderRunnable = object : Runnable {
//            override fun run() {
//                if (!isRecording) return
//                try {
//                    val canvas = recordingSurface.lockHardwareCanvas()
//                    if (canvas != null) {
//                        canvas.drawColor(Color.BLACK)
//                        val currentBmp = textureView?.bitmap
//                        if (currentBmp != null) {
//                            lastValidVideoBmp?.recycle()
//                            lastValidVideoBmp = currentBmp
//                        }
//                        val drawBmp = currentBmp ?: lastValidVideoBmp
//                        if (drawBmp != null) {
//                            val bmpW = drawBmp.width.toFloat()
//                            val bmpH = drawBmp.height.toFloat()
//                            val scale = Math.min(width.toFloat() / bmpW, height.toFloat() / bmpH)
//                            val dstW = bmpW * scale
//                            val dstH = bmpH * scale
//                            val left = (width - dstW) / 2f
//                            val top = (height - dstH) / 2f
//                            val dstRect = RectF(left, top, left + dstW, top + dstH)
//                            canvas.save()
//                            canvas.translate(binding.videoPlayerView.translationX, binding.videoPlayerView.translationY)
//                            canvas.scale(binding.videoPlayerView.scaleX, binding.videoPlayerView.scaleY, width / 2f, height / 2f)
//                            canvas.rotate(binding.videoPlayerView.rotation, width / 2f, height / 2f)
//                            canvas.drawBitmap(drawBmp, null, dstRect, filterPaint)
//                            canvas.restore()
//                        } else {
//                            canvas.save()
//                            canvas.translate(binding.videoPlayerView.translationX, binding.videoPlayerView.translationY)
//                            canvas.scale(binding.videoPlayerView.scaleX, binding.videoPlayerView.scaleY, width / 2f, height / 2f)
//                            canvas.rotate(binding.videoPlayerView.rotation, width / 2f, height / 2f)
//                            binding.videoPlayerView.draw(canvas)
//                            canvas.restore()
//                        }
//                        if (binding.overlayContainer.childCount > 0) {
//                            binding.overlayContainer.draw(canvas)
//                        }
//                        recordingSurface.unlockCanvasAndPost(canvas)
//                    }
//                } catch (e: Exception) {
//                    Log.e("AddReelFragment", "Frame drawing error", e)
//                }
//                renderHandler.postDelayed(this, frameInterval)
//            }
//        }
//        renderHandler.post(renderRunnable)
//
//        Handler(Looper.getMainLooper()).postDelayed({
//            stopVideoRecordingAndUpload(videoFile, sourceUri, durationMs)
//        }, durationMs.coerceAtLeast(1000L))
//    }

    private fun renderVideoWithOverlaysAndUpload(sourceUri: Uri) {
//        val durationMs = getVideoDuration(sourceUri)
//        showProgressPercentage(true)
//        val width = (binding.pagerContainer.width / 2) * 2
//        val height = (binding.pagerContainer.height / 2) * 2

        val durationMs = getVideoDuration(sourceUri)

        // Final uploaded video resolution.
        // Keep a fixed width and calculate height from the selected ratio.
        val width = 1080

//        val ratio = when (selectedRatioIndex) {
//            0 -> 1f        // 1:1
//            1 -> 0.8f      // 4:5
//            2 -> 0.75f     // 3:4
//            3 -> 4f / 3f   // 4:3
//            else -> 1f
//        }

        val ratio = when (selectedRatioIndex) {
            1 -> 1f        // 1:1
            2 -> 0.8f      // 4:5
            3 -> 0.75f     // 3:4
            4 -> 4f / 3f   // 4:3
            else -> 1f
        }

        val height = (width / ratio).toInt()

        // MediaRecorder requires even dimensions.
        val finalWidth = if (width % 2 == 0) width else width - 1
        val finalHeight = if (height % 2 == 0) height else height - 1

        Log.d(
            "VIDEO_CROP_DEBUG",
            """
    ==============================
    VIDEO RENDER START
    selectedRatioIndex = $selectedRatioIndex
    ratio = $ratio
    outputWidth = $finalWidth
    outputHeight = $finalHeight
    outputAspectRatio = ${finalWidth.toFloat() / finalHeight.toFloat()}
    sourceUri = $sourceUri
    ==============================
    """.trimIndent()
        )

        if (finalWidth <= 0 || finalHeight <= 0) {
            showProgressPercentage(false)
            val file = if (sourceUri.scheme == "file" || sourceUri.path?.startsWith("/") == true) {
                val f = File(sourceUri.path ?: "")
                if (f.exists() && f.length() > 0) f else MediaUtils.uriToFile(
                    sourceUri,
                    requireActivity()
                )
            } else {
                MediaUtils.uriToFile(sourceUri, requireActivity())
            }
            uploadImage(file, "V")
            return
        }

        val videoFile =
            File(requireContext().cacheDir, "HiHlo_post_${System.currentTimeMillis()}.mp4")
        try {
            mediaRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(requireContext())
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mediaRecorder?.apply {
                setVideoSource(MediaRecorder.VideoSource.SURFACE)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setVideoEncoder(MediaRecorder.VideoEncoder.H264)
//                setVideoSize(width, height)
                setVideoSize(finalWidth, finalHeight)
                setVideoFrameRate(30)
                setVideoEncodingBitRate(8000000)
                setOutputFile(videoFile.absolutePath)
                prepare()
                start()
            }
        } catch (e: Exception) {
            Log.e("AddReelFragment", "MediaRecorder start failed", e)
            showProgressPercentage(false)
            val file = if (sourceUri.scheme == "file" || sourceUri.path?.startsWith("/") == true) {
                val f = File(sourceUri.path ?: "")
                if (f.exists() && f.length() > 0) f else MediaUtils.uriToFile(
                    sourceUri,
                    requireActivity()
                )
            } else {
                MediaUtils.uriToFile(sourceUri, requireActivity())
            }
            uploadImage(file, "V")
            return
        }

        isRecording = true
        val recordingSurface = mediaRecorder!!.surface
        renderThread = HandlerThread("VideoRenderThread")
        renderThread?.start()
        val renderHandler = Handler(renderThread!!.looper)
        val frameInterval = 1000L / 30L

        // Seek video to 0 and play
        videoPlayer?.repeatMode = Player.REPEAT_MODE_OFF
        videoPlayer?.volume = 0f
        videoPlayer?.seekTo(0)
        videoPlayer?.play()

        val textureView = binding.videoPlayerView.videoSurfaceView as? TextureView
        val filterPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            if (activeColorFilter != null) {
                colorFilter = activeColorFilter
            }
        }

        var lastValidVideoBmp: Bitmap? = null

        var debugFrameCount = 0

        val renderRunnable = object : Runnable {
            override fun run() {
                if (!isRecording) return
                try {
                    val canvas = recordingSurface.lockHardwareCanvas()
                    if (canvas != null) {
                        canvas.drawColor(Color.BLACK)
                        val currentBmp = textureView?.bitmap
                        if (currentBmp != null) {
                            lastValidVideoBmp?.recycle()
                            lastValidVideoBmp = currentBmp
                        }
                        val drawBmp = currentBmp ?: lastValidVideoBmp
                        if (drawBmp != null) {
//                            val bmpW = drawBmp.width.toFloat()
//                            val bmpH = drawBmp.height.toFloat()
//                            val scale = Math.min(width.toFloat() / bmpW, height.toFloat() / bmpH)
//                            val dstW = bmpW * scale
//                            val dstH = bmpH * scale
//                            val left = (width - dstW) / 2f
//                            val top = (height - dstH) / 2f
//                            val dstRect = RectF(left, top, left + dstW, top + dstH)

                            val bmpW = drawBmp.width.toFloat()
                            val bmpH = drawBmp.height.toFloat()

                            Log.d(
                                "VIDEO_CROP_DEBUG",
                                "SOURCE FRAME: bmpW=$bmpW bmpH=$bmpH " +
                                        "bmpAspect=${bmpW / bmpH}"
                            )

                            // Scale the video so the entire output area is covered.
                            // This gives us CENTER_CROP behavior.
                            val scale = Math.max(width.toFloat() / bmpW, height.toFloat() / bmpH)
                            Log.d(
                                "VIDEO_CROP_DEBUG",
                                "CROP SCALE: " +
                                        "scale=$scale " +
                                        "output=${width}x${height}"
                            )

                            val dstW = bmpW * scale
                            val dstH = bmpH * scale
                            val left = (width - dstW) / 2f
                            val top = (height - dstH) / 2f
                            val dstRect = RectF(left, top, left + dstW, top + dstH)

//                            Log.d(
//                                "VIDEO_CROP_DEBUG",
//                                """
//                                DRAW RECT:
//                                left=$left
//                                top=$top
//                                right=${left + dstW}
//                                bottom=${top + dstH}
//                                dstWidth=$dstW
//                                dstHeight=$dstH
//                                cropOverflowX=${dstW - width}
//                                cropOverflowY=${dstH - height}
//                                """.trimIndent()
//                            )

                            if (debugFrameCount < 3) {
                                Log.d(
                                    "VIDEO_CROP_DEBUG",
                                    "SOURCE FRAME: bmpW=$bmpW bmpH=$bmpH " +
                                            "bmpAspect=${bmpW / bmpH}"
                                )

                                Log.d(
                                    "VIDEO_CROP_DEBUG",
                                    "CROP SCALE: scale=$scale output=${width}x${height}"
                                )

                                Log.d(
                                    "VIDEO_CROP_DEBUG",
                                    """
                                    DRAW RECT:
                                    left=$left
                                    top=$top
                                    right=${left + dstW}
                                    bottom=${top + dstH}
                                    dstWidth=$dstW
                                    dstHeight=$dstH
                                    cropOverflowX=${dstW - width}
                                    cropOverflowY=${dstH - height}
                                    """.trimIndent()
                                )

                                debugFrameCount++
                            }

                            canvas.save()
                            canvas.translate(
                                binding.videoPlayerView.translationX,
                                binding.videoPlayerView.translationY
                            )
                            canvas.scale(
                                binding.videoPlayerView.scaleX,
                                binding.videoPlayerView.scaleY,
                                width / 2f,
                                height / 2f
                            )
                            canvas.rotate(binding.videoPlayerView.rotation, width / 2f, height / 2f)
                            canvas.drawBitmap(drawBmp, null, dstRect, filterPaint)
                            canvas.restore()
                        } else {
                            canvas.save()
                            canvas.translate(
                                binding.videoPlayerView.translationX,
                                binding.videoPlayerView.translationY
                            )
                            canvas.scale(
                                binding.videoPlayerView.scaleX,
                                binding.videoPlayerView.scaleY,
                                width / 2f,
                                height / 2f
                            )
                            canvas.rotate(binding.videoPlayerView.rotation, width / 2f, height / 2f)
                            binding.videoPlayerView.draw(canvas)
                            canvas.restore()
                        }
                        if (binding.overlayContainer.childCount > 0) {
                            binding.overlayContainer.draw(canvas)
                        }
                        recordingSurface.unlockCanvasAndPost(canvas)
                    }
                } catch (e: Exception) {
                    Log.e("AddReelFragment", "Frame drawing error", e)
                }

                renderHandler.postDelayed(this, frameInterval)
            }
        }
        renderHandler.post(renderRunnable)

        Handler(Looper.getMainLooper()).postDelayed({
            stopVideoRecordingAndUpload(videoFile, sourceUri, durationMs)
        }, durationMs.coerceAtLeast(1000L))
    }


    private fun logVideoDimensions(file: File, label: String) {
        try {
            val retriever = MediaMetadataRetriever()

            retriever.setDataSource(file.absolutePath)

            val videoWidth = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull()

            val videoHeight = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull()

            val rotation = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)

            Log.d(
                "VIDEO_CROP_DEBUG",
                """
            ==============================
            $label
            file=${file.absolutePath}
            width=$videoWidth
            height=$videoHeight
            aspect=${
                    if (videoWidth != null && videoHeight != null && videoHeight != 0)
                        videoWidth.toFloat() / videoHeight.toFloat()
                    else "UNKNOWN"
                }
            rotation=$rotation
            sizeBytes=${file.length()}
            ==============================
            """.trimIndent()
            )

            retriever.release()

        } catch (e: Exception) {
            Log.e(
                "VIDEO_CROP_DEBUG",
                "Failed to read video dimensions",
                e
            )
        }
    }

    private fun stopVideoRecordingAndUpload(
        videoFile: File,
        originalUri: Uri,
        originalDurationMs: Long
    ) {
        if (!isRecording) return
        isRecording = false
        renderThread?.quitSafely()
        renderThread = null

        try {
            mediaRecorder?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaRecorder?.release()
        } catch (_: Exception) {
        }
        mediaRecorder = null
        videoPlayer?.pause()

        try {
            logVideoDimensions(videoFile, "RENDERED VIDEO")
        } catch (e: Exception) {
            Log.e("AddReelFragment", "Error stopping MediaRecorder", e)
        }

        Handler(Looper.getMainLooper()).postDelayed({
            muxVideoWithOriginalAudio(videoFile, originalUri, originalDurationMs)
        }, 100)
    }

    private fun muxVideoWithOriginalAudio(
        silentVideoFile: File,
        originalUri: Uri,
        durationMs: Long
    ) {
        val outputFile =
            File(requireContext().cacheDir, "HiHlo_Final_${System.currentTimeMillis()}.mp4")
        var muxer: MediaMuxer? = null
        var videoExtractor: MediaExtractor? = null
        var audioExtractor: MediaExtractor? = null
        try {
            videoExtractor = MediaExtractor()
            videoExtractor.setDataSource(silentVideoFile.absolutePath)
            val videoTrackIndex = (0 until videoExtractor.trackCount).firstOrNull { index ->
                val format = videoExtractor.getTrackFormat(index)
                format.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: throw Exception("No video track found")

            audioExtractor = MediaExtractor()
            try {
                val fd = requireContext().contentResolver.openFileDescriptor(originalUri, "r")
                if (fd != null) {
                    audioExtractor.setDataSource(fd.fileDescriptor)
                } else {
                    audioExtractor.setDataSource(requireContext(), originalUri, null)
                }
            } catch (e: Exception) {
                audioExtractor.setDataSource(requireContext(), originalUri, null)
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
                bufferInfo.flags = videoExtractor.sampleFlags
                muxer.writeSampleData(videoTrack, buffer, bufferInfo)
                videoExtractor.advance()
            }

            if (audioTrack != -1) {
                while (true) {
                    bufferInfo.size = audioExtractor.readSampleData(buffer, 0)
                    if (bufferInfo.size < 0) break
                    bufferInfo.presentationTimeUs = audioExtractor.sampleTime
                    bufferInfo.flags = audioExtractor.sampleFlags
                    muxer.writeSampleData(audioTrack, buffer, bufferInfo)
                    audioExtractor.advance()
                }
            }
            muxer.stop()
            uploadImage(outputFile, "V")
        } catch (e: Exception) {
            Log.e("AddReelFragment", "Muxing failed", e)
            uploadImage(silentVideoFile, "V")
        } finally {
            videoExtractor?.release()
            audioExtractor?.release()
            try {
                muxer?.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun getVideoDuration(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(requireContext(), uri)
            val time = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            time?.toLong() ?: 5000L
        } catch (e: Exception) {
            5000L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun setupCreativeTools() {
        binding.apply {
            // Text tool
            toolText.setOnClickListener {
                editingTextView = null
                showFullscreenTextDialog()
            }

            // Sticker tool
            toolSticker.setOnClickListener {
                val stickerSheet = StickerPickerBottomSheet()
                stickerSheet.onStickerSelected = { stickerText ->
                    addTextOverlay(stickerText, Color.WHITE, Typeface.DEFAULT, Gravity.CENTER)
                }
                stickerSheet.show(childFragmentManager, "StickerPicker")
            }

            // Music tool
            toolMusic.setOnClickListener {
                val musicSheet = MusicPickerBottomSheet()
                musicSheet.onMusicSelected = { musicName, streamUrl ->
                    customMusicUrl = streamUrl
                    selectedMusicBadge.visibility = View.VISIBLE
                    tvSelectedMusicName.text = "🎵 $musicName"
                    Toast.makeText(requireContext(), "Playing: $musicName", Toast.LENGTH_SHORT)
                        .show()
                    addTextOverlay(
                        "🎵 $musicName",
                        Color.WHITE,
                        Typeface.DEFAULT_BOLD,
                        Gravity.CENTER
                    )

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
                                Toast.makeText(
                                    requireContext(),
                                    "Failed to stream audio",
                                    Toast.LENGTH_SHORT
                                ).show()
                                true
                            }
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                musicSheet.show(childFragmentManager, "MusicPicker")
            }

            btnRemoveMusic.setOnClickListener {
                customMusicUrl = null
                selectedMusicBadge.visibility = View.GONE
                statusMediaPlayer?.stop()
                statusMediaPlayer?.release()
                statusMediaPlayer = null
            }

            // Filter / Effects tool
            toolEffects.setOnClickListener {
                rvFilters.visibility =
                    if (rvFilters.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }

            setupFilters()
        }
    }

    private fun setupFilters() {
        val filters = listOf(
            FilterItem("Normal", null),
            FilterItem("Grayscale", ColorMatrix().apply { setSaturation(0f) }),
            FilterItem("Sepia", ColorMatrix().apply {
                set(
                    floatArrayOf(
                        0.393f, 0.769f, 0.189f, 0f, 0f,
                        0.349f, 0.686f, 0.168f, 0f, 0f,
                        0.272f, 0.534f, 0.131f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }),
            FilterItem("Cool", ColorMatrix().apply {
                set(
                    floatArrayOf(
                        1f, 0f, 0f, 0f, 0f,
                        0f, 1f, 0f, 0f, 0f,
                        0f, 0f, 1.5f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            }),
            FilterItem("Warm", ColorMatrix().apply {
                set(
                    floatArrayOf(
                        1.5f, 0f, 0f, 0f, 0f,
                        0f, 1f, 0f, 0f, 0f,
                        0f, 0f, 0.8f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            })
        )

        binding.rvFilters.adapter = FilterAdapter(filters) { filter ->
            activeColorFilter =
                if (filter.colorMatrix != null) ColorMatrixColorFilter(filter.colorMatrix) else null
            binding.filterOverlay.colorFilter = activeColorFilter
            binding.selectedImageView.colorFilter = activeColorFilter
        }
        loadFilterThumbnail()
    }

    private fun loadFilterThumbnail() {
        val uri = if (UserPreference.selectedMediaList.isNotEmpty()) {
            UserPreference.selectedMediaList[0]
        } else {
            UserPreference.seletedUri
        }
        try {
            Glide.with(requireContext())
                .asBitmap()
                .load(uri)
                .into(object : com.bumptech.glide.request.target.CustomTarget<Bitmap>() {
                    override fun onResourceReady(
                        resource: Bitmap,
                        transition: com.bumptech.glide.request.transition.Transition<in Bitmap>?
                    ) {
                        val thumbnail = Bitmap.createScaledBitmap(resource, 150, 150, true)
                        (binding.rvFilters.adapter as? FilterAdapter)?.updateThumbnail(thumbnail)
                    }

                    override fun onLoadCleared(placeholder: android.graphics.drawable.Drawable?) {}
                })
        } catch (e: Exception) {
            e.printStackTrace()
        }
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

    private fun showFullscreenTextDialog() {
        val dialogView =
            LayoutInflater.from(requireContext()).inflate(R.layout.dialog_fullscreen_text, null)
        val dialog = Dialog(requireContext(), R.style.FullWidthDialog2).apply {
            setContentView(dialogView)
        }
        val window = dialog.window
        window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawableResource(android.R.color.transparent)
            statusBarColor = "#000000".toColorInt()
            navigationBarColor = "#000000".toColorInt()
            setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }

        val etText = dialogView.findViewById<EditText>(R.id.etFullscreenText)
        val btnClose = dialogView.findViewById<AppCompatImageView>(R.id.ivBack)
        val tvDoneDialog = dialogView.findViewById<AppCompatButton>(R.id.btnDone)
        val seekTextSize =
            dialogView.findViewById<com.google.android.material.slider.Slider>(R.id.seekTextSize)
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

        val fontItems = listOf(
            FontItem(
                "Classic",
                ResourcesCompat.getFont(requireContext(), R.font.manrope_bold)
                    ?: Typeface.DEFAULT_BOLD
            ),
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
            FontItem(
                "Light",
                ResourcesCompat.getFont(requireContext(), R.font.manrope_light)
                    ?: Typeface.create("sans-serif-light", Typeface.NORMAL)
            )
        )

        var selectedTypeface: Typeface = fontItems[0].typeface
        val rvFontPicker = dialogView.findViewById<RecyclerView>(R.id.rvFontPicker)
        val fontPickerAdapter = FontPickerAdapter(requireContext(), fontItems, 0) { fontItem ->
            selectedTypeface = fontItem.typeface
            etText.typeface = selectedTypeface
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

            val currentSp = originalTv.textSize / resources.displayMetrics.scaledDensity
            etText.textSize = currentSp
            seekTextSize.value = currentSp.coerceIn(10f, 50f)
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
        }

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
        val colorPagesAdapter =
            ColorPagesAdapter(requireContext(), colorPages, selectedTextColor) { selectedColor ->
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
        }

        etText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                etText.gravity = Gravity.CENTER
                etText.textAlignment = View.TEXT_ALIGNMENT_CENTER
            }

            override fun afterTextChanged(s: Editable?) {}
        })

        dialog.setOnDismissListener {
            editingTextView?.visibility = View.VISIBLE
            editingTextView = null
        }

        btnClose.setOnClickListener {
            dialog.dismiss()
        }

        tvDoneDialog.setOnClickListener {
            val userText = etText.text.toString().trim()
            val currentSpSize = etText.textSize / resources.displayMetrics.scaledDensity

            if (isEditingExisting) {
                editingTextView?.let { targetTv ->
                    val parentContainer = targetTv.parent as? View
                    if (userText.isEmpty()) {
                        if (parentContainer != null) {
                            binding.overlayContainer.removeView(parentContainer)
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
                        targetTv.maxWidth = resources.displayMetrics.widthPixels - dpToPx(64)
                        targetTv.visibility = View.VISIBLE
                    }
                }
            } else {
                if (userText.isNotEmpty()) {
                    addTextOverlay(
                        userText,
                        selectedTextColor,
                        selectedTypeface,
                        Gravity.CENTER,
                        currentSpSize
                    )
                }
            }
            editingTextView = null
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun setupColorPageIndicator(
        viewPager: ViewPager2,
        llIndicator: LinearLayout,
        totalPages: Int
    ) {
        llIndicator.removeAllViews()
        val pinkColor = ContextCompat.getColor(requireContext(), R.color.color_B90A66)
        val inactiveColor = Color.parseColor("#66FFFFFF")
        val dotViews = mutableListOf<ImageView>()

        for (i in 0 until totalPages) {
            val dot = ImageView(requireContext()).apply {
                val size = if (i == 0) dpToPx(7) else dpToPx(5)
                val lp = LinearLayout.LayoutParams(size, size).apply {
                    marginStart = dpToPx(3)
                    marginEnd = dpToPx(3)
                }
                layoutParams = lp
                setImageResource(R.drawable.dot_indicator)
                imageTintList =
                    android.content.res.ColorStateList.valueOf(if (i == 0) pinkColor else inactiveColor)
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
                    dot.imageTintList =
                        android.content.res.ColorStateList.valueOf(if (isSelected) pinkColor else inactiveColor)
                    dot.alpha = if (isSelected) 1.0f else 0.6f
                }
            }
        })
    }

    private fun addTextOverlay(
        text: String,
        selectedTextColor: Int = Color.WHITE,
        selectedTypeface: Typeface = Typeface.DEFAULT_BOLD,
        selectedGravity: Int = Gravity.CENTER,
        textSizeSp: Float = 24f
    ) {
        val maxAvailableWidth = resources.displayMetrics.widthPixels - dpToPx(64)
        val tv = TextView(requireContext()).apply {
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
        val container = FrameLayout(requireContext()).apply {
            setPadding(0, 0, 0, 0)
            isClickable = true
            isLongClickable = false
        }
        container.addView(
            tv, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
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
        binding.overlayContainer.addView(container, params)
        attachGesturesToView(container, isText = true)
    }

    private fun getRawDistance(event: MotionEvent): Float {
        val x = event.getX(0) - event.getX(1)
        val y = event.getY(0) - event.getY(1)
        return kotlin.math.hypot(x.toDouble(), y.toDouble()).toFloat()
    }

    private fun getRawAngle(event: MotionEvent): Float {
        val x = (event.getX(0) - event.getX(1)).toDouble()
        val y = (event.getY(0) - event.getY(1)).toDouble()
        return Math.toDegrees(kotlin.math.atan2(y, x)).toFloat()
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
        val touchSlop = ViewConfiguration.get(requireContext()).scaledTouchSlop
        var downX = 0f
        var downY = 0f

        view.setOnTouchListener { v, event ->
            if (!isEditingEnabled) {
                return@setOnTouchListener false
            }

            v.parent?.requestDisallowInterceptTouchEvent(true)

            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    selectedView = v
                    mode = 1
                    initialX = event.rawX
                    initialY = event.rawY
                    initialTranslationX = v.translationX
                    initialTranslationY = v.translationY
                    v.setLayerType(View.LAYER_TYPE_HARDWARE, null)
                    v.bringToFront()
                    if (isText) {
                        downX = event.rawX
                        downY = event.rawY
                    }
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    when (mode) {
                        1 -> {
                            v.translationX = initialTranslationX + (event.rawX - initialX)
                            v.translationY = initialTranslationY + (event.rawY - initialY)
                        }

                        2 -> {
                            if (event.pointerCount >= 2) {
                                val currentDistance = getRawDistance(event)
                                val currentAngle = getRawAngle(event)
                                val scaleFactor = currentDistance / initialDistance
                                v.scaleX = initialScaleX * scaleFactor
                                v.scaleY = initialScaleY * scaleFactor
                                v.rotation = initialRotation + (currentAngle - initialAngle)
                            }
                        }
                    }
                    true
                }

                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (event.pointerCount >= 2) {
                        mode = 2
                        initialDistance = getRawDistance(event)
                        initialAngle = getRawAngle(event)
                        initialScaleX = v.scaleX
                        initialScaleY = v.scaleY
                        initialRotation = v.rotation
                    }
                    true
                }

                MotionEvent.ACTION_POINTER_UP -> {
                    if (event.pointerCount > 1) {
                        val remainingIndex = if (event.actionIndex == 0) 1 else 0
                        mode = 1
                        initialX = event.getX(remainingIndex) + v.left + v.translationX
                        initialY = event.getY(remainingIndex) + v.top + v.translationY
                        initialTranslationX = v.translationX
                        initialTranslationY = v.translationY
                    } else {
                        mode = 0
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    v.setLayerType(View.LAYER_TYPE_NONE, null)
                    if (isText && mode == 1) {
                        val dx = kotlin.math.abs(event.rawX - downX)
                        val dy = kotlin.math.abs(event.rawY - downY)
                        if (dx <= touchSlop && dy <= touchSlop) {
                            val tv = (v as? FrameLayout)?.getChildAt(0) as? TextView
                            if (tv != null) {
                                editingTextView = tv
                                showFullscreenTextDialog()
                            }
                        }
                    }
                    mode = 0
                    true
                }

                MotionEvent.ACTION_CANCEL -> {
                    v.setLayerType(View.LAYER_TYPE_NONE, null)
                    mode = 0
                    true
                }

                else -> false
            }
        }
    }

    private fun ratioButtons() = listOf(
        binding.btnRatio1x1 to 1,
        binding.btnRatio4x5 to 2,
        binding.btnRatio3x4 to 3,
        binding.btnRatio4x3 to 4
    )

    private fun highlightRatioButton(index: Int) {
        ratioButtons().forEach { (b, i) ->
            b.setBackgroundResource(if (i == index) R.drawable.bg_ratio_selected else R.drawable.bg_ratio_unselected)
        }
    }

    private fun setupRatioButtons() {
        ratioButtons().forEach { (btn, index) ->
            btn.setOnClickListener {
                selectedRatioIndex = index
                UserPreference.selectedCropRatio = index
                highlightRatioButton(index)
                applyRatioPagerHeight(index)
            }
        }
    }

//    private fun applyRatioPagerHeight(ratioIndex: Int) {
//        binding.pagerContainer.post {
//            val width = binding.pagerContainer.width
//            val height = when (ratioIndex) {
//                1 -> width          // 1:1
//                2 -> width * 5 / 4  // 4:5
//                3 -> width * 4 / 3  // 3:4
//                4 -> width * 3 / 4  // 4:3
//                else -> width
//            }
//            val lp = binding.pagerContainer.layoutParams
//            lp.height = height
//            binding.pagerContainer.layoutParams = lp
//
//            val ratio = width.toFloat() / height.toFloat()
//            if (binding.selectedImageView.isVisible) {
//                binding.selectedImageView.setTargetAspectRatio(ratio)
//            }
//            if (binding.imageViewPager.isVisible) {
//                (binding.imageViewPager.adapter as? PostImagePagerAdapter)?.updateAspectRatio(ratio)
//            }
//            if (binding.videoPlayerView.isVisible && videoPlayer != null) {
//                binding.videoPlayerView.player = videoPlayer
//            }
//        }
//    }

    private fun applyRatioPagerHeight(ratioIndex: Int) {
        binding.pagerContainer.post {
            val width = binding.pagerContainer.width

            val height = when (ratioIndex) {
                1 -> width          // 1:1
                2 -> width * 5 / 4  // 4:5
                3 -> width * 4 / 3  // 3:4
                4 -> width * 3 / 4  // 4:3
                else -> width
            }

            val lp = binding.pagerContainer.layoutParams
            lp.height = height
            binding.pagerContainer.layoutParams = lp

            val ratio = width.toFloat() / height.toFloat()

            // Crop overlay only for Post
//            if (UserPreference.selectedMediaToUpload == "post") {
//                binding.cropOverlayView.setAspectRatio(ratio)
//            }

            if (UserPreference.selectedMediaToUpload == "post") {
                binding.cropOverlayView.setAspectRatio(ratio)

                binding.cropOverlayView.post {
                    binding.cropOverlayView.resetCropForCurrentImage()
                }
            }

            if (binding.selectedImageView.isVisible) {
                binding.selectedImageView.setTargetAspectRatio(ratio)
            }

            if (binding.imageViewPager.isVisible) {
                (binding.imageViewPager.adapter as? PostImagePagerAdapter)
                    ?.updateAspectRatio(ratio)
            }

            if (binding.videoPlayerView.isVisible && videoPlayer != null) {
                binding.videoPlayerView.player = videoPlayer
            }
        }
    }

    private fun setUI() {
        binding.apply {
            val isReel = UserPreference.selectedMediaToUpload == "reel"
            val isVideo = isReel || UserPreference.selectedMediaType == "V"

            val isPost = UserPreference.selectedMediaToUpload == "post"

            // for photo zoomable, just comment these two lines
            binding.selectedImageView.isEditingEnabled = !isPost
            binding.videoPlayerView.isEditingEnabled = !isPost

//            binding.cropOverlayView.isVisible = isPost
            binding.cropOverlayView.isVisible = isPost && !isVideo

            // NEW CODE
//            binding.cropOverlayView.isVisible = isPost
//            if (isPost) {
//                // Keep draggable text/stickers above the crop overlay
//                binding.overlayContainer.bringToFront()
//                // Keep the pink frame above text/stickers
//                binding.ratioFrameBorder.bringToFront()
//            }

//            if (isReel || isVideo) {
//                title.text = if (isReel) "Add Reel" else "New Post"
//                ratioScrollView.isVisible = false
//                ratioContainerRow.isVisible = false
//                belowPhotoToolsRow.isVisible = false
//                bgFillImage.isVisible = false
//                ratioFrameBorder.isVisible = false
//            } else {
//                title.text = "New Post"
//                ratioScrollView.isVisible = true
//                ratioContainerRow.isVisible = true
//                belowPhotoToolsRow.isVisible = true
//            }

            if (isReel) {
                title.text = "Add Reel"
                ratioScrollView.isVisible = false
                ratioContainerRow.isVisible = false
                belowPhotoToolsRow.isVisible = false
                bgFillImage.isVisible = false
                ratioFrameBorder.isVisible = false
            } else {
                title.text = "New Post"
                ratioScrollView.isVisible = true
                ratioContainerRow.isVisible = true
                belowPhotoToolsRow.isVisible = true
            }

            val mediaList = UserPreference.selectedMediaList
            if (!isVideo && mediaList.size > 1) {
                // Multi-image: set up ViewPager2
                selectedImageView.isVisible = false
                videoPlayerView.isVisible = false
                imageViewPager.isVisible = true
                imageViewPager.offscreenPageLimit = 10
                imageViewPager.clipChildren = true
                imageViewPager.clipToPadding = true
                (imageViewPager.getChildAt(0) as? ViewGroup)?.let { recyclerView ->
                    recyclerView.clipChildren = true
                    recyclerView.clipToPadding = true
                }
                val adapter = PostImagePagerAdapter(mediaList)
                imageViewPager.adapter = adapter

                // Dots
                dotIndicator.isVisible = true
                dotIndicator.removeAllViews()
                val dots = Array(mediaList.size) { android.widget.ImageView(requireContext()) }
                for (i in dots.indices) {
                    dots[i].setBackgroundResource(R.drawable.tab_selector_dots)
                    val params = android.widget.LinearLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                    params.setMargins(6, 0, 6, 0)
                    dotIndicator.addView(dots[i], params)
                }
                if (dots.isNotEmpty()) dots[0].isSelected = true

                // Bottom thumbnail strip
                rvThumbnailStrip.isVisible = true

                // Image counter badge
                tvImageCounter.isVisible = true
                tvImageCounter.text = "1/${mediaList.size}"

                val thumbAdapter = object :
                    androidx.recyclerview.widget.RecyclerView.Adapter<androidx.recyclerview.widget.RecyclerView.ViewHolder>() {
                    inner class VH(view: android.view.View) :
                        androidx.recyclerview.widget.RecyclerView.ViewHolder(view) {
                        val img: android.widget.ImageView = view.findViewById(R.id.imgThumb)
                    }

                    override fun onCreateViewHolder(
                        parent: android.view.ViewGroup,
                        viewType: Int
                    ): androidx.recyclerview.widget.RecyclerView.ViewHolder {
                        val v = android.view.LayoutInflater.from(parent.context)
                            .inflate(R.layout.item_thumbnail_strip, parent, false)
                        return VH(v)
                    }

                    override fun getItemCount() = mediaList.size
                    override fun onBindViewHolder(
                        holder: androidx.recyclerview.widget.RecyclerView.ViewHolder,
                        position: Int
                    ) {
                        holder as VH
                        com.bumptech.glide.Glide.with(holder.itemView.context)
                            .load(mediaList[position]).centerCrop().into(holder.img)
                        // Highlight selected
                        val isActive = imageViewPager.currentItem == position
                        holder.itemView.alpha = if (isActive) 1f else 0.45f
                        holder.itemView.scaleX = if (isActive) 1f else 0.88f
                        holder.itemView.scaleY = if (isActive) 1f else 0.88f
//                        holder.itemView.setOnClickListener {
//                            imageViewPager.currentItem = position
//                        }
                        // ================= NEW MULTI-PHOTO CROP CODE =================
                        holder.itemView.setOnClickListener {
                            val currentPosition = imageViewPager.currentItem
                            // Save crop box of the currently displayed photo
                            multiPhotoCropRects[currentPosition] =
                                binding.cropOverlayView.getCropRect()
                            // Change to clicked photo
                            imageViewPager.currentItem = position
                        }
                    }
                }
                rvThumbnailStrip.adapter = thumbAdapter

                // ================= NEW MULTI-PHOTO CROP CODE =================
                imageViewPager.registerOnPageChangeCallback(object :
                    androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
                    override fun onPageSelected(position: Int) {
                        // Restore crop box for the newly selected photo
                        val savedRect = multiPhotoCropRects[position]
                        if (savedRect != null) {
                            binding.cropOverlayView.setCropRect(savedRect)
                        } else {
                            binding.cropOverlayView.resetCropForCurrentImage()
                        }

                        // Existing thumbnail highlight logic
                        thumbAdapter.notifyDataSetChanged()
                        rvThumbnailStrip.smoothScrollToPosition(position)
                        tvImageCounter.text = "${position + 1}/${mediaList.size}"

                        for (i in dots.indices) {
                            dots[i].isSelected = (i == position)
                        }
                    }
                }
                )

                // Instagram-style default: the carousel takes the first photo's shape
                // (landscape -> 4:3, portrait -> 4:5, else 1:1) instead of always forcing
                // one shape. The user can still change it; every photo is cut to that ratio
                // and the feed shows the carousel at the same ratio (postHeightSize).
                if (!multiRatioInitialised) {
                    multiRatioInitialised = true
                    selectedRatioIndex = PostImagePagerAdapter.defaultRatioIndexFor(
                        requireContext(), mediaList.first()
                    )
                    UserPreference.selectedCropRatio = selectedRatioIndex
                }
                highlightRatioButton(selectedRatioIndex)
                applyRatioPagerHeight(selectedRatioIndex)

                // ─── Angle indicator wiring (pager — wired per page on scroll) ──
                imageViewPager.registerOnPageChangeCallback(object :
                    androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
                    override fun onPageSelected(position: Int) {
                        val pagerAdapter = imageViewPager.adapter as? PostImagePagerAdapter
                        pagerAdapter?.viewMap?.values?.forEach { v ->
                            v.onRotationChanged = null
                        }
                        pagerAdapter?.viewMap?.get(position)?.let { active ->
                            active.onRotationChanged = { degrees ->
                                if (degrees.toInt() == 0) {
                                    angleIndicatorRow.visibility = android.view.View.INVISIBLE
                                    angleIndicatorRow.playSoundEffect(android.view.SoundEffectConstants.CLICK)
                                } else {
                                    tvAngle.text = "${degrees.toInt()}°"
                                    angleIndicatorRow.visibility = android.view.View.VISIBLE
                                }
                            }
                        }
                        tvAngleReset.setOnClickListener {
                            pagerAdapter?.viewMap?.get(imageViewPager.currentItem)?.resetRotation()
                            angleIndicatorRow.visibility = android.view.View.INVISIBLE
                        }
                    }
                })
            } else {
                // Single image or video
                imageViewPager.isVisible = false
                dotIndicator.isVisible = false
                bgFillImage.isVisible = false
                rvThumbnailStrip.isVisible = false
                tvImageCounter.isVisible = false

                if (isVideo) {
                    // Video Media: full-screen with zoom and rotation enabled
                    selectedImageView.isVisible = false
                    videoPlayerView.isVisible = true
                    videoPlayerView.isEditingEnabled = true
                    videoPlayerView.isRotationEnabled = true
                    videoPlayerView.isEditingEnabled = isReel
                    videoPlayerView.isRotationEnabled = isReel
//                    videoPlayerView.resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                    if (isReel) {
                        videoPlayerView.resizeMode =
                            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                    } else {
                        videoPlayerView.resizeMode =
                            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    }

                    videoPlayerView.setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)

                    if (isReel) {
                        belowPhotoToolsRow.isVisible = false
                        ratioContainerRow.isVisible = false
                        ratioFrameBorder.isVisible = false
                        bgFillImage.isVisible = false
                    } else {
                        // Post video
                        belowPhotoToolsRow.isVisible = true
                        ratioContainerRow.isVisible = true
                        ratioFrameBorder.isVisible = true
                        bgFillImage.isVisible = false
                    }

                    videoPlayerView.onRotationChanged = { degrees ->
                        if (degrees.toInt() == 0) {
                            angleIndicatorRow.visibility = android.view.View.INVISIBLE
                            angleIndicatorRow.playSoundEffect(android.view.SoundEffectConstants.CLICK)
                        } else {
                            tvAngle.text = "${degrees.toInt()}°"
                            angleIndicatorRow.visibility = android.view.View.VISIBLE
                        }
                    }
                    tvAngleReset.setOnClickListener {
                        selectedImageView.resetRotation()
                        videoPlayerView.resetRotation()
                        angleIndicatorRow.visibility = android.view.View.INVISIBLE
                    }

                    if (isReel) {
                        pagerContainer.post {
                            val displayMetrics = resources.displayMetrics
                            val totalHeight = displayMetrics.heightPixels
                            val headerHeight = headerLayout.height
                            val availableHeight =
                                totalHeight - headerHeight - (40f * displayMetrics.density).toInt()
                            val lp = pagerContainer.layoutParams
                            lp.height =
                                availableHeight.coerceAtLeast((520f * displayMetrics.density).toInt())
                            pagerContainer.layoutParams = lp
                        }
                    }

                    val loadUri = UserPreference.seletedUri
                    if (loadUri != android.net.Uri.EMPTY && loadUri.toString().isNotEmpty()) {
                        videoPlayer?.release()
                        val player = ExoPlayer.Builder(requireContext()).build()
                        videoPlayer = player

                        videoPlayerView.player = player
                        player.repeatMode = Player.REPEAT_MODE_ALL
                        player.setMediaItem(MediaItem.fromUri(loadUri))

                        player.addListener(object : Player.Listener {
                            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                                Log.e("ADD_REEL_EXO", "Video Player Error: ${error.message}", error)
                            }
                        })

                        player.prepare()
                        player.playWhenReady = false
                        player.pause()
                        player.seekTo(0)

                        videoPlayerView.post {
                            videoPlayerView.player = player
                            player.playWhenReady = false
                            player.pause()
                        }
                    }
                } else {
                    // Image Media
                    videoPlayerView.isVisible = false
                    selectedImageView.isVisible = true

                    val loadUri = UserPreference.seletedUri
                    Glide.with(requireContext()).load(loadUri).into(selectedImageView)

                    // ─── Angle indicator wiring (single image) ───────────────────
                    selectedImageView.onRotationChanged = { degrees ->
                        if (degrees.toInt() == 0) {
                            angleIndicatorRow.visibility = android.view.View.INVISIBLE
                            angleIndicatorRow.playSoundEffect(android.view.SoundEffectConstants.CLICK)
                        } else {
                            tvAngle.text = "${degrees.toInt()}°"
                            angleIndicatorRow.visibility = android.view.View.VISIBLE
                        }
                    }
                    tvAngleReset.setOnClickListener {
                        selectedImageView.resetRotation()
                        videoPlayerView.resetRotation()
                        angleIndicatorRow.visibility = android.view.View.INVISIBLE
                    }
                }

                // apply default ratio
                applyRatioPagerHeight(selectedRatioIndex)
            }
        }
    }

    fun showProgressPercentage(visible: Boolean) {
        if (visible) {
            progressPercentageDialog?.dismiss()
            progressPercentageDialog = ProgressPercentageDialog(requireContext())
            progressPercentageDialog?.setCancelable(false)
            progressPercentageDialog?.show()
        } else {
            progressPercentageDialog?.dismiss()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        showProgressPercentage(false)
    }

    fun initializeS3Client(accessKey: String, secretKey: String): AmazonS3Client {
        val credentials = BasicAWSCredentials(accessKey, secretKey)
        val clientConfig = com.amazonaws.ClientConfiguration()
        clientConfig.connectionTimeout = 120000
        clientConfig.socketTimeout = 120000
        clientConfig.maxErrorRetry = 5
        return AmazonS3Client(credentials, clientConfig)
    }

    //added new method for multi image upload
    private fun uploadImageToS3ForMulti(mediaFiles: List<File>) {
        mediaFiles.forEachIndexed { i, f ->
            Log.e(
                "Upload>>>", "[$i] name=${f.name} mime=${MultipartUtils.getMimeType(f)} " +
                        "size=${f.length()} exists=${f.exists()}"
            )
        }
        Log.e(
            "Upload>>>", "assetType=${MultipartUtils.resolveAssetType(mediaFiles)}" +
                    " count=${mediaFiles.size}"
        )
        //added later
        val coverPath = RTVariable.COVER_PHOTO_PATH
        // Asset type can be "I" (all images), "V" (video) or "H" (mixed images + video).
        // Decide the thumbnail source from the FIRST file, so "H" works whichever comes first.
        val firstIsImage = MultipartUtils.getMimeType(mediaFiles[0])?.startsWith("image") == true
        val coverFile = if (firstIsImage) {
            // First item is an image: thumbnail from that image
            ImageThumbnailUtils.createImageThumbnail(requireContext(), mediaFiles[0])
            //createImageThumbnail(mediaFiles[0])
        } else if (coverPath.isNotEmpty() && File(coverPath).exists()) {
            File(coverPath)
        } else {
            MediaUtils.extractVideoThumbnail(requireContext(), mediaFiles[0])
        }
        // The cover goes to add-post as the multipart "thumbnail" part, so there
        // is no separate S3/Bunny upload any more (its URL was never used, and
        // a failure there left the progress dialog on screen forever).
        val thumbnail = if (coverFile != null && coverFile.exists()) {
            RTVariable.COVER_PHOTO_PATH = ""
            com.app.hihlo.utils.CoverPhotoCache.saveCover(
                requireContext(),
                mediaFiles[0].absolutePath,
                null,
                coverFile.absolutePath
            )
            coverFile
        } else {
            File("")
        }
        uploadPost(mediaFiles, thumbnail)
    }
    // Multi-image upload: uploads each file, collects URLs, then calls API when all done
    /*private fun uploadImageToS3ForMulti(context: Context, file: File, index: Int) {
        val s3Data = Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload?.S3Details
        val bucketName = s3Data?.BUCKET_NAME ?: return
        val objectKey = "${System.currentTimeMillis()}_$index.jpg"

        val s3Client = initializeS3Client(s3Data.ACCESS_KEY ?: "", s3Data.SECRET_KEY ?: "")
        val transferUtility = TransferUtility.builder().context(context).s3Client(s3Client).build()
        com.amazonaws.mobileconnectors.s3.transferutility.TransferNetworkLossHandler.getInstance(context)

        val uploadObserver = transferUtility.upload(bucketName, objectKey, file)
        uploadObserver.setTransferListener(object : TransferListener {
            override fun onStateChanged(id: Int, state: TransferState) {
                if (state == TransferState.COMPLETED) {
                    val cdnRaw = Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload?.AWS_CDN_URL?.trim()?.trimEnd('/')
                    val mediaUrl = if (!cdnRaw.isNullOrEmpty()) {
                        if (cdnRaw.startsWith("http://") || cdnRaw.startsWith("https://")) "$cdnRaw/$objectKey" else "https://$cdnRaw/$objectKey"
                    } else if (bucketName.isNotEmpty()) {
                        "https://${bucketName}.s3.amazonaws.com/$objectKey"
                    } else {
                        "https://s3.amazonaws.com/$objectKey"
                    }
                    synchronized(uploadedUrls) {
                        uploadedUrls[index] = mediaUrl
                        if (uploadedUrls.size == totalToUpload) {
                            // All uploaded — join in original pick order (sorted by key)
                            requireActivity().runOnUiThread {
                                showProgressPercentage(false)
                                Log.e("Upload", "name=${file.name} mime=${MultipartUtils.getMimeType(file)}" +
                                        " size=${file.length()}")
                                uploadPost(listOf(file))
                                val combinedUrl = uploadedUrls.entries
                                    .sortedBy { it.key }
                                    .joinToString(",") { it.value }
                                val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload?.authToken
                                viewModel.hitAddPostApi(
                                    token,
                                    AddPostRequest(
                                        assetUrl = combinedUrl,
                                        assetType = "I",
                                        caption = binding.caption.text.toString(),
                                        postHeightSize = UserPreference.selectedCropRatio
                                    )
                                )
                            }
                        }
                    }
                } else if (state == TransferState.FAILED) {
                    requireActivity().runOnUiThread {
                        showProgressPercentage(false)
                        Toast.makeText(context, getString(R.string.some_error_occurred_please_try_again), Toast.LENGTH_SHORT).show()
                    }
                }
            }

            override fun onProgressChanged(id: Int, bytesCurrent: Long, bytesTotal: Long) {
                val percentDone = (bytesCurrent.toFloat() / bytesTotal.toFloat() * 100).toInt()
                progressPercentageDialog?.uploadPercentageChange(percentDone)
            }

            override fun onError(id: Int, ex: Exception) {
                requireActivity().runOnUiThread { showProgressPercentage(false) }
                logD("S3 Upload Error: ${ex.message}")
            }
        })
    }*/

    /*fun uploadImageToS3(
        context: Context,
        file: File,
        bucketName: String,
        objectKey: String,
        accessKey: String,
        secretKey: String,
        assetType: String,
        thumbnailUrl: String? = null
    ) {
        val s3Client = initializeS3Client(accessKey, secretKey)
        val transferUtility = TransferUtility.builder().context(context).s3Client(s3Client).build()
        com.amazonaws.mobileconnectors.s3.transferutility.TransferNetworkLossHandler.getInstance(context)

        val uploadObserver = transferUtility.upload(bucketName, objectKey, file)
        showProgressPercentage(true)
        uploadObserver.setTransferListener(object : TransferListener {
            override fun onStateChanged(id: Int, state: TransferState) {
                if (state == TransferState.COMPLETED) {
                    showProgressPercentage(false)
                    val cdnRaw = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.AWS_CDN_URL?.trim()?.trimEnd('/')
                    val mediaUrl = if (!cdnRaw.isNullOrEmpty()) {
                        if (cdnRaw.startsWith("http://") || cdnRaw.startsWith("https://")) "$cdnRaw/$objectKey" else "https://$cdnRaw/$objectKey"
                    } else if (bucketName.isNotEmpty()) {
                        "https://${bucketName}.s3.amazonaws.com/$objectKey"
                    } else {
                        "https://s3.amazonaws.com/$objectKey"
                    }
                    val resolvedAssetType = if (assetType.isNotEmpty()) assetType else (if (UserPreference.selectedMediaType.isNotEmpty()) UserPreference.selectedMediaType else "I")
                    val authToken = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken
                    val postRequest = AddPostRequest(
                        assetUrl = mediaUrl,
                        assetType = resolvedAssetType,
                        caption = binding.caption.text.toString(),
                        postHeightSize = UserPreference.selectedCropRatio,
                        thumbnail = thumbnailUrl
                    )
                    if (resolvedAssetType == "V" || UserPreference.selectedMediaToUpload == "reel") {
                        viewModel.hitAddReelApi(authToken, postRequest)
                    } else {
                        viewModel.hitAddPostApi(authToken, postRequest)
                    }
                } else if (state == TransferState.FAILED) {
                    Toast.makeText(requireContext(), getString(R.string.some_error_occurred_please_try_again), Toast.LENGTH_SHORT).show()
                }
            }

            override fun onProgressChanged(id: Int, bytesCurrent: Long, bytesTotal: Long) {
                val percentDone = (bytesCurrent.toFloat() / bytesTotal.toFloat() * 100).toInt()
                progressPercentageDialog?.uploadPercentageChange(percentDone)
            }

            override fun onError(id: Int, ex: Exception) {
                showProgressPercentage(false)
                logD("S3 Upload Error: ${ex.message}")
            }
        })
    }*/


    private fun uploadImage(imageFile: File, assetType: String) {
        val caption = binding.caption.text.toString()

        // The add-post / post-reels endpoints receive the media file itself as
        // multipart, so it is sent once, straight to them. Before, the file and
        // its cover were first uploaded to S3/Bunny, that URL was thrown away,
        // and then the whole file was uploaded a second time to the API with
        // no progress shown ("Uploading : 100%" sat on screen meanwhile).
        val coverFile: File? = if (assetType == "V" || assetType == "I") {
            if (assetType == "I") {
                // Image post: build a small JPEG thumbnail from the image itself
                ImageThumbnailUtils.createImageThumbnail(requireContext(), imageFile)
            } else {
                // Video: user-picked cover, else a frame extracted from the video
                val coverPath = RTVariable.COVER_PHOTO_PATH
                if (coverPath.isNotEmpty() && File(coverPath).exists()) {
                    File(coverPath)
                } else {
                    MediaUtils.extractVideoThumbnail(requireContext(), imageFile)
                }
            }
        } else {
            null
        }

        val thumbnail = if (coverFile != null && coverFile.exists()) {
            RTVariable.COVER_PHOTO_PATH = ""
            com.app.hihlo.utils.CoverPhotoCache.saveCover(
                requireContext(),
                imageFile.absolutePath,
                null,
                coverFile.absolutePath
            )
            coverFile
        } else {
            File("")
        }

        Log.e(
            "Upload",
            "name=${imageFile.name} mime=${MultipartUtils.getMimeType(imageFile)}" +
                    " size=${imageFile.length()}"
        )

        if (UserPreference.selectedMediaToUpload == "reel") {
            uploadReel(listOf(imageFile), caption, thumbnail)
        } else {
            uploadPost(listOf(imageFile), thumbnail)
        }
    }

    /**
     * Captures the post video edit (ratio crop, filter, text/stickers) and
     * renders + uploads it in the background, then returns to Home at once.
     * Same output as [renderVideoWithOverlaysAndUpload], without having to
     * play the whole clip on this screen first.
     */
    private fun exportPostVideoInBackground(sourceUri: Uri) {
        val outWidth = 1080
        val ratio = when (selectedRatioIndex) {
            1 -> 1f        // 1:1
            2 -> 0.8f      // 4:5
            3 -> 0.75f     // 3:4
            4 -> 4f / 3f   // 4:3
            else -> 1f
        }
        val outHeight = ((outWidth / ratio).toInt() / 2) * 2

        val playerView = binding.videoPlayerView
        // View translation is in screen pixels; scale it to the output frame.
        val k = if (playerView.width > 0) outWidth.toFloat() / playerView.width else 1f

        val colorMatrix = activeColorFilter?.let { filter ->
            ColorMatrix().also { filter.getColorMatrix(it) }
        }

        val overlayBitmap = captureOverlay(binding.overlayContainer, outWidth, outHeight)

        val spec = VideoExportSpec(
            sourceUri = sourceUri,
            outWidth = outWidth,
            outHeight = outHeight,
            // On screen the post video uses RESIZE_MODE_ZOOM (centre crop).
            layout = Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP,
            scale = playerView.scaleX,
            rotationDegrees = playerView.rotation,
            translateX = playerView.translationX * k,
            translateY = playerView.translationY * k,
            colorMatrix = colorMatrix,
            overlayBitmap = overlayBitmap
        )

        val caption = binding.caption.text.toString()
        val authToken = "Bearer " + Preferences
            .getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)
            ?.payload?.authToken
        val postHeightSize = UserPreference.selectedCropRatio
        val userCoverPath = RTVariable.COVER_PHOTO_PATH
        RTVariable.COVER_PHOTO_PATH = ""
        val appContext = requireContext().applicationContext

        startBackgroundJob(
            uploadType = "post",
            convert = { onProgress -> VideoExporter.export(appContext, spec, onProgress) },
            upload = { converted, onProgress ->
                val videoFile = converted ?: throw IllegalStateException("No converted video")
                val thumbnail = if (userCoverPath.isNotEmpty() && File(userCoverPath).exists()) {
                    File(userCoverPath)
                } else {
                    MediaUtils.extractVideoThumbnail(appContext, videoFile) ?: File("")
                }
                val response = ApiRepository().addPostApiMultiPart(
                    authToken,
                    "V",
                    caption,
                    postHeightSize,
                    thumbnail,
                    listOf(videoFile),
                    onProgress
                )
                BackgroundUploadManager.Outcome(
                    success = response.status == 1 && response.code == 200,
                    message = response.message
                )
            }
        )
    }

    /** Draws [container] (text / stickers) scaled to [outW] x [outH], or null if empty. */
    private fun captureOverlay(container: ViewGroup, outW: Int, outH: Int): Bitmap? {
        if (container.childCount == 0 || container.width <= 0 || container.height <= 0) {
            return null
        }
        return try {
            val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.scale(
                outW.toFloat() / container.width,
                outH.toFloat() / container.height
            )
            container.draw(canvas)
            bmp
        } catch (e: Exception) {
            Log.e("AddReelFragment", "Overlay capture failed", e)
            null
        }
    }

    private fun setPreparingUpload(preparing: Boolean) {
        isPreparingUpload = preparing
        if (!::binding.isInitialized || view == null) return
        // Kept enabled so it isn't greyed out; isPreparingUpload blocks taps.
        binding.uploadButton.text = if (preparing) "Uploading..." else "Upload"
    }

    /**
     * Hands the upload to [BackgroundUploadManager] and goes back to where the
     * user started (Home or Profile) right away, like Instagram.
     */
    private fun startBackgroundUpload(
        uploadType: String,
        preview: BackgroundUploadManager.Preview?,
        call: suspend (onProgress: (Int) -> Unit) -> BackgroundUploadManager.Outcome
    ) {
        startBackgroundJob(uploadType, null, preview) { _, onProgress -> call(onProgress) }
    }

    private fun previewOf(files: List<File>): BackgroundUploadManager.Preview? =
        files.firstOrNull()?.let {
            BackgroundUploadManager.Preview(it.absolutePath, MultipartUtils.isVideo(it))
        }

    private fun startBackgroundJob(
        uploadType: String,
        convert: (suspend (onProgress: (Int) -> Unit) -> File)?,
        preview: BackgroundUploadManager.Preview? = null,
        upload: suspend (convertedFile: File?, onProgress: (Int) -> Unit) -> BackgroundUploadManager.Outcome
    ) {
        val started = BackgroundUploadManager.start(requireContext(), uploadType, convert, preview, upload)
        if (!started) {
            setPreparingUpload(false)
            Toast.makeText(
                requireContext(),
                "Please wait, your previous upload is still in progress",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        isPreparingUpload = false
        showProgressPercentage(false)
        if (UserPreference.mediaUploadSource == "profile") {
            findNavController().popBackStack(R.id.profileFragment, false)
        } else {
            (requireActivity() as? HomeActivity)?.popBackToHome()
        }
    }

    private fun uploadReel(mediaFiles: List<File>, caption: String, thumbnail: File) {
        val authToken = "Bearer " + Preferences
            .getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)
            ?.payload?.authToken
        val assetType = MultipartUtils.resolveAssetType(mediaFiles)
        startBackgroundUpload("reel", previewOf(mediaFiles)) { onProgress ->
            val response = ApiRepository().addReelApiMultiPart(
                authToken,
                assetType,
                caption,
                thumbnail,
                mediaFiles,
                onProgress
            )
            BackgroundUploadManager.Outcome(
                success = response.status == 1 && response.code == 200,
                message = response.message
            )
        }
    }

    private fun uploadPost(mediaFiles: List<File>, thumbnail: File) {
        val caption = binding.caption.text.toString()
        val authToken = "Bearer " + Preferences
            .getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)
            ?.payload?.authToken
        val postHeightSize = UserPreference.selectedCropRatio

        val assetType = MultipartUtils.resolveAssetType(mediaFiles)
        startBackgroundUpload("post", previewOf(mediaFiles)) { onProgress ->
            val response = ApiRepository().addPostApiMultiPart(
                authToken,
                assetType,
                caption,
                postHeightSize,
                thumbnail,
                mediaFiles,
                onProgress
            )
            BackgroundUploadManager.Outcome(
                success = response.status == 1 && response.code == 200,
                message = response.message
            )
        }
    }
}
