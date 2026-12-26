package com.app.hihlo.utils

import com.app.hihlo.model.follow.response.FollowRequestsResponse
import com.app.hihlo.model.follow.response.FollowRequestsResponse.Request
import com.app.hihlo.model.notification.response.GetNotificationListResponse.Payload as Notif

/** The follow requests waiting for my answer (GET get-follow-requests) as rows of the Notifications page. */
object FollowRequests {

    const val TYPE = "FOLLOW_REQUEST"
    const val PENDING = "PENDING"
    const val ACCEPTED = "ACCEPTED"

    /** Marks a row that is a request, not a notification: its id must never go to notification-delete. */
    const val SOURCE = "follow_request"

    const val LIMIT = 50
    private const val MAX_PAGES = 40

    fun isRequestRow(row: Notif) = row.notification_source == SOURCE

    /**
     * Every waiting request, or null when the server didn't answer. The backend's example starts
     * at page 0 and calls it page 1, so pages 0 and 1 may be the same one: people already read
     * are skipped, and reading goes on until all of `total` are here.
     */
    suspend fun loadAll(getPage: suspend (Int) -> FollowRequestsResponse): List<Notif>? {
        val bySender = LinkedHashMap<Int, Notif>()
        for (page in 0 until MAX_PAGES) {
            val response = getPage(page)
            if (response.error || response.code != 200) return null
            val requests = response.payload?.requests.orEmpty()
            requests.mapNotNull(::toRow).forEach { bySender.putIfAbsent(it.sender_id!!, it) }
            val total = response.payload?.pagination?.total ?: bySender.size
            if (requests.isEmpty() || bySender.size >= total) break
        }
        return bySender.values.toList()
    }

    private fun toRow(request: Request): Notif? {
        val sender = request.user_id ?: return null
        if (request.request_status != null && !request.request_status.equals(PENDING, ignoreCase = true)) return null
        val name = request.name?.trim()?.takeIf { it.isNotEmpty() } ?: request.username?.trim().orEmpty().ifEmpty { "Someone" }
        return Notif(
            id = request.request_id ?: sender,
            notification_source = SOURCE,
            sender_id = sender,
            title = name,
            message = "$name requested to follow you.",
            notification_type = TYPE,
            created_at = request.requested_at,
            profile_image = request.profile_image,
            request_status = PENDING,
        )
    }

    /**
     * One list of [notifications] and [requests]. A request that is also a notification shows
     * once, with its buttons. An accepted request gives way to the server's own "started
     * following you" row once that is there.
     */
    fun merge(notifications: List<Notif>, requests: List<Notif>): List<Notif> {
        val senders = requests.mapNotNull { it.sender_id }.toSet()
        val others = notifications.filterNot { isRequest(it) && (it.sender_id in senders || isPending(it)) }
        val followers = others.filter { isFollow(it) }.groupBy { it.sender_id }
        val shown = requests.filterNot { request ->
            !isPending(request) && !request.acceptedNow &&
                followers[request.sender_id].orEmpty().any { !isOlder(it, request) }
        }
        return others.filterNot { row ->
            // Accepted just now: the request row is on screen, a second row for the same thing isn't needed.
            isFollow(row) && shown.any { it.sender_id == row.sender_id && it.acceptedNow && !isOlder(row, it) }
        } + shown
    }

    private fun isFollow(row: Notif) = row.notification_type.orEmpty().contains("FOLLOW", ignoreCase = true)

    private fun isPending(row: Notif) = row.request_status.equals(PENDING, ignoreCase = true)

    private fun isRequest(row: Notif) = isFollow(row) &&
        (row.notification_type.equals(TYPE, ignoreCase = true) ||
            row.message.orEmpty().contains("requested to follow", ignoreCase = true))

    private fun isOlder(row: Notif, than: Notif): Boolean {
        val time = TimeUtils.parseDate(row.last_activity_at ?: row.created_at) ?: return false
        val other = TimeUtils.parseDate(than.created_at) ?: return false
        return time.before(other)
    }
}
