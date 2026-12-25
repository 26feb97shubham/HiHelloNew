package com.app.hihlo.ui.chat

import android.content.Context
import android.content.SharedPreferences
import com.app.hihlo.model.common_response.CommonResponse
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.AccountApi
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A saved message of mine; typing [shortcut] in a chat offers [message]. */
data class QuickReply(val id: Int, val shortcut: String, val message: String)

/**
 * My quick replies. The server keeps the messages (predefined-chats-of-user, add- / edit- /
 * delete-predefined-chat); it has no field for the shortcut yet, so that stays on this phone.
 */
object QuickReplies {
    private const val PREFS = "quick_replies"

    class SaveException(message: String) : Exception(message)

    // One call at a time, so an old list never overwrites a newer change.
    private val lock = Mutex()

    /** As they were last time, without waiting for the server. */
    fun saved(context: Context): List<QuickReply> = Store(context).replies

    suspend fun refresh(context: Context): List<QuickReply> = lock.withLock { load(Store(context)) }

    suspend fun add(context: Context, shortcut: String, message: String): List<QuickReply> = lock.withLock {
        val store = Store(context)
        // The add call does not say which id the message got: the next list that has it gets the shortcut.
        store.waiting = store.waiting + (message to shortcut)
        call { ApiRepository().addPreDefinedChatApi(store.token, message) }
        load(store)
    }

    suspend fun edit(context: Context, id: Int, shortcut: String, message: String): List<QuickReply> = lock.withLock {
        val store = Store(context)
        if (store.replies.none { it.id == id && it.message == message }) {
            call { ApiRepository().editPreDefinedChatApi(store.token, id.toString(), message) }
        }
        store.replies = store.replies.map { if (it.id == id) QuickReply(id, shortcut, message) else it }
        store.replies
    }

    suspend fun delete(context: Context, id: Int): List<QuickReply> = lock.withLock {
        val store = Store(context)
        call { ApiRepository().deletePreDefinedChatApi(store.token, id.toString()) }
        store.replies = store.replies.filter { it.id != id }
        store.replies
    }

    /** The reply whose shortcut is all that is typed. */
    fun matching(replies: List<QuickReply>, typed: String): QuickReply? {
        val word = typed.trim()
        return if (word.isEmpty()) null else replies.firstOrNull { it.shortcut.equals(word, ignoreCase = true) }
    }

    private suspend fun load(store: Store): List<QuickReply> {
        val response = request { ApiRepository().getPredefinedChatsOfUserApi(store.token) }
        if (response.status != 1) throw SaveException(response.message)
        val known = store.replies.associateBy { it.id }
        val waiting = store.waiting.toMutableMap()
        store.replies = response.payload.mapNotNull {
            val id = it.id ?: return@mapNotNull null
            val message = (it.message ?: it.predefined_chat)?.trim().orEmpty()
            QuickReply(id, known[id]?.shortcut ?: waiting.remove(message).orEmpty(), message)
        }
        store.waiting = waiting
        return store.replies
    }

    private suspend fun call(send: suspend () -> CommonResponse) {
        val response = request(send)
        if (response.status != 1) throw SaveException(response.message)
    }

    private suspend fun <T> request(send: suspend () -> T): T = try {
        send()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw SaveException(AccountApi.serverMessage(e) ?: "Something went wrong. Check your connection.")
    }

    /** What this phone keeps, for each account on its own. */
    private class Store(context: Context) {
        private val login = Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload
        private val prefs: SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val token = "Bearer " + login?.authToken

        var replies: List<QuickReply>
            get() = read("replies", object : TypeToken<List<QuickReply>>() {}) ?: emptyList()
            set(value) = write("replies", value)

        /** Shortcuts of added messages whose id is not known yet, by message. */
        var waiting: Map<String, String>
            get() = read("waiting", object : TypeToken<Map<String, String>>() {}) ?: emptyMap()
            set(value) = write("waiting", value)

        private fun <T> read(name: String, type: TypeToken<T>): T? =
            prefs.getString("${name}_${login?.userId}", null)?.let { Gson().fromJson(it, type.type) }

        private fun write(name: String, value: Any) =
            prefs.edit().putString("${name}_${login?.userId}", Gson().toJson(value)).apply()
    }
}
