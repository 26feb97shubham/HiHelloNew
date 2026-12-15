package com.app.hihlo.utils

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.Window
import com.app.hihlo.databinding.DialogDeleteAllNotificationsBinding

/**
 * "Delete all notifications?" popup (dialog_delete_all_notifications.xml), built to
 * Ajay's screenshot of 2026-12-15. Cancel, Back and a tap outside the card close it.
 * Delete closes it and runs onDelete (the caller makes the notification-delete call).
 */
object DeleteAllNotificationsDialog {

    fun show(context: Context, onDelete: () -> Unit): Dialog {
        val binding = DialogDeleteAllNotificationsBinding.inflate(LayoutInflater.from(context))
        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(binding.root)
        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setDimAmount(0.6f)
        }
        // The window is full width; the side padding is part of the layout, so a tap
        // there must close the popup like a tap anywhere else outside the card.
        binding.root.setOnClickListener { dialog.dismiss() }
        binding.btnCancel.setOnClickListener { dialog.dismiss() }
        binding.btnDelete.setOnClickListener {
            dialog.dismiss()
            onDelete()
        }
        dialog.show()
        return dialog
    }
}
