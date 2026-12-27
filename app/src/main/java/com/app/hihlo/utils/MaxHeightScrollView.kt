package com.app.hihlo.utils

import android.content.Context
import android.util.AttributeSet
import android.view.View
import androidx.core.widget.NestedScrollView

/** As tall as its content, but never taller than [maxHeight] px; then the content scrolls. */
class MaxHeightScrollView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : NestedScrollView(context, attrs) {

    var maxHeight = Int.MAX_VALUE
        set(value) {
            field = value
            requestLayout()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val given = View.MeasureSpec.getSize(heightMeasureSpec)
        val limit = if (View.MeasureSpec.getMode(heightMeasureSpec) == View.MeasureSpec.UNSPECIFIED) maxHeight
            else minOf(given, maxHeight)
        super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(limit.coerceIn(0, 1 shl 24), View.MeasureSpec.AT_MOST))
    }
}
