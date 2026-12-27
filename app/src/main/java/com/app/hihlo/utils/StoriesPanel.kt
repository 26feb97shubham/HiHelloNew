package com.app.hihlo.utils

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import kotlin.math.abs

/**
 * The stories row opened over the feed by the status button under Settings (Ajay 2026-12-27).
 * Black from the top of the screen to the end of the row, so it looks exactly like Home at the
 * very top; the feed behind keeps its place. Its bottom edge is cut like the top corners of a
 * post card. An up / down drag that starts on the row scrolls the feed, as it does at the top.
 */
class StoriesPanel @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    /** The feed under the panel; gets the vertical drags. Both start at the screen's top left. */
    var feed: RecyclerView? = null

    val rvStories: RecyclerView by lazy { findViewById(R.id.rv_stories) }

    /** Corner of a post card, same as bg_feed_post_card. */
    private val cornerRadius = resources.getDimension(com.intuit.sdp.R.dimen._11sdp)
    private val black = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val shape = Path()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var draggingFeed = false

    init {
        setWillNotDraw(false)
        setPadding(0, 0, 0, cornerRadius.toInt())
    }

    /** Height of the black part, without the corner strip. */
    val coveredHeight: Int get() = height - paddingBottom

    /** Same start as the first item of the feed: right under the header. */
    fun setHeaderHeight(px: Int) {
        if (paddingTop != px) setPadding(0, px, 0, paddingBottom)
    }

    /** Gives the row in the feed the same sideways position, before it takes over at the top. */
    fun copyPositionTo(other: RecyclerView) {
        val state = (rvStories.layoutManager as? LinearLayoutManager)?.onSaveInstanceState() ?: return
        other.layoutManager?.onRestoreInstanceState(state)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val edge = h - cornerRadius
        val card = Path().apply {
            addRoundRect(0f, edge, w.toFloat(), edge + 4 * cornerRadius, cornerRadius, cornerRadius, Path.Direction.CW)
        }
        shape.reset()
        shape.addRect(0f, 0f, w.toFloat(), h.toFloat(), Path.Direction.CW)
        shape.op(card, Path.Op.DIFFERENCE)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawPath(shape, black)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> startTouch(ev)
            MotionEvent.ACTION_MOVE -> return isVerticalDrag(ev)
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val target = feed ?: return true
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> startTouch(ev)
            MotionEvent.ACTION_MOVE -> if (!draggingFeed && isVerticalDrag(ev)) {
                draggingFeed = true
                val down = MotionEvent.obtain(ev.downTime, ev.eventTime, MotionEvent.ACTION_DOWN, downX, downY, 0)
                target.onTouchEvent(down)
                down.recycle()
            }
        }
        if (draggingFeed) {
            // The panel slides away under the finger: give the feed the finger's real place.
            val move = MotionEvent.obtain(ev)
            move.offsetLocation(translationX, translationY)
            target.onTouchEvent(move)
            move.recycle()
        }
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) draggingFeed = false
        return true
    }

    private fun startTouch(ev: MotionEvent) {
        downX = ev.x
        downY = ev.y
        draggingFeed = false
    }

    private fun isVerticalDrag(ev: MotionEvent): Boolean {
        val dy = abs(ev.y - downY)
        return dy > touchSlop && dy > abs(ev.x - downX)
    }
}
