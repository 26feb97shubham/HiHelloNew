package com.app.hihlo.ui.reels.view

import com.app.hihlo.utils.uiDensity
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.sin

/**
 * Instagram-style "pick the part of the song" strip: a row of waveform bars
 * with a white window that is [clipMs] long. Drag the strip to move the window.
 * The bars are decorative (the song is streamed, so there is no real waveform).
 */
class AudioClipWaveView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    var durationMs: Long = 0L
        set(value) {
            field = value.coerceAtLeast(0L)
            startMs = startMs.coerceIn(0L, maxStart())
            invalidate()
        }

    var clipMs: Long = 30_000L
        set(value) {
            field = value.coerceAtLeast(1_000L)
            invalidate()
        }

    var startMs: Long = 0L
        private set

    /** Progress of the playing preview inside the window, 0..1. */
    var playFraction: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    var onStartChanged: ((Long) -> Unit)? = null

    private val density = resources.displayMetrics.uiDensity
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#66FFFFFF") }
    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val playedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = androidx.core.content.ContextCompat.getColor(context, com.app.hihlo.R.color.theme)
    }
    private val windowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
    }
    private val rect = RectF()
    private var lastX = 0f

    private fun maxStart(): Long = (durationMs - clipMs).coerceAtLeast(0L)

    /** Window width in px: the window always sits in the middle third-ish of the view. */
    private fun windowWidth(): Float = width * 0.42f

    /** Pixels of strip per millisecond of song. */
    private fun pxPerMs(): Float = if (clipMs <= 0) 0f else windowWidth() / clipMs

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val winW = windowWidth()
        val winLeft = (w - winW) / 2f
        val winRight = winLeft + winW
        val ppm = pxPerMs()
        val offset = startMs * ppm // strip scrolled left by this much
        val barW = 3f * density
        val gap = 2.5f * density
        val step = barW + gap
        val totalPx = if (durationMs > 0) durationMs * ppm else w * 3
        var x = winLeft - offset
        var i = 0
        val playedX = winLeft + winW * playFraction
        while (x < winLeft - offset + totalPx) {
            if (x + barW >= 0 && x <= w) {
                val amp = 0.25f + 0.75f * abs(sin(i * 0.55f) * sin(i * 0.13f + 1f))
                val bh = h * 0.8f * amp
                rect.set(x, (h - bh) / 2f, x + barW, (h + bh) / 2f)
                val inside = x >= winLeft && x + barW <= winRight
                val paint = when {
                    inside && x <= playedX -> playedPaint
                    inside -> activePaint
                    else -> barPaint
                }
                canvas.drawRoundRect(rect, barW / 2f, barW / 2f, paint)
            }
            x += step
            i++
        }
        val inset = windowPaint.strokeWidth / 2f
        rect.set(winLeft - 4 * density, inset, winRight + 4 * density, h - inset)
        canvas.drawRoundRect(rect, 10f * density, 10f * density, windowPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                lastX = event.x
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val ppm = pxPerMs()
                if (ppm > 0f) {
                    val dx = event.x - lastX
                    lastX = event.x
                    // Dragging the strip left moves the window later in the song.
                    startMs = (startMs - (dx / ppm).toLong()).coerceIn(0L, maxStart())
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                onStartChanged?.invoke(startMs)
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
