package com.app.hihlo.utils

import android.content.Context
import android.util.Log
import android.widget.Toast
import com.app.hihlo.model.get_profile.Data
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Server side of Saved (Ajay 2026-12-19): save-content, unsave-content, fetch-saved-content.
 *
 * [SavedStore] stays the copy on this phone, so every "Save / Remove from saved" menu row can
 * say the right word at once. Every change there is also sent here, one call after the other
 * (a quick Save + Undo reaches the server in the same order). A call that fails puts the phone
 * copy back the way it was, shows a short message, and tells the open Saved page to redraw.
 *
 * The Saved page reads the server list page by page ([fetchPage]); saves kept only on this
 * phone from older builds are sent to the server once first ([migrateOnce]).
 */
object SaveApi {
    private const val TAG = "SaveApi"
    private const val PREFS = "saved_posts"
    const val PAGE_SIZE = 10

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** One save / unsave call at a time, in tap order. */
    private val callLock = Mutex()
    /** The one-time upload of old phone saves runs once at a time. */
    private val migrateLock = Mutex()
    private val gson = Gson()

    /** Open Saved pages: told when a failed call put the phone copy back. */
    private val listeners = LinkedHashSet<() -> Unit>()
    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }

    private fun token(context: Context): String? =
        Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)
            ?.payload?.authToken?.takeIf { it.isNotBlank() }?.let { "Bearer $it" }

    private fun userId(context: Context): Int? =
        Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload?.userId

    private fun type(clip: Boolean) = if (clip) "REEL" else "POST"

    /**
     * Sends a save ([save] true) or unsave of the post / Clip [id]. [rollback] runs on the main
     * thread when the server says no (or can't be reached) and the item is still in the state
     * that was sent; null = no roll back (e.g. items leaving because their owner was blocked).
     */
    fun send(context: Context, clip: Boolean, id: Int, save: Boolean, rollback: (() -> Unit)?) {
        val app = context.applicationContext
        val token = token(app) ?: return
        val t = type(clip)
        changes++
        scope.launch {
            val ok = callLock.withLock {
                try {
                    val res = if (save) ApiRepository().saveContentApi(token, t, id)
                        else ApiRepository().unsaveContentApi(token, t, id)
                    Log.d(TAG, "${if (save) "save" else "unsave"} $t $id -> status=${res.status} message=${res.message} payload=${res.payload}")
                    res.isSuccess()
                } catch (e: retrofit2.HttpException) {
                    val body = try { e.response()?.errorBody()?.string() } catch (ignored: Exception) { null }
                    Log.e(TAG, "${if (save) "save" else "unsave"} $t $id HTTP ${e.code()}: $body")
                    false
                } catch (e: Exception) {
                    Log.e(TAG, "${if (save) "save" else "unsave"} $t $id failed", e)
                    false
                }
            }
            if (ok || rollback == null) return@launch
            withContext(Dispatchers.Main) {
                // Only if the phone copy still says what was sent (a later tap wins).
                val now = SavedStore.resolve(app, id, clip, null)
                if (now != save) return@withContext
                rollback()
                Toast.makeText(
                    app,
                    if (save) "Couldn't save. Please try again." else "Couldn't remove from saved. Please try again.",
                    Toast.LENGTH_SHORT
                ).show()
                listeners.toList().forEach { it() }
            }
        }
    }

    /** Bumped by every save / unsave tap (a background sync then keeps this phone's copy). */
    @Volatile private var changes = 0
    private var syncedUser: Int? = null

    /**
     * Once per app start (Home opens): old phone saves go to the server, then the whole saved
     * list is read so every menu says "Save" / "Remove from saved" right, also on a new phone
     * or after saving from another phone. Needed until feed responses carry isSaved.
     */
    fun syncInBackground(context: Context) {
        val app = context.applicationContext
        val uid = userId(app) ?: return
        if (syncedUser == uid) return
        syncedUser = uid
        scope.launch {
            migrateOnce(app)
            val startChanges = changes
            val all = ArrayList<Data>()
            val seen = HashSet<String>()
            var page = 1
            var complete = false
            while (page <= SYNC_MAX_PAGES) {
                val p = fetchPage(app, page, SYNC_PAGE_SIZE) ?: break
                p.items.forEach { if (seen.add("${it.id}:${it.savedKind == SavedStore.KIND_CLIP}")) all.add(it) }
                if (!p.hasNext || p.items.isEmpty()) { complete = true; break }
                page++
            }
            if (page == 1 && !complete && all.isEmpty()) {
                syncedUser = null // nothing read (offline): try again next time Home opens
                return@launch
            }
            withContext(Dispatchers.Main) {
                // A save / unsave tap during the sync: this phone's copy is newer, keep it as is.
                if (changes == startChanges) SavedStore.mergeFromServer(app, all, complete)
            }
        }
    }

    private const val SYNC_PAGE_SIZE = 20
    private const val SYNC_MAX_PAGES = 25

    // ── Saves kept only on this phone (builds before the API) ─────────────────────────────

    private fun migratedKey(context: Context) = "server_synced_${userId(context) ?: 0}"

    /** Old phone saves are all on the server (until then nothing on this phone is dropped). */
    fun isMigrated(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(migratedKey(context.applicationContext), false)

    /**
     * Sends every save that was kept only on this phone to the server, once per user, oldest
     * first so the newest stays on top. A network failure stops it and it tries again next
     * time; an item the server refuses (deleted, already saved) is skipped.
     */
    suspend fun migrateOnce(context: Context) {
        val app = context.applicationContext
        val token = token(app) ?: return
        migrateLock.withLock {
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val key = migratedKey(app)
            if (prefs.getBoolean(key, false)) return
            val doneKey = "${key}_done_ids"
            val done = prefs.getStringSet(doneKey, emptySet())!!.toMutableSet()
            val items = SavedStore.list(app).asReversed()
            for (item in items) {
                val id = item.id ?: continue
                val clip = item.savedKind == SavedStore.KIND_CLIP
                val tag = "${type(clip)}:$id"
                if (tag in done) continue
                try {
                    callLock.withLock {
                        val res = ApiRepository().saveContentApi(token, type(clip), id)
                        Log.d(TAG, "migrate $tag -> status=${res.status} message=${res.message}")
                    }
                } catch (e: retrofit2.HttpException) {
                    // The server answered (e.g. already saved / item gone): nothing more to send.
                    Log.e(TAG, "migrate $tag HTTP ${e.code()}")
                } catch (e: Exception) {
                    Log.e(TAG, "migrate $tag failed, will try again later", e)
                    prefs.edit().putStringSet(doneKey, done).apply()
                    return
                }
                done.add(tag)
            }
            prefs.edit().putBoolean(key, true).remove(doneKey).apply()
        }
    }

    // ── fetch-saved-content ───────────────────────────────────────────────────────────────

    /** [total] = pagination.totalRecords for this status (null when the server leaves it out). */
    data class Page(val items: List<Data>, val hasNext: Boolean, val total: Int? = null)

    /**
     * One page of the saved list (page starts at 1). [status]: All, Posts, Clips or Thoughts.
     * Null = failed (keep what is shown).
     */
    suspend fun fetchPage(context: Context, page: Int, limit: Int = PAGE_SIZE, status: String = "All"): Page? {
        val token = token(context.applicationContext) ?: return null
        return withContext(Dispatchers.IO) {
            try {
                // Waits for save / unsave calls still on their way, so the list includes them.
                val res = callLock.withLock { ApiRepository().fetchSavedContentApi(token, page, limit, status) }
                if (!res.isSuccess()) {
                    Log.e(TAG, "fetch-saved-content page $page: ${res.message}")
                    return@withContext null
                }
                val p = parsePage(res.payload, "savedContent", limit, repost = false)
                Log.d(TAG, "fetch-saved-content $status page $page -> ${p.items.size} items, hasNext=${p.hasNext}, total=${p.total}")
                p
            } catch (e: Exception) {
                Log.e(TAG, "fetch-saved-content page $page failed", e)
                null
            }
        }
    }

    /**
     * A fetch-saved-content ([listKey] "savedContent") or my-reposts ([listKey] "reposts",
     * [repost] true) payload as one [Page]. Both send pagination {hasNextPage, totalRecords}.
     */
    internal fun parsePage(payload: JsonElement?, listKey: String, limit: Int, repost: Boolean): Page {
        val root = payload?.takeIf { it.isJsonObject }?.asJsonObject
        val list = root?.get(listKey)?.takeIf { it.isJsonArray }?.asJsonArray
        val items = list?.mapNotNull { e -> e.takeIf { it.isJsonObject }?.asJsonObject?.let { toItem(it, repost) } }.orEmpty()
        val pg = root?.obj("pagination")
        val hasNext = pg?.bool("hasNextPage") ?: (list != null && list.size() >= limit)
        val total = pg?.int("totalRecords") ?: pg?.int("total") ?: if (repost) root?.int("totalReposts") else null
        if (!repost) com.app.hihlo.ui.repost.RepostStore.markItems(items)
        return Page(items, hasNext, total)
    }

    /**
     * One saved item as the Saved page's card data. POST items use the post names (asset_url,
     * user_id, creatorDetail.profile_image, ...); REEL items use the Clip names (assetUrl,
     * creatorId, creator.profileImage, ...). Both end up in the same [Data].
     * [repost] = an item of my-reposts (same names, Ajay 2026-12-20): reposted by me.
     * Its isSaved is left out: the repost lists said 1 for a clip that was never saved
     * (Ajay 2026-12-28 video), so [SavedStore] answers, which holds the server's own saved list.
     */
    private fun toItem(o: JsonObject, repost: Boolean = false): Data? {
        val clip = o.str("targetType").equals("REEL", true)
        val id = o.int("targetId") ?: o.int("id") ?: return null
        return if (clip) {
            val c = o.obj("creator")
            Data(
                asset_type = o.str("assetType") ?: o.str("asset_type"),
                asset_url = o.str("assetUrl") ?: o.str("asset_url"),
                thumbnail = o.str("thumbnail"),
                isLiked = o.int("isLiked"),
                isPostLiked = o.int("isLiked"),
                likesCount = o.int("likesCount"),
                commentsCount = o.int("commentsCount"),
                isCommentOff = o.int("is_comment_enabled")?.let { if (it == 1) 0 else 1 },
                caption = o.str("caption"),
                created_at = o.str("createdAt") ?: o.str("created_at"),
                updated_at = o.str("updatedAt"),
                status = o.str("status"),
                creator_name = c?.str("name"),
                creator_profile_image = c?.str("profileImage") ?: c?.str("profile_image"),
                creator_username = c?.str("username"),
                id = id,
                userCity = c?.str("city"),
                userCountry = c?.str("country"),
                user_id = o.int("creatorId") ?: o.int("user_id"),
                creator_id = o.int("creatorId") ?: o.int("user_id"),
                is_story_uploaded = c?.int("isStoryUploaded"),
                playback_url = o.str("playbackUrl") ?: o.str("playback_url"),
                repostsCount = o.int("repostCount") ?: o.int("repost_count") ?: o.int("repostsCount"),
                isReposted = if (repost) 1 else (o.int("isRepost") ?: o.int("isReposted"))?.let { if (it == 1) 1 else 0 },
                isSaved = if (repost) null else 1,
                savedKind = SavedStore.KIND_CLIP,
                is_follow = o.int("isFollowing") ?: o.int("is_follow"),
                creator_live_status = c?.str("user_live_status"),
                creator_verified = c?.int("is_creator") ?: c?.int("isCreator")
            )
        } else {
            // Post names already match Data (asset_url, media, post_height_size, ...).
            val base = try { gson.fromJson(o, Data::class.java) } catch (e: Exception) { null } ?: Data()
            val c = o.obj("creatorDetail") ?: o.obj("creator")
            base.copy(
                id = id,
                user_id = base.user_id ?: o.int("creatorId"),
                creator_id = base.user_id ?: o.int("creatorId"),
                isPostLiked = base.isLiked,
                creator_name = c?.str("name"),
                creator_profile_image = c?.str("profile_image") ?: c?.str("profileImage"),
                creator_username = c?.str("username"),
                userCity = c?.str("city"),
                userCountry = c?.str("country"),
                is_story_uploaded = c?.int("isStoryUploaded"),
                // isRepost: 1 = reposted by me, 0 / 2 = not.
                isReposted = if (repost) 1 else base.isReposted?.let { if (it == 1) 1 else 0 },
                isSaved = if (repost) null else 1,
                savedKind = null,
                creator_live_status = c?.str("user_live_status"),
                creator_verified = c?.int("is_creator") ?: c?.int("isCreator")
            )
        }
    }

    private fun JsonObject.prim(k: String): JsonElement? = get(k)?.takeIf { it.isJsonPrimitive }
    private fun JsonObject.obj(k: String): JsonObject? = get(k)?.takeIf { it.isJsonObject }?.asJsonObject
    private fun JsonObject.str(k: String): String? = prim(k)?.asString
    private fun JsonObject.int(k: String): Int? = prim(k)?.let { p ->
        runCatching { if (p.asJsonPrimitive.isNumber) p.asInt else p.asString.trim().toIntOrNull() }.getOrNull()
    }
    private fun JsonObject.bool(k: String): Boolean? = prim(k)?.asJsonPrimitive?.let { p ->
        when {
            p.isBoolean -> p.asBoolean
            p.isNumber -> p.asInt == 1
            else -> p.asString.trim().let { it.equals("true", true) || it == "1" }
        }
    }
}
