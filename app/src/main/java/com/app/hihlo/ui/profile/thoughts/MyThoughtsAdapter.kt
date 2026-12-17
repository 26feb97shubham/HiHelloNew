package com.app.hihlo.ui.profile.thoughts

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.ItemMyThoughtBinding
import com.app.hihlo.model.get_profile.Data
import com.app.hihlo.ui.repost.RepostSheet
import com.app.hihlo.ui.repost.RepostStore
import com.app.hihlo.utils.MoreTextSheet
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.TimeUtils
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Cards of the My Thoughts page (Ajay screenshot 2026-12-17): cloud + date, three dots, the
 * thought (5 lines, then the inline "more" chevron that opens the rest in the card, like Home
 * Thoughts), divider, heart / comment / repost with counts and the gift at the end.
 * Taps go to [listener]; the page does the API work and calls [refresh] with the new numbers.
 */
class MyThoughtsAdapter(private val listener: Listener) :
    RecyclerView.Adapter<MyThoughtsAdapter.Holder>() {

    enum class Action {
        LIKE, COMMENT, REPOST, GIFT, MENU,
        /** Double tap on the card: like only (never unlike), like Home Thoughts. */
        DOUBLE_TAP_LIKE
    }

    fun interface Listener {
        fun onAction(item: Data, action: Action, position: Int, view: View)
    }

    val items = mutableListOf<Data>()
    /** Thoughts opened with "more" stay open while scrolling. */
    private val expanded = HashSet<Int>()

    init {
        setHasStableIds(true)
    }

    fun submit(list: List<Data>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    fun refresh(item: Data) {
        val i = items.indexOfFirst { it.id == item.id }
        if (i >= 0) notifyItemChanged(i, PAYLOAD_COUNTS)
    }

    fun remove(id: Int?) {
        val i = items.indexOfFirst { it.id == id }
        if (i < 0) return
        items.removeAt(i)
        notifyItemRemoved(i)
    }

    override fun getItemId(position: Int): Long = items[position].id?.toLong() ?: position.toLong()

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemMyThoughtBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position], full = true)

    override fun onBindViewHolder(holder: Holder, position: Int, payloads: MutableList<Any>) {
        if (payloads.contains(PAYLOAD_COUNTS)) holder.bind(items[position], full = false)
        else onBindViewHolder(holder, position)
    }

    inner class Holder(val b: ItemMyThoughtBinding) : RecyclerView.ViewHolder(b.root) {

        private lateinit var detector: android.view.GestureDetector

        init {
            fun tap(view: View, action: Action) = view.setOnClickListener {
                val pos = bindingAdapterPosition
                val item = items.getOrNull(pos) ?: return@setOnClickListener
                listener.onAction(item, action, pos, it)
            }
            tap(b.btnLike, Action.LIKE)
            tap(b.btnComment, Action.COMMENT)
            tap(b.btnRepost, Action.REPOST)
            tap(b.ivGift, Action.GIFT)
            tap(b.ivMore, Action.MENU)

            // Double tap = like + heart burst where the finger is (Home Thought rule, 2026-12-14).
            // Single taps keep working: the text still opens/closes "more", drags still scroll.
            detector = android.view.GestureDetector(b.root.context,
                object : android.view.GestureDetector.SimpleOnGestureListener() {
                    override fun onDown(e: android.view.MotionEvent): Boolean = true
                    override fun onDoubleTap(e: android.view.MotionEvent): Boolean {
                        val pos = bindingAdapterPosition
                        val item = items.getOrNull(pos) ?: return true
                        b.likeAnim.playAt(e.x, e.y)
                        listener.onAction(item, Action.DOUBLE_TAP_LIKE, pos, b.likeAnim)
                        return true
                    }
                })
            b.card.setOnTouchListener { v, e -> feed(v, e); true }
        }


        /** Card coordinates for every tap (the text sits inside the card), so the heart shows where the finger is. */
        private fun feed(v: View, e: android.view.MotionEvent) {
            val ev = android.view.MotionEvent.obtain(e)
            if (v !== b.card) ev.offsetLocation(v.left.toFloat(), v.top.toFloat())
            detector.onTouchEvent(ev)
            ev.recycle()
        }

        fun bind(item: Data, full: Boolean) {
            val ctx = b.root.context
            b.tvLikes.text = RTVariable.formatCount(item.likesCount ?: 0)
            b.tvComments.text = RTVariable.formatCount(item.commentsCount ?: 0)
            b.ivLike.setImageResource(
                if ((item.isLiked ?: item.isPostLiked) == 1) R.drawable.ic_heart_filled_pink
                else R.drawable.ic_heart_outline_white
            )
            // Reposted? This session's tap, then the server's isReposted, then this phone.
            val id = item.id
            if (id != null) {
                val reposted = RepostStore.resolve(ctx, RepostStore.key(RepostSheet.KIND_POST, id), item.isReposted)
                if (item.isReposted == null && reposted && item.repostsCount == null) item.repostsCount = 1
                item.isReposted = if (reposted) 1 else 0
            }
            b.tvReposts.text = RTVariable.formatCount(item.repostsCount ?: 0)
            com.app.hihlo.ui.repost.RepostAnimator.applyState(b.ivRepost, item.isReposted == 1)
            if (!full) return

            b.tvDate.text = dateLabel(item.created_at)
            val key = item.id ?: -1
            MoreTextSheet.bindInlineThought(
                b.tvText, null, item.caption?.trim().orEmpty(), COLLAPSED_LINES,
                startExpanded = expanded.contains(key)
            ) { open -> if (open) expanded.add(key) else expanded.remove(key) }
            // After bindInlineThought (it clears the text's touch listener): the text feeds the
            // double-tap detector too but returns false, so its own "more" tap still works.
            b.tvText.setOnTouchListener { v, e -> feed(v, e); false }
        }
    }

    companion object {
        private const val PAYLOAD_COUNTS = "counts"
        private const val COLLAPSED_LINES = 5

        /** "Today, 9:40 PM" / "Yesterday" / "12 Dec 2026" (Ajay screenshot), phone's time zone. */
        fun dateLabel(createdAt: String?): String {
            val date = TimeUtils.parseDate(createdAt) ?: return ""
            val then = Calendar.getInstance().apply { time = date }
            val now = Calendar.getInstance()
            fun sameDay(a: Calendar, c: Calendar) =
                a.get(Calendar.YEAR) == c.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == c.get(Calendar.DAY_OF_YEAR)
            val yesterday = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
            return when {
                sameDay(then, now) -> "Today, " + SimpleDateFormat("h:mm a", Locale.ENGLISH).format(date)
                sameDay(then, yesterday) -> "Yesterday"
                else -> SimpleDateFormat("d MMM yyyy", Locale.ENGLISH).format(date)
            }
        }
    }
}
