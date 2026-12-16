package com.app.hihlo.ui.profile.fragment

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentAccountSettingsBinding
import com.app.hihlo.utils.SettingsPageRows
import com.app.hihlo.utils.padForSystemBars

/**
 * Help & Support (Settings drawer > Help & Support), built to Ajay's screenshot (2026-12-16).
 * Holds everything that used to be separate drawer rows: FAQ, Contact Us, Report a Problem,
 * Safety Center, About Us, Terms and Conditions, Privacy Policy, Rate Us, Share Us, App Version.
 */
class HelpSupportFragment : Fragment() {

    private lateinit var binding: FragmentAccountSettingsBinding

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentAccountSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.root.padForSystemBars()
        binding.tvPageTitle.text = "Help & Support"
        binding.ivBack.setOnClickListener { findNavController().popBackStack() }

        val page = SettingsPageRows(binding.spContainer)
        val nav = findNavController()
        page.section("HELP")
        page.card {
            row(R.drawable.ic_sp_faq, "FAQ") { nav.navigate(R.id.faqFragment) }
            row(R.drawable.ic_sp_contact, "Contact Us") { nav.navigate(R.id.contactUsFragment) }
            row(R.drawable.ic_sp_report, "Report a Problem") { nav.navigate(R.id.contactUsFragment) }
            row(R.drawable.ic_sp_safety, "Safety Center") {
                Toast.makeText(requireContext(), "Safety Center is coming soon", Toast.LENGTH_SHORT).show()
            }
        }
        page.section("ABOUT")
        page.card {
            row(R.drawable.ic_sp_info, "About Us") { open("https://hihlo.com/about-us") }
            row(R.drawable.ic_sp_terms, "Terms and Conditions") { open("https://hihlo.com/terms-condition") }
            row(R.drawable.ic_sp_lock, "Privacy Policy") { open("https://hihlo.com/privacy-policy") }
        }
        page.section("SHARE & RATE")
        page.card {
            row(R.drawable.ic_sp_star, "Rate Us") { nav.navigate(R.id.rateUsFragment) }
            row(R.drawable.ic_sp_share, "Share Us") { shareApp() }
        }
        page.section(null)
        page.card {
            row(R.drawable.ic_sp_info, "App Version", "v" + versionName(), chevron = false)
        }
    }

    private fun versionName(): String = try {
        requireContext().packageManager.getPackageInfo(requireContext().packageName, 0).versionName.orEmpty().substringBefore("-")
    } catch (_: Exception) { "" }

    private fun open(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(requireContext(), "No browser found", Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareApp() {
        val appLink = "https://play.google.com/store/apps/details?id=${requireContext().packageName}"
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_TEXT, "Check out this amazing app!\nDownload here: $appLink")
            type = "text/plain"
        }
        startActivity(Intent.createChooser(shareIntent, "Share App"))
    }
}
