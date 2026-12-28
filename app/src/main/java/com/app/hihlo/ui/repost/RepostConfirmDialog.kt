package com.app.hihlo.ui.repost

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.Window
import android.widget.ImageView
import android.widget.TextView
import com.app.hihlo.R

/** Asks before a repost or its undo; [what] is "Thought", "Post" or "Clip" (Ajay screenshots 2026-12-28). */
object RepostConfirmDialog {

    fun show(context: Context, what: String, undo: Boolean, onYes: () -> Unit): Dialog {
        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_repost_confirm)
        dialog.findViewById<ImageView>(R.id.ivRepostIcon)
            .setImageResource(if (undo) R.drawable.ic_popup_repost_undo else R.drawable.ic_popup_repost)
        dialog.findViewById<TextView>(R.id.tvRepostTitle).text = if (undo) "Undo $what repost?" else "Repost this $what?"
        dialog.findViewById<TextView>(R.id.tvRepostMessage).text =
            if (undo) "It will be removed from your profile." else "Your followers will see it."
        dialog.findViewById<TextView>(R.id.btnRepostYes).apply {
            text = if (undo) "Undo" else "Repost"
            setOnClickListener {
                dialog.dismiss()
                onYes()
            }
        }
        dialog.findViewById<View>(R.id.btnRepostNo).setOnClickListener { dialog.dismiss() }
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val width = context.resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._205sdp)
            setLayout(width, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
            setDimAmount(0.56f)
        }
        dialog.show()
        return dialog
    }
}
