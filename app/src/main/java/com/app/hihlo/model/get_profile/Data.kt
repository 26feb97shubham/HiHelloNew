package com.app.hihlo.model.get_profile

import android.os.Parcelable
import com.google.gson.annotations.SerializedName
import kotlinx.parcelize.Parcelize

@Parcelize
data class Data(
    val asset_type: String?=null,
    val asset_url: String?=null,
    @SerializedName("thumbnail", alternate = [
        "thumbnail_url", "thumbnailUrl", "thumb", "thumb_url", "thumbUrl",
        "cover_photo", "coverPhoto", "cover_photo_url", "coverPhotoUrl",
        "cover_image", "coverImage", "cover_image_url", "coverImageUrl",
        "cover", "cover_url", "coverUrl", "preview_image", "previewImage",
        "preview_url", "previewUrl"
    ])
    val thumbnail: String?=null,
    var isPostLiked: Int?=null,
    var commentsCount: Int?=null,
    // Comments turned off by the owner (Ajay 2026-12-15); null = not sent by the server yet.
    // Read from the server key is_comment_enabled (1 = on), stored flipped: 1 here = comments off.
    @SerializedName("is_comment_enabled", alternate = ["isCommentEnabled"])
    @com.google.gson.annotations.JsonAdapter(com.app.hihlo.model.comments_off.CommentEnabledAdapter::class)
    var isCommentOff: Int? = null,
    @SerializedName(value = "likesCount", alternate = ["likes_count", "like_count", "total_likes"])
    var likesCount: Int?=null,
    var viewsCount: Int?=null,
    var viewCount: Int?=null,
    var views: Int?=null,
    var view_count: Int?=null,
    var views_count: Int?=null,
    var post_views: Int?=null,
    var isLiked: Int?=null,
    val caption: String?=null,
    val created_at: String?=null,
    val creator_name: String?=null,
    val creator_profile_image: String?=null,
    val creator_username: String?=null,
    val id: Int?=null,
    val status: String?=null,
    val updated_at: String?=null,
    val userCity: String?=null,
    val userCountry: String?=null,
    val user_id: Int?=null,
    val creator_id: Int?=null,
    val is_story_uploaded:  Int? = null,
    var is_cover:  String? = null,
    val post_height_size: Int? = null,
    var selectedImageIndex: Int? = 0,
    var selectedImageUrl: String? = null,
    val playback_url: String? = null,        // added later
    val media: MutableList<Media> = mutableListOf(),   // added later
    // Repost state + count (toggle-repost, 2026-12-14). Null = the server doesn't send them here yet.
    @SerializedName("repostsCount", alternate = ["reposts_count", "repost_count", "repostCount"])
    var repostsCount: Int? = null,
    // isRepost (Ajay 2026-12-19 responses): 1 = reposted by me, 0 / 2 = not. profile-detail
    // posts, reels and reposts originalContent will send it too (backend, Ajay 2026-12-20).
    @SerializedName("isReposted", alternate = ["is_reposted", "isRepost", "is_repost"])
    var isReposted: Int? = null,
    /** Saved list on this phone: "clip" for a saved Clip, else a post. */
    var savedKind: String? = null,
    /** isSaved from the server (home / profile / saved list, 2026-12-19): 1 = saved, 0 = not, null = not sent. */
    @SerializedName("isSaved", alternate = ["is_saved"])
    var isSaved: Int? = null,
    /** Saved / reposts list: do I follow the owner (1 = yes)? Null = not sent. */
    @SerializedName("is_follow", alternate = ["isFollowing", "is_following"])
    var is_follow: Int? = null,
    /** Saved / reposts list: the owner's user_live_status ("1" = online). Null = not sent. */
    var creator_live_status: String? = null,
    /** Saved / reposts list: 1 = the owner has the blue tick. Null = not sent. */
    @SerializedName("creator_verified", alternate = ["is_creator", "isCreator"])
    var creator_verified: Int? = null,
): Parcelable

@Parcelize
data class Media(
    val id: Int? = null,
    val post_id: Int? = null,
    val media_type: String? = null,
    val original_url: String? = null,
    val thumbnail_url: String? = null,
    val playback_url: String? = null,
    val sort_order: Int? = null,
    val created_at: String? = null
) : Parcelable