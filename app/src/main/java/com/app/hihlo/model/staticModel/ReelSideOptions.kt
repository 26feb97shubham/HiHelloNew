package com.app.hihlo.model.staticModel

import com.app.hihlo.R

/**
 * Clip right rail, top to bottom, as in Ajay's reference (2026-12-09):
 * like, comment, repost (all with a count), then gift. Share sits top-right on its own.
 */
val reelSideOptionsList = listOf(
    R.drawable.ic_heart_outline_white,   // 0: Like
    R.drawable.ic_clip_comment,          // 1: Comment
    R.drawable.ic_clip_repost,           // 2: Repost (no API yet, shows 0)
    R.drawable.ic_clip_gift,             // 3: Gift
)

/** Rail row -> action code sent to ReelsFragment (codes stay 0 like, 1 comment, 2 gift). */
const val REEL_SIDE_ROW_LIKE = 0
const val REEL_SIDE_ROW_COMMENT = 1
const val REEL_SIDE_ROW_REPOST = 2
const val REEL_SIDE_ROW_GIFT = 3
const val REEL_SIDE_ACTION_GIFT = 2
