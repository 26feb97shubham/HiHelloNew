package com.app.hihlo.utils

/**
 * Where the 9:16 story card sits. Shared by the story viewer (PlayStatusActivity
 * storyFrame) and the story editor (ImageVideoConverter mediaContainer), so a story
 * is in the same place while adding it and while watching it.
 *
 * Client rule (2026-12-08, reference "Movie Time" screenshot): the card is ALWAYS the
 * full screen width and exactly 9:16 tall (height = width * 16 / 9), with square
 * corners. Never side margins.
 *
 * Why it kept coming back: the card used to be a ConstraintLayout 9:16 box squeezed
 * between a fixed top gap (10dp) and a fixed bottom gap (62dp + navigation bar). When
 * width * 16 / 9 did not fit in what was left (Samsung phones with a bigger "Screen
 * zoom", 3-button navigation, tall camera cutouts), ConstraintLayout kept the ratio by
 * making the card NARROWER, which showed as black margins on both sides. Now the width
 * is fixed to the screen and the gaps give way instead:
 *
 *  1. Ideal (reference): TOP_GAP_DP under the status bar (the progress line sits in
 *     it), the card, then CAPTION_AREA_DP for the caption just under the card. Any
 *     height left over on tall phones stays empty under the caption.
 *  2. Not enough height: the top gap shrinks (down to 0) so the caption still fits.
 *  3. Still not enough: the caption moves onto the bottom of the card
 *     ([Frame.captionInside]) and the card sits right above the navigation bar.
 *  4. Very short (16:9) phones: the card goes up under the status bar.
 *  Only when the screen is wider than 9:16 (tablets, open foldables) is the card
 *  narrower, as it cannot be full width and on screen at the same time.
 */
object StoryCardLayout {
    /** Status bar -> card in the reference (progress line inside this gap). */
    const val TOP_GAP_DP = 24

    /** Room under the card for the one-line caption (reference: ~48dp). */
    const val CAPTION_AREA_DP = 48

    /** Slight curve on all 4 corners (Ajay, 2026-12-08, replaces "no curve"). Viewer and editor. */
    const val RADIUS_DP = 12

    /** Progress line: 2dp tall, its top 6dp above the card (4dp clear gap). */
    private const val PROGRESS_ABOVE_CARD_DP = 6

    /**
     * Smallest gap status bar -> card: room for the progress line ABOVE the card. The
     * progress line never sits on the story any more (Ajay, 2026-12-08).
     */
    private const val MIN_TOP_GAP_DP = 10

    data class Frame(
        val width: Int,
        val height: Int,
        /** Card top, in px from the top of the screen. */
        val top: Int,
        /** Progress line top, in px from the top of the screen. */
        val progressTop: Int,
        /** True when there is no room under the card: the caption sits on it. */
        val captionInside: Boolean
    )

    /**
     * [screenW] x [screenH]: the full window (edge to edge), [statusTop]: status bar /
     * cutout inset, [navBottom]: navigation bar inset, all in px.
     */
    fun compute(screenW: Int, screenH: Int, statusTop: Int, navBottom: Int, density: Float): Frame {
        fun dp(v: Int) = Math.round(v * density)
        var w = screenW
        var h = Math.round(w * 16f / 9f)
        if (h > screenH && screenH > 0) {
            // Wider than 9:16 (tablet / foldable): fit the height instead.
            h = screenH
            w = Math.round(h * 9f / 16f)
        }
        val avail = screenH - statusTop - navBottom
        val topGap = dp(TOP_GAP_DP)
        val minGap = dp(MIN_TOP_GAP_DP)
        val captionArea = dp(CAPTION_AREA_DP)
        val top: Int
        val captionInside: Boolean
        when {
            h + topGap + captionArea <= avail -> {
                top = statusTop + topGap
                captionInside = false
            }
            h + minGap + captionArea <= avail -> {
                top = statusTop + (avail - captionArea - h)
                captionInside = false
            }
            h + minGap <= avail -> {
                top = statusTop + (avail - h)
                captionInside = true
            }
            else -> {
                // Very short screens: the card gets a bit smaller (still 9:16, centred)
                // so the progress line stays above it instead of on the story.
                h = maxOf(1, avail - minGap)
                w = Math.round(h * 9f / 16f)
                top = statusTop + minGap
                captionInside = true
            }
        }
        val progressTop = top - dp(PROGRESS_ABOVE_CARD_DP)
        return Frame(w, h, top, progressTop, captionInside)
    }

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
