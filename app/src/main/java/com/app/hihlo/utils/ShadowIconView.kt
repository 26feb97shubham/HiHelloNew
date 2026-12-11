package com.app.hihlo.utils

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatImageView

/**
 * An ImageView for overlay icons (such as Reels action icons) that renders a thin dark outline
 * and subtle drop shadow hugging the exact contours of the icon.
 * This guarantees the icon is crisp and clearly visible across both bright white and dark video backgrounds.
 */
class ShadowIconView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : AppCompatImageView(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.uiDensity
    private val darkFilter = PorterDuffColorFilter(Color.parseColor("#99000000"), PorterDuff.Mode.SRC_IN)

    override fun onDraw(canvas: Canvas) {
        val d = drawable
        if (d == null) {
            super.onDraw(canvas)
            return
        }

        // Apply dark silhouette filter for shadow/outline passes
        d.colorFilter = darkFilter

        val outlinePx = 0.9f * density
        val shadowDropPx = 1.4f * density

        // 1. Soft Drop Shadow (downward)
        val sc1 = canvas.save()
        canvas.translate(0f, shadowDropPx)
        super.onDraw(canvas)
        canvas.restoreToCount(sc1)

        // 2. Thin dark outline (Left, Right, Top, Bottom)
        val offsets = arrayOf(
            Pair(-outlinePx, 0f),
            Pair(outlinePx, 0f),
            Pair(0f, -outlinePx),
            Pair(0f, outlinePx)
        )
        for ((ox, oy) in offsets) {
            val sc = canvas.save()
            canvas.translate(ox, oy)
            super.onDraw(canvas)
            canvas.restoreToCount(sc)
        }

        // 3. Clear color filter and draw the crisp original icon on top
        d.colorFilter = null
        super.onDraw(canvas)
    }
}
