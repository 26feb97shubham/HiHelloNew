package com.app.hihlo.ui.repost

import android.content.Context
import android.util.Log
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * POST toggle-repost (Ajay 2026-12-14): {"targetType": "POST" | "REEL", "targetId": id}.
 * One call both reposts and undoes a repost (the server flips the state).
 * Success / state come from ToggleRepostResponse (PR 149); the count is read from the
 * payload under repostsCount / reposts_count / repost_count / repostCount / totalReposts.
 * Missing values come back as null and the caller keeps its own (optimistic) value.
 * The callback runs on the main thread so the caller can roll its UI back on failure.
 */
object RepostApi {
    private const val TAG = "RepostApi"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    data class Result(
        val ok: Boolean,
        /** What the server says now (null = not in the response). */
        val reposted: Boolean? = null,
        val count: Int? = null,
        val message: String? = null,
    )

    /** [kind] is RepostSheet.KIND_POST or KIND_CLIP. [done] runs on the main thread. */
    fun toggle(context: Context, kind: String, id: Int, done: (Result) -> Unit) {
        val app = context.applicationContext
        val token = Preferences.getCustomModelPreference<LoginResponse>(app, LOGIN_DATA)
            ?.payload?.authToken?.takeIf { it.isNotBlank() }?.let { "Bearer $it" }
        if (token == null) {
            done(Result(ok = false, message = "Please log in again"))
            return
        }
        val type = if (kind == RepostSheet.KIND_CLIP) "REEL" else "POST"
        scope.launch {
            val result = try {
                val res = ApiRepository().toggleRepostApi(token, type, id)
                Log.d(TAG, "toggle-repost $type $id -> status=${res.status} message=${res.message} payload=${res.payload}")
                if (!res.isSuccess()) {
                    Result(ok = false, message = res.message)
                } else {
                    Result(
                        ok = true,
                        reposted = res.isReposted(),
                        count = countOf(res.payload),
                        message = res.message
                    )
                }
            } catch (e: retrofit2.HttpException) {
                val body = try { e.response()?.errorBody()?.string() } catch (ignored: Exception) { null }
                Log.e(TAG, "toggle-repost $type $id HTTP ${e.code()}: $body")
                Result(ok = false)
            } catch (e: Exception) {
                Log.e(TAG, "toggle-repost $type $id failed", e)
                Result(ok = false)
            }
            withContext(Dispatchers.Main) { done(result) }
        }
    }

    /** Repost count from the payload (top level or one object down), if the server sends it. */
    private fun countOf(payload: JsonElement?): Int? {
        val root = payload?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        val places = listOf(root) + root.entrySet().mapNotNull { (_, v) ->
            v.takeIf { it.isJsonObject }?.asJsonObject
        }
        for (o in places) {
            COUNT_KEYS.firstNotNullOfOrNull { o.prim(it)?.let(::int) }?.let { return it.coerceAtLeast(0) }
        }
        return null
    }

    private val COUNT_KEYS = listOf("repostsCount", "reposts_count", "repost_count", "repostCount", "totalReposts", "total_reposts")

    private fun JsonObject.prim(key: String): JsonElement? =
        get(key)?.takeIf { it.isJsonPrimitive }

    private fun int(e: JsonElement): Int? = runCatching {
        val p = e.asJsonPrimitive
        if (p.isNumber) p.asInt else p.asString.trim().toIntOrNull()
    }.getOrNull()
}
