package com.app.hihlo.utils

import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.app.hihlo.R
import kotlin.math.abs

/**
 * Home-feed swipe feel for any horizontal ViewPager2 (Ajay, 2026-12-09: Chat tabs,
 * Profile Posts / Clips, everywhere).
 *
 * Same rule as the Home carousel (CarouselTouchLock): on touch-down the parents
 * (vertical scroll, pull-to-refresh) are held off until the direction is known; once
 * the finger has moved past the normal touch slop, a gesture that is more sideways
 * than up/down (a slightly crooked swipe counts) stays with the pager, otherwise it
 * goes back to the vertical scroll. Uses the system touch slop (no extra drag
 * resistance), so a short, quick swipe is enough.
 */
object SwipePager {

    fun attach(pager: ViewPager2) {
        val inner = pager.getChildAt(0) as? RecyclerView ?: return
        if (inner.getTag(R.id.swipe_pager_tag) != null) return
        inner.setTag(R.id.swipe_pager_tag, true)

        val slop = ViewConfiguration.get(pager.context).scaledTouchSlop
        // Undo any earlier "reduce drag sensitivity" hack: back to the system slop.
        try {
            val f = RecyclerView::class.java.getDeclaredField("mTouchSlop")
            f.isAccessible = true
            f.setInt(inner, slop)
        } catch (_: Exception) {
        }

        inner.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            private var startX = 0f
            private var startY = 0f
            private var decided = false

            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                if (!pager.isUserInputEnabled) return false
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = e.x
                        startY = e.y
                        decided = false
                        pager.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    MotionEvent.ACTION_MOVE -> if (!decided) {
                        val dx = abs(e.x - startX)
                        val dy = abs(e.y - startY)
                        if (dx > slop || dy > slop) {
                            decided = true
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
}
