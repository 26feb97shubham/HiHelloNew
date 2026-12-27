package com.app.hihlo.ui.calls

import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.ItemChatCallHeaderBinding
import com.app.hihlo.databinding.ItemChatCallRowBinding
import com.app.hihlo.model.call_history.CallHistoryResponse.Call
import com.app.hihlo.ui.profile.adapter.CallInfo
import com.app.hihlo.ui.profile.adapter.TxnInfo
import com.bumptech.glide.Glide
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Chats Call History list item: a group label, or one call (or a run of missed calls from one person). */
sealed class ChatCallItem {
    data class Header(val label: String) : ChatCallItem()
    data class Row(val call: Call, val count: Int) : ChatCallItem()
}

/** Chats Call History rows (Ajay screenshots 2026-12-27). */
class AdapterChatCallHistory(
    private val onRowClick: (Call) -> Unit,
    private val onCallClick: (Call) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        private const val EARLIER = "Earlier"

        /** The three groups of the page: Today, Yesterday, Earlier. */
        fun dayLabel(date: Date?): String =
            TxnInfo.dayLabel(date).takeIf { it == "Today" || it == "Yesterday" } ?: EARLIER

        private val RED = Color.parseColor("#F77B80")
        private val GREY = Color.parseColor("#98979C")
        private val TIME = Color.parseColor("#9C9BA0")
    }

    private val items = mutableListOf<ChatCallItem>()

    fun submit(list: List<ChatCallItem>) {
        items.clear()
        items.addAll(list)
        @Suppress("NotifyDataSetChanged")
        notifyDataSetChanged()
    }

    override fun getItemCount() = items.size
    override fun getItemViewType(position: Int) = if (items[position] is ChatCallItem.Header) 0 else 1

    class HeaderVH(val b: ItemChatCallHeaderBinding) : RecyclerView.ViewHolder(b.root)
    class RowVH(val b: ItemChatCallRowBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inf = LayoutInflater.from(parent.context)
        return if (viewType == 0) HeaderVH(ItemChatCallHeaderBinding.inflate(inf, parent, false))
        else RowVH(ItemChatCallRowBinding.inflate(inf, parent, false))
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is ChatCallItem.Header -> (holder as HeaderVH).b.tvDay.text = item.label
            is ChatCallItem.Row -> bindRow((holder as RowVH).b, item)
        }
    }

    private fun bindRow(b: ItemChatCallRowBinding, item: ChatCallItem.Row) {
        val c = item.call
        val user = c.otherUser
        val video = CallInfo.isVideo(c)
        val outgoing = CallInfo.isOutgoing(c)
        val missed = CallInfo.isMissed(c) && !outgoing

        b.root.setOnClickListener { onRowClick(c) }
        b.btnCall.setOnClickListener { onCallClick(c) }

        Glide.with(b.ivAvatar).load(user?.profileImage).placeholder(R.drawable.profile_placeholder)
            .error(R.drawable.profile_placeholder).into(b.ivAvatar)
        b.ivDot.isVisible = user?.liveStatus != null
        b.ivDot.setImageResource(if (user?.liveStatus == "1") R.drawable.ic_chat_dot_online else R.drawable.ic_chat_dot_offline)

        val name = user?.name?.takeIf { it.isNotBlank() } ?: user?.username.orEmpty()
        b.tvName.text = if (item.count > 1) "$name (${item.count})" else name
        b.ivTick.isVisible = user?.isVerified == 1

        b.ivDirection.setImageResource(
            when {
                missed -> R.drawable.ic_call_row_missed
                outgoing -> R.drawable.ic_call_row_outgoing
                else -> R.drawable.ic_call_row_incoming
            }
        )
        b.tvSub.text = if (missed) "Missed" else (if (outgoing) "Outgoing" else "Incoming") + " \u00B7 " + outcome(c)
        b.tvSub.setTextColor(if (missed) RED else GREY)

        b.tvTime.text = time(CallInfo.date(c))
        b.tvTime.setTextColor(if (missed) RED else TIME)
        // Red times are a little bolder than the grey ones.
        b.tvTime.typeface = ResourcesCompat.getFont(
            b.root.context, if (missed) R.font.app_font_medium else R.font.app_font_regular
        )
        b.btnCall.setImageResource(if (video) R.drawable.ic_call_video else R.drawable.ic_chat_call_phone)
    }

    /** How a call that was not missed went: its length, or why there was none. */
    private fun outcome(c: Call): String = when (CallInfo.status(c)) {
        "missed" -> "Not answered"
        "declined", "rejected" -> "Declined"
        "failed" -> "Failed"
        else -> duration(c.durationSeconds ?: 0L)
    }

    /** "45 sec", "4 min", "1 hr 5 min". */
    private fun duration(seconds: Long): String {
        val minutes = seconds / 60
        return when {
            minutes < 1 -> "$seconds sec"
            minutes < 60 -> "$minutes min"
            minutes % 60 == 0L -> "${minutes / 60} hr"
            else -> "${minutes / 60} hr ${minutes % 60} min"
        }
    }

    /** "10:52 am" under Today and Yesterday, else the date: "24 Dec", "20 Dec 2025". */
    private fun time(date: Date?): String {
        if (date == null) return ""
        if (dayLabel(date) != EARLIER) return SimpleDateFormat("h:mm a", Locale.US).format(date).lowercase(Locale.US)
        val year = Calendar.getInstance().get(Calendar.YEAR)
        val sameYear = Calendar.getInstance().apply { time = date }.get(Calendar.YEAR) == year
        return SimpleDateFormat(if (sameYear) "d MMM" else "d MMM yyyy", Locale.US).format(date)
    }
}
