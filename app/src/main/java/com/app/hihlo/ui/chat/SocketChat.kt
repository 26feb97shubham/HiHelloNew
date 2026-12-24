package com.app.hihlo.ui.chat

import android.content.Context
import android.util.Log
import com.app.hihlo.HiHloApplication
import com.app.hihlo.model.chat_conversation.Conversation
import com.app.hihlo.model.chat_conversation.SocketMessage
import com.app.hihlo.model.get_profile.UserDetailsX
import com.app.hihlo.model.get_recent_chat.response.RecentChat
import com.app.hihlo.network_call.SocketManager
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import retrofit2.HttpException

/**
 * Text messages over the shared socket ([SocketManager]) and the server's conversation list.
 *
 * The server has no message history, read status or delete API yet, so:
 * - text messages are also kept in Firestore (ChatViewModel), which stays the chat's history;
 * - "read up to" and "deleted up to" are remembered on this phone.
 *
 * Main thread only.
 */
object SocketChat {
    private const val TAG = "SocketChat"
    private const val PAGE_SIZE = 20
    private const val CONNECT_TIMEOUT_MS = 10_000L
    private const val ANSWER_TIMEOUT_MS = 15_000L

    /** [message] can be shown to the user. */
    class SendException(override val message: String) : Exception(message)

    /** Outlives the screens, so a message still goes out when the chat is closed right after Send. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val gson = Gson()
    private val repository = ApiRepository()

    private var userId = 0
    private var token = ""

    /** Conversations by the other person's id. */
    private val conversations = HashMap<Int, Conversation>()
    private val conversationIds = HashMap<Int, Long>()
    private val listLock = Mutex()
    private var loadedPages = 0
    /** People the Chats tab has already looked for in recent-chats (see ChatListFragment). */
    val lookedUp = mutableSetOf<Int>()

    var hasMore = false
        private set

    /** The person whose chat is on screen; their messages count as read. */
    private var openChat: Int? = null

    private val _messages = MutableSharedFlow<SocketMessage>(extraBufferCapacity = 64)
    /** Messages from other people, and mine sent from another device. */
    val messages: SharedFlow<SocketMessage> = _messages.asSharedFlow()

    private val _listChanged = signal()
    val listChanged: SharedFlow<Unit> = _listChanged.asSharedFlow()

    private val _unknownChat = signal()
    /** A message arrived for a conversation that is not loaded: the list must be fetched again. */
    val unknownChat: SharedFlow<Unit> = _unknownChat.asSharedFlow()

    private fun signal() =
        MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    // ── Account ──────────────────────────────────────────────────────────────────────────────

    /** Starts empty when another account is logged in. False when nobody is. */
    private fun useCurrentAccount(): Boolean {
        val context = HiHloApplication.appContext ?: return false
        val login = Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload
        val id = login?.userId ?: 0
        if (id != userId) {
            userId = id
            conversations.clear()
            conversationIds.clear()
            loadedPages = 0
            lookedUp.clear()
            hasMore = false
            openChat = null
        }
        token = "Bearer " + login?.authToken.orEmpty()
        return id != 0
    }

    // ── Conversations ────────────────────────────────────────────────────────────────────────

    suspend fun conversationId(participantId: Int): Long {
        if (!useCurrentAccount()) throw SendException("Please log in again.")
        conversationIds[participantId]?.let { return it }
        val account = userId
        val response = try {
            repository.getOrCreateConversationApi(token, participantId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "get/create conversation failed", e)
            throw SendException(serverMessage(e) ?: "Message not sent. Check your connection.")
        }
        val id = response.payload?.conversationId
        if (response.error == true || id == null) {
            throw SendException(response.message?.takeIf { it.isNotBlank() } ?: "Message not sent.")
        }
        if (account == userId) conversationIds[participantId] = id
        return id
    }

    fun knownConversationId(participantId: Int): Long? = conversationIds[participantId]

    /** Loads the newest page again. False when the server did not give it. */
    suspend fun refresh(): Boolean = load(first = true)

    suspend fun loadNextPage() {
        if (hasMore && !listLock.isLocked) load(first = false)
    }

    private suspend fun load(first: Boolean): Boolean = listLock.withLock {
        if (!useCurrentAccount()) return@withLock false
        val account = userId
        val page = if (first) 1 else loadedPages + 1
        val payload = try {
            repository.getConversationsApi(token, page, PAGE_SIZE).takeIf { it.error != true }?.payload
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "conversation list failed", e)
            null
        }
        if (payload == null || account != userId) return@withLock false
        val before = conversations.toMap()
        payload.conversations.orEmpty().forEach(::store)
        if (page > loadedPages) {
            loadedPages = page
            hasMore = payload.pagination?.hasMore == true
        }
        openChat?.let(::markRead)
        if (conversations != before) _listChanged.tryEmit(Unit)
        true
    }

    private fun store(fetched: Conversation) {
        val participantId = fetched.participantId ?: return
        fetched.conversationId?.let { conversationIds[participantId] = it }
        val current = conversations[participantId]
        // A message can arrive on the socket while the list is on its way.
        if ((current?.lastMessageId ?: 0) > (fetched.lastMessageId ?: 0)) return
        conversations[participantId] = fetched
        finishDelete(participantId, fetched)
        // The server's count went down, so it was reset there: count from the new value.
        val mark = readMark(participantId)
        val count = fetched.unreadCount ?: 0
        if (count < mark.count) saveReadMark(participantId, mark.copy(count = count))
    }

    // ── Socket events ────────────────────────────────────────────────────────────────────────

    private class Outgoing(val conversationId: Long, val text: String) {
        val answer = CompletableDeferred<SocketMessage>()
    }

    private val sendLock = Mutex()
    private var outgoing: Outgoing? = null
    /** An earlier send got no answer in time, so an old message_sent may still come. */
    private var lateAnswerPossible = false

    val isSending: Boolean get() = sendLock.isLocked

    suspend fun awaitSent() = sendLock.withLock { }

    /**
     * Sends one text and returns the message as the server saved it. One at a time: the
     * server's answers do not say which send they belong to.
     *
     * @throws SendException when it was not sent.
     */
    suspend fun sendText(participantId: Int, text: String, replyToMessageId: Long?): SocketMessage {
        val connectBy = System.currentTimeMillis() + CONNECT_TIMEOUT_MS
        return sendLock.withLock {
            val conversationId = conversationId(participantId)
            val account = userId
            val wait = (connectBy - System.currentTimeMillis()).coerceAtLeast(0)
            if (!SocketManager.awaitConnected(wait) || !useCurrentAccount() || account != userId) {
                throw SendException("Message not sent. Check your connection.")
            }
            val current = Outgoing(conversationId, text)
            outgoing = current
            try {
                SocketManager.emit("send_message", JSONObject().apply {
                    put("conversation_id", conversationId)
                    put("message_type", "TEXT")
                    put("message", text)
                    put("reply_to_message_id", replyToMessageId ?: JSONObject.NULL)
                })
                withTimeoutOrNull(ANSWER_TIMEOUT_MS) { current.answer.await() } ?: run {
                    lateAnswerPossible = true
                    throw SendException("Message not sent. Check your connection.")
                }
            } finally {
                outgoing = null
            }
        }
    }

    fun onMessageSent(response: JSONObject) {
        if (!response.optBoolean("success", true)) return onMessageError(response)
        val message = parse(response) ?: return
        if (!useCurrentAccount()) return
        record(message)
        val current = outgoing
        val answersCurrent = current != null && current.conversationId == message.conversationId &&
            (!lateAnswerPossible || current.text == message.message)
        if (current != null && answersCurrent) {
            current.answer.complete(message)
        } else {
            lateAnswerPossible = false
            _messages.tryEmit(message)
        }
    }

    fun onNewMessage(response: JSONObject) {
        val message = parse(response) ?: return
        if (!useCurrentAccount()) return
        record(message)
        _messages.tryEmit(message)
    }

    fun onMessageError(response: JSONObject) {
        Log.e(TAG, "message_error: $response")
        val text = response.optString("message").ifBlank { "Message not sent." }
        outgoing?.answer?.completeExceptionally(SendException(text))
    }

    private fun parse(response: JSONObject): SocketMessage? = try {
        response.optJSONObject("data")
            ?.let { gson.fromJson(it.toString(), SocketMessage::class.java) }
            ?.takeIf { it.id > 0 && it.conversationId > 0 }
    } catch (e: Exception) {
        Log.e(TAG, "unreadable message: $response", e)
        null
    }

    /** Puts a new message on its conversation, so the Chats tab changes without a reload. */
    private fun record(message: SocketMessage) {
        val mine = message.senderId == userId
        val participantId = if (mine) {
            conversationIds.entries.firstOrNull { it.value == message.conversationId }?.key
        } else {
            message.senderId.also { conversationIds[it] = message.conversationId }
        }
        val current = participantId?.let { conversations[it] }
        if (participantId == null || current == null) {
            _unknownChat.tryEmit(Unit)
            return
        }
        if (message.id <= (current.lastMessageId ?: 0)) return
        conversations[participantId] = current.copy(
            lastMessageId = message.id,
            lastMessageSenderId = message.senderId,
            lastMessageType = message.messageType,
            lastMessage = message.message,
            lastMessageAt = message.createdAt,
            isLastMessageMine = if (mine) 1 else 0,
            unreadCount = (current.unreadCount ?: 0) + if (mine) 0 else 1
        )
        if (openChat == participantId) markRead(participantId)
        _listChanged.tryEmit(Unit)
    }

    // ── Read / deleted, kept on this phone ───────────────────────────────────────────────────

    /** Read up to [messageId], when the server's unread count was [count]. */
    private data class ReadMark(val messageId: Long, val count: Int)

    private fun prefs() = HiHloApplication.appContext
        ?.getSharedPreferences("socket_chat_$userId", Context.MODE_PRIVATE)

    private fun readMark(participantId: Int): ReadMark {
        val parts = prefs()?.getString("read_$participantId", null)?.split(",")
        return ReadMark(parts?.getOrNull(0)?.toLongOrNull() ?: 0, parts?.getOrNull(1)?.toIntOrNull() ?: 0)
    }

    private fun saveReadMark(participantId: Int, mark: ReadMark) {
        prefs()?.edit()?.putString("read_$participantId", "${mark.messageId},${mark.count}")?.apply()
    }

    private fun markRead(participantId: Int) {
        val conversation = conversations[participantId] ?: return
        saveReadMark(participantId, ReadMark(conversation.lastMessageId ?: 0, conversation.unreadCount ?: 0))
    }

    private fun unread(participantId: Int, conversation: Conversation): Int {
        val mark = readMark(participantId)
        if (conversation.isLastMessageMine == 1 || (conversation.lastMessageId ?: 0) <= mark.messageId) return 0
        val count = conversation.unreadCount ?: 0
        return if (count > mark.count) count - mark.count else count
    }

    fun onChatOpened(participantId: Int) {
        if (!useCurrentAccount()) return
        openChat = participantId
        if (conversations.containsKey(participantId)) {
            markRead(participantId)
        } else {
            // Opened from a notification or a profile, before the Chats tab loaded the list.
            scope.launch {
                refresh()
                markRead(participantId)
            }
        }
    }

    fun onChatClosed() {
        openChat = null
    }

    /** The chat was deleted: its row stays away until a newer message arrives. */
    fun onChatDeleted(participantId: Int) {
        if (!useCurrentAccount()) return
        val lastId = conversations[participantId]?.lastMessageId
        if (lastId == null) {
            // On a page that is not loaded yet: store() finishes this when it comes.
            prefs()?.edit()?.putLong("deleted_at_$participantId", System.currentTimeMillis())?.apply()
            return
        }
        prefs()?.edit()?.putLong("deleted_$participantId", lastId)?.apply()
        markRead(participantId)
        _listChanged.tryEmit(Unit)
    }

    private fun finishDelete(participantId: Int, conversation: Conversation) {
        val deletedAt = prefs()?.getLong("deleted_at_$participantId", 0) ?: 0
        if (deletedAt == 0L) return
        val lastAt = ChatListRules.parse(conversation.lastMessageAt)?.time ?: 0
        prefs()?.edit()?.apply {
            if (lastAt <= deletedAt) putLong("deleted_$participantId", conversation.lastMessageId ?: 0)
            putLong("deleted_at_$participantId", 0)
        }?.apply()
    }

    private fun isDeleted(participantId: Int, conversation: Conversation) =
        (conversation.lastMessageId ?: 0) <= (prefs()?.getLong("deleted_$participantId", 0) ?: 0)

    // ── Chats tab ────────────────────────────────────────────────────────────────────────────

    /**
     * recent-chats rows with the conversation's last message, time and unread count where the
     * conversation is newer. Photos, voice notes, coins and calls are only in recent-chats.
     */
    fun withLatest(chats: List<RecentChat>): List<RecentChat> {
        if (!useCurrentAccount()) return chats
        return chats.map { chat ->
            val participantId = chat.userDetails?.id
            val conversation = conversations[participantId]
            if (participantId == null || conversation == null || isDeleted(participantId, conversation)) chat
            else latest(chat, participantId, conversation)
        }
    }

    private fun latest(chat: RecentChat, participantId: Int, conversation: Conversation): RecentChat {
        val sentAt = ChatListRules.parse(conversation.lastMessageAt)?.time ?: return chat
        val savedAt = ChatListRules.parse(chat.chatUpdatedAt)?.time ?: 0
        val sameMessage = chat.message?.trim() == conversation.lastMessage?.trim()
        if (!sameMessage && sentAt < savedAt) return chat
        return chat.copy(
            message = conversation.lastMessage,
            messageSentBy = conversation.lastMessageSenderId,
            chatUpdatedAt = if (sentAt > savedAt) conversation.lastMessageAt else chat.chatUpdatedAt,
            readStatus = if (sameMessage) chat.readStatus else "unread",
            unreadCount = unread(participantId, conversation)
        )
    }

    /** Conversations with people who have no recent-chats row. */
    fun chatsWithout(participantIds: Set<Int>): List<RecentChat> {
        if (!useCurrentAccount()) return emptyList()
        return conversations.filter { (id, conversation) ->
            id !in participantIds && !isDeleted(id, conversation)
        }.map { (id, conversation) ->
            RecentChat(
                message = conversation.lastMessage,
                messageSentBy = conversation.lastMessageSenderId,
                chatUpdatedAt = conversation.lastMessageAt,
                readStatus = "unread",
                unreadCount = unread(id, conversation),
                userDetails = UserDetailsX(
                    id = id,
                    name = conversation.participantName,
                    username = conversation.participantUsername,
                    profileImage = conversation.participantImage
                )
            )
        }
    }

    private fun serverMessage(e: Exception): String? = try {
        (e as? HttpException)?.response()?.errorBody()?.string()
            ?.let { JSONObject(it).optString("message") }?.takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }
}
