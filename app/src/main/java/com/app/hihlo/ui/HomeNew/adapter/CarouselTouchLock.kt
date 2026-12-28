package com.app.hihlo.ui.HomeNew.adapter

import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import kotlin.math.abs

/**
 * Makes a horizontal image carousel (ViewPager2) inside the vertical home feed behave like
 * Instagram's:
 *  - once the finger moves mostly sideways, the feed is told not to steal the gesture, so the
 *    post no longer drifts up/down while swiping between photos;
 *  - when the finger moves mostly up/down, the feed scrolls and the carousel stays put;
 *  - on an opened profile item, a swipe past the first / last photo goes on to the tabs Post /
 *    Clips / Repost / Saved (Ajay 2026-12-26).
 */
object CarouselTouchLock {

    fun attach(pager: ViewPager2) {
        val inner = pager.getChildAt(0) as? RecyclerView ?: return
        if (inner.getTag(TAG_KEY) != null) return
        inner.setTag(TAG_KEY, true)

        // No glow at the ends (it looked like a vertical "bounce" in the feed); instead the
        // first/last photo stretches sideways and springs back, like Instagram.
        CarouselBounceEffect.attach(inner)
        // The carousel must not take part in the feed's nested vertical scrolling.
        inner.isNestedScrollingEnabled = false

        val touchSlop = ViewConfiguration.get(pager.context).scaledTouchSlop
        inner.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            private var startX = 0f
            private var startY = 0f
            private var decided = false

            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = e.x
                        startY = e.y
                        decided = false
                        // Hold the gesture until we know its direction.
                        pager.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    MotionEvent.ACTION_MOVE -> if (!decided) {
                        val dx = abs(e.x - startX)
                        val dy = abs(e.y - startY)
                        if (dx > touchSlop || dy > touchSlop) {
                            decided = true
                            // Horizontal -> keep the gesture in the carousel.
                            // Vertical   -> hand it back to the feed so it scrolls.
                            pager.parent?.requestDisallowInterceptTouchEvent(dx > dy)
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        pager.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                }
                return false
            }
        })
    }

    // View tags need an app resource id as key; reuse the carousel's own id.
    private val TAG_KEY = com.app.hihlo.R.id.postViewPager
}
