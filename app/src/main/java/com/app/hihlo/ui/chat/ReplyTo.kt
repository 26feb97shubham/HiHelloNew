package com.app.hihlo.ui.chat

import com.app.hihlo.enum.MediaType
import com.app.hihlo.model.chat.Messages

/** The message that a reply answers. */
object ReplyTo {

    /** What [message] says in one line: its text, or what kind of message it is. */
    fun preview(message: Messages): String = when (message.messageType) {
        MediaType.TEXT.name, MediaType.REPLY.name -> message.message.orEmpty()
        MediaType.COIN.name -> ChatGift.from(message).title
        else -> nameOf(message.messageType) ?: message.message.orEmpty()
    }

    private fun nameOf(type: String?) = when (type) {
        MediaType.IMAGE.name -> "Photo"
        MediaType.VIDEO.name -> "Video"
        MediaType.AUDIO.name -> "Voice message"
        MediaType.DOCUMENT.name -> "File"
        MediaType.CALL.name -> "Call"
        else -> null
    }

    /** "repliedMessage", also shown by older app versions. */
    fun text(message: Messages): String = message.message?.takeIf { it.isNotEmpty() } ?: message.messageType.orEmpty()

    /** Extra Firestore fields of a reply to [message], so both phones can draw it. */
    fun fields(message: Messages): Map<String, Any> = mapOf(
        "replyToId" to message.messageId.orEmpty(),
        "repliedSender" to message.sender.orEmpty(),
        "repliedType" to message.messageType.orEmpty(),
        "repliedTime" to message.time.orEmpty(),
        "repliedGiftName" to message.giftName.orEmpty(),
        "repliedGiftQuantity" to message.giftQuantity.orEmpty()
    )

    /** [reply] as an answer to [message]. */
    fun answering(reply: Messages, message: Messages): Messages = reply.copy(
        messageType = MediaType.REPLY.name,
        repliedMessage = text(message),
        replyToId = message.messageId,
        repliedSender = message.sender,
        repliedType = message.messageType,
        repliedTime = message.time,
        repliedGiftName = message.giftName,
        repliedGiftQuantity = message.giftQuantity
    )

    /**
     * The answered message of the reply at [position], null when that is no reply. Its sender is
     * empty when nobody knows it any more (old replies only kept the text).
     */
    fun original(messages: List<Messages>, position: Int): Messages? {
        val reply = messages[position]
        if (reply.messageType != MediaType.REPLY.name) return null
        val id = reply.replyToId
        if (!id.isNullOrEmpty()) messages.firstOrNull { it.messageId == id }?.let { return it }
        val text = reply.repliedMessage.orEmpty()
        if (!reply.repliedSender.isNullOrEmpty()) return Messages(
            sender = reply.repliedSender,
            message = text,
            messageType = reply.repliedType,
            time = reply.repliedTime,
            giftName = reply.repliedGiftName,
            giftQuantity = reply.repliedGiftQuantity
        )
        val earlier = messages.subList(0, position)
        return earlier.lastOrNull { text.isNotBlank() && text(it) == text }
            ?: Messages(message = nameOf(text) ?: text, messageType = MediaType.TEXT.name)
    }
}
