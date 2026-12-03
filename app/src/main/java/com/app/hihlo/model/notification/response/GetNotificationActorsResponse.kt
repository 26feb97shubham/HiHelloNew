package com.app.hihlo.model.notification.response

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class GetNotificationActorsResponse(
    val code: Int,
    val error: Boolean,
    val message: String,
    val payload: Payload? = null,
    val status: Int
) : Parcelable {

    @Parcelize
    data class Payload(
        val notification_type: String? = null,
        val reel_or_post_id: Int? = null,
        val total: Int = 0,
        val usersList: List<NotificationUserItem> = emptyList(),
        val pagination: Pagination? = null
    ) : Parcelable

    @Parcelize
    data class NotificationUserItem(
        val user_id: Int? = null,
        val name: String? = null,
        val username: String? = null,
        val profile_image: String? = null,
        val user_live_status: String? = null,
        val city: String? = null,
        val country: String? = null,
        val interest_id: Int? = null,
        val gender_id: Int? = null,
        val role: String? = null,
        val activity_at: String? = null,
        val isCreator: Int? = null,
        val isFollowing: Int? = null
    ) : Parcelable

    @Parcelize
    data class Pagination(
        val currentPage: Int = 1,
        val limit: Int = 20,
        val totalPages: Int = 1,
        val hasNextPage: Boolean = false,
        val hasPreviousPage: Boolean = false
    ) : Parcelable
}