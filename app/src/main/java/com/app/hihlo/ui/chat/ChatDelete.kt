package com.app.hihlo.ui.chat

import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import com.app.hihlo.HiHloApplication
import com.app.hihlo.model.get_recent_chat.response.RecentChat
import com.app.hihlo.model.save_recent_chat.request.SaveRecentChatRequest
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.await
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Deletes a whole chat from the Chats tab. The row goes away at once; the chat itself is deleted
 * when the Undo time is over or the Chats tab is left.
 *
 * - For me: only this phone's view of the chat and my own Firestore copy. The server is not told,
 *   because its delete-chats removes the chat for both people.
 * - For everyone: also delete-chats, their Firestore copy, and a mark that makes their app hide
 *   the texts the server still has (it can't delete a whole conversation yet).
 */
object ChatDelete {
    const val UNDO_MS = 5_000L
    private const val TAG = "ChatDelete"

    class Pending(
        val chat: RecentChat,
        val participantId: Int,
        val everyone: Boolean,
        val myId: Int,
        val token: String,
        /** Newest server time in the chat: what arrives later is not deleted. */
        val upTo: Long,
        /** The Firestore messages there were when Delete was tapped. */
        val messages: Deferred<List<DocumentReference>>,
    ) {
        val endsAt = SystemClock.elapsedRealtime() + UNDO_MS
    }

    private val _pending = MutableStateFlow<Pending?>(null)
    /** The delete that can still be undone. */
    val pending: StateFlow<Pending?> = _pending.asStateFlow()

    private val _hidden = MutableStateFlow<Set<Int>>(emptySet())
    /** People whose chat is being deleted. */
    val hidden: StateFlow<Set<Int>> = _hidden.asStateFlow()

    private var timer: Job? = null

    fun start(chat: RecentChat, everyone: Boolean, myId: Int, token: String) {
        val participantId = chat.userDetails?.id ?: return
        finishNow()
        val copies = if (everyone) listOf("${myId}_$participantId", "${participantId}_$myId") else listOf("${myId}_$participantId")
        _hidden.update { it + participantId }
        _pending.value = Pending(
            chat, participantId, everyone, myId, token, SocketChat.lastTime(participantId, chat),
            SocketChat.scope.async {
                copies.flatMap { copy ->
                    try {
                        FirebaseFirestore.getInstance().collection("Messages").document(copy).collection("chats")
                            .get().await().documents.map { it.reference }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "messages not read", e)
                        emptyList()
                    }
                }
            }
        )
        timer = SocketChat.scope.launch {
            delay(UNDO_MS)
            finishNow()
        }
    }

    fun undo() {
        val undone = _pending.value ?: return
        timer?.cancel()
        undone.messages.cancel()
        _pending.value = null
        _hidden.update { it - undone.participantId }
    }

    /** No more Undo: deletes the waiting chat. */
    fun finishNow() {
        val delete = _pending.value ?: return
        _pending.value = null
        SocketChat.scope.launch { run(delete) }
        timer?.cancel()
    }

    private suspend fun run(delete: Pending) {
        try {
            val chatId = delete.chat.chatId
            if (delete.everyone && chatId != null) {
                val answer = ApiRepository().deleteRecentChatApi(delete.token, SaveRecentChatRequest(toUserId = chatId.toString()))
                if (answer.status != 1 || answer.code != 200) return failed(answer.message)
                RTVariable.chat_recentList = RTVariable.chat_recentList.filter { it.chatId != chatId }
                RTVariable.chat_requestUsersList = RTVariable.chat_requestUsersList.filter { it.chatId != chatId }
            }
            SocketChat.clearChat(delete.participantId, delete.upTo)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "chat not deleted", e)
            return failed(null)
        } finally {
            _hidden.update { it - delete.participantId }
        }
        if (delete.everyone) {
            // Own coroutine: Firestore waits for its server when the phone is offline.
            SocketChat.scope.launch {
                try {
                    ChatReceipts.clearFor(delete.participantId.toString(), delete.myId.toString(), delete.upTo)
                } catch (e: Exception) {
                    Log.e(TAG, "the other phone was not told", e)
                }
            }
        }
        try {
            delete.messages.await().chunked(400).forEach { part ->
                FirebaseFirestore.getInstance().batch().apply { part.forEach { delete(it) } }.commit().await()
            }
        } catch (e: Exception) {
            Log.e(TAG, "messages not deleted", e)
            failed(null)
        }
    }

    private fun failed(message: String?) {
        Toast.makeText(
            HiHloApplication.appContext,
            message?.takeIf { it.isNotBlank() } ?: "Couldn't delete the chat. Please try again.",
            Toast.LENGTH_SHORT
        ).show()
    }
}
