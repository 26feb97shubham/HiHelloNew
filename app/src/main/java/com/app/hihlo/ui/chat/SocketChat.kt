package com.app.hihlo.ui.chat

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.app.hihlo.HiHloApplication
import com.app.hihlo.model.chat_conversation.Conversation
import com.app.hihlo.model.chat_conversation.ConversationActionResponse
import com.app.hihlo.model.chat_conversation.ConversationMessagesResponse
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
import retrofit2.Response

/**
 * Text messages over the shared socket ([SocketManager]) and the server's conversation list.
 *
 * Texts are also kept in Firestore (ChatViewModel), next to the photos, voice notes, gifts and
 * calls that are only there. The server does not list how far the other person has read, and a
 * deleted chat must stay away in Firestore too, so both are remembered on this phone.
 *
 * Main thread only.
 */
object SocketChat {
    private const val TAG = "SocketChat"
    private const val PAGE_SIZE = 20
    private const val CONNECT_TIMEOUT_MS = 10_000L
    private const val ANSWER_TIMEOUT_MS = 15_000L

    private const val DELETE_FAILED = "Message not deleted. Check your connection."
    private const val EDIT_FAILED = "Message not edited. Check your connection."
    private const val FORWARD_FAILED = "Message not forwarded. Check your connection."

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

    private val _deleted = MutableSharedFlow<Long>(extraBufferCapacity = 64)
    /** Ids of messages that were deleted, for me or for everyone. */
    val deleted: SharedFlow<Long> = _deleted.asSharedFlow()

    private val _edited = MutableSharedFlow<SocketMessage>(extraBufferCapacity = 64)
    /** Messages whose text was changed, by me or by someone else. */
    val edited: SharedFlow<SocketMessage> = _edited.asSharedFlow()

    private val _readChanged = signal()
    /** Someone read my messages: [readUpTo] has changed. */
    val readChanged: SharedFlow<Unit> = _readChanged.asSharedFlow()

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
            archived.clear()
            archiveChangedAt.clear()
            loadedPages = 0
            lookedUp.clear()
            readSent.clear()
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
        val startedAt = SystemClock.elapsedRealtime()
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
        payload.conversations.orEmpty().forEach { conversation ->
            store(conversation)
            storeArchived(conversation, startedAt)
        }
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

    // ── Archive / delete on the server ───────────────────────────────────────────────────────

    /** What the server says about a chat being archived, by the other person's id. */
    private val archived = HashMap<Int, Boolean>()
    private val archiveChangedAt = HashMap<Int, Long>()

    /** A list that was asked for before the last change can still have the old value. */
    private fun storeArchived(conversation: Conversation, askedAt: Long) {
        val participantId = conversation.participantId ?: return
        val value = conversation.archived ?: return
        if (askedAt > (archiveChangedAt[participantId] ?: -1)) archived[participantId] = value
    }

    /**
     * Archives the chat on the server, or moves it back to the inbox. False when the server can't
     * keep it: the API is not there yet, or there is no conversation with this person.
     *
     * @throws SendException when the server refused or was not reached.
     */
    suspend fun setArchivedOnServer(account: Int?, participantId: Int, archive: Boolean): Boolean {
        val id = conversationIdOrNull(participantId) ?: return false
        if (account != userId) return false
        val done = isDone { repository.archiveConversationApi(token, id, archive) }
        if (done && account == userId) {
            archived[participantId] = archive
            archiveChangedAt[participantId] = SystemClock.elapsedRealtime()
        }
        return done
    }

    /**
     * Deletes the conversation on the server. False when it has none, or no such API yet.
     *
     * @throws SendException when the server refused or was not reached.
     */
    suspend fun deleteOnServer(account: Int, participantId: Int, everyone: Boolean): Boolean {
        val id = conversationIdOrNull(participantId) ?: return false
        if (account != userId) return false
        return isDone { repository.deleteConversationApi(token, id, everyone) }
    }

    private suspend fun conversationIdOrNull(participantId: Int): Long? = try {
        conversationId(participantId)
    } catch (_: SendException) {
        null
    }

    /** False for 404: no such API, or no such conversation. */
    private suspend fun isDone(call: suspend () -> Response<ConversationActionResponse>): Boolean {
        val response = try {
            call()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "conversation not changed", e)
            throw SendException("")
        }
        if (response.code() == 404) return false
        if (!response.isSuccessful) throw SendException(serverMessage(HttpException(response)).orEmpty())
        val answer = response.body()
        if (answer?.error == true || answer?.code?.let { it !in 200..299 } == true) {
            throw SendException(answer?.message.orEmpty())
        }
        return true
    }

    // ── History ──────────────────────────────────────────────────────────────────────────────

    /** One page of the chat with [participantId], null when the server did not give it. */
    suspend fun historyPage(participantId: Int, page: Int): ConversationMessagesResponse.Payload? = try {
        val conversationId = conversationId(participantId)
        val account = userId
        repository.getConversationMessagesApi(token, conversationId, page, PAGE_SIZE)
            .takeIf { it.error != true && account == userId }?.payload
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "history failed", e)
        null
    }

    /** I deleted this chat after [message], so the message stays away. */
    fun isInDeletedChat(participantId: Int, message: SocketMessage): Boolean {
        if (message.id <= (prefs()?.getLong("deleted_$participantId", 0) ?: 0)) return true
        if (isCleared(participantId, message.createdAt)) return true
        val deletedAt = prefs()?.getLong("deleted_at_$participantId", 0) ?: 0
        return deletedAt > 0 && (ChatListRules.parse(message.createdAt)?.time ?: 0) <= deletedAt
    }

    // ── Read receipts ────────────────────────────────────────────────────────────────────────

    /** Newest message of theirs that the server was told I have read, by the other person's id. */
    private val readSent = HashMap<Int, Long>()

    /** A new connection: what was read is reported again, the last report may have been lost. */
    fun onConnected() = readSent.clear()

    /** The chat with [participantId] is on screen and shows their messages up to [messageId]. */
    fun sendRead(participantId: Int, messageId: Long) {
        val conversationId = conversationIds[participantId] ?: return
        if (!SocketManager.connected.value || messageId <= (readSent[participantId] ?: 0)) return
        readSent[participantId] = messageId
        SocketManager.emit("messages_read", JSONObject().put("conversation_id", conversationId))
    }

    fun onMessagesRead(response: JSONObject) {
        val data = response.optJSONObject("data") ?: return
        if (!response.optBoolean("success", true) || !useCurrentAccount()) return
        val reader = data.optInt("user_id")
        if (reader == userId) {
            // Read on another device of mine.
            val conversationId = data.optLong("conversation_id")
            conversationIds.entries.firstOrNull { it.value == conversationId }?.let { markRead(it.key) }
        } else {
            val upTo = data.optLong("last_read_message_id")
            if (reader == 0 || upTo <= readUpTo(reader)) return
            prefs()?.edit()?.putLong("their_read_$reader", upTo)?.apply()
            _readChanged.tryEmit(Unit)
        }
        _listChanged.tryEmit(Unit)
    }

    /** [participantId] has read my messages up to this id. */
    fun readUpTo(participantId: Int): Long = prefs()?.getLong("their_read_$participantId", 0) ?: 0

    // ── Typing ───────────────────────────────────────────────────────────────────────────────

    fun sendTyping(participantId: Int, typing: Boolean) {
        val conversationId = conversationIds[participantId] ?: return
        SocketManager.emit(
            if (typing) "typing_start" else "typing_stop",
            JSONObject().put("conversation_id", conversationId)
        )
    }

    // ── Socket events ────────────────────────────────────────────────────────────────────────

    private class Outgoing(val conversationId: Long, val text: String) {
        val answer = CompletableDeferred<SocketMessage>()
    }

    private val sendLock = Mutex()
    private var outgoing: Outgoing? = null

    /** A delete, edit or forward of [messageId] that waits for the event [answeredBy]. */
    private class Action(val answeredBy: String, val messageId: Long, val failedText: String) {
        var conversationId = 0L
        val answer = CompletableDeferred<SocketMessage?>()
    }

    private var action: Action? = null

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

    /**
     * Deletes one message, for me or (only my own message) for everyone.
     *
     * @throws SendException when it was not deleted.
     */
    suspend fun deleteMessage(participantId: Int, messageId: Long, everyone: Boolean) {
        perform("delete_message", Action("message_deleted", messageId, DELETE_FAILED), participantId) { conversationId ->
            put("conversation_id", conversationId)
            put("delete_type", if (everyone) "EVERYONE" else "ME")
        }
    }

    /**
     * Changes the text of my own message and returns it as the server saved it.
     *
     * @throws SendException when it was not changed.
     */
    suspend fun editMessage(participantId: Int, messageId: Long, text: String): SocketMessage =
        perform("edit_message", Action("message_edited", messageId, EDIT_FAILED), participantId) { conversationId ->
            put("conversation_id", conversationId)
            put("message", text)
        } ?: throw SendException(EDIT_FAILED)

    /**
     * Copies a text message into the chat with [toParticipantId] and returns the new message.
     *
     * @throws SendException when it was not forwarded.
     */
    suspend fun forwardMessage(messageId: Long, toParticipantId: Int): SocketMessage =
        perform("forward_message", Action("message_forwarded", messageId, FORWARD_FAILED), toParticipantId) { conversationId ->
            put("target_conversation_id", conversationId)
        } ?: throw SendException(FORWARD_FAILED)

    /** Takes its turn with the sends, because message_error does not say what it answers. */
    private suspend fun perform(
        event: String, current: Action, participantId: Int, fields: JSONObject.(conversationId: Long) -> Unit
    ): SocketMessage? = sendLock.withLock {
        val conversationId = try {
            conversationId(participantId)
        } catch (e: SendException) {
            throw SendException(current.failedText)
        }
        if (!SocketManager.awaitConnected(CONNECT_TIMEOUT_MS)) throw SendException(current.failedText)
        current.conversationId = conversationId
        action = current
        try {
            SocketManager.emit(event, JSONObject().put("message_id", current.messageId).apply { fields(conversationId) })
            withTimeoutOrNull(ANSWER_TIMEOUT_MS) { current.answer.join() } ?: throw SendException(current.failedText)
            current.answer.await()
        } finally {
            action = null
        }
    }

    fun onMessageDeleted(response: JSONObject) {
        if (!response.optBoolean("success", true)) return onMessageError(response)
        val messageId = response.optJSONObject("data")?.optLong("message_id") ?: 0
        if (messageId == 0L || !useCurrentAccount()) return
        action?.takeIf { it.answeredBy == "message_deleted" && it.messageId == messageId }?.answer?.complete(null)
        _deleted.tryEmit(messageId)
        // It was the last message of its chat: the list shows the one before it.
        val (participantId, conversation) = conversations.entries
            .firstOrNull { it.value.lastMessageId == messageId } ?: return
        prefs()?.edit()?.putString("deleted_text_$participantId", conversation.lastMessage?.trim())?.apply()
        conversations.remove(participantId)
        _listChanged.tryEmit(Unit)
        scope.launch { refresh() }
    }

    fun onMessageEdited(response: JSONObject) {
        if (!response.optBoolean("success", true)) return onMessageError(response)
        val message = parse(response) ?: return
        if (!useCurrentAccount()) return
        action?.takeIf { it.answeredBy == "message_edited" && it.messageId == message.id }?.answer?.complete(message)
        _edited.tryEmit(message)
        // It is the last message of its chat: the list shows the new text.
        val (participantId, conversation) = conversations.entries
            .firstOrNull { it.value.lastMessageId == message.id } ?: return
        rememberOldText(participantId, message.id, conversation.lastMessage)
        conversations[participantId] = conversation.copy(lastMessage = message.message)
        _listChanged.tryEmit(Unit)
    }

    /** I forwarded a message: [response] has the new one, in the chat it was forwarded to. */
    fun onMessageForwarded(response: JSONObject) {
        if (!response.optBoolean("success", true)) return onMessageError(response)
        val message = parse(response) ?: return
        if (!useCurrentAccount()) return
        record(message)
        action?.takeIf { it.answeredBy == "message_forwarded" && it.conversationId == message.conversationId }
            ?.answer?.complete(message)
        _messages.tryEmit(message)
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
        val text = response.optString("message")
        outgoing?.answer?.completeExceptionally(SendException(text.ifBlank { "Message not sent." }))
        action?.let { it.answer.completeExceptionally(SendException(text.ifBlank { it.failedText })) }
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

    private fun isLastMine(conversation: Conversation) = conversation.lastMessageSenderId == userId

    /** The last message is mine and they have read it. */
    private fun isLastSeen(participantId: Int, conversation: Conversation) =
        isLastMine(conversation) && (conversation.lastMessageId ?: 0) in 1..readUpTo(participantId)

    private fun unread(participantId: Int, conversation: Conversation): Int {
        val mark = readMark(participantId)
        if (isLastMine(conversation) || (conversation.lastMessageId ?: 0) <= mark.messageId) return 0
        val count = conversation.unreadCount ?: 0
        return if (count > mark.count) count - mark.count else count
    }

    fun onChatOpened(participantId: Int) {
        if (!useCurrentAccount()) return
        openChat = participantId
        removeUnreadMark(participantId)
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
        (conversation.lastMessageId ?: 0) <= (prefs()?.getLong("deleted_$participantId", 0) ?: 0) ||
            isCleared(participantId, conversation.lastMessageAt)

    // ── Chats deleted from the Chats tab ─────────────────────────────────────────────────────

    private val _cleared = MutableSharedFlow<Int>(extraBufferCapacity = 64)
    /** The chat with this person was deleted, by me or by them for everyone. */
    val cleared: SharedFlow<Int> = _cleared.asSharedFlow()

    /** Server time of the newest thing in the chat that [row] shows. */
    fun lastTime(participantId: Int, row: RecentChat): Long = maxOf(
        ChatListRules.parse(row.chatUpdatedAt)?.time ?: 0,
        ChatListRules.parse(conversations[participantId]?.lastMessageAt)?.time ?: 0
    )

    /** Everything in the chat up to [upTo] (server time) stays away; newer messages show. */
    fun clearChat(participantId: Int, upTo: Long) {
        if (!useCurrentAccount() || upTo <= clearedUpTo(participantId)) return
        prefs()?.edit()?.putLong("cleared_$participantId", upTo)?.remove("marked_unread_$participantId")?.apply()
        if (isCleared(participantId, conversations[participantId]?.lastMessageAt)) markRead(participantId)
        // The server may have deleted the conversation: the next message asks for its id again.
        conversationIds.remove(participantId)
        _cleared.tryEmit(participantId)
        _listChanged.tryEmit(Unit)
    }

    private fun clearedUpTo(participantId: Int): Long = prefs()?.getLong("cleared_$participantId", 0) ?: 0

    fun isCleared(participantId: Int, serverTime: String?): Boolean {
        val time = ChatListRules.parse(serverTime)?.time ?: return false
        return time <= clearedUpTo(participantId)
    }

    // ── Mark as unread / read ────────────────────────────────────────────────────────────────

    fun isMarkedUnread(participantId: Int): Boolean =
        prefs()?.getBoolean("marked_unread_$participantId", false) == true

    /** Kept on this phone until the chat is opened: the server has no such mark. */
    fun markUnread(participantId: Int) {
        if (!useCurrentAccount()) return
        prefs()?.edit()?.putBoolean("marked_unread_$participantId", true)?.apply()
        _listChanged.tryEmit(Unit)
    }

    private fun removeUnreadMark(participantId: Int) {
        prefs()?.edit()?.remove("marked_unread_$participantId")?.apply()
    }

    /** Read without opening the chat; the other person gets their blue ticks. */
    fun markChatRead(participantId: Int) {
        if (!useCurrentAccount()) return
        removeUnreadMark(participantId)
        markRead(participantId)
        conversations[participantId]?.takeIf { !isLastMine(it) }?.lastMessageId?.let { sendRead(participantId, it) }
        _listChanged.tryEmit(Unit)
    }

    // ── Chats tab ────────────────────────────────────────────────────────────────────────────

    /**
     * recent-chats rows with the conversation's last message, time and unread count where the
     * conversation is newer. Photos, voice notes, coins and calls are only in recent-chats.
     */
    fun withLatest(chats: List<RecentChat>): List<RecentChat> {
        if (!useCurrentAccount()) return chats
        return chats.map { row ->
            val participantId = row.userDetails?.id
            val chat = archived[participantId]?.let { row.copy(isArchived = if (it) 1 else 0) } ?: row
            val conversation = conversations[participantId]
            if (participantId == null) chat
            else if (conversation == null) {
                // recent-chats still has the text of a deleted message.
                if (showsDeleted(chat, participantId)) chat.copy(message = " ") else chat
            } else if (isDeleted(participantId, conversation)) chat
            else latest(chat, participantId, conversation)
        }
    }

    private fun showsDeleted(chat: RecentChat, participantId: Int): Boolean {
        val text = chat.message?.trim()
        return !text.isNullOrEmpty() && text == prefs()?.getString("deleted_text_$participantId", null)
    }

    /** recent-chats keeps the text from before an edit. Of several edits, the first one's old text. */
    private fun rememberOldText(participantId: Int, messageId: Long, text: String?) {
        val key = "edited_text_$participantId"
        if (prefs()?.getString(key, null)?.startsWith("$messageId ") == true) return
        prefs()?.edit()?.putString(key, "$messageId ${text?.trim()}")?.apply()
    }

    private fun showsOldText(chat: RecentChat, participantId: Int, messageId: Long?): Boolean =
        "$messageId ${chat.message?.trim()}" == prefs()?.getString("edited_text_$participantId", null)

    private fun latest(chat: RecentChat, participantId: Int, conversation: Conversation): RecentChat {
        val sentAt = ChatListRules.parse(conversation.lastMessageAt)?.time ?: return chat
        val savedAt = ChatListRules.parse(chat.chatUpdatedAt)?.time ?: 0
        val sameMessage = chat.message?.trim() == conversation.lastMessage?.trim()
        val isOutdated = !sameMessage &&
            (showsDeleted(chat, participantId) || showsOldText(chat, participantId, conversation.lastMessageId))
        if (!sameMessage && !isOutdated && sentAt < savedAt) return chat
        return chat.copy(
            message = conversation.lastMessage,
            messageSentBy = conversation.lastMessageSenderId,
            chatUpdatedAt = if (sentAt > savedAt || isOutdated) conversation.lastMessageAt else chat.chatUpdatedAt,
            readStatus = when {
                isLastSeen(participantId, conversation) -> "read"
                sameMessage -> chat.readStatus
                else -> "unread"
            },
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
                readStatus = if (isLastSeen(id, conversation)) "read" else "unread",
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
