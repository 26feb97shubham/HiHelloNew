package com.app.hihlo.utils

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.appcompat.widget.AppCompatImageView
import com.app.hihlo.R

/**
 * Small rotating spinner that looks exactly like the pull-to-refresh spinner
 * (CustomRefreshHeader): ic_pull_refresh_spinner, tinted #CCCCCC, one turn every 800 ms.
 * Use it as the pagination ("load more") loader at the bottom of lists.
 * Recommended size: 28dp x 28dp.
 */
class PullRefreshSpinnerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : AppCompatImageView(context, attrs, defStyleAttr) {

    private var animator: ObjectAnimator? = null

    init {
        setImageResource(R.drawable.ic_pull_refresh_spinner)
        setColorFilter(Color.parseColor("#CCCCCC"))
        scaleType = ScaleType.FIT_CENTER
        contentDescription = "Loading"
    }

    private fun startSpin() {
        if (animator?.isRunning == true) return
        animator?.cancel()
        animator = ObjectAnimator.ofFloat(this, View.ROTATION, rotation, rotation + 360f).apply {
            duration = 800
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            start()
        }
    }

    private fun stopSpin() {
        animator?.cancel()
        animator = null
    }

    private fun updateSpin() {
        if (isAttachedToWindow && isShown) startSpin() else stopSpin()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateSpin()
    }

    override fun onDetachedFromWindow() {
        stopSpin()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateSpin()
    }
}
