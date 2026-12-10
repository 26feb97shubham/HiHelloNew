package com.app.hihlo.ui.home.activity

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.ViewGroup
import androidx.core.view.updateLayoutParams
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.annotation.IdRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.drawerlayout.widget.DrawerLayout
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavOptions
import androidx.navigation.findNavController
import androidx.navigation.fragment.NavHostFragment
import com.app.hihlo.HiHloApplication
import com.app.hihlo.R
import com.app.hihlo.base.BaseActivity
import com.app.hihlo.databinding.ActivityHomeBinding
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.preferences.UserPreference
import com.app.hihlo.ui.HomeNew.HomeNewFragment
import com.app.hihlo.ui.HomeNew.activity.PlayStatusActivity
import com.app.hihlo.ui.calling.CallStateHolder
import com.app.hihlo.ui.calling.view_model.CallStateViewModel
import com.app.hihlo.ui.profile.fragment.ProfileSettingFragment
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.UserDataManager
import com.app.hihlo.utils.common.ScrollDirectionListener
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class HomeActivity : BaseActivity<ActivityHomeBinding>(), ScrollDirectionListener {

    private lateinit var navController: NavController
    private val CAMERA_MIC_PERMISSION_REQUEST_CODE = 100
    private val OVERLAY_PERMISSION_REQ_CODE = 123
    var applyBottomBarPadding: Boolean = true
    var userImageUrl = ""
    val vm: CallStateViewModel by viewModels()

    override fun hideBottomElements() {
        // Tab bar remains permanently fixed and visible at the bottom
    }

    override fun showBottomElements() {
        showNavigationView()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.dark(ContextCompat.getColor(this, R.color.screen_background_black)),
            navigationBarStyle = androidx.activity.SystemBarStyle.dark(ContextCompat.getColor(this, R.color.black))
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        window.navigationBarColor = ContextCompat.getColor(this, R.color.black)
        setBottomBarPadding()
        CallStateHolder.viewModel = vm
        UserDataManager.setGetBackToHome(this, false)
        UserDataManager.saveChatScrollPosition(binding.root.context, "inbox", 0)
        UserDataManager.setReelsPosition(binding.root.context, 0)
        UserDataManager.setReelMute(this, false)
        RTVariable.reelsCache.clear()
        val navHostFragment =
            supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        navController = navHostFragment.navController
        val loginPref = Preferences.getCustomModelPreference<LoginResponse>(this, LOGIN_DATA)
        userImageUrl = loginPref?.payload?.profileImage?.trim()?.takeIf { it.isNotBlank() && it != "null" } ?: ""
        UserDataManager.setHomeLoaded(this, false)
        UserDataManager.postCommentExpandState(this, false)
        navigationMenuClickListener()
        setBottomNavigation()
        fragmentChangeCallback()
        handleActivityBackButton()
        setupSettingsDrawer()
        requestCameraAndMicrophonePermissions()
        Handler(Looper.getMainLooper()).post {
            handleIntentNavigation(intent)
        }
        if (intent != null) {
            handleIntent(intent)
        }
    }

    private fun setupSettingsDrawer() {
        binding.drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED)
        val screenWidth = resources.displayMetrics.widthPixels
        val drawerWidth = (screenWidth * 0.70).toInt()

        val lpStart = binding.settingsDrawerContainerStart.layoutParams as? androidx.drawerlayout.widget.DrawerLayout.LayoutParams
        if (lpStart != null) {
            lpStart.width = drawerWidth
            lpStart.gravity = GravityCompat.START
            binding.settingsDrawerContainerStart.layoutParams = lpStart
        }

        val lpEnd = binding.settingsDrawerContainerEnd.layoutParams as? androidx.drawerlayout.widget.DrawerLayout.LayoutParams
        if (lpEnd != null) {
            lpEnd.width = drawerWidth
            lpEnd.gravity = GravityCompat.END
            binding.settingsDrawerContainerEnd.layoutParams = lpEnd
        }

        binding.drawerLayout.setScrimColor(0x99000000.toInt())

        binding.drawerLayout.addDrawerListener(object : DrawerLayout.DrawerListener {
            override fun onDrawerSlide(drawerView: View, slideOffset: Float) {}

            override fun onDrawerOpened(drawerView: View) {}

            override fun onDrawerClosed(drawerView: View) {
                // tell HomeNewFragment to update active video
                val navHostFragment = supportFragmentManager.findFragmentById(R.id.nav_host_fragment)
                val homeFragment = navHostFragment?.childFragmentManager?.primaryNavigationFragment
                if (homeFragment is HomeNewFragment) {
                    homeFragment.resumeActiveVideo()
                }
            }

            override fun onDrawerStateChanged(newState: Int) {}
        })
    }

    fun getNavController(): NavController = navController

    /**
     * Page-level touch hook (Ajay, 2026-12-09, profile cover). Runs BEFORE any view sees the
     * touch, so nothing in the page (pull-to-refresh, scroll view, overlapping layouts) can
     * swallow it. Return true to eat the touch. Profile sets it while it is on screen.
     */
    var pageTouchHook: ((android.view.MotionEvent) -> Boolean)? = null

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        val hook = pageTouchHook
        if (hook != null && !isDrawerOpen() && hook(ev)) return true
        return super.dispatchTouchEvent(ev)
    }

    fun isDrawerOpen(): Boolean =
        binding.drawerLayout.isDrawerOpen(GravityCompat.START) ||
        binding.drawerLayout.isDrawerOpen(GravityCompat.END)

    fun openSettingsDrawer(arg:Bundle?=null,gravity: Int = GravityCompat.START) {
        if (gravity == GravityCompat.START) {
            if (binding.drawerLayout.isDrawerOpen(GravityCompat.END)) {
                binding.drawerLayout.closeDrawer(GravityCompat.END)
            }
            val existingFragment = supportFragmentManager.findFragmentByTag("SettingsDrawerFragmentStart")
            if (existingFragment == null) {
                val fragment = ProfileSettingFragment().apply {
                    arguments = arg
                }
                supportFragmentManager.beginTransaction()
                    .replace(R.id.settingsDrawerContainerStart, fragment, "SettingsDrawerFragmentStart")
                    .commitAllowingStateLoss()
            } else{
                if(arg?.getBoolean("refreshCreatorStatus", false) == true){
                    arg.putBoolean("refreshCreatorStatus", false)
                    (existingFragment as? ProfileSettingFragment)?.refreshCreatorStatus()
                }

                // New creator verification API - every drawer open
                (existingFragment as? ProfileSettingFragment)?.refreshCreatorVerificationStatus()
            }
            binding.drawerLayout.openDrawer(GravityCompat.START)
        } else {
            if (binding.drawerLayout.isDrawerOpen(GravityCompat.START)) {
                binding.drawerLayout.closeDrawer(GravityCompat.START)
            }
            val existingFragment = supportFragmentManager.findFragmentByTag("SettingsDrawerFragmentEnd")
            if (existingFragment == null) {
                val fragment = ProfileSettingFragment().apply {
                    arguments = arg
                }
                supportFragmentManager.beginTransaction()
                    .replace(R.id.settingsDrawerContainerEnd, fragment, "SettingsDrawerFragmentEnd")
                    .commitAllowingStateLoss()
            }
            binding.drawerLayout.openDrawer(GravityCompat.END)
        }
    }

    fun closeSettingsDrawer() {
        if (binding.drawerLayout.isDrawerOpen(GravityCompat.START)) {
            binding.drawerLayout.closeDrawer(GravityCompat.START)
        }
        if (binding.drawerLayout.isDrawerOpen(GravityCompat.END)) {
            binding.drawerLayout.closeDrawer(GravityCompat.END)
        }
    }

    fun setOnlineStatusVisibility(boolean: Boolean) {
        binding.onlineStatusImage.isVisible = !boolean
    }

    fun setOnlineStatus(onlineStatus: String) {
        when (onlineStatus) {
            "1" -> {
                binding.onlineStatusImage.setImageResource(R.drawable.online_status_green)
            }

            "2", "3" -> {
                binding.onlineStatusImage.setImageResource(R.drawable.offline_status_red)
            }
        }
    }

    fun updateProfileImage(imageUrl: String?) {
        val clean = imageUrl?.trim()?.takeIf { it.isNotBlank() && it != "null" } ?: ""
        if (clean.isNotEmpty()) {
            userImageUrl = clean
            val currentLogin = Preferences.getCustomModelPreference<LoginResponse>(this, LOGIN_DATA)
            if (currentLogin?.payload != null && currentLogin.payload.profileImage != clean) {
                currentLogin.payload.profileImage = clean
                Preferences.setCustomModelPreference(this, LOGIN_DATA, currentLogin)
            }

        }
        val isProfile = navController.currentDestination?.id == R.id.profileFragment
        updateProfileAvatar(isSelected = isProfile)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntentNavigation(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        if (intent.getBooleanExtra("navigate_to_profile", false)) {
            val userId = intent.getStringExtra("profile_user_id") ?: return
            val from = intent.getStringExtra("profile_from") ?: ""
            val bundle = Bundle().apply {
                putString("isMyProfile", "0")
                putString("userId", userId)
                putString("from", from)
            }
            val navController = findNavController(R.id.nav_host_fragment)
            try {
                navController.navigate(R.id.action_global_profileFragment, bundle)
            } catch (e: Exception) {
                e.printStackTrace()
            }
            intent.removeExtra("navigate_to_profile")
        }
    }

    private fun handleIntentNavigation(intent: Intent) {
        val target = intent.getStringExtra("target_fragment")
        Log.i("TAG", "handleIntentNavigation: " + target)
        when (target) {
            "message" -> {
                UserPreference.CHAT_PUSH_NOTIFICATION_ID = intent.getStringExtra("chat_id") ?: ""
                navController.navigate(R.id.chatListFragment, null, NavOptions.Builder().setLaunchSingleTop(true).setRestoreState(true).setPopUpTo(R.id.homeNewFragment, inclusive = false, saveState = true).build())
            }

            "search" -> navController.navigate(R.id.searchNewFragment, null, NavOptions.Builder().setLaunchSingleTop(true).setRestoreState(true).setPopUpTo(R.id.homeNewFragment, inclusive = false, saveState = true).build())
            "profile" -> navController.navigate(R.id.profileFragment, null, NavOptions.Builder().setLaunchSingleTop(true).setRestoreState(true).setPopUpTo(R.id.homeNewFragment, inclusive = false, saveState = true).build())
            "reels" -> navController.navigate(R.id.reelsFragment, null, NavOptions.Builder().setLaunchSingleTop(true).setRestoreState(true).setPopUpTo(R.id.homeNewFragment, inclusive = false, saveState = true).build())
            "home" -> {
                val args = if (intent.getBooleanExtra("refreshCreatorStatus", false)) {
                    Bundle().apply { putBoolean("refreshCreatorStatus", true) }
                } else {
                    null
                }
                navController.navigate(
                    R.id.homeNewFragment,
                    args,
                    NavOptions.Builder()
                        .setLaunchSingleTop(true)
                        .setRestoreState(true)
                        .setPopUpTo(R.id.homeNewFragment, inclusive = false, saveState = true)
                        .build()
                )
            }
        }
    }

    private fun dismissAnyOpenBottomSheet(fm: FragmentManager): Boolean {
        for (fragment in fm.fragments) {
            if (fragment.isAdded && dismissAnyOpenBottomSheet(fragment.childFragmentManager)) {
                return true
            }
            if (fragment is BottomSheetDialogFragment && (fragment.isVisible || fragment.dialog?.isShowing == true)) {
                fragment.dismissAllowingStateLoss()
                return true
            }
            if (fragment is DialogFragment && (fragment.isVisible || fragment.dialog?.isShowing == true)) {
                fragment.dismissAllowingStateLoss()
                return true
            }
        }
        val roundedSheet = fm.findFragmentByTag("RoundedBottomSheet") as? DialogFragment
        if (roundedSheet != null && (roundedSheet.isVisible || roundedSheet.dialog?.isShowing == true)) {
            roundedSheet.dismissAllowingStateLoss()
            return true
        }
        return false
    }

    private fun handleActivityBackButton() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (dismissAnyOpenBottomSheet(supportFragmentManager)) {
                    return
                }
                if (binding.drawerLayout.isDrawerOpen(GravityCompat.START)) {
                    binding.drawerLayout.closeDrawer(GravityCompat.START)
                    return
                }
                if (binding.drawerLayout.isDrawerOpen(GravityCompat.END)) {
                    binding.drawerLayout.closeDrawer(GravityCompat.END)
                    return
                }
                if (HiHloApplication.isStackMode) {
                    val intent = Intent(this@HomeActivity, PlayStatusActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                    }
                    startActivity(intent)
                    HiHloApplication.isStackMode = false
                } else {
                    val currentDestinationId = navController.currentDestination?.id
                    setOnlineStatusVisibility(false)
                    when (currentDestinationId) {
                        R.id.homeNewFragment -> {
                            finish()
                        }

                        R.id.searchNewFragment, R.id.chatListFragment -> {
                            updateBottomBarState(R.id.homeNewFragment)
                            navController.popBackStack()
                        }

                        R.id.reelsFragment -> {
                            if (UserPreference.navigatedToMyProfile) {
                                navController.popBackStack()
                            } else {
                                popBackToHome()
                            }
                        }

                        R.id.profileFragment -> {
                            updateBottomBarState(R.id.homeNewFragment)
                            navController.popBackStack()
                        }

                        R.id.openAdFragment -> {
                        }

                        else -> {
                            navController.popBackStack()
                        }
                    }
                }
            }
        })
    }

    fun popBackToHome() {
        val popped = navController.popBackStack(R.id.homeNewFragment, false)
        if (!popped) {
            navController.navigate(R.id.homeNewFragment, null, NavOptions.Builder().setLaunchSingleTop(true).setRestoreState(true).setPopUpTo(R.id.homeNewFragment, inclusive = false, saveState = true).build())
        }
        updateBottomBarState(R.id.homeNewFragment)
        showBottomElements()
    }

    private fun popBackToHome2() {
        supportFragmentManager.setFragmentResult("home_click", Bundle())
        updateBottomBarState(R.id.homeNewFragment)
        showBottomElements()
    }

    override fun getLayoutId(): Int {
        return R.layout.activity_home
    }

    private var lastNavInsetsBottom: Int = 0

    fun updateNavBarSpacer() {
        val rootInsets = ViewCompat.getRootWindowInsets(binding.root)
        val fromInsets = rootInsets?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        if (fromInsets > 0) {
            lastNavInsetsBottom = fromInsets
        }
        val spacerHeight = if (isGestureNavigation()) 0 else {
            if (lastNavInsetsBottom > 0) lastNavInsetsBottom else getSystemNavBarHeight()
        }
        binding.navBarSpacer.updateLayoutParams<ViewGroup.LayoutParams> {
            height = spacerHeight
        }
    }

    private fun getSystemNavBarHeight(): Int {
        val resourceId = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        return if (resourceId > 0 && !isGestureNavigation()) {
            resources.getDimensionPixelSize(resourceId)
        } else {
            0
        }
    }

    fun clearBottomBarPadding() {
        updateNavBarSpacer()
    }

    fun setBottomBarPadding() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val navInsets = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            if (navInsets.bottom > 0) {
                lastNavInsetsBottom = navInsets.bottom
            }
            updateNavBarSpacer()
            insets
        }
        updateNavBarSpacer()
    }

    fun fullyResetFloatingButton() {
        // No-op for custom bottom bar
    }

    fun isGestureNavigation(): Boolean {
        val resId = resources.getIdentifier("config_navBarInteractionMode", "integer", "android")
        return resId > 0 && resources.getInteger(resId) == 2
    }

    private fun setBottomNavigation() {
        updateBottomBarState(R.id.homeNewFragment)
    }

    private var cachedProfileUrl: String = ""
    private var cachedProfileSelectedDrawable: Drawable? = null
    private var cachedProfileUnselectedDrawable: Drawable? = null

    private fun updateProfileAvatar(isSelected: Boolean) {
        val cleanUrl = userImageUrl.trim().takeIf { it.isNotBlank() && it != "null" } ?: ""
        if (cleanUrl.isEmpty()) {
            binding.ivNavProfile.setImageResource(R.drawable.profile_icon)
            binding.ivNavProfile.setColorFilter(ContextCompat.getColor(this, R.color.white))
            return
        }

        binding.ivNavProfile.clearColorFilter()
        if (cleanUrl == cachedProfileUrl && cachedProfileSelectedDrawable != null && cachedProfileUnselectedDrawable != null) {
            binding.ivNavProfile.setImageDrawable(
                if (isSelected) cachedProfileSelectedDrawable else cachedProfileUnselectedDrawable
            )
            return
        }

        Glide.with(applicationContext)
            .asBitmap()
            .load(cleanUrl)
            .circleCrop()
            .into(object : CustomTarget<Bitmap>(100, 100) {
                override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                    cachedProfileUrl = cleanUrl
                    cachedProfileSelectedDrawable = getCircularDrawableWithStroke(this@HomeActivity, resource, true)
                    cachedProfileUnselectedDrawable = getCircularDrawableWithStroke(this@HomeActivity, resource, false)
                    binding.ivNavProfile.setImageDrawable(
                        if (isSelected) cachedProfileSelectedDrawable else cachedProfileUnselectedDrawable
                    )
                }

                override fun onLoadCleared(placeholder: Drawable?) {}

                override fun onLoadFailed(errorDrawable: Drawable?) {
                    binding.ivNavProfile.setImageResource(R.drawable.profile_icon)
                    binding.ivNavProfile.setColorFilter(
                        ContextCompat.getColor(this@HomeActivity, if (isSelected) R.color.theme else R.color.white)
                    )
                }
            })
    }

    fun getCircularDrawableWithStroke(
        context: Context,
        bitmap: Bitmap,
        isSelected: Boolean,
    ): Drawable {
        val size = bitmap.width
        val output = createBitmap(size, size)
        val canvas = Canvas(output)
        // White ring on the selected avatar (Ajay reference 2026-12-10).
        val strokeColor = Color.WHITE
        val radius = size / 2f

        val paint = Paint().apply {
            isAntiAlias = true
            shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }

        val borderPaint = Paint().apply {
            isAntiAlias = true
            color = if (isSelected) strokeColor else Color.TRANSPARENT
            style = Paint.Style.STROKE
            strokeWidth = if (isSelected) (size * 0.08f).coerceAtLeast(4f) else 0f
        }

        if (isSelected) {
            // Instagram-style: ring on the outside, a small gap, then the full photo scaled
            // down inside it. Drawing the ring over the photo's edge cut the avatar off.
            val stroke = borderPaint.strokeWidth
            val gap = stroke * 0.75f
            val halfStroke = stroke / 2f
            val innerRadius = (radius - stroke - gap).coerceAtLeast(1f)
            val scale = innerRadius / radius
            paint.shader?.setLocalMatrix(android.graphics.Matrix().apply {
                setScale(scale, scale, radius, radius)
            })
            canvas.drawCircle(radius, radius, innerRadius, paint)
            canvas.drawCircle(radius, radius, radius - halfStroke, borderPaint)
        } else {
            canvas.drawCircle(radius, radius, radius, paint)
        }
        return BitmapDrawable(context.resources, output)
    }

    fun updateBottomBarState(destinationId: Int) {
        val isHome = destinationId == R.id.homeNewFragment
        val isChat = destinationId == R.id.chatListFragment
        val isReels = destinationId == R.id.reelsFragment
        val isSearch = destinationId == R.id.searchNewFragment
        val isProfile = destinationId == R.id.profileFragment

        // Ajay 2026-12-10 (reference strip): white icons everywhere; the selected tab shows a
        // FILLED icon on a dark gradient pill, the others an outline icon.
        binding.ivNavHome.clearColorFilter()
        binding.ivNavHome.setImageResource(if (isHome) R.drawable.ic_nav_home_filled else R.drawable.ic_nav_home)
        binding.ivNavChat.clearColorFilter()
        binding.ivNavChat.setImageResource(if (isChat) R.drawable.ic_nav_chat_filled else R.drawable.ic_nav_chat)
        binding.imgBtn.clearColorFilter()
        binding.imgBtn.setImageResource(if (isReels) R.drawable.ic_nav_clip_filled else R.drawable.ic_nav_clip)
        binding.ivNavSearch.clearColorFilter()
        binding.ivNavSearch.setImageResource(if (isSearch) R.drawable.ic_nav_search_filled else R.drawable.ic_nav_search)
        binding.navPillHome.visibility = if (isHome) View.VISIBLE else View.INVISIBLE
        binding.navPillChat.visibility = if (isChat) View.VISIBLE else View.INVISIBLE
        binding.navPillReels.visibility = if (isReels) View.VISIBLE else View.INVISIBLE
        binding.navPillSearch.visibility = if (isSearch) View.VISIBLE else View.INVISIBLE
        binding.navPillProfile.visibility = if (isProfile) View.VISIBLE else View.INVISIBLE

        // Profile
        updateProfileAvatar(isProfile)

        // Top separator line on tab bar (hidden in Reels section to avoid duplicate line with reel progress bar)
        // No line on Home either: the bar is see-through glass over the feed there.
        binding.vBottomNavDivider.visibility = if (isReels || isHome) View.GONE else View.VISIBLE
    }

    private fun navigationMenuClickListener() {
        binding.tabHome.setOnClickListener {
            homeClick()
        }

        binding.tabChat.setOnClickListener {
            chatClick()
        }

        binding.tabReels.setOnClickListener {
            reelsClick()
        }

        binding.tabSearch.setOnClickListener {
            searchClick()
        }

        binding.tabProfile.setOnClickListener {
            profileClick()
        }
    }

    fun homeClick() {
        updateBottomBarState(R.id.homeNewFragment)
        UserDataManager.setHomeLoaded(this, true)
        RTVariable.ISOTHERCLICKED = false
        RTVariable.ISHOMECLICKED = false
        RTVariable.IS_CHAT_OTHER = true
        RTVariable.CHAT_INSTANCE_KEY_ID = 1
        RTVariable.REELS_INSTANCE_KEY_ID = 1
        RTVariable.SEARCH_SELF_CLICKED = 1
        val currentDestId = navController.currentDestination?.id
        if (currentDestId != R.id.homeNewFragment) {
            navController.navigate(
                R.id.homeNewFragment,
                null,
                NavOptions.Builder()
                    .setLaunchSingleTop(true)
                    .setRestoreState(true)
                    .setPopUpTo(
                        R.id.homeNewFragment,
                        inclusive = false,
                        saveState = true
                    )
                    .build()
            )
        } else {
            supportFragmentManager.setFragmentResult("home_click", Bundle())
        }
    }

    fun chatClick() {
        updateBottomBarState(R.id.chatListFragment)
        UserDataManager.setGetBackToHome(binding.root.context, true)
        UserDataManager.setHomeLoaded(this, false)
        RTVariable.ISOTHERCLICKED = true
        RTVariable.ISHOMECLICKED = false
        RTVariable.IS_CHAT_CLICKED = true
        RTVariable.IS_CHAT_OTHER = false
        RTVariable.IS_CHAT_SELF_OTHER = true
        RTVariable.CHAT_INSTANCE_KEY_ID = 0
        RTVariable.REELS_INSTANCE_KEY_ID = 1
        RTVariable.SEARCH_SELF_CLICKED = 1
        val currentDestId = navController.currentDestination?.id
        if (currentDestId != R.id.chatListFragment) {
            navController.navigate(
                R.id.chatListFragment,
                null,
                NavOptions.Builder()
                    .setLaunchSingleTop(true)
                    .setRestoreState(true)
                    .setPopUpTo(R.id.homeNewFragment, inclusive = false, saveState = true)
                    .build()
            )
        } else {
            val key = if (RTVariable.CHAT_INSTANCE_KEY_ID == 0) "self" else "other"
            supportFragmentManager.setFragmentResult(key, Bundle())
        }
    }

    fun reelsClick() {
        updateBottomBarState(R.id.reelsFragment)
        UserDataManager.setGetBackToHome(binding.root.context, true)
        UserDataManager.setHomeLoaded(this, false)
        RTVariable.ISOTHERCLICKED = true
        RTVariable.ISHOMECLICKED = false
        RTVariable.IS_CHAT_OTHER = true
        RTVariable.CHAT_INSTANCE_KEY_ID = 1
        RTVariable.REELS_INSTANCE_KEY_ID = 0
        RTVariable.SEARCH_SELF_CLICKED = 1
        UserDataManager.setReelsPosition(
            binding.root.context,
            UserDataManager.getReelsPosition(binding.root.context)
        )
        RTVariable.BOTTOM_REELS_ICON_CLICKED = true
        val currentDestId = navController.currentDestination?.id
        if (currentDestId != R.id.reelsFragment) {
            navController.navigate(
                R.id.reelsFragment,
                null,
                NavOptions.Builder()
                    .setLaunchSingleTop(true)
                    .setRestoreState(true)
                    .setPopUpTo(R.id.homeNewFragment, inclusive = false, saveState = true)
                    .build()
            )
        } else {
            val key = if (RTVariable.REELS_INSTANCE_KEY_ID == 0) "self" else "other"
            supportFragmentManager.setFragmentResult(key, Bundle())
        }
    }

    fun searchClick() {
        updateBottomBarState(R.id.searchNewFragment)
        UserDataManager.setGetBackToHome(binding.root.context, true)
        UserDataManager.setHomeLoaded(this, false)
        RTVariable.ISOTHERCLICKED = true
        RTVariable.ISHOMECLICKED = false
        RTVariable.IS_CHAT_OTHER = true
        RTVariable.CHAT_INSTANCE_KEY_ID = 1
        RTVariable.REELS_INSTANCE_KEY_ID = 1
        RTVariable.SEARCH_SELF_CLICKED = 0
        val currentDestId = navController.currentDestination?.id
        if (currentDestId != R.id.searchNewFragment) {
            navController.navigate(
                R.id.searchNewFragment,
                null,
                NavOptions.Builder()
                    .setLaunchSingleTop(true)
                    .setRestoreState(true)
                    .setPopUpTo(R.id.homeNewFragment, inclusive = false, saveState = true)
                    .build()
            )
        } else {
            val key = if (RTVariable.SEARCH_SELF_CLICKED == 0) "self" else "other"
            supportFragmentManager.setFragmentResult(key, Bundle())
        }
    }

    fun profileClick() {
        updateBottomBarState(R.id.profileFragment)
        profileSelect()
    }

    fun profileSelect() {
        val currentDestId = navController.currentDestination?.id
        UserDataManager.setGetBackToHome(binding.root.context, true)
        UserDataManager.setHomeLoaded(this, false)
        RTVariable.ISOTHERCLICKED = true
        RTVariable.ISHOMECLICKED = false
        RTVariable.IS_CHAT_OTHER = true
        RTVariable.CHAT_INSTANCE_KEY_ID = 1
        RTVariable.REELS_INSTANCE_KEY_ID = 1
        RTVariable.SEARCH_SELF_CLICKED = 1
        if (currentDestId != R.id.profileFragment) {
            navigateToProfile(currentDestId, userImageUrl)
        } else {
            supportFragmentManager.setFragmentResult("profile_reselect", Bundle())
        }
    }

    private fun navigateToProfile(currentDestId: Int?, userImageUrl: String) {
        navController.navigate(R.id.profileFragment, null, NavOptions.Builder().setLaunchSingleTop(true).setRestoreState(true).setPopUpTo(R.id.homeNewFragment, inclusive = false, saveState = true).build())
    }

    fun navigateToHome() {
        val popped = navController.popBackStack(R.id.homeNewFragment, false)
        if (!popped) {
            navController.navigate(R.id.homeNewFragment)
        }
    }

    private fun fragmentChangeCallback() {
        navController.addOnDestinationChangedListener { _, destination, arguments ->
            // Ajay 2026-12-10: leaving Home (anywhere) resets the Choose Feed filter to All.
            if (destination.id != R.id.homeNewFragment) {
                androidx.lifecycle.ViewModelProvider(this)[com.app.hihlo.ui.home.view_model.HomeViewModel::class.java]
                    .feedType = com.app.hihlo.ui.HomeNew.FeedType.ALL
            }
            setHomeOverlayBar(destination.id == R.id.homeNewFragment)
            when (destination.id) {
                R.id.homeNewFragment,
                R.id.chatListFragment,
                R.id.searchNewFragment -> {
                    showNavigationView()
                    setBottomBarPadding()
                    updateBottomBarState(destination.id)
                }

                R.id.reelsFragment -> {
                    showNavigationView()
                    setBottomBarPadding()
                    updateBottomBarState(destination.id)
                }

                R.id.profileFragment -> {
                    val isMyProfile = arguments?.getString("isMyProfile") ?: "1"
                    if (isMyProfile == "0") {
                        clearBottomBarPadding()
                        hideNavigationView()
                    } else {
                        showNavigationView()
                        setBottomBarPadding()
                        updateBottomBarState(destination.id)
                    }
                }

                else -> {
                    clearBottomBarPadding()
                    hideNavigationView()
                }
            }
        }
    }

    private var isBottomNavHidden = false

    fun animateHideBottomNav() {
        // Tab bar remains permanently fixed at the bottom on home page
    }

    private var homeOverlayBar: Boolean? = null
    private var homeBarHidden = false

    /**
     * Home only (Ajay 2026-12-10): the bottom bar floats OVER the feed with a 30% visible
     * dark background, and slides away / comes back with the header
     * ([setHomeBottomBarHidden]). Every other page keeps the solid bar under its content.
     */
    fun setHomeOverlayBar(on: Boolean) {
        if (homeOverlayBar == on) return
        homeOverlayBar = on
        val host = findViewById<View>(R.id.nav_host_fragment) ?: return
        (host.layoutParams as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams)?.let { lp ->
            if (on) {
                lp.bottomToTop = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.UNSET
                lp.bottomToBottom = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
            } else {
                lp.bottomToBottom = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.UNSET
                lp.bottomToTop = R.id.clBottomBar
            }
            host.layoutParams = lp
        }
        val dp = resources.displayMetrics.density
        val glass = Color.parseColor("#4D000000")
        binding.clBottomBar.setBackgroundColor(
            if (on) glass else ContextCompat.getColor(this, R.color.screen_background_black)
        )
        binding.navBarSpacer.setBackgroundColor(if (on) glass else Color.BLACK)
        // Above the nav host (elevation 4dp), no shadow under the see-through bar.
        binding.clBottomBar.outlineProvider = if (on) null else android.view.ViewOutlineProvider.BACKGROUND
        binding.clBottomBar.elevation = if (on) 8 * dp else 0f
        if (!on) setHomeBottomBarHidden(false)
    }

    /** Height of the bottom bar (tabs + system nav space); Home pads its feed by this. */
    fun bottomBarHeight(): Int = binding.clBottomBar.height

    /** Home scroll: up = hide, a slight scroll back = show (moves with the Home header). */
    fun setHomeBottomBarHidden(hidden: Boolean) {
        if (hidden && homeOverlayBar != true) return
        if (homeBarHidden == hidden) return
        homeBarHidden = hidden
        val bar = binding.clBottomBar
        bar.animate().cancel()
        bar.animate()
            .translationY(if (hidden) bar.height.toFloat() else 0f)
            .setDuration(180)
            .start()
    }

    fun animateShowBottomNav() {
        if (!binding.clBottomBar.isVisible || !binding.clTabsContainer.isVisible) {
            showNavigationView()
        }
    }

    fun showNavigationView(showDivider: Boolean = true) {
        isBottomNavHidden = false
        homeBarHidden = false
        binding.clBottomBar.animate().cancel()
        binding.clBottomBar.translationY = 0f
        binding.clBottomBar.isVisible = true
        binding.vBottomNavDivider.isVisible = showDivider
        binding.clTabsContainer.isVisible = true
        updateNavBarSpacer()
    }

    fun hideNavigationView() {
        isBottomNavHidden = false
        binding.vBottomNavDivider.isVisible = false
        binding.clTabsContainer.isVisible = false
        binding.clBottomBar.isVisible = true
        updateNavBarSpacer()
    }

    fun selectBottomNavTab(@IdRes itemId: Int) {
        when (itemId) {
            R.id.home -> homeClick()
            R.id.chat -> chatClick()
            R.id.reel -> reelsClick()
            R.id.search -> searchClick()
            R.id.profile -> profileClick()
        }
    }

    fun selectBottomNavTabIcon(@IdRes itemId: Int) {
        selectBottomNavTab(itemId)
    }

    fun selectProfileTabIcon() {
        profileClick()
    }

    private fun requestCameraAndMicrophonePermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val requiredPermissions = mutableListOf(
                Manifest.permission.CAMERA,
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.POST_NOTIFICATIONS
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                requiredPermissions.add(Manifest.permission.BLUETOOTH_CONNECT)
                requiredPermissions.add(Manifest.permission.BLUETOOTH_SCAN)
            }

            val missingPermissions = requiredPermissions.filter {
                ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
            }

            if (missingPermissions.isNotEmpty()) {
                ActivityCompat.requestPermissions(
                    this,
                    missingPermissions.toTypedArray(),
                    CAMERA_MIC_PERMISSION_REQUEST_CODE
                )
            }

        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val requiredPermissions = mutableListOf(
                Manifest.permission.CAMERA,
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN
            )

            val missingPermissions = requiredPermissions.filter {
                ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
            }

            if (missingPermissions.isNotEmpty()) {
                ActivityCompat.requestPermissions(
                    this,
                    missingPermissions.toTypedArray(),
                    CAMERA_MIC_PERMISSION_REQUEST_CODE
                )
            }

        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val requiredPermissions = listOf(
                Manifest.permission.CAMERA,
                Manifest.permission.RECORD_AUDIO
            )

            val missingPermissions = requiredPermissions.filter {
                ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
            }

            if (missingPermissions.isNotEmpty()) {
                ActivityCompat.requestPermissions(
                    this,
                    missingPermissions.toTypedArray(),
                    CAMERA_MIC_PERMISSION_REQUEST_CODE
                )
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            requestOverlayPermission()
        }
    }

    private fun requestOverlayPermission() {
        val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
        intent.data = Uri.parse("package:$packageName")
        startActivityForResult(intent, OVERLAY_PERMISSION_REQ_CODE)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == CAMERA_MIC_PERMISSION_REQUEST_CODE) {
            val allGranted = grantResults.all { it == PackageManager.PERMISSION_GRANTED }
            if (allGranted) {
                // All permissions granted
            } else {
                Toast.makeText(this, "Permissions required for video call!", Toast.LENGTH_SHORT)
                    .show()
            }
        } else if (requestCode == OVERLAY_PERMISSION_REQ_CODE) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Settings.canDrawOverlays(this)) {
                // Overlay permission granted
            } else {
                Toast.makeText(this, "Permissions required for video call!", Toast.LENGTH_SHORT)
                    .show()
                requestOverlayPermission()
            }
        }
    }

    @SuppressLint("RepeatOnLifecycleWrongUsage")
    override fun onResume() {
        super.onResume()
        RTVariable.ISHOMECLICKED = false
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(2)
                    if (RTVariable.IS_STATUS_VIEWER_FINISHED) {
                        if (RTVariable.IS_STATUS_PROFILE_CLICKED) {
                            RTVariable.IS_STATUS_PROFILE_CLICKED = false
                            RTVariable.IS_STATUS_VIEWER_FINISHED = false
                            navController.popBackStack()
                        }
                    }
                }
            }
        }
    }

    private fun getStoryCountUnder24Hour() {
        lifecycleScope.launch {
            try {
                val response = RetrofitBuilder.apiService.getStoryUploadStatus(
                    token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        this@HomeActivity,
                        LOGIN_DATA
                    )?.payload?.authToken,
                )
                if (response.status == 1 && response.code == 200) {
                    val remainingStories = response.payload?.remainingStories ?: 0
                    RTVariable.STORY_UPLOAD_LIMIT = remainingStories
                    Log.e("STORY LIMIT", "STORY LIMIT>>> " + remainingStories)
                }
            } catch (e: Exception) {
            }
        }
    }

    override fun onStop() {
        super.onStop()
        RTVariable.IS_APP_IN_BACKGROUND = true
        Log.e("TTTTT", "APP IN BACKGROUND")
        if (RTVariable.FRAG_POSITION == 0) {
            RTVariable.ISHOMECLICKED = true
        }
        UserDataManager.postCommentIsShow(binding.root.context, false)
    }

}