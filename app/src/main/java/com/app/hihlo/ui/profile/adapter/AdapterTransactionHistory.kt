package com.app.hihlo.ui.profile.adapter

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.ItemTxnHeaderBinding
import com.app.hihlo.databinding.ItemTxnRowBinding
import com.app.hihlo.model.wallet_history.WalletHistoryResponse.Payload.History
import com.bumptech.glide.Glide
import com.google.android.material.card.MaterialCardView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** What kind of coin movement a wallet history entry is (Transaction History, Ajay 2026-12-14). */
enum class TxnKind { RECEIVED, SENT, PURCHASED }

/** Reads the raw wallet history fields into what the Transaction History rows show. */
object TxnInfo {

    private val PURCHASE_SOURCES = setOf(
        "RECHARGE", "PURCHASE", "ADD_COINS", "ADDCOINS", "TOPUP", "TOP_UP", "RAZORPAY", "PAYMENT", "BUY"
    )

    fun isWithdrawal(h: History) = h.transaction_source.equals("WITHDRAWAL", ignoreCase = true)
    fun isCredit(h: History) = h.transaction_type.equals("CREDIT", ignoreCase = true)

    fun kind(h: History): TxnKind {
        val source = h.transaction_source?.uppercase(Locale.US)?.trim().orEmpty()
        return when {
            !isCredit(h) -> TxnKind.SENT
            source in PURCHASE_SOURCES || source.contains("RECHARGE") || source.contains("PURCHASE") -> TxnKind.PURCHASED
            else -> TxnKind.RECEIVED
        }
    }

    fun name(h: History, fallback: String?): String = when {
        kind(h) == TxnKind.PURCHASED -> "Coins purchased"
        isWithdrawal(h) -> h.user_name?.takeIf { it.isNotBlank() } ?: "Withdrawal"
        isCredit(h) -> h.from_user_name.nb() ?: h.user_name.nb() ?: h.receiver_name.nb() ?: fallback ?: "User"
        else -> h.to_user_name.nb() ?: h.receiver_name.nb() ?: h.recipient_name.nb() ?: h.user_name.nb() ?: fallback ?: "User"
    }

    fun image(h: History): String? = when {
        kind(h) == TxnKind.PURCHASED -> null
        isWithdrawal(h) -> h.user_profile_image.nb()
        isCredit(h) -> h.from_user_profile_image.nb() ?: h.user_profile_image.nb() ?: h.receiver_profile_image.nb()
        else -> h.to_user_profile_image.nb() ?: h.receiver_profile_image.nb() ?: h.recipient_profile_image.nb() ?: h.user_profile_image.nb()
    }

    /** Profile to open on tap, or null (purchases, withdrawals). */
    fun targetUserId(h: History): String? = when {
        kind(h) == TxnKind.PURCHASED || isWithdrawal(h) -> null
        !h.receiver_id.isNullOrBlank() -> h.receiver_id
        !h.recipient_id.isNullOrBlank() -> h.recipient_id
        !h.caller_id.isNullOrBlank() -> h.caller_id
        !h.sender_id.isNullOrBlank() -> h.sender_id
        h.user_id != null && h.user_id != 0 -> h.user_id.toString()
        else -> null
    }

    /** "Gift received · Heart", "Recharge · ₹100", "Withdrawal", "Received". */
    fun action(h: History): String {
        val source = h.transaction_source?.uppercase(Locale.US).orEmpty()
        val coins = h.coins ?: 0
        return when {
            kind(h) == TxnKind.PURCHASED -> {
                val paid = h.amount?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
                    ?.let { it.toDoubleOrNull()?.let { d -> AdapterRechargeCoins.formatCount(d.toInt()) } ?: it }
                    ?: AdapterRechargeCoins.formatCount(coins)
                "Recharge · ₹$paid"
            }
            isWithdrawal(h) -> "Withdrawal"
            source == "GIFT" -> {
                val base = if (isCredit(h)) "Gift received" else "Gift sent"
                h.gift_name.nb()?.let { "$base · $it" } ?: base
            }
            source.contains("CALL") -> if (isCredit(h)) "Call earning" else "Call"
            isCredit(h) -> "Received"
            else -> "Sent"
        }
    }

    fun date(h: History): Date? = try {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.parse(h.created_at ?: "")
    } catch (e: Exception) {
        null
    }

    fun time(d: Date?): String = d?.let {
        SimpleDateFormat("h:mm a", Locale.US).format(it).lowercase(Locale.US)
    } ?: ""

    /** "Today", "Yesterday" or "12 Dec 2026". */
    fun dayLabel(d: Date?): String {
        if (d == null) return "Earlier"
        val day = Calendar.getInstance().apply { time = d }
        val today = Calendar.getInstance()
        fun same(a: Calendar, b: Calendar) =
            a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
        if (same(day, today)) return "Today"
        today.add(Calendar.DAY_OF_YEAR, -1)
        if (same(day, today)) return "Yesterday"
        return SimpleDateFormat("d MMM yyyy", Locale.US).format(d)
    }

    private fun String?.nb(): String? = this?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", true) }
}

/** Header ("Today") or a row; [first]/[last] say where the row sits in its date card. */
sealed class TxnItem {
    data class Header(val label: String) : TxnItem()
    data class Row(val history: History, val first: Boolean, val last: Boolean) : TxnItem()
}

class AdapterTransactionHistory(
    private val fallbackName: String?,
    private val onUserClick: (String) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private var items: List<TxnItem> = emptyList()

    fun submit(list: List<TxnItem>) {
        items = list
        notifyDataSetChanged()
    }

    override fun getItemViewType(position: Int) = if (items[position] is TxnItem.Header) 0 else 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == 0) HeaderVH(ItemTxnHeaderBinding.inflate(inflater, parent, false))
        else RowVH(ItemTxnRowBinding.inflate(inflater, parent, false))
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is TxnItem.Header -> (holder as HeaderVH).binding.tvDate.text = item.label
            is TxnItem.Row -> (holder as RowVH).bind(item)
        }
    }

    override fun getItemCount() = items.size

    inner class HeaderVH(val binding: ItemTxnHeaderBinding) : RecyclerView.ViewHolder(binding.root)

    inner class RowVH(val binding: ItemTxnRowBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(row: TxnItem.Row) = binding.apply {
            val h = row.history
            val kind = TxnInfo.kind(h)
            val name = TxnInfo.name(h, fallbackName)

            rowRoot.setBackgroundResource(
                when {
                    row.first && row.last -> R.drawable.bg_txn_card
                    row.first -> R.drawable.bg_txn_group_top
                    row.last -> R.drawable.bg_txn_group_bottom
                    else -> R.drawable.bg_txn_group_mid
                }
            )
            divider.isVisible = !row.last

            // Avatar: photo, else coloured letter; purchases get the gradient coin circle.
            val card = avatarFrame.getChildAt(0) as MaterialCardView
            val image = TxnInfo.image(h)
            ivPurchaseCoin.isVisible = kind == TxnKind.PURCHASED
            ivPurchaseBg.isVisible = kind == TxnKind.PURCHASED
            if (kind == TxnKind.PURCHASED) {
                card.setCardBackgroundColor(Color.TRANSPARENT)
                Glide.with(root).clear(ivAvatar)
                ivAvatar.setImageDrawable(null)
                tvAvatarLetter.isVisible = false
            } else {
                card.setCardBackgroundColor(letterColor(name))
                tvAvatarLetter.text = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
                tvAvatarLetter.isVisible = image == null
                if (image != null) {
                    Glide.with(root).load(image).error(R.drawable.profile_placeholder).into(ivAvatar)
                } else {
                    Glide.with(root).clear(ivAvatar)
                    ivAvatar.setImageDrawable(null)
                }
            }

            ivBadge.setImageResource(
                when (kind) {
                    TxnKind.RECEIVED -> R.drawable.ic_wallet_badge_credit
                    TxnKind.SENT -> R.drawable.ic_wallet_badge_debit
                    TxnKind.PURCHASED -> R.drawable.ic_wallet_badge_purchase
                }
            )

            tvName.text = name
            tvSubtitle.text = TxnInfo.action(h) + "  •  " + TxnInfo.time(TxnInfo.date(h))

            val coins = AdapterRechargeCoins.formatCount(h.coins ?: 0)
            tvAmount.text = if (kind == TxnKind.SENT) "-$coins" else "+$coins"
            tvAmount.setTextColor(
                when (kind) {
                    TxnKind.RECEIVED -> GREEN
                    TxnKind.SENT -> RED
                    TxnKind.PURCHASED -> BLUE
                }
            )

            val target = TxnInfo.targetUserId(h)
            root.setOnClickListener(if (target != null) View.OnClickListener { onUserClick(target) } else null)
            root.isClickable = target != null
        }
    }

    companion object {
        val GREEN = Color.parseColor("#52C069")
        val RED = Color.parseColor("#EE5D62")
        val BLUE = Color.parseColor("#4DA8F1")
        private val LETTER_COLORS = intArrayOf(
            Color.parseColor("#FB8C44"), Color.parseColor("#5A78FE"), Color.parseColor("#A55BF6"),
            Color.parseColor("#2EB5A0"), Color.parseColor("#EE5D8A"), Color.parseColor("#E0A82E")
        )

        fun letterColor(name: String): Int =
            LETTER_COLORS[(name.trim().lowercase().hashCode() and 0x7fffffff) % LETTER_COLORS.size]
    }
}
