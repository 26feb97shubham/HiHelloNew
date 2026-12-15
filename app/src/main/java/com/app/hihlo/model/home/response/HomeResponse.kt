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
    /**
     * Raw payload (Ajay 2026-12-14): its shape is still unconfirmed, so it is read by hand in
     * [cover]. A typed field would make Gson throw on an unexpected shape (string, array) and
     * a saved cover would then look like a failed upload.
     */
    @com.google.gson.annotations.SerializedName("payload", alternate = ["data"])
    val payload: com.google.gson.JsonElement? = null,
    val status: Int? = null,
) {
    /** cover_photo / cover_image / cover_ratio from payload, or from an object inside it (userDetails, user...). */
    fun cover(): UpdateCoverPayload? {
        fun str(o: com.google.gson.JsonObject, vararg keys: String): String? = keys.firstNotNullOfOrNull { k ->
            o.get(k)?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }
        }
        fun read(o: com.google.gson.JsonObject) = UpdateCoverPayload(
            cover_photo = str(o, "cover_photo", "coverPhoto", "cover_photo_url", "coverPhotoUrl"),
            cover_image = str(o, "cover_image", "coverImage", "cover_image_url", "coverImageUrl"),
            cover_ratio = str(o, "cover_ratio", "coverRatio"),
        )
        val root = payload?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        val top = read(root)
        if (top.coverUrl() != null) return top
        val nested = root.entrySet().mapNotNull { (_, v) -> v.takeIf { it.isJsonObject }?.asJsonObject }
            .map { read(it) }.firstOrNull { it.coverUrl() != null }
        return nested ?: top
    }

    fun isSuccess(): Boolean = when {
        status != null -> status == 1
        error != null -> !error
        else -> code == 200
    }
}

data class UpdateCoverPayload(
    @com.google.gson.annotations.SerializedName("cover_photo", alternate = ["coverPhoto", "cover_photo_url", "coverPhotoUrl"])
    val cover_photo: String? = null,
    @com.google.gson.annotations.SerializedName("cover_image", alternate = ["coverImage", "cover_image_url", "coverImageUrl"])
    val cover_image: String? = null,
    @com.google.gson.annotations.SerializedName("cover_ratio", alternate = ["coverRatio"])
    val cover_ratio: String? = null,
) {
    fun coverUrl(): String? = com.app.hihlo.utils.CoverSync.coverUrl(cover_photo, cover_image)
}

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
    /** Profile cover (Ajay 2026-12-14: backend sends cover_photo; cover_image = old name, fallback). */
    @com.google.gson.annotations.SerializedName("cover_photo", alternate = ["coverPhoto", "cover_photo_url", "coverPhotoUrl"])
    val cover_photo: String? = null,
    @com.google.gson.annotations.SerializedName("cover_image", alternate = ["coverImage", "cover_image_url", "coverImageUrl"])
    val cover_image: String? = null,
    /** "1:1", "3:4" or "5:7" (width:height), or a number. */
    @com.google.gson.annotations.SerializedName("cover_ratio", alternate = ["coverRatio"])
    val cover_ratio: String? = null,
) {
    /**
     * Server cover URL with https://, or null. Real response (2026-12-15): it is in
     * creatorDetail.cover_photo; the creator's own cover_photo / cover_image are fallbacks.
     */
    fun coverUrl(): String? =
        com.app.hihlo.utils.CoverSync.coverUrl(creatorDetail?.cover_photo, creatorDetail?.cover_image)
            ?: com.app.hihlo.utils.CoverSync.coverUrl(cover_photo, cover_image)

    /** cover_ratio from creatorDetail first, then the creator; null / "" = unknown. */
    fun coverRatio(): String? = creatorDetail?.cover_ratio?.takeIf { it.isNotBlank() }
        ?: cover_ratio?.takeIf { it.isNotBlank() }
}