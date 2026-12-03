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
    var lastPlaybackPosition: Long = 0L
): Parcelable