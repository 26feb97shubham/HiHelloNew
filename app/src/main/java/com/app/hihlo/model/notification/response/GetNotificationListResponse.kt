package com.app.hihlo.model.notification.response

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * 1:1 mirror of the notification API JSON. No aliases, no getEffective*() helpers.
 * If a value is not in the JSON, the app does not invent it.
 * (device_token is intentionally NOT mapped: the app never needs it.)
 */
@Parcelize
data class GetNotificationListResponse(
    val code: Int,
    val error: Boolean,
    val message: String,
    val payload: List<Payload>,
    val status: Int
) : Parcelable {

    @Parcelize
    data class Payload(
        val id: Int,
        val notification_source: String? = null,   // "group" | "notification"
        val user_id: Int? = null,
        val sender_id: Int? = null,
        val reel_or_post_id: Int? = null,
        val title: String? = null,
        val message: String? = null,
        val notification_type: String? = null,
        val read_status: String? = null,
        val created_at: String? = null,
        val updated_at: String? = null,
        val profile_image: String? = null,
        val likes_count: Int? = null,
        val comments_count: Int? = null,
        val notification_count: Int? = null,
        val actor_count: Int? = null,
        val group_key: String? = null,
        val last_activity_at: String? = null,
        val actors: List<Actor>? = null,
        val isFollow: Int? = null,
        /** "REQUESTED" = the sender is private and my follow back is waiting. */
        val follow_status: String? = null,
        /** FOLLOW_REQUEST rows: "PENDING" shows Accept / Delete, "ACCEPTED" the Follow pill. */
        val request_status: String? = null,
        /** Phone only: I accepted this request just now, so it stays on the Requests tab for this visit. */
        val acceptedNow: Boolean = false,
        val thumbnail: String? = null,
        val target_media: TargetMedia? = null
    ) : Parcelable {
        val rowKey: String get() = "${notification_source ?: "n"}_$id"
    }

    @Parcelize
    data class Actor(
        val id: Int? = null,
        val name: String? = null,
        val username: String? = null,
        val profile_image: String? = null,
        val last_activity_at: String? = null,
        val is_follow: Int? = null,
        val is_creator: Int? = null,
        val location: String? = null,
        val user_live_status: String? = null
    ) : Parcelable

    @Parcelize
    data class TargetMedia(
        val id: Int? = null,
        val asset_type: String? = null,
        val asset_url: String? = null,
        val thumbnail: String? = null,
        val caption: String? = null
    ) : Parcelable
}
/*
package com.app.hihlo.model.notification.response

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

import com.google.gson.annotations.SerializedName

@Parcelize
data class GetNotificationListResponse(
    val code: Int,
    val error: Boolean,
    val message: String,
    val payload: List<Payload>,
    val status: Int
) : Parcelable {
    @Parcelize
    data class Payload(
        val created_at: String,
        val device_token: String? = null,
        val device_type: String? = null,
        val id: Int,
        val message: String,
        val read_status: String? = null,
        val profile_image: String? = null,
        val status: String? = null,
        val title: String? = null,
        val updated_at: String? = null,
        val notification_type: String? = null,
        val user_id: Int? = null,
        var is_follow: Int? = 0,
        var is_following: Int? = 0,
        @SerializedName("post_id", alternate = ["postId", "postID", "target_id", "targetId", "entity_id", "entityId", "item_id", "itemId", "feed_id", "feedId"]) val post_id: Int? = null,
        @SerializedName("reel_id", alternate = ["reelId", "reelID", "reels_id", "reelsId"]) val reel_id: Int? = null,
        @SerializedName("reel_or_post_id", alternate = ["reelOrPostId"]) val reel_or_post_id: Int? = null,

        @SerializedName("likes_count")
        val likes_count: Int? = null,

        @SerializedName("image_index", alternate = ["imageIndex", "img_index", "imgIndex", "media_index", "mediaIndex"]) val image_index: Int? = null,
        @SerializedName("post_image", alternate = ["postImage", "post_img", "postImg"]) val post_image: String? = null,
        @SerializedName("reel_image", alternate = ["reelImage", "reel_img", "reelImg"]) val reel_image: String? = null,
        @SerializedName("asset_url", alternate = ["assetUrl", "media_url", "mediaUrl", "media"]) val asset_url: String? = null,
        @SerializedName("thumbnail", alternate = ["thumb", "cover_image", "coverImage", "cover_photo", "coverPhoto", "preview_image", "previewImage"]) val thumbnail: String? = null,
        @SerializedName("follower_id") val follower_id: Int? = null,
        @SerializedName("followerId") val followerId: Int? = null,
        @SerializedName("following_id") val following_id: Int? = null,
        @SerializedName("followingId") val followingId: Int? = null,
        @SerializedName("actor_id") val actor_id: Int? = null,
        @SerializedName("actorId") val actorId: Int? = null,
        @SerializedName("action_user_id") val action_user_id: Int? = null,
        @SerializedName("other_user_id") val other_user_id: Int? = null,
        @SerializedName("sender_id") val sender_id: Int? = null,
        @SerializedName("from_user_id") val from_user_id: Int? = null,
        @SerializedName("from_user") val from_user: Int? = null,
        @SerializedName("created_by") val created_by: Int? = null,
        @SerializedName("senderId") val senderId: Int? = null,
        @SerializedName("otherUserId") val otherUserId: Int? = null,
        @SerializedName("sender_user_id") val sender_user_id: Int? = null,
        @SerializedName("creator_id") val creator_id: Int? = null,
        @SerializedName("user_profile_image") val user_profile_image: String? = null,
        @SerializedName("creator_profile_image") val creator_profile_image: String? = null,
        @SerializedName("user_image") val user_image: String? = null,
        @SerializedName("sender_image") val sender_image: String? = null,
        @SerializedName("follower_image") val follower_image: String? = null,
        @SerializedName("profile_pic") val profile_pic: String? = null,
        @SerializedName("profilePic") val profilePic: String? = null,
        @SerializedName("image") val image: String? = null,
        @SerializedName("avatar") val avatar: String? = null,
        @SerializedName("sender_profile_image") val sender_profile_image: String? = null,
        @SerializedName("user_name") val user_name: String? = null,
        @SerializedName("username") val username: String? = null,
        @SerializedName("name") val name: String? = null,
        @SerializedName("city", alternate = ["user_city", "userCity", "sender_city", "senderCity", "creator_city", "creatorCity"]) val city: String? = null,
        @SerializedName("country", alternate = ["user_country", "userCountry", "sender_country", "senderCountry", "creator_country", "creatorCountry"]) val country: String? = null,
        @SerializedName("location", alternate = ["user_location", "userLocation", "address"]) val location: String? = null,
        @SerializedName("is_creator", alternate = ["isCreator", "is_verified", "isVerified"]) val is_creator: Int? = null,
        @SerializedName("user_live_status", alternate = ["userLiveStatus", "live_status", "liveStatus"]) val user_live_status: String? = null,
        @SerializedName("user") val user: NotificationUser? = null,
        @SerializedName("sender") val sender: NotificationUser? = null,
        @SerializedName("user_details") val user_details: NotificationUser? = null,
        @SerializedName("follower") val follower: NotificationUser? = null
    ) : Parcelable {
        fun getEffectiveSenderId(): Int? {
            return follower_id
                ?: followerId
                ?: sender_id
                ?: senderId
                ?: from_user_id
                ?: from_user
                ?: actor_id
                ?: actorId
                ?: action_user_id
                ?: other_user_id
                ?: otherUserId
                ?: sender_user_id
                ?: creator_id
                ?: created_by
                ?: following_id
                ?: followingId
                ?: user?.id
                ?: user?.user_id
                ?: sender?.id
                ?: sender?.user_id
                ?: user_details?.id
                ?: user_details?.user_id
                ?: follower?.id
                ?: follower?.user_id
        }

        fun getEffectiveProfileImage(): String? {
            return profile_image?.takeIf { it.isNotBlank() }
                ?: sender_profile_image?.takeIf { it.isNotBlank() }
                ?: user_profile_image?.takeIf { it.isNotBlank() }
                ?: creator_profile_image?.takeIf { it.isNotBlank() }
                ?: user_image?.takeIf { it.isNotBlank() }
                ?: sender_image?.takeIf { it.isNotBlank() }
                ?: follower_image?.takeIf { it.isNotBlank() }
                ?: profile_pic?.takeIf { it.isNotBlank() }
                ?: profilePic?.takeIf { it.isNotBlank() }
                ?: image?.takeIf { it.isNotBlank() }
                ?: avatar?.takeIf { it.isNotBlank() }
                ?: user?.profile_image?.takeIf { it.isNotBlank() }
                ?: user?.image?.takeIf { it.isNotBlank() }
                ?: user?.avatar?.takeIf { it.isNotBlank() }
                ?: sender?.profile_image?.takeIf { it.isNotBlank() }
                ?: sender?.image?.takeIf { it.isNotBlank() }
                ?: sender?.avatar?.takeIf { it.isNotBlank() }
                ?: user_details?.profile_image?.takeIf { it.isNotBlank() }
                ?: user_details?.image?.takeIf { it.isNotBlank() }
                ?: follower?.profile_image?.takeIf { it.isNotBlank() }
                ?: follower?.image?.takeIf { it.isNotBlank() }
        }

        fun getEffectiveLocation(): String? {
            val rawLocation = location?.takeIf { it.isNotBlank() }
                ?: user?.location?.takeIf { it.isNotBlank() }
                ?: sender?.location?.takeIf { it.isNotBlank() }
                ?: user_details?.location?.takeIf { it.isNotBlank() }
                ?: follower?.location?.takeIf { it.isNotBlank() }
            if (!rawLocation.isNullOrBlank()) return rawLocation

            val cCity = city?.takeIf { it.isNotBlank() }
                ?: user?.city?.takeIf { it.isNotBlank() }
                ?: sender?.city?.takeIf { it.isNotBlank() }
                ?: user_details?.city?.takeIf { it.isNotBlank() }
                ?: follower?.city?.takeIf { it.isNotBlank() }

            val cCountry = country?.takeIf { it.isNotBlank() }
                ?: user?.country?.takeIf { it.isNotBlank() }
                ?: sender?.country?.takeIf { it.isNotBlank() }
                ?: user_details?.country?.takeIf { it.isNotBlank() }
                ?: follower?.country?.takeIf { it.isNotBlank() }

            return when {
                !cCity.isNullOrBlank() && !cCountry.isNullOrBlank() -> "$cCity, $cCountry"
                !cCity.isNullOrBlank() -> cCity
                !cCountry.isNullOrBlank() -> cCountry
                else -> null
            }
        }

        fun getEffectiveIsCreator(): Boolean {
            val c = is_creator
                ?: user?.is_creator
                ?: sender?.is_creator
                ?: user_details?.is_creator
                ?: follower?.is_creator
            return c == 1
        }

        fun getEffectiveUsername(): String? {
            val direct = user_name?.takeIf { it.isNotBlank() }
                ?: username?.takeIf { it.isNotBlank() }
                ?: name?.takeIf { it.isNotBlank() }
                ?: user?.user_name?.takeIf { it.isNotBlank() }
                ?: user?.username?.takeIf { it.isNotBlank() }
                ?: user?.name?.takeIf { it.isNotBlank() }
                ?: sender?.user_name?.takeIf { it.isNotBlank() }
                ?: sender?.username?.takeIf { it.isNotBlank() }
                ?: sender?.name?.takeIf { it.isNotBlank() }
                ?: user_details?.user_name?.takeIf { it.isNotBlank() }
                ?: user_details?.username?.takeIf { it.isNotBlank() }
                ?: user_details?.name?.takeIf { it.isNotBlank() }
                ?: follower?.user_name?.takeIf { it.isNotBlank() }
                ?: follower?.username?.takeIf { it.isNotBlank() }
                ?: follower?.name?.takeIf { it.isNotBlank() }
            if (!direct.isNullOrBlank()) return direct.trim().trimStart('@')

            val trimmed = message.trim()
            if (trimmed.startsWith("@")) {
                val spaceIdx = trimmed.indexOf(" ")
                if (spaceIdx > 1) {
                    return trimmed.substring(1, spaceIdx).trim()
                }
                return trimmed.substring(1).trim()
            }

            val actionVerbs = listOf(
                " commented:",
                " commented :",
                " commented on",
                " commented",
                " replied to:",
                " replied to",
                " replied:",
                " replied",
                " started following",
                " followed you",
                " following you",
                " liked your",
                " liked",
                " sent you",
                " tagged you in",
                " tagged you",
                " shared your",
                " requested to",
                " mentioned you"
            )
            for (verb in actionVerbs) {
                val idx = trimmed.indexOf(verb, ignoreCase = true)
                if (idx > 0) {
                    return trimmed.substring(0, idx).trim().trimStart('@')
                }
            }

            val genericTitles = listOf("new follower", "post liked", "reel liked", "new comment", "comment", "gift received", "notification", "new post", "new reel")
            if (!title.isNullOrBlank() && genericTitles.none { title.equals(it, ignoreCase = true) }) {
                return title.trim().trimStart('@')
            }

            return null
        }
    }

    @Parcelize
    data class NotificationUser(
        val id: Int? = null,
        val user_id: Int? = null,
        val name: String? = null,
        val user_name: String? = null,
        val username: String? = null,
        val profile_image: String? = null,
        val image: String? = null,
        val avatar: String? = null,
        @SerializedName("city", alternate = ["user_city", "userCity", "sender_city", "senderCity"]) val city: String? = null,
        @SerializedName("country", alternate = ["user_country", "userCountry", "sender_country", "senderCountry"]) val country: String? = null,
        @SerializedName("location", alternate = ["user_location", "userLocation", "address"]) val location: String? = null,
        @SerializedName("is_creator", alternate = ["isCreator", "is_verified", "isVerified"]) val is_creator: Int? = null,
        @SerializedName("user_live_status", alternate = ["userLiveStatus", "live_status", "liveStatus"]) val user_live_status: String? = null
    ) : Parcelable
}
*/
