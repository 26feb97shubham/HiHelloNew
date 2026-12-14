package com.app.hihlo.utils

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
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
     * Ajay 2026-12-14: a bottom sheet must reach the very bottom of the screen, touching the
     * phone's navigation bar (3-button bar or gesture handle), with no gap and never the page
     * showing through behind the system buttons.
     *
     * Why: the app targets SDK 36, so on Android 15+ the system ignores
     * window.navigationBarColor. Material's BottomSheetDialog keeps the sheet's content above
     * the nav bar (good: buttons stay tappable), but the strip behind the system buttons was
     * left transparent, so the page behind the dialog showed there and the sheet looked like it
     * floated above the bottom of the screen.
     *
     * What: a strip in the sheet's own colour is drawn in the dialog window behind the system
     * buttons. It only fills the part of the nav bar area the sheet itself does not cover, and
     * it follows the sheet's bottom edge every frame (open/close slide, drag), so it reads as
     * the sheet's own background continuing to the screen bottom. A sheet that already draws
     * itself under the nav bar (comment sheet) hides the strip completely.
     *
     * Colour: [sheetColor] when given, otherwise read from the sheet's background at its bottom
     * edge (the colour right above the nav bar). Safe to call more than once and before or
     * after show(). BottomSheetDialogFragments get this automatically from HiHloApplication;
     * plain BottomSheetDialogs call it where they are created.
     */
    fun flushToBottom(dialog: Dialog, sheetColor: Int? = null) {
        val window = dialog.window ?: return
        val decor = window.decorView as? ViewGroup ?: return
        val existing = decor.findViewWithTag<View>(STRIP_TAG) as? NavFill
        if (existing != null) {
            if (sheetColor != null) existing.useColor(sheetColor)
            existing.bringToFront()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // No system contrast scrim on top of our colour (older Android versions).
            window.isNavigationBarContrastEnforced = false
        }
        val fill = NavFill(decor.context, dialog)
        if (sheetColor != null) fill.useColor(sheetColor)
        decor.addView(fill, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, Gravity.BOTTOM))

        // Sync every frame while the window is attached (the dialog can be shown again later,
        // which gives the decor a new view tree observer).
        val preDraw = ViewTreeObserver.OnPreDrawListener { fill.sync(decor) }
        if (decor.isAttachedToWindow) decor.viewTreeObserver.addOnPreDrawListener(preDraw)
        decor.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.viewTreeObserver.addOnPreDrawListener(preDraw)
            }

            override fun onViewDetachedFromWindow(v: View) {
                v.viewTreeObserver.removeOnPreDrawListener(preDraw)
            }
        })
    }

    @SuppressLint("ViewConstructor", "ClickableViewAccessibility")
    private class NavFill(context: Context, private val dialog: Dialog) : View(context) {

        private var colorKnown = false
        private var sampleTries = 0
        private val loc = IntArray(2)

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

        /** Returns false (skip this frame) only when the strip's height had to change. */
        fun sync(decor: ViewGroup): Boolean {
            val winH = decor.height
            val nav = ViewCompat.getRootWindowInsets(decor)
                ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)

            if (!colorKnown && sheet != null && sheet.width > 0 && sheet.height > 0) {
                val c = sampleSheetColor(sheet)
                if (c != null) useColor(c)
                else if (++sampleTries >= 10) useColor(FALLBACK_SHEET_COLOR)
            }

            // Only the part of the nav bar area that the sheet leaves uncovered: the strip's top
            // edge sits on the sheet's bottom edge (or the top of the nav bar, whichever is lower).
            val shift: Float
            if (sheet == null || !sheet.isShown || !colorKnown || nav <= 0 || winH <= 0) {
                shift = nav.toFloat()
            } else {
                sheet.getLocationInWindow(loc)
                var sheetBottom = loc[1] + sheet.height
                // A collapsed / peeking sheet runs past its parent, which clips it: only the
                // visible part counts.
                (sheet.parent as? View)?.let { parent ->
                    parent.getLocationInWindow(loc)
                    sheetBottom = minOf(sheetBottom, loc[1] + parent.height)
                }
                shift = (sheetBottom - (winH - nav)).toFloat().coerceIn(0f, nav.toFloat())
            }
            if (translationY != shift) translationY = shift

            val lp = layoutParams ?: return true
            if (lp.height != nav) {
                lp.height = nav
                layoutParams = lp
                return false
            }
            return true
        }

        // ---- colour of the sheet right above the nav bar ----

        private val px = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        private val pxCanvas = Canvas(px)

        private fun sampleSheetColor(sheet: View): Int? {
            val w = sheet.width
            val y = sheet.height - 1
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
