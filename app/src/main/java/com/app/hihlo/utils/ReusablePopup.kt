package com.app.hihlo.utils

import android.content.Context
import android.content.res.Resources
import android.graphics.Color
import android.os.Build
import android.text.Html
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.app.hihlo.R
import com.app.hihlo.databinding.LayoutPopupMenuBinding
import com.bumptech.glide.Glide

class ReusablePopup(
    private val context: Context,
    private val anchorView: View,
    private val onOption1Click: () -> Unit,
    private val onOption2Click: () -> Unit,
    private val onOption3Click: (() -> Unit)? = null,
    private val onOption4Click: (() -> Unit)? = null,
    private val option1Text: String = "Option 1",
    private val option2Text: String = "Option 2",
    private val option3Text: String? = null,
    private val option4Text: String? = null,
    private val option1ImageRes: Int? = null,
    private val option2ImageRes: Int? = null,
    private val option3ImageRes: Int? = null,
    private val option4ImageRes: Int? = null,
    private val alignEnd: Boolean? = false,
    private val forceShowAbove: Boolean? = false,
    private val profileName: String? = null,
    private val profileImage: String? = null,
    private val profileHandle: String? = null,
    private val onDismiss: (() -> Unit)? = null,
    /** Rows after option 4. */
    private val moreOptions: List<Option> = emptyList()
) {
    class Option(val text: String, val imageRes: Int, val onClick: () -> Unit)

    private var popupWindow: PopupWindow? = null

    fun show() {
        val binding = LayoutPopupMenuBinding.inflate(LayoutInflater.from(context))

        // Profile Header (DP + Name)
        if (!profileName.isNullOrBlank() || !profileImage.isNullOrBlank()) {
            binding.llProfileHeader.visibility = View.VISIBLE
            binding.vHeaderDivider.visibility = View.VISIBLE
            binding.tvProfileName.text = profileName ?: "User"

            if (!profileHandle.isNullOrBlank()) {
                binding.tvProfileHandle.visibility = View.VISIBLE
                binding.tvProfileHandle.text = profileHandle
            } else {
                binding.tvProfileHandle.visibility = View.GONE
            }

            if (!profileImage.isNullOrBlank()) {
                Glide.with(context)
                    .load(profileImage)
                    .circleCrop()
                    .placeholder(R.drawable.sample_profile)
                    .error(R.drawable.sample_profile)
                    .into(binding.ivProfileHeader)
            } else {
                binding.ivProfileHeader.setImageResource(R.drawable.sample_profile)
            }
        } else {
            binding.llProfileHeader.visibility = View.GONE
            binding.vHeaderDivider.visibility = View.GONE
        }

        // Option 1
        binding.tvOption1.text = Html.fromHtml(option1Text, Html.FROM_HTML_MODE_LEGACY)
        option1ImageRes?.let { binding.ivOption1.setImageResource(it) }
        binding.ivOption1.visibility = if (option1ImageRes != null) View.VISIBLE else View.GONE
        val click1 = View.OnClickListener {
            onOption1Click()
            popupWindow?.dismiss()
        }
        binding.llOption1.setOnClickListener(click1)
        binding.tvOption1.setOnClickListener(click1)

        // Option 2
        binding.tvOption2.text = Html.fromHtml(option2Text, Html.FROM_HTML_MODE_LEGACY)
        option2ImageRes?.let { binding.ivOption2.setImageResource(it) }
        binding.ivOption2.visibility = if (option2ImageRes != null) View.VISIBLE else View.GONE
        val click2 = View.OnClickListener {
            onOption2Click()
            popupWindow?.dismiss()
        }
        binding.llOption2.setOnClickListener(click2)
        binding.tvOption2.setOnClickListener(click2)

        // Option 3
        if (onOption3Click != null && option3Text != null) {
            binding.llOption3.visibility = View.VISIBLE
            binding.tvOption3.text = Html.fromHtml(option3Text, Html.FROM_HTML_MODE_LEGACY)
            option3ImageRes?.let { binding.ivOption3.setImageResource(it) }
            binding.ivOption3.visibility = if (option3ImageRes != null) View.VISIBLE else View.GONE
            val click3 = View.OnClickListener {
                onOption3Click.invoke()
                popupWindow?.dismiss()
            }
            binding.llOption3.setOnClickListener(click3)
            binding.tvOption3.setOnClickListener(click3)
        } else {
            binding.llOption3.visibility = View.GONE
        }

        // Option 4
        if (onOption4Click != null && option4Text != null) {
            binding.llOption4.visibility = View.VISIBLE
            binding.tvOption4.text = Html.fromHtml(option4Text, Html.FROM_HTML_MODE_LEGACY)
            option4ImageRes?.let { binding.ivOption4.setImageResource(it) }
            binding.ivOption4.visibility = if (option4ImageRes != null) View.VISIBLE else View.GONE
            val click4 = View.OnClickListener {
                onOption4Click.invoke()
                popupWindow?.dismiss()
            }
            binding.llOption4.setOnClickListener(click4)
            binding.tvOption4.setOnClickListener(click4)
        } else {
            binding.llOption4.visibility = View.GONE
        }

        moreOptions.forEach { option ->
            val row = LayoutInflater.from(context).inflate(R.layout.item_popup_menu_option, binding.popupRoot, false)
            row.findViewById<TextView>(R.id.tvOption).text = Html.fromHtml(option.text, Html.FROM_HTML_MODE_LEGACY)
            row.findViewById<ImageView>(R.id.ivOption).setImageResource(option.imageRes)
            row.setOnClickListener {
                option.onClick()
                popupWindow?.dismiss()
            }
            binding.popupRoot.addView(row)
        }

        val originalBackground = anchorView.background
        popupWindow = PopupWindow(
            binding.root,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            isOutsideTouchable = true
            elevation = 16f
            setOnDismissListener {
                anchorView.background = originalBackground
                onDismiss?.invoke()
            }
        }
        anchorView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)

        // Measure popup dimensions
        binding.root.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val popupHeight = binding.root.measuredHeight
        val popupWidth = binding.root.measuredWidth

        val location = IntArray(2)
        anchorView.getLocationOnScreen(location)
        val anchorX = location[0]
        val anchorY = location[1]
        val screenHeight = Resources.getSystem().displayMetrics.heightPixels
        val screenWidth = Resources.getSystem().displayMetrics.widthPixels
        val density = Resources.getSystem().displayMetrics.uiDensity

        // Position calculation
        val isTopHalf = anchorY < (screenHeight / 2)
        val shouldShowAbove = (forceShowAbove == true) || !isTopHalf

        val marginPx = (14 * density).toInt()
        val targetX = (anchorX + anchorView.width - popupWidth).coerceIn(marginPx, screenWidth - popupWidth - marginPx)

        val targetY = if (shouldShowAbove) {
            (anchorY - popupHeight - (6 * density).toInt()).coerceAtLeast(marginPx)
        } else {
            (anchorY + anchorView.height + (6 * density).toInt()).coerceAtMost(screenHeight - popupHeight - marginPx)
        }

        popupWindow?.showAtLocation(
            anchorView,
            Gravity.TOP or Gravity.START,
            targetX,
            targetY
        )
    }
}
