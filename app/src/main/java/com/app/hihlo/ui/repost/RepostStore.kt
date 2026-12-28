package com.app.hihlo.ui.repost

import android.content.Context
import com.app.hihlo.HiHloApplication
import com.app.hihlo.model.get_profile.Data
import com.app.hihlo.model.get_profile.Payload2
import com.app.hihlo.model.home.response.Post
import com.app.hihlo.model.reel.response.Reel
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.RepostedStore
import com.app.hihlo.utils.SavedStore
import java.util.concurrent.ConcurrentHashMap

/**
 * What the logged-in user reposted, keyed "post_<id>" or "clip_<id>": it decides whether a
 * Repost icon has the check (Ajay 2026-12-28: only for the person who reposted, everyone else
 * sees the plain arrows and the count).
 *
 * It follows the server's own list (GET my-reposts, [RepostedStore.syncFromServer]) and every
 * repost / undo in this app. The isRepost of the lists can't be used as it comes: on a feed
 * entry that somebody reposted it says 1 to everyone ("this entry is a repost"), and a profile
 * says 0 also for an item I did repost. So each list goes through [mark] once, when it is loaded.
 */
object RepostStore {
    /** "<user id>:<key>" -> caption. One phone can have several accounts. */
    private const val PREFS = "reposts_mine"
    /** Until 2026-12-28: one list for all accounts, with other people's reposts in it. */
    private const val OLD_PREFS = "reposts_local"

    fun key(kind: String, id: Int) = "${kind}_$id"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Read again with every loaded list, so another account never keeps this one's checks. */
    @Volatile private var me: Int? = null

    private fun me(context: Context): Int = me ?: readMe(context)

    @Synchronized
    private fun readMe(context: Context): Int {
        val id = Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload?.userId ?: 0
        if (id == me) return id
        recent.clear()
        me = id
        val p = prefs(context)
        if (!p.getBoolean("$id:ready", false)) {
            // First time for this account: start from its copy of the Reposts page.
            val e = p.edit().putBoolean("$id:ready", true)
            RepostedStore.list(context).forEach { d -> d.id?.let { e.putString("$id:${key(kindOf(d), it)}", "") } }
            e.apply()
            context.deleteSharedPreferences(OLD_PREFS)
        }
        return id
    }

    private fun kindOf(d: Data) =
        if (d.savedKind == SavedStore.KIND_CLIP) RepostSheet.KIND_CLIP else RepostSheet.KIND_POST

    fun isReposted(context: Context, key: String): Boolean = prefs(context).contains("${me(context)}:$key")

    fun caption(context: Context, key: String): String =
        prefs(context).getString("${me(context)}:$key", null).orEmpty()

    fun save(context: Context, key: String, caption: String) {
        prefs(context).edit().putString("${me(context)}:$key", caption).apply()
    }

    fun remove(context: Context, key: String) {
        prefs(context).edit().remove("${me(context)}:$key").apply()
    }

    /**
     * Repost / undo done in THIS app session (also rolled back / corrected by the
     * toggle-repost answer). It beats a list that was loaded before the tap, e.g. a
     * Home post still holding the old state after it was reposted on the Clip screen.
     */
    private val recent = ConcurrentHashMap<String, Boolean>()

    /** A repost / undo from this phone: remembered for the session and on disk. */
    fun set(context: Context, key: String, reposted: Boolean) {
        me(context)
        recent[key] = reposted
        if (reposted) {
            if (!isReposted(context, key)) save(context, key, "")
        } else {
            remove(context, key)
        }
    }

    /** Did I repost [key]? This session's own tap, then the item's marked state, then my list. */
    fun resolve(context: Context, key: String, marked: Int?): Boolean {
        me(context)
        return recent[key] ?: (marked == 1 || isReposted(context, key))
    }

    /**
     * The count an item should show now. It moves only for a repost / undo made after the item
     * was loaded; learning later that I had reposted it doesn't: the server counted that already.
     */
    fun countNow(key: String, marked: Int?, reposted: Boolean, count: Int?): Int? = when {
        count == null || marked == null || (marked == 1) == reposted || recent[key] == null -> count
        else -> (count + if (reposted) 1 else -1).coerceAtLeast(0)
    }

    /** My whole list from the server. [complete] = every page was read, the rest is dropped. */
    fun replaceAll(context: Context, items: List<Data>, complete: Boolean) {
        val id = me(context)
        val mine = items.mapNotNull { d -> d.id?.let { key(kindOf(d), it) } }.toSet()
        val p = prefs(context)
        val e = p.edit()
        // A tap of this session is newer than the list.
        mine.forEach { if (recent[it] != false && !p.contains("$id:$it")) e.putString("$id:$it", "") }
        if (complete) p.all.keys.filter { it.startsWith("$id:") && it != "$id:ready" }.forEach { k ->
            val key = k.substringAfter(':')
            if (key !in mine && recent[key] != true) e.remove(k)
        }
        e.apply()
    }

    // ── Lists as they come from the server ───────────────────────────────────────────────

    private fun mark(context: Context, kind: String, id: Int?, server: Int?, reposter: Int?, isRepostEntry: Boolean): Int? {
        id ?: return server
        val key = key(kind, id)
        val mine = recent[key] ?: (isReposted(context, key) ||
            if (isRepostEntry) reposter != null && reposter == me(context) else server == 1)
        return if (mine) 1 else 0
    }

    fun markPosts(posts: List<Post>?) {
        val app = HiHloApplication.appContext ?: return
        readMe(app)
        posts?.forEach { it.isReposted = mark(app, RepostSheet.KIND_POST, it.id, it.isReposted, it.repostedBy?.user_id, it.repostedBy != null) }
    }

    fun markClips(clips: List<Reel>?) {
        val app = HiHloApplication.appContext ?: return
        readMe(app)
        clips?.forEach { it.isReposted = mark(app, RepostSheet.KIND_CLIP, it.id, it.isReposted, it.repostedBy?.user_id, it.repostedBy != null) }
    }

    /** Profile and saved lists. [clips] null = each item says itself what it is (savedKind). */
    fun markItems(items: List<Data>?, clips: Boolean? = null, othersReposts: Boolean = false) {
        val app = HiHloApplication.appContext ?: return
        readMe(app)
        items?.forEach {
            val kind = when (clips) { true -> RepostSheet.KIND_CLIP; false -> RepostSheet.KIND_POST; null -> kindOf(it) }
            it.isReposted = mark(app, kind, it.id, it.isReposted, null, othersReposts)
        }
    }

    fun markProfile(payload: Payload2?) {
        // Gson can leave these null despite the types.
        @Suppress("USELESS_ELVIS", "UNNECESSARY_SAFE_CALL")
        run {
            markItems(payload?.posts?.data, clips = false)
            markItems(payload?.reels?.data, clips = true)
        }
    }
}
