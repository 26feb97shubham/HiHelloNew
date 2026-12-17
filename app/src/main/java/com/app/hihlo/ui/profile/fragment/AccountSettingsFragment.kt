package com.app.hihlo.ui.profile.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentAccountSettingsBinding
import com.app.hihlo.model.get_profile.UserDetailsX
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.LOGIN_TYPE
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.profile.view_model.GetProfileViewModel
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.SettingsPageRows
import com.app.hihlo.utils.network_utils.Status
import com.app.hihlo.utils.padForSystemBars
import com.bumptech.glide.Glide
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Account Settings (Settings drawer > Account Settings), rebuilt to Ajay's screenshots
 * (2026-12-16): PROFILE (the Edit profile fields with their current values), ACCOUNT (mobile,
 * email, password), PRIVACY & SECURITY, then Deactivate / Delete Account.
 *
 * Live: profile values (get-profile), profile rows open Edit profile, Password Manager,
 * Blocked Users, Delete Account. Not live yet (no backend): Private Account, Two-step
 * Verification (they say "coming soon"). Deactivate Account opens its page (API not live). The Story Settings row was removed
 * (Ajay 2026-12-17); its page (StorySettingsFragment) is kept but has no entry point now.
 */
class AccountSettingsFragment : Fragment() {

    private lateinit var binding: FragmentAccountSettingsBinding
    private val profileViewModel: GetProfileViewModel by viewModels()

    private val rows = HashMap<String, SettingsPageRows.Row>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentAccountSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.root.padForSystemBars()
        binding.tvPageTitle.text = "Account Settings"
        binding.ivBack.setOnClickListener { findNavController().popBackStack() }
        buildRows()
        // Last known values at once (no empty-then-filled jump), then fresh ones from the server.
        lastProfile?.let { fill(it) }
        profileViewModel.getProfileLiveData().observe(viewLifecycleOwner) {
            if (it.status == Status.SUCCESS && it.data?.status == 1 && it.data.code == 200) {
                val u = it.data.payload.userDetails
                lastProfile = u
                fill(u)
            }
        }
        val token = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken
        profileViewModel.hitProfileDataApi("Bearer $token", "1", "1")
    }

    private fun buildRows() {
        val page = SettingsPageRows(binding.spContainer)
        val googleLogin = Preferences.getStringPreference(requireContext(), LOGIN_TYPE) == "G"
        page.section("PROFILE")
        page.card {
            rows["photo"] = row(R.drawable.ic_sp_camera, "Profile Photo") { editProfile() }
            rows["name"] = row(R.drawable.ic_sp_user, "Name") { editProfile() }
            rows["username"] = row(R.drawable.ic_sp_at, "Username") { editProfile() }
            rows["bio"] = row(R.drawable.ic_sp_bio, "Bio") { editProfile() }
            rows["gender"] = row(R.drawable.ic_sp_gender, "Gender") { editProfile() }
            rows["dob"] = row(R.drawable.ic_sp_cake, "Date of Birth") { editProfile() }
            rows["location"] = row(R.drawable.ic_sp_pin, "Location") { editProfile() }
            rows["interests"] = row(R.drawable.ic_sp_hash, "Interests") { editProfile() }
        }
        page.section("ACCOUNT")
        page.card {
            rows["mobile"] = row(R.drawable.ic_sp_phone, "Mobile Number") { editProfile() }
            rows["email"] = row(R.drawable.ic_sp_mail, "Email") { editProfile() }
            if (!googleLogin) {
                row(R.drawable.ic_sp_key, "Password Manager") { findNavController().navigate(R.id.changePasswordFragment) }
            }
        }
        page.section("PRIVACY & SECURITY")
        page.card {
            switchRow(R.drawable.ic_sp_lock, "Private Account", false) { r, on ->
                if (on) { r.switch.isChecked = false; comingSoon("Private account") }
            }
            switchRow(R.drawable.ic_sp_safety, "Two-step Verification", false) { r, on ->
                if (on) { r.switch.isChecked = false; comingSoon("Two-step verification") }
            }
            // Not in the screenshot, kept so blocked people can still be unblocked.
            row(R.drawable.ic_blocked_user, "Blocked Users") { findNavController().navigate(R.id.blockedUserFragment) }
        }
        page.section(null)
        page.card {
            row(R.drawable.ic_sp_deactivate, "Deactivate Account") { findNavController().navigate(R.id.deactivateAccountFragment) }
            row(R.drawable.ic_sp_delete, "Delete Account") { findNavController().navigate(R.id.deleteConfirmationFragment) }
        }
    }

    private fun fill(u: UserDetailsX) {
        if (!isAdded) return
        rows["photo"]?.let { r ->
            r.avatarBox.isVisible = true
            Glide.with(this).load(u.profile_image).circleCrop()
                .placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder).into(r.avatar)
            r.avatarDot.isVisible = true
            r.avatarDot.setImageResource(if (u.user_live_status == "1") R.drawable.online_status_green else R.drawable.offline_status_red)
        }
        rows["name"]?.setValue(u.name)
        rows["username"]?.setValue(u.username?.trim()?.trimStart('@')?.takeIf { it.isNotEmpty() }?.let { "@$it" })
        rows["bio"]?.setValue(u.about?.replace('\n', ' '))
        rows["gender"]?.setValue(u.gender?.lowercase()?.replaceFirstChar { it.uppercase() })
        rows["dob"]?.setValue(prettyDate(u.dob))
        rows["location"]?.setValue(listOfNotNull(u.city?.takeIf { it.isNotBlank() }, titleCase(u.country)).joinToString(", "))
        rows["interests"]?.setValue(u.interest_name)
        rows["mobile"]?.setValue(maskPhone(u.phone))
        rows["email"]?.setValue(maskEmail(u.email))
    }

    private fun editProfile() {
        val bundle = Bundle()
        lastProfile?.let { bundle.putParcelable("userDetail", it) }
        findNavController().navigate(R.id.editProfileNewFragment, bundle)
    }

    private fun comingSoon(what: String) =
        Toast.makeText(requireContext(), "$what is coming soon", Toast.LENGTH_SHORT).show()

    companion object {
        /** Last profile seen here, so the page opens with values already in place. */
        private var lastProfile: UserDetailsX? = null

        fun prettyDate(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            val ins = listOf("yyyy-MM-dd", "dd-MM-yyyy", "dd/MM/yyyy", "yyyy-MM-dd'T'HH:mm:ss")
            for (p in ins) {
                try {
                    val d = SimpleDateFormat(p, Locale.US).apply { isLenient = false }.parse(raw.take(p.length.coerceAtMost(raw.length)))
                    if (d != null) return SimpleDateFormat("d MMM yyyy", Locale.US).format(d)
                } catch (_: Exception) { }
            }
            return raw
        }

        private fun titleCase(s: String?): String? =
            s?.trim()?.takeIf { it.isNotEmpty() }?.lowercase()?.split(" ")?.joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }

        /** "+91 ••••• 74731": only the last 5 digits show. */
        fun maskPhone(raw: String?): String? {
            val digits = raw?.filter { it.isDigit() }.orEmpty()
            if (digits.length < 6) return raw?.takeIf { it.isNotBlank() }
            val local = if (digits.length > 10) digits.takeLast(10) else digits
            val code = if (digits.length > 10) digits.dropLast(10) else "91"
            return "+$code ••••• ${local.takeLast(5)}"
        }

        /** "the•••••@gmail.com": first 3 letters, dots, domain. */
        fun maskEmail(raw: String?): String? {
            val e = raw?.trim().orEmpty()
            val at = e.indexOf('@')
            if (at <= 0) return e.takeIf { it.isNotEmpty() }
            return e.take(minOf(3, at)) + "•••••" + e.substring(at)
        }
    }
}
