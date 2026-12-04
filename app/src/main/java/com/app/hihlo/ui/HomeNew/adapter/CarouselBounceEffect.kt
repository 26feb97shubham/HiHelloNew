package com.app.hihlo.ui.HomeNew.adapter

import android.graphics.Canvas
import android.view.animation.DecelerateInterpolator
import android.widget.EdgeEffect
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs
import kotlin.math.min

/**
 * Instagram-style edge bounce for a feed carousel: swiping past the first or last
 * photo drags the photo sideways with resistance (showing the gap at the edge), and
 * it springs back when the finger lifts. A fling into the edge gives a small bounce.
 * No glow is drawn.
 */
object CarouselBounceEffect {

    /** How far the content follows the finger past the edge (fraction of the drag). */
    private const val PULL_FACTOR = 0.35f

    /** Max pull, as a fraction of the carousel width (before [PULL_FACTOR]). */
    private const val MAX_PULL = 0.6f

    private const val SPRING_BACK_MS = 280L
    private const val FLING_OUT_MS = 110L

    fun attach(inner: RecyclerView) {
        // Edge effects are only used when overscroll is allowed.
        inner.overScrollMode = RecyclerView.OVER_SCROLL_ALWAYS
        inner.edgeEffectFactory = object : RecyclerView.EdgeEffectFactory() {
            override fun createEdgeEffect(view: RecyclerView, direction: Int): EdgeEffect =
                BounceEdgeEffect(view, direction)
        }
    }

    private class BounceEdgeEffect(
        private val view: RecyclerView,
        direction: Int
    ) : EdgeEffect(view.context) {

        // Left edge (first photo): content moves right. Right edge (last photo): moves left.
        private val sign = if (direction == RecyclerView.EdgeEffectFactory.DIRECTION_RIGHT) -1f else 1f
        private var pull = 0f

        private fun pullBy(delta: Float): Float {
            if (view.width == 0) return 0f
            view.animate().cancel()
            val before = pull
            pull = (pull + delta).coerceIn(0f, MAX_PULL)
            view.translationX = sign * pull * view.width * PULL_FACTOR
            return pull - before
        }

        private fun springBack() {
            view.animate().cancel()
            if (view.translationX == 0f) return
            view.animate()
                .translationX(0f)
                .setDuration(SPRING_BACK_MS)
                .setInterpolator(DecelerateInterpolator(2f))
                .start()
        }

        override fun onPull(deltaDistance: Float) {
            pullBy(deltaDistance)
        }

        override fun onPull(deltaDistance: Float, displacement: Float) {
            pullBy(deltaDistance)
        }

        // Android 12+: RecyclerView pulls through these, and uses getDistance() to let a
        // drag back towards the photos undo the stretch before it scrolls again.
        override fun onPullDistance(deltaDistance: Float, displacement: Float): Float =
            pullBy(deltaDistance)

        override fun getDistance(): Float = pull

        override fun onRelease() {
            pull = 0f
            springBack()
        }

        override fun onAbsorb(velocity: Int) {
            // Fling that hits the first/last photo: short bounce out, then back.
            pull = 0f
            if (view.width == 0) return
            val offset = sign * min(abs(velocity) / 40f, view.width * 0.08f)
            view.animate().cancel()
            view.animate()
                .translationX(offset)
                .setDuration(FLING_OUT_MS)
                .setInterpolator(DecelerateInterpolator())
                .withEndAction { springBack() }
                .start()
        }

        override fun isFinished(): Boolean = pull == 0f

        override fun draw(canvas: Canvas): Boolean = false
    }
}
