package com.app.hihlo.utils

import android.view.Gravity
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.app.hihlo.R

/**
 * Add Post pages (Ajay 2026-12-18, preview v4 approved): every page of the Post upload
 * (Selection, Trim, Caption writer, Caption) shows the Post icon + "Add a new post",
 * bold, centred in the top row, the same as the Post caption page.
 */
object PostPageTitle {
    const val TEXT = "Add a new post"
    const val STORY_TEXT = "Add a new story"
    const val CLIP_TEXT = "Add a new clip"

    /** Add Clip pages (Ajay 2026-12-18): same look, the Clip icon of the caption page. */
    fun applyClip(title: TextView, centre: Boolean = true) =
        apply(title, centre, CLIP_TEXT, R.drawable.ic_upload_menu_clip)

    /** Add Story pages (Ajay 2026-12-18): same look, Story icon with 6 dots. */
    fun applyStory(title: TextView, centre: Boolean = true) =
        apply(title, centre, STORY_TEXT, R.drawable.ic_story_title_dots)

    fun apply(
        title: TextView,
        centre: Boolean = true,
        text: String = TEXT,
        iconRes: Int = R.drawable.ic_upload_menu_post
    ) {
        val res = title.resources
        title.text = text
        title.typeface = ResourcesCompat.getFont(title.context, R.font.app_font_bold) ?: title.typeface
        ContextCompat.getDrawable(title.context, iconRes)?.mutate()?.let { icon ->
            val size = res.getDimensionPixelSize(com.intuit.sdp.R.dimen._15sdp)
            icon.setBounds(0, 0, size, size)
            title.setCompoundDrawablesRelative(icon, null, null, null)
            title.compoundDrawablePadding = res.getDimensionPixelSize(com.intuit.sdp.R.dimen._7sdp)
        }
        title.gravity = Gravity.CENTER_VERTICAL
        if (!centre) return
        (title.layoutParams as? ConstraintLayout.LayoutParams)?.let { lp ->
            lp.startToEnd = ConstraintLayout.LayoutParams.UNSET
            lp.endToStart = ConstraintLayout.LayoutParams.UNSET
            lp.startToStart = ConstraintLayout.LayoutParams.PARENT_ID
            lp.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
            lp.marginStart = 0
            lp.marginEnd = 0
            title.layoutParams = lp
        }
    }
}
