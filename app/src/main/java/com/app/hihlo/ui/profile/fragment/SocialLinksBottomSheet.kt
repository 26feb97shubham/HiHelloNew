package com.app.hihlo.ui.profile.fragment

import com.app.hihlo.utils.uiDensity
import com.app.hihlo.utils.UiScale
import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.app.hihlo.R
import com.app.hihlo.utils.SocialLinkPrefs
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import androidx.core.widget.doAfterTextChanged

/**
 * BottomSheetDialogFragment that lets users add / edit URLs for major social platforms.
 * Saves to SharedPreferences via [SocialLinkPrefs] per user.
 */
class SocialLinksBottomSheet : BottomSheetDialogFragment() {

    companion object {
        private const val ARG_USER_ID = "arg_user_id"

        fun newInstance(userId: String): SocialLinksBottomSheet {
            return SocialLinksBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_USER_ID, userId)
                }
            }
        }
    }

    var onSaved: ((Map<String, String>) -> Unit)? = null

    private val targetUserId: String
        get() = arguments?.getString(ARG_USER_ID) ?: ""

    // (platform id, display name, icon drawable res, brand color hex)
    private val platforms = listOf(
        Platform("instagram", "Instagram", R.drawable.ic_social_instagram, 0xFFE1306C.toInt()),
        Platform("x",         "X / Twitter",   R.drawable.ic_social_x,         0xFF1DA1F2.toInt()),
        Platform("youtube",   "YouTube",    R.drawable.ic_social_youtube,   0xFFFF0000.toInt()),
        Platform("tiktok",    "TikTok",     R.drawable.ic_social_tiktok,    0xFF010101.toInt()),
        Platform("facebook",  "Facebook",   R.drawable.ic_social_facebook,  0xFF1877F2.toInt()),
        Platform("linkedin",  "LinkedIn",   R.drawable.ic_social_linkedin,  0xFF0A66C2.toInt()),
        Platform("snapchat",  "Snapchat",   R.drawable.ic_social_snapchat,  0xFFFFFC00.toInt()),
        Platform("pinterest", "Pinterest",  R.drawable.ic_social_pinterest, 0xFFE60023.toInt()),
        Platform("threads",   "Threads",    R.drawable.ic_social_threads,   0xFF000000.toInt()),
        Platform("github",    "GitHub",     R.drawable.ic_social_github,    0xFF333333.toInt()),
    )

    private data class Platform(
        val id: String,
        val name: String,
        val iconRes: Int,
        val color: Int
    )

    // EditText references keyed by platform id
    private val inputs = mutableMapOf<String, EditText>()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.bottom_sheet_social_links, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val ctx = requireContext()
        val container = view.findViewById<LinearLayout>(R.id.socialLinksContainer)
        val savedLinks = SocialLinkPrefs.load(ctx, targetUserId)

        val dp = ctx.resources.displayMetrics.uiDensity

        platforms.forEach { platform ->
            // Row wrapper
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).also { it.bottomMargin = (14 * dp).toInt() }
                gravity = android.view.Gravity.CENTER_VERTICAL
                background = ContextCompat.getDrawable(ctx, R.drawable.background_10dp_corner_round)
                backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF1E1E1E.toInt())
                setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt())
            }

            // Circle icon background
            val iconBg = LinearLayout(ctx).apply {
                val size = (36 * dp).toInt()
                layoutParams = LinearLayout.LayoutParams(size, size).also { it.marginEnd = (12 * dp).toInt() }
                background = ContextCompat.getDrawable(ctx, R.drawable.background_round_corners)
                backgroundTintList = android.content.res.ColorStateList.valueOf(platform.color)
                gravity = android.view.Gravity.CENTER
                setPadding((6 * dp).toInt(), (6 * dp).toInt(), (6 * dp).toInt(), (6 * dp).toInt())
            }
            val icon = ImageView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams((20 * dp).toInt(), (20 * dp).toInt())
                setImageResource(platform.iconRes)
                if (platform.id == "snapchat") {
                    setColorFilter(0xFF000000.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
                } else {
                    setColorFilter(0xFFFFFFFF.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
                }
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            iconBg.addView(icon)
            row.addView(iconBg)

            // EditText for URL input
            val initialText = savedLinks[platform.id] ?: ""
            val editText = EditText(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                hint = "Add ${platform.name} link"
                setHintTextColor(0xFF888888.toInt())
                setTextColor(0xFFFFFFFF.toInt())
                textSize = 13f * UiScale.factor()
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                background = null
                maxLines = 1
                setText(initialText)
            }
            row.addView(editText)
            inputs[platform.id] = editText

            // Clear cross button
            val clearBtn = ImageView(ctx).apply {
                val btnSize = (28 * dp).toInt()
                layoutParams = LinearLayout.LayoutParams(btnSize, btnSize).also {
                    it.marginStart = (6 * dp).toInt()
                }
                setPadding((4 * dp).toInt(), (4 * dp).toInt(), (4 * dp).toInt(), (4 * dp).toInt())
                setImageResource(R.drawable.ic_clear_edittext)
                scaleType = ImageView.ScaleType.FIT_CENTER
                visibility = if (initialText.isEmpty()) View.GONE else View.VISIBLE
                setOnClickListener {
                    editText.setText("")
                }
            }
            row.addView(clearBtn)

            editText.doAfterTextChanged { s ->
                clearBtn.visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE
            }

            container.addView(row)
        }

        view.findViewById<TextView>(R.id.btnSaveSocial).setOnClickListener {
            // Hide keyboard
            val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(it.windowToken, 0)

            // Build map of non-empty normalized URLs
            val links = inputs.mapValues { (_, et) ->
                SocialLinkPrefs.normalizeUrl(et.text.toString())
            }.filter { (_, url) -> url.isNotEmpty() }

            SocialLinkPrefs.save(ctx, targetUserId, links)
            onSaved?.invoke(links)
            dismiss()
        }
    }
}
