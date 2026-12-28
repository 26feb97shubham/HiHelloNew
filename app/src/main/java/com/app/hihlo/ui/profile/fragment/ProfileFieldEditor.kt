package com.app.hihlo.ui.profile.fragment

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.InputFilter
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentDialog
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.marginBottom
import androidx.core.view.updateLayoutParams
import androidx.core.widget.doAfterTextChanged
import com.app.hihlo.R
import com.app.hihlo.utils.DialogBack
import com.app.hihlo.utils.uiDensity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.BreakIterator

/** Saves the new value, then calls back with null, or with the message to show. */
typealias SaveValue = (value: String, done: (error: String?) -> Unit) -> Unit

/**
 * The typing pages of Edit profile and Account Settings (Ajay 2026-12-28, screenshots): back,
 * title, label, one box, a line of help and Save above the keyboard. Back with changes asks
 * "Discard changes?".
 */
object ProfileFieldEditor {

    /** Name and user name (Ajay 2026-12-28), the count stands above the box. */
    const val NAME_MAX = 30
    const val BIO_MAX = 200

    /** What one new line takes of the bio's letters: many of them stretch the profile page. */
    private const val BIO_NEW_LINE = 30
    private const val PHONE_LENGTH = 10
    private val USERNAME_LENGTH = 5..NAME_MAX

    /** No API changes the email with a code yet, and a wrong one could lock the account out. */
    private const val EMAIL_CHANGE_READY = false

    private class Spec(
        val title: String,
        val help: String,
        val inputType: Int,
        val emptyMessage: String,
        val max: Int = 0,
        val lines: Boolean = false,
        val prefix: String? = null,
        val prefixLine: Boolean = false,
        val maxLength: Int = 0,
        /** How much of [max] a text takes. */
        val count: (String) -> Int = ::graphemes,
        /** Message when the text can't be saved, null when it is fine. */
        val problem: (String) -> String? = { null }
    )

    fun name(context: Context, current: String, onSave: SaveValue) = open(
        context, current,
        Spec(
            title = "Name",
            help = "Use a name people know you by.",
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS,
            emptyMessage = "Please enter your name.",
            max = NAME_MAX
        ),
        onSave
    )

    fun bio(context: Context, current: String, onSave: SaveValue) = open(
        context, current,
        Spec(
            title = "Bio",
            help = "Everyone on Hihlo can see your bio.",
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
            emptyMessage = "Please enter your bio.",
            max = BIO_MAX,
            lines = true,
            count = ::bioLetters,
            // Only a bio saved before new lines took this many letters can be too long.
            problem = {
                if (bioLetters(it) <= BIO_MAX) null
                else "Your bio is too long. Each new line takes $BIO_NEW_LINE letters."
            }
        ),
        onSave
    )

    fun phone(context: Context, current: String, onSave: SaveValue) = open(
        context, current.filter { it.isDigit() }.takeLast(PHONE_LENGTH),
        Spec(
            title = "Phone Number",
            help = "We'll send a code to confirm your number.",
            inputType = InputType.TYPE_CLASS_NUMBER,
            emptyMessage = "Please enter your phone number.",
            prefix = "+91",
            prefixLine = true,
            maxLength = PHONE_LENGTH,
            problem = { if (it.length == PHONE_LENGTH) null else "Enter a 10 digit phone number." }
        ),
        onSave
    )

    fun email(context: Context, current: String, onSave: SaveValue) = open(
        context, current,
        Spec(
            title = "Email",
            help = "We'll send a code to confirm your email.",
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            emptyMessage = "Please enter your email.",
            maxLength = 50,
            problem = {
                when {
                    !android.util.Patterns.EMAIL_ADDRESS.matcher(it).matches() -> "Enter a valid email."
                    !EMAIL_CHANGE_READY && current.isNotEmpty() -> "Your email can't be changed right now."
                    else -> null
                }
            }
        ),
        onSave
    )

    /**
     * [current] and the saved value are without "@". [check] answers with the API's
     * usernameAvailable (1 = free), or null when it could not be asked.
     */
    fun username(
        context: Context,
        scope: CoroutineScope,
        current: String,
        check: suspend (String) -> Int?,
        onSave: SaveValue
    ) = open(
        context, current,
        Spec(
            title = "User Name",
            help = USERNAME_HELP,
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            emptyMessage = "Please enter your user name.",
            max = NAME_MAX,
            prefix = "@"
        ),
        onSave
    ) { page -> watchUsername(page, scope, current, check) }

    private class Page(root: View) {
        val box: View = root.findViewById(R.id.fieldBox)
        val field: EditText = root.findViewById(R.id.etField)
        val help: TextView = root.findViewById(R.id.tvFieldHelp)
        val mark: ImageView = root.findViewById(R.id.ivFieldStatus)
        val checking: View = root.findViewById(R.id.pbFieldStatus)
        val save: TextView = root.findViewById(R.id.btnFieldSaveBottom)
        val saving: View = root.findViewById(R.id.pbFieldSave)
        val text get() = field.text?.toString().orEmpty()

        fun show(boxLook: Int, markIcon: Int?, message: String, color: Int) {
            box.setBackgroundResource(boxLook)
            mark.isVisible = markIcon != null
            markIcon?.let { mark.setImageResource(it) }
            checking.isVisible = false
            help.text = message
            help.setTextColor(color)
        }

        fun showPlain(message: String) = show(
            R.drawable.bg_pe_box_active,
            R.drawable.ic_pe_clear.takeIf { text.isNotEmpty() },
            message,
            help.context.getColor(R.color.pe_hint)
        )

        fun showProblem(message: String, icon: Int = R.drawable.ic_pe_clear) =
            show(R.drawable.bg_pe_box_taken, icon, message, RED)
    }

    private fun open(
        context: Context,
        current: String,
        spec: Spec,
        onSave: SaveValue,
        setUp: ((Page) -> Job)? = null
    ) {
        val dialog = ComponentDialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val root = LayoutInflater.from(context).inflate(R.layout.dialog_profile_field_editor, null)
        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.BLACK))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            @Suppress("DEPRECATION")
            statusBarColor = Color.BLACK
            @Suppress("DEPRECATION")
            navigationBarColor = Color.BLACK
            @Suppress("DEPRECATION")
            setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            )
        }
        val page = Page(root)
        val field = page.field
        val count = root.findViewById<TextView>(R.id.tvFieldCount)
        root.findViewById<TextView>(R.id.tvFieldTitle).text = spec.title
        root.findViewById<TextView>(R.id.tvFieldLabel).text = spec.title
        root.findViewById<TextView>(R.id.tvFieldPrefix).apply {
            isVisible = spec.prefix != null
            text = spec.prefix
        }
        root.findViewById<View>(R.id.fieldPrefixLine).isVisible = spec.prefixLine

        field.inputType = spec.inputType
        // A password-like input type brings its own font.
        field.typeface = ResourcesCompat.getFont(context, R.font.app_font_regular)
        field.imeOptions = EditorInfo.IME_ACTION_DONE
        if (spec.lines) {
            fitBox(root, page.box, context.resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._111sdp))
            val pad = context.resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._11sdp)
            page.box.setPadding(page.box.paddingLeft, pad, page.box.paddingRight, pad)
            field.layoutParams.height = ViewGroup.LayoutParams.MATCH_PARENT
            field.isSingleLine = false
            field.gravity = Gravity.TOP or Gravity.START
            root.findViewById<View>(R.id.fieldStatusBox).isVisible = false
        } else {
            field.isSingleLine = true
        }
        // The text first: a value saved before these limits must not be cut by opening the page.
        field.setText(current)
        val limits = mutableListOf<InputFilter>()
        if (spec.max > 0) limits += GraphemeLengthFilter(spec.max, spec.count)
        if (spec.maxLength > 0) limits += InputFilter.LengthFilter(maxOf(spec.maxLength, current.length))
        field.filters = limits.toTypedArray()
        field.setSelection(field.text?.length ?: 0)

        fun textChanged() {
            if (spec.max > 0) {
                count.isVisible = true
                count.text = "${spec.count(page.text)}/${spec.max}"
            }
            if (setUp == null) page.showPlain(spec.help)
        }
        textChanged()
        field.doAfterTextChanged { textChanged() }
        page.mark.setOnClickListener { field.setText("") }

        val keyboard = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        fun close() {
            keyboard?.hideSoftInputFromWindow(field.windowToken, 0)
            dialog.dismiss()
        }
        fun tryClose() {
            // While it is being saved the page stays: its answer is still to come.
            if (page.saving.isVisible) return
            if (page.text == current) close() else showDiscardDialog(context) { close() }
        }

        val watching = setUp?.invoke(page)
        dialog.setOnDismissListener { watching?.cancel() }

        page.save.setOnClickListener {
            val value = page.text.trim()
            if (value == current) return@setOnClickListener close()
            val problem = if (value.isEmpty()) spec.emptyMessage else spec.problem(value)
            if (problem != null) return@setOnClickListener page.showProblem(problem)
            page.save.isEnabled = false
            page.save.text = ""
            page.saving.isVisible = true
            field.isEnabled = false
            onSave(value) { error ->
                if (!dialog.isShowing) return@onSave
                if (error == null) return@onSave close()
                page.saving.isVisible = false
                page.save.text = "Save"
                page.save.isEnabled = true
                field.isEnabled = true
                page.showProblem(error)
            }
        }
        if (!spec.lines) field.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_DONE) {
                keyboard?.hideSoftInputFromWindow(field.windowToken, 0)
                true
            } else false
        }
        root.findViewById<View>(R.id.btnFieldClose).setOnClickListener { tryClose() }
        // Phone back asks to discard edits too (Android 13+ skips key listeners).
        DialogBack.handle(dialog) { tryClose() }
        dialog.show()
        field.requestFocus()
        field.postDelayed({ keyboard?.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT) }, 150)
    }

    /** The bio box is [full] high; on a short phone it gives way so Save stays above the keyboard. */
    private fun fitBox(root: View, box: View, full: Int) {
        val space = root.findViewById<View>(R.id.fieldSpace)
        val saveBox = root.findViewById<View>(R.id.saveBottomBox)
        box.layoutParams.height = full
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val cut = saveBox.bottom + saveBox.marginBottom - (root.height - root.paddingBottom)
            val height = (box.height + if (cut > 0) -cut else space.height).coerceIn(full / 3, full)
            if (height != box.layoutParams.height) box.post { box.updateLayoutParams { this.height = height } }
        }
    }

    /** Checks the name while it is typed; Save works for a free name (or the user's own). */
    private fun watchUsername(
        page: Page,
        scope: CoroutineScope,
        own: String,
        check: suspend (String) -> Int?
    ): Job {
        val watching = Job(scope.coroutineContext[Job])
        var asking: Job? = null
        fun look() {
            asking?.cancel()
            val name = page.text
            page.save.isEnabled = false
            when {
                name.isEmpty() -> page.showPlain(USERNAME_HELP)
                name.equals(own, ignoreCase = true) -> {
                    page.showPlain(USERNAME_HELP)
                    page.save.isEnabled = true
                }
                name.any { !(it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_') } ->
                    page.showProblem("Only letters, numbers and underscores.", R.drawable.ic_pe_taken)
                name.length !in USERNAME_LENGTH ->
                    page.showProblem("Use ${USERNAME_LENGTH.first} to ${USERNAME_LENGTH.last} characters.", R.drawable.ic_pe_taken)
                else -> {
                    page.showPlain("Checking username...")
                    page.mark.isInvisible = true
                    page.checking.isVisible = true
                    asking = scope.launch(watching) {
                        delay(400)
                        when (check(name.lowercase())) {
                            1 -> {
                                page.show(
                                    R.drawable.bg_pe_box_free, R.drawable.ic_pe_free,
                                    "This username is available.", GREEN
                                )
                                page.save.isEnabled = true
                            }
                            null -> page.showPlain("Couldn't check the username. Please try again.")
                            else -> page.showProblem("This username is not available.", R.drawable.ic_pe_taken)
                        }
                    }
                }
            }
        }
        page.field.doAfterTextChanged { look() }
        look()
        return watching
    }

    private const val USERNAME_HELP = "Use letters, numbers and underscores."
    private const val RED = 0xFFFF5A5F.toInt()
    private const val GREEN = 0xFF34C366.toInt()

    /** Letters as people count them: an emoji is one. */
    fun graphemes(text: String): Int {
        val letters = BreakIterator.getCharacterInstance()
        letters.setText(text)
        var count = 0
        while (letters.next() != BreakIterator.DONE) count++
        return count
    }

    /** Letters of a bio (Ajay 2026-12-28): a new line takes [BIO_NEW_LINE], all else is one. */
    fun bioLetters(text: String): Int =
        graphemes(text) + text.count { it == '\n' } * (BIO_NEW_LINE - 1)

    /** "Discard changes?" box, in the app's dark card style. */
    private fun showDiscardDialog(context: Context, onDiscard: () -> Unit) {
        val d = context.resources.displayMetrics.uiDensity
        fun dp(v: Int) = (v * d).toInt()
        val dialog = Dialog(context)
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(22), dp(20), dp(10))
            background = GradientDrawable().apply {
                setColor(context.getColor(R.color.pe_box))
                cornerRadius = 18 * d
            }
        }
        fun text(t: String, sizeSp: Float, color: Int, fontId: Int, top: Int) = TextView(context).apply {
            text = t
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            typeface = ResourcesCompat.getFont(context, fontId) ?: Typeface.DEFAULT
            gravity = Gravity.CENTER
            box.addView(this, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(top) })
        }
        text("Discard changes?", 19f, Color.WHITE, R.font.app_font_bold, 0)
        text("If you go back now, you will lose your changes.", 15f, context.getColor(R.color.pe_hint), R.font.app_font_regular, 6)
        text("Discard changes", 15.5f, RED, R.font.app_font_bold, 18).apply {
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
            setLayout((context.resources.displayMetrics.widthPixels * 0.78f).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }
}
