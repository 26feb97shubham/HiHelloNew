package com.app.hihlo.ui.HomeNew

import android.icu.text.BreakIterator
import android.text.Layout
import android.text.SpannableStringBuilder
import android.view.View
import android.view.ViewGroup
import android.widget.TextView

/**
 * End of a long Thought in a list (Ajay 2026-12-26): the last line runs on to "..." and the blue
 * "Read more" right behind the dots. Same on Home, profiles, Saved / Reposts and My Thoughts.
 */
object ThoughtReadMore {
    private const val DOTS = "..."

    /**
     * Cuts [text] in its line [last] and puts [link] behind the dots. [full] = the layout of the
     * whole text at [width], [layoutOf] makes the same kind of layout for the cut text. [link]
     * starts at the start and top of [tv]'s box; its margins are set here.
     */
    fun show(
        tv: TextView, link: TextView, text: CharSequence, full: Layout, last: Int, width: Int,
        layoutOf: (CharSequence) -> Layout,
    ) {
        val any = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        link.measure(any, any)
        // The paddings of the link are its touch room; the start one is also the gap to the dots.
        val linkWidth = link.measuredWidth - link.paddingStart - link.paddingEnd
        val rtl = full.getParagraphDirection(last) == Layout.DIR_RIGHT_TO_LEFT
        // Right to left, the start padding is on the far side: the gap to the dots comes on top.
        val gaps = if (rtl) 2 * link.paddingStart else link.paddingStart
        val room = width - tv.paint.measureText(DOTS) - gaps - linkWidth
        val start = full.getLineStart(last)
        var end = full.getLineEnd(last)
        while (end > start && text[end - 1].isWhitespace()) end--
        var cut = start + if (room > 0) tv.paint.breakText(text, start, end, true, room, null) else 0
        if (cut < end) {
            // Never inside one written letter (Hindi vowel signs, emoji).
            val letters = BreakIterator.getCharacterInstance()
            letters.setText(text.toString())
            if (!letters.isBoundary(cut)) cut = letters.preceding(cut).coerceAtLeast(start)
        }
        while (cut > 0 && text[cut - 1].isWhitespace()) cut--
        val shown = SpannableStringBuilder(text.subSequence(0, cut)).append(DOTS)
        tv.text = shown

        val layout = layoutOf(shown)
        val line = layout.lineCount - 1
        val x = if (rtl) (layout.getLineLeft(line) - gaps - linkWidth).coerceAtLeast(0f) else layout.getLineRight(line)
        // Same baseline as the text.
        val top = tv.paddingTop + layout.getLineBaseline(line) + link.paint.fontMetricsInt.ascent - link.paddingTop
        val lp = link.layoutParams as ViewGroup.MarginLayoutParams
        // Its end padding may reach over the edge of the box; the words themselves always fit.
        lp.width = link.measuredWidth
        lp.marginStart = tv.paddingLeft + x.toInt()
        lp.topMargin = top.coerceAtLeast(0)
        link.layoutParams = lp
        link.visibility = View.VISIBLE
    }
}
