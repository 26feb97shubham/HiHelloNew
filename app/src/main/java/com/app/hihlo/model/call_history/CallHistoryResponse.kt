package com.app.hihlo.model.call_history

import com.google.gson.annotations.SerializedName

/**
 * Call History list (Settings drawer > Call History, Ajay screenshot 2026-12-15).
 *
 * PROPOSED contract: backend does not have this endpoint yet (2026-12-15), so
 * CallHistoryApi.READY is false and the page shows its empty state. Ask backend for:
 *
 *   GET call-history?type=all|incoming|outgoing|missed&page=1
 *   {
 *     "status": 1, "code": 200, "message": "...",
 *     "payload": {
 *       "summary": { "total_calls": 42, "talk_time_seconds": 22800, "coins_earned": 3450 },
 *       "calls": [{
 *         "call_id": 1, "call_type": "audio" | "video",
 *         "direction": "incoming" | "outgoing",              // seen from the logged-in user
 *         "status": "completed" | "missed" | "declined" | "failed",
 *         "refunded": true | false,                          // coins given back (failed call)
 *         "duration_seconds": 750,
 *         "coins": 250,                                      // + earned, - spent, 0 = nothing / refunded
 *         "rate_per_min": 20,                                // coins per minute charged for this call
 *         "started_at": "2026-12-15T10:45:00.000Z",          // UTC, like wallet-history created_at
 *         "other_user": { "id": 7, "name": "...", "username": "...", "profile_image": "...", "is_verified": 1 }
 *       }],
 *       "has_more": false
 *     }
 *   }
 * The calls table already has call_id, call_type, caller_id, receiver_id, coins_deducted,
 * duration_seconds, started_at, ended_at and status (see save-call-details).
 */
data class CallHistoryResponse(
    val code: Int? = null,
    val error: Boolean? = null,
    val message: String? = null,
    val payload: Payload? = null,
    val status: Int? = null
) {
    data class Payload(
        val summary: Summary? = null,
        val calls: List<Call>? = null,
        @SerializedName("has_more") val hasMore: Boolean? = null
    )

    data class Summary(
        @SerializedName("total_calls") val totalCalls: Int? = null,
        @SerializedName("talk_time_seconds") val talkTimeSeconds: Long? = null,
        @SerializedName("coins_earned") val coinsEarned: Long? = null
    )

    data class Call(
        @SerializedName("call_id") val callId: Long? = null,
        @SerializedName("call_type") val callType: String? = null,
        val direction: String? = null,
        val status: String? = null,
        val refunded: Boolean? = null,
        @SerializedName("duration_seconds") val durationSeconds: Long? = null,
        val coins: Long? = null,
        /** Coins per minute for this call (call detail sheet "Rate" row). Hidden when not sent. */
        @SerializedName("rate_per_min", alternate = ["ratePerMin", "rate", "call_rate"]) val ratePerMin: Long? = null,
        @SerializedName("started_at") val startedAt: String? = null,
        @SerializedName("other_user") val otherUser: OtherUser? = null
    )

    data class OtherUser(
        val id: Long? = null,
        val name: String? = null,
        val username: String? = null,
        @SerializedName("profile_image") val profileImage: String? = null,
        @SerializedName("is_verified") val isVerified: Int? = null,
        /** "1" online, "2" offline, "3" busy (same values as user_live_status elsewhere). */
        @SerializedName("user_live_status", alternate = ["live_status", "liveStatus"]) val liveStatus: String? = null
    )
}
