package com.app.hihlo.model.call_availability

import com.google.gson.annotations.SerializedName

/**
 * Call Availability (Settings drawer, Ajay screenshot 2026-12-15).
 *
 * PROPOSED contract, NOT on the server yet (2026-12-15), so CallAvailabilityApi.READY is false:
 *
 *   GET  call-availability            -> { status, code, message, payload: CallAvailability }
 *   POST update-call-availability     body: CallAvailability (all fields), same response
 *
 *   {
 *     "available_for_calls": 1,                 // 1 on, 0 off (today: audioCall/videoCall settings)
 *     "status": "available" | "busy" | "dnd",   // today: live-status 1 / 3 / 2
 *     "call_hours": { "enabled": 1, "days": [1,2,3,4,5,6], "from": "10:00", "to": "23:00" },
 *                                               // days 1 = Monday .. 7 = Sunday, 24h local time
 *     "timezone": "Asia/Kolkata",
 *     "who_can_call": "everyone" | "followers" | "following",
 *     "auto_reply": { "enabled": 1, "message": "I am busy right now, will call you back soon." }
 *   }
 *
 * The server must also ENFORCE it when someone calls (generate-agora-token / call start):
 * refuse outside call hours, refuse callers not allowed by who_can_call, and send the
 * auto-reply message to the caller's chat when busy / dnd / outside hours. Profile and
 * recent-chats user objects should carry the callee's current call_availability so the
 * caller's app can grey out the call button with the right reason.
 */
data class CallAvailability(
    @SerializedName("available_for_calls") val availableForCalls: Int? = null,
    val status: String? = null,
    @SerializedName("call_hours") val callHours: CallHours? = null,
    val timezone: String? = null,
    @SerializedName("who_can_call") val whoCanCall: String? = null,
    @SerializedName("auto_reply") val autoReply: AutoReply? = null,
) {
    data class CallHours(
        val enabled: Int? = null,
        val days: List<Int>? = null,
        val from: String? = null,
        val to: String? = null,
    )

    data class AutoReply(
        val enabled: Int? = null,
        val message: String? = null,
    )
}

data class CallAvailabilityResponse(
    val code: Int? = null,
    val error: Boolean? = null,
    val message: String? = null,
    val payload: CallAvailability? = null,
    val status: Int? = null,
)
