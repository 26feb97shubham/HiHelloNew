package com.app.hihlo.utils

import android.app.Dialog
import android.content.Context
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.app.hihlo.R
import com.google.android.material.button.MaterialButton

object BlockReportUserDialog {

    fun show(
        context: Context,
        anchorView: View? = null,
        onBlock: () -> Unit,
        onReport: () -> Unit,
        onCancel: (() -> Unit)? = null
    ) {
        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_block_report_user, null)
        val dialog = Dialog(context).apply {
            setContentView(dialogView)
            setCancelable(true)
            setCanceledOnTouchOutside(true)
        }

        dialog.setOnCancelListener {
            onCancel?.invoke()
        }

        val btnBlock = dialogView.findViewById<MaterialButton>(R.id.btnBlock)
        val btnReport = dialogView.findViewById<MaterialButton>(R.id.btnReport)
        val btnCancel = dialogView.findViewById<MaterialButton>(R.id.btnCancel)

        btnBlock.setOnClickListener {
            dialog.dismiss()
            onBlock()
        }

        btnReport.setOnClickListener {
            dialog.dismiss()
            onReport()
        }

        btnCancel.setOnClickListener {
            dialog.dismiss()
            onCancel?.invoke()
        }


        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            val displayMetrics = context.resources.displayMetrics
            val density = displayMetrics.uiDensity
            val width = (displayMetrics.widthPixels * 0.88).toInt()
            setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)

            if (anchorView != null) {
                val location = IntArray(2)
                anchorView.getLocationOnScreen(location)
                val anchorY = location[1]
                val anchorHeight = anchorView.height

                // Dialog estimated height (~200dp)
                val estimatedDialogHeight = (200 * density).toInt()
                val screenHeight = displayMetrics.heightPixels
                val topMargin = (6 * density).toInt()
                val minTop = (50 * density).toInt()
                val maxTop = screenHeight - estimatedDialogHeight - (70 * density).toInt()

                // If anchor is in upper half of screen, position below it; if lower half, position above it
                val targetY = if (anchorY + anchorHeight + estimatedDialogHeight <= screenHeight - (70 * density).toInt()) {
                    (anchorY + anchorHeight + topMargin).coerceIn(minTop, maxTop.coerceAtLeast(minTop))
                } else {
                    (anchorY - estimatedDialogHeight - topMargin).coerceIn(minTop, maxTop.coerceAtLeast(minTop))
                }

                setGravity(Gravity.TOP or Gravity.CENTER_HORIZONTAL)
                val params = attributes
                params.y = targetY
                attributes = params
            } else {
                setGravity(Gravity.CENTER)
            }
        }

        dialog.show()
    }
}
