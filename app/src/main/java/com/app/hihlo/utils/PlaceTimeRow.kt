package com.app.hihlo.utils

import android.content.Context
import android.text.Layout
import android.text.TextPaint
import android.util.AttributeSet
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.app.hihlo.R
import kotlin.math.ceil

/**
 * The "pin City, Country, clock 3w" row under a name.
 *
 * The time always shows in full (Ajay 2026-12-27). When the row is too narrow, only the place
 * is cut, with two dots: "Thiruvananthapuram, I.." and then the time. Set the text of
 * R.id.userLocation as usual; the row shortens what is shown.
 */
class PlaceTimeRow @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr) {

    private val place: TextView? by lazy(LazyThreadSafetyMode.NONE) { findViewById(R.id.userLocation) }

    /** The place as the screen set it, what of it fits now, and the text this row last put there. */
    private var full: CharSequence = ""
    private var fitted: CharSequence = ""
    private var shown: String? = null

    val fullPlace: CharSequence get() = place?.text?.takeIf { it.toString() != shown } ?: full

    override fun measureChildWithMargins(
        child: View, parentWidthMeasureSpec: Int, widthUsed: Int, parentHeightMeasureSpec: Int, heightUsed: Int
    ) {
        val place = place
        if (child !== place || MeasureSpec.getMode(parentWidthMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            super.measureChildWithMargins(child, parentWidthMeasureSpec, widthUsed, parentHeightMeasureSpec, heightUsed)
            return
        }
        full = fullPlace
        val lp = place.layoutParams as LayoutParams
        val inner = place.compoundPaddingLeft + place.compoundPaddingRight
        val room = MeasureSpec.getSize(parentWidthMeasureSpec) - paddingLeft - paddingRight - widthUsed -
            lp.leftMargin - lp.rightMargin - widthAfter(place) - inner
        fitted = fit(full, place.paint, room)
        place.measure(
            MeasureSpec.makeMeasureSpec(width(fitted, place.paint) + inner, MeasureSpec.EXACTLY),
            getChildMeasureSpec(parentHeightMeasureSpec, paddingTop + paddingBottom + lp.topMargin + lp.bottomMargin, lp.height)
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        // Only here, not while measuring: a parent may measure several widths before it decides.
        val place = place ?: return
        if (place.visibility == View.GONE || place.text.toString() == fitted.toString()) return
        val width = MeasureSpec.makeMeasureSpec(place.width, MeasureSpec.EXACTLY)
        val height = MeasureSpec.makeMeasureSpec(place.height, MeasureSpec.EXACTLY)
        shown = fitted.toString()
        place.text = fitted
        place.measure(width, height)
        place.layout(place.left, place.top, place.right, place.bottom)
    }

    /** Width of the clock and the time, which come after the place. */
    private fun widthAfter(place: View): Int {
        val any = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        var sum = 0
        for (i in indexOfChild(place) + 1 until childCount) {
            val child = getChildAt(i)
            if (child.visibility == View.GONE) continue
            super.measureChildWithMargins(child, any, 0, any, 0)
            val lp = child.layoutParams as LayoutParams
            sum += child.measuredWidth + lp.leftMargin + lp.rightMargin
        }
        return sum
    }

    private fun fit(text: CharSequence, paint: TextPaint, room: Int): CharSequence {
        if (width(text, paint) <= room) return text
        for (end in text.length - 1 downTo 1) {
            if (Character.isLowSurrogate(text[end])) continue
            val cut = text.subSequence(0, end).toString().trimEnd(' ', ',') + DOTS
            if (width(cut, paint) <= room) return cut
        }
        return ""
    }

    private fun width(text: CharSequence, paint: TextPaint) = ceil(Layout.getDesiredWidth(text, paint)).toInt()

    private companion object {
        const val DOTS = ".."
    }
}
