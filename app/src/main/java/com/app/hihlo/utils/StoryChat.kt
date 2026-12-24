package com.app.hihlo.utils

import android.content.Context
import android.util.Log
import com.app.hihlo.enum.MediaType
import com.app.hihlo.model.deduct_chat_coin.DeductChatCoinRequest
import com.app.hihlo.model.save_recent_chat.request.SaveRecentChatRequest
import com.app.hihlo.model.staticModel.MIN_COINS_TO_INITIATE_CHAT
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.chat.SentGift
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.google.firebase.firestore.FirebaseFirestore
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import java.util.UUID

/**
 * Story reply / reaction / coin gift -> a normal chat message to the story owner, like
 * Instagram. Writes the same Firestore documents as ChatViewModel.sendMessage (both
 * Messages/{a_b}/chats copies + both recentChats rows) and calls save-recent-chat, so the
 * message shows up in the Chat list and inside the conversation on both phones.
 *
 * Text and emoji go as a REPLY message quoting [STORY_LABEL], so the chat shows it was a
 * reply to their story. Coins go as a COIN message, exactly like a gift sent in chat.
 *
 * The paid-chat rule of ChatFragment is kept: if this is the first message to that person
 * (chat-history isFirstTime == 1) you need MIN_COINS_TO_INITIATE_CHAT coins and the chat
 * coin is deducted. A gift is already paid for, so it skips that check.
 */
object StoryChat {

    const val STORY_LABEL = "Replied to your story"

    enum class Result { SENT, NEED_COINS, FAILED }

    /** The story a message answers. [kind] is KIND_REACTION, KIND_REPLY or KIND_COINS. */
    data class StoryRef(val url: String, val isVideo: Boolean, val kind: String)

    const val KIND_REACTION = "reaction"
    const val KIND_REPLY = "reply"
    const val KIND_COINS = "coins"

    suspend fun send(
        context: Context,
        toUserId: String,
        toName: String,
        toImage: String,
        message: String,
        messageType: String = MediaType.REPLY.name,
        availableCoins: Int? = null,
        chargeFirstMessage: Boolean = true,
        story: StoryRef? = null,
        gift: SentGift? = null
    ): Result {
        val me = Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload
        val myId = me?.userId?.toString().orEmpty()
        if (myId.isEmpty() || toUserId.isEmpty() || message.isBlank()) return Result.FAILED
        val token = "Bearer " + (me?.authToken ?: "")
        val repo = ApiRepository()

        if (chargeFirstMessage) {
            val firstTime = try {
                repo.checkChatHistoryApi(token, toUserId).payload.isFirstTime == 1
            } catch (e: Exception) {
                Log.e("StoryChat", "chat-history failed", e)
                false
            }
            if (firstTime) {
                if ((availableCoins ?: 0) < MIN_COINS_TO_INITIATE_CHAT) return Result.NEED_COINS
                try {
                    repo.deductCoinsOnChatApi(token, DeductChatCoinRequest(toUserId = toUserId))
                } catch (e: Exception) {
                    Log.e("StoryChat", "chat coin deduct failed", e)
                }
            }
        }

        return try {
            writeFirestore(
                sender = myId,
                receiver = toUserId,
                friendName = toName,
                friendImage = toImage,
                myName = me?.name ?: me?.fullName ?: "",
                myImage = me?.profileImage ?: "",
                messageType = messageType,
                message = message,
                story = story,
                gift = gift
            )
            try {
                val recent = if (messageType == MediaType.COIN.name) "$message Coins" else message
                repo.saveRecentChatApi(token, SaveRecentChatRequest(toUserId = toUserId, message = recent))
            } catch (e: Exception) {
                Log.e("StoryChat", "save-recent-chat failed", e)
            }
            Result.SENT
        } catch (e: Exception) {
            Log.e("StoryChat", "send failed", e)
            Result.FAILED
        }
    }

    /** Writes one message to both people's Firestore copies and both recentChats rows. */
    suspend fun writeFirestore(
        sender: String,
        receiver: String,
        friendName: String,
        friendImage: String,
        myName: String,
        myImage: String,
        messageType: String,
        message: String,
        story: StoryRef? = null,
        messageId: String = UUID.randomUUID().toString(),
        time: String = ChatUtils.getTime(),
        repliedMessage: String = STORY_LABEL,
        gift: SentGift? = null
    ) {
        val db = FirebaseFirestore.getInstance()
        val msg = hashMapOf<String, Any>(
            "sender" to sender,
            "receiver" to receiver,
            "message" to message,
            "time" to time,
            "statusSent" to "SENT",
            "messageType" to messageType,
            "messageId" to messageId
        )
        if (messageType == MediaType.REPLY.name) msg["repliedMessage"] = repliedMessage
        // Lets the chat draw it like Instagram: story thumbnail + "reacted to / replied to".
        if (story != null && story.url.isNotBlank()) {
            msg["storyUrl"] = story.url
            msg["storyType"] = if (story.isVideo) "V" else "I"
            msg["storyKind"] = story.kind
        }
        gift?.let { msg.putAll(it.fields()) }

        db.collection("Messages").document(sender + "_" + receiver)
            .collection("chats").document(messageId).set(msg).await()
        db.collection("Messages").document(receiver + "_" + sender)
            .collection("chats").document(messageId).set(msg).await()

        // My chat list row for them.
        val mine = hashMapOf<String, Any>(
            "friendId" to receiver,
            "time" to time,
            "sender" to sender,
            "message" to message,
            "friendImage" to friendImage,
            "name" to friendName,
            "person" to "you",
            "pinned" to "0",
            "archived" to "0",
            "messageType" to messageType
        )
        if (messageType == MediaType.REPLY.name) mine["repliedMessage"] = repliedMessage
        db.collection("recentChats").document(sender).collection("chats").document(receiver).set(mine).await()

        // Their chat list row for me.
        val theirRef = db.collection("recentChats").document(receiver).collection("chats").document(sender)
        val exists = try { theirRef.get().await().exists() } catch (_: Exception) { false }
        if (exists) {
            theirRef.update(
                "message", message,
                "time", time,
                "person", myName,
                "friendImage", myImage,
                "name", myName,
                "messageType", messageType
            ).await()
        } else {
            theirRef.set(
                hashMapOf<String, Any>(
                    "message" to message,
                    "time" to time,
                    "person" to myName,
                    "friendImage" to myImage,
                    "name" to myName,
                    "friendId" to sender,
                    "sender" to receiver,
                    "pinned" to "0",
                    "archived" to "0",
                    "messageType" to messageType
                )
            ).await()
        }
    }

    /** Small Task.await (the project has no kotlinx-coroutines-play-services). */
    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
        addOnCompleteListener { t ->
            val e = t.exception
            if (e != null) cont.resumeWithException(e)
            else if (t.isCanceled) cont.cancel()
            else @Suppress("UNCHECKED_CAST") cont.resume(t.result as T)
        }
    }
}
