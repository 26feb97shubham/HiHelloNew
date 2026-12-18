package com.app.hihlo.utils

import android.content.Context
import android.view.View
import kotlin.math.abs

/**
 * Where things sit on the Post edit page (AddReelFragment) on this phone, with the 5:7
 * frame chosen: the Back button, the 5:7 frame and the Next button.
 *
 * Ajay 2026-12-18 (preview v4 approved): the Post trim page must be "bilkul third page ki
 * tarah": its X on the same line as the edit page's Back, its 5:7 box at the same top and
 * height as the edit page's 5:7 frame, and its Next in exactly the same spot. The edit
 * page's positions come from a long chain of rows sized at run time, so the edit page
 * records where they really are on screen (screen px) and the trim page uses them. Saved
 * per screen size, so a different window size never uses a wrong spot.
 */
object PostNextSpot {
    private const val PREFS = "post_next_spot"

    data class Spot(
        val nextCenterY: Int,
        val nextRightGap: Int,
        val frameTop: Int,
        val frameHeight: Int,
        val backCenterY: Int
    )

    private fun key(context: Context): String {
        val dm = context.resources.displayMetrics
        return "${dm.widthPixels}x${dm.heightPixels}"
    }

    /** Edit page: remember where Back, the frame and Next are now (5:7 frame only). */
    fun record(next: View, frame: View, back: View) {
        if (!next.isShown || !frame.isShown || !back.isShown) return
        if (next.height <= 0 || frame.width <= 0 || frame.height <= 0 || back.height <= 0) return
        // Only the 5:7 frame (height = width * 7 / 5) is the trim page's box.
        if (abs(frame.height - frame.width * 7f / 5f) > frame.width * 0.01f) return
        val loc = IntArray(2)
        next.getLocationOnScreen(loc)
        val dm = next.resources.displayMetrics
        val nextCenterY = loc[1] + next.height / 2
        val nextRightGap = dm.widthPixels - (loc[0] + next.width)
        frame.getLocationOnScreen(loc)
        val frameTop = loc[1]
        back.getLocationOnScreen(loc)
        val backCenterY = loc[1] + back.height / 2
        if (nextCenterY <= frameTop || nextRightGap < 0 || frameTop <= 0) return
        val value = "$nextCenterY,$nextRightGap,$frameTop,${frame.height},$backCenterY"
        val prefs = next.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val k = key(next.context)
        if (prefs.getString(k, null) == value) return
        prefs.edit().putString(k, value).apply()
    }

    /** Trim page: the edit page's spots on this phone, or null if not known yet. */
    fun get(context: Context): Spot? {
        val v = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(key(context), null) ?: return null
        val p = v.split(',').map { it.toIntOrNull() ?: return null }
        if (p.size != 5) return null
        return Spot(p[0], p[1], p[2], p[3], p[4])
    }
}
