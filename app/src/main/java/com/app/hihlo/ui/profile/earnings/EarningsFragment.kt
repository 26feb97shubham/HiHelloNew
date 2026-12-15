package com.app.hihlo.ui.profile.earnings

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentEarningsBinding
import com.app.hihlo.databinding.ItemEarningsBreakdownBinding
import com.app.hihlo.databinding.ItemEarningsSupporterBinding
import com.app.hihlo.model.get_profile.UserDetailsX
import com.app.hihlo.model.wallet_history.WalletHistoryResponse.Payload.History
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.profile.activity.RechargeCoinsActivity
import com.app.hihlo.ui.profile.adapter.AdapterRechargeCoins
import com.app.hihlo.ui.profile.fragment.WithdrawCoinsFragment
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.WalletCounterparty
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.padForSystemBars
import com.bumptech.glide.Glide
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Earnings page (Settings drawer > Earnings), built to Ajay's screenshot (2026-12-15).
 *
 * The server has no earnings endpoint yet, so the page reads wallet-history (every page the
 * server gives, see loadHistory) and works the numbers out on the phone in EarningsStats.
 * "Available to withdraw" is the real wallet balance (wallet-history totalCoins) and the minimum
 * is the Withdraw page's own rule. Nothing on this page is made up: periods with no earnings show
 * 0, the compare pill hides when there is nothing to compare with, and supporters show an empty card.
 */
class EarningsFragment : Fragment() {

    companion object {
        private const val TAG = "Earnings"
        /** Safety stop for paging wallet-history. */
        private const val MAX_PAGES = 30
        /** Rows shown before "See all". */
        private const val TOP_ROWS = 3
    }

    private lateinit var binding: FragmentEarningsBinding
    private var period = EarningsPeriod.WEEK
    private var history: List<History> = emptyList()
    private var balance = 0
    private var showAllSupporters = false
    /** Coming back from Withdraw: the balance (and maybe the history) changed. */
    private var reloadOnResume = false
    /** profile-detail per supporter id: verified tick + live status dot (null = still loading / failed). */
    private val profiles = mutableMapOf<String, UserDetailsX?>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentEarningsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // Header below the status bar, content above the nav bar (shared helper, PR 162).
        binding.root.padForSystemBars()

        binding.ivBack.setOnClickListener { findNavController().popBackStack() }
        binding.chipToday.setOnClickListener { setPeriod(EarningsPeriod.TODAY) }
        binding.chipWeek.setOnClickListener { setPeriod(EarningsPeriod.WEEK) }
        binding.chipMonth.setOnClickListener { setPeriod(EarningsPeriod.MONTH) }
        binding.chipAll.setOnClickListener { setPeriod(EarningsPeriod.ALL) }
        binding.btnWithdraw.setOnClickListener { openWithdraw() }
        binding.tvSeeAll.setOnClickListener {
            showAllSupporters = !showAllSupporters
            render()
        }
        binding.tvMinimum.text = "Minimum ${AdapterRechargeCoins.formatCount(WithdrawCoinsFragment.MIN_WITHDRAW_COINS)} coins"

        setUpCard(binding.cardAudio, R.drawable.ic_er_phone, "#0E3638", "Audio calls")
        setUpCard(binding.cardVideo, R.drawable.ic_er_video, "#470E2F", "Video calls")
        setUpCard(binding.cardGifts, R.drawable.ic_er_gift, "#472D08", "Gifts")
        setUpCard(binding.cardStoryGifts, R.drawable.ic_er_story_gift, "#341852", "Story gifts")

        updateChips()
        render()
        loadHistory()
    }

    override fun onResume() {
        super.onResume()
        if (reloadOnResume) {
            reloadOnResume = false
            loadHistory()
        }
    }

    private fun me() = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload

    private fun setUpCard(card: ItemEarningsBreakdownBinding, icon: Int, tint: String, title: String) {
        card.ivIcon.setImageResource(icon)
        card.flIcon.backgroundTintList = ColorStateList.valueOf(Color.parseColor(tint))
        card.tvTitle.text = title
    }

    /**
     * wallet-history pages: page 1, then 2, 3... while pagination.totalPages says there are more.
     * If the server ignores ?page (returns rows we already have) we stop, so the worst case is
     * the same single page the Wallet screen shows.
     */
    private fun loadHistory() {
        val token = "Bearer " + (me()?.authToken ?: return)
        ProcessDialog.showDialog(requireContext(), true)
        viewLifecycleOwner.lifecycleScope.launch {
            val rows = LinkedHashMap<String, History>()
            var page = 1
            try {
                while (page <= MAX_PAGES) {
                    val res = RetrofitBuilder.apiService.walletHistory(token, page)
                    if (res.status != 1 || res.code != 200) {
                        if (page == 1) context?.let { Toast.makeText(it, res.message ?: "Could not load earnings", Toast.LENGTH_SHORT).show() }
                        break
                    }
                    if (page == 1) balance = res.payload?.totalCoins ?: 0
                    val before = rows.size
                    res.payload?.history.orEmpty().forEach { h ->
                        rows.getOrPut(h.id?.toString() ?: "${h.created_at}|${h.coins}|${h.transaction_source}") { h }
                    }
                    val total = res.payload?.pagination?.totalPages ?: 1
                    if (rows.size == before || page >= total) break
                    page++
                }
            } catch (e: Exception) {
                Log.e(TAG, "wallet-history page $page failed: ${e.message}")
                if (rows.isEmpty()) context?.let { Toast.makeText(it, "Could not load earnings", Toast.LENGTH_SHORT).show() }
            }
            ProcessDialog.dismissDialog(true)
            if (!isAdded) return@launch
            history = rows.values.toList()
            Log.d(TAG, "earnings rows: ${history.count { EarningsStats.isEarning(it) }} of ${history.size}, pages read: $page, " +
                "sources: ${history.map { it.transaction_source to it.call_type }.distinct()}")
            render()
            // Rows that only carry the sender's id get their name + DP here.
            WalletCounterparty.prefetch(requireContext(), viewLifecycleOwner.lifecycleScope, history) {
                if (isAdded) render()
            }
        }
    }

    private fun setPeriod(p: EarningsPeriod) {
        if (p == period) return
        period = p
        showAllSupporters = false
        updateChips()
        render()
    }

    private fun updateChips() {
        listOf(
            binding.chipToday to EarningsPeriod.TODAY,
            binding.chipWeek to EarningsPeriod.WEEK,
            binding.chipMonth to EarningsPeriod.MONTH,
            binding.chipAll to EarningsPeriod.ALL
        ).forEach { (chip, p) ->
            chip.setBackgroundResource(if (p == period) R.drawable.bg_cx_blue_gradient else R.drawable.bg_cx_chip)
        }
    }

    private fun render() {
        val s = EarningsStats.summarize(requireContext(), history, period)
        fun fmt(v: Int) = AdapterRechargeCoins.formatCount(v)

        binding.tvTotal.text = fmt(s.total)
        // 1 coin = Rs 1.
        binding.tvTotalRupees.text = "≈ ₹${fmt(s.total)}"
        showCompare(s)
        binding.chart.setData(s.bars, s.labels)

        fun minutes(sec: Long) = ceil(sec / 60.0).toLong()
        fun plural(n: Int, one: String) = "$n $one" + if (n == 1) "" else "s"
        fun callSub(line: BreakdownLine) =
            line.seconds?.let { "${minutes(it)} min talk" } ?: plural(line.count, "call")
        bind(binding.cardAudio, line = s.audio, sub = callSub(s.audio))
        bind(binding.cardVideo, line = s.video, sub = callSub(s.video))
        bind(binding.cardGifts, line = s.gifts, sub = plural(s.gifts.count, "gift"))
        bind(binding.cardStoryGifts, line = s.storyGifts, sub = plural(s.storyGifts.count, "gift"))

        binding.tvAvailable.text = fmt(balance)
        renderSupporters(s.supporters)
    }

    private fun bind(card: ItemEarningsBreakdownBinding, line: BreakdownLine, sub: String) {
        card.tvCoins.text = AdapterRechargeCoins.formatCount(line.coins)
        card.tvSub.text = sub
    }

    /** "+18% vs last week": green when up or flat, red when down, hidden with nothing to compare. */
    private fun showCompare(s: EarningsSummary) {
        val prev = s.previous
        val pill = binding.tvCompare
        if (prev == null || prev <= 0) {
            pill.isVisible = false
            return
        }
        val pct = ((s.total - prev) * 100.0 / prev).roundToInt()
        val up = pct >= 0
        pill.isVisible = true
        pill.text = "${if (up) "+" else ""}$pct% ${EarningsStats.compareLabel(period)}"
        pill.setTextColor(Color.parseColor(if (up) "#4EC26D" else "#EE4A4C"))
        pill.backgroundTintList = ColorStateList.valueOf(Color.parseColor(if (up) "#103C25" else "#381E21"))
    }

    private fun renderSupporters(all: List<Supporter>) {
        val list = if (showAllSupporters) all else all.take(TOP_ROWS)
        binding.tvSeeAll.isVisible = all.size > TOP_ROWS
        binding.tvSeeAll.text = if (showAllSupporters) "Show less" else "See all"
        binding.tvNoSupporters.isVisible = all.isEmpty()
        binding.llSupporters.isVisible = all.isNotEmpty()
        binding.llSupporters.removeAllViews()
        val inflater = LayoutInflater.from(requireContext())
        list.forEachIndexed { i, sup ->
            val row = ItemEarningsSupporterBinding.inflate(inflater, binding.llSupporters, true)
            row.vDivider.isVisible = i > 0
            bindRank(row.tvRank, i + 1)
            val profile = profiles[sup.userId]
            row.tvName.text = sup.name ?: profile?.name?.takeIf { it.isNotBlank() } ?: profile?.username ?: "User"
            row.tvCoins.text = AdapterRechargeCoins.formatCount(sup.coins)
            Glide.with(row.ivDp).load(sup.image ?: profile?.profile_image)
                .placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder)
                .into(row.ivDp)
            val verified = profile?.is_verified?.trim().let { it == "1" || it.equals("true", true) }
            row.tvName.setCompoundDrawables(null, null, if (verified) tick() else null, null)
            when (profile?.user_live_status) {
                "1" -> { row.ivStatus.isVisible = true; row.ivStatus.setImageResource(R.drawable.online_status_green) }
                "2", "3" -> { row.ivStatus.isVisible = true; row.ivStatus.setImageResource(R.drawable.offline_status_red) }
                else -> row.ivStatus.isVisible = false
            }
            row.llRow.setOnClickListener { openProfile(sup.userId) }
        }
        loadProfiles(list.map { it.userId })
    }

    /** Blue verified tick, 8sdp, drawn after the name. */
    private fun tick() = androidx.core.content.ContextCompat.getDrawable(requireContext(), R.drawable.verified_tick_small)?.apply {
        val size = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._8sdp)
        setBounds(0, 0, size, size)
    }

    /** Gold, silver, bronze badges; plain grey after 3. */
    private fun bindRank(tv: TextView, rank: Int) {
        tv.text = rank.toString()
        val color = when (rank) {
            1 -> "#FFCB33"
            2 -> "#D3D3DB"
            3 -> "#D4813B"
            else -> "#3A3940"
        }
        tv.backgroundTintList = ColorStateList.valueOf(Color.parseColor(color))
        tv.setTextColor(Color.parseColor(if (rank <= 3) "#1C1606" else "#FFFFFF"))
    }

    /** profile-detail for the supporters on screen (tick + online dot), once per id. */
    private fun loadProfiles(ids: List<String>) {
        val token = "Bearer " + (me()?.authToken ?: return)
        val missing = ids.filter { it !in profiles }
        if (missing.isEmpty()) return
        missing.forEach { profiles[it] = null }
        viewLifecycleOwner.lifecycleScope.launch {
            var changed = false
            for (id in missing) {
                try {
                    profiles[id] = RetrofitBuilder.apiService.getOtherUserProfile(token, id, "1", "1").payload.userDetails
                    changed = true
                } catch (e: Exception) {
                    Log.e(TAG, "profile $id failed: ${e.message}")
                }
            }
            if (changed && isAdded) render()
        }
    }

    private fun openProfile(userId: String) {
        val bundle = Bundle().apply {
            putString("isMyProfile", "0")
            putString("userId", userId)
            putString("from", "earnings")
        }
        try {
            findNavController().navigate(R.id.profileFragment, bundle)
        } catch (e: Exception) {
            (activity as? HomeActivity)?.getNavController()?.navigate(R.id.profileFragment, bundle)
        }
    }

    /** Same Withdraw page as the Wallet (only creators see Withdraw there too). */
    private fun openWithdraw() {
        if (me()?.isCreator != 1) {
            Toast.makeText(requireContext(), "Withdraw is available for verified creators", Toast.LENGTH_SHORT).show()
            return
        }
        reloadOnResume = true
        startActivity(
            Intent(requireContext(), RechargeCoinsActivity::class.java)
                .putExtra(RechargeCoinsActivity.EXTRA_OPEN_WITHDRAW, true)
                .putExtra("totalCoins", balance)
        )
    }
}
