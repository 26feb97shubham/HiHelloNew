package com.app.hihlo.ui.chat

import android.app.Activity
import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import com.app.hihlo.R
import com.app.hihlo.databinding.DialogChatRowMenuBinding
import com.app.hihlo.databinding.ItemChatRowMenuBinding

/**
 * Long press on a chat (Ajay screenshots 2026-12-24, look 2026-12-28): the page is blurred and dark,
 * the chat stays clear with a thin white line, and the menu opens under it (above it near the
 * bottom of the screen).
 */
class ChatRowMenu(
    private val activity: Activity,
    /** The row that was pressed. */
    private val anchor: View,
    /** Whose chat it is, on top of the menu. */
    private val name: String,
    /** Makes a copy of the row that calls back when it is tapped. */
    private val rowCopy: (parent: ViewGroup, onTap: () -> Unit) -> View,
    /** Null leaves the line out. */
    private val unread: Option?,
    private val archive: Option?,
    private val request: Option?,
    private val delete: Option,
    /** In the Archived tab "Move to inbox" is the first line (Ajay 2026-12-28). */
    private val archiveFirst: Boolean = false,
) {
    class Option(val icon: Int, val title: String, val onClick: () -> Unit)

    fun show() {
        anchor.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        PageBlur.take(activity.window, PageBlur.STRONG) { picture ->
            if (!activity.isFinishing && !activity.isDestroyed && anchor.isAttachedToWindow) open(picture)
        }
    }

    private fun open(picture: Bitmap?) {
        val binding = DialogChatRowMenuBinding.inflate(activity.layoutInflater)
        val dialog = Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar)
        binding.blurredPage.setImageBitmap(picture)
        val row = rowCopy(binding.rowHolder) { dialog.dismiss() }
        // Rows have no card of their own: this one needs it over the blurred page.
        row.setBackgroundResource(R.drawable.bg_cx_row)
        row.foreground = ContextCompat.getDrawable(activity, R.drawable.fg_chat_row_selected)
        binding.rowHolder.addView(row)

        binding.chatName.text = name
        if (archiveFirst) binding.menu.apply {
            removeView(binding.archiveRow.root)
            addView(binding.archiveRow.root, indexOfChild(binding.unreadRow.root))
        }
        bind(binding.unreadRow, unread, dialog)
        bind(binding.archiveRow, archive, dialog)
        bind(binding.requestRow, request, dialog)
        bind(binding.deleteRow, delete, dialog)
        val red = Color.parseColor("#F9606B")
        binding.deleteRow.title.setTextColor(red)
        binding.deleteRow.icon.setColorFilter(red)
        binding.menuRoot.setOnClickListener { dialog.dismiss() }

        dialog.setContentView(binding.root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            WindowCompat.setDecorFitsSystemWindows(this, false)
            @Suppress("DEPRECATION")
            statusBarColor = Color.TRANSPARENT
            @Suppress("DEPRECATION")
            navigationBarColor = Color.TRANSPARENT
            isNavigationBarContrastEnforced = false
            attributes = attributes.apply {
                layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            setWindowAnimations(android.R.style.Animation_Toast)
        }
        binding.root.doOnPreDraw { place(binding, row) }
        dialog.show()
    }

    /** The row exactly over the real one, moved only if it or the menu would not fit. */
    private fun place(binding: DialogChatRowMenuBinding, row: View) {
        val root = binding.menuRoot
        val bars = ViewCompat.getRootWindowInsets(root)?.getInsets(WindowInsetsCompat.Type.systemBars())
        val gap = root.resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._7sdp)
        val top = (bars?.top ?: 0) + gap
        val bottom = root.height - (bars?.bottom ?: 0) - gap
        val anchorAt = IntArray(2).also(anchor::getLocationOnScreen)
        val rootAt = IntArray(2).also(root::getLocationOnScreen)
        val menuHeight = binding.menu.height

        var rowTop = (anchorAt[1] - rootAt[1]).coerceIn(top, (bottom - row.height).coerceAtLeast(top))
        val menuTop = when {
            rowTop + row.height + gap + menuHeight <= bottom -> rowTop + row.height + gap
            rowTop - gap - menuHeight >= top -> rowTop - gap - menuHeight
            else -> {
                rowTop = (bottom - menuHeight - gap - row.height).coerceAtLeast(top)
                rowTop + row.height + gap
            }
        }
        binding.rowHolder.translationY = rowTop.toFloat()
        binding.menu.translationY = menuTop.toFloat()
    }

    private fun bind(line: ItemChatRowMenuBinding, option: Option?, dialog: Dialog) {
        line.root.isVisible = option != null
        if (option == null) return
        line.icon.setImageResource(option.icon)
        line.title.text = option.title
        line.root.setOnClickListener {
            dialog.dismiss()
            option.onClick()
        }
    }
}
