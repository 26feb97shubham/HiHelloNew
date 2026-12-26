package com.app.hihlo.utils

import com.app.hihlo.model.follow.response.AccountPrivacyResponse
import com.app.hihlo.model.follow.response.FollowRequestsResponse
import com.app.hihlo.model.notification.response.GetNotificationListResponse.Payload
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FollowRequestsTest {

    private fun page(total: Int, vararg people: Int) = FollowRequestsResponse(
        code = 200,
        payload = FollowRequestsResponse.Payload(
            people.map { FollowRequestsResponse.Request(it + 800, it, "PENDING", "2026-12-26T10:17:40.000Z", "P$it") },
            FollowRequestsResponse.Pagination(total)
        )
    )

    private fun load(getPage: (Int) -> FollowRequestsResponse) = runBlocking { FollowRequests.loadAll { getPage(it) } }

    private fun follower(sender: Int, time: String) = Payload(
        id = sender, notification_source = "notification", sender_id = sender, notification_type = "FOLLOW",
        message = "P$sender started following you.", created_at = time
    )

    @Test
    fun `reads the backend's sample answers`() {
        val saved = Gson().fromJson(
            """{"error":false,"code":200,"status":true,"message":"ok","payload":{"is_private":1}}""",
            AccountPrivacyResponse::class.java
        )
        assertEquals(1, saved.payload?.is_private)
        val requests = Gson().fromJson(
            """{"error":false,"code":200,"status":1,"message":"ok","payload":{"requests":[{"request_id":826,"user_id":2,
            "following_id":127,"request_status":"PENDING","requested_at":"2026-12-26T10:17:40.000Z","name":"vishesh singh",
            "username":"visheshsingh113","profile_image":"https://x/p.png","is_verified":"2"}],
            "pagination":{"current_page":1,"limit":10,"total":1,"total_pages":1}}}""",
            FollowRequestsResponse::class.java
        )
        val row = load { requests }!!.single()
        assertEquals(2, row.sender_id)
        assertEquals("vishesh singh requested to follow you.", row.message)
    }

    @Test
    fun `reads all pages whether the first is 0 or 1`() {
        val pages = listOf(page(5, 1, 2), page(5, 3, 4), page(5, 5))
        assertEquals(listOf(1, 2, 3, 4, 5), load { pages[it] }!!.map { it.sender_id })
        assertEquals(listOf(1, 2, 3, 4, 5), load { pages[(it - 1).coerceAtLeast(0)] }!!.map { it.sender_id })
    }

    @Test
    fun `a failed answer is not an empty list`() {
        assertNull(load { FollowRequestsResponse(error = true, code = 500) })
        assertEquals(emptyList<Payload>(), load { page(0) })
    }

    @Test
    fun `a request that is also a notification shows once`() {
        val requests = load { page(1, 1) }!!
        val twin = follower(1, "2026-12-26T10:17:40.000Z").copy(message = "P1 requested to follow you.")
        val answered = twin.copy(id = 9, sender_id = 9, notification_type = "FOLLOW_REQUEST", request_status = "PENDING")
        assertEquals(requests, FollowRequests.merge(listOf(twin, answered), requests))
    }

    @Test
    fun `an accepted request gives way to the new follower row, not to an old one`() {
        val justNow = load { page(1, 1) }!!.map { it.copy(request_status = "ACCEPTED", acceptedNow = true) }
        val before = follower(1, "2026-12-01T10:00:00.000Z")
        val after = follower(1, "2026-12-26T11:00:00.000Z")
        assertEquals(justNow, FollowRequests.merge(listOf(after), justNow))
        val later = justNow.map { it.copy(acceptedNow = false) }
        assertEquals(listOf(after), FollowRequests.merge(listOf(after), later))
        assertEquals(listOf(before) + later, FollowRequests.merge(listOf(before), later))
    }
}
