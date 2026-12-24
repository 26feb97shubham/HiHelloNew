package com.app.hihlo.ui.chat

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.ImageView
import androidx.annotation.DimenRes
import androidx.core.view.isVisible
import com.app.hihlo.R
import com.app.hihlo.databinding.DialogDeleteChatBinding
import com.app.hihlo.databinding.DialogDeleteChatConfirmBinding
import com.app.hihlo.model.get_profile.UserDetailsX
import com.app.hihlo.utils.PlaceName
import com.bumptech.glide.Glide

/** Delete a chat: for everyone or for me, then "are you sure" (Ajay screenshots 2026-12-24). */
object ChatDeleteDialogs {

    fun show(context: Context, user: UserDetailsX, onDelete: (everyone: Boolean) -> Unit) {
        val binding = DialogDeleteChatBinding.inflate(LayoutInflater.from(context))
        val dialog = dialog(context, binding.root, com.intuit.sdp.R.dimen._250sdp)
        loadPhoto(binding.photo, user)
        binding.onlineStatus.setImageResource(
            if (user.user_live_status == "1") R.drawable.ic_chat_dot_online else R.drawable.ic_chat_dot_offline
        )
        binding.title.text = "Delete chat with ${nameOf(user)}?"
        binding.forMeText.text = "Deleted only for you. ${nameOf(user)} will still have it."
        binding.forEveryone.setOnClickListener {
            dialog.dismiss()
            confirm(context, user, everyone = true, onDelete)
        }
        binding.forMe.setOnClickListener {
            dialog.dismiss()
            confirm(context, user, everyone = false, onDelete)
        }
        binding.cancel.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private fun confirm(context: Context, user: UserDetailsX, everyone: Boolean, onDelete: (everyone: Boolean) -> Unit) {
        val binding = DialogDeleteChatConfirmBinding.inflate(LayoutInflater.from(context))
        val dialog = dialog(context, binding.root, com.intuit.sdp.R.dimen._239sdp)
        loadPhoto(binding.photo, user)
        binding.name.text = nameOf(user)
        binding.nameTick.isVisible = user.isCreator == 1
        val place = PlaceName.pretty(
            listOfNotNull(user.city, user.country).filter { it.isNotBlank() && !it.equals("null", true) }.joinToString(", ")
        )
        binding.about.text = listOfNotNull(user.username?.takeIf { it.isNotBlank() }?.let { "@$it" }, place.takeIf { it.isNotBlank() })
            .joinToString("  \u00B7  ")
        binding.about.isVisible = binding.about.text.isNotEmpty()
        binding.title.text = if (everyone) "Delete for everyone?" else "Delete for me?"
        binding.message.text = if (everyone) "This whole chat will be permanently\ndeleted for both of you."
            else "This chat will be deleted only for you.\n${nameOf(user)} will still be able to see it."
        binding.cancel.setOnClickListener { dialog.dismiss() }
        binding.delete.setOnClickListener {
            dialog.dismiss()
            onDelete(everyone)
        }
        dialog.show()
    }

    private fun nameOf(user: UserDetailsX) = user.name?.takeIf { it.isNotBlank() } ?: user.username.orEmpty()

    private fun loadPhoto(view: ImageView, user: UserDetailsX) {
        Glide.with(view).load(user.profileImage ?: user.profile_image)
            .placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder)
            .dontAnimate().into(view)
    }

    private fun dialog(context: Context, content: View, @DimenRes width: Int) = Dialog(context).apply {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(content)
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(context.resources.getDimensionPixelSize(width), ViewGroup.LayoutParams.WRAP_CONTENT)
            setDimAmount(0.6f)
        }
    }
}
