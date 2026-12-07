package com.app.hihlo.ui.profile.fragment

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.app.hihlo.R

/**
 * Instagram-style Edit profile sub-screen (Name / Username / Bio), in the app theme
 * (Ajay, 2026-12-07). Full screen: X, title, pink round check, an outlined field with
 * the label inside and help text. The check copies the text back to [source] (the field
 * on the Edit profile page, so its watchers, e.g. the username check, still run). X or
 * back with changes asks "Discard changes?" like Instagram.
 */
object ProfileFieldEditor {

    class Spec(
        val title: String,
        val label: String,
        val help: String,
        /** Max length shown as "n/max" (Bio); 0 = no counter. */
        val counterMax: Int = 0,
        val counter: (String) -> Int = { it.length },
        val multiLine: Boolean = false,
        /** Final clean-up of the text before it is copied back (e.g. username "@"). */
        val normalize: (String) -> String = { it }
    )

    fun open(context: Context, source: EditText, spec: Spec) {
        val dialog = Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val root = LayoutInflater.from(context).inflate(R.layout.dialog_profile_field_editor, null)
        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.BLACK))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            statusBarColor = Color.BLACK
            navigationBarColor = Color.BLACK
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }

        val title = root.findViewById<TextView>(R.id.tvFieldTitle)
        val label = root.findViewById<TextView>(R.id.tvFieldLabel)
        val count = root.findViewById<TextView>(R.id.tvFieldCount)
        val help = root.findViewById<TextView>(R.id.tvFieldHelp)
        val field = root.findViewById<EditText>(R.id.etField)

        title.text = spec.title
        label.text = spec.label
        help.text = spec.help
        help.visibility = if (spec.help.isBlank()) View.GONE else View.VISIBLE

        // Same rules as the page field (length limits, allowed characters).
        field.inputType = source.inputType
        field.filters = source.filters
        if (spec.multiLine) {
            field.setSingleLine(false)
            field.minLines = 3
            field.maxLines = 8
            field.gravity = Gravity.TOP or Gravity.START
        } else {
            field.setSingleLine(true)
        }
        val original = source.text?.toString().orEmpty()
        field.setText(original)
        field.setSelection(field.text?.length ?: 0)

        fun updateCount() {
            if (spec.counterMax > 0) {
                count.visibility = View.VISIBLE
                count.text = "${spec.counter(field.text?.toString().orEmpty())}/${spec.counterMax}"
            }
        }
        updateCount()
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, c: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = updateCount()
        })

        fun hideKeyboard() {
            (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.hideSoftInputFromWindow(field.windowToken, 0)
        }

        fun close() {
            hideKeyboard()
            dialog.dismiss()
        }

        fun tryClose() {
            if (field.text?.toString().orEmpty() == original) close()
            else showDiscardDialog(context) { close() }
        }

        root.findViewById<View>(R.id.btnFieldClose).setOnClickListener { tryClose() }
        root.findViewById<View>(R.id.btnFieldSave).setOnClickListener {
            val text = spec.normalize(field.text?.toString().orEmpty())
            if (text != original) {
                source.setText(text)
                source.setSelection(source.text?.length ?: 0)
            }
            close()
        }
        dialog.setOnKeyListener { _, keyCode, event ->
            if (keyCode == android.view.KeyEvent.KEYCODE_BACK &&
                event.action == android.view.KeyEvent.ACTION_UP
            ) {
                tryClose()
                true
            } else keyCode == android.view.KeyEvent.KEYCODE_BACK
        }
        dialog.show()
        field.requestFocus()
        field.postDelayed({
            (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
        }, 150)
    }

    /** Instagram's "Discard changes?" box, in the app's dark card style. */
    fun showDiscardDialog(context: Context, onDiscard: () -> Unit) {
        val d = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val font = { id: Int -> ResourcesCompat.getFont(context, id) }
        val dialog = Dialog(context)
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(22), dp(20), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1F1F24"))
                cornerRadius = 18 * d
            }
        }
        fun text(t: String, sizeSp: Float, color: Int, fontId: Int, top: Int) = TextView(context).apply {
            text = t
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            typeface = font(fontId) ?: Typeface.DEFAULT
            gravity = Gravity.CENTER
            box.addView(this, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(top) })
        }
        text("Discard changes?", 17f, Color.WHITE, R.font.manrope_bold, 0)
        text("If you go back now, you will lose your changes.", 14f, Color.parseColor("#C8C8CC"), R.font.manrope_regular, 6)
        text("Discard changes", 15f, context.getColor(R.color.theme), R.font.manrope_bold, 18).apply {
            minHeight = dp(44)
            setOnClickListener { dialog.dismiss(); onDiscard() }
        }
        text("Keep editing", 15f, Color.WHITE, R.font.manrope_medium, 0).apply {
            minHeight = dp(44)
            setOnClickListener { dialog.dismiss() }
        }
        dialog.setContentView(box)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val w = (context.resources.displayMetrics.widthPixels * 0.78f).toInt()
            setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }
}
