package com.app.hihlo.ui.reels.view

import android.app.Activity
import android.app.Dialog
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.ui.PlayerView
import com.app.hihlo.R
import com.app.hihlo.imageVideoConverter.VideoTrimmerView
import java.util.Locale

/**
 * Post video "Edit" (scissors tool on the editor rail, videos only), like
 * Instagram's carousel video editor (Ajay's video, 2026-12-07): the clip on top,
 * and a panel with Trim (choose the part that is posted) and Cover (choose the
 * frame shown as the cover), then Cancel / Done.
 *
 * Nothing is rendered here: Done hands back the chosen range and cover time, and
 * the post export cuts the clip (VideoExportSpec clipStartMs / clipEndMs).
 */
class PostVideoEditSheet private constructor(
    private val activity: Activity,
    private val video: Uri,
    startMs: Long,
    endMs: Long,
    coverMs: Long,
    private val onDone: (startMs: Long, endMs: Long, coverMs: Long) -> Unit
) {
    private val view: View = LayoutInflater.from(activity).inflate(R.layout.dialog_post_video_edit, null)
    private val dialog = androidx.activity.ComponentDialog(activity, R.style.FullWidthDialog2).apply { setContentView(view) }

    private val playerView: PlayerView = view.findViewById(R.id.videoEditPlayer)
    private val playIcon: ImageView = view.findViewById(R.id.videoEditPlay)
    private val trimmer: VideoTrimmerView = view.findViewById(R.id.videoEditTrimmer)
    private val coverStrip: CoverFrameStripView = view.findViewById(R.id.videoEditCoverStrip)
    private val tabTrim: TextView = view.findViewById(R.id.tabTrim)
    private val tabCover: TextView = view.findViewById(R.id.tabCover)
    private val title: TextView = view.findViewById(R.id.tvVideoEditTitle)
    private val time: TextView = view.findViewById(R.id.tvVideoEditTime)

    private val durationMs = videoDuration(video)
    private var trimStart = startMs.coerceIn(0L, durationMs)
    private var trimEnd = (if (endMs > startMs) endMs else durationMs).coerceIn(trimStart, durationMs)
    private var cover = coverMs
    private var coverTab = false

    private val player = ExoPlayer.Builder(activity).build().apply {
        setMediaItem(MediaItem.fromUri(video))
        repeatMode = Player.REPEAT_MODE_OFF
        prepare()
    }
    private val handler = Handler(Looper.getMainLooper())
    private val loop = object : Runnable {
        override fun run() {
            val pos = player.currentPosition
            if (!coverTab && player.isPlaying && pos >= trimEnd) player.seekTo(trimStart)
            if (!coverTab) trimmer.updateProgress(pos)
            handler.postDelayed(this, 50)
        }
    }

    init {
        playerView.player = player
        // On the Cover tab the frame on screen is the chosen cover: it stays.
        com.app.hihlo.utils.VideoRestart.register(player) { if (coverTab) null else trimStart }
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playIcon.visibility = if (isPlaying || coverTab) View.GONE else View.VISIBLE
            }
        })
        view.findViewById<View>(R.id.videoEditPreview).setOnClickListener {
            if (coverTab) return@setOnClickListener
            if (player.isPlaying) player.pause() else {
                if (player.currentPosition !in trimStart until trimEnd) player.seekTo(trimStart)
                player.play()
            }
        }

        // Trim: the app's own trimmer, starting from the last choice.
        trimmer.setMaxTrimDurationMs(MAX_POST_VIDEO_MS)
        trimmer.setVideoUri(video, durationMs)
        // setVideoUri reports 0..max first; then the last choice is put back.
        val initialStart = trimStart
        val initialEnd = trimEnd
        val initialCover = cover
        trimmer.post {
            trimmer.post {
                trimmer.setSelection(initialStart, initialEnd)
                cover = initialCover
                updateTime()
            }
        }
        trimmer.setOnTrimChangedListener { s, e ->
            trimStart = s
            trimEnd = e
            if (cover !in s..e) cover = s
            player.pause()
            player.seekTo(s)
            updateTime()
        }
        trimmer.setOnScrubChangedListener { ms -> player.seekTo(ms) }

        // Cover: any frame of the trimmed part.
        coverStrip.onCoverChanged = { ms ->
            cover = ms
            player.seekTo(ms)
            updateTime()
        }

        tabTrim.setOnClickListener { selectTab(cover = false) }
        tabCover.setOnClickListener { selectTab(cover = true) }

        view.findViewById<View>(R.id.btnVideoEditCancel).setOnClickListener { dialog.dismiss() }
        view.findViewById<View>(R.id.btnVideoEditDone).setOnClickListener {
            val end = if (trimEnd >= durationMs - 50) 0L else trimEnd
            onDone(trimStart, end, cover.coerceIn(trimStart, trimEnd))
            dialog.dismiss()
        }
        com.app.hihlo.utils.DialogBack.handle(dialog) { dialog.dismiss() }
        dialog.setOnDismissListener {
            handler.removeCallbacksAndMessages(null)
            playerView.player = null
            player.release()
        }
        selectTab(cover = false)
        handler.post(loop)
    }

    private fun selectTab(cover: Boolean) {
        coverTab = cover
        val pink = R.drawable.bg_video_edit_segment_selected
        tabTrim.setBackgroundResource(if (cover) 0 else pink)
        tabCover.setBackgroundResource(if (cover) pink else 0)
        trimmer.visibility = if (cover) View.INVISIBLE else View.VISIBLE
        coverStrip.visibility = if (cover) View.VISIBLE else View.GONE
        title.text = if (cover) "Cover" else "Trim clip"
        if (cover) {
            player.pause()
            player.setSeekParameters(SeekParameters.EXACT)
            if (this.cover !in trimStart..trimEnd) this.cover = trimStart
            coverStrip.setVideo(video, trimStart, trimEnd, this.cover)
            player.seekTo(this.cover)
            playIcon.visibility = View.GONE
        } else {
            player.setSeekParameters(SeekParameters.DEFAULT)
            player.seekTo(trimStart)
            playIcon.visibility = if (player.isPlaying) View.GONE else View.VISIBLE
        }
        updateTime()
    }

    private fun updateTime() {
        time.text = if (coverTab) {
            "${seconds(cover - trimStart)} / ${seconds(trimEnd - trimStart)}"
        } else {
            "${seconds(trimEnd - trimStart)} / ${seconds(durationMs)}"
        }
    }

    private fun seconds(ms: Long) = String.format(Locale.US, "%.1f", ms.coerceAtLeast(0L) / 1000f)

    private fun videoDuration(uri: Uri): Long {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(activity, uri)
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try {
                mmr.release()
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        /** Same limit as the post trimmer (2:30). */
        const val MAX_POST_VIDEO_MS = 150_000L

        fun show(
            activity: Activity,
            video: Uri,
            startMs: Long,
            endMs: Long,
            coverMs: Long,
            onDone: (startMs: Long, endMs: Long, coverMs: Long) -> Unit
        ): PostVideoEditSheet = PostVideoEditSheet(activity, video, startMs, endMs, coverMs, onDone)
            .also { it.dialog.show() }
    }
}
