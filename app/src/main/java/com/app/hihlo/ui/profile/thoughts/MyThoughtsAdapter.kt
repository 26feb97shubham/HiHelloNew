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
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.TimeUtils
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Cards of the My Thoughts page (Ajay screenshot 2026-12-17): cloud + date, three dots, the
 * thought (same rule as a Home Thought: up to a 16:9 box, then "Read full.." opening the
 * same full view), divider, heart / comment / repost with counts and the gift at the end.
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
            bindText(item)
            b.tvText.setOnTouchListener { v, e -> feed(v, e); false }
        }

        /**
         * Same rule as a Home Thought (PostsAdapter.bindThought, Ajay 2026-12-17): the text is as
         * tall as it needs, up to a 16:9 box of its width. A longer one stops at the last line
         * that fits, ends with " ..." and the "Read full.." pill on that line; the pill opens
         * the same full Thought view as Home. #hashtags in blue, like Home.
         */
        private fun bindText(item: Data) {
            val tv = b.tvText
            val pill = b.tvReadFull
            val text = item.caption?.trim().orEmpty()
            val spannable = android.text.SpannableStringBuilder(text)
            Regex("#\\w+").findAll(text).forEach { m ->
                spannable.setSpan(android.text.style.ForegroundColorSpan(0xFF5AA9FF.toInt()),
                    m.range.first, m.range.last + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            tv.text = spannable
            pill.visibility = View.GONE
            pill.setOnClickListener(null)
            val ctx = tv.context
            val res = ctx.resources
            // Width known before layout: screen - list padding - the text's 10dp sides.
            val screenW = (b.root.parent as? View)?.width?.takeIf { it > 0 } ?: res.displayMetrics.widthPixels
            val listPad = (b.root.parent as? View)?.let { it.paddingLeft + it.paddingRight }
                ?: 2 * res.getDimensionPixelSize(com.intuit.sdp.R.dimen._2sdp)
            val textWidth = screenW - listPad - 2 * dp(ctx, 10f) - tv.paddingLeft - tv.paddingRight
            if (textWidth <= 0 || text.isEmpty()) return
            val full = layout(spannable, tv, textWidth)
            val availH = com.app.hihlo.ui.HomeNew.ThoughtFullView.feedMaxHeight(textWidth + tv.paddingLeft + tv.paddingRight) - tv.paddingTop - tv.paddingBottom
            if (full.height <= availH) return
            var last = full.getLineForVertical(availH)
            // Never end on an empty line: the dots and the pill go at the end of real text.
            while (last > 0 && (full.getLineBottom(last) > availH ||
                    spannable.subSequence(full.getLineStart(last), full.getLineEnd(last)).isBlank())) last--
            pill.measure(
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(res.getDimensionPixelSize(com.intuit.sdp.R.dimen._15sdp), View.MeasureSpec.EXACTLY)
            )
            val dots = " ..."
            val room = textWidth - tv.paint.measureText(dots) - pill.measuredWidth - dp(ctx, 6f)
            val lineStart = full.getLineStart(last)
            var lineEnd = full.getLineEnd(last)
            while (lineEnd > lineStart && spannable[lineEnd - 1].isWhitespace()) lineEnd--
            var cut = lineStart + if (room > 0) tv.paint.breakText(spannable, lineStart, lineEnd, true, room, null) else 0
            if (cut < lineEnd) {
                var w = cut
                while (w > lineStart && !spannable[w - 1].isWhitespace()) w--
                if (w > lineStart) cut = w
            }
            while (cut > 0 && spannable[cut - 1].isWhitespace()) cut--
            val truncated = android.text.SpannableStringBuilder(spannable.subSequence(0, cut)).append(dots)
            tv.text = truncated
            val tl = layout(truncated, tv, textWidth)
            val n = tl.lineCount - 1
            val fm = tv.paint.fontMetrics
            val lineCentre = tv.paddingTop + tl.getLineBaseline(n) + (fm.ascent + fm.descent) / 2f
            (pill.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                val top = (lineCentre - pill.measuredHeight / 2f).toInt().coerceAtLeast(0)
                if (lp.topMargin != top) { lp.topMargin = top; pill.layoutParams = lp }
            }
            pill.visibility = View.VISIBLE
            pill.setOnClickListener { openFull(item, spannable) }
        }

        /** The same full Thought view as Home, with my own DP / name and this card's actions. */
        private fun openFull(item: Data, thought: CharSequence) {
            val ctx = b.root.context
            val me = com.app.hihlo.preferences.Preferences.getCustomModelPreference<com.app.hihlo.ui.signUpToHome.LoginResponse>(
                ctx, com.app.hihlo.preferences.LOGIN_DATA)?.payload
            fun label(t: String, sizeRes: Int) = android.widget.TextView(ctx).apply {
                text = t
                setTextColor(android.graphics.Color.WHITE)
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, ctx.resources.getDimension(sizeRes))
            }
            val name = label(me?.name?.takeIf { it.isNotBlank() } ?: me?.username.orEmpty(), R.dimen.post_header_name_text)
            val time = label(dateLabel(item.created_at), R.dimen.post_header_sub_text).takeIf { it.text.isNotEmpty() }
            fun copy(d: android.graphics.drawable.Drawable?) = d?.constantState?.newDrawable()?.mutate() ?: d
            fun act(a: Action, v: View) {
                val pos = bindingAdapterPosition
                val cur = items.getOrNull(pos) ?: return
                listener.onAction(cur, a, pos, v)
            }
            com.app.hihlo.ui.HomeNew.ThoughtFullView.show(ctx, com.app.hihlo.ui.HomeNew.ThoughtFullView.Source(
                anchor = b.root,
                avatar = null,
                avatarUrl = me?.profileImage,
                ring = androidx.core.content.ContextCompat.getDrawable(ctx, R.drawable.gredient_circle),
                online = null,
                name = name,
                verified = false,
                location = null,
                time = time,
                state = {
                    com.app.hihlo.ui.HomeNew.ThoughtFullView.State(
                        copy(b.ivLike.drawable), b.tvLikes.text, b.tvLikes.currentTextColor,
                        androidx.core.content.ContextCompat.getDrawable(ctx, R.drawable.ic_comment_thick_white),
                        b.tvComments.text, b.btnComment.visibility,
                        copy(b.ivRepost.drawable), b.tvReposts.text, b.tvReposts.currentTextColor,
                        copy(b.ivGift.drawable),
                    )
                },
                onLike = { act(Action.LIKE, b.btnLike) },
                onComment = { act(Action.COMMENT, b.btnComment) },
                onRepost = { act(Action.REPOST, b.btnRepost) },
                onGift = { act(Action.GIFT, b.ivGift) },
            ), thought) {
                act(Action.DOUBLE_TAP_LIKE, b.likeAnim)
            }
        }
    }

    companion object {
        private const val PAYLOAD_COUNTS = "counts"

        private fun dp(ctx: android.content.Context, v: Float) =
            android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_DIP, v, ctx.resources.displayMetrics).toInt()

        /** Same layout the TextView will make for [text] at [width]. */
        private fun layout(text: CharSequence, tv: android.widget.TextView, width: Int): android.text.StaticLayout =
            android.text.StaticLayout.Builder.obtain(text, 0, text.length, tv.paint, width)
                .setLineSpacing(tv.lineSpacingExtra, tv.lineSpacingMultiplier)
                .setIncludePad(tv.includeFontPadding)
                .setBreakStrategy(tv.breakStrategy)
                .setHyphenationFrequency(tv.hyphenationFrequency)
                .setUseLineSpacingFromFallbacks(tv.isFallbackLineSpacing)
                .build()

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
