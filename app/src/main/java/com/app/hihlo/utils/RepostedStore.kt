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

    // ── Server list (GET profile "reposts", Ajay 2026-12-19) ─────────────────────────────

    /** One page of my reposts from GET profile. [totalPages] null = not sent. */
    data class ServerPage(val items: List<Data>, val totalPages: Int?, val page: Int? = null)

    /** Reads payload.reposts of my own profile: the original item, marked reposted by me. */
    fun parse(json: com.google.gson.JsonElement?): ServerPage? {
        val root = json?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        val arr = root.get("data")?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
        val pg = root.get("pagination")?.takeIf { it.isJsonObject }?.asJsonObject
        val pages = pg?.get("total_pages")?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asInt }.getOrNull() }
        val current = pg?.get("current_page")?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asInt }.getOrNull() }
        val items = arr.mapNotNull { el ->
            val o = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            val orig = o.get("originalContent")?.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            val type = o.get("target_type")?.takeIf { it.isJsonPrimitive }?.asString?.uppercase()
            val d = try { gson.fromJson(orig, Data::class.java) } catch (e: Exception) { null } ?: return@mapNotNull null
            if (d.id == null) return@mapNotNull null
            val count = listOf("repostCount", "repost_count").firstNotNullOfOrNull { k ->
                o.get(k)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asInt }.getOrNull() }
            }
            d.copy(
                // Clips carry creator_id only.
                user_id = d.user_id ?: d.creator_id,
                creator_id = d.creator_id ?: d.user_id,
            ).also {
                // It is in MY reposts list, so it is reposted by me (originalContent.isRepost
                // can say 0 here).
                it.isReposted = 1
                if (count != null) it.repostsCount = count
                it.savedKind = if (type == "REEL") SavedStore.KIND_CLIP else null
            }
        }
        return ServerPage(items, pages, current)
    }

    /**
     * Server reposts (pages 1..n, newest first) become this copy. [complete] = every page was
     * read: reposts the server no longer has are dropped; otherwise the rest of this copy stays
     * after them. Returns the new list.
     */
    fun mergeFromServer(context: Context, serverItems: List<Data>, complete: Boolean): List<Data> {
        fun k(d: Data) = "${d.id}:${d.isClip()}"
        val old = list(context)
        val merged = serverItems.toMutableList()
        if (!complete) {
            val seen = merged.map(::k).toHashSet()
            old.filterTo(merged) { k(it) !in seen }
        }
        write(context, merged)
        // Lists that don't send isRepost (e.g. the Clips feed) read RepostStore: mark the
        // server's reposts there too, so the repost icon is right on a new phone.
        val rs = com.app.hihlo.ui.repost.RepostStore
        serverItems.forEach { d ->
            val id = d.id ?: return@forEach
            val kind = if (d.isClip()) com.app.hihlo.ui.repost.RepostSheet.KIND_CLIP else com.app.hihlo.ui.repost.RepostSheet.KIND_POST
            val key = rs.key(kind, id)
            if (!rs.isReposted(context, key)) rs.save(context, key, "")
        }
        if (merged.map(::k) != old.map(::k)) listeners.toList().forEach { it() }
        return merged
    }

    /** Open Reposts grids / pages: told when the server list changed this copy (main thread). */
    private val listeners = LinkedHashSet<() -> Unit>()
    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }

    /**
     * Reads every page of my reposts from GET profile (at most [maxPages]) into this copy.
     * Returns the new list, or null when page 1 could not be read.
     */
    suspend fun syncFromProfile(context: Context, maxPages: Int = 10): List<Data>? {
        val app = context.applicationContext
        val token = Preferences.getCustomModelPreference<LoginResponse>(app, LOGIN_DATA)
            ?.payload?.authToken?.takeIf { it.isNotBlank() }?.let { "Bearer $it" } ?: return null
        val all = ArrayList<Data>()
        val seen = HashSet<String>()
        var page = 1
        var complete = false
        while (page <= maxPages) {
            val res = try {
                com.app.hihlo.network_call.repository.ApiRepository().getProfileApi(token, page.toString(), "10")
            } catch (e: Exception) {
                android.util.Log.e("RepostedStore", "profile reposts page $page failed", e)
                null
            }
            val p = res?.takeIf { it.status == 1 }?.payload?.let { parse(it.reposts) } ?: break
            p.items.forEach { if (seen.add("${it.id}:${it.isClip()}")) all.add(it) }
            if (p.items.isEmpty() || (p.totalPages ?: 1) <= page) { complete = true; break }
            page++
        }
        if (page == 1 && !complete && all.isEmpty()) return null
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
            mergeFromServer(app, all, complete)
        }
    }
}
