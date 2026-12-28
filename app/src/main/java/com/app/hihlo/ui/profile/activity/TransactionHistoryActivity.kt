package com.app.hihlo.ui.profile.activity

import com.app.hihlo.utils.statusReserve
import com.app.hihlo.utils.keepBelowStatusBar
import com.app.hihlo.utils.padForSystemBars
import com.app.hihlo.utils.WalletHistoryPages
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.util.TypedValue
import android.widget.TextView
import android.widget.Toast
import androidx.activity.viewModels
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.app.hihlo.R
import com.app.hihlo.databinding.LayoutEmptyStateBinding
import com.app.hihlo.ui.common.EmptyState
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
import com.app.hihlo.ui.profile.fragment.TxnDetailSheet
import com.app.hihlo.ui.profile.view_model.RechargeCoinsViewModel
import com.razorpay.PaymentResultListener

/**
 * Transaction History (Ajay reference 2026-12-14), opened from the Wallet screen's
 * History button and "See all". Uses the same wallet-history API as the Wallet screen:
 * Earning / Sent / Total coins card, filter chips and rows grouped by day.
 * Ajay 2026-12-27: grey look; the "Add" pill at the top opens the same Buy Coins sheet as the
 * Wallet page ("Received" is now called "Earning").
 */
class TransactionHistoryActivity : BaseActivity<ActivityTransactionHistoryBinding>(),
    PaymentResultListener, BuyCoinsHost, TxnDetailSheet.Host {

    private companion object {
        /** Same as tvCount in item_txn_summary.xml. */
        const val COUNT_TEXT_SP = 21.8f
    }

    private val viewModel: WalletHistoryViewModel by viewModels()
    private var history: List<WalletHistoryResponse.Payload.History> = emptyList()
    private var filter: TxnKind? = null
    /** One page per chip, same order as the chips (tap or swipe, Ajay 2026-12-17). */
    private val pageKinds = listOf<TxnKind?>(null, TxnKind.RECEIVED, TxnKind.SENT, TxnKind.WITHDRAWAL, TxnKind.PURCHASED)
    private val pageAdapters = arrayOfNulls<AdapterTransactionHistory>(5)
    private val pageEmpty = arrayOfNulls<LayoutEmptyStateBinding>(5)
    /** The history has come: before that no page says it is empty. */
    private var loaded = false
    private var myName: String? = null
    private var user: com.app.hihlo.ui.signUpToHome.LoginPayload? = null
    private val viewModelRecharge: RechargeCoinsViewModel by viewModels()
    private var packages: List<RechargePackageListResponse.Payload>? = null
    override var selectedCoins = ""

    override fun getLayoutId(): Int = R.layout.activity_transaction_history

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keep the header below the status bar (edge-to-edge). Shared helper: utils/SystemBarPadding.kt
        binding.pageLayout.keepBelowStatusBar(
            binding.pageLayout.statusReserve(
                xmlTopPx = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._35sdp),
                gapPx = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._6sdp)
            )
        )
        binding.navFade.padForSystemBars(top = false)
        val user = Preferences.getCustomModelPreference<LoginResponse>(this, LOGIN_DATA)?.payload
        this.user = user
        myName = user?.name
        setUpPager()
        binding.backButton.setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        binding.summaryReceived.ivIcon.setImageResource(R.drawable.ic_coins_arrow_down)
        binding.summaryReceived.ivIcon.setColorFilter(getColor(R.color.coins_in))
        binding.summaryReceived.tvLabel.text = "Earning"
        binding.summarySent.ivIcon.setImageResource(R.drawable.ic_coins_arrow_up)
        binding.summarySent.ivIcon.setColorFilter(getColor(R.color.coins_out))
        binding.summarySent.tvLabel.text = "Sent"
        binding.summaryTotal.ivIcon.isVisible = false
        binding.summaryTotal.tvLabel.text = "Total coins"
        binding.btnAdd.setOnClickListener { openBuyCoins() }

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
                        loaded = true
                        loadLaterPages(it.data.payload)
                        totalCoins = it.data.payload?.totalCoins ?: 0
                        // Withdrawal status values the server really sends (for the status pills).
                        history.filter { h -> TxnInfo.isWithdrawal(h) }.map { h -> h.status to h.withdrawal_type }
                            .distinct().takeIf { s -> s.isNotEmpty() }
                            ?.let { s -> Log.d("TransactionHistory", "withdrawal status/type values: $s") }
                        showSummary()
                        render()
                        prefetchPeople()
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

    private var pagesJob: Job? = null

    /** The totals and the list need every page, not only the first; read quietly in the background. */
    private fun loadLaterPages(first: WalletHistoryResponse.Payload?) {
        pagesJob?.cancel()
        if (!WalletHistoryPages.hasMore(first)) return
        pagesJob = lifecycleScope.launch {
            history = WalletHistoryPages.all("Bearer " + user?.authToken, first)
            showSummary()
            render()
            prefetchPeople()
        }
    }

    /** Rows that only carry the other person's id get their name + DP here. */
    private fun prefetchPeople() =
        com.app.hihlo.utils.WalletCounterparty.prefetch(this, lifecycleScope, history) { render() }

    private fun showSummary() {
        fun total(kind: TxnKind) = history.filter { TxnInfo.kind(it) == kind && !TxnInfo.isRefund(it) }.sumOf { it.coins ?: 0 }
        showCount(binding.summaryReceived.tvCount, total(TxnKind.RECEIVED))
        showCount(binding.summarySent.tvCount, total(TxnKind.SENT))
        showCount(binding.summaryTotal.tvCount, totalCoins)
    }

    /** A long total gets smaller letters, so it always fits its third of the card on one line. */
    private fun showCount(view: TextView, coins: Int) {
        view.text = AdapterRechargeCoins.formatCount(coins)
        fun dim(id: Int) = resources.getDimensionPixelSize(id)
        val column = (resources.displayMetrics.widthPixels - 2 * dim(com.intuit.sdp.R.dimen._13sdp)) / 3
        val room = column - dim(com.intuit.sdp.R.dimen._19sdp) - dim(com.intuit.sdp.R.dimen._12sdp)
        val full = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, COUNT_TEXT_SP, resources.displayMetrics)
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, full)
        val width = view.paint.measureText(view.text.toString())
        if (width > room) view.setTextSize(TypedValue.COMPLEX_UNIT_PX, full * room / width)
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
                val a = AdapterTransactionHistory(myName) { history -> openDetail(history) }
                holder.page.rvTransactions.adapter = a
                holder.page.rvTransactions.padForSystemBars(top = false)
                pageAdapters[position] = a
                pageEmpty[position] = holder.page.emptyState
                bindEmpty(holder.page.emptyState, pageKinds[position])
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
        chips.forEach { (chip, kind) ->
            val selected = kind == filter
            chip.setBackgroundResource(if (selected) R.drawable.bg_coins_grey_pill else R.drawable.bg_coins_chip)
        }
    }

    /**
     * Ajay 2026-12-15: the chip row runs from the left card edge to the right card edge.
     * Each chip gets a fixed width = its text + side padding ("All" at least [minWidth], as in
     * Ajay's screenshot), and any spare width is shared out equally,
     * so the last chip ends exactly at the edge on every screen. If the chips are wider than
     * the screen they keep their natural width and the row stays scrollable as before.
     */
    private fun stretchChipsToEdges() {
        val chips = listOf(
            binding.chipAll, binding.chipReceived, binding.chipSent,
            binding.chipWithdrawal, binding.chipPurchased
        )
        val pad = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._7sdp)
        val minWidth = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._30sdp)
        val measurePaint = chips.first().paint
        var laidOutFor = -1
        binding.chipScroll.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            val available = v.width - v.paddingStart - v.paddingEnd
            if (available <= 0 || available == laidOutFor) return@addOnLayoutChangeListener
            laidOutFor = available
            val natural = chips.map { kotlin.math.ceil(measurePaint.measureText(it.text.toString())).toInt().coerceAtLeast(minWidth - 2 * pad) + 2 * pad }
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

    /** Newest first, grouped by day. */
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
            group.forEach { (h, _) -> items += TxnItem.Row(h) }
        }
        adapter.submit(items)
        pageEmpty[position]?.root?.isVisible = loaded && items.isEmpty()
    }

    private fun bindEmpty(empty: LayoutEmptyStateBinding, kind: TxnKind?) = when (kind) {
        TxnKind.RECEIVED -> EmptyState.bind(empty, R.drawable.ic_empty_earnings, R.string.empty_txn_earning_title, R.string.empty_txn_earning_subtitle)
        TxnKind.SENT -> EmptyState.bind(empty, R.drawable.ic_empty_sent, R.string.empty_txn_sent_title, R.string.empty_txn_sent_subtitle)
        TxnKind.WITHDRAWAL -> EmptyState.bind(empty, R.drawable.ic_empty_withdrawals, R.string.empty_txn_withdrawal_title, R.string.empty_txn_withdrawal_subtitle)
        TxnKind.PURCHASED -> EmptyState.bind(empty, R.drawable.ic_empty_purchases, R.string.empty_txn_purchased_title, R.string.empty_txn_purchased_subtitle)
        else -> EmptyState.bind(empty, R.drawable.ic_empty_transactions, R.string.empty_txn_all_title, R.string.empty_txn_all_subtitle)
    }

    private fun openDetail(history: WalletHistoryResponse.Payload.History) {
        if (isFinishing || supportFragmentManager.isStateSaved) return
        if (supportFragmentManager.findFragmentByTag(TxnDetailSheet.TAG) != null) return
        TxnDetailSheet.of(history).show(supportFragmentManager, TxnDetailSheet.TAG)
    }

    override fun openProfile(userId: String) {
        val intent = Intent(this, HomeActivity::class.java).apply {
            putExtra("navigate_to_profile", true)
            putExtra("profile_user_id", userId)
            putExtra("profile_from", "wallet")
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        startActivity(intent)
    }
}
