package com.app.hihlo.ui.profile.model

/**
 * POST delete-account. The server reads reasonId today. [password] is sent from the new
 * Delete Account sheet (Ajay 2026-12-17) for when the backend checks it; null fields are not
 * sent (Gson skips nulls).
 */
data class DeleteAccountRequest(
    var reasonId: String? = null,
    var password: String? = null,
)
