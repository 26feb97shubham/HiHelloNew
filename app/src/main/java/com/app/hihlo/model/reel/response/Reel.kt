package com.app.hihlo.model.reel.response

import android.os.Parcelable
import com.google.gson.annotations.SerializedName
import kotlinx.parcelize.Parcelize

@Parcelize
data class Reel(
    val assetType: String,
    val assetUrl: String,
    val playback_url: String? = null,//added later
    @SerializedName("thumbnail", alternate = [
        "thumbnail_url", "thumbnailUrl", "thumb", "thumb_url", "thumbUrl",
        "cover_photo", "coverPhoto", "cover_photo_url", "coverPhotoUrl",
        "cover_image", "coverImage", "cover_image_url", "coverImageUrl",
        "cover", "cover_url", "coverUrl", "preview_image", "previewImage",
        "preview_url", "previewUrl"
    ])
    val thumbnail: String? = null,
    val caption: String,
    var commentsCount: Int,
    var isLiked: Int,
    var isFollowing: Int,
    val createdAt: String,
    val creator: Creator,
    val creatorId: Int,
    val id: Int,
    @SerializedName(value = "likesCount", alternate = ["likes_count", "like_count", "total_likes"])
    var likesCount: Int,
    val status: String,
    val updatedAt: String,
    var lastPlaybackPosition: Long = 0L,
    // Repost (toggle-repost API, 2026-12-14). Null = the feed doesn't send it yet.
    // The server's isRepost can't be used as it comes, RepostStore marks each list: 1 = reposted by me.
    @SerializedName("isReposted", alternate = ["is_reposted", "isRepost"])
    var isReposted: Int? = null,
    @SerializedName("repostsCount", alternate = ["reposts_count", "repost_count", "repostCount"])
    var repostsCount: Int? = null,
    // Comments turned off by the owner (Ajay 2026-12-15). Null = the server doesn't send it yet;
    // CommentsOff then falls back to what was set on this phone.
    // Read from the server key is_comment_enabled (1 = on), stored flipped: 1 here = comments off.
    @SerializedName("is_comment_enabled", alternate = ["isCommentEnabled"])
    @com.google.gson.annotations.JsonAdapter(com.app.hihlo.model.comments_off.CommentEnabledAdapter::class)
    var isCommentOff: Int? = null,
    /** isSaved from the server (2026-12-19): 1 = saved, 0 = not, null = not sent (phone copy decides). */
    @SerializedName("isSaved", alternate = ["is_saved"])
    var isSaved: Int? = null,
    /** Clips list repost entry: who reposted this clip and when. Null = a normal clip. */
    @SerializedName("repostDetail", alternate = ["repost_detail"])
    val repostedBy: com.app.hihlo.model.home.response.Reposter? = null,
    /** The list didn't say whether I follow the owner; the follow value above is then only a guess. */
    val followUnknown: Boolean = false,
): Parcelable