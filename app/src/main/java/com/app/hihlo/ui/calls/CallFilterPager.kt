package com.app.hihlo.ui.calls

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.app.hihlo.databinding.ItemCallFilterPageBinding
import com.app.hihlo.databinding.LayoutEmptyStateBinding

/**
 * Call History filter chips as swipeable pages (Ajay 2026-12-15): swipe left / right anywhere on
 * the list (rows or the empty state) to go to the next / previous chip, the same ViewPager2 swipe
 * the Chats page uses for All / Unread / Archived / Requests. Each page has its own list adapter
 * from [makeAdapter]; the fragment fills them all and marks empty pages with [setEmpty].
 */
class CallFilterPager<A : RecyclerView.Adapter<*>>(
    private val pager: ViewPager2,
    pageCount: Int,
    makeAdapter: () -> A,
    private val listPaddingH: Int,
    private val bindEmpty: (LayoutEmptyStateBinding) -> Unit,
    private val onPageSelected: (Int) -> Unit,
) {
    private val adapters: List<A> = List(pageCount) { makeAdapter() }
    private val empty = BooleanArray(pageCount)
    private val shown = HashMap<Int, ItemCallFilterPageBinding>()

    init {
        pager.adapter = Pages()
        pager.offscreenPageLimit = 1
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) = this@CallFilterPager.onPageSelected(position)
        })
    }

    fun adapter(page: Int): A = adapters[page]

    fun setEmpty(page: Int, isEmpty: Boolean) {
        empty[page] = isEmpty
        shown[page]?.emptyState?.root?.isVisible = isEmpty
    }

    fun show(page: Int, animate: Boolean = true) {
        if (pager.currentItem != page) pager.setCurrentItem(page, animate)
    }

    private inner class Holder(val b: ItemCallFilterPageBinding) : RecyclerView.ViewHolder(b.root)

    private inner class Pages : RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = adapters.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val b = ItemCallFilterPageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            b.root.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            b.rvPage.layoutManager = LinearLayoutManager(parent.context)
            b.rvPage.setPadding(listPaddingH, b.rvPage.paddingTop, listPaddingH, b.rvPage.paddingBottom)
            bindEmpty(b.emptyState)
            return Holder(b)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            shown.entries.removeAll { it.value === holder.b }
            shown[position] = holder.b
            if (holder.b.rvPage.adapter !== adapters[position]) holder.b.rvPage.adapter = adapters[position]
            holder.b.emptyState.root.isVisible = empty[position]
        }
    }

    companion object {
        /** Scrolls a sideways chip row so [chip] is fully in view (centred when possible). */
        fun revealChip(row: HorizontalScrollView, chip: View) {
            row.post {
                val content = (chip.parent as? View)
                val left = chip.left + (content?.left ?: 0)
                row.smoothScrollTo((left - (row.width - chip.width) / 2).coerceAtLeast(0), 0)
            }
        }
    }
}
