package com.app.hihlo.ui.chat

import android.animation.ValueAnimator
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import androidx.core.animation.doOnEnd
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs

/**
 * Swipe a message to the right to answer it (Ajay 2026-12-28, like WhatsApp): it follows the finger,
 * one short vibration when it is far enough, and on release it slides back and [onReply] runs once.
 */
class SwipeToReply(
    private val list: RecyclerView,
    private val canReply: (position: Int) -> Boolean,
    private val onReply: (position: Int) -> Unit,
) : RecyclerView.OnItemTouchListener {

    private val slop = ViewConfiguration.get(list.context).scaledTouchSlop
    private val enough = list.resources.getDimension(com.intuit.sdp.R.dimen._45sdp)

    private var row: View? = null
    private var downX = 0f
    private var downY = 0f
    private var swiping = false
    private var vibrated = false
    private var back: ValueAnimator? = null

    init {
        list.addOnItemTouchListener(this)
        list.addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
            override fun onChildViewAttachedToWindow(view: View) = Unit
            override fun onChildViewDetachedFromWindow(view: View) {
                // A row is used again for another message: it must not start moved aside.
                if (view === row) forget()
                view.translationX = 0f
            }
        })
    }

    override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                back?.end()
                downX = e.x
                downY = e.y
                swiping = false
                vibrated = false
                row = rv.findChildViewUnder(e.x, e.y)
                    ?.takeIf { rv.getChildAdapterPosition(it).let { at -> at != RecyclerView.NO_POSITION && canReply(at) } }
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - downX
                val dy = abs(e.y - downY)
                if (row == null) return false
                if (dy > slop && dy > abs(dx) || dx < -slop) {
                    // Scrolling, or the other way.
                    row = null
                } else if (dx > slop && dx > dy) {
                    swiping = true
                    // From where the finger is now, so the row does not jump by the slop.
                    downX = e.x
                    rv.parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> row = null
        }
        return false
    }

    override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {
        val moved = row ?: return
        if (!swiping) return
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val way = (e.x - downX).coerceAtLeast(0f)
                // Past the point where it counts the row gets heavier.
                move(moved, if (way <= enough) way else enough + (way - enough) * HEAVY)
                if (way >= enough && !vibrated) {
                    vibrated = true
                    rv.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                }
            }
            MotionEvent.ACTION_UP -> release(moved, e.x - downX >= enough)
            MotionEvent.ACTION_CANCEL -> release(moved, false)
        }
    }

    /** A child (the dot of a voice message) or the held message's menu takes the finger. */
    override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        if (disallowIntercept && !swiping) row = null
    }

    private fun move(view: View, x: Float) {
        view.translationX = x
        // The photo and the reactions beside the message are drawn by the list.
        list.invalidate()
    }

    private fun release(view: View, reply: Boolean) {
        swiping = false
        val from = view.translationX
        back = ValueAnimator.ofFloat(from, 0f).apply {
            duration = BACK_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { move(view, it.animatedValue as Float) }
            doOnEnd {
                back = null
                // After the slide: the keyboard moves the whole chat and would make it stutter.
                val position = if (row === view) list.getChildAdapterPosition(view) else RecyclerView.NO_POSITION
                row = null
                if (reply && position != RecyclerView.NO_POSITION) onReply(position)
            }
            start()
        }
    }

    private fun forget() {
        row = null
        swiping = false
        back?.cancel()
    }

    private companion object {
        const val HEAVY = 0.2f
        const val BACK_MS = 150L
    }
}
