package com.app.hihlo.model.get_recent_chat.response

import com.app.hihlo.model.get_profile.UserDetailsX
import com.google.gson.annotations.SerializedName

data class RecentChat(
    val chatCreatedAt: String? = null,
    val chatId: Int? = null,
    val chatUpdatedAt: String? = null,
    val fromUserId: Int? = null,
    val message: String? = null,
    val readStatus: String? = null,
    val toUserId: Int? = null,
    val messageSentBy: Int? = null,
    val userDetails: UserDetailsX? = null,
    /**
     * Chats tab (Ajay screenshots 2026-12-15). OPTIONAL fields the backend does not send yet:
     * the app works without them (unread = last message from them and not read; archive from
     * conversations-list or this phone) and uses them as soon as recent-chats includes them.
     */
    @SerializedName("unreadCount", alternate = ["unread_count", "unreadMessages", "unread_messages"])
    val unreadCount: Int? = null,
    @SerializedName("isArchived", alternate = ["is_archived", "archived"])
    val isArchived: Int? = null,
    /** "Mark as Unread" on this phone; not from the server. */
    @Transient
    val markedUnread: Boolean = false,
)
