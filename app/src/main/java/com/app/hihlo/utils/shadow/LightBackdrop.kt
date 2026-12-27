package com.app.hihlo.utils.shadow

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner

/**
 * Looks a few times a second at what is on the screen around every [SoftShadowView] in [root]
 * and turns its shadow on where that is white. Works for videos and photos alike. The screen is
 * copied very small and off the main thread, so playing and scrolling are not held up.
 */
class LightBackdrop(private val root: View) : DefaultLifecycleObserver {

    private val main = Handler(Looper.getMainLooper())
    private var running = false
    private var failures = 0
    private var small: Bitmap? = null
    private val look = Runnable { look() }

    fun follow(lifecycle: Lifecycle) = lifecycle.addObserver(this)

    override fun onResume(owner: LifecycleOwner) {
        if (running) return
        running = true
        main.post(look)
    }

    override fun onPause(owner: LifecycleOwner) {
        running = false
        main.removeCallbacks(look)
    }

    private fun next() {
        if (running) main.postDelayed(look, if (failures > MAX_FAILURES) SLOW_MS else EVERY_MS)
    }

    private fun look() {
        if (!running) return
        val window = root.context.activity()?.window
        val decor = window?.peekDecorView()
        if (decor == null || decor.width == 0 || !root.isShown) return next()
        val views = ArrayList<SoftShadowView>()
        val places = ArrayList<Rect>()
        val screen = Rect(0, 0, decor.width, decor.height)
        collect(root, screen, views, places)
        if (views.isEmpty()) return next()

        val w = (decor.width / SCALE).coerceAtLeast(1)
        val h = (decor.height / SCALE).coerceAtLeast(1)
        val bitmap = small?.takeIf { it.width == w && it.height == h }
            ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { small = it }
        val dp = decor.resources.displayMetrics.density
        worker.post { copy(window, bitmap, views, places, dp) }
    }

    /** On the worker thread. */
    private fun copy(window: Window, bitmap: Bitmap, views: List<SoftShadowView>, places: List<Rect>, dp: Float) {
        val done = { result: Int ->
            val strengths = if (result == PixelCopy.SUCCESS) {
                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                places.map { Whiteness.around(pixels, bitmap.width, bitmap.height, it, SCALE, dp) }
            } else null
            main.post { show(views, strengths) }
        }
        try {
            PixelCopy.request(window, bitmap, { done(it) }, worker)
        } catch (e: IllegalArgumentException) {
            // The window has no picture yet, or it was just closed.
            done(PixelCopy.ERROR_SOURCE_NO_DATA)
        }
    }

    private fun show(views: List<SoftShadowView>, strengths: List<Float>?) {
        if (strengths != null) {
            failures = 0
            if (running) views.forEachIndexed { i, view -> view.shadowFade.to(strengths[i]) }
        } else if (++failures > MAX_FAILURES && running) {
            // This phone can't tell: the light shadow stays on, so white on white can be read.
            views.forEach { it.shadowFade.to(1f) }
        }
        next()
    }

    private fun collect(view: View, screen: Rect, views: MutableList<SoftShadowView>, places: MutableList<Rect>) {
        if (view.visibility != View.VISIBLE || view.alpha == 0f) return
        if (view is SoftShadowView && view.width > 0) {
            val at = IntArray(2)
            view.getLocationInWindow(at)
            val place = Rect(at[0], at[1], at[0] + view.width, at[1] + view.height)
            if (Rect.intersects(place, screen)) {
                views += view
                places += place
            }
        }
        if (view is ViewGroup) for (i in 0 until view.childCount) collect(view.getChildAt(i), screen, views, places)
    }

    private fun Context.activity(): Activity? {
        var c: Context? = this
        while (c is ContextWrapper) {
            if (c is Activity) return c
            c = c.baseContext
        }
        return null
    }

    private companion object {
        /** The copy is this many times smaller than the screen. */
        const val SCALE = 8
        const val EVERY_MS = 250L
        const val SLOW_MS = 2000L
        const val MAX_FAILURES = 5
        val worker by lazy { Handler(HandlerThread("LightBackdrop").apply { start() }.looper) }
    }
}

/** How much a white icon would disappear in the picture around it. */
internal object Whiteness {
    private const val NONE = 165f
    private const val FULL = 240f

    /**
     * 0..1 for the ring around [place] (window pixels) in a copy [scale] times smaller. The
     * first 4dp are left out: the shadow itself lies there.
     */
    fun around(pixels: IntArray, w: Int, h: Int, place: Rect, scale: Int, dp: Float): Float {
        fun ring(by: Float) = Rect(
            ((place.left - by) / scale).toInt(), ((place.top - by) / scale).toInt(),
            ((place.right + by) / scale).toInt(), ((place.bottom + by) / scale).toInt()
        )
        val inner = ring(4f * dp)
        val outer = ring(9f * dp).apply { union(inner.left - 1, inner.top - 1); union(inner.right + 1, inner.bottom + 1) }
        var sum = 0f
        var count = 0
        for (y in maxOf(0, outer.top)..minOf(h - 1, outer.bottom)) {
            for (x in maxOf(0, outer.left)..minOf(w - 1, outer.right)) {
                if (x in inner.left..inner.right && y in inner.top..inner.bottom) continue
                sum += of(pixels[y * w + x])
                count++
            }
        }
        if (count == 0) return 0f
        // A stray bright spot or the text next to it does not count; half white is enough for all.
        return ((sum / count - 0.25f) / 0.35f).coerceIn(0f, 1f)
    }

    /** By the weakest of red, green and blue, so a bright yellow or pink is not white. */
    fun of(color: Int): Float {
        val least = minOf(color shr 16 and 0xFF, color shr 8 and 0xFF, color and 0xFF)
        val t = ((least - NONE) / (FULL - NONE)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }
}
