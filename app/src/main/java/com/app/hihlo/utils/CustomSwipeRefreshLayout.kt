package com.app.hihlo.utils

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import androidx.core.content.ContextCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.app.hihlo.R
import com.scwang.smart.refresh.layout.SmartRefreshLayout

/**
 * Extension to style SwipeRefreshLayout with the app's custom spinner.
 */
fun SwipeRefreshLayout.applyCustomSpinner() {
    setColorSchemeColors(
        ContextCompat.getColor(context, R.color.theme)
    )
    setProgressBackgroundColorSchemeColor(Color.TRANSPARENT)
}

/**
 * Extension to configure SmartRefreshLayout with custom radial spinner header.
 */
fun SmartRefreshLayout.applyCustomSpinner() {
    setEnableRefresh(true)
    setEnableHeaderTranslationContent(true)
}

/**
 * Creates the standard rotating pull-to-refresh spinner drawable
 * to be used as a clean placeholder and loader throughout the app.
 */
fun Context.createPinkProgressDrawable(
    sizeDp: Float = 28f
): Drawable {
    return PullRefreshProgressDrawable(this, sizeDp)
}

/**
 * Overload for legacy callers specifying stroke/radius params.
 */
fun Context.createPinkProgressDrawable(
    strokeWidthDp: Float = 2.5f,
    centerRadiusDp: Float = 11f
): Drawable {
    val sizeDp = centerRadiusDp * 2.2f
    return PullRefreshProgressDrawable(this, sizeDp)
}
