package com.app.hihlo.ui.profile.model

import com.google.gson.annotations.SerializedName

/**
 * Deactivate / Delete / Reactivate / Restore account APIs (backend file from Ajay, 2026-12-21).
 * All need the Bearer token, the reason lists too.
 *
 *  GET  account-deactivate-reasons  -> payload [{ id, reason }]
 *  GET  account-delete-reasons      -> payload [{ id, delete_reason }]
 *  POST deactivate-user-account     { reasonId, duration "1_MONTH" }
 *       -> { accountStatus "DEACTIVATED", duration, deactivatedAt, deactivatedUntil }
 *  POST reactivate-user-account     -> { accountStatus "ACTIVE" }
 *  POST delete-user-account         { reasonId }
 *       -> { accountStatus "DELETE_PENDING", deletionRequestedAt, deletionScheduledAt, restoreDays 15 }
 *  POST restore-user-account        -> { accountStatus "ACTIVE" }
 *
 * The sample answers carry no "status" field, so success = error false + code 200.
 */
data class AccountReason(
    val id: Int? = null,
    @SerializedName(value = "reason", alternate = ["delete_reason", "deactivate_reason"])
    val reason: String? = null,
)

data class AccountReasonsResponse(
    val code: Int? = null,
    val error: Boolean? = null,
    val message: String? = null,
    val payload: List<AccountReason>? = null,
) {
    /** id + text pairs, blanks dropped, in server order. */
    fun pairs(): List<Pair<Int, String>> = payload.orEmpty().mapNotNull { r ->
        val id = r.id ?: return@mapNotNull null
        r.reason?.trim()?.takeIf { it.isNotEmpty() }?.let { id to it }
    }
}

data class DeactivateUserRequest(
    val reasonId: Int,
    /** Server code, e.g. "1_MONTH" (see AccountDeactivation.OPTIONS). */
    val duration: String,
)

data class DeleteUserRequest(
    /** Left out when the user picked no reason (Gson skips nulls). */
    val reasonId: Int? = null,
)

data class AccountStatusPayload(
    val accountStatus: String? = null,
    val duration: String? = null,
    val deactivatedAt: String? = null,
    val deactivatedUntil: String? = null,
    val deletionRequestedAt: String? = null,
    val deletionScheduledAt: String? = null,
    val restoreDays: Int? = null,
)

data class AccountStatusResponse(
    val code: Int? = null,
    val error: Boolean? = null,
    val message: String? = null,
    val payload: AccountStatusPayload? = null,
) {
    fun ok(): Boolean = error == false && (code == null || code == 200)
}
