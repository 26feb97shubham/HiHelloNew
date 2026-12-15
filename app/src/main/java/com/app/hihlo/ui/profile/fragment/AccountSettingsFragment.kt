package com.app.hihlo.ui.profile.fragment

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentAccountSettingsBinding
import com.app.hihlo.databinding.ItemSettingsDrawerRowBinding
import com.app.hihlo.preferences.LOGIN_TYPE
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.utils.padForSystemBars

/**
 * Account Settings (Settings drawer > Account Settings, Ajay shots 2026-12-15).
 * Holds the old drawer rows the new drawer design no longer shows: Password Manager
 * (hidden for Google sign-in, as before), Blocked Users, Share Us and Delete Account.
 */
class AccountSettingsFragment : Fragment() {

    private lateinit var binding: FragmentAccountSettingsBinding

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentAccountSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.root.padForSystemBars()
        binding.ivBack.setOnClickListener { findNavController().popBackStack() }

        val googleLogin = Preferences.getStringPreference(requireContext(), LOGIN_TYPE) == "G"
        row(binding.rowPassword, R.drawable.password_key, "Password Manager", first = true) {
            findNavController().navigate(R.id.changePasswordFragment)
        }
        binding.rowPassword.root.isVisible = !googleLogin
        row(binding.rowBlocked, R.drawable.ic_blocked_user, "Blocked Users", first = googleLogin) {
            findNavController().navigate(R.id.blockedUserFragment)
        }
        row(binding.rowShare, R.drawable.ic_setting_share, "Share Us") { shareApp() }
        row(binding.rowDeleteAccount, R.drawable.ic_delete_person, "Delete Account", first = true) {
            findNavController().navigate(R.id.deleteConfirmationFragment)
        }
    }

    private fun row(r: ItemSettingsDrawerRowBinding, icon: Int, title: String, first: Boolean = false, onClick: () -> Unit) {
        r.ivIcon.setImageResource(icon)
        r.tvTitle.text = title
        r.vDivider.isVisible = !first
        r.clRow.setOnClickListener { onClick() }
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
