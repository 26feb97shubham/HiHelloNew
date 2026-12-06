package com.app.hihlo.ui.HomeNew.activity

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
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
        fun dp(v: Float) = (v * dm.density).toInt()
        val pink = ContextCompat.getColor(activity, R.color.theme)

        val sheetHeight = min(dm.widthPixels * 1000 / 1080, (dm.heightPixels * 0.7f).toInt())
        val sidePad = dp(12f)
        val cell = (dm.widthPixels - 2 * sidePad) / 8

        val dialog = BottomSheetDialog(activity)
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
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

        val scroll = ScrollView(activity).apply {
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
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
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
        (root.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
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
