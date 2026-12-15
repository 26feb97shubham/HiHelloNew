package com.app.hihlo.ui.profile.fragment

import com.app.hihlo.utils.uiDensity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.drawerlayout.widget.DrawerLayout
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentProfileSettingBinding
import com.app.hihlo.model.get_profile.UserDetailsX
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.model.set_notification.SetNotificationRequest
import com.app.hihlo.model.staticModel.audioCallCoinsList
import com.app.hihlo.model.staticModel.videoCallCoinsList
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.LOGIN_TYPE
import com.app.hihlo.preferences.ONLINE_STATUS
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.profile.activity.RechargeCoinsActivity
import com.app.hihlo.ui.profile.model.ScrollViewModel
import com.app.hihlo.ui.profile.view_model.GetProfileViewModel
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status
import com.bumptech.glide.Glide
import com.github.tomeees.scrollpicker.ScrollPicker
import com.google.gson.Gson
import kotlinx.coroutines.Runnable

class ProfileSettingFragment : Fragment() {
    private var audioClicked = true
    private var userDetailsMain: UserDetailsX?=null
    private lateinit var binding:FragmentProfileSettingBinding
    private val viewModel: GetProfileViewModel by viewModels()
    private val viewModel2: ScrollViewModel by activityViewModels()
    var isAudioEnable: Boolean?=null
    var isVideoEnable: Boolean?=null
    var selectedLiveStatusId: String?=null
    var scrollYPosition = 0
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val userDetails = arguments?.getParcelable<UserDetailsX>("userDetail")
        userDetailsMain = userDetails
        Log.e("TAG", "onCreate: $userDetails", )
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentProfileSettingBinding.inflate(layoutInflater)
        initViews()
        // Settings drawer (Ajay reference 2026-12-14): the panel is a floating card that starts
        // under the status bar and ends on top of the phone's nav bar. When the same page is
        // opened full screen (nav graph), keep the old room for the floating bottom nav.
        val inDrawer = container?.id == R.id.settingsDrawerContainerStart ||
            container?.id == R.id.settingsDrawerContainerEnd
        // Ajay 2026-12-14: from the Profile page the drawer slides in from the RIGHT; there the
        // round back button sits at the LEFT end of the header and points right (">"), mirroring
        // the Home (left-side) drawer whose button is at the right pointing left ("<").
        if (container?.id == R.id.settingsDrawerContainerEnd) {
            binding.backButton.updateLayoutParams<android.widget.FrameLayout.LayoutParams> {
                gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
                marginStart = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._13sdp)
                marginEnd = 0
            }
            binding.backButton.rotation = 180f
        }
        // Ajay 2026-12-14: Logout was crossing the panel's bottom border. If the drawer never got
        // the insets callback the panel ran behind the nav bar; also read them straight from the
        // window once attached, so the panel always ends above the nav bar.
        binding.root.post {
            val decor = activity?.window?.decorView ?: return@post
            val rootInsets = ViewCompat.getRootWindowInsets(decor) ?: return@post
            run {
                val nav = rootInsets.getInsets(WindowInsetsCompat.Type.navigationBars())
                val status = rootInsets.getInsets(WindowInsetsCompat.Type.statusBars())
                binding.settingsPanel.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    if (topMargin < status.top) topMargin = status.top
                    if (inDrawer && bottomMargin < nav.bottom) bottomMargin = nav.bottom
                }
            }
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val navInsets = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            val statusInsets = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            binding.settingsPanel.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = statusInsets.top
                bottomMargin = if (inDrawer) navInsets.bottom else 0
            }
            if (!inDrawer) {
                val extraBottomPadding = (60 * resources.displayMetrics.uiDensity).toInt()
                val totalBottomSpace = maxOf(navInsets.bottom + extraBottomPadding, (80 * resources.displayMetrics.uiDensity).toInt())
                binding.bottomSpacer.updateLayoutParams<ViewGroup.LayoutParams> {
                    height = totalBottomSpace
                }
            }
            insets
        }
        binding.scrollView.viewTreeObserver.addOnScrollChangedListener {
            viewModel2.scrollPosition = binding.scrollView.scrollY
        }
        binding.scrollView.post {
            binding.scrollView.scrollTo(0, viewModel2.scrollPosition)
        }
        return binding.root
    }

    private fun initViews() {
        val token = "Bearer "+Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken.toString()
        viewModel.hitGetPushNotificationApi(token)
        setUserDetail()
        setObserver()
        setOnlineStatusToggle()
        binding.apply {
            val openProfileListener = View.OnClickListener {
                val homeActivity = activity as? HomeActivity
                if (homeActivity?.isDrawerOpen() == true) {
                    homeActivity.closeSettingsDrawer()
                }
                if (homeActivity != null) {
                    homeActivity.profileSelect()
                } else {
                    navigateTo(R.id.profileFragment)
                }
            }
            profileCardView.setOnClickListener(openProfileListener)
            ivUserImage.setOnClickListener(openProfileListener)
            llUserDetail.setOnClickListener(openProfileListener)
            tvName.setOnClickListener(openProfileListener)
            tvLocation.setOnClickListener(openProfileListener)

            backButton.setOnClickListener {
                val homeActivity = activity as? HomeActivity
                if (homeActivity?.isDrawerOpen() == true) {
                    homeActivity.closeSettingsDrawer()
                } else {
                    findNavController().popBackStack()
                }
            }
            tvUpdate.setOnClickListener {
//                showCustomCoinDialog()
            }
            clCallChargeMain.setOnClickListener {
                // Full Call Settings page (Ajay screenshot 2026-12-15) replaces the old picker dialog.
                navigateTo(R.id.callSettingsFragment)
            }
            clLogoutMain.setOnClickListener {
                navigateTo(R.id.logoutDialogFragment)
            }
            clBlockedUserMain.setOnClickListener {
                navigateTo(R.id.blockedUserFragment)
            }
            clNotificationMain.setOnClickListener {
                navigateTo(R.id.notificationSettingFragment)
            }
            clDeleteAccountMain.setOnClickListener {
                navigateTo(R.id.deleteConfirmationFragment)
            }
            clPasswordMain.setOnClickListener {
                navigateTo(R.id.changePasswordFragment)
            }
            clRateUsMain.setOnClickListener {
                navigateTo(R.id.rateUsFragment)
            }
            clInfoMain.setOnClickListener {
                navigateTo(R.id.infoFragment)
            }
            cardAmount.setOnClickListener {
                val intent = Intent(requireActivity(), RechargeCoinsActivity::class.java)
                startActivity(intent)
            }
            clWalletMain.setOnClickListener {
                val intent = Intent(requireActivity(), RechargeCoinsActivity::class.java)
                startActivity(intent)
            }
            clShareUs.setOnClickListener {
                shareApp()
            }
            clShareUsMain.setOnClickListener {
                shareApp()
            }

        }
    }
    private fun navigateTo(actionId: Int, bundle: Bundle? = null) {
        val homeActivity = activity as? HomeActivity
        if (homeActivity?.isDrawerOpen() == true) {
            homeActivity.closeSettingsDrawer()
        }
        Handler(Looper.getMainLooper()).postDelayed(Runnable {
            try {
                findNavController().navigate(actionId, bundle)
            } catch (e: Exception) {
                (activity as? HomeActivity)?.getNavController()?.navigate(actionId, bundle)
            }
        },250)

    }

    fun refreshData() {
        if (::binding.isInitialized) {
            val token = "Bearer "+Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken.toString()
            viewModel.hitGetPushNotificationApi(token)
            setUserDetail()
            setOnlineStatusToggle()
        }
    }

    override fun onPause() {
        super.onPause()
        viewModel2.scrollPosition = binding.scrollView.scrollY
    }

    override fun onResume() {
        super.onResume()
        binding.scrollView.post {
            binding.scrollView.scrollTo(0, viewModel2.scrollPosition)
        }
        val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken.toString()
        viewModel.hitCoinDetailsApi(token)

        // Get latest creator verification status
        getUserToCreatorStatusDataApi()
    }

     fun refreshCreatorStatus() {
        getProfileApi()
    }

    fun refreshCreatorVerificationStatus() {
        getUserToCreatorStatusDataApi()
    }

    private fun setObserver() {
        viewModel.getPushNotificationLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Following List success: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        if (it.data.code == 200){
                            isAudioEnable = it.data.payload.audioCall=="1"
                            isVideoEnable = it.data.payload.videoCall=="1"
                        }else{
                        }
                    }else{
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

    private fun shareApp() {
        val appLink = "https://play.google.com/store/apps/details?id=${requireContext().packageName}"

        val shareText = """
        Check out this amazing app!
        Download here: $appLink
    """.trimIndent()

        val shareIntent = Intent().apply {
            action = Intent.ACTION_SEND
            putExtra(Intent.EXTRA_TEXT, shareText)
            type = "text/plain"
        }

        startActivity(Intent.createChooser(shareIntent, "Share App"))
    }

    private fun setOnlineStatusToggle() {
        binding.apply {
            if (Preferences.getStringPreference(requireContext(), ONLINE_STATUS)=="online"){
                onlineStatusText.text = "Online"
                onlineStatusToggle.isChecked = true
            }else{
                onlineStatusText.text = "Offline"
                onlineStatusToggle.isChecked = false
            }


            onlineStatusToggle.setOnCheckedChangeListener { _, isChecked ->
                val token = "Bearer "+Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken.toString()

                if (isChecked) {
                    Preferences.setStringPreference(requireContext(), ONLINE_STATUS, "online")
                    onlineStatusText.text = "Online"
                    onlineStatusToggle.isChecked = true
                    selectedLiveStatusId = "1"
                    viewModel.hitUpdateOnlineStatusDataApi(token, liveStatusId = 1)
                } else {
                    Preferences.setStringPreference(requireContext(), ONLINE_STATUS, "offline")
                    onlineStatusText.text = "Offline"
                    onlineStatusToggle.isChecked = false
                    selectedLiveStatusId = "2"
                    viewModel.hitUpdateOnlineStatusDataApi(token, liveStatusId = 2)
                }
            }
        }
    }

    private fun setUserDetail() {
        setPasswordLayoutVisibility()
        getProfileApi()
    }

    private fun setPasswordLayoutVisibility() {
        if (Preferences.getStringPreference(requireContext(), LOGIN_TYPE)=="G"){
            binding.clPasswordMain.visibility = View.GONE
        }else{
            binding.clPasswordMain.visibility = View.VISIBLE
        }
    }

    private fun getUserToCreatorStatusDataApi() {
        viewModel.hitUserToCreatorStatusDataApi(
            "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                requireContext(),
                LOGIN_DATA
            )?.payload?.authToken
        )
    }

    private fun getProfileApi() {
        viewModel.hitProfileDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, "1", "10")
        viewModel.getProfileLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Reels success: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        if (it.data.code == 200){
                          //  setCountData(it.data.payload.userDetails.posts_count, it.data.payload.userDetails.followers_count, it.data.payload.userDetails.following_count)
                            userDetailsMain = it.data.payload.userDetails

                            // Old way
//                            setCreatorStatus(userDetailsMain?.creatorStatus)

                            setOnlineStatus(it.data.payload.userDetails.user_live_status ?: "2")

                            binding.apply {
                                val rawUsername = (it.data.payload.userDetails.username ?: "").trim()
                                tvUserName.text = when {
                                    rawUsername.startsWith("@") -> rawUsername
                                    rawUsername.isNotEmpty() -> "@$rawUsername"
                                    else -> ""
                                }
                                tvName.text = it.data.payload.userDetails.name
                                // Blue tick after the name when verified (Ajay 2026-12-14).
                                ivNameTick.isVisible = Preferences.getCustomModelPreference<LoginResponse>(
                                    requireContext(), LOGIN_DATA
                                )?.payload?.isCreator == 1 ||
                                    it.data.payload.userDetails.isCreator == 1 ||
                                    it.data.payload.userDetails.role.equals("Creator", ignoreCase = true)
                                tvLocation.text = listOfNotNull(it.data.payload.userDetails.city, it.data.payload.userDetails?.country)
                                    .map { part -> part.trim() }
                                    .filter { part -> part.isNotEmpty() && !part.equals("null", ignoreCase = true) }
                                    .joinToString(", ")
                                Glide.with(requireActivity())
                                    .load(it.data.payload.userDetails.profile_image)
                                    .placeholder(R.drawable.profile_placeholder)
                                    .into(ivUserImage)
                            }
                            viewModel.hitCoinDetailsApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken)

                        }else{
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT).show()
                        }
                    }else{
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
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
        viewModel.getUpdateOnlineStatusLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Reels success: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        if (it.data.code == 200){
                            userDetailsMain?.user_live_status = selectedLiveStatusId
                            setOnlineStatus(userDetailsMain?.user_live_status ?: "2")

                        }else{
//                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT).show()
                        }
                    }else{
//                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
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
        viewModel.getCoinDetailsLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Reels success: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        if (it.data.code == 200){
                            binding.totalCoins.text = it.data.payload.coins.toString()
                        }else{
//                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT).show()
                        }
                    }else{
//                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }
                    ProcessDialog.dismissDialog(true)
                }
                Status.LOADING -> {
//                    ProcessDialog.showDialog(requireContext(), true)
                }
                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
            }
        }
        viewModel.getGetUpdateCoinsLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "update coin success: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        if (it.data.code == 200){
                            var loginResponse = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)
                            loginResponse?.payload?.video_call_charges = it.data.payload.updatedCharges.video_call
                            loginResponse?.payload?.audio_call_charges = it.data.payload.updatedCharges.audio_call
                            Preferences.setCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA, loginResponse)

                        }else{
                        }
                    }else{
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

        // NEW CREATOR STATUS API
        viewModel.getUserToCreatorStatusLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("CreatorStatus", "Creator status success: ${Gson().toJson(it)}")

                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {

                            val creatorStatus = it.data.payload?.status

                            Log.e("CreatorStatus", "Creator status = $creatorStatus")

//                            if (it.data?.payload == null) {
//                                setCreatorStatus("No request")
//                            } else {
//                                when (it.data.payload.status) {
//                                    "1" -> setCreatorStatus("Accepted")
//                                    "2" -> setCreatorStatus("Rejected")
//                                    "3" -> setCreatorStatus("Pending")
//                                }
//                            }

                            val payload = it.data?.payload

                            if (payload == null || payload.status.isNullOrEmpty()) {
                                // payload = {} → No request
                                setCreatorStatus("No request")
                            } else {
                                when (payload.status) {
                                    "1" -> setCreatorStatus("Accepted", verifiedAt = payload.updated_at)  // Approved
                                    "2" -> setCreatorStatus("Rejected", payload.reject_reason)
                                    "3" -> setCreatorStatus("Pending", requestedAt = payload.created_at)
                                    else -> setCreatorStatus("No request")
                                }
                            }

                        } else {
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }

                    ProcessDialog.dismissDialog(true)
                }

                Status.LOADING -> {
                    ProcessDialog.showDialog(requireContext(), true)
                }

                Status.ERROR -> {
                    Log.e("CreatorStatus", "Creator status failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
            }
        }
    }
    private fun setOnlineStatus(onlineStatus: String) {
        when(onlineStatus){
            "1"->{
                binding.onlineStatusImage.setImageResource(R.drawable.online_status_green)
            }
            "2", "3"->{
                binding.onlineStatusImage.setImageResource(R.drawable.offline_status_red)
            }
            /*"3"->{
                binding.onlineStatusImage.setImageResource(R.drawable.busy_status)
            }*/
        }
        (requireActivity() as? HomeActivity)?.setOnlineStatus(onlineStatus)
    }
//    private fun setCreatorStatus(creatorStatus: String?) {
//        binding.apply {
//            when(creatorStatus){
//                "Accepted"-> {
//                    binding.tvVerification.text = "Verified"
//                    clVerification.setOnClickListener {
//                        val homeActivity = activity as? HomeActivity
//                        if (homeActivity?.isDrawerOpen() == true) {
//                            homeActivity.closeSettingsDrawer()
//                        }
//                        try {
//                            findNavController().navigate(ProfileSettingFragmentDirections.actionProfileSettingFragmentToBecomeCreatorStatusFragment("Accepted"))
//                        } catch (e: Exception) {
//                            val bundle = Bundle().apply { putString("status", "Accepted") }
//                            (activity as? HomeActivity)?.getNavController()?.navigate(R.id.becomeCreatorStatusFragment, bundle)
//                        }
//                    }
//                }
//                "Rejected"-> {
//                    binding.tvVerification.text = "Become A Creator"
//                    clVerification.setOnClickListener {
//                        navigateTo(R.id.benifitsOfCreatersFragment)
//                    }
//                }
//                "Pending"->{
//                    binding.tvVerification.text = "Request Pending"
//                    clVerification.setOnClickListener {
//                        val homeActivity = activity as? HomeActivity
//                        if (homeActivity?.isDrawerOpen() == true) {
//                            homeActivity.closeSettingsDrawer()
//                        }
//                        try {
//                            findNavController().navigate(ProfileSettingFragmentDirections.actionProfileSettingFragmentToBecomeCreatorStatusFragment("Pending"))
//                        } catch (e: Exception) {
//                            val bundle = Bundle().apply { putString("status", "Pending") }
//                            (activity as? HomeActivity)?.getNavController()?.navigate(R.id.becomeCreatorStatusFragment, bundle)
//                        }
//                    }
//                }
//                "No request"-> {
//                    binding.tvVerification.text = "Become A Creator"
//                    clVerification.setOnClickListener {
//                        navigateTo(R.id.benifitsOfCreatersFragment)
//                    }
//                }
//            }
//        }
//    }

    private fun setCreatorStatus(creatorStatus: String?, rejectReason: String? = null, requestedAt: String? = null, verifiedAt: String? = null) {
        binding.apply {
            when (creatorStatus) {
                "Accepted" -> {
                    binding.tvVerification.text = "Verified"
                    clVerification.setOnClickListener {
                        val homeActivity = activity as? HomeActivity
                        if (homeActivity?.isDrawerOpen() == true) {
                            homeActivity.closeSettingsDrawer()
                        }

                        // Verification Successful page: approval date + this profile for the preview card.
                        val me = userDetailsMain
                        try {
                            findNavController().navigate(ProfileSettingFragmentDirections.actionProfileSettingFragmentToBecomeCreatorStatusFragment(
                                "Accepted",
                                verifiedAt = verifiedAt,
                                profileName = me?.name,
                                profileUsername = me?.username,
                                profileImage = me?.profile_image
                            ))
                        } catch (e: Exception) {
                            val bundle = Bundle().apply {
                                putString("status", "Accepted")
                                putString("verifiedAt", verifiedAt)
                                putString("profileName", me?.name)
                                putString("profileUsername", me?.username)
                                putString("profileImage", me?.profile_image)
                            }

                            (activity as? HomeActivity)?.getNavController()?.navigate(R.id.becomeCreatorStatusFragment, bundle)
                        }
                    }
                }

                "Rejected" -> {
                    binding.tvVerification.text = "Rejected"

                    clVerification.setOnClickListener {
                        val bundle = Bundle().apply {
                            putString("status", "Rejected")
                            putString("reject_reason", rejectReason)
                        }
                        navigateTo(R.id.benifitsOfCreatersFragment, bundle)
                    }
                }

                "Pending" -> {
                    binding.tvVerification.text = "Request Pending"
                    clVerification.setOnClickListener {
                        val homeActivity = activity as? HomeActivity
                        if (homeActivity?.isDrawerOpen() == true) {
                            homeActivity.closeSettingsDrawer()
                        }

                        try {
                            findNavController().navigate(ProfileSettingFragmentDirections.actionProfileSettingFragmentToBecomeCreatorStatusFragment("Pending", requestedAt))
                        } catch (e: Exception) {
                            val bundle = Bundle().apply {
                                putString("status", "Pending")
                                putString("requestedAt", requestedAt)
                            }
                            (activity as? HomeActivity)?.getNavController()?.navigate(R.id.becomeCreatorStatusFragment, bundle)
                        }
                    }
                }

                "No request" -> {
                    binding.tvVerification.text = "Become A Creator"
                    clVerification.setOnClickListener {
                        navigateTo(R.id.benifitsOfCreatersFragment)
                    }
                }
            }
        }
    }

    private fun showCustomCoinDialog() {
        var selectedAudioCoinValue = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.audio_call_charges
        var selectedVideoCoinValue = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.video_call_charges
        val dialogView = layoutInflater.inflate(R.layout.dialog_custom_alert, null)
        val dialog = AlertDialog.Builder(requireContext())
            .setView(dialogView)
            .setCancelable(true)
            .create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        val btnYes = dialogView.findViewById<Button>(R.id.btnYes)
        val audioCoinsPicker = dialogView.findViewById<ScrollPicker>(R.id.audioCoinsPicker)
        val videoCoinsPicker = dialogView.findViewById<ScrollPicker>(R.id.videoCoinsPicker)
        val switchAudioCall = dialogView.findViewById<SwitchCompat>(R.id.switchAudioCall)
        val switchVideo = dialogView.findViewById<SwitchCompat>(R.id.switchVideo)
        audioCoinsPicker.setShownItemCount(3)
        audioCoinsPicker.setItems(audioCallCoinsList)
        audioCoinsPicker.setSelectedTextSize(20f)
        audioCoinsPicker.setSelectorColor(binding.root.context.getColor(R.color.theme))
        audioCoinsPicker.setSelectedTextColor(binding.root.context.getColor(R.color.theme))
        audioCoinsPicker.setTextColor(binding.root.context.getColor(R.color.black))
        audioCoinsPicker.setTextBold(true)
        audioCoinsPicker.setSelectorLineWidth(5F)
        val initialIndex = audioCallCoinsList.indexOfFirst { it.startsWith("${selectedAudioCoinValue.toString().trim()} ") }
        if (initialIndex != -1) {
            audioCoinsPicker.value = initialIndex // set index directly
        }else{
            audioCoinsPicker.value = 0
        }
        audioCoinsPicker.addOnValueChangedListener {
            selectedAudioCoinValue = audioCoinsPicker.selectedItemText.substringBefore(" ").toIntOrNull() ?: 0
        }
        videoCoinsPicker.setShownItemCount(3)
        videoCoinsPicker.setItems(videoCallCoinsList)
        videoCoinsPicker.setSelectedTextSize(20f)
        videoCoinsPicker.setSelectorColor(binding.root.context.getColor(R.color.theme))
        videoCoinsPicker.setSelectedTextColor(binding.root.context.getColor(R.color.theme))
        videoCoinsPicker.setTextColor(binding.root.context.getColor(R.color.black))
        videoCoinsPicker.setTextBold(true)
        val initialVideoCoinIndex = videoCallCoinsList.indexOfFirst { it.startsWith("${selectedVideoCoinValue.toString().trim()} ") }
        if (initialVideoCoinIndex != -1) {
            videoCoinsPicker.value = initialVideoCoinIndex // set index directly
        }else{
            videoCoinsPicker.value = 0
        }
        videoCoinsPicker.addOnValueChangedListener {
            selectedVideoCoinValue = videoCoinsPicker.selectedItemText.substringBefore(" ").toIntOrNull() ?: 0
        }
        btnYes.setOnClickListener {
                val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                    requireContext(), LOGIN_DATA
                )?.payload?.authToken
                viewModel.hitUpdateCoinsApi(token, selectedAudioCoinValue.toString(), selectedVideoCoinValue.toString())
                dialog.dismiss()
            }
        switchVideo.isChecked = isVideoEnable == true
        switchAudioCall.isChecked = isAudioEnable == true
        switchVideo.setOnCheckedChangeListener { _, isChecked ->
            isVideoEnable = isChecked
            hitSetPushNotificationsApi(SetNotificationRequest(videoCall = isChecked.toInt()))
        }
        switchAudioCall.setOnCheckedChangeListener { _, isChecked ->
            isAudioEnable = isChecked
            hitSetPushNotificationsApi(SetNotificationRequest(audioCall = isChecked.toInt()))
        }
        dialog.show()
    }
    fun hitSetPushNotificationsApi(request: SetNotificationRequest){
        val token = "Bearer "+Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken.toString()
        viewModel.hitSetPushNotificationApi(token, request = request)
    }
    fun Boolean.toInt() = if (this) 1 else 2
}