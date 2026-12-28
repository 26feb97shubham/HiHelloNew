package com.app.hihlo.ui.profile.fragment

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.addCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentEditProfileNewBinding
import com.app.hihlo.model.get_profile.UserDetailsX
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.profile.fragment.ProfileSaver.cleanUsername
import com.app.hihlo.ui.profile.fragment.ProfileSaver.titleCase
import com.app.hihlo.ui.profile.view.ProfileEditRow
import com.app.hihlo.ui.profile.view.ProfileEditRow.Opens
import com.app.hihlo.ui.signUpToHome.SignUpToHomeViewModel
import com.app.hihlo.utils.CommonUtils
import com.app.hihlo.utils.keepBelowStatusBar
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.bumptech.glide.Glide
import kotlinx.coroutines.launch

/**
 * Edit profile (Ajay 2026-12-28, 14 screenshots): the picture and one box per field. A box opens
 * its own page or sheet ([ProfileFields]) and Save there saves that field.
 *
 * After signup (argument "from" = "social" or "normal") the same page is "Complete Profile": the
 * fields only fill the page, and the button at the bottom checks and saves everything at once.
 */
class EditProfileNewFragment : Fragment() {

    private lateinit var binding: FragmentEditProfileNewBinding
    private val signUpViewModel: SignUpToHomeViewModel by activityViewModels()

    private var user = UserDetailsX()

    /** What the signup already filled in; only this can be locked. */
    private var given = UserDetailsX()
    private var from = ""
    private val signup get() = from == "social" || from == "normal"

    private val fields = ProfileFields(this, { user }, { signUpViewModel.usernameAvailable(it) }, ::saveField)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        from = arguments?.getString("from").orEmpty()
        given = userFrom(arguments) ?: UserDetailsX()
        user = userFrom(savedInstanceState) ?: given
    }

    @Suppress("DEPRECATION")
    private fun userFrom(bundle: Bundle?): UserDetailsX? = bundle?.getParcelable(USER)

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putParcelable(USER, user)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentEditProfileNewBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setUpInsets()
        setUpRows()
        fill()
        if (signup) {
            binding.tittle.text = "Complete Profile"
            binding.updateButton.text = "Update Profile"
            binding.updateButton.setOnClickListener { finishSignup() }
        }
        binding.bottomLayout.isVisible = signup
        binding.backButton.setOnClickListener {
            if (signup) findNavController().navigate(R.id.getStartedFragment) else findNavController().popBackStack()
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner) {
            // The profile has to be completed first.
            if (!signup) findNavController().popBackStack()
        }
        binding.photoBox.setOnClickListener { fields.openPhoto() }
        binding.changeProfilePicture.setOnClickListener { fields.openPhoto() }
        // Loaded ahead, so the sheets open filled.
        viewLifecycleOwner.lifecycleScope.launch { ProfileOptions.loadGenders() }
        viewLifecycleOwner.lifecycleScope.launch { ProfileOptions.loadTopics() }
        viewLifecycleOwner.lifecycleScope.launch {
            if (ProfileOptions.cities.isEmpty()) ProfileOptions.loadMoreCities()
        }
    }

    /** The page runs behind the phone buttons; its last field (or the button) stays above them. */
    private fun setUpInsets() {
        binding.mainLayout.keepBelowStatusBar()
        val last = if (signup) binding.bottomLayout else binding.nestedScrollView
        val own = last.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(last) { v, insets ->
            v.updatePadding(bottom = own + insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom)
            insets
        }
        ViewCompat.requestApplyInsets(binding.mainLayout)
    }

    private fun setUpRows() = with(binding) {
        fun ProfileEditRow.field(label: String, hint: String, opens: Opens, given: String? = null, onTap: () -> Unit) =
            setUp(label, hint, if (given.isNullOrBlank()) opens else Opens.NOTHING, onTap)

        // What the signup filled in stays as it is there.
        val always = given.takeIf { signup }
        val normal = given.takeIf { from == "normal" }
        rowName.field("Name", "Add your name", Opens.PAGE, always?.name, fields::openName)
        rowUserName.field("User Name", "Add your user name", Opens.PAGE, onTap = fields::openUsername)
        rowBio.field("Bio", "Add your bio", Opens.PAGE, onTap = fields::openBio)
        rowPhone.field("Phone Number", "Add your phone number", Opens.PAGE, normal?.phone, fields::openPhone)
        rowDob.field("DOB", "Select date of birth", Opens.SHEET, onTap = fields::openDob)
        rowEmail.field("Email", "Add your email", Opens.PAGE, always?.email, fields::openEmail)
        rowCountry.setUp("Country", "", Opens.NOTHING)
        rowCity.field("City", "Select city", Opens.SHEET, normal?.city, fields::openCity)
        rowTopic.field("Topic", "Select topic", Opens.SHEET, onTap = fields::openTopic)
    }

    private fun fill() = with(binding) {
        rowName.value = user.name.orEmpty()
        rowUserName.value = cleanUsername(user.username).let { if (it.isEmpty()) "" else "@$it" }
        rowBio.value = user.about.orEmpty().replace('\n', ' ')
        rowGender.value = titleCase(user.gender)
        // Chosen while signing up, then never changed (Ajay 2026-12-28). Only a profile that has none can still pick it.
        val fixed = !signup && !user.gender.isNullOrBlank()
        rowGender.setUp("Gender", "Select gender", if (fixed) Opens.LOCKED else Opens.SHEET, fields::openGender)
        rowPhone.value = user.phone.orEmpty()
        rowDob.value = ProfileSaver.longDate(user.dob)
        rowEmail.value = user.email.orEmpty()
        rowCountry.value = titleCase(user.country)
        rowCity.value = user.city.orEmpty()
        rowTopic.value = user.interest_name.orEmpty()
        Glide.with(this@EditProfileNewFragment).load(user.profile_image)
            .placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder).into(ivUserImage)
    }

    /** From the profile each field is saved right away; after signup it only fills the page. */
    private fun saveField(changed: UserDetailsX, done: (String?) -> Unit) {
        if (signup) {
            user = changed
            fill()
            return done(null)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val problem = ProfileSaver.save(requireContext(), changed)
            if (problem == null) {
                val newPicture = changed.profile_image != user.profile_image
                user = changed
                fill()
                if (newPicture) (activity as? HomeActivity)?.showProfileImage(changed.profile_image)
            }
            done(problem)
        }
    }

    private fun finishSignup() {
        val missing = when {
            user.profile_image.isNullOrBlank() -> "Please select your image"
            user.name.isNullOrBlank() -> "Please enter your name"
            cleanUsername(user.username).isEmpty() -> "Please enter user name"
            user.phone.isNullOrBlank() -> "Please enter your phone number"
            user.dob.isNullOrBlank() -> "Please enter date of birth"
            user.email.isNullOrBlank() -> "Please enter your email"
            !CommonUtils.isValidEmail(user.email) -> "Please enter valid email"
            user.gender.isNullOrBlank() -> "Please select gender"
            user.city.isNullOrBlank() -> "Please select city"
            user.about.isNullOrBlank() -> "Please enter your Bio."
            else -> null
        }
        if (missing != null) return toast(missing)
        ProcessDialog.showDialog(requireContext(), true)
        viewLifecycleOwner.lifecycleScope.launch {
            val problem = try {
                ProfileSaver.save(requireContext(), user)
            } finally {
                ProcessDialog.dismissDialog(true)
            }
            if (problem != null) return@launch toast(problem)
            startActivity(Intent(requireActivity(), HomeActivity::class.java))
            requireActivity().finish()
        }
    }

    private fun toast(text: String) = Toast.makeText(requireContext(), text, Toast.LENGTH_SHORT).show()

    private companion object {
        const val USER = "userDetail"
    }
}
