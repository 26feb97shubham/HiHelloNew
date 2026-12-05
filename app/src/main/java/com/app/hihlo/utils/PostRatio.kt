package com.app.hihlo.utils

import kotlin.math.roundToInt

/**
 * Post shape codes sent to add-post as postHeightSize and read back from the
 * feed as post_height_size. 1-4 are the original values; 5 (16:9) and 6 (5:7)
 * were added for the new photo editor, so the backend must store them as is.
 */
object PostRatio {
    const val SQUARE = 1        // 1:1
    const val PORTRAIT_4_5 = 2  // 4:5
    const val PORTRAIT_3_4 = 3  // 3:4
    const val LANDSCAPE_4_3 = 4 // 4:3
    const val WIDE_16_9 = 5     // 16:9
    const val PORTRAIT_5_7 = 6  // 5:7

    /** Width divided by height for a code. Unknown codes are square. */
    fun aspect(code: Int?): Float = when (code) {
        PORTRAIT_4_5 -> 4f / 5f
        PORTRAIT_3_4 -> 3f / 4f
        LANDSCAPE_4_3 -> 4f / 3f
        WIDE_16_9 -> 16f / 9f
        PORTRAIT_5_7 -> 5f / 7f
        else -> 1f
    }

    /** Height of a post shown [width] pixels wide. */
    fun heightFor(code: Int?, width: Int): Int = (width / aspect(code)).roundToInt()
}
