package com.app.hihlo.imageVideoConverter

import com.app.hihlo.utils.uiDensity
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
    private val density = resources.displayMetrics.uiDensity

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

    private var lastX = 0f
    private var lastY = 0f

    /**
     * Smooth pen strokes. The parents (post editor scroll view, photo pager) must not
     * steal the finger, or only a dot was drawn (Ajay, 2026-12-07: "s" came out as dots).
     * Every touch point (incl. the batched historical ones) is joined with quadratic
     * curves, so fast strokes stay smooth too.
     */
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!drawingEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val stroke = Stroke(Path().apply { moveTo(event.x, event.y) }, newPaint())
                strokes.add(stroke)
                current = stroke
                lastX = event.x
                lastY = event.y
            }
            MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val path = current?.path
                if (path != null) {
                    for (h in 0 until event.historySize) {
                        addPoint(path, event.getHistoricalX(h), event.getHistoricalY(h))
                    }
                    addPoint(path, event.x, event.y)
                }
            }
            MotionEvent.ACTION_UP -> {
                current?.path?.lineTo(event.x, event.y)
                current = null
                parent?.requestDisallowInterceptTouchEvent(false)
            }
            MotionEvent.ACTION_CANCEL -> {
                current = null
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        invalidate()
        return true
    }

    private fun addPoint(path: Path, x: Float, y: Float) {
        // Mid-point quadratic smoothing.
        path.quadTo(lastX, lastY, (x + lastX) / 2f, (y + lastY) / 2f)
        lastX = x
        lastY = y
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for (s in strokes) canvas.drawPath(s.path, s.paint)
    }
}
