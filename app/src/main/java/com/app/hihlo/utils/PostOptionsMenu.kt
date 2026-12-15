package com.app.hihlo.utils

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.app.hihlo.R

/**
 * Three-line menu on someone else's Post (Home feed) or Clip (Ajay reference 2026-12-09):
 * a dark card dropping from the icon with Save, Share, Copy link, Interested,
 * Not interested, Follow / Unfollow, Block and Report (pink), each with an icon and a chevron
 * (Follow / Unfollow row added from Ajay's reference shots 2026-12-14).
 *
 * Every row is always shown, as in the reference; a row whose feature has no API yet
 * just closes the menu.
 */
object PostOptionsMenu {

    class Actions(
        val onSave: () -> Unit = {},
        /** Post already saved: the Save row reads "Remove from saved". */
        val isSaved: Boolean = false,
        val onShare: () -> Unit = {},
        val onCopyLink: () -> Unit = {},
        val onInterested: () -> Unit = {},
        val onNotInterested: () -> Unit = {},
        /** Already following the creator: the row reads "Unfollow" with the person-x icon. */
        val isFollowing: Boolean = false,
        /** Follow (or Unfollow when [isFollowing]). Null hides the row. */
        val onFollowToggle: (() -> Unit)? = null,
        val onBlock: () -> Unit = {},
        val onReport: () -> Unit = {},
        /** Menu closed without an option (tap outside / back). */
        val onClosed: () -> Unit = {}
    )

    private const val PINK = "#FF2E7E"

    /** One menu row. [danger] = pink text (Report, Delete). */
    class Row(val icon: Int, val label: String, val danger: Boolean = false, val action: () -> Unit)

    /** Someone else's post / clip. */
    fun show(anchor: View, actions: Actions): PopupWindow = showRows(
        anchor,
        listOf(
            Row(R.drawable.ic_opt_save, if (actions.isSaved) "Remove from saved" else "Save", action = actions.onSave),
            Row(R.drawable.ic_opt_share, "Share", action = actions.onShare),
            Row(R.drawable.ic_opt_link, "Copy link", action = actions.onCopyLink),
            Row(R.drawable.ic_opt_interested, "Interested", action = actions.onInterested),
            Row(R.drawable.ic_opt_not_interested, "Not interested", action = actions.onNotInterested),
            actions.onFollowToggle?.let {
                if (actions.isFollowing) Row(R.drawable.ic_opt_unfollow, "Unfollow", action = it)
                else Row(R.drawable.ic_opt_follow, "Follow", action = it)
            },
            Row(R.drawable.ic_opt_block, "Block", action = actions.onBlock),
            Row(R.drawable.ic_opt_report, "Report", danger = true, action = actions.onReport)
        ).filterNotNull(),
        actions.onClosed
    )

    /**
     * Your own post / clip (Ajay reference 2026-12-09, labels in English):
     * Edit, Pin to profile, Save, Share, Turn off commenting, Delete (pink).
     * [commentsOff] = commenting is off now: the row reads "Turn on commenting" with the plain
     * comment icon (Instagram, Ajay 2026-12-15).
     */
    fun showOwn(
        anchor: View,
        onEdit: () -> Unit = {},
        onPin: () -> Unit = {},
        onSave: () -> Unit = {},
        isSaved: Boolean = false,
        onShare: () -> Unit = {},
        onTurnOffComments: () -> Unit = {},
        commentsOff: Boolean = false,
        onDelete: () -> Unit,
        onClosed: () -> Unit = {}
    ): PopupWindow = showRows(
        anchor,
        listOf(
            Row(R.drawable.ic_opt_edit, "Edit", action = onEdit),
            Row(R.drawable.ic_opt_pin, "Pin to profile", action = onPin),
            Row(R.drawable.ic_opt_save, if (isSaved) "Remove from saved" else "Save", action = onSave),
            Row(R.drawable.ic_opt_share, "Share", action = onShare),
            if (commentsOff) Row(R.drawable.ic_opt_comments_on, "Turn on commenting", action = onTurnOffComments)
            else Row(R.drawable.ic_opt_comments_off, "Turn off commenting", action = onTurnOffComments),
            Row(R.drawable.ic_opt_delete, "Delete", danger = true, action = onDelete)
        ),
        onClosed
    )

    fun showRows(anchor: View, rows: List<Row>, onClosed: () -> Unit = {}): PopupWindow {
        val ctx = anchor.context
        val dm = ctx.resources.displayMetrics
        fun dp(v: Float) = (v * dm.uiDensity).toInt()
        val font = ResourcesCompat.getFont(ctx, R.font.app_font_semibold)
        // Wide enough for the longest label + chevron. Ajay's 2026-12-15 shot showed only
        // "Turn off" (the word "commenting" wrapped out of the one-line row at 236), so the
        // card now grows to fit the measured label.
        val labelPaint = android.text.TextPaint().apply {
            typeface = font ?: Typeface.DEFAULT_BOLD
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 15.5f, dm)
        }
        val longest = rows.maxOfOrNull { labelPaint.measureText(it.label) } ?: 0f
        // Row: 16 pad + 24 icon + 16 gap + label + 8 + 18 chevron + 12 pad.
        val fitDp = (longest + 2f) / dm.uiDensity + 16f + 24f + 16f + 8f + 18f + 12f
        val menuWidthDp = maxOf(if (rows.any { it.label.length > 15 }) 236f else 214f, fitDp)

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1C1C1E"))
                cornerRadius = dp(16f).toFloat()
            }
            setPadding(0, dp(4f), 0, dp(4f))
            elevation = dp(8f).toFloat()
        }

        val popup = PopupWindow(card, dp(menuWidthDp), ViewGroup.LayoutParams.WRAP_CONTENT, true).apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            isOutsideTouchable = true
            elevation = dp(8f).toFloat()
            animationStyle = android.R.style.Animation_Dialog
        }
        var picked = false
        popup.setOnDismissListener { if (!picked) onClosed() }

        rows.forEachIndexed { i, r ->
            val icon = r.icon; val label = r.label; val action = r.action
            val isLast = i == rows.lastIndex
            val color = if (r.danger) Color.parseColor(PINK) else Color.WHITE
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16f), 0, dp(12f), 0)
                isClickable = true
                isFocusable = true
                val ta = ctx.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
                foreground = ta.getDrawable(0)
                ta.recycle()
                setOnClickListener {
                    picked = true
                    popup.dismiss()
                    action()
                }
            }
            row.addView(ImageView(ctx).apply {
                setImageResource(icon)
            }, LinearLayout.LayoutParams(dp(24f), dp(24f)))
            row.addView(TextView(ctx).apply {
                text = label
                typeface = font ?: Typeface.DEFAULT_BOLD
                setTextColor(color)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                includeFontPadding = false
                maxLines = 1
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(16f)
            })
            row.addView(ImageView(ctx).apply {
                setImageResource(R.drawable.ic_chevron_right_white)
                setColorFilter(Color.WHITE)
            }, LinearLayout.LayoutParams(dp(18f), dp(18f)))
            // 43.5: row + hairline = 83.4px pitch on Ajay's phone, as in his 2026-12-14 shots.
            card.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(43.5f)))
            if (!isLast) {
                card.addView(View(ctx).apply { setBackgroundColor(Color.parseColor("#2E2E30")) },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(0.7f).coerceAtLeast(1)).apply {
                        marginStart = dp(16f); marginEnd = dp(16f)
                    })
            }
        }

        // Right edge under the icon; flips above it when there is no room below (Clip rail).
        card.measure(
            View.MeasureSpec.makeMeasureSpec(dp(menuWidthDp), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val h = card.measuredHeight
        val loc = IntArray(2).also { anchor.getLocationOnScreen(it) }
        val screenH = dm.heightPixels
        val x = (loc[0] + anchor.width - dp(menuWidthDp)).coerceAtLeast(dp(8f))
        val below = loc[1] + anchor.height + dp(2f)
        val y = if (below + h <= screenH - dp(56f)) below else (loc[1] - h - dp(2f)).coerceAtLeast(dp(24f))
        popup.showAtLocation(anchor.rootView, Gravity.NO_GRAVITY, x, y)
        return popup
    }

    // ------------------------------------------------------------------ snackbar

    private val handler = Handler(Looper.getMainLooper())

    /**
     * Dark rounded snackbar from the reference: green tick, message, "Undo" on the right.
     * Sits above the bottom bar for about 4 seconds.
     */
    fun snackbar(activity: Activity, message: String, onUndo: (() -> Unit)? = null) {
        val root = activity.findViewById<FrameLayout>(android.R.id.content) ?: return
        val dm = activity.resources.displayMetrics
        fun dp(v: Float) = (v * dm.uiDensity).toInt()
        root.findViewWithTag<View>("post_options_snackbar")?.let { root.removeView(it) }
        handler.removeCallbacksAndMessages(null)

        val bar = LinearLayout(activity).apply {
            tag = "post_options_snackbar"
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E1E20"))
                cornerRadius = dp(16f).toFloat()
            }
            setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
            elevation = dp(10f).toFloat()
            alpha = 0f
            translationY = dp(16f).toFloat()
            isClickable = true
        }
        bar.addView(ImageView(activity).apply { setImageResource(R.drawable.ic_opt_toast_check) },
            LinearLayout.LayoutParams(dp(26f), dp(26f)))
        bar.addView(TextView(activity).apply {
            text = message
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = ResourcesCompat.getFont(activity, R.font.app_font_medium) ?: Typeface.DEFAULT
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(14f); marginEnd = dp(12f)
        })
        fun hide() {
            handler.removeCallbacksAndMessages(null)
            bar.animate().alpha(0f).translationY(dp(16f).toFloat()).setDuration(180)
                .withEndAction { root.removeView(bar) }.start()
        }
        if (onUndo != null) {
            bar.addView(TextView(activity).apply {
                text = "Undo"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                typeface = ResourcesCompat.getFont(activity, R.font.app_font_semibold) ?: Typeface.DEFAULT_BOLD
                setPadding(dp(6f), dp(6f), dp(2f), dp(6f))
                setOnClickListener { hide(); onUndo() }
            })
        }
        root.addView(bar, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ).apply {
            marginStart = dp(12f); marginEnd = dp(12f)
            bottomMargin = dp(96f) // above the bottom bar, like the reference
        })
        bar.animate().alpha(1f).translationY(0f).setDuration(200).start()
        handler.postDelayed({ hide() }, 4000)
    }
}
