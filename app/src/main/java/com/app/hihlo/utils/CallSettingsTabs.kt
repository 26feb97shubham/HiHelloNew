package com.app.hihlo.utils

import android.graphics.Color
import android.view.View
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R

/**
 * Call Settings page = two tabs, "Call Rates" (CallSettingsFragment) and "Availability"
 * (CallAvailabilityFragment), Ajay screenshots 2026-12-16. Both pages carry the same bar
 * (layout_call_settings_tabs.xml); tapping the other tab swaps the page in place with no
 * animation, so Back still returns to the Settings drawer.
 * Since 2026-12-17 Settings and Chats open CallSettingsPagerFragment (swipe between the tabs);
 * this bar-swap is only used if a page is opened on its own.
 */
object CallSettingsTabs {

    fun bind(fragment: Fragment, bar: View, ratesSelected: Boolean) {
        val rates = bar.findViewById<TextView>(R.id.tabRates)
        val availability = bar.findViewById<TextView>(R.id.tabAvailability)
        style(rates, ratesSelected)
        style(availability, !ratesSelected)
        val here = if (ratesSelected) R.id.callSettingsFragment else R.id.callAvailabilityFragment
        val other = if (ratesSelected) R.id.callAvailabilityFragment else R.id.callSettingsFragment
        (if (ratesSelected) availability else rates).setOnClickListener {
            val nav = fragment.findNavController()
            if (nav.currentDestination?.id != here) return@setOnClickListener
            nav.navigate(
                other, null,
                NavOptions.Builder().setPopUpTo(here, true).build()
            )
        }
    }

    fun style(tab: TextView, selected: Boolean) {
        tab.setBackgroundResource(if (selected) R.drawable.bg_cx_blue_gradient else 0)
        tab.setTextColor(if (selected) Color.WHITE else Color.parseColor("#B4B3B9"))
    }
}
