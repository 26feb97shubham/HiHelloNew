package com.app.hihlo.ui.profile.activity

import com.app.hihlo.utils.statusReserve
import com.app.hihlo.utils.keepBelowStatusBar
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.app.hihlo.R
import com.app.hihlo.base.BaseActivity
import com.app.hihlo.databinding.ActivityTransactionHistoryBinding
import com.app.hihlo.model.wallet_history.WalletHistoryResponse
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.profile.adapter.AdapterRechargeCoins
import com.app.hihlo.ui.profile.adapter.AdapterTransactionHistory
import com.app.hihlo.ui.profile.adapter.TxnInfo
import com.app.hihlo.ui.profile.adapter.TxnItem
import com.app.hihlo.ui.profile.adapter.TxnKind
import com.app.hihlo.ui.profile.view_model.WalletHistoryViewModel
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status

/**
 * Transaction History (Ajay reference 2026-12-14), opened from the Wallet screen's
 * History button and "See all". Uses the same wallet-history API as the Wallet screen:
 * Received / Sent / Purchased totals, filter chips and rows grouped by day.
 */
class TransactionHistoryActivity : BaseActivity<ActivityTransactionHistoryBinding>() {

    private val viewModel: WalletHistoryViewModel by viewModels()
    private var history: List<WalletHistoryResponse.Payload.History> = emptyList()
    private var filter: TxnKind? = null
    private lateinit var adapter: AdapterTransactionHistory

    override fun getLayoutId(): Int = R.layout.activity_transaction_history

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keep the header below the status bar (edge-to-edge). Shared helper: utils/SystemBarPadding.kt
        binding.root.keepBelowStatusBar(binding.root.statusReserve(resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._37sdp)))
        val user = Preferences.getCustomModelPreference<LoginResponse>(this, LOGIN_DATA)?.payload
        adapter = AdapterTransactionHistory(user?.name) { userId -> openProfile(userId) }
        binding.rvTransactions.adapter = adapter
        binding.backButton.setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        binding.summaryReceived.ivIcon.setImageResource(R.drawable.ic_txn_summary_received)
        binding.summaryReceived.tvLabel.text = "Received"
        binding.summarySent.ivIcon.setImageResource(R.drawable.ic_txn_summary_sent)
        binding.summarySent.tvLabel.text = "Sent"
        binding.summaryPurchased.ivIcon.setImageResource(R.drawable.ic_txn_summary_purchased)
        binding.summaryPurchased.tvLabel.text = "Purchased"

        binding.chipAll.setOnClickListener { setFilter(null) }
        binding.chipReceived.setOnClickListener { setFilter(TxnKind.RECEIVED) }
        binding.chipSent.setOnClickListener { setFilter(TxnKind.SENT) }
        binding.chipWithdrawal.setOnClickListener { setFilter(TxnKind.WITHDRAWAL) }
        binding.chipPurchased.setOnClickListener { setFilter(TxnKind.PURCHASED) }
        updateChips()
        stretchChipsToEdges()

        observe()
        viewModel.hitWalletHistoryDataApi("Bearer " + user?.authToken)
    }

    private fun observe() {
        viewModel.getWalletHistoryLiveData().observe(this) {
            when (it.status) {
                Status.SUCCESS -> {
                    if (it.data?.status == 1 && it.data.code == 200) {
                        history = it.data.payload?.history ?: emptyList()
                        // Withdrawal status values the server really sends (for the status pills).
                        history.filter { h -> TxnInfo.isWithdrawal(h) }.map { h -> h.status to h.withdrawal_type }
                            .distinct().takeIf { s -> s.isNotEmpty() }
                            ?.let { s -> Log.d("TransactionHistory", "withdrawal status/type values: $s") }
                        showSummary()
                        render()
                        // Rows that only carry the other person's id get their name + DP here.
                        com.app.hihlo.utils.WalletCounterparty.prefetch(this, lifecycleScope, history) {
                            render()
                        }
                    } else {
                        Toast.makeText(this, "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }
                    ProcessDialog.dismissDialog(true)
                }
                Status.LOADING -> ProcessDialog.showDialog(this, true)
                Status.ERROR -> {
                    Log.e("TransactionHistory", "history failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
            }
        }
    }

    private fun showSummary() {
        fun total(kind: TxnKind) = history.filter { TxnInfo.kind(it) == kind }.sumOf { it.coins ?: 0 }
        binding.summaryReceived.tvCount.text = AdapterRechargeCoins.formatCount(total(TxnKind.RECEIVED))
        binding.summarySent.tvCount.text = AdapterRechargeCoins.formatCount(total(TxnKind.SENT))
        binding.summaryPurchased.tvCount.text = AdapterRechargeCoins.formatCount(total(TxnKind.PURCHASED))
    }

    private fun setFilter(kind: TxnKind?) {
        filter = kind
        updateChips()
        render()
    }

    private fun updateChips() {
        val chips = listOf<Pair<TextView, TxnKind?>>(
            binding.chipAll to null,
            binding.chipReceived to TxnKind.RECEIVED,
            binding.chipSent to TxnKind.SENT,
            binding.chipWithdrawal to TxnKind.WITHDRAWAL,
            binding.chipPurchased to TxnKind.PURCHASED
        )
        val medium = resources.getFont(R.font.app_font_medium)
        val semibold = resources.getFont(R.font.app_font_semibold)
        chips.forEach { (chip, kind) ->
            val selected = kind == filter
            chip.setBackgroundResource(if (selected) R.drawable.bg_txn_chip_selected else R.drawable.bg_txn_chip)
            chip.typeface = if (selected) semibold else medium
        }
    }

    /**
     * Ajay 2026-12-15: the chip row runs from the left card edge to the right card edge.
     * Each chip gets a fixed width = its text (measured in the wider SemiBold, so selecting a
     * chip never shifts the row) + side padding, and any spare width is shared out equally,
     * so the last chip ends exactly at the edge on every screen. If the chips are wider than
     * the screen they keep their natural width and the row stays scrollable as before.
     */
    private fun stretchChipsToEdges() {
        val chips = listOf(
            binding.chipAll, binding.chipReceived, binding.chipSent,
            binding.chipWithdrawal, binding.chipPurchased
        )
        val pad = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._10sdp)
        val measurePaint = android.text.TextPaint(chips.first().paint).apply {
            typeface = resources.getFont(R.font.app_font_semibold)
        }
        var laidOutFor = -1
        binding.chipScroll.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            val available = v.width - v.paddingStart - v.paddingEnd
            if (available <= 0 || available == laidOutFor) return@addOnLayoutChangeListener
            laidOutFor = available
            val natural = chips.map { kotlin.math.ceil(measurePaint.measureText(it.text.toString())).toInt() + 2 * pad }
            val gaps = chips.sumOf { (it.layoutParams as android.view.ViewGroup.MarginLayoutParams).marginEnd }
            val spare = (available - gaps - natural.sum()).coerceAtLeast(0)
            val each = spare / chips.size
            var left = spare - each * chips.size
            val widths = natural.map { it + each + if (left > 0) { left--; 1 } else 0 }
            // Posted: changing child sizes inside a layout pass would be ignored until the next one.
            v.post {
                chips.forEachIndexed { i, chip ->
                    chip.layoutParams = chip.layoutParams.apply { width = widths[i] }
                }
            }
        }
    }

    /** Newest first, grouped by day; rows of one day form one rounded card. */
    private fun render() {
        val rows = history
            .filter { filter == null || TxnInfo.kind(it) == filter }
            .map { it to TxnInfo.date(it) }
            .sortedByDescending { it.second?.time ?: Long.MIN_VALUE }
        val items = mutableListOf<TxnItem>()
        rows.groupBy { TxnInfo.dayLabel(it.second) }.forEach { (label, group) ->
            items += TxnItem.Header(label)
            group.forEachIndexed { i, (h, _) ->
                items += TxnItem.Row(h, first = i == 0, last = i == group.lastIndex)
            }
        }
        adapter.submit(items)
        binding.tvEmpty.isVisible = items.isEmpty()
    }

    private fun openProfile(userId: String) {
        val intent = Intent(this, HomeActivity::class.java).apply {
            putExtra("navigate_to_profile", true)
            putExtra("profile_user_id", userId)
            putExtra("profile_from", "wallet")
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        startActivity(intent)
    }
}
