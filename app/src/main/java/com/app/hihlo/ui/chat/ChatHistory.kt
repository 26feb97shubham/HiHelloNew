package com.app.hihlo.ui.chat

import com.app.hihlo.model.chat_conversation.ConversationMessagesResponse.Payload
import com.app.hihlo.model.chat_conversation.SocketMessage
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The text messages of one chat from the messages API, newest pages first.
 *
 * The API does not say whether page 1 has the newest or the oldest messages, so that is found out
 * from the first two pages. Main thread only.
 */
class ChatHistory(private val load: suspend (page: Int) -> Payload?) {
    private val lock = Mutex()
    private var newestFirst: Boolean? = null
    private var totalPages = 1
    /** Pages loaded so far, counted from the newest one. */
    private var loaded = 0

    /** What each page held: its first and last id, and the ids that still exist between them. */
    private val pages = mutableListOf<Pair<LongRange, Set<Long>>>()
    private val known = HashSet<Long>()

    /** Loads the newest messages, and after a time offline everything that was missed. */
    suspend fun loadNewest(): List<SocketMessage> = lock.withLock {
        val found = mutableListOf<SocketMessage>()
        val first = load(1) ?: return@withLock found
        readTotal(first)
        val start = loaded
        if (totalPages == 1) {
            found += add(first)
            loaded = 1
            return@withLock found
        }
        if (newestFirst == null) {
            val second = load(2) ?: return@withLock add(first)
            newestFirst = newestId(first) > newestId(second)
        }
        for (index in 0 until minOf(totalPages, MAX_CATCH_UP)) {
            val page = pageAt(index)
            val payload = (if (page == 1) first else load(page)) ?: break
            val meetsKnown = ids(payload).any { it in known }
            found += add(payload)
            loaded = maxOf(loaded, index + 1)
            if (meetsKnown || (start == 0 && index == 1)) break
        }
        found
    }

    /** The next older messages; empty when there are no more, or the server did not answer. */
    suspend fun loadOlder(): List<SocketMessage> = lock.withLock {
        repeat(MAX_CATCH_UP) {
            if (loaded == 0 || loaded >= totalPages) return@withLock emptyList()
            // Not known yet when page 2 could not be loaded.
            if (newestFirst == null) return@withLock emptyList()
            val payload = load(pageAt(loaded)) ?: return@withLock emptyList()
            readTotal(payload)
            loaded++
            val found = add(payload)
            if (found.isNotEmpty()) return@withLock found
        }
        emptyList()
    }

    /** The server left this message out between two it still has: it was deleted. */
    fun isDeleted(id: Long): Boolean = pages.any { (range, ids) -> id in range && id !in ids }

    private fun pageAt(index: Int) = if (newestFirst == false) totalPages - index else 1 + index

    private fun readTotal(payload: Payload) {
        payload.pagination?.totalPages?.let { totalPages = it.coerceAtLeast(1) }
    }

    private fun ids(payload: Payload) = payload.messages.orEmpty().map { it.id }

    private fun newestId(payload: Payload) = ids(payload).maxOrNull() ?: 0

    /** Returns the messages that were not loaded before. */
    private fun add(payload: Payload): List<SocketMessage> {
        val messages = payload.messages.orEmpty().filter { it.id > 0 }
        if (messages.isEmpty()) return emptyList()
        val existing = messages.filter { it.isDeleted != 1 }
        pages += messages.minOf { it.id }..messages.maxOf { it.id } to existing.map { it.id }.toSet()
        return existing.filter { known.add(it.id) && (it.messageType ?: TEXT) == TEXT && !it.message.isNullOrBlank() }
    }

    private companion object {
        const val TEXT = "TEXT"
        /** Pages asked for in one go. */
        const val MAX_CATCH_UP = 10
    }
}
