package com.app.hihlo.model.saved

import com.google.gson.JsonElement

/**
 * Save content APIs (Ajay 2026-12-19). Same body for both calls:
 *   POST save-content   {"targetType": "POST" | "REEL", "targetId": "240"}
 *   POST unsave-content {"targetType": "POST" | "REEL", "targetId": "240"}
 * targetType: "REEL" = Clip, "POST" = photo / video / Thought post (Ajay: Thought is POST too).
 * targetId is sent as a string, exactly like the backend's sample.
 */
data class SaveContentRequest(
    val targetType: String,
    val targetId: String,
)

/**
 * Answer of save-content / unsave-content / fetch-saved-content. The payload stays raw:
 * fetch-saved-content items use different field names for REEL and POST (see SaveApi).
 * Success = status 1, or error false / code 200 when status is missing.
 */
data class SaveContentResponse(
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
