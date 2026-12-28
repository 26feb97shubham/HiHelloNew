package com.app.hihlo.ui.chat

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import android.view.Window

/** Blurred picture of the page behind a menu (window blur is missing or off on many phones). */
object PageBlur {
    /** The picture is made [width] wide, then every pixel is mixed with its neighbours [rounds] times. */
    class Strength(val width: Int, val rounds: Int)

    /** Shapes only. */
    val STRONG = Strength(width = 180, rounds = 3)
    /** Soft, texts can still be read. */
    val LIGHT = Strength(width = 480, rounds = 1)

    /** [area] of the window, all of it if null. [onDone] gets null if there is no picture. */
    fun take(window: Window, strength: Strength, area: Rect? = null, onDone: (Bitmap?) -> Unit) {
        val from = area ?: Rect(0, 0, window.decorView.width, window.decorView.height)
        try {
            val page = Bitmap.createBitmap(from.width(), from.height(), Bitmap.Config.ARGB_8888)
            PixelCopy.request(window, from, page, { result ->
                onDone(if (result == PixelCopy.SUCCESS) blur(page, strength) else null)
            }, Handler(Looper.getMainLooper()))
        } catch (e: Exception) {
            Log.e("PageBlur", "page picture failed", e)
            onDone(null)
        }
    }

    /** Works on a small copy, so it is quick and looks the same on every screen size. */
    private fun blur(page: Bitmap, strength: Strength): Bitmap {
        var small = page
        while (small.width > strength.width) {
            val width = (small.width / 2).coerceAtLeast(strength.width)
            small = Bitmap.createScaledBitmap(small, width, (small.height.toLong() * width / small.width).toInt().coerceAtLeast(1), true)
        }
        val w = small.width
        val h = small.height
        val from = IntArray(w * h).also { small.getPixels(it, 0, w, 0, 0, w, h) }
        val to = IntArray(w * h)
        repeat(strength.rounds) {
            average(from, to, w, h, 1, w)
            average(to, from, h, w, w, 1)
        }
        return Bitmap.createBitmap(from, w, h, Bitmap.Config.ARGB_8888)
    }

    /** Each pixel becomes the average of itself and its neighbour on both sides of its line. */
    private fun average(from: IntArray, to: IntArray, length: Int, lines: Int, step: Int, lineStep: Int) {
        for (line in 0 until lines) for (i in 0 until length) {
            var r = 0
            var g = 0
            var b = 0
            for (k in -1..1) {
                val color = from[line * lineStep + (i + k).coerceIn(0, length - 1) * step]
                r += color shr 16 and 0xFF
                g += color shr 8 and 0xFF
                b += color and 0xFF
            }
            to[line * lineStep + i * step] = Color.rgb(r / 3, g / 3, b / 3)
        }
    }
}
