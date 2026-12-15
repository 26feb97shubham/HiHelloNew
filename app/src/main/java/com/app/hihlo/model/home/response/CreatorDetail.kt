package com.app.hihlo.model.home.response

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class CreatorDetail(
    val interest_id: Int,
    val interest_name: String,
    val user_live_status: String,
    val profile_image: String,
    val name: String,
    val city: String,
    val country: String,
    val gender_id: Int,
    val gender_name: String,
    val interest_image: String,
    val is_creator: Int,
    val isStoryUploaded: Int?,
    val myStory: MyStory?,
    val username: String,
    /**
     * Profile cover (Ajay 2026-12-15, real getNewCreatorsList response): the backend sends
     * cover_photo + cover_ratio INSIDE creatorDetail, not on the creator itself. Empty
     * string = no cover; cover_ratio is "" for now (the tile then measures the picture).
     */
    @com.google.gson.annotations.SerializedName("cover_photo", alternate = ["coverPhoto", "cover_photo_url", "coverPhotoUrl"])
    val cover_photo: String? = null,
    @com.google.gson.annotations.SerializedName("cover_image", alternate = ["coverImage", "cover_image_url", "coverImageUrl"])
    val cover_image: String? = null,
    @com.google.gson.annotations.SerializedName("cover_ratio", alternate = ["coverRatio"])
    val cover_ratio: String? = null,
    /**
     * How far this user is from me, in km (Ajay 2026-12-15: Search tile shows it after the
     * topic). Not in getNewCreatorsList yet: the backend has to add it. A number (3.2) or text
     * ("3.2 km") both work. Empty = the tile shows Online / Offline as before.
     */
    @com.google.gson.annotations.SerializedName("distance", alternate = ["distance_km", "distanceKm", "distanceInKm", "distance_in_km"])
    val distance: String? = null,
): Parcelable