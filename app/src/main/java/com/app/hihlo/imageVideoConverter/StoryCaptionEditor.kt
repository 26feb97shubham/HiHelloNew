package com.app.hihlo.imageVideoConverter

import com.app.hihlo.utils.uiDensity
import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import com.app.hihlo.R
import com.google.android.material.bottomsheet.BottomSheetDialog

/**
 * Full-screen caption editor for the New Story caption page (client design):
 * back, "New Story", pink check, Caption + count pill, a big caption box with
 * emoji / @ / # buttons, keyboard open. Check hands the text back; back
 * discards the changes.
 */
object StoryCaptionEditor {

    const val MAX_CAPTION_LENGTH = 500
    private val PAGE_GREY = 0xFF1C1C1C.toInt()

    /** What to do right after the editor opens (from the caption page's tool buttons). */
    enum class StartAction { NONE, EMOJI, MENTION, HASHTAG }

    fun countText(length: Int) = "$length / $MAX_CAPTION_LENGTH"

    fun open(
        activity: Activity,
        title: String,
        initialText: String,
        startAction: StartAction = StartAction.NONE,
        /** Other pages reuse this editor (Contact Us message, Ajay 2026-12-17): label + hint, no @ / #. */
        label: String? = null,
        hint: String? = null,
        showMentionTags: Boolean = true,
        /**
         * Non-null (Contact Us, Rate & Review; Ajay 2026-12-17): a bottom button with this label
         * puts the text back in the box; the check then ONLY hides the keyboard.
         */
        submitLabel: String? = null,
        /** Upload caption writer (Post / Clip / Story, Ajay 2026-12-18): grey page like the caption page. */
        greyPage: Boolean = false,
        onDone: (String) -> Unit
    ): Dialog {
        val view = LayoutInflater.from(activity).inflate(R.layout.pop_up_story_caption_editor, null)
        val dialog = Dialog(activity, R.style.FullWidthDialog2).apply { setContentView(view) }
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawableResource(android.R.color.black)
            addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
            val pageColor = if (greyPage) PAGE_GREY else Color.BLACK
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(pageColor))
            statusBarColor = pageColor
            navigationBarColor = pageColor
            if (greyPage && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                isNavigationBarContrastEnforced = false
            }
            setDimAmount(0f)
            setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
            )
        }

        val tvTitle = view.findViewById<TextView>(R.id.tvTitle)
        val tvCount = view.findViewById<TextView>(R.id.tvCaptionCount)
        val etCaption = view.findViewById<EditText>(R.id.etCaption)
        val root = view.findViewById<View>(R.id.editorRoot)
        if (greyPage) {
            root.setBackgroundColor(PAGE_GREY)
            view.setBackgroundColor(PAGE_GREY)
        }

        tvTitle.text = title
        // Add Post (Ajay 2026-12-18): Post icon + title, centred, like the caption page.
        if (title == com.app.hihlo.utils.PostPageTitle.TEXT && greyPage) {
            com.app.hihlo.utils.PostPageTitle.apply(tvTitle)
        }
        if (title == com.app.hihlo.utils.PostPageTitle.STORY_TEXT && greyPage) {
            com.app.hihlo.utils.PostPageTitle.applyStory(tvTitle)
        }
        if (title == com.app.hihlo.utils.PostPageTitle.CLIP_TEXT && greyPage) {
            com.app.hihlo.utils.PostPageTitle.applyClip(tvTitle)
        }
        label?.let { view.findViewById<TextView>(R.id.tvCaptionLabel).text = it }
        hint?.let { etCaption.hint = it }
        if (!showMentionTags) {
            view.findViewById<View>(R.id.btnCaptionMention).visibility = View.GONE
            view.findViewById<View>(R.id.btnCaptionHash).visibility = View.GONE
        }
        etCaption.setText(initialText.take(MAX_CAPTION_LENGTH))
        etCaption.setSelection(etCaption.text.length)
        tvCount.text = countText(etCaption.text.length)
        etCaption.doAfterTextChanged { tvCount.text = countText(it?.length ?: 0) }

        // Keep the box above the keyboard (the dialog draws behind the bars on some devices).
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.setPadding(0, bars.top, 0, maxOf(bars.bottom, ime.bottom))
            insets
        }

        fun close(save: Boolean) {
            hideKeyboard(activity, etCaption)
            if (save) onDone(etCaption.text?.toString()?.trim().orEmpty())
            dialog.dismiss()
        }

        view.findViewById<View>(R.id.ivBack).setOnClickListener { close(save = false) }
        val submit = view.findViewById<TextView>(R.id.btnEditorSubmit)
        if (submitLabel != null) {
            submit.text = submitLabel
            submit.visibility = View.VISIBLE
            submit.setOnClickListener { close(save = true) }
            view.findViewById<View>(R.id.btnCaptionDone).setOnClickListener {
                hideKeyboard(activity, etCaption)
                etCaption.clearFocus()
            }
            // Tap the box again = keyboard back.
            etCaption.setOnClickListener { showKeyboard(activity, etCaption) }
        } else {
            view.findViewById<View>(R.id.btnCaptionDone).setOnClickListener { close(save = true) }
        }
        dialog.setOnCancelListener { hideKeyboard(activity, etCaption) }

        view.findViewById<View>(R.id.btnCaptionEmoji).setOnClickListener { showEmojiSheet(activity, etCaption) }
        view.findViewById<View>(R.id.btnCaptionMention).setOnClickListener { insertToken(etCaption, "@") }
        view.findViewById<View>(R.id.btnCaptionHash).setOnClickListener { insertToken(etCaption, "#") }

        dialog.setOnShowListener {
            etCaption.requestFocus()
            etCaption.post {
                showKeyboard(activity, etCaption)
                when (startAction) {
                    StartAction.EMOJI -> showEmojiSheet(activity, etCaption)
                    StartAction.MENTION -> insertToken(etCaption, "@")
                    StartAction.HASHTAG -> insertToken(etCaption, "#")
                    StartAction.NONE -> Unit
                }
            }
        }
        dialog.show()
        return dialog
    }

    /** Inserts "@" / "#" at the cursor, with a space before it when needed. */
    private fun insertToken(et: EditText, token: String) {
        val text = et.text ?: return
        val start = et.selectionStart.coerceAtLeast(0)
        val end = et.selectionEnd.coerceAtLeast(start)
        val needsSpace = start > 0 && !text[start - 1].isWhitespace()
        val insert = if (needsSpace) " $token" else token
        if (text.length - (end - start) + insert.length > MAX_CAPTION_LENGTH) return
        text.replace(start, end, insert)
        et.requestFocus()
    }

    private fun insertText(et: EditText, value: String) {
        val text = et.text ?: return
        val start = et.selectionStart.coerceAtLeast(0)
        val end = et.selectionEnd.coerceAtLeast(start)
        if (text.length - (end - start) + value.length > MAX_CAPTION_LENGTH) return
        text.replace(start, end, value)
    }

    private fun showEmojiSheet(activity: Activity, et: EditText) {
        val sheet = BottomSheetDialog(activity)
        // Ajay 2026-12-14: sheet colour runs down behind the phone's nav buttons (no gap).
        com.app.hihlo.utils.SheetChrome.flushToBottom(sheet)
        val density = activity.resources.displayMetrics.uiDensity
        val pad = (10 * density).toInt()
        val grid = GridLayout(activity).apply {
            columnCount = 8
            setPadding(pad, (16 * density).toInt(), pad, (24 * density).toInt())
        }
        val cell = (activity.resources.displayMetrics.widthPixels - 2 * pad) / 8
        EMOJIS.forEach { emoji ->
            grid.addView(TextView(activity).apply {
                text = emoji
                textSize = 26f
                gravity = Gravity.CENTER
                setBackgroundResource(android.R.drawable.list_selector_background)
                setOnClickListener { insertText(et, emoji) }
            }, GridLayout.LayoutParams().apply {
                width = cell
                height = cell
            })
        }
        val scroll = ScrollView(activity).apply {
            setBackgroundResource(R.drawable.bg_story_more_sheet)
            addView(grid)
        }
        sheet.setContentView(scroll)
        (scroll.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        sheet.setOnDismissListener {
            et.requestFocus()
            showKeyboard(activity, et)
        }
        hideKeyboard(activity, et)
        sheet.show()
    }

    private fun showKeyboard(activity: Activity, et: EditText) {
        et.requestFocus()
        val imm = activity.getSystemService(Activity.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(et, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideKeyboard(activity: Activity, et: EditText) {
        val imm = activity.getSystemService(Activity.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(et.windowToken, 0)
    }

    private val EMOJIS = listOf(
        "😀", "😃", "😄", "😁", "😆", "😅", "🤣", "😂",
        "🙂", "😉", "😊", "😇", "🥰", "😍", "🤩", "😘",
        "😋", "😜", "🤪", "😎", "🤓", "🥳", "😏", "😒",
        "😔", "😢", "😭", "😤", "😡", "🤯", "😱", "🤔",
        "🤗", "🤭", "😴", "🙄", "😬", "🥺", "😳", "😈",
        "👍", "👏", "🙌", "🙏", "💪", "✌️", "🤞", "👌",
        "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "💖",
        "🔥", "✨", "🎉", "🎊", "🎁", "🎂", "🌹", "🌸",
        "⭐", "🌟", "💯", "🎵", "📸", "☀️", "🌙", "🌈"
    )
}
