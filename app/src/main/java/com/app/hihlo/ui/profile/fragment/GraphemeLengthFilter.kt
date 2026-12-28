package com.app.hihlo.ui.profile.fragment

import android.text.InputFilter
import android.text.Spanned
import java.text.BreakIterator

/**
 * Hard limit in letters (emoji = 1). Ajay 2026-12-17: typing past the bio limit made the
 * counter climb by itself and the page hang. Cause: when the new text did not fit, this
 * filter started from the WHOLE existing text (dest) as the "allowed" result, so an extra
 * letter inserted the bio again, the keyboard re-sent it, and it kept growing. Now only the
 * part of the new input that still fits is kept ("" when the box is full).
 *
 * [count] says how much of [max] a text takes (in a bio a new line takes more than a letter).
 */
class GraphemeLengthFilter(private val max: Int, private val count: (String) -> Int) : InputFilter {
    override fun filter(
        source: CharSequence?,
        start: Int,
        end: Int,
        dest: Spanned?,
        dstart: Int,
        dend: Int,
    ): CharSequence? {
        val input = source?.subSequence(start, end)?.toString() ?: return null
        val before = dest?.toString().orEmpty()
        val kept = before.substring(0, dstart) + before.substring(dend)
        // The keyboard sends the word being typed again and again: in a text that is already over
        // the limit it may not grow, but it must not disappear either.
        val room = maxOf(max - count(kept), count(before.substring(dstart, dend)))
        if (count(input) <= room) return null
        val letters = BreakIterator.getCharacterInstance()
        letters.setText(input)
        var cut = 0
        while (true) {
            val next = letters.next()
            if (next == BreakIterator.DONE || count(input.substring(0, next)) > room) break
            cut = next
        }
        // Cut from the source: it carries the keyboard's mark of the word being typed.
        return source.subSequence(start, start + cut)
    }
}
