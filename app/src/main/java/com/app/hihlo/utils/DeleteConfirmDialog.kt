package com.app.hihlo.utils

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.ImageView
import android.widget.TextView
import com.app.hihlo.R

/**
 * Delete confirmation popup with the same design as the "Delete Story?" popup
 * (dialog_delete_story.xml): dark card, pink border, icon in a pink box, No / Yes.
 * Also used for Block / Report confirmations (pass iconRes and button texts).
 */
object DeleteConfirmDialog {

    fun show(
        context: Context,
        title: String,
        message: String,
        yesText: String = "Yes, Delete",
        noText: String = "No",
        iconRes: Int = R.drawable.ic_story_trash,
        onDismissWithoutDelete: (() -> Unit)? = null,
        onYes: () -> Unit
    ): Dialog {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_delete_story, null)
        view.findViewById<TextView>(R.id.tvDeleteTitle).text = title
        view.findViewById<TextView>(R.id.tvDeleteMessage).text = message
        view.findViewById<TextView>(R.id.btnDeleteYes).text = yesText
        view.findViewById<TextView>(R.id.btnDeleteNo).text = noText
        view.findViewById<ImageView>(R.id.ivDeleteIcon).setImageResource(iconRes)

        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(view)
        dialog.setCancelable(true)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(
                (context.resources.displayMetrics.widthPixels * 0.86f).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setDimAmount(0.55f)
        }
        var deleting = false
        view.findViewById<View>(R.id.ivDeleteClose).setOnClickListener { dialog.dismiss() }
        view.findViewById<View>(R.id.btnDeleteNo).setOnClickListener { dialog.dismiss() }
        view.findViewById<View>(R.id.btnDeleteYes).setOnClickListener {
            deleting = true
            dialog.dismiss()
            onYes()
        }
        dialog.setOnDismissListener { if (!deleting) onDismissWithoutDelete?.invoke() }
        dialog.show()
        return dialog
    }
}
