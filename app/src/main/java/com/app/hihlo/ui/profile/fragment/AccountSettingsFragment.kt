package com.app.hihlo.ui.profile.fragment

import android.app.Activity.RESULT_OK
import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.widget.EditText
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.amazonaws.auth.BasicAWSCredentials
import com.amazonaws.mobileconnectors.s3.transferutility.TransferListener
import com.amazonaws.mobileconnectors.s3.transferutility.TransferState
import com.amazonaws.mobileconnectors.s3.transferutility.TransferUtility
import com.amazonaws.services.s3.AmazonS3Client
import com.app.hihlo.model.city_list.response.Cities
import com.app.hihlo.model.edit_profile.request.EditProfileRequest
import com.app.hihlo.model.gender_list.Gender
import com.app.hihlo.model.interest_list.response.Interests
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.profile.adapter.CityAdapter
import com.app.hihlo.ui.profile.adapter.InterestAdapter
import com.app.hihlo.ui.signUpToHome.SignUpToHomeViewModel
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.uiDensity
import com.yalantis.ucrop.UCrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import retrofit2.HttpException
import java.io.File
import java.text.BreakIterator
import java.util.Calendar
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
 * Live: profile values (get-profile), Password Manager,
 * Blocked Users, Delete Account. Not live yet (no backend): Private Account, Two-step
 * Verification (they say "coming soon"). Deactivate Account opens its page (API not live). The Story Settings row was removed
 * (Ajay 2026-12-17); its page (StorySettingsFragment) is kept but has no entry point now.
 *
 * PROFILE / ACCOUNT rows (Ajay 2026-12-17): each row opens ONLY its own field page, the same
 * page Edit profile opens (ProfileFieldEditor), not the whole Edit profile. Here the pink check
 * only hides the keyboard and Save calls the update profile API (edit-profile) with this one
 * value changed; the API wants the whole profile, so every other value is sent as it is now.
 * Edit profile itself is unchanged (no API from its field pages). Gender and Email are
 * read-only pages (Ajay: locked); Mobile Number has no OTP, same as Edit profile.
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
            rows["photo"] = row(R.drawable.ic_sp_camera, "Profile Photo") { withProfile { openPhotoOptions() } }
            rows["name"] = row(R.drawable.ic_sp_user, "Name") { withProfile { openName(it) } }
            rows["username"] = row(R.drawable.ic_sp_at, "Username") { withProfile { openUsername(it) } }
            rows["bio"] = row(R.drawable.ic_sp_bio, "Bio") { withProfile { openBio(it) } }
            rows["gender"] = row(R.drawable.ic_sp_gender, "Gender") { withProfile { openGender(it) } }
            rows["dob"] = row(R.drawable.ic_sp_cake, "Date of Birth") { withProfile { openDob(it) } }
            rows["location"] = row(R.drawable.ic_sp_pin, "Location") { withProfile { openLocation(it) } }
            rows["interests"] = row(R.drawable.ic_sp_hash, "Interests") { withProfile { openInterests(it) } }
        }
        page.section("ACCOUNT")
        page.card {
            rows["mobile"] = row(R.drawable.ic_sp_phone, "Mobile Number") { withProfile { openMobile(it) } }
            rows["email"] = row(R.drawable.ic_sp_mail, "Email") { withProfile { openEmail(it) } }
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

    // ── Single-field pages (Ajay 2026-12-17) ────────────────────────────────

    /** Runs [open] with the profile; before the first get-profile answer there is nothing to edit. */
    private fun withProfile(open: (UserDetailsX) -> Unit) {
        lastProfile?.let(open)
    }

    private fun token(): String =
        "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken

    /** A detached field carrying the same typing rules as the Edit profile field. */
    private fun sourceField(text: String?, type: Int, vararg filters: InputFilter) =
        EditText(requireContext()).apply {
            inputType = type
            this.filters = arrayOf(*filters)
            setText(text.orEmpty())
        }

    private fun openText(
        current: String?,
        type: Int,
        filters: Array<InputFilter>,
        spec: ProfileFieldEditor.Spec,
        emptyMessage: String,
        apply: (EditProfileRequest, String) -> EditProfileRequest,
        local: (UserDetailsX, String) -> UserDetailsX
    ) {
        spec.onSubmit = { value, done ->
            if (value.isBlank()) done(emptyMessage)
            else saveField(done, { apply(it, value) }, { local(it, value) })
        }
        ProfileFieldEditor.open(requireContext(), sourceField(current, type, *filters), spec)
    }

    private fun openName(u: UserDetailsX) = openText(
        u.name,
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PERSON_NAME,
        arrayOf(InputFilter.LengthFilter(50)),
        ProfileFieldEditor.Spec(
            title = "Name",
            label = "Name",
            help = "Help people discover your account by using the name you're known by: " +
                "either your full name, nickname, or business name."
        ),
        "Please enter your name",
        { r, v -> r.copy(name = v.trim()) },
        { p, v -> p.copy(name = v.trim()) }
    )

    private fun openUsername(u: UserDetailsX) {
        val spec = ProfileFieldEditor.Spec(
            title = "Username",
            label = "Username",
            help = "Your username is visible to everyone on Hihlo.",
            normalize = { raw -> "@" + raw.trim().removePrefix("@").lowercase() }
        ).apply {
            usernameCheck = { name, done ->
                viewLifecycleOwner.lifecycleScope.launch { done(signUpViewModel.usernameAvailable(name)) }
            }
        }
        openText(
            "@" + cleanUsername(u.username),
            InputType.TYPE_CLASS_TEXT,
            emptyArray(),
            spec,
            "Please enter user name",
            { r, v -> r.copy(username = v) },
            { p, v -> p.copy(username = v.removePrefix("@")) }
        )
    }

    private fun openBio(u: UserDetailsX) = openText(
        u.about,
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
        arrayOf(EditProfileNewFragment.GraphemeLengthFilter(150)),
        ProfileFieldEditor.Spec(
            title = "Bio",
            label = "Bio",
            help = "Your bio is visible to everyone on Hihlo.",
            counterMax = 150,
            counter = { graphemes(it) },
            multiLine = true
        ),
        "Please enter your Bio.",
        { r, v -> r.copy(about = v) },
        { p, v -> p.copy(about = v) }
    )

    private fun openMobile(u: UserDetailsX) = openText(
        u.phone,
        InputType.TYPE_CLASS_PHONE,
        arrayOf(InputFilter.LengthFilter(10)),
        ProfileFieldEditor.Spec(
            title = "Phone number",
            label = "Phone number",
            help = "Your phone number is private. It is used for your account and is not shown on your profile."
        ),
        "Please enter your phone number",
        { r, v -> r.copy(phone = v.trim()) },
        { p, v -> p.copy(phone = v.trim()) }
    )

    /** Read-only page (Ajay: Gender and Email stay locked). */
    private fun openLocked(title: String, value: String?, help: String) {
        val spec = ProfileFieldEditor.Spec(title = title, label = title, help = help).apply { locked = true }
        ProfileFieldEditor.open(requireContext(), sourceField(value, InputType.TYPE_CLASS_TEXT), spec)
    }

    private fun openGender(u: UserDetailsX) =
        openLocked("Gender", u.gender?.lowercase()?.replaceFirstChar { it.uppercase() }, "Your gender can't be changed.")

    private fun openEmail(u: UserDetailsX) =
        openLocked("Email", u.email, "Your email can't be changed right now.")

    /** Date of birth: the box opens the same date picker as Edit profile. */
    private fun openDob(u: UserDetailsX) {
        val spec = ProfileFieldEditor.Spec(
            title = "Date of birth",
            label = "Date of birth",
            help = "Your date of birth is not shown on your profile. You must be 13 or older."
        )
        spec.onBoxTap = { picker -> showDatePicker(picker) }
        spec.onSubmit = { value, done ->
            saveField(done, { it.copy(dob = value) }, { it.copy(dob = value) })
        }
        ProfileFieldEditor.open(requireContext(), sourceField(u.dob, InputType.TYPE_CLASS_TEXT), spec)
    }

    private fun showDatePicker(picker: ProfileFieldEditor.Picker) {
        val max = Calendar.getInstance().apply { add(Calendar.YEAR, -13) }
        val start = (lastProfile?.dob?.let { parseDob(it) } ?: max)
        val dialog = DatePickerDialog(
            picker.context,
            R.style.SpinnerDatePickerDialog,
            { _, year, month, day ->
                val c = Calendar.getInstance().apply { set(year, month, day) }
                picker.setValue(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.time))
            },
            start.get(Calendar.YEAR), start.get(Calendar.MONTH), start.get(Calendar.DAY_OF_MONTH)
        )
        dialog.datePicker.maxDate = max.timeInMillis
        dialog.show()
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        dialog.window?.setGravity(Gravity.BOTTOM)
    }

    private fun parseDob(raw: String): Calendar? = try {
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(raw.take(10))
            ?.let { d -> Calendar.getInstance().apply { time = d } }
            ?.takeIf { it.before(Calendar.getInstance().apply { add(Calendar.YEAR, -13) }) }
    } catch (_: Exception) {
        null
    }

    /** List card under the box, same look as the Edit profile City / Topic lists. */
    private fun listCard(picker: ProfileFieldEditor.Picker): Triple<View, EditText, RecyclerView> {
        val card = LayoutInflater.from(picker.context).inflate(R.layout.dialog_edit_profile_dropdown, null)
        val rv = card.findViewById<RecyclerView>(R.id.rvCities)
        rv.layoutManager = LinearLayoutManager(picker.context)
        rv.overScrollMode = View.OVER_SCROLL_NEVER
        val d = resources.displayMetrics
        rv.layoutParams.height = minOf((240 * d.uiDensity).toInt(), (d.heightPixels * 0.35f).toInt())
        return Triple(card, card.findViewById<EditText>(R.id.etSearchCity), rv)
    }

    /** Location: Country locked (as on Edit profile), City from the cities list. */
    private fun openLocation(u: UserDetailsX) {
        val spec = ProfileFieldEditor.Spec(title = "Location", label = "City", help = "")
        spec.lockedTop = "Country" to (titleCase(u.country) ?: "")
        spec.onBoxTap = { picker -> if (picker.isListOpen) picker.closeList() else showCityList(picker) }
        spec.onSubmit = { value, done ->
            saveField(done, { it.copy(city = value) }, { it.copy(city = value) })
        }
        ProfileFieldEditor.open(requireContext(), sourceField(u.city, InputType.TYPE_CLASS_TEXT), spec)
    }

    private fun showCityList(picker: ProfileFieldEditor.Picker) {
        val (card, search, rv) = listCard(picker)
        val adapter = CityAdapter(cityCache.toList()) {
            picker.setValue(it.city_name)
            picker.closeList()
        }
        rv.adapter = adapter
        var loadingPage = false
        var searchJob: kotlinx.coroutines.Job? = null
        fun loadNextPage() {
            if (loadingPage || !cityHasMore) return
            loadingPage = true
            viewLifecycleOwner.lifecycleScope.launch {
                val res = try {
                    withContext(Dispatchers.IO) { ApiRepository().getCitiesListApi("", "10", cityNextPage.toString()) }
                } catch (_: Exception) { null }
                loadingPage = false
                if (res?.status == 1 && res.code == 200) {
                    val more = res.payload.cities
                    if (more.isEmpty()) cityHasMore = false
                    cityCache.addAll(more.filter { c -> cityCache.none { it.city_name == c.city_name } })
                    cityNextPage++
                    if (search.text.isNullOrEmpty()) adapter.filterList(cityCache.toList())
                }
            }
        }
        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                val lm = recyclerView.layoutManager as? LinearLayoutManager ?: return
                val count = recyclerView.adapter?.itemCount ?: 0
                if (dy > 0 && count > 0 && lm.findLastVisibleItemPosition() >= count - 3 &&
                    search.text.isNullOrEmpty()) loadNextPage()
            }
        })
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString()?.trim().orEmpty()
                searchJob?.cancel()
                if (query.isEmpty()) {
                    adapter.filterList(cityCache.toList())
                    return
                }
                searchJob = viewLifecycleOwner.lifecycleScope.launch {
                    val res = try {
                        withContext(Dispatchers.IO) { ApiRepository().getCitiesListApi(query, "10") }
                    } catch (_: Exception) { null }
                    if (res?.status == 1 && res.code == 200 && search.text.toString().trim() == query) {
                        adapter.filterList(res.payload.cities)
                    }
                }
            }
        })
        picker.showList(card)
        if (cityCache.isEmpty()) loadNextPage()
    }

    /** Interests: one Topic from the interests list (as on Edit profile). */
    private fun openInterests(u: UserDetailsX) {
        val spec = ProfileFieldEditor.Spec(title = "Interests", label = "Topic", help = "")
        spec.onBoxTap = { picker -> if (picker.isListOpen) picker.closeList() else showTopicList(picker) }
        spec.onSubmit = { value, done ->
            saveField(done, { it.copy(interestName = value) }, { it.copy(interest_name = value) })
        }
        ProfileFieldEditor.open(requireContext(), sourceField(u.interest_name, InputType.TYPE_CLASS_TEXT), spec)
    }

    private fun showTopicList(picker: ProfileFieldEditor.Picker) {
        val (card, search, rv) = listCard(picker)
        val adapter = InterestAdapter(topicCache) {
            picker.setValue(it.name.orEmpty())
            picker.closeList()
        }
        rv.adapter = adapter
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString().orEmpty()
                adapter.filterList(topicCache.filter { it.name?.contains(q, ignoreCase = true) == true })
            }
        })
        picker.showList(card)
        if (topicCache.isEmpty()) {
            viewLifecycleOwner.lifecycleScope.launch {
                val res = try {
                    withContext(Dispatchers.IO) { ApiRepository().getInterestListApi() }
                } catch (_: Exception) { null }
                val list = res?.takeIf { it.status == 1 && it.code == 200 }?.payload?.rows.orEmpty()
                if (list.isNotEmpty()) {
                    topicCache = list
                    val q = search.text?.toString().orEmpty()
                    adapter.filterList(list.filter { it.name?.contains(q, ignoreCase = true) == true })
                }
            }
        }
    }

    // ── Save one value through the update profile API ───────────────────────

    /** The whole profile as it is now; edit-profile replaces every field, so none may be left out. */
    private fun currentRequest(u: UserDetailsX, genderId: String) = EditProfileRequest(
        name = u.name.orEmpty(),
        username = "@" + cleanUsername(u.username),
        phone = u.phone.orEmpty(),
        dob = u.dob.orEmpty(),
        gender_id = genderId,
        email = u.email.orEmpty(),
        city = u.city.orEmpty(),
        country = u.country.orEmpty(),
        interestName = u.interest_name.orEmpty(),
        profileImageUrl = u.profile_image.orEmpty(),
        about = u.about.orEmpty()
    )

    /** Gender id for the profile's gender name (Edit profile sends the id its locked list shows). */
    private suspend fun genderId(name: String?): String? {
        if (genderCache.isEmpty()) {
            val res = try {
                withContext(Dispatchers.IO) { ApiRepository().getGenderListApi("login") }
            } catch (_: Exception) { null }
            genderCache = res?.takeIf { it.status == 1 && it.code == 200 }?.payload?.genderList.orEmpty()
        }
        if (genderCache.isEmpty()) return null
        val match = genderCache.firstOrNull { it.gender_name.equals(name?.trim(), ignoreCase = true) }
        return (match ?: genderCache.first()).id.toString()
    }

    /**
     * Sends the profile with only [change] applied. On success the row shows the new value at
     * once ([local]), the saved login data is updated like Edit profile does, and [done](null)
     * closes the page; otherwise [done] gets the server's message for the page to show in red.
     */
    private fun saveField(
        done: (String?) -> Unit,
        change: (EditProfileRequest) -> EditProfileRequest,
        local: (UserDetailsX) -> UserDetailsX
    ) {
        val u = lastProfile ?: return done(SAVE_FAILED)
        viewLifecycleOwner.lifecycleScope.launch {
            val gid = genderId(u.gender) ?: return@launch done(SAVE_FAILED)
            var message: String? = null
            val ok = try {
                val res = withContext(Dispatchers.IO) { ApiRepository().getEditProfileApi(token(), change(currentRequest(u, gid))) }
                message = res.message
                res.status == 1 && res.code == 200
            } catch (e: HttpException) {
                message = try {
                    e.response()?.errorBody()?.string()?.let { JSONObject(it).optString("message") }
                } catch (_: Exception) { null }
                false
            } catch (_: Exception) {
                false
            }
            if (!ok) return@launch done(message?.takeIf { it.isNotBlank() } ?: SAVE_FAILED)
            val updated = local(u)
            lastProfile = updated
            fill(updated)
            rememberLogin(updated)
            done(null)
            profileViewModel.hitProfileDataApi(token(), "1", "1")
        }
    }

    /** Same fields Edit profile copies into the saved login after its update. */
    private fun rememberLogin(u: UserDetailsX) {
        val ctx = context ?: return
        val login = Preferences.getCustomModelPreference<LoginResponse>(ctx, LOGIN_DATA) ?: return
        login.payload?.apply {
            city = u.city
            country = u.country
            dob = u.dob
            email = u.email
            name = u.name
            phone = u.phone
            profileImage = u.profile_image
            username = u.username
            userName = u.username
        }
        Preferences.setCustomModelPreference(ctx, LOGIN_DATA, login)
    }

    // ── Profile Photo: Camera / Gallery, crop, upload, then save ────────────

    private var pendingCameraPhoto: File? = null

    private val galleryPick =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val uri = result.data?.data
            if (result.resultCode == RESULT_OK && uri != null) openCrop(uri)
        }

    private val cameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) launchCamera()
            else Toast.makeText(requireContext(), "Camera permission is needed", Toast.LENGTH_SHORT).show()
        }

    private val takePicture =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
            val file = pendingCameraPhoto
            pendingCameraPhoto = null
            if (saved && file != null && file.exists() && file.length() > 0L && isAdded) openCrop(Uri.fromFile(file))
        }

    /** Same "Change profile photo" sheet as Edit profile. */
    private fun openPhotoOptions() {
        val ctx = requireContext()
        val dm = resources.displayMetrics
        fun dp(v: Int) = (v * dm.uiDensity).toInt()
        val dialog = com.google.android.material.bottomsheet.BottomSheetDialog(ctx)
        val root = android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(16))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xFF1C1C1C.toInt())
                val r = dp(20).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
        }
        root.addView(View(ctx).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(0xFF4A4A52.toInt()); cornerRadius = dp(3).toFloat()
            }
        }, android.widget.LinearLayout.LayoutParams(dp(44), dp(5)).apply {
            gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(12)
        })
        root.addView(TextView(ctx).apply {
            text = "Change profile photo"
            setTextColor(Color.WHITE)
            textSize = 21f
            typeface = resources.getFont(R.font.app_font_semibold)
            setPadding(dp(4), 0, 0, dp(6))
        })
        fun row(icon: Int, label: String, onClick: () -> Unit) {
            root.addView(android.widget.LinearLayout(ctx).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4), 0, dp(4), 0)
                val ta = ctx.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
                background = ta.getDrawable(0)
                ta.recycle()
                addView(android.widget.ImageView(ctx).apply {
                    setImageResource(icon)
                    imageTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
                }, android.widget.LinearLayout.LayoutParams(dp(24), dp(24)))
                addView(TextView(ctx).apply {
                    text = label
                    setTextColor(Color.WHITE)
                    textSize = 16f
                    typeface = resources.getFont(R.font.app_font_medium)
                }, android.widget.LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(14) })
                setOnClickListener {
                    dialog.dismiss()
                    onClick()
                }
            }, android.widget.LinearLayout.LayoutParams(-1, dp(52)))
        }
        row(R.drawable.ic_cover_camera, "Camera") {
            val granted = ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.CAMERA) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            if (granted) launchCamera() else cameraPermission.launch(android.Manifest.permission.CAMERA)
        }
        row(R.drawable.ic_cover_gallery, "Gallery") {
            galleryPick.launch(Intent(Intent.ACTION_PICK).apply { type = "image/*" })
        }
        dialog.setContentView(root)
        (root.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        dialog.show()
        com.app.hihlo.utils.SheetChrome.clean(dialog)
    }

    private fun launchCamera() {
        try {
            val dir = File(requireContext().cacheDir, "camera").apply { mkdirs() }
            val file = File(dir, "profile_camera_${System.currentTimeMillis()}.jpg")
            val uri = androidx.core.content.FileProvider.getUriForFile(
                requireContext(), "${requireContext().packageName}.provider", file
            )
            pendingCameraPhoto = file
            takePicture.launch(uri)
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(requireContext(), "Can't open the camera", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openCrop(uri: Uri) {
        val out = Uri.fromFile(File(requireActivity().cacheDir, "cropped_${System.currentTimeMillis()}.jpg"))
        UCrop.of(uri, out)
            .withOptions(UCrop.Options().apply { setFreeStyleCropEnabled(true) })
            .start(requireContext(), this)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != UCrop.REQUEST_CROP || resultCode != RESULT_OK || data == null) return
        val cropped = UCrop.getOutput(data) ?: return
        val file = cropped.path?.let { File(it) }?.takeIf { it.exists() } ?: return
        uploadPhoto(file)
    }

    /** Uploads to S3 like Edit profile, then saves only profileImageUrl. */
    private fun uploadPhoto(file: File) {
        val ctx = requireContext()
        val login = Preferences.getCustomModelPreference<LoginResponse>(ctx, LOGIN_DATA)?.payload
        val s3 = login?.S3Details
        val key = "${System.currentTimeMillis()}"
        ProcessDialog.showDialog(ctx, true)
        fun failed() {
            ProcessDialog.dismissDialog(true)
            if (isAdded) Toast.makeText(requireContext(), SAVE_FAILED, Toast.LENGTH_SHORT).show()
        }
        try {
            val config = com.amazonaws.ClientConfiguration().apply {
                connectionTimeout = 120000
                socketTimeout = 120000
                maxErrorRetry = 5
            }
            val client = AmazonS3Client(BasicAWSCredentials(s3?.ACCESS_KEY ?: "", s3?.SECRET_KEY ?: ""), config)
            val transfer = TransferUtility.builder().context(ctx.applicationContext).s3Client(client).build()
            com.amazonaws.mobileconnectors.s3.transferutility.TransferNetworkLossHandler.getInstance(ctx.applicationContext)
            transfer.upload(s3?.BUCKET_NAME ?: "", key, file).setTransferListener(object : TransferListener {
                override fun onStateChanged(id: Int, state: TransferState) {
                    if (!isAdded || view == null) { ProcessDialog.dismissDialog(true); return }
                    when (state) {
                        TransferState.COMPLETED -> {
                            val url = "${login?.AWS_CDN_URL}/$key"
                            saveField({ error ->
                                ProcessDialog.dismissDialog(true)
                                if (error != null) {
                                    if (isAdded) Toast.makeText(requireContext(), error, Toast.LENGTH_SHORT).show()
                                } else {
                                    (activity as? HomeActivity)?.updateProfileImage(url)
                                }
                            }, { it.copy(profileImageUrl = url) }, { it.copy(profile_image = url) })
                        }
                        TransferState.FAILED -> failed()
                        else -> Unit
                    }
                }

                override fun onProgressChanged(id: Int, bytesCurrent: Long, bytesTotal: Long) {}
                override fun onError(id: Int, ex: Exception) {
                    ex.printStackTrace()
                }
            })
        } catch (e: Exception) {
            e.printStackTrace()
            failed()
        }
    }

    private fun comingSoon(what: String) =
        Toast.makeText(requireContext(), "$what is coming soon", Toast.LENGTH_SHORT).show()

    companion object {
        /** Last profile seen here, so the page opens with values already in place. */
        private var lastProfile: UserDetailsX? = null

        private const val SAVE_FAILED = "Couldn't save. Please try again."

        /** Lists kept between openings (same idea as Edit profile's city cache). */
        private val cityCache = mutableListOf<Cities>()
        private var cityNextPage = 1
        private var cityHasMore = true
        private var topicCache: List<Interests> = emptyList()
        private var genderCache: List<Gender> = emptyList()

        private fun cleanUsername(raw: String?): String =
            raw?.trim()?.replace("@", "")?.lowercase().orEmpty()

        private fun graphemes(text: String): Int {
            val it = BreakIterator.getCharacterInstance()
            it.setText(text)
            var count = 0
            while (it.next() != BreakIterator.DONE) count++
            return count
        }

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
