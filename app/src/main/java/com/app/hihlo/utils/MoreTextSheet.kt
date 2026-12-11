package com.app.hihlo.utils

import android.app.Activity
import android.content.Context
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewTreeObserver
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isVisible
import com.app.hihlo.R
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

/**
 * The app-wide "more" (Ajay, 2026-12-08): every place that shortens text shows the story
 * caption chevron (ic_story_caption_chevron in bg_story_caption_toggle), and a tap opens
 * this bottom sheet with the full text and NO grey dim behind it.
 */
object MoreTextSheet {

    /** Opens the full [text]. [onShown] / [onClosed] let a caller pause and resume (stories). */
    fun show(
        context: Context,
        title: String,
        text: CharSequence,
        chevron: View? = null,
        onShown: (() -> Unit)? = null,
        onClosed: (() -> Unit)? = null
    ): BottomSheetDialog? {
        if (context is Activity && (context.isFinishing || context.isDestroyed)) return null
        val sheet = BottomSheetDialog(context)
        val content = LayoutInflater.from(context).inflate(R.layout.sheet_more_text, null)
        content.findViewById<TextView>(R.id.tvMoreSheetTitle).text = title
        content.findViewById<TextView>(R.id.tvMoreSheetText).text = text
        // A long text scrolls inside the sheet; the sheet never passes 60% of the screen.
        val maxScroll = (context.resources.displayMetrics.heightPixels * 0.6f).toInt()
        val scroll = content.findViewById<View>(R.id.moreSheetScroll)
        scroll.viewTreeObserver.addOnGlobalLayoutListener(object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                scroll.viewTreeObserver.removeOnGlobalLayoutListener(this)
                if (scroll.height > maxScroll) {
                    scroll.layoutParams = scroll.layoutParams.apply { height = maxScroll }
                }
            }
        })
        sheet.setContentView(content)
        (content.parent as? View)?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        chevron?.rotation = 180f
        sheet.setOnShowListener {
            sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
            sheet.behavior.skipCollapsed = true
        }
        sheet.setOnDismissListener {
            chevron?.rotation = 0f
            onClosed?.invoke()
        }
        onShown?.invoke()
        sheet.show()
        SheetChrome.clean(sheet, 0xFF1E1E20.toInt())
        return sheet
    }

    /**
     * Shows [chevron] only while [textView] is cut (ellipsized at its maxLines), and makes it
     * open the full text. Call after setting the text.
     */
    fun bindChevron(textView: TextView, chevron: View, title: String, fullText: CharSequence?) {
        chevron.isVisible = false
        if (fullText.isNullOrBlank()) return
        textView.ellipsize = TextUtils.TruncateAt.END
        textView.post {
            val layout = textView.layout ?: return@post
            val last = layout.lineCount - 1
            val cut = last >= 0 && (layout.getEllipsisCount(last) > 0 || layout.lineCount > textView.maxLines)
            chevron.isVisible = cut
        }
        chevron.setOnClickListener { show(textView.context, title, fullText, chevron) }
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
     * Instagram-style inline caption (Ajay 2026-12-11): left aligned, full width, NOT
     * justified. Collapsed: [collapsedLines] lines + the chevron [chevron] at the line end.
     * Open: the whole text, and an up chevron drawn INLINE right after the last word
     * (no gap, no extra row). Tap the text or the chevron to toggle.
     */
    fun bindInlineCaption(
        textView: TextView,
        chevron: View,
        fullText: CharSequence,
        collapsedLines: Int,
        startExpanded: Boolean = false,
        onToggle: ((Boolean) -> Unit)? = null
    ) {
        var expanded = startExpanded
        val ctx = textView.context
        fun apply() {
            if (expanded) {
                val d = androidx.core.content.ContextCompat.getDrawable(ctx, R.drawable.ic_story_caption_chevron)?.mutate()
                val sb = android.text.SpannableStringBuilder(fullText).append("\u00A0 ")
                if (d != null) {
                    val size = (textView.textSize * 0.9f).toInt()
                    d.setBounds(0, 0, size, size)
                    val start = sb.length - 1
                    sb.setSpan(UpChevronSpan(d), start, sb.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                textView.maxLines = Int.MAX_VALUE
                textView.ellipsize = null
                textView.text = sb
                textView.setPadding(0, 0, 0, 0)
                chevron.isVisible = false
            } else {
                textView.text = fullText
                textView.maxLines = collapsedLines
                textView.ellipsize = TextUtils.TruncateAt.END
                chevron.rotation = 0f
                chevron.isVisible = false
                textView.setPadding(0, 0, (32 * ctx.resources.displayMetrics.density).toInt(), 0)
                textView.post {
                    if (expanded) return@post
                    val layout = textView.layout ?: return@post
                    val last = layout.lineCount - 1
                    val cut = last >= 0 &&
                        (layout.getEllipsisCount(last) > 0 || layout.lineCount > collapsedLines)
                    chevron.isVisible = cut
                    if (!cut) textView.setPadding(0, 0, 0, 0)
                }
            }
        }
        apply()
        val toggle = View.OnClickListener {
            if (!expanded && !chevron.isVisible) return@OnClickListener
            expanded = !expanded
            apply()
            onToggle?.invoke(expanded)
        }
        chevron.setOnClickListener(toggle)
        textView.setOnClickListener(toggle)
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
