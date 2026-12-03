package com.app.hihlo.ui.reels.bottom_sheet

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import com.app.hihlo.R
import com.app.hihlo.databinding.BottomSheetReelCaptionBinding
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

class ReelCaptionBottomSheet : BottomSheetDialogFragment() {
    private var _binding: BottomSheetReelCaptionBinding? = null
    private val binding get() = _binding!!

    override fun getTheme(): Int = R.style.BottomSheetDialogTheme

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetReelCaptionBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        dialog.setOnShowListener {
            val bottomSheet = dialog.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)
            bottomSheet?.let {
                val behavior = BottomSheetBehavior.from(it)
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.skipCollapsed = true
                it.setBackgroundColor(ContextCompat.getColor(requireContext(), android.R.color.transparent))
            }
        }
        return dialog
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val creatorName = arguments?.getString(ARG_CREATOR_NAME) ?: "Creator"
        val creatorHandle = arguments?.getString(ARG_CREATOR_HANDLE)
        val creatorImage = arguments?.getString(ARG_CREATOR_IMAGE)
        val captionText = arguments?.getString(ARG_CAPTION_TEXT) ?: ""
        val timeAgo = arguments?.getString(ARG_TIME_AGO) ?: ""

        binding.tvCreatorName.text = creatorName
        val handleTime = buildString {
            if (!creatorHandle.isNullOrBlank()) {
                append("@$creatorHandle")
            }
            if (timeAgo.isNotBlank()) {
                if (isNotEmpty()) append(" • ")
                append(timeAgo)
            }
        }
        if (handleTime.isNotBlank()) {
            binding.tvCreatorHandleTime.visibility = View.VISIBLE
            binding.tvCreatorHandleTime.text = handleTime
        } else {
            binding.tvCreatorHandleTime.visibility = View.GONE
        }

        Glide.with(this)
            .load(creatorImage)
            .circleCrop()
            .placeholder(R.drawable.sample_profile)
            .error(R.drawable.sample_profile)
            .into(binding.ivCreatorDp)

        binding.tvFullCaption.text = captionText

        binding.ivCloseCaption.setOnClickListener {
            dismiss()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val ARG_CREATOR_NAME = "creator_name"
        private const val ARG_CREATOR_HANDLE = "creator_handle"
        private const val ARG_CREATOR_IMAGE = "creator_image"
        private const val ARG_CAPTION_TEXT = "caption_text"
        private const val ARG_TIME_AGO = "time_ago"

        fun newInstance(
            creatorName: String?,
            creatorHandle: String?,
            creatorImage: String?,
            captionText: String?,
            timeAgo: String?
        ): ReelCaptionBottomSheet {
            return ReelCaptionBottomSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_CREATOR_NAME, creatorName)
                    putString(ARG_CREATOR_HANDLE, creatorHandle)
                    putString(ARG_CREATOR_IMAGE, creatorImage)
                    putString(ARG_CAPTION_TEXT, captionText)
                    putString(ARG_TIME_AGO, timeAgo)
                }
            }
        }
    }
}
