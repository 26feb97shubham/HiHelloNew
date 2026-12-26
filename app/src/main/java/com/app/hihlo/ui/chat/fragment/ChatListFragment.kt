package com.app.hihlo.ui.chat.fragment

import com.app.hihlo.utils.statusReserve
import com.app.hihlo.utils.keepBelowStatusBar
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.app.hihlo.R
import com.app.hihlo.base.BaseFragment
import com.app.hihlo.databinding.FragmentChatListBinding
import com.app.hihlo.model.get_recent_chat.response.RecentChat
import com.app.hihlo.model.home.response.MyStory
import com.app.hihlo.model.home.response.Story
import com.app.hihlo.model.home.response.UserDetails
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.model.story_response.StoryUser
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.preferences.UserPreference
import com.app.hihlo.ui.HomeNew.StatusModel.StatusViewModel
import com.app.hihlo.ui.HomeNew.activity.PlayStatusActivity
import com.app.hihlo.ui.HomeNew.model.StatusItem
import com.app.hihlo.ui.calling.CallForegroundService
import com.app.hihlo.ui.calling.activity.OldIncomingCallActivity
import com.app.hihlo.ui.calling.activity.OldOutgoingCallActivity
import com.app.hihlo.ui.calling.activity.OutgoingVideoCallActivity
import com.app.hihlo.ui.calling.activity.SingleVideoCallActivity
import com.app.hihlo.ui.calling.view_model.CallStateViewModel
import com.app.hihlo.ui.chat.ChatArchive
import com.app.hihlo.ui.chat.ChatDelete
import com.app.hihlo.ui.chat.ChatDeleteDialogs
import com.app.hihlo.ui.chat.ChatListRules
import com.app.hihlo.ui.chat.ChatRowMenu
import com.app.hihlo.ui.chat.MutedChats
import com.app.hihlo.ui.chat.ChatReceipts
import com.app.hihlo.ui.chat.SocketChat
import com.app.hihlo.network_call.SocketManager
import com.app.hihlo.ui.chat.adapter.AdapterChatList
import com.app.hihlo.ui.chat.adapter.ChatListViewPagerAdapter
import com.app.hihlo.ui.chat.view_model.RecentChatListViewModel
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.home.view_model.HomeViewModel
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.UserDataManager
import com.app.hihlo.utils.applyCustomSpinner
import com.app.hihlo.utils.getString
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status
import com.bumptech.glide.Glide
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.getValue
import kotlin.math.abs

class ChatListFragment : BaseFragment<FragmentChatListBinding>() {
    private val viewModel: RecentChatListViewModel by viewModels()
    private lateinit var viewPagerAdapter: ChatListViewPagerAdapter
    /** Requests tab is showing (chats opened from it are message requests). */
    val isInboxSelected: Boolean get() = tabPos != ChatListViewPagerAdapter.PAGE_REQUESTS
    var recentList: List<RecentChat> = emptyList()
    var requestUsersList: List<RecentChat> = emptyList()
    private val myId: Int? by lazy {
        Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId
    }
    private val authToken: String? by lazy {
        Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken
    }
    private val callStateViewModel: CallStateViewModel by activityViewModels()
    private val viewModel5: HomeViewModel by viewModels()
    private val viewModel6: StatusViewModel by activityViewModels()
    private var myStoryData: MyStory = MyStory()
    private var allStory: List<Story>? = null
    private lateinit var statusListGlobal: List<StoryUser>


    companion object {
        const val TYPE_INBOX = "inbox"
        const val TYPE_REQUEST = "request"
    }

    var tabPos: Int = 0

    private val searchTextWatcher = object : TextWatcher {
        override fun afterTextChanged(s: Editable?) {
            binding.crossButton.isVisible = binding.searchEdittext.getString().isNotEmpty()
            refreshPages()
        }
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
    }

    private val pageChangeCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            super.onPageSelected(position)
            tabPos = position
            if (binding.searchEdittext.getString().isNotEmpty()) binding.searchEdittext.setText("")
            selectChip(position)
            // Tab swipe stays on for every page, Archived too (it was off there, Ajay 2026-12-15:
            // tabs didn't swipe from Archived). Unarchive = long-press a chat > Unarchive.
        }
    }

    override fun initView(savedInstanceState: Bundle?) {
        // Keep the header below the status bar (edge-to-edge). Shared helper: utils/SystemBarPadding.kt
        // Chats header (Ajay screenshot 2026-12-15) sits 4sdp under the status bar: nothing reserved.
        binding.root.keepBelowStatusBar()

    }

    fun ViewPager2.reduceDragSensitivity(factor: Int = 4) {
        try {
            val recyclerViewField = ViewPager2::class.java.getDeclaredField("mRecyclerView")
            recyclerViewField.isAccessible = true
            val recyclerView = recyclerViewField.get(this) as RecyclerView
            val touchSlopField = RecyclerView::class.java.getDeclaredField("mTouchSlop")
            touchSlopField.isAccessible = true
            val touchSlop = touchSlopField.get(recyclerView) as Int
            touchSlopField.set(recyclerView, touchSlop * factor)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /** Long press on a chat (Ajay screenshots 2026-12-24). A request has only Delete. */
    fun onLongTap(click: Int, position: Int, data: RecentChat, view: View, page: Int) {
        val user = data.userDetails
        val isRequest = page == ChatListViewPagerAdapter.PAGE_REQUESTS
        // Archive and Move to Requests need the recent-chats id.
        val canMove = data.chatId != null && !isRequest
        val archived = ChatArchive.isArchived(requireContext(), myId, data)
        ChatRowMenu(
            activity = requireActivity(),
            anchor = view,
            rowCopy = { parent, onTap ->
                AdapterChatList(listOf(data), { _, _, _ -> onTap() }, { _, _, _ -> }, parent, isRequest).run {
                    updateStories(viewModel5.stories.ifEmpty { allStory.orEmpty() })
                    onCreateViewHolder(parent, 0).also { onBindViewHolder(it, 0) }.itemView
                }
            },
            unread = when {
                isRequest || user?.id == null -> null
                ChatListRules.isUnread(data, myId) -> ChatRowMenu.Option(
                    R.drawable.ic_chat_mark_unread, "Mark as Read", "Remove the unread mark"
                ) { markRead(user.id) }
                else -> ChatRowMenu.Option(
                    R.drawable.ic_chat_mark_unread, "Mark as Unread", "Show this chat as new"
                ) { SocketChat.markUnread(user.id) }
            },
            archive = when {
                !canMove -> null
                archived -> ChatRowMenu.Option(
                    R.drawable.ic_chat_move_archive, "Move to Inbox", "Show it in your main chats"
                ) { setArchived(data, false) }
                else -> ChatRowMenu.Option(
                    R.drawable.ic_chat_move_archive, "Move to Archive", "Hide it from your main chats"
                ) { setArchived(data, true) }
            },
            request = if (!canMove) null else ChatRowMenu.Option(
                R.drawable.ic_chat_move_request, "Move to Requests", "Send it to message requests"
            ) {
                viewModel.hitHandleMessageRequestDataApi("Bearer $authToken", chatId = data.chatId.toString(), action = "send_to_request")
            },
            delete = ChatRowMenu.Option(R.drawable.ic_chat_delete, "Delete", "Remove this chat") { askToDelete(data) }
        ).show()
    }

    private fun askToDelete(chat: RecentChat) {
        val user = chat.userDetails ?: return
        val me = myId ?: return
        ChatDeleteDialogs.show(requireContext(), user) { everyone ->
            ChatDelete.start(chat, everyone, me, "Bearer $authToken")
        }
    }

    private fun markRead(participantId: Int) {
        SocketChat.markChatRead(participantId)
        ChatReceipts.markSeen(myId.toString(), participantId.toString()) {}
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                // Photos, voice notes, gifts and calls are counted by recent-chats.
                RetrofitBuilder.apiService.readMessages("Bearer $authToken", participantId.toString())
                RTVariable.chat_recentList = RTVariable.chat_recentList.map {
                    if (it.userDetails?.id == participantId && it.messageSentBy == participantId) it.copy(readStatus = "read", unreadCount = 0) else it
                }
                refreshPages()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("ChatList", "read-messages failed", e)
            }
        }
    }

    /** "Chat deleted" with the seconds left to undo it. */
    private fun observeDelete() {
        binding.undoDelete.setOnClickListener { ChatDelete.undo() }
        viewLifecycleOwner.lifecycleScope.launch { ChatDelete.hidden.collect { refreshPages() } }
        viewLifecycleOwner.lifecycleScope.launch {
            ChatDelete.pending.collectLatest { pending ->
                binding.undoBar.isVisible = pending != null
                if (pending == null) return@collectLatest
                placeUndoBar()
                while (true) {
                    binding.undoCountdown.show(pending.endsAt - SystemClock.elapsedRealtime(), ChatDelete.UNDO_MS)
                    delay(33)
                }
            }
        }
    }

    private fun placeUndoBar() {
        val tabsTop = (activity as? HomeActivity)?.tabsTopOnScreen() ?: 0
        val rootAt = IntArray(2).also(binding.root::getLocationOnScreen)
        val gap = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._9sdp)
        binding.undoBar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            bottomMargin = if (tabsTop > 0) (rootAt[1] + binding.root.height - tabsTop + gap).coerceAtLeast(gap) else gap
        }
    }

    override fun onStop() {
        super.onStop()
        ChatDelete.finishNow()
    }

    /** The chat moves at once, and back again if the server refuses (see ChatArchive). */
    private fun setArchived(chat: RecentChat, archived: Boolean) {
        val app = requireContext().applicationContext
        ChatArchive.setArchived(app, myId, chat, archived) { reason ->
            val text = "Couldn't ${if (archived) "archive" else "unarchive"} the chat. Please try again."
            Toast.makeText(app, reason ?: text, Toast.LENGTH_SHORT).show()
            refreshPages()
        }
        Toast.makeText(requireContext(), if (archived) "Chat archived" else "Chat unarchived", Toast.LENGTH_SHORT).show()
        refreshPages()
    }

    /**
     * Works out every tab from the two server lists (inbox, request) + the search text:
     * All = inbox without archived, Unread = unread inbox chats (not archived),
     * Archived = archived inbox chats, Requests = request list. Chip counts follow.
     */
    private fun refreshPages() {
        if (!::viewPagerAdapter.isInitialized || view == null) return
        val ctx = requireContext()
        val query = binding.searchEdittext.getString().trim()
        fun matches(chat: RecentChat) = query.isEmpty() ||
            chat.userDetails?.username?.contains(query, ignoreCase = true) == true ||
            chat.userDetails?.name?.contains(query, ignoreCase = true) == true

        fun visible(chats: List<RecentChat>) = chats.filterNot { chat ->
            chat.userDetails?.id?.let { it in ChatDelete.hidden.value || SocketChat.isCleared(it, chat.chatUpdatedAt) } == true
        }.map { chat ->
            if (chat.userDetails?.id?.let(SocketChat::isMarkedUnread) == true) chat.copy(markedUnread = true) else chat
        }

        val inbox = visible(inboxChats())
        ChatArchive.syncWithServer(ctx, myId, inbox)
        val (archived, active) = inbox.partition { ChatArchive.isArchived(ctx, myId, it) }
        val unread = active.filter { ChatListRules.isUnread(it, myId) }
        val requests = visible(newestFirst(SocketChat.withLatest(RTVariable.chat_requestUsersList)))

        viewPagerAdapter.searching = query.isNotEmpty()
        viewPagerAdapter.updateList(active.filter(::matches), ChatListViewPagerAdapter.PAGE_ALL)
        viewPagerAdapter.updateList(unread.filter(::matches), ChatListViewPagerAdapter.PAGE_UNREAD)
        viewPagerAdapter.updateList(archived.filter(::matches), ChatListViewPagerAdapter.PAGE_ARCHIVED)
        viewPagerAdapter.updateList(requests.filter(::matches), ChatListViewPagerAdapter.PAGE_REQUESTS)

        if (RTVariable.IS_CHAT_LOADED && !inboxLoading && !requestsLoading && !listFailed) {
            MutedChats.save(ctx, myId, archived, requests)
        }

        showCount(binding.chipUnreadCount, unread.size)
        showCount(binding.chipRequestsCount, requests.size)
        binding.llChatChips.requestLayout()
    }

    private fun newestFirst(chats: List<RecentChat>): List<RecentChat> =
        chats.map { it to (ChatListRules.parse(it.chatUpdatedAt)?.time ?: 0L) }
            .sortedByDescending { it.second }
            .map { it.first }

    /**
     * recent-chats inbox with the socket conversations' latest message. A conversation that is in
     * neither list is first looked up in recent-chats again (it may be a new request), and is
     * added to the inbox only if it still has no row there.
     */
    private fun inboxChats(): List<RecentChat> {
        val listed = SocketChat.withLatest(RTVariable.chat_recentList)
        if (!RTVariable.IS_CHAT_LOADED || inboxLoading || requestsLoading) {
            return newestFirst(listed)
        }
        val known = (RTVariable.chat_recentList + RTVariable.chat_requestUsersList)
            .mapNotNull { it.userDetails?.id }.toSet()
        val (lookedUp, new) = SocketChat.chatsWithout(known).partition { it.userDetails?.id in SocketChat.lookedUp }
        if (new.isNotEmpty()) {
            SocketChat.lookedUp += new.mapNotNull { it.userDetails?.id }
            loadRecentChats()
        }
        return newestFirst(listed + lookedUp)
    }

    private var inboxLoading = false
    private var requestsLoading = false
    private var listFailed = false

    private fun loadRecentChats() {
        inboxLoading = true
        requestsLoading = true
        listFailed = false
        viewModel.hitGetRecentChatDataApi("Bearer $authToken", type = TYPE_INBOX)
        viewModel.hitGetRequestChatDataApi("Bearer $authToken", type = TYPE_REQUEST)
    }

    /** Keeps the tab live: conversation list from the API, then every socket message. */
    private fun observeSocketChat() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { SocketChat.listChanged.collect { refreshPages() } }
                launch { ChatReceipts.lastStatus.drop(1).collect { refreshPages() } }
                launch { SocketChat.refresh() }
                // Connected again: messages may have come in the meantime.
                launch { SocketManager.connected.drop(1).filter { it }.collect { SocketChat.refresh() } }
                launch {
                    SocketChat.unknownChat.collectLatest {
                        // The sender's phone saves the recent-chats row just after the message.
                        delay(1500)
                        if (!SocketChat.refresh()) loadRecentChats()
                    }
                }
            }
        }
    }

    /** A conversation without a recent-chats row has no block / call details: load them first. */
    private fun openConversation(chat: RecentChat) {
        val basic = chat.userDetails ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val full = try {
                RetrofitBuilder.apiService.getOtherUserProfile("Bearer $authToken", basic.id.toString(), "1", "1")
                    .takeIf { it.status == 1 }?.payload?.userDetails
                    ?.also { if (it.profileImage == null) it.profileImage = it.profile_image }
            } catch (e: Exception) {
                Log.e("ChatList", "profile load failed", e)
                null
            }
            if (view == null || findNavController().currentDestination?.id != R.id.chatListFragment) return@launch
            findNavController().navigate(R.id.action_chatListFragment_to_chatFragment, Bundle().apply {
                putParcelable("userDetail", full ?: basic)
                putString("from", TYPE_INBOX)
            })
        }
    }

    private fun showCount(badge: android.widget.TextView, count: Int) {
        badge.isVisible = count > 0
        badge.text = if (count > 99) "99+" else count.toString()
    }

    private fun chips(): List<Triple<View, android.widget.TextView, android.widget.TextView?>> = listOf(
        Triple(binding.chipAll, binding.chipAllText, null),
        Triple(binding.chipUnread, binding.chipUnreadText, binding.chipUnreadCount),
        Triple(binding.chipArchived, binding.chipArchivedText, null),
        Triple(binding.chipRequests, binding.chipRequestsText, binding.chipRequestsCount)
    )

    /** Selected chip = blue gradient; its badge turns white with a blue number (screenshots). */
    private fun selectChip(page: Int) {
        chips().forEachIndexed { i, (chip, _, badge) ->
            val selected = i == page
            chip.setBackgroundResource(if (selected) R.drawable.bg_cx_blue_gradient else R.drawable.bg_cx_chip)
            badge?.setBackgroundResource(if (selected) R.drawable.bg_cx_badge_white else R.drawable.bg_cx_badge)
            badge?.setTextColor(if (selected) android.graphics.Color.parseColor("#3D8FF6") else android.graphics.Color.WHITE)
        }
    }

    /** Chips fill the row from edge to edge: natural width + an equal share of the spare space. */
    private fun stretchChipsToEdges() {
        val row = binding.llChatChips
        // Ajay 2026-12-16 (no fluctuation): the chips were drawn at their small size first and
        // stretched a frame later. Keep the row hidden until its final widths are set.
        row.alpha = 0f
        row.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            val available = v.width - v.paddingStart - v.paddingEnd
            if (available <= 0) return@addOnLayoutChangeListener
            val items = chips().map { it.first }
            val natural = items.map { chip ->
                chip.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.makeMeasureSpec(v.height, View.MeasureSpec.EXACTLY))
                chip.measuredWidth.let { w ->
                    // measuredWidth includes any width we set before: measure the content instead.
                    val group = chip as ViewGroup
                    var content = chip.paddingStart + chip.paddingEnd
                    for (c in 0 until group.childCount) {
                        val child = group.getChildAt(c)
                        if (child.visibility == View.GONE) continue
                        val lp = child.layoutParams as ViewGroup.MarginLayoutParams
                        content += child.measuredWidth + lp.marginStart + lp.marginEnd
                    }
                    if (content > 0) content else w
                }
            }
            val gaps = items.sumOf { (it.layoutParams as ViewGroup.MarginLayoutParams).marginEnd }
            val spare = (available - gaps - natural.sum()).coerceAtLeast(0)
            val each = spare / items.size
            var left = spare - each * items.size
            val widths = natural.map { it + each + if (left > 0) { left--; 1 } else 0 }
            if (items.mapIndexed { i, c -> c.layoutParams.width == widths[i] }.all { it }) {
                v.alpha = 1f
                return@addOnLayoutChangeListener
            }
            v.post { items.forEachIndexed { i, chip -> chip.layoutParams = chip.layoutParams.apply { width = widths[i] } } }
        }
    }

    override fun onResume() {
        super.onResume()
    }

    private fun setObserver() {
        viewModel.getRecentChatLiveData().observe(viewLifecycleOwner) {
            if (it.status != Status.LOADING) inboxLoading = false
            if (it.status == Status.ERROR) listFailed = true
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "get recent success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1 && it.data.code == 200) {
                        RTVariable.chat_recentList = it.data.payload.recentChats
                        Log.i("TAG", "Recent chats updated: size=${RTVariable.chat_recentList.size}")
                        RTVariable.chat_recentList.forEach { chat ->
                            Log.i("TAG", "Recent chat: id=${chat.chatId}, username=${chat.userDetails?.username}")
                        }
                        viewPagerAdapter.markLoaded(ChatListViewPagerAdapter.PAGE_ALL)
                        viewPagerAdapter.markLoaded(ChatListViewPagerAdapter.PAGE_UNREAD)
                        viewPagerAdapter.markLoaded(ChatListViewPagerAdapter.PAGE_ARCHIVED)
                        refreshPages()
                        viewModel.isLoaded = true
                        if (UserPreference.CHAT_PUSH_NOTIFICATION_ID?.isNotEmpty() == true) {
                            val targetChatId = UserPreference.CHAT_PUSH_NOTIFICATION_ID?.toInt()
                            Log.i("TAG", "setObserver: $targetChatId")
                            val matchedChat = RTVariable.chat_recentList.firstOrNull { it.chatId == targetChatId }
                            matchedChat?.let { chat ->
                                UserPreference.CHAT_PUSH_NOTIFICATION_ID = null
                                Log.d("Match", "Chat matched: ${chat.message}")
                                val bundle = Bundle().apply {
                                    putParcelable("userDetail", chat.userDetails)
                                }
                                findNavController().navigate(R.id.action_chatListFragment_to_chatFragment, bundle)
                            }
                        }
                        RTVariable.IS_CHAT_LOADED = true
                    } else {
                        Toast.makeText(requireContext(), it.data?.message ?: "", Toast.LENGTH_SHORT).show()
                    }
                    //ProcessDialog.dismissDialog(true)
                    binding.swipeRefresh.finishRefresh()
                }
                Status.LOADING -> {
                    //ProcessDialog.showDialog(requireContext(), true)
                }
                Status.ERROR -> {
                    Log.e("TAG", "get recent Failed: ${it.message}")
                    //ProcessDialog.dismissDialog(true)
                    binding.swipeRefresh.finishRefresh()
                }
            }
        }
        viewModel.getRequestChatLiveData().observe(viewLifecycleOwner) {
            if (it.status != Status.LOADING) requestsLoading = false
            if (it.status == Status.ERROR) listFailed = true
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "get request success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1 && it.data.code == 200) {
                        RTVariable.chat_requestUsersList = it.data.payload.recentChats
                        Log.i("TAG", "Request chats updated: size=${RTVariable.chat_requestUsersList.size}")
                        RTVariable.chat_requestUsersList.forEach { chat ->
                            Log.i("TAG", "Request chat: id=${chat.chatId}, username=${chat.userDetails?.username}")
                        }
                        viewPagerAdapter.markLoaded(ChatListViewPagerAdapter.PAGE_REQUESTS)
                        refreshPages()
                        viewModel.isLoaded = true
                        RTVariable.IS_CHAT_LOADED = true
                    } else {
                        Toast.makeText(requireContext(), it.data?.message ?: "", Toast.LENGTH_SHORT).show()
                    }
                    //ProcessDialog.dismissDialog(true)
                    binding.swipeRefresh.finishRefresh()
                }
                Status.LOADING -> {
                    //ProcessDialog.showDialog(requireContext(), true)
                }
                Status.ERROR -> {
                    Log.e("TAG", "get recent Failed: ${it.message}")
                    //ProcessDialog.dismissDialog(true)
                }
            }
        }
        viewModel.getHandleMessageRequestLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "get handle request success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1 && it.data.code == 200) {
                        loadRecentChats()

                    } else {
                        Toast.makeText(requireContext(), it.data?.message ?: "", Toast.LENGTH_SHORT).show()
                    }
                    ProcessDialog.dismissDialog(true)
                }
                Status.LOADING -> ProcessDialog.showDialog(requireContext(), true)
                Status.ERROR -> {
                    Log.e("TAG", "get handle Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
            }
        }
        viewModel5.getHomeLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Home success: ${Gson().toJson(it)}")
                    Log.e("TAG", "Home success: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        if (it.data.code == 200){
                            myStoryData = it.data.payload.my_story ?: MyStory()
                            allStory = it.data.payload.stories
                            Log.e("TAG", "Home success: ${myStoryData}")
                            Log.e("TAG", "Home success: ${allStory}")
                            viewPagerAdapter?.updateStory(it.data.payload.stories)
                        }else{
                        }
                    }else{
                    }
                }
                Status.LOADING -> {
                }
                Status.ERROR -> {
                }
            }
        }
        viewModel6.getStatusLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Status success: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        if (it.data.code == 200) {
                            statusListGlobal = it.data.payload
                            RTVariable.statusListGlobal = statusListGlobal
                            Log.e("TAG", "Status success: ${statusListGlobal}")
                        }else{
                        }
                    }else{
                    }
                }
                Status.LOADING -> {
                }
                Status.ERROR -> {
                }
            }
        }
    }

    fun mapRecentChatToStory(chat: RecentChat): Story {
        return Story(
            asset_type = chat.userDetails?.myStory?.asset_type ?: "",
            asset_url = chat.userDetails?.myStory?.url ?: "",
            created_at =  "",
            id = chat.chatId,
            is_seen =  0,
            userDetail = UserDetails(
                name = chat.userDetails?.name ?: "",
                username = chat.userDetails?.username ?: "",
                profile_image = chat.userDetails?.profileImage ?: chat.userDetails?.profile_image ?: "",
                city = chat.userDetails?.city ?: "",
                country = chat.userDetails?.country ?: "",
                gender_id = chat.userDetails?.gender ?: "",
                gender_name = chat.userDetails?.gender ?: "",
                email = chat.userDetails?.email ?: "",
                role = chat.userDetails?.role ?: "",
                is_creator = chat.userDetails?.isCreator?.toString() ?: ""
            )
        )
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        placeCallFab()
        binding.searchEdittext.addTextChangedListener(searchTextWatcher)
        viewPagerAdapter = ChatListViewPagerAdapter(::onLongTap, onItemSelected = { click, position, data, view, page ->
            Log.i("TAG", "initView: click=$click, position=$position, page=$page")
            when (click) {
                0 -> {
                    data.userDetails?.let {
                        val bundle = Bundle().apply {
                            putParcelableArrayList("storyList", ArrayList(listOf(mapRecentChatToStory(data))))
                            putInt("position", 0)
                        }
                        try {
                            findNavController().navigate(R.id.secondStoryFragment, bundle)
                        } catch (e: Exception) {
                            Log.e("HomeFragment", "Navigation failed: ${e.message}", e)
                            Toast.makeText(requireContext(), "Failed to open story", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                AdapterChatList.CLICK_DELETE -> askToDelete(data)
                1 -> if (data.chatId == null) openConversation(data) else {
                    Log.i("TAG", "setObserver: ${UserPreference.CHAT_PUSH_NOTIFICATION_ID}")
                    data.userDetails?.let {
                        val bundle = Bundle().apply {
                            putParcelable("userDetail", it)
                            putString("from", if (page != ChatListViewPagerAdapter.PAGE_REQUESTS) TYPE_INBOX else TYPE_REQUEST)
                            putString("chatId", data.chatId.toString())
                        }
                        findNavController().navigate(R.id.action_chatListFragment_to_chatFragment, bundle)
                    }
                }
                2 -> {
                    Log.i("TAG", "IMAGE CLICKED:")
                    if (!::statusListGlobal.isInitialized || statusListGlobal.isEmpty()) {
                        return@ChatListViewPagerAdapter
                    }
                    val location = IntArray(2)
                    view.getLocationOnScreen(location)
                    val centerX = location[0] + view.width / 2
                    val centerY = location[1] + view.height / 2
                    val targetUserId = RTVariable.USER_ID.toInt().toString()
                    val newList = RTVariable.statusListGlobal.drop(1)
                    val intent = Intent(requireContext(), PlayStatusActivity::class.java)
                    //intent.putExtra("play_position", storyPosition)
                    val json = Gson().toJson(newList)
                    intent.putExtra("story_list", json)
                    intent.putExtra("is_play_single", true)
                    intent.putExtra("user_id", targetUserId)
                    intent.putExtra("start_x", centerX)
                    intent.putExtra("start_y", centerY)
                    intent.putExtra("start_width", view.width)
                    intent.putExtra("start_height", view.height)
                    startActivity(intent)
                    //requireActivity().overridePendingTransition(R.anim.slide_up, 0)
                    requireActivity().overridePendingTransition(0, 0)
                }
            }
        }, onSwipeArchive = { chat, archive -> setArchived(chat, archive) },
            onNearEnd = { viewLifecycleOwner.lifecycleScope.launch { SocketChat.loadNextPage() } })
        binding.viewPager.adapter = viewPagerAdapter
        binding.viewPager.offscreenPageLimit = 3
        binding.viewPager.orientation = ViewPager2.ORIENTATION_HORIZONTAL
        // Home-feed swipe feel (Ajay): no extra drag resistance, crooked swipes still switch tabs.
        com.app.hihlo.utils.SwipePager.attach(binding.viewPager)
        binding.viewPager.registerOnPageChangeCallback(pageChangeCallback)

        // ── Pull-to-refresh ───────────────────────────────────────────────
        binding.swipeRefresh.setOnRefreshListener {
            RTVariable.IS_CHAT_LOADED = false
            loadRecentChats()
            viewLifecycleOwner.lifecycleScope.launch { SocketChat.refresh() }
        }
        // ─────────────────────────────────────────────────────────────────
        setObserver()
        observeSocketChat()
        observeDelete()
        observeOngoingCall()
        callLayoutListener()
        onClick()
        stretchChipsToEdges()
        selectChip(binding.viewPager.currentItem)
        requireActivity().supportFragmentManager.setFragmentResultListener("self", viewLifecycleOwner) { _, _ ->
            Log.i("TAG", "onViewCreated: chatIconTap")
            if(::viewPagerAdapter.isInitialized){
                val rv = binding.viewPager.getChildAt(0) as? RecyclerView
                if (rv != null) viewPagerAdapter.scrollToTop(rv, tabPos, true)
            }
        }
        requireActivity().supportFragmentManager.setFragmentResultListener("other", viewLifecycleOwner) { _, _ ->
            Log.i("TAG", "onViewCreated: chatIconTap")
            RTVariable.CHAT_INSTANCE_KEY_ID = 0
//            if(::viewPagerAdapter.isInitialized){
//                val rv = binding.viewPager.getChildAt(tabPos) as RecyclerView
//                viewPagerAdapter.scrollToTop(rv, tabPos, true)
//            }
        }
        if(!RTVariable.IS_CHAT_LOADED){
            loadRecentChats()
//            RTVariable.IS_CHAT_CLICKED = true
//            RTVariable.IS_CHAT_OTHER = false
        }
        if(RTVariable.IS_CHAT_LOADED){
            // Lists already came from the server this session: empty means really empty.
            for (page in 0 until ChatListViewPagerAdapter.PAGE_COUNT) viewPagerAdapter.markLoaded(page)
            refreshPages()
        }
        if(!RTVariable.IS_CHAT_LOADED) {
            viewModel6.hitStatusDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, "0")
            getRefreshStory(1, 0)
            getRefreshMainStory(0)
        }
//        viewLifecycleOwner.lifecycleScope.launch {
//            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
//                while (true) {
//                    delay(300)
////                    if(RTVariable.IS_CHAT_CLICKED && !RTVariable.IS_CHAT_OTHER){
////                        RTVariable.IS_CHAT_CLICKED = false
////                        RTVariable.IS_CHAT_OTHER = false
////                        if(::viewPagerAdapter.isInitialized){
////                            val rv = binding.viewPager.getChildAt(tabPos) as RecyclerView
////                            viewPagerAdapter.scrollToTop(rv, tabPos, true)
////                        }
////                    }
//                }
//            }
//        }
//        viewLifecycleOwner.lifecycleScope.launch {
//            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
//                while (true) {
//                    delay(300)
//                    runChatListAPI()
//                    runRequestListAPI()
////                    if(RTVariable.isBlocked){
////                        RTVariable.isBlocked = false
////                        runChatListAPI()
////                        runRequestListAPI()
////                        viewModel.hitGetRecentChatDataApi("Bearer $authToken", type = TYPE_INBOX)
////                        viewModel.hitGetRequestChatDataApi("Bearer $authToken", type = TYPE_REQUEST)
////                    }
//                }
//            }
//        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(500)
                    if(RTVariable.IS_STATUS_VIEWER_ACTIVATED){
                        RTVariable.IS_STATUS_VIEWER_ACTIVATED = false
                        //viewModel5.hitStatusDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, "0")
                        getRefreshStory(1, 0)
                        getRefreshMainStory(0)
                    }
//                    else{
//                        RTVariable.IS_STATUS_VIEWER_ACTIVATED = false
//                        //viewModel5.hitStatusDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, "0")
//                        getRefreshStory(1, 0)
//                        getRefreshMainStory(0)
//                    }
                }
            }
        }
    }

    private fun getRefreshStory(page: Int, gender_id: Int){
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = RetrofitBuilder.apiService.getHomeData(
                    token = "Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken,
                    page.toString(),
                    10.toString(),
                    gender_id.toString()
                )
                if (response.status == 1 && response.code == 200) {
                    viewModel5.stories = response.payload.stories
                    viewPagerAdapter?.updateStory(viewModel5.stories)
                } else {
                    Toast.makeText(requireContext(), response.message ?: "Failed", Toast.LENGTH_SHORT).show()
                }
            }catch (e: Exception) {
            }
        }
    }

    private fun getRefreshMainStory(gender_id: Int){
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = RetrofitBuilder.apiService.getStatusData(
                    token = "Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken,
                    gender_id.toString()
                )
                if (response.status == 1 && response.code == 200) {
                    statusListGlobal = response.payload
                    RTVariable.statusListGlobal = statusListGlobal
                } else {
                    Toast.makeText(requireContext(), response.message ?: "Failed", Toast.LENGTH_SHORT).show()
                }
            }catch (e: Exception) {
            }
        }
    }

    private fun runChatListAPI(){
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = RetrofitBuilder.apiService.getRecentChats(
                    token = "Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken,
                    fromUserId = "",
                    toUserId = "",
                    type = "inbox"
                )
                if (response.status == 1 && response.code == 200) {
                    RTVariable.chat_recentList = emptyList()
                    RTVariable.chat_recentList = response.payload.recentChats
                    Log.e("CCCC", "CCCC>>> "+RTVariable.chat_recentList)
                } else {
                }
            }catch (e: Exception) {
            }
        }
    }

    private fun runRequestListAPI(){
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = RetrofitBuilder.apiService.getRecentChats(
                    token = "Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken,
                    fromUserId = "",
                    toUserId = "",
                    type = "request"
                )
                if (response.status == 1 && response.code == 200) {
                    RTVariable.chat_requestUsersList = emptyList()
                    RTVariable.chat_requestUsersList = response.payload.recentChats
                    Log.e("CCCC", "CCCC>>> R"+RTVariable.chat_requestUsersList)
                } else {
                }
            }catch (e: Exception) {
            }
        }
    }

    private fun callLayoutListener() {
        binding.callLayout.setOnClickListener {
            val state = callStateViewModel.callState.value
            if (state != null && state.isOngoing) {
                val intent = Intent(requireContext(), if (state.incomingType=="incoming") OldIncomingCallActivity::class.java else OutgoingVideoCallActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(CallForegroundService.EXTRA_USER_NAME, state.userName)
                    putExtra(CallForegroundService.EXTRA_PROFILE_URL, state.profileUrl)
                    putExtra(CallForegroundService.INCOMING_OUTGOING, state.incomingType)
                    putExtra(CallForegroundService.CALL_TYPE, "video") // or audio, if needed
                    putExtra(CallForegroundService.Call_TIME, state.callStartTime.toString())
                }
                startActivity(intent)
            }
        }
    }

    private fun observeOngoingCall() {
        callStateViewModel.callState.observe(viewLifecycleOwner) { state ->
            if (state.isOngoing) {
                binding.callLayout.visibility = View.VISIBLE
                binding.callerName.text = state.userName

                Glide.with(this)
                    .load(state.profileUrl)
                    .placeholder(R.drawable.profile_placeholder)
                    .circleCrop()
                    .into(binding.callerProfile)

                // update duration every second
                viewLifecycleOwner.lifecycleScope.launch {
                    while (isActive && state.isOngoing) {
                        val elapsed = (SystemClock.elapsedRealtime() - state.callStartTime) / 1000
                        binding.callTimer.text =
                            String.format("%02d:%02d", elapsed / 60, elapsed % 60)
                        delay(1000)
                    }
                }
            } else {
                binding.callLayout.visibility = View.GONE
            }
        }
    }

    private fun onClick() {
        binding.apply {
            chips().forEachIndexed { page, (chip, _, _) ->
                chip.setOnClickListener {
                    if (viewPager.currentItem != page) viewPager.setCurrentItem(page, true)
                }
            }
            crossButton.setOnClickListener { searchEdittext.setText("") }
            btnCallHistory.setOnClickListener {
                try {
                    findNavController().navigate(R.id.chatCallHistoryFragment)
                } catch (e: Exception) {
                    Log.e("ChatList", "open call history failed", e)
                }
            }
        }
    }

    /**
     * Floating call-history button sits a fixed gap above the tab capsule (Ajay screenshot
     * 2026-12-15), whatever the phone's own nav bar height is.
     */
    private fun placeCallFab() {
        val fab = binding.btnCallHistory
        // Hidden until it sits in its final place, so it never jumps up after the page opens.
        fab.alpha = 0f
        fab.post {
            if (!isAdded || view == null) return@post
            val tabsTop = (activity as? HomeActivity)?.tabsTopOnScreen() ?: 0
            if (tabsTop <= 0) { fab.alpha = 1f; return@post }
            val loc = IntArray(2)
            binding.root.getLocationOnScreen(loc)
            val rootBottom = loc[1] + binding.root.height
            val gap = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._49sdp)
            val lp = fab.layoutParams as ViewGroup.MarginLayoutParams
            lp.bottomMargin = (rootBottom - tabsTop + gap).coerceAtLeast(gap)
            fab.layoutParams = lp
            fab.post { fab.alpha = 1f }
        }
    }

    override fun onDestroyView() {
        binding.viewPager.adapter = null
        binding.searchEdittext.removeTextChangedListener(searchTextWatcher)
        binding.viewPager.unregisterOnPageChangeCallback(pageChangeCallback)
        super.onDestroyView()
    }

    override fun getLayoutId(): Int {
        return R.layout.fragment_chat_list
    }

}