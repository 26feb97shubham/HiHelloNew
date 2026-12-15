package com.app.hihlo.model.comments_off

import com.google.gson.JsonElement

/**
 * Turn commenting off / on for one of your own posts or clips (Ajay 2026-12-15). LIVE:
 *   POST toggle-comment-status
 *   {"targetType": "POST" | "REEL", "targetId": 287, "isCommentEnabled": 0 | 1}
 * Reply payload echoes the same three fields. Posts and reels in home, profile, posts and
 * reels responses carry is_comment_enabled (see CommentEnabledAdapter).
 */
data class CommentSettingRequest(
    val targetType: String,
    val targetId: Int,
    val isCommentEnabled: Int,
)

data class CommentSettingResponse(
    val code: Int? = null,
    val error: Boolean? = null,
    val message: String? = null,
    val payload: JsonElement? = null,
    val status: Int? = null,
) {
    fun isSuccess(): Boolean = when {
        status != null -> status == 1
        error != null -> !error
        else -> code == 200
    }
}
