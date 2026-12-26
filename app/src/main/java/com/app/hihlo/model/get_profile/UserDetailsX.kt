package com.app.hihlo.model.get_profile

import android.os.Parcelable
import com.app.hihlo.model.get_recent_chat.response.MyStory
import com.google.gson.annotations.SerializedName
import kotlinx.parcelize.Parcelize

@Parcelize
data class UserDetailsX(
    val about: String?=null,
    val city: String?=null,
    val country: String?=null,
    val dob: String?=null,
    val email: String?=null,
    val followers_count: Int?=null,
    val following_count: Int?=null,
    val gender: String?=null,
    val id: Int?=null,
    val interest_name: String?=null,
    val is_verified: String?=null,
    val name: String?=null,
    val phone: String?=null,
    val posts_count: Int?=null,
    val blockStatus: BlockStatus?=null,
    val profile_image: String?=null,
    // Profile cover (Ajay 2026-12-14): the backend now sends cover_photo + cover_ratio in
    // GET profile and GET profile-detail/{userId}. cover_image is the older name, kept as a
    // fallback only. Two separate fields so a null cover_image can never hide cover_photo
    // (Gson alternates let the LAST key in the JSON win). Use [coverUrl].
    @SerializedName("cover_photo", alternate = ["coverPhoto", "cover_photo_url", "coverPhotoUrl"])
    val cover_photo: String?=null,
    @SerializedName("cover_image", alternate = ["coverImage", "cover_image_url", "coverImageUrl"])
    val cover_image: String?=null,
    @SerializedName("cover_ratio", alternate = ["coverRatio"])
    val cover_ratio: String?=null,
    var profileImage: String?=null,
    val reels_count: Int?=null,
    val is_following: Int?=null,
    /** 1 = private account. Null until the backend sends it (see utils/PrivateAccount). */
    @SerializedName("is_private", alternate = ["isPrivate"])
    @com.google.gson.annotations.JsonAdapter(com.app.hihlo.model.follow.FlagAdapter::class)
    val is_private: Int?=null,
    /** profile-detail/{id}: "NONE", "REQUESTED" or "FOLLOWING", my side towards this person. */
    @SerializedName("follow_status", alternate = ["followStatus"])
    val follow_status: String?=null,
    /** profile-detail/{id}: true when the id is my own (Ajay 2026-12-20 response). */
    val is_own_profile: Boolean?=null,
    /** 1 = this person follows me. Optional: used by the message request profile block. */
    @SerializedName("is_follower", alternate = ["isFollower", "follows_you", "followsYou", "follows_me"])
    val is_follower: Int?=null,
    /**
     * profile-detail/{id}: 1 = this person's follow request to my private account waits for my
     * answer. The backend does not send it yet (2026-12-24).
     */
    @SerializedName("incoming_follow_request", alternate = ["incomingFollowRequest"])
    @com.google.gson.annotations.JsonAdapter(com.app.hihlo.model.follow.FlagAdapter::class)
    val incoming_follow_request: Int?=null,
    val is_seen: Int?=null,
    val role: String?=null,
    var user_live_status: String?=null,
    val isCreator: Int?=null,
    val creatorStatus: String?=null,
    val is_story_uploaded: Int?=null,
    val audio_call_charges: Int?=null,
    val video_call_charges: Int?=null,
    val story: MyStory?=null,
    val myStory: MyStory?=null,
    val notificationSettings: NotificationSettings?=null,
    val username: String?=null,
    val isStoryUploaded: Int?=null,
    /** Links of the profile. The backend does not send them yet (2026-12-26). */
    @SerializedName("links", alternate = ["profile_links", "profileLinks"])
    @com.google.gson.annotations.JsonAdapter(ProfileLinksReader::class)
    val links: List<ServerProfileLink>?=null,
):Parcelable {
    /** Server cover URL (cover_photo, else cover_image), https:// added when missing; null when none. */
    fun coverUrl(): String? = com.app.hihlo.utils.CoverSync.coverUrl(cover_photo, cover_image)
}

@Parcelize
data class NotificationSettings(
    val general_notification: String?=null,
    val audio_call: String?=null,
    val video_call: String?=null,
    val followers: String?=null,
    val payments: String?=null,
    val following: String?=null,
    val status: String?=null,
):Parcelable