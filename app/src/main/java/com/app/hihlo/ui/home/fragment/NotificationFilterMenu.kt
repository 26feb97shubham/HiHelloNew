package com.app.hihlo.ui.home.fragment

import android.graphics.Paint
import android.util.TypedValue
import android.view.LayoutInflater
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.isVisible
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentNotificationBinding
import com.app.hihlo.databinding.ItemNotificationFilterBinding

/**
 * The filter of the Notifications page (Ajay screenshots 2026-12-25): a header button with the
 * chosen name, and a menu under it. The chosen line has a blue gradient and a tick.
 */
class NotificationFilterMenu(
    private val binding: FragmentNotificationBinding,
    private val onOpen: (Boolean) -> Unit,
    private val onPick: (Int) -> Unit,
) {
    private var selected = 0
    private var isPrivate = false

    /** In the order of the tabs of AdapterNotification. */
    private val lines = listOf(
        R.drawable.ic_nf_all,
        R.drawable.ic_nf_following,
        R.drawable.ic_heart_outline_white,
        R.drawable.ic_clip_comment,
        R.drawable.ic_clip_gift,
        R.drawable.ic_repost_checked,
    ).mapIndexed { tab, icon ->
        ItemNotificationFilterBinding.inflate(LayoutInflater.from(binding.root.context), binding.filterLines, true).apply {
            this.icon.setImageResource(icon)
            root.setOnClickListener {
                close()
                onPick(tab)
            }
        }
    }

    private fun name(tab: Int) = when (tab) {
        0 -> "All"
        // A private account answers its follow requests there (Ajay 2026-12-24).
        1 -> if (isPrivate) "Requests" else "Following"
        2 -> "Likes"
        3 -> "Comments"
        4 -> "Gifts"
        else -> "Reposts"
    }

    init {
        binding.filterButton.setOnClickListener { if (binding.filterLayer.isVisible) close() else open() }
        binding.filterLayer.setOnClickListener { close() }
        fitTitle()
        show()
    }

    private fun open() {
        binding.filterLayer.isVisible = true
        binding.filterChevron.rotation = 180f
        onOpen(true)
    }

    fun close() {
        binding.filterLayer.isVisible = false
        binding.filterChevron.rotation = 0f
        onOpen(false)
    }

    fun select(tab: Int) {
        selected = tab
        show()
    }

    /** [waiting] = follow requests without an answer, only shown for a private account. */
    fun setRequests(isPrivate: Boolean, waiting: Int) {
        this.isPrivate = isPrivate
        lines[1].count.isVisible = isPrivate && waiting > 0
        lines[1].count.text = if (waiting > 99) "99+" else waiting.toString()
        show()
    }

    private fun show() {
        binding.filterText.text = name(selected)
        binding.filterButton.contentDescription = "Show: ${name(selected)}"
        lines.forEachIndexed { tab, line ->
            val chosen = tab == selected
            line.title.text = name(tab)
            line.title.typeface = ResourcesCompat.getFont(
                binding.root.context, if (chosen) R.font.app_font_bold else R.font.app_font_regular
            )
            if (chosen) line.root.setBackgroundResource(R.drawable.bg_nf_filter_selected) else line.root.background = null
            line.root.isSelected = chosen
            line.tick.isVisible = chosen
        }
    }

    /** On a narrow screen the title is smaller, for every filter the same, so it never changes with the choice. */
    private fun fitTitle() {
        val title = binding.headerTitle
        val screen = title.resources.displayMetrics
        val longest = lines.indices.maxOf { binding.filterText.paint.measureText(name(it)) }
        val room = screen.widthPixels - longest - BESIDE_TITLE_DP * screen.density
        val full = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, TITLE_SP, screen)
        val needed = Paint(title.paint).apply { textSize = full }.measureText(title.text.toString())
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, if (needed > room) (full * room / needed).coerceAtLeast(full * 0.65f) else full)
    }

    private companion object {
        const val TITLE_SP = 21f

        /** Header width without the title and the button's name: icons, margins and paddings of the layout. */
        const val BESIDE_TITLE_DP = 175f
    }
}
