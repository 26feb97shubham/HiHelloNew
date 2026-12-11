package com.app.hihlo.ui.profile.fragment

import com.app.hihlo.utils.uiDensity
import android.app.Dialog
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.cardview.widget.CardView
import com.app.hihlo.R
import com.app.hihlo.databinding.BottomSheetLinksBinding
import com.app.hihlo.utils.ProfileLinkItem
import com.app.hihlo.utils.SocialLinkPrefs
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class LinksBottomSheet : BottomSheetDialogFragment() {

    companion object {
        private const val ARG_USER_ID = "arg_user_id"

        fun newInstance(userId: String): LinksBottomSheet {
            return LinksBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_USER_ID, userId)
                }
            }
        }
    }

    private var _binding: BottomSheetLinksBinding? = null
    private val binding get() = _binding!!

    private val targetUserId: String get() = arguments?.getString(ARG_USER_ID) ?: ""

    var onLinksChanged: (() -> Unit)? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetLinksBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        dialog.setOnShowListener {
            val bottomSheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            if (bottomSheet != null) {
                val behavior = BottomSheetBehavior.from(bottomSheet)
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.skipCollapsed = true
            }
        }
        return dialog
    }

    private val availablePlatforms = listOf(
        "web", "instagram", "youtube", "threads", "x",
        "facebook", "linkedin", "snapchat", "tiktok", "pinterest", "github"
    )
    private var currentSelectedPlatform = "web"

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnBackLinks.setOnClickListener { dismiss() }
        binding.btnDoneLinks.setOnClickListener { dismiss() }

        setupInlineAddRow()
        renderLinksList()
    }

    private fun setupInlineAddRow() {
        val ctx = context ?: return
        
        // Setup platform icons horizontally
        binding.platformIconsContainer.removeAllViews()
        for (platform in availablePlatforms) {
            val iconView = ImageView(ctx).apply {
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    (40f * resources.displayMetrics.uiDensity).toInt(),
                    (40f * resources.displayMetrics.uiDensity).toInt()
                ).apply {
                    marginEnd = (12f * resources.displayMetrics.uiDensity).toInt()
                }
                val padding = (8f * resources.displayMetrics.uiDensity).toInt()
                setPadding(padding, padding, padding, padding)
                setBackgroundResource(R.drawable.background_round_corners)
                val meta = SocialLinkPrefs.getPlatformMeta(platform)
                setImageResource(meta.iconRes)
                
                if (meta.isDarkIcon) {
                    setColorFilter(0xFF000000.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
                } else {
                    setColorFilter(0xFFFFFFFF.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
                }
                
                backgroundTintList = android.content.res.ColorStateList.valueOf(meta.bgColor)
                
                setOnClickListener {
                    selectPlatform(platform)
                    binding.platformSelectorScroll.visibility = View.GONE
                }
            }
            binding.platformIconsContainer.addView(iconView)
        }
        
        binding.btnSelectPlatform.setOnClickListener {
            val isVisible = binding.platformSelectorScroll.visibility == View.VISIBLE
            binding.platformSelectorScroll.visibility = if (isVisible) View.GONE else View.VISIBLE
        }
        
        binding.etInlineUrl.addTextChangedListener(object: android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val url = s?.toString() ?: ""
                binding.btnSaveInlineLink.visibility = if (url.isNotBlank()) View.VISIBLE else View.GONE
                
                if (url.length > 5) {
                    val detected = SocialLinkPrefs.detectPlatform(url)
                    if (detected != "web" && currentSelectedPlatform == "web") {
                        selectPlatform(detected)
                    }
                }
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        
        binding.btnSaveInlineLink.setOnClickListener {
            val url = binding.etInlineUrl.text.toString().trim()
            if (url.isNotEmpty()) {
                val links = SocialLinkPrefs.loadLinks(ctx, targetUserId).toMutableList()
                val newItem = ProfileLinkItem(
                    url = url,
                    title = SocialLinkPrefs.getDefaultTitleForPlatform(currentSelectedPlatform, url),
                    iconType = currentSelectedPlatform
                )
                links.add(newItem)
                SocialLinkPrefs.saveLinks(ctx, targetUserId, links)
                
                binding.etInlineUrl.setText("")
                selectPlatform("web")
                binding.platformSelectorScroll.visibility = View.GONE
                
                renderLinksList()
                onLinksChanged?.invoke()
            }
        }
        
        selectPlatform("web")
    }

    private fun selectPlatform(platform: String) {
        currentSelectedPlatform = platform
        if (platform == "web") {
            binding.ivSelectedPlatform.setImageResource(R.drawable.ic_plus_white)
            binding.ivSelectedPlatform.setColorFilter(0xFFFFFFFF.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
            binding.btnSelectPlatform.backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF262626.toInt())
        } else {
            val meta = SocialLinkPrefs.getPlatformMeta(platform)
            binding.ivSelectedPlatform.setImageResource(meta.iconRes)
            if (meta.isDarkIcon) {
                binding.ivSelectedPlatform.setColorFilter(0xFF000000.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
            } else {
                binding.ivSelectedPlatform.setColorFilter(0xFFFFFFFF.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
            }
            binding.btnSelectPlatform.backgroundTintList = android.content.res.ColorStateList.valueOf(meta.bgColor)
        }
    }

    private fun renderLinksList() {
        val ctx = context ?: return
        val links = SocialLinkPrefs.loadLinks(ctx, targetUserId)
        binding.linksContainer.removeAllViews()

        if (links.isEmpty()) {
            binding.tvEmptyLinks.visibility = View.VISIBLE
        } else {
            binding.tvEmptyLinks.visibility = View.GONE

            links.forEach { item ->
                val itemView = LayoutInflater.from(ctx).inflate(R.layout.item_profile_link, binding.linksContainer, false)

                val iconCard = itemView.findViewById<CardView>(R.id.iconCard)
                val ivPlatform = itemView.findViewById<ImageView>(R.id.ivPlatformIcon)
                val ivCustom = itemView.findViewById<ImageView>(R.id.ivCustomImage)
                val tvTitle = itemView.findViewById<TextView>(R.id.tvLinkTitle)
                val tvUrl = itemView.findViewById<TextView>(R.id.tvLinkUrl)
                val tvPrimary = itemView.findViewById<TextView>(R.id.tvPrimaryBadge)

                tvTitle.text = if (item.title.isNotBlank()) item.title else item.getDisplayDomain()
                tvUrl.text = item.getDisplayDomain()

                if (item.isPrimary) {
                    tvPrimary.visibility = View.VISIBLE
                } else {
                    tvPrimary.visibility = View.GONE
                }

                if (item.customImageUri != null) {
                    ivCustom.visibility = View.VISIBLE
                    ivPlatform.visibility = View.GONE
                    Glide.with(ctx).load(Uri.parse(item.customImageUri)).into(ivCustom)
                    iconCard.setCardBackgroundColor(0xFF222222.toInt())
                } else {
                    ivCustom.visibility = View.GONE
                    ivPlatform.visibility = View.VISIBLE
                    val meta = SocialLinkPrefs.getPlatformMeta(item.iconType)
                    ivPlatform.setImageResource(meta.iconRes)
                    if (meta.isDarkIcon) {
                        ivPlatform.setColorFilter(0xFF000000.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
                    } else {
                        ivPlatform.setColorFilter(0xFFFFFFFF.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
                    }
                    iconCard.setCardBackgroundColor(meta.bgColor)
                }

                itemView.setOnClickListener {
                    openAddEditLink(item.id)
                }

                binding.linksContainer.addView(itemView)
            }
        }
    }

    private fun openAddEditLink(linkId: String?) {
        val formSheet = AddEditLinkBottomSheet.newInstance(targetUserId, linkId)
        formSheet.onSaved = {
            renderLinksList()
            onLinksChanged?.invoke()
        }
        formSheet.onDeleted = {
            renderLinksList()
            onLinksChanged?.invoke()
        }
        formSheet.show(childFragmentManager, "AddEditLinkSheet")
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
