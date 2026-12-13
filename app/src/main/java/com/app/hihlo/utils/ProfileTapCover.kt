package com.app.hihlo.utils

import android.app.Activity
import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import androidx.navigation.NavController
import java.lang.ref.WeakReference

/**
 * Ajay 2026-12-13 (bug #8, screen recording): tapping a username in the comment sheet "lagged".
 * Frame by frame the video showed two gaps:
 *  - OPEN: the sheet vanished at once, then for ~170 ms the bare (dimmed) Home/Clip was on
 *    screen while the profile page was still being built, and on the 2nd tap the sheet even
 *    slid away over the profile.
 *  - BACK: for ~200 ms the profile stayed with the bottom bar already switched to Home (Home's
 *    page is rebuilt from scratch), then the bare Home, then the sheet with no blur, then blur.
 *
 * Fix: a still picture of the screen exactly as it is (page + dim + blur + sheet) is laid over
 * the activity while the windows change underneath. Opening: picture up, the sheet window is
 * emptied (no dim / blur / animation), the profile opens, and the picture goes away in the very
 * frame the profile is drawn. Back: the same picture comes up the moment Back is pressed and
 * stays until the re-opened sheet has drawn, so it looks like the sheet never left.
 * Only pictures and timing: no screen, sheet or profile logic changes.
 */
object ProfileTapCover {
    private const val TAG = "ProfileTapCover"
    /** Same values as CommentReelBottomSheet.blurBehind(). */
    private const val DIM_AMOUNT = 0.45f
    private const val BLUR_DP = 10f

    private val main = Handler(Looper.getMainLooper())

    private var baseBitmap: Bitmap? = null
    private var sheetBitmap: Bitmap? = null
    private var sheetTop = 0
    private var withDim = false

    private var hostRef: WeakReference<View>? = null
    private var baseLayer: Drawable? = null
    private var dimLayer: Drawable? = null
    private var sheetLayer: Drawable? = null
    private var safety: Runnable? = null

    private var navRef: WeakReference<NavController>? = null
    private var navListener: NavController.OnDestinationChangedListener? = null

    /** True while a picture is kept for the way back. */
    val hasPicture: Boolean get() = baseBitmap != null

    /**
     * Takes the picture of [activity]'s window and the sheet's [sheetWindow], then puts it over
     * the activity and calls [onShown] once that frame is drawn. [onShown] gets false if no
     * picture could be taken (the caller then simply goes on as before).
     */
    fun captureAndShow(activity: Activity, sheetWindow: Window?, postStyle: Boolean, onShown: (Boolean) -> Unit) {
        clearAll()
        val aDecor = activity.window?.peekDecorView()
        if (aDecor == null || !aDecor.isAttachedToWindow || aDecor.width <= 0 || aDecor.height <= 0) {
            onShown(false); return
        }
        val w = aDecor.width
        val h = aDecor.height
        val base = try { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) } catch (e: Throwable) {
            onShown(false); return
        }
        try {
            PixelCopy.request(activity.window, base, { r ->
                if (r != PixelCopy.SUCCESS) {
                    Log.w(TAG, "page copy failed $r"); base.recycle(); onShown(false); return@request
                }
                val sDecor = sheetWindow?.peekDecorView()
                if (sheetWindow == null || sDecor == null || !sDecor.isAttachedToWindow || sDecor.width <= 0) {
                    finishCapture(activity, aDecor, base, null, 0, 0, postStyle, onShown); return@request
                }
                val sb = try { Bitmap.createBitmap(sDecor.width, sDecor.height, Bitmap.Config.ARGB_8888) } catch (e: Throwable) { null }
                if (sb == null) { finishCapture(activity, aDecor, base, null, 0, 0, postStyle, onShown); return@request }
                val aLoc = IntArray(2).also { aDecor.getLocationOnScreen(it) }
                val sLoc = IntArray(2).also { sDecor.getLocationOnScreen(it) }
                try {
                    PixelCopy.request(sheetWindow, sb, { r2 ->
                        if (r2 != PixelCopy.SUCCESS) { sb.recycle(); finishCapture(activity, aDecor, base, null, 0, 0, postStyle, onShown) }
                        else finishCapture(activity, aDecor, base, sb, sLoc[0] - aLoc[0], sLoc[1] - aLoc[1], postStyle, onShown)
                    }, main)
                } catch (e: Throwable) {
                    sb.recycle(); finishCapture(activity, aDecor, base, null, 0, 0, postStyle, onShown)
                }
            }, main)
        } catch (e: Throwable) {
            Log.w(TAG, "PixelCopy not possible", e); base.recycle(); onShown(false)
        }
    }

    private fun finishCapture(
        activity: Activity, aDecor: View, base: Bitmap, sheet: Bitmap?, dx: Int, dy: Int,
        postStyle: Boolean, onShown: (Boolean) -> Unit
    ) {
        if (activity.isFinishing || !aDecor.isAttachedToWindow) {
            base.recycle(); sheet?.recycle(); onShown(false); return
        }
        // The page behind the sheet: blurred like the real sheet does on Android 12+ (posts only).
        baseBitmap = if (postStyle && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            softBlur(base, BLUR_DP * activity.resources.displayMetrics.density).also { if (it !== base) base.recycle() }
        } else base
        withDim = postStyle
        // Keep only the sheet part of the sheet window (the rest is see-through).
        sheetBitmap = sheet?.let { cropToContent(it, dx, dy) }
        showLayers(aDecor)
        afterNextFrame(aDecor) { onShown(true) }
    }

    /** Cheap blur: shrink a lot with filtering, then the drawable stretches it back smoothly. */
    private fun softBlur(src: Bitmap, radiusPx: Float): Bitmap {
        return try {
            val factor = (radiusPx / 2.5f).coerceIn(4f, 16f)
            val mid = Bitmap.createScaledBitmap(src, (src.width / (factor / 2f)).toInt().coerceAtLeast(1), (src.height / (factor / 2f)).toInt().coerceAtLeast(1), true)
            val small = Bitmap.createScaledBitmap(mid, (src.width / factor).toInt().coerceAtLeast(1), (src.height / factor).toInt().coerceAtLeast(1), true)
            if (mid !== small) mid.recycle()
            small
        } catch (e: Throwable) { src }
    }

    private fun cropToContent(sheet: Bitmap, dx: Int, dy: Int): Bitmap? {
        // First row from the top that has anything drawn = the sheet's top edge.
        val w = sheet.width
        val row = IntArray(w)
        var top = -1
        var y = 0
        while (y < sheet.height) {
            sheet.getPixels(row, 0, w, 0, y, w, 1)
            if (row.any { Color.alpha(it) > 8 }) { top = y; break }
            y += 2
        }
        if (top < 0) { sheet.recycle(); return null }
        top = (top - 2).coerceAtLeast(0)
        val out = try { Bitmap.createBitmap(sheet, 0, top, w, sheet.height - top) } catch (e: Throwable) { sheet }
        if (out !== sheet) sheet.recycle()
        sheetTop = top + dy
        sheetLeft = dx
        return out
    }

    private var sheetLeft = 0

    private fun showLayers(host: View) {
        removeLayers()
        val base = baseBitmap ?: return
        val res = host.resources
        val w = host.width
        val h = host.height
        val overlay = host.overlay
        baseLayer = BitmapDrawable(res, base).apply {
            paint.isFilterBitmap = true
            setBounds(0, 0, w, h)
        }.also { overlay.add(it) }
        if (withDim) {
            dimLayer = ColorDrawable(Color.argb((DIM_AMOUNT * 255).toInt(), 0, 0, 0)).apply {
                setBounds(0, 0, w, h)
            }.also { overlay.add(it) }
        }
        sheetBitmap?.let { sb ->
            sheetLayer = BitmapDrawable(res, sb).apply {
                setBounds(sheetLeft, sheetTop, sheetLeft + sb.width, sheetTop + sb.height)
            }.also { overlay.add(it) }
        }
        hostRef = WeakReference(host)
        host.invalidate()
    }

    private fun removeLayers() {
        val host = hostRef?.get()
        if (host != null) {
            baseLayer?.let { host.overlay.remove(it) }
            dimLayer?.let { host.overlay.remove(it) }
            sheetLayer?.let { host.overlay.remove(it) }
            host.invalidate()
        }
        baseLayer = null; dimLayer = null; sheetLayer = null
    }

    /**
     * Empties the sheet window (picture already covers it): nothing drawn, no dim, no blur, no
     * window animation, so its removal cannot show a slide / fade "ghost" over the profile.
     * [then] runs once that is on screen.
     */
    fun emptySheetWindow(dialog: Dialog?, noAnimStyle: Int, then: () -> Unit) {
        val window = dialog?.window
        val decor = window?.peekDecorView()
        if (window == null || decor == null || !decor.isAttachedToWindow) { then(); return }
        try {
            window.setWindowAnimations(noAnimStyle)
            window.setDimAmount(0f)
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                val p = window.attributes
                p.blurBehindRadius = 0
                window.attributes = p
            }
            decor.alpha = 0f
        } catch (e: Throwable) { Log.w(TAG, "empty sheet", e) }
        afterNextFrame(decor, then)
    }

    /**
     * Profile is opening (navigation already started): take the picture away in the first frame
     * that draws the new page, and keep it for the way back to [originId].
     */
    fun onProfileOpening(nav: NavController, originId: Int) {
        val host = hostRef?.get() ?: return
        // Runs after the fragment change (posted after it), so the next frame is the profile.
        host.post {
            onNextPreDraw(host) { removeLayers() }
        }
        armSafety(1500)
        watchBack(nav, originId)
    }

    private fun watchBack(nav: NavController, originId: Int) {
        stopWatching()
        var first = true
        val l = NavController.OnDestinationChangedListener { _, dest, _ ->
            // addOnDestinationChangedListener calls back at once with the current page: skip it.
            if (first) { first = false; return@OnDestinationChangedListener }
            if (dest.id == originId) {
                main.post { stopWatching() }
                val host = hostRef?.get()
                // Only when the sheet really comes back (the screen re-opens it "still").
                if (host != null && host.isAttachedToWindow && baseBitmap != null && RTVariable.COMMENT_REOPEN_STILL) {
                    // Back pressed: the sheet picture comes up in the very next frame, before the
                    // page behind is rebuilt; the re-opened sheet takes it away (releaseWhenSheetDrawn).
                    safety?.let { main.removeCallbacks(it) }
                    showLayers(host)
                    armSafety(900)
                } else {
                    clearAll()
                }
            }
        }
        navListener = l
        navRef = WeakReference(nav)
        nav.addOnDestinationChangedListener(l)
    }

    private fun stopWatching() {
        val l = navListener
        val n = navRef?.get()
        if (l != null && n != null) try { n.removeOnDestinationChangedListener(l) } catch (_: Throwable) {}
        navListener = null
        navRef = null
    }

    /**
     * The sheet is coming back after the profile: once its own window has drawn, take the sheet
     * part of the picture away (a moment later, so there is never a frame without a sheet) and
     * then the page part (after the real blur is on).
     */
    fun releaseWhenSheetDrawn(dialog: Dialog) {
        if (baseLayer == null && baseBitmap == null) return
        val decor = dialog.window?.decorView ?: run { clearAll(); return }
        onNextPreDraw(decor) {
            decor.post {
                main.postDelayed({
                    val host = hostRef?.get()
                    if (host != null) {
                        dimLayer?.let { host.overlay.remove(it) }
                        sheetLayer?.let { host.overlay.remove(it) }
                        dimLayer = null; sheetLayer = null
                        host.invalidate()
                    }
                }, 48)
                // Posts: keep the blurred page under the real sheet until its blur is on.
                // Clips have no dim / blur, so the live clip comes back right away.
                main.postDelayed({ clearAll() }, if (withDim) 260L else 60L)
            }
        }
    }

    /** Drops everything (picture off the screen, memory freed). */
    fun clearAll() {
        safety?.let { main.removeCallbacks(it) }
        safety = null
        stopWatching()
        removeLayers()
        hostRef = null
        baseBitmap = null
        sheetBitmap = null
    }

    private fun armSafety(ms: Long) {
        safety?.let { main.removeCallbacks(it) }
        val r = Runnable {
            // Never leave a still picture on screen: if nothing took it away, it goes now.
            removeLayers()
            if (navListener == null) clearAll()
        }
        safety = r
        main.postDelayed(r, ms)
    }

    private fun onNextPreDraw(view: View, block: () -> Unit) {
        val vto = view.viewTreeObserver
        vto.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val o = view.viewTreeObserver
                if (o.isAlive) o.removeOnPreDrawListener(this)
                block()
                return true
            }
        })
        view.invalidate()
    }

    /** Runs [block] after the next frame of [view]'s window has been drawn (max ~150 ms). */
    private fun afterNextFrame(view: View, block: () -> Unit) {
        var done = false
        val run = Runnable { if (!done) { done = true; block() } }
        onNextPreDraw(view) { view.post(run) }
        main.postDelayed(run, 150)
    }

    // ---------------------------------------------------------------------------------------
    // Username taps OUTSIDE the comment sheet (feed / Clip / post headers, search, followers,
    // notifications...): Back from that profile showed the profile for ~200 ms with the bottom
    // bar already on Home while the page behind was rebuilt. A picture of the page is taken
    // as the profile opens and shown on Back until the page has been rebuilt.
    // ---------------------------------------------------------------------------------------
    private var pageBitmap: Bitmap? = null
    private var pageOriginId = 0
    private var pageHost: WeakReference<View>? = null
    private var pageLayer: Drawable? = null

    /** Called by HomeActivity for every page change, with the page before it. */
    fun onDestination(activity: Activity, prevId: Int?, destId: Int, profileId: Int, originIds: Set<Int>) {
        try {
            handleDestination(activity, prevId, destId, profileId, originIds)
        } catch (e: Throwable) {
            Log.w(TAG, "onDestination", e); dropPage()
        }
        // Left the profile: the "sheet is leaving for a profile" mark is over in every case.
        if (prevId == profileId && destId != profileId) RTVariable.COMMENT_LEAVING_FOR_PROFILE = false
    }

    private fun handleDestination(activity: Activity, prevId: Int?, destId: Int, profileId: Int, originIds: Set<Int>) {
        if (destId == profileId && prevId != null && prevId in originIds) {
            // Leaving a page for a profile. The sheet case has its own picture.
            if (RTVariable.COMMENT_LEAVING_FOR_PROFILE) { dropPage(); return }
            capturePage(activity, prevId)
            return
        }
        if (prevId == profileId && destId == pageOriginId && pageBitmap != null) {
            // Back to the page: the sheet case brings its own picture.
            if (RTVariable.COMMENT_REOPEN_STILL) { dropPage(); return }
            showPageUntilRebuilt(activity)
            return
        }
        if (destId != profileId) dropPage()
    }

    private fun capturePage(activity: Activity, originId: Int) {
        dropPage()
        val decor = activity.window?.peekDecorView() ?: return
        if (!decor.isAttachedToWindow || decor.width <= 0 || decor.height <= 0) return
        val bmp = try { Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888) } catch (e: Throwable) { return }
        pageOriginId = originId
        try {
            // Runs before the profile is drawn (the navigation is only queued), so the window
            // still holds the page.
            PixelCopy.request(activity.window, bmp, { r ->
                if (r == PixelCopy.SUCCESS && pageOriginId == originId) {
                    pageBitmap = bmp
                }
            }, main)
        } catch (e: Throwable) { Log.w(TAG, "page copy", e) }
    }

    private fun showPageUntilRebuilt(activity: Activity) {
        val host = activity.window?.peekDecorView()
        val bmp = pageBitmap
        if (host == null || bmp == null || !host.isAttachedToWindow) { dropPage(); return }
        val layer = BitmapDrawable(host.resources, bmp).apply { setBounds(0, 0, host.width, host.height) }
        host.overlay.add(layer)
        pageLayer = layer
        pageHost = WeakReference(host)
        host.invalidate()
        // Posted after the page change, so the next frame after it is the rebuilt page.
        host.post { onNextPreDraw(host) { dropPage() } }
        main.postDelayed({ if (pageLayer === layer) dropPage() }, 900)
    }

    private fun dropPage() {
        val host = pageHost?.get()
        pageLayer?.let { l -> host?.overlay?.remove(l); host?.invalidate() }
        pageLayer = null
        pageHost = null
        pageBitmap = null
        pageOriginId = 0
    }
}
