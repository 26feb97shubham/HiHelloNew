package com.app.hihlo.ui.profile.premium

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import com.app.hihlo.R
import kotlin.math.ceil

/**
 * Root of the Hihlo Premium page: shows the whole page without scrolling on every phone (Ajay
 * 2026-12-27). When the header plus one page need more height than the screen has (short phone,
 * tablet, big system font), the single child is laid out larger than the screen and drawn smaller,
 * so everything keeps its proportions and the full width. The scale is known in the first
 * measure, so nothing jumps. Below [MIN_SCALE] the text would be too small to read; then the page
 * scrolls instead.
 */
class PremiumFitLayout @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : ViewGroup(context, attrs) {

    /** Smallest height of the part under the tabs, in px. */
    var pageMinHeight = 0
        set(value) {
            field = value
            requestLayout()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val child = getChildAt(0) ?: return
        val roomW = (w - paddingLeft - paddingRight).coerceAtLeast(0)
        val roomH = (h - paddingTop - paddingBottom).coerceAtLeast(0)

        val header = child.findViewById<View>(R.id.premiumHeader)
        header.measure(
            MeasureSpec.makeMeasureSpec(roomW, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        )
        val need = header.measuredHeight + pageMinHeight
        val scale = if (need > roomH && need > 0) (roomH.toFloat() / need).coerceAtLeast(MIN_SCALE) else 1f

        child.pivotX = 0f
        child.pivotY = 0f
        child.scaleX = scale
        child.scaleY = scale
        child.measure(
            MeasureSpec.makeMeasureSpec(ceil(roomW / scale).toInt(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(ceil(roomH / scale).toInt(), MeasureSpec.EXACTLY)
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val child = getChildAt(0) ?: return
        child.layout(paddingLeft, paddingTop, paddingLeft + child.measuredWidth, paddingTop + child.measuredHeight)
    }

    private companion object {
        const val MIN_SCALE = 0.7f
    }
}
