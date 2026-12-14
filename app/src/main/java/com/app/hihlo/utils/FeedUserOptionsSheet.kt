package com.app.hihlo.utils

import android.content.Context
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import com.app.hihlo.R
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetDialog

/**
 * 3-dots on someone else's post (Home feed) or profile: Instagram-style bottom sheet in the
 * Delete Story popup's look, with three options: About this account, Block, Report.
 * Block and Report first show a confirmation popup (same design as Delete Story).
 */
object FeedUserOptionsSheet {

    fun show(
        context: Context,
        name: String?,
        handle: String?,
        profileImage: String?,
        /** null hides the row (e.g. already on that person's profile). */
        onAboutAccount: (() -> Unit)?,
        onBlockConfirmed: () -> Unit,
        onReportConfirmed: () -> Unit,
        onClosed: () -> Unit
    ) {
        val sheet = BottomSheetDialog(context, R.style.UserOptionsSheetTheme)
        // Ajay 2026-12-14: sheet colour runs down behind the phone's nav buttons (no gap).
        com.app.hihlo.utils.SheetChrome.flushToBottom(sheet, Color.parseColor("#16161F"))
        val content = LayoutInflater.from(context).inflate(R.layout.sheet_feed_user_options, null)

        val displayName = name?.trim().orEmpty().ifEmpty { handle?.trim().orEmpty() }
        val cleanHandle = handle?.trim().orEmpty().removePrefix("@")
        content.findViewById<TextView>(R.id.tvOptionsUserName).apply {
            text = displayName
            visibility = if (displayName.isEmpty()) View.GONE else View.VISIBLE
        }
        content.findViewById<TextView>(R.id.tvOptionsUserHandle).apply {
            text = "@$cleanHandle"
            visibility = if (cleanHandle.isEmpty() || cleanHandle == displayName) View.GONE else View.VISIBLE
        }
        val ivPic = content.findViewById<ImageView>(R.id.ivOptionsUserPic)
        if (!profileImage.isNullOrBlank()) {
            Glide.with(context).load(profileImage)
                .placeholder(R.drawable.profile_placeholder)
                .error(R.drawable.profile_placeholder)
                .into(ivPic)
        }

        // Something else (profile, confirm popup) takes over after these, so the
        // feed video is resumed only when the sheet is simply closed.
        var handedOff = false
        if (onAboutAccount == null) {
            content.findViewById<View>(R.id.rowAboutAccount).visibility = View.GONE
            content.findViewById<View>(R.id.dividerAboutAccount).visibility = View.GONE
        } else {
            content.findViewById<View>(R.id.rowAboutAccount).setOnClickListener {
                handedOff = true
                sheet.dismiss()
                onAboutAccount()
            }
        }
        content.findViewById<View>(R.id.rowBlock).setOnClickListener {
            handedOff = true
            sheet.dismiss()
            val who = displayName.ifEmpty { "this account" }
            DeleteConfirmDialog.show(
                context,
                title = "Block $who?",
                message = "They won't be able to find your profile, posts or story. They won't be notified that you blocked them.",
                yesText = "Block",
                iconRes = R.drawable.ic_confirm_block_white,
                onDismissWithoutDelete = onClosed,
                onYes = onBlockConfirmed
            )
        }
        content.findViewById<View>(R.id.rowReport).setOnClickListener {
            handedOff = true
            sheet.dismiss()
            val who = displayName.ifEmpty { "this account" }
            DeleteConfirmDialog.show(
                context,
                title = "Report $who?",
                message = "Your report is anonymous. Next, choose why you are reporting this account.",
                yesText = "Report",
                iconRes = R.drawable.ic_confirm_report_white,
                onDismissWithoutDelete = onClosed,
                onYes = onReportConfirmed
            )
        }

        sheet.setContentView(content)
        // Transparent behind the card: no grey dim, no grey/white sheet container
        // (it showed at the rounded corners and under the card), and the
        // navigation bar strip takes the card colour.
        (content.parent as? View)?.apply {
            setBackgroundColor(Color.TRANSPARENT)
            backgroundTintList = null
        }
        sheet.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            ?.setBackgroundColor(Color.TRANSPARENT)
        sheet.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0f)
            navigationBarColor = Color.parseColor("#16161F")
        }
        sheet.setOnDismissListener { if (!handedOff) onClosed() }
        sheet.show()
    }
}
