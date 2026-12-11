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
 * The server has no "upload cover" API. Its only cover API is set-cover-photo (post_id +
 * is_cover), the same one the old app used: the cover is a photo post marked is_cover = TRUE,
 * and profiles show that post's photo as the cover. So:
 *   1. the cropped cover is posted as a photo post (add-post, no caption),
 *   2. the new post is found in GET profile and marked as cover (set-cover-photo TRUE),
 *   3. the previous cover post is deleted, so old covers never turn into normal posts.
 * The app hides is_cover posts everywhere (CoverPost.isCover: profile grid, Home feed), so the
 * cover still never LOOKS like a post (Ajay rule 2026-12-08).
 *
 * Runs once per cover file. A failure is retried the next time your profile opens
 * (once per app run per file).
 */
object CoverSync {
    private const val TAG = "CoverSync"
    private const val PREFS = "profile_cover"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Cover files already tried in this app run (sent or failed), so we never loop. */
    private val tried = Collections.synchronizedSet(HashSet<String>())

    fun syncIfNeeded(context: Context, userId: String, cover: CoverStore.Cover) {
        if (userId.isBlank()) return
        val ctx = context.applicationContext
        val path = cover.file.path
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString("cover_post_path_$userId", null) == path) return
        if (!tried.add(path)) return
        val token = Preferences.getCustomModelPreference<LoginResponse>(ctx, LOGIN_DATA)
            ?.payload?.authToken?.takeIf { it.isNotBlank() }?.let { "Bearer $it" } ?: return
        scope.launch {
            try {
                sync(ctx, userId, cover.file, token)
            } catch (e: Exception) {
                Log.e(TAG, "Cover sync failed", e)
            }
        }
    }

    private suspend fun sync(ctx: Context, userId: String, file: File, token: String) {
        val repo = ApiRepository()
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val oldCoverPostId = prefs.getString("cover_post_id_$userId", null)

        // Photo posts that exist before the upload, so the new one can be told apart.
        val before = photoPostIds(repo, token)

        val thumb = ImageThumbnailUtils.createImageThumbnail(ctx, file) ?: file
        val added = repo.addPostApiMultiPart(token, "I", "", ratioCode(file), thumb, listOf(file))
        if (added.status != 1) {
            Log.e(TAG, "add-post for cover refused: ${added.message}")
            return
        }

        val newId = photoPostIds(repo, token).filter { it !in before }.maxOrNull()
        if (newId == null) {
            Log.e(TAG, "Cover post not found after upload")
            return
        }
        val set = repo.setRemoveCoverApi(token, newId.toString(), "TRUE")
        if (set.status != 1) {
            Log.e(TAG, "set-cover-photo refused: ${set.message}")
            return
        }
        prefs.edit()
            .putString("cover_post_path_$userId", file.path)
            .putString("cover_post_id_$userId", newId.toString())
            .apply()
        Log.d(TAG, "Cover saved on server as hidden post $newId")

        // The old cover post would otherwise show up as a normal post once it isn't the cover.
        if (!oldCoverPostId.isNullOrBlank() && oldCoverPostId != newId.toString()) {
            try {
                repo.deletePostApi(token, oldCoverPostId)
            } catch (e: Exception) {
                Log.e(TAG, "Deleting old cover post $oldCoverPostId failed", e)
            }
        }
    }

    /** Ids of your newest photo posts with no caption (first profile page). */
    private suspend fun photoPostIds(repo: ApiRepository, token: String): Set<Int> {
        val res = repo.getProfileApi(token, "1", "14")
        return res.payload.posts.data
            .filter { !it.asset_type.equals("V", true) && it.caption.isNullOrBlank() }
            .mapNotNull { it.id }
            .toSet()
    }

    private fun ratioCode(file: File): Int {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, o)
        return if (o.outWidth > 0 && o.outHeight > 0) PostRatio.closestTo(o.outWidth.toFloat() / o.outHeight)
        else PostRatio.PORTRAIT_3_4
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
