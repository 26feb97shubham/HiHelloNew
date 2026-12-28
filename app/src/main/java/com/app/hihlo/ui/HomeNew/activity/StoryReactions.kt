package com.app.hihlo.ui.HomeNew.activity

import com.app.hihlo.utils.uiDensity
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.app.hihlo.R
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import org.json.JSONArray
import kotlin.math.min
import kotlin.random.Random

/**
 * Story viewer reactions (Ajay's "Status Reaction Prototype"):
 * quick reactions pill, the full Reactions sheet with category tabs and a
 * Recent row, and the "sent" animation over the photo.
 *
 * Only emojis up to Unicode 12 are listed, so they show on Android 10 (minSdk 29)
 * without EmojiCompat.
 */
object StoryReactions {

    class Category(val icon: String, val name: String, val emojis: List<String>)

    private val CATEGORIES = listOf(
        Category("😀", "Smileys", listOf(
            "😀", "😃", "😄", "😁", "😆", "😅", "🤣", "😂", "🙂", "🙃", "😉", "😊", "😇", "🥰", "😍", "🤩",
            "😘", "😗", "☺️", "😚", "😙", "😋", "😛", "😜", "🤪", "😝", "🤑", "🤗", "🤭", "🤫", "🤔", "🤐",
            "🤨", "😐", "😑", "😶", "😏", "😒", "🙄", "😬", "🤥", "😌", "😔", "😪", "🤤", "😴", "😷", "🤒",
            "🤕", "🤢", "🤮", "🥵", "🥶", "🥴", "😵", "🤯", "🤠", "🥳", "😎", "🤓", "🧐", "😕", "😟", "🙁",
            "☹️", "😮", "😯", "😲", "😳", "🥺", "😦", "😧", "😨", "😰", "😥", "😢", "😭", "😱", "😖", "😣",
            "😞", "😓", "😩", "😫", "🥱", "😤", "😡", "😠", "🤬", "😈", "👿", "💀", "💩", "🤡", "👻", "👽",
            "🤖", "😺", "😸", "😹", "😻", "😼", "😽", "🙀", "😿", "😾"
        )),
        Category("👋", "Gestures", listOf(
            "👋", "🤚", "🖐️", "✋", "🖖", "👌", "🤏", "✌️", "🤞", "🤟", "🤘", "🤙", "👈", "👉", "👆", "👇",
            "☝️", "👍", "👎", "✊", "👊", "🤛", "🤜", "👏", "🙌", "👐", "🤲", "🤝", "🙏", "✍️", "💅", "💪",
            "🦾", "👀", "👁️", "👄", "💋", "🧠", "🙇", "🙋", "🤷", "🤦", "💃", "🕺"
        )),
        Category("❤️", "Love", listOf(
            "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍", "🤎", "💔", "❣️", "💕", "💞", "💓", "💗", "💖",
            "💘", "💝", "💟", "💑", "💏", "😻", "🌹", "💐", "🥀", "💌", "💍"
        )),
        Category("🐶", "Nature", listOf(
            "🐶", "🐱", "🐭", "🐹", "🐰", "🦊", "🐻", "🐼", "🐨", "🐯", "🦁", "🐮", "🐷", "🐸", "🐵", "🙈",
            "🙉", "🙊", "🐔", "🐧", "🐦", "🦄", "🐝", "🦋", "🐢", "🐍", "🐬", "🐳", "🦚", "🦜", "🌸", "🌺",
            "🌻", "🌼", "🌷", "🌱", "🌴", "🍀", "🍁", "🌙", "⭐", "🌟", "✨", "⚡", "🔥", "🌈", "☀️", "⛅",
            "❄️", "💧", "🌊"
        )),
        Category("🍕", "Food", listOf(
            "🍎", "🍊", "🍋", "🍌", "🍉", "🍇", "🍓", "🥭", "🍍", "🥥", "🍑", "🍒", "🥝", "🍅", "🥑", "🌽",
            "🌶️", "🥕", "🍞", "🧀", "🍳", "🍔", "🍟", "🍕", "🌭", "🥪", "🌮", "🍜", "🍛", "🍚", "🍱", "🥟",
            "🍩", "🍪", "🎂", "🍰", "🧁", "🍫", "🍬", "🍭", "🍦", "☕", "🍵", "🥤", "🧃", "🍹", "🥂", "🍾"
        )),
        Category("🎉", "Activity", listOf(
            "🎉", "🎊", "🎈", "🎁", "🎀", "🎂", "🏆", "🥇", "🏅", "⚽", "🏏", "🏀", "🏐", "🎾", "🏸", "🎯",
            "🎮", "🎲", "🎵", "🎶", "🎤", "🎧", "🎸", "🥁", "🎬", "📸", "🪔", "🎆", "🎇", "🧨", "🙏", "🕉️", "🛕"
        )),
        Category("💯", "Symbols", listOf(
            "💯", "✅", "☑️", "✔️", "❌", "❗", "❓", "‼️", "⁉️", "💢", "💥", "💫", "💦", "💨", "🕳️", "💬",
            "💭", "💤", "🔴", "🟠", "🟡", "🟢", "🔵", "🟣", "⚫", "⚪", "🔺", "🔻", "➕", "➖", "✖️", "➗",
            "🆗", "🆒", "🆕", "🔝", "🔜", "🇮🇳"
        ))
    )

    // ---------------------------------------------------------------- recents

    private const val PREFS = "story_reactions"
    private const val KEY_RECENT = "recent"
    private const val MAX_RECENT = 16

    fun recents(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_RECENT, null)
            ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addRecent(context: Context, emoji: String) {
        val list = (listOf(emoji) + recents(context).filter { it != emoji }).take(MAX_RECENT)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_RECENT, JSONArray(list).toString()).apply()
    }

    // ---------------------------------------------------------------- sheet

    /**
     * Full Reactions sheet: handle, "Reactions", one tab per category (Recent
     * first when there is one), and an 8-column grid. Tapping a tab scrolls to
     * its section; scrolling marks the tab of the section on top.
     */
    fun showSheet(activity: Activity, onPick: (String) -> Unit, onDismiss: () -> Unit) {
        val dm = activity.resources.displayMetrics
        fun dp(v: Float) = (v * dm.uiDensity).toInt()
        val pink = ContextCompat.getColor(activity, R.color.theme)

        // On a tablet Material keeps a sheet narrower than the screen.
        val sheetWidth = min(dm.widthPixels, activity.resources.getDimensionPixelSize(
            com.google.android.material.R.dimen.material_bottom_sheet_max_width))
        // Ajay 2026-12-28 (his green line): opens taller, everywhere the reactions open.
        val sheetHeight = min((sheetWidth * 1.27f).toInt(), (dm.heightPixels * 0.72f).toInt())
        val sidePad = dp(12f)
        val cell = (sheetWidth - 2 * sidePad) / 8

        // The theme keeps everything behind the sheet clear: no grey dim, no white corners.
        val dialog = BottomSheetDialog(activity, R.style.ReactionSheetDialogTheme)
        // Ajay 2026-12-14: sheet colour runs down behind the phone's nav buttons (no gap).
        com.app.hihlo.utils.SheetChrome.flushToBottom(dialog)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_story_reaction_sheet)
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, sheetHeight)
        }
        root.addView(View(activity).apply { setBackgroundResource(R.drawable.bg_story_reaction_sheet_handle) },
            LinearLayout.LayoutParams(dp(44f), dp(4f)).apply {
                gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(10f); bottomMargin = dp(8f)
            })
        root.addView(TextView(activity).apply {
            text = "Reactions"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = androidx.core.content.res.ResourcesCompat.getFont(context, com.app.hihlo.R.font.app_font_bold) ?: android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = dp(6f) })

        val tabs = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(6f), 0, dp(6f), 0)
        }
        root.addView(tabs, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(View(activity).apply { setBackgroundColor(Color.parseColor("#333333")) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1f)))

        // A swipe that starts on the emojis only scrolls them, up or down, and never drags the
        // sheet closed (Ajay 2026-12-26). It closes from the top part or a tap above it.
        val scroll = object : ScrollView(activity) {
            override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                if (ev.actionMasked == MotionEvent.ACTION_DOWN) parent?.requestDisallowInterceptTouchEvent(true)
                return super.dispatchTouchEvent(ev)
            }
        }.apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(sidePad, dp(4f), sidePad, dp(20f))
        }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val recent = recents(activity)
        val cats = buildList {
            if (recent.isNotEmpty()) add(Category("🕘", "Recent", recent))
            addAll(CATEGORIES)
        }

        val headers = ArrayList<View>()
        val tabViews = ArrayList<Pair<TextView, View>>()
        fun markTab(index: Int) {
            tabViews.forEachIndexed { i, (icon, line) ->
                val on = i == index
                icon.alpha = if (on) 1f else 0.45f
                line.visibility = if (on) View.VISIBLE else View.INVISIBLE
            }
        }

        cats.forEachIndexed { ci, cat ->
            val header = TextView(activity).apply {
                text = cat.name
                setTextColor(Color.parseColor("#AAAAAA"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                setPadding(dp(4f), dp(12f), 0, dp(4f))
            }
            content.addView(header)
            headers.add(header)

            val grid = GridLayout(activity).apply { columnCount = 8 }
            cat.emojis.forEach { emoji ->
                grid.addView(TextView(activity).apply {
                    text = emoji
                    setTextColor(Color.WHITE) // opaque, so the emoji is not dimmed
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, cell * 0.56f)
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                    setBackgroundResource(R.drawable.bg_story_reaction_cell)
                    setOnClickListener {
                        dialog.dismiss()
                        onPick(emoji)
                    }
                }, GridLayout.LayoutParams().apply { width = cell; height = (cell * 1.1f).toInt() })
            }
            content.addView(grid)

            val tab = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setOnClickListener { scroll.smoothScrollTo(0, header.top) }
            }
            val icon = TextView(activity).apply {
                text = cat.icon
                setTextColor(Color.WHITE) // opaque, so the emoji is not dimmed
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
                gravity = Gravity.CENTER
                includeFontPadding = false
                setPadding(0, dp(8f), 0, dp(7f))
            }
            val line = View(activity).apply { setBackgroundColor(pink) }
            tab.addView(icon, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            tab.addView(line, LinearLayout.LayoutParams(dp(26f), dp(2.5f)))
            tabs.addView(tab, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            tabViews.add(icon to line)
        }
        markTab(0)
        scroll.setOnScrollChangeListener { _, _, y, _, _ ->
            var current = 0
            headers.forEachIndexed { i, h -> if (h.top <= y + dp(20f)) current = i }
            markTab(current)
        }

        dialog.setContentView(root)
        dialog.behavior.apply {
            peekHeight = sheetHeight
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
        dialog.setOnDismissListener { onDismiss() }
        dialog.show()
    }

    // ---------------------------------------------------------------- animation

    /**
     * Instagram "reaction sent": the tapped emoji pops up big where it was
     * tapped ([source], or the middle of [root] when null), then flies in an arc
     * into the story owner's avatar ([target]), sits on it for a moment while
     * the avatar pulses, and fades. [onArrive] runs as it lands, so the caller
     * can show the "Reaction sent" pill.
     */
    fun sendToAvatar(root: FrameLayout, emoji: String, source: View?, target: View?, onArrive: () -> Unit) {
        if (root.width == 0 || root.height == 0) { onArrive(); return }
        val dm = root.resources.displayMetrics
        val rootLoc = IntArray(2).also { root.getLocationInWindow(it) }
        fun centerOf(v: View?): FloatArray? {
            if (v == null || !v.isAttachedToWindow || v.width == 0) return null
            val l = IntArray(2).also { v.getLocationInWindow(it) }
            return floatArrayOf(
                l[0] - rootLoc[0] + v.width * v.scaleX / 2f,
                l[1] - rootLoc[1] + v.height * v.scaleY / 2f
            )
        }
        val startPt = centerOf(source) ?: floatArrayOf(root.width / 2f, root.height * 0.45f)
        val endPt = centerOf(target) ?: floatArrayOf(root.width * 0.1f, root.height * 0.08f)
        val targetSize = (target?.width ?: 0).toFloat().takeIf { it > 0f }
            ?: (36 * dm.uiDensity)

        val baseTextPx = 30 * dm.uiDensity
        val tv = TextView(root.context).apply {
            text = emoji
            setTextColor(Color.WHITE) // opaque, so the emoji is not dimmed
            setTextSize(TypedValue.COMPLEX_UNIT_PX, baseTextPx)
            includeFontPadding = false
            gravity = Gravity.CENTER
            alpha = 0f
            elevation = 40 * dm.uiDensity
        }
        root.addView(tv, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        tv.post {
            val w = tv.width.toFloat().coerceAtLeast(1f)
            val h = tv.height.toFloat().coerceAtLeast(1f)
            fun place(cx: Float, cy: Float) {
                tv.translationX = cx - w / 2f
                tv.translationY = cy - h / 2f
            }
            place(startPt[0], startPt[1])
            val popScale = 2.4f
            val endScale = (targetSize * 0.9f / w).coerceIn(0.4f, 1.4f)
            // Arc: control point above both ends, so the emoji rises then dips into the avatar.
            val ctrlX = (startPt[0] + endPt[0]) / 2f
            val ctrlY = min(startPt[1], endPt[1]) - root.height * 0.12f
            val pop = 0.28f      // grow at the tap point
            val hold = 0.36f     // tiny pause, like Instagram
            val land = 0.84f     // reaches the avatar
            var arrived = false
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 1250
                interpolator = null
                addUpdateListener {
                    val t = it.animatedFraction
                    when {
                        t < pop -> {
                            val p = t / pop
                            // overshoot pop: 1 -> popScale*1.1 -> popScale
                            val o = android.view.animation.OvershootInterpolator(2f).getInterpolation(p)
                            val s = 1f + (popScale - 1f) * o
                            tv.scaleX = s; tv.scaleY = s
                            tv.alpha = min(1f, p * 3f)
                            place(startPt[0], startPt[1] - h * 0.4f * o)
                        }
                        t < hold -> {
                            tv.scaleX = popScale; tv.scaleY = popScale; tv.alpha = 1f
                            place(startPt[0], startPt[1] - h * 0.4f)
                        }
                        t < land -> {
                            val raw = (t - hold) / (land - hold)
                            val p = android.view.animation.AccelerateDecelerateInterpolator().getInterpolation(raw)
                            val sx = startPt[0]; val sy = startPt[1] - h * 0.4f
                            val q = 1f - p
                            val x = q * q * sx + 2f * q * p * ctrlX + p * p * endPt[0]
                            val y = q * q * sy + 2f * q * p * ctrlY + p * p * endPt[1]
                            place(x, y)
                            val s = popScale + (endScale - popScale) * p
                            tv.scaleX = s; tv.scaleY = s
                            tv.alpha = 1f
                        }
                        else -> {
                            if (!arrived) {
                                arrived = true
                                place(endPt[0], endPt[1])
                                tv.scaleX = endScale; tv.scaleY = endScale
                                pulse(target)
                                onArrive()
                            }
                            val p = (t - land) / (1f - land)
                            tv.alpha = if (p < 0.5f) 1f else 1f - (p - 0.5f) * 2f
                        }
                    }
                }
                doOnEnd {
                    root.removeView(tv)
                    if (!arrived) onArrive()
                }
                start()
            }
        }
    }

    /** Quick bump on the avatar when a reaction lands on it. */
    private fun pulse(v: View?) {
        v ?: return
        v.animate().cancel()
        v.animate().scaleX(1.18f).scaleY(1.18f).setDuration(120)
            .withEndAction { v.animate().scaleX(1f).scaleY(1f).setDuration(180).start() }
            .start()
    }

    /**
     * "Sent" animation: the emoji pops up big in the middle of the photo and
     * floats away, and six small copies drift up from the bottom.
     */
    fun fly(layer: FrameLayout, emoji: String) {
        val w = layer.width
        val h = layer.height
        if (w == 0 || h == 0) return
        val ctx = layer.context

        val big = TextView(ctx).apply {
            text = emoji
            setTextColor(Color.WHITE) // opaque, so the emoji is not dimmed
            setTextSize(TypedValue.COMPLEX_UNIT_PX, w * 0.14f)
            includeFontPadding = false
            alpha = 0f
        }
        layer.addView(big, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        val estH = w * 0.14f * 1.2f
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1300
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                val eh = if (big.height > 0) big.height.toFloat() else estH
                when {
                    t < 0.2f -> {
                        val p = t / 0.2f
                        big.translationY = eh * 0.9f * (1 - p)
                        big.scaleX = 0.3f + 0.95f * p; big.scaleY = big.scaleX
                        big.alpha = p
                    }
                    t < 0.45f -> {
                        val p = (t - 0.2f) / 0.25f
                        big.translationY = 0f
                        big.scaleX = 1.25f - 0.25f * p; big.scaleY = big.scaleX
                        big.alpha = 1f
                    }
                    else -> {
                        val p = (t - 0.45f) / 0.55f
                        big.translationY = -eh * 2.1f * p
                        big.scaleX = 1f - 0.2f * p; big.scaleY = big.scaleX
                        big.alpha = 1f - p
                    }
                }
            }
            doOnEnd { layer.removeView(big) }
            start()
        }

        repeat(6) { i ->
            val mini = TextView(ctx).apply {
                text = emoji
                setTextColor(Color.WHITE) // opaque, so the emoji is not dimmed
                setTextSize(TypedValue.COMPLEX_UNIT_PX, w * 0.056f)
                includeFontPadding = false
                alpha = 0f
                x = w * (0.15f + Random.nextFloat() * 0.7f)
                y = h * 0.78f
            }
            layer.addView(mini, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            val startY = h * 0.78f
            val rise = w * 0.83f
            val dx = (Random.nextFloat() * 2 - 1) * w * 0.056f
            val startX = mini.x
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 1600
                startDelay = 150L + i * 120L
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    val t = it.animatedValue as Float
                    if (t < 0.15f) {
                        val p = t / 0.15f
                        mini.alpha = p
                        mini.y = startY - mini.height * 0.1f * p
                        mini.scaleX = 0.5f + 0.5f * p; mini.scaleY = mini.scaleX
                    } else {
                        val p = (t - 0.15f) / 0.85f
                        mini.alpha = 1f - p
                        mini.y = startY - rise * p
                        mini.x = startX + dx * p
                        mini.scaleX = 1f - 0.3f * p; mini.scaleY = mini.scaleX
                    }
                }
                doOnEnd { layer.removeView(mini) }
                start()
            }
        }
    }

    private fun ValueAnimator.doOnEnd(block: () -> Unit) {
        addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) = block()
            override fun onAnimationCancel(animation: android.animation.Animator) = Unit
        })
    }
}
