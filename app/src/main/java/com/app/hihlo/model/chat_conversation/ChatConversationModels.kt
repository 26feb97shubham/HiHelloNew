package com.app.hihlo.model.chat_conversation

import com.google.gson.JsonElement
import com.google.gson.JsonPrimitive
import com.google.gson.annotations.SerializedName

/** POST chat/conversations. */
data class CreateConversationRequest(
    @SerializedName("participant_id") val participantId: Int,
)

data class CreateConversationResponse(
    val error: Boolean? = null,
    val message: String? = null,
    val payload: Payload? = null,
) {
    data class Payload(
        @SerializedName("conversation_id") val conversationId: Long? = null,
        @SerializedName("conversation_type") val conversationType: String? = null,
        @SerializedName("is_new") val isNew: Boolean? = null,
    )
}

/** POST chat/conversations/{conversationId}/archive: 1 = archive, 0 = move back to the inbox. */
data class ArchiveConversationRequest(
    @SerializedName("is_archived") val isArchived: Int,
)

/** DELETE chat/conversations/{conversationId}: "ME" or "EVERYONE", as for a single message. */
data class DeleteConversationRequest(
    @SerializedName("delete_type") val deleteType: String,
)

data class ConversationActionResponse(
    val error: Boolean? = null,
    val code: Int? = null,
    val message: String? = null,
)

/** GET chat/conversations-list?page=&limit= */
data class ConversationListResponse(
    val error: Boolean? = null,
    val message: String? = null,
    val payload: Payload? = null,
) {
    data class Payload(
        val conversations: List<Conversation>? = null,
        val pagination: ChatPagination? = null,
    )
}

/** GET chat/conversations/{conversationId}/messages?page=&limit= */
data class ConversationMessagesResponse(
    val error: Boolean? = null,
    val message: String? = null,
    val payload: Payload? = null,
) {
    data class Payload(
        val messages: List<SocketMessage>? = null,
        val pagination: ChatPagination? = null,
    )
}

/**
 * The chat APIs name these fields in two ways. Their "status" is left out of the answers above:
 * it is a number in one API and true / false in another.
 */
data class ChatPagination(
    @SerializedName("total_pages", alternate = ["totalPages"]) val totalPages: Int? = null,
    @SerializedName("has_more", alternate = ["hasNextPage"]) val hasMore: Boolean? = null,
)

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
    @SerializedName("unread_count") val unreadCount: Int? = null,
    /** Read as it comes (1 / 0 or true / false), so the list opens either way. See [archived]. */
    @SerializedName("is_archived") val isArchived: JsonElement? = null,
) {
    /** Null when the server does not say. */
    val archived: Boolean?
        get() = (isArchived as? JsonPrimitive)?.let { if (it.isBoolean) it.asBoolean else it.asString == "1" }
}

/** A saved message, in the socket events and in the history. */
data class SocketMessage(
    val id: Long = 0,
    @SerializedName("conversation_id") val conversationId: Long = 0,
    @SerializedName("sender_id") val senderId: Int = 0,
    @SerializedName("message_type") val messageType: String? = null,
    val message: String? = null,
    @SerializedName("reply_to_message_id") val replyToMessageId: Long? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("is_deleted") val isDeleted: Int? = null,
    /** Text of the message this one answers; only in the history. */
    @SerializedName("reply_message") val replyMessage: String? = null,
    @SerializedName("is_edited") val isEdited: Int? = null,
    @SerializedName("forwarded_from_message_id") val forwardedFromMessageId: Long? = null,
    @SerializedName("updated_at") val updatedAt: String? = null,
)
