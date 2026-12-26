package com.app.hihlo.model.follow.request

/** POST update-account-privacy: 1 = private, 0 = public. */
data class AccountPrivacyRequest(val is_private: Int)

/** POST follow-request-action: [user_id] is the person who asked to follow me. */
data class FollowRequestActionRequest(val user_id: Int, val action: String) {
    companion object {
        const val ACCEPT = "ACCEPT"
        const val DELETE = "DELETE"
    }
}
