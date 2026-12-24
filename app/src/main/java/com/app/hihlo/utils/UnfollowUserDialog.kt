package com.app.hihlo.utils

import android.app.Dialog
import android.content.Context
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.AppCompatImageView
import androidx.appcompat.widget.AppCompatTextView
import com.app.hihlo.R
import com.bumptech.glide.Glide
import com.google.android.material.card.MaterialCardView

object UnfollowUserDialog {

    fun show(
        context: Context,
        username: String? = null,
        profileImage: String? = null,
        /** Taking back a follow request that is still waiting (private account). */
        cancelRequest: Boolean = false,
        onConfirm: () -> Unit
    ) {
        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_unfollow_user, null)
        val dialog = Dialog(context).apply {
            setContentView(dialogView)
            setCancelable(true)
            setCanceledOnTouchOutside(true)
        }

        val tvTitle = dialogView.findViewById<AppCompatTextView>(R.id.tvUnfollowTitle)
        val tvDesc = dialogView.findViewById<AppCompatTextView>(R.id.tvUnfollowDesc)
        val cardProfile = dialogView.findViewById<MaterialCardView>(R.id.cardProfileImage)
        val ivProfile = dialogView.findViewById<AppCompatImageView>(R.id.ivUserProfile)
        val btnUnfollow = dialogView.findViewById<AppCompatTextView>(R.id.btnUnfollow)
        val btnCancel = dialogView.findViewById<AppCompatTextView>(R.id.btnCancel)

        val cleanUsername = username?.trim()
        if (!cleanUsername.isNullOrEmpty()) {
            val displayName = if (cleanUsername.startsWith("@")) cleanUsername else cleanUsername
            tvTitle.text = "Unfollow $displayName?"
        } else {
            tvTitle.text = "Unfollow this user?"
        }

        tvDesc.text = "You'll be removed from their followers."
        if (cancelRequest) {
            tvTitle.text = "Cancel follow request?"
            tvDesc.text = "You can send a new request any time."
            btnUnfollow.text = "Cancel request"
            btnCancel.text = "Close"
        }

        if (!profileImage.isNullOrEmpty()) {
            cardProfile.visibility = View.VISIBLE
            Glide.with(context)
                .load(profileImage)
                .placeholder(R.drawable.sample_profile)
                .error(R.drawable.sample_profile)
                .into(ivProfile)
        } else {
            cardProfile.visibility = View.GONE
        }

        btnUnfollow.setOnClickListener {
            dialog.dismiss()
            onConfirm()
        }

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        dialog.window?.let { window ->
            window.setBackgroundDrawableResource(android.R.color.transparent)
            val width = (context.resources.displayMetrics.widthPixels * 0.80).toInt()
            window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
            window.setGravity(Gravity.CENTER)
        }

        dialog.show()
    }
}
