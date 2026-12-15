package com.app.hihlo.model.common_response

data class CommonResponse(
    val code: Int,
    val error: Boolean,
    val message: String,
    val status: Int,
    /** Raw payload, when the call sends one (add-post / post-reels: the new item, used for its id). */
    val payload: com.google.gson.JsonElement? = null
)
