package com.app.hihlo.imageVideoConverter

import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.app.hihlo.R
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Shared look of the Story / Clip / Post caption pages (Ajay 2026-12-18), so the three
 * pages stay the same: title icon, length pill, Edit cover pill, no side gap.
 */
object CaptionPageStyle {

    enum class Kind { STORY, CLIP, POST }

    /** Icon before "Add a new ...". Post: sized from the title's font (same height as its capitals). */
    fun titleIcon(title: TextView, kind: Kind) {
        val res = title.resources
        fun sdp(id: Int) = res.getDimensionPixelSize(id)
        val (iconRes, size) = when (kind) {
            Kind.STORY -> R.drawable.ic_caption_title_story to sdp(com.intuit.sdp.R.dimen._15sdp)
            // Ajay: Clip icon a little bigger.
            Kind.CLIP -> R.drawable.ic_caption_title_clip to sdp(com.intuit.sdp.R.dimen._17sdp)
            // The frame fills 15/24 of the icon; Roboto capitals are 0.71 em, so an icon
            // 1.14 em tall makes the frame exactly as tall as the title's capitals, on every
            // screen and font size (Ajay: "text ke font ke hisaab se adjust karo").
            Kind.POST -> R.drawable.ic_caption_title_post to (title.textSize * 1.14f).roundToInt()
        }
        val icon: Drawable = ContextCompat.getDrawable(title.context, iconRes)?.mutate() ?: return
        // Ajay 2026-12-18: icon centred on the title's letters. TextView centres a side icon on
        // the whole line box (font padding, accents, descenders), which sits off the visible
        // capitals; move it by the difference, measured from this font, on every phone.
        val paint = title.paint
        val fm = paint.fontMetrics
        val caps = android.graphics.Rect().also { paint.getTextBounds("H", 0, 1, it) }
        val lineCenter = if (title.includeFontPadding) (fm.top + fm.bottom) / 2f else (fm.ascent + fm.descent) / 2f
        val capCenter = caps.exactCenterY() // negative: above the baseline
        val dy = (capCenter - lineCenter).roundToInt()
        icon.setBounds(0, dy, size, size + dy)
        title.setCompoundDrawablesRelative(icon, null, null, null)
        title.compoundDrawablePadding = sdp(com.intuit.sdp.R.dimen._7sdp)
        title.gravity = android.view.Gravity.CENTER_VERTICAL
    }

    /** Length pill: 40% smaller than before (14.5sp -> 8.7sp) and a little higher in the card. */
    fun durationPill(pill: TextView) {
        val res = pill.resources
        fun sdp(id: Int) = res.getDimensionPixelSize(id)
        pill.setBackgroundResource(R.drawable.bg_caption_duration_pill_small)
        pill.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0)
        pill.textSize = 14.5f * 0.6f
        pill.setPadding(sdp(com.intuit.sdp.R.dimen._5sdp), sdp(com.intuit.sdp.R.dimen._2sdp),
            sdp(com.intuit.sdp.R.dimen._5sdp), sdp(com.intuit.sdp.R.dimen._2sdp))
        (pill.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            lp.topMargin = sdp(com.intuit.sdp.R.dimen._4sdp)
            lp.marginEnd = sdp(com.intuit.sdp.R.dimen._5sdp)
            pill.layoutParams = lp
        }
    }

    /** "Edit cover" pill 20% smaller: text, icon and padding. */
    fun editCoverPill(btn: View) {
        val tv = btn as? TextView ?: return
        if (tv.getTag(R.id.tag_caption_cover_small) == true) return
        tv.setTag(R.id.tag_caption_cover_small, true)
        tv.textSize = 14f * 0.8f
        tv.setPadding((tv.paddingLeft * 0.8f).roundToInt(), (tv.paddingTop * 0.8f).roundToInt(),
            (tv.paddingRight * 0.8f).roundToInt(), (tv.paddingBottom * 0.8f).roundToInt())
        tv.compoundDrawablePadding = (tv.compoundDrawablePadding * 0.8f).roundToInt()
        val ds = tv.compoundDrawablesRelative
        ds[0]?.let { d ->
            val w = (d.intrinsicWidth * 0.8f).roundToInt()
            val h = (d.intrinsicHeight * 0.8f).roundToInt()
            d.setBounds(0, 0, w, h)
            tv.setCompoundDrawablesRelative(d, ds[1], ds[2], ds[3])
        }
    }

    /**
     * No side gap (Ajay 2026-12-18): when the picture is (almost) the card's shape, stretch it
     * to the card's exact edges; the <4% difference was a thin dark line at both sides.
     * A clearly different shape (16:9 in a 9:16 card) keeps fitCenter, so nothing is cut.
     */
    fun fillWhenClose(iv: ImageView) {
        val d = iv.drawable ?: return
        val vw = iv.width; val vh = iv.height
        val dw = d.intrinsicWidth; val dh = d.intrinsicHeight
        if (vw <= 0 || vh <= 0 || dw <= 0 || dh <= 0) return
        val diff = abs((dw.toFloat() / dh) / (vw.toFloat() / vh) - 1f)
        iv.scaleType = if (diff < 0.04f) ImageView.ScaleType.FIT_XY else ImageView.ScaleType.FIT_CENTER
    }
}
