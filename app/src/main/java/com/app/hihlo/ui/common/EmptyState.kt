package com.app.hihlo.ui.common

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.databinding.LayoutEmptyStateBinding

/**
 * Empty states (Ajay 2026-12-28): grey circle + white outline icon, bold title, grey subtitle.
 * Shown on the Chats, profile, Transaction History and call pages, only when that list is really empty after it loaded.
 */
object EmptyState {

    /** Fills the view. [subtitle] null hides the subtitle (others' profiles). */
    fun bind(
        b: LayoutEmptyStateBinding,
        @DrawableRes icon: Int,
        @StringRes title: Int,
        @StringRes subtitle: Int?,
    ) {
        b.emptyStateIcon.setImageResource(icon)
        b.emptyStateTitle.setText(title)
        b.emptyStateSubtitle.isVisible = subtitle != null
        if (subtitle != null) b.emptyStateSubtitle.setText(subtitle)
    }

    /**
     * Shows the empty state while [adapter] has no items and hides it as soon as items
     * arrive (paging, refresh, a new post). Call after the list's first data is set.
     */
    fun follow(b: LayoutEmptyStateBinding, adapter: RecyclerView.Adapter<*>) {
        fun sync() { b.root.isVisible = adapter.itemCount == 0 }
        adapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onChanged() = sync()
            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = sync()
            override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = sync()
        })
        sync()
    }
}
