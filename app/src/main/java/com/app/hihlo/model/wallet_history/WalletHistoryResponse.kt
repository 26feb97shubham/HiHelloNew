package com.app.hihlo.model.wallet_history

import com.google.gson.annotations.SerializedName

data class WalletHistoryResponse(
    @SerializedName("code") val code: Int? = null,
    @SerializedName("error") val error: Boolean? = null,
    @SerializedName("message") val message: String? = null,
    @SerializedName("payload") val payload: Payload? = null,
    @SerializedName("status") val status: Int? = null
) {
    data class Payload(
        @SerializedName("history") val history: List<History>? = null,
        @SerializedName("pagination") val pagination: Pagination? = null,
        @SerializedName("totalCoins") val totalCoins: Int? = null,
        @SerializedName("user") val user: User? = null
    ) {
        data class History(
            @SerializedName("caller_id") val caller_id: String? = null,
            @SerializedName("coins") val coins: Int? = null,
            @SerializedName("created_at") val created_at: String? = null,
            @SerializedName("id") val id: Int? = null,
            @SerializedName("sender_id") val sender_id: String? = null,
            @SerializedName("receiver_id") val receiver_id: String? = null,
            @SerializedName("receiver_name") val receiver_name: String? = null,
            @SerializedName("receiver_profile_image") val receiver_profile_image: String? = null,
            @SerializedName("recipient_id") val recipient_id: String? = null,
            @SerializedName("recipient_name") val recipient_name: String? = null,
            @SerializedName("recipient_profile_image") val recipient_profile_image: String? = null,
            @SerializedName("from_user_name") val from_user_name: String? = null,
            @SerializedName("from_user_profile_image") val from_user_profile_image: String? = null,
            @SerializedName("to_user_name") val to_user_name: String? = null,
            @SerializedName("to_user_profile_image") val to_user_profile_image: String? = null,
            @SerializedName("status") val status: String? = null,
            // The other person on this entry (wallet-history API 2026-12-21): receiver on a sent
            // gift, sender on a received one. Null on purchases, withdrawals and (for now) calls/chat.
            @SerializedName(value = "related_user_id", alternate = ["relatedUserId"]) val related_user_id: String? = null,
            @SerializedName(value = "related_user_name", alternate = ["relatedUserName"]) val related_user_name: String? = null,
            @SerializedName(value = "related_user_username", alternate = ["relatedUserUsername"]) val related_user_username: String? = null,
            @SerializedName(value = "related_user_profile_image", alternate = ["relatedUserProfileImage"]) val related_user_profile_image: String? = null,
            @SerializedName("relatedUser") val relatedUser: RelatedUser? = null,
            // Server text for the row: "Gift sent to X", "Coins purchased", "Video call earnings", "Chat charges".
            @SerializedName("description") val description: String? = null,
            @SerializedName("user_id") val user_id: Int? = null,
            @SerializedName("user_name") val user_name: String? = null,
            @SerializedName("user_profile_image") val user_profile_image: String? = null,
            @SerializedName("wallet_id") val wallet_id: String? = null,
            @SerializedName("withdrawal_type") val withdrawal_type: String? = null,
            @SerializedName("transaction_source") val transaction_source: String? = null,
            @SerializedName("transaction_type") val transaction_type: String? = null,
            // Optional extras for Transaction History subtitles ("Gift received - Heart",
            // "Recharge - Rs 100"). Null when the backend does not send them.
            @SerializedName(value = "gift_name", alternate = ["giftName", "gift_title"]) val gift_name: String? = null,
            @SerializedName(value = "amount", alternate = ["price", "paid_amount", "payment_amount"]) val amount: String? = null,
            // Optional extras for the Earnings page (Ajay 2026-12-15). Null until the backend sends them:
            // call_type "audio" / "video" on call rows, call duration in seconds (or "hh:mm:ss"),
            // and gift_context "story" on gifts sent from a story.
            @SerializedName(value = "call_type", alternate = ["callType"]) val call_type: String? = null,
            @SerializedName(value = "call_duration", alternate = ["callDuration", "duration", "duration_seconds"]) val call_duration: String? = null,
            @SerializedName(value = "gift_context", alternate = ["giftContext", "gift_type", "context"]) val gift_context: String? = null
        )

        data class RelatedUser(
            @SerializedName("id") val id: String? = null,
            @SerializedName("name") val name: String? = null,
            @SerializedName("username") val username: String? = null,
            @SerializedName("profile_image") val profile_image: String? = null
        )

        data class Pagination(
            @SerializedName("currentPage") val currentPage: Int? = null,
            @SerializedName("limit") val limit: Int? = null,
            @SerializedName("totalPages") val totalPages: Int? = null,
            @SerializedName("totalRecords") val totalRecords: Int? = null
        )

        data class User(
            @SerializedName("email") val email: String? = null,
            @SerializedName("id") val id: Int? = null,
            @SerializedName("name") val name: String? = null,
            @SerializedName("profile_image") val profile_image: String? = null
        )
    }
}