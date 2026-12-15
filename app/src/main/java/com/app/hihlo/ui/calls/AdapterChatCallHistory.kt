package com.app.hihlo.ui.calls

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.ItemChatCallHeaderBinding
import com.app.hihlo.databinding.ItemChatCallRowBinding
import com.app.hihlo.model.call_history.CallHistoryResponse.Call
import com.app.hihlo.ui.profile.adapter.CallInfo
import com.app.hihlo.ui.profile.adapter.TxnInfo
import com.bumptech.glide.Glide

/** Chats Call History list item: a date label, or one call (or a run of missed calls from one person). */
sealed class ChatCallItem {
    data class Header(val label: String) : ChatCallItem()
    data class Row(val call: Call, val count: Int, val last: Boolean) : ChatCallItem()
}

/** Chats Call History rows (Ajay screenshot 2026-12-15). */
class AdapterChatCallHistory(
    private val onRowClick: (Call) -> Unit,
    private val onCallClick: (Call) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        private val WHITE = Color.WHITE
        private val RED = Color.parseColor("#EA7273")
        private val GREEN = Color.parseColor("#4FB06A")
        private val BLUE = Color.parseColor("#6BA4DB")
        private val PINK = Color.parseColor("#EB74B4")
        private val TEAL = Color.parseColor("#59CBDD")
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
        val status = CallInfo.status(c)
        val outgoing = CallInfo.isOutgoing(c)
        val missedIn = CallInfo.isMissed(c) && !outgoing
        val notAnswered = CallInfo.isMissed(c) && outgoing

        b.root.setOnClickListener { onRowClick(c) }
        b.btnCall.setOnClickListener { onCallClick(c) }

        Glide.with(b.ivAvatar).load(user?.profileImage).placeholder(R.drawable.profile_placeholder)
            .error(R.drawable.profile_placeholder).into(b.ivAvatar)
        b.ivDot.isVisible = user?.liveStatus != null
        b.ivDot.setImageResource(if (user?.liveStatus == "1") R.drawable.online_status_green else R.drawable.offline_status_red)

        val name = user?.name?.takeIf { it.isNotBlank() } ?: user?.username.orEmpty()
        b.tvName.text = if (item.count > 1) "$name (${item.count})" else name
        b.tvName.setTextColor(if (missedIn) RED else WHITE)
        b.ivTick.isVisible = user?.isVerified == 1

        val (arrow, arrowColor) = when {
            missedIn -> R.drawable.ic_cx_x to RED
            outgoing -> R.drawable.ic_cx_arrow_up_right to BLUE
            else -> R.drawable.ic_cx_arrow_down_left to GREEN
        }
        b.ivDirection.setImageResource(arrow)
        ImageViewCompat.setImageTintList(b.ivDirection, ColorStateList.valueOf(arrowColor))
        b.ivType.setImageResource(if (video) R.drawable.ic_cx_video else R.drawable.ic_cx_phone)

        val middle = when {
            missedIn -> "Missed"
            notAnswered -> "Not answered"
            status == "declined" || status == "rejected" -> "Declined"
            status == "failed" -> "Failed"
            else -> CallInfo.duration(c.durationSeconds ?: 0L)
        }
        b.tvSub.text = listOf(middle, TxnInfo.time(CallInfo.date(c))).filter { it.isNotEmpty() }.joinToString(" · ")

        val coins = c.coins ?: 0L
        b.llCoins.isVisible = coins != 0L
        b.tvCoins.text = (if (coins > 0) "+" else "-") + CallInfo.number(kotlin.math.abs(coins))
        b.tvCoins.setTextColor(if (coins > 0) Color.parseColor("#4FC36D") else Color.parseColor("#E06F6E"))

        b.btnCall.setBackgroundResource(if (video) R.drawable.bg_cx_call_video else R.drawable.bg_cx_call_audio)
        b.btnCall.setImageResource(if (video) R.drawable.ic_cx_video else R.drawable.ic_cx_phone)
        ImageViewCompat.setImageTintList(b.btnCall, ColorStateList.valueOf(if (video) PINK else TEAL))

        b.vDivider.isVisible = !item.last
    }
}
