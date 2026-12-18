package com.app.hihlo.imageVideoConverter

import android.app.Activity
import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.app.hihlo.R
import com.app.hihlo.utils.RTVariable
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

/**
 * "Edit cover" for a Post video on the Post caption page (Ajay 2026-12-18: Post / Clip
 * caption page = no play, only Edit cover). Same page as the Clip one (pop_up_edit_cover):
 * a big preview and a strip of frames; tap or drag on the strip to pick the frame, Done
 * keeps it. The picked frame is saved to the cache and set as [RTVariable.COVER_PHOTO_PATH],
 * which the Post upload already sends as the post's thumbnail when the first item is a video.
 */
object PostCoverPicker {

    private const val FRAMES = 8

    /**
     * [startMs]..[endMs] is the trimmed part (endMs <= 0 = to the end). [renderFrame], when
     * given, turns a time (ms) into the frame exactly as cropped on the edit page (zoom, pan,
     * filter, text), so the cover never shows more or less than the post (Ajay 2026-12-18).
     */
    fun show(
        activity: Activity,
        videoUri: Uri,
        startMs: Long = 0L,
        endMs: Long = 0L,
        renderFrame: ((Long) -> Bitmap?)? = null,
        onPicked: (Bitmap) -> Unit
    ) {
        val dialog = Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val view = activity.layoutInflater.inflate(R.layout.pop_up_edit_cover, null)
        dialog.setContentView(view)
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.BLACK))
        }
        val navBarSpacer = view.findViewById<View>(R.id.navBarSpacer)
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val bottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            navBarSpacer?.layoutParams?.let { lp ->
                if (lp.height != bottom) { lp.height = bottom; navBarSpacer.layoutParams = lp }
            }
            insets
        }

        val ivCoverPreview = view.findViewById<ImageView>(R.id.ivCoverPreview)
        val filmstrip = view.findViewById<FrameLayout>(R.id.filmstripContainer)
        val llThumbnails = view.findViewById<LinearLayout>(R.id.llThumbnails)
        val indicator = view.findViewById<View>(R.id.selectionIndicator)
        // Only frames from the video here (no extra text, no camera roll).
        view.findViewById<View>(R.id.btnCoverAddText)?.visibility = View.GONE
        view.findViewById<View>(R.id.btnCameraRoll)?.visibility = View.INVISIBLE

        val io = Executors.newSingleThreadExecutor()
        val main = Handler(Looper.getMainLooper())
        var picked: Bitmap? = null
        var durationUs = 0L
        var startUs = startMs.coerceAtLeast(0L) * 1000L

        fun frameAt(timeUs: Long, exact: Boolean, done: (Bitmap) -> Unit) {
            io.execute {
                if (renderFrame != null) {
                    val bmp = try { renderFrame(timeUs / 1000L) } catch (_: Exception) { null }
                    if (bmp != null) main.post { if (dialog.isShowing) done(bmp) }
                    return@execute
                }
                val r = MediaMetadataRetriever()
                val bmp = try {
                    r.setDataSource(activity, videoUri)
                    r.getFrameAtTime(
                        timeUs,
                        if (exact) MediaMetadataRetriever.OPTION_CLOSEST else MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                    )
                } catch (_: Exception) {
                    null
                } finally {
                    try { r.release() } catch (_: Exception) {}
                }
                if (bmp != null) main.post { if (dialog.isShowing) done(bmp) }
            }
        }

        // Frame strip + first frame as the starting cover.
        io.execute {
            val r = MediaMetadataRetriever()
            val frames = mutableListOf<Bitmap>()
            try {
                r.setDataSource(activity, videoUri)
                val fullUs = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L) * 1000L
                if (startUs >= fullUs) startUs = 0L
                val endUs = if (endMs > 0L) minOf(endMs * 1000L, fullUs) else fullUs
                durationUs = (endUs - startUs).coerceAtLeast(0L)
                val step = (durationUs / FRAMES).coerceAtLeast(1L)
                for (i in 0 until FRAMES) {
                    r.getFrameAtTime(startUs + i * step, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { frames.add(it) }
                }
            } catch (_: Exception) {
            } finally {
                try { r.release() } catch (_: Exception) {}
            }
            main.post {
                if (!dialog.isShowing) return@post
                llThumbnails.removeAllViews()
                val totalW = filmstrip.width.takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
                indicator.layoutParams = FrameLayout.LayoutParams(totalW / FRAMES, FrameLayout.LayoutParams.MATCH_PARENT)
                frames.forEach { bmp ->
                    llThumbnails.addView(ImageView(activity).apply {
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        setImageBitmap(bmp)
                    })
                }
                if (renderFrame == null) {
                    frames.firstOrNull()?.let { picked = it; ivCoverPreview.setImageBitmap(it) }
                } else {
                    frameAt(startUs, exact = false) { picked = it; ivCoverPreview.setImageBitmap(it) }
                }
            }
        }

        filmstrip.setOnTouchListener { _, event ->
            val totalW = filmstrip.width.toFloat()
            if (totalW <= 0f) return@setOnTouchListener false
            val indW = if (indicator.width > 0) indicator.width.toFloat() else totalW / FRAMES
            val maxX = (totalW - indW).coerceAtLeast(0f)
            when (event.action) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                    val x = (event.x - indW / 2f).coerceIn(0f, maxX)
                    indicator.translationX = x
                    val fraction = if (maxX > 0f) x / maxX else 0f
                    frameAt(startUs + (fraction * durationUs).toLong(), exact = event.action == MotionEvent.ACTION_UP) { bmp ->
                        picked = bmp
                        ivCoverPreview.setImageBitmap(bmp)
                    }
                    true
                }
                else -> false
            }
        }

        view.findViewById<View>(R.id.ivBack)?.setOnClickListener { dialog.dismiss() }
        view.findViewById<View>(R.id.tvDone)?.setOnClickListener {
            picked?.let { bmp ->
                save(activity, bmp)
                onPicked(bmp)
            }
            dialog.dismiss()
        }
        dialog.setOnDismissListener { io.shutdown() }
        dialog.show()
    }

    /** Saves the cover and hands it to the Post upload ([RTVariable.COVER_PHOTO_PATH]). */
    private fun save(activity: Activity, bmp: Bitmap) {
        try {
            val file = File(activity.cacheDir, "cover_HiHlo_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            RTVariable.COVER_PHOTO_PATH = file.absolutePath
            RTVariable.COVER_PHOTO_URI =
                FileProvider.getUriForFile(activity, "${activity.packageName}.provider", file).toString()
        } catch (_: Exception) {
        }
    }
}
