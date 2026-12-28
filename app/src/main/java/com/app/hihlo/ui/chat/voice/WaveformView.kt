package com.app.hihlo.ui.chat.voice

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.app.hihlo.R
import kotlin.math.abs

/**
 * A voice as bars. Live while recording: new bars grow in on the right and all of them glide left,
 * a little on every frame. Otherwise the whole recording fits the width, with a dot where it is playing; the dot can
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

    /** Recording starts, or goes on after a pause: from now on a new level comes every [everyMs]. */
    fun startLive(levels: List<Int>, everyMs: Long) {
        glideFrom = levels.size
        glideStart = SystemClock.uptimeMillis()
        glideEvery = everyMs
        live = true
        showLive(levels)
    }

    /** The end of [levels] so far. */
    fun showLive(levels: List<Int>) {
        this.levels = levels
        invalidate()
    }

    // The bars follow the clock from where the recording (re)started. A level is known only when its
    // time is over, and a little late: that much behind, the bars never have to stop and wait for it.
    private var glideFrom = 0
    private var glideStart = 0L
    private var glideEvery = 100L

    /** How many bars have come in by now, with the part of the one that is coming in. */
    private fun barsIn(): Float {
        val passed = (SystemClock.uptimeMillis() - glideStart) / glideEvery.toFloat()
        return (glideFrom + (passed - BEHIND).coerceAtLeast(0f)).coerceAtMost(levels.size.toFloat())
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

    private fun drawBar(canvas: Canvas, x: Float, level: Int, grown: Float = 1f) {
        val half = (tallest - bar.strokeWidth).coerceAtLeast(0f) / 2 * level.coerceIn(0, Voice.MAX_LEVEL) / Voice.MAX_LEVEL * grown
        val y = height / 2f
        // A line without length still draws its round ends: a dot for silence.
        canvas.drawLine(x, y - half, x, y + half, bar)
    }

    private fun drawLive(canvas: Canvas) {
        bar.color = restColor
        val barsIn = barsIn()
        val right = width - bar.strokeWidth / 2
        val left = bar.strokeWidth / 2
        for (i in levels.indices.reversed()) {
            val age = barsIn - i
            if (age <= 0f) continue
            val x = right - age * pitch
            if (x < left) break
            // Fades in on the right while it grows, and out at the left end.
            val shown = minOf(age, 1f, (x - left) / pitch)
            bar.alpha = (255 * shown).toInt()
            drawBar(canvas, x, levels[i], age.coerceAtMost(1f))
        }
        bar.alpha = 255
        postInvalidateOnAnimation()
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

    private companion object {
        /** In bars. */
        const val BEHIND = 1.4f
    }
}
