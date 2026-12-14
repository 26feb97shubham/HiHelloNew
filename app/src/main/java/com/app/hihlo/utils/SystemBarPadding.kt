package com.app.hihlo.utils

import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Keeps a full-screen page clear of the status bar (top) and the phone's nav bar (bottom).
 * The app draws edge-to-edge (targetSdk 36), so a page without this sits under the status bar
 * and its header gets cut.
 *
 * Adds only the part of each bar the view actually sits under (0 when the host already keeps it
 * clear), on top of the padding the view had in XML. The view's own background shows behind the
 * nav buttons, so give it a solid colour.
 *
 * Insets come from the normal callback and, as a fallback, straight from the window after layout,
 * in case the page never gets the callback.
 */
fun View.padForSystemBars(top: Boolean = true, bottom: Boolean = true) {
    val baseTop = paddingTop
    val baseBottom = paddingBottom
    val apply = { insets: WindowInsetsCompat ->
        val statusH = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
        val navH = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
        val decorH = rootView?.height ?: 0
        val loc = IntArray(2)
        getLocationInWindow(loc)
        val status = if (height > 0) (statusH - loc[1]).coerceIn(0, statusH) else statusH
        val nav = if (height > 0 && decorH > 0) (loc[1] + height - (decorH - navH)).coerceIn(0, navH) else navH
        val newTop = if (top) baseTop + status else paddingTop
        val newBottom = if (bottom) baseBottom + nav else paddingBottom
        if (newTop != paddingTop || newBottom != paddingBottom) {
            setPadding(paddingLeft, newTop, paddingRight, newBottom)
        }
    }
    ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets -> apply(insets); insets }
    post { ViewCompat.getRootWindowInsets(rootView ?: this)?.let(apply) }
    ViewCompat.requestApplyInsets(this)
}
