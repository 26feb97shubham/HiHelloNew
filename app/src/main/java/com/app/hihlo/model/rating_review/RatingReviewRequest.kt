package com.app.hihlo.model.rating_review

/**
 * Body of POST feedback.
 * [likes] = the "What did you like?" chips, comma separated. The backend has no field for it
 * yet, so it is only sent when RateUsFragment.LIKES_FIELD_READY is true (null fields are left out
 * by Gson). Until then the chips are added to the end of [review].
 */
data class RatingReviewRequest(
    val rating: String? = null,
    val review: String? = null,
    val likes: String? = null,
)
