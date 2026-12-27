package com.app.hihlo.ui.chat

import android.content.Context
import com.app.hihlo.R
import com.app.hihlo.model.get_recent_chat.response.RecentChat
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Rules of the Chats tab (Ajay screenshots 2026-12-15): which chat is unread, what the
 * last-message line shows and how the time reads. Pure helpers, used by the list and the tabs.
 */
object ChatListRules {

    /** Last message came from the other person and is not read yet, or I marked the chat as unread. */
    fun isUnread(chat: RecentChat, myId: Int?): Boolean {
        if (chat.markedUnread) return true
        val count = chat.unreadCount
        if (count != null) return count > 0
        return myId != null && chat.messageSentBy != null && chat.messageSentBy != myId &&
            !chat.readStatus.equals("read", ignoreCase = true)
    }

    /** Number for the green badge; null = unread but the server did not send a count (badge shows a dot). */
    fun unreadCount(chat: RecentChat, myId: Int?): Int? =
        if (!isUnread(chat, myId)) 0 else chat.unreadCount

    fun isMine(chat: RecentChat, myId: Int?) = myId != null && chat.messageSentBy == myId

    enum class Kind { TEXT, PHOTO, VIDEO, VOICE, DOCUMENT, COINS, AUDIO_CALL, VIDEO_CALL, MISSED_AUDIO, MISSED_VIDEO }

    data class Preview(val kind: Kind, val text: String, val icon: Int?, val red: Boolean)

    /**
     * The chat screen saves the last message as its text, or the media type name for media
     * (IMAGE / VIDEO / AUDIO / DOCUMENT), "N Coins" for coins and "Audio Call" / "Video Call" for
     * calls (ChatFragment.sendMessage + hitSaveRecentChat). "Missed audio/video call" is read too,
     * for when the server starts saving missed calls.
     */
    fun preview(raw: String?, mine: Boolean): Preview {
        val m = raw?.trim().orEmpty()
        val low = m.lowercase(Locale.US)
        return when {
            low == "image" || low == "photo" -> Preview(Kind.PHOTO, "Photo", R.drawable.ic_cx_photo, false)
            low == "video" -> Preview(Kind.VIDEO, "Video", R.drawable.ic_cx_video, false)
            low == "audio" -> Preview(Kind.VOICE, "Voice message", R.drawable.ic_cx_mic, false)
            low == "document" -> Preview(Kind.DOCUMENT, "Document", null, false)
            low.startsWith("missed audio call") || low.startsWith("missed voice call") ->
                Preview(Kind.MISSED_AUDIO, "Missed voice call", R.drawable.ic_chat_call_phone, true)
            low.startsWith("missed video call") ->
                Preview(Kind.MISSED_VIDEO, "Missed video call", R.drawable.ic_chat_call_video, true)
            low.startsWith("audio call") -> Preview(Kind.AUDIO_CALL, "Voice call" + m.substring("audio call".length), R.drawable.ic_chat_call_phone, false)
            low.startsWith("video call") -> Preview(Kind.VIDEO_CALL, "Video call" + m.substring("video call".length), R.drawable.ic_chat_call_video, false)
            Regex("\\d+ coins").matches(low) -> Preview(Kind.COINS, (if (mine) "You sent " else "Sent you ") + low, R.drawable.coin_icon, false)
            else -> Preview(Kind.TEXT, m, null, false)
        }
    }

    fun isCall(kind: Kind) = kind == Kind.AUDIO_CALL || kind == Kind.VIDEO_CALL ||
        kind == Kind.MISSED_AUDIO || kind == Kind.MISSED_VIDEO

    fun parse(raw: String?): Date? {
        val s = raw?.trim().orEmpty()
        for (p in listOf("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd HH:mm:ss")) {
            try {
                return SimpleDateFormat(p, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(s)
            } catch (_: Exception) { }
        }
        return null
    }

    /** "4:15 pm" today, "Yesterday", "8 Dec" this year, "8 Dec 2025" before. */
    fun time(raw: String?): String {
        val d = parse(raw) ?: return ""
        val day = Calendar.getInstance().apply { time = d }
        val now = Calendar.getInstance()
        fun same(a: Calendar, b: Calendar) =
            a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
        if (same(day, now)) return SimpleDateFormat("h:mm a", Locale.US).format(d).lowercase(Locale.US)
        now.add(Calendar.DAY_OF_YEAR, -1)
        if (same(day, now)) return "Yesterday"
        val sameYear = day.get(Calendar.YEAR) == Calendar.getInstance().get(Calendar.YEAR)
        return SimpleDateFormat(if (sameYear) "d MMM" else "d MMM yyyy", Locale.US).format(d)
    }
}

/**
 * Archived chats. The list on this phone (per logged-in user) is what the Chats tab shows, so a
 * chat moves at once; every change is also sent to the server, and what the server says about a
 * chat is taken over. While the server has no archive API the phone's list is all there is; chats
 * archived in that time are sent as soon as the server starts to answer.
 */
object ChatArchive {
    private const val PREFS = "chat_archive"

    /** Changes go out one after the other, so the last one also arrives last. */
    private val sending = Mutex()
    private var changes = 0
    /** Chats with a change on its way, and the number of the newest one. */
    private val changing = HashMap<Int, Int>()
    /** Chats already sent by [syncWithServer] since the app started. */
    private val sent = mutableSetOf<Int>()

    private fun key(userId: Int?) = "archived_${userId ?: 0}"

    /** Archived chats that the server has as archived too. */
    private fun serverKey(userId: Int?) = "archived_on_server_${userId ?: 0}"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun read(context: Context, key: String): Set<Int> =
        prefs(context).getStringSet(key, emptySet()).orEmpty().mapNotNull { it.toIntOrNull() }.toSet()

    private fun put(context: Context, key: String, chatId: Int, add: Boolean) {
        val now = read(context, key)
        val new = if (add) now + chatId else now - chatId
        if (new != now) prefs(context).edit().putStringSet(key, new.map { it.toString() }.toSet()).apply()
    }

    fun ids(context: Context, userId: Int?): Set<Int> = read(context, key(userId))

    fun isArchived(context: Context, userId: Int?, chat: RecentChat): Boolean =
        chat.chatId != null && chat.chatId in ids(context, userId)

    /** [onFailed] gets the server's reason, if it gave one; the chat is then back where it was. */
    fun setArchived(context: Context, userId: Int?, chat: RecentChat, archived: Boolean, onFailed: (String?) -> Unit) {
        val chatId = chat.chatId ?: return
        put(context, key(userId), chatId, archived)
        send(context.applicationContext, userId, chat, archived) { reason ->
            put(context.applicationContext, key(userId), chatId, !archived)
            onFailed(reason)
        }
    }

    private fun send(context: Context, userId: Int?, chat: RecentChat, archived: Boolean, onFailed: (String?) -> Unit) {
        val chatId = chat.chatId ?: return
        val participantId = chat.userDetails?.id ?: return
        val change = ++changes
        changing[chatId] = change
        SocketChat.scope.launch {
            sending.withLock {
                val failure = try {
                    val saved = SocketChat.setArchivedOnServer(userId, participantId, archived)
                    if (saved) put(context, serverKey(userId), chatId, archived)
                    null
                } catch (e: SocketChat.SendException) {
                    e
                }
                // A newer change of the same chat decides where it is.
                if (changing[chatId] != change) return@withLock
                changing.remove(chatId)
                if (failure != null) onFailed(failure.message.takeIf { it.isNotBlank() })
            }
        }
    }

    /** Takes over what the server says about these chats, e.g. one archived on another phone. */
    fun syncWithServer(context: Context, userId: Int?, chats: List<RecentChat>) {
        val here = ids(context, userId)
        val onServer = read(context, serverKey(userId))
        chats.forEach { chat ->
            val chatId = chat.chatId ?: return@forEach
            val archived = (chat.isArchived ?: return@forEach) == 1
            if (chatId in changing) return@forEach
            if (!archived && chatId in here && chatId !in onServer) {
                // Archived here while the server could not keep it.
                if (sent.add(chatId)) send(context.applicationContext, userId, chat, true) {}
                return@forEach
            }
            put(context, key(userId), chatId, archived)
            put(context, serverKey(userId), chatId, archived)
        }
    }
}

/**
 * Chats that must stay silent on this phone: archived ones (messages and calls) and message
 * requests (messages, until I reply). Kept on the phone for pushes, as a message
 * push does not say that its chat is archived or a request.
 */
object MutedChats {
    private const val PREFS = "chat_muted"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun save(context: Context, userId: Int?, archived: List<RecentChat>, requests: List<RecentChat>) {
        fun ids(values: List<Int?>) = values.mapNotNull { it?.toString() }.toSet()
        prefs(context).edit()
            .putStringSet("chats_$userId", ids((archived + requests).map { it.chatId }))
            .putStringSet("callers_$userId", ids(archived.map { it.userDetails?.id }))
            .apply()
    }

    /** I replied to this request: its messages alert again. */
    fun unmuteChat(context: Context, userId: Int?, chatId: String) {
        val left = prefs(context).getStringSet("chats_$userId", emptySet()).orEmpty() - chatId
        prefs(context).edit().putStringSet("chats_$userId", left).apply()
    }

    fun isChatMuted(context: Context, userId: Int?, chatId: String?) =
        chatId != null && chatId in prefs(context).getStringSet("chats_$userId", emptySet()).orEmpty()

    fun isCallerMuted(context: Context, userId: Int?, callerId: String?) =
        callerId != null && callerId in prefs(context).getStringSet("callers_$userId", emptySet()).orEmpty()
}
