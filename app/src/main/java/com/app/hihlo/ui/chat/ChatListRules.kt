package com.app.hihlo.ui.chat

import android.content.Context
import com.app.hihlo.R
import com.app.hihlo.model.get_recent_chat.response.RecentChat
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

    /** Number for the blue badge; null = unread but the server did not send a count (badge shows a dot). */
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

    /** "4:15 PM" today, "Yesterday", "08 Dec" this year, "08 Dec 2025" before. */
    fun time(raw: String?): String {
        val d = parse(raw) ?: return ""
        val day = Calendar.getInstance().apply { time = d }
        val now = Calendar.getInstance()
        fun same(a: Calendar, b: Calendar) =
            a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
        if (same(day, now)) return SimpleDateFormat("h:mm a", Locale.US).format(d)
        now.add(Calendar.DAY_OF_YEAR, -1)
        if (same(day, now)) return "Yesterday"
        val sameYear = day.get(Calendar.YEAR) == Calendar.getInstance().get(Calendar.YEAR)
        return SimpleDateFormat(if (sameYear) "dd MMM" else "dd MMM yyyy", Locale.US).format(d)
    }
}

/**
 * Archived chats. The backend has no archive field / endpoint yet (2026-12-15), so the list of
 * archived chat ids is kept on this phone (per logged-in user). When recent-chats starts sending
 * isArchived and an archive endpoint exists, set [SERVER_READY] = true and call it from
 * [setArchived] (see the PR for the proposed contract); the server value then wins.
 */
object ChatArchive {
    const val SERVER_READY = false
    private const val PREFS = "chat_archive"

    private fun key(userId: Int?) = "archived_${userId ?: 0}"

    fun ids(context: Context, userId: Int?): Set<Int> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(key(userId), emptySet()).orEmpty().mapNotNull { it.toIntOrNull() }.toSet()

    fun isArchived(context: Context, userId: Int?, chat: RecentChat): Boolean {
        chat.isArchived?.let { if (SERVER_READY) return it == 1 }
        val id = chat.chatId ?: return false
        return id in ids(context, userId)
    }

    fun setArchived(context: Context, userId: Int?, chatId: Int?, archived: Boolean) {
        chatId ?: return
        val now = ids(context, userId).map { it.toString() }.toMutableSet()
        if (archived) now.add(chatId.toString()) else now.remove(chatId.toString())
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(key(userId), now).apply()
    }
}

/**
 * Chats that must stay silent on this phone: archived ones (messages and calls) and message
 * requests (messages, until I reply). Kept on the phone for pushes, as the server does not know
 * about archived chats and sends no "request" mark with a message push.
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
