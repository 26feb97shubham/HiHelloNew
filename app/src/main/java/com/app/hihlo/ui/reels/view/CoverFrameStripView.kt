package com.app.hihlo.ui.reels.view

import com.app.hihlo.utils.uiDensity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Cover picker of the post video Edit sheet (Instagram's "Cover" tab): a row of
 * frames from the clip with a white box that is dragged to the frame used as
 * the cover. Reports the chosen time with [onCoverChanged].
 */
class CoverFrameStripView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var onCoverChanged: ((Long) -> Unit)? = null

    private val d = resources.displayMetrics.uiDensity
    private val frames = arrayOfNulls<Bitmap>(FRAME_COUNT)
    private var uri: Uri? = null
    private var rangeStartMs = 0L
    private var rangeEndMs = 0L
    private var coverMs = 0L
    private var loadToken = 0
    private val main = Handler(Looper.getMainLooper())

    private val framePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val placeholderPaint = Paint().apply { color = Color.parseColor("#2C2C2E") }
    private val dimPaint = Paint().apply { color = Color.parseColor("#80000000") }
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * d
    }
    private val stripRect = RectF()
    private val clip = Path()
    private val src = Rect()
    private val dst = RectF()

    /** Frames from [startMs]..[endMs] of [video]; the box starts at [selectedMs]. */
    fun setVideo(video: Uri, startMs: Long, endMs: Long, selectedMs: Long) {
        uri = video
        rangeStartMs = startMs
        rangeEndMs = endMs.coerceAtLeast(startMs + 1)
        coverMs = selectedMs.coerceIn(rangeStartMs, rangeEndMs)
        frames.fill(null)
        invalidate()
        loadFrames()
    }

    fun selectedMs(): Long = coverMs

    private fun loadFrames() {
        val video = uri ?: return
        val token = ++loadToken
        val appContext = context.applicationContext
        val start = rangeStartMs
        val span = rangeEndMs - rangeStartMs
        executor.execute {
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(appContext, video)
                for (i in 0 until FRAME_COUNT) {
                    if (token != loadToken) return@execute
                    val t = start + span * (2 * i + 1) / (2 * FRAME_COUNT)
                    val f = mmr.getScaledFrameAtTime(
                        t * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, FRAME_SIDE, FRAME_SIDE
                    ) ?: continue
                    main.post {
                        if (token == loadToken) {
                            frames[i] = f
                            invalidate()
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                try {
                    mmr.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun boxWidth(): Float = (stripRect.width() / FRAME_COUNT).coerceAtLeast(24 * d)

    private fun boxLeftFor(ms: Long): Float {
        val span = (rangeEndMs - rangeStartMs).coerceAtLeast(1)
        val frac = (ms - rangeStartMs).toFloat() / span
        return stripRect.left + frac * (stripRect.width() - boxWidth())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pad = 3 * d
        stripRect.set(pad, pad, width - pad, height - pad)
        clip.reset()
        clip.addRoundRect(stripRect, 6 * d, 6 * d, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        val cell = stripRect.width() / FRAME_COUNT
        for (i in 0 until FRAME_COUNT) {
            dst.set(stripRect.left + i * cell, stripRect.top, stripRect.left + (i + 1) * cell, stripRect.bottom)
            val f = frames[i]
            if (f == null || f.isRecycled) {
                canvas.drawRect(dst, placeholderPaint)
            } else {
                centerCropSrc(f)
                canvas.drawBitmap(f, src, dst, framePaint)
            }
        }
        canvas.drawRect(stripRect, dimPaint)
        canvas.restore()

        // Selected frame: brighter, in a white box a little taller than the strip.
        val left = boxLeftFor(coverMs)
        val box = RectF(left, 0f, left + boxWidth(), height.toFloat())
        val index = (((coverMs - rangeStartMs).toFloat() / (rangeEndMs - rangeStartMs).coerceAtLeast(1)) * FRAME_COUNT)
            .toInt().coerceIn(0, FRAME_COUNT - 1)
        frames[index]?.takeIf { !it.isRecycled }?.let {
            centerCropSrc(it, box.width() / box.height())
            canvas.save()
            val p = Path().apply { addRoundRect(box, 6 * d, 6 * d, Path.Direction.CW) }
            canvas.clipPath(p)
            canvas.drawBitmap(it, src, box, framePaint)
            canvas.restore()
        }
        box.inset(boxPaint.strokeWidth / 2, boxPaint.strokeWidth / 2)
        canvas.drawRoundRect(box, 6 * d, 6 * d, boxPaint)
    }

    private fun centerCropSrc(b: Bitmap, ratio: Float = dst.width() / dst.height()) {
        val bw = b.width
        val bh = b.height
        if (bw.toFloat() / bh > ratio) {
            val w = (bh * ratio).roundToInt().coerceIn(1, bw)
            val l = (bw - w) / 2
            src.set(l, 0, l + w, bh)
        } else {
            val h = (bw / ratio).roundToInt().coerceIn(1, bh)
            val t = (bh - h) / 2
            src.set(0, t, bw, t + h)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val usable = (stripRect.width() - boxWidth()).coerceAtLeast(1f)
                val frac = ((event.x - stripRect.left - boxWidth() / 2) / usable).coerceIn(0f, 1f)
                coverMs = rangeStartMs + ((rangeEndMs - rangeStartMs) * frac).toLong()
                invalidate()
                onCoverChanged?.invoke(coverMs)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        loadToken++
        super.onDetachedFromWindow()
    }

    private companion object {
        const val FRAME_COUNT = 8
        const val FRAME_SIDE = 160
        val executor = Executors.newSingleThreadExecutor()
    }
}
