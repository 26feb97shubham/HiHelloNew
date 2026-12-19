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
import com.app.hihlo.model.add_coins.AddCoinsRequest
import com.app.hihlo.model.recharge_package.response.RechargePackageListResponse
import com.app.hihlo.ui.profile.fragment.BuyCoinsBottomSheet
import com.app.hihlo.ui.profile.fragment.BuyCoinsHost
import com.app.hihlo.ui.profile.fragment.CoinPayment
import com.app.hihlo.ui.profile.view_model.RechargeCoinsViewModel
import com.razorpay.PaymentResultListener

/**
 * Transaction History (Ajay reference 2026-12-14), opened from the Wallet screen's
 * History button and "See all". Uses the same wallet-history API as the Wallet screen:
 * Received / Sent / Total coins card, filter chips and rows grouped by day.
 * Ajay 2026-12-19: the third column shows the wallet balance ("Total coins", was Purchased) with
 * a plus icon; tapping it opens the same Buy Coins sheet as the Wallet page.
 */
class TransactionHistoryActivity : BaseActivity<ActivityTransactionHistoryBinding>(),
    PaymentResultListener, BuyCoinsHost {

    private val viewModel: WalletHistoryViewModel by viewModels()
    private var history: List<WalletHistoryResponse.Payload.History> = emptyList()
    private var filter: TxnKind? = null
    /** One page per chip, same order as the chips (tap or swipe, Ajay 2026-12-17). */
    private val pageKinds = listOf<TxnKind?>(null, TxnKind.RECEIVED, TxnKind.SENT, TxnKind.WITHDRAWAL, TxnKind.PURCHASED)
    private val pageAdapters = arrayOfNulls<AdapterTransactionHistory>(5)
    private val pageEmpty = arrayOfNulls<TextView>(5)
    private var myName: String? = null
    private var user: com.app.hihlo.ui.signUpToHome.LoginPayload? = null
    private val viewModelRecharge: RechargeCoinsViewModel by viewModels()
    private var packages: List<RechargePackageListResponse.Payload>? = null
    override var selectedCoins = ""

    override fun getLayoutId(): Int = R.layout.activity_transaction_history

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keep the header below the status bar (edge-to-edge). Shared helper: utils/SystemBarPadding.kt
        binding.root.keepBelowStatusBar(binding.root.statusReserve(resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._37sdp)))
        val user = Preferences.getCustomModelPreference<LoginResponse>(this, LOGIN_DATA)?.payload
        this.user = user
        myName = user?.name
        setUpPager()
        binding.backButton.setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        binding.summaryReceived.ivIcon.setImageResource(R.drawable.ic_txn_summary_received)
        binding.summaryReceived.tvLabel.text = "Received"
        binding.summarySent.ivIcon.setImageResource(R.drawable.ic_txn_summary_sent)
        binding.summarySent.tvLabel.text = "Sent"
        binding.summaryPurchased.ivIcon.setImageResource(R.drawable.ic_txn_summary_purchased)
        binding.summaryPurchased.tvLabel.text = "Total coins"
        binding.summaryPurchased.root.setOnClickListener { openBuyCoins() }

        binding.chipAll.setOnClickListener { binding.txnPager.setCurrentItem(0, true) }
        binding.chipReceived.setOnClickListener { binding.txnPager.setCurrentItem(1, true) }
        binding.chipSent.setOnClickListener { binding.txnPager.setCurrentItem(2, true) }
        binding.chipWithdrawal.setOnClickListener { binding.txnPager.setCurrentItem(3, true) }
        binding.chipPurchased.setOnClickListener { binding.txnPager.setCurrentItem(4, true) }
        updateChips()
        stretchChipsToEdges()

        observe()
        viewModel.hitWalletHistoryDataApi("Bearer " + user?.authToken)
        viewModelRecharge.hitRechargeCoinsApi()
    }

    private fun observe() {
        viewModelRecharge.getRechargeCoinsLiveData().observe(this) {
            // Packs load quietly in the background (no spinner over the history).
            when (it.status) {
                Status.SUCCESS -> setPackages(CoinPayment.packagesOrDefault(it.data?.payload))
                Status.ERROR -> setPackages(CoinPayment.DEFAULT_PACKAGES)
                Status.LOADING -> Unit
            }
        }
        viewModelRecharge.getAddCoinsLiveData().observe(this) {
            when (it.status) {
                Status.SUCCESS -> {
                    ProcessDialog.dismissDialog(true)
                    // New balance + the new "Coins purchased" row.
                    if (it.data?.code == 200) viewModel.hitWalletHistoryDataApi("Bearer " + user?.authToken)
                }
                Status.LOADING -> ProcessDialog.showDialog(this, true)
                Status.ERROR -> {
                    Log.e("TransactionHistory", "add coins failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
            }
        }
        viewModel.getWalletHistoryLiveData().observe(this) {
            when (it.status) {
                Status.SUCCESS -> {
                    if (it.data?.status == 1 && it.data.code == 200) {
                        history = it.data.payload?.history ?: emptyList()
                        totalCoins = it.data.payload?.totalCoins ?: 0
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
        binding.summaryPurchased.tvCount.text = AdapterRechargeCoins.formatCount(totalCoins)
    }

    private var totalCoins = 0

    // ---- Buy Coins sheet (same sheet as the Wallet page) ----

    private fun openBuyCoins() {
        if (isFinishing || supportFragmentManager.isStateSaved) return
        if (supportFragmentManager.findFragmentByTag(BuyCoinsBottomSheet.TAG) != null) return
        BuyCoinsBottomSheet().show(supportFragmentManager, BuyCoinsBottomSheet.TAG)
    }

    private fun setPackages(list: List<RechargePackageListResponse.Payload>) {
        packages = list
        if (list.none { it.coins.toString() == selectedCoins }) {
            selectedCoins = list.firstOrNull()?.coins?.toString().orEmpty()
        }
        (supportFragmentManager.findFragmentByTag(BuyCoinsBottomSheet.TAG) as? BuyCoinsBottomSheet)
            ?.showPackages(list)
    }

    override fun currentPackages(): List<RechargePackageListResponse.Payload> =
        packages ?: CoinPayment.DEFAULT_PACKAGES

    override fun startCoinPayment() = CoinPayment.open(this, selectedCoins, user)

    override fun onPaymentSuccess(razorpayPaymentID: String) {
        Toast.makeText(this, "Payment Successful", Toast.LENGTH_SHORT).show()
        viewModelRecharge.hitAddCoinsApi(
            token = "Bearer " + user?.authToken,
            request = AddCoinsRequest(payment_id = razorpayPaymentID, coins = selectedCoins, amount = selectedCoins)
        )
    }

    override fun onPaymentError(code: Int, response: String?) {
        Toast.makeText(this, "Payment Failed: $response", Toast.LENGTH_SHORT).show()
        Log.e("Razorpay", "Error ($code): $response")
    }

    /**
     * Pages: all five built at once (offscreen limit 4) from the same loaded history, so a
     * swipe never shows a loading / empty flash. The selected chip follows the page.
     */
    private fun setUpPager() {
        val pager = binding.txnPager
        pager.offscreenPageLimit = pageKinds.size - 1
        pager.adapter = object : androidx.recyclerview.widget.RecyclerView.Adapter<PageHolder>() {
            override fun getItemCount() = pageKinds.size
            override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): PageHolder {
                val page = com.app.hihlo.databinding.ItemTxnPageBinding.inflate(layoutInflater, parent, false)
                page.root.layoutParams = androidx.recyclerview.widget.RecyclerView.LayoutParams(-1, -1)
                return PageHolder(page)
            }
            override fun onBindViewHolder(holder: PageHolder, position: Int) {
                val a = AdapterTransactionHistory(myName) { userId -> openProfile(userId) }
                holder.page.rvTransactions.adapter = a
                pageAdapters[position] = a
                pageEmpty[position] = holder.page.tvEmpty
                renderPage(position)
            }
        }
        pager.registerOnPageChangeCallback(object : androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                filter = pageKinds[position]
                updateChips()
                // Keep the selected chip in view when the row is wider than the screen.
                val chip = listOf(binding.chipAll, binding.chipReceived, binding.chipSent,
                    binding.chipWithdrawal, binding.chipPurchased)[position]
                binding.chipScroll.post {
                    val sv = binding.chipScroll
                    val left = chip.left - sv.paddingLeft
                    val right = chip.right + sv.paddingRight - sv.width
                    if (sv.scrollX > left) sv.smoothScrollTo(left, 0)
                    else if (sv.scrollX < right) sv.smoothScrollTo(right, 0)
                }
            }
        })
    }

    private class PageHolder(val page: com.app.hihlo.databinding.ItemTxnPageBinding) :
        androidx.recyclerview.widget.RecyclerView.ViewHolder(page.root)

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

    private fun render() {
        pageKinds.indices.forEach { renderPage(it) }
    }

    /** Newest first, grouped by day; rows of one day form one rounded card. */
    private fun renderPage(position: Int) {
        val adapter = pageAdapters[position] ?: return
        val kind = pageKinds[position]
        val rows = history
            .filter { kind == null || TxnInfo.kind(it) == kind }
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
        pageEmpty[position]?.isVisible = items.isEmpty()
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
