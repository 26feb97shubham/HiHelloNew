package com.app.hihlo.model.home.response

data class HomeResponse(
    val code: Int,
    val error: Boolean,
    val message: String,
    val payload: Payload,
    val status: Int,
)

data class SetRemoveCoverRequest(
    val post_id: String,
    val is_cover: String,
)

/**
 * update-cover-photo response. The exact payload shape isn't confirmed yet (Ajay 2026-12-13),
 * so every field is optional and the cover URL / ratio are read under the usual names.
 * Success = status 1, or code 200 / error false when status is missing.
 */
data class UpdateCoverResponse(
    val code: Int? = null,
    val error: Boolean? = null,
    val message: String? = null,
    val payload: UpdateCoverPayload? = null,
    val status: Int? = null,
) {
    fun isSuccess(): Boolean = when {
        status != null -> status == 1
        error != null -> !error
        else -> code == 200
    }
}

data class UpdateCoverPayload(
    @com.google.gson.annotations.SerializedName("cover_image", alternate = ["coverImage", "coverPhoto", "cover_photo", "cover_image_url", "coverImageUrl", "cover_photo_url", "coverPhotoUrl"])
    val cover_image: String? = null,
    @com.google.gson.annotations.SerializedName("cover_ratio", alternate = ["coverRatio"])
    val cover_ratio: String? = null,
)

data class SetRemoveCoverResponse(
    val code: Int,
    val error: Boolean,
    val message: String,
    val payload: SetCoverPayload,
    val status: Int,
)

data class SetCoverPayload(
    val is_story_uploaded: Int,
)

data class GetCreatorListResponse(
    val code: Int,
    val error: Boolean,
    val message: String,
    val payload: ArrayList<Creator>?,
    val status: Int,
)

data class Creator(
    val creator_id: Int?,
    val post_id: Int?,
    val image_type: String?,
    val display_image: String?,
    val is_cover: Boolean?,
    val is_follow: Int?,
    val creatorDetail: CreatorDetail?,
    /** Profile cover, once the backend sends it (no cover API yet, Ajay 2026-12-09). */
    @com.google.gson.annotations.SerializedName("cover_image", alternate = ["coverImage", "cover_image_url", "coverImageUrl", "cover_photo", "coverPhoto", "cover_photo_url", "coverPhotoUrl"])
    val cover_image: String? = null,
    /** "1:1", "3:4" or "5:7" (width:height). */
    @com.google.gson.annotations.SerializedName("cover_ratio", alternate = ["coverRatio"])
    val cover_ratio: String? = null,
)