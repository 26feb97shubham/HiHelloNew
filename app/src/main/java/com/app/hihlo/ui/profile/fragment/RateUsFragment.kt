package com.app.hihlo.ui.profile.fragment

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentRateUsBinding
import com.app.hihlo.model.rating_review.RatingReviewRequest
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.profile.view_model.RateUsViewModel
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.CommonUtils
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status
import com.app.hihlo.utils.padForSystemBars

/**
 * Rate & Review page (Settings > Rate us), built to Ajay's screenshot (2026-12-15).
 * Stars (required) + "What did you like?" chips + optional review text -> POST feedback.
 */
class RateUsFragment : Fragment() {

    companion object {
        /** Chips under "What did you like?", in screenshot order. */
        val LIKE_OPTIONS = listOf(
            "Easy to use", "Great content", "Video calls", "Gifts & coins", "Design", "Performance"
        )

        /** Label in the pill under the stars, for 1..5 stars. */
        private val RATING_LABELS = listOf("Poor", "Fair", "Good", "Very Good", "Excellent")

        private const val MAX_REVIEW = 500

        /**
         * POST feedback only takes rating + review today. Flip to true once the backend accepts a
         * "likes" field (comma separated chip names); until then the chips go at the end of review.
         */
        const val LIKES_FIELD_READY = false
    }

    private lateinit var binding: FragmentRateUsBinding
    private val viewModel: RateUsViewModel by viewModels()

    private var currentRating = 0
    private val selectedLikes = linkedSetOf<String>()

    private val stars: List<AppCompatImageView> by lazy {
        listOf(binding.star1, binding.star2, binding.star3, binding.star4, binding.star5)
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentRateUsBinding.inflate(inflater, container, false)
        initViews()
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // Header below the status bar, Submit above the nav bar (shared helper, PR 162).
        binding.root.padForSystemBars()
        CommonUtils.touchHideKeyBoard(view, requireActivity())
        setObserver()
    }

    private fun setObserver() {
        viewModel.getRateUsLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    ProcessDialog.dismissDialog(true)
                    val ok = it.data?.status == 1 && it.data.code == 200
                    val msg = it.data?.message?.takeIf { m -> m.isNotBlank() }
                        ?: if (ok) "Thanks for your feedback!" else "Could not submit review, please try again"
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
                    if (ok) findNavController().popBackStack()
                }
                Status.LOADING -> ProcessDialog.showDialog(requireContext(), true)
                Status.ERROR -> {
                    Log.e("RateUs", "feedback failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                    Toast.makeText(
                        requireContext(),
                        it.message ?: "Could not submit review, please try again",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private fun initViews() {
        stars.forEachIndexed { index, star -> star.setOnClickListener { updateStars(index + 1) } }
        updateStars(0)
        buildLikeChips()
        showCharCount()
        setUpReviewWriter()
        binding.clMain.setOnClickListener { CommonUtils.hideKeyboard(requireActivity()) }
        binding.ivBack.setOnClickListener { findNavController().popBackStack() }
        binding.updateButton.setOnClickListener { submit() }
    }

    private fun submit() {
        if (currentRating == 0) {
            Toast.makeText(requireContext(), "Please tap a star to rate", Toast.LENGTH_SHORT).show()
            return
        }
        CommonUtils.hideKeyboard(requireActivity())
        val text = binding.etCharCount.text?.toString()?.trim().orEmpty()
        val likes = selectedLikes.joinToString(", ").takeIf { it.isNotEmpty() }
        val review = when {
            LIKES_FIELD_READY || likes == null -> text
            text.isEmpty() -> "Liked: $likes"
            else -> "$text\n\nLiked: $likes"
        }
        val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
            requireContext(), LOGIN_DATA
        )?.payload?.authToken
        viewModel.hitRateUsDataApi(
            token = token,
            request = RatingReviewRequest(
                rating = currentRating.toString(),
                review = review,
                likes = if (LIKES_FIELD_READY) likes else null,
            )
        )
    }

    private fun buildLikeChips() {
        val ctx = requireContext()
        val res = ctx.resources
        val height = res.getDimensionPixelSize(com.intuit.sdp.R.dimen._23sdp)
        val padH = res.getDimensionPixelSize(com.intuit.sdp.R.dimen._9sdp)
        val font = ResourcesCompat.getFont(ctx, R.font.app_font_medium)
        val textColors = ContextCompat.getColorStateList(ctx, R.color.rr_chip_text)
        binding.cgLikes.removeAllViews()
        LIKE_OPTIONS.forEach { label ->
            val chip = TextView(ctx).apply {
                text = label
                gravity = Gravity.CENTER
                includeFontPadding = false
                maxLines = 1
                typeface = font
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.4f)
                setTextColor(textColors)
                setBackgroundResource(R.drawable.bg_rr_chip)
                setPadding(padH, 0, padH, 0)
                isSelected = label in selectedLikes
                setOnClickListener {
                    isSelected = !isSelected
                    if (isSelected) selectedLikes.add(label) else selectedLikes.remove(label)
                }
            }
            binding.cgLikes.addView(chip, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, height))
        }
    }

    /**
     * Review box = tap opens the full-screen writer, same page as the caption editor and the
     * Contact Us message (Ajay 2026-12-17): check keeps the text here, back leaves it as it was.
     * Same 500 limit; the counter under the box follows the text.
     */
    private fun setUpReviewWriter() {
        val et = binding.etCharCount
        et.isFocusable = false
        et.isFocusableInTouchMode = false
        et.isCursorVisible = false
        et.isLongClickable = false
        val openWriter = View.OnClickListener {
            val act = activity ?: return@OnClickListener
            com.app.hihlo.imageVideoConverter.StoryCaptionEditor.open(
                act, "Rate & Review", et.text?.toString().orEmpty(),
                label = "Review",
                hint = "Tell us what you liked or what we can improve\u2026",
                showMentionTags = false,
                submitLabel = "Submit"
            ) { text ->
                if (view == null) return@open
                binding.etCharCount.setText(text.take(MAX_REVIEW))
            }
        }
        et.setOnClickListener(openWriter)
        (et.parent as? View)?.setOnClickListener(openWriter)
    }

    private fun showCharCount() {
        binding.tvCount.text = "0/$MAX_REVIEW"
        binding.etCharCount.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                binding.tvCount.text = "${s?.length ?: 0}/$MAX_REVIEW"
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun updateStars(rating: Int) {
        currentRating = rating
        stars.forEachIndexed { i, star ->
            star.setImageResource(if (i < rating) R.drawable.ic_rr_star_filled else R.drawable.ic_rr_star_outline)
        }
        binding.tvRatingLabel.apply {
            if (rating in 1..5) {
                text = RATING_LABELS[rating - 1]
                visibility = View.VISIBLE
            } else {
                visibility = View.INVISIBLE
            }
        }
    }
}
