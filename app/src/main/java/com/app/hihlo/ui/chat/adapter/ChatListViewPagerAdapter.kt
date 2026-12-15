package com.app.hihlo.ui.chat.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.core.view.isVisible
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.ChatListViewPagerAdapterBinding
import com.app.hihlo.model.get_recent_chat.response.RecentChat
import com.app.hihlo.model.home.response.Story
import com.app.hihlo.utils.ScrollKeys
import com.app.hihlo.utils.UserDataManager

/**
 * Chats tab pages (Ajay screenshots 2026-12-15): 0 All, 1 Unread, 2 Archived, 3 Requests.
 * The fragment works out each page's list ([updateList]); this adapter shows it, the hint line,
 * the empty state, and keeps each page's scroll position.
 */
class ChatListViewPagerAdapter(
    private val onLongTap: (click: Int, position: Int, data: RecentChat, view: View, page: Int) -> Unit,
    private val onItemSelected: (click: Int, position: Int, data: RecentChat, view: View, page: Int) -> Unit,
    /** Archived page: row swiped left = unarchive. */
    private val onSwipeUnarchive: (RecentChat) -> Unit,
) : RecyclerView.Adapter<ChatListViewPagerAdapter.PageViewHolder>() {

    companion object {
        const val PAGE_ALL = 0
        const val PAGE_UNREAD = 1
        const val PAGE_ARCHIVED = 2
        const val PAGE_REQUESTS = 3
        const val PAGE_COUNT = 4

        private val SCROLL_KEYS = arrayOf(ScrollKeys.INBOX, ScrollKeys.UNREAD, ScrollKeys.ARCHIVED, ScrollKeys.REQUEST)
    }

    private val lists: Array<List<RecentChat>> = Array(PAGE_COUNT) { emptyList() }

    /** Page's list has come back from the server at least once (empty state rule). */
    private val loaded = BooleanArray(PAGE_COUNT)

    /** A search is typed: an empty result is "no match", not an empty inbox. */
    var searching = false

    private val adapters = arrayOfNulls<AdapterChatList>(PAGE_COUNT)

    fun markLoaded(page: Int) {
        if (page in loaded.indices) loaded[page] = true
    }

    inner class PageViewHolder(val binding: ChatListViewPagerAdapterBinding) :
        RecyclerView.ViewHolder(binding.root) {
        var listenerAttached = false
        var isRestoring = false
        var restorationListener: ViewTreeObserver.OnGlobalLayoutListener? = null
        var swipeHelper: ItemTouchHelper? = null
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageViewHolder =
        PageViewHolder(ChatListViewPagerAdapterBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount() = PAGE_COUNT

    override fun onBindViewHolder(holder: PageViewHolder, position: Int) {
        val page = position
        val list = lists[page]
        val binding = holder.binding

        binding.root.post {
            val res = binding.root.resources

            // Hint line (Archived / Requests), as in the screenshots.
            binding.tvPageHint.isVisible = page == PAGE_ARCHIVED || page == PAGE_REQUESTS
            if (page == PAGE_ARCHIVED) binding.tvPageHint.setText(R.string.chats_archived_hint)
            if (page == PAGE_REQUESTS) binding.tvPageHint.setText(R.string.chats_requests_hint)

            binding.chatListRecycler.isVisible = list.isNotEmpty()
            binding.emptyState.root.isVisible = list.isEmpty() && loaded[page] && !searching
            val (icon, title, sub) = when (page) {
                PAGE_UNREAD -> Triple(R.drawable.ic_nav_chat_filled, R.string.empty_unread_title, R.string.empty_unread_subtitle)
                PAGE_ARCHIVED -> Triple(R.drawable.ic_cx_archive, R.string.empty_archived_title, R.string.empty_archived_subtitle)
                PAGE_REQUESTS -> Triple(R.drawable.ic_empty_requests, R.string.empty_requests_title, R.string.empty_requests_subtitle)
                else -> Triple(R.drawable.ic_nav_chat_filled, R.string.empty_inbox_title, R.string.empty_inbox_subtitle)
            }
            com.app.hihlo.ui.common.EmptyState.size(
                binding.emptyState,
                res.getDimensionPixelSize(R.dimen.empty_chat_circle),
                res.getDimensionPixelSize(if (page == PAGE_REQUESTS) R.dimen.empty_request_icon_w else R.dimen.empty_chat_icon),
                res.getDimensionPixelSize(if (page == PAGE_REQUESTS) R.dimen.empty_request_icon_h else R.dimen.empty_chat_icon)
            )
            com.app.hihlo.ui.common.EmptyState.bind(binding.emptyState, icon, title, sub)

            setupRecycler(holder, list, page)
        }
    }

    private fun setupRecycler(holder: PageViewHolder, list: List<RecentChat>, page: Int) {
        val binding = holder.binding
        if (binding.chatListRecycler.layoutManager == null) {
            binding.chatListRecycler.layoutManager = LinearLayoutManager(binding.root.context)
        }

        val adapter = AdapterChatList(
            list,
            { pos, click, view ->
                val data = list.getOrNull(pos) ?: return@AdapterChatList
                onItemSelected(click, pos, data, view, page)
            },
            { pos, click, view ->
                val data = list.getOrNull(pos) ?: return@AdapterChatList
                onLongTap(click, pos, data, view, page)
            },
            binding.root,
            isRequests = page == PAGE_REQUESTS
        )
        binding.chatListRecycler.adapter = adapter
        adapters[page] = adapter

        // Archived page: swipe a row left to unarchive (hint line says so).
        if (page == PAGE_ARCHIVED && holder.swipeHelper == null) {
            val helper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
                override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder) = false
                override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) {
                    val current = adapters[PAGE_ARCHIVED]?.chats ?: return
                    current.getOrNull(vh.bindingAdapterPosition)?.let(onSwipeUnarchive)
                }
            })
            helper.attachToRecyclerView(binding.chatListRecycler)
            holder.swipeHelper = helper
        }

        // Restore scroll (absolute scrollY, per page).
        val key = SCROLL_KEYS[page]
        val savedScrollY = UserDataManager.getChatScrollPosition(binding.root.context, key)
        if (holder.restorationListener == null) {
            holder.isRestoring = true
            val observer = binding.chatListRecycler.viewTreeObserver
            val listener = object : ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    if (observer.isAlive) observer.removeOnGlobalLayoutListener(this)
                    holder.restorationListener = null
                    binding.nestedScrollView.scrollTo(0, savedScrollY)
                    holder.isRestoring = false
                }
            }
            holder.restorationListener = listener
            observer.addOnGlobalLayoutListener(listener)
        }

        if (!holder.listenerAttached) {
            holder.listenerAttached = true
            binding.nestedScrollView.setOnScrollChangeListener { _, _, scrollY, _, _ ->
                if (holder.isRestoring) return@setOnScrollChangeListener
                val child = binding.nestedScrollView.getChildAt(0) ?: return@setOnScrollChangeListener
                if (child.height - binding.nestedScrollView.height <= 0) return@setOnScrollChangeListener
                UserDataManager.saveChatScrollPosition(binding.root.context, SCROLL_KEYS[page], scrollY)
            }
        }
    }

    fun updateList(newList: List<RecentChat>, page: Int) {
        if (page !in lists.indices) return
        lists[page] = newList
        notifyItemChanged(page)
    }

    fun updateStory(stories: List<Story>) {
        adapters.forEach { it?.updateStories(stories) }
    }

    fun scrollToTop(recyclerView: RecyclerView, page: Int, isTrue: Boolean) {
        if (!isTrue) return
        recyclerView.post {
            val holder = recyclerView.findViewHolderForAdapterPosition(page) as? PageViewHolder
                ?: run {
                    recyclerView.post { scrollToTop(recyclerView, page, isTrue) }
                    return@post
                }
            val binding = holder.binding
            holder.isRestoring = true
            binding.nestedScrollView.post {
                UserDataManager.saveChatFromOtherScrollPosition(binding.root.context, SCROLL_KEYS[page], 0)
                binding.nestedScrollView.scrollTo(0, 0)
                holder.isRestoring = false
            }
        }
    }
}
