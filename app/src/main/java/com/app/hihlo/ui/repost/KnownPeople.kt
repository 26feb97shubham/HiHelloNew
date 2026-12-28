package com.app.hihlo.ui.repost

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.app.hihlo.model.home.response.Post
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.HomeNew.FeedSources
import com.app.hihlo.network_call.RetrofitBuilder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Blue tick and online state of people seen as the author of a feed post, or asked from their
 * profile. The server's repostDetail has neither, so a repost header asks here for the person who
 * reposted. The ticks are kept on the phone, the online states only until the app closes.
 */
object KnownPeople {
    private const val PREFS = "known_people"
    private const val KEY_VERIFIED = "verified"
    private const val TAG = "KnownPeople"
    private const val ASK_AGAIN_MS = 60_000L

    private var appContext: Context? = null
    private val ticks = HashSet<String>()
    private val status = HashMap<Int, String>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    /** Who waits for the answer of a profile that is being asked. */
    private val waiting = HashMap<Int, MutableList<() -> Unit>>()
    /** When a profile gave no answer, so a scrolling list does not ask it again and again. */
    private val failedAt = HashMap<Int, Long>()

    private fun prefs() = appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** At app start. */
    fun init(context: Context) {
        appContext = context.applicationContext
        prefs()?.getStringSet(KEY_VERIFIED, null)?.let(ticks::addAll)
    }

    /** Call before [posts] are shown. */
    fun learn(posts: List<Post>) {
        var changed = false
        for (post in posts) {
            val id = post.user_id ?: continue
            val author = post.creatorDetail ?: continue
            // Lists without the online state do not send the tick either: a 0 there says nothing.
            val known = author.user_live_status != FeedSources.LIVE_UNKNOWN
            if (author.is_creator == 1) changed = ticks.add(id.toString()) || changed
            else if (known) changed = ticks.remove(id.toString()) || changed
            if (known) status[id] = author.user_live_status
        }
        if (changed) saveTicks()
    }

    /** Asks the profile of [userId] for both; [onKnown] is called when they came. Main thread. */
    fun ask(userId: Int, onKnown: () -> Unit) {
        val context = appContext ?: return
        waiting[userId]?.let { it += onKnown; return }
        val failed = failedAt[userId]
        if (failed != null && SystemClock.elapsedRealtime() - failed < ASK_AGAIN_MS) return
        waiting[userId] = mutableListOf(onKnown)
        scope.launch {
            val user = try {
                val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload?.authToken
                withContext(Dispatchers.IO) {
                    RetrofitBuilder.apiService.getOtherUserProfile(token, userId.toString(), "1", "1")
                }.takeIf { it.status == 1 }?.payload?.userDetails
            } catch (e: Exception) {
                Log.i(TAG, "no online state for a repost", e)
                null
            }
            val answer = user?.user_live_status?.takeIf { it.isNotBlank() }
            if (answer == null) failedAt[userId] = SystemClock.elapsedRealtime() else status[userId] = answer
            if (user?.isCreator == 1 && ticks.add(userId.toString())) saveTicks()
            val callers = waiting.remove(userId).orEmpty()
            if (user != null) callers.forEach { it() }
        }
    }

    private fun saveTicks() = prefs()?.edit()?.putStringSet(KEY_VERIFIED, ticks.toSet())?.apply()

    fun isVerified(context: Context, userId: Int?): Boolean {
        if (userId == null) return false
        if (userId.toString() in ticks) return true
        val me = Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload
        return me?.userId == userId && me.isCreator == 1
    }

    fun statusOf(userId: Int?): String? = userId?.let { status[it] }
}
