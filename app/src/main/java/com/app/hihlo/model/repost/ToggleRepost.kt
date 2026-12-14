package com.app.hihlo.model.repost

import com.google.gson.JsonElement
import com.google.gson.JsonObject

/**
 * POST toggle-repost (Ajay 2026-12-14), raw JSON body:
 *   targetType = "REEL" (Clip) or "POST" (photo / video / Thought post)
 *   targetId   = id of that reel / post
 * Same call reposts and undoes a repost (the server flips it).
 */
data class ToggleRepostRequest(
    val targetType: String,
    val targetId: Int,
)

/**
 * Response shape isn't confirmed yet, so the payload stays raw and [isReposted] looks for the
 * usual names. Success = status 1, or error false / code 200 when status is missing.
 */
data class ToggleRepostResponse(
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

    /** true / false when the server says whether it is now reposted; null when it doesn't. */
    fun isReposted(): Boolean? {
        val root = payload?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        fun read(o: JsonObject): Boolean? {
            for (k in listOf("isReposted", "is_reposted", "reposted", "repost", "isRepost", "is_repost")) {
                val p = o.get(k)?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive ?: continue
                return when {
                    p.isBoolean -> p.asBoolean
                    p.isNumber -> p.asInt == 1
                    else -> p.asString.trim().let { it.equals("true", true) || it == "1" }
                }
            }
            val action = o.get("action")?.takeIf { it.isJsonPrimitive }?.asString?.lowercase()
            return when {
                action == null -> null
                action.contains("un") || action.contains("remove") || action.contains("delete") -> false
                action.contains("repost") || action.contains("add") -> true
                else -> null
            }
        }
        return read(root) ?: root.entrySet().firstNotNullOfOrNull { (_, v) ->
            v.takeIf { it.isJsonObject }?.asJsonObject?.let(::read)
        }
    }
}
