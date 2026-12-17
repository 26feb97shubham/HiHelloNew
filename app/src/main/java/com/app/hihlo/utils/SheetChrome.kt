package com.app.hihlo.utils

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Shared bottom sheet window helpers.
 *
 * [clean]: bottom sheet with nothing behind it (Ajay, 2026-12-07): no grey dim, no white
 * window / sheet-container colour showing at the rounded corners, and the navigation bar
 * takes the sheet's own colour instead of a white strip. Call after dialog.show().
 *
 * [flushToBottom]: every bottom sheet opens flush with the very bottom of the screen
 * (Ajay, 2026-12-14). See the comment on that function.
 */
object SheetChrome {

    /** Sheet colour used when none is given and none can be read from the sheet. */
    private const val FALLBACK_SHEET_COLOR = 0xFF1C1C1C.toInt()
    private const val STRIP_TAG = "hihlo_sheet_nav_fill"

    /** adb logcat -s SheetChrome : one line per sheet whenever its nav-bar numbers change. */
    private const val LOG_TAG = "SheetChrome"

    fun clean(dialog: Dialog, sheetColor: Int = FALLBACK_SHEET_COLOR) {
        dialog.window?.apply {
            setDimAmount(0f)
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            @Suppress("DEPRECATION")
            navigationBarColor = sheetColor
        }
        val ids = intArrayOf(
            com.google.android.material.R.id.design_bottom_sheet,
            com.google.android.material.R.id.coordinator,
            com.google.android.material.R.id.container
        )
        for (id in ids) {
            dialog.findViewById<View>(id)?.apply {
                // Material tints the sheet with its surface colour (white here), and a tint
                // turns a transparent background white again: clear both.
                backgroundTintList = null
                setBackgroundColor(Color.TRANSPARENT)
            }
        }
        flushToBottom(dialog, sheetColor)
    }

    /**
     * Ajay 2026-12-14 / 2026-12-15: a bottom sheet must reach the very bottom of the screen,
     * touching the phone's navigation bar (3-button bar or gesture handle), with no gap and never
     * the page showing through behind the system buttons. Every sheet in the app, not one.
     *
     * Root cause (found 2026-12-15, after PR 152 / PR 157 strips still showed the page): Material's
     * BottomSheetDialog calls setDecorFitsSystemWindows(window, true) when it is attached. From
     * Android 11 that makes the window manager inset the dialog WINDOW itself, so the window
     * stopped above the nav bar and nothing drawn by the app could ever reach behind the buttons;
     * Android 15+ (targetSdk 36) also ignores window.navigationBarColor, so the area showed the
     * page behind the dialog.
     *
     * Fix, on every attach of the sheet window:
     * 1. the window is laid out edge-to-edge (setDecorFitsSystemWindows false) and Material's
     *    container / coordinator stop fitting system windows;
     * 2. our listener on the container takes over the insets: status bar / cutout / sides as
     *    padding (tall sheets still stop under the status bar), and the insets are consumed, so
     *    the views inside every sheet see exactly what they saw before (no double padding);
     * 3. the sheet (design_bottom_sheet) gets bottom padding = nav bar height (or the keyboard
     *    height while it is open, for adjustResize sheets), so its buttons stay above the system
     *    buttons and above the keyboard;
     * 4. that padding is painted in the sheet's own colour by a strip which follows the sheet's
     *    bottom edge every frame (open/close slide, drag), so the sheet's background continues
     *    to the screen bottom.
     * [extendWindow] = false keeps 1-3 off for a sheet that already runs its own edge-to-edge
     * inset handling (comment sheet): it only gets the strip.
     *
     * Colour: [sheetColor] when given, otherwise read from the sheet's background at its bottom
     * edge (the colour right above the nav bar). Safe to call more than once and before or
     * after show(). BottomSheetDialogFragments get this automatically from HiHloApplication;
     * plain BottomSheetDialogs call it where they are created.
     */
    fun flushToBottom(
        dialog: Dialog,
        sheetColor: Int? = null,
        extendWindow: Boolean = true,
        label: String? = null
    ) {
        val window = dialog.window ?: return
        val decor = window.decorView as? ViewGroup ?: return
        val existing = decor.findViewWithTag<View>(STRIP_TAG) as? NavFill
        if (existing != null) {
            if (sheetColor != null) existing.useColor(sheetColor)
            existing.bringToFront()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // No system contrast scrim on top of our colour.
            window.isNavigationBarContrastEnforced = false
        }
        // Ajay 2026-12-17 ("system navigation button nahi dikh rahe"): the sheet window has its
        // own nav bar look; a Light dialog theme can switch the buttons to DARK icons, which
        // vanish on our dark sheet colour. Every sheet here is dark: keep the buttons white.
        androidx.core.view.WindowInsetsControllerCompat(window, decor).isAppearanceLightNavigationBars = false
        val fill = NavFill(decor.context, dialog, extendWindow, label ?: callerName())
        if (sheetColor != null) fill.useColor(sheetColor)
        decor.addView(fill, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, Gravity.BOTTOM))

        // Sync every frame while the window is attached (the dialog can be shown again later,
        // which gives the decor a new view tree observer, and Material resets the window to
        // "fit system windows" on every attach).
        val preDraw = ViewTreeObserver.OnPreDrawListener { fill.sync(decor) }
        if (decor.isAttachedToWindow) decor.viewTreeObserver.addOnPreDrawListener(preDraw)
        decor.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                fill.windowSetUp = false
                v.viewTreeObserver.addOnPreDrawListener(preDraw)
            }

            override fun onViewDetachedFromWindow(v: View) {
                v.viewTreeObserver.removeOnPreDrawListener(preDraw)
            }
        })
    }

    /** Class that called flushToBottom, for the debug log. */
    private fun callerName(): String =
        Throwable().stackTrace.firstOrNull { !it.className.startsWith(SheetChrome::class.java.name) }
            ?.let { it.className.substringAfterLast('.') + ":" + it.lineNumber } ?: "?"

    @SuppressLint("ViewConstructor", "ClickableViewAccessibility")
    private class NavFill(
        context: Context,
        private val dialog: Dialog,
        private val extendWindow: Boolean,
        private val label: String
    ) : View(context) {

        private var colorKnown = false
        private var sampleTries = 0
        private val loc = IntArray(2)

        /** True once this attach's window is edge-to-edge with our insets listener. */
        var windowSetUp = false

        /** Bottom inset the sheet must keep its content above (nav bar, or keyboard if taller). */
        private var bottomInset = 0

        /** Sheet bottom padding without ours, and the amount we added on top. */
        private var sheetBasePad = -1
        private var sheetAddedPad = 0

        init {
            tag = STRIP_TAG
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            isFocusable = false
            // Above the sheet's own views, still under the system buttons.
            elevation = 100f
            outlineProvider = null
            // The strip belongs to the sheet: a tap on it must not fall through and close it.
            setOnTouchListener { _, _ -> true }
        }

        fun useColor(color: Int) {
            val opaque = color or 0xFF000000.toInt()
            colorKnown = true
            setBackgroundColor(opaque)
            @Suppress("DEPRECATION")
            dialog.window?.navigationBarColor = opaque
        }

        private fun keyboardResizes(): Boolean {
            val mode = (dialog.window?.attributes?.softInputMode ?: 0) and
                WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
            return mode != WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN &&
                mode != WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        }

        /** Steps 1 + 2 of [flushToBottom]. */
        private fun setUpWindow() {
            val window = dialog.window ?: return
            val container = dialog.findViewById<View>(com.google.android.material.R.id.container) ?: return
            val coordinator = dialog.findViewById<View>(com.google.android.material.R.id.coordinator)
            WindowCompat.setDecorFitsSystemWindows(window, false)
            container.fitsSystemWindows = false
            coordinator?.fitsSystemWindows = false
            ViewCompat.setOnApplyWindowInsetsListener(container) { v, insets ->
                val bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                )
                v.setPadding(bars.left, bars.top, bars.right, 0)
                val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
                val ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                bottomInset = if (keyboardResizes()) maxOf(nav, ime) else nav
                WindowInsetsCompat.CONSUMED
            }
            ViewCompat.requestApplyInsets(container)
            windowSetUp = true
        }

        /** Returns false (skip this frame) when a size had to change, so it is laid out again. */
        fun sync(decor: ViewGroup): Boolean {
            var relayout = false
            if (extendWindow && !windowSetUp) {
                setUpWindow()
                if (windowSetUp) relayout = true
            }
            val winH = decor.height
            val nav = ViewCompat.getRootWindowInsets(decor)
                ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)

            // Step 3: keep the sheet's content above the nav bar / keyboard.
            if (extendWindow && windowSetUp && sheet != null) {
                if (sheetBasePad < 0) {
                    sheetBasePad = sheet.paddingBottom
                } else if (sheet.paddingBottom != sheetBasePad + sheetAddedPad) {
                    // The sheet's own code set a new padding since: that is the new base.
                    sheetBasePad = sheet.paddingBottom
                }
                val want = sheetBasePad + bottomInset
                if (sheet.paddingBottom != want) {
                    sheet.setPadding(sheet.paddingLeft, sheet.paddingTop, sheet.paddingRight, want)
                    relayout = true
                }
                sheetAddedPad = bottomInset
            }
            val padded = if (extendWindow) sheetAddedPad else 0

            if (!colorKnown && sheet != null && sheet.width > 0 && sheet.height - padded > 0) {
                val c = sampleSheetColor(sheet, sheet.height - padded - 1)
                if (c != null) useColor(c)
                else if (++sampleTries >= 10) useColor(FALLBACK_SHEET_COLOR)
            }

            // Step 4: fill from the sheet's content bottom down to the screen bottom (only the
            // part inside the nav bar / keyboard area, and only what the sheet leaves uncovered).
            val fillH = maxOf(nav, padded)
            val shift: Float
            if (sheet == null || !sheet.isShown || !colorKnown || fillH <= 0 || winH <= 0) {
                shift = fillH.toFloat()
            } else {
                sheet.getLocationInWindow(loc)
                var contentBottom = loc[1] + sheet.height - padded
                // A collapsed / peeking sheet runs past its parent, which clips it: only the
                // visible part counts.
                (sheet.parent as? View)?.let { parent ->
                    parent.getLocationInWindow(loc)
                    contentBottom = minOf(contentBottom, loc[1] + parent.height)
                }
                shift = (contentBottom - (winH - fillH)).toFloat().coerceIn(0f, fillH.toFloat())
            }
            if (translationY != shift) translationY = shift
            debugLog(decor, nav, winH, sheet, padded, fillH, shift)

            val lp = layoutParams ?: return !relayout
            if (lp.height != fillH) {
                lp.height = fillH
                layoutParams = lp
                relayout = true
            }
            return !relayout
        }

        private var lastLog = ""

        /**
         * Debug line for Ajay's device when a sheet still shows a gap (no Android build here):
         * which sheet, whether its window is floating (a floating window can never reach behind
         * the nav buttons), nav inset, window height, sheet bottom, padding and strip.
         */
        private fun debugLog(decor: ViewGroup, nav: Int, winH: Int, sheet: View?, padded: Int, fillH: Int, shift: Float) {
            val window = dialog.window
            var sheetBottom = -1
            if (sheet != null) {
                sheet.getLocationInWindow(loc)
                sheetBottom = loc[1] + sheet.height
            }
            val line = "sheet=" + label +
                " floating=" + (window?.isFloating) +
                " extend=" + extendWindow + " setUp=" + windowSetUp +
                " nav=" + nav + " bottomInset=" + bottomInset +
                " winH=" + winH + " decorH=" + decor.height +
                " sheetBottom=" + sheetBottom + " sheetPadBottom=" + (sheet?.paddingBottom ?: -1) +
                " ourPad=" + padded + " strip=" + fillH + "px shift=" + shift.toInt() +
                " color=#" + Integer.toHexString((background as? ColorDrawable)?.color ?: 0)
            if (line != lastLog) {
                lastLog = line
                if (window?.isFloating == true) {
                    Log.w(LOG_TAG, "FLOATING sheet window, it cannot reach behind the nav bar: set " +
                        "android:windowIsFloating=false in its theme. $line")
                } else {
                    Log.d(LOG_TAG, line)
                }
            }
        }

        // ---- colour of the sheet right above the nav bar ----

        private val px = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        private val pxCanvas = Canvas(px)

        private fun sampleSheetColor(sheet: View, y: Int): Int? {
            val w = sheet.width
            val edge = (4 * resources.displayMetrics.density).toInt().coerceAtMost(w - 1)
            // Near the left edge first (sheet padding, away from buttons), then centre, then right.
            for (x in intArrayOf(edge, w / 2, w - 1 - edge)) {
                colorAt(sheet, x, y)?.let { return it }
            }
            return null
        }

        /** Colour of the top-most opaque background covering (x, y) in [v]'s coordinates. */
        private fun colorAt(v: View, x: Int, y: Int): Int? {
            if (v is ViewGroup) {
                for (i in v.childCount - 1 downTo 0) {
                    val c = v.getChildAt(i)
                    if (c.visibility != VISIBLE || c.alpha < 0.99f) continue
                    val cx = x + v.scrollX - c.left - c.translationX.toInt()
                    val cy = y + v.scrollY - c.top - c.translationY.toInt()
                    if (cx in 0 until c.width && cy in 0 until c.height) {
                        colorAt(c, cx, cy)?.let { return it }
                    }
                }
            }
            return backgroundAt(v, x, y)
        }

        private fun backgroundAt(v: View, x: Int, y: Int): Int? {
            val d = v.background ?: return null
            val color = try {
                if (d is ColorDrawable && v.backgroundTintList == null) {
                    d.color
                } else {
                    px.eraseColor(Color.TRANSPARENT)
                    val old = d.copyBounds()
                    d.setBounds(0, 0, v.width, v.height)
                    pxCanvas.save()
                    pxCanvas.translate(-x.toFloat(), -y.toFloat())
                    try {
                        d.draw(pxCanvas)
                    } finally {
                        pxCanvas.restore()
                        d.bounds = old
                    }
                    px.getPixel(0, 0)
                }
            } catch (_: Throwable) {
                return null
            }
            return if (Color.alpha(color) >= 0xF0) color else null
        }
    }
}
