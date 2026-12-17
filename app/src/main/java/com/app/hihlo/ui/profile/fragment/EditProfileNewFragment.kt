package com.app.hihlo.ui.profile.fragment

import com.app.hihlo.utils.uiDensity
import androidx.lifecycle.lifecycleScope
import com.app.hihlo.utils.keepBelowStatusBar
import kotlinx.coroutines.launch
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Activity.RESULT_OK
import android.app.DatePickerDialog
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.Spanned
import android.text.TextWatcher
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toDrawable
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.amazonaws.auth.BasicAWSCredentials
import com.amazonaws.mobileconnectors.s3.transferutility.TransferListener
import com.amazonaws.mobileconnectors.s3.transferutility.TransferState
import com.amazonaws.mobileconnectors.s3.transferutility.TransferUtility
import com.amazonaws.services.s3.AmazonS3Client
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentEditProfileNewBinding
import com.app.hihlo.model.city_list.response.Cities
import com.app.hihlo.model.edit_profile.request.EditProfileRequest
import com.app.hihlo.model.get_profile.UserDetailsX
import com.app.hihlo.model.interest_list.response.Interests
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.profile.adapter.CityAdapter
import com.app.hihlo.ui.profile.adapter.InterestSpinnerAdapter
import com.app.hihlo.ui.profile.view_model.EditProfileViewModel
import com.app.hihlo.ui.signUpToHome.SignupFlowActivity
import com.app.hihlo.utils.CommonUtils
import com.app.hihlo.utils.CommonUtils.touchHideKeyBoard
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status
import com.bumptech.glide.Glide
import com.google.common.io.Files.getFileExtension
import com.google.gson.Gson
import com.yalantis.ucrop.UCrop
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.activityViewModels
import com.app.hihlo.model.city_list.response.CityListResponse
import com.app.hihlo.model.gender_list.Gender
import com.app.hihlo.ui.profile.adapter.InterestAdapter
import com.app.hihlo.ui.signUpToHome.SignUpToHomeViewModel
import com.app.hihlo.utils.CommonUtils.touchHideKeyBoard
import com.app.hihlo.utils.UsernameInputFilter
import com.app.hihlo.utils.getLength
import com.app.hihlo.utils.getString
import java.text.BreakIterator
import kotlin.collections.isNotEmpty
import kotlin.collections.toMutableList
import kotlin.getValue

class EditProfileNewFragment : Fragment() {
    private lateinit var binding: FragmentEditProfileNewBinding
    companion object {
        /** Bio limit in letters (Ajay 2026-12-17: 200, nothing more can be typed or pasted). */
        const val BIO_MAX = 200
    }

    private var userDetailsMain: UserDetailsX? = null
    private var intrestList: List<Interests>? = null
    var imageUrl = ""
    var newImageUrl = ""
    var intrestName = ""
    var cityId = ""
    var selectedGenderId_: Int? = null
    var citiesList: List<Cities> = listOf()
    var isValidUsername = 1
    private lateinit var imagePickerLauncher: ActivityResultLauncher<Intent>
    private val viewModel: EditProfileViewModel by viewModels()
    private val mViewModel: SignUpToHomeViewModel by activityViewModels()

    var from = ""

    var selectedImageUri = Uri.EMPTY

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        from = arguments?.getString("from").toString()
        val userDetails = arguments?.getParcelable<UserDetailsX>("userDetail")
        userDetailsMain = userDetails

        Log.e("TAG", "Received user details: $userDetailsMain \n $from")
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        binding = FragmentEditProfileNewBinding.inflate(layoutInflater)
        initViews()
        apiOberserver()
//        usernameTextWatcher()
        showCharCount()
        binding.root.setOnClickListener {
//            CommonUtils.hideKeyboard(requireActivity())
            CommonUtils.touchHideKeyBoard(binding.root, requireActivity())
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner) {
            if (from == "social" || from == "normal") {
            } else findNavController().popBackStack()
        }
        binding.etAbout.filters = arrayOf(GraphemeLengthFilter(BIO_MAX))
        binding.etAbout.movementMethod = android.text.method.ArrowKeyMovementMethod.getInstance()
        binding.etAbout.isNestedScrollingEnabled = false
        binding.etAbout.isVerticalScrollBarEnabled = true
        binding.etAbout.overScrollMode = View.OVER_SCROLL_ALWAYS
        binding.etAbout.setOnTouchListener { view, event ->
            val editText = view as? EditText
            val canScroll = editText != null && (
                editText.lineCount > editText.maxLines ||
                editText.canScrollVertically(1) ||
                editText.canScrollVertically(-1)
            )
            if (canScroll) {
                view.parent?.requestDisallowInterceptTouchEvent(true)
                binding.nestedScrollView.requestDisallowInterceptTouchEvent(true)
            }
            when (event.action and MotionEvent.ACTION_MASK) {
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.parent?.requestDisallowInterceptTouchEvent(false)
                    binding.nestedScrollView.requestDisallowInterceptTouchEvent(false)
                }
            }
            false
        }
        binding.etAbout.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                binding.nestedScrollView.postDelayed({
                    if (isAdded && ::binding.isInitialized) {
                        binding.nestedScrollView.smoothScrollTo(0, binding.llAbout.bottom)
                    }
                }, 200)
            }
        }
        binding.etAbout.setOnClickListener {
            binding.nestedScrollView.postDelayed({
                if (isAdded && ::binding.isInitialized) {
                    binding.nestedScrollView.smoothScrollTo(0, binding.llAbout.bottom)
                }
            }, 200)
        }
        // Last, so these taps replace the inline-typing listeners above.
        setupFieldEditors()
        return binding.root
    }

    private fun setBottomMargin() {
        val layoutParams = binding.mainLayout.layoutParams as? ViewGroup.MarginLayoutParams
        layoutParams?.let {
            it.bottomMargin = 0
            binding.mainLayout.layoutParams = it
        }
    }

    private fun showCharCount() {
        binding.etAbout.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                //val currentLength = s?.length ?: 0
                val currentLength = getGraphemeCount(s.toString())
                Log.e("LENGTH", "LENGTH>>> " + currentLength + " | full text: ${s}")
                binding.tvCount.text = "$currentLength/$BIO_MAX"
            }

            override fun afterTextChanged(s: Editable?) {}
        })
    }

    /**
     * Hard limit in letters (emoji = 1). Ajay 2026-12-17: typing past the bio limit made the
     * counter climb by itself and the page hang. Cause: when the new text did not fit, this
     * filter started from the WHOLE existing text (dest) as the "allowed" result, so an extra
     * letter inserted the bio again, the keyboard re-sent it, and it kept growing. Now only the
     * part of the new input that still fits is kept ("" when the box is full).
     */
    class GraphemeLengthFilter(private val max: Int) : InputFilter {
        override fun filter(
            source: CharSequence?,
            start: Int,
            end: Int,
            dest: Spanned?,
            dstart: Int,
            dend: Int,
        ): CharSequence? {
            val input = source?.subSequence(start, end)?.toString().orEmpty()
            val before = dest?.toString().orEmpty()
            val kept = before.substring(0, dstart) + before.substring(dend)
            val room = max - getGraphemeCount(kept)
            if (room <= 0) return ""
            if (getGraphemeCount(input) <= room) return null
            val it = BreakIterator.getCharacterInstance()
            it.setText(input)
            var n = 0
            var cut = 0
            while (n < room) {
                val next = it.next()
                if (next == BreakIterator.DONE) break
                cut = next
                n++
            }
            return input.substring(0, cut)
        }

        private fun getGraphemeCount(text: String): Int {
            val it = BreakIterator.getCharacterInstance()
            it.setText(text)
            var count = 0
            while (it.next() != BreakIterator.DONE) {
                count++
            }
            return count
        }
    }

    fun getGraphemeCount(text: String): Int {
        val it = BreakIterator.getCharacterInstance()
        it.setText(text)
        var count = 0
        var start = it.first()
        while (it.next() != BreakIterator.DONE) {
            count++
        }
        return count
    }

    private fun usernameTextWatcher() {
        binding.etUserName.apply {
            doAfterTextChanged {
                if (it.isNullOrEmpty()) return@doAfterTextChanged

                if (!it.startsWith("@")) {
                    it.insert(0, "@")
                }

                if (selectionStart < 1) {
                    setSelection(1)
                }
                mViewModel.mUserNameLiveData.value = text.toString()
                mViewModel.checkUsernameApi()
            }
            filters = arrayOf(
                UsernameInputFilter(),
                InputFilter.LengthFilter(40)
            )

            setText("@")
            setSelection(getLength())
            setOnKeyListener { _, keyCode, event ->
                if (keyCode == KeyEvent.KEYCODE_DEL &&
                    event.action == KeyEvent.ACTION_DOWN &&
                    selectionStart == 1 &&
                    getLength() == 1
                ) {
                    true // block delete
                } else {
                    false
                }
            }
        }
    }

    private fun initViews() {
        setUserDetail()
        hitGenderList()
        touchHideKeyBoard(binding.root, requireActivity())
        binding.backButton.setOnClickListener {
            findNavController().popBackStack()
        }
        imagePickerLauncher =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                if (result.resultCode == RESULT_OK) {
                    val imageUri: Uri? = result.data?.data
//                selectedImageUri = imageUri
                    if (imageUri != null) {
                        openCropActivity(imageUri)
                    } else {
                        Toast.makeText(requireActivity(), "Cancelled", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        binding.spinTopic.setOnClickListener {
            loadTopicSpinner(intrestList) { selectedCity ->
                // Use selectedCity object (id, name)
                binding.spinTopic.text =
                    selectedCity.name // Replace Spinner with TextView or set programmatically
                intrestName = selectedCity.name ?: ""
            }
        }
        binding.spinCity.setOnClickListener {
            showCitySelectionDialog(citiesList) { selectedCity ->
                // Use selectedCity object (id, name)
                binding.spinCity.text =
                    selectedCity.city_name // Replace Spinner with TextView or set programmatically
                cityId = selectedCity.city_name.toString()
            }
        }
//        binding.spinGender.setOnClickListener {
//        }


    }

    /**
     * Instagram-style Edit profile (Ajay, 2026-12-07): Name, Username and Bio open their
     * own full-screen editor (ProfileFieldEditor) instead of typing on this page. The
     * editor's check writes back into these same fields, so validation, the username
     * check and Save work exactly as before.
     */
    private fun setupFieldEditors() {
        fun asTapField(field: EditText, box: View, spec: () -> ProfileFieldEditor.Spec) {
            field.isFocusable = false
            field.isFocusableInTouchMode = false
            field.isCursorVisible = false
            field.isLongClickable = false
            val open = View.OnClickListener {
                if (!field.isEnabled) return@OnClickListener
                val sp = spec()
                if (singleSave) {
                    // Ajay 2026-12-17: this page saves one field at a time, like Account Settings.
                    sp.onSubmit = { value, done ->
                        if (value.isBlank()) done("Please enter your ${sp.label.lowercase()}.")
                        else {
                            val old = field.text?.toString().orEmpty()
                            field.setText(value)
                            saveSingle { err -> if (err != null) field.setText(old); done(err) }
                        }
                    }
                }
                ProfileFieldEditor.open(requireContext(), field, sp)
            }
            field.setOnClickListener(open)
            box.setOnClickListener(open)
        }
        binding.apply {
            asTapField(etName, llName) {
                ProfileFieldEditor.Spec(
                    title = "Name",
                    label = "Name",
                    help = "Help people discover your account by using the name you're known by: " +
                        "either your full name, nickname, or business name."
                )
            }
            asTapField(etUserName, llUserName) {
                ProfileFieldEditor.Spec(
                    title = "Username",
                    label = "Username",
                    help = "Your username is visible to everyone on Hihlo.",
                    normalize = { raw ->
                        val clean = raw.trim().removePrefix("@").lowercase()
                        "@$clean"
                    }
                ).apply {
                    // Live "is it free?" check while typing (Ajay, 2026-12-08), same API as signup.
                    usernameCheck = { name, done ->
                        viewLifecycleOwner.lifecycleScope.launch {
                            done(mViewModel.usernameAvailable(name))
                        }
                    }
                }
            }
            asTapField(etAbout, llAbout) {
                ProfileFieldEditor.Spec(
                    title = "Bio",
                    label = "Bio",
                    help = "Your bio is visible to everyone on Hihlo.",
                    counterMax = BIO_MAX,
                    counter = { getGraphemeCount(it) },
                    multiLine = true
                )
            }
            asTapField(etPhoneNumber, llPhoneNumber) {
                ProfileFieldEditor.Spec(
                    title = "Phone number",
                    label = "Phone number",
                    help = "Your phone number is private. It is used for your account and is not shown on your profile."
                )
            }
            // DOB, City and Topic: the whole box opens its picker, like Instagram's rows.
            llDOB.setOnClickListener { if (etDOB.isEnabled) etDOB.performClick() }
            llCity.setOnClickListener { if (spinCity.isEnabled) spinCity.performClick() }
            llTopic.setOnClickListener { if (spinTopic.isEnabled) spinTopic.performClick() }
            // Gender: same in-page list as City / Topic (not the spinner's own popup).
            llGender.setOnClickListener { if (spinGender.isEnabled) showGenderDropdown() }
            spinGender.setOnTouchListener { _, e ->
                if (e.action == MotionEvent.ACTION_UP && spinGender.isEnabled) showGenderDropdown()
                true
            }
            // "Edit picture" and the photo itself open the same picker as the camera badge.
            changeProfilePicture.setOnClickListener { ivEditIcon.performClick() }
            profileCardView.setOnClickListener { ivEditIcon.performClick() }
        }
        if (singleSave) setupSingleSave()
    }

    // ── Single-field save (Ajay 2026-12-17) ─────────────────────────────────────────────

    /**
     * Edit profile from the profile (not the signup "Complete Profile" step): no bottom Save.
     * Every field opens its own page with its own Save (same pages as Account Settings);
     * Save sends edit-profile with only that value changed and goes straight back here.
     */
    private val singleSave: Boolean get() = from != "social" && from != "normal"

    private fun setupSingleSave() {
        binding.apply {
            bottomLayout.visibility = View.GONE
            // The page runs to the bottom of the screen (behind the nav buttons when scrolled).
            (nestedScrollView.layoutParams as? ConstraintLayout.LayoutParams)?.let { lp ->
                lp.bottomToTop = ConstraintLayout.LayoutParams.UNSET
                lp.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
                nestedScrollView.layoutParams = lp
            }
            mainLayout.fitsSystemWindows = false
            mainLayout.setPadding(0, 0, 0, 0)
            mainLayout.keepBelowStatusBar()
            nestedScrollView.clipToPadding = false
            androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(nestedScrollView) { v, insets ->
                val nav = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom
                v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight,
                    nav + resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._14sdp))
                insets
            }
            androidx.core.view.ViewCompat.requestApplyInsets(mainLayout)

            etDOB.setOnClickListener {
                openPickerPage(
                    ProfileFieldEditor.Spec(
                        title = "Date of birth", label = "Date of birth",
                        help = "Your date of birth is not shown on your profile. You must be 13 or older."
                    ).apply { onBoxTap = { picker -> ProfilePickers.datePicker(picker, etDOB.text?.toString()) } },
                    etDOB.text?.toString(),
                    apply = { v -> etDOB.setText(v) },
                    revert = { v -> etDOB.setText(v) }
                )
            }
            spinCity.setOnClickListener {
                openPickerPage(
                    ProfileFieldEditor.Spec(title = "Location", label = "City", help = "").apply {
                        lockedTop = "Country" to etCountry.text?.toString().orEmpty()
                        onBoxTap = { picker ->
                            if (picker.isListOpen) picker.closeList()
                            else ProfilePickers.cityList(viewLifecycleOwner.lifecycleScope, picker)
                        }
                    },
                    cityId,
                    apply = { v -> cityId = v; spinCity.text = v },
                    revert = { v -> cityId = v; spinCity.text = v }
                )
            }
            spinTopic.setOnClickListener {
                openPickerPage(
                    ProfileFieldEditor.Spec(title = "Interests", label = "Topic", help = "").apply {
                        onBoxTap = { picker ->
                            if (picker.isListOpen) picker.closeList()
                            else ProfilePickers.topicList(viewLifecycleOwner.lifecycleScope, picker)
                        }
                    },
                    intrestName,
                    apply = { v -> intrestName = v; spinTopic.text = v },
                    revert = { v -> intrestName = v; spinTopic.text = v }
                )
            }
        }
    }

    /** DOB / City / Topic page: tap the box to pick, Save sends it, then back to this page. */
    private fun openPickerPage(spec: ProfileFieldEditor.Spec, current: String?, apply: (String) -> Unit, revert: (String) -> Unit) {
        val old = current.orEmpty().takeIf { it != "null" }.orEmpty()
        spec.onSubmit = { value, done ->
            if (value.isBlank()) done("Please choose a value.")
            else {
                apply(value)
                saveSingle { err -> if (err != null) revert(old); done(err) }
            }
        }
        val source = EditText(requireContext()).apply { setText(old) }
        ProfileFieldEditor.open(requireContext(), source, spec)
    }

    /** The whole profile as this page shows it now (edit-profile replaces every field). */
    private fun pageRequest(): EditProfileRequest? {
        val gid = selectedGenderId_ ?: return null
        fun clean(v: String?) = v?.takeIf { it != "null" }.orEmpty()
        return EditProfileRequest(
            name = clean(binding.etName.text?.toString()),
            username = clean(binding.etUserName.text?.toString()),
            phone = clean(binding.etPhoneNumber.text?.toString()),
            dob = clean(binding.etDOB.text?.toString()),
            gender_id = gid.toString(),
            email = clean(binding.etEmail.text?.toString()),
            city = clean(cityId),
            country = clean(binding.etCountry.text?.toString()),
            interestName = clean(intrestName),
            profileImageUrl = newImageUrl.ifEmpty { clean(imageUrl) },
            about = clean(binding.etAbout.text?.toString())
        )
    }

    /** Sends the page's profile; [done](null) when saved, else the message to show. */
    private fun saveSingle(done: (String?) -> Unit) {
        val req = pageRequest() ?: return done("Please wait a moment and try again.")
        val ctx = requireContext()
        val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(ctx, LOGIN_DATA)?.payload?.authToken
        viewLifecycleOwner.lifecycleScope.launch {
            var message: String? = null
            val res = try {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.app.hihlo.network_call.repository.ApiRepository().getEditProfileApi(token, req)
                }
            } catch (e: retrofit2.HttpException) {
                message = try {
                    e.response()?.errorBody()?.string()?.let { org.json.JSONObject(it).optString("message") }
                } catch (_: Exception) { null }
                null
            } catch (_: Exception) { null }
            if (res == null || res.status != 1 || res.code != 200) {
                done((res?.message ?: message)?.takeIf { it.isNotBlank() } ?: "Couldn't save. Please try again.")
                return@launch
            }
            val user = res.payload.user
            val login = Preferences.getCustomModelPreference<LoginResponse>(ctx, LOGIN_DATA)
            login?.payload?.apply {
                city = user.city
                country = user.country
                dob = user.dob
                email = user.email
                name = user.name
                phone = user.phone
                profileImage = req.profileImageUrl
                username = user.username
                userName = user.username
            }
            Preferences.setCustomModelPreference(ctx, LOGIN_DATA, login)
            (activity as? HomeActivity)?.updateProfileImage(req.profileImageUrl)
            done(null)
        }
    }

    /** The dropdown open on this page right now (only one at a time). */
    private var openDropdown: BelowFieldDropdown? = null

    /**
     * City / Topic / Gender list that opens right UNDER its field, inside the page
     * (Ajay, 2026-12-07): it is part of the scrolling page, not a popup on top, so the
     * whole screen still scrolls while it is open, and tapping the field again closes
     * it (the old popup swallowed that second tap). Dark card style, field width.
     * Same calls as the old Dialog (findViewById / show / dismiss).
     */
    private inner class BelowFieldDropdown(val anchor: View, showSearch: Boolean = true) {
        private val content: View = layoutInflater.inflate(R.layout.dialog_edit_profile_dropdown, null)
        private val d = resources.displayMetrics.uiDensity

        init {
            content.findViewById<View>(R.id.etSearchCity).visibility =
                if (showSearch) View.VISIBLE else View.GONE
            // Ajay (2026-12-07): the list has a fixed height and scrolls inside it, and the
            // whole page still scrolls. Nested scrolling does exactly that: a drag on the
            // list moves the list first, and what is left at its top / bottom moves the page
            // (the page never steals a drag the list started).
            content.findViewById<RecyclerView>(R.id.rvCities).apply {
                isNestedScrollingEnabled = true
                overScrollMode = View.OVER_SCROLL_NEVER
                layoutParams.height = fixedListHeight()
                addOnScrollListener(object : RecyclerView.OnScrollListener() {
                    override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                        val lm = recyclerView.layoutManager as? LinearLayoutManager ?: return
                        val count = recyclerView.adapter?.itemCount ?: 0
                        if (dy > 0 && count > 0 && lm.findLastVisibleItemPosition() >= count - 3) onReachEnd?.invoke()
                    }
                })
            }
        }

        /** Fixed list height: 240dp, but never more than 35% of the screen (small phones). */
        private fun fixedListHeight(): Int =
            minOf((240 * d).toInt(), (resources.displayMetrics.heightPixels * 0.35f).toInt())

        /** Called when the list is scrolled near its end (City paging). */

        var onReachEnd: (() -> Unit)? = null

        fun <T : View> findViewById(id: Int): T = content.findViewById(id)

        fun dismiss() {
            (content.parent as? ViewGroup)?.removeView(content)
            if (openDropdown === this) openDropdown = null
            CommonUtils.hideKeyboard(requireActivity())
        }

        /** Short lists (Gender): as tall as their rows, at most the fixed height. */
        fun wrapList() {
            val rv = content.findViewById<RecyclerView>(R.id.rvCities)
            rv.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
            rv.post {
                if (rv.height > fixedListHeight()) {
                    rv.layoutParams.height = fixedListHeight()
                    rv.requestLayout()
                }
            }
        }

        fun show() {
            openDropdown?.dismiss()
            val parent = anchor.parent as? ViewGroup ?: return
            val index = parent.indexOfChild(anchor)
            parent.addView(content, index + 1, android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = (6 * d).toInt() })
            openDropdown = this
            // Bring the field and its list into view (only scrolls if needed).
            content.post {
                if (!isAdded) return@post
                val scroll = binding.nestedScrollView
                val bottom = content.bottom + (12 * d).toInt()
                val visibleBottom = scroll.scrollY + scroll.height
                if (bottom > visibleBottom) {
                    val target = minOf(bottom - scroll.height, anchor.top - (8 * d).toInt())
                    scroll.smoothScrollTo(0, target.coerceAtLeast(0))
                }
            }
        }
    }

    /** Tapping a field whose list is open closes it; returns true then. */
    private fun closeIfOpen(anchor: View): Boolean {
        val open = openDropdown ?: return false
        open.dismiss()
        return open.anchor === anchor
    }

    /** Gender list in the same style as City / Topic (no search, short list). */
    private var genderNames: List<String?> = emptyList()

    private fun showGenderDropdown() {
        if (closeIfOpen(binding.llGender)) return
        if (genderNames.isEmpty()) return
        val dropdown = BelowFieldDropdown(binding.llGender, showSearch = false)
        dropdown.wrapList()
        val rv = dropdown.findViewById<RecyclerView>(R.id.rvCities)
        rv.layoutManager = LinearLayoutManager(requireContext())
        val selected = binding.spinGender.selectedItemPosition
        rv.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun getItemCount() = genderNames.size
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val v = layoutInflater.inflate(R.layout.spinner_dropdown_item, parent, false)
                return object : RecyclerView.ViewHolder(v) {}
            }
            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                val tv = holder.itemView as TextView
                tv.text = genderNames[position] ?: ""
                tv.setTextColor(
                    if (position == selected) ContextCompat.getColor(requireContext(), R.color.theme)
                    else Color.WHITE
                )
                tv.setOnClickListener {
                    binding.spinGender.setSelection(holder.bindingAdapterPosition)
                    dropdown.dismiss()
                }
            }
        }
        dropdown.show()
    }

    // ── Profile photo: Camera or Gallery ────────────────────────────────────
    private var pendingCameraPhoto: File? = null

    private val cameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) launchPhotoCamera()
            else Toast.makeText(requireContext(), "Camera permission is needed", Toast.LENGTH_SHORT).show()
        }

    private val takePicture =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
            val file = pendingCameraPhoto
            pendingCameraPhoto = null
            if (!saved || file == null || !file.exists() || file.length() == 0L || !isAdded) return@registerForActivityResult
            openCropActivity(Uri.fromFile(file))
        }

    /** Bottom sheet like the profile cover's: Camera / Gallery. */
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
        row(R.drawable.ic_cover_camera, "Camera") { openPhotoCamera() }
        row(R.drawable.ic_cover_gallery, "Gallery") {
            imagePickerLauncher.launch(Intent(Intent.ACTION_PICK).apply { type = "image/*" })
        }
        dialog.setContentView(root)
        (root.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        dialog.show()
        // No grey dim and no white behind the sheet's corners / nav bar (Ajay).
        com.app.hihlo.utils.SheetChrome.clean(dialog)
    }

    private fun openPhotoCamera() {
        val granted = ContextCompat.checkSelfPermission(
            requireContext(), android.Manifest.permission.CAMERA
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) launchPhotoCamera() else cameraPermission.launch(android.Manifest.permission.CAMERA)
    }

    private fun launchPhotoCamera() {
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

    fun hitGenderList() {
        viewModel.hitGenderListApi()
    }

    private fun openCropActivity(imageUri: Uri) {
        val options = UCrop.Options().apply {
            setFreeStyleCropEnabled(true)
        }
        val destinationUri = Uri.fromFile(
            File(
                requireActivity().cacheDir,
                "cropped_${System.currentTimeMillis()}.jpg"
            )
        )
        UCrop.of(imageUri, destinationUri)
            .withOptions(options)
            .start(requireContext(), this)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data) // Always call super
        Log.i("TAG", "onActivityResult: " + "outside")
        if (resultCode == RESULT_OK) {
            when (requestCode) {
                UCrop.REQUEST_CROP -> {
                    val resultUri = UCrop.getOutput(data!!)
                    Log.i("TAG", "onActivityResult: " + resultUri)
//                    binding.ivUserImage.setImageURI(resultUri)
                    Glide.with(requireContext()).load(resultUri).into(binding.ivUserImage)
                    val fileImage = uriToFile(resultUri ?: Uri.EMPTY, requireActivity())
                    uploadImage(fileImage)
                }
            }
        } else {
            Log.w("HomeFragment", " cropping was cancelled or failed with code: $resultCode")
        }

    }

    private fun apiOberserver() {
        viewModel.hitInterestListDataApi()

        viewModel.getInterestListLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "interest list success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            it.data.payload?.rows?.let { list ->
                                intrestList = list
                            }
                        } else {
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT)
                                .show()
                        }
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT)
                            .show()
                    }
                    ProcessDialog.dismissDialog(true)
                }

                Status.LOADING -> {
                    ProcessDialog.showDialog(requireContext(), true)
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
            }
        }

        viewModel.getEditProfileLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "update profile success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            val list = it.data.payload
                            Log.e("TAG", "apiOberserver: $list")
                            Log.e("TAG", "PRO IMG: $imageUrl | $newImageUrl")
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT)
                                .show()
                            val loginData = Preferences.getCustomModelPreference<LoginResponse>(
                                requireContext(),
                                LOGIN_DATA
                            )
                            loginData?.payload?.apply {
                                city = list.user.city
                                country = list.user.country
                                dob = list.user.dob
                                email = list.user.email
                                userId = list.user.id ?: loginData.payload.userId
                                name = list.user.name
                                phone = list.user.phone
                                profileImage = if (newImageUrl != "") newImageUrl else imageUrl
                                username = list.user.username
                                userName = list.user.username
                            }
                            Preferences.setCustomModelPreference<LoginResponse>(
                                requireContext(),
                                LOGIN_DATA,
                                loginData
                            )
                            if (from == "social" || from == "normal") {
                                val intent = Intent(requireActivity(), HomeActivity::class.java)
                                startActivity(intent)
                                requireActivity().finish()
                            } else {
                                val imageURL = if (newImageUrl != "") newImageUrl else imageUrl
                                if (requireActivity() is HomeActivity) (requireActivity() as HomeActivity).updateProfileImage(
                                    imageURL
                                )
                                findNavController().popBackStack()
                            }

                        } else {
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT)
                                .show()
                        }
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT)
                            .show()
                    }
                    ProcessDialog.dismissDialog(true)
                }

                Status.LOADING -> {
                    ProcessDialog.showDialog(requireContext(), true)
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
            }
        }

        mViewModel.checkUserNameResponse.observe(requireActivity()) {
            if (it?.peekContent() != null) {
                binding.apply {
                    isValidUsername = it.peekContent().payload.usernameAvailable
                    if (it.peekContent().payload.usernameAvailable == 2 || it.peekContent().payload.usernameAvailable == 3) {
                        usernameCheck.setImageResource(R.drawable.cancel_red)
                    } else {
                        usernameCheck.setImageResource(R.drawable.checked_green)
                    }
                }
                mViewModel.checkUserNameResponse.value = null
            }
        }
    }

    private fun setUserDetail() {
        binding.apply {
            if (from == "social" || from == "normal") {
                backButton.visibility = View.VISIBLE
                tittle.text = "Complete Profile"
                updateButton.text = "Update Profile"
                etName.isEnabled = false
                backButton.setOnClickListener {
                    findNavController().navigate(R.id.getStartedFragment)
                }
            } else {
                spinGender.isEnabled = false
                spinGender.isClickable = false
                spinGender.isFocusable = false

            }
            if (from == "normal") {
                etName.isEnabled = false
                etPhoneNumber.isEnabled = false
                etEmail.isEnabled = false
                etCountry.isEnabled = false
                spinCity.isEnabled = false
            }
            var char_length = getGraphemeCount(userDetailsMain?.about.toString())
            tvCount.text = "${char_length}/$BIO_MAX"
            etName.setText(userDetailsMain?.name)
            setUsername(etUserName, userDetailsMain?.username ?: "")
//            etUserName.setText(userDetailsMain?.username)
            etPhoneNumber.setText(userDetailsMain?.phone)
            etDOB.setText(userDetailsMain?.dob)
            etEmail.setText(userDetailsMain?.email)
            etCountry.setText(userDetailsMain?.country)
            etAbout.setText(userDetailsMain?.about)
            imageUrl = userDetailsMain?.profile_image.toString()
            cityId = userDetailsMain?.city.toString()
            spinCity.text = userDetailsMain?.city ?: ""
            spinTopic.text = userDetailsMain?.interest_name ?: ""
            intrestName = userDetailsMain?.interest_name.toString()
            Glide.with(requireActivity())
                .load(userDetailsMain?.profile_image)
                .placeholder(R.drawable.profile_placeholder)
                .into(ivUserImage)
            updateButton.setOnClickListener {
                checkValidation()
            }
            // Single-field save keeps its own Date of birth page (set in setupSingleSave).
            if (!singleSave) etDOB.setOnClickListener {
                openDateCalender()
            }
            // Ajay (2026-12-07): profile photo from Camera or Gallery.
            ivEditIcon.setOnClickListener { openPhotoOptions() }
        }
    }

    private fun setUsername(editText: EditText, username: String?) {

        val clean = username
            ?.replace("@", "")
            ?.lowercase()
            ?: ""

        // SET TEXT FIRST
        editText.setText("@$clean")
        editText.setSelection(editText.text.length)

        // THEN apply filters
        editText.filters = arrayOf(
            UsernameInputFilter(),
            InputFilter.LengthFilter(40) // includes @
        )

        lockAtSymbol(editText)
        attachUsernameWatcher(editText)
    }

    private fun attachUsernameWatcher(editText: EditText) {
        editText.doAfterTextChanged {
            if (editText.selectionStart < 1) {
                editText.setSelection(1)
            }

            val username = editText.text.toString().removePrefix("@")
            if (username.isNotEmpty()) {
                mViewModel.mUserNameLiveData.value = username
                mViewModel.checkUsernameApi()
            }
        }
    }

    private fun lockAtSymbol(editText: EditText) {
        editText.setOnKeyListener { _, keyCode, event ->
            keyCode == KeyEvent.KEYCODE_DEL &&
                    event.action == KeyEvent.ACTION_DOWN &&
                    editText.selectionStart == 1 &&
                    editText.text.length == 1
        }
    }


    fun initializeS3Client(accessKey: String, secretKey: String): AmazonS3Client {
        val credentials = BasicAWSCredentials(accessKey, secretKey)
        val s3Client = AmazonS3Client(credentials)

        // Increase timeout settings
        val clientConfig = com.amazonaws.ClientConfiguration()
        clientConfig.connectionTimeout = 120000 // 120 sec
        clientConfig.socketTimeout = 120000 // 120 sec
        clientConfig.maxErrorRetry = 5 // Retry in case of network issues

        return AmazonS3Client(credentials, clientConfig)
    }

    fun uploadImageToS3(
        context: Context,
        file: File,
        bucketName: String,
        objectKey: String,
        accessKey: String,
        secretKey: String,
    ) {
        // Initialize S3 client
        val s3Client = initializeS3Client(accessKey, secretKey)

        // Initialize TransferUtility
        val transferUtility = TransferUtility.builder()
            .context(context)
            .s3Client(s3Client)
            .build()

        com.amazonaws.mobileconnectors.s3.transferutility.TransferNetworkLossHandler.getInstance(
            context
        )

        // Start the upload
        val uploadObserver = transferUtility.upload(bucketName, objectKey, file)

        // Listen to upload events
        uploadObserver.setTransferListener(object : TransferListener {
            override fun onStateChanged(id: Int, state: TransferState) {
                val safeContext = context ?: return
                if (state == TransferState.COMPLETED) {
                    // Upload completed successfully
//                    val imageUrl = "https://$bucketName.s3.amazonaws.com/$objectKey"
                    val urlCdn = Preferences.getCustomModelPreference<LoginResponse>(
                        safeContext,
                        LOGIN_DATA
                    )?.payload?.AWS_CDN_URL
                    val slash = "/"
                    val imageUrl = "$urlCdn$slash$objectKey"
                    newImageUrl = imageUrl
                    println("Image URL: $imageUrl")
                    val loginData =
                        Preferences.getCustomModelPreference<LoginResponse>(safeContext, LOGIN_DATA)
                    loginData?.payload?.apply {
                        profileImage = newImageUrl
                    }
                    Preferences.setCustomModelPreference<LoginResponse>(
                        safeContext,
                        LOGIN_DATA,
                        loginData
                    )
                    // Single-field save: the new photo is saved right away (no page Save).
                    if (singleSave && isAdded && view != null) {
                        saveSingle { err ->
                            if (err != null && isAdded) Toast.makeText(requireContext(), err, Toast.LENGTH_SHORT).show()
                        }
                    }

                } else if (state == TransferState.FAILED) {
                    // Handle failure
                    println("Upload failed")
                }
            }

            override fun onProgressChanged(id: Int, bytesCurrent: Long, bytesTotal: Long) {
                if (bytesTotal > 0) {
                    val percentDone = (bytesCurrent.toFloat() / bytesTotal * 100).toInt()
                    Log.d("UploadProgress", "Uploaded: $percentDone%")
                }
            }

            override fun onError(id: Int, ex: Exception) {
                // Handle error
                ex.printStackTrace()
            }
        })
    }

    private fun uploadImage(imageFile: File) {
        val s3Data = Preferences.getCustomModelPreference<LoginResponse>(
            requireContext(),
            LOGIN_DATA
        )?.payload?.S3Details
        val bucketName = s3Data?.BUCKET_NAME
        val objectKey = "${System.currentTimeMillis()}"
        uploadImageToS3(
            requireContext(),
            imageFile,
            bucketName ?: "",
            objectKey,
            s3Data?.ACCESS_KEY ?: "",
            s3Data?.SECRET_KEY ?: ""
        )
    }

    fun uriToFile(uri: Uri, activity: Activity): File {
        val contentResolver = activity.contentResolver
        val fileExtension = getFileExtension(uri.toString())
        val fileName = "image_${System.currentTimeMillis()}.$fileExtension"
        val file = File(activity.cacheDir, fileName)

        contentResolver.openInputStream(uri)?.use { inputStream ->
            file.outputStream().use { outputStream ->
                inputStream.copyTo(outputStream)
            }
        }

        return file
    }

    private fun openDateCalender() {
        val calendar = Calendar.getInstance()
        val datePickerDialog = DatePickerDialog(
            requireActivity(),
            com.app.hihlo.R.style.SpinnerDatePickerDialog,
            { view, year, month, dayOfMonth ->
                val selectedCalendar = Calendar.getInstance()
                selectedCalendar.set(year, month, dayOfMonth)

                val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
                val formattedDate = formatter.format(selectedCalendar.time)
                binding.etDOB.setText(formattedDate)
                Log.d("DatePicker", "Selected Date: $formattedDate")
            },
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH)
        )
        val maxSelectableDate = Calendar.getInstance()
        maxSelectableDate.add(Calendar.YEAR, -13)
        datePickerDialog.datePicker.maxDate = maxSelectableDate.timeInMillis
        datePickerDialog.show()
        datePickerDialog.window?.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
        datePickerDialog.window?.setGravity(android.view.Gravity.BOTTOM)

    }

    private fun checkValidation() {
        val etName = binding.etName.getString()
        val etUserName = binding.etUserName.getString()
        val etPhone = binding.etPhoneNumber.getString()
        val dob = binding.etDOB.getString()
        val etEmail = binding.etEmail.getString()
        val aboutMe = binding.etAbout.getString()
        val city = cityId
        val country = binding.etCountry.getString()
        val intrest = intrestName

        if (imageUrl == "" && newImageUrl == "") {
            Toast.makeText(requireActivity(), "Please select your image", Toast.LENGTH_SHORT).show()
        } else if (etName.isEmpty()) {
            Toast.makeText(requireActivity(), "Please enter your name", Toast.LENGTH_SHORT).show()
        } else if (etUserName.isEmpty()) {
            Toast.makeText(requireActivity(), "Please enter user name", Toast.LENGTH_SHORT).show()
        } else if (isValidUsername != 1) {
            Toast.makeText(requireActivity(), "Please enter a valid user name", Toast.LENGTH_SHORT)
                .show()
        } else if (etPhone.isEmpty()) {
            Toast.makeText(requireActivity(), "Please enter your phone number", Toast.LENGTH_SHORT)
                .show()
        } else if (dob.isEmpty()) {
            Toast.makeText(requireActivity(), "Please enter date of birth", Toast.LENGTH_SHORT)
                .show()
        } else if (etEmail.isEmpty()) {
            Toast.makeText(requireActivity(), "Please enter your email", Toast.LENGTH_SHORT).show()
        } else if (!CommonUtils.isValidEmail(etEmail.toString())) {
            Toast.makeText(requireActivity(), "Please enter valid email", Toast.LENGTH_SHORT).show()
        } else if (cityId.isNullOrBlank()) {
            Toast.makeText(requireActivity(), "Please select city", Toast.LENGTH_SHORT).show()
        } else if (aboutMe.isEmpty()) {
            Toast.makeText(requireActivity(), "Please enter your Bio.", Toast.LENGTH_SHORT).show()
        } else {
            var imageUrlToSend = ""
            if (newImageUrl.isEmpty()) {
                imageUrlToSend = imageUrl
            } else {
                imageUrlToSend = newImageUrl
            }
            val gender = binding.spinGender.selectedItemId.toInt() + 1
            val model = EditProfileRequest(
                name = etName.toString(),
                username = etUserName.toString(),
                phone = etPhone.toString(),
                dob = dob.toString(),
                // gender_id = gender.toString(),
                gender_id = selectedGenderId_.toString(),
                email = etEmail.toString(),
                city = city.toString(),
                country = country.toString(),
                interestName = intrest.toString(),
                profileImageUrl = imageUrlToSend,
                about = aboutMe.toString(),


                )
            Log.e("TAG", "checkValidation: $model")
            viewModel.hitEditProfileDataApi(
                "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                    requireContext(),
                    LOGIN_DATA
                )?.payload?.authToken, model
            )
            //updateApi()
        }
    }

    /*private fun loadTopicSpinner(intrestList: List<Interests>) {
        val topicNames = intrestList.map { it.name } ?: emptyList()
        val adapter = ArrayAdapter(
            requireActivity(),
            R.layout.spinner_item_selected, // This layout defines the look of the currently selected item
            topicNames
        )
        adapter.setDropDownViewResource(R.layout.spinner_dropdown_item)
        binding.spinTopic.adapter = adapter
        intrestName.let {
            val position = topicNames.indexOf(it)
            if (position >= 0) {
                binding.spinTopic.setSelection(position)
            }
        }

        binding.spinTopic.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val selectedCity = parent?.getItemAtPosition(position).toString()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {
            }
        }
    }*/
    private fun loadTopicSpinner(intrestList: List<Interests>?, onSelected: (Interests) -> Unit) {
        if (closeIfOpen(binding.llTopic)) return
        // Topics not loaded (yet): ask again, the list opens on the next tap.
        if (intrestList.isNullOrEmpty()) {
            viewModel.hitInterestListDataApi()
            return
        }
        val dialog = BelowFieldDropdown(binding.llTopic)
        val etSearch = dialog.findViewById<EditText>(R.id.etSearchCity)
        val rvCities = dialog.findViewById<RecyclerView>(R.id.rvCities)

        val adapter = InterestAdapter(intrestList) {
//            intrestName = it.name ?: ""
            onSelected(it)

            dialog.dismiss()
        }

        rvCities.layoutManager = LinearLayoutManager(requireContext())
        rvCities.adapter = adapter

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {}
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val filtered = intrestList?.filter {
                    it.name?.contains(s.toString(), ignoreCase = true) == true
                }
                adapter.filterList(filtered ?: listOf())
            }
        })

        dialog.show()


        /*val adapter = InterestSpinnerAdapter(requireContext(), intrestList)
        binding.spinTopic.adapter = adapter

        intrestName.let {
            val position = intrestList.indexOfFirst { interest -> interest.name == it }
            if (position >= 0) {
                binding.spinTopic.setSelection(position)
            }
        }

        binding.spinTopic.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val selectedInterest = intrestList[position]
                // use selectedInterest.id or name or image_url as needed
//                binding.spinTopic.setSelection(position)
                intrestName = intrestList[position].name
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }*/
    }

    /*private fun loadCitySpinner(list: List<Cities>) {
        val cityName = list.map { it.city_name }
        val adapter = ArrayAdapter(
            requireActivity(),
            R.layout.spinner_item_selected, // This layout defines the look of the currently selected item
            cityName
        )
        adapter.setDropDownViewResource(R.layout.spinner_dropdown_item)
        binding.spinCity.adapter = adapter
        cityId.let {
            val position = cityName.indexOf(it)
            if (position >= 0) {
                binding.spinCity.setSelection(position)
            }
        }
        binding.spinCity.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
             override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                 val selectedCity = parent?.getItemAtPosition(position).toString()
             }

            override fun onNothingSelected(parent: AdapterView<*>?) {
           }
        }
    }*/
    /**
     * Cities already loaded (no search), kept between openings: the list shows them
     * at once every time it opens (Ajay, 2026-12-07: the 2nd opening was empty), and
     * the next pages load as the page scrolls.
     */
    private val cityCache: MutableList<Cities> = mutableListOf()
    private var cityNextPage = 1
    private var cityHasMore = true

    private fun showCitySelectionDialog(cityList: List<Cities>, onSelected: (Cities) -> Unit) {
        if (closeIfOpen(binding.llCity)) return
        val dialog = BelowFieldDropdown(binding.llCity)
        val etSearch = dialog.findViewById<EditText>(R.id.etSearchCity)
        val rvCities = dialog.findViewById<RecyclerView>(R.id.rvCities)

        val adapter = CityAdapter(cityCache.toList()) {
            onSelected(it)
            dialog.dismiss()
        }
        rvCities.layoutManager = LinearLayoutManager(requireContext())
        rvCities.adapter = adapter

        // What the list is waiting for: null = nothing, "" = next page, text = a search.
        // Answers for anything else (an old request, the LiveData's last value) are ignored.
        var waitingFor: String? = null
        fun loadNextPage() {
            if (waitingFor != null || !cityHasMore) return
            waitingFor = ""
            viewModel.hitCitiesListDataApi("", "10", cityNextPage.toString())
        }

        // One observer for the list that is open now (an old one would fill a closed list).
        viewModel.getCitiesListLiveData().removeObservers(viewLifecycleOwner)
        viewModel.getCitiesListLiveData().observe(viewLifecycleOwner) {
            if (openDropdown !== dialog) return@observe
            when (it.status) {
                Status.SUCCESS -> {
                    val request = waitingFor ?: return@observe
                    waitingFor = null
                    if (it.data?.status == 1 && it.data.code == 200) {
                        val newList = it.data.payload.cities
                        if (request.isEmpty()) {
                            if (newList.isEmpty()) cityHasMore = false
                            cityCache.addAll(newList.filter { c -> cityCache.none { it.city_name == c.city_name } })
                            cityNextPage++
                            if (etSearch.text.isNullOrEmpty()) adapter.filterList(cityCache.toList())
                        } else if (etSearch.text.toString().trim() == request) {
                            adapter.filterList(newList)
                        }
                    }
                }

                Status.ERROR -> {
                    if (waitingFor != null) {
                        waitingFor = null
                        Toast.makeText(requireContext(), it.message, Toast.LENGTH_SHORT).show()
                    }
                }

                Status.LOADING -> Unit
            }
        }
        // First opening (or nothing cached yet): load page 1.
        if (cityCache.isEmpty()) loadNextPage()

        // Next cities when the list is scrolled near its end.
        dialog.onReachEnd = {
            if (etSearch.text.isNullOrEmpty()) loadNextPage()
        }
        etSearch.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {}
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val query = s.toString().trim()
                if (query.isEmpty()) {
                    waitingFor = null
                    adapter.filterList(cityCache.toList())
                    return
                }
                waitingFor = query
                viewModel.hitCitiesListDataApi(query, "10")  // Call API with search + limit
            }
        })

        dialog.show()
    }


    private fun initGenderSpinner(gendeList: List<Gender>) {
        val genderNames = gendeList.map { it.gender_name }
        this.genderNames = genderNames
        val selectedGenderId = gendeList.map { it.id }

        val adapter = object : ArrayAdapter<String>(
            requireContext(),
            R.layout.spinner_item_selected, // your custom selected item layout
            genderNames
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent)
                // Sits inside the outlined Gender box: no own background.
                view.setBackgroundColor(Color.TRANSPARENT)
                return view
            }

            override fun getDropDownView(
                position: Int,
                convertView: View?,
                parent: ViewGroup,
            ): View {
                val view = super.getDropDownView(position, convertView, parent)
                // Theme dropdown: dark card (popupBackground), selected item in pink.
                view.setBackgroundColor(Color.TRANSPARENT)
                (view as? TextView)?.setTextColor(
                    if (position == binding.spinGender.selectedItemPosition)
                        ContextCompat.getColor(context, R.color.theme) else Color.WHITE
                )
                return view
            }
        }

        adapter.setDropDownViewResource(R.layout.spinner_dropdown_item)
        binding.spinGender.adapter = adapter
        // The list opens under the Gender box, as wide as the box.
        binding.llGender.post {
            if (!isAdded) return@post
            val d = resources.displayMetrics.uiDensity
            binding.spinGender.dropDownWidth = binding.llGender.width
            // Spinner starts 2dp left of the box (14dp padding, -16dp margin).
            binding.spinGender.dropDownHorizontalOffset = (2 * d).toInt()
        }

        // ✅ Pre-select gender if exists
        val selectedIndex =
            genderNames.indexOfFirst { it.equals(userDetailsMain?.gender, ignoreCase = true) }
        if (selectedIndex >= 0) {
            binding.spinGender.setSelection(selectedIndex)
        }

        binding.spinGender.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long,
            ) {
                selectedGenderId_ = selectedGenderId[position]
                Log.d("TAG", "onItemSelected: ${selectedGenderId_}")
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    fun Int.dpToPx(context: Context): Int {
        return (this * context.resources.displayMetrics.uiDensity).toInt()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setObserver()
        view.setOnTouchListener { v, event ->
            if (event.action == MotionEvent.ACTION_DOWN) {
                val focusedView = requireActivity().currentFocus
                if (focusedView is EditText) {
                    val outRect = Rect()
                    focusedView.getGlobalVisibleRect(outRect)
                    if (!outRect.contains(event.rawX.toInt(), event.rawY.toInt())) {
                        focusedView.clearFocus()
                        val imm =
                            requireActivity().getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                        imm.hideSoftInputFromWindow(focusedView.windowToken, 0)
                    }
                }
            }
            false
        }
        setBottomMargin()
    }

    fun setObserver() {
        viewModel.getGenderLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Reels success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            var data = it.data.payload.genderList
                            Log.d("TAG", "setOsdcdcbserver: ${it.data.payload}")
                            initGenderSpinner(data)

                            //  setCountData(it.data.payload.userDetails.posts_count, it.data.payload.userDetails.followers_count, it.data.payload.userDetails.following_count)

                        } else {
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT)
                                .show()
                        }
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT)
                            .show()
                    }
                    ProcessDialog.dismissDialog(true)
                }

                Status.LOADING -> {
                    ProcessDialog.showDialog(requireContext(), true)
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
    }

}