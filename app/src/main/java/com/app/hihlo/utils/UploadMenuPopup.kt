package com.app.hihlo.utils

import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.PopupWindow
import com.app.hihlo.R

/**
 * Upload menu from Ajay's design: Thought / Post / Story / Clip rows with icon tiles,
 * subtitles and chevrons, in a dark card with a pink-to-purple border. The screen behind
 * is dimmed.
 *
 *  - [Placement.BELOW]: Home's Upload button. The card opens under the button, starting
 *    at its left edge, with a small notch pointing at it.
 *  - [Placement.ABOVE_END]: Profile's floating + button. The card opens above the button,
 *    lined up with its right edge.
 *
 * Width fits the longest title / description (at least 280dp) and is never wider than the
 * screen minus 24dp; on a narrow phone the text wraps instead of showing "...".
 */
class UploadMenuPopup(
    private val context: Context,
    private val anchor: View,
    private val placement: Placement,
    private val onThought: () -> Unit,
    private val onPost: () -> Unit,
    private val onStory: () -> Unit,
    private val onClip: () -> Unit,
    private val onDismiss: (() -> Unit)? = null,
) {
    enum class Placement { BELOW, ABOVE_END }

    private var popup: PopupWindow? = null

    val isShowing: Boolean get() = popup?.isShowing == true

    fun dismiss() {
        popup?.dismiss()
    }

    fun show() {
        val dm = context.resources.displayMetrics
        fun dp(v: Float) = (v * dm.uiDensity).toInt()

        val content = LayoutInflater.from(context).inflate(R.layout.popup_upload_menu, null, false)
        val card = content.findViewById<View>(R.id.uploadMenuCard)
        val arrow = content.findViewById<View>(R.id.uploadMenuArrow)
        val arrowCover = content.findViewById<View>(R.id.uploadMenuArrowCover)

        val screenW = dm.widthPixels
        // Ajay 2026-12-10: titles and descriptions always show in full, never "...".
        // The card is as wide as its longest line needs (at least 280dp), capped by the screen;
        // on a narrow screen the text wraps onto a second line instead of being cut.
        val maxW = screenW - dp(24f)
        // Card padding 8+8, row padding 10+10, icon 44, gap 12, chevron 6+16 = 114dp, plus slack.
        val width = maxOf(longestTextWidth(content) + dp(122f), dp(280f)).coerceAtMost(maxW)

        val anchorLoc = IntArray(2).also { anchor.getLocationOnScreen(it) }
        val sideMargin = dp(12f)

        // x of the card on screen.
        val x = when (placement) {
            Placement.BELOW -> (anchorLoc[0] - dp(4f))
            Placement.ABOVE_END -> (anchorLoc[0] + anchor.width - width)
        }.coerceIn(sideMargin, screenW - width - sideMargin)

        if (placement == Placement.BELOW) {
            // Notch over the middle of the Upload button.
            val arrowSize = dp(14f)
            val center = (anchorLoc[0] + anchor.width / 2 - x)
                .coerceIn(dp(24f), width - dp(24f))
            arrow.visibility = View.VISIBLE
            arrowCover.visibility = View.VISIBLE
            (arrow.layoutParams as FrameLayout.LayoutParams).leftMargin = center - arrowSize / 2
            (arrowCover.layoutParams as FrameLayout.LayoutParams).leftMargin = center - dp(8f)
            (card.layoutParams as FrameLayout.LayoutParams).topMargin = dp(10f)
        }

        content.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val height = content.measuredHeight

        val window = PopupWindow(content, width, ViewGroup.LayoutParams.WRAP_CONTENT, true).apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            isOutsideTouchable = true
            elevation = dp(12f).toFloat()
            animationStyle = 0
        }
        popup = window

        fun row(id: Int, action: () -> Unit) {
            content.findViewById<View>(id).setOnClickListener {
                it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                window.dismiss()
                action()
            }
        }
        row(R.id.rowThought, onThought)
        row(R.id.rowPost, onPost)
        row(R.id.rowStory, onStory)
        row(R.id.rowClip, onClip)

        window.setOnDismissListener { onDismiss?.invoke() }

        // y of the card on screen; flip to the other side if it would run off the screen.
        val visible = Rect().also { anchor.getWindowVisibleDisplayFrame(it) }
        val below = anchorLoc[1] + anchor.height + dp(2f)
        val above = anchorLoc[1] - height - dp(10f)
        val y = when (placement) {
            Placement.BELOW -> if (below + height <= visible.bottom || above < visible.top) below else above
            Placement.ABOVE_END -> if (above >= visible.top) above else below
        }

        window.showAtLocation(anchor.rootView, Gravity.NO_GRAVITY, x, y)
        dimBehind(window, 0.55f)

        // Grow from the anchor side.
        content.pivotX = if (placement == Placement.BELOW) dp(24f).toFloat() else width.toFloat() - dp(24f)
        content.pivotY = if (y >= anchorLoc[1]) 0f else height.toFloat()
        content.alpha = 0f
        content.scaleX = 0.85f
        content.scaleY = 0.85f
        content.animate().alpha(1f).scaleX(1f).scaleY(1f)
            .setDuration(220).setInterpolator(OvershootInterpolator(0.8f)).start()
    }

    /** Widest title / description in the menu, measured on one line. */
    private fun longestTextWidth(view: View): Int {
        if (view is android.widget.TextView) {
            return kotlin.math.ceil(view.paint.measureText(view.text.toString())).toInt()
        }
        if (view is ViewGroup) {
            var max = 0
            for (i in 0 until view.childCount) max = maxOf(max, longestTextWidth(view.getChildAt(i)))
            return max
        }
        return 0
    }

    /** Dims the screen behind the popup (the popup's own window gets FLAG_DIM_BEHIND). */
    private fun dimBehind(window: PopupWindow, amount: Float) {
        try {
            val container = window.contentView.rootView
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val lp = container.layoutParams as WindowManager.LayoutParams
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_DIM_BEHIND
            lp.dimAmount = amount
            wm.updateViewLayout(container, lp)
        } catch (_: Exception) {
            // Not dimmed on this device; the menu still works.
        }
    }
}
