package com.app.hihlo.ui.chat.voice

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.app.hihlo.R
import kotlin.math.abs

/**
 * A voice as bars. Live while recording: the newest bar is on the right and the older ones move
 * left. Otherwise the whole recording fits the width, with a dot where it is playing; the dot can
 * be dragged and a tap jumps.
 */
class WaveformView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    /** The part of the recording, 0..1, that the person jumped to. */
    var onSeek: ((Float) -> Unit)? = null

    private var levels: List<Int> = emptyList()
    private var live = false
    private var progress = 0f
    private var playedColor = Color.WHITE
    private var restColor = Color.GRAY

    private val res = resources
    private fun px(id: Int) = res.getDimension(id)
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private var radius = 0f
    private var pitch = 0f
    private var tallest = 0f

    init {
        style(big = false, played = Color.WHITE, rest = Color.GRAY, dotColor = Color.WHITE)
    }

    /** [big] is the recording panel, small a message. */
    fun style(big: Boolean, played: Int, rest: Int, dotColor: Int) {
        radius = px(if (big) com.intuit.sdp.R.dimen._5sdp else com.intuit.sdp.R.dimen._4sdp)
        pitch = px(com.intuit.sdp.R.dimen._1sdp) * if (big) 3.9f else 3.15f
        bar.strokeWidth = pitch * if (big) 0.56f else 0.46f
        tallest = px(com.intuit.sdp.R.dimen._1sdp) * if (big) 25f else 14.6f
        playedColor = played
        restColor = rest
        dot.color = dotColor
        invalidate()
    }

    /** The end of [levels] so far. */
    fun showLive(levels: List<Int>) {
        this.levels = levels
        live = true
        invalidate()
    }

    /** The whole recording, played up to [progress] (0..1). */
    fun show(levels: List<Int>, progress: Float) {
        this.levels = levels
        live = false
        if (!dragging) this.progress = progress.coerceIn(0f, 1f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (live) drawLive(canvas) else drawWhole(canvas)
    }

    private fun drawBar(canvas: Canvas, x: Float, level: Int) {
        val half = (tallest - bar.strokeWidth).coerceAtLeast(0f) / 2 * level.coerceIn(0, Voice.MAX_LEVEL) / Voice.MAX_LEVEL
        val y = height / 2f
        // A line without length still draws its round ends: a dot for silence.
        canvas.drawLine(x, y - half, x, y + half, bar)
    }

    private fun drawLive(canvas: Canvas) {
        bar.color = restColor
        var x = width - bar.strokeWidth / 2
        for (i in levels.indices.reversed()) {
            if (x < bar.strokeWidth / 2) break
            drawBar(canvas, x, levels[i])
            x -= pitch
        }
    }

    private val first get() = radius
    private val last get() = width - bar.strokeWidth / 2

    private fun drawWhole(canvas: Canvas) {
        val room = last - first
        if (room <= 0) return
        val count = (room / pitch).toInt().coerceAtLeast(1)
        val at = first + room * progress
        Voice.fit(levels, count + 1).forEachIndexed { i, level ->
            val x = first + room * i / count
            bar.color = if (x < at) playedColor else restColor
            drawBar(canvas, x, level)
        }
        canvas.drawCircle(at, height / 2f, radius, dot)
    }

    // ── Jumping ───────────────────────────────────────────────────────────────────────────────

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var onDot = false
    private var dragging = false
    private var held = false

    override fun performLongClick(): Boolean {
        held = true
        return super.performLongClick()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (onSeek == null || live) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                held = false
                // Elsewhere a sideways move is the swipe that answers the message.
                onDot = abs(event.x - (first + (last - first) * progress)) <= radius * 4
                if (onDot) parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> if (onDot && !held && (dragging || abs(event.x - downX) > slop)) {
                if (!dragging) cancelLongPress()
                dragging = true
                progress = fractionAt(event.x)
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> if (!held) {
                dragging = false
                // Now, so the bars do not jump back until the player has moved.
                progress = fractionAt(event.x)
                invalidate()
                onSeek?.invoke(progress)
            }
            MotionEvent.ACTION_CANCEL -> dragging = false
        }
        super.onTouchEvent(event)
        return true
    }

    private fun fractionAt(x: Float) = ((x - first) / (last - first)).coerceIn(0f, 1f)
}
