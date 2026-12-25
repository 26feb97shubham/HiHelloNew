package com.app.hihlo.ui.chat

import android.app.Activity
import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.PixelCopy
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
 * Long press on a chat (Ajay screenshots 2026-12-24): the page is blurred, the chat stays clear
 * with a blue border, and the menu opens under it (above it near the bottom of the screen).
 */
class ChatRowMenu(
    private val activity: Activity,
    /** The row that was pressed. */
    private val anchor: View,
    /** Makes a copy of the row that calls back when it is tapped. */
    private val rowCopy: (parent: ViewGroup, onTap: () -> Unit) -> View,
    /** Null leaves the line out. */
    private val unread: Option?,
    private val archive: Option?,
    private val request: Option?,
    private val delete: Option,
) {
    class Option(val icon: Int, val title: String, val subtitle: String, val onClick: () -> Unit)

    fun show() {
        anchor.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        takePicture { picture ->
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

        bind(binding.unreadRow, unread, dialog)
        bind(binding.archiveRow, archive, dialog)
        bind(binding.requestRow, request, dialog)
        bind(binding.deleteRow, delete, dialog)
        val red = Color.parseColor("#FF5F5A")
        binding.deleteRow.title.setTextColor(red)
        binding.deleteRow.icon.setColorFilter(red)
        binding.menuDivider.isVisible = unread != null || archive != null || request != null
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
        line.subtitle.text = option.subtitle
        line.root.setOnClickListener {
            dialog.dismiss()
            option.onClick()
        }
    }

    // ── Blurred picture of the page (window blur is missing or off on many phones) ───────────

    private fun takePicture(onDone: (Bitmap?) -> Unit) {
        val decor = activity.window.decorView
        try {
            val page = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
            PixelCopy.request(activity.window, page, { result ->
                onDone(if (result == PixelCopy.SUCCESS) blur(page) else null)
            }, Handler(Looper.getMainLooper()))
        } catch (e: Exception) {
            Log.e("ChatRowMenu", "page picture failed", e)
            onDone(null)
        }
    }

    /** Works on a small copy, so it is quick and looks the same on every screen size. */
    private fun blur(page: Bitmap): Bitmap {
        var small = page
        while (small.width > BLUR_WIDTH) {
            val width = (small.width / 2).coerceAtLeast(BLUR_WIDTH)
            small = Bitmap.createScaledBitmap(small, width, (small.height.toLong() * width / small.width).toInt().coerceAtLeast(1), true)
        }
        val w = small.width
        val h = small.height
        val from = IntArray(w * h).also { small.getPixels(it, 0, w, 0, 0, w, h) }
        val to = IntArray(w * h)
        repeat(3) {
            average(from, to, w, h, 1, w)
            average(to, from, h, w, w, 1)
        }
        return Bitmap.createBitmap(from, w, h, Bitmap.Config.ARGB_8888)
    }

    /** Each pixel becomes the average of itself and [RADIUS] neighbours on both sides of its line. */
    private fun average(from: IntArray, to: IntArray, length: Int, lines: Int, step: Int, lineStep: Int) {
        for (line in 0 until lines) for (i in 0 until length) {
            var r = 0
            var g = 0
            var b = 0
            for (k in -RADIUS..RADIUS) {
                val color = from[line * lineStep + (i + k).coerceIn(0, length - 1) * step]
                r += color shr 16 and 0xFF
                g += color shr 8 and 0xFF
                b += color and 0xFF
            }
            val n = 2 * RADIUS + 1
            to[line * lineStep + i * step] = Color.rgb(r / n, g / n, b / n)
        }
    }

    private companion object {
        const val BLUR_WIDTH = 180
        const val RADIUS = 1
    }
}
