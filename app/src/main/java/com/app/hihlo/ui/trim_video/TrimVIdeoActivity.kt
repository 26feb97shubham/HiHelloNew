package com.app.hihlo.ui.trim_video

import android.annotation.SuppressLint
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.app.hihlo.R
import com.app.hihlo.base.BaseActivity
import com.app.hihlo.databinding.ActivityTrimVideoBinding
import com.app.hihlo.preferences.UserPreference
import com.app.hihlo.ui.profile.fragment.ProfileFragment.Companion.EXTRA_CROPPED_URI
import com.app.hihlo.utils.logD
import java.io.File
import java.nio.ByteBuffer

class TrimVideoActivity : BaseActivity<ActivityTrimVideoBinding>() {

    override fun getLayoutId(): Int = R.layout.activity_trim_video

    private var videoUri: Uri? = null
    private var player: ExoPlayer? = null
    private var originalVideoDurationMs = 0L
    private var trimStartMs = 0L
    private var trimEndMs = 0L
    private val progressHandler = Handler(Looper.getMainLooper())
    private val autoHideHandler = Handler(Looper.getMainLooper())
    private val autoHideRunnable = Runnable { hidePlayPauseButton() }

    // Pinch-to-zoom state
    private var currentScale = 1f
    private val minScale = 1f
    private val maxScale = 4f
    private lateinit var scaleGestureDetector: ScaleGestureDetector
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var panX = 0f
    private var panY = 0f
    private var isDragging = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)

        val videoUriString = intent.getStringExtra("videoUrl")
        videoUri = videoUriString?.toUri()

        if (videoUri == null) {
            logD("Video URI is null. Cannot proceed with trimming")
            finish()
        } else {
            setVideo()
        }
        setupPinchZoom()
        onClick()
    }

    private fun setVideo() {
        videoUri?.let { uri ->
            player = ExoPlayer.Builder(this).build().also { p ->
                com.app.hihlo.utils.VideoRestart.register(p) { trimStartMs }
            }
            binding.playerView.player = player
            // "fit" = video letterboxes inside the 9:16 frame with black borders
            binding.playerView.resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
            player?.repeatMode = Player.REPEAT_MODE_OFF
            player?.setMediaItem(MediaItem.fromUri(uri))
            player?.prepare()
            player?.play()
            originalVideoDurationMs = getVideoDuration(uri)

            binding.videoTrimmerView.setMaxTrimDurationMs(150_000L)
            binding.videoTrimmerView.setVideoUri(uri, originalVideoDurationMs)
            trimStartMs = 0L
            trimEndMs = originalVideoDurationMs

            binding.videoTrimmerView.setOnScrubChangedListener { ms -> player?.seekTo(ms) }

            binding.videoTrimmerView.setOnTrimChangedListener { start, end ->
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
                        binding.btnPlayPause.setImageResource(
                            if (isPlaying) R.drawable.play_icon else R.drawable.pause_icon
                        )
                        showPlayPauseButton()
                    }
                }
            })
            showPlayPauseButton()
            startProgressLoop()
        }
    }

    // ─── Pinch-to-zoom + pan ──────────────────────────────────────────────────────

    @SuppressLint("ClickableViewAccessibility")
    private fun setupPinchZoom() {
        scaleGestureDetector = ScaleGestureDetector(this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    currentScale = (currentScale * detector.scaleFactor).coerceIn(minScale, maxScale)
                    applyTransform()
                    return true
                }
            })

        binding.playerView.setOnTouchListener { _, event ->
            scaleGestureDetector.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastTouchX = event.rawX
                    lastTouchY = event.rawY
                    isDragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!scaleGestureDetector.isInProgress && currentScale > 1f) {
                        val dx = event.rawX - lastTouchX
                        val dy = event.rawY - lastTouchY
                        if (Math.abs(dx) > 8 || Math.abs(dy) > 8) isDragging = true
                        if (isDragging) {
                            panX += dx
                            panY += dy
                            clampPan()
                            applyTransform()
                        }
                        lastTouchX = event.rawX
                        lastTouchY = event.rawY
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (!isDragging && !scaleGestureDetector.isInProgress) togglePlayback()
                }
            }
            true
        }
    }

    private fun clampPan() {
        val maxPanX = (binding.videoFrame.width * (currentScale - 1f)) / 2f
        val maxPanY = (binding.videoFrame.height * (currentScale - 1f)) / 2f
        panX = panX.coerceIn(-maxPanX, maxPanX)
        panY = panY.coerceIn(-maxPanY, maxPanY)
    }

    private fun applyTransform() {
        binding.playerView.scaleX = currentScale
        binding.playerView.scaleY = currentScale
        binding.playerView.translationX = panX
        binding.playerView.translationY = panY
    }

    // ─── Progress loop ────────────────────────────────────────────────────────────

    private fun startProgressLoop() {
        progressHandler.post(object : Runnable {
            override fun run() {
                val p = player ?: return
                val current = p.currentPosition
                binding.videoTrimmerView.updateProgress(current)
                if (current >= trimEndMs) {
                    p.seekTo(trimStartMs)
                    p.play()
                }
                binding.tvTime.text = "${formatTime(current)}sec - ${formatTime(trimEndMs)}sec"
                progressHandler.postDelayed(this, 10)
            }
        })
    }

    private fun getVideoDuration(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(this, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 5000L
        } catch (e: Exception) { 5000L } finally { retriever.release() }
    }

    private fun onClick() {
        binding.backButton.setOnClickListener { finish() }

        binding.btnDone.setOnClickListener {
            trimVideo { outputUri ->
                if (outputUri != null) {
                    UserPreference.seletedUri = outputUri
                    val resultIntent = Intent().apply {
                        putExtra(EXTRA_CROPPED_URI, outputUri.toString())
                    }
                    setResult(RESULT_OK, resultIntent)
                    finish()
                }
            }
        }

        binding.btnPlayPause.setOnClickListener { togglePlayback() }

        binding.btnMuteUnmute.setOnClickListener {
            player?.let { p ->
                if (p.volume == 0f) {
                    p.volume = 1f
                    binding.btnMuteUnmute.setImageResource(R.drawable.volume_mute)
                } else {
                    p.volume = 0f
                    binding.btnMuteUnmute.setImageResource(R.drawable.volume_unmute)
                }
            }
        }
    }

    @SuppressLint("WrongConstant")
    fun trimVideo(onComplete: (Uri?) -> Unit) {
        Thread {
            var extractor: MediaExtractor? = null
            var muxer: MediaMuxer? = null
            try {
                val outputFile = File(cacheDir, "trimmed_${System.currentTimeMillis()}.mp4")
                extractor = MediaExtractor()
                extractor.setDataSource(this, videoUri!!, null)
                muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

                try {
                    val ret = MediaMetadataRetriever()
                    ret.setDataSource(this, videoUri!!)
                    val rot = ret.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                    ret.release()
                    muxer.setOrientationHint(rot)
                } catch (_: Exception) {}

                val trackMap = HashMap<Int, Int>()
                for (i in 0 until extractor.trackCount) {
                    trackMap[i] = muxer.addTrack(extractor.getTrackFormat(i))
                }

                muxer.start()
                val startUs = trimStartMs * 1000L
                val endUs = trimEndMs * 1000L
                val buffer = ByteBuffer.allocate(1024 * 1024)
                val info = MediaCodec.BufferInfo()

                for (track in 0 until extractor.trackCount) {
                    extractor.unselectTrack(track)
                    extractor.selectTrack(track)
                    extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    while (true) {
                        val sampleTime = extractor.sampleTime
                        if (sampleTime !in 0..endUs) break
                        info.offset = 0
                        info.size = extractor.readSampleData(buffer, 0)
                        if (info.size < 0) break
                        info.presentationTimeUs = sampleTime - startUs
                        info.flags = extractor.sampleFlags
                        muxer.writeSampleData(trackMap[track]!!, buffer, info)
                        extractor.advance()
                    }
                    extractor.unselectTrack(track)
                }
                muxer.stop()
                muxer.release()
                extractor.release()
                val out = Uri.fromFile(outputFile)
                Handler(Looper.getMainLooper()).post { onComplete(out) }
            } catch (e: Exception) {
                e.printStackTrace()
                try { muxer?.release() } catch (_: Exception) {}
                try { extractor?.release() } catch (_: Exception) {}
                Handler(Looper.getMainLooper()).post { onComplete(null) }
            }
        }.start()
    }

    private fun togglePlayback() {
        player?.let { if (it.isPlaying) it.pause() else it.play(); showPlayPauseButton() }
    }

    private fun showPlayPauseButton() {
        autoHideHandler.removeCallbacks(autoHideRunnable)
        binding.btnPlayPause.visibility = View.VISIBLE
        autoHideHandler.postDelayed(autoHideRunnable, 3000L)
    }

    private fun hidePlayPauseButton() {
        binding.btnPlayPause.visibility = View.GONE
    }

    private fun formatTime(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) String.format("%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)
        else String.format("%02d:%02d", s / 60, s % 60)
    }

    override fun onResume() { super.onResume(); player?.play() }
    override fun onStop() { super.onStop(); player?.let { if (it.isPlaying) it.pause() } }
    override fun onDestroy() {
        super.onDestroy()
        progressHandler.removeCallbacksAndMessages(null)
        autoHideHandler.removeCallbacksAndMessages(null)
        player?.release()
    }
}