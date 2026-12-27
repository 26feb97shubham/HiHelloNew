package com.app.hihlo.utils

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.NestedScrollView
import com.app.hihlo.R
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlin.math.roundToInt

/**
 * The app-wide "more" (Ajay, 2026-12-08): every place that shortens text shows the story
 * caption chevron (ic_story_caption_chevron). On clips and stories a tap opens this bottom sheet
 * with who posted it and the full caption.
 */
object MoreTextSheet {

    private const val HASHTAG_COLOR = 0xFF8AB4F8.toInt()
    private val HASHTAG = Regex("#[\\p{L}\\p{M}\\p{N}_]+")

    /** Who posted it, for the header. Blank [place] or [time] = not shown. */
    class Person(
        val name: String,
        val photo: String?,
        val verified: Boolean,
        val place: String,
        val time: String,
        val onOpenProfile: (() -> Unit)? = null,
        val onFollow: () -> Unit = {}
    )

    /** The sheet's grey and the strip behind the phone's buttons, from his Clips and Story shots. */
    enum class Look(val sheet: Int, val phoneButtons: Int, val textBottomDp: Float) {
        CLIP(0xFF222328.toInt(), Color.BLACK, 11.5f),
        STORY(0xFF1E1E20.toInt(), 0xFF1E1E20.toInt(), 8.7f)
    }

    class Sheet internal constructor(private val dialog: BottomSheetDialog, private val followPill: View) {
        val isShowing get() = dialog.isShowing
        fun dismiss() = dialog.dismiss()
        fun showFollow(show: Boolean) { followPill.isVisible = show }
    }

    /**
     * Opens the full [text] under its [person] (Ajay, 2026-12-27) in a sheet exactly as tall as
     * the text: one line = small sheet, at most 3/4 of the screen, then the text scrolls inside.
     * [canFollow]: show the Follow pill; it goes away when tapped, like the one on the clip.
     * [onShown] / [onClosed] let a caller pause and resume (stories).
     */
    fun show(
        context: Context,
        person: Person,
        text: CharSequence,
        canFollow: Boolean = false,
        look: Look = Look.CLIP,
        chevron: View? = null,
        onShown: (() -> Unit)? = null,
        onClosed: (() -> Unit)? = null
    ): Sheet? {
        if (context is Activity && (context.isFinishing || context.isDestroyed)) return null
        val dialog = BottomSheetDialog(context, R.style.CaptionSheetDialogTheme)
        val content = LayoutInflater.from(context).inflate(R.layout.sheet_more_text, null)
        val sheet = Sheet(dialog, content.findViewById(R.id.captionSheetFollow))
        bindPerson(content, person, sheet)
        sheet.showFollow(canFollow)
        content.findViewById<TextView>(R.id.tvMoreSheetText).apply {
            this.text = withHashtags(text)
            updatePadding(bottom = (look.textBottomDp * resources.displayMetrics.density).roundToInt())
        }

        val scroll = content.findViewById<MaxHeightScrollView>(R.id.moreSheetScroll)
        val fade = content.findViewById<View>(R.id.moreSheetFade)
        val fadeTop = content.findViewById<View>(R.id.moreSheetFadeTop)
        val grey = ColorStateList.valueOf(look.sheet)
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
        chevron?.rotation = 180f
        dialog.setOnDismissListener {
            chevron?.rotation = 0f
            onClosed?.invoke()
        }
        onShown?.invoke()
        dialog.show()
        SheetChrome.flushToBottom(dialog, look.phoneButtons)
        return sheet
    }

    private fun bindPerson(content: View, person: Person, sheet: Sheet) {
        val photo = content.findViewById<ImageView>(R.id.captionSheetPhoto)
        Glide.with(content.context).load(person.photo)
            .placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder).into(photo)
        content.findViewById<TextView>(R.id.captionSheetName).text = person.name
        content.findViewById<View>(R.id.captionSheetTick).isVisible = person.verified
        val place = content.findViewById<TextView>(R.id.userLocation)
        place.text = person.place
        place.isVisible = person.place.isNotBlank()
        content.findViewById<View>(R.id.locationIcon).isVisible = place.isVisible
        val time = content.findViewById<TextView>(R.id.postTime)
        time.text = person.time
        time.isVisible = person.time.isNotBlank()
        content.findViewById<View>(R.id.timeIcon).isVisible = time.isVisible
        content.findViewById<View>(R.id.locationTimeLayout).isVisible = place.isVisible || time.isVisible

        content.findViewById<View>(R.id.captionSheetFollow).setOnClickListener {
            sheet.showFollow(false)
            person.onFollow()
        }
        person.onOpenProfile?.let { open ->
            val tap = View.OnClickListener {
                sheet.dismiss()
                open()
            }
            photo.setOnClickListener(tap)
            content.findViewById<View>(R.id.captionSheetWho).setOnClickListener(tap)
        }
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
        val ctx = textView.context
        chevron?.isVisible = false
        textView.maxHeight = Int.MAX_VALUE
        textView.isVerticalScrollBarEnabled = false
        textView.movementMethod = null
        textView.setOnTouchListener(null)
        textView.scrollTo(0, 0)
        textView.setPadding(0, 0, 0, 0)
        plainLeftText(textView)
        fun chevronDrawable(): android.graphics.drawable.Drawable? =
            androidx.core.content.ContextCompat.getDrawable(ctx, R.drawable.ic_story_caption_chevron)?.mutate()?.also {
                val size = (textView.textSize * 0.9f).toInt()
                it.setBounds(0, 0, size, size)
            }
        fun withChevron(base: CharSequence, up: Boolean): CharSequence {
            val sb = android.text.SpannableStringBuilder(base).append("\u00A0 ")
            val d = chevronDrawable() ?: return sb
            val start = sb.length - 1
            sb.setSpan(if (up) UpChevronSpan(d) else DownChevronSpan(d), start, sb.length,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            return sb
        }
        fun measure(text: CharSequence, width: Int): Int =
            android.text.StaticLayout.Builder.obtain(text, 0, text.length, textView.paint, width)
                .setLineSpacing(textView.lineSpacingExtra, textView.lineSpacingMultiplier)
                .setIncludePad(textView.includeFontPadding)
                .setBreakStrategy(textView.breakStrategy)
                .setHyphenationFrequency(textView.hyphenationFrequency)
                .build().lineCount
        /** Longest start of the text that still fits in [collapsedLines] with "\u2026 >". */
        fun collapsedText(width: Int): CharSequence? {
            if (measure(fullText, width) <= collapsedLines) return null
            var lo = 0
            var hi = fullText.length
            fun candidate(i: Int): CharSequence {
                var end = i
                while (end > 0 && fullText[end - 1].isWhitespace()) end--
                return withChevron(android.text.SpannableStringBuilder(fullText.subSequence(0, end)).append("\u2026"), false)
            }
            while (lo < hi) {
                val mid = (lo + hi + 1) / 2
                if (measure(candidate(mid), width) <= collapsedLines) lo = mid else hi = mid - 1
            }
            return candidate(lo)
        }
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
                val c = collapsedText(w)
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

    /** Draws [drawable] as it is (the "more" down chevron), centred on the text line. */
    private class DownChevronSpan(private val drawable: android.graphics.drawable.Drawable) :
        android.text.style.ReplacementSpan() {
        override fun getSize(
            paint: android.graphics.Paint, text: CharSequence?, start: Int, end: Int,
            fm: android.graphics.Paint.FontMetricsInt?
        ): Int = drawable.bounds.width()

        override fun draw(
            canvas: android.graphics.Canvas, text: CharSequence?, start: Int, end: Int,
            x: Float, top: Int, y: Int, bottom: Int, paint: android.graphics.Paint
        ) {
            val h = drawable.bounds.height().toFloat()
            val fm = paint.fontMetrics
            val cy = y + (fm.ascent + fm.descent) / 2f
            canvas.save()
            canvas.translate(x, cy - h / 2f)
            drawable.draw(canvas)
            canvas.restore()
        }
    }

    /** Draws [drawable] turned upside down (the "less" chevron), centred on the text line. */
    private class UpChevronSpan(private val drawable: android.graphics.drawable.Drawable) :
        android.text.style.ReplacementSpan() {
        override fun getSize(
            paint: android.graphics.Paint, text: CharSequence?, start: Int, end: Int,
            fm: android.graphics.Paint.FontMetricsInt?
        ): Int = drawable.bounds.width()

        override fun draw(
            canvas: android.graphics.Canvas, text: CharSequence?, start: Int, end: Int,
            x: Float, top: Int, y: Int, bottom: Int, paint: android.graphics.Paint
        ) {
            val w = drawable.bounds.width().toFloat()
            val h = drawable.bounds.height().toFloat()
            val fm = paint.fontMetrics
            val cy = y + (fm.ascent + fm.descent) / 2f
            canvas.save()
            canvas.translate(x, cy - h / 2f)
            canvas.rotate(180f, w / 2f, h / 2f)
            drawable.draw(canvas)
            canvas.restore()
        }
    }
}
