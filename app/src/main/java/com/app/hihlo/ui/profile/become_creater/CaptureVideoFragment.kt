package com.app.hihlo.ui.profile.become_creater

import com.app.hihlo.utils.keepBelowStatusBar
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentCaptureVideoBinding
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.profile.become_creater.model.UserToCreatorRequest
import com.app.hihlo.ui.profile.become_creater.view_model.CaptureVideoViewModel
import com.app.hihlo.ui.profile.model.ImageItem
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.ui.test.ui.VerifyIntroActivity
import com.app.hihlo.ui.test.ui.VerifyInstructionsActivity
import com.app.hihlo.ui.test.ui.applyVerifyFlowSystemBarInsets
import com.app.hihlo.upload.UploaderFactory
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status
import com.bumptech.glide.Glide
import java.io.File
import java.io.IOException

class CaptureVideoFragment : Fragment() {
    private lateinit var binding: FragmentCaptureVideoBinding
    private val viewModel: CaptureVideoViewModel by viewModels()
    private var imageList: ArrayList<ImageItem> = arrayListOf()
    private var selectedVideoPath = ""
    private var isUploading = false

    private var videoPlayer: androidx.media3.exoplayer.ExoPlayer? = null

    private var wasVideoPlayingBeforePause = false

    private val verifyIntroLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult

        val videoPath = result.data?.getStringExtra(VerifyIntroActivity.EXTRA_VIDEO_PATH)
        if (videoPath.isNullOrBlank()) {
            Toast.makeText(requireContext(), "Video capture failed. Please try again.", Toast.LENGTH_SHORT).show()
        } else {
            showSelectedVideo(videoPath)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let { args ->
            imageList = args.getParcelableArrayList<ImageItem>("image_list") ?: arrayListOf()
            selectedVideoPath = args.getString("videoUri").orEmpty()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentCaptureVideoBinding.inflate(inflater, container, false)
        // Keep the header below the status bar (edge-to-edge). Shared helper: utils/SystemBarPadding.kt
        binding.root.keepBelowStatusBar()
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        requireActivity().applyVerifyFlowSystemBarInsets(binding.root)

        binding.backButton.setOnClickListener { findNavController().popBackStack() }
        binding.captureButton.setOnClickListener { launchVerificationInstructions() }
        binding.btnContinue.setOnClickListener { uploadMedia() }
        viewModel.getUserToCreatorLiveData().observe(viewLifecycleOwner) { resource ->
            when (resource.status) {
                Status.SUCCESS -> {
                    ProcessDialog.dismissDialog(true)
                    isUploading = false
                    if (resource.data?.status == 1) {
                        Toast.makeText(requireContext(), resource.data.message, Toast.LENGTH_SHORT).show()
                        findNavController().navigate(
                            R.id.homeNewFragment,
                            Bundle().apply { putBoolean("refreshCreatorStatus", true) },
                            NavOptions.Builder().setPopUpTo(R.id.homeNewFragment, true).build()
                        )
                    } else {
                        Toast.makeText(
                            requireContext(),
                            resource.data?.message ?: "Unable to submit verification",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
                Status.LOADING -> ProcessDialog.showDialog(requireContext(), true)
                Status.ERROR -> {
                    ProcessDialog.dismissDialog(true)
                    isUploading = false
                    Log.e(TAG, "Creator verification request failed: ${resource.message}")
                    Toast.makeText(
                        requireContext(),
                        resource.message ?: "Unable to submit verification",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        if (selectedVideoPath.isNotBlank()) showSelectedVideo(selectedVideoPath)

        binding.btnPlay.setOnClickListener {
            val player = videoPlayer ?: return@setOnClickListener

            if (player.isPlaying) {
                player.pause()
            } else {
                player.play()
            }
        }

        binding.captureVideoPlayer.setOnClickListener {
            val player = videoPlayer ?: return@setOnClickListener

            if (player.isPlaying) {
                player.pause()
            } else {
                player.play()
            }
        }
    }

    private fun launchVerificationInstructions() {
        val intent = Intent(requireContext(), VerifyInstructionsActivity::class.java).apply {
            putParcelableArrayListExtra(VerifyIntroActivity.EXTRA_IMAGE_LIST, imageList)
        }
        verifyIntroLauncher.launch(intent)
    }

    private fun showSelectedVideo(path: String) {
        val videoFile = File(path)
        if (!videoFile.isFile || videoFile.length() == 0L) {
            Toast.makeText(requireContext(), "Captured video is unavailable. Please retake it.", Toast.LENGTH_SHORT).show()
            return
        }
        selectedVideoPath = videoFile.absolutePath
        binding.btnContinue.isEnabled = true
        binding.btnContinue.backgroundTintList = ContextCompat.getColorStateList(requireContext(), R.color.theme)
        binding.btnPlay.visibility = View.VISIBLE
        binding.captureButton.text = "Retake Video"

//        Glide.with(this)
//            .load(videoFile)
//            .thumbnail(0.1f)
//            .into(binding.ivCaptureVideo)

        setupVideoPlayer(videoFile.absolutePath)
    }

    private fun uploadMedia() {
        if (isUploading) return
        if (selectedVideoPath.isBlank()) {
            Toast.makeText(requireContext(), "Please capture a video for verification", Toast.LENGTH_SHORT).show()
            return
        }
        if (imageList.size != 4 || imageList.any { it.imageUri == null }) {
            Toast.makeText(requireContext(), "Please add all 4 pictures", Toast.LENGTH_SHORT).show()
            return
        }

        val imageFiles = try {
            imageList.mapIndexed { index, item -> uriToFile(item.imageUri!!, index) }
        } catch (exception: IOException) {
            Log.e(TAG, "Unable to read selected creator photos", exception)
            Toast.makeText(requireContext(), "Unable to read selected photos. Please try again.", Toast.LENGTH_SHORT).show()
            return
        } catch (exception: SecurityException) {
            Log.e(TAG, "Permission denied while reading selected creator photos", exception)
            Toast.makeText(requireContext(), "Unable to read selected photos. Please try again.", Toast.LENGTH_SHORT).show()
            return
        }

        val videoFile = File(selectedVideoPath)
        if (!videoFile.isFile || videoFile.length() == 0L) {
            Toast.makeText(requireContext(), "Captured video is unavailable. Please retake it.", Toast.LENGTH_SHORT).show()
            return
        }

        isUploading = true
        val files = listOf(videoFile to "V") + imageFiles.map { it to "I" }
        val uploadedImageUrls = arrayOfNulls<String>(imageFiles.size)
        val completedUploads = BooleanArray(files.size)
        var completedCount = 0
        var uploadFailed = false
        var videoUrl: String? = null
        val uploader = UploaderFactory.create(requireContext())

        fun completeUpload(index: Int, mediaType: String, url: String?, error: Exception?) {
            if (completedUploads[index]) return
            completedUploads[index] = true
            completedCount++
            if (error != null) {
                uploadFailed = true
                Log.e(TAG, "Creator media upload failed", error)
            } else if (mediaType == "V") {
                videoUrl = url
            } else {
                uploadedImageUrls[index - 1] = url
            }

            if (completedCount != files.size) return
            ProcessDialog.dismissDialog(true)
            if (uploadFailed || videoUrl.isNullOrBlank() || uploadedImageUrls.any { it.isNullOrBlank() }) {
                isUploading = false
                Toast.makeText(requireContext(), "Media upload failed. Please try again.", Toast.LENGTH_SHORT).show()
                return
            }

            val token = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)
                ?.payload?.authToken.orEmpty()
            viewModel.hitUserToCreator(
                "Bearer $token",
                UserToCreatorRequest(
                    imageUrls = uploadedImageUrls.filterNotNull(),
                    videoUrl = videoUrl
                )
            )
        }

        ProcessDialog.showDialog(requireContext(), true)
        files.forEachIndexed { index, (file, mediaType) ->
            uploader.upload(
                file = file,
                assetType = mediaType,
                uploadType = "post",
                onProgress = {},
                onSuccess = { url ->
                    activity?.runOnUiThread { completeUpload(index, mediaType, url, null) }
                },
                onError = { error ->
                    activity?.runOnUiThread { completeUpload(index, mediaType, null, error) }
                }
            )
        }
    }

    private fun setupVideoPlayer(path: String) {
        videoPlayer?.release()
        val videoFile = File(path)

        if (!videoFile.isFile || videoFile.length() == 0L) {
            return
        }

        videoPlayer = androidx.media3.exoplayer.ExoPlayer.Builder(requireContext()).build()
            .also { com.app.hihlo.utils.VideoRestart.register(it) }

        binding.captureVideoPlayer.player = videoPlayer

        val mediaItem = androidx.media3.common.MediaItem.fromUri(
            Uri.fromFile(videoFile)
        )

        videoPlayer?.setMediaItem(mediaItem)

        videoPlayer?.prepare()

        // Don't start automatically
        videoPlayer?.playWhenReady = false

        videoPlayer?.addListener(object : androidx.media3.common.Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                binding.btnPlay.visibility =
                    if (isPlaying) View.GONE else View.VISIBLE
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == androidx.media3.common.Player.STATE_ENDED) {
                    videoPlayer?.pause()
                    videoPlayer?.seekTo(0)
                    binding.btnPlay.visibility = View.VISIBLE
                }
            }
        })

        binding.ivCaptureVideo.visibility = View.GONE
        binding.captureVideoPlayer.visibility = View.VISIBLE
        binding.btnPlay.visibility = View.VISIBLE
    }

    override fun onResume() {
        super.onResume()

        if (wasVideoPlayingBeforePause) {
            binding.captureVideoPlayer.post {
                videoPlayer?.play()
            }
            wasVideoPlayingBeforePause = false
        }
    }

    override fun onPause() {
        super.onPause()
        wasVideoPlayingBeforePause = videoPlayer?.isPlaying == true
        videoPlayer?.pause()
    }

    override fun onDestroyView() {
        videoPlayer?.release()
        videoPlayer = null
        super.onDestroyView()
    }

    private fun uriToFile(uri: Uri, index: Int): File {
        val file = File.createTempFile("creator_image_${index}_", ".jpg", requireContext().cacheDir)
        requireContext().contentResolver.openInputStream(uri)?.use { inputStream ->
            file.outputStream().use { outputStream -> inputStream.copyTo(outputStream) }
        } ?: throw IOException("Unable to open selected photo")
        return file
    }

    companion object {
        private const val TAG = "CaptureVideoFragment"
    }
}
