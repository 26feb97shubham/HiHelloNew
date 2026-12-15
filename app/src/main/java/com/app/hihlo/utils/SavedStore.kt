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

    fun isSaved(context: Context, postId: Int?): Boolean =
        postId != null && list(context).any { it.id == postId }

    /** Saves the post, or removes it when it is already saved. Returns true when now saved. */
    fun toggle(context: Context, post: Post): Boolean {
        val id = post.id ?: return false
        val items = list(context)
        return if (items.any { it.id == id }) {
            items.removeAll { it.id == id }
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
        if (items.removeAll { it.id == postId }) write(context, items)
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
