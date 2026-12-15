package com.app.hihlo.utils

import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.app.hihlo.R

/*
 * ONE shared way to keep a page's header (back button, title, icons) out from under the phone's
 * status bar, and optionally its bottom above the nav bar. The app draws edge-to-edge
 * (targetSdk 36, Android 15+ forces it), so every full-screen page that is not a full-bleed
 * photo/video page must use this. Ajay 2026-12-15: Profile Verification title was hidden
 * under the status bar.
 *
 * Why PR 152's version failed: it added only the part of the status bar the page "seemed" to sit
 * under, measured from the page's on-screen position at the moment it ran. When that measurement
 * ran while the page was not yet in its final place (navigation from the settings drawer, first
 * frame), it decided "not under the status bar" and added 0, and nothing made sure it ran again
 * once the page settled, so the header stayed cut. For the top this version never measures
 * positions:
 *  - the bar height comes from the window itself (ignoring visibility, so it is stable),
 *  - the only exception is a host that already pads its content for the status bar
 *    (e.g. the sign-up flow), checked by looking at the parents' padding,
 *  - it runs when the page is attached, again right before the first frame, and on every layout
 *    of the view, and it is idempotent (calling it twice never adds the bar twice).
 */

private class BarPad(
    var top: Boolean,
    var bottom: Boolean,
    /** Part of the XML top space that may already sit under the status bar (px). */
    var reservedTop: Int,
    /** true = grow topMargin (fixed-height headers); false = grow paddingTop (page roots). */
    var useMargin: Boolean,
    val baseTop: Int,
    val baseBottom: Int,
)

private fun WindowInsetsCompat.statusTop(): Int = maxOf(
    getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars()).top,
    getInsets(WindowInsetsCompat.Type.displayCutout()).top
)

private fun WindowInsetsCompat.navBottom(): Int =
    getInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars()).bottom

/** True when a parent of this view already keeps its content below the status bar. */
private fun View.hostAlreadyPadsTop(statusH: Int): Boolean {
    if (statusH <= 0) return false
    var p = parent
    while (p is View) {
        if ((p as View).paddingTop >= statusH) return true
        p = p.parent
    }
    return false
}

/**
 * How much of the nav bar this view's bottom actually sits over. Uses layout positions only (no
 * animation translation), so it is stable. On Home pages without tabs the page already ends above
 * the phone's buttons in 3-button mode (navBarSpacer), there this is 0; in gesture mode it is the
 * full bar. Not laid out yet -> full bar; fixed on the next layout.
 */
private fun View.navOverlap(navH: Int): Int {
    if (navH <= 0) return 0
    val rootH = rootView?.height ?: 0
    if (!isLaidOut || rootH <= 0) return navH
    var y = top
    var p = parent
    while (p is View && p !== rootView) {
        y += (p as View).top
        p = p.parent
    }
    return (y + height - (rootH - navH)).coerceIn(0, navH)
}

/** Returns true when it had to change the padding/margin. */
private fun View.applyBarPad(state: BarPad): Boolean {
    // The window's own insets are the source of truth (null only before the window has any).
    val insets = ViewCompat.getRootWindowInsets(this) ?: return false
    val statusH = insets.statusTop()
    val extraTop = if (!state.top || hostAlreadyPadsTop(statusH)) 0
    else (statusH - state.reservedTop).coerceAtLeast(0)
    val extraBottom = if (state.bottom) navOverlap(insets.navBottom()) else 0

    if (state.useMargin) {
        val lp = layoutParams as? ViewGroup.MarginLayoutParams ?: return false
        val newTop = state.baseTop + extraTop
        if (lp.topMargin == newTop) return false
        lp.topMargin = newTop
        layoutParams = lp
        return true
    }
    val newTop = if (state.top) state.baseTop + extraTop else paddingTop
    val newBottom = if (state.bottom) state.baseBottom + extraBottom else paddingBottom
    if (newTop == paddingTop && newBottom == paddingBottom) return false
    setPadding(paddingLeft, newTop, paddingRight, newBottom)
    return true
}

private fun View.installBarPad(
    top: Boolean,
    bottom: Boolean,
    reservedTop: Int,
    useMargin: Boolean,
) {
    val existing = getTag(R.id.tag_system_bar_pad) as? BarPad
    val state = existing?.also {
        it.top = top; it.bottom = bottom; it.reservedTop = reservedTop; it.useMargin = useMargin
    } ?: BarPad(
        top = top,
        bottom = bottom,
        reservedTop = reservedTop,
        useMargin = useMargin,
        baseTop = if (useMargin) (layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin ?: 0
        else paddingTop,
        baseBottom = paddingBottom,
    ).also { setTag(R.id.tag_system_bar_pad, it) }

    if (existing == null) {
        // No OnApplyWindowInsetsListener on purpose: pages set their own on the same root
        // (keyboard, bottom button), and a view keeps only one, so ours would be lost.
        // Instead: when attached, before the first frame, and on every layout of the view
        // (a rotation / bar change always re-lays the page out).
        addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.applyBarPad(state)
                v.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
                    override fun onPreDraw(): Boolean {
                        if (v.viewTreeObserver.isAlive) v.viewTreeObserver.removeOnPreDrawListener(this)
                        // Changed now -> skip this frame so the header never shows under the bar.
                        return !v.applyBarPad(state)
                    }
                })
            }

            override fun onViewDetachedFromWindow(v: View) = Unit
        })
        addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (v.applyBarPad(state)) v.post { v.requestLayout() }
        }
    }
    if (isAttachedToWindow) applyBarPad(state)
}

/**
 * Page root: paddingTop = XML paddingTop + status bar, paddingBottom = XML paddingBottom + nav bar.
 * Give the view a solid background, it shows behind the bars.
 *
 * [reservedTop] (px): top space the XML already keeps for the status bar (old fixed margins such as
 * 27sdp/37sdp). Only the part of the status bar taller than that is added, so pages that already
 * look right keep their exact look, and pages whose fixed margin is too small for this phone move
 * down just enough.
 */
fun View.padForSystemBars(top: Boolean = true, bottom: Boolean = true, reservedTop: Int = 0) =
    installBarPad(top = top, bottom = bottom, reservedTop = reservedTop, useMargin = false)

/** Page root, top only. See [padForSystemBars]. */
fun View.keepBelowStatusBar(reservedTop: Int = 0) =
    installBarPad(top = true, bottom = false, reservedTop = reservedTop, useMargin = false)

/**
 * For a header that is not the page root (e.g. sits over a full-screen image, or has a fixed
 * height): grows its topMargin instead of padding. See [padForSystemBars] for [reservedTop].
 */
fun View.marginBelowStatusBar(reservedTop: Int = 0) =
    installBarPad(top = true, bottom = false, reservedTop = reservedTop, useMargin = true)

/**
 * reservedTop for a page whose XML puts its header [xmlTopPx] below the top of the screen:
 * the header must end up at least [gapPx] (default 8sdp) below the status bar.
 */
fun View.statusReserve(xmlTopPx: Int, gapPx: Int = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._8sdp)): Int =
    (xmlTopPx - gapPx).coerceAtLeast(0)
