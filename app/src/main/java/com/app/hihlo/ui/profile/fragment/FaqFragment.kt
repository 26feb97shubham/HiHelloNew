package com.app.hihlo.ui.profile.fragment

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.AppCompatImageView
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.transition.TransitionSet
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentHelpFaqBinding
import com.app.hihlo.ui.profile.help.FaqContent
import com.app.hihlo.ui.profile.help.FaqContent.Category
import com.app.hihlo.utils.padForSystemBars

/**
 * Help & FAQ (Help & Support > FAQ), rebuilt to Ajay's screenshots 2026-12-17.
 * - Search filters questions and answers as you type.
 * - Chips: All (every section) or one category; they wrap to a second line on narrow screens.
 * - Each section is one card; tapping a question opens its answer in place (blue title, navy
 *   row, up chevron) and closes the one that was open: one open at a time.
 * - "Still need help?" Contact opens Contact Us.
 * Content: [FaqContent] (placeholder answers until the real text is written).
 */
class FaqFragment : Fragment() {

    private var _binding: FragmentHelpFaqBinding? = null
    private val binding get() = _binding!!

    /** null = All. */
    private var category: Category? = null
    private var query = ""
    private var openFaq: FaqContent.Faq? = null
    private val chipViews = ArrayList<TextView>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHelpFaqBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // Header below the status bar, list above the nav bar (shared helper, PR 162).
        binding.root.padForSystemBars()
        binding.ivBack.setOnClickListener { findNavController().popBackStack() }
        binding.btnContact.setOnClickListener {
            try { findNavController().navigate(R.id.contactUsFragment) } catch (_: Exception) { }
        }
        binding.ivClear.setOnClickListener { binding.etSearch.setText("") }
        binding.etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim().orEmpty()
                binding.ivClear.isVisible = query.isNotEmpty()
                render()
            }
        })
        setUpChips()
        render()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
        chipViews.clear()
        rows.clear()
    }

    private fun px(id: Int) = resources.getDimensionPixelSize(id)

    // ── Chips ────────────────────────────────────────────────────────────────────────────

    private fun setUpChips() {
        val ctx = requireContext()
        val entries = listOf<Pair<Category?, Pair<String, Int>>>(null to ("All" to R.drawable.ic_cx_search)) +
            Category.values().map { it to (it.label to it.icon) }
        val iconSize = px(com.intuit.sdp.R.dimen._10sdp)
        entries.forEach { (cat, labelIcon) ->
            val chip = AppCompatTextView(ctx).apply {
                text = labelIcon.first
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = ResourcesCompat.getFont(ctx, R.font.app_font_semibold)
                includeFontPadding = false
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding(px(com.intuit.sdp.R.dimen._9sdp), 0, px(com.intuit.sdp.R.dimen._10sdp), 0)
                compoundDrawablePadding = px(com.intuit.sdp.R.dimen._4sdp)
                ContextCompat.getDrawable(ctx, labelIcon.second)?.mutate()?.let {
                    it.setBounds(0, 0, iconSize, iconSize)
                    setCompoundDrawablesRelative(it, null, null, null)
                }
                compoundDrawableTintList = ColorStateList.valueOf(Color.WHITE)
                setOnClickListener {
                    if (category == cat) return@setOnClickListener
                    category = cat
                    openFaq = null
                    styleChips()
                    render()
                    binding.scroll.smoothScrollTo(0, 0)
                }
                tag = cat
            }
            binding.chips.addView(chip, ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, px(com.intuit.sdp.R.dimen._23sdp)))
            chipViews.add(chip)
        }
        styleChips()
    }

    private fun styleChips() {
        chipViews.forEach { chip ->
            chip.setBackgroundResource(
                if (chip.tag == category) R.drawable.bg_saved_chip_selected else R.drawable.bg_saved_chip
            )
        }
    }

    // ── List ─────────────────────────────────────────────────────────────────────────────

    private fun matches(f: FaqContent.Faq): Boolean {
        if (category != null && f.category != category) return false
        if (query.isEmpty()) return true
        return f.question.contains(query, ignoreCase = true) || f.answer.contains(query, ignoreCase = true)
    }

    /** One FAQ row's views, so a tap only restyles that row (no rebuild). */
    private class RowViews(
        val wrap: LinearLayout,
        val question: TextView,
        val chevron: AppCompatImageView,
        val answer: TextView
    )

    private val rows = HashMap<FaqContent.Faq, RowViews>()

    /**
     * Rebuilds the sections. Only for a search / chip change. Opening a question does NOT call
     * this any more (Ajay video 2026-12-17: the whole list flashed like a page refresh, because
     * every card was thrown away and drawn again with a fade). A tap now only changes the
     * tapped row and the one that was open ([toggle]).
     */
    private fun render() {
        val b = _binding ?: return
        val list = b.faqList
        list.removeAllViews()
        rows.clear()
        val shown = FaqContent.ALL.filter { matches(it) }
        if (openFaq != null && openFaq !in shown) openFaq = null
        shown.groupBy { it.category }.forEach { (cat, faqs) ->
            list.addView(sectionLabel(cat.section))
            val card = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_help_card)
                clipToOutline = true
            }
            faqs.forEachIndexed { i, f -> card.addView(row(f, last = i == faqs.lastIndex)) }
            list.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = px(com.intuit.sdp.R.dimen._7sdp)
            })
        }
        b.tvNoResults.isVisible = shown.isEmpty()
    }

    /** Opens [f] (closing the one that was open), or closes it if it was open. Smooth, in place. */
    private fun toggle(f: FaqContent.Faq) {
        val list = _binding?.faqList ?: return
        val before = openFaq
        val after = if (before == f) null else f
        // Only the answer text appears / goes and the rows under it slide; nothing else fades.
        TransitionManager.beginDelayedTransition(list, AutoTransition().apply {
            ordering = TransitionSet.ORDERING_TOGETHER
            duration = 200
        })
        openFaq = after
        before?.let { rows[it]?.let { r -> style(r, false) } }
        after?.let { rows[it]?.let { r -> style(r, true) } }
    }

    private fun style(r: RowViews, open: Boolean) {
        if (open) r.wrap.setBackgroundColor(Color.parseColor("#0E2142")) else r.wrap.background = null
        r.question.typeface = ResourcesCompat.getFont(r.question.context, if (open) R.font.app_font_semibold else R.font.app_font_medium)
        r.question.setTextColor(if (open) Color.parseColor("#6CB8FF") else Color.WHITE)
        r.chevron.rotation = if (open) 180f else 0f
        r.chevron.imageTintList = ColorStateList.valueOf(Color.parseColor(if (open) "#6CB8FF" else "#A7A6AC"))
        r.answer.isVisible = open
    }

    private fun sectionLabel(text: String) = AppCompatTextView(requireContext()).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        typeface = ResourcesCompat.getFont(context, R.font.app_font_semibold)
        includeFontPadding = false
        letterSpacing = 0.03f
        setTextColor(Color.parseColor("#8E8D93"))
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply {
            topMargin = px(com.intuit.sdp.R.dimen._14sdp)
            marginStart = px(com.intuit.sdp.R.dimen._3sdp)
        }
    }

    private fun row(f: FaqContent.Faq, last: Boolean): View {
        val ctx = requireContext()
        val side = px(com.intuit.sdp.R.dimen._11sdp)
        val wrap = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            isFocusable = true
            setOnClickListener { toggle(f) }
        }
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = px(com.intuit.sdp.R.dimen._34sdp)
            setPadding(side, px(com.intuit.sdp.R.dimen._8sdp), px(com.intuit.sdp.R.dimen._8sdp), px(com.intuit.sdp.R.dimen._8sdp))
        }
        val question = AppCompatTextView(ctx).apply {
            text = f.question
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            includeFontPadding = false
            setLineSpacing(0f, 1.15f)
        }
        head.addView(question, LinearLayout.LayoutParams(0, -2, 1f))
        val chevron = AppCompatImageView(ctx).apply {
            setImageResource(R.drawable.ic_help_chevron_down)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        head.addView(chevron, LinearLayout.LayoutParams(px(com.intuit.sdp.R.dimen._11sdp), px(com.intuit.sdp.R.dimen._11sdp)).apply {
            marginStart = px(com.intuit.sdp.R.dimen._8sdp)
        })
        wrap.addView(head)
        val answer = AppCompatTextView(ctx).apply {
            text = f.answer
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = ResourcesCompat.getFont(ctx, R.font.app_font_regular)
            includeFontPadding = false
            setLineSpacing(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 4f, resources.displayMetrics), 1f)
            setTextColor(Color.parseColor("#B8C1D3"))
            setPadding(side, 0, side, px(com.intuit.sdp.R.dimen._12sdp))
        }
        wrap.addView(answer)
        if (!last) {
            wrap.addView(View(ctx).apply { setBackgroundColor(Color.parseColor("#2C2B31")) },
                LinearLayout.LayoutParams(-1, 1).apply { marginStart = side; marginEnd = side })
        }
        val r = RowViews(wrap, question, chevron, answer)
        rows[f] = r
        style(r, f == openFaq)
        return wrap
    }
}
