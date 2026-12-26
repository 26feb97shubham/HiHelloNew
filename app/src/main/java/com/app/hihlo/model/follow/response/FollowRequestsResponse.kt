package com.app.hihlo.model.follow.response

import com.app.hihlo.model.follow.FlagAdapter
import com.google.gson.annotations.JsonAdapter

/** GET get-follow-requests (Ajay's sample 2026-12-26). `status` is left out: nothing reads it. */
data class FollowRequestsResponse(
    val error: Boolean = false,
    val code: Int = 0,
    val message: String? = null,
    val payload: Payload? = null,
) {
    data class Payload(
        val requests: List<Request>? = null,
        val pagination: Pagination? = null,
    )

    data class Request(
        val request_id: Int? = null,
        /** The person who asked to follow me. */
        val user_id: Int? = null,
        val request_status: String? = null,
        val requested_at: String? = null,
        val name: String? = null,
        val username: String? = null,
        val profile_image: String? = null,
    )

    data class Pagination(val total: Int? = null)
}

/** POST update-account-privacy. Its `status` comes as true, not 1, so CommonResponse can't read it. */
data class AccountPrivacyResponse(
    val error: Boolean = false,
    val code: Int = 0,
    val message: String? = null,
    val payload: Payload? = null,
) {
    data class Payload(
        @JsonAdapter(FlagAdapter::class)
        val is_private: Int? = null,
    )
}
