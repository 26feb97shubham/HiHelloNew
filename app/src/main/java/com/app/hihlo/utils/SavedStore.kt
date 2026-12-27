package com.app.hihlo.utils

import android.content.Context
import com.app.hihlo.model.get_profile.Data
import com.app.hihlo.model.get_profile.Media
import com.app.hihlo.model.home.response.Post
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Saved posts (Ajay, 2026-12-09): "Save" in a post's three-line menu adds it to the Saved
 * tab of your own profile; "Remove from saved" takes it out. Newest first.
 *
 * Save content APIs (Ajay 2026-12-19): every save / unsave here is also sent to the server
 * (save-content / unsave-content, [SaveApi]); a failed call puts this copy back. This copy, per
 * logged-in user, as the same item the profile grid uses (get_profile.Data), lets every menu
 * say "Save" or "Remove from saved" at once; the Saved page reads the server list
 * (fetch-saved-content) and writes it back here ([mergeFromServer]).
 */
object SavedStore {
    private const val PREFS = "saved_posts"
    private val gson = Gson()

    private fun key(context: Context): String {
        val me = Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload?.userId
        return "list_${me ?: 0}"
    }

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

    /** A saved Clip carries savedKind "clip" (Clip and post ids can be the same number). */
    const val KIND_CLIP = "clip"

    private fun Data.isClip() = savedKind == KIND_CLIP

    fun isSaved(context: Context, postId: Int?): Boolean =
        postId != null && list(context).any { it.id == postId && !it.isClip() }

    fun isSavedClip(context: Context, clipId: Int?): Boolean =
        clipId != null && list(context).any { it.id == clipId && it.isClip() }

    /**
     * Saves the Clip (Clips menu "Save", Ajay 2026-12-17), or removes it when already saved.
     * Returns true when now saved.
     */
    fun toggleClip(context: Context, reel: com.app.hihlo.model.reel.response.Reel): Boolean {
        val id = reel.id
        val now = !resolve(context, id, clip = true, server = reel.isSaved)
        setState(context, id, clip = true, saved = now, item = { reel.toClipItem() })
        reel.isSaved = if (now) 1 else 0
        return now
    }

    // ── Saved or not (Ajay 2026-12-19: server isSaved) ───────────────────────────────────

    /** Taps made since the app started ("id:clip" -> saved): newer than any loaded list. */
    private val recent = HashMap<String, Boolean>()
    private fun rkey(id: Int, clip: Boolean) = "$id:$clip"

    /**
     * Is post / Clip [id] saved? A tap made since the app started wins, then the item's own
     * isSaved from the server ([server], null = that list doesn't send it), then this copy.
     */
    fun resolve(context: Context, id: Int?, clip: Boolean, server: Int?): Boolean {
        id ?: return false
        recent[rkey(id, clip)]?.let { return it }
        if (server != null) return server == 1
        return if (clip) isSavedClip(context, id) else isSaved(context, id)
    }

    /**
     * Saves ([saved] true, [item] goes to the top of this copy) or unsaves, and sends it.
     * An unsave also works for an item the server has but this copy doesn't.
     */
    private fun setState(context: Context, id: Int, clip: Boolean, saved: Boolean, item: () -> Data) {
        recent[rkey(id, clip)] = saved
        val items = list(context)
        val index = items.indexOfFirst { it.id == id && it.isClip() == clip }
        if (saved) {
            val d = item().also { it.savedKind = if (clip) KIND_CLIP else null; it.isSaved = 1 }
            if (index >= 0) items.removeAt(index)
            items.add(0, d)
            write(context, items)
            sendSave(context, d)
        } else {
            val d = if (index >= 0) items.removeAt(index) else item().also { it.savedKind = if (clip) KIND_CLIP else null }
            if (index >= 0) write(context, items)
            sendUnsave(context, d, index.coerceAtLeast(0))
        }
    }

    // ── Server (save-content / unsave-content) ───────────────────────────────────────────

    /** Sends the save; if it fails the item leaves this copy again. */
    private fun sendSave(context: Context, item: Data) {
        val id = item.id ?: return
        val app = context.applicationContext
        SaveApi.send(context, item.isClip(), id, save = true, rollback = {
            removeLocal(app, id, item.isClip())
        })
    }

    /** Sends the unsave; if it fails the item comes back at [index]. */
    private fun sendUnsave(context: Context, item: Data, index: Int, rollback: Boolean = true) {
        val id = item.id ?: return
        val app = context.applicationContext
        SaveApi.send(context, item.isClip(), id, save = false, rollback = if (!rollback) null else ({
            restoreLocal(app, item, index)
        }))
    }

    private fun removeLocal(context: Context, id: Int, clip: Boolean) {
        recent[rkey(id, clip)] = false
        val items = list(context)
        if (items.removeAll { it.id == id && it.isClip() == clip }) write(context, items)
    }

    private fun restoreLocal(context: Context, item: Data, index: Int) {
        item.id?.let { recent[rkey(it, item.isClip())] = true }
        val items = list(context)
        if (items.any { it.id == item.id && it.isClip() == item.isClip() }) return
        items.add(index.coerceIn(0, items.size), item)
        write(context, items)
    }

    /**
     * The Saved page read [serverItems] (pages 1..n, in the server's order). They go first in
     * this copy, keeping the like / repost numbers this phone already knew when the server
     * leaves them out. [complete] = every page was read: items the server no longer has are
     * dropped; otherwise the rest of this copy stays after them.
     */
    fun mergeFromServer(context: Context, serverItems: List<Data>, complete: Boolean): List<Data> {
        val old = list(context)
        fun key(d: Data) = "${d.id}:${d.isClip()}"
        val oldByKey = old.associateBy(::key)
        val merged = serverItems.map { s ->
            val o = oldByKey[key(s)]
            if (o != null) {
                if (s.repostsCount == null) s.repostsCount = o.repostsCount
                if (s.isReposted == null) s.isReposted = o.isReposted
            }
            s
        }.toMutableList()
        // Old phone-only saves not yet on the server are never dropped.
        if (!complete || !SaveApi.isMigrated(context)) {
            val seen = merged.map(::key).toHashSet()
            old.filterTo(merged) { key(it) !in seen }
        }
        write(context, merged)
        return merged
    }

    /** A Clip as a saved / reposted list item (savedKind "clip"). */
    fun com.app.hihlo.model.reel.response.Reel.toClipItem(): Data {
            val reel = this
            val c = reel.creator
            return Data(
                asset_type = reel.assetType,
                asset_url = reel.assetUrl,
                thumbnail = reel.thumbnail,
                isLiked = reel.isLiked,
                likesCount = reel.likesCount,
                commentsCount = reel.commentsCount,
                isCommentOff = reel.isCommentOff,
                caption = reel.caption,
                created_at = reel.createdAt,
                creator_name = c.name,
                creator_profile_image = c.profileImage,
                creator_username = c.username,
                id = reel.id,
                userCity = c.city,
                userCountry = c.country,
                user_id = reel.creatorId,
                creator_id = reel.creatorId,
                is_story_uploaded = c.isStoryUploaded,
                playback_url = reel.playback_url,
                repostsCount = reel.repostsCount,
                isReposted = reel.isReposted,
                isSaved = reel.isSaved,
                savedKind = KIND_CLIP,
                is_follow = reel.isFollowing,
                creator_live_status = c.user_live_status
            )
    }

    /**
     * Removes a saved post ([clip] false) or Clip ([clip] true) and sends the unsave.
     * [server] false = this phone only (the item itself was deleted). [rollback] false = no
     * putting it back if the call fails (its owner was blocked).
     */
    fun remove(
        context: Context, id: Int?, clip: Boolean, server: Boolean = true, rollback: Boolean = true,
        /** The item, for an unsave of something saved on the server but not in this copy. */
        fallback: Data? = null,
    ) {
        id ?: return
        recent[rkey(id, clip)] = false
        val items = list(context)
        val index = items.indexOfFirst { it.id == id && it.isClip() == clip }
        if (index < 0) {
            if (server && fallback != null) sendUnsave(context, fallback, 0, rollback)
            return
        }
        val item = items.removeAt(index)
        write(context, items)
        if (server) sendUnsave(context, item, index, rollback)
    }

    /** Writes the whole list back (the Saved page keeps new like / comment numbers on it). */
    fun replaceAll(context: Context, items: List<Data>) = write(context, items)

    /** Puts an item back at [index] (undo after removing it from the Saved page). */
    fun restore(context: Context, item: Data, index: Int) {
        item.id?.let { recent[rkey(it, item.isClip())] = true }
        val items = list(context)
        if (items.any { it.id == item.id && it.isClip() == item.isClip() }) return
        items.add(index.coerceIn(0, items.size), item)
        write(context, items)
        sendSave(context, item)
    }

    /** Saves the post, or removes it when it is already saved. Returns true when now saved. */
    fun toggle(context: Context, post: Post): Boolean {
        val id = post.id ?: return false
        val now = !resolve(context, id, clip = false, server = post.isSaved)
        setState(context, id, clip = false, saved = now, item = { post.toProfileItem() })
        post.isSaved = if (now) 1 else 0
        return now
    }

    /** Home feed post -> profile grid item (the Saved tab and the opened list use it). */
    fun Post.toProfileItem(): Data {
        val c = creatorDetail
        return Data(
            asset_type = asset_type,
            asset_url = asset_url,
            thumbnail = thumbnail,
            isLiked = isLiked,
            likesCount = likesCount,
            commentsCount = commentsCount,
            isCommentOff = isCommentOff,
            caption = caption,
            created_at = created_at,
            creator_name = c?.name,
            creator_profile_image = c?.profile_image,
            creator_username = c?.username,
            id = id,
            userCity = c?.city,
            userCountry = c?.country,
            user_id = user_id,
            creator_id = user_id,
            is_story_uploaded = c?.isStoryUploaded,
            post_height_size = post_height_size,
            playback_url = playback_url,
            repostsCount = repostsCount,
            isReposted = isReposted,
            savedKind = savedKind,
            isSaved = isSaved,
            is_follow = is_follow,
            creator_live_status = c?.user_live_status,
            creator_verified = c?.is_creator,
            media = media.orEmpty().map {
                Media(
                    id = it.id, post_id = it.post_id, media_type = it.media_type,
                    original_url = it.original_url, thumbnail_url = it.thumbnail_url,
                    playback_url = it.playback_url, sort_order = it.sort_order, created_at = it.created_at
                )
            }.toMutableList()
        )
    }
}
