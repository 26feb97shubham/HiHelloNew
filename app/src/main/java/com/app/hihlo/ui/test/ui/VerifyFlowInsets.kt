package com.app.hihlo.ui.test.ui

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

internal fun Activity.applyVerifyFlowStatusBarInsets(
    content: View,
    vararg topViews: View
) {
    WindowCompat.setDecorFitsSystemWindows(window, false)
    val originalTopMargins = topViews.associateWith { view ->
        (view.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin ?: 0
    }
    ViewCompat.setOnApplyWindowInsetsListener(content) { _, insets ->
        val topInset = insets.getInsets(
            WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()
        ).top
        originalTopMargins.forEach { (view, originalMargin) ->
            val params = view.layoutParams as? ViewGroup.MarginLayoutParams
            if (params != null && params.topMargin != originalMargin + topInset) {
                params.topMargin = originalMargin + topInset
                view.layoutParams = params
            }
        }
        insets
    }
    ViewCompat.requestApplyInsets(content)
}


// NEW HELPER
internal fun Activity.applyVerifyFlowSystemBarInsets(
    content: View,
    topViews: List<View> = emptyList(),
    bottomViews: List<View> = emptyList()
) {
    WindowCompat.setDecorFitsSystemWindows(window, false)

    val originalTopMargins = topViews.associateWith { view ->
        (view.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin ?: 0
    }

    val originalBottomMargins = bottomViews.associateWith { view ->
        (view.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin ?: 0
    }

    ViewCompat.setOnApplyWindowInsetsListener(content) { _, insets ->

        val systemInsets = insets.getInsets(
            WindowInsetsCompat.Type.statusBars() or
                    WindowInsetsCompat.Type.navigationBars() or
                    WindowInsetsCompat.Type.displayCutout()
        )

        val topInset = systemInsets.top
        val bottomInset = systemInsets.bottom

        // TOP
        originalTopMargins.forEach { (view, originalMargin) ->

            val params = view.layoutParams as? ViewGroup.MarginLayoutParams

            if (params != null) {
                params.topMargin = originalMargin + topInset
                view.layoutParams = params
            }
        }

        // BOTTOM
        originalBottomMargins.forEach { (view, originalMargin) ->

            val params = view.layoutParams as? ViewGroup.MarginLayoutParams

            if (params != null) {
                params.bottomMargin = originalMargin + bottomInset
                view.layoutParams = params
            }
        }

        insets
    }

    ViewCompat.requestApplyInsets(content)
}


internal fun Activity.applyVerifyFlowSystemBarInsets(
    root: View
) {
    WindowCompat.setDecorFitsSystemWindows(window, false)

    ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->

        val systemInsets = insets.getInsets(
            WindowInsetsCompat.Type.statusBars() or
                    WindowInsetsCompat.Type.navigationBars() or
                    WindowInsetsCompat.Type.displayCutout()
        )

        view.setPadding(
            view.paddingLeft,
            systemInsets.top,
            view.paddingRight,
            systemInsets.bottom
        )

        insets
    }

    ViewCompat.requestApplyInsets(root)
}