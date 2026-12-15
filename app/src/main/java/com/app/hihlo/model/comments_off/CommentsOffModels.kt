package com.app.hihlo.model.comments_off

import com.google.gson.JsonElement

/**
 * Turn commenting off / on for one of your own posts or clips (Ajay 2026-12-15).
 * Backend contract asked for (NOT live yet, see CommentsOff.API_READY):
 *   POST update-comment-setting
 *   {"targetType": "POST" | "REEL", "targetId": 123, "isCommentOff": 1 | 0}
 * Only the owner may call it. The feed / reels / profile / post-detail responses then
 * carry "isCommentOff": 0 | 1 on every post and reel.
 */
data class CommentSettingRequest(
    val targetType: String,
    val targetId: Int,
    val isCommentOff: Int,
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
