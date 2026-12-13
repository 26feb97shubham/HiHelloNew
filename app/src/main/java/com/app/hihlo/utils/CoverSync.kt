package com.app.hihlo.utils

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.Collections

/**
 * Sends your cover to the server so OTHER people see it on your profile (Ajay, 2026-12-11).
 *
 * 2026-12-13 (Ajay): the backend API is live:
 *   POST update-cover-photo, Authorization: Bearer <token>, multipart form-data
 *     coverPhoto = the cropped photo file
 *     coverRatio = "w:h" of the crop ("1:1", "3:4" or "5:7")
 * The old workaround (cover posted as a hidden photo post + set-cover-photo) is gone, so the
 * cover can never turn into a post. A hidden cover post left by that old route is deleted once
 * the new API has saved the cover.
 *
 * Your own profile shows the phone copy (CoverStore) at once; this upload runs in the
 * background, once per cover file. A failure is retried the next time your profile opens
 * (at most once a minute).
 */
object CoverSync {
    private const val TAG = "CoverSync"
    private const val PREFS = "profile_cover"
    private const val RETRY_GAP_MS = 60_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Cover files being uploaded right now, so one file is never sent twice at once. */
    private val inFlight = Collections.synchronizedSet(HashSet<String>())
    /** Last failed attempt per cover file, so a failing upload doesn't loop. */
    private val lastFailure = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun syncIfNeeded(context: Context, userId: String, cover: CoverStore.Cover) {
        if (userId.isBlank()) return
        val ctx = context.applicationContext
        val path = cover.file.path
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(syncedKey(userId), null) == path) return
        val failedAt = lastFailure[path]
        if (failedAt != null && System.currentTimeMillis() - failedAt < RETRY_GAP_MS) return
        val token = Preferences.getCustomModelPreference<LoginResponse>(ctx, LOGIN_DATA)
            ?.payload?.authToken?.takeIf { it.isNotBlank() }?.let { "Bearer $it" } ?: return
        if (!inFlight.add(path)) return
        scope.launch {
            try {
                if (upload(ctx, userId, cover.file, token)) lastFailure.remove(path)
                else lastFailure[path] = System.currentTimeMillis()
            } catch (e: Exception) {
                Log.e(TAG, "Cover upload failed", e)
                lastFailure[path] = System.currentTimeMillis()
            } finally {
                inFlight.remove(path)
            }
        }
    }

    private fun syncedKey(userId: String) = "cover_post_path_$userId"

    /** true = the server saved the cover. */
    private suspend fun upload(ctx: Context, userId: String, file: File, token: String): Boolean {
        if (!file.exists()) return false
        val repo = ApiRepository()
        val res = try {
            repo.updateCoverPhotoApi(token, file, ratioString(file))
        } catch (e: retrofit2.HttpException) {
            val body = try { e.response()?.errorBody()?.string() } catch (ignored: Exception) { null }
            Log.e(TAG, "update-cover-photo HTTP ${e.code()}: $body")
            return false
        }
        if (!res.isSuccess()) {
            Log.e(TAG, "update-cover-photo refused: ${res.message}")
            return false
        }
        Log.d(TAG, "Cover saved with update-cover-photo: ${res.payload?.cover_image} ${res.payload?.cover_ratio}")
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val oldCoverPostId = prefs.getString("cover_post_id_$userId", null)
        prefs.edit()
            .putString(syncedKey(userId), file.path)
            .remove("cover_post_id_$userId")
            .apply()
        // Hidden cover post from the old route: no longer needed, and it must never show as a post.
        if (!oldCoverPostId.isNullOrBlank()) {
            try {
                repo.deletePostApi(token, oldCoverPostId)
            } catch (e: Exception) {
                Log.e(TAG, "Deleting old cover post $oldCoverPostId failed", e)
            }
        }
        return true
    }

    /** "w:h" of the cropped cover, snapped to the cropper's ratios 1:1, 3:4, 5:7. */
    fun ratioString(file: File): String {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return "1:1"
        val hw = o.outHeight.toFloat() / o.outWidth
        return listOf("1:1" to 1f, "3:4" to 4f / 3f, "5:7" to 7f / 5f)
            .minByOrNull { kotlin.math.abs(it.second - hw) }!!.first
    }

    /**
     * height / width from the server's coverRatio. Accepts "3:4", "3/4", "3x4" (width:height)
     * or a plain number (width / height, e.g. "0.75"). null when missing or unreadable.
     */
    fun parseRatio(value: String?): Float? {
        val v = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val parts = v.split(':', '/', 'x', 'X').mapNotNull { it.trim().toFloatOrNull() }
        return when {
            parts.size == 2 && parts[0] > 0f && parts[1] > 0f -> parts[1] / parts[0]
            parts.size == 1 && parts[0] > 0f -> 1f / parts[0]
            else -> null
        }
    }
}

/** A post the server marks as the profile cover (set-cover-photo). Never shown as a post. */
object CoverPost {
    fun isCover(value: Any?): Boolean = when (value) {
        is Boolean -> value
        is Number -> value.toInt() == 1
        is String -> value.trim().let {
            it.equals("TRUE", true) || it == "1" || it.equals("Y", true) || it.equals("YES", true)
        }
        else -> false
    }
}
