package com.app.hihlo.utils

import android.text.SpannableStringBuilder

/**
 * Ajay (2026-12-08): the app never says "Reel"; it is "Clip" everywhere. Server texts
 * (notifications) still say "reel", so they are reworded when shown. "reel" and "clip"
 * have the same length, so spans (bold names, links, time colour) stay in place.
 */
object ClipWording {
    private val word = Regex("\\b([Rr])(?:eel|EEL)(s|S)?\\b")

    fun of(text: CharSequence?): CharSequence {
        if (text.isNullOrEmpty()) return text ?: ""
        if (!word.containsMatchIn(text)) return text
        val sb = SpannableStringBuilder(text)
        word.findAll(text).forEach { m ->
            val src = m.value
            val out = StringBuilder()
            val target = "clip" + (if (src.length > 4) "s" else "")
            for (i in target.indices) {
                out.append(if (src[i].isUpperCase()) target[i].uppercaseChar() else target[i])
            }
            sb.replace(m.range.first, m.range.last + 1, out)
        }
        return sb
    }
}
