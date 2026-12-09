package com.app.hihlo.ui.repost

import android.content.Context

/**
 * Reposts made on this phone. The backend has no repost API yet (2026-12-09), so the
 * Repost sheet keeps what you reposted (and your caption) here, keyed "post_<id>" or
 * "clip_<id>", so the icon stays pink and the count stays +1 after a reload.
 * When the API exists, send the repost there and read isReposted / repostsCount back.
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

    fun remove(context: Context, key: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(key).apply()
    }
}
