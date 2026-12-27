package com.app.hihlo.ui.repost

import android.content.Context
import com.app.hihlo.model.home.response.Post
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.HomeNew.FeedSources

/**
 * Blue tick and online state of people seen as the author of a feed post. The server's
 * repostDetail has neither, so a repost header asks here for the person who reposted. The ticks
 * are kept on the phone, the online states only until the app closes.
 */
object KnownPeople {
    private const val PREFS = "known_people"
    private const val KEY_VERIFIED = "verified"

    private var appContext: Context? = null
    private val ticks = HashSet<String>()
    private val status = HashMap<Int, String>()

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
        if (changed) prefs()?.edit()?.putStringSet(KEY_VERIFIED, ticks.toSet())?.apply()
    }

    fun isVerified(context: Context, userId: Int?): Boolean {
        if (userId == null) return false
        if (userId.toString() in ticks) return true
        val me = Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload
        return me?.userId == userId && me.isCreator == 1
    }

    fun statusOf(userId: Int?): String? = userId?.let { status[it] }
}
