package com.app.hihlo.ui.profile.earnings

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import androidx.core.content.res.ResourcesCompat
import com.app.hihlo.R
import com.app.hihlo.ui.profile.adapter.AdapterRechargeCoins

/**
 * Bar chart in the Earnings "Total earned" card (Ajay screenshot 2026-12-15).
 * Measured on his 738px shot: bars 20sdp wide, up to 53sdp tall, 3.5sdp corners, one bar per
 * equal slot; the highest bar is blue (light to deep, left to right) with its value above it,
 * the rest #374B6E; day labels 8.5sp grey under the bars, value 8sp. Bars with 0 coins show a short stub.
 */
class EarningsBarChart @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var values: List<Int> = List(7) { 0 }
    private var labels: List<String> = listOf("M", "T", "W", "T", "F", "S", "S")

    private fun sdp(id: Int) = resources.getDimension(id)
    private fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

    private val barWidth = sdp(com.intuit.sdp.R.dimen._20sdp)
    private val maxBar = sdp(com.intuit.sdp.R.dimen._53sdp)
    private val minBar = sdp(com.intuit.sdp.R.dimen._6sdp)
    private val stub = sdp(com.intuit.sdp.R.dimen._3sdp)
    private val corner = sdp(com.intuit.sdp.R.dimen._3sdp) + sdp(com.intuit.sdp.R.dimen._1sdp) / 2f
    /** Bar bottom sits this far above the view bottom (label row). */
    private val labelRow = sdp(com.intuit.sdp.R.dimen._12sdp)
    /** Gap between the value label baseline and the top of the highest bar. */
    private val valueGap = sdp(com.intuit.sdp.R.dimen._5sdp) + sdp(com.intuit.sdp.R.dimen._1sdp) / 2f

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF374B6E.toInt() }
    private val topPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF96959D.toInt()
        textSize = sp(8.5f)
        textAlign = Paint.Align.CENTER
        typeface = ResourcesCompat.getFont(context, R.font.app_font_medium)
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF92C9FF.toInt()
        textSize = sp(8f)
        textAlign = Paint.Align.CENTER
        typeface = ResourcesCompat.getFont(context, R.font.app_font_bold)
    }
    private val rect = RectF()

    fun setData(values: List<Int>, labels: List<String>) {
        this.values = values
        this.labels = labels
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (values.isEmpty()) return
        val left = paddingLeft.toFloat()
        val slot = (width - paddingLeft - paddingRight) / values.size.toFloat()
        val bottom = height - paddingBottom - labelRow
        val labelBaseline = (height - paddingBottom).toFloat()
        val max = values.maxOrNull() ?: 0
        val top = if (max > 0) values.indexOf(max) else -1

        values.forEachIndexed { i, v ->
            val cx = left + slot * i + slot / 2f
            val h = when {
                max <= 0 || v <= 0 -> stub
                else -> (maxBar * v / max).coerceAtLeast(minBar)
            }
            rect.set(cx - barWidth / 2f, bottom - h, cx + barWidth / 2f, bottom)
            if (i == top) {
                topPaint.shader = LinearGradient(
                    rect.left, 0f, rect.right, 0f, 0xFF5BB4FC.toInt(), 0xFF3C92F5.toInt(), Shader.TileMode.CLAMP
                )
                canvas.drawRoundRect(rect, corner, corner, topPaint)
                canvas.drawText(AdapterRechargeCoins.formatCount(v), cx, rect.top - valueGap, valuePaint)
            } else {
                canvas.drawRoundRect(rect, corner, corner, barPaint)
            }
            labels.getOrNull(i)?.let { canvas.drawText(it, cx, labelBaseline, labelPaint) }
        }
    }
}
