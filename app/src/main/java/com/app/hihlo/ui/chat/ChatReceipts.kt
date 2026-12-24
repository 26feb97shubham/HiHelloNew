package com.app.hihlo.ui.chat

import android.content.Context
import android.util.Log
import com.app.hihlo.HiHloApplication
import com.app.hihlo.model.chat.MessageStatus
import com.app.hihlo.network_call.SocketManager
import com.app.hihlo.utils.await
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Ticks and "typing" like WhatsApp (Ajay 2026-12-24): one tick = sent, two grey ticks = reached
 * the other phone, two blue ticks = seen.
 *
 * The server has no delivered / seen / typing events yet, so the phones tell each other through
 * the Firestore chat they already share:
 * - Messages/{sender}_{receiver}/chats/{id}.statusSent: set to DELIVERED / SEEN by the receiver;
 * - recentChats/{sender}/chats/{receiver}: the same for the last message ([STATUS], [STATUS_TIME]);
 * - recentChats/{receiver}/chats/{typist}.[TYPING]: a new number while typing, 0 when stopped.
 */
object ChatReceipts {
    private const val TAG = "ChatReceipts"
    private const val STATUS = "lastStatus"
    private const val STATUS_TIME = "lastStatusTime"
    private const val TYPING = "typing"
    /** Newest chats that are watched; older ones come in with their next message. */
    private const val WATCHED_CHATS = 100L
    private const val TYPING_REPEAT_MS = 3_000L
    private const val TYPING_SHOWN_MS = 6_000L
    private const val PUSH_LIMIT_MS = 8_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val db by lazy { FirebaseFirestore.getInstance() }

    /** One at a time, so a late DELIVERED can never replace SEEN. */
    private val markLock = Mutex()

    private var userId: String? = null
    private var listener: ListenerRegistration? = null
    /** False until the server's own data has arrived; before that nothing counts as new. */
    private var synced = false
    private val typingValues = HashMap<String, Long>()
    private val typingTimers = HashMap<String, Job>()

    /** The person whose chat is on screen: their messages go straight to SEEN. */
    private var openChat: String? = null

    private val _typing = MutableStateFlow<Set<String>>(emptySet())
    /** Ids of the people who are typing to me now. */
    val typing: StateFlow<Set<String>> = _typing.asStateFlow()

    private val _lastStatus = MutableStateFlow<Map<String, String>>(emptyMap())
    /** DELIVERED / SEEN of the chats whose last message is mine, by the other person's id. */
    val lastStatus: StateFlow<Map<String, String>> = _lastStatus.asStateFlow()

    // ── While the app is on screen ───────────────────────────────────────────────────────────

    /** Watches the logged-in user's chats. Does nothing if already watching them. */
    fun start(context: Context) {
        val me = SocketManager.loginId(context)
        if (me != null && me == userId && listener != null) return
        stop()
        if (me != userId) _lastStatus.value = emptyMap()
        userId = me ?: return
        listener = chatsOf(me).orderBy("time", Query.Direction.DESCENDING).limit(WATCHED_CHATS)
            .addSnapshotListener(MetadataChanges.INCLUDE) { rows, error ->
                if (error != null) Log.e(TAG, "chats not watched", error)
                if (rows != null && me == userId) onRows(me, rows)
            }
    }

    fun stop() {
        listener?.remove()
        listener = null
        synced = false
        typingTimers.values.forEach { it.cancel() }
        typingTimers.clear()
        _typing.value = emptySet()
    }

    private fun onRows(me: String, rows: QuerySnapshot) {
        val fromCache = rows.metadata.isFromCache
        val live = synced && !fromCache
        synced = !fromCache
        val statuses = HashMap<String, String>()
        for (row in rows.documents) {
            val friend = row.id
            if (isMine(row)) {
                // The status may still be about an older message.
                val status = row.get(STATUS) as? String
                val upTo = row.get(STATUS_TIME) as? String
                if (status != null && upTo != null && upTo >= row.time()) statuses[friend] = status
            }
            val value = (row.get(TYPING) as? Number)?.toLong()
            if (value != null) {
                val isNew = typingValues.put(friend, value) != value
                if (value == 0L) hideTyping(friend) else if (isNew && live) showTyping(friend)
            }
        }
        _lastStatus.value = statuses
        if (!fromCache) scope.launch { markDelivered(me, rows.documents) }
    }

    // ── Delivered / seen, set by the receiver ────────────────────────────────────────────────

    private suspend fun markDelivered(me: String, rows: List<DocumentSnapshot>): Boolean {
        var found = false
        for (row in rows) {
            val friend = row.id
            if (isMine(row) || friend == openChat) continue
            val message = row.time() + "|" + row.get("message").hashCode()
            markLock.withLock {
                val done = prefs(me)
                if (done?.getString(friend, null) != message && mark(me, friend, MessageStatus.DELIVERED)) {
                    done?.edit()?.putString(friend, message)?.apply()
                    found = true
                }
            }
        }
        return found
    }

    /** The chat with [friend] is on screen ([visible]) or left it. */
    fun onChatVisible(friend: String, visible: Boolean) {
        if (visible) openChat = friend else if (openChat == friend) openChat = null
    }

    /** All their messages were seen. [onDone] is called once that is saved. */
    fun markSeen(me: String, friend: String, onDone: () -> Unit) {
        scope.launch {
            if (markLock.withLock { mark(me, friend, MessageStatus.SEEN) }) onDone()
        }
    }

    /** False when it could not be saved (offline): tried again later. */
    private suspend fun mark(me: String, friend: String, status: MessageStatus): Boolean = try {
        val before = if (status == MessageStatus.SEEN) listOf(MessageStatus.SENT.name, MessageStatus.DELIVERED.name)
            else listOf(MessageStatus.SENT.name)
        val messages = db.collection("Messages").document("${friend}_$me").collection("chats")
            .whereEqualTo("sender", friend).whereIn("statusSent", before)
            .get(Source.SERVER).await().documents
        messages.chunked(400).forEach { part ->
            db.batch().apply { part.forEach { update(it.reference, "statusSent", status.name) } }.commit().await()
        }
        if (messages.isNotEmpty()) {
            // Their Chats tab. They may have deleted the row, which is fine.
            chatsOf(friend).document(me)
                .update(STATUS, status.name, STATUS_TIME, messages.maxOf { it.time() })
        }
        true
    } catch (e: Exception) {
        Log.e(TAG, "$status not saved", e)
        false
    }

    /**
     * A message push woke the app: its messages have reached this phone. Call from the push
     * thread and wait, Android may stop the app right after.
     */
    suspend fun onMessagePush(context: Context) {
        val me = SocketManager.loginId(context) ?: return
        withTimeoutOrNull(PUSH_LIMIT_MS) {
            // The push can be faster than the message itself.
            repeat(3) {
                val rows = try {
                    chatsOf(me).orderBy("time", Query.Direction.DESCENDING).limit(10).get(Source.SERVER).await().documents
                } catch (e: Exception) {
                    Log.e(TAG, "push: chats not read", e)
                    return@withTimeoutOrNull
                }
                if (markDelivered(me, rows)) return@withTimeoutOrNull
                delay(1_500)
            }
        }
    }

    // ── Typing ───────────────────────────────────────────────────────────────────────────────

    private fun showTyping(friend: String) {
        typingTimers.remove(friend)?.cancel()
        _typing.update { it + friend }
        typingTimers[friend] = scope.launch {
            delay(TYPING_SHOWN_MS)
            hideTyping(friend)
        }
    }

    /** They stopped, or their message arrived. */
    fun hideTyping(friend: String) {
        _typing.update { it - friend }
        typingTimers.remove(friend)?.cancel()
    }

    private var typingTo: String? = null
    private var typingSentAt = 0L

    /** I am typing to [friend], or stopped. Repeated every few seconds while typing goes on. */
    fun setTyping(friend: String, typing: Boolean) {
        val me = userId ?: return
        val now = System.currentTimeMillis()
        if (typing) {
            if (typingTo == friend && now - typingSentAt < TYPING_REPEAT_MS) return
            if (!SocketManager.connected.value) return
            typingTo = friend
            typingSentAt = now
        } else {
            if (typingTo != friend) return
            typingTo = null
        }
        // update(): no chat row is made for someone I have never written to.
        chatsOf(friend).document(me).update(TYPING, if (typing) now else 0L)
    }

    // ── Helpers ──────────────────────────────────────────────────────────────────────────────

    private fun chatsOf(user: String) = db.collection("recentChats").document(user).collection("chats")

    /** The last message of this chat is mine. */
    private fun isMine(row: DocumentSnapshot) = row.get("person") == "you"

    private fun DocumentSnapshot.time() = get("time") as? String ?: ""

    /** Last message already reported as delivered, by the other person's id. */
    private fun prefs(me: String) = HiHloApplication.appContext
        ?.getSharedPreferences("chat_receipts_$me", Context.MODE_PRIVATE)
}
