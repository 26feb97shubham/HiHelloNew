package com.app.hihlo.utils

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.ReplacementSpan
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.NestedScrollView
import com.app.hihlo.R
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import java.text.BreakIterator
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * The app-wide "more" (Ajay, 2026-12-08): every place that shortens text shows the story
 * caption chevron. On clips and stories a tap opens this bottom sheet
 * with who posted it and the full caption.
 */
object MoreTextSheet {

    private const val HASHTAG_COLOR = 0xFF8AB4F8.toInt()
    private const val SHEET_COLOR = 0xFF1B1C20.toInt()
    private val HASHTAG = Regex("#[\\p{L}\\p{M}\\p{N}_]+")

    /** Who posted it, for the header. [createdAt] as the server sends it. */
    class Person(
        val name: String,
        val photo: String?,
        val verified: Boolean,
        val createdAt: String?,
        val onOpenProfile: (() -> Unit)? = null,
        /** Pill tapped; true = it said Following. */
        val onFollow: (Boolean) -> Unit = {}
    )

    /** The same grey on Clips and Story (Ajay 2026-12-28); only the strip behind the phone's buttons differs. */
    enum class Look(val phoneButtons: Int, val textBottomDp: Float) {
        CLIP(Color.BLACK, 11.5f),
        STORY(SHEET_COLOR, 8.7f)
    }

    class Sheet internal constructor(private val dialog: BottomSheetDialog, private val owner: OwnerHeaderView) {
        val isShowing get() = dialog.isShowing
        fun dismiss() = dialog.dismiss()
        fun showFollowing(following: Boolean) = owner.showFollowing(following)
    }

    /**
     * Opens the full [text] under its [person] (Ajay, 2026-12-27) in a sheet exactly as tall as
     * the text: one line = small sheet, at most 3/4 of the screen, then the text scrolls inside.
     * [follow]: Follow, Following, none (own post) or not known yet, see [Sheet.showFollowing].
     * [onShown] / [onClosed] let a caller pause and resume (stories).
     */
    fun show(
        context: Context,
        person: Person,
        text: CharSequence,
        follow: OwnerHeaderView.Pill = OwnerHeaderView.Pill.NONE,
        look: Look = Look.CLIP,
        onShown: (() -> Unit)? = null,
        onClosed: (() -> Unit)? = null
    ): Sheet? {
        if (context is Activity && (context.isFinishing || context.isDestroyed)) return null
        val dialog = BottomSheetDialog(context, R.style.CaptionSheetDialogTheme)
        val content = LayoutInflater.from(context).inflate(R.layout.sheet_more_text, null)
        val owner = content.findViewById<OwnerHeaderView>(R.id.captionSheetOwner)
        val sheet = Sheet(dialog, owner)
        owner.show(person.name, person.photo, person.verified, person.createdAt)
        owner.showPill(follow)
        owner.onFollow(person.onFollow)
        person.onOpenProfile?.let { open ->
            owner.onOpenProfile {
                sheet.dismiss()
                open()
            }
        }
        content.findViewById<TextView>(R.id.tvMoreSheetText).apply {
            this.text = withHashtags(text)
            updatePadding(bottom = (look.textBottomDp * resources.displayMetrics.density).roundToInt())
        }

        val scroll = content.findViewById<MaxHeightScrollView>(R.id.moreSheetScroll)
        val fade = content.findViewById<View>(R.id.moreSheetFade)
        val fadeTop = content.findViewById<View>(R.id.moreSheetFadeTop)
        val grey = ColorStateList.valueOf(SHEET_COLOR)
        fade.backgroundTintList = grey
        fadeTop.backgroundTintList = grey
        scroll.maxHeight = maxTextHeight(context, content.findViewById(R.id.moreSheetHeader))
        fun updateFade() {
            fade.isVisible = scroll.canScrollVertically(1)
            fadeTop.isVisible = scroll.canScrollVertically(-1)
        }
        scroll.setOnScrollChangeListener(NestedScrollView.OnScrollChangeListener { _, _, _, _, _ -> updateFade() })
        scroll.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> scroll.post { updateFade() } }

        dialog.setContentView(content)
        dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.backgroundTintList = grey
        dialog.behavior.skipCollapsed = true
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.setOnDismissListener { onClosed?.invoke() }
        onShown?.invoke()
        dialog.show()
        SheetChrome.flushToBottom(dialog, look.phoneButtons)
        return sheet
    }

    /** What is left for the text when the whole box, phone buttons included, is 3/4 of the screen. */
    private fun maxTextHeight(context: Context, header: View): Int {
        val dm = context.resources.displayMetrics
        val page = (context as? Activity)?.window?.decorView
        val screen = page?.height?.takeIf { it > 0 } ?: dm.heightPixels
        val nav = page?.let { ViewCompat.getRootWindowInsets(it) }
            ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        header.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        return (screen * 3 / 4 - nav - header.measuredHeight).coerceAtLeast(0)
    }

    private fun withHashtags(text: CharSequence): CharSequence {
        val out = SpannableString(text)
        HASHTAG.findAll(text).forEach {
            out.setSpan(ForegroundColorSpan(HASHTAG_COLOR), it.range.first, it.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return out
    }

    /**
     * Inline "more" (Ajay, 2026-12-08: Home feed captions and the profile bio): the chevron
     * opens the rest of the text right there, below the first lines, and closes it again.
     * [collapsedLines] lines when closed; the chevron shows only when the text is cut (or
     * while open). [startExpanded] / [onToggle] let a list remember open captions.
     */
    fun bindInline(
        textView: TextView,
        chevron: View,
        collapsedLines: Int,
        startExpanded: Boolean = false,
        onToggle: ((Boolean) -> Unit)? = null
    ) {
        var expanded = startExpanded
        fun apply() {
            textView.maxLines = if (expanded) Int.MAX_VALUE else collapsedLines
            textView.ellipsize = if (expanded) null else TextUtils.TruncateAt.END
            chevron.rotation = if (expanded) 180f else 0f
            chevron.contentDescription = if (expanded) "Show less" else "Show more"
        }
        apply()
        chevron.isVisible = expanded
        textView.post {
            if (expanded) return@post
            val layout = textView.layout ?: return@post
            val last = layout.lineCount - 1
            chevron.isVisible = last >= 0 &&
                (layout.getEllipsisCount(last) > 0 || layout.lineCount > collapsedLines)
        }
        val toggle = View.OnClickListener {
            if (!chevron.isVisible) return@OnClickListener
            expanded = !expanded
            apply()
            onToggle?.invoke(expanded)
        }
        chevron.setOnClickListener(toggle)
        textView.setOnClickListener(toggle)
    }

    /**
     * Instagram-style inline caption (Ajay 2026-12-11/12): plain LEFT aligned (never
     * justified), full card width, greedy line breaks so each line holds as many words as
     * fit, no hyphens. Collapsed: [collapsedLines] lines ending "\u2026" + the down chevron
     * drawn INLINE right after it (no reserved end padding, no gap). Open: the whole text
     * and the up chevron INLINE right after the last word. Tap the text to toggle.
     * [chevron] (the old separate button) stays hidden.
     */
    fun bindInlineCaption(
        textView: TextView,
        chevron: View,
        fullText: CharSequence,
        collapsedLines: Int,
        startExpanded: Boolean = false,
        onToggle: ((Boolean) -> Unit)? = null
    ) = bindInlineThought(textView, chevron, fullText, collapsedLines, startExpanded, onToggle)

    /** Left aligned, never justified, as many words per line as fit (Ajay 2026-12-12). */
    private fun plainLeftText(textView: TextView) {
        textView.gravity = android.view.Gravity.START or android.view.Gravity.TOP
        textView.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        textView.breakStrategy = android.text.Layout.BREAK_STRATEGY_SIMPLE
        textView.hyphenationFrequency = android.text.Layout.HYPHENATION_FREQUENCY_NONE
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            textView.justificationMode = android.text.Layout.JUSTIFICATION_MODE_NONE
        }
    }

    /**
     * Thought posts (Ajay 2026-12-12): at most [collapsedLines] lines. Longer text ends with
     * "\u2026" and the down chevron drawn INLINE right after the ellipsis. Tap the text (or the
     * chevron) = the same inline open as captions: whole text, up chevron right after the last
     * word; tap again closes. No inner scroll, no max height. [chevron] (the old separate
     * button) is kept hidden.
     */
    fun bindInlineThought(
        textView: TextView,
        chevron: View?,
        fullText: CharSequence,
        collapsedLines: Int,
        startExpanded: Boolean = false,
        onToggle: ((Boolean) -> Unit)? = null
    ) {
        var expanded = startExpanded
        var cut = false
        chevron?.isVisible = false
        textView.maxHeight = Int.MAX_VALUE
        textView.isVerticalScrollBarEnabled = false
        textView.movementMethod = null
        textView.setOnTouchListener(null)
        textView.scrollTo(0, 0)
        textView.setPadding(0, 0, 0, 0)
        plainLeftText(textView)
        fun apply() {
            textView.ellipsize = null
            if (expanded) {
                textView.maxLines = Int.MAX_VALUE
                textView.text = withChevron(fullText, true)
                return
            }
            // Until measured: plain 3 lines (no jump in the list), then the real cut.
            textView.maxLines = collapsedLines
            textView.text = fullText
            textView.post {
                if (expanded) return@post
                val w = textView.width - textView.compoundPaddingLeft - textView.compoundPaddingRight
                if (w <= 0) return@post
                val c = cutWithMore(textView, fullText, collapsedLines, w)
                cut = c != null
                if (c != null) textView.text = c
            }
        }
        apply()
        textView.setOnClickListener {
            if (!expanded && !cut) return@setOnClickListener
            expanded = !expanded
            apply()
            onToggle?.invoke(expanded)
        }
        chevron?.setOnClickListener(null)
    }

    /**
     * One line that ends "\u2026" + the down chevron when [fullText] does not fit (Clips, Story). The
     * tap belongs to the caller. [width]: room for the text when the view is not laid out yet.
     * [onCut]: whether the chevron shows. Without it there is nothing more to open.
     */
    fun showOneLine(textView: TextView, fullText: CharSequence, width: Int = 0, onCut: (Boolean) -> Unit = {}) {
        textView.maxLines = 1
        textView.contentDescription = fullText
        fun cut(room: Int) {
            val short = cutWithMore(textView, fullText, 1, room)
            textView.ellipsize = if (short == null) TextUtils.TruncateAt.END else null
            textView.text = short ?: fullText
            onCut(short != null)
        }
        val room = if (width > 0) width else textView.width
        if (room > 0) {
            cut(room)
        } else {
            textView.ellipsize = TextUtils.TruncateAt.END
            textView.text = fullText
            onCut(false)
        }
        // Again once laid out: a recycled row can have had another width.
        textView.post {
            if (textView.width > 0 && textView.width != room && textView.contentDescription == fullText) cut(textView.width)
        }
    }

    private fun withChevron(base: CharSequence, up: Boolean): CharSequence =
        SpannableStringBuilder(base).append("\u00A0").apply {
            setSpan(ChevronSpan(up), length - 1, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

    /** Longest start of [fullText] that fits in [lines] with "\u2026" and the chevron; null = all of it fits. */
    private fun cutWithMore(textView: TextView, fullText: CharSequence, lines: Int, width: Int): CharSequence? {
        fun lineCount(text: CharSequence): Int =
            StaticLayout.Builder.obtain(text, 0, text.length, textView.paint, width)
                .setLineSpacing(textView.lineSpacingExtra, textView.lineSpacingMultiplier)
                .setIncludePad(textView.includeFontPadding)
                .setBreakStrategy(textView.breakStrategy)
                .setHyphenationFrequency(textView.hyphenationFrequency)
                .build().lineCount
        if (lineCount(fullText) <= lines) return null
        // Never cut in the middle of an emoji.
        val letters = BreakIterator.getCharacterInstance().apply { setText(fullText.toString()) }
        fun candidate(i: Int): CharSequence {
            var end = if (i == fullText.length || letters.isBoundary(i)) i else letters.preceding(i)
            while (end > 0 && fullText[end - 1].isWhitespace()) end--
            return withChevron(SpannableStringBuilder(fullText.subSequence(0, end)).append("\u2026"), false)
        }
        var lo = 0
        var hi = fullText.length
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (lineCount(candidate(mid)) <= lines) lo = mid else hi = mid - 1
        }
        return candidate(lo)
    }

    /**
     * The "more" chevron as a letter of the caption (Ajay 2026-12-28, two screenshots): sized,
     * coloured and shadowed like the text around it, standing on its line. [up] = "less".
     */
    private class ChevronSpan(private val up: Boolean) : ReplacementSpan() {
        override fun getSize(
            paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?
        ): Int = ceil(paint.textSize * (GAP + 2 * HALF_WIDTH + STROKE)).toInt()

        override fun draw(
            canvas: Canvas, text: CharSequence?, start: Int, end: Int,
            x: Float, top: Int, y: Int, bottom: Int, paint: Paint
        ) {
            val em = paint.textSize
            val line = Paint(paint).apply {
                style = Paint.Style.STROKE
                strokeWidth = em * STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                isAntiAlias = true
            }
            val left = x + em * (GAP + STROKE / 2)
            val low = y - em * ABOVE_BASELINE
            val high = low - em * HEIGHT
            val ends = if (up) low else high
            val tip = if (up) high else low
            canvas.drawPath(Path().apply {
                moveTo(left, ends)
                lineTo(left + em * HALF_WIDTH, tip)
                lineTo(left + em * 2 * HALF_WIDTH, ends)
            }, line)
        }

        /** Shares of the text size, measured on his screenshots. */
        private companion object {
            const val GAP = 0.1f
            const val HALF_WIDTH = 0.348f
            const val HEIGHT = 0.384f
            const val STROKE = 0.083f
            const val ABOVE_BASELINE = 0.07f
        }
    }
}
