package com.app.hihlo.utils

/**
 * Where the 9:16 story card sits. Shared by the story viewer (PlayStatusActivity
 * storyFrame) and the story editor (ImageVideoConverter mediaContainer), so a story
 * is in the same place while adding it and while watching it.
 *
 * Top: TOP_GAP_DP under the status bar / camera cutout.
 * Bottom: BOTTOM_GAP_DP above the navigation bar (its inset is added at runtime), which
 * leaves room for the emoji row so it never sits on the phone's back/home buttons.
 * The card keeps 9:16. Its width is the full screen width (like Instagram) and its
 * height comes from that width, as long as it fits between these gaps; the space that
 * is left over goes below the card. Only on short phones, where full width 9:16 does
 * not fit, the card shrinks to the height that is left and gets narrower instead of
 * being cut.
 *
 * TOP_GAP_DP: the 2dp progress line sits 5dp under the status bar, so the card starts
 * 3dp below it (Ajay asked for a small gap between the line and the card).
 * BOTTOM_GAP_DP: room under the card for your own story's buttons, and on someone
 * else's story for the Message / smiley / gift row, which sits under the card. Bigger gaps here
 * make the card narrower (side margins) on most phones, so keep them small.
 */
object StoryCardLayout {
    const val TOP_GAP_DP = 10
    const val BOTTOM_GAP_DP = 62

    /** Corner curve of the story card (Ajay, round 6: "very minimum"). Viewer and editor. */
    const val RADIUS_DP = 4

    /**
     * Caption pages (story / video / post): the preview card is small (Ajay: the big top
     * card looked bad). At most 60% of the screen width, and at most as tall as a 9:16
     * card of that width. Any ratio fits inside this box.
     */
    private const val CAPTION_PREVIEW_WIDTH = 0.6f

    fun captionPreviewMaxWidth(context: android.content.Context): Int =
        (context.resources.displayMetrics.widthPixels * CAPTION_PREVIEW_WIDTH).toInt()

    fun captionPreviewMaxHeight(context: android.content.Context): Int =
        (captionPreviewMaxWidth(context) * 16f / 9f).toInt()

    /**
     * Size (w, h) of a caption preview card with ratio [ratio] = width / height, inside
     * the caption cap and the free height [freeH] (small phones), in px.
     */
    fun captionPreviewSize(context: android.content.Context, ratio: Float, freeH: Int): Pair<Int, Int> {
        val maxW = captionPreviewMaxWidth(context).toFloat()
        val maxH = minOf(captionPreviewMaxHeight(context), freeH).toFloat()
        val r = if (ratio > 0f) ratio else 9f / 16f
        var w = maxW
        var h = w / r
        if (h > maxH) {
            h = maxH
            w = h * r
        }
        return Pair(w.toInt(), h.toInt())
    }
}
