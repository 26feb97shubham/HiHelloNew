package com.app.hihlo.model.notification.request

/**
 * Body of POST notification-delete (backend update, Ajay 2026-12-20). One call for
 * one or many selected rows:
 * {"notifications": [{"id": 101, "source": "notification"}, {"id": 102, "source": "group"}]}
 * id and source come straight from the notification list row (id, notification_source).
 */
data class DeleteNotificationRequest(
    val notifications: List<Item>,
) {
    data class Item(
        val id: Int,
        val source: String?,
    )
}
