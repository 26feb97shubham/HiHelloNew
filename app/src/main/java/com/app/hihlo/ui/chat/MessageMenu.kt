package com.app.hihlo.ui.chat

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import com.app.hihlo.R
import com.app.hihlo.databinding.ItemMessageMenuBinding
import com.app.hihlo.databinding.LayoutMessageMenuBinding

/**
 * Hold on a message (Ajay screenshots 2026-12-25 and 28): the chat behind is lightly blurred and
 * dark, the held message gets a thin white line, reactions open above it and the options below it, or both above it in the
 * lower half of the chat. Opens in [layer], over the chat, so the keyboard stays as it is.
 */
class MessageMenu(
    private val layer: FrameLayout,
    /** The part of the screen with the messages. */
    private val page: View,
    /** Next to an open keyboard the options may cover this, the message box. */
    private val messageBox: View,
    private val onOpen: (Boolean) -> Unit = {},
) {
    class Option(val icon: Int, val title: String, val red: Boolean = false, val onClick: () -> Unit)

    /** [picked] is my reaction so far; a tap on it takes it back. */
    class Reactions(val picked: String?, val onPick: (String) -> Unit, val onMore: () -> Unit)

    val isOpen get() = layer.isVisible

    init {
        // The keyboard opened or closed: the message is not where it was.
        layer.addOnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
            if (isOpen && oldB > oldT && (r - l != oldR - oldL || b - t != oldB - oldT)) layer.post(::close)
        }
    }

    fun close() {
        // Not GONE: the layer must know its size before the menu opens.
        layer.isInvisible = true
        layer.removeAllViews()
        onOpen(false)
    }

    /** [reactions] null leaves the reactions out. */
    fun show(bubble: View, mine: Boolean, time: String, reactions: Reactions?, options: List<Option>) {
        close()
        bubble.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        val window = generateSequence(layer.context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>().firstOrNull()?.window ?: return
        val at = IntArray(2).also(layer::getLocationInWindow)
        PageBlur.take(window, PageBlur.LIGHT, Rect(at[0], at[1], at[0] + layer.width, at[1] + layer.height)) { picture ->
            if (layer.isAttachedToWindow && bubble.isAttachedToWindow) open(picture, bubble, mine, time, reactions, options)
        }
    }

    private fun open(picture: Bitmap?, bubble: View, mine: Boolean, time: String, reactions: Reactions?, options: List<Option>) {
        close()
        val binding = LayoutMessageMenuBinding.inflate(LayoutInflater.from(layer.context), layer, true)
        binding.blurredPage.isVisible = picture != null
        binding.blurredPage.setImageBitmap(picture)
        binding.root.setOnClickListener { close() }
        binding.menuTime.text = time
        options.forEach { option ->
            val line = ItemMessageMenuBinding.inflate(LayoutInflater.from(layer.context), binding.menuLines, true)
            line.icon.setImageResource(option.icon)
            line.title.text = option.title
            if (option.red) line.title.setTextColor(RED)
            line.root.setOnClickListener {
                close()
                option.onClick()
            }
        }
        binding.reactions.isVisible = reactions != null
        reactions?.let { addReactions(binding, it) }
        layer.isVisible = true
        onOpen(true)
        place(binding, bubble, mine)
    }

    private fun addReactions(binding: LayoutMessageMenuBinding, reactions: Reactions) {
        val size = px(com.intuit.sdp.R.dimen._30sdp)
        val shown = if (reactions.picked == null || reactions.picked in QUICK) QUICK else QUICK.dropLast(1) + reactions.picked
        shown.forEachIndexed { index, emoji ->
            binding.reactions.addView(TextView(layer.context).apply {
                text = emoji
                setTextColor(Color.WHITE) // opaque, so the emoji is not dimmed
                setTextSize(TypedValue.COMPLEX_UNIT_PX, size * 0.65f)
                gravity = Gravity.CENTER
                includeFontPadding = false
                if (emoji == reactions.picked) setBackgroundResource(R.drawable.bg_cm_reaction_on)
                setOnClickListener {
                    close()
                    reactions.onPick(emoji)
                }
            }, index, LinearLayout.LayoutParams(size, size))
        }
        binding.moreReactions.setOnClickListener {
            close()
            reactions.onMore()
        }
    }

    private fun place(binding: LayoutMessageMenuBinding, bubble: View, mine: Boolean) {
        val layerAt = IntArray(2).also(layer::getLocationInWindow)
        val pageAt = IntArray(2).also(page::getLocationInWindow)
        val bubbleAt = IntArray(2).also(bubble::getLocationInWindow)
        val top = pageAt[1] - layerAt[1]
        var bottom = top + page.height
        val left = bubbleAt[0] - layerAt[0]
        val bubbleTop = bubbleAt[1] - layerAt[1]

        binding.dimmedPage.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin = top
            height = page.height
        }
        val line = px(R.dimen.held_line)
        val copy = BubbleCopy(layer.context, bubble, line)
        binding.dimmedPage.addView(copy, FrameLayout.LayoutParams(bubble.width + 2 * line, bubble.height + 2 * line, Gravity.TOP or Gravity.LEFT).apply {
            leftMargin = left - line
            topMargin = bubbleTop - top - line
        })

        val gap = px(com.intuit.sdp.R.dimen._4sdp)
        val any = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        val reactionsHeight = if (binding.reactions.isVisible) {
            binding.reactions.measure(any, any)
            px(com.intuit.sdp.R.dimen._39sdp) + gap
        } else 0
        val menuWidth = px(com.intuit.sdp.R.dimen._147sdp)
        binding.menuLines.measure(View.MeasureSpec.makeMeasureSpec(menuWidth, View.MeasureSpec.EXACTLY), any)
        if (binding.menuLines.measuredHeight > bottom - top - reactionsHeight - 2 * gap && messageBox.isVisible) {
            bottom = IntArray(2).also(messageBox::getLocationInWindow)[1] - layerAt[1] + messageBox.height
        }
        // Still too little room (open keyboard on a small phone): the options scroll.
        val menuHeight = binding.menuLines.measuredHeight.coerceAtMost((bottom - top - reactionsHeight - 2 * gap).coerceAtLeast(0))

        val from = bubbleTop.coerceIn(top, bottom)
        val to = (bubbleTop + bubble.height).coerceIn(top, bottom)
        val roomAbove = from - gap - menuHeight - reactionsHeight >= top
        val roomAround = from - reactionsHeight >= top && to + gap + menuHeight <= bottom
        val menuTop = if (roomAbove && (!roomAround || (from + to) / 2 > (top + bottom) / 2)) from - gap - menuHeight
            else (to + gap).coerceAtMost(bottom - gap - menuHeight).coerceAtLeast(top + reactionsHeight)
        val reactionsTop = (minOf(menuTop, from) - reactionsHeight).coerceAtLeast(top)

        fun x(width: Int): Int {
            val wanted = if (mine) left + bubble.width - width else left
            return wanted.coerceAtMost(layer.width - width - gap).coerceAtLeast(gap)
        }
        binding.menu.updateLayoutParams<FrameLayout.LayoutParams> {
            height = menuHeight
            gravity = Gravity.TOP or Gravity.LEFT
            leftMargin = x(menuWidth)
            topMargin = menuTop
        }
        binding.reactions.updateLayoutParams<FrameLayout.LayoutParams> {
            gravity = Gravity.TOP or Gravity.LEFT
            leftMargin = x(binding.reactions.measuredWidth)
            topMargin = reactionsTop
        }
    }

    private fun px(id: Int) = layer.resources.getDimensionPixelSize(id)

    /** The held message drawn once more over the dimmed page, with the thin line around it. */
    @SuppressLint("ViewConstructor")
    private class BubbleCopy(context: Context, private val bubble: View, private val line: Int) : View(context) {
        private val corner = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._14sdp).toFloat()
        private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ContextCompat.getColor(context, R.color.held_line)
            style = Paint.Style.STROKE
            strokeWidth = line.toFloat()
        }

        override fun onDraw(canvas: Canvas) {
            canvas.save()
            canvas.translate(line.toFloat(), line.toFloat())
            bubble.draw(canvas)
            canvas.restore()
            val half = line / 2f
            canvas.drawRoundRect(half, half, width - half, height - half, corner + half, corner + half, white)
        }
    }

    private companion object {
        val RED = Color.parseColor("#F9606B")
        val QUICK = listOf("\u2764\uFE0F", "\uD83D\uDE02", "\uD83D\uDE2E", "\uD83D\uDE22", "\uD83D\uDE21", "\uD83D\uDC4D")
    }
}
