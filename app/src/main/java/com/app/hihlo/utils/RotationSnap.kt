package com.app.hihlo.utils

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Two-finger rotation in the upload editors (Ajay 2026-12-18, video: the pill said 0° while
 * the photo was still tilted 1-2°). Cause: the view kept the raw finger angle (e.g. 0.8° or
 * -1.6°) and the pill showed it cut to a whole number with toInt(), so anything between
 * -0.99° and 0.99° read "0°", and -1.9° read "-1°".
 *
 * Ajay (same day): "decimal me ghumti hai to decimal me dikhaye". The picture turns smoothly
 * in 0.1° steps and the pill shows that SAME value with one decimal (e.g. -1.6°), so the two
 * can never differ. Close to straight (within [SNAP_DEG]) it locks to exactly 0°, so "0°"
 * means perfectly straight, not a hair off.
 */
object RotationSnap {
    /** Within this many degrees of 0 the picture locks straight. */
    const val SNAP_DEG = 1f

    /** Angle in -180..180, in 0.1° steps, locked to exactly 0 near straight. */
    fun snap(raw: Float): Float {
        var r = raw % 360f
        if (r > 180f) r -= 360f
        if (r <= -180f) r += 360f
        val tenth = (r * 10f).roundToInt() / 10f
        return if (abs(tenth) < SNAP_DEG) 0f else tenth
    }

    /** The same number the view is rotated by: "0°", "-1.6°", "12°" (no ".0"). */
    fun label(rotation: Float): String {
        val tenths = (snap(rotation) * 10f).roundToInt()
        val text = if (tenths % 10 == 0) "${tenths / 10}"
        else String.format(java.util.Locale.US, "%.1f", tenths / 10f)
        return "$text\u00B0"
    }

    fun isStraight(rotation: Float): Boolean = snap(rotation) == 0f
}
