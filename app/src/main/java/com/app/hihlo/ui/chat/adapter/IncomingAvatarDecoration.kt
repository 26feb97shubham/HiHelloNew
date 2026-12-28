package com.app.hihlo.ui.chat.adapter

import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition

/**
 * The other person's small DP with the online / offline dot, left of the messages they sent
 * (Ajay screenshot 2026-12-24); a voice message has their DP inside. One picture drawn beside all kinds of messages, so each message
 * layout does not need its own copy.
 */
class IncomingAvatarDecoration(
    private val list: RecyclerView,
    imageUrl: String?,
    online: Boolean,
    private val hasDp: (position: Int) -> Boolean,
) : RecyclerView.ItemDecoration() {

    companion object {
        /** Space the DP takes on the left of an incoming message. */
        val INSET = com.intuit.sdp.R.dimen._27sdp
    }

    private fun px(id: Int) = list.resources.getDimensionPixelSize(id)

    private val inset = px(INSET)
    private val size = px(com.intuit.sdp.R.dimen._19sdp)
    private val start = px(com.intuit.sdp.R.dimen._10sdp)
    private val dotSize = px(com.intuit.sdp.R.dimen._8sdp)
    /** Space between the DP and the lower end of the bubble. */
    private val up = px(com.intuit.sdp.R.dimen._5sdp)
    private val dotOut = px(com.intuit.sdp.R.dimen._1sdp)
    private val dot = ContextCompat.getDrawable(
        list.context, if (online) R.drawable.online_status_green else R.drawable.offline_status_red
    )
    private var picture: Drawable? = null
    private val bubbleRect = Rect()

    private val target = object : CustomTarget<Drawable>(size, size) {
        override fun onResourceReady(resource: Drawable, transition: Transition<in Drawable>?) = show(resource)
        override fun onLoadCleared(placeholder: Drawable?) = show(null)
    }

    init {
        load(imageUrl)
    }

    fun load(imageUrl: String?) {
        val glide = Glide.with(list)
        val fallback = glide.load(R.drawable.profile_placeholder).circleCrop()
        glide.load(imageUrl).circleCrop().thumbnail(fallback).error(fallback).into(target)
    }

    private fun show(drawable: Drawable?) {
        picture = drawable
        list.invalidate()
    }

    override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
        val position = parent.getChildLayoutPosition(view)
        outRect.set(if (position != RecyclerView.NO_POSITION && hasDp(position)) inset else 0, 0, 0, 0)
    }

    override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        for (i in 0 until parent.childCount) {
            val row = parent.getChildAt(i)
            val position = parent.getChildLayoutPosition(row)
            if (position == RecyclerView.NO_POSITION || !hasDp(position)) continue
            // At the lower end of the bubble itself (Ajay screenshots 2026-12-25), like Instagram:
            // rows can have a date or an answered message above it.
            val bubble = bubbleOf(row)
            bubbleRect.set(0, 0, bubble.width, bubble.height)
            if (bubble !== row) (row as ViewGroup).offsetDescendantRectToMyCoords(bubble, bubbleRect)
            val left = start + row.translationX.toInt()
            val bottom = row.top + bubbleRect.bottom - up
            picture?.run {
                setBounds(left, bottom - size, left + size, bottom)
                draw(canvas)
            }
            dot?.run {
                val right = left + size + dotOut
                setBounds(right - dotSize, bottom + dotOut - dotSize, right, bottom + dotOut)
                draw(canvas)
            }
        }
    }
}
