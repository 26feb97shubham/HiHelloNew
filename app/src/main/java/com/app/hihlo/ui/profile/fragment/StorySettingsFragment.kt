package com.app.hihlo.ui.profile.fragment

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentStorySettingsBinding
import com.app.hihlo.databinding.ItemStorySettingRowBinding
import com.app.hihlo.utils.StorySettingsApi
import com.app.hihlo.utils.StorySettingsPrefs
import com.app.hihlo.utils.padForSystemBars

/**
 * Story Settings page (Settings drawer > Story Settings), built to Ajay's screenshot (2026-12-15).
 *
 * What works today:
 *  - Save to phone: phone-only; after a story upload succeeds the photo / video goes to the gallery.
 *  - Show viewers list: phone-only; shows / hides the views button on my own story.
 * Everything else needs the server (see StorySettingsApi). Until it exists those rows show what
 * the app does today and a tap says "coming soon"; nothing is saved, so nothing is faked.
 */
class StorySettingsFragment : Fragment() {

    private lateinit var binding: FragmentStorySettingsBinding

    /** Icon tile / glyph colours measured on the screenshot. */
    private enum class Tint(val tile: String, val glyph: String) {
        BLUE("#172D52", "#71B1F8"),
        AMBER("#46300A", "#F5CF5E"),
        TEAL("#0D383F", "#5FCFDD"),
        PINK("#460E31", "#F57AB9"),
        PURPLE("#321A4E", "#BB97FB"),
        GREY("#32323A", "#DBDBE3"),
        GREEN("#143C22", "#79C899")
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentStorySettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // Header below the status bar, list above the nav bar (shared helper, PR 162).
        binding.root.padForSystemBars()
        binding.backButton.setOnClickListener { findNavController().popBackStack() }
        bindRows()
    }

    private fun bindRows() {
        val b = binding
        val ctx = requireContext()

        // WHO CAN SEE YOUR STORY (server). Values = what the app does today.
        valueRow(b.rowAudience, R.drawable.ic_sst_eye, Tint.BLUE, "Story audience", "Who can view your stories", "Followers")
        valueRow(b.rowHideFrom, R.drawable.ic_sst_eye_off, Tint.BLUE, "Hide story from", "Hide from selected people", "None")
        valueRow(b.rowCloseFriends, R.drawable.ic_sst_star, Tint.AMBER, "Close friends", "Share stories only with them", "0", last = true)

        // REPLIES & GIFTS (server).
        valueRow(b.rowReplies, R.drawable.ic_sst_chat, Tint.TEAL, "Allow replies", "Who can reply to stories", "Everyone")
        serverSwitch(b.rowReactions, R.drawable.ic_sst_heart, Tint.PINK, "Allow reactions", "Quick emoji reactions", true)
        serverSwitch(b.rowGifts, R.drawable.ic_sst_gift, Tint.AMBER, "Allow gifts on story", "People can send you coin gifts", true, last = true)

        // SHARING (server).
        serverSwitch(b.rowSharing, R.drawable.ic_sst_share, Tint.PURPLE, "Allow sharing", "Others can share your story", false, last = true)

        // SAVE & ARCHIVE: archive = server, Save to phone = this phone.
        serverSwitch(b.rowArchive, R.drawable.ic_sst_archive, Tint.GREY, "Save to archive", "Keep stories after 24 hours", false)
        localSwitch(b.rowSaveToPhone, R.drawable.ic_sst_download, Tint.GREY, "Save to phone", "Download to gallery after posting",
            StorySettingsPrefs.saveToPhone(ctx), last = true) { StorySettingsPrefs.setSaveToPhone(ctx, it) }

        // VIEWERS: list = this phone, view count = server.
        localSwitch(b.rowShowViewers, R.drawable.ic_sst_eye, Tint.GREEN, "Show viewers list", "See who watched your story",
            StorySettingsPrefs.showViewers(ctx)) { StorySettingsPrefs.setShowViewers(ctx, it) }
        serverSwitch(b.rowHideViewCount, R.drawable.ic_sst_eye_off, Tint.GREEN, "Hide view count", "Others won't see your story views", false, last = true)
    }

    private fun base(v: ItemStorySettingRowBinding, icon: Int, tint: Tint, title: String, sub: String, last: Boolean) {
        v.tvTitle.text = title
        v.tvSubtitle.text = sub
        v.ivIcon.setImageResource(icon)
        v.ivIcon.imageTintList = ColorStateList.valueOf(Color.parseColor(tint.glyph))
        v.flTile.backgroundTintList = ColorStateList.valueOf(Color.parseColor(tint.tile))
        v.vDivider.isVisible = !last
    }

    /** Value + chevron row. The pickers need the server, so for now a tap says coming soon. */
    private fun valueRow(v: ItemStorySettingRowBinding, icon: Int, tint: Tint, title: String, sub: String, value: String, last: Boolean = false) {
        base(v, icon, tint, title, sub, last)
        v.tvState.isVisible = false
        v.swToggle.isVisible = false
        v.tvValue.isVisible = true
        v.ivChevron.isVisible = true
        v.tvValue.text = value
        v.clRow.setOnClickListener { needsServer(title) }
    }

    /** Switch saved on this phone only; it really changes what this phone does. */
    private fun localSwitch(
        v: ItemStorySettingRowBinding, icon: Int, tint: Tint, title: String, sub: String,
        on: Boolean, last: Boolean = false, save: (Boolean) -> Unit
    ) {
        base(v, icon, tint, title, sub, last)
        showSwitch(v, on)
        v.swToggle.setOnCheckedChangeListener { _, checked ->
            renderState(v)
            save(checked)
        }
        v.clRow.setOnClickListener { v.swToggle.toggle() }
    }

    /** Switch that needs the server: shows today's behaviour, can't be changed yet. */
    private fun serverSwitch(v: ItemStorySettingRowBinding, icon: Int, tint: Tint, title: String, sub: String, on: Boolean, last: Boolean = false) {
        base(v, icon, tint, title, sub, last)
        showSwitch(v, on)
        if (StorySettingsApi.READY) return // wire update-story-settings here once it exists
        // The switch itself must not move: it would look saved when it isn't.
        v.swToggle.isClickable = false
        v.swToggle.isFocusable = false
        v.clRow.setOnClickListener { needsServer(title) }
    }

    private fun showSwitch(v: ItemStorySettingRowBinding, on: Boolean) {
        v.tvValue.isVisible = false
        v.ivChevron.isVisible = false
        v.tvState.isVisible = true
        v.swToggle.isVisible = true
        v.swToggle.isChecked = on
        renderState(v)
    }

    private fun renderState(v: ItemStorySettingRowBinding) {
        val on = v.swToggle.isChecked
        v.tvState.text = if (on) "On" else "Off"
        v.tvState.setTextColor(Color.parseColor(if (on) "#4FD576" else "#A5A4AA"))
    }

    private fun needsServer(title: String) {
        Toast.makeText(requireContext(), "$title is coming soon", Toast.LENGTH_SHORT).show()
    }
}
