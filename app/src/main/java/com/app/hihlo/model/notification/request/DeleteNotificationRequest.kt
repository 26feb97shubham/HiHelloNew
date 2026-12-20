package com.app.hihlo.model.notification.request

/**
 * Body of POST notification-delete (backend update, Ajay 2026-12-20):
 * {"notification_id": 1452, "notification_source": "notification" | "group"}.
 * Both values come straight from the notification list row.
 */
data class DeleteNotificationRequest(
    val notification_id: Int,
    val notification_source: String?,
)
