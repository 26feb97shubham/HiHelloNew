package com.app.hihlo.utils

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import com.app.hihlo.R

/**
 * Centered spinning pull-to-refresh drawable (ic_pull_refresh_spinner) with @color/theme tint,
 * used as a unified placeholder and loader throughout the app. Immune to scaleType centerCrop.
 */
class PullRefreshProgressDrawable(
    context: Context,
    private val sizeDp: Float = 22f
) : Drawable(), Animatable {

    private val baseDrawable: Drawable? = ContextCompat.getDrawable(context, R.drawable.ic_pull_refresh_spinner)?.mutate()?.apply {
        setTint(android.graphics.Color.parseColor("#CCCCCC"))
    }

    private var currentRotation = 0f
    private val density = context.resources.displayMetrics.uiDensity
    private val intrinsicSize = (sizeDp * density).toInt()

    private val animator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 800
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { va ->
            currentRotation = va.animatedValue as Float
            invalidateSelf()
        }
    }

    init {
        start()
    }

    override fun getIntrinsicWidth(): Int = intrinsicSize
    override fun getIntrinsicHeight(): Int = intrinsicSize

    override fun draw(canvas: Canvas) {
        val d = baseDrawable ?: return
        val b = bounds
        val cx = b.exactCenterX()
        val cy = b.exactCenterY()
        val halfSize = intrinsicSize / 2f

        val values = FloatArray(9)
        canvas.matrix.getValues(values)
        val scaleX = if (values[0] != 0f) kotlin.math.abs(values[0]) else 1f
        val scaleY = if (values[4] != 0f) kotlin.math.abs(values[4]) else 1f

        val hx = halfSize / scaleX
        val hy = halfSize / scaleY

        d.setBounds(
            (cx - hx).toInt(),
            (cy - hy).toInt(),
            (cx + hx).toInt(),
            (cy + hy).toInt()
        )

        val saveCount = canvas.save()
        canvas.rotate(currentRotation, cx, cy)
        d.draw(canvas)
        canvas.restoreToCount(saveCount)
    }

    override fun setAlpha(alpha: Int) {
        baseDrawable?.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        baseDrawable?.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun start() {
        if (!animator.isRunning) {
            animator.start()
        }
    }

    override fun stop() {
        if (animator.isRunning) {
            animator.cancel()
        }
    }

    override fun isRunning(): Boolean = animator.isRunning

    override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
        val changed = super.setVisible(visible, restart)
        if (visible) {
            start()
        } else {
            stop()
        }
        return changed
    }
}
