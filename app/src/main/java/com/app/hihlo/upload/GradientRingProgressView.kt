package com.app.hihlo.upload

import com.app.hihlo.utils.uiDensity
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.cos
import kotlin.math.sin

/**
 * Upload ring, as in the design: a track with a cyan → purple → magenta arc
 * that fills clockwise from the top, with a soft glow (brighter when done).
 * Used small around the "My Story" avatar and large on the
 * "Adding to Story" screen (thicker stroke, lavender track, glowing head dot).
 * In the "Uploading" pill it is a plain busy sign instead: see [spinning].
 */
class GradientRingProgressView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.uiDensity

    private val colors = intArrayOf(
        Color.parseColor("#19D9F7"), // cyan
        Color.parseColor("#3D6BFF"), // blue
        Color.parseColor("#9B30FF"), // purple
        Color.parseColor("#F013B8"), // magenta
        Color.parseColor("#19D9F7")  // back to cyan, so the full ring has no seam
    )

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#4A4A4A")
    }

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }

    private var strokePx = 3.5f * density

    private val rect = RectF()
    private var shown = 0f
    private var target = 0
    private var animator: ValueAnimator? = null

    /** Called on every animation frame with the percentage drawn (0..100, with decimals). */
    var onFrame: ((Float) -> Unit)? = null

    /** Draw a glowing white dot at the end of the arc (big ring). */
    var showHead: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    /** Strong glow, used for a moment when the upload has finished. */
    var glowing: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            updateGlow()
            invalidate()
        }

    /** A fixed arc that turns all the time, whatever the percentage (small ring of the pill). */
    var spinning: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            updateSpin()
            invalidate()
        }

    private var onScreen = false
    private var spinner: ValueAnimator? = null

    /** Turns only while the ring can be seen, so it costs nothing in the background. */
    private fun updateSpin() {
        if (spinning && onScreen) {
            if (spinner != null) return
            spinner = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = SPIN_MS
                repeatCount = ValueAnimator.INFINITE
                addUpdateListener { invalidate() }
                start()
            }
        } else {
            spinner?.cancel()
            spinner = null
        }
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        onScreen = isVisible
        updateSpin()
    }

    init {
        applyStroke()
        updateGlow()
    }

    fun setStrokeWidthDp(dp: Float) {
        strokePx = dp * density
        applyStroke()
        updateGlow()
        if (width > 0) onSizeChanged(width, height, width, height)
        invalidate()
    }

    fun setTrackColor(color: Int) {
        trackPaint.color = color
        invalidate()
    }

    private fun applyStroke() {
        trackPaint.strokeWidth = strokePx
        arcPaint.strokeWidth = strokePx
    }

    fun setProgress(value: Int, animate: Boolean = true) {
        target = value.coerceIn(0, 100)
        animator?.cancel()
        if (!animate || !isAttachedToWindow) {
            shown = target.toFloat()
            onFrame?.invoke(shown)
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(shown, target.toFloat()).apply {
            // Long enough that the percentage counts up smoothly between updates.
            duration = 600
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                shown = it.animatedValue as Float
                onFrame?.invoke(shown)
                invalidate()
            }
            start()
        }
    }

    private fun updateGlow() {
        // Shadow layers work on hardware-accelerated paths since Android 9.
        val scale = strokePx / (3.5f * density)
        val radius = (if (glowing) 9f else 4f) * density * scale.coerceAtMost(2.5f)
        val glowColor = if (glowing) Color.parseColor("#E0F013B8") else Color.parseColor("#806A3DFF")
        arcPaint.setShadowLayer(radius, 0f, 0f, glowColor)
        headPaint.setShadowLayer(radius * 1.4f, 0f, 0f, Color.parseColor("#FFF013B8"))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // Leave room for the glow so it isn't cut at the view edge.
        val extra = if (strokePx > 5f * density) strokePx else 1f * density
        val inset = strokePx / 2f + extra
        rect.set(inset, inset, w - inset, h - inset)
        val shader = SweepGradient(w / 2f, h / 2f, colors, null)
        // Start the gradient at 12 o'clock, where the arc starts.
        shader.setLocalMatrix(Matrix().apply { setRotate(-90f, w / 2f, h / 2f) })
        arcPaint.shader = shader
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawOval(rect, trackPaint)
        if (spinning) {
            // The angle comes from the clock: a row that is bound again goes on without a jump.
            val turn = 360f * (SystemClock.uptimeMillis() % SPIN_MS) / SPIN_MS
            canvas.save()
            canvas.rotate(turn, rect.centerX(), rect.centerY())
            canvas.drawArc(rect, -90f, SPIN_ARC, false, arcPaint)
            canvas.restore()
            return
        }
        val sweep = 360f * (shown / 100f)
        if (sweep > 0.5f) {
            canvas.drawArc(rect, -90f, sweep, false, arcPaint)
            if (showHead) {
                val angle = Math.toRadians((-90f + sweep).toDouble())
                val r = rect.width() / 2f
                val cx = rect.centerX() + (r * cos(angle)).toFloat()
                val cy = rect.centerY() + (r * sin(angle)).toFloat()
                canvas.drawCircle(cx, cy, strokePx * 0.75f, headPaint)
            }
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        onScreen = false
        updateSpin()
        super.onDetachedFromWindow()
    }

    private companion object {
        const val SPIN_MS = 900L
        const val SPIN_ARC = 250f
    }
}
