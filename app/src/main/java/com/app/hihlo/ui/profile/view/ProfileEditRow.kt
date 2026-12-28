package com.app.hihlo.ui.profile.view

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import com.app.hihlo.R

/** One field of Edit profile: label over a box with the value (view_profile_edit_row). */
class ProfileEditRow @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    /** What the box opens: its own page (arrow right), a sheet (arrow down), nothing (no arrow). */
    enum class Opens { PAGE, SHEET, NOTHING }

    private val box: View
    private val valueView: TextView
    private val countView: TextView
    private val arrow: ImageView

    init {
        orientation = VERTICAL
        inflate(context, R.layout.view_profile_edit_row, this)
        box = findViewById(R.id.peBox)
        valueView = findViewById(R.id.peValue)
        countView = findViewById(R.id.peCount)
        arrow = findViewById(R.id.peArrow)
    }

    var value: String
        get() = valueView.text.toString()
        set(text) {
            valueView.text = text
        }

    fun setCount(text: String) {
        countView.text = text
        countView.isVisible = true
    }

    fun setUp(label: String, hint: String, opens: Opens, onTap: () -> Unit = {}) {
        findViewById<TextView>(R.id.peLabel).text = label
        valueView.hint = hint
        arrow.isVisible = opens != Opens.NOTHING
        if (opens == Opens.SHEET) arrow.rotation = 90f
        if (opens == Opens.NOTHING) {
            box.setOnClickListener(null)
            box.isClickable = false
        } else {
            box.setOnClickListener { onTap() }
        }
    }
}
