package com.app.hihlo.ui.profile.fragment

import com.app.hihlo.utils.uiDensity
import com.app.hihlo.utils.UiScale
import android.app.Dialog
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.widget.doAfterTextChanged
import com.app.hihlo.R
import com.app.hihlo.databinding.BottomSheetAddEditLinkBinding
import com.app.hihlo.utils.ProfileLinkItem
import com.app.hihlo.utils.SocialLinkPrefs
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.UUID

class AddEditLinkBottomSheet : BottomSheetDialogFragment() {

    companion object {
        private const val ARG_USER_ID = "arg_user_id"
        private const val ARG_LINK_ID = "arg_link_id"

        fun newInstance(userId: String, linkId: String? = null): AddEditLinkBottomSheet {
            return AddEditLinkBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_USER_ID, userId)
                    putString(ARG_LINK_ID, linkId)
                }
            }
        }
    }

    private var _binding: BottomSheetAddEditLinkBinding? = null
    private val binding get() = _binding!!

    private val targetUserId: String get() = arguments?.getString(ARG_USER_ID) ?: ""
    private val editLinkId: String? get() = arguments?.getString(ARG_LINK_ID)

    var onSaved: ((ProfileLinkItem) -> Unit)? = null
    var onDeleted: ((String) -> Unit)? = null

    private var currentLink = ProfileLinkItem()
    private var isUserCustomIcon = false

    private val galleryPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            currentLink.customImageUri = uri.toString()
            currentLink.iconType = "custom"
            isUserCustomIcon = true
            updateIconDisplay()
            updatePreview()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetAddEditLinkBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun getTheme(): Int = R.style.CustomBottomSheetDialogTheme

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        dialog.window?.let { window ->
            androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
            window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(0f)
            window.setBackgroundDrawableResource(android.R.color.transparent)
            val params = window.attributes
            params.dimAmount = 0f
            params.flags = params.flags and android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND.inv()
            window.attributes = params
        }
        dialog.setOnShowListener {
            val bottomSheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            if (bottomSheet != null) {
                bottomSheet.setBackgroundColor(android.graphics.Color.TRANSPARENT)
                val behavior = BottomSheetBehavior.from(bottomSheet)
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.skipCollapsed = true
            }
        }
        return dialog
    }

    override fun onStart() {
        super.onStart()
        dialog?.let { d ->
            val bottomSheet = d.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            bottomSheet?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            bottomSheet?.background = null
            (bottomSheet?.parent as? View)?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val existingLinks = SocialLinkPrefs.loadLinks(requireContext(), targetUserId)
        val existing = existingLinks.find { it.id == editLinkId }

        if (existing != null) {
            currentLink = existing.copy()
            binding.tvFormTitle.text = "Edit link"
            binding.btnRemoveLink.visibility = View.VISIBLE
            if (currentLink.iconType == "custom" || currentLink.customImageUri != null) {
                isUserCustomIcon = true
            }
        } else {
            currentLink = ProfileLinkItem(id = UUID.randomUUID().toString())
            binding.tvFormTitle.text = "Add link"
            binding.btnRemoveLink.visibility = View.GONE
        }

        binding.etUrl.setText(currentLink.url)
        binding.switchPrimaryLink.isChecked = currentLink.isPrimary

        updateIconDisplay()
        updatePreview()

        binding.btnBackForm.setOnClickListener { dismiss() }
        binding.cardIconPicker.setOnClickListener { showIconSelectionDialog() }

        binding.btnClearUrl.setOnClickListener {
            binding.etUrl.setText("")
        }

        binding.etUrl.doAfterTextChanged { s ->
            val text = s?.toString()?.trim() ?: ""
            binding.btnClearUrl.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
            currentLink.url = text

            if (!isUserCustomIcon) {
                val detected = SocialLinkPrefs.detectPlatform(text)
                currentLink.iconType = detected
                updateIconDisplay()
            }

            updatePreview()
        }

        binding.switchPrimaryLink.setOnCheckedChangeListener { _, isChecked ->
            currentLink.isPrimary = isChecked
        }

        binding.btnSaveFormCheck.setOnClickListener { saveAndDismiss() }
        binding.btnSaveFormText.setOnClickListener { saveAndDismiss() }
        binding.btnSaveForm.setOnClickListener { saveAndDismiss() }

        binding.btnRemoveLink.setOnClickListener {
            deleteAndDismiss()
        }
    }

    private fun updateIconDisplay() {
        val ctx = context ?: return
        if (currentLink.customImageUri != null) {
            binding.ivCustomImageLarge.visibility = View.VISIBLE
            binding.ivPlatformIconLarge.visibility = View.GONE
            Glide.with(ctx).load(Uri.parse(currentLink.customImageUri)).into(binding.ivCustomImageLarge)
            binding.iconCardDisplay.setCardBackgroundColor(0xFF222222.toInt())
        } else {
            binding.ivCustomImageLarge.visibility = View.GONE
            binding.ivPlatformIconLarge.visibility = View.VISIBLE
            if (currentLink.url.isBlank() && currentLink.iconType == "web") {
                binding.ivPlatformIconLarge.setImageResource(R.drawable.ic_plus_white)
                binding.ivPlatformIconLarge.setColorFilter(0xFFFFFFFF.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
                binding.iconCardDisplay.setCardBackgroundColor(0xFF1976D2.toInt())
            } else {
                val meta = SocialLinkPrefs.getPlatformMeta(currentLink.iconType)
                binding.ivPlatformIconLarge.setImageResource(meta.iconRes)
                if (meta.isDarkIcon) {
                    binding.ivPlatformIconLarge.setColorFilter(0xFF000000.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
                } else {
                    binding.ivPlatformIconLarge.setColorFilter(0xFFFFFFFF.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
                }
                binding.iconCardDisplay.setCardBackgroundColor(meta.bgColor)
            }
        }
    }

    private fun updatePreview() {
        val ctx = context ?: return
        val rawUrl = currentLink.url.trim()
        val displayDomain = currentLink.getDisplayDomain()

        binding.tvPreviewUrl.text = if (rawUrl.isNotEmpty()) displayDomain else "example.com"

        if (currentLink.customImageUri != null) {
            binding.ivPreviewCustomImage.visibility = View.VISIBLE
            binding.ivPreviewIcon.visibility = View.GONE
            Glide.with(ctx).load(Uri.parse(currentLink.customImageUri)).into(binding.ivPreviewCustomImage)
            binding.previewIconCard.setCardBackgroundColor(0xFF222222.toInt())
        } else {
            binding.ivPreviewCustomImage.visibility = View.GONE
            binding.ivPreviewIcon.visibility = View.VISIBLE
            val meta = SocialLinkPrefs.getPlatformMeta(currentLink.iconType)
            binding.ivPreviewIcon.setImageResource(meta.iconRes)
            if (meta.isDarkIcon) {
                binding.ivPreviewIcon.setColorFilter(0xFF000000.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
            } else {
                binding.ivPreviewIcon.setColorFilter(0xFFFFFFFF.toInt(), android.graphics.PorterDuff.Mode.SRC_IN)
            }
            binding.previewIconCard.setCardBackgroundColor(meta.bgColor)
        }
    }

    private fun showIconSelectionDialog() {
        val options = arrayOf(
            "Website (Globe)",
            "Instagram",
            "X / Twitter",
            "YouTube",
            "Threads",
            "Facebook",
            "LinkedIn",
            "Snapchat",
            "TikTok",
            "Pinterest",
            "GitHub",
            "Choose from Gallery..."
        )

        val iconTypes = arrayOf(
            "web", "instagram", "x", "youtube", "threads", "facebook",
            "linkedin", "snapchat", "tiktok", "pinterest", "github"
        )

        val adapter = object : android.widget.ArrayAdapter<String>(
            requireContext(),
            android.R.layout.select_dialog_item,
            android.R.id.text1,
            options
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent)
                val tv = view.findViewById<android.widget.TextView>(android.R.id.text1)
                tv.setTextColor(android.graphics.Color.WHITE)
                tv.textSize = 15f * UiScale.factor()
                tv.setPadding(
                    (20f * resources.displayMetrics.uiDensity).toInt(),
                    (14f * resources.displayMetrics.uiDensity).toInt(),
                    (20f * resources.displayMetrics.uiDensity).toInt(),
                    (14f * resources.displayMetrics.uiDensity).toInt()
                )
                tv.typeface = androidx.core.content.res.ResourcesCompat.getFont(context, R.font.manrope_semibold)
                return view
            }
        }

        val titleView = android.widget.TextView(requireContext()).apply {
            text = "Select Link Icon / Image"
            setTextColor(android.graphics.Color.WHITE)
            textSize = 17f * UiScale.factor()
            typeface = androidx.core.content.res.ResourcesCompat.getFont(context, R.font.manrope_bold)
            setPadding(
                (20f * resources.displayMetrics.uiDensity).toInt(),
                (20f * resources.displayMetrics.uiDensity).toInt(),
                (20f * resources.displayMetrics.uiDensity).toInt(),
                (10f * resources.displayMetrics.uiDensity).toInt()
            )
        }

        MaterialAlertDialogBuilder(requireContext(), R.style.DarkAlertDialogTheme)
            .setCustomTitle(titleView)
            .setAdapter(adapter) { _, which ->
                if (which == options.size - 1) {
                    galleryPicker.launch("image/*")
                } else {
                    currentLink.iconType = iconTypes[which]
                    currentLink.customImageUri = null
                    isUserCustomIcon = true
                    updateIconDisplay()
                    updatePreview()
                }
            }
            .show()
    }

    private fun saveAndDismiss() {
        val rawUrl = binding.etUrl.text.toString().trim()
        if (rawUrl.isEmpty()) {
            Toast.makeText(requireContext(), "Please enter a URL", Toast.LENGTH_SHORT).show()
            return
        }

        val normalized = SocialLinkPrefs.normalizeUrl(rawUrl)
        currentLink.url = normalized
        currentLink.title = currentLink.getDisplayDomain()

        val ctx = requireContext()
        val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(binding.root.windowToken, 0)

        val links = SocialLinkPrefs.loadLinks(ctx, targetUserId).toMutableList()
        val index = links.indexOfFirst { it.id == currentLink.id }

        if (currentLink.isPrimary) {
            // Unmark other primary links
            links.forEach { it.isPrimary = false }
        }

        if (index >= 0) {
            links[index] = currentLink
        } else {
            if (currentLink.isPrimary) {
                links.add(0, currentLink)
            } else {
                links.add(currentLink)
            }
        }

        SocialLinkPrefs.saveLinks(ctx, targetUserId, links)
        onSaved?.invoke(currentLink)
        dismiss()
    }

    private fun deleteAndDismiss() {
        val ctx = requireContext()
        val links = SocialLinkPrefs.loadLinks(ctx, targetUserId).toMutableList()
        links.removeAll { it.id == currentLink.id }
        SocialLinkPrefs.saveLinks(ctx, targetUserId, links)
        onDeleted?.invoke(currentLink.id)
        dismiss()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
