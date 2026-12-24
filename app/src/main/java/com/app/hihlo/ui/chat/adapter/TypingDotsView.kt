package com.app.hihlo.ui.chat.adapter

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.cos

/** Three dots that light up one after the other: the other person is typing. */
class TypingDotsView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

    override fun onDraw(canvas: Canvas) {
        val radius = height / 2f
        val step = (width - height) / 2f
        val phase = SystemClock.uptimeMillis() % CYCLE_MS / CYCLE_MS.toFloat()
        for (i in 0..2) {
            // 1 when it is this dot's turn, fading to 0 half a cycle later.
            val light = (1 + cos(2 * PI * (phase - i / 6f))) / 2
            paint.alpha = (50 + 130 * light).toInt()
            canvas.drawCircle(radius + step * i, radius, radius, paint)
        }
        postInvalidateDelayed(FRAME_MS)
    }

    private companion object {
        const val CYCLE_MS = 1200L
        const val FRAME_MS = 32L
    }
}
