package com.app.hihlo.ui.profile.adapter

import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.ItemCallHistoryHeaderBinding
import com.app.hihlo.databinding.ItemCallHistoryRowBinding
import com.app.hihlo.model.call_history.CallHistoryResponse.Call
import com.bumptech.glide.Glide
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Reads the raw call fields into what a Call History row shows (Ajay screenshot 2026-12-15). */
object CallInfo {
    fun isVideo(c: Call) = c.callType.equals("video", true)
    fun isOutgoing(c: Call) = c.direction.equals("outgoing", true)
    fun status(c: Call) = c.status?.trim()?.lowercase(Locale.US).orEmpty()
    fun isMissed(c: Call) = status(c) == "missed"

    fun date(c: Call): Date? {
        val raw = c.startedAt?.trim().orEmpty()
        for (p in listOf("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd HH:mm:ss")) {
            try {
                return SimpleDateFormat(p, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(raw)
            } catch (_: Exception) { }
        }
        return null
    }

    /** "12m 30s", "22m 05s", "1h 05m". */
    fun duration(seconds: Long): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return when {
            h > 0 -> String.format(Locale.US, "%dh %02dm", h, m)
            m > 0 -> String.format(Locale.US, "%dm %02ds", m, s)
            else -> "${s}s"
        }
    }

    /** Summary talk time: "6h 20m" / "45m". */
    fun talkTime(seconds: Long): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        return if (h > 0) "${h}h ${m}m" else "${m}m"
    }

    fun number(n: Long): String = NumberFormat.getIntegerInstance(Locale.US).format(n)
}

sealed class CallItem {
    data class Header(val label: String) : CallItem()
    data class Row(val call: Call, val first: Boolean, val last: Boolean) : CallItem()
}

class AdapterCallHistory : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val items = mutableListOf<CallItem>()

    /** Row tap: opens the call detail sheet (Ajay screenshot 2026-12-15). */
    var onCallClick: ((Call) -> Unit)? = null

    fun submit(list: List<CallItem>) {
        items.clear()
        items.addAll(list)
        @Suppress("NotifyDataSetChanged")
        notifyDataSetChanged()
    }

    override fun getItemCount() = items.size
    override fun getItemViewType(position: Int) = if (items[position] is CallItem.Header) 0 else 1

    class HeaderVH(val b: ItemCallHistoryHeaderBinding) : RecyclerView.ViewHolder(b.root)
    class RowVH(val b: ItemCallHistoryRowBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inf = LayoutInflater.from(parent.context)
        return if (viewType == 0) HeaderVH(ItemCallHistoryHeaderBinding.inflate(inf, parent, false))
        else RowVH(ItemCallHistoryRowBinding.inflate(inf, parent, false))
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is CallItem.Header -> (holder as HeaderVH).b.tvDay.text = item.label
            is CallItem.Row -> bindRow((holder as RowVH).b, item)
        }
    }

    private fun bindRow(b: ItemCallHistoryRowBinding, item: CallItem.Row) {
        val c = item.call
        b.root.setOnClickListener { onCallClick?.invoke(c) }
        b.root.setBackgroundResource(
            when {
                item.first && item.last -> R.drawable.bg_txn_card
                item.first -> R.drawable.bg_txn_group_top
                item.last -> R.drawable.bg_txn_group_bottom
                else -> R.drawable.bg_txn_group_mid
            }
        )
        b.vDivider.isVisible = !item.last

        val user = c.otherUser
        b.tvName.text = user?.name?.takeIf { it.isNotBlank() } ?: user?.username ?: ""
        b.ivTick.isVisible = user?.isVerified == 1
        Glide.with(b.ivAvatar).load(user?.profileImage).placeholder(R.drawable.profile_placeholder).into(b.ivAvatar)

        val video = CallInfo.isVideo(c)
        b.flBadge.setBackgroundResource(if (video) R.drawable.bg_ch_badge_video else R.drawable.bg_ch_badge_audio)
        b.ivBadge.setImageResource(if (video) R.drawable.ic_ch_video else R.drawable.ic_ch_audio)

        val status = CallInfo.status(c)
        val (arrow, arrowColor) = when {
            CallInfo.isMissed(c) -> R.drawable.ic_ch_missed to "#E5616E"
            CallInfo.isOutgoing(c) -> R.drawable.ic_ch_out to "#5AA8F0"
            else -> R.drawable.ic_ch_in to "#3BA253"
        }
        b.ivDirection.setImageResource(arrow)
        b.ivDirection.setColorFilter(Color.parseColor(arrowColor))

        val middle = when (status) {
            "missed" -> "Missed"
            "declined", "rejected" -> "Declined"
            "failed" -> "Failed"
            else -> CallInfo.duration(c.durationSeconds ?: 0L)
        }
        val time = com.app.hihlo.ui.profile.adapter.TxnInfo.time(CallInfo.date(c))
        b.tvSub.text = listOf(if (video) "Video" else "Audio", middle, time)
            .filter { it.isNotEmpty() }.joinToString(" · ")

        // Coins: only for calls that were charged or refunded; missed / declined show none.
        val coins = c.coins
        val showCoins = coins != null && (status == "completed" || c.refunded == true)
        b.llCoins.isVisible = showCoins
        if (showCoins) {
            val n = coins ?: 0L
            b.tvCoins.text = when {
                n > 0 -> "+" + CallInfo.number(n)
                n < 0 -> "-" + CallInfo.number(-n)
                else -> "0"
            }
            b.tvCoins.setTextColor(Color.parseColor(if (n > 0) "#36CC68" else if (n < 0) "#F85759" else "#FFFFFF"))
        }

        val pill: Triple<String, Int, String>? = when {
            c.refunded == true -> Triple("Refunded", R.drawable.bg_ch_pill_refunded, "#76B5FC")
            status == "completed" -> Triple("Completed", R.drawable.bg_ch_pill_completed, "#4BCA6F")
            status == "missed" -> Triple("Missed", R.drawable.bg_ch_pill_missed, "#FD575B")
            status == "declined" || status == "rejected" -> Triple("Declined", R.drawable.bg_ch_pill_declined, "#CFD0D5")
            status == "failed" -> Triple("Failed", R.drawable.bg_ch_pill_missed, "#FD575B")
            else -> null
        }
        b.tvStatus.isVisible = pill != null
        pill?.let {
            b.tvStatus.text = it.first
            b.tvStatus.setBackgroundResource(it.second)
            b.tvStatus.setTextColor(Color.parseColor(it.third))
        }
        val lp = b.tvStatus.layoutParams as android.view.ViewGroup.MarginLayoutParams
        lp.topMargin = if (showCoins) b.root.resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._3sdp) else 0
        b.tvStatus.layoutParams = lp
    }
}
