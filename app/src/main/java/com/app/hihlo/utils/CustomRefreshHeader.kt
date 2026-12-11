package com.app.hihlo.utils

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.RotateAnimation
import android.widget.ImageView
import com.app.hihlo.R
import com.scwang.smart.refresh.layout.api.RefreshHeader
import com.scwang.smart.refresh.layout.api.RefreshKernel
import com.scwang.smart.refresh.layout.api.RefreshLayout
import com.scwang.smart.refresh.layout.constant.RefreshState
import com.scwang.smart.refresh.layout.constant.SpinnerStyle
import android.widget.FrameLayout

class CustomRefreshHeader @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs), RefreshHeader {

    private val spinnerImage: ImageView
    private val rotateAnimation: RotateAnimation = RotateAnimation(
        0f, 360f,
        RotateAnimation.RELATIVE_TO_SELF, 0.5f,
        RotateAnimation.RELATIVE_TO_SELF, 0.5f
    ).apply {
        duration = 800
        repeatCount = RotateAnimation.INFINITE
        interpolator = LinearInterpolator()
    }

    init {
        val view = LayoutInflater.from(context)
            .inflate(R.layout.layout_custom_refresh_header, this, true)
        spinnerImage = view.findViewById(R.id.iv_refresh_spinner)
        spinnerImage.setColorFilter(android.graphics.Color.parseColor("#CCCCCC"))
        spinnerImage.visibility = View.INVISIBLE
        spinnerImage.alpha = 0f
    }

    override fun getView(): View = this

    override fun getSpinnerStyle(): SpinnerStyle = SpinnerStyle.Translate

    override fun setPrimaryColors(vararg colors: Int) {}

    override fun onInitialized(kernel: RefreshKernel, height: Int, maxDragHeight: Int) {}

    override fun onMoving(isDragging: Boolean, percent: Float, offset: Int, height: Int, maxDragHeight: Int) {
        val minOffset = (15 * context.resources.displayMetrics.uiDensity).toInt()
        if (offset > minOffset) {
            spinnerImage.visibility = View.VISIBLE
            spinnerImage.alpha = ((offset - minOffset).toFloat() / (25 * context.resources.displayMetrics.uiDensity)).coerceIn(0f, 1f)
            spinnerImage.rotation = percent * 360f
        } else {
            spinnerImage.alpha = 0f
            spinnerImage.visibility = View.INVISIBLE
        }
    }

    override fun onReleased(refreshLayout: RefreshLayout, height: Int, maxDragHeight: Int) {}

    override fun onStartAnimator(refreshLayout: RefreshLayout, height: Int, maxDragHeight: Int) {
        spinnerImage.visibility = View.VISIBLE
        spinnerImage.alpha = 1f
        spinnerImage.startAnimation(rotateAnimation)
    }

    override fun onFinish(refreshLayout: RefreshLayout, success: Boolean): Int {
        spinnerImage.clearAnimation()
        spinnerImage.rotation = 0f
        spinnerImage.alpha = 0f
        spinnerImage.visibility = View.INVISIBLE
        return 0
    }

    override fun onStateChanged(
        refreshLayout: RefreshLayout,
        oldState: RefreshState,
        newState: RefreshState
    ) {
        when (newState) {
            RefreshState.Refreshing -> {
                spinnerImage.visibility = View.VISIBLE
                spinnerImage.alpha = 1f
                spinnerImage.startAnimation(rotateAnimation)
            }
            RefreshState.None -> {
                spinnerImage.clearAnimation()
                spinnerImage.rotation = 0f
                spinnerImage.alpha = 0f
                spinnerImage.visibility = View.INVISIBLE
            }
            else -> {}
        }
    }

    override fun isSupportHorizontalDrag(): Boolean = false

    override fun onHorizontalDrag(percentX: Float, offsetX: Int, offsetMax: Int) {}

    override fun autoOpen(duration: Int, dragRate: Float, animate: Boolean): Boolean = false
}
