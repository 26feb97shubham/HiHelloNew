package com.app.hihlo.utils

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Paints the strip behind the phone's status bar (clock, battery) in a page colour, on
 * every Android version (Ajay 2026-12-18: upload pages grey from the very top).
 *
 * Why a view: the app targets SDK 36, so on Android 15+ the system ignores
 * window.statusBarColor and the bar shows whatever the window draws there; on older
 * phones the app also resets statusBarColor to black on every resume. A view of the
 * status bar's height, laid over the top of the window, looks the same everywhere.
 * The colour is also set as statusBarColor for phones that still use it.
 */
object StatusBarPaint {

    private const val TAG_KEY = "hihlo_status_bar_paint"

    /** [color] null removes the strip (back to the screen's own look). */
    fun apply(window: Window?, color: Int?) {
        val decor = window?.decorView as? ViewGroup ?: return
        var strip = decor.findViewWithTag<View>(TAG_KEY)
        if (color == null) {
            strip?.visibility = View.GONE
            return
        }
        @Suppress("DEPRECATION")
        window.statusBarColor = color
        if (strip == null) {
            strip = View(decor.context).apply {
                tag = TAG_KEY
                isClickable = false
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                // Above the page, still under the system's clock and icons.
                elevation = 100f
                outlineProvider = null
            }
            decor.addView(strip, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, Gravity.TOP))
            val s = strip
            decor.viewTreeObserver.addOnGlobalLayoutListener { sync(decor, s) }
        } else {
            strip.bringToFront()
        }
        strip.visibility = View.VISIBLE
        strip.setBackgroundColor(color)
        sync(decor, strip)
    }

    private fun sync(decor: ViewGroup, strip: View) {
        val insets = ViewCompat.getRootWindowInsets(decor) ?: return
        val h = maxOf(
            insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars()).top,
            insets.getInsets(WindowInsetsCompat.Type.displayCutout()).top
        ).takeIf { insets.isVisible(WindowInsetsCompat.Type.statusBars()) } ?: 0
        val lp = strip.layoutParams ?: return
        if (lp.height != h) {
            lp.height = h
            strip.layoutParams = lp
        }
    }
}
