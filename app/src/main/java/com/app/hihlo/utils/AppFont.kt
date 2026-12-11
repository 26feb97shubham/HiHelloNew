package com.app.hihlo.utils

import android.graphics.Typeface

/**
 * App-wide font = the phone's own system font, the same one the Instagram
 * Android app draws its UI with (Roboto on Pixel, the maker's font on
 * Samsung / OnePlus / Xiaomi etc.). Nothing is bundled.
 * Layouts use android:fontFamily="sans-serif" + android:textFontWeight.
 */
object AppFont {
    fun weight(w: Int): Typeface = Typeface.create(Typeface.DEFAULT, w, false)

    val light: Typeface get() = weight(300)
    val regular: Typeface get() = weight(400)
    val medium: Typeface get() = weight(500)
    val semibold: Typeface get() = weight(600)
    val bold: Typeface get() = weight(700)
}
