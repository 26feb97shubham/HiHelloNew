package com.app.hihlo.ui.profile.fragment

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import com.app.hihlo.R
import com.app.hihlo.databinding.BottomSheetTxnDetailBinding
import com.app.hihlo.databinding.ItemTxnDetailLineBinding
import com.app.hihlo.model.wallet_history.WalletHistoryResponse.Payload.History
import com.app.hihlo.ui.profile.adapter.AdapterRechargeCoins
import com.app.hihlo.ui.profile.adapter.AdapterTransactionHistory
import com.app.hihlo.ui.profile.adapter.TxnInfo
import com.app.hihlo.ui.profile.adapter.TxnKind
import com.app.hihlo.ui.profile.adapter.WithdrawStatus
import com.app.hihlo.utils.WalletCounterparty
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.gson.Gson
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * One coin movement in full, opened by a tap on any Transaction History row (Ajay 2026-12-28).
 * A line whose value the server did not send is left out. A tap on the person opens their
 * profile (what a tap on the row did before), a tap on the ID copies it.
 */
class TxnDetailSheet : BottomSheetDialogFragment() {

    interface Host {
        fun openProfile(userId: String)
    }

    companion object {
        const val TAG = "TxnDetailSheet"
        private const val ARG_HISTORY = "history"
        private val AMBER = Color.parseColor("#F5BE55")
        private val DONE = Color.parseColor("#5AD08F")

        fun of(history: History) = TxnDetailSheet().apply {
            arguments = bundleOf(ARG_HISTORY to Gson().toJson(history))
        }
    }

    override fun getTheme(): Int = R.style.TxnDetailSheetTheme

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val binding = BottomSheetTxnDetailBinding.inflate(inflater, container, false)
        Gson().fromJson(requireArguments().getString(ARG_HISTORY), History::class.java)?.let { fill(binding, it) }
        return binding.root
    }

    override fun onStart() {
        super.onStart()
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
    }

    private fun fill(binding: BottomSheetTxnDetailBinding, h: History) {
        val context = binding.root.context
        val kind = TxnInfo.kind(h)
        val out = kind == TxnKind.SENT || kind == TxnKind.WITHDRAWAL
        val hasPerson = kind == TxnKind.SENT || kind == TxnKind.RECEIVED
        val person = if (hasPerson) WalletCounterparty.resolve(context, h) else null
        val gift = TxnInfo.gift(h)
        val date = TxnInfo.date(h)
        val status = TxnInfo.status(h)

        showPicture(binding, kind, gift?.image, person, TxnInfo.name(context, h))
        binding.tvAmount.text = (if (out) "-" else "+") + AdapterRechargeCoins.formatCount(h.coins ?: 0)
        // Refunded: the coins came back.
        if (status == WithdrawStatus.FAILED) {
            binding.tvAmount.paintFlags = binding.tvAmount.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            binding.tvAmount.setTextColor(AdapterTransactionHistory.STRUCK)
        }
        binding.tvKind.text = TxnInfo.title(h)

        val direction = if (out) "To" else "From"
        person?.name?.let { name ->
            line(binding, direction, name) {
                picture.isVisible = true
                Glide.with(this@TxnDetailSheet).load(person.image).placeholder(R.drawable.profile_placeholder)
                    .error(R.drawable.profile_placeholder).circleCrop().into(picture)
                person.id?.let { id ->
                    root.setOnClickListener {
                        dismiss()
                        (activity as? Host)?.openProfile(id)
                    }
                }
            }
        }
        if (kind == TxnKind.WITHDRAWAL) line(binding, direction, TxnInfo.withdrawMethod(h))
        // Calls and chats can come without a person: the server's own words then.
        if (hasPerson && person?.name == null) TxnInfo.description(h)?.let { line(binding, "Details", it) }
        gift?.let {
            line(binding, "Gift", it.name) {
                picture.isVisible = true
                picture.layoutParams = picture.layoutParams.apply {
                    width = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._12sdp)
                    height = width
                }
                picture.setImageResource(it.image)
            }
        }
        if (kind == TxnKind.PURCHASED) line(binding, "Paid", TxnInfo.action(h))
        date?.let {
            line(binding, "Date", SimpleDateFormat("d MMM yyyy", Locale.US).format(it))
            line(binding, "Time", TxnInfo.time(it))
        }
        when (status) {
            WithdrawStatus.SUCCESS -> "Completed" to DONE
            WithdrawStatus.PENDING -> "Pending" to AMBER
            WithdrawStatus.FAILED -> "Failed, refunded" to AdapterTransactionHistory.RED
            WithdrawStatus.UNKNOWN -> null
        }?.let { (word, color) -> line(binding, "Status", word) { value.setTextColor(color) } }
        TxnInfo.transactionId(h)?.let { id ->
            line(binding, "Transaction ID", id) { root.setOnClickListener { copy(id) } }
        }
    }

    private fun showPicture(
        binding: BottomSheetTxnDetailBinding, kind: TxnKind, gift: Int?, person: WalletCounterparty.Person?, name: String
    ) {
        val picture = binding.ivPicture
        when {
            gift != null -> picture.setImageResource(gift)
            kind == TxnKind.PURCHASED -> picture.setImageResource(R.drawable.star_amount)
            kind == TxnKind.WITHDRAWAL -> picture.setImageResource(R.drawable.ic_coins_bank)
            person?.image != null -> {
                picture.layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                Glide.with(this).load(person.image).error(R.drawable.profile_placeholder).circleCrop().into(picture)
            }
            else -> {
                picture.isVisible = false
                binding.tvPictureLetter.isVisible = true
                binding.tvPictureLetter.text = name.trim().take(1).uppercase()
            }
        }
    }

    private fun line(
        binding: BottomSheetTxnDetailBinding, label: String, value: String, more: ItemTxnDetailLineBinding.() -> Unit = {}
    ) {
        val lines = binding.lines
        val row = ItemTxnDetailLineBinding.inflate(layoutInflater, lines, false)
        row.line.isVisible = lines.childCount > 0
        row.label.text = label
        row.value.text = value
        row.more()
        lines.addView(row.root)
    }

    private fun copy(id: String) {
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Transaction ID", id))
        // Android 13+ shows its own "copied" note.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(requireContext(), "Transaction ID copied", Toast.LENGTH_SHORT).show()
        }
    }
}
