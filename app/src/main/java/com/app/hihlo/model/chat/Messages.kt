package com.app.hihlo.model.chat

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

enum class MessageStatus {
    NOT_SENT, SENT, DELIVERED, SEEN
}

@Parcelize
data class Messages(
    val sender: String? = "",
    val senderId: String? = "",
    val senderName: String? = "",
    val receiver: String? = "",
    val message: String? = "",
    var time: String? = "",
    var date: String? = "",
    val messageType: String? = "",
    val messageId: String? = "",
    val url: String? = "",
    val paid: String? = "0",
    val repliedMessage: String? = "0",
    val duration: String? = "",
    /** Voice messages: loudness as digits (Voice); empty in older messages. */
    val waveform: String? = "",
    // Calls (ChatCall): how it went and its length; empty in older messages and until it is over.
    val callResult: String? = "",
    val callSeconds: String? = "",
    // Story replies / reactions / coins (StoryChat): the story's media and what was sent.
    val storyUrl: String? = "",
    val storyType: String? = "",
    val storyKind: String? = "",
    // Gifts (COIN): what was sent and its number on the server; empty in older messages.
    val giftName: String? = "",
    val giftQuantity: String? = "",
    val giftId: String? = "",
    /** Server time of the last edit; empty when the text was never edited. */
    val editedAt: String? = "",
    /** "1" when the text was forwarded from another chat. */
    val forwarded: String? = "",
    // Replies: the answered message (ReplyTo); empty in older messages.
    val replyToId: String? = "",
    val repliedSender: String? = "",
    val repliedType: String? = "",
    val repliedTime: String? = "",
    val repliedGiftName: String? = "",
    val repliedGiftQuantity: String? = "",
    /** Emoji by the id of the person who reacted. */
    val reactions: Map<String, String> = emptyMap(),
//    var reaction:  Map<String, Reaction> = mapOf(),
    var statusSent: String = MessageStatus.SENT.name
): Parcelable {

    val id: String get() = "$sender-$receiver-$message-$time"
}

const val FORWARDED = "1"

// Not inside the class: Firestore would take them for fields of the message.
val Messages.isEdited: Boolean get() = !editedAt.isNullOrEmpty()
val Messages.isForwarded: Boolean get() = forwarded == FORWARDED

private const val TYPING = "TYPING"

/** The "typing" bubble: a last row that is only on this phone. */
val Messages.isTyping: Boolean get() = messageType == TYPING

fun typingBubble(friendId: String, date: String?) =
    Messages(sender = friendId, date = date, messageType = TYPING, messageId = TYPING)
