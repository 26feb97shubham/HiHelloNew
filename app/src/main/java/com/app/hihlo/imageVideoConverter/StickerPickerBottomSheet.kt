package com.app.hihlo.imageVideoConverter

import com.app.hihlo.utils.UiScale
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import org.json.JSONArray

/**
 * Sticker drawer from Ajay's "Sticker Editor UI" design:
 *  - sheet 74% of the screen, #1E1F24, 26dp top corners, drag handle
 *  - "Stickers" title and a round close button
 *  - search (keywords like heart, fire, smile, dog, chai)
 *  - category tabs (Recent, Smileys, Animals, Food, Activities, Travel, Objects, Symbols,
 *    Flags); a tab scrolls to its section and scrolling marks the tab
 *  - sectioned grid, columns from the screen width (about 54dp each)
 *  - the last 24 used stickers show first under Recent
 *
 * Emojis the phone can't draw (newer than its font) are left out with Paint.hasGlyph.
 */
class StickerPickerBottomSheet : BottomSheetDialogFragment() {

    var onStickerSelected: ((String) -> Unit)? = null

    private sealed class Row {
        data class Header(val title: String, val section: Int) : Row()
        data class Sticker(val emoji: String) : Row()
        data class Empty(val text: String) : Row()
    }

    private lateinit var grid: RecyclerView
    private lateinit var tabsRow: LinearLayout
    private lateinit var tabsScroll: HorizontalScrollView
    private val rows = mutableListOf<Row>()
    private var selectedTab = -1
    private var searching = false

    private fun dp(v: Float) = (TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics
    ) * UiScale.factor()).toInt()

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = BottomSheetDialog(requireContext(), theme)
        dialog.setOnShowListener {
            val sheet = dialog.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)
                ?: return@setOnShowListener
            sheet.setBackgroundColor(Color.TRANSPARENT)
            val h = (resources.displayMetrics.heightPixels * 0.74f).toInt()
            sheet.layoutParams = sheet.layoutParams.apply { height = h }
            BottomSheetBehavior.from(sheet).apply {
                peekHeight = h
                skipCollapsed = true
                state = BottomSheetBehavior.STATE_EXPANDED
            }
        }
        return dialog
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(SHEET_BG)
                val r = dp(26f).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
        }

        // Drag handle
        root.addView(View(ctx).apply {
            background = GradientDrawable().apply { setColor(0xFF5A5A62.toInt()); cornerRadius = dp(3f).toFloat() }
        }, LinearLayout.LayoutParams(dp(52f), dp(5f)).apply {
            gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(10f); bottomMargin = dp(6f)
        })

        // Title + close
        val titleRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18f), 0, dp(16f), dp(10f))
        }
        titleRow.addView(TextView(ctx).apply {
            text = "Stickers"
            setTextColor(Color.WHITE)
            textSize = 20f * UiScale.factor()
            typeface = resources.getFont(R.font.manrope_semibold)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        titleRow.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(Color.WHITE)
            setPadding(dp(11f), dp(11f), dp(11f), dp(11f))
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(CHIP_BG) }
            contentDescription = "Close"
            setOnClickListener { dismiss() }
        }, LinearLayout.LayoutParams(dp(40f), dp(40f)))
        root.addView(titleRow)

        // Search
        val search = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), 0, dp(14f), 0)
            background = GradientDrawable().apply { setColor(CHIP_BG); cornerRadius = dp(22f).toFloat() }
        }
        search.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.search_icon)
            setColorFilter(MUTED)
        }, LinearLayout.LayoutParams(dp(20f), dp(20f)))
        val input = EditText(ctx).apply {
            background = null
            hint = "Search: heart, fire, smile, dog…"
            setHintTextColor(MUTED)
            setTextColor(Color.WHITE)
            textSize = 15f * UiScale.factor()
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setPadding(dp(10f), 0, 0, 0)
            typeface = resources.getFont(R.font.manrope_regular)
        }
        search.addView(input, LinearLayout.LayoutParams(0, -1, 1f))
        root.addView(search, LinearLayout.LayoutParams(-1, dp(44f)).apply {
            marginStart = dp(16f); marginEnd = dp(16f)
        })

        // Category tabs
        tabsScroll = HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        tabsRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12f), dp(10f), dp(12f), dp(8f))
        }
        CATEGORIES.forEachIndexed { i, cat ->
            tabsRow.addView(TextView(ctx).apply {
                text = cat.icon
                textSize = 22f * UiScale.factor()
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                contentDescription = cat.title
                setOnClickListener { jumpTo(i, input) }
            }, LinearLayout.LayoutParams(dp(46f), dp(44f)).apply { marginEnd = dp(4f) })
        }
        tabsScroll.addView(tabsRow)
        root.addView(tabsScroll)
        root.addView(View(ctx).apply { setBackgroundColor(0xFF2F3037.toInt()) }, LinearLayout.LayoutParams(-1, dp(1f)))

        // Grid
        // Normal emoji keyboard look (like the story Reactions sheet): 8 per row, emoji
        // at its usual size, no tile behind it. Sizes come from the screen width.
        val span = EMOJI_COLUMNS
        emojiCell = (resources.displayMetrics.widthPixels - dp(20f)) / EMOJI_COLUMNS
        grid = RecyclerView(ctx).apply {
            setPadding(dp(10f), dp(4f), dp(10f), dp(24f))
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutManager = GridLayoutManager(ctx, span).apply {
                spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                    override fun getSpanSize(position: Int) =
                        if (rows.getOrNull(position) is Row.Sticker) 1 else spanCount
                }
            }
            adapter = GridAdapter()
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                    if (searching) return
                    val first = (rv.layoutManager as GridLayoutManager).findFirstVisibleItemPosition()
                    if (first < 0) return
                    val section = (first downTo 0).firstNotNullOfOrNull { (rows.getOrNull(it) as? Row.Header)?.section } ?: 0
                    markTab(section)
                }
            })
        }
        root.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))

        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) { build(s?.toString().orEmpty()) }
        })
        input.setOnEditorActionListener { v, _, _ ->
            (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .hideSoftInputFromWindow(v.windowToken, 0)
            true
        }

        build("")
        // Start on Recent when there are recents, otherwise on Smileys.
        val start = if (recents(ctx).isNotEmpty()) 0 else 1
        grid.post { scrollToSection(start) }
        markTab(start)
        return root
    }

    private fun jumpTo(section: Int, input: EditText) {
        if (input.text.isNotEmpty()) input.setText("")
        scrollToSection(section)
        markTab(section)
    }

    private fun scrollToSection(section: Int) {
        val pos = rows.indexOfFirst { it is Row.Header && it.section == section }
        if (pos >= 0) (grid.layoutManager as GridLayoutManager).scrollToPositionWithOffset(pos, 0)
    }

    private fun markTab(section: Int) {
        if (section == selectedTab) return
        selectedTab = section
        for (i in 0 until tabsRow.childCount) {
            val tab = tabsRow.getChildAt(i)
            val on = i == section
            tab.alpha = if (on) 1f else 0.55f
            tab.background = if (on) GradientDrawable().apply {
                setColor(0xFF3A3B44.toInt()); cornerRadius = dp(12f).toFloat()
            } else null
        }
        val tab = tabsRow.getChildAt(section) ?: return
        tabsScroll.post { tabsScroll.smoothScrollTo((tab.left - dp(40f)).coerceAtLeast(0), 0) }
    }

    private fun build(query: String) {
        val ctx = context ?: return
        rows.clear()
        val q = query.trim().lowercase()
        searching = q.isNotEmpty()
        if (searching) {
            val all = CATEGORIES.drop(1).flatMap { list(it.emojis) }.distinct()
            val hits = all.filter { e -> (KEYWORDS[e] ?: "").contains(q) } +
                CATEGORIES.drop(1).filter { it.title.lowercase().contains(q) }.flatMap { list(it.emojis) }
            val result = hits.distinct().filter(::canDraw)
            rows += Row.Header("Results for “$query”", -1)
            if (result.isEmpty()) rows += Row.Empty("No stickers found. Try heart, fire or smile.")
            else result.forEach { rows += Row.Sticker(it) }
        } else {
            CATEGORIES.forEachIndexed { i, cat ->
                rows += Row.Header(cat.title, i)
                val items = if (i == 0) recents(ctx) else list(cat.emojis).filter(::canDraw)
                if (items.isEmpty()) rows += Row.Empty("Stickers you use will show here")
                else items.forEach { rows += Row.Sticker(it) }
            }
        }
        grid.adapter?.notifyDataSetChanged()
        if (searching) grid.scrollToPosition(0)
    }

    private fun pick(emoji: String) {
        context?.let { addRecent(it, emoji) }
        onStickerSelected?.invoke(emoji)
        dismiss()
    }

    private inner class GridAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemViewType(position: Int) = when (rows[position]) {
            is Row.Header -> 0
            is Row.Sticker -> 1
            is Row.Empty -> 2
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val ctx = parent.context
            val tv = TextView(ctx)
            when (viewType) {
                0 -> tv.apply {
                    setTextColor(MUTED)
                    textSize = 13f * UiScale.factor()
                    typeface = resources.getFont(R.font.manrope_semibold)
                    setPadding(dp(8f), dp(14f), dp(8f), dp(4f))
                    layoutParams = RecyclerView.LayoutParams(-1, -2)
                }
                1 -> tv.apply {
                    // Plain emoji, same as in the keyboard: no shadow, no tile, no overlay look.
                    // Opaque text colour, else the emoji are drawn dimmed (they take its alpha).
                    setTextColor(Color.WHITE)
                    setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, emojiCell * 0.56f)
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                    background = null
                    layoutParams = RecyclerView.LayoutParams(-1, (emojiCell * 1.1f).toInt())
                }
                else -> tv.apply {
                    setTextColor(MUTED)
                    textSize = 14f * UiScale.factor()
                    gravity = Gravity.CENTER
                    setPadding(dp(8f), dp(12f), dp(8f), dp(12f))
                    layoutParams = RecyclerView.LayoutParams(-1, -2)
                }
            }
            return object : RecyclerView.ViewHolder(tv) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val tv = holder.itemView as TextView
            when (val row = rows[position]) {
                is Row.Header -> tv.text = row.title
                is Row.Empty -> tv.text = row.text
                is Row.Sticker -> {
                    tv.text = row.emoji
                    tv.setOnClickListener { pick(row.emoji) }
                }
            }
        }

        override fun getItemCount() = rows.size
    }

    private data class Category(val icon: String, val title: String, val emojis: String)

    /** Width of one emoji cell (screen width / 8). */
    private var emojiCell = 0

    companion object {
        private const val EMOJI_COLUMNS = 8
        private const val SHEET_BG = 0xFF1E1F24.toInt()
        private const val CHIP_BG = 0xFF2C2D34.toInt()
        private const val MUTED = 0xFF9A9AA3.toInt()
        private const val PREFS = "sticker_picker"
        private const val KEY_RECENT = "recent"
        private const val MAX_RECENT = 24

        private val glyphPaint = Paint()
        private fun canDraw(e: String) = try { glyphPaint.hasGlyph(e) } catch (_: Exception) { true }
        private fun list(s: String) = s.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

        fun recents(context: Context): List<String> = try {
            val arr = JSONArray(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_RECENT, "[]"))
            (0 until arr.length()).map { arr.getString(it) }.filter(::canDraw)
        } catch (_: Exception) {
            emptyList()
        }

        fun addRecent(context: Context, emoji: String) {
            val list = (listOf(emoji) + recents(context).filter { it != emoji }).take(MAX_RECENT)
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_RECENT, JSONArray(list).toString()).apply()
        }

        private val CATEGORIES = listOf(
            Category("🕒", "Recent", ""),
            Category("😀", "Smileys & People", "😀 😃 😄 😁 😆 😅 🤣 😂 🙂 🙃 😉 😊 😇 🥰 😍 🤩 😘 😗 😚 😙 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🤫 🤔 🤐 🤨 😐 😑 😶 😏 😒 🙄 😬 😌 😔 😪 🤤 😴 😷 🤒 🤕 🤢 🤮 🥵 🥶 🥴 😵 🤯 🤠 🥳 😎 🤓 🧐 😕 😟 🙁 😮 😯 😲 😳 🥺 😦 😧 😨 😰 😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 🥱 😤 😡 😠 🤬 😈 👿 💀 👻 👽 🤖 💩 🤡 😺 😸 😹 😻 😼 😽 🙀 😿 😾 🙈 🙉 🙊 👋 🤚 ✋ 🖖 👌 🤏 ✌️ 🤞 🤟 🤘 🤙 👈 👉 👆 👇 ☝️ 👍 👎 ✊ 👊 🤛 🤜 👏 🙌 👐 🤲 🤝 🙏 ✍️ 💪 🧠 👀 👁️ 💋 👶 🧒 👦 👧 🧑 👨 👩 🧔 👴 👵 🙋 🙅 🙆 🤷 🤦 🙇 💃 🕺 🏃 🧘"),
            Category("🐶", "Animals & Nature", "🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🐔 🐧 🐦 🐤 🦆 🦅 🦉 🐺 🐗 🐴 🦄 🐝 🐛 🦋 🐌 🐞 🐢 🐍 🦎 🐙 🦑 🦀 🐠 🐟 🐬 🐳 🦈 🐊 🐅 🐆 🦓 🦍 🐘 🦒 🐪 🐄 🐎 🐑 🐐 🦌 🐕 🐈 🐓 🦚 🦜 🕊️ 🐇 🐿️ 🌵 🎄 🌲 🌳 🌴 🌱 🌿 ☘️ 🍀 🍁 🍂 🍃 🍄 🌾 💐 🌷 🌹 🥀 🌺 🌸 🌼 🌻 🌞 🌝 🌛 🌙 🌎 🪐 ⭐ 🌟 ✨ ⚡ 🔥 🌈 ☀️ ⛅ ☁️ 🌧️ ⛈️ ❄️ ☃️ 💨 💧 🌊"),
            Category("🍔", "Food & Drink", "🍏 🍎 🍐 🍊 🍋 🍌 🍉 🍇 🍓 🍈 🍒 🍑 🥭 🍍 🥥 🥝 🍅 🍆 🥑 🥦 🥬 🥒 🌶️ 🌽 🥕 🧄 🧅 🥔 🍠 🥐 🍞 🥖 🧀 🥚 🍳 🥞 🧇 🥓 🍗 🍖 🌭 🍔 🍟 🍕 🥪 🌮 🌯 🥗 🍝 🍜 🍲 🍛 🍣 🍱 🥟 🍤 🍙 🍚 🍘 🍥 🥮 🍢 🍡 🍧 🍨 🍦 🥧 🧁 🍰 🎂 🍮 🍭 🍬 🍫 🍿 🍩 🍪 🥛 ☕ 🍵 🧃 🥤 🍶 🍺 🍻 🥂 🍷 🍹 🧊"),
            Category("⚽", "Activities", "⚽ 🏀 🏈 ⚾ 🎾 🏐 🏉 🎱 🏓 🏸 🏒 🏏 🥅 ⛳ 🏹 🎣 🥊 🥋 🛹 ⛸️ 🎿 🏆 🥇 🥈 🥉 🏅 🎖️ 🎗️ 🎫 🎟️ 🎪 🎭 🎨 🎬 🎤 🎧 🎼 🎹 🥁 🎷 🎺 🎸 🪕 🎻 🎲 ♟️ 🎯 🎳 🎮 🧩 🎉 🎊 🎈 🎁 🎀 🪔 🎆 🎇 🧨"),
            Category("🚗", "Travel & Places", "🚗 🚕 🚙 🚌 🏎️ 🚓 🚑 🚒 🚚 🚜 🛵 🏍️ 🚲 🛴 🚨 🚆 🚇 🚊 ✈️ 🛫 🛬 🚀 🛸 🚁 ⛵ 🚤 🛳️ ⚓ ⛽ 🚦 🗺️ 🗽 🗼 🏰 🏯 🏟️ 🎡 🎢 🎠 ⛲ 🏖️ 🏝️ 🏜️ 🌋 ⛰️ 🏔️ 🗻 🏕️ ⛺ 🏠 🏡 🏢 🏥 🏦 🏨 🏫 🕌 🛕 ⛪ 🕋 🌅 🌄 🌠 🎑 🏙️ 🌃 🌌 🌉"),
            Category("💡", "Objects", "⌚ 📱 💻 ⌨️ 🖥️ 🖨️ 🖱️ 💾 📷 📸 📹 🎥 📞 ☎️ 📺 📻 ⏰ ⏳ 💡 🔦 🕯️ 💸 💵 💰 💳 💎 ⚖️ 🔧 🔨 ⚙️ 🧲 💣 🔪 🛡️ 🔮 📿 💈 🔭 🔬 💊 💉 🩺 🧸 🛒 ✉️ 📦 📝 📌 📍 ✂️ 📚 📖 🔖 🔗 📎 🖊️ ✏️ 🔒 🔑 🗝️ 👓 🕶️ 👔 👕 👖 👗 👙 👠 👟 🧢 👑 💍 💄 🎒"),
            Category("❤️", "Symbols", "❤️ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 ❣️ 💕 💞 💓 💗 💖 💘 💝 💟 ☮️ ✝️ ☪️ 🕉️ ☸️ ✡️ 🔯 ☯️ ♈ ♉ ♊ ♋ ♌ ♍ ♎ ♏ ♐ ♑ ♒ ♓ 🆗 🆒 🆕 🆓 🆘 ⛔ 🚫 ❌ ⭕ ✅ ☑️ ✔️ ❎ ➕ ➖ ➗ ✖️ 💯 💢 ♨️ 💤 💬 💭 🗯️ ♠️ ♣️ ♥️ ♦️ 🔔 🔕 🎵 🎶 ⚠️ 🔞 ♻️ 🔱 ⚜️ 🔰 🌀 ➡️ ⬅️ ⬆️ ⬇️ ↩️ 🔄 🔝 🔜 ‼️ ⁉️ ❓ ❔ ❗ ❕ 💲 ©️ ®️ ™️ 🔴 🟠 🟡 🟢 🔵 🟣 ⚫ ⚪"),
            Category("🏳️", "Flags", "🇮🇳 🏳️ 🏴 🏁 🚩 🏳️‍🌈 🇺🇸 🇬🇧 🇨🇦 🇦🇺 🇳🇿 🇯🇵 🇰🇷 🇨🇳 🇸🇬 🇦🇪 🇸🇦 🇳🇵 🇧🇩 🇱🇰 🇵🇰 🇧🇹 🇲🇻 🇫🇷 🇩🇪 🇮🇹 🇪🇸 🇵🇹 🇳🇱 🇧🇪 🇨🇭 🇸🇪 🇳🇴 🇩🇰 🇫🇮 🇮🇪 🇷🇺 🇺🇦 🇹🇷 🇧🇷 🇦🇷 🇲🇽 🇿🇦 🇪🇬 🇳🇬 🇰🇪")
        )

        /** Search words (English + Hinglish), from the design. */
        private val KEYWORDS = mapOf(
            "😂" to "laugh joy lol haha hasna", "🤣" to "rofl laugh hasi", "😀" to "smile happy khush",
            "😃" to "smile happy", "😄" to "smile", "😁" to "grin smile", "😊" to "blush smile",
            "🥰" to "love hearts pyaar", "😍" to "love heart eyes pyaar", "😘" to "kiss",
            "😎" to "cool sunglasses", "🤔" to "think soch", "😭" to "cry sad rona", "😢" to "cry sad",
            "😡" to "angry gussa", "😴" to "sleep neend", "🥳" to "party birthday", "🙏" to "pray namaste thanks",
            "👍" to "like ok thumbs", "👏" to "clap", "💪" to "strong power", "🔥" to "fire hot aag lit",
            "✨" to "sparkle magic", "💯" to "100 hundred perfect", "❤️" to "heart love dil red",
            "💔" to "broken heart", "🎉" to "party celebrate", "🎂" to "cake birthday", "🐶" to "dog puppy kutta",
            "🐕" to "dog kutta", "🐱" to "cat billi", "🐈" to "cat billi", "🌹" to "rose flower phool",
            "🌸" to "flower phool", "☕" to "tea coffee chai", "🍵" to "tea chai", "🍕" to "pizza",
            "🍔" to "burger", "🏃" to "run running daud", "🧘" to "yoga meditation", "⭐" to "star",
            "🌈" to "rainbow", "🇮🇳" to "india bharat flag", "🪔" to "diya diwali", "👀" to "eyes look",
            "💤" to "sleep", "🎵" to "music song gaana", "🏆" to "trophy win", "⚽" to "football",
            "🏏" to "cricket", "💕" to "heart love", "💖" to "heart love", "🧡" to "heart orange",
            "💛" to "heart yellow", "💚" to "heart green", "💙" to "heart blue", "💜" to "heart purple",
            "🖤" to "heart black", "🤍" to "heart white", "😇" to "angel smile", "🙂" to "smile",
            "😆" to "laugh smile", "😅" to "sweat smile", "🌞" to "sun", "☀️" to "sun", "🌙" to "moon",
            "🎁" to "gift present", "🎈" to "balloon party", "🚀" to "rocket", "💰" to "money paisa"
        )
    }
}
