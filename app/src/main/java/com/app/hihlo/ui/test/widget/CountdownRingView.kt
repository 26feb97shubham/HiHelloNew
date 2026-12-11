package com.app.hihlo.ui.test.widget

import com.app.hihlo.utils.uiDensity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.app.hihlo.R
import kotlin.math.ceil

/**
 * Circular countdown ring: a faint full-circle track, an orange/white arc that sweeps down
 * as time elapses, and the remaining whole-second count in the middle — matching the "22",
 * "12"... countdown shown during video capture in the reference flow.
 */
class CountdownRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var totalMillis: Long = 30_000L
    private var remainingMillis: Long = 30_000L

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(3f)
        color = ContextCompat.getColor(context, R.color.verify_ring_track)
    }
    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(3f)
        strokeCap = Paint.Cap.ROUND
        color = ContextCompat.getColor(context, R.color.verify_white)
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.verify_white)
        textAlign = Paint.Align.CENTER
        textSize = sp(20f)
    }

    private val oval = RectF()

    private fun dp(v: Float) = v * resources.displayMetrics.uiDensity
    private fun sp(v: Float) = v * resources.displayMetrics.scaledDensity

    /** Call with the countdown's total duration before starting, e.g. from [android.os.CountDownTimer]. */
    fun setTotalMillis(millis: Long) {
        totalMillis = millis
        remainingMillis = millis
        invalidate()
    }

    /** Call on every countdown tick with the time left; updates the arc sweep and center label. */
    fun setRemainingMillis(millis: Long) {
        remainingMillis = millis.coerceIn(0, totalMillis)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val stroke = trackPaint.strokeWidth
        oval.set(stroke / 2, stroke / 2, width - stroke / 2, height - stroke / 2)

        canvas.drawOval(oval, trackPaint)

        val fraction = if (totalMillis == 0L) 0f else remainingMillis / totalMillis.toFloat()
        val sweep = 360f * fraction
        canvas.drawArc(oval, -90f, sweep, false, arcPaint)

        val secondsLeft = (remainingMillis / 1000f).let { ceil(it) }.toInt()
        val cx = width / 2f
        val cy = height / 2f - (textPaint.descent() + textPaint.ascent()) / 2
        canvas.drawText(secondsLeft.toString(), cx, cy, textPaint)
    }
}
