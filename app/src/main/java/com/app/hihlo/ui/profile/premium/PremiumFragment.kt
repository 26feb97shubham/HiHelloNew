package com.app.hihlo.ui.profile.premium

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentPremiumBinding
import com.app.hihlo.utils.Premium
import com.app.hihlo.utils.padForSystemBars

/**
 * Hihlo Premium page (Ajay screenshots 2026-12-16): ONE page with two tabs, Hihlo Plus and
 * Hihlo Pro (Ajay bug 2026-12-16: it must not feel like two pages). Header, logo, badge,
 * headline and the tab bar stay fixed; only the content under the tabs (benefits, 1 / 3 / 12
 * month plans, Get button, footer) slides with the finger or on a tab tap. While sliding, the
 * tab pill moves along and the badge / headline / pill colour cross-fade, so nothing jumps.
 * 12 months is picked first, like the shots.
 * Buying is not live (see utils/Premium.kt): the Get button says coming soon.
 */
class PremiumFragment : Fragment() {

    private lateinit var binding: FragmentPremiumBinding

    private class Benefit(val icon: Int, val title: String, val sub: String)
    private class Plan(val months: String, val price: String, val perMonth: String, val save: String?, val buyLabel: String)
    private class Page(
        val tier: Premium.Tier, val badge: String, val badgeBg: Int, val headline: String, val sub: String,
        val tabBg: Int, val benefits: List<Benefit>, val plans: List<Plan>,
        val selBg: Int, val selCheck: Int, val bestBg: Int, val buyBg: Int, val buyName: String
    )

    private val pages = listOf(
        Page(
            Premium.Tier.PLUS, "PLUS", R.drawable.bg_pm_plus_badge,
            "Unlock the best of Hihlo", "More coins, more reach, more fun.", R.drawable.bg_pm_plus_tab,
            listOf(
                Benefit(R.drawable.ic_pm_badge_white, "White verification badge", "A white tick next to your name"),
                Benefit(R.drawable.ic_pm_coins, "Bonus coins every month", "Get free coins with your plan"),
                Benefit(R.drawable.ic_pm_tag, "Extra 10% on coin purchases", "Every recharge gives more"),
                Benefit(R.drawable.ic_pm_eye, "See who viewed your profile", "Know who is interested in you"),
                Benefit(R.drawable.ic_pm_send, "Top place in Search", "Get discovered by more people"),
                Benefit(R.drawable.ic_pm_ban, "No ads", "Enjoy Hihlo without interruptions"),
                Benefit(R.drawable.ic_pm_gift, "Exclusive Plus gifts", "Special gifts only for members")
            ),
            listOf(
                Plan("1 Month", "₹99", "₹99 / month", null, "₹99 / month"),
                Plan("3 Months", "₹249", "₹83 / month", "Save 16%", "₹249 / 3 months"),
                Plan("12 Months", "₹799", "₹67 / month", "Best value · Save 33%", "₹799 / year")
            ),
            R.drawable.bg_pm_plan_plus_sel, R.drawable.ic_pm_sel_white, R.drawable.bg_pm_save_grey,
            R.drawable.bg_pm_plus_button, "Plus"
        ),
        Page(
            Premium.Tier.PRO, "PRO", R.drawable.bg_pm_pro_badge,
            "Go Pro, grow faster", "Everything in Plus, and much more.", R.drawable.bg_pm_pro_tab,
            listOf(
                Benefit(R.drawable.ic_pm_check, "Everything in Plus", "All Plus benefits included"),
                Benefit(R.drawable.ic_pm_badge_green, "Green verification badge", "A green tick next to your name"),
                Benefit(R.drawable.ic_pm_coins, "Double bonus coins", "2x free coins every month"),
                Benefit(R.drawable.ic_pm_tag, "Extra 20% on coin purchases", "Biggest recharge value"),
                Benefit(R.drawable.ic_pm_rocket, "Weekly profile boost", "Show at the top of Search & Feed"),
                Benefit(R.drawable.ic_pm_headset, "Priority support", "Faster help from our team"),
                Benefit(R.drawable.ic_pm_gift, "Exclusive Pro gifts", "Rare gifts only for Pro")
            ),
            listOf(
                Plan("1 Month", "₹499", "₹499 / month", null, "₹499 / month"),
                Plan("3 Months", "₹1,249", "₹416 / month", "Save 16%", "₹1,249 / 3 months"),
                Plan("12 Months", "₹3,999", "₹333 / month", "Best value · Save 33%", "₹3,999 / year")
            ),
            R.drawable.bg_pm_plan_pro_sel, R.drawable.ic_pm_sel_green, R.drawable.bg_pm_save_green,
            R.drawable.bg_pm_pro_button, "Pro"
        )
    )

    /** Picked plan per page (index into plans); 12 months first. */
    private val picked = intArrayOf(2, 2)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentPremiumBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.root.padForSystemBars()
        binding.premiumFit.pageMinHeight = measurePageMinHeight()
        binding.ivBack.setOnClickListener { findNavController().popBackStack() }
        binding.premiumPager.adapter = PagesAdapter()
        binding.premiumPager.offscreenPageLimit = 1
        binding.tabPlus.setOnClickListener { binding.premiumPager.setCurrentItem(0, true) }
        binding.tabPro.setOnClickListener { binding.premiumPager.setCurrentItem(1, true) }
        binding.premiumPager.registerOnPageChangeCallback(object : androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
            override fun onPageScrolled(position: Int, positionOffset: Float, positionOffsetPixels: Int) {
                showProgress((position + positionOffset).coerceIn(0f, 1f))
            }
        })
        showProgress(0f)
        // Opened from an active Pro subscription: start on Pro.
        val startPro = arguments?.getBoolean("open_pro", false) == true ||
            Premium.current(requireContext()).tier == Premium.Tier.PRO
        if (startPro) {
            binding.premiumPager.setCurrentItem(1, false)
            showProgress(1f)
        }
    }

    /** 0 = Plus fully shown, 1 = Pro; in between while the finger slides. */
    private fun showProgress(f: Float) {
        val b = binding
        val pill = b.tabPill
        pill.translationX = f * (if (pill.width > 0) pill.width else
            resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._110sdp)).toFloat()
        b.pillPro.alpha = f
        // Texts never overlap: Plus fades out in the first half, Pro fades in in the second.
        val outA = (1f - f * 2f).coerceIn(0f, 1f)
        val inA = (f * 2f - 1f).coerceIn(0f, 1f)
        b.badgePlus.alpha = outA
        b.badgePro.alpha = inA
        b.headPlus.alpha = outA
        b.headPro.alpha = inA
        b.subPlus.alpha = outA
        b.subPro.alpha = inA
        val eval = android.animation.ArgbEvaluator()
        val on = Color.WHITE
        val off = Color.parseColor("#B4B3B9")
        b.tabPlus.setTextColor(eval.evaluate(f, on, off) as Int)
        b.tabPro.setTextColor(eval.evaluate(f, off, on) as Int)
    }

    /** Height one page needs before it gets any spare space; both pages have the same rows. */
    private fun measurePageMinHeight(): Int {
        val page = LayoutInflater.from(requireContext()).inflate(R.layout.page_premium_plan, binding.premiumFit, false)
        bindPage(page, 0)
        page.measure(
            View.MeasureSpec.makeMeasureSpec(resources.displayMetrics.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        return (page as ViewGroup).getChildAt(0).measuredHeight
    }

    private inner class PagesAdapter : RecyclerView.Adapter<PagesAdapter.Holder>() {
        inner class Holder(v: View) : RecyclerView.ViewHolder(v)

        override fun getItemCount() = pages.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.page_premium_plan, parent, false)
            v.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            return Holder(v)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) = bindPage(holder.itemView, position)
    }

    private fun bindPage(v: View, index: Int) {
        val p = pages[index]
        val list = v.findViewById<LinearLayout>(R.id.pmBenefits)
        list.removeAllViews()
        val inf = LayoutInflater.from(v.context)
        p.benefits.forEach { b ->
            val row = inf.inflate(R.layout.item_premium_benefit, list, false)
            row.findViewById<ImageView>(R.id.pbIcon).setImageResource(b.icon)
            row.findViewById<TextView>(R.id.pbTitle).text = b.title
            row.findViewById<TextView>(R.id.pbSub).text = b.sub
            list.addView(row)
        }

        val plans = v.findViewById<LinearLayout>(R.id.pmPlans)
        plans.removeAllViews()
        val gap = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._6sdp)
        val cells = p.plans.mapIndexed { i, plan ->
            val cell = inf.inflate(R.layout.item_premium_plan, plans, false)
            (cell.layoutParams as LinearLayout.LayoutParams).marginStart = if (i == 0) 0 else gap
            cell.findViewById<TextView>(R.id.ppMonths).text = plan.months
            cell.findViewById<TextView>(R.id.ppPrice).text = plan.price
            cell.findViewById<TextView>(R.id.ppPerMonth).text = plan.perMonth
            cell.findViewById<TextView>(R.id.ppSave).apply {
                visibility = if (plan.save != null) View.VISIBLE else View.INVISIBLE
                text = plan.save
                setBackgroundResource(if (i == 2) p.bestBg else R.drawable.bg_pm_save_blue)
            }
            plans.addView(cell)
            cell
        }
        val buy = v.findViewById<TextView>(R.id.pmBuy)
        buy.setBackgroundResource(p.buyBg)
        fun pick(sel: Int) {
            picked[index] = sel
            cells.forEachIndexed { i, cell ->
                val on = i == sel
                cell.findViewById<View>(R.id.ppCard).setBackgroundResource(if (on) p.selBg else R.drawable.bg_pm_plan)
                cell.findViewById<ImageView>(R.id.ppCheck).apply {
                    setImageResource(p.selCheck)
                    visibility = if (on) View.VISIBLE else View.INVISIBLE
                }
                val lightText = on && p.tier == Premium.Tier.PLUS
                cell.findViewById<TextView>(R.id.ppPerMonth)
                    .setTextColor(Color.parseColor(if (lightText) "#C9CACF" else "#9A9AA0"))
            }
            buy.text = "Get ${p.buyName}  ·  ${p.plans[sel].buyLabel}"
        }
        cells.forEachIndexed { i, cell -> cell.setOnClickListener { pick(i) } }
        pick(picked[index])

        buy.setOnClickListener {
            if (!Premium.READY) Premium.comingSoon(requireContext(), "Hihlo ${p.buyName}")
        }
        v.findViewById<View>(R.id.pmRestore).setOnClickListener {
            if (!Premium.READY) Premium.comingSoon(requireContext(), "Restore purchase")
        }
        v.findViewById<View>(R.id.pmTerms).setOnClickListener { open("https://hihlo.com/terms-condition") }
        v.findViewById<View>(R.id.pmPrivacy).setOnClickListener { open("https://hihlo.com/privacy-policy") }
    }

    private fun open(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) { }
    }
}
