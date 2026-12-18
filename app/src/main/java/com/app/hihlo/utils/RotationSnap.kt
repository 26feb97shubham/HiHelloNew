package com.app.hihlo.utils

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Two-finger rotation in the upload editors (Ajay 2026-12-18, video: the pill said 0° while
 * the photo was still tilted 1-2°). Cause: the view kept the raw finger angle (e.g. 0.8° or
 * -1.6°) and the pill showed it cut to a whole number with toInt(), so anything between
 * -0.99° and 0.99° read "0°", and -1.9° read "-1°".
 *
 * Now the angle applied to the view is ALWAYS a whole degree and the pill shows exactly that
 * number, so they can never differ. Close to straight (within [SNAP_DEG]) it locks to exactly
 * 0°, so "0°" means perfectly straight, not a hair off.
 */
object RotationSnap {
    /** Within this many degrees of 0 the picture locks straight. */
    const val SNAP_DEG = 2f

    /** Whole-degree angle in -179..180, locked to exactly 0 near straight. */
    fun snap(raw: Float): Float {
        var r = raw % 360f
        if (r > 180f) r -= 360f
        if (r <= -180f) r += 360f
        val whole = r.roundToInt().toFloat()
        return if (abs(whole) <= SNAP_DEG) 0f else whole
    }

    /** The same number the view is rotated by. */
    fun label(rotation: Float): String = "${snap(rotation).roundToInt()}\u00B0"

    fun isStraight(rotation: Float): Boolean = snap(rotation) == 0f
}
