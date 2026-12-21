package com.app.hihlo.ui.profile.adapter

import android.graphics.Color
import android.graphics.Paint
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
enum class TxnKind { RECEIVED, SENT, WITHDRAWAL, PURCHASED }

/**
 * Where a withdrawal stands (Ajay 2026-12-15): Pending (amber), Successful (green),
 * Failed · Refunded (red, amount struck through). UNKNOWN = the server sent no status we
 * recognise; the row then shows no pill rather than a guessed one.
 */
enum class WithdrawStatus { PENDING, SUCCESS, FAILED, UNKNOWN }

/** Reads the raw wallet history fields into what the Transaction History rows show. */
object TxnInfo {

    private val PURCHASE_SOURCES = setOf(
        "RECHARGE", "PURCHASE", "ADD_COINS", "ADDCOINS", "TOPUP", "TOP_UP", "RAZORPAY", "PAYMENT", "BUY"
    )

    fun isCredit(h: History) = h.transaction_type.equals("CREDIT", ignoreCase = true)

    /** A withdrawal request from the user's wallet (wallet-history row, transaction_source WITHDRAWAL). */
    fun isWithdrawal(h: History) =
        !isCredit(h) && h.transaction_source?.uppercase(Locale.US)?.contains("WITHDRAW") == true

    fun kind(h: History): TxnKind {
        val source = h.transaction_source?.uppercase(Locale.US)?.trim().orEmpty()
        return when {
            isWithdrawal(h) -> TxnKind.WITHDRAWAL
            !isCredit(h) -> TxnKind.SENT
            source in PURCHASE_SOURCES || source.contains("RECHARGE") || source.contains("PURCHASE") -> TxnKind.PURCHASED
            else -> TxnKind.RECEIVED
        }
    }

    /** The OTHER person's name (receiver for sent, sender for received), never the user's own. */
    fun name(context: android.content.Context, h: History): String = when {
        kind(h) == TxnKind.PURCHASED -> "Coins purchased"
        isWithdrawal(h) -> "Withdrawal"
        else -> com.app.hihlo.utils.WalletCounterparty.resolve(context, h).name
            // No person on the row (calls / chat today): the server's own text,
            // "Video call earnings", "Chat charges".
            ?: h.description.nb()?.takeUnless { it.length > 32 }
            ?: if (h.transaction_source.equals("GIFT", ignoreCase = true)) {
                if (isCredit(h)) "Gift received" else "Gift sent"
            } else {
                if (isCredit(h)) "Coins received" else "Coins sent"
            }
    }

    fun image(context: android.content.Context, h: History): String? = when {
        kind(h) == TxnKind.PURCHASED || isWithdrawal(h) -> null
        else -> com.app.hihlo.utils.WalletCounterparty.resolve(context, h).image
    }

    /** Profile to open on tap (the other person), or null (purchases, withdrawals). */
    fun targetUserId(context: android.content.Context, h: History): String? = when {
        kind(h) == TxnKind.PURCHASED || isWithdrawal(h) -> null
        else -> com.app.hihlo.utils.WalletCounterparty.otherId(context, h)
    }

    /** Status of a withdrawal row, read from the wallet-history "status" field. */
    fun withdrawStatus(h: History): WithdrawStatus {
        val s = h.status?.trim()?.uppercase(Locale.US)?.replace(' ', '_').orEmpty()
        return when {
            s.isEmpty() || s == "NULL" -> WithdrawStatus.UNKNOWN
            s in setOf("FAILED", "FAIL", "FAILURE", "REJECTED", "DECLINED", "CANCELLED", "CANCELED",
                "REFUNDED", "REVERSED", "ERROR", "2") -> WithdrawStatus.FAILED
            s in setOf("SUCCESS", "SUCCESSFUL", "SUCCEEDED", "COMPLETED", "COMPLETE", "APPROVED", "PAID",
                "DONE", "PROCESSED", "SETTLED", "1") -> WithdrawStatus.SUCCESS
            s in setOf("PENDING", "PROCESSING", "IN_PROGRESS", "INITIATED", "REQUESTED", "UNDER_REVIEW",
                "IN_REVIEW", "QUEUED", "0") -> WithdrawStatus.PENDING
            s.contains("FAIL") || s.contains("REJECT") || s.contains("REFUND") -> WithdrawStatus.FAILED
            s.contains("SUCCESS") || s.contains("COMPLET") || s.contains("APPROV") -> WithdrawStatus.SUCCESS
            s.contains("PEND") || s.contains("PROCESS") -> WithdrawStatus.PENDING
            else -> WithdrawStatus.UNKNOWN
        }
    }

    /** "Bank transfer" (default) or "UPI transfer", from withdrawal_type. */
    fun withdrawMethod(h: History): String =
        if (h.withdrawal_type?.uppercase(Locale.US)?.contains("UPI") == true) "UPI transfer" else "Bank transfer"

    /** "Gift received · Heart", "Recharge · ₹100", "Bank transfer", "Received". */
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
            isWithdrawal(h) -> withdrawMethod(h)
            source == "GIFT" -> {
                val base = if (isCredit(h)) "Gift received" else "Gift sent"
                h.gift_name.nb()?.let { "$base · $it" } ?: base
            }
            source.contains("VIDEO_CALL") -> if (isCredit(h)) "Video call earning" else "Video call"
            source.contains("AUDIO_CALL") -> if (isCredit(h)) "Audio call earning" else "Audio call"
            source.contains("CALL") -> if (isCredit(h)) "Call earning" else "Call"
            source.contains("CHAT") -> if (isCredit(h)) "Chat earning" else "Chat"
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
            val name = TxnInfo.name(root.context, h)

            rowRoot.setBackgroundResource(
                when {
                    row.first && row.last -> R.drawable.bg_txn_card
                    row.first -> R.drawable.bg_txn_group_top
                    row.last -> R.drawable.bg_txn_group_bottom
                    else -> R.drawable.bg_txn_group_mid
                }
            )
            divider.isVisible = !row.last

            // Avatar: photo, else coloured letter; purchases get the gradient coin circle,
            // withdrawals a white rupee on teal.
            val card = avatarFrame.getChildAt(0) as MaterialCardView
            val image = TxnInfo.image(root.context, h)
            ivPurchaseCoin.isVisible = kind == TxnKind.PURCHASED
            ivPurchaseBg.isVisible = kind == TxnKind.PURCHASED
            ivRupee.isVisible = kind == TxnKind.WITHDRAWAL
            if (kind == TxnKind.WITHDRAWAL) {
                card.setCardBackgroundColor(TEAL)
                Glide.with(root).clear(ivAvatar)
                ivAvatar.setImageDrawable(null)
                tvAvatarLetter.isVisible = false
            } else if (kind == TxnKind.PURCHASED) {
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

            val status = if (kind == TxnKind.WITHDRAWAL) TxnInfo.withdrawStatus(h) else WithdrawStatus.UNKNOWN
            ivBadge.isVisible = !(kind == TxnKind.WITHDRAWAL && status == WithdrawStatus.UNKNOWN)
            ivBadge.setImageResource(
                when (kind) {
                    TxnKind.RECEIVED -> R.drawable.ic_wallet_badge_credit
                    TxnKind.SENT -> R.drawable.ic_wallet_badge_debit
                    TxnKind.PURCHASED -> R.drawable.ic_wallet_badge_purchase
                    TxnKind.WITHDRAWAL -> when (status) {
                        WithdrawStatus.SUCCESS -> R.drawable.ic_txn_badge_success
                        WithdrawStatus.FAILED -> R.drawable.ic_txn_badge_failed
                        else -> R.drawable.ic_txn_badge_pending
                    }
                }
            )

            tvName.text = name
            tvSubtitle.text = TxnInfo.action(h) + "  •  " + TxnInfo.time(TxnInfo.date(h))

            val coins = AdapterRechargeCoins.formatCount(h.coins ?: 0)
            tvAmount.text = if (kind == TxnKind.SENT || kind == TxnKind.WITHDRAWAL) "-$coins" else "+$coins"
            tvAmount.setTextColor(
                when (kind) {
                    TxnKind.RECEIVED -> GREEN
                    TxnKind.SENT, TxnKind.WITHDRAWAL -> if (status == WithdrawStatus.FAILED) STRUCK else RED
                    TxnKind.PURCHASED -> BLUE
                }
            )
            // Failed withdrawals were refunded, so the amount is struck through.
            tvAmount.paintFlags = if (status == WithdrawStatus.FAILED)
                tvAmount.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            else tvAmount.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()

            tvStatus.isVisible = kind == TxnKind.WITHDRAWAL && status != WithdrawStatus.UNKNOWN
            when (status) {
                WithdrawStatus.PENDING -> {
                    tvStatus.text = "Pending"
                    tvStatus.setTextColor(AMBER)
                    tvStatus.setBackgroundResource(R.drawable.bg_txn_status_pending)
                }
                WithdrawStatus.SUCCESS -> {
                    tvStatus.text = "Successful"
                    tvStatus.setTextColor(PILL_GREEN)
                    tvStatus.setBackgroundResource(R.drawable.bg_txn_status_success)
                }
                WithdrawStatus.FAILED -> {
                    tvStatus.text = "Failed · Refunded"
                    tvStatus.setTextColor(PILL_RED)
                    tvStatus.setBackgroundResource(R.drawable.bg_txn_status_failed)
                }
                WithdrawStatus.UNKNOWN -> Unit
            }

            val target = TxnInfo.targetUserId(root.context, h)
            root.setOnClickListener(if (target != null) View.OnClickListener { onUserClick(target) } else null)
            root.isClickable = target != null
        }
    }

    companion object {
        val GREEN = Color.parseColor("#52C069")
        val RED = Color.parseColor("#EE5D62")
        val BLUE = Color.parseColor("#4DA8F1")
        val TEAL = Color.parseColor("#1F96AA")
        val AMBER = Color.parseColor("#F5BE55")
        val PILL_GREEN = Color.parseColor("#52C470")
        val PILL_RED = Color.parseColor("#EE4A4C")
        val STRUCK = Color.parseColor("#86858B")
        private val LETTER_COLORS = intArrayOf(
            Color.parseColor("#FB8C44"), Color.parseColor("#5A78FE"), Color.parseColor("#A55BF6"),
            Color.parseColor("#2EB5A0"), Color.parseColor("#EE5D8A"), Color.parseColor("#E0A82E")
        )

        fun letterColor(name: String): Int =
            LETTER_COLORS[(name.trim().lowercase().hashCode() and 0x7fffffff) % LETTER_COLORS.size]
    }
}
