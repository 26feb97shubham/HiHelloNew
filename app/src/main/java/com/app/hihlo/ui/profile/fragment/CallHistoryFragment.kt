package com.app.hihlo.ui.profile.fragment

import android.os.Bundle
import android.text.TextPaint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentCallHistoryBinding
import com.app.hihlo.model.call_history.CallHistoryResponse
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.common.EmptyState
import com.app.hihlo.ui.profile.adapter.AdapterCallHistory
import com.app.hihlo.ui.profile.adapter.CallInfo
import com.app.hihlo.ui.profile.adapter.CallItem
import com.app.hihlo.ui.profile.adapter.TxnInfo
import com.app.hihlo.ui.profile.view_model.CallHistoryApi
import com.app.hihlo.ui.profile.view_model.CallHistoryViewModel
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.network_utils.Status
import com.app.hihlo.utils.padForSystemBars

/**
 * Call History page (Settings drawer > Call History), built to Ajay's screenshot (2026-12-15).
 * Summary (total calls, talk time, coins earned), All / Incoming / Outgoing / Missed chips and
 * date-grouped cards. Data: GET call-history (see CallHistoryResponse). That endpoint does not
 * exist yet, so while CallHistoryApi.READY is false nothing is requested and the page shows
 * zeros and the empty state. No sample rows are ever shown.
 */
class CallHistoryFragment : Fragment() {

    private lateinit var binding: FragmentCallHistoryBinding
    private val viewModel: CallHistoryViewModel by viewModels()
    private lateinit var pages: com.app.hihlo.ui.calls.CallFilterPager<AdapterCallHistory>

    private enum class Filter(val api: String) { ALL("all"), INCOMING("incoming"), OUTGOING("outgoing"), MISSED("missed") }
    private var filter = Filter.ALL
    private var calls: List<CallHistoryResponse.Call> = emptyList()
    private var loaded = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentCallHistoryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.root.padForSystemBars()
        binding.ivBack.setOnClickListener { findNavController().popBackStack() }

        // Ajay 2026-12-15: swipe left / right between the chips, like the Chats tabs.
        pages = com.app.hihlo.ui.calls.CallFilterPager(
            pager = binding.callsPager,
            pageCount = Filter.values().size,
            makeAdapter = {
                AdapterCallHistory().also { a ->
                    a.onCallClick = { com.app.hihlo.ui.calls.CallDetailBottomSheet.show(this, it) }
                }
            },
            listPaddingH = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._11sdp),
            bindEmpty = { EmptyState.bind(it, R.drawable.ic_sd_call_history, R.string.empty_calls_title, R.string.empty_calls_subtitle) },
            onPageSelected = { selectFilter(Filter.values()[it], fromSwipe = true) }
        )

        chips().forEach { (chip, f) -> chip.setOnClickListener { selectFilter(f) } }
        stretchChipsToEdges()
        selectFilter(Filter.ALL)

        viewModel.callHistoryLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.LOADING -> Unit
                Status.SUCCESS -> {
                    val data = it.data
                    if (data?.status == 1 && data.code == 200) {
                        calls = data.payload?.calls.orEmpty()
                        showSummary(data.payload?.summary)
                    } else if (!data?.message.isNullOrBlank()) {
                        Toast.makeText(requireContext(), data?.message, Toast.LENGTH_SHORT).show()
                    }
                    loaded = true
                    render()
                }
                Status.ERROR -> { loaded = true; render() }
            }
        }

        if (CallHistoryApi.READY) {
            viewModel.load(token())
        } else {
            loaded = true
            showSummary(null)
            render()
        }
    }

    private fun token() = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
        requireContext(), LOGIN_DATA
    )?.payload?.authToken

    private fun chips(): List<Pair<TextView, Filter>> = listOf(
        binding.chipAll to Filter.ALL,
        binding.chipIncoming to Filter.INCOMING,
        binding.chipOutgoing to Filter.OUTGOING,
        binding.chipMissed to Filter.MISSED
    )

    private fun selectFilter(f: Filter, fromSwipe: Boolean = false) {
        filter = f
        if (!fromSwipe) pages.show(f.ordinal)
        chips().forEach { (chip, cf) ->
            chip.setBackgroundResource(if (cf == f) R.drawable.bg_txn_chip_selected else R.drawable.bg_txn_chip)
        }
    }

    private fun showSummary(s: CallHistoryResponse.Summary?) {
        // Server summary when sent; otherwise worked out from the loaded calls.
        val total = s?.totalCalls?.toLong() ?: calls.size.toLong()
        val talk = s?.talkTimeSeconds ?: calls.filter { CallInfo.status(it) == "completed" }.sumOf { it.durationSeconds ?: 0L }
        val earned = s?.coinsEarned ?: calls.sumOf { (it.coins ?: 0L).coerceAtLeast(0L) }
        binding.tvTotalCalls.text = CallInfo.number(total)
        binding.tvTalkTime.text = CallInfo.talkTime(talk)
        binding.tvCoinsEarned.text = CallInfo.number(earned)
    }

    private fun render() {
        if (!::binding.isInitialized) return
        // Every chip is its own page, so every page's list is filled (swipe shows it at once).
        Filter.values().forEach { f ->
            val shown = calls.filter {
                when (f) {
                    Filter.ALL -> true
                    Filter.INCOMING -> !CallInfo.isOutgoing(it) && !CallInfo.isMissed(it)
                    Filter.OUTGOING -> CallInfo.isOutgoing(it)
                    Filter.MISSED -> CallInfo.isMissed(it)
                }
            }.map { it to CallInfo.date(it) }.sortedByDescending { it.second?.time ?: Long.MIN_VALUE }

            val items = mutableListOf<CallItem>()
            shown.groupBy { TxnInfo.dayLabel(it.second) }.forEach { (label, group) ->
                items += CallItem.Header(label)
                group.forEachIndexed { i, (c, _) -> items += CallItem.Row(c, first = i == 0, last = i == group.lastIndex) }
            }
            pages.adapter(f.ordinal).submit(items)
            pages.setEmpty(f.ordinal, loaded && items.isEmpty())
        }
    }

    /** Chips fill the row from the card's left edge to its right edge (as on Transaction History). */
    private fun stretchChipsToEdges() {
        val chips = chips().map { it.first }
        val pad = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._10sdp)
        val paint = TextPaint(chips.first().paint).apply { typeface = resources.getFont(R.font.app_font_semibold) }
        var laidOutFor = -1
        binding.llChips.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            val available = v.width - v.paddingStart - v.paddingEnd
            if (available <= 0 || available == laidOutFor) return@addOnLayoutChangeListener
            laidOutFor = available
            val natural = chips.map { kotlin.math.ceil(paint.measureText(it.text.toString())).toInt() + 2 * pad }
            val gaps = chips.sumOf { (it.layoutParams as ViewGroup.MarginLayoutParams).marginEnd }
            val spare = (available - gaps - natural.sum()).coerceAtLeast(0)
            val each = spare / chips.size
            var left = spare - each * chips.size
            val widths = natural.map { it + each + if (left > 0) { left--; 1 } else 0 }
            v.post { chips.forEachIndexed { i, chip -> chip.layoutParams = chip.layoutParams.apply { width = widths[i] } } }
        }
    }
}
