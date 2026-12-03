package com.app.hihlo.ui.test.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.CountDownTimer
import android.view.TextureView
import android.widget.ImageButton
import android.widget.TextView
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.app.hihlo.R
import com.app.hihlo.ui.test.widget.CountdownRingView
import java.io.File

class VerifyCameraActivity : AppCompatActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var countdownRing: CountdownRingView
    private lateinit var tvGesture: TextView
    private lateinit var pipFrame: FrameLayout
    private lateinit var videoPip: TextureView
    private var samplePlayer: MediaPlayer? = null
    private var sampleSurface: android.view.Surface? = null
    private var pipIntroStarted = false

    private var cameraProvider: ProcessCameraProvider? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var lensFacing = CameraSelector.LENS_FACING_FRONT

    private var countdownTimer: CountDownTimer? = null
    private var remainingAtPauseMillis: Long = 0L
    private var isDiscardingRecording = false

    private val gestureScript = listOf(0L to R.string.verify_gesture_turn_head)
//    private val totalDurationMillis = 30_000L
    private val totalDurationMillis = 10_000L

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCamera() else finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_verify_camera)

        previewView = findViewById(R.id.previewView)
        countdownRing = findViewById(R.id.countdownRing)
        tvGesture = findViewById(R.id.tvGestureInstruction)
        pipFrame = findViewById(R.id.pipFrame)
        videoPip = findViewById(R.id.videoPip)

        countdownRing.setTotalMillis(totalDurationMillis)
        tvGesture.setText(gestureScript.first().second)

        setUpPip()

        val closeButton = findViewById<ImageButton>(R.id.btnClose)
        applyVerifyFlowStatusBarInsets(
            findViewById(android.R.id.content),
            closeButton,
            countdownRing
        )
        closeButton.setOnClickListener { onCloseTapped() }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            requestPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun setUpPip() {
        videoPip.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(
                surface: android.graphics.SurfaceTexture,
                width: Int,
                height: Int
            ) {
                val player = MediaPlayer.create(
                    this@VerifyCameraActivity,
                    Uri.parse("android.resource://$packageName/${R.raw.sample_gesture}")
                ) ?: return
                samplePlayer = player
                player.isLooping = true
                player.setVolume(0f, 0f)
                sampleSurface = android.view.Surface(surface)
                player.setSurface(sampleSurface)
                player.start()
                animatePipIntoPlace()
            }

            override fun onSurfaceTextureSizeChanged(
                surface: android.graphics.SurfaceTexture,
                width: Int,
                height: Int
            ) = Unit

            override fun onSurfaceTextureDestroyed(surface: android.graphics.SurfaceTexture): Boolean {
                samplePlayer?.release()
                samplePlayer = null
                sampleSurface?.release()
                sampleSurface = null
                return true
            }

            override fun onSurfaceTextureUpdated(surface: android.graphics.SurfaceTexture) = Unit
        }
    }

    private fun animatePipIntoPlace() {
        if (pipIntroStarted) return
        pipIntroStarted = true
        pipFrame.post {
            val scaleX = pipFrame.rootView.width.toFloat() / pipFrame.width
            val scaleY = pipFrame.rootView.height.toFloat() / pipFrame.height
            pipFrame.pivotX = pipFrame.width.toFloat()
            pipFrame.pivotY = pipFrame.height.toFloat()
            pipFrame.scaleX = scaleX
            pipFrame.scaleY = scaleY
            pipFrame.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(500L)
                .start()
        }
    }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            cameraProvider = providerFuture.get()
            bindCameraUseCases()
            startRecordingAndCountdown()
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindCameraUseCases() {
        val provider = cameraProvider ?: return
        provider.unbindAll()

        val preview = Preview.Builder().build().also {
            it.setSurfaceProvider(previewView.surfaceProvider)
        }
        val recorder = Recorder.Builder().build()
        val newVideoCapture = VideoCapture.withOutput(recorder)

        val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()

        provider.bindToLifecycle(this, selector, preview, newVideoCapture)
        videoCapture = newVideoCapture
    }

    private fun startRecordingAndCountdown() {
        val capture = videoCapture ?: return
        val outputFile = File(cacheDir, "verification_${System.currentTimeMillis()}.mp4")
        val outputOptions = FileOutputOptions.Builder(outputFile).build()

        activeRecording = capture.output
            .prepareRecording(this, outputOptions)
            .start(ContextCompat.getMainExecutor(this)) { event ->
                if (event is VideoRecordEvent.Finalize && !isDiscardingRecording) {
                    if (event.hasError()) {
                        Toast.makeText(this, "Video recording failed. Please try again.", Toast.LENGTH_SHORT).show()
                        finish()
                    } else {
                        onRecordingFinished(outputFile)
                    }
                }
            }

        startCountdown(totalDurationMillis)
    }

    private fun startCountdown(fromMillis: Long) {
        countdownTimer = object : CountDownTimer(fromMillis, 100L) {
            override fun onTick(millisUntilFinished: Long) {
                remainingAtPauseMillis = millisUntilFinished
                countdownRing.setRemainingMillis(millisUntilFinished)
                val elapsed = totalDurationMillis - millisUntilFinished
                gestureScript.lastOrNull { elapsed >= it.first }?.let { tvGesture.setText(it.second) }
            }

            override fun onFinish() {
                remainingAtPauseMillis = 0L
                countdownRing.setRemainingMillis(0)
                activeRecording?.stop()
            }
        }.start()
    }

    private fun onRecordingFinished(outputFile: File) {
        if (!outputFile.isFile || outputFile.length() == 0L) {
            Toast.makeText(this, "Captured video is unavailable. Please try again.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        setResult(
            Activity.RESULT_OK,
            Intent().putExtra(VerifyIntroActivity.EXTRA_VIDEO_PATH, outputFile.absolutePath)
        )
        finish()
    }

    private fun onCloseTapped() {
        if (activeRecording != null) {
            countdownTimer?.cancel()
            CancelVerificationBottomSheet(
                onContinue = { startCountdown(remainingAtPauseMillis) },
                onBackToProfile = {
                    isDiscardingRecording = true
                    setResult(
                        RESULT_CANCELED,
                        Intent().putExtra(VerifyIntroActivity.EXTRA_CANCEL_VERIFICATION, true)
                    )
                    activeRecording?.stop()
                    finish()
                }
            ).show(supportFragmentManager, CancelVerificationBottomSheet.TAG)
        } else {
            finish()
        }
    }

    override fun onDestroy() {
        countdownTimer?.cancel()
        activeRecording?.close()
        samplePlayer?.release()
        sampleSurface?.release()
        super.onDestroy()
    }
}
