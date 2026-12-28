package com.app.hihlo.utils

import android.content.Context
import com.app.hihlo.model.get_profile.Data
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * What you reposted, as full items, for the Reposts page (Settings drawer > Reposts) and the
 * own profile Reposts tab. The server list is GET my-reposts (Ajay 2026-12-20, [fetchPage] /
 * [syncFromServer]); this copy on the phone (per logged-in user, newest first) shows at once
 * and is replaced by the server list. Every repost made in this app also lands here right away
 * (RepostSheet), undo removes it. Clips carry savedKind "clip" (Clip and post ids can be the same).
 */
object RepostedStore {
    private const val PREFS = "reposted_items"
    private val gson = Gson()

    private fun key(context: Context): String {
        val me = Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload?.userId
        return "list_${me ?: 0}"
    }

    private fun Data.isClip() = savedKind == SavedStore.KIND_CLIP

    /** Without isSaved: a repost list is not where that is known (see SaveApi.toItem). */
    fun list(context: Context): MutableList<Data> {
        val json = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key(context), null)
            ?: return mutableListOf()
        return try {
            gson.fromJson<MutableList<Data>>(json, object : TypeToken<MutableList<Data>>() {}.type)
                ?.filter { it.id != null }?.onEach { it.isSaved = null }?.toMutableList() ?: mutableListOf()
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
    data class ServerPage(val items: List<Data>, val totalPages: Int?, val page: Int? = null, val total: Int? = null)

    /**
     * Reads payload.reposts of GET profile / GET profile-detail/{id}: {data: [{repost_id,
     * target_type, target_id, reposted_at, reposted_by, originalContent}], pagination}.
     * [mine] = my own reposts: each item is marked reposted by me. Someone else's reposts
     * (profile-detail, Ajay 2026-12-20): only what I reposted too, from my own list.
     */
    fun parse(json: com.google.gson.JsonElement?, mine: Boolean = true): ServerPage? {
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
                // can say 0 here). Someone else's list: see RepostStore.markItems below.
                if (mine) it.isReposted = 1
                if (count != null) it.repostsCount = count
                // Not reliable in repost lists (see SaveApi.toItem): SavedStore answers.
                it.isSaved = null
                it.savedKind = if (type == "REEL") SavedStore.KIND_CLIP else null
            }
        }
        if (!mine) com.app.hihlo.ui.repost.RepostStore.markItems(items, othersReposts = true)
        val total = pg?.get("total")?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asInt }.getOrNull() }
        return ServerPage(items, pages, current, total)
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
        // The check on every Repost icon comes from RepostStore: same list there.
        com.app.hihlo.ui.repost.RepostStore.replaceAll(context, serverItems, complete)
        if (merged.map(::k) != old.map(::k)) listeners.toList().forEach { it() }
        return merged
    }

    /** Open Reposts grids / pages: told when the server list changed this copy (main thread). */
    private val listeners = LinkedHashSet<() -> Unit>()
    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }

    // ── GET my-reposts (Ajay 2026-12-20) ─────────────────────────────────────────────────

    const val PAGE_SIZE = 10
    private const val SYNC_PAGE_SIZE = 20

    private fun bearer(context: Context): String? =
        Preferences.getCustomModelPreference<LoginResponse>(context.applicationContext, LOGIN_DATA)
            ?.payload?.authToken?.takeIf { it.isNotBlank() }?.let { "Bearer $it" }

    /**
     * One page of my reposts (page starts at 1), newest first. [status]: All, Posts, Clips or
     * Thoughts (the same chips as Saved). Null = failed (keep what is shown).
     */
    suspend fun fetchPage(context: Context, page: Int, limit: Int = PAGE_SIZE, status: String = "All"): SaveApi.Page? {
        val token = bearer(context) ?: return null
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val res = com.app.hihlo.network_call.repository.ApiRepository().fetchMyRepostsApi(token, page, limit, status)
                if (!res.isSuccess()) {
                    android.util.Log.e("RepostedStore", "my-reposts $status page $page: ${res.message}")
                    return@withContext null
                }
                SaveApi.parsePage(res.payload, "reposts", limit, repost = true).also {
                    android.util.Log.d("RepostedStore", "my-reposts $status page $page -> ${it.items.size} items, hasNext=${it.hasNext}, total=${it.total}")
                }
            } catch (e: Exception) {
                android.util.Log.e("RepostedStore", "my-reposts $status page $page failed", e)
                null
            }
        }
    }

    private var syncedUser: String? = null

    /** Once per app start and account (Home opens). True = my list was read. */
    suspend fun syncOnce(context: Context): Boolean {
        val user = key(context)
        if (syncedUser == user) return false
        syncedUser = user
        val read = syncFromServer(context) != null
        if (!read) syncedUser = null // offline: again next time Home opens
        return read
    }

    @Volatile private var syncing = false
    private var lastSync = 0L

    /**
     * Reads every page of my reposts (my-reposts, status All, at most [maxPages]) into this
     * copy; listeners (profile Reposts grid) are told when it changed. When my-reposts can't be
     * read, falls back to the reposts block of GET profile. Returns the new list, or null when
     * nothing could be read. [minGapMs]: skip when the last sync is newer than that.
     */
    suspend fun syncFromServer(context: Context, maxPages: Int = 25, minGapMs: Long = 0L): List<Data>? {
        val app = context.applicationContext
        val now = android.os.SystemClock.elapsedRealtime()
        if (syncing || (minGapMs > 0 && lastSync != 0L && now - lastSync < minGapMs)) return null
        syncing = true
        try {
            val all = ArrayList<Data>()
            val seen = HashSet<String>()
            var page = 1
            var complete = false
            var failed = false
            while (page <= maxPages) {
                val p = fetchPage(app, page, SYNC_PAGE_SIZE)
                if (p == null) { failed = page == 1; break }
                p.items.forEach { if (seen.add("${it.id}:${it.isClip()}")) all.add(it) }
                if (!p.hasNext || p.items.isEmpty()) { complete = true; break }
                page++
            }
            if (failed) return syncFromProfile(app)
            lastSync = android.os.SystemClock.elapsedRealtime()
            return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                mergeFromServer(app, all, complete)
            }
        } finally {
            syncing = false
        }
    }

    /**
     * Fallback (my-reposts not answering): every page of my reposts from GET profile (at most
     * [maxPages]) into this copy. Returns the new list, or null when page 1 could not be read.
     */
    private suspend fun syncFromProfile(context: Context, maxPages: Int = 10): List<Data>? {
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
