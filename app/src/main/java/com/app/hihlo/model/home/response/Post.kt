package com.app.hihlo.model.home.response

import android.os.Parcelable
import com.google.gson.annotations.SerializedName
import kotlinx.parcelize.Parcelize

@Parcelize
data class Post(
    val asset_url: String?=null,
    val asset_type: String? = null,
    val playback_url: String? = null,//added later
    val media: List<PostMedia>? = null,//added later
    @SerializedName("thumbnail", alternate = [
        "thumbnail_url", "thumbnailUrl", "thumb", "thumb_url", "thumbUrl",
        "cover_photo", "coverPhoto", "cover_photo_url", "coverPhotoUrl",
        "cover_image", "coverImage", "cover_image_url", "coverImageUrl",
        "cover", "cover_url", "coverUrl", "preview_image", "previewImage",
        "preview_url", "previewUrl"
    ])
    val thumbnail: String?=null,
    var isLiked: Int?=null,
    var is_follow: Int?=null,
    var likesCount: Int?=null,
    var commentsCount: Int?=null,
    val caption: String?=null,
    val created_at: String?=null,
    val id: Int?=null,
    val user_id: Int?=null,
    val post_height_size: Int?=null,
    val creatorDetail:CreatorDetail?=null,
    var is_cover: String?=null,
    var selectedImageIndex: Int? = 0,
    var selectedImageUrl: String? = null
): Parcelable

@Parcelize
data class PostMedia(
    val id: Int? = null,
    val post_id: Int? = null,
    val media_type: String? = null,
    val original_url: String? = null,
    val thumbnail_url: String? = null,
    val playback_url: String? = null,
    val sort_order: Int? = null,
    val created_at: String? = null
) : Parcelable