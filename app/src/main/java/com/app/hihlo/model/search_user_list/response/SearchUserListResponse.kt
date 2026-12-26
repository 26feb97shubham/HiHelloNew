package com.app.hihlo.model.search_user_list.response

data class SearchUserListResponse(
    val code: Int,
    val error: Boolean,
    val message: String,
    val payload: Payload,
    val status: Int
) {
    data class Payload(
        val pagination: Pagination,
        val searchInfo: SearchInfo,
        val users: List<User>
    ) {
        data class Pagination(
            val currentPage: Int,
            val hasNextPage: Boolean,
            val hasPrevPage: Boolean,
            val limit: Int,
            val resultsReturned: Int,
            val total: Int,
            val totalPages: Int
        )

        data class SearchInfo(
            val searchKey: String,
            val searchedFields: List<String>
        )

        data class User(
            val about: String? = null,
            val city: String? = null,
            val country: String? = null,
            val email: String? = null,
            val gender_name: String? = null,
            val id: Int = 0,
            val interest_name: String? = null,
            val isStoryUploaded: Int? = null,
            var is_follow: Int = 0,
            /** "REQUESTED" = private account, my request is waiting. */
            var follow_status: String? = null,
            val is_seen: Int? = null,
            val is_creator: Boolean = false,
            val is_verified: Boolean = false,
            val myStory: MyStory? = null,
            val name: String? = null,
            val profile_image: String? = null,
            val role: String? = null,
            val user_live_status: String? = null,
            val username: String? = null,
        ) {
            data class MyStory(
                val asset_type: String,
                val id: Int,
                val seen_count: Int,
                val url: String
            )
        }
    }
}