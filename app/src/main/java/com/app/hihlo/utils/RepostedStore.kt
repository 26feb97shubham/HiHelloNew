package com.app.hihlo.utils

import android.content.Context
import com.app.hihlo.model.get_profile.Data
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * What you reposted, as full items, for the Reposts page (Settings drawer > Reposts, Ajay
 * 2026-12-17). toggle-repost is live, but the backend has NO "my reposts" list API yet, so
 * every repost made in this app (Home, opened posts, Saved / Reposts pages, Clips, My
 * Thoughts) also keeps a copy of the item here, on this phone, per logged-in user, newest
 * first. Undo removes it. Clips carry savedKind "clip" (Clip and post ids can be the same).
 * When the list API exists, read the Reposts page from it instead.
 */
object RepostedStore {
    private const val PREFS = "reposted_items"
    private val gson = Gson()

    private fun key(context: Context): String {
        val me = Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload?.userId
        return "list_${me ?: 0}"
    }

    private fun Data.isClip() = savedKind == SavedStore.KIND_CLIP

    fun list(context: Context): MutableList<Data> {
        val json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key(context), null)
            ?: return mutableListOf()
        return try {
            gson.fromJson<MutableList<Data>>(json, object : TypeToken<MutableList<Data>>() {}.type)
                ?.filter { it.id != null }?.toMutableList() ?: mutableListOf()
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    private fun write(context: Context, items: List<Data>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(key(context), gson.toJson(items)).apply()
    }

    /**
     * A repost ([reposted] true: [item] goes to the top) or an undo (removed). [clip] says
     * which kind [id] is. [item] may be null on undo.
     */
    fun set(context: Context, id: Int?, clip: Boolean, reposted: Boolean, item: (() -> Data?)? = null) {
        id ?: return
        val items = list(context)
        items.removeAll { it.id == id && it.isClip() == clip }
        if (reposted) {
            val copy = item?.invoke() ?: return write(context, items)
            copy.isReposted = 1
            copy.savedKind = if (clip) SavedStore.KIND_CLIP else null
            items.add(0, copy)
        }
        write(context, items)
    }

    /** Writes the whole list back (the Reposts page keeps new like / comment numbers on it). */
    fun replaceAll(context: Context, items: List<Data>) = write(context, items)

    fun remove(context: Context, id: Int?, clip: Boolean) = set(context, id, clip, false)
}
