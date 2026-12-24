package com.app.hihlo.ui.test.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
//import android.widget.MediaController
//import android.widget.VideoView

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatButton
import com.app.hihlo.R
import com.app.hihlo.ui.profile.model.ImageItem

class VerifyInstructionsActivity : AppCompatActivity() {
    private val cameraLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK || result.data?.getBooleanExtra(
                VerifyIntroActivity.EXTRA_CANCEL_VERIFICATION,
                false
            ) == true
        ) {
            setResult(result.resultCode, result.data)
            finish()
        }
    }

    private var videoPlayer: ExoPlayer? = null
    private var wasVideoPlayingBeforePause = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_verify_instructions)

//        val videoView = findViewById<VideoView>(R.id.videoSample)
//        val sampleVideoUri = Uri.parse("android.resource://$packageName/${R.raw.sample_gesture}")
//        videoView.setVideoURI(sampleVideoUri)
//        videoView.setOnPreparedListener { mp ->
//            mp.isLooping = true
//            mp.setVolume(0f, 0f)
//            val videoRatio = mp.videoWidth / mp.videoHeight.toFloat()
//            val viewRatio = videoView.width / videoView.height.toFloat()
//            val scale = videoRatio / viewRatio
//            if (scale >= 1f) {
//                videoView.scaleX = scale
//            } else {
//                videoView.scaleY = 1f / scale
//            }
//        }
//
//        videoView.setMediaController(null as MediaController?)
//        videoView.start()

        val sampleVideoUri = Uri.parse("android.resource://$packageName/${R.raw.sample_gesture}")

        videoPlayer = ExoPlayer.Builder(this).build()

        findViewById<androidx.media3.ui.PlayerView>(R.id.videoSample).apply {

            player = videoPlayer

            setOnClickListener {
                val player = videoPlayer ?: return@setOnClickListener

                if (player.isPlaying) {
                    player.pause()
                } else {
                    player.play()
                }
            }
        }

        videoPlayer?.apply {
            setMediaItem(MediaItem.fromUri(sampleVideoUri))
            repeatMode = Player.REPEAT_MODE_ONE
            com.app.hihlo.utils.VideoRestart.register(this)
            volume = 0f
            prepare()
            // Start automatically like the existing screen
            playWhenReady = true
        }

        val closeButton = findViewById<android.widget.ImageButton>(R.id.btnClose)
        
//        applyVerifyFlowStatusBarInsets(findViewById(android.R.id.content), closeButton)
        applyVerifyFlowSystemBarInsets(findViewById(R.id.verifyInstructionsRoot))

        closeButton.setOnClickListener { finish() }
        findViewById<AppCompatButton>(R.id.btnStartCamera).setOnClickListener {
            val images = intent.getParcelableArrayListExtra<ImageItem>(VerifyIntroActivity.EXTRA_IMAGE_LIST)
            cameraLauncher.launch(
                Intent(this, VerifyCameraActivity::class.java).apply {
                    putParcelableArrayListExtra(VerifyIntroActivity.EXTRA_IMAGE_LIST, images)
                }
            )
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        }
    }

    override fun onPause() {
        super.onPause()
        wasVideoPlayingBeforePause = videoPlayer?.isPlaying == true
        videoPlayer?.pause()
    }

    override fun onResume() {
        super.onResume()

        if (wasVideoPlayingBeforePause) {
            videoPlayer?.play()
            wasVideoPlayingBeforePause = false
        }
    }

    override fun onDestroy() {
        videoPlayer?.release()
        videoPlayer = null

        super.onDestroy()
    }

}
