package com.app.hihlo.utils

/**
 * Where the 9:16 story card sits. Shared by the story viewer (PlayStatusActivity
 * storyFrame) and the story editor (ImageVideoConverter mediaContainer), so a story
 * is in the same place while adding it and while watching it.
 *
 * Top: TOP_GAP_DP under the status bar / camera cutout.
 * Bottom: BOTTOM_GAP_DP above the navigation bar (its inset is added at runtime), which
 * leaves room for the emoji row so it never sits on the phone's back/home buttons.
 * The card keeps 9:16 and shrinks to the height that is left, so on short phones it
 * gets narrower instead of being cut.
 */
object StoryCardLayout {
    const val TOP_GAP_DP = 14
    const val BOTTOM_GAP_DP = 76
}
