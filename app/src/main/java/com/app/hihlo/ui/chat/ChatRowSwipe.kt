package com.app.hihlo.ui.chat

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.model.get_recent_chat.response.RecentChat
import com.app.hihlo.ui.chat.adapter.ChatListViewPagerAdapter
import kotlin.math.abs

/**
 * Optional row swipe for Chats: left swipe on Archived = unarchive, on All / Unread = archive.
 * Only on pages in [ROW_SWIPE_PAGES], which is empty now: the tab swipe has priority everywhere. While the row slides,
 * a blue strip with the archive icon + "Archive" / "Unarchive" shows behind it; on release past
 * half the row slides out and the list closes the gap.
 *
 * Touch rules, so the row swipe doesn't fight the tab pager, the vertical scroll or the tap:
 *  - a finger that lands on a row holds the pager + scroll off until the direction is known;
 *  - LEFT and more sideways than up/down = row swipe (pager stays out);
 *  - RIGHT = pager (back to the previous tab), up/down = list scroll; a left swipe that starts
 *    off a row (hint line, empty space) still goes to the next tab;
 *  - a tap / long press never moves past the touch slop, so it reaches the row as before.
 */
object ChatRowSwipe {

    private val STRIP = Color.parseColor("#4AA4FA")

    /**
     * Pages whose rows swipe left. EMPTY on purpose (Ajay 2026-12-15): the tab swipe wins on every
     * page, also over rows, so All / Unread / Archived / Requests change by swiping anywhere.
     * Archive / unarchive is from the long-press menu. Add a page here to bring the row swipe back.
     * Requests never (X / Accept buttons there).
     */
    val ROW_SWIPE_PAGES: Set<Int> = emptySet()

    fun attach(
        rv: RecyclerView,
        pageOf: () -> Int,
        rowsOf: () -> List<RecentChat>?,
        onSwiped: (chat: RecentChat, archive: Boolean) -> Unit,
    ) {
        val ctx = rv.context
        val slop = ViewConfiguration.get(ctx).scaledTouchSlop
        fun swipeable() = pageOf() in ROW_SWIPE_PAGES

        // Direction gate (added before the ItemTouchHelper, never consumes anything itself).
        rv.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            private var startX = 0f
            private var startY = 0f
            private var deciding = false

            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = e.x
                        startY = e.y
                        deciding = swipeable() && rv.findChildViewUnder(e.x, e.y) != null
                        if (deciding) rv.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    MotionEvent.ACTION_MOVE -> if (deciding) {
                        val dx = e.x - startX
                        val dy = e.y - startY
                        if (abs(dx) > slop || abs(dy) > slop) {
                            deciding = false
                            val rowSwipe = dx < 0 && abs(dx) > abs(dy)
                            // Not a left swipe: give the gesture back to the pager / scroll view.
                            if (!rowSwipe) rv.parent?.requestDisallowInterceptTouchEvent(false)
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> deciding = false
                }
                return false
            }
        })

        val icon = ContextCompat.getDrawable(ctx, R.drawable.ic_cx_archive)
        val density = ctx.resources.displayMetrics.density
        val iconSize = (20 * density).toInt()
        val pad = (18 * density)
        val gap = (6 * density)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = STRIP }
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 13 * ctx.resources.displayMetrics.scaledDensity
            typeface = try {
                ResourcesCompat.getFont(ctx, R.font.app_font_medium)
            } catch (_: Exception) {
                Typeface.DEFAULT_BOLD
            }
        }

        val callback = object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
            override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder) = false

            override fun getSwipeDirs(rv: RecyclerView, vh: RecyclerView.ViewHolder): Int =
                if (swipeable()) ItemTouchHelper.LEFT else 0

            override fun isLongPressDragEnabled() = false

            override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) {
                val pos = vh.bindingAdapterPosition
                val chat = rowsOf()?.getOrNull(pos)
                if (chat == null) {
                    rv.adapter?.notifyItemChanged(pos)
                    return
                }
                onSwiped(chat, pageOf() != ChatListViewPagerAdapter.PAGE_ARCHIVED)
                // If the list didn't drop the row (no chat id), slide it back in.
                rv.post {
                    val rows = rowsOf() ?: return@post
                    val i = rows.indexOfFirst { it.chatId == chat.chatId }
                    if (i >= 0) rv.adapter?.notifyItemChanged(i)
                }
            }

            override fun onChildDraw(
                c: Canvas, rv: RecyclerView, vh: RecyclerView.ViewHolder,
                dX: Float, dY: Float, actionState: Int, isCurrentlyActive: Boolean
            ) {
                if (actionState == ItemTouchHelper.ACTION_STATE_SWIPE && dX < 0f) {
                    val v = vh.itemView
                    val left = v.right + dX
                    c.drawRect(left, v.top.toFloat(), v.right.toFloat(), v.bottom.toFloat(), bg)
                    val text = if (pageOf() == ChatListViewPagerAdapter.PAGE_ARCHIVED) "Unarchive" else "Archive"
                    val textW = label.measureText(text)
                    val contentW = iconSize + gap + textW
                    // Content stays pinned to the right edge, revealed as the row slides.
                    val startX = v.right - pad - contentW
                    val cy = (v.top + v.bottom) / 2f
                    c.save()
                    c.clipRect(left, v.top.toFloat(), v.right.toFloat(), v.bottom.toFloat())
                    icon?.let {
                        val t = (cy - iconSize / 2f).toInt()
                        it.setBounds(startX.toInt(), t, startX.toInt() + iconSize, t + iconSize)
                        it.draw(c)
                    }
                    val fm = label.fontMetrics
                    c.drawText(text, startX + iconSize + gap, cy - (fm.ascent + fm.descent) / 2f, label)
                    c.restore()
                }
                super.onChildDraw(c, rv, vh, dX, dY, actionState, isCurrentlyActive)
            }
        }
        ItemTouchHelper(callback).attachToRecyclerView(rv)
    }
}
