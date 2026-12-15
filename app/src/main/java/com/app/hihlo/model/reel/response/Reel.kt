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
    @SerializedName("isReposted", alternate = ["is_reposted"])
    var isReposted: Int? = null,
    @SerializedName("repostsCount", alternate = ["reposts_count", "repost_count", "repostCount"])
    var repostsCount: Int? = null,
    // Comments turned off by the owner (Ajay 2026-12-15). Null = the server doesn't send it yet;
    // CommentsOff then falls back to what was set on this phone.
    @SerializedName("isCommentOff", alternate = ["is_comment_off", "commentsOff", "comments_off", "isCommentsOff"])
    var isCommentOff: Int? = null,
): Parcelable