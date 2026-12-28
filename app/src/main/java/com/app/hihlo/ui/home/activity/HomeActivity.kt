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

    /** Logged-in account is waiting to be deleted: Home is not built, the restore screen opens. */
    private var pendingDeletion = false

    override fun onCreate(savedInstanceState: Bundle?) {
        // Delete Account = 15 days to restore (Ajay 2026-12-17). Every way into Home (login,
        // social login, saved-account tap, app start) lands here, so one check covers them all.
        // Deactivated account (Ajay 2026-12-17): the "Your account is deactivated" screen instead.
        val deleting = com.app.hihlo.utils.AccountDeletion.pending(this) != null
        val deactivated = !deleting && com.app.hihlo.utils.AccountDeactivation.pending(this) != null
        pendingDeletion = deleting || deactivated
        if (pendingDeletion) {
            super.onCreate(null)   // no layout (getLayoutId = 0), no restored fragments
            if (deleting) com.app.hihlo.utils.AccountDeletion.open(this)
            else com.app.hihlo.utils.AccountDeactivation.open(this)
            finish()
            return
        }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.dark(ContextCompat.getColor(this, R.color.screen_background_black)),
            // Ajay 2026-12-10: the phone's navigation bar is see-through; the app's glass bottom
            // bar (navBarSpacer inside clBottomBar) is drawn behind it, so tabs + system buttons
            // look like one glass panel over the content.
            navigationBarStyle = androidx.activity.SystemBarStyle.dark(Color.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        window.navigationBarColor = Color.TRANSPARENT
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
        // Page area size changes (full screen vs above the tabs) land together with the page
        // swap itself, never a frame before it (see applyPendingOverlayBar).
        navHostFragment.childFragmentManager.registerFragmentLifecycleCallbacks(
            object : androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentViewCreated(
                    fm: androidx.fragment.app.FragmentManager,
                    f: androidx.fragment.app.Fragment,
                    v: View,
                    savedInstanceState: Bundle?
                ) {
                    applyPendingOverlayBar()
                }
            },
            false
        )
        val loginPref = Preferences.getCustomModelPreference<LoginResponse>(this, LOGIN_DATA)
        userImageUrl = loginPref?.payload?.profileImage?.trim()?.takeIf { it.isNotBlank() && it != "null" } ?: ""
        // Clips: read the first clips' real sizes in the background now, so the Clips tab
        // never shows a clip in a guessed size (Ajay 2026-12-16).
        com.app.hihlo.utils.ClipSizeProbe.warmUp(this, loginPref?.payload?.authToken)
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

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        com.app.hihlo.utils.VolumeUnmute.onKey(event)
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        val hook = pageTouchHook
        if (hook != null && !isDrawerOpen() && hook(ev)) return true
        return super.dispatchTouchEvent(ev)
    }

    fun isDrawerOpen(): Boolean =
        binding.drawerLayout.isDrawerOpen(GravityCompat.START) ||
        binding.drawerLayout.isDrawerOpen(GravityCompat.END)

    // Ajay 2026-12-15 (second report): the Settings drawer must NEVER be seen closing. A row
    // opens its page OVER the drawer; on Back the drawer is simply there again, from its top.
    // How: the drawer always draws above the pages, so on a row tap the screen as it is now
    // (page + dim + drawer) is copied (PixelCopy) onto the page under the drawer as an overlay
    // picture, the real drawer is shut with no animation (looks the same) and the new page
    // slides in over that picture. When Back returns to that page the real drawer is shown at
    // once (no slide), at the scroll place it was left, and the picture is dropped.
    private var drawerReturnActive = false
    private var drawerPageShown = false
    private var drawerBaseDestId: Int = 0
    private var drawerReturnGravity: Int = GravityCompat.START
    private var drawerOpenedDestId: Int = 0
    // Drawer list scroll when a row opened its page; Back shows the drawer there again.
    private var drawerReturnScroll: Int = 0
    private var shotHost: View? = null
    private var shotDrawable: android.graphics.drawable.BitmapDrawable? = null
    private val tabRootIds = setOf(
        R.id.homeNewFragment, R.id.searchNewFragment, R.id.chatListFragment,
        R.id.reelsFragment, R.id.profileFragment
    )

    /** Remember that the drawer is open over this page, so Back from destId brings it back. */
    fun rememberDrawerForBack(destId: Int) {
        if (!isDrawerOpen()) return
        drawerReturnGravity =
            if (binding.drawerLayout.isDrawerOpen(GravityCompat.END)) GravityCompat.END else GravityCompat.START
        drawerBaseDestId = navController.currentDestination?.id ?: 0
        drawerOpenedDestId = destId
        drawerReturnActive = true
        drawerPageShown = false
    }

    /**
     * A drawer row opens a page (destId) with open(). The drawer is not seen closing: see the
     * note above. Without an open drawer, open() just runs.
     */
    fun openFromDrawer(destId: Int, open: () -> Unit) {
        if (!isDrawerOpen()) {
            open()
            return
        }
        rememberDrawerForBack(destId)
        drawerReturnScroll = drawerPage(drawerReturnGravity)?.currentScroll() ?: 0
        detachDrawerShot()
        val decor = window.decorView
        if (decor.width <= 0 || decor.height <= 0) {
            binding.drawerLayout.closeDrawer(drawerReturnGravity, false)
            open()
            return
        }
        val bmp = android.graphics.Bitmap.createBitmap(decor.width, decor.height, android.graphics.Bitmap.Config.ARGB_8888)
        val afterCopy: (Boolean) -> Unit = { ok ->
            if (ok) attachDrawerShot(currentPageView(), bmp)
            binding.drawerLayout.closeDrawer(drawerReturnGravity, false)
            open()
        }
        try {
            android.view.PixelCopy.request(window, bmp, { result ->
                afterCopy(result == android.view.PixelCopy.SUCCESS)
            }, android.os.Handler(android.os.Looper.getMainLooper()))
        } catch (e: Exception) {
            Log.e("HomeActivity", "drawer picture failed", e)
            afterCopy(false)
        }
    }

    private fun currentPageView(): View? =
        supportFragmentManager.findFragmentById(R.id.nav_host_fragment)
            ?.childFragmentManager?.primaryNavigationFragment?.view

    /** Puts the drawer picture on page, lined up with the screen. */
    private fun attachDrawerShot(page: View?, bmp: android.graphics.Bitmap) {
        detachDrawerShot()
        page ?: return
        val loc = IntArray(2)
        (supportFragmentManager.findFragmentById(R.id.nav_host_fragment)?.view ?: page).getLocationInWindow(loc)
        val d = android.graphics.drawable.BitmapDrawable(resources, bmp)
        d.setBounds(-loc[0], -loc[1], bmp.width - loc[0], bmp.height - loc[1])
        page.overlay.add(d)
        shotHost = page
        shotDrawable = d
    }

    private fun detachDrawerShot() {
        val d = shotDrawable
        if (d != null) shotHost?.overlay?.remove(d)
        shotHost = null
        shotDrawable = null
    }

    private fun checkDrawerReturn(destId: Int) {
        if (!drawerReturnActive) return
        if (destId == drawerBaseDestId) {
            if (!drawerPageShown) return
            // Back on the page that was under the drawer: drawer shown at once, at the SAME
            // scroll place it was left (Ajay 2026-12-16; a fresh Settings tap still starts at top).
            drawerReturnActive = false
            drawerPageShown = false
            openSettingsDrawer(null, drawerReturnGravity, animate = false, keepScrollY = drawerReturnScroll)
            binding.drawerLayout.post { detachDrawerShot() }
            return
        }
        if (destId in tabRootIds && destId != drawerOpenedDestId) {
            // He left by another route (bottom tab etc.): don't bring the drawer back later.
            drawerReturnActive = false
            drawerPageShown = false
            detachDrawerShot()
            return
        }
        drawerPageShown = true
    }

    private fun drawerPage(gravity: Int): ProfileSettingFragment? =
        supportFragmentManager.findFragmentByTag(
            if (gravity == GravityCompat.END) "SettingsDrawerFragmentEnd" else "SettingsDrawerFragmentStart"
        ) as? ProfileSettingFragment

    /** keepScrollY: Back from a drawer page shows the list where it was left; null = from the top. */
    fun openSettingsDrawer(arg:Bundle?=null,gravity: Int = GravityCompat.START, animate: Boolean = true, keepScrollY: Int? = null) {
        if (gravity == GravityCompat.START) {
            if (binding.drawerLayout.isDrawerOpen(GravityCompat.END)) {
                binding.drawerLayout.closeDrawer(GravityCompat.END)
            }
            val existingFragment = supportFragmentManager.findFragmentByTag("SettingsDrawerFragmentStart")
            if (existingFragment == null) {
                // A new drawer page starts at the top too (the saved place is shared).
                androidx.lifecycle.ViewModelProvider(this)[com.app.hihlo.ui.profile.model.ScrollViewModel::class.java].scrollPosition = 0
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
            // Settings tap: from the top. Back from a drawer page: same place (Ajay 2026-12-16).
            (existingFragment as? ProfileSettingFragment)?.let {
                if (keepScrollY != null) it.restoreScroll(keepScrollY) else it.scrollToTop()
            }
            binding.drawerLayout.openDrawer(GravityCompat.START, animate)
        } else {
            if (binding.drawerLayout.isDrawerOpen(GravityCompat.START)) {
                binding.drawerLayout.closeDrawer(GravityCompat.START)
            }
            val existingFragment = supportFragmentManager.findFragmentByTag("SettingsDrawerFragmentEnd")
            if (existingFragment == null) {
                androidx.lifecycle.ViewModelProvider(this)[com.app.hihlo.ui.profile.model.ScrollViewModel::class.java].scrollPosition = 0
                val fragment = ProfileSettingFragment().apply {
                    arguments = arg
                }
                supportFragmentManager.beginTransaction()
                    .replace(R.id.settingsDrawerContainerEnd, fragment, "SettingsDrawerFragmentEnd")
                    .commitAllowingStateLoss()
            } else {
                (existingFragment as? ProfileSettingFragment)?.let {
                    if (keepScrollY != null) it.restoreScroll(keepScrollY) else it.scrollToTop()
                }
            }
            binding.drawerLayout.openDrawer(GravityCompat.END, animate)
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

    /** The picture was changed, or removed (blank): then the plain icon shows again. */
    fun showProfileImage(imageUrl: String?) {
        if (imageUrl.isNullOrBlank()) userImageUrl = ""
        updateProfileImage(imageUrl)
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
        return if (pendingDeletion) 0 else R.layout.activity_home
    }

    private var lastNavInsetsBottom: Int = 0

    /** Colour behind the phone's nav buttons on a page without tabs; null = the usual 70% strip. */
    private var navStripPageColor: Int? = null

    /**
     * A page without tabs (Post upload editor) sets its own page colour behind the phone's
     * nav buttons, so the page looks one colour down to the screen bottom. Pass null on leave.
     */
    fun setNavStripPageColor(color: Int?) {
        if (navStripPageColor == color) return
        navStripPageColor = color
        updateNavBarSpacer()
    }

    fun updateNavBarSpacer() {
        val rootInsets = ViewCompat.getRootWindowInsets(binding.root)
        val fromInsets = rootInsets?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        if (fromInsets > 0) {
            lastNavInsetsBottom = fromInsets
        }
        // Room for the phone's own buttons / gesture handle under the tabs (same spacing as
        // Ajay's reference). The glass of clBottomBar shows behind them.
        // Pages without tabs keep the old gesture-mode behaviour (no spacer).
        val tabsShown = binding.clTabsContainer.isVisible
        val navBarHeight = if (isGestureNavigation() && !tabsShown) 0
        else if (lastNavInsetsBottom > 0) lastNavInsetsBottom else getSystemNavBarHeight()
        // The capsule rests right on the phone's nav bar. A phone that reports none (hidden
        // gesture handle) still gets a small gap, so the capsule never touches the screen edge.
        val spacerHeight = if (tabsShown) {
            maxOf(navBarHeight, resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._6sdp))
        } else navBarHeight
        binding.navBarSpacer.updateLayoutParams<ViewGroup.LayoutParams> {
            height = spacerHeight
        }
        // Fixed strip at the bottom of the screen, drawn just under the tab capsule, from the
        // capsule's top to the screen bottom. Home / Chat / Search / Profile: a shade that is
        // clear at the top and darkest behind the phone's buttons (bg_nav_base_fade). Clips: one
        // flat colour, no capsule. Pages without tabs keep the flat 70% strip behind the phone's
        // buttons only.
        val reelsPage = navReelsStyleApplied == true
        val barPart = if (tabsShown)
            binding.clTabsContainer.layoutParams.height
        else 0
        val pageColor = navStripPageColor
        if (!tabsShown && pageColor != null) {
            // A page that asked for its own colour behind the phone's buttons (Post editor:
            // the grey page runs down behind them, Ajay 2026-12-18).
            binding.navGlassStrip.setBackgroundColor(pageColor)
        } else binding.navGlassStrip.setBackgroundResource(
            when {
                !tabsShown -> R.color.nav_bar_glass
                reelsPage -> R.color.nav_clips_bottom
                else -> R.drawable.bg_nav_base_fade
            }
        )
        // Ajay 2026-12-15: Followers/Following (and every page without tabs) opened dimmed on
        // gesture-navigation phones. There the strip height is 0, and in a ConstraintLayout a
        // height of 0 means MATCH_CONSTRAINT, so the 70% black strip (elevation 5sdp, above the
        // page) stretched over the WHOLE screen. A zero strip is now hidden instead.
        // An opened profile item draws its own light shade there (Ajay 2026-12-27).
        val stripHeight = if (lastDestinationId == R.id.profileFeedFragment) 0 else spacerHeight + barPart
        binding.navGlassStrip.isVisible = stripHeight > 0
        if (stripHeight > 0) {
            binding.navGlassStrip.updateLayoutParams<ViewGroup.LayoutParams> {
                height = stripHeight
            }
        }
    }

    /** Space kept free for the phone's own buttons on a page without tabs. */
    fun phoneButtonsSpace(): Int = binding.navBarSpacer.layoutParams.height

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
        // The avatar keeps its size; selected adds a separate white ring (navProfileRing) around
        // it on the pill, so the photo itself never carries a stroke.
        binding.navProfileRing.visibility = if (isSelected) View.VISIBLE else View.INVISIBLE
        @Suppress("NAME_SHADOWING") val isSelected = false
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
            .into(object : CustomTarget<Bitmap>(150, 150) {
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

        applyNavBarStyle(isReels)

        // No separator line: the bar is the same glass panel on every page (Ajay 2026-12-10).
        binding.vBottomNavDivider.visibility = View.GONE
    }

    /**
     * Ajay 2026-12-14: the bar, buttons and button sizes are EXACTLY the same on every tab,
     * Clips included (sizes are set in activity_home.xml). The only Clips difference is the
     * bottom of the screen: one full-width flat colour area, no capsule shape (updateNavBarSpacer).
     */
    private var navReelsStyleApplied: Boolean? = null

    private fun applyNavBarStyle(reelsPage: Boolean) {
        if (navReelsStyleApplied == reelsPage) return
        navReelsStyleApplied = reelsPage
        // Ajay 2026-12-14: on Clips the curved capsule must not show at all, not even its edge.
        // The capsule has no background there; the whole bottom is the flat strip
        // (navGlassStrip) under it. Icons and the selected pill
        // (bg_nav_selected_pill) are the same as on the other tabs.
        binding.clTabsContainer.setBackgroundResource(
            if (reelsPage) android.R.color.transparent else R.drawable.bg_nav_floating_glass
        )
        updateNavBarSpacer()
    }

    private fun navigationMenuClickListener() {
        binding.tabHome.setOnClickListener {
            tabVibration(it)
            homeClick()
        }

        binding.tabChat.setOnClickListener {
            tabVibration(it)
            chatClick()
        }

        binding.tabReels.setOnClickListener {
            tabVibration(it)
            reelsClick()
        }

        binding.tabSearch.setOnClickListener {
            tabVibration(it)
            searchClick()
        }

        binding.tabProfile.setOnClickListener {
            tabVibration(it)
            profileClick()
        }
    }

    /** Same small vibration as the options of the Upload menu (Ajay 2026-12-28). */
    private fun tabVibration(tab: View) {
        tab.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
    }

    fun homeClick() {
        com.app.hihlo.utils.ClipSizeLog.d("tab tap homeClick")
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
        com.app.hihlo.utils.ClipSizeLog.d("tab tap chatClick")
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
        com.app.hihlo.utils.ClipSizeLog.d("tab tap reelsClick")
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
        com.app.hihlo.utils.ClipSizeLog.d("tab tap searchClick")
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
        com.app.hihlo.utils.ClipSizeLog.d("tab tap profileClick")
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

    private var lastDestinationId: Int? = null
    private val profileOriginIds = setOf(
        R.id.homeNewFragment, R.id.reelsFragment, R.id.userPostListFragment,
        R.id.searchNewFragment, R.id.chatListFragment, R.id.notificationFragment,
        R.id.followersFragment, R.id.profileFeedFragment
    )

    private fun fragmentChangeCallback() {
        navController.addOnDestinationChangedListener { _, destination, arguments ->
            // Bug #8 (Ajay 2026-12-13): Back from a profile opened by a username tap showed the
            // profile ~200 ms with the bar already on Home while the page was rebuilt. The page
            // is pictured as the profile opens and shown on Back until it is rebuilt.
            val prevDest = lastDestinationId
            lastDestinationId = destination.id
            com.app.hihlo.utils.ClipSizeLog.d("destination ${destination.label}")
            checkDrawerReturn(destination.id)
            com.app.hihlo.utils.ProfileTapCover.onDestination(
                this, prevDest, destination.id, R.id.profileFragment, profileOriginIds
            )
            // Ajay 2026-12-10: leaving Home (anywhere) resets the Choose Feed filter to All.
            if (destination.id != R.id.homeNewFragment) {
                androidx.lifecycle.ViewModelProvider(this)[com.app.hihlo.ui.home.view_model.HomeViewModel::class.java]
                    .feedType = com.app.hihlo.ui.HomeNew.FeedType.ALL
            }
            requestOverlayBar(
                when (destination.id) {
                    R.id.homeNewFragment, R.id.chatListFragment, R.id.searchNewFragment -> true
                    // The posts run on behind the phone's own buttons (Ajay 2026-12-27).
                    R.id.profileFeedFragment -> true
                    R.id.profileFragment -> (arguments?.getString("isMyProfile") ?: "1") != "0"
                    else -> false
                }
            )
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

    private var overlayBar: Boolean? = null
    private var pendingOverlayBar: Boolean? = null
    private val pendingOverlayFallback = Runnable { applyPendingOverlayBar() }

    /**
     * Ajay 2026-12-16 (bug: "Clips se doosre tab par jaate hi video pehle full screen, phir
     * apne size"). The real cause: the page area is full screen on Home / Chat / Search /
     * Profile (content runs under the floating tabs) but ends ABOVE the tabs on Clips. This
     * size used to be switched in the destination listener, which runs the moment a tab is
     * tapped, while the old page is still on screen: the page swap itself happens a frame or
     * more later. So for those frames the Clips page was stretched to full screen (the video
     * grew under the tabs), and then the new page came. Now the size changes in
     * onFragmentViewCreated of the new page, inside the same page swap, so no frame ever shows
     * the old page in the new size (both directions: leaving Clips and coming back).
     */
    private fun requestOverlayBar(on: Boolean) {
        if (overlayBar == null) { setOverlayBar(on); return }
        if (overlayBar == on) { pendingOverlayBar = null; return }
        pendingOverlayBar = on
        com.app.hihlo.utils.ClipSizeLog.d("page area change waits for page swap: fullScreen=$on")
        val host = findViewById<View>(R.id.nav_host_fragment) ?: return
        host.removeCallbacks(pendingOverlayFallback)
        // Safety net if no new page view is made (same page kept): apply a little later.
        host.postDelayed(pendingOverlayFallback, 400)
    }

    private fun applyPendingOverlayBar() {
        val on = pendingOverlayBar ?: return
        pendingOverlayBar = null
        findViewById<View>(R.id.nav_host_fragment)?.removeCallbacks(pendingOverlayFallback)
        com.app.hihlo.utils.ClipSizeLog.d("page area change applied with page swap: fullScreen=$on")
        setOverlayBar(on)
    }
    private val overlayPadListener = android.view.ViewTreeObserver.OnGlobalLayoutListener { padListsUnderBar() }

    /**
     * Ajay 2026-12-10: the bottom bar is the same glass panel (black 70%, content 30% visible)
     * on every tab page. Since 2026-12-11 it hides on scroll down (see setHomeBottomBarHidden). On Home, Chat, Search and own Profile the
     * page runs under the bar (and under the phone's navigation bar) so the content shows
     * through; their lists get bottom padding so the last item can still scroll above it.
     * Reels keeps the video above the bar (its comment bar / progress line sit at the bottom).
     */
    fun setOverlayBar(on: Boolean) {
        if (overlayBar == on) return
        overlayBar = on
        com.app.hihlo.utils.ClipSizeLog.d("page area fullScreen=$on")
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
        host.viewTreeObserver.removeOnGlobalLayoutListener(overlayPadListener)
        if (on) host.viewTreeObserver.addOnGlobalLayoutListener(overlayPadListener)
    }

    private var scrollBarHidden = false

    /**
     * Ajay 2026-12-11 (replaces "never hides", PR 90): Twitter-style. On the glass tab pages
     * (Home, Chat, Search, own Profile) the bottom bar slides down out of sight while the page
     * scrolls down and comes back as soon as it scrolls up, and always at the very top. Clips
     * keep the bar fixed (the video sits above it).
     */
    fun setHomeBottomBarHidden(hidden: Boolean) {
        // Ajay 2026-12-13: the bar never hides on scroll any more (Instagram keeps it still).
        if (hidden) return
        if (scrollBarHidden == hidden) return
        scrollBarHidden = hidden
        val bar = binding.clBottomBar
        bar.animate().cancel()
        // Ajay 2026-12-12 (fixes PR 113): the WHOLE bar slides down out of the screen and fades,
        // so no tab icon is ever left on top of the phone's recents/home/back buttons (PR 113
        // moved it by height - spacer, which parked the tabs exactly over the system buttons).
        // The glass behind the system buttons is navGlassStrip, which never moves and sits
        // above the bar, so the tabs slide away behind it.
        bar.animate()
            .translationY(if (hidden) bar.height.toFloat() else 0f)
            .alpha(if (hidden) 0f else 1f)
            .setDuration(200)
            .start()
    }

    /** Scroll step from any page list: dy > 0 = content moving up (scrolling down). */
    @Suppress("UNUSED_PARAMETER")
    fun onPageScrolled(scroller: View, dy: Int) {
        // Ajay 2026-12-13 (replaces the 2026-12-11 hide-on-scroll): like Instagram, the floating
        // bottom bar stays still while pages scroll. Only make sure it is showing.
        setHomeBottomBarHidden(false)
    }

    /** Hooks a page's vertical list / scroll view once so its scrolling moves the bar. */
    private fun watchScrollerForBar(v: View) {
        if (v.getTag(R.id.tag_nav_bar_scroll) == true) return
        v.setTag(R.id.tag_nav_bar_scroll, true)
        when (v) {
            is androidx.recyclerview.widget.RecyclerView ->
                v.addOnScrollListener(object : androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
                    override fun onScrolled(rv: androidx.recyclerview.widget.RecyclerView, dx: Int, dy: Int) {
                        if (rv.isShown && overlayBar == true) onPageScrolled(rv, dy)
                    }
                })
            else -> {
                var lastY = v.scrollY
                // Additive (does not replace a page's own scroll listener).
                v.viewTreeObserver.addOnScrollChangedListener {
                    val y = v.scrollY
                    val dy = y - lastY
                    lastY = y
                    if (dy != 0 && v.isShown && overlayBar == true) onPageScrolled(v, dy)
                }
            }
        }
    }

    /** Height of the bottom bar (tabs + system nav space); pages pad their lists by this. */
    fun bottomBarHeight(): Int = binding.clBottomBar.height

    /** Top of the tab capsule on screen (0 when hidden or not laid out yet). */
    fun tabsTopOnScreen(): Int {
        val tabs = binding.clTabsContainer
        if (!tabs.isVisible || tabs.height == 0) return 0
        val loc = IntArray(2)
        tabs.getLocationOnScreen(loc)
        return loc[1]
    }

    /**
     * Gives every vertical list / scroll view of the current page (Chat, Search, Profile) that
     * reaches the bottom of the screen a bottom padding of the bar height, once. Home pads its
     * own feed (HomeNewFragment.padFeedForBottomBar). Lists inside another scroll view (profile
     * grids) are left alone; the outer scroll gets the padding.
     */
    private fun padListsUnderBar() {
        if (overlayBar != true) return
        if (navController.currentDestination?.id == R.id.homeNewFragment) return
        val host = findViewById<ViewGroup>(R.id.nav_host_fragment) ?: return
        val barH = binding.clBottomBar.height
        if (barH <= 0 || !binding.clTabsContainer.isVisible) return
        val hostLoc = IntArray(2).also { host.getLocationOnScreen(it) }
        val hostBottom = hostLoc[1] + host.height
        fun isVerticalScroller(v: View): Boolean = when (v) {
            is androidx.recyclerview.widget.RecyclerView ->
                v.layoutManager?.canScrollVertically() == true &&
                    v.parent !is androidx.viewpager2.widget.ViewPager2
            is androidx.core.widget.NestedScrollView, is android.widget.ScrollView -> true
            else -> false
        }
        fun walk(v: View) {
            if (!v.isShown) return
            // Profile's floating + button sits on the bottom edge: keep it above the bar.
            if (v.id == R.id.addReel && v.translationY != -barH.toFloat()) v.translationY = -barH.toFloat()
            if (isVerticalScroller(v)) {
                watchScrollerForBar(v)
                val loc = IntArray(2).also { v.getLocationOnScreen(it) }
                if (loc[1] + v.height >= hostBottom - 2) {
                    val applied = v.getTag(R.id.tag_nav_bar_pad) as? Int ?: 0
                    if (applied != barH) {
                        v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, v.paddingBottom - applied + barH)
                        (v as? ViewGroup)?.clipToPadding = false
                        v.setTag(R.id.tag_nav_bar_pad, barH)
                    }
                }
                return // nested lists (e.g. profile grids) are not padded
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(host)
    }

    /** How many popups (e.g. the Thought Read-full view) currently want the tab bar hidden. */
    private var overlayBarHolds = 0
    /** True when an overlay hid the tab capsule + its strip (so only that hide is undone). */
    private var overlayBarHidden = false

    /**
     * Ajay 2026-12-16: while a Thought is open in the Read-full view the bottom navigation bar
     * (tab capsule + the strip under it) must not show; as soon as the Thought closes (close
     * button, Back, tap outside) it comes back. Only fades the views (alpha), the layout and the
     * page padding stay exactly as they are, so nothing behind jumps. Calls are counted, so each
     * hold(true) must be matched by one hold(false).
     */
    fun holdBottomBarForOverlay(hold: Boolean) {
        overlayBarHolds = (overlayBarHolds + if (hold) 1 else -1).coerceAtLeast(0)
        val hide = overlayBarHolds > 0
        if (hide == overlayBarHidden) return
        // Pages without tabs have no bar to hide: leave their strip behind the phone buttons alone.
        if (hide && !binding.clTabsContainer.isVisible) return
        overlayBarHidden = hide
        val target = if (hide) 0f else 1f
        listOf<View>(binding.clTabsContainer, binding.navGlassStrip).forEach { v ->
            v.animate().cancel()
            v.animate().alpha(target).setDuration(150).start()
        }
    }

    fun animateShowBottomNav() {
        if (!binding.clBottomBar.isVisible || !binding.clTabsContainer.isVisible) {
            showNavigationView()
        }
    }

    @Suppress("UNUSED_PARAMETER")
    fun showNavigationView(showDivider: Boolean = true) {
        isBottomNavHidden = false
        scrollBarHidden = false
        binding.clBottomBar.animate().cancel()
        binding.clBottomBar.translationY = 0f
        binding.clBottomBar.alpha = 1f
        binding.clBottomBar.isVisible = true
        binding.vBottomNavDivider.isVisible = false
        binding.clTabsContainer.isVisible = true
        updateNavBarSpacer()
    }

    fun hideNavigationView() {
        isBottomNavHidden = false
        scrollBarHidden = false
        binding.clBottomBar.animate().cancel()
        binding.clBottomBar.translationY = 0f
        binding.clBottomBar.alpha = 1f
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
        RTVariable.COMMENT_REOPEN_STILL = false
    }

}