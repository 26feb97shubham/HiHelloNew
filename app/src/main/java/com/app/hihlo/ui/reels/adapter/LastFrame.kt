package com.app.hihlo.ui.reels.adapter

import android.graphics.Bitmap

/**
 * The exact frame a clip showed when the Clips tab was left, and where it sat in the card
 * (Ajay 2026-12-16, "Instagram par sahi kaam karta hai"). Instagram keeps the reel on screen
 * while you visit another tab; this app rebuilds the Clips page, so the page shows this
 * frame, same pixels and same place, until the video plays again. One frame only.
 */
class LastFrame(
    val key: String?,
    val bitmap: Bitmap,
    val boxX: Float,
    val boxY: Float,
    val boxW: Float,
    val boxH: Float,
    val cardW: Int,
    val cardH: Int,
) {
    companion object {
        @Volatile private var kept: LastFrame? = null

        fun keep(f: LastFrame) { kept = f }

        fun takeFor(key: String?): LastFrame? {
            val k = kept ?: return null
            return if (key != null && k.key == key) k else null
        }

        fun clear() { kept = null }
    }
}
