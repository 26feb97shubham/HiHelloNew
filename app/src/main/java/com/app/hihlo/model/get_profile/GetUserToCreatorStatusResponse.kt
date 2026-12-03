package com.app.hihlo.model.get_profile
data class GetUserToCreatorStatusResponse(
    val error: Boolean,
    val code: Int,
    val status: Int,
    val message: String,
    val payload: VerificationData?
)

data class VerificationData(
    val id: Int,
    val user_id: Int,
    val image_urls: String,
    val video_url: String,
    val status: String,
    val created_at: String,
    val updated_at: String,
    val reject_reason: String?
)