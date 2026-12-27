package com.app.hihlo.utils

import com.app.hihlo.R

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
 *  Like Instagram, the card ALWAYS starts right under the status bar: only a
 *  TOP_GAP_DP strip for the progress line sits between them (Ajay, 2026-12-09:
 *  "story bahut niche dikh raha hai"). Any extra height on tall phones goes UNDER the
 *  card (caption, reply row), never above it. Before, the card was pushed down to
 *  sit just above the caption / navigation bar on many phones, which left a big black
 *  band above the story.
 *  1. Room under the card for CAPTION_AREA_DP: the caption sits under the card.
 *  2. No room: the caption moves onto the bottom of the card ([Frame.captionInside])
 *     and the card is centred in the free height, like Instagram (a thin black band
 *     above and below, never sitting on the navigation bar).
 *  3. Very short (16:9) phones: the card gets a bit smaller (still 9:16).
 *  Only when the screen is wider than 9:16 (tablets, open foldables) is the card
 *  narrower, as it cannot be full width and on screen at the same time.
 */
object StoryCardLayout {
    /** Room under the card for the one-line caption strip (23sdp + 2sdp gap, and a little air). */
    const val CAPTION_AREA_DP = 36

    /** Slight curve on all 4 corners (Ajay, 2026-12-08, replaces "no curve"). Viewer and editor. */
    const val RADIUS_DP = 12

    /** Progress line: 2dp tall, its top 6dp above the card (4dp clear gap). */
    private const val PROGRESS_ABOVE_CARD_DP = 6

    /**
     * Smallest gap status bar -> card: room for the progress line ABOVE the card. The
     * progress line never sits on the story any more (Ajay, 2026-12-08).
     */
    private const val MIN_TOP_GAP_DP = 10

    /**
     * Usual gap status bar -> card: line and card sit 1% of the screen lower than with the
     * smallest gap (Ajay, 2026-12-27). Phones without that room keep what fits.
     */
    private const val TOP_GAP_DP = 19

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
        val minGap = dp(MIN_TOP_GAP_DP)
        val captionArea = dp(CAPTION_AREA_DP)
        val top: Int
        val captionInside: Boolean
        when {
            h + minGap + captionArea <= avail -> {
                top = statusTop + minOf(dp(TOP_GAP_DP), avail - h - captionArea)
                captionInside = false
            }
            h + minGap <= avail -> {
                // Instagram (sir's screenshot, 2026-12-09): the card is centred between
                // the status bar and the navigation bar, a small black band above and
                // below; it never sits down on the navigation bar. Leftover here is
                // under CAPTION_AREA_DP + MIN_TOP_GAP_DP, so each band stays small.
                top = statusTop + maxOf(minGap, (avail - h) / 2)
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

    /**
     * Caption pages (Post, Story, Clip/Video; Ajay 2026-12-11): the caption box grows down to
     * just above the Upload button ([gapDp] above it), on every phone. PR 93 tried this with a
     * 0dp (match-constraint) box, but inside the packed vertical chain ConstraintLayout keeps
     * a 0dp item at its wrap size, so the box never grew on device. Now the height is set in
     * px from the real positions (Upload top - box top - gap) after every layout pass, never
     * below [minDp] (the old 88dp box).
     */
    fun growCaptionBox(box: android.view.View?, upload: android.view.View?, minDp: Int = 88, gapDp: Int = 10) {
        box ?: return
        upload ?: return
        val d = box.resources.displayMetrics.uiDensity
        val minPx = (minDp * d).toInt()
        val gapPx = (gapDp * d).toInt()
        fun fit() {
            if (box.height == 0 || upload.top == 0) return
            val want = maxOf(minPx, upload.top - gapPx - box.top)
            val lp = box.layoutParams ?: return
            if (lp.height != want) {
                lp.height = want
                box.layoutParams = lp
            }
        }
        if (box.getTag(R.id.tag_caption_box_fit) != true) {
            box.setTag(R.id.tag_caption_box_fit, true)
            // Upload or the card moving (card resized, insets) re-fits the box.
            (box.parent as? android.view.View)?.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                box.post { fit() }
            }
        }
        box.post { fit() }
    }
}
