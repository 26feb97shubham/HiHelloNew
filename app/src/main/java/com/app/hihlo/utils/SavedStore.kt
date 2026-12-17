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
 * The backend has NO save API yet, so the saved posts are kept on this phone, per logged-in
 * user, as the same item the profile grid uses (get_profile.Data). When the API exists:
 * POST/DELETE save {postId} + GET saved posts, then read the tab from it instead.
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
        val items = list(context)
        return if (items.any { it.id == reel.id && it.isClip() }) {
            items.removeAll { it.id == reel.id && it.isClip() }
            write(context, items)
            false
        } else {
            items.add(0, reel.toClipItem())
            write(context, items)
            true
        }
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
                savedKind = KIND_CLIP
            )
    }

    /** Removes a saved post ([clip] false) or Clip ([clip] true). */
    fun remove(context: Context, id: Int?, clip: Boolean) {
        id ?: return
        val items = list(context)
        if (items.removeAll { it.id == id && it.isClip() == clip }) write(context, items)
    }

    /** Writes the whole list back (the Saved page keeps new like / comment numbers on it). */
    fun replaceAll(context: Context, items: List<Data>) = write(context, items)

    /** Puts an item back at [index] (undo after removing it from the Saved page). */
    fun restore(context: Context, item: Data, index: Int) {
        val items = list(context)
        if (items.any { it.id == item.id && it.isClip() == item.isClip() }) return
        items.add(index.coerceIn(0, items.size), item)
        write(context, items)
    }

    /** Saves the post, or removes it when it is already saved. Returns true when now saved. */
    fun toggle(context: Context, post: Post): Boolean {
        val id = post.id ?: return false
        val items = list(context)
        return if (items.any { it.id == id && !it.isClip() }) {
            items.removeAll { it.id == id && !it.isClip() }
            write(context, items)
            false
        } else {
            items.add(0, post.toProfileItem())
            write(context, items)
            true
        }
    }

    fun remove(context: Context, postId: Int?) {
        postId ?: return
        val items = list(context)
        if (items.removeAll { it.id == postId && !it.isClip() }) write(context, items)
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
