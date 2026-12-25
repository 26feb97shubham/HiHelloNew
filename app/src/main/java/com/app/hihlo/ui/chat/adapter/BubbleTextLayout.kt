package com.app.hihlo.ui.chat.adapter

import android.content.Context
import android.text.Layout
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import kotlin.math.ceil

/**
 * Text of a chat bubble with its time (Ajay screenshot 2026-12-25): child 0 is the text, child 1
 * the time and tick. The time sits at the end of the last line when it fits, else on its own line.
 * A text of one line may be a little wider together with its time.
 * A wrapped text always gets the full bubble width, so long bubbles line up like on Instagram.
 */
class BubbleTextLayout @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : ViewGroup(context, attrs) {

    private val maxTextWidth = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._189sdp)
    private val maxOneLine = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._208sdp)
    private val gap = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._6sdp)
    private val lineGap = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._3sdp)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val room = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) maxOneLine
        else minOf(maxOneLine, MeasureSpec.getSize(widthMeasureSpec))
        val limit = minOf(maxTextWidth, room)
        val text = getChildAt(0) as TextView
        val meta: View = getChildAt(1)
        val any = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        text.measure(MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST), any)
        meta.measure(any, any)

        val textWidth = text.measuredWidth
        var lastLine = textWidth
        text.layout?.let { lines ->
            val last = lines.lineCount - 1
            val leftToRight = (0..last).all { lines.getParagraphDirection(it) == Layout.DIR_LEFT_TO_RIGHT }
            if (last >= 0 && leftToRight) {
                lastLine = ceil(lines.getLineWidth(last)).toInt()
            }
        }
        val oneLine = lastLine + gap + meta.measuredWidth
        val width: Int
        val height: Int
        if (oneLine <= if ((text.layout?.lineCount ?: 1) == 1) room else limit) {
            width = maxOf(textWidth, oneLine)
            height = maxOf(text.measuredHeight, meta.measuredHeight)
        } else {
            width = maxOf(textWidth, meta.measuredWidth)
            height = text.measuredHeight + lineGap + meta.measuredHeight
        }
        setMeasuredDimension(resolveSize(width, widthMeasureSpec), resolveSize(height, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val text = getChildAt(0)
        val meta = getChildAt(1)
        text.layout(0, 0, text.measuredWidth, text.measuredHeight)
        val width = r - l
        val height = b - t
        meta.layout(width - meta.measuredWidth, height - meta.measuredHeight, width, height)
    }
}
