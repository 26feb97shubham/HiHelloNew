package com.app.hihlo.imageVideoConverter

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View

/**
 * Instagram "Draw" tool for stories: free-hand pen strokes over the story.
 * It is added to the story's overlay layer, so the strokes are saved with
 * photos (screen capture) and rendered into videos (overlay bitmap).
 * Touches are only taken while [drawingEnabled] is on, so stickers and text
 * underneath can still be moved otherwise.
 */
class StoryDrawView(context: Context) : View(context) {

    private class Stroke(val path: Path, val paint: Paint)

    private val strokes = ArrayList<Stroke>()
    private var current: Stroke? = null
    private val density = resources.displayMetrics.density

    var drawingEnabled = false
    var color: Int = Color.WHITE

    val hasStrokes: Boolean get() = strokes.isNotEmpty()

    private fun newPaint() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = this@StoryDrawView.color
    }

    fun undo() {
        if (strokes.isNotEmpty()) {
            strokes.removeAt(strokes.lastIndex)
            invalidate()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!drawingEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val stroke = Stroke(Path().apply { moveTo(event.x, event.y) }, newPaint())
                strokes.add(stroke)
                current = stroke
            }
            MotionEvent.ACTION_MOVE -> current?.path?.lineTo(event.x, event.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> current = null
        }
        invalidate()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for (s in strokes) canvas.drawPath(s.path, s.paint)
    }
}
