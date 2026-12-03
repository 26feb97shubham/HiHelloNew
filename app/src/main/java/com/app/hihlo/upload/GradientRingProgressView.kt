package com.app.hihlo.upload

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator

/**
 * Upload ring around the "My Story" avatar, as in the design video: a grey
 * track with a cyan → purple → magenta arc that fills clockwise from the top,
 * with a soft glow that gets brighter when the upload is done.
 */
class GradientRingProgressView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val strokePx = 3.5f * density

    private val colors = intArrayOf(
        Color.parseColor("#19D9F7"), // cyan
        Color.parseColor("#3D6BFF"), // blue
        Color.parseColor("#9B30FF"), // purple
        Color.parseColor("#F013B8"), // magenta
        Color.parseColor("#19D9F7")  // back to cyan, so the full ring has no seam
    )

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
        color = Color.parseColor("#4A4A4A")
    }

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
        strokeCap = Paint.Cap.ROUND
    }

    private val rect = RectF()
    private var shown = 0f
    private var animator: ValueAnimator? = null

    /** 0..100 */
    private var target = 0

    /** Strong glow, used for a moment when the upload has finished. */
    var glowing: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            updateGlow()
            invalidate()
        }

    init {
        updateGlow()
    }

    fun setProgress(value: Int, animate: Boolean = true) {
        target = value.coerceIn(0, 100)
        animator?.cancel()
        if (!animate || !isAttachedToWindow) {
            shown = target.toFloat()
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(shown, target.toFloat()).apply {
            duration = 300
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                shown = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun updateGlow() {
        // Shadow layers work on hardware-accelerated paths since Android 9.
        val radius = if (glowing) 9f * density else 4f * density
        val glowColor = if (glowing) Color.parseColor("#E0F013B8") else Color.parseColor("#806A3DFF")
        arcPaint.setShadowLayer(radius, 0f, 0f, glowColor)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val inset = strokePx / 2f + 1f * density
        rect.set(inset, inset, w - inset, h - inset)
        val shader = SweepGradient(w / 2f, h / 2f, colors, null)
        // Start the gradient at 12 o'clock, where the arc starts.
        shader.setLocalMatrix(Matrix().apply { setRotate(-90f, w / 2f, h / 2f) })
        arcPaint.shader = shader
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawOval(rect, trackPaint)
        val sweep = 360f * (shown / 100f)
        if (sweep > 0.5f) {
            canvas.drawArc(rect, -90f, sweep, false, arcPaint)
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}
