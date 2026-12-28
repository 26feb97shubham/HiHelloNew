package com.app.hihlo.utils

import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.isVisible
import com.app.hihlo.R

/**
 * Builds the Help & Support / Account Settings pages (Ajay screenshots 2026-12-16): grey section
 * label, dark rounded card, rows of item_settings_page_row.xml.
 */
class SettingsPageRows(private val container: LinearLayout) {

    private val ctx = container.context
    private val inflater = LayoutInflater.from(ctx)
    private fun sdp(id: Int) = ctx.resources.getDimensionPixelSize(id)

    /** Handle on one row, to change its value later (e.g. after the profile loads). */
    class Row(val root: View) {
        val title: TextView = root.findViewById(R.id.spTitle)
        val value: TextView = root.findViewById(R.id.spValue)
        val icon: ImageView = root.findViewById(R.id.spIcon)
        val avatarBox: View = root.findViewById(R.id.spAvatarBox)
        val avatar: ImageView = root.findViewById(R.id.spAvatar)
        val avatarDot: ImageView = root.findViewById(R.id.spAvatarDot)
        val switch: SwitchCompat = root.findViewById(R.id.spSwitch)
        val chevron: ImageView = root.findViewById(R.id.spChevron)

        fun setValue(text: CharSequence?) {
            value.text = text
            value.isVisible = !text.isNullOrBlank()
        }

        /** A lock in place of the chevron: shown here, not changeable. */
        fun setLocked(locked: Boolean) {
            chevron.setImageResource(if (locked) R.drawable.ic_sp_lock else R.drawable.ic_settings_row_chevron)
            if (locked) chevron.setColorFilter(root.context.getColor(R.color.pe_icon)) else chevron.clearColorFilter()
            root.findViewById<View>(R.id.spRow).isClickable = !locked
        }
    }

    /** Grey caps label above a card ("HELP", "ACCOUNT" ...); null = just the gap. */
    fun section(label: String?) {
        if (label == null) {
            container.addView(View(ctx), LinearLayout.LayoutParams(1, sdp(com.intuit.sdp.R.dimen._11sdp)))
            return
        }
        val tv = TextView(ctx).apply {
            text = label
            textSize = 11.5f
            setTextColor(0xFF929197.toInt())
            includeFontPadding = false
            typeface = ResourcesCompat.getFont(ctx, R.font.app_font_medium)
        }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginStart = sdp(com.intuit.sdp.R.dimen._4sdp)
            topMargin = if (container.childCount == 0) sdp(com.intuit.sdp.R.dimen._15sdp) else sdp(com.intuit.sdp.R.dimen._13sdp)
            bottomMargin = sdp(com.intuit.sdp.R.dimen._1sdp)
        }
        container.addView(tv, lp)
    }

    /** A card; add rows in [block]. */
    fun card(block: Card.() -> Unit) {
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_sp_card)
            clipToOutline = true
        }
        container.addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        Card(card).block()
    }

    inner class Card(private val card: LinearLayout) {
        fun row(
            icon: Int,
            title: String,
            value: CharSequence? = null,
            chevron: Boolean = true,
            onClick: (() -> Unit)? = null
        ): Row {
            val v = inflater.inflate(R.layout.item_settings_page_row, card, false)
            val r = Row(v)
            r.icon.setImageResource(icon)
            r.title.text = title
            r.setValue(value)
            r.chevron.isVisible = chevron
            v.findViewById<View>(R.id.spDivider).isVisible = card.childCount > 0
            v.findViewById<View>(R.id.spRow).setOnClickListener { onClick?.invoke() }
            card.addView(v)
            return r
        }

        /** Row with an on/off switch on the right (no chevron). */
        fun switchRow(icon: Int, title: String, checked: Boolean, onChange: (Row, Boolean) -> Unit): Row {
            val r = row(icon, title, chevron = false)
            r.switch.isVisible = true
            r.switch.isChecked = checked
            r.switch.setOnCheckedChangeListener { _, on -> onChange(r, on) }
            r.root.findViewById<View>(R.id.spRow).setOnClickListener { if (r.switch.isEnabled) r.switch.toggle() }
            return r
        }
    }
}
