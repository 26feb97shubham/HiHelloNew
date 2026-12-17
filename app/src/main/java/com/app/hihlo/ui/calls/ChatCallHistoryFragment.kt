package com.app.hihlo.ui.calls

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentChatCallHistoryBinding
import com.app.hihlo.model.call_history.CallHistoryResponse
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.common.EmptyState
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.profile.adapter.CallInfo
import com.app.hihlo.ui.profile.adapter.TxnInfo
import com.app.hihlo.ui.profile.view_model.CallHistoryApi
import com.app.hihlo.ui.profile.view_model.CallHistoryViewModel
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.ReusablePopup
import com.app.hihlo.utils.network_utils.Status
import com.app.hihlo.utils.padForSystemBars

/**
 * Call History opened from the Chats header (Ajay screenshot 2026-12-15). A second design next to
 * Settings > Call History (PR 171, summary card + 4 chips); both use the same GET call-history
 * (CallHistoryViewModel / CallHistoryResponse). While CallHistoryApi.READY is false nothing is
 * requested and the page shows its empty state: no sample rows, ever.
 * Row tap = call detail sheet; round button = call back (CallAgain).
 */
class ChatCallHistoryFragment : Fragment() {

    private lateinit var binding: FragmentChatCallHistoryBinding
    private val viewModel: CallHistoryViewModel by viewModels()
    private lateinit var pages: CallFilterPager<AdapterChatCallHistory>

    private enum class Filter { ALL, MISSED, INCOMING, OUTGOING, AUDIO, VIDEO }

    private var filter = Filter.ALL
    private var calls: List<CallHistoryResponse.Call> = emptyList()
    private var loaded = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentChatCallHistoryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.root.padForSystemBars()
        (activity as? HomeActivity)?.hideNavigationView()
        binding.ivBack.setOnClickListener { findNavController().popBackStack() }
        binding.btnMore.setOnClickListener { openMoreMenu(it) }

        // Ajay 2026-12-15: swipe left / right between the chips, like the Chats tabs.
        pages = CallFilterPager(
            pager = binding.callsPager,
            pageCount = Filter.values().size,
            makeAdapter = {
                AdapterChatCallHistory(
                    onRowClick = { CallDetailBottomSheet.show(this, it) },
                    onCallClick = { CallAgain.start(this, it.otherUser?.id, CallInfo.isVideo(it)) }
                )
            },
            listPaddingH = 0,
            bindEmpty = { EmptyState.bind(it, R.drawable.ic_sd_call_history, R.string.empty_calls_title, R.string.empty_calls_subtitle) },
            onPageSelected = { selectFilter(Filter.values()[it], fromSwipe = true) }
        )

        chips().forEach { (chip, f) -> chip.setOnClickListener { selectFilter(f) } }
        binding.etSearch.doAfterTextChanged {
            binding.ivClear.isVisible = !it.isNullOrEmpty()
            render()
        }
        binding.ivClear.setOnClickListener { binding.etSearch.setText("") }
        selectFilter(Filter.ALL)

        viewModel.callHistoryLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.LOADING -> Unit
                Status.SUCCESS -> {
                    val data = it.data
                    if (data?.status == 1 && data.code == 200) {
                        calls = data.payload?.calls.orEmpty()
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
            render()
        }
    }

    private fun token() = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
        requireContext(), LOGIN_DATA
    )?.payload?.authToken

    private fun chips(): List<Pair<View, Filter>> = listOf(
        binding.chipAll to Filter.ALL,
        binding.chipMissed to Filter.MISSED,
        binding.chipIncoming to Filter.INCOMING,
        binding.chipOutgoing to Filter.OUTGOING,
        binding.chipAudio to Filter.AUDIO,
        binding.chipVideo to Filter.VIDEO
    )

    private fun selectFilter(f: Filter, fromSwipe: Boolean = false) {
        filter = f
        if (!fromSwipe) pages.show(f.ordinal)
        chips().firstOrNull { it.second == f }?.let { CallFilterPager.revealChip(binding.chipScroll, it.first) }
        chips().forEach { (chip, cf) ->
            chip.setBackgroundResource(if (cf == f) R.drawable.bg_cx_blue_gradient else R.drawable.bg_cx_chip)
        }
        val selected = f == Filter.MISSED
        binding.chipMissedCount.setBackgroundResource(if (selected) R.drawable.bg_cx_badge_white else R.drawable.bg_cx_badge)
        binding.chipMissedCount.setTextColor(if (selected) android.graphics.Color.parseColor("#3D8FF6") else android.graphics.Color.WHITE)
    }

    private fun isMissedIncoming(c: CallHistoryResponse.Call) = CallInfo.isMissed(c) && !CallInfo.isOutgoing(c)

    private fun render() {
        if (!::binding.isInitialized) return
        val missedCount = calls.count(::isMissedIncoming)
        binding.chipMissedCount.isVisible = missedCount > 0
        binding.chipMissedCount.text = if (missedCount > 99) "99+" else missedCount.toString()

        val query = binding.etSearch.text?.toString()?.trim().orEmpty()
        // Every chip is its own page, so every page's list is filled (swipe shows it at once).
        Filter.values().forEach { f ->
            val items = itemsFor(f, query)
            pages.adapter(f.ordinal).submit(items)
            pages.setEmpty(f.ordinal, loaded && items.isEmpty())
        }
    }

    private fun itemsFor(f: Filter, query: String): List<ChatCallItem> {
        val shown = calls.filter {
            when (f) {
                Filter.ALL -> true
                Filter.MISSED -> isMissedIncoming(it)
                Filter.INCOMING -> !CallInfo.isOutgoing(it) && !CallInfo.isMissed(it)
                Filter.OUTGOING -> CallInfo.isOutgoing(it)
                Filter.AUDIO -> !CallInfo.isVideo(it)
                Filter.VIDEO -> CallInfo.isVideo(it)
            }
        }.filter {
            query.isEmpty() || it.otherUser?.name?.contains(query, true) == true ||
                it.otherUser?.username?.contains(query, true) == true
        }.map { it to CallInfo.date(it) }.sortedByDescending { it.second?.time ?: Long.MIN_VALUE }

        val items = mutableListOf<ChatCallItem>()
        shown.groupBy { TxnInfo.dayLabel(it.second) }.forEach { (label, group) ->
            items += ChatCallItem.Header(label)
            // Back-to-back missed calls from one person show as one row: "ankush (2)".
            val rows = mutableListOf<Pair<CallHistoryResponse.Call, Int>>()
            group.forEach { (c, _) ->
                val prev = rows.lastOrNull()
                if (prev != null && isMissedIncoming(c) && isMissedIncoming(prev.first) &&
                    prev.first.otherUser?.id == c.otherUser?.id && CallInfo.isVideo(prev.first) == CallInfo.isVideo(c)
                ) {
                    rows[rows.lastIndex] = prev.first to prev.second + 1
                } else {
                    rows += c to 1
                }
            }
            rows.forEachIndexed { i, (c, n) -> items += ChatCallItem.Row(c, n, last = i == rows.lastIndex) }
        }
        return items
    }

    /** Three-dot menu: the two call pages that live in Settings. */
    private fun openMoreMenu(anchor: View) {
        ReusablePopup(
            context = requireContext(),
            anchorView = anchor,
            onOption1Click = { navigate(R.id.callSettingsPagerFragment) },
            onOption2Click = { navigate(R.id.callSettingsPagerFragment, Bundle().apply { putInt(com.app.hihlo.ui.profile.fragment.CallSettingsPagerFragment.ARG_TAB, 1) }) },
            option1Text = "Call Settings",
            option2Text = "Call Availability",
            option1ImageRes = R.drawable.call_settings_drawable,
            option2ImageRes = R.drawable.ic_sd_call_availability,
            alignEnd = true
        ).show()
    }

    private fun navigate(id: Int, args: Bundle? = null) {
        try {
            findNavController().navigate(id, args)
        } catch (e: Exception) {
            android.util.Log.e("ChatCallHistory", "navigate failed", e)
        }
    }
}
