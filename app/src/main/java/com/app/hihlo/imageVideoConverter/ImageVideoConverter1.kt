package com.app.hihlo.imageVideoConverter

import com.app.hihlo.utils.uiDensity
import android.content.Intent
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import androidx.constraintlayout.widget.ConstraintLayout
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.core.view.doOnLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.app.hihlo.R
import com.app.hihlo.ui.test.ui.applyVerifyFlowSystemBarInsets
import com.app.hihlo.utils.MediaUtils
import androidx.core.content.FileProvider
import java.io.File
import java.nio.ByteBuffer

class ImageVideoConverter1 : AppCompatActivity() {

    private lateinit var playerView: PlayerView
    private lateinit var videoTrimmerView: VideoTrimmerView
    private lateinit var tvTime: android.widget.TextView
    private lateinit var btnPlayPause: ImageView
    private lateinit var btnMuteUnmute: ImageView
    private lateinit var btnNextVideo: View
    private lateinit var ivBack: ImageView

    private var player: ExoPlayer? = null

    private var originalVideoUri: Uri? = null
    private var originalVideoDurationMs = 0L

    private var trimStartMs = 0L
    private var trimEndMs = 0L

    private val progressHandler = Handler(Looper.getMainLooper())

    private var isProcessing = false

    private val progressRunnable = object : Runnable {
        override fun run() {
            val p = player ?: return

            val current = p.currentPosition

            videoTrimmerView.updateProgress(current)

            if (current >= trimEndMs && trimEndMs > trimStartMs) {
                p.seekTo(trimStartMs)
                p.play()
            }

            val startTime = formatTime(current)
            val endTime = formatTime(trimEndMs)

            tvTime.text = "$startTime - $endTime"

            progressHandler.postDelayed(this, 100)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContentView(R.layout.image_video_converter1)

        applyVerifyFlowSystemBarInsets(
            findViewById(R.id.imageConverter1)
        )

        Log.d("VIDEO_FLOW", ">>> ImageVideoConverter1 OPENED")

        initViews()
        applyCardLook()
        setupBackPress()

        val uriString = intent.getStringExtra("uri")

        if (uriString.isNullOrEmpty()) {
            Toast.makeText(
                this,
                "Invalid video",
                Toast.LENGTH_SHORT
            ).show()

            finish()
            return
        }

        originalVideoUri = uriString.toUri()

        // Several videos picked for one post: they are trimmed one after another.
        val trimTotal = intent.getIntExtra(EXTRA_TRIM_TOTAL, 0)
        if (trimTotal > 1) {
            val index = intent.getIntExtra(EXTRA_TRIM_INDEX, 0)
            findViewById<android.widget.TextView>(R.id.tvTrimCounter).apply {
                text = "Video ${index + 1}/$trimTotal"
                visibility = android.view.View.VISIBLE
            }
        }

        // Add Post title on the X row (Ajay 2026-12-18), unless the "Video 1/3" counter shows.
        findViewById<android.widget.TextView>(R.id.tvTrimTitle)?.let { t ->
            com.app.hihlo.utils.PostPageTitle.apply(t)
            t.visibility = if (trimTotal > 1) View.GONE else View.VISIBLE
        }

        setupVideo(uriString)
        showTrimUI()
    }

    private fun initViews() {

        playerView = findViewById(R.id.playerView)
        videoTrimmerView = findViewById(R.id.videoTrimmerView)
        tvTime = findViewById(R.id.tvTime)
        btnPlayPause = findViewById(R.id.btnPlayPause)
        btnMuteUnmute = findViewById(R.id.btnMuteUnmute)
        btnNextVideo = findViewById(R.id.btnNextVideo)
        ivBack = findViewById(R.id.ivBack)

        btnNextVideo.setOnClickListener {
            onTrimNext()
        }

        btnPlayPause.setOnClickListener {
            togglePlayback()
        }

        playerView.setOnClickListener {
            togglePlayback()
        }

        btnMuteUnmute.setOnClickListener {
            player?.let {
                checkVolume(it, btnMuteUnmute)
            }
        }

        ivBack.setOnClickListener {
            finish()
        }
    }

    /**
     * Grey page + full-width black 5:7 panel with a slight curve (Ajay's reference
     * screenshots 2026-12-18). The panel clips the video to its rounded corners.
     */
    override fun onResume() {
        super.onResume()
        // The app sets every status bar to black on resume; keep the page grey here.
        window.statusBarColor = 0xFF1C1C1C.toInt()
    }

    private fun applyCardLook() {
        val grey = 0xFF1C1C1C.toInt()
        window.statusBarColor = grey
        window.navigationBarColor = grey
        // Grey behind the phone's nav buttons on every phone (Ajay 2026-12-18).
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(grey))
        // No system dark scrim over the grey behind 3-button navigation.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        // The app-wide 70% black strip over the nav buttons turned this band near-black
        // (Ajay's screenshot 2026-12-18): make it the page grey instead.
        com.app.hihlo.utils.NavBarGlass.setPageColor(this, grey)
        findViewById<View>(R.id.mediaContainer).apply {
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(
                        0, 0, view.width, view.height,
                        com.app.hihlo.utils.StoryCardLayout.RADIUS_DP * view.resources.displayMetrics.uiDensity
                    )
                }
            }
            clipToOutline = true
        }
        val root = findViewById<View>(R.id.imageConverter1)
        root.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> placePanel(v) }
    }

    /**
     * Ajay's marked screenshot (2026-12-18): stacked, top to bottom,
     *  1. the 5:7 box, full screen width, right under the X;
     *  2. the trimmer strip right under the box (its Total / Selected / Max row and time
     *     bubbles sit on the bottom of the box);
     *  3. the Next row under the trimmer.
     * Sized from the real usable height, so it fits on every phone: the box is
     * width * 7 / 5 when that fits; on a short phone it keeps the full width and gets
     * shorter, so the trimmer and Next never overlap it or go under the nav buttons.
     * Only changes sizes when they differ, so it does not loop.
     */
    private fun placePanel(root: View) {
        val panel = findViewById<View>(R.id.mediaContainer) ?: return
        val w = root.width - root.paddingLeft - root.paddingRight
        if (w <= 0 || ivBack.height <= 0) return
        val d = resources.displayMetrics.uiDensity
        val rootLoc = IntArray(2).also { root.getLocationOnScreen(it) }
        // Screen px -> topMargin of a child constrained to the (padded) parent top.
        fun marginFor(screenY: Int) = screenY - rootLoc[1] - root.paddingTop
        // Ajay 2026-12-18 (preview v4): this page = the Post edit page. When this phone's edit
        // page positions are known (PostNextSpot, saved by the edit page), the X sits on the
        // Back line, the box has the 5:7 frame's top and height, Next is in Next's spot.
        val spot = com.app.hihlo.utils.PostNextSpot.get(this)
        val backLp = ivBack.layoutParams as? android.view.ViewGroup.MarginLayoutParams ?: return
        val backTopMargin = if (spot != null) {
            maxOf(0, marginFor(spot.backCenterY - ivBack.height / 2))
        } else resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._18sdp)
        val backBottomInRoot = root.paddingTop + backTopMargin + ivBack.height
        val trimH = videoTrimmerView.layoutParams?.height?.takeIf { it > 0 } ?: videoTrimmerView.height
        val stripTop = videoTrimmerView.stripFrameTop.toInt()
        val stripGap = Math.round(8 * d)
        val nextLp = btnNextVideo.layoutParams as? ConstraintLayout.LayoutParams ?: return
        val nextH = btnNextVideo.height.takeIf { it > 0 }
            ?: resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._28sdp)
        val bottomLimit = root.height - root.paddingBottom
        val panelTopInRoot: Int
        val h: Int
        val nextTopMargin: Int // from the parent top; -1 = right under the trimmer
        if (spot != null) {
            panelTopInRoot = maxOf(backBottomInRoot, spot.frameTop - rootLoc[1])
            val nextTopInRoot = spot.nextCenterY - rootLoc[1] - nextH / 2
            // The trimmer strip has to fit between the box and Next: on a phone where it
            // would not, the box gets a little shorter (never the trimmer over Next).
            val room = nextTopInRoot - Math.round(6 * d) - (trimH - stripTop) - stripGap - panelTopInRoot
            h = minOf(spot.frameHeight, room, bottomLimit - panelTopInRoot).coerceAtLeast(1)
            nextTopMargin = nextTopInRoot - root.paddingTop
        } else {
            panelTopInRoot = backBottomInRoot + Math.round(6 * d)
            val below = (trimH - stripTop) + stripGap + resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._10sdp) +
                nextH + Math.round(10 * d)
            h = minOf(Math.round(w * 7f / 5f), bottomLimit - panelTopInRoot - below).coerceAtLeast(1)
            nextTopMargin = -1
        }
        val panelTop = panelTopInRoot - root.paddingTop
        val trimTop = panelTop + h + stripGap - stripTop
        val plp = panel.layoutParams as? android.view.ViewGroup.MarginLayoutParams ?: return
        val tlp = videoTrimmerView.layoutParams as? android.view.ViewGroup.MarginLayoutParams ?: return
        val nextEnd = spot?.nextRightGap?.let { maxOf(0, it - root.paddingRight) }
            ?: resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._9sdp)
        val nextSame = if (nextTopMargin >= 0) {
            nextLp.topToTop == ConstraintLayout.LayoutParams.PARENT_ID && nextLp.topMargin == nextTopMargin
        } else nextLp.topToBottom == R.id.videoTrimmerView
        if (plp.height == h && plp.topMargin == panelTop && tlp.topMargin == trimTop &&
            backLp.topMargin == backTopMargin && nextSame && nextLp.marginEnd == nextEnd
        ) return
        plp.height = h
        plp.topMargin = panelTop
        tlp.topMargin = trimTop
        backLp.topMargin = backTopMargin
        if (nextTopMargin >= 0) {
            nextLp.topToBottom = ConstraintLayout.LayoutParams.UNSET
            nextLp.topToTop = ConstraintLayout.LayoutParams.PARENT_ID
            nextLp.topMargin = nextTopMargin
        } else {
            nextLp.topToTop = ConstraintLayout.LayoutParams.UNSET
            nextLp.topToBottom = R.id.videoTrimmerView
            nextLp.topMargin = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._10sdp)
        }
        nextLp.marginEnd = nextEnd
        root.post {
            ivBack.layoutParams = backLp
            panel.layoutParams = plp
            videoTrimmerView.layoutParams = tlp
            btnNextVideo.layoutParams = nextLp
        }
    }


    private fun showTrimUI() {

        videoTrimmerView.visibility = View.VISIBLE
        // Total / Selected / Max are drawn by the trimmer itself now.
        tvTime.visibility = View.GONE
        btnNextVideo.visibility = View.VISIBLE

        btnPlayPause.visibility = View.GONE
        btnMuteUnmute.visibility = View.VISIBLE

        ivBack.setPadding(
            dpToPx(10),
            dpToPx(10),
            dpToPx(10),
            dpToPx(10)
        )

        ivBack.setImageResource(R.drawable.ic_close)
        ivBack.setBackgroundResource(R.drawable.bg_close_button)
    }

    private fun setupVideo(uri: String) {

        playerView.visibility = View.VISIBLE
        playerView.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT

        player = ExoPlayer.Builder(this).build().also { exoPlayer ->

            playerView.player = exoPlayer
            com.app.hihlo.utils.VideoRestart.register(exoPlayer) { trimStartMs }

            exoPlayer.repeatMode = Player.REPEAT_MODE_OFF

            exoPlayer.setMediaItem(
                MediaItem.fromUri(uri.toUri())
            )

            exoPlayer.prepare()
            exoPlayer.play()

            exoPlayer.addListener(
                object : Player.Listener {

                    override fun onIsPlayingChanged(
                        isPlaying: Boolean
                    ) {
                        runOnUiThread {
                            btnPlayPause.setImageResource(
                                if (isPlaying) {
                                    R.drawable.play_icon
                                } else {
                                    R.drawable.pause_icon
                                }
                            )
                        }
                    }
                }
            )
        }

        originalVideoDurationMs = getVideoDuration(uri)

        trimStartMs = 0L
        // Posts and reels keep at most 2:30.
        trimEndMs = minOf(originalVideoDurationMs, 150_000L)

        videoTrimmerView.setMaxTrimDurationMs(150_000L)
        videoTrimmerView.setVideoUri(
            uri.toUri(),
            originalVideoDurationMs
        )

        // Trimming a clip again (post editor): start from its last trim.
        val presetStart = intent.getLongExtra(EXTRA_TRIM_START_MS, -1L)
        val presetEnd = intent.getLongExtra(EXTRA_TRIM_END_MS, -1L)
        if (presetStart >= 0L && presetEnd > presetStart) {
            videoTrimmerView.doOnLayout { v -> v.post { videoTrimmerView.setSelection(presetStart, presetEnd) } }
        }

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

        startProgressLoop()
    }

    private fun startProgressLoop() {

        progressHandler.removeCallbacks(progressRunnable)
        progressHandler.post(progressRunnable)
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

    private fun showPlayPauseButton() {

        btnPlayPause.visibility = View.VISIBLE

        progressHandler.postDelayed({

            if (!isFinishing && !isDestroyed) {
                btnPlayPause.visibility = View.GONE
            }

        }, 1000)
    }

    private fun checkVolume(
        exoPlayer: ExoPlayer,
        muteVolumeButton: ImageView
    ) {

        val isCurrentlyMuted = exoPlayer.volume == 0f

        if (isCurrentlyMuted) {

            exoPlayer.volume = 1f

            muteVolumeButton.setImageResource(
                R.drawable.volume_mute
            )

        } else {

            exoPlayer.volume = 0f

            muteVolumeButton.setImageResource(
                R.drawable.volume_unmute
            )
        }
    }

    private fun onTrimNext() {

        if (isProcessing) return

        trimStartMs = videoTrimmerView.getTrimStartMs()
        trimEndMs = videoTrimmerView.getTrimEndMs()

        Log.d(
            "ImageVideoConverter1",
            "Trim selected: $trimStartMs - $trimEndMs"
        )

        val sourceUri = originalVideoUri ?: return

        val isActuallyTrimmed =
            trimStartMs > 0L ||
                    trimEndMs < originalVideoDurationMs

        if (!isActuallyTrimmed) {

            returnVideoResult(sourceUri)

            return
        }

        trimAndReturn(sourceUri)
    }

    private fun trimAndReturn(sourceUri: Uri) {

        isProcessing = true

        btnNextVideo.isEnabled = false
        btnNextVideo.alpha = 0.6f

        player?.pause()

        Thread {

            try {

                val sourceFile = MediaUtils.uriToFile(
                    sourceUri,
                    this
                )

                val outputFile = File(
                    cacheDir,
                    "HiHlo_Post_Trim_${System.currentTimeMillis()}.mp4"
                )

                val success = trimVideoDirectly(
                    sourceFile = sourceFile,
                    outputFile = outputFile,
                    startMs = trimStartMs,
                    endMs = trimEndMs
                )

                runOnUiThread {

                    if (
                        success &&
                        outputFile.exists() &&
                        outputFile.length() > 0
                    ) {

                        val authority =
                            "${packageName}.provider"

                        val contentUri =
                            FileProvider.getUriForFile(
                                this,
                                authority,
                                outputFile
                            )

                        returnVideoResult(contentUri)

                    } else {

                        isProcessing = false
                        btnNextVideo.isEnabled = true
                        btnNextVideo.alpha = 1f

                        Toast.makeText(
                            this,
                            "Failed to trim video",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }

            } catch (e: Exception) {

                Log.e(
                    "ImageVideoConverter1",
                    "Trim failed",
                    e
                )

                runOnUiThread {

                    isProcessing = false
                    btnNextVideo.isEnabled = true
                    btnNextVideo.alpha = 1f

                    Toast.makeText(
                        this,
                        "Failed to trim video",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }

        }.start()
    }

    private fun returnVideoResult(uri: Uri) {

        val resultIntent = Intent().apply {

            putExtra(
                "uri",
                uri.toString()
            )

            putExtra(
                "type",
                "video"
            )

            // So the post editor can open this clip in the trimmer again.
            putExtra(EXTRA_SOURCE_URI, originalVideoUri?.toString())
            putExtra(EXTRA_TRIM_START_MS, trimStartMs)
            putExtra(EXTRA_TRIM_END_MS, trimEndMs)

            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }

        setResult(
            RESULT_OK,
            resultIntent
        )

        finish()
    }

    private fun trimVideoDirectly(
        sourceFile: File,
        outputFile: File,
        startMs: Long,
        endMs: Long
    ): Boolean {

        var extractor: MediaExtractor? = null
        var muxer: MediaMuxer? = null

        try {

            extractor = MediaExtractor()

            extractor.setDataSource(
                sourceFile.absolutePath
            )

            val trackCount = extractor.trackCount

            muxer = MediaMuxer(
                outputFile.absolutePath,
                MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
            )

            val indexMap = HashMap<Int, Int>()

            for (i in 0 until trackCount) {

                val format =
                    extractor.getTrackFormat(i)

                val mime =
                    format.getString(
                        MediaFormat.KEY_MIME
                    ) ?: continue

                if (
                    mime.startsWith("video/") ||
                    mime.startsWith("audio/")
                ) {

                    val muxerTrack =
                        muxer.addTrack(format)

                    indexMap[i] = muxerTrack
                }
            }

            muxer.start()

            val buffer =
                ByteBuffer.allocate(1024 * 1024)

            val bufferInfo =
                MediaCodec.BufferInfo()

            val startUs = startMs * 1000L
            val endUs = endMs * 1000L

            for (
            (extractorTrack, muxerTrack)
            in indexMap
            ) {

                extractor.selectTrack(
                    extractorTrack
                )

                extractor.seekTo(
                    startUs,
                    MediaExtractor.SEEK_TO_CLOSEST_SYNC
                )

                var firstSampleUs = -1L

                while (true) {

                    bufferInfo.size =
                        extractor.readSampleData(
                            buffer,
                            0
                        )

                    if (bufferInfo.size < 0) {
                        break
                    }

                    val sampleTimeUs =
                        extractor.sampleTime

                    if (sampleTimeUs < startUs) {
                        extractor.advance()
                        continue
                    }

                    if (
                        endUs > startUs &&
                        sampleTimeUs > endUs
                    ) {
                        break
                    }

                    if (firstSampleUs == -1L) {
                        firstSampleUs = sampleTimeUs
                    }

                    bufferInfo.presentationTimeUs =
                        (
                                sampleTimeUs - firstSampleUs
                                ).coerceAtLeast(0L)

                    bufferInfo.flags =
                        try {
                            extractor.sampleFlags
                        } catch (_: Exception) {
                            0
                        }

                    muxer.writeSampleData(
                        muxerTrack,
                        buffer,
                        bufferInfo
                    )

                    extractor.advance()
                }

                extractor.unselectTrack(
                    extractorTrack
                )
            }

            muxer.stop()

            return true

        } catch (e: Exception) {

            Log.e(
                "ImageVideoConverter1",
                "Direct trim failed",
                e
            )

            return false

        } finally {

            extractor?.release()

            try {
                muxer?.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun getVideoDuration(
        uriString: String
    ): Long {

        val retriever =
            MediaMetadataRetriever()

        return try {

            retriever.setDataSource(
                this,
                uriString.toUri()
            )

            val time =
                retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_DURATION
                )

            time?.toLong() ?: 5000L

        } catch (e: Exception) {

            Log.e(
                "ImageVideoConverter1",
                "Unable to get duration",
                e
            )

            5000L

        } finally {

            retriever.release()
        }
    }

    private fun formatTime(
        millis: Long
    ): String {

        val totalSeconds =
            (millis / 1000L).coerceAtLeast(0L)

        val minutes =
            totalSeconds / 60

        val seconds =
            totalSeconds % 60

        return String.format(
            "%02d:%02d",
            minutes,
            seconds
        )
    }

    private fun dpToPx(dp: Int): Int {

        return (
                dp *
                        resources.displayMetrics.uiDensity
                ).toInt()
    }

    private fun setupBackPress() {

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {

                override fun handleOnBackPressed() {

                    if (isProcessing) {
                        return
                    }

                    finish()
                }
            }
        )
    }

    override fun onDestroy() {
        progressHandler.removeCallbacksAndMessages(null)

        player?.release()
        player = null

        super.onDestroy()
    }

    companion object {
        /** Position (from 0) and count when several videos are trimmed in a row. */
        const val EXTRA_TRIM_INDEX = "trim_index"
        const val EXTRA_TRIM_TOTAL = "trim_total"
        /** In and out: the picked (untrimmed) video and the chosen part. */
        const val EXTRA_SOURCE_URI = "trim_source_uri"
        const val EXTRA_TRIM_START_MS = "trim_start_ms"
        const val EXTRA_TRIM_END_MS = "trim_end_ms"
    }
}
