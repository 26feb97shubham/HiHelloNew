package com.app.hihlo.ui.home.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.LayoutEmptyStateBinding
import com.app.hihlo.ui.common.EmptyState

/**
 * Notifications pages for the ViewPager2, one per line of the filter menu.
 * Each page shows its own [AdapterNotification]; the fragment fills them.
 */
class NotificationPagesAdapter(
    private val pages: List<AdapterNotification>,
    private val onNearEnd: () -> Unit
) : RecyclerView.Adapter<NotificationPagesAdapter.PageHolder>() {

    /** The list has come back from the server once: an empty page may show its empty text. */
    var loaded = false
        set(value) { field = value; refreshEmpty() }

    /** A private account's second page holds its follow requests, not its new followers. */
    var privateAccount = false
        set(value) {
            if (field == value) return
            field = value
            bound.values.forEach { bindEmpty(it) }
        }

    private val bound = HashMap<Int, PageHolder>()

    /**
     * Space under the last row = phone nav bar height + 16dp, so the list scrolls fully to the
     * bottom and the last notification sits above the system buttons (Ajay 2026-12-17).
     */
    var bottomPadding = 0
        set(value) {
            if (field == value) return
            field = value
            bound.values.forEach { applyPadding(it) }
        }

    private fun applyPadding(h: PageHolder) {
        val extra = (16 * h.recycler.resources.displayMetrics.density).toInt()
        val want = bottomPadding + extra
        if (h.recycler.paddingBottom != want) {
            h.recycler.setPadding(h.recycler.paddingLeft, h.recycler.paddingTop, h.recycler.paddingRight, want)
        }
    }

    class PageHolder(view: View) : RecyclerView.ViewHolder(view) {
        val recycler: RecyclerView = view.findViewById(R.id.pageRecycler)
        val empty: LayoutEmptyStateBinding = LayoutEmptyStateBinding.bind(view.findViewById(R.id.pageEmpty))
        var page = -1
    }

    override fun getItemCount() = pages.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_notification_page, parent, false)
        val h = PageHolder(v)
        h.recycler.layoutManager = LinearLayoutManager(parent.context)
        h.recycler.itemAnimator = null // no row slide/fade when the list or selection changes
        h.recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (dy <= 0) return
                val lm = rv.layoutManager as? LinearLayoutManager ?: return
                val count = rv.adapter?.itemCount ?: 0
                if (lm.findLastVisibleItemPosition() >= count - 4) onNearEnd()
            }
        })
        return h
    }

    override fun onBindViewHolder(holder: PageHolder, position: Int) {
        holder.page = position
        bound.entries.removeAll { it.value === holder }
        bound[position] = holder
        applyPadding(holder)
        if (holder.recycler.adapter !== pages[position]) holder.recycler.adapter = pages[position]
        bindEmpty(holder)
        showEmpty(holder)
    }

    /** Icon and text of an empty page, in the order of the filter menu. */
    private fun bindEmpty(h: PageHolder) = when (h.page) {
        1 -> if (privateAccount) EmptyState.bind(h.empty, R.drawable.ic_empty_requests, R.string.empty_notes_requests_title, R.string.empty_notes_requests_subtitle)
            else EmptyState.bind(h.empty, R.drawable.ic_empty_requests, R.string.empty_notes_followers_title, R.string.empty_notes_followers_subtitle)
        2 -> EmptyState.bind(h.empty, R.drawable.ic_empty_likes, R.string.empty_notes_likes_title, R.string.empty_notes_likes_subtitle)
        3 -> EmptyState.bind(h.empty, R.drawable.ic_empty_comments, R.string.empty_notes_comments_title, R.string.empty_notes_comments_subtitle)
        4 -> EmptyState.bind(h.empty, R.drawable.ic_empty_sent, R.string.empty_notes_gifts_title, R.string.empty_notes_gifts_subtitle)
        5 -> EmptyState.bind(h.empty, R.drawable.ic_empty_repost_notes, R.string.empty_notes_reposts_title, R.string.empty_notes_reposts_subtitle)
        else -> EmptyState.bind(h.empty, R.drawable.ic_empty_notifications, R.string.empty_notes_title, R.string.empty_notes_subtitle)
    }

    /** Call after the page lists change. */
    fun refreshEmpty() {
        bound.values.forEach { showEmpty(it) }
    }

    private fun showEmpty(h: PageHolder) {
        val page = h.page
        if (page !in pages.indices) return
        h.empty.root.isVisible = loaded && pages[page].itemCount == 0
    }
}
