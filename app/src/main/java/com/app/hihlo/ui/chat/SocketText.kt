package com.app.hihlo.ui.chat

import com.app.hihlo.enum.MediaType
import com.app.hihlo.model.chat.FORWARDED
import com.app.hihlo.model.chat.MessageStatus
import com.app.hihlo.model.chat.Messages
import com.app.hihlo.model.chat.isEdited
import com.app.hihlo.model.chat_conversation.SocketMessage
import com.app.hihlo.utils.ChatUtils
import java.text.SimpleDateFormat

/** Server text messages as the chat screen's [Messages]. */
object SocketText {
    private const val ID_PREFIX = "server_"
    /** Start of the id of a text that the server has not saved yet. */
    const val SENDING = "sending_"
    private const val TIME_FORMAT = "yyyy-MM-dd HH:mm:ss"

    /** The server's id of a chat message, null when the server does not have it. */
    fun serverId(message: Messages): Long? =
        message.messageId?.takeIf { it.startsWith(ID_PREFIX) }?.removePrefix(ID_PREFIX)?.toLongOrNull()

    fun toChatMessage(message: SocketMessage, userId: String, friendId: String, quote: String?): Messages {
        val mine = message.senderId.toString() == userId
        return create(
            id = ID_PREFIX + message.id,
            sender = if (mine) userId else friendId,
            receiver = if (mine) friendId else userId,
            text = message.message.orEmpty(),
            time = phoneTime(message.createdAt),
            quote = quote,
            status = MessageStatus.SENT
        ).copy(
            editedAt = if (message.isEdited == 1) editTime(message) else "",
            forwarded = if (message.forwardedFromMessageId != null) FORWARDED else "",
            replyToId = message.replyToMessageId?.let { ID_PREFIX + it }.orEmpty()
        )
    }

    fun editTime(message: SocketMessage): String =
        message.updatedAt?.takeIf { it.isNotBlank() } ?: message.createdAt.orEmpty().ifBlank { "0" }

    /** [message] with the text of [edit], unless it already has this or a later one. */
    fun withEdit(message: Messages, edit: SocketMessage): Messages {
        val editedAt = editTime(edit)
        if (message.isEdited && millis(message.editedAt) >= millis(editedAt)) return message
        return message.copy(message = edit.message.orEmpty(), editedAt = editedAt)
    }

    private fun millis(time: String?) = ChatListRules.parse(time)?.time ?: 0

    fun sending(id: String, userId: String, friendId: String, text: String, replyTo: Messages?): Messages {
        val message = create(id, userId, friendId, text, ChatUtils.getTime(), quote = null, MessageStatus.NOT_SENT)
        return if (replyTo == null) message else ReplyTo.answering(message, replyTo)
    }

    private fun create(
        id: String, sender: String, receiver: String, text: String, time: String, quote: String?, status: MessageStatus
    ) = Messages(
        sender = sender,
        receiver = receiver,
        message = text,
        time = time,
        date = ChatUtils.getDay(time, TIME_FORMAT),
        messageType = if (quote == null) MediaType.TEXT.name else MediaType.REPLY.name,
        messageId = id,
        repliedMessage = quote ?: "0",
        statusSent = status.name
    )

    /** Server time (UTC) in the phone's own time, the way Firestore messages keep it. */
    private fun phoneTime(createdAt: String?): String =
        ChatListRules.parse(createdAt)?.let { SimpleDateFormat(TIME_FORMAT).format(it) } ?: ChatUtils.getTime()
}
