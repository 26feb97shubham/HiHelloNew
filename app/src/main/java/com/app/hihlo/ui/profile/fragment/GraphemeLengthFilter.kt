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
 */
class GraphemeLengthFilter(private val max: Int) : InputFilter {
    override fun filter(
        source: CharSequence?,
        start: Int,
        end: Int,
        dest: Spanned?,
        dstart: Int,
        dend: Int,
    ): CharSequence? {
        val input = source?.subSequence(start, end)?.toString().orEmpty()
        val before = dest?.toString().orEmpty()
        val kept = before.substring(0, dstart) + before.substring(dend)
        val room = max - ProfileFieldEditor.graphemes(kept)
        if (room <= 0) return ""
        if (ProfileFieldEditor.graphemes(input) <= room) return null
        val it = BreakIterator.getCharacterInstance()
        it.setText(input)
        var n = 0
        var cut = 0
        while (n < room) {
            val next = it.next()
            if (next == BreakIterator.DONE) break
            cut = next
            n++
        }
        return input.substring(0, cut)
    }
}
