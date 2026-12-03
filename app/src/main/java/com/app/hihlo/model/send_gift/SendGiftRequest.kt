package com.app.hihlo.model.send_gift

import com.google.gson.annotations.SerializedName

data class SendGiftRequest(
    @SerializedName("coins") val coins: String? = null,
    @SerializedName("recipientId") val recipientId: String? = null,
    @SerializedName("recipient_id") val recipient_id: String? = null,
    @SerializedName("type") val type: String? = null,
    @SerializedName("reelId") val reelId: String? = null,
    @SerializedName("reel_id") val reel_id: String? = null,
    @SerializedName("postId") val postId: String? = null,
    @SerializedName("post_id") val post_id: String? = null
)
