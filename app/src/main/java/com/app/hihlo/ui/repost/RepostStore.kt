package com.app.hihlo.ui.repost

import android.content.Context

/**
 * Reposts made on this phone, keyed "post_<id>" or "clip_<id>". Since 2026-12-14 the
 * repost goes to the server (POST toggle-repost, [RepostApi]); this store is the
 * fallback for feeds that don't return isReposted yet, so the icon stays pink after a
 * reload. When a feed item DOES carry isReposted, the server wins and this store follows.
 */
object RepostStore {
    private const val PREFS = "reposts_local"

    fun key(kind: String, id: Int) = "${kind}_$id"

    fun isReposted(context: Context, key: String): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(key)

    fun caption(context: Context, key: String): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key, null).orEmpty()

    fun save(context: Context, key: String, caption: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key, caption).apply()
    }

    /**
     * Repost / undo done in THIS app session (also rolled back / corrected by the
     * toggle-repost answer). It beats a feed item that was loaded before the tap, e.g. a
     * Home post still holding the old isReposted after it was reposted on the Clip screen.
     */
    private val recent = HashMap<String, Boolean>()

    /** A repost / undo from this phone: remembered for the session and on disk. */
    fun set(context: Context, key: String, reposted: Boolean) {
        recent[key] = reposted
        if (reposted) {
            if (!isReposted(context, key)) save(context, key, "")
        } else {
            remove(context, key)
        }
    }

    /**
     * Is [key] reposted? This session's own tap wins, then the feed's isReposted
     * ([server], null = feed doesn't send it; the disk copy then follows it), then disk.
     */
    fun resolve(context: Context, key: String, server: Int?): Boolean {
        recent[key]?.let { return it }
        if (server != null) {
            val r = server == 1
            if (r != isReposted(context, key)) {
                if (r) save(context, key, "") else remove(context, key)
            }
            return r
        }
        return isReposted(context, key)
    }

    fun remove(context: Context, key: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(key).apply()
    }
}
