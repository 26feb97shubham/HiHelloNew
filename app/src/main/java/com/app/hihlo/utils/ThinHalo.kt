package com.app.hihlo.utils

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.widget.ImageView
import androidx.core.graphics.drawable.DrawableCompat
import kotlin.math.ceil
import kotlin.math.max

/**
 * Very light, thin grey glow around a white icon, like the Home header of Ajay's
 * design (artifact "Hihlo - Home scroll demo": CSS drop-shadow(0 0 .6px
 * rgba(70,70,76,.7)) twice). It keeps the logo / settings / bell crisp on any
 * background without a visible outline.
 */
object ThinHalo {

    private val HALO_STRONG = Color.argb((0.7f * 255).toInt(), 70, 70, 76)
    private val HALO_SOFT = Color.argb((0.6f * 255).toInt(), 70, 70, 76)

    /** Replaces [view]'s image with the same image plus the halo (once laid out). */
    fun apply(view: ImageView) {
        view.post { render(view) }
    }

    private fun render(view: ImageView) {
        val source = view.drawable ?: return
        val w = view.width - view.paddingLeft - view.paddingRight
        val h = view.height - view.paddingTop - view.paddingBottom
        if (w <= 0 || h <= 0) return
        val density = view.resources.displayMetrics.uiDensity
        val radius = max(1f, 0.8f * density)
        val margin = ceil(radius * 2).toInt()

        // The icon as drawn now (with its tint, e.g. the white bell), fitted in the content box.
        val iw = source.intrinsicWidth.takeIf { it > 0 } ?: w
        val ih = source.intrinsicHeight.takeIf { it > 0 } ?: h
        val scale = minOf((w - 2f * margin) / iw, (h - 2f * margin) / ih).coerceAtLeast(0.01f)
        val dw = (iw * scale).toInt().coerceAtLeast(1)
        val dh = (ih * scale).toInt().coerceAtLeast(1)
        val icon = Bitmap.createBitmap(dw, dh, Bitmap.Config.ARGB_8888)
        val copy = source.constantState?.newDrawable(view.resources)?.mutate() ?: source.mutate()
        androidx.core.widget.ImageViewCompat.getImageTintList(view)?.let { DrawableCompat.setTintList(copy, it) }
        copy.setBounds(0, 0, dw, dh)
        copy.draw(Canvas(icon))

        val out = Bitmap.createBitmap(dw + 2 * margin, dh + 2 * margin, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val blur = Paint().apply { maskFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL) }
        val offset = IntArray(2)
        val alpha = icon.extractAlpha(blur, offset)
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        haloPaint.color = HALO_STRONG
        canvas.drawBitmap(alpha, (margin + offset[0]).toFloat(), (margin + offset[1]).toFloat(), haloPaint)
        haloPaint.color = HALO_SOFT
        canvas.drawBitmap(alpha, (margin + offset[0]).toFloat(), (margin + offset[1]).toFloat(), haloPaint)
        canvas.drawBitmap(icon, margin.toFloat(), margin.toFloat(), null)
        alpha.recycle()
        icon.recycle()

        androidx.core.widget.ImageViewCompat.setImageTintList(view, null)
        view.scaleType = ImageView.ScaleType.FIT_CENTER
        view.setImageBitmap(out)
    }
}
