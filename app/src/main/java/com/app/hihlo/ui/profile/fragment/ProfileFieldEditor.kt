package com.app.hihlo.ui.profile.fragment

import com.app.hihlo.utils.uiDensity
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
    ) {
        /**
         * Username page only (Ajay, 2026-12-08, reference design): "@" prefix, rules and a
         * live availability check. Called with the name (no "@"); answer with the API's
         * usernameAvailable (1 = free, 2/3 = taken) or null when the check failed.
         */
        var usernameCheck: ((String, (Int?) -> Unit) -> Unit)? = null

        /**
         * Account Settings only (Ajay, 2026-12-17). When set, the page saves on its own: the
         * pink check only hides the keyboard (and closes an open list), and the bottom Save
         * calls this with the new value. Call done(null) when the update profile API worked
         * (the page closes) or done(message) to keep the page open with the message in red.
         * Null (Edit profile) = the old behaviour, untouched: the value goes back to [open]'s
         * source field and nothing is sent.
         */
        var onSubmit: ((String, (String?) -> Unit) -> Unit)? = null

        /** Read-only page (Account Settings: Gender, Email): grey value + lock, no Save. */
        var locked: Boolean = false

        /**
         * Picker page (Account Settings: Date of birth, City, Topic): no typing; a tap on the
         * box calls this, which opens the date picker or a list under the box.
         */
        var onBoxTap: ((Picker) -> Unit)? = null

        /** Location page: a locked box above the main one (label to value), e.g. Country. */
        var lockedTop: Pair<String, String>? = null
    }

    /** What a picker page's [Spec.onBoxTap] can do on the open page. */
    class Picker internal constructor(
        val context: Context,
        private val listHost: android.widget.FrameLayout,
        private val field: EditText
    ) {
        val isListOpen: Boolean get() = listHost.visibility == View.VISIBLE

        /** The picked value, shown in the box. */
        fun setValue(text: String) {
            field.setText(text)
        }

        /** Shows [content] (a list card) right under the box. */
        fun showList(content: View) {
            listHost.removeAllViews()
            listHost.addView(content, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            listHost.visibility = View.VISIBLE
        }

        fun closeList() {
            if (listHost.childCount == 0 && listHost.visibility != View.VISIBLE) return
            (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.hideSoftInputFromWindow(listHost.windowToken, 0)
            listHost.removeAllViews()
            listHost.visibility = View.GONE
        }
    }

    fun open(context: Context, source: EditText, spec: Spec) {
        val typing = !spec.locked && spec.onBoxTap == null
        val dialog = androidx.activity.ComponentDialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val root = LayoutInflater.from(context).inflate(R.layout.dialog_profile_field_editor, null)
        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.BLACK))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            statusBarColor = Color.BLACK
            navigationBarColor = Color.BLACK
            setSoftInputMode((if (typing) WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                else WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN) or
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
        val usernameMode = spec.usernameCheck != null
        val original = source.text?.toString().orEmpty().let {
            if (usernameMode) it.trim().removePrefix("@") else it
        }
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

        val saveTop = root.findViewById<View>(R.id.btnFieldSave)
        val saveBottom = root.findViewById<View>(R.id.btnFieldSaveBottom)
        fun setSaveEnabled(on: Boolean) {
            listOf(saveTop, saveBottom).forEach { it.isEnabled = on; it.alpha = if (on) 1f else 0.45f }
        }
        if (usernameMode) setupUsername(root, field, original, spec, help, ::setSaveEnabled)

        // Account Settings page kinds (Edit profile never sets these).
        val sdp = { id: Int -> context.resources.getDimensionPixelSize(id) }
        val listHost = root.findViewById<android.widget.FrameLayout>(R.id.fieldListHost)
        val picker = Picker(context, listHost, field)
        val statusIcon = root.findViewById<android.widget.ImageView>(R.id.ivFieldStatus)
        if (!typing) {
            field.isFocusable = false
            field.isFocusableInTouchMode = false
            field.isCursorVisible = false
            field.isLongClickable = false
        }
        if (spec.locked) {
            field.setTextColor(Color.parseColor("#9A9AA0"))
            statusIcon.visibility = View.VISIBLE
            statusIcon.setImageResource(R.drawable.ic_sp_lock)
            statusIcon.imageTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#9A9AA0"))
            val pad = sdp(com.intuit.sdp.R.dimen._2sdp)
            statusIcon.setPadding(pad, pad, pad, pad)
            root.findViewById<View>(R.id.saveBottomBox).visibility = View.GONE
            saveTop.isEnabled = false
            saveTop.alpha = 0.45f
        }
        spec.onBoxTap?.let { onTap ->
            statusIcon.visibility = View.VISIBLE
            statusIcon.setImageResource(R.drawable.white_arrow_down)
            val pad = sdp(com.intuit.sdp.R.dimen._3sdp)
            statusIcon.setPadding(pad, pad, pad, pad)
            val tap = View.OnClickListener { onTap(picker) }
            root.findViewById<View>(R.id.fieldBox).setOnClickListener(tap)
            field.setOnClickListener(tap)
        }
        spec.lockedTop?.let { (topLabel, topValue) ->
            root.findViewById<View>(R.id.lockedTopBox).visibility = View.VISIBLE
            root.findViewById<TextView>(R.id.tvLockedTopLabel).text = topLabel
            root.findViewById<TextView>(R.id.tvLockedTopValue).text = topValue
            (root.findViewById<View>(R.id.fieldBox).layoutParams as? ViewGroup.MarginLayoutParams)
                ?.topMargin = sdp(com.intuit.sdp.R.dimen._8sdp)
        }

        root.findViewById<View>(R.id.btnFieldClose).setOnClickListener { tryClose() }
        // Pink check on top and the Save button at the bottom do the same (Ajay, 2026-12-08).
        val save = View.OnClickListener {
            val text = spec.normalize(field.text?.toString().orEmpty())
            if (text != source.text?.toString().orEmpty()) {
                source.setText(text)
                source.setSelection(source.text?.length ?: 0)
            }
            close()
        }
        val submit = spec.onSubmit
        if (submit == null) {
            saveTop.setOnClickListener(save)
            saveBottom.setOnClickListener(save)
        } else {
            // Account Settings: the check only hides the keyboard; Save sends this one value.
            val error = root.findViewById<TextView>(R.id.tvFieldError)
            val loader = root.findViewById<View>(R.id.pbFieldSave)
            val saveButton = saveBottom as TextView
            val saveText = saveButton.text
            saveTop.setOnClickListener {
                hideKeyboard()
                picker.closeList()
            }
            saveBottom.setOnClickListener {
                val text = spec.normalize(field.text?.toString().orEmpty())
                if (text == spec.normalize(original)) {
                    close()
                    return@setOnClickListener
                }
                hideKeyboard()
                picker.closeList()
                error.visibility = View.GONE
                saveBottom.isEnabled = false
                saveTop.isEnabled = false
                saveTop.alpha = 0.45f
                saveButton.text = ""
                loader.visibility = View.VISIBLE
                submit(text) done@{ message ->
                    if (!dialog.isShowing) return@done
                    if (message == null) {
                        close()
                    } else {
                        loader.visibility = View.GONE
                        saveButton.text = saveText
                        saveBottom.isEnabled = true
                        saveTop.isEnabled = true
                        saveTop.alpha = 1f
                        error.text = message
                        error.visibility = View.VISIBLE
                    }
                }
            }
        }
        // Phone back asks to discard edits too (Android 13+ skips key listeners).
        com.app.hihlo.utils.DialogBack.handle(dialog) { tryClose() }
        dialog.show()
        if (!typing) return
        field.requestFocus()
        field.postDelayed({
            (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
        }, 150)
    }

    /**
     * Username page (reference design): "@" in front, glowing pink box, a status icon, then
     * "Username is available" (green) / "not available" (red) and three rules that tick
     * pink when met. Save works only when the rules are met and the name is free (or is
     * still the user's own name).
     */
    private fun setupUsername(
        root: View,
        field: EditText,
        own: String,
        spec: Spec,
        help: TextView,
        setSaveEnabled: (Boolean) -> Unit
    ) {
        val ctx = root.context
        val pink = ctx.getColor(R.color.theme)
        val green = Color.parseColor("#22C55E")
        val red = Color.parseColor("#EF4444")
        val grey = Color.parseColor("#6E6E76")
        root.findViewById<View>(R.id.tvFieldPrefix).visibility = View.VISIBLE
        root.findViewById<View>(R.id.fieldBox).setBackgroundResource(R.drawable.bg_username_field_active)
        root.findViewById<View>(R.id.tvFieldLabel).visibility = View.GONE
        help.visibility = View.GONE
        root.findViewById<View>(R.id.usernameRules).visibility = View.VISIBLE
        field.filters = arrayOf(android.text.InputFilter.LengthFilter(30))
        field.inputType = android.text.InputType.TYPE_CLASS_TEXT or
            android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
            android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        field.setSingleLine(true)
        field.textSize = 16.5f

        val statusIcon = root.findViewById<android.widget.ImageView>(R.id.ivFieldStatus)
        val progress = root.findViewById<View>(R.id.pbFieldStatus)
        val statusRow = root.findViewById<View>(R.id.rowUsernameStatus)
        val statusRowIcon = root.findViewById<android.widget.ImageView>(R.id.ivUsernameStatus)
        val statusText = root.findViewById<TextView>(R.id.tvUsernameStatus)
        fun rule(id: Int, ok: Boolean) {
            val row = root.findViewById<ViewGroup>(id)
            (row.getChildAt(0) as? android.widget.ImageView)?.imageTintList =
                android.content.res.ColorStateList.valueOf(if (ok) pink else grey)
        }
        fun showStatus(icon: Int?, text: String?, color: Int) {
            progress.visibility = View.GONE
            statusIcon.visibility = if (icon != null) View.VISIBLE else View.GONE
            icon?.let { statusIcon.setImageResource(it) }
            statusRow.visibility = if (text != null) View.VISIBLE else View.GONE
            statusText.text = text
            statusText.setTextColor(color)
            statusRowIcon.imageTintList = android.content.res.ColorStateList.valueOf(color)
        }

        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        var pending: Runnable? = null
        var generation = 0
        fun evaluate() {
            val name = field.text?.toString().orEmpty()
            val lengthOk = name.length in 5..25
            val charsOk = name.isNotEmpty() && name.all { it.isLetterOrDigit() || it == '_' } &&
                name.all { it.code < 128 }
            val noSpecial = name.none { it.isWhitespace() } && name.all { it.isLetterOrDigit() || it == '_' }
            rule(R.id.ruleLength, lengthOk)
            rule(R.id.ruleChars, charsOk)
            rule(R.id.ruleNoSpecial, name.isNotEmpty() && noSpecial)
            pending?.let { handler.removeCallbacks(it) }
            val gen = ++generation
            when {
                name.isEmpty() -> { showStatus(null, null, grey); setSaveEnabled(false) }
                !(lengthOk && charsOk && noSpecial) -> {
                    showStatus(R.drawable.ic_username_taken, null, red); setSaveEnabled(false)
                }
                name.equals(own, ignoreCase = true) -> {
                    showStatus(R.drawable.ic_username_ok, "This is your username", green)
                    setSaveEnabled(true)
                }
                else -> {
                    setSaveEnabled(false)
                    statusIcon.visibility = View.GONE
                    progress.visibility = View.VISIBLE
                    statusRow.visibility = View.GONE
                    val r = Runnable {
                        spec.usernameCheck?.invoke(name.lowercase()) { available ->
                            if (gen != generation) return@invoke
                            when (available) {
                                1 -> {
                                    showStatus(R.drawable.ic_username_ok, "Username is available", green)
                                    setSaveEnabled(true)
                                }
                                null -> {
                                    showStatus(null, "Couldn't check the username. Try again.", grey)
                                    setSaveEnabled(false)
                                }
                                else -> {
                                    showStatus(R.drawable.ic_username_taken, "Username is not available", red)
                                    setSaveEnabled(false)
                                }
                            }
                        }
                    }
                    pending = r
                    handler.postDelayed(r, 400)
                }
            }
        }
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, c: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = evaluate()
        })
        evaluate()
    }

    /** Instagram's "Discard changes?" box, in the app's dark card style. */
    fun showDiscardDialog(context: Context, onDiscard: () -> Unit) {
        val d = context.resources.displayMetrics.uiDensity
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
        text("Discard changes?", 21f, Color.WHITE, R.font.app_font_bold, 0)
        text("If you go back now, you will lose your changes.", 16f, Color.parseColor("#C8C8CC"), R.font.app_font_regular, 6)
        text("Discard changes", 15.5f, context.getColor(R.color.theme), R.font.app_font_bold, 18).apply {
            minHeight = dp(44)
            setOnClickListener { dialog.dismiss(); onDiscard() }
        }
        text("Keep editing", 15.5f, Color.WHITE, R.font.app_font_medium, 0).apply {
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
