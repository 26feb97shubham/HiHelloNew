package com.app.hihlo.ui.reels.adapter

import android.graphics.Bitmap

/**
 * A frame of a clip and exactly where it sat in the card, shown as the clip's cover in the
 * same place and size as the video (no size jump when the video takes over).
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
        /**
         * Ajay 2026-12-17: a clip you come back to (scrolling back, or returning to the
         * Clips tab) starts again from the beginning. So what is kept per clip is now its
         * FIRST frame (taken when it starts at 0, or by the next-clip poster), shown as the
         * cover until the video starts at 0: the same picture, same place, nothing jumps.
         * A few clips only, by memory size.
         */
        private val maxBytes: Int =
            minOf(32L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 8).toInt()

        private val firstFrames = object : android.util.LruCache<String, LastFrame>(maxBytes) {
            override fun sizeOf(key: String, value: LastFrame): Int = value.bitmap.allocationByteCount
        }

        fun rememberFirst(f: LastFrame) {
            val k = f.key ?: return
            if (f.bitmap.allocationByteCount > maxBytes) return
            firstFrames.put(k, f)
        }

        fun firstFor(key: String?): LastFrame? = if (key == null) null else firstFrames.get(key)

        fun hasFirst(key: String?): Boolean = firstFor(key) != null
    }
}
