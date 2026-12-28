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
    // ---- Repost (no API yet). When the backend sends a reposted item in the feed,
    // the post fields above are the ORIGINAL post and these describe who reposted it.
    // Home feed repost entry (Ajay 2026-12-19): repostDetail = who reposted (+ its created_at).
    @SerializedName("reposted_by", alternate = ["repostedBy", "repost_by", "reposter", "repostDetail"])
    val repostedBy: Reposter? = null,
    @SerializedName("repost_caption", alternate = ["repostCaption"])
    val repostCaption: String? = null,
    @SerializedName("reposted_at", alternate = ["repostedAt", "repost_created_at"])
    val repostedAt: String? = null,
    @SerializedName("repostsCount", alternate = ["reposts_count", "repost_count", "repostCount"])
    var repostsCount: Int? = null,
    // The server's isRepost can't be used as it comes, RepostStore marks each list: 1 = reposted by me.
    @SerializedName("isReposted", alternate = ["is_reposted", "isRepost", "is_repost"])
    var isReposted: Int? = null,
    // Comments turned off by the owner (Ajay 2026-12-15). Null = the server doesn't send it yet;
    // CommentsOff then falls back to what was set on this phone.
    // Read from the server key is_comment_enabled (1 = on), stored flipped: 1 here = comments off.
    @SerializedName("is_comment_enabled", alternate = ["isCommentEnabled"])
    @com.google.gson.annotations.JsonAdapter(com.app.hihlo.model.comments_off.CommentEnabledAdapter::class)
    var isCommentOff: Int? = null,
    var selectedImageIndex: Int? = 0,
    var selectedImageUrl: String? = null,
    /** Saved page only: "clip" for a saved Clip, else a post (never sent by the server). */
    var savedKind: String? = null,
    /** isSaved from the server (2026-12-19): 1 = saved, 0 = not, null = not sent (phone copy decides). */
    @SerializedName("isSaved", alternate = ["is_saved"])
    var isSaved: Int? = null,
    /** The list didn't say whether I follow the owner; the follow value above is then only a guess. */
    val followUnknown: Boolean = false,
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
/** Who reposted a feed item (Home repost card). All optional until the repost API exists. */
@Parcelize
data class Reposter(
    @SerializedName("user_id", alternate = ["id", "userId"])
    val user_id: Int? = null,
    val name: String? = null,
    val username: String? = null,
    @SerializedName("profile_image", alternate = ["profileImage"])
    val profile_image: String? = null,
    @SerializedName("is_creator", alternate = ["isCreator"])
    val is_creator: Int? = null,
    /** "1" = online, "2" / "3" = offline. Not sent by the server yet: no dot then. */
    val user_live_status: String? = null,
    /** When it was reposted (home repostDetail.created_at). */
    @SerializedName("created_at", alternate = ["createdAt", "reposted_at", "repostedAt"])
    val created_at: String? = null,
) : Parcelable
