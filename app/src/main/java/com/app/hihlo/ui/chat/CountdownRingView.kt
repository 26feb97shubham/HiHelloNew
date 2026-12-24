package com.app.hihlo.ui.chat

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import androidx.core.content.res.ResourcesCompat
import com.app.hihlo.R
import kotlin.math.ceil

/** Seconds left, with a ring that empties (the "Chat deleted" bar). */
class CountdownRingView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val number = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10.5f, resources.displayMetrics)
        typeface = ResourcesCompat.getFont(context, R.font.app_font_bold)
    }
    private var leftMs = 0L
    private var totalMs = 1L

    fun show(leftMs: Long, totalMs: Long) {
        this.leftMs = leftMs.coerceIn(0, totalMs)
        this.totalMs = totalMs
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        ring.strokeWidth = width * 0.085f
        val edge = ring.strokeWidth / 2
        ring.color = Color.parseColor("#5B5A5F")
        canvas.drawArc(edge, edge, width - edge, height - edge, 0f, 360f, false, ring)
        ring.color = Color.parseColor("#4AA0F5")
        canvas.drawArc(edge, edge, width - edge, height - edge, -90f, 360f * leftMs / totalMs, false, ring)
        val seconds = ceil(leftMs / 1000f).toInt().coerceAtLeast(1)
        canvas.drawText(seconds.toString(), width / 2f, height / 2f - (number.ascent() + number.descent()) / 2, number)
    }
}
