package com.app.hihlo.model.chat_conversation

import com.google.gson.annotations.SerializedName

/** POST chat/conversations. */
data class CreateConversationRequest(
    @SerializedName("participant_id") val participantId: Int,
)

data class CreateConversationResponse(
    val error: Boolean? = null,
    val code: Int? = null,
    val status: Int? = null,
    val message: String? = null,
    val payload: Payload? = null,
) {
    data class Payload(
        @SerializedName("conversation_id") val conversationId: Long? = null,
        @SerializedName("conversation_type") val conversationType: String? = null,
        @SerializedName("is_new") val isNew: Boolean? = null,
    )
}

/** GET chat/conversations-list?page=&limit= */
data class ConversationListResponse(
    val error: Boolean? = null,
    val code: Int? = null,
    val status: Int? = null,
    val message: String? = null,
    val payload: Payload? = null,
) {
    data class Payload(
        val conversations: List<Conversation>? = null,
        val pagination: Pagination? = null,
    )

    data class Pagination(
        val page: Int? = null,
        val limit: Int? = null,
        val total: Int? = null,
        @SerializedName("total_pages") val totalPages: Int? = null,
        @SerializedName("has_more") val hasMore: Boolean? = null,
    )
}

data class Conversation(
    @SerializedName("conversation_id") val conversationId: Long? = null,
    @SerializedName("conversation_type") val conversationType: String? = null,
    @SerializedName("participant_id") val participantId: Int? = null,
    @SerializedName("participant_name") val participantName: String? = null,
    @SerializedName("participant_username") val participantUsername: String? = null,
    @SerializedName("participant_image") val participantImage: String? = null,
    @SerializedName("last_message_id") val lastMessageId: Long? = null,
    @SerializedName("last_message_sender_id") val lastMessageSenderId: Int? = null,
    @SerializedName("last_message_type") val lastMessageType: String? = null,
    @SerializedName("last_message") val lastMessage: String? = null,
    @SerializedName("last_message_at") val lastMessageAt: String? = null,
    @SerializedName("is_last_message_mine") val isLastMessageMine: Int? = null,
    @SerializedName("unread_count") val unreadCount: Int? = null,
)

/** The saved message in the message_sent and new_message socket events. */
data class SocketMessage(
    val id: Long = 0,
    @SerializedName("conversation_id") val conversationId: Long = 0,
    @SerializedName("sender_id") val senderId: Int = 0,
    @SerializedName("message_type") val messageType: String? = null,
    val message: String? = null,
    @SerializedName("reply_to_message_id") val replyToMessageId: Long? = null,
    @SerializedName("created_at") val createdAt: String? = null,
)
