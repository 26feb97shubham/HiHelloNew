package com.app.hihlo.ui.profile.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.app.hihlo.databinding.FragmentCallSettingsPagerBinding
import com.app.hihlo.utils.CallSettingsTabs
import com.app.hihlo.utils.padForSystemBars

/**
 * Call Settings with swipe between its tabs (Ajay 2026-12-17). The header (back + "Call
 * Settings") and the Call Rates / Availability bar stay fixed; below them a pager holds the
 * two existing pages ([CallSettingsFragment], [CallAvailabilityFragment]) opened with
 * [ARG_EMBEDDED] so they hide their own header + bar. Tap a tab or swipe: the blue pill follows.
 * Both pages are built at once, so a swipe never shows a loading page. Saving on either page
 * still closes Call Settings (their popBackStack pops this page).
 */
class CallSettingsPagerFragment : Fragment() {

    companion object {
        const val ARG_EMBEDDED = "embedded"
        /** 0 = Call Rates (default), 1 = Availability. */
        const val ARG_TAB = "tab"
    }

    private var _binding: FragmentCallSettingsPagerBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentCallSettingsPagerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // Header below the status bar; each page pads itself above the nav bar.
        binding.root.padForSystemBars(bottom = false)
        binding.ivBack.setOnClickListener { findNavController().popBackStack() }

        val pager = binding.callPager
        pager.offscreenPageLimit = 1
        pager.adapter = object : FragmentStateAdapter(childFragmentManager, viewLifecycleOwner.lifecycle) {
            override fun getItemCount() = 2
            override fun createFragment(position: Int): Fragment =
                (if (position == 0) CallSettingsFragment() else CallAvailabilityFragment()).apply {
                    arguments = Bundle().apply { putBoolean(ARG_EMBEDDED, true) }
                }
        }
        val start = arguments?.getInt(ARG_TAB, 0) ?: 0
        if (savedInstanceState == null && start == 1) pager.setCurrentItem(1, false)
        selectTab(pager.currentItem)
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) = selectTab(position)
        })
        binding.callTabs.tabRates.setOnClickListener { pager.setCurrentItem(0, true) }
        binding.callTabs.tabAvailability.setOnClickListener { pager.setCurrentItem(1, true) }
    }

    private fun selectTab(position: Int) {
        val b = _binding ?: return
        CallSettingsTabs.style(b.callTabs.tabRates, position == 0)
        CallSettingsTabs.style(b.callTabs.tabAvailability, position == 1)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
