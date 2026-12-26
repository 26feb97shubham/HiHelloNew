package com.app.hihlo.utils

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import androidx.viewpager2.widget.ViewPager2
import kotlin.math.abs
import kotlin.math.sign

/**
 * Wraps a horizontal ViewPager2 that sits inside another horizontal ViewPager2 (profile
 * Reposts / Saved tab: chips All / Posts / Clips / Thoughts inside the profile tabs, Ajay
 * 2026-12-17). A sideways swipe stays with the inner pager while it can still move that way;
 * past its first or last page the outer pager takes the same swipe (Reposts first chip ->
 * Clips tab, Reposts last chip -> Saved tab). An up / down drag goes to the page scroll. When the
 * inner pager doesn't take swipes, every sideways swipe is for the outer one.
 */
class NestedSwipeHost @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var startX = 0f
    private var startY = 0f

    private val child: ViewPager2? get() = if (childCount > 0) getChildAt(0) as? ViewPager2 else null

    /** dx < 0 (finger to the left) = next page. */
    private fun innerCanMove(dx: Float): Boolean {
        val pager = child?.takeIf { it.isUserInputEnabled } ?: return false
        val count = pager.adapter?.itemCount ?: return false
        return if (dx < 0) pager.currentItem < count - 1 else pager.currentItem > 0
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        handle(e)
        return super.onInterceptTouchEvent(e)
    }

    private fun handle(e: MotionEvent) {
        val pager = child ?: return
        if (pager.orientation != ViewPager2.ORIENTATION_HORIZONTAL) return
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = e.x
                startY = e.y
                // Hold the outer pager and the page scroll off until the direction is known.
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - startX
                val dy = e.y - startY
                if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                    if (abs(dy) > abs(dx)) {
                        parent?.requestDisallowInterceptTouchEvent(false)
                    } else {
                        parent?.requestDisallowInterceptTouchEvent(innerCanMove(sign(dx) * 1f))
                    }
                }
            }
        }
    }
}
