package com.app.hihlo.utils

import android.app.Activity
import android.graphics.Color
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.app.hihlo.R

/**
 * Phone navigation bar strip, same on every screen (Ajay reference 2026-12-12):
 * a flat 70% black glass (color nav_bar_glass, #B3000000) exactly as tall as the phone's
 * own navigation bar (3-button bar or gesture handle), drawn over the bottom of the screen.
 * Whatever is behind it (feed video, photo, page) stays visible at 30%, darkened, and the
 * system buttons sit on top of it.
 *
 * Why an overlay view and not window.navigationBarColor: the app targets SDK 36, and on
 * Android 15+ the system ignores navigationBarColor (edge-to-edge is forced), so the colour
 * set in code never showed on new phones. A view we draw ourselves looks the same on every
 * Android version.
 *
 * HomeActivity is skipped: its bottom bar already carries the same glass behind the buttons
 * (navBarSpacer inside clBottomBar), and stacking a second strip would make it darker.
 */
object NavBarGlass {

    private const val TAG_KEY = "hihlo_nav_bar_glass"

    /**
     * A page whose own colour must run down behind the phone's nav buttons (upload pages:
     * grey #1C1C1C, Ajay 2026-12-18) sets it here; the strip is then that solid colour
     * instead of the 70% black glass. Pass null to go back to the glass.
     *
     * Why this is needed: the glass strip (elevation 100) is laid over every activity, so a
     * grey page still showed a near-black band (70% black over grey) at the bottom on
     * gesture and 3-button navigation alike, whatever colour the page itself drew there.
     */
    fun setPageColor(activity: Activity, color: Int?) {
        val decor = activity.window?.decorView as? ViewGroup ?: return
        decor.setTag(R.id.nav_bar_page_color, color)
        apply(activity)
    }

    private fun stripColor(activity: Activity, decor: ViewGroup): Int =
        (decor.getTag(R.id.nav_bar_page_color) as? Int)
            ?: ContextCompat.getColor(activity, R.color.nav_bar_glass)

    fun apply(activity: Activity) {
        val window = activity.window ?: return
        // The system must not paint its own bar colour / contrast scrim under ours,
        // otherwise the strip turns solid black instead of see-through glass.
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        if (activity is com.app.hihlo.ui.home.activity.HomeActivity) return

        val decor = window.decorView as? ViewGroup ?: return
        var strip = decor.findViewWithTag<View>(TAG_KEY)
        if (strip == null) {
            strip = View(activity).apply {
                tag = TAG_KEY
                isClickable = false
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                // Above page content (some pages use elevation), still under the system buttons.
                elevation = 100f
                outlineProvider = null
            }
            decor.addView(
                strip,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, Gravity.BOTTOM)
            )
            // Keep the height = nav bar inset (0 when the bar is hidden, e.g. full screen).
            decor.viewTreeObserver.addOnGlobalLayoutListener { sync(decor, strip) }
        } else {
            strip.bringToFront()
        }
        strip.setBackgroundColor(stripColor(activity, decor))
        sync(decor, strip)
    }

    private fun sync(decor: ViewGroup, strip: View) {
        val insets = ViewCompat.getRootWindowInsets(decor) ?: return
        val h = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
        val lp = strip.layoutParams ?: return
        if (lp.height != h) {
            lp.height = h
            strip.layoutParams = lp
        }
    }
}
