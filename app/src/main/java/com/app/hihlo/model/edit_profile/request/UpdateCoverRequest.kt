package com.app.hihlo.model.edit_profile.request

/** Body of POST update-cover-photo (see CoverSync). cover_ratio = "width:height". */
data class UpdateCoverRequest(
    val cover_image: String,
    val cover_ratio: String,
)
