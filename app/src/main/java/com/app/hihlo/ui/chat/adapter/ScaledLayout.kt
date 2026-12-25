package com.app.hihlo.ui.chat.adapter

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import com.app.hihlo.R
import kotlin.math.ceil

/** Shows its one child smaller, text and all, and takes only that much room (small gift cards). */
class ScaledLayout @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : ViewGroup(context, attrs) {

    private val scale: Float

    init {
        val values = context.obtainStyledAttributes(attrs, R.styleable.ScaledLayout)
        scale = values.getFloat(R.styleable.ScaledLayout_contentScale, 1f)
        values.recycle()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val child: View = getChildAt(0)
        val any = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        measureChild(child, any, any)
        setMeasuredDimension(ceil(child.measuredWidth * scale).toInt(), ceil(child.measuredHeight * scale).toInt())
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val child = getChildAt(0)
        child.pivotX = 0f
        child.pivotY = 0f
        child.scaleX = scale
        child.scaleY = scale
        child.layout(0, 0, child.measuredWidth, child.measuredHeight)
    }
}
