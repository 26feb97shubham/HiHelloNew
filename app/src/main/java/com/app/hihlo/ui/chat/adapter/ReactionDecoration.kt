package com.app.hihlo.ui.chat.adapter

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R

/** The bubble of a message row: the row itself is as wide as the screen. */
fun bubbleOf(row: View): View =
    row.findViewById(R.id.innerLayout) ?: row.findViewWithTag("storyFrame") ?: row

/** Reactions on the lower edge of a message, drawn the same for every kind of message. */
class ReactionDecoration(
    list: RecyclerView,
    private val reactions: (position: Int) -> List<String>,
    private val isIncoming: (position: Int) -> Boolean,
) : RecyclerView.ItemDecoration() {
    private val res = list.resources
    private fun px(id: Int) = res.getDimensionPixelSize(id)

    private val height = px(com.intuit.sdp.R.dimen._17sdp)
    private val overlap = px(com.intuit.sdp.R.dimen._5sdp)
    private val extra = px(com.intuit.sdp.R.dimen._10sdp)
    private val side = px(com.intuit.sdp.R.dimen._10sdp)
    private val padding = px(com.intuit.sdp.R.dimen._5sdp)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2E3137") }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = px(com.intuit.sdp.R.dimen._1sdp).toFloat()
    }
    private val emoji = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = height * 0.62f
    }
    private val bounds = Rect()
    private val pill = RectF()

    override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
        val position = parent.getChildLayoutPosition(view)
        val has = position != RecyclerView.NO_POSITION && reactions(position).isNotEmpty()
        outRect.set(0, 0, 0, if (has) extra else 0)
    }

    override fun onDrawOver(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        for (i in 0 until parent.childCount) {
            val row = parent.getChildAt(i)
            val position = parent.getChildLayoutPosition(row)
            if (position == RecyclerView.NO_POSITION) continue
            val text = reactions(position).joinToString("")
            if (text.isEmpty()) continue
            val bubble = bubbleOf(row)
            bounds.set(0, 0, bubble.width, bubble.height)
            if (bubble !== row) (row as ViewGroup).offsetDescendantRectToMyCoords(bubble, bounds)
            bounds.offset(row.left + row.translationX.toInt(), row.top)
            val width = emoji.measureText(text) + 2 * padding
            val left = if (isIncoming(position)) bounds.left + side.toFloat() else bounds.right - side - width
            val top = (bounds.bottom - overlap).toFloat()
            pill.set(left, top, left + width, top + height)
            canvas.drawRoundRect(pill, height / 2f, height / 2f, fill)
            canvas.drawRoundRect(pill, height / 2f, height / 2f, edge)
            canvas.drawText(text, left + padding, pill.centerY() - (emoji.ascent() + emoji.descent()) / 2, emoji)
        }
    }
}
