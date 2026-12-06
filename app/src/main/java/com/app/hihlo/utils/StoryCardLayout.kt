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
 * BOTTOM_GAP_DP = the emoji row under the card (8dp gap + 52dp row) + 2dp. Bigger
 * gaps here make the card narrower (side margins) on most phones, so keep them small.
 */
object StoryCardLayout {
    const val TOP_GAP_DP = 6
    const val BOTTOM_GAP_DP = 62
}
