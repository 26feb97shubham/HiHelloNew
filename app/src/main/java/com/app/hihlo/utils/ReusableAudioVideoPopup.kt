package com.app.hihlo.utils

import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.PopupWindow
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import com.app.hihlo.R
import com.app.hihlo.databinding.AudioVideoCallPopupMenuBinding
import com.app.hihlo.databinding.ItemChatCallOptionBinding

/**
 * Audio / Video call menu under the chat's call button (Ajay screenshots 2026-12-24): the coins
 * per minute, or a red sign when the other person has switched that call off.
 */
class ReusableAudioVideoPopup(
    private val callButton: ImageView,
    private val audio: Option,
    private val video: Option,
) {
    /** [rate] = coins per minute, null when not known. */
    class Option(val isOn: Boolean, val rate: Int?, val onClick: () -> Unit)

    fun show() {
        val binding = AudioVideoCallPopupMenuBinding.inflate(LayoutInflater.from(callButton.context))
        val popup = PopupWindow(
            binding.root, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, true
        ).apply {
            // Dims the status bar and the navigation bar too.
            isClippingEnabled = false
        }
        bind(binding.audioRow, "Audio Call", R.drawable.ic_chat_call_phone, audio, popup)
        bind(binding.videoRow, "Video Call", R.drawable.ic_chat_call_video, video, popup)
        binding.popupRoot.setOnClickListener { popup.dismiss() }

        binding.callButton.apply {
            layoutParams = layoutParams.apply {
                width = callButton.width
                height = callButton.height
            }
            setImageDrawable(callButton.drawable.constantState?.newDrawable()?.mutate() ?: callButton.drawable)
            imageTintList = callButton.imageTintList
        }
        binding.root.doOnPreDraw { root ->
            val button = IntArray(2).also(callButton::getLocationOnScreen)
            val page = IntArray(2).also(root::getLocationOnScreen)
            val top = (button[1] - page[1]).toFloat()
            binding.callButton.translationX = (button[0] - page[0]).toFloat()
            binding.callButton.translationY = top
            binding.callMenu.translationY =
                top + callButton.height + root.resources.getDimension(com.intuit.sdp.R.dimen._11sdp)
        }

        callButton.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        popup.showAtLocation(callButton, Gravity.NO_GRAVITY, 0, 0)
    }

    private fun bind(row: ItemChatCallOptionBinding, title: String, icon: Int, option: Option, popup: PopupWindow) {
        row.title.text = title
        row.icon.setImageResource(icon)
        val alpha = if (option.isOn) 1f else 0.65f
        row.title.alpha = alpha
        row.icon.alpha = alpha
        row.off.isVisible = !option.isOn
        row.coin.isVisible = option.isOn && option.rate != null
        row.rate.isVisible = option.isOn && option.rate != null
        row.rate.text = "${option.rate}/m"
        // A tap on a call that is off does nothing.
        row.root.setOnClickListener {
            if (!option.isOn) return@setOnClickListener
            popup.dismiss()
            option.onClick()
        }
    }
}
