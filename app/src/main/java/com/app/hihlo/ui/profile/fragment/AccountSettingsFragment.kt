package com.app.hihlo.ui.profile.fragment

import android.os.Bundle
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.signUpToHome.SignUpToHomeViewModel
import kotlinx.coroutines.launch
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
import com.app.hihlo.utils.PrivateAccount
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
 * Live: profile values (get-profile), Password Manager,
 * Blocked Users, Delete Account. Private Account asks first, then saves (utils/PrivateAccount;
 * backend not live yet). Not live yet: Two-step Verification (says "coming soon"). Deactivate Account opens its page (API not live). The Story Settings row was removed
 * (Ajay 2026-12-17); its page (StorySettingsFragment) is kept but has no entry point now.
 *
 * PROFILE / ACCOUNT rows open the same page or sheet as in Edit profile (ProfileFields), and
 * Save there saves that one field through edit-profile.
 */
class AccountSettingsFragment : Fragment() {

    private lateinit var binding: FragmentAccountSettingsBinding
    private val profileViewModel: GetProfileViewModel by viewModels()
    private val signUpViewModel: SignUpToHomeViewModel by activityViewModels()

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
                rows["private"]?.let { r -> PrivateAccount.onMyProfile(u, r.switch, viewLifecycleOwner.lifecycleScope) }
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
            rows["photo"] = row(R.drawable.ic_sp_camera, "Profile Photo") { fields.openPhoto() }
            rows["name"] = row(R.drawable.ic_sp_user, "Name") { fields.openName() }
            rows["username"] = row(R.drawable.ic_sp_at, "Username") { fields.openUsername() }
            rows["bio"] = row(R.drawable.ic_sp_bio, "Bio") { fields.openBio() }
            rows["gender"] = row(R.drawable.ic_sp_gender, "Gender") { if (lastProfile?.gender.isNullOrBlank()) fields.openGender() }
            rows["dob"] = row(R.drawable.ic_sp_cake, "Date of Birth") { fields.openDob() }
            rows["location"] = row(R.drawable.ic_sp_pin, "Location") { fields.openCity() }
            rows["interests"] = row(R.drawable.ic_sp_hash, "Interests") { fields.openTopic() }
        }
        page.section("ACCOUNT")
        page.card {
            rows["mobile"] = row(R.drawable.ic_sp_phone, "Mobile Number") { fields.openPhone() }
            rows["email"] = row(R.drawable.ic_sp_mail, "Email") { fields.openEmail() }
            if (!googleLogin) {
                row(R.drawable.ic_sp_key, "Password Manager") { findNavController().navigate(R.id.changePasswordFragment) }
            }
        }
        page.section("PRIVACY & SECURITY")
        page.card {
            rows["private"] = switchRow(R.drawable.ic_sp_lock, "Private Account", PrivateAccount.isMine(requireContext())) { _, _ -> }.also {
                PrivateAccount.bindSwitch(it.switch, viewLifecycleOwner.lifecycleScope)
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
        rows["gender"]?.let { r ->
            r.setValue(u.gender?.lowercase()?.replaceFirstChar { it.uppercase() })
            // Same as on Edit profile: fixed once it is chosen.
            r.setLocked(!u.gender.isNullOrBlank())
        }
        rows["dob"]?.setValue(prettyDate(u.dob))
        rows["location"]?.setValue(listOfNotNull(u.city?.takeIf { it.isNotBlank() }, ProfileSaver.titleCase(u.country).ifEmpty { null }).joinToString(", "))
        rows["interests"]?.setValue(u.interest_name)
        rows["mobile"]?.setValue(maskPhone(u.phone))
        rows["email"]?.setValue(maskEmail(u.email))
    }

    // ── Field pages and sheets, the same as Edit profile (Ajay 2026-12-28) ───

    private val fields = ProfileFields(this, { lastProfile }, { signUpViewModel.usernameAvailable(it) }, ::saveProfile)

    private fun token(): String =
        "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken

    /** On success the row shows the new value at once, then fresh values come from the server. */
    private fun saveProfile(changed: UserDetailsX, done: (String?) -> Unit) {
        viewLifecycleOwner.lifecycleScope.launch {
            val before = lastProfile
            val problem = ProfileSaver.save(requireContext(), changed)
            if (problem == null) {
                lastProfile = changed
                fill(changed)
                if (changed.profile_image != before?.profile_image) {
                    (activity as? HomeActivity)?.showProfileImage(changed.profile_image)
                }
                profileViewModel.hitProfileDataApi(token(), "1", "1")
            }
            done(problem)
        }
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
