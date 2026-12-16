package com.app.hihlo.utils

import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewTreeObserver
import android.widget.ImageView

/**
 * TEMPORARY (Ajay 2026-12-16, Clips "pehle badi, phir apne size" bug that code reading
 * could not settle). Writes to logcat tag HihloClipSize every change of anything that can
 * change the size of a clip on screen, with a millisecond clock, so one recording + these
 * lines from his phone show exactly which thing moves and when. No behaviour change.
 * Remove once the bug is fixed.
 */
object ClipSizeLog {
    const val TAG = "HihloClipSize"

    fun d(msg: String) {
        Log.d(TAG, "${SystemClock.uptimeMillis()} $msg")
    }

    fun size(v: View?): String =
        if (v == null) "null" else "${v.width}x${v.height}@${loc(v)}"

    private fun loc(v: View): String {
        val a = IntArray(2)
        v.getLocationOnScreen(a)
        return "${a[0]},${a[1]}"
    }

    fun matrixScale(iv: ImageView): String {
        val d = iv.drawable ?: return "noimg"
        val vals = FloatArray(9)
        val m = if (iv.scaleType == ImageView.ScaleType.MATRIX) iv.imageMatrix else Matrix()
        m.getValues(vals)
        return "img ${d.intrinsicWidth}x${d.intrinsicHeight} ${iv.scaleType} s=${"%.3f".format(vals[Matrix.MSCALE_X])}"
    }

    /** Logs [state] before every frame, only when it differs from the frame before. */
    fun watchFrames(anchor: View, name: String, state: () -> String) {
        var last: String? = null
        val l = ViewTreeObserver.OnPreDrawListener {
            val s = try { state() } catch (e: Exception) { "err ${e.message}" }
            if (s != last) {
                last = s
                d("$name FRAME $s")
            }
            true
        }
        anchor.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.viewTreeObserver.addOnPreDrawListener(l)
            }
            override fun onViewDetachedFromWindow(v: View) {
                v.viewTreeObserver.removeOnPreDrawListener(l)
                last = null
            }
        })
        if (anchor.isAttachedToWindow) anchor.viewTreeObserver.addOnPreDrawListener(l)
    }
}
