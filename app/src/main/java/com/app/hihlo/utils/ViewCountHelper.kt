package com.app.hihlo.utils

import android.content.Context
import android.util.Log
import com.app.hihlo.model.post_seen.request.PostSeenRequest
import com.app.hihlo.model.reel_seen.request.ReelSeenRequest
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object ViewCountHelper {
    private const val TAG = "ViewCountHelper"
    private const val PREFS_NAME = "hihlo_view_counts_pref"
    private const val KEY_SEEN_POSTS = "seen_posts_user_"
    private const val KEY_SEEN_REELS = "seen_reels_user_"

    // In-memory cache keyed by userId
    private var cachedUserId: Int? = null
    private val seenPostIds = HashSet<Int>()
    private val seenReelIds = HashSet<Int>()

    @Synchronized
    private fun ensureLoaded(context: Context, currentUserId: Int) {
        if (cachedUserId != currentUserId) {
            cachedUserId = currentUserId
            seenPostIds.clear()
            seenReelIds.clear()

            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val postsSet = prefs.getStringSet(KEY_SEEN_POSTS + currentUserId, null) ?: emptySet()
            val reelsSet = prefs.getStringSet(KEY_SEEN_REELS + currentUserId, null) ?: emptySet()

            for (idStr in postsSet) {
                idStr.toIntOrNull()?.let { seenPostIds.add(it) }
            }
            for (idStr in reelsSet) {
                idStr.toIntOrNull()?.let { seenReelIds.add(it) }
            }
        }
    }

    @Synchronized
    private fun persistSeenPosts(context: Context, currentUserId: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val set = seenPostIds.map { it.toString() }.toSet()
        prefs.edit().putStringSet(KEY_SEEN_POSTS + currentUserId, set).apply()
    }

    @Synchronized
    private fun persistSeenReels(context: Context, currentUserId: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val set = seenReelIds.map { it.toString() }.toSet()
        prefs.edit().putStringSet(KEY_SEEN_REELS + currentUserId, set).apply()
    }

    /**
     * Mark a post as seen.
     * Records view strictly 1 time per user profile.
     * If already viewed by this user, or if author is the current user, it skips immediately.
     */
    fun markPostSeen(context: Context?, postId: Int?, authorId: Int? = null) {
        if (postId == null || postId <= 0 || context == null) return
        val loginData = Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)
        val currentUserId = loginData?.payload?.userId ?: return
        val token = loginData.payload?.authToken ?: return

        // Do not record self-views by creator
        if (authorId != null && authorId == currentUserId) return

        synchronized(this) {
            ensureLoaded(context, currentUserId)
            if (seenPostIds.contains(postId)) {
                return // Already counted for this profile!
            }
            seenPostIds.add(postId)
            persistSeenPosts(context, currentUserId)
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val res = ApiRepository().postSeenApi("Bearer $token", PostSeenRequest(postId = postId))
                Log.d(TAG, "Post $postId seen recorded for user $currentUserId: ${res.message}")
            } catch (e: Exception) {
                Log.e(TAG, "Error recording post seen for $postId: ${e.message}")
            }
        }
    }

    /**
     * Mark a reel as seen.
     * Records view strictly 1 time per user profile.
     * If already viewed by this user, or if author is the current user, it skips immediately.
     */
    fun markReelSeen(context: Context?, reelId: Int?, creatorId: Int? = null) {
        if (reelId == null || reelId <= 0 || context == null) return
        val loginData = Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)
        val currentUserId = loginData?.payload?.userId ?: return
        val token = loginData.payload?.authToken ?: return

        // Do not record self-views by creator
        if (creatorId != null && creatorId == currentUserId) return

        synchronized(this) {
            ensureLoaded(context, currentUserId)
            if (seenReelIds.contains(reelId)) {
                return // Already counted for this profile!
            }
            seenReelIds.add(reelId)
            persistSeenReels(context, currentUserId)
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val res = ApiRepository().reelSeenApi("Bearer $token", ReelSeenRequest(reelId = reelId))
                Log.d(TAG, "Reel $reelId seen recorded for user $currentUserId: ${res.message}")
            } catch (e: Exception) {
                Log.e(TAG, "Error recording reel seen for $reelId: ${e.message}")
            }
        }
    }
}
