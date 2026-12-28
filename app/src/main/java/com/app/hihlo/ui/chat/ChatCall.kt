package com.app.hihlo.ui.chat

import android.util.Log
import com.app.hihlo.R
import com.app.hihlo.model.chat.Messages
import com.google.firebase.firestore.FirebaseFirestore

/**
 * A call in the chat (Ajay screenshots 2026-12-28). The caller's phone writes the CALL message
 * when it calls ("Audio Call" / "Video Call") and how it went when it is over, in both people's
 * copy: [RESULT] and [SECONDS]. Calls of older app versions have neither.
 */
class ChatCall(message: Messages, private val mine: Boolean) {

    enum class Result { ANSWERED, NO_ANSWER, DECLINED }

    val video = message.message.orEmpty().startsWith("video", ignoreCase = true)
    private val result = Result.entries.firstOrNull { it.name == message.callResult }
    private val seconds = message.callSeconds?.toLongOrNull()

    /** They called and I did not pick up. */
    val missed = !mine && result == Result.NO_ANSWER

    val title = when {
        missed -> if (video) "Missed video call" else "Missed audio call"
        else -> if (video) "Video call" else "Audio call"
    }

    val detail = when (result) {
        Result.ANSWERED -> seconds?.let(::length) ?: "Answered"
        Result.NO_ANSWER -> if (mine) "No answer" else "Tap to call back"
        Result.DECLINED -> if (mine) "Call declined" else "You declined"
        null -> if (mine) "Outgoing" else "Incoming"
    }

    val icon = when {
        missed -> if (video) R.drawable.ic_msg_video_missed else R.drawable.ic_msg_audio_missed
        result == Result.DECLINED -> if (video) R.drawable.ic_msg_video_declined else R.drawable.ic_msg_audio_declined
        mine -> if (video) R.drawable.ic_msg_video_out else R.drawable.ic_msg_audio_out
        else -> if (video) R.drawable.ic_msg_video_in else R.drawable.ic_msg_audio_in
    }

    companion object {
        /** Extra of the call screen: the id of the CALL message in the chat. */
        const val MESSAGE_ID = "callMessageId"
        private const val RESULT = "callResult"
        private const val SECONDS = "callSeconds"

        fun length(seconds: Long): String {
            fun count(n: Long, one: String, more: String) = "$n ${if (n == 1L) one else more}"
            val minutes = seconds / 60
            return when {
                minutes == 0L -> count(seconds, "sec", "secs")
                minutes < 60 -> count(minutes, "min", "mins")
                minutes % 60 == 0L -> count(minutes / 60, "hr", "hrs")
                else -> count(minutes / 60, "hr", "hrs") + " " + count(minutes % 60, "min", "mins")
            }
        }

        /** Both copies of the message; [seconds] once the call is over. */
        fun save(myId: String, friendId: String, messageId: String, result: Result, seconds: Long? = null) {
            val fields = buildMap<String, Any> {
                put(RESULT, result.name)
                seconds?.let { put(SECONDS, it.toString()) }
            }
            val messages = FirebaseFirestore.getInstance().collection("Messages")
            listOf("${myId}_$friendId", "${friendId}_$myId").forEach { chat ->
                messages.document(chat).collection("chats").document(messageId).update(fields)
                    .addOnFailureListener { Log.e("ChatCall", "call result not saved in $chat", it) }
            }
        }
    }
}
