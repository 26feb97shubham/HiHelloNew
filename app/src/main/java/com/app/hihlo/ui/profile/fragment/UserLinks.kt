package com.app.hihlo.ui.profile.fragment

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.ColorInt
import androidx.core.content.res.ResourcesCompat
import androidx.core.net.toUri
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.DialogNoLinkBinding
import com.app.hihlo.databinding.ItemLinkRowBinding
import com.app.hihlo.databinding.SheetUserLinksBinding
import com.app.hihlo.model.get_profile.ServerProfileLink
import com.app.hihlo.utils.ProfileLinkItem
import com.app.hihlo.utils.SocialLinkPrefs
import com.app.hihlo.utils.SolidSheet
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.intuit.sdp.R as Sdp

/**
 * Links on a profile (Ajay screenshots 2026-12-26): round icons, a sheet where a tap opens the
 * link, or "No link available". My own profile shows the same icons beside its Edit button.
 */
object UserLinks {

    private const val MAX_ICONS = 3
    private const val SHEET_COLOR = 0xFF111111.toInt()

    /**
     * What the server sent. It has no links yet: until then the ones this phone knows, which is
     * only another account of the same phone.
     */
    fun of(context: Context, userId: String, sent: List<ServerProfileLink>?): List<ProfileLinkItem> {
        if (sent == null) return SocialLinkPrefs.savedLinks(context, userId)
        return sent.mapNotNull { link ->
            val url = link.url?.trim().orEmpty()
            if (url.isEmpty()) return@mapNotNull null
            val platform = link.platform?.lowercase().orEmpty()
            ProfileLinkItem(
                url = SocialLinkPrefs.normalizeUrl(url),
                title = link.title.orEmpty(),
                iconType = if (platform == "website") LinkPlatform.WEBSITE.key else platform,
                customImageUri = link.photo?.takeIf { it.isNotBlank() }?.let { SocialLinkPrefs.normalizeUrl(it) }
            )
        }
    }

    /** Up to three overlapping icons, the first on top, and "+n" for the others. [ringColor] = what is behind them. */
    fun showIcons(icons: FrameLayout, more: TextView, links: List<ProfileLinkItem>, @ColorInt ringColor: Int? = null) {
        icons.removeAllViews()
        val size = icons.resources.getDimensionPixelSize(Sdp.dimen._18sdp)
        val ring = icons.resources.getDimensionPixelSize(Sdp.dimen._1sdp)
        val step = icons.resources.getDimensionPixelSize(Sdp.dimen._15sdp)
        links.take(MAX_ICONS).withIndex().reversed().forEach { (i, link) ->
            val icon = ImageView(icons.context).apply {
                setBackgroundResource(R.drawable.bg_link_ring)
                ringColor?.let { backgroundTintList = ColorStateList.valueOf(it) }
                setPadding(ring, ring, ring, ring)
                showLinkIcon(LinkPlatform.of(link), link, round = true)
            }
            icons.addView(icon, FrameLayout.LayoutParams(size, size, Gravity.CENTER_VERTICAL).apply { marginStart = i * step })
        }
        more.isVisible = links.size > MAX_ICONS
        more.text = "+${links.size - MAX_ICONS}"
    }

    fun open(context: Context, links: List<ProfileLinkItem>) {
        if (links.isEmpty()) showNoLink(context) else showSheet(context, links)
    }

    private fun showSheet(context: Context, links: List<ProfileLinkItem>) {
        val binding = SheetUserLinksBinding.inflate(LayoutInflater.from(context))
        binding.links.adapter = LinksAdapter(links)
        val dialog = BottomSheetDialog(context, R.style.CustomBottomSheetDialogTheme)
        dialog.setContentView(binding.root)
        dialog.behavior.maxHeight = context.resources.displayMetrics.heightPixels * 9 / 10
        dialog.show()
        SolidSheet.apply(dialog, SHEET_COLOR, context.resources.getDimension(Sdp.dimen._15sdp))
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
    }

    private fun showNoLink(context: Context) {
        val binding = DialogNoLinkBinding.inflate(LayoutInflater.from(context))
        val popup = Dialog(context)
        popup.requestWindowFeature(Window.FEATURE_NO_TITLE)
        popup.setContentView(binding.root)
        popup.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(context.resources.getDimensionPixelSize(Sdp.dimen._217sdp), ViewGroup.LayoutParams.WRAP_CONTENT)
            setDimAmount(0.6f)
        }
        binding.ok.setOnClickListener { popup.dismiss() }
        popup.show()
    }

    private class LinksAdapter(private val links: List<ProfileLinkItem>) : RecyclerView.Adapter<LinksAdapter.Row>() {
        class Row(val binding: ItemLinkRowBinding) : RecyclerView.ViewHolder(binding.root)

        override fun getItemCount() = links.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Row {
            val binding = ItemLinkRowBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            binding.root.updateLayoutParams { height = parent.resources.getDimensionPixelSize(Sdp.dimen._87sdp) / 2 }
            binding.name.typeface = ResourcesCompat.getFont(parent.context, R.font.app_font_bold)
            binding.action.setImageResource(R.drawable.ic_link_open)
            binding.action.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            return Row(binding)
        }

        override fun onBindViewHolder(holder: Row, position: Int) {
            val link = links[position]
            val kind = LinkPlatform.of(link)
            holder.binding.apply {
                icon.showLinkIcon(kind, link)
                name.text = link.title.ifBlank { kind.label }
                url.text = link.shownUrl()
                line.isVisible = position != links.lastIndex
                root.setOnClickListener { openLink(it.context, link.url) }
            }
        }

        private fun openLink(context: Context, url: String) {
            // normalizeUrl makes everything a web link, so a profile can never start another kind of screen.
            val uri = SocialLinkPrefs.normalizeUrl(url).toUri()
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                .onFailure { Toast.makeText(context, "Couldn't open this link.", Toast.LENGTH_SHORT).show() }
        }
    }
}
