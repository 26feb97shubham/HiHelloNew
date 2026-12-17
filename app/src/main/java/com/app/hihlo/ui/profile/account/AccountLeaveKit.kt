package com.app.hihlo.ui.profile.account

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.isVisible
import com.app.hihlo.R
import com.app.hihlo.utils.SolidSheet
import com.google.android.material.bottomsheet.BottomSheetDialog

/**
 * Building blocks shared by Deactivate Account and Delete Account (Ajay screenshots
 * 2026-12-17): banner, grey section label, card of icon rows, reason box + reason sheet, and the
 * password confirm sheet. Sizes in sdp / sp so every screen size gets the same look.
 */
class AccountLeaveKit(private val ctx: Context) {

    companion object {
        /** Sheet colour from his screenshots; runs down behind the phone's nav buttons. */
        const val SHEET_COLOR = 0xFF1E1D24.toInt()
    }

    data class Tone(val icon: Int, val circle: Int)

    private val res = ctx.resources
    fun px(id: Int) = res.getDimensionPixelSize(id)
    private val s4 get() = px(com.intuit.sdp.R.dimen._4sdp)

    fun text(s: CharSequence, sp: Float, color: Int, font: Int) = TextView(ctx).apply {
        text = s
        textSize = sp
        setTextColor(color)
        includeFontPadding = false
        typeface = ResourcesCompat.getFont(ctx, font)
    }

    private fun circle(color: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color) }

    /** Gradient banner: big icon circle, bold title, grey lines. */
    fun banner(
        parent: LinearLayout, icon: Int, iconTint: Int?, circleColor: Int,
        startColor: Int, endColor: Int, title: String, sub: String,
    ) {
        val b = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(startColor, endColor)).apply {
                cornerRadius = px(com.intuit.sdp.R.dimen._9sdp).toFloat()
            }
            setPadding(px(com.intuit.sdp.R.dimen._10sdp), px(com.intuit.sdp.R.dimen._10sdp),
                px(com.intuit.sdp.R.dimen._10sdp), px(com.intuit.sdp.R.dimen._10sdp))
        }
        val c = FrameLayout(ctx).apply { background = circle(circleColor) }
        c.addView(ImageView(ctx).apply {
            setImageResource(icon)
            iconTint?.let { imageTintList = ColorStateList.valueOf(it) }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(px(com.intuit.sdp.R.dimen._20sdp), px(com.intuit.sdp.R.dimen._20sdp), Gravity.CENTER))
        b.addView(c, LinearLayout.LayoutParams(px(com.intuit.sdp.R.dimen._39sdp), px(com.intuit.sdp.R.dimen._39sdp)))
        val t = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        t.addView(text(title, 15.5f, 0xFFFFFFFF.toInt(), R.font.app_font_bold))
        t.addView(text(sub, 12f, 0xFFCAC6DA.toInt(), R.font.app_font_regular).apply {
            setLineSpacing(px(com.intuit.sdp.R.dimen._1sdp).toFloat(), 1f)
        }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = s4 })
        b.addView(t, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = px(com.intuit.sdp.R.dimen._9sdp) })
        parent.addView(b, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(com.intuit.sdp.R.dimen._11sdp) })
    }

    fun section(parent: LinearLayout, label: String, topSdp: Int = com.intuit.sdp.R.dimen._12sdp) {
        parent.addView(text(label, 11.5f, 0xFF929197.toInt(), R.font.app_font_medium), LinearLayout.LayoutParams(-2, -2).apply {
            marginStart = s4
            topMargin = px(topSdp)
            bottomMargin = px(com.intuit.sdp.R.dimen._6sdp)
        })
    }

    fun card(parent: LinearLayout, bg: Int = R.drawable.bg_sp_card): LinearLayout {
        val c = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(bg)
        }
        parent.addView(c, LinearLayout.LayoutParams(-1, -2))
        return c
    }

    /** Icon in a soft circle, bold title, grey text; thin line above every row but the first. */
    fun infoRow(card: LinearLayout, icon: Int, tone: Tone, title: String, body: String) {
        if (card.childCount > 0) {
            card.addView(View(ctx).apply { setBackgroundColor(0xFF2A292E.toInt()) },
                LinearLayout.LayoutParams(-1, maxOf(1, res.displayMetrics.density.toInt())).apply {
                    marginStart = px(com.intuit.sdp.R.dimen._34sdp)
                    marginEnd = px(com.intuit.sdp.R.dimen._6sdp)
                })
        }
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(px(com.intuit.sdp.R.dimen._6sdp), px(com.intuit.sdp.R.dimen._7sdp),
                px(com.intuit.sdp.R.dimen._9sdp), px(com.intuit.sdp.R.dimen._7sdp))
        }
        val c = FrameLayout(ctx).apply { background = circle(tone.circle) }
        c.addView(ImageView(ctx).apply {
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(tone.icon)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(px(com.intuit.sdp.R.dimen._10sdp), px(com.intuit.sdp.R.dimen._10sdp), Gravity.CENTER))
        row.addView(c, LinearLayout.LayoutParams(px(com.intuit.sdp.R.dimen._17sdp), px(com.intuit.sdp.R.dimen._17sdp)))
        val t = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        t.addView(text(title, 14f, 0xFFFFFFFF.toInt(), R.font.app_font_bold))
        t.addView(text(body, 12.5f, 0xFFB3B2B8.toInt(), R.font.app_font_regular).apply {
            setLineSpacing(px(com.intuit.sdp.R.dimen._3sdp).toFloat(), 1f)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(com.intuit.sdp.R.dimen._4sdp) })
        row.addView(t, LinearLayout.LayoutParams(0, -2, 1f).apply {
            marginStart = px(com.intuit.sdp.R.dimen._8sdp)
            topMargin = px(com.intuit.sdp.R.dimen._1sdp)
        })
        card.addView(row, LinearLayout.LayoutParams(-1, -2))
    }

    /** Dropdown-looking box; [onTap] opens the reason sheet. Returns the text view to update. */
    fun reasonBox(parent: LinearLayout, hint: String, onTap: () -> Unit): TextView {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_ac_reason_box)
            setPadding(px(com.intuit.sdp.R.dimen._11sdp), 0, px(com.intuit.sdp.R.dimen._9sdp), 0)
            setOnClickListener { onTap() }
        }
        val tv = text(hint, 14.5f, 0xFF8E8D93.toInt(), R.font.app_font_regular).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        box.addView(tv, LinearLayout.LayoutParams(0, -2, 1f))
        box.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.ic_help_chevron_down)
            imageTintList = ColorStateList.valueOf(0xFFB5B4BA.toInt())
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(px(com.intuit.sdp.R.dimen._11sdp), px(com.intuit.sdp.R.dimen._11sdp)))
        parent.addView(box, LinearLayout.LayoutParams(-1, px(com.intuit.sdp.R.dimen._30sdp)))
        return tv
    }

    // ------------------------------------------------------------------ sheets

    private fun newSheet(activity: Activity): BottomSheetDialog =
        BottomSheetDialog(activity, R.style.CustomBottomSheetDialogTheme).apply {
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }

    private fun showSolid(d: BottomSheetDialog) {
        d.show()
        SolidSheet.apply(d, SHEET_COLOR, px(com.intuit.sdp.R.dimen._16sdp).toFloat())
    }

    /** List of reasons with a tick on the chosen one. */
    fun reasonSheet(activity: Activity, title: String, reasons: List<String>, selected: String?, onPick: (String) -> Unit) {
        val d = newSheet(activity)
        val list = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, px(com.intuit.sdp.R.dimen._8sdp))
        }
        list.addView(View(activity).apply { setBackgroundResource(R.drawable.bg_ac_handle) },
            LinearLayout.LayoutParams(px(com.intuit.sdp.R.dimen._33sdp), px(com.intuit.sdp.R.dimen._3sdp)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = px(com.intuit.sdp.R.dimen._7sdp)
            })
        list.addView(text(title, 16f, 0xFFFFFFFF.toInt(), R.font.app_font_bold), LinearLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = px(com.intuit.sdp.R.dimen._11sdp)
            bottomMargin = px(com.intuit.sdp.R.dimen._6sdp)
        })
        reasons.forEach { r ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(px(com.intuit.sdp.R.dimen._14sdp), 0, px(com.intuit.sdp.R.dimen._14sdp), 0)
                val tv = android.util.TypedValue()
                activity.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
                setBackgroundResource(tv.resourceId)
                setOnClickListener { onPick(r); d.dismiss() }
            }
            val on = r == selected
            row.addView(text(r, 14.5f, if (on) 0xFF6DB8FF.toInt() else 0xFFFFFFFF.toInt(),
                if (on) R.font.app_font_bold else R.font.app_font_regular), LinearLayout.LayoutParams(0, -2, 1f))
            if (on) row.addView(ImageView(activity).apply {
                setImageResource(R.drawable.ic_sc_check)
                imageTintList = ColorStateList.valueOf(0xFF6DB8FF.toInt())
            }, LinearLayout.LayoutParams(px(com.intuit.sdp.R.dimen._13sdp), px(com.intuit.sdp.R.dimen._13sdp)))
            list.addView(row, LinearLayout.LayoutParams(-1, px(com.intuit.sdp.R.dimen._34sdp)))
        }
        val scroll = ScrollView(activity).apply { isFillViewport = true; overScrollMode = View.OVER_SCROLL_NEVER; addView(list) }
        d.setContentView(scroll)
        showSolid(d)
    }

    /**
     * Password confirm sheet. [agreeText] adds the required "I understand" checkbox.
     * [askPassword] false (Google sign-in accounts have no password) hides the field.
     * [onConfirm] gets the typed password and a callback to show an error under the field.
     */
    fun confirmSheet(
        activity: Activity,
        icon: Int, iconTint: Int?, circleColor: Int,
        title: String, sub: String,
        agreeText: String?,
        askPassword: Boolean,
        actionText: String, actionBg: Int,
        onForgot: () -> Unit,
        onConfirm: (password: String, sheet: BottomSheetDialog, showError: (String) -> Unit) -> Unit,
    ) {
        val d = newSheet(activity)
        val v = LayoutInflater.from(activity).inflate(R.layout.sheet_account_confirm, null)
        v.findViewById<View>(R.id.iconCircle).background = circle(circleColor)
        v.findViewById<ImageView>(R.id.ivIcon).apply {
            setImageResource(icon)
            iconTint?.let { imageTintList = ColorStateList.valueOf(it) }
        }
        v.findViewById<TextView>(R.id.tvTitle).text = title
        v.findViewById<TextView>(R.id.tvSub).text = sub
        val et = v.findViewById<EditText>(R.id.etPassword)
        val field = v.findViewById<View>(R.id.fieldPassword)
        val err = v.findViewById<TextView>(R.id.tvError)
        val action = v.findViewById<TextView>(R.id.btnSheetAction)
        action.text = actionText
        action.setBackgroundResource(actionBg)
        v.findViewById<View>(R.id.passwordBox).isVisible = askPassword

        var agreed = agreeText == null
        val agreeRow = v.findViewById<View>(R.id.rowAgree)
        val agreeIcon = v.findViewById<ImageView>(R.id.ivAgree)
        if (agreeText != null) {
            agreeRow.isVisible = true
            v.findViewById<TextView>(R.id.tvAgree).text = agreeText
        }
        fun refresh() {
            val ok = agreed && (!askPassword || et.text.isNotEmpty())
            action.isEnabled = ok
            action.alpha = if (ok) 1f else 0.45f
            agreeIcon.setImageResource(if (agreed) R.drawable.ic_checkbox_checked_pink else R.drawable.ic_checkbox_unchecked)
        }
        agreeRow.setOnClickListener { agreed = !agreed; refresh() }
        et.setOnFocusChangeListener { _, has -> field.isActivated = has }
        et.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) { err.isVisible = false; refresh() }
        })
        et.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_DONE) { hideKeyboard(activity, et); true } else false
        }
        var shown = false
        val eye = v.findViewById<ImageView>(R.id.ivEye)
        eye.setOnClickListener {
            shown = !shown
            et.inputType = InputType.TYPE_CLASS_TEXT or
                if (shown) InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD else InputType.TYPE_TEXT_VARIATION_PASSWORD
            et.typeface = ResourcesCompat.getFont(activity, R.font.app_font_regular)
            et.setSelection(et.text.length)
            eye.setImageResource(if (shown) R.drawable.ic_sst_eye_off else R.drawable.ic_sst_eye)
            eye.contentDescription = if (shown) "Hide password" else "Show password"
        }
        v.findViewById<View>(R.id.tvForgot).setOnClickListener { hideKeyboard(activity, et); d.dismiss(); onForgot() }
        v.findViewById<View>(R.id.btnSheetCancel).setOnClickListener { hideKeyboard(activity, et); d.dismiss() }
        action.setOnClickListener {
            if (!action.isEnabled) return@setOnClickListener
            hideKeyboard(activity, et)
            onConfirm(et.text.toString(), d) { msg -> err.text = msg; err.isVisible = true }
        }
        d.setOnDismissListener { hideKeyboard(activity, et) }
        refresh()
        d.setContentView(v)
        showSolid(d)
    }

    private fun hideKeyboard(activity: Activity, v: View) {
        (activity.getSystemService(Activity.INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(v.windowToken, 0)
    }
}
