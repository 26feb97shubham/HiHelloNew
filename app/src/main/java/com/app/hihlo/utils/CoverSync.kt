package com.app.hihlo.utils

import android.content.Context
import android.util.Log
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.model.edit_profile.request.UpdateCoverRequest
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.upload.UploaderFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Collections

/**
 * Sends your cover to the server so OTHER people see it on your profile (Ajay, 2026-12-11:
 * "dusre ki profile kholta hun to uski cover page show nahi ho rahi").
 *
 * Until now the cover lived only on the phone (CoverStore), so nobody else could ever see it.
 * Flow: the cropped cover file is uploaded to the app's normal media storage (S3 / Bunny via
 * UploaderFactory, same as posts) -> its URL + ratio go to POST update-cover-photo.
 * It is NOT a post: nothing appears in the feed or the grid.
 * Others' profiles already read cover_image / cover_ratio from profile-detail (UserDetailsX)
 * and Search reads them from the creators list.
 *
 * If the endpoint is missing or fails, the cover stays on the phone as before and is tried
 * again the next time your profile opens (once per app run per file).
 */
object CoverSync {
    private const val TAG = "CoverSync"
    private const val PREFS = "profile_cover"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Cover files already tried in this app run (sent or failed), so we never loop. */
    private val tried = Collections.synchronizedSet(HashSet<String>())

    /** Path of the local cover file whose upload the server accepted. */
    private fun syncedPath(ctx: Context, userId: String): String? =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("synced_path_$userId", null)

    /**
     * Uploads [cover] unless that exact file was already accepted by the server
     * or already tried in this app run.
     */
    fun syncIfNeeded(context: Context, userId: String, cover: CoverStore.Cover) {
        if (userId.isBlank()) return
        val ctx = context.applicationContext
        val path = cover.file.path
        if (syncedPath(ctx, userId) == path) return
        if (!tried.add(path)) return
        val payload = Preferences.getCustomModelPreference<LoginResponse>(ctx, LOGIN_DATA)?.payload
        val token = payload?.authToken?.takeIf { it.isNotBlank() } ?: return
        val ratio = coverRatioString(cover)
        try {
            UploaderFactory.create(ctx).upload(
                file = cover.file,
                assetType = "I",
                uploadType = "post",
                onProgress = {},
                onSuccess = { url -> sendToServer(ctx, userId, path, token, url, ratio) },
                onError = { e -> Log.e(TAG, "Cover file upload failed", e) },
            )
        } catch (e: Exception) {
            Log.e(TAG, "Cover file upload failed", e)
        }
    }

    private fun sendToServer(
        ctx: Context, userId: String, path: String, token: String, url: String, ratio: String,
    ) {
        if (url.isBlank()) return
        scope.launch {
            try {
                val res = RetrofitBuilder.apiService.updateCoverPhoto(
                    "Bearer $token",
                    UpdateCoverRequest(cover_image = url, cover_ratio = ratio),
                )
                if (!res.error) {
                    ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                        .putString("synced_path_$userId", path)
                        .putString("synced_url_$userId", url)
                        .apply()
                    Log.d(TAG, "Cover saved on server: $url ($ratio)")
                } else {
                    Log.e(TAG, "update-cover-photo refused: ${res.message}")
                }
            } catch (e: Exception) {
                // Most likely the backend hasn't added update-cover-photo yet (404).
                Log.e(TAG, "update-cover-photo failed", e)
            }
        }
    }

    /** "width:height" of the cover, e.g. "1080:1440"; the profile parses it as height / width. */
    private fun coverRatioString(cover: CoverStore.Cover): String {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(cover.file.absolutePath, o)
        return if (o.outWidth > 0 && o.outHeight > 0) "${o.outWidth}:${o.outHeight}"
        else "1000:${(cover.ratio * 1000).toInt().coerceAtLeast(1)}"
    }
}
