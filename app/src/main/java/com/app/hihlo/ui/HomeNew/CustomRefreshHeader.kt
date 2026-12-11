package com.app.hihlo.ui.HomeNew

import com.app.hihlo.utils.uiDensity
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import com.app.hihlo.R
import com.scwang.smart.refresh.layout.api.RefreshHeader
import com.scwang.smart.refresh.layout.api.RefreshKernel
import com.scwang.smart.refresh.layout.api.RefreshLayout
import com.scwang.smart.refresh.layout.constant.RefreshState
import com.scwang.smart.refresh.layout.constant.SpinnerStyle

class CustomRefreshHeader @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr), RefreshHeader {

    private val imageView: ImageView = ImageView(context)
    private var rotationAnimator: ObjectAnimator? = null
    private val density = context.resources.displayMetrics.uiDensity
    private var topInsetPx = 0

    init {
        clipChildren = false
        clipToPadding = false
        orientation = VERTICAL
        gravity = Gravity.CENTER
        minimumHeight = (48 * density).toInt()
        
        imageView.setImageResource(R.drawable.ic_pull_refresh_spinner)
        imageView.setColorFilter(Color.parseColor("#CCCCCC"))
        imageView.alpha = 0f
        imageView.visibility = View.INVISIBLE
        
        val size = (28 * density).toInt()
        val params = LayoutParams(size, size).apply {
            gravity = Gravity.CENTER
        }
        addView(imageView, params)
    }

    fun setTopInset(insetPx: Int) {
        // Kept for backward compatibility; standard compact header does not push content down excessively
    }

    override fun getView(): View = this

    override fun getSpinnerStyle(): SpinnerStyle = SpinnerStyle.Translate

    override fun setPrimaryColors(vararg colors: Int) {}

    override fun onInitialized(kernel: RefreshKernel, height: Int, maxDragHeight: Int) {}

    override fun onMoving(
        isDragging: Boolean,
        percent: Float,
        offset: Int,
        height: Int,
        maxDragHeight: Int
    ) {
        val minOffset = (6 * density).toInt()
        if (offset > minOffset) {
            imageView.visibility = View.VISIBLE
            imageView.alpha = ((offset - minOffset).toFloat() / (20 * density)).coerceIn(0f, 1f)
            imageView.rotation = percent * 360f
        } else {
            imageView.alpha = 0f
            imageView.visibility = View.INVISIBLE
        }
    }

    override fun onReleased(refreshLayout: RefreshLayout, height: Int, maxDragHeight: Int) {}

    override fun onStartAnimator(refreshLayout: RefreshLayout, height: Int, maxDragHeight: Int) {
        imageView.visibility = View.VISIBLE
        imageView.alpha = 1f
        rotationAnimator?.cancel()
        rotationAnimator = ObjectAnimator.ofFloat(imageView, "rotation", imageView.rotation, imageView.rotation + 360f).apply {
            duration = 800
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            start()
        }
    }

    override fun onFinish(refreshLayout: RefreshLayout, success: Boolean): Int {
        rotationAnimator?.cancel()
        imageView.rotation = 0f
        imageView.alpha = 0f
        imageView.visibility = View.INVISIBLE
        return 0
    }

    override fun onHorizontalDrag(percentX: Float, offsetX: Int, offsetMax: Int) {}

    override fun isSupportHorizontalDrag(): Boolean = false

    override fun onStateChanged(
        refreshLayout: RefreshLayout,
        oldState: RefreshState,
        newState: RefreshState
    ) {
        when (newState) {
            RefreshState.Refreshing -> {
                imageView.visibility = View.VISIBLE
                imageView.alpha = 1f
                if (rotationAnimator?.isRunning != true) {
                    rotationAnimator?.cancel()
                    rotationAnimator = ObjectAnimator.ofFloat(imageView, "rotation", imageView.rotation, imageView.rotation + 360f).apply {
                        duration = 800
                        repeatCount = ValueAnimator.INFINITE
                        interpolator = LinearInterpolator()
                        start()
                    }
                }
            }
            RefreshState.None -> {
                rotationAnimator?.cancel()
                imageView.rotation = 0f
                imageView.alpha = 0f
                imageView.visibility = View.INVISIBLE
            }
            else -> {}
        }
    }

    override fun autoOpen(p0: Int, p1: Float, p2: Boolean): Boolean {
        return false
    }
}
