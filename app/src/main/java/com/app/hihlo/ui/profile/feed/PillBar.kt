package com.app.hihlo.ui.profile.feed

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.app.hihlo.R
import kotlin.math.roundToInt

/**
 * One row of rounded pills over the content of an opened profile item (Ajay 2026-12-26
 * screenshots): the tabs Post / Clips / Repost / Saved on top and the chips All / Posts / Clips /
 * Thoughts at the bottom. The tabs always fill the row exactly, all open ones equally wide, on
 * every screen width; the chips are smaller and stand together in the middle. The selected
 * pill is solid grey (Ajay 2026-12-27, was blue); the grey moves with the swipe
 * ([setSelected]) and a pill can fold into a circle with only its icon ([setOpen]).
 *
 * Sizes measured on his 738px-wide shot of 2026-12-27 (1sdp = 2.46px): tabs 25.6sdp high, 7.5sdp
 * apart (four tabs 4.6sdp). Chips on his shot of 2026-12-28: 22sdp high, 6.1sdp apart.
 */
class PillBar @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : ViewGroup(context, attrs) {

    /**
     * [icon] is drawn as it is (white); [iconSize] = its height in sdp, [iconWidth] = its width
     * for a height of 1 (the cloud is wider). [iconGap] = space before the label in sdp.
     */
    class Item(
        val icon: Int, val label: String, val iconSize: Float,
        val iconWidth: Float = 1f, val iconGap: Float = 3.4f
    )

    private val sdp = resources.getDimension(com.intuit.sdp.R.dimen._1sdp)
    private var pillHeight = (25.6f * sdp).roundToInt()
    private var gap = (7.5f * sdp).roundToInt()
    private var textSize = 11.2f * sdp
    private var small = false
    /** Above and below a chip: it looks smaller, but is as easy to hit as a tab. */
    private var inset = 0f
    private val pills = ArrayList<Pill>()

    var onPillClick: ((Int) -> Unit)? = null

    /** [small] = the chips at the bottom. */
    fun setItems(items: List<Item>, small: Boolean = false) {
        this.small = small
        if (small) {
            textSize = 10.3f * sdp
            gap = (6.1f * sdp).roundToInt()
            pillHeight = (30f * sdp).roundToInt()
            inset = 4f * sdp
        }
        // Four tabs stand closer (his Saved screenshots, 2026-12-27).
        else if (items.size > 3) gap = (4.6f * sdp).roundToInt()
        removeAllViews()
        pills.clear()
        items.forEachIndexed { i, item ->
            val pill = Pill(context, item)
            pill.setOnClickListener { onPillClick?.invoke(i) }
            pills.add(pill)
            addView(pill)
        }
    }

    /** Which pill is selected: 1f = the second one, 1.5f = half way between the second and third. */
    fun setSelected(position: Float) {
        pills.forEachIndexed { i, pill ->
            pill.chosen = (1f - kotlin.math.abs(position - i)).coerceIn(0f, 1f)
            pill.isSelected = position.roundToInt() == i
        }
    }

    /** 1 = icon and label, 0 = a circle with the icon only. */
    fun setOpen(index: Int, open: Float) {
        val pill = pills.getOrNull(index) ?: return
        if (pill.open == open) return
        pill.open = open
        arrangeNow()
    }

    /** Number after the label; null = not known. */
    fun setCount(index: Int, count: String?) {
        val pill = pills.getOrNull(index) ?: return
        if (pill.count == count) return
        pill.count = count
        arrangeNow()
    }

    /**
     * The row itself never changes size, so its pills are placed right here. A requestLayout()
     * would be lost when the pager reports its position while it is being laid out (a jump over
     * two tabs): Post stayed a small circle after a tap on it from Saved (Ajay 2026-12-26).
     */
    private fun arrangeNow() {
        if (width == 0) {
            requestLayout()
            return
        }
        measurePills(width)
        placePills()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(width, pillHeight + paddingTop + paddingBottom)
        measurePills(width)
    }

    private fun measurePills(width: Int) {
        if (pills.isEmpty()) return
        val room = (width - paddingLeft - paddingRight - gap * (pills.size - 1)).toFloat()
        val open = pills.map { it.open }
        val openSum = open.sum()
        val minPad = 5f * sdp
        // Too much text for a narrow screen: everything inside the pills gets a little smaller.
        var scale = 1f
        fun evenPad(): Float {
            val used = pills.indices.sumOf { (pillHeight * (1f - open[it]) + pills[it].contentWidth(scale) * open[it]).toDouble() }
            return if (openSum <= 0f) 0f else (room - used.toFloat()) / (2f * openSum)
        }
        // Tabs: every open one is as wide as the others (Ajay's screenshots). Chips: the same
        // space inside each one.
        val equal = (room - pillHeight * (pills.size - openSum)) / openSum.coerceAtLeast(1f)
        fun padFor(): Float =
            if (!small) (equal - pills.maxOf { it.contentWidth(scale) }) / 2f else evenPad()
        var pad = padFor()
        while (pad < minPad && scale > 0.6f) {
            scale -= 0.04f
            pad = padFor()
        }
        if (small) pad = pad.coerceAtMost(7.5f * sdp)
        pills.forEachIndexed { i, pill ->
            pill.scale = scale
            val full = pill.contentWidth(scale) + 2f * pad
            pill.exactWidth = pillHeight + ((if (small) full else equal) - pillHeight) * open[i]
            pill.measure(
                MeasureSpec.makeMeasureSpec(pill.exactWidth.roundToInt().coerceAtLeast(0), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(pillHeight, MeasureSpec.EXACTLY)
            )
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = placePills()

    private fun placePills() {
        // The chips stand in the middle; the tabs fill the row.
        val used = pills.sumOf { it.exactWidth.toDouble() }.toFloat() + gap * (pills.size - 1)
        var x = paddingLeft + if (small) (width - paddingLeft - paddingRight - used) / 2f else 0f
        for (pill in pills) {
            val left = x.roundToInt()
            pill.layout(left, paddingTop, left + pill.measuredWidth, paddingTop + pillHeight)
            x += pill.exactWidth + gap
        }
    }

    private inner class Pill(context: Context, private val item: Item) : View(context) {
        private val icon: Drawable? = ContextCompat.getDrawable(context, item.icon)?.mutate()
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = ResourcesCompat.getFont(context, R.font.app_font_semibold)
            color = Color.WHITE
        }
        private val number = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = ResourcesCompat.getFont(context, R.font.app_font_medium)
            color = Color.WHITE
        }
        private val iconHeight = item.iconSize * sdp
        private val iconGap = item.iconGap * sdp
        private val dark = Paint(Paint.ANTI_ALIAS_FLAG)
        private val chosenFill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.4f * sdp
            color = 0x24FFFFFF
        }

        var open = 1f
            set(value) {
                field = value
                invalidate()
            }
        var scale = 1f
        var exactWidth = 0f
        var chosen = 0f
            set(value) {
                if (field == value) return
                field = value
                invalidate()
            }
        var count: String? = null
            set(value) {
                field = value
                invalidate()
                contentDescription = if (value == null) item.label else "${item.label} $value"
            }

        init {
            contentDescription = item.label
            isClickable = true
        }

        private fun labelWidth(scale: Float): Float {
            text.textSize = textSize * scale
            return text.measureText(item.label)
        }

        private fun countWidth(scale: Float): Float {
            val n = count ?: return 0f
            number.textSize = textSize * scale
            return number.measureText(" $n")
        }

        fun contentWidth(scale: Float): Float =
            (iconHeight * item.iconWidth + iconGap) * scale + labelWidth(scale) + countWidth(scale)

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            dark.shader = LinearGradient(0f, 0f, 0f, h - 2f * inset, 0xB82F3038.toInt(), 0x99101117.toInt(), Shader.TileMode.CLAMP)
            chosenFill.shader = LinearGradient(0f, 0f, 0f, h - 2f * inset, 0xFF4A4E59.toInt(), 0xFF292C33.toInt(), Shader.TileMode.CLAMP)
        }

        override fun onDraw(canvas: Canvas) {
            canvas.translate(0f, inset)
            val w = width.toFloat()
            val h = height - 2f * inset
            val r = h / 2f
            canvas.drawRoundRect(0f, 0f, w, h, r, r, dark)
            val half = edge.strokeWidth / 2f
            canvas.drawRoundRect(half, half, w - half, h - half, r - half, r - half, edge)
            if (chosen > 0f) {
                chosenFill.alpha = (255 * chosen).roundToInt()
                canvas.drawRoundRect(0f, 0f, w, h, r, r, chosenFill)
            }

            // Folded: the icon in the middle. Open: icon + label (+ count) in the middle.
            val iconH = iconHeight * scale
            val iconW = iconH * item.iconWidth
            val openLeft = (w - contentWidth(scale)) / 2f
            val left = (w - iconW) / 2f * (1f - open) + openLeft * open
            icon?.setBounds(
                left.roundToInt(), ((h - iconH) / 2f).roundToInt(),
                (left + iconW).roundToInt(), ((h + iconH) / 2f).roundToInt()
            )
            icon?.draw(canvas)
            // The label comes in during the second half, when there is room for it.
            val shown = ((open - 0.5f) * 2f).coerceIn(0f, 1f)
            if (shown == 0f) return
            text.textSize = textSize * scale
            val baseline = h / 2f - (text.descent() + text.ascent()) / 2f
            var x = left + iconW + iconGap * scale
            text.color = ColorUtils.setAlphaComponent(Color.WHITE, (255 * shown).roundToInt())
            canvas.drawText(item.label, x, baseline, text)
            val n = count ?: return
            x += text.measureText(item.label)
            number.textSize = textSize * scale
            number.color = ColorUtils.setAlphaComponent(Color.WHITE, ((205 + 50 * chosen) * shown).roundToInt())
            canvas.drawText(" $n", x, baseline, number)
        }
    }
}
