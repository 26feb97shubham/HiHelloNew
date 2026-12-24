package com.app.hihlo.utils

import android.content.Context
import android.util.Log
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import kotlinx.coroutines.CancellationException

/**
 * Who I follow, for people the server sends without a follow state: the reposter of a Home post
 * (repostDetail has only id, name and picture). Read from followings-list. Main thread only.
 */
object FollowedPeople {
    private const val TAG = "FollowedPeople"
    private const val RELOAD_AFTER_MS = 20_000L

    private var myId: Int? = null
    private var following: Set<Int>? = null
    /** Follow / unfollow taps, newer than the list. */
    private val changed = HashMap<Int, Boolean>()
    private var loadedAt = 0L
    private var isLoading = false

    /** Null until the list is read: show no Follow button then, it could be wrong. */
    fun isFollowing(userId: Int): Boolean? = changed[userId] ?: following?.contains(userId)

    fun set(userId: Int, isFollowing: Boolean) {
        changed[userId] = isFollowing
    }

    /** True when the list was read now. */
    suspend fun load(context: Context): Boolean {
        val me = Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload ?: return false
        if (me.userId != myId) {
            myId = me.userId
            following = null
            loadedAt = 0L
            changed.clear()
        }
        val now = System.currentTimeMillis()
        if (isLoading || (following != null && now - loadedAt in 0 until RELOAD_AFTER_MS)) return false
        isLoading = true
        val before = changed.toMap()
        try {
            val answer = ApiRepository().getFollowingListApi("Bearer ${me.authToken}", self = "true", other = "", otherUserId = "")
            // 404 = I follow nobody yet.
            if (answer.status != 1 && answer.code != 404) return false
            if (me.userId != myId) return false
            following = answer.payload.followingList
                .filterNot { PrivateAccount.isRequested(it.follow_status) }
                .map { it.following_id }.toSet()
            // Keep only what was tapped while the list was on its way.
            before.forEach { (id, value) -> if (changed[id] == value) changed.remove(id) }
            loadedAt = now
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "following list not read", e)
            return false
        } finally {
            isLoading = false
        }
    }
}
