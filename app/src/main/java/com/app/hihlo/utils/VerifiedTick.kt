package com.app.hihlo.utils

import android.graphics.Rect
import android.widget.ImageView
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * Sizes a blue verified tick (ic_verified_badge) so the visible badge is exactly as tall as a
 * CAPITAL letter of [name] (Ajay 2026-12-14: "verified icon jo first letter hai capital me uski
 * hi height ka hoga"), and centres it on the capital letters rather than on the text box.
 *
 * ic_verified_badge's rosette fills 20.6 of its 24 viewport units, so the view is cap / 0.86.
 * Uses the TextView's real paint, so it follows the font, its size and the phone's font scale.
 * Expects includeFontPadding=false on [name] and the tick top/bottom-constrained to it.
 */
fun ImageView.sizeToCapHeight(name: TextView) {
    val bounds = Rect()
    name.paint.getTextBounds("H", 0, 1, bounds)
    val cap = bounds.height()
    if (cap <= 0) return
    val size = (cap / BADGE_FILL).roundToInt()
    val lp = layoutParams ?: return
    if (lp.width != size || lp.height != size) {
        lp.width = size
        lp.height = size
        layoutParams = lp
    }
    // Text box (no font padding) runs ascent..descent; capitals run baseline-cap..baseline.
    val fm = name.paint.fontMetrics
    val capCentre = -fm.ascent - cap / 2f
    val boxCentre = (-fm.ascent + fm.descent) / 2f
    translationY = capCentre - boxCentre
}

/**
 * Ajay 2026-12-15 (Followers/Following): the tick looked too small next to the name. Sized by
 * the name's FONT instead, so the blue rosette is a little taller than a capital letter and grows
 * with the name (0.88 of the font size since his screenshots of 2026-12-27). Centred on the capitals like
 * sizeToCapHeight. Spacing is left to the layout.
 */
fun ImageView.sizeToNameFont(name: TextView) {
    val size = (name.textSize * 0.88f).roundToInt()
    if (size <= 0) return
    val lp = layoutParams ?: return
    if (lp.width != size || lp.height != size) {
        lp.width = size
        lp.height = size
        layoutParams = lp
    }
    val bounds = Rect()
    name.paint.getTextBounds("H", 0, 1, bounds)
    val cap = bounds.height()
    val fm = name.paint.fontMetrics
    val capCentre = -fm.ascent - cap / 2f
    val boxCentre = (-fm.ascent + fm.descent) / 2f
    translationY = capCentre - boxCentre
}

private const val BADGE_FILL = 20.62f / 24f

