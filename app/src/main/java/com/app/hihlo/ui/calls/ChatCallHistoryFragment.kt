package com.app.hihlo.ui.calls

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.annotation.DimenRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentChatCallHistoryBinding
import com.app.hihlo.databinding.ItemCallFilterOptionBinding
import com.app.hihlo.model.call_history.CallHistoryResponse
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.common.EmptyState
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.profile.adapter.CallInfo
import com.app.hihlo.ui.profile.view_model.CallHistoryApi
import com.app.hihlo.ui.profile.view_model.CallHistoryViewModel
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.ReusablePopup
import com.app.hihlo.utils.network_utils.Status
import com.app.hihlo.utils.padForSystemBars

/**
 * Call History opened from the Chats page (Ajay screenshots 2026-12-27). A second design next to
 * Settings > Call History (PR 171, summary card + 4 chips); both use the same GET call-history
 * (CallHistoryViewModel / CallHistoryResponse). While CallHistoryApi.READY is false nothing is
 * requested and the page shows its empty state: no sample rows, ever.
 * Row tap = call detail sheet; phone / video icon = call back (CallAgain). The button in the header
 * opens the filter menu (All, Missed, Incoming ...).
 */
class ChatCallHistoryFragment : Fragment() {

    private companion object {
        const val MENU_MS = 120L
    }

    private lateinit var binding: FragmentChatCallHistoryBinding
    private val viewModel: CallHistoryViewModel by viewModels()
    private lateinit var adapter: AdapterChatCallHistory

    /**
     * Rows of the filter menu. [iconSdp]: the pictures fill their boxes differently. The rest is
     * the empty state of that filter (Ajay 2026-12-28).
     */
    private enum class Filter(
        val title: String, @DrawableRes val icon: Int, @DimenRes val iconSdp: Int,
        @DrawableRes val emptyIcon: Int, @StringRes val emptyTitle: Int, @StringRes val emptySub: Int
    ) {
        ALL("All", R.drawable.ic_cx_clock, com.intuit.sdp.R.dimen._18sdp,
            R.drawable.ic_empty_calls, R.string.empty_calls_title, R.string.empty_calls_subtitle),
        MISSED("Missed", R.drawable.ic_call_missed, com.intuit.sdp.R.dimen._16sdp,
            R.drawable.ic_empty_calls_missed, R.string.empty_calls_missed_title, R.string.empty_calls_missed_subtitle),
        INCOMING("Incoming", R.drawable.ic_call_incoming, com.intuit.sdp.R.dimen._16sdp,
            R.drawable.ic_empty_calls_incoming, R.string.empty_calls_incoming_title, R.string.empty_calls_incoming_subtitle),
        OUTGOING("Outgoing", R.drawable.ic_call_outgoing, com.intuit.sdp.R.dimen._16sdp,
            R.drawable.ic_empty_calls_outgoing, R.string.empty_calls_outgoing_title, R.string.empty_calls_outgoing_subtitle),
        AUDIO("Audio", R.drawable.ic_chat_call_phone, com.intuit.sdp.R.dimen._16sdp,
            R.drawable.ic_empty_calls_audio, R.string.empty_calls_audio_title, R.string.empty_calls_audio_subtitle),
        VIDEO("Video", R.drawable.ic_call_video, com.intuit.sdp.R.dimen._18sdp,
            R.drawable.ic_empty_calls_video, R.string.empty_calls_video_title, R.string.empty_calls_video_subtitle)
    }

    private var filter = Filter.ALL
    private var calls: List<CallHistoryResponse.Call> = emptyList()
    private var loaded = false

    /** Back closes the open filter menu first. */
    private val closeMenuOnBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = closeFilterMenu()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentChatCallHistoryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.root.padForSystemBars()
        (activity as? HomeActivity)?.hideNavigationView()
        binding.ivBack.setOnClickListener { findNavController().popBackStack() }
        binding.btnMore.setOnClickListener {
            closeFilterMenu()
            openMoreMenu(it)
        }

        adapter = AdapterChatCallHistory(
            onRowClick = { CallDetailBottomSheet.show(this, it) },
            onCallClick = { CallAgain.start(this, it.otherUser?.id, CallInfo.isVideo(it)) }
        )
        binding.rvCalls.layoutManager = LinearLayoutManager(requireContext())
        binding.rvCalls.adapter = adapter

        binding.tvFilter.text = filter.title
        binding.btnFilter.setOnClickListener {
            if (closeMenuOnBack.isEnabled) closeFilterMenu() else openFilterMenu()
        }
        binding.filterOverlay.setOnClickListener { closeFilterMenu() }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, closeMenuOnBack)

        binding.etSearch.doAfterTextChanged {
            binding.ivClear.isVisible = !it.isNullOrEmpty()
            render()
        }
        binding.ivClear.setOnClickListener { binding.etSearch.setText("") }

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

    private fun openFilterMenu() {
        closeMenuOnBack.isEnabled = true
        binding.etSearch.clearFocus()
        ViewCompat.getWindowInsetsController(binding.root)?.hide(WindowInsetsCompat.Type.ime())

        val menu = binding.filterMenu
        menu.removeAllViews()
        Filter.values().forEach { f ->
            val row = ItemCallFilterOptionBinding.inflate(layoutInflater, menu, true)
            row.title.text = f.title
            row.icon.setImageResource(f.icon)
            val size = resources.getDimensionPixelSize(f.iconSdp)
            row.icon.updateLayoutParams { width = size; height = size }
            row.check.isVisible = f == filter
            row.root.isSelected = f == filter
            if (f == filter) row.root.setBackgroundResource(R.drawable.bg_call_menu_row_selected)
            row.root.setOnClickListener {
                closeFilterMenu()
                if (filter != f) {
                    filter = f
                    binding.tvFilter.text = f.title
                    render()
                    binding.rvCalls.scrollToPosition(0)
                }
            }
        }
        binding.ivFilterChevron.rotation = 180f
        binding.filterOverlay.apply {
            animate().cancel()
            alpha = 0f
            isVisible = true
            animate().alpha(1f).setDuration(MENU_MS).withEndAction(null)
        }
    }

    private fun closeFilterMenu() {
        if (!closeMenuOnBack.isEnabled) return
        closeMenuOnBack.isEnabled = false
        binding.ivFilterChevron.rotation = 0f
        binding.filterOverlay.apply {
            animate().cancel()
            animate().alpha(0f).setDuration(MENU_MS).withEndAction { isVisible = false }
        }
    }

    private fun isMissedIncoming(c: CallHistoryResponse.Call) = CallInfo.isMissed(c) && !CallInfo.isOutgoing(c)

    private fun render() {
        if (!::binding.isInitialized) return
        val query = binding.etSearch.text?.toString()?.trim().orEmpty()
        val items = itemsFor(filter, query)
        adapter.submit(items)
        if (query.isEmpty()) EmptyState.bind(binding.emptyState, filter.emptyIcon, filter.emptyTitle, filter.emptySub)
        else EmptyState.bind(binding.emptyState, filter.emptyIcon, R.string.empty_calls_search_title, null)
        binding.emptyState.root.isVisible = loaded && items.isEmpty()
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
        shown.groupBy { AdapterChatCallHistory.dayLabel(it.second) }.forEach { (label, group) ->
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
            rows.forEach { (c, n) -> items += ChatCallItem.Row(c, n) }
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
