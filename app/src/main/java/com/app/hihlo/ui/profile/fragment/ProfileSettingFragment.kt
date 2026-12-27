package com.app.hihlo.ui.profile.fragment

import com.app.hihlo.utils.uiDensity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import androidx.core.content.ContextCompat
import com.app.hihlo.databinding.ItemSettingsDrawerRowBinding
import com.app.hihlo.preferences.UserPreference
import com.app.hihlo.ui.profile.activity.TransactionHistoryActivity
import com.app.hihlo.utils.NotificationServerField
import android.os.Bundle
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
import com.app.hihlo.ui.profile.feed.ProfileFeedFragment
import com.app.hihlo.ui.profile.feed.ProfileFeedViewModel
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
                if (homeActivity != null) {
                    openMyProfileFromDrawer(homeActivity) { homeActivity.profileSelect() }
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
            cardAmount.setOnClickListener { openWallet() }
            // Hihlo Premium page (Ajay 2026-12-16): banner and Upgrade / Manage open it.
            val openPremium = View.OnClickListener {
                val pro = com.app.hihlo.utils.Premium.current(requireContext()).tier == com.app.hihlo.utils.Premium.Tier.PRO
                navigateTo(R.id.premiumFragment, Bundle().apply { putBoolean("open_pro", pro) })
            }
            llHihloPlus.setOnClickListener(openPremium)
            tvUpgrade.setOnClickListener(openPremium)
            bindPremiumBanner()
        }
        setUpRows()
        tvAppVersionText()
    }

    /**
     * Rows of the drawer, ONLY the rows in Ajay's screenshot (2026-12-16). Story Settings, Blocked
     * Users and Delete moved into Account Settings; FAQ, Report, Rate, Share, Info and Terms moved into
     * Help & Support; Call Availability is a tab of Call Settings. Hihlo Premium is "coming soon".
     */
    private fun setUpRows() {
        val b = binding
        drawerRow(b.rowVerification, R.drawable.ic_verified_badge, "Verification", first = true) {
            onVerificationClick?.invoke() ?: navigateTo(R.id.benifitsOfCreatersFragment)
        }
        drawerRow(b.rowCallSettings, R.drawable.call_settings_drawable, "Call Settings", iconSdp = 17) {
            navigateTo(R.id.callSettingsPagerFragment)
        }
        drawerRow(b.rowNotification, R.drawable.notification_drawable, "Notification", iconSdp = 17) {
            navigateTo(R.id.notificationSettingFragment)
        }
        drawerRow(b.rowAccountSettings, R.drawable.ic_sd_account_settings, "Account Settings") {
            navigateTo(R.id.accountSettingsFragment)
        }

        // Thoughts opens the My Thoughts page (Ajay screenshot 2026-12-17), no longer the profile tab.
        drawerRow(b.rowThoughts, R.drawable.ic_thought_cloud, "Thoughts", first = true) { navigateTo(R.id.myThoughtsFragment) }
        // Saved and Reposts open the same page as a tile of my profile, on that tab (Ajay 2026-12-27).
        drawerRow(b.rowSaved, R.drawable.ic_feed_saved, "Saved") { openMyFeed(ProfileFeedViewModel.TAB_SAVED) }
        drawerRow(b.rowReposts, R.drawable.ic_feed_reposts, "Reposts") { openMyFeed(ProfileFeedViewModel.TAB_REPOSTS) }

        drawerRow(b.rowWallet, R.drawable.ic_sd_wallet, "Wallet", first = true) { openWallet() }
        b.rowWallet.llValue.isVisible = true
        b.rowWallet.tvValue.text = "--"
        // Ajay 2026-12-18: no "NEW" badge on Earnings.
        drawerRow(b.rowEarnings, R.drawable.ic_sd_earnings, "Earnings") {
            navigateTo(R.id.earningsFragment)
        }
        drawerRow(b.rowWalletHistory, R.drawable.ic_sd_wallet_history, "Wallet History") {
            startActivity(Intent(requireActivity(), TransactionHistoryActivity::class.java))
        }

        drawerRow(b.rowHelp, R.drawable.ic_sd_help, "Help & Support", first = true) { navigateTo(R.id.helpSupportFragment) }

        drawerRow(b.rowLogout, R.drawable.ic_sd_logout, "Logout", first = true) { navigateTo(R.id.logoutDialogFragment) }
        val red = ContextCompat.getColor(requireContext(), R.color.settings_logout_red)
        b.rowLogout.tvTitle.setTextColor(red)
        b.rowLogout.ivIcon.imageTintList = ColorStateList.valueOf(red)
    }

    /**
     * Banner by subscription (Ajay screenshots 2026-12-16): none = "Hihlo Premium / Unlock premium
     * features / Upgrade" (blue-purple-pink); Plus = "Hihlo [PLUS] / Active · Renews <date> /
     * Manage" same colours; Pro = same in green. Subscription is not live yet (Premium.READY),
     * so it always shows the first one for now.
     */
    private fun bindPremiumBanner() {
        val b = binding
        val state = com.app.hihlo.utils.Premium.current(requireContext())
        val tier = state.tier
        val none = tier == com.app.hihlo.utils.Premium.Tier.NONE
        val pro = tier == com.app.hihlo.utils.Premium.Tier.PRO
        b.tvPremiumTitle.text = if (none) "Hihlo Premium" else "Hihlo"
        b.tvPremiumBadge.isVisible = !none
        b.tvPremiumBadge.text = if (pro) "PRO" else "PLUS"
        b.tvPremiumBadge.setBackgroundResource(if (pro) R.drawable.bg_pm_pro_badge_outlined else R.drawable.bg_pm_plus_badge_outlined)
        b.tvPremiumSub.text = if (none) "Unlock premium features"
            else "Active \u00B7 Renews " + (state.renewsOn ?: "")
        b.llHihloPlus.setBackgroundResource(if (pro) R.drawable.bg_sd_pro_banner else R.drawable.bg_sd_plus_banner)
        val accent = Color.parseColor(if (pro) "#13804F" else if (none) "#6C0357" else "#6C0357")
        b.tvUpgrade.text = if (none) "Upgrade" else "Manage"
        b.tvUpgrade.setTextColor(accent)
        b.ivPremiumCrown.imageTintList = ColorStateList.valueOf(Color.parseColor(if (pro) "#1FA463" else "#8A2DC4"))
    }

    private fun drawerRow(
        row: ItemSettingsDrawerRowBinding,
        icon: Int,
        title: String,
        first: Boolean = false,
        isNew: Boolean = false,
        iconSdp: Int = 16,
        onClick: () -> Unit
    ) {
        row.ivIcon.setImageResource(icon)
        if (iconSdp != 16) {
            val size = resources.getDimensionPixelSize(
                if (iconSdp == 17) com.intuit.sdp.R.dimen._17sdp else com.intuit.sdp.R.dimen._16sdp
            )
            row.ivIcon.layoutParams = row.ivIcon.layoutParams.apply { width = size; height = size }
        }
        row.tvTitle.text = title
        row.tvNew.isVisible = isNew
        row.vDivider.isVisible = !first
        row.clRow.setOnClickListener { onClick() }
    }

    private var onVerificationClick: (() -> Unit)? = null

    /** Verification status pill: Pending amber, Verified green, Rejected red, none = no pill. */
    private fun setVerificationPill(text: String?, bg: String = "#453207", fg: String = "#F5D473") {
        val pill = binding.rowVerification.tvPill
        pill.isVisible = text != null
        if (text == null) return
        pill.text = text
        pill.backgroundTintList = ColorStateList.valueOf(Color.parseColor(bg))
        pill.setTextColor(Color.parseColor(fg))
    }

    private fun openWallet() {
        startActivity(Intent(requireActivity(), RechargeCoinsActivity::class.java))
    }

    private fun comingSoon(what: String) {
        Toast.makeText(requireContext(), "$what is coming soon", Toast.LENGTH_SHORT).show()
    }

    /** Reposts opens the matching tab of my own profile. */
    private fun openMyProfileTab(tab: Int) {
        UserPreference.pendingProfileTab = tab
        val homeActivity = activity as? HomeActivity
        if (homeActivity != null) {
            openMyProfileFromDrawer(homeActivity) {
                homeActivity.profileSelect()
                homeActivity.supportFragmentManager.setFragmentResult("profile_open_tab", Bundle())
            }
        } else {
            navigateTo(R.id.profileFragment)
        }
    }

    /**
     * My profile from a drawer row: opens over the drawer (Back shows the drawer again), unless
     * the drawer was opened on my profile itself; then it just closes and shows the profile.
     */
    private fun openMyProfileFromDrawer(homeActivity: HomeActivity, open: () -> Unit) {
        if (homeActivity.getNavController().currentDestination?.id == R.id.profileFragment) {
            if (homeActivity.isDrawerOpen()) homeActivity.closeSettingsDrawer()
            open()
        } else {
            homeActivity.openFromDrawer(R.id.profileFragment, open)
        }
    }

    /** Where the list is scrolled now (kept when a row opens a page). */
    fun currentScroll(): Int =
        if (::binding.isInitialized) binding.scrollView.scrollY else viewModel2.scrollPosition

    /**
     * Back from a page opened by a row: the drawer shows at the same place it was left
     * (Ajay 2026-12-16). Set before the drawer is drawn, so nothing jumps.
     */
    fun restoreScroll(y: Int) {
        viewModel2.scrollPosition = y
        if (!::binding.isInitialized) return
        binding.scrollView.scrollTo(0, y)
    }

    /** Settings tap (fresh open) starts from the top (Ajay 2026-12-15, still true). */
    fun scrollToTop() {
        viewModel2.scrollPosition = 0
        if (!::binding.isInitialized) return
        binding.scrollView.scrollTo(0, 0)
    }

    private fun tvAppVersionText() {
        val name = try {
            requireContext().packageManager.getPackageInfo(requireContext().packageName, 0).versionName
        } catch (e: Exception) { null }
        // TEMPORARY build check: "· c215" = Clips start from the beginning on scroll back / tab return.
        // Earlier (Ajay 2026-12-16): "· c202" = comment name +10% / tick + caption-page comment switch fix; c201 = 9:16 video preview + blank-topic fix (PR 197 Clips
        // last-frame fix included). Remove with ClipSizeLog.
        binding.tvAppVersion.text = "Hihlo  v" + (name ?: "").substringBefore("-") + "  · c215"
    }

    private fun formatCoins(raw: Any?): String {
        val n = raw?.toString()?.trim()?.toDoubleOrNull() ?: return raw?.toString() ?: "--"
        return java.text.NumberFormat.getIntegerInstance(java.util.Locale.US).format(n.toLong())
    }

    private fun openMyFeed(tab: Int) {
        val me = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId
        navigateTo(R.id.profileFeedFragment, ProfileFeedFragment.myArgs(me?.toString().orEmpty(), tab))
    }

    private fun navigateTo(actionId: Int, bundle: Bundle? = null) {
        val homeActivity = activity as? HomeActivity
        if (homeActivity == null) {
            try { findNavController().navigate(actionId, bundle) } catch (e: Exception) { Log.e("ProfileSetting", "navigate failed", e) }
            return
        }
        // The page opens over the drawer; the drawer is never seen closing (Ajay 2026-12-15).
        homeActivity.openFromDrawer(actionId) {
            try {
                homeActivity.getNavController().navigate(actionId, bundle)
            } catch (e: Exception) {
                Log.e("ProfileSetting", "navigate failed", e)
            }
        }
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
                            // Pushes follow the server switches without opening the Notifications page.
                            NotificationServerField.cache(requireContext(), it.data.payload)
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


            // The whole button switches, not only the small switch in it (Ajay 2026-12-27).
            cardOnline.setOnClickListener { onlineStatusToggle.toggle() }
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
        getProfileApi()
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
                                // Posts | Followers | Following (Ajay 2026-12-15)
                                tvPostsCount.text = (it.data.payload.userDetails.posts_count ?: 0).toString()
                                tvFollowersCount.text = (it.data.payload.userDetails.followers_count ?: 0).toString()
                                tvFollowingCount.text = (it.data.payload.userDetails.following_count ?: 0).toString()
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
                            val coins = formatCoins(it.data.payload.coins)
                            binding.totalCoins.text = coins
                            binding.rowWallet.tvValue.text = coins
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
                    setVerificationPill("Verified", "#123A20", "#4BCA6F")
                    onVerificationClick = {
                        // Verification Successful page: approval date + this profile for the preview card.
                        val me = userDetailsMain
                        val bundle = Bundle().apply {
                            putString("status", "Accepted")
                            putString("verifiedAt", verifiedAt)
                            putString("profileName", me?.name)
                            putString("profileUsername", me?.username)
                            putString("profileImage", me?.profile_image)
                        }
                        navigateTo(R.id.becomeCreatorStatusFragment, bundle)
                    }
                }

                "Rejected" -> {
                    setVerificationPill("Rejected", "#48151C", "#FD575B")

                    onVerificationClick = {
                        val bundle = Bundle().apply {
                            putString("status", "Rejected")
                            putString("reject_reason", rejectReason)
                        }
                        navigateTo(R.id.benifitsOfCreatersFragment, bundle)
                    }
                }

                "Pending" -> {
                    setVerificationPill("Pending")
                    onVerificationClick = {
                        val bundle = Bundle().apply {
                            putString("status", "Pending")
                            putString("requestedAt", requestedAt)
                        }
                        navigateTo(R.id.becomeCreatorStatusFragment, bundle)
                    }
                }

                "No request" -> {
                    setVerificationPill(null)
                    onVerificationClick = {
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