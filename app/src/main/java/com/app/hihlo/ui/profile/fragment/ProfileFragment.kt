package com.app.hihlo.ui.profile.fragment

import com.app.hihlo.utils.uiDensity
import android.Manifest
import android.app.Activity.RESULT_OK
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.amazonaws.auth.BasicAWSCredentials
import com.amazonaws.mobileconnectors.s3.transferutility.TransferListener
import com.amazonaws.mobileconnectors.s3.transferutility.TransferState
import com.amazonaws.mobileconnectors.s3.transferutility.TransferUtility
import com.amazonaws.services.s3.AmazonS3Client
import com.app.hihlo.imageVideoConverter.ImageVideoConverter
import com.app.hihlo.upload.UploaderFactory
import com.app.hihlo.upload.BackgroundUploadManager
import com.app.hihlo.R
import com.app.hihlo.base.BaseFragment
import com.app.hihlo.databinding.FragmentProfileBinding
import com.app.hihlo.model.follow.request.FollowRequest
import com.app.hihlo.model.get_profile.Data
import com.app.hihlo.model.get_profile.Posts
import com.app.hihlo.model.get_profile.UserDetailsX
import com.app.hihlo.model.home.response.Post
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.model.reel.response.Creator
import com.app.hihlo.model.reel.response.Pagination
import com.app.hihlo.model.reel.response.Payload
import com.app.hihlo.model.reel.response.Reel
import com.app.hihlo.model.staticModel.profileDetailList
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.preferences.UserPreference
import com.app.hihlo.ui.HomeNew.utility.FilePickerBottomsheet
import com.app.hihlo.ui.HomeNew.utility.VideoFilePickerBottomsheet
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.home.bottom_sheet.UploadMediaBottomSheet
import com.app.hihlo.ui.home.bottom_sheet.ViewPostBottomSheetFragment
import com.app.hihlo.ui.home.view_model.HomeViewModel
import com.app.hihlo.ui.profile.activity.RechargeCoinsActivity
import com.app.hihlo.ui.profile.adapter.AdapterProfileMediaViewPager
import com.app.hihlo.ui.profile.feed.ProfileFeedFragment
import com.app.hihlo.ui.profile.feed.ProfileFeedViewModel
import com.app.hihlo.ui.profile.fragment.profile_view_pager.ProfileReelsFragment
import com.app.hihlo.ui.profile.fragment.profile_view_pager.ProfileRepostsFragment
import com.app.hihlo.ui.profile.adapter.ShowProfileDetailsAdapter
import com.app.hihlo.ui.profile.fragment.profile_view_pager.ProfilePostsFragment
import com.app.hihlo.ui.profile.view_model.GetProfileViewModel
import com.app.hihlo.ui.reels.bottom_sheet.BlockFlagBottomSheet
import com.app.hihlo.ui.trim_video.TrimVideoActivity
import com.app.hihlo.utils.ImageThumbnailUtils
import com.app.hihlo.utils.MediaUtils
import com.app.hihlo.utils.PrivateAccount
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.UnfollowUserDialog
import com.app.hihlo.utils.ReusablePopup
import com.app.hihlo.utils.UserDataManager
import com.app.hihlo.utils.Utils
import com.app.hihlo.utils.applyCustomSpinner
import com.app.hihlo.utils.createPinkProgressDrawable
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status
import com.bumptech.glide.Glide
import com.google.gson.Gson
import com.yalantis.ucrop.UCrop
import com.yalantis.ucrop.model.AspectRatio
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.app.hihlo.ui.reels.view_model.AddReelViewModel
import com.app.hihlo.ui.profile.adapter.SocialCarouselAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.LinearSnapHelper
import com.app.hihlo.utils.SocialLinkPrefs
import com.app.hihlo.utils.ProfileLinkItem
import androidx.core.net.toUri
import com.app.hihlo.model.add_post.request.AddPostRequest
import com.app.hihlo.ui.HomeNew.utility.NewPostPickerBottomsheet
import com.app.hihlo.utils.MultipartUtils
import java.io.File
import kotlin.getValue

class ProfileFragment : BaseFragment<FragmentProfileBinding>() {
    private var lastRefreshTime = 0L
    private var selectedMediaTab: Int = 0
    private var pageChangeCallback: ViewPager2.OnPageChangeCallback? = null
    private lateinit var bottomSheetFragment: UploadMediaBottomSheet
    private lateinit var profileMediaViewPager: AdapterProfileMediaViewPager
    private var userDetails = UserDetailsX()
    private val viewModel: GetProfileViewModel by activityViewModels()

    private val args: ProfileFragmentArgs by navArgs()
    var isMyProfile = ""
    var isFollowing = false
    /** Private account: my follow request is waiting for an answer. */
    private var followRequested = false
    /** Someone else's private account I don't follow: lock instead of posts / clips / reposts. */
    private var isLocked = false
    var userId = ""
    var from = ""
    private var selectedMediaType: String = "I"
    private var selectedBottomSheetType = ""
    private val viewModel2: HomeViewModel by activityViewModels()
    private val addReelViewModel: AddReelViewModel by viewModels()

    private var forceMyProfileMediaRefresh = false
    private var forceOtherProfileMediaRefresh = false

    companion object {
        val REQUEST_CODE_CROP_VIDEO = 10
        val EXTRA_CROPPED_URI = "cropped_video_uri_extra"

    }


    override fun onResume() {
        super.onResume()
        (activity as? HomeActivity)?.pageTouchHook = coverTouchHook
        val myUserId = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId.toString()
        if (isMyProfile == "0" && userId.isNotEmpty() && userId != myUserId) {
            (requireActivity() as? HomeActivity)?.apply {
                clearBottomBarPadding()
                hideNavigationView()
            }
        } else {
            (requireActivity() as? HomeActivity)?.apply {
                setBottomBarPadding()
                showNavigationView()
            }
        }
        applyPendingProfileTab()
        if (::profileMediaViewPager.isInitialized) {
            binding.viewPager.post {
                when (UserPreference.selectedMediaToUpload) {
                    "post" -> {
                        binding.viewPager.setCurrentItem(0, false)
                        updateTabIndicators(0)
                        UserPreference.selectedMediaToUpload = ""
                    }
                    "reel" -> {
                        binding.viewPager.setCurrentItem(1, false)
                        updateTabIndicators(1)
                        UserPreference.selectedMediaToUpload = ""
                    }
                }
            }
        }
//        if (RTVariable.REOPEN_GALLERY_ON_BACK) {
//            RTVariable.REOPEN_GALLERY_ON_BACK = false
//            if (RTVariable.REOPEN_GALLERY_TYPE == "reel" || (RTVariable.REOPEN_GALLERY_TYPE == "post" && UserPreference.selectedMediaType == "V")) {
//                openProfileReelPicker()
//            } else {
//                openProfilePostPicker()
//            }
//        }

        if (RTVariable.REOPEN_GALLERY_ON_BACK) {
            RTVariable.REOPEN_GALLERY_ON_BACK = false
            if (RTVariable.REOPEN_GALLERY_TYPE == "post") {
                openProfilePostPicker()
            } else if (RTVariable.REOPEN_GALLERY_TYPE == "reel") {
                openProfileReelPicker()
            }
        }
    }

    override fun initView(savedInstanceState: Bundle?) {
        isMyProfile = args.isMyProfile
        userId = args.userId ?: ""
        //Toast.makeText(requireActivity(), "P ${userId.toString()}", Toast.LENGTH_LONG).show()
        from = args.from
//        profileMediaViewPager = AdapterProfileMediaViewPager(Posts(),Posts(), ::getSelectedPost)
        applyStatusBarPadding()
        onClick()
        setShowProfileDetailsRecycler()
        scrollViewListener()
        (requireActivity() as? HomeActivity)?.setOnlineStatusVisibility(false)

//        requireActivity().supportFragmentManager.setFragmentResultListener(
//            "profile_reselect",
//            viewLifecycleOwner
//        ) { _, _ ->
//            binding.scrollView.smoothScrollTo(0, 0)
//            binding.swipeRefresh.autoRefresh()
//            viewModel.hitProfileDataApi(
//                "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
//                    requireContext(),
//                    LOGIN_DATA
//                )?.payload?.authToken, "1", "14"
//            )
//        }

        // Settings drawer Thoughts / Saved / Reposts rows (Ajay 2026-12-15).
        requireActivity().supportFragmentManager.setFragmentResultListener(
            "profile_open_tab",
            viewLifecycleOwner
        ) { _, _ -> applyPendingProfileTab() }

        requireActivity().supportFragmentManager.setFragmentResultListener(
            "profile_reselect",
            viewLifecycleOwner
        ) { _, _ ->
            binding.scrollView.smoothScrollTo(0, 0)
//            binding.swipeRefresh.autoRefresh()
        }
    }

    fun scrollViewListener() {
        binding.scrollView.setOnScrollChangeListener(
            NestedScrollView.OnScrollChangeListener { v, _, scrollY, _, _ ->
                pinHeaderOnOthersProfile(scrollY)
                // Reposts / Saved tab: the card most on screen plays, like Home.
                (getCurrentViewPagerFragment() as? com.app.hihlo.ui.profile.saved.SavedFragment)?.onProfileScrolled()
                val view = v.getChildAt(v.childCount - 1)
                val diff = view.bottom - (v.height + scrollY)

                if (diff <= 300) { // Close to bottom
                    // Posts and Clips both page in more on scroll (was Posts only).
                    (getCurrentViewPagerFragment() as? PaginatingFragment)?.onParentScrolledToBottom()
                }
            }
        )

    }

    /**
     * Someone else's profile (Ajay 2026-12-14): Back (and the menu next to it) stays on screen
     * while scrolling, like Instagram. The header row moves down by the scroll amount so it
     * keeps its place on screen, drawn above the grid. Own profile: unchanged (scrolls away).
     */
    private fun pinHeaderOnOthersProfile(scrollY: Int) {
        val header = _binding?.headerLayout ?: return
        if (!binding.backButton.isVisible) {
            if (header.translationY != 0f) header.translationY = 0f
            return
        }
        header.translationZ = resources.getDimension(com.intuit.sdp.R.dimen._8sdp)
        header.translationY = scrollY.toFloat()
    }

    /** Bottom "loading more" spinner while a Posts / Clips next page is loading. */
    fun setPageLoading(show: Boolean) {
        val loader = _binding?.pageLoader ?: return
        // Home's round spinner (Ajay 2026-12-14), not the default Material arc.
        if (show && loader.indeterminateDrawable !is com.app.hihlo.utils.PullRefreshProgressDrawable) {
            loader.indeterminateDrawable = loader.context.createPinkProgressDrawable(sizeDp = 28f)
        }
        loader.isVisible = show
    }

    fun getCurrentViewPagerFragment(): Fragment? {
        val currentItem = binding.viewPager.currentItem
        // Null on a private profile that is still locked.
        if (binding.viewPager.adapter == null) return null
        "f$currentItem" // Default tag format

        return childFragmentManager.findFragmentByTag("f$currentItem")
    }

    /**
     * A tile of the Posts / Clips / Reposts / Saved grid was tapped: opens it with the same tabs
     * on top (Ajay 2026-12-26). The page starts with what the grids have loaded.
     */
    fun openFeed(tab: Int, startId: Int?, startClip: Boolean = false) {
        if (!::profileMediaViewPager.isInitialized || startId == null) return
        val nav = findNavController()
        if (nav.currentDestination?.id != R.id.profileFragment) return // double tap
        val pages = childFragmentManager
        ProfileFeedViewModel.pendingSeed = ProfileFeedViewModel.Seed(
            posts = (pages.findFragmentByTag("f0") as? ProfilePostsFragment)?.loadedPosts()
                ?: profileMediaViewPager.posts.data.toList(),
            clips = (pages.findFragmentByTag("f1") as? ProfileReelsFragment)?.loadedClips()
                ?: profileMediaViewPager.reels.data.toList(),
            reposts = (pages.findFragmentByTag("f2") as? ProfileRepostsFragment)?.loadedReposts()
        )
        nav.navigate(
            R.id.profileFeedFragment,
            ProfileFeedFragment.args(profileMediaViewPager.userId, profileMediaViewPager.isMyProfile, tab, startId, startClip)
        )
    }

    private fun getSelectedPost(
        asset_url: String,
        caption: String,
        posts: Posts,
        click: Int,
        reelPosition: Int,
    ) {
        when (click) {
            0 -> {
                openViewPostBottomSheet(Post(asset_url = asset_url, caption = caption))
            }

            1 -> {
                findNavController().navigate(
                    ProfileFragmentDirections.actionProfileFragmentToProfileReelsViewerFragment(
                        Payload(
                            pagination = Pagination(),
                            reels = posts.data.toReelList().toMutableList()
                        ), "profile", reelPosition.toString()
                    )
                )
            }
        }
    }

    fun List<Data>.toReelList(): List<Reel> {
        return this.map { data ->
            Reel(
                assetType = data.asset_type ?: "",
                assetUrl = data.asset_url ?: "",
                caption = data.caption ?: "",
                commentsCount = data.commentsCount ?: 0,
                isCommentOff = data.isCommentOff,
                isLiked = data.isLiked ?: data.isPostLiked ?: 0,
                isFollowing = 0,
                createdAt = data.created_at ?: "",
                creator = Creator(
                    name = data.creator_name ?: "",
                    profileImage = data.creator_profile_image ?: "",
                    username = data.creator_username ?: "",
                    city = data.userCity ?: "",
                    country = data.userCountry ?: "",
                    user_live_status = data.status ?: "",
                    isStoryUploaded = data.is_story_uploaded ?: 0
                ),
                creatorId = data.creator_id ?: data.user_id ?: userId.toIntOrNull() ?: 0,
                id = data.id ?: 0,
                likesCount = data.likesCount ?: 0,
                status = data.status ?: "",
                updatedAt = data.updated_at ?: "",
                // Server state from GET profile (2026-12-19): saved / reposted by me + count.
                isSaved = data.isSaved,
                isReposted = data.isReposted,
                repostsCount = data.repostsCount,
                lastPlaybackPosition = 0L
            )
        }
    }

    private fun openViewPostBottomSheet(post: Post) {

        val viewPostBottomSheetFragment = ViewPostBottomSheetFragment().apply {
            arguments = Bundle().apply {
                putParcelable("post", post)
            }
        }

        viewPostBottomSheetFragment.show(requireActivity().supportFragmentManager, null)
    }

    private fun onClickFollowers() {
        binding.followers.setOnClickListener {
            if (isLocked) return@setOnClickListener
            findNavController().navigate(
                ProfileFragmentDirections.actionProfileFragmentToFollowersFragment(
                    screenCheck = "followers",
                    isMyProfile = if ((userId == Preferences.getCustomModelPreference<LoginResponse>(
                            requireContext(),
                            LOGIN_DATA
                        )?.payload?.userId.toString()) || userId.isEmpty()
                    ) "1" else "0",
                    userId = userId,
                    profileName = binding.name.text?.toString().orEmpty(),
                    isVerified = if (binding.verifiedNameTick.isVisible) "1" else "0",
                    followersCount = userDetails.followers_count?.toString().orEmpty(),
                    followingCount = userDetails.following_count?.toString().orEmpty()
                )
            )
        }
    }

    private fun onClickFollowing() {
        binding.following.setOnClickListener {
            if (isLocked) return@setOnClickListener
            findNavController().navigate(
                ProfileFragmentDirections.actionProfileFragmentToFollowersFragment(
                    screenCheck = "following",
                    isMyProfile = if ((userId == Preferences.getCustomModelPreference<LoginResponse>(
                            requireContext(),
                            LOGIN_DATA
                        )?.payload?.userId.toString()) || userId.isEmpty()
                    ) "1" else "0",
                    userId = userId,
                    profileName = binding.name.text?.toString().orEmpty(),
                    isVerified = if (binding.verifiedNameTick.isVisible) "1" else "0",
                    followersCount = userDetails.followers_count?.toString().orEmpty(),
                    followingCount = userDetails.following_count?.toString().orEmpty()
                )
            )
        }
    }



    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // Ajay (2026-12-07): no grey dim behind any bottom sheet opened from Profile.
        childFragmentManager.registerFragmentLifecycleCallbacks(sheetNoDim, false)
        requireActivity().supportFragmentManager.registerFragmentLifecycleCallbacks(sheetNoDim, false)
        Log.d("BACK_DELAY_DEBUG", "ProfileFragment onViewCreated: ${System.currentTimeMillis()}")

        Log.d("PROFILE_REFRESH_DEBUG", "ProfileFragment onViewCreated")

        if (isLocked) applyPrivateLock(true) else restoreExistingProfileMediaViewPagerIfAvailable()

        UserDataManager.setUserInnerPostIsResume(requireContext(), false)
        if (isMyProfile == "0") {
            if (userId == Preferences.getCustomModelPreference<LoginResponse>(
                    requireContext(),
                    LOGIN_DATA
                )?.payload?.userId.toString()
            ) {
                // Ajay (2026-12-09): your OWN profile never shows Back, wherever it was opened
                // from (post, clip, search...). It looks like the Profile tab, bottom bar
                // included; the phone's back gesture still returns to where you were.
                binding.backButton.isVisible = false
                (requireActivity() as? HomeActivity)?.apply {
                    setBottomBarPadding()
                    showNavigationView()
                }
                onMyProfileOpened()
            } else {
                binding.backButton.isVisible = true
                (requireActivity() as? HomeActivity)?.apply {
                    clearBottomBarPadding()
                    hideNavigationView()
                }
                val layoutParams =
                    binding.followersNumberLayout.layoutParams as ConstraintLayout.LayoutParams
                layoutParams.topToBottom = binding.followMessageLayout.id
                binding.followersNumberLayout.layoutParams = layoutParams
                binding.followMessageLayout.isVisible = true
                binding.editShareLayout.isVisible = false
                binding.editProfileButton.isVisible = false
                binding.addReel.isVisible = false
                binding.walletButton.isVisible = false
                binding.coverCameraButton.isVisible = false
                // Others' profiles: Saved is yours only.
                (binding.savedTab.parent as? View)?.isVisible = false
                binding.backButton.isVisible = true
                binding.sideOptions.setImageResource(R.drawable.side_options_vertical)
                // First open: tabs stay hidden until we know if the account is private, so a
                // locked profile never flashes its tabs.
                if (!isLocked && !::profileMediaViewPager.isInitialized) binding.tabSelectorLayout.isInvisible = true
                viewModel.hitOtherUserProfileDataApi(
                    "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        requireContext(),
                        LOGIN_DATA
                    )?.payload?.authToken, userId, "1", "14"
                )
                onClickFollowers()
                onClickFollowing()
            }
        } else {
            onMyProfileOpened()
            (requireActivity() as? HomeActivity)?.apply {
                setBottomBarPadding()
                showNavigationView()
            }
        }
        binding.swipeRefresh.applyCustomSpinner()

//        binding.swipeRefresh.setOnRefreshListener {
//            if (System.currentTimeMillis() - lastRefreshTime < 2000) {
//                binding.swipeRefresh.finishRefresh()
//                return@setOnRefreshListener
//            }
//
//            lastRefreshTime = System.currentTimeMillis()
//            viewModel.isMyProfileLoaded = false
//            if (isMyProfile == "0" && userId != Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId.toString()) {
//                viewModel.hitOtherUserProfileDataApi(
//                    "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
//                        requireContext(),
//                        LOGIN_DATA
//                    )?.payload?.authToken, userId, "1", "14"
//                )
//            } else {
//                forceMyProfileMediaRefresh = true
//                viewModel.isMyProfileLoaded = false
//
//                viewModel.hitProfileDataApi(
//                    "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
//                        requireContext(),
//                        LOGIN_DATA
//                    )?.payload?.authToken, "1", "14"
//                )
//            }
//        }

        binding.swipeRefresh.setOnRefreshListener {
            if (System.currentTimeMillis() - lastRefreshTime < 2000) {
                binding.swipeRefresh.finishRefresh()
                return@setOnRefreshListener
            }

            lastRefreshTime = System.currentTimeMillis()

            // Ajay 2026-12-11: pull-to-refresh is a FULL refresh, so it always comes back on
            // the first tab (Posts) at the top, whatever tab was open before.
            selectedMediaTab = 0
            if (binding.viewPager.currentItem != 0) binding.viewPager.setCurrentItem(0, false)
            updateTabIndicators(0)
            binding.scrollView.scrollTo(0, 0)

            if (isMyProfile == "0" && userId != Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId.toString()) {
                // Other user's profile
                forceOtherProfileMediaRefresh = true

                viewModel.hitOtherUserProfileDataApi(
                    "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        requireContext(), LOGIN_DATA
                    )?.payload?.authToken,
                    userId,
                    "1",
                    "14"
                )
            } else {
                // My profile
                Log.d(
                    "PROFILE_REFRESH_DEBUG",
                    "forceMyProfileMediaRefresh set TRUE at: SWIPE_REFRESH"
                )
                forceMyProfileMediaRefresh = true
                viewModel.isMyProfileLoaded = false

                viewModel.hitProfileDataApi(
                    "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        requireContext(), LOGIN_DATA
                    )?.payload?.authToken,
                    "1",
                    "14"
                )
            }
        }
        setObserver()
    }

    private fun setOnlineStatus(onlineStatus: String) {
        when (onlineStatus) {
            "1" -> {
                binding.onlineStatusImage.setImageResource(R.drawable.online_status_green)
            }

            "2", "3" -> {
                binding.onlineStatusImage.setImageResource(R.drawable.offline_status_red)
            }
            /*"3"->{
                binding.onlineStatusImage.setImageResource(R.drawable.busy_status)
            }*/
        }
    }

    private fun onMyProfileOpened() {
        val layoutParams = binding.followersNumberLayout.layoutParams as ConstraintLayout.LayoutParams
        layoutParams.topToBottom = binding.editShareLayout.id
        binding.followersNumberLayout.layoutParams = layoutParams

        binding.followMessageLayout.isVisible = false
        binding.editShareLayout.isVisible = true

        // Show social links for own profile
        refreshSocialLinks()

        if (viewModel.isMyProfileLoaded && viewModel.cachedMyProfileResponse != null) {
            val data = viewModel.cachedMyProfileResponse!!
            setCountData(
                data.payload.userDetails.posts_count,
                data.payload.userDetails.reels_count,
                data.payload.userDetails.followers_count,
                data.payload.userDetails.following_count
            )
            userDetails = data.payload.userDetails
            updateProfileDetails(data.payload.userDetails)

//            setProfileMediaViewPager(data.payload.reels, data.payload.posts)
            if (!::profileMediaViewPager.isInitialized ||
                profileMediaViewPager.isMyProfile != isMyProfile ||
                profileMediaViewPager.userId != userId
            ) {
                setProfileMediaViewPager(data.payload.reels, data.payload.posts)
            }

            setOnlineStatus(data.payload.userDetails.user_live_status ?: "2")
        } else {
            viewModel.hitProfileDataApi(
                "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                    requireContext(),
                    LOGIN_DATA
                )?.payload?.authToken, "1", "14"
            )
        }
        onClickFollowers()
        onClickFollowing()
        (requireActivity() as HomeActivity).selectProfileTabIcon()
    }

    private fun setCountData(postsCount: Int?, reelsCount: Int?, followersCount: Int?, followingCount: Int?) {
        binding.apply {
            post.text = statText(postsCount, "Post")
            reels.text = statText(reelsCount, "Clips")
            // No icons on Followers / Following (Ajay, 2026-12-08), same as Post / Reels.
            followers.text = statText(followersCount, "Followers")
            following.text = statText(followingCount, "Following")
        }
    }

    // ───────────── Cover (profile design) ─────────────

    private var coverAnimator: android.animation.ValueAnimator? = null

    private fun setCoverHeight(target: Int, animate: Boolean) {
        val cover = binding.coverPhoto
        val space = binding.coverSpace
        coverAnimator?.cancel()
        fun apply(h: Int) {
            cover.layoutParams = cover.layoutParams.apply { height = h }
            space.layoutParams = space.layoutParams.apply { height = h }
        }
        if (!animate) { apply(target); return }
        coverAnimator = android.animation.ValueAnimator.ofInt(cover.height, target).apply {
            duration = 450
            interpolator = androidx.interpolator.view.animation.FastOutSlowInInterpolator()
            addUpdateListener { if (_binding != null) apply(it.animatedValue as Int) }
            start()
        }
    }

    /** No grey dim behind our cover sheets (Ajay): the profile stays fully visible. */
    /** Removes the dim of every bottom sheet (DialogFragment) as it starts. */
    private val sheetNoDim = object : androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
        override fun onFragmentStarted(fm: androidx.fragment.app.FragmentManager, f: androidx.fragment.app.Fragment) {
            if (f is com.google.android.material.bottomsheet.BottomSheetDialogFragment) {
                f.dialog?.let { noDim(it) }
            }
        }
    }

    private fun noDim(dialog: android.app.Dialog) {
        dialog.window?.apply {
            setDimAmount(0f)
            clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
    }


    // ───────────── Cover: gallery picker -> ratio cropper -> set (Ajay, 2026-12-08) ─────────────

    /**
     * Camera icon on the cover: the same picker as upload (photos only, one pick; its
     * camera tile still takes a new photo), then the ratio cropper, then the cover is set.
     */
    private fun openCoverGallery() {
        val picker = com.app.hihlo.ui.HomeNew.utility.NewPostPickerBottomsheet()
        picker.coverMode = true
        picker.maxSelection = 1
        picker.setOnMultiMediaSelectedListener { uris ->
            val uri = uris.firstOrNull() ?: return@setOnMultiMediaSelectedListener
            if (_binding == null) return@setOnMultiMediaSelectedListener
            openCoverCropper(uri)
        }
        picker.show(childFragmentManager, "CoverPicker")
    }

    private var pendingCoverCrop: File? = null

    private val coverCropLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val file = pendingCoverCrop
            pendingCoverCrop = null
            if (result.resultCode == UCrop.RESULT_CHANGE_PHOTO && _binding != null) {
                // "Change photo" in the cropper: back to the picker.
                file?.delete()
                openCoverGallery()
                return@registerForActivityResult
            }
            if (result.resultCode != android.app.Activity.RESULT_OK || file == null || _binding == null) {
                return@registerForActivityResult
            }
            val out = result.data?.let { UCrop.getOutput(it) }
            val cropped = out?.path?.let { File(it) }?.takeIf { it.exists() && it.length() > 0 }
                ?: file.takeIf { it.exists() && it.length() > 0 }
                ?: return@registerForActivityResult
            saveCover(cropped)
        }

    /**
     * Cover cropper (Ajay's design, 2026-12-08): Cancel / Cover photo / Save header,
     * drag + pinch, ratios 1:1, 3:4, 5:7 only, Change photo / Rotate / Reset.
     */
    private fun openCoverCropper(source: Uri) {
        try {
            val dir = File(requireContext().cacheDir, "cover").apply { mkdirs() }
            val out = File(dir, "cover_${System.currentTimeMillis()}.jpg")
            pendingCoverCrop = out
            val pink = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.theme)
            val options = UCrop.Options().apply {
                setFreeStyleCropEnabled(false)
                // Ajay: only 1:1 (min), 3:4 and 5:7 (max).
                setAspectRatioOptions(
                    0,
                    AspectRatio("1:1", 1f, 1f),
                    AspectRatio("3:4", 3f, 4f),
                    AspectRatio("5:7", 5f, 7f)
                )
                setSimpleRatioBar(true)
                setToolbarTitle("Cover photo")
                setToolbarColor(android.graphics.Color.BLACK)
                setToolbarWidgetColor(android.graphics.Color.WHITE)
                setStatusBarLight(false)
                setRootViewBackgroundColor(android.graphics.Color.BLACK)
                setActiveControlsWidgetColor(pink)
                setCompressionFormat(android.graphics.Bitmap.CompressFormat.JPEG)
                setCompressionQuality(92)
                setShowCropGrid(true)
            }
            val intent = UCrop.of(source, Uri.fromFile(out))
                .withOptions(options)
                .getIntent(requireContext())
            coverCropLauncher.launch(intent)
        } catch (e: Exception) {
            e.printStackTrace()
            pendingCoverCrop = null
            Toast.makeText(requireContext(), "Can't open the cropper", Toast.LENGTH_SHORT).show()
        }
    }

    private fun myUserIdForCover(): String =
        Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)
            ?.payload?.userId?.toString() ?: ""

    /**
     * Cover rules (Ajay, 2026-12-08): full screen width, height from its ratio (1:1 to 5:7),
     * never a post, no default logo: blank until a cover is set.
     * Own cover is stored on this phone (CoverStore); others' covers come only from the
     * backend's cover field, which doesn't exist yet, so they stay blank.
     */
    private fun applyCover(details: UserDetailsX? = null) {
        if (_binding == null) return
        val ctx = context ?: return
        val width = binding.coverPhoto.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val myId = myUserIdForCover()
        val own = isMyProfile == "1" || (userId.isNotEmpty() && userId == myId)
        val phoneCover = if (own) com.app.hihlo.utils.CoverStore.load(ctx, myId) else null
        // Server cover (Ajay 2026-12-14): userDetails.cover_photo from GET profile /
        // profile-detail/{userId} (cover_image = old name, fallback), else the photo of an old
        // post marked is_cover (set-cover-photo). https:// is added when missing.
        // applyCover() without details (view created, new cover picked) reuses the last
        // cover_photo / cover_ratio this profile's response gave, so it never blanks the cover.
        if (details != null) {
            lastDetailsCoverUrl = details.coverUrl()
            lastDetailsCoverRatio = details.cover_ratio
            lastDetailsCoverUserId = profileIdForCover()
        } else if (lastDetailsCoverUserId != profileIdForCover()) {
            lastDetailsCoverUrl = null
            lastDetailsCoverRatio = null
        }
        // Ajay 2026-12-15: ONE source for the cover everywhere = cover_photo (profile /
        // profile-detail userDetails here, creatorDetail on Search tiles). The photo of an old
        // post marked is_cover is NOT used any more (Search no longer shows it either), so a
        // user with no cover_photo has no cover in both places.
        val remote = lastDetailsCoverUrl
        // Ajay (2026-12-13): others must see your cover, so your phone cover is uploaded with
        // update-cover-photo (CoverSync; once per cover file, retried on failure).
        if (own && phoneCover != null) com.app.hihlo.utils.CoverSync.syncIfNeeded(ctx, myId, phoneCover)
        // Own profile: phone copy while it is fresh, the server cover once it differs
        // (changed on another phone). See CoverSync.preferLocal.
        val local = phoneCover?.takeIf { com.app.hihlo.utils.CoverSync.preferLocal(ctx, myId, it, remote) }
        // Root cause #2 (2026-12-09): applyCover runs again on EVERY profile / posts response
        // (setProfileMediaViewPager -> applyCover), and it used to collapse + reload the cover
        // each time. So a cover the user had just opened snapped back to 150dp (and the image
        // flashed) as soon as a response landed. Same cover again = leave it exactly as it is.
        val key = local?.file?.path ?: remote ?: ""
        if (key == coverSourceKey && (key.isEmpty() || binding.coverPhoto.drawable != null)) return
        coverSourceKey = key
        // Ajay (2026-12-09): the cover always starts SMALL (150dp). A tap on it opens it to the
        // ratio it was uploaded in; a tap anywhere then makes it small again.
        collapseCover(animate = false)
        when {
            local != null -> {
                coverNaturalRatio = local.ratio
                coverFullHeight = (width * local.ratio).toInt()
                loadCoverImage(local.file, width)
            }
            remote != null -> {
                val ratio = com.app.hihlo.utils.CoverSync.parseRatio(lastDetailsCoverRatio) ?: 1f
                coverNaturalRatio = ratio
                coverFullHeight = (width * ratio).toInt()
                loadCoverImage(remote, width)
            }
            else -> {
                coverFullHeight = 0
                coverNaturalRatio = 0f
                Glide.with(this).clear(binding.coverPhoto)
                binding.coverPhoto.setImageDrawable(null)
            }
        }
    }

    // ───────────── Cover small / big on tap (Ajay, 2026-12-09) ─────────────

    /** Height of the cover in its uploaded ratio; 0 when there is no cover. */
    private var coverFullHeight = 0
    /** height / width of the WHOLE cover picture (file / loaded image); 0 when unknown. */
    private var coverNaturalRatio = 0f

    /**
     * Loads the cover WITHOUT a Glide crop. Before (PR 71 / PR 79) the load used .centerCrop(),
     * and because the view is 150dp tall at load time Glide cut the bitmap itself to
     * width x 150dp. The "full" picture then had the same 150dp ratio, so the tap grew the
     * cover to... 150dp: nothing happened on device. Now the bitmap keeps the whole picture
     * (scaled to fit screen width x height, never cropped) and the ImageView's own
     * centerCrop scaleType only crops it on screen while the cover is small.
     */
    private fun loadCoverImage(model: Any, width: Int) {
        val maxH = resources.displayMetrics.heightPixels.coerceAtLeast(width)
        Glide.with(this).load(model)
            .dontTransform()
            .downsample(com.bumptech.glide.load.resource.bitmap.DownsampleStrategy.CENTER_INSIDE)
            .override(width.coerceAtLeast(1), maxH)
            .listener(object : com.bumptech.glide.request.RequestListener<android.graphics.drawable.Drawable> {
                override fun onLoadFailed(
                    e: com.bumptech.glide.load.engine.GlideException?, model: Any?,
                    target: com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable>?,
                    isFirstResource: Boolean
                ): Boolean = false

                override fun onResourceReady(
                    resource: android.graphics.drawable.Drawable?, model: Any?,
                    target: com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable>?,
                    dataSource: com.bumptech.glide.load.DataSource?, isFirstResource: Boolean
                ): Boolean {
                    if (resource != null && resource.intrinsicWidth > 0 && resource.intrinsicHeight > 0) {
                        coverNaturalRatio = resource.intrinsicHeight.toFloat() / resource.intrinsicWidth
                    }
                    return false
                }
            })
            .into(binding.coverPhoto)
    }
    private var coverExpanded = false
    /** Last cover applied (file path / url); "" = no cover. Unset = nothing applied yet. */
    private var coverSourceKey: String? = null

    private fun coverSmallHeight() = (150 * resources.displayMetrics.uiDensity).toInt()

    private fun expandCover() {
        if (_binding == null || coverExpanded) return
        val cover = binding.coverPhoto
        val d = cover.drawable
        // No cover yet (Ajay, 2026-12-09): the blank cover opens and closes the same way,
        // as a 1:1 square (the smallest cover ratio).
        if (d == null && coverFullHeight == 0 && coverNaturalRatio <= 0f) {
            val width = cover.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
            coverExpanded = true
            binding.scrollView.smoothScrollTo(0, 0)
            setCoverHeight(width.coerceAtLeast(coverSmallHeight()), animate = true)
            return
        }
        // Full picture: height from the whole picture's own ratio (whole width, nothing cut),
        // capped at 85% of the screen; when capped it fits inside instead of being cropped.
        val width = cover.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val natural = when {
            coverNaturalRatio > 0f -> (width * coverNaturalRatio).toInt()
            d != null && d.intrinsicWidth > 0 && d.intrinsicHeight > 0 ->
                (width.toFloat() * d.intrinsicHeight / d.intrinsicWidth).toInt()
            else -> coverFullHeight
        }
        val cap = (resources.displayMetrics.heightPixels * 0.85f).toInt()
        val full = natural.coerceAtMost(cap).coerceAtLeast(coverSmallHeight())
        if (natural > cap || natural < coverSmallHeight()) cover.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        coverExpanded = true
        // The page scrolls to the top so the whole cover is in view.
        binding.scrollView.smoothScrollTo(0, 0)
        setCoverHeight(full, animate = true)
    }

    private fun collapseCover(animate: Boolean) {
        val wasExpanded = coverExpanded
        coverExpanded = false
        if (_binding == null) return
        binding.coverPhoto.scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
        setCoverHeight(coverSmallHeight(), animate = animate && wasExpanded)
    }

    // ───────────── Cover tap handling at the page level (2026-12-09) ─────────────
    //
    // Root cause #1: PR 79 / PR 83 relied on the cover's own click listener (and a catcher
    // view for "tap anywhere"). The cover lies UNDER profileDetailsLayout / headerLayout
    // (drawn on top of it) and inside SmartRefreshLayout + NestedScrollView, which take the
    // touch stream for pull-to-refresh and scrolling, so on the device the tap did not
    // reliably reach it; when it did, the next profile response collapsed it (root cause #2
    // in applyCover). This no longer depends on which view gets the touch. Now HomeActivity hands every touch to this hook FIRST, before any
    // view: a tap inside the cover opens it, and while it is open the first touch ANYWHERE
    // closes it (that touch does nothing else, like Instagram).

    private var coverDownX = 0f
    private var coverDownY = 0f
    private var coverDownTime = 0L
    /** True while a gesture that closed the open cover is still going: it is all eaten. */
    private var coverSwallowGesture = false

    private val coverTouchHook: (android.view.MotionEvent) -> Boolean = { e -> onCoverPageTouch(e) }

    private fun onCoverPageTouch(e: android.view.MotionEvent): Boolean {
        if (_binding == null || !isResumed || !isVisible) return false
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                coverDownX = e.rawX
                coverDownY = e.rawY
                coverDownTime = e.eventTime
                coverSwallowGesture = coverExpanded
                if (coverSwallowGesture) {
                    collapseCover(animate = true)
                    return true
                }
            }
            android.view.MotionEvent.ACTION_UP -> {
                if (coverSwallowGesture) { coverSwallowGesture = false; return true }
                val slop = android.view.ViewConfiguration.get(requireContext()).scaledTouchSlop
                val isTap = kotlin.math.abs(e.rawX - coverDownX) < slop &&
                    kotlin.math.abs(e.rawY - coverDownY) < slop &&
                    e.eventTime - coverDownTime < android.view.ViewConfiguration.getLongPressTimeout()
                if (isTap && !coverExpanded && isOnCover(e.rawX, e.rawY)) {
                    // Let the page finish this touch normally, then open the cover.
                    binding.coverPhoto.post { expandCover() }
                }
            }
            android.view.MotionEvent.ACTION_CANCEL -> {
                if (coverSwallowGesture) { coverSwallowGesture = false; return true }
            }
            else -> if (coverSwallowGesture) return true
        }
        return false
    }

    /** Inside the cover, but not on a button drawn over it (back, wallet, settings, camera, photo). */
    private fun isOnCover(x: Float, y: Float): Boolean {
        fun hit(v: View?): Boolean {
            if (v == null || !v.isShown || v.width == 0 || v.height == 0) return false
            val loc = IntArray(2)
            v.getLocationOnScreen(loc)
            return x >= loc[0] && x < loc[0] + v.width && y >= loc[1] && y < loc[1] + v.height
        }
        val b = binding
        if (!hit(b.coverPhoto)) return false
        return !(hit(b.backButton) || hit(b.walletButton) || hit(b.sideOptions) ||
            hit(b.coverCameraButton) || hit(b.profileCardView))
    }

    /**
     * The cropped cover becomes your cover. It is never a post: it shows from the phone copy at
     * once and is uploaded with update-cover-photo (CoverSync, called from applyCover) so others see it.
     */
    private fun saveCover(cropped: File) {
        val ctx = context ?: return
        val saved = com.app.hihlo.utils.CoverStore.save(ctx, myUserIdForCover(), cropped)
        if (saved == null) {
            Toast.makeText(ctx, "Couldn't update the cover", Toast.LENGTH_SHORT).show()
            return
        }
        applyCover()
    }

    /**
     * "10" bold and a bit bigger on top, the label under it (profile stats row).
     * [iconRes]: optional icon left of the number (Followers / Following, Ajay's icons).
     */
    private fun statText(count: Int?, label: String, iconRes: Int? = null): CharSequence {
        val number = (count ?: 0).toString()
        return android.text.SpannableStringBuilder().apply {
            val icon = iconRes?.let { androidx.core.content.ContextCompat.getDrawable(requireContext(), it) }
            if (icon != null) {
                val size = (18 * resources.displayMetrics.uiDensity).toInt()
                icon.setBounds(0, 0, size, size)
                append("x ")
                setSpan(
                    android.text.style.ImageSpan(icon, android.text.style.DynamicDrawableSpan.ALIGN_CENTER),
                    0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            val start = length
            append(number)
            setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), start, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(android.text.style.RelativeSizeSpan(15.5f / 15f), start, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            append("\n")
            append(label)
        }
    }

    /** "Bio : " in bold, then the bio, so wrapped lines start at the left edge like the design. */
    /** Bio as plain text, no "Bio :" label (reference 2026-12-08). */
    private fun bioText(about: String?): CharSequence = about?.trim().orEmpty()

    /** Bio open/closed survives a profile refresh while the bio text is the same. */
    private var bioExpanded = false
    private var boundBio: String? = null

    /**
     * Detail chips like the reference: "Male", pin + "Delhi, India", "Art".
     * Empty / "null" values are left out.
     */
    private fun profileDetailChips(u: UserDetailsX): List<com.app.hihlo.model.staticModel.ProfileDetailModel> {
        fun clean(v: String?) = v?.trim()?.takeUnless { it.isEmpty() || it.equals("null", true) }
        val chips = mutableListOf<com.app.hihlo.model.staticModel.ProfileDetailModel>()
        clean(u.gender)?.let { chips.add(com.app.hihlo.model.staticModel.ProfileDetailModel(0, it)) }
        val place = listOfNotNull(clean(u.city), clean(u.country)).joinToString(", ") { com.app.hihlo.utils.PlaceName.pretty(it) }
        if (place.isNotEmpty()) {
            chips.add(com.app.hihlo.model.staticModel.ProfileDetailModel(R.drawable.ic_location_pin, place))
        }
        clean(u.interest_name)?.let { chips.add(com.app.hihlo.model.staticModel.ProfileDetailModel(0, it)) }
        return chips
    }

    /** The page draws under the status bar (edge to edge), so pad the top by its height. */
    private fun applyStatusBarPadding() {
        val root = binding.root
        fun fallback(): Int {
            val id = resources.getIdentifier("status_bar_height", "dimen", "android")
            return if (id > 0) resources.getDimensionPixelSize(id) else 0
        }
        root.setPadding(root.paddingLeft, fallback(), root.paddingRight, root.paddingBottom)
        root.post {
            if (_binding == null) return@post
            val top = androidx.core.view.ViewCompat.getRootWindowInsets(root)
                ?.getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars())?.top
            if (top != null && top > 0 && top != root.paddingTop) {
                root.setPadding(root.paddingLeft, top, root.paddingRight, root.paddingBottom)
            }
        }
    }

    private fun setObserver() {
        viewModel.getProfileLiveData().observe(viewLifecycleOwner) {
            binding.swipeRefresh.finishRefresh()
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Reels success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            viewModel.isMyProfileLoaded = true
                            viewModel.cachedMyProfileResponse = it.data
                            setCountData(
                                it.data.payload.userDetails.posts_count,
                                it.data.payload.userDetails.reels_count,
                                it.data.payload.userDetails.followers_count,
                                it.data.payload.userDetails.following_count
                            )
                            userDetails = it.data.payload.userDetails
                            // My reposts from the server (Ajay 2026-12-19): Reposts tab + Settings > Reposts.
                            // Page 1 only (a later profile page must not replace the list).
                            com.app.hihlo.utils.RepostedStore.parse(it.data.payload.reposts)?.takeIf { p -> (p.page ?: 1) == 1 }?.let { p ->
                                com.app.hihlo.utils.RepostedStore.mergeFromServer(
                                    requireContext(), p.items, complete = (p.totalPages ?: 1) <= 1
                                )
                            }
                            ///Log.e(TAG, "setObserver: ", )
                            updateProfileDetails(it.data.payload.userDetails)
                            Log.d(
                                "PROFILE_REFRESH_DEBUG",
                                "Own profile API response: posts=${it.data.payload.posts.data.size}, " +
                                        "reels=${it.data.payload.reels.data.size}"
                            )

                            val forceRefresh = forceMyProfileMediaRefresh
                            forceMyProfileMediaRefresh = false
                            setProfileMediaViewPager(it.data.payload.reels, it.data.payload.posts, forceRefresh = forceRefresh)


                            setOnlineStatus(it.data.payload.userDetails.user_live_status ?: "2")

                        } else {
                            //Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        //Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }
                    ProcessDialog.dismissDialog(true)
                }

                Status.LOADING -> {
                    if (!viewModel.isMyProfileLoaded && !binding.swipeRefresh.isRefreshing) {
                        ProcessDialog.showDialog(requireContext(), true)
                    }
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    binding.swipeRefresh.finishRefresh()
                    ProcessDialog.dismissDialog(true)
                }
            }
        }

        viewModel.getOtherUserProfileLiveData().observe(viewLifecycleOwner) {
            binding.swipeRefresh.finishRefresh()
            when (it.status) {
                Status.SUCCESS -> {
                    if (!isLocked) binding.tabSelectorLayout.isVisible = true
                    Log.e("TAG", "Reels success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            userDetails = it.data.payload.userDetails
                            updateProfileDetails(it.data.payload.userDetails)
                            refreshSocialLinks()
                            setCountData(
                                it.data.payload.userDetails.posts_count,
                                it.data.payload.userDetails.reels_count,
                                it.data.payload.userDetails.followers_count,
                                it.data.payload.userDetails.following_count
                            )


//                            setProfileMediaViewPager(it.data.payload.reels, it.data.payload.posts)

                            isFollowing = userDetails.is_following == 1
                            followRequested = !isFollowing && PrivateAccount.isRequested(userDetails.follow_status)
                            RTVariable.USER_IS_FOLLOWING = isFollowing
                            showFollowButton()

                            val forceRefresh = forceOtherProfileMediaRefresh || isLocked
                            forceOtherProfileMediaRefresh = false
                            applyPrivateLock(PrivateAccount.isLocked(userDetails))
                            if (isLocked) {
                                setTabsClick()
                                applyCover(userDetails)
                            } else {
                                setProfileMediaViewPager(it.data.payload.reels, it.data.payload.posts, forceRefresh = forceRefresh)
                            }
                            setOnlineStatus(it.data.payload.userDetails.user_live_status ?: "2")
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
                    if (!isLocked) binding.tabSelectorLayout.isVisible = true
                    Log.e("TAG", "Login Failed: ${it.message}")
                    binding.swipeRefresh.finishRefresh()
                    ProcessDialog.dismissDialog(true)
                }
            }
        }

        viewModel.getFollowUserLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "follow user success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT)
                                .show()
                            viewModel.hitOtherUserProfileDataApi(
                                "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                                    requireContext(),
                                    LOGIN_DATA
                                )?.payload?.authToken, userId, "", ""
                            )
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

        viewModel.getUnfollowUserLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "unfollow user success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT)
                                .show()
                            viewModel.hitOtherUserProfileDataApi(
                                "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                                    requireContext(),
                                    LOGIN_DATA
                                )?.payload?.authToken, userId, "", ""
                            )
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

        observeBackgroundUploads()

        viewModel2.addStoryLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Add story success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            RTVariable.IS_STORY_UPDATED_FROM_PROFILE = true
                            Toast.makeText(requireContext(), "Your Story Uploaded Successfully", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(requireContext(), "${it.data.message}", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }
                }

                Status.LOADING -> {}

                Status.ERROR -> {
                    Log.e("TAG", "Story Upload Failed: ${it.message}")
                }
            }
        }

        addReelViewModel.getAddReelLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    if (it.data?.status == 1 && it.data.code == 200) {
                        RTVariable.IS_MEDIA_UPLOADED = true
                        Toast.makeText(requireContext(), "Your Video Uploaded Successfully", Toast.LENGTH_SHORT).show()

                        Log.d(
                            "PROFILE_REFRESH_DEBUG",
                            "forceMyProfileMediaRefresh set TRUE at: REEL_UPLOAD"
                        )
                        forceMyProfileMediaRefresh = true

                        viewModel.hitProfileDataApi(
                            "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                                requireContext(),
                                LOGIN_DATA
                            )?.payload?.authToken, "1", "14"
                        )
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }
                }
                Status.LOADING -> {}
                Status.ERROR -> Log.e("TAG", "Video upload error: ${it.message}")
            }
        }

        addReelViewModel.getAddPostLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    if (it.data?.status == 1 && it.data.code == 200) {
                        RTVariable.IS_MEDIA_UPLOADED = true
                        Toast.makeText(requireContext(), "Your Post Uploaded Successfully", Toast.LENGTH_SHORT).show()

                        Log.d(
                            "PROFILE_REFRESH_DEBUG",
                            "forceMyProfileMediaRefresh set TRUE at: POST_UPLOAD"
                        )
                        forceMyProfileMediaRefresh = true

                        viewModel.hitProfileDataApi(
                            "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                                requireContext(),
                                LOGIN_DATA
                            )?.payload?.authToken, "1", "14"
                        )
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }
                }
                Status.LOADING -> {}
                Status.ERROR -> Log.e("TAG", "Post upload error: ${it.message}")
            }
        }
    }

    /** Lock, title and line instead of the tabs and grid (Ajay screenshots 2026-12-24), or back. */
    private fun applyPrivateLock(locked: Boolean) {
        isLocked = locked
        binding.apply {
            tabSelectorLayout.isVisible = !locked
            viewPager.isVisible = !locked
            privateAccountLayout.isVisible = locked
            privateAccountLine.text = if (followRequested) "Follow request sent" else "Follow to see posts and clips"
        }
        if (locked) setPageLoading(false)
    }

    private fun restoreExistingProfileMediaViewPagerIfAvailable() {
        if (!::profileMediaViewPager.isInitialized) return

        val isSameProfile = profileMediaViewPager.isMyProfile == isMyProfile && profileMediaViewPager.userId == userId

        if (!isSameProfile) return

//        binding.viewPager.adapter = profileMediaViewPager
        profileMediaViewPager = AdapterProfileMediaViewPager(
            this,
            profileMediaViewPager.reels,
            profileMediaViewPager.posts,
            isMyProfile,
            userId
        )

        binding.viewPager.adapter = profileMediaViewPager

        viewPagerCallback()
        setTabsClick()

        val tab = selectedMediaTab.coerceIn(0, (profileMediaViewPager.itemCount - 1).coerceAtLeast(0))
        binding.viewPager.setCurrentItem(tab, false)
        updateTabIndicators(tab)

        Log.d("PROFILE_REFRESH_DEBUG", "Restored existing adapter: posts=${profileMediaViewPager.posts.data.size}, " + "reels=${profileMediaViewPager.reels.data.size}, tab=$tab")
    }

    private fun updateProfileDetails(userDetails: UserDetailsX) {
        Log.e("TAG", "updateProfileDetails:ddd $userDetails")
        binding.apply {
            verifiedNameTick.isVisible = if (isMyProfile == "1") {
                Preferences.getCustomModelPreference<LoginResponse>(
                    requireContext(),
                    LOGIN_DATA
                )?.payload?.isCreator == 1
            } else {
                userDetails.isCreator == 1 || userDetails.role.equals("Creator", ignoreCase = true)
            }
            privateNameLock.isVisible = binding.backButton.isVisible && userDetails.is_private == 1
            name.text = userDetails.name
            val rawUsername = (userDetails.username ?: "").trim()
            username.text = when {
                rawUsername.startsWith("@") -> rawUsername
                rawUsername.isNotEmpty() -> "@$rawUsername"
                else -> ""
            }
            val bio = bioText(userDetails.about)
            bioEditText.isVisible = bio.isNotBlank()
            // Bio "more" opens the rest right below the 3 lines (Ajay, 2026-12-08).
            // Ajay 2026-12-18: the chevron sits INLINE right after the "…" (down) and right
            // after the last word when open (up), centred on the text's font like Home captions.
            // The old separate chevron at the far right edge stays hidden.
            bioMoreChevron.isVisible = false
            if (bio.toString() != boundBio) bioExpanded = false
            boundBio = bio.toString()
            com.app.hihlo.utils.MoreTextSheet.bindInlineThought(
                bioEditText, bioMoreChevron, bio, 3, startExpanded = bioExpanded
            ) { bioExpanded = it }
            binding.profileDetailsRecycler.adapter = ShowProfileDetailsAdapter(profileDetailChips(userDetails))
            Glide.with(requireContext()).load(userDetails.profile_image)
                .placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder)
                .into(profileImage)
            profileImage.bringToFront()
            if (isMyProfile == "1" && !userDetails.profile_image.isNullOrBlank()) {
                (activity as? HomeActivity)?.updateProfileImage(userDetails.profile_image)
            }
        }
    }


    /** cover_photo / cover_ratio from the last GET profile / profile-detail response, and whose. */
    private var lastDetailsCoverUrl: String? = null
    private var lastDetailsCoverRatio: String? = null
    private var lastDetailsCoverUserId: String? = null

    /** Photo of the post the server marks as this profile's cover (is_cover), and whose it is. */
    private var serverCoverPostUrl: String? = null
    private var serverCoverPostUserId: String? = null

    private fun profileIdForCover(): String =
        if (isMyProfile == "1" || userId.isEmpty()) myUserIdForCover() else userId

    /**
     * Ajay (2026-12-11): the cover is a post marked is_cover on the server, but it must never
     * look like a post. Remember its photo for the cover and take it out of the grid.
     */
    private fun takeCoverPostOut(posts: Posts) {
        val coverPosts = posts.data.filter { com.app.hihlo.utils.CoverPost.isCover(it.is_cover) }
        if (coverPosts.isEmpty()) return
        val cover = coverPosts.maxByOrNull { it.id ?: 0 }
        val url = cover?.media?.firstOrNull()?.let { m -> m.original_url ?: m.thumbnail_url }
            ?: cover?.asset_url?.split(",")?.firstOrNull()?.trim()
        if (!url.isNullOrBlank()) {
            serverCoverPostUrl = url
            serverCoverPostUserId = profileIdForCover()
        }
        posts.data.removeAll { com.app.hihlo.utils.CoverPost.isCover(it.is_cover) }
    }

    private fun setProfileMediaViewPager(reels: Posts, posts: Posts, forceRefresh: Boolean = false) {
        if (serverCoverPostUserId != profileIdForCover()) {
            serverCoverPostUrl = null
            serverCoverPostUserId = null
        }
        takeCoverPostOut(posts)

        Log.d(
            "PROFILE_REFRESH_DEBUG",
            "setProfileMediaViewPager called: posts=${posts.data.size}, reels=${reels.data.size}, forceRefresh=$forceRefresh"
        )

        val isSameProfile =
            ::profileMediaViewPager.isInitialized &&
                    profileMediaViewPager.isMyProfile == isMyProfile &&
                    profileMediaViewPager.userId == userId

        val reuseExistingAdapter = isSameProfile && !forceRefresh

        var tabToRestore = selectedMediaTab.coerceIn(0, 3)

        if (!reuseExistingAdapter) {
            profileMediaViewPager = AdapterProfileMediaViewPager(
                this,
                reels,
                posts,
                isMyProfile,
                userId
            )
        }

        if (binding.viewPager.adapter !== profileMediaViewPager) {
            binding.viewPager.adapter = profileMediaViewPager
        }

        viewPagerCallback()
        setTabsClick()

        tabToRestore = tabToRestore.coerceAtMost(profileMediaViewPager.itemCount - 1)
        selectedMediaTab = tabToRestore
        binding.viewPager.setCurrentItem(tabToRestore, false)
        updateTabIndicators(tabToRestore)

        applyCover(userDetails)
        applyPendingProfileTab()

        // Ajay 2026-12-16 (no fluctuation): open straight on Clips, no 300 ms wait and no
        // slide from Posts, so the page never jumps after it appears.
        if (UserPreference.navigatedToMyProfile) {
            binding.viewPager.post {
                if (!isAdded || _binding == null) return@post
                if (!UserPreference.navigatedToMyProfile) return@post
                UserPreference.navigatedToMyProfile = false
                binding.viewPager.setCurrentItem(1, false)
                updateTabIndicators(1)
            }
        }

    }

    private fun setTabsClick() {
        binding.apply {
            gallery.setOnClickListener { goToProfileTab(0) }
            openReel.setOnClickListener { goToProfileTab(1) }
            addReel.setOnClickListener {
                selectedBottomSheetType = "profile"
                openUploadBottomSheet()
            }
            followUserButton.setOnClickListener {
                if (followRequested) {
                    UnfollowUserDialog.show(requireContext(), cancelRequest = true) {
                        viewModel.hitUnfollowUserDataApi(PrivateAccount.token(requireContext()), FollowRequest(unfollowId = userId))
                    }
                } else if (isFollowing) {
                    val targetName = binding.username.text?.toString()?.takeIf { it.isNotEmpty() }
                        ?: binding.name.text?.toString()
                    UnfollowUserDialog.show(requireContext(), targetName) {
                        viewModel.hitUnfollowUserDataApi(
                            "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                                requireContext(),
                                LOGIN_DATA
                            )?.payload?.authToken, FollowRequest(unfollowId = userId)
                        )
                    }
                } else {
                    viewModel.hitFollowUserDataApi(
                        "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                            requireContext(),
                            LOGIN_DATA
                        )?.payload?.authToken, FollowRequest(following_id = userId)
                    )
                }
            }
        }
    }

    /** Icon and word of the button on someone else's profile (Ajay 2026-12-26). */
    private fun showFollowButton() {
        val (icon, text) = when {
            isFollowing -> R.drawable.ic_profile_button_following to "Following"
            followRequested -> R.drawable.ic_profile_button_requested to "Requested"
            else -> R.drawable.ic_profile_button_follow to "Follow"
        }
        binding.followUserIcon.setImageResource(icon)
        binding.followUserText.text = text
    }

    private fun openUploadBottomSheet() {
        // Upload menu from the design, above the + button. The + turns into an x while open.
        binding.addReel.animate().rotation(45f).setDuration(180).start()
        com.app.hihlo.utils.UploadMenuPopup(
            context = requireContext(),
            anchor = binding.addReel,
            placement = com.app.hihlo.utils.UploadMenuPopup.Placement.ABOVE_END,
            onThought = {
                com.app.hihlo.ui.HomeNew.ThoughtComposer.show(requireActivity()) {}
            },
            onPost = {
                openProfilePostPicker()
            },
            onStory = {
                if (Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.isCreator == 1) {
                    if (RTVariable.STORY_UPLOAD_LIMIT <= 0) {
                        Utils.showCustom_Snackbar(
                            requireActivity().findViewById(android.R.id.content),
                            "You can upload maximum 4 stories in 24 hours"
                        )
                    } else {
                        RTVariable.SELECT_OPTION = true
                        selectedBottomSheetType = "status"
                        //checkGalleryPermissionAndPick2()
                        // Same picker as Post, in Story mode.
                        val bottomSheet = NewPostPickerBottomsheet()
                        bottomSheet.pickerMode = NewPostPickerBottomsheet.MODE_STATUS
                        bottomSheet.backgroundConvert = true
                        bottomSheet.setOnEditedMediaListener { uri, type, headline ->
                            val mediaType = type          // "image" or "video"
                            val contentUri = Uri.parse(uri)
                            RTVariable.HEADLINE_CAPTION = headline
                            if (startExportedUpload("status")) return@setOnEditedMediaListener
                            Handler(Looper.getMainLooper()).post {
                                // Ensure your fragment/activity is still attached if needed
                                val file = getCacheFileFromContentUri(contentUri)
                                val typeCode = if (mediaType == "video") "V" else "I"
                                file?.let { uploadImage(it, typeCode, "status") }
                            }
                        }
                        bottomSheet.show(
                            parentFragmentManager,   // or childFragmentManager, depending on where you are
                            "FilePickerBottomSheet"
                        )
                    }
                } else {
                    Utils.showCustom_Snackbar(
                        requireActivity().findViewById(android.R.id.content),
                        "You are not a creator"
                    )
                }
            },
            onClip = {
                openProfileReelPicker()
            },
            onDismiss = {
                if (_binding != null) binding.addReel.animate().rotation(0f).setDuration(180).start()
            }
        ).show()
    }

//    fun openProfilePostPicker() {
//        if (Preferences.getCustomModelPreference<LoginResponse>(
//                requireContext(),
//                LOGIN_DATA
//            )?.payload?.isCreator == 1
//        ) {
//            RTVariable.SELECT_OPTION = false
//            selectedBottomSheetType = "post"
//
//            val bottomSheet = ImageFilePickerBottomsheet()
//            bottomSheet.setOnVideoPickedListener { uri, headline ->
//                val contentUri = uri
//                RTVariable.HEADLINE_CAPTION = headline
//                Handler(Looper.getMainLooper()).post {
//                    val file = getCacheFileFromContentUri(contentUri)
//                    file?.let { uploadImage(it, "V", "post") }
//                }
//            }
//            bottomSheet.setOnMediaSelectedListener { uri, type, ratio ->
//                val resultUri = Uri.parse(uri)
//                if (resultUri.scheme == null || resultUri.path == null) {
//                    Toast.makeText(requireContext(), "Invalid image", Toast.LENGTH_SHORT).show()
//                    return@setOnMediaSelectedListener
//                }
//                UserPreference.seletedUri = resultUri
//                UserPreference.selectedMediaList = mutableListOf(resultUri)
//                UserPreference.selectedMediaToUpload = selectedBottomSheetType
//                UserPreference.selectedCropRatio = ratio
//                UserPreference.selectedMediaType = "I"
//                findNavController().navigate(R.id.action_profileFragment_to_addReelFragment)
//            }
//            bottomSheet.setOnMultiMediaSelectedListener { uris ->
//                UserPreference.selectedMediaList = uris.toMutableList()
//                UserPreference.seletedUri = uris.first()
//                UserPreference.selectedMediaToUpload = selectedBottomSheetType
//                UserPreference.selectedCropRatio = 1
//                UserPreference.selectedMediaType = "I"
//                findNavController().navigate(R.id.action_profileFragment_to_addReelFragment)
//            }
//            bottomSheet.show(parentFragmentManager, "ImageFilePickerBottomSheet")
//        } else {
//            Utils.showCustom_Snackbar(
//                requireActivity().findViewById(android.R.id.content),
//                "You are not a creator"
//            )
//        }
//    }

    fun openProfilePostPicker() {
        if (Preferences.getCustomModelPreference<LoginResponse>(
                requireContext(),
                LOGIN_DATA
            )?.payload?.isCreator == 1
        ) {
            RTVariable.SELECT_OPTION = false
            selectedBottomSheetType = "post"

//            val bottomSheet = ImageFilePickerBottomsheet()
            val bottomSheet = NewPostPickerBottomsheet()

//            bottomSheet.setOnVideoPickedListener { uri, headline ->
//                val contentUri = uri
//                RTVariable.HEADLINE_CAPTION = headline
//                Handler(Looper.getMainLooper()).post {
//                    val file = getCacheFileFromContentUri(contentUri)
//                    file?.let { uploadImage(it, "V", "post") }
//                }
//            }
            bottomSheet.setOnVideoPickedListener { uri, headline ->
                RTVariable.HEADLINE_CAPTION = headline
                UserPreference.seletedUri = uri
                UserPreference.selectedMediaList = mutableListOf(uri)
                UserPreference.selectedMediaToUpload = selectedBottomSheetType
                UserPreference.selectedMediaType = "V"
                // Default ratio for video
                UserPreference.selectedCropRatio = 1

                UserPreference.mediaUploadSource = "profile"

                findNavController().navigate(R.id.addReelFragment)
            }

//            bottomSheet.setOnMediaSelectedListener { uri, type, ratio ->
//                val resultUri = Uri.parse(uri)
//                if (resultUri.scheme == null || resultUri.path == null) {
//                    Toast.makeText(requireContext(), "Invalid image", Toast.LENGTH_SHORT).show()
//                    return@setOnMediaSelectedListener
//                }
//                UserPreference.seletedUri = resultUri
//                UserPreference.selectedMediaList = mutableListOf(resultUri)
//                UserPreference.selectedMediaToUpload = selectedBottomSheetType
//                UserPreference.selectedCropRatio = ratio
//                UserPreference.selectedMediaType = "I"
//                findNavController().navigate(R.id.action_profileFragment_to_addReelFragment)
//            }
            bottomSheet.setOnMediaSelectedListener { uri, type, ratio ->
                val resultUri = uri.toUri()
                if (resultUri.scheme == null || resultUri.path == null) {
                    Toast.makeText(requireContext(), "Invalid image", Toast.LENGTH_SHORT).show()
                    return@setOnMediaSelectedListener
                }
                UserPreference.seletedUri = resultUri
                UserPreference.selectedMediaList = mutableListOf(resultUri)
                UserPreference.selectedMediaToUpload = selectedBottomSheetType
                UserPreference.selectedCropRatio = ratio
                UserPreference.selectedMediaType = "I"
                UserPreference.mediaUploadSource = "profile"

                findNavController().navigate(R.id.addReelFragment)
            }

//            bottomSheet.setOnMultiMediaSelectedListener { uris ->
//                UserPreference.selectedMediaList = uris.toMutableList()
//                UserPreference.seletedUri = uris.first()
//                UserPreference.selectedMediaToUpload = selectedBottomSheetType
//                UserPreference.selectedCropRatio = 1
//                UserPreference.selectedMediaType = "I"
//                findNavController().navigate(R.id.action_profileFragment_to_addReelFragment)
//            }
            bottomSheet.setOnMultiMediaSelectedListener { uris ->
                UserPreference.selectedMediaList = uris.toMutableList()
                UserPreference.seletedUri = uris.first()
                UserPreference.selectedMediaToUpload = selectedBottomSheetType
                UserPreference.selectedCropRatio = 1
                UserPreference.selectedMediaType = "I"
                UserPreference.mediaUploadSource = "profile"

                findNavController().navigate(R.id.addReelFragment)
            }

            bottomSheet.show(parentFragmentManager, "ImageFilePickerBottomSheet")
        } else {
            Utils.showCustom_Snackbar(requireActivity().findViewById(android.R.id.content), "You are not a creator")
        }
    }

    fun openProfileReelPicker() {
        if (Preferences.getCustomModelPreference<LoginResponse>(
                requireContext(),
                LOGIN_DATA
            )?.payload?.isCreator == 1
        ) {
            RTVariable.SELECT_OPTION = false
            selectedBottomSheetType = "reel"

            // Same picker as Post, in Video mode (videos up to 10 min).
            val bottomSheet = NewPostPickerBottomsheet()
            bottomSheet.pickerMode = NewPostPickerBottomsheet.MODE_REEL
            bottomSheet.backgroundConvert = true
            bottomSheet.setOnEditedMediaListener { uri, type, headline ->
                val mediaType = type
                val contentUri = Uri.parse(uri)
                RTVariable.HEADLINE_CAPTION = headline
                if (startExportedUpload("reel")) return@setOnEditedMediaListener
                Handler(Looper.getMainLooper()).post {
                    val file = getCacheFileFromContentUri(contentUri)
                    val typeCode = if (mediaType == "video") "V" else "I"
                    file?.let { uploadImage(it, typeCode, "reel") }
                }
            }
            bottomSheet.show(parentFragmentManager, "VideoFilePickerBottomSheet")
        } else {
            Utils.showCustom_Snackbar(
                requireActivity().findViewById(android.R.id.content),
                "You are not a creator"
            )
        }
    }

    private val requestSinglePermissionLauncher2 = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) launchMediaPicker2()
        else Toast.makeText(requireContext(), "Permission denied", Toast.LENGTH_SHORT).show()
    }

    private fun checkGalleryPermissionAndPick2() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            launchMediaPicker2()
        } else {
            val permission = Manifest.permission.READ_EXTERNAL_STORAGE
            if (ContextCompat.checkSelfPermission(
                    requireContext(),
                    permission
                ) == PackageManager.PERMISSION_GRANTED
            ) {
                launchMediaPicker2()
            } else {
                requestSinglePermissionLauncher2.launch(permission)
            }
        }
    }


    private fun launchMediaPicker2() {
        //pickMedia.launch("*/*")
        mediaPickerLauncher2.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
        )
    }

    private val pickMedia =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            uri?.let { openPreview(it) }
        }

    private val previewResultLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val data = result.data
                val savedUriString = data?.getStringExtra(EXTRA_CROPPED_URI) ?: data?.getStringExtra("uri")
                val mediaType = data?.getStringExtra("type")
                val headline = data?.getStringExtra("headline_caption") ?: ""
                val coverPath = data?.getStringExtra("cover_path") ?: ""
                val coverUri = data?.getStringExtra("cover_uri") ?: ""
                if (coverPath.isNotEmpty()) {
                    RTVariable.COVER_PHOTO_PATH = coverPath
                }
                if (coverUri.isNotEmpty()) {
                    RTVariable.COVER_PHOTO_URI = coverUri
                }
                if (headline.isNotEmpty()) {
                    RTVariable.HEADLINE_CAPTION = headline
                }
                if (startExportedUpload(selectedBottomSheetType)) return@registerForActivityResult
                val contentUri = Uri.parse(savedUriString)

                val file = getCacheFileFromContentUri(contentUri)
                if (file != null && file.exists()) {
                    val typeCode = if (mediaType == "video") "V" else "I"
                    uploadImage(file, typeCode)

                    // Optional: delete after successful upload
                    // file.delete()
                } else {
                    // handle error
                }
            }
        }

    private fun getCacheFileFromContentUri(contentUri: Uri): File? {
        return try {
            val cursor = requireContext().contentResolver.query(contentUri, null, null, null, null)
            cursor?.use {
                if (it.moveToFirst()) {
                    val dataColumn = it.getColumnIndex(MediaStore.MediaColumns.DATA)
                    if (dataColumn != -1) {
                        val filePath = it.getString(dataColumn)
                        return File(filePath)
                    }
                }
            }
            val cacheDir = requireContext().cacheDir
            // Fallback: copy to a temporary file (if DATA column not available)
            val tempFile = File(
                cacheDir,
                // Extension from the MIME type: content URIs end in a number, and a
                // video named "temp_x.1000045" was uploaded as an image.
                "temp_${System.currentTimeMillis()}.${
                    com.app.hihlo.utils.MultipartUtils.extensionFor(requireContext(), contentUri)
                }"
            )
            requireContext().contentResolver.openInputStream(contentUri)?.use { input ->
                tempFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            tempFile
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun copyToHiHloFolder(uri: Uri, folderType: String, extension: String): File {
        val dir = File(
            Environment.getExternalStoragePublicDirectory(folderType),
            "HiHlo"
        )
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, "file_${System.currentTimeMillis()}.$extension")
        requireContext().contentResolver.openInputStream(uri)?.use { input ->
            file.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        return file
    }

    private fun openPreview(uri: Uri) {
        val type = requireContext().contentResolver.getType(uri) ?: ""
        val isVideo = type.startsWith("video")
        val intent = Intent(requireActivity(), ImageVideoConverter::class.java).apply {
            putExtra("uri", uri.toString())
            putExtra("isVideo", isVideo)
            putExtra(ImageVideoConverter.EXTRA_BACKGROUND_CONVERT, true)
        }
        previewResultLauncher.launch(intent)
    }

    private val mediaPickerLauncher2 = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
//            val mimeType = requireContext().contentResolver.getType(uri)
//            if (mimeType?.startsWith("video") == true) {
//                val durationInMillis = getVideoDuration(requireContext(), uri)
//                val durationInSeconds = durationInMillis / 1000
//
//                UserPreference.seletedUri = Uri.EMPTY
//                val intent = Intent(requireActivity(), TrimVideoActivity::class.java)
//                intent.putExtra("videoUrl",uri.toString())
//                intent.putExtra("from","home")
//                startActivityForResult(intent, REQUEST_CODE_CROP_VIDEO)
//            } else {
//                openCropActivity2(uri)
//            }
            openPreview(uri)
        } else {
            Toast.makeText(requireContext(), "No media selected", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openCropActivity2(imageUri: Uri) {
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

    private fun getVideoDuration(context: Context, uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val time = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            time?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            0L
        } finally {
            retriever.release()
        }
    }

    fun initializeS3Client(accessKey: String, secretKey: String): AmazonS3Client {
        val credentials = BasicAWSCredentials(accessKey, secretKey)
        val clientConfig = com.amazonaws.ClientConfiguration()
        clientConfig.connectionTimeout = 120000 // 120 sec
        clientConfig.socketTimeout = 120000 // 120 sec
        clientConfig.maxErrorRetry = 5 // Retry in case of network issues
        return AmazonS3Client(credentials)
    }

    /*fun uploadImageToS3(
        context: Context,
        file: File,
        bucketName: String,
        objectKey: String,
        accessKey: String,
        secretKey: String,
        assetType: String,
        uploadType: String = selectedBottomSheetType,
        thumbnailUrl: String? = null
    ) {
        // Initialize S3 client
        val s3Client = initializeS3Client(accessKey, secretKey)
        val transferUtility = TransferUtility.builder()
            .context(context)
            .s3Client(s3Client)
            .build()
        com.amazonaws.mobileconnectors.s3.transferutility.TransferNetworkLossHandler.getInstance(
            context
        )
        val uploadObserver = transferUtility.upload(bucketName, objectKey, file)
        ProcessDialog.showDialog(requireContext(), true)
        uploadObserver.setTransferListener(object : TransferListener {
            override fun onStateChanged(id: Int, state: TransferState) {
                if (state == TransferState.COMPLETED) {
                    ProcessDialog.dismissDialog(true)
                    val urlCdn = Preferences.getCustomModelPreference<LoginResponse>(
                        requireContext(),
                        LOGIN_DATA
                    )?.payload?.AWS_CDN_URL?.trim()?.trimEnd('/')
                    val mediaUrl = if (!urlCdn.isNullOrEmpty()) {
                        if (urlCdn.startsWith("http://") || urlCdn.startsWith("https://")) "$urlCdn/$objectKey" else "https://$urlCdn/$objectKey"
                    } else if (bucketName.isNotEmpty()) {
                        "https://${bucketName}.s3.amazonaws.com/$objectKey"
                    } else {
                        "https://s3.amazonaws.com/$objectKey"
                    }
                    val caption = RTVariable.HEADLINE_CAPTION
                    RTVariable.HEADLINE_CAPTION = ""
                    val authToken = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        requireContext(),
                        LOGIN_DATA
                    )?.payload?.authToken

                    when (uploadType) {
                        "reel" -> uploadReel(listOf(file), caption)
                        "post" -> {
                            //uploadPost()//implement here if you need
                        }
                        else -> {
                            uploadStory(listOf(file), caption)
                        }
                    }
                } else if (state == TransferState.FAILED) {
                    ProcessDialog.dismissDialog(true)
                }
            }

            override fun onProgressChanged(id: Int, bytesCurrent: Long, bytesTotal: Long) {
                val percentDone = (bytesCurrent.toFloat() / bytesTotal.toFloat() * 100).toInt()
            }

            override fun onError(id: Int, ex: Exception) {
                ProcessDialog.dismissDialog(true)
                ex.printStackTrace()
            }
        })
    }*/

    /**
     * Uploads from the profile screen through [BackgroundUploadManager], the
     * same way as Home: the file goes once to the multipart API, in the
     * background, with a progress notification, retries on network drops and
     * a visible error. It used to upload to S3/Bunny first (that URL was not
     * used), stop with only a toast if that failed, and log API errors silently.
     */
    private fun uploadImage(imageFile: File, assetType: String, uploadType: String = selectedBottomSheetType) {
        val caption = RTVariable.HEADLINE_CAPTION
        RTVariable.HEADLINE_CAPTION = ""
        val authToken = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
            requireContext(), LOGIN_DATA
        )?.payload?.authToken

        // Video: user-picked cover, else a frame. Image: thumbnail for reel / post.
        val needsImageThumb = assetType == "I" && (uploadType == "reel" || uploadType == "post")
        var thumbnail = File("")
        if (assetType == "V" || needsImageThumb) {
            val coverFile = if (assetType == "I") {
                ImageThumbnailUtils.createImageThumbnail(requireContext(), imageFile)
            } else {
                val coverPath = RTVariable.COVER_PHOTO_PATH
                if (coverPath.isNotEmpty() && File(coverPath).exists()) {
                    File(coverPath)
                } else {
                    MediaUtils.extractVideoThumbnail(requireContext(), imageFile)
                }
            }
            if (coverFile != null && coverFile.exists()) {
                RTVariable.COVER_PHOTO_PATH = ""
                com.app.hihlo.utils.CoverPhotoCache.saveCover(
                    requireContext(), imageFile.absolutePath, null, coverFile.absolutePath
                )
                thumbnail = coverFile
            }
        }

        val files = listOf(imageFile)
        // The editor knows it is a video; the file name may not say so.
        val mediaType = if (assetType == "V") "V" else MultipartUtils.resolveAssetType(files)
        val postHeightSize = UserPreference.selectedCropRatio
        val preview = BackgroundUploadManager.Preview(imageFile.absolutePath, MultipartUtils.isVideo(imageFile))
        BackgroundUploadManager.start(requireContext(), uploadType, preview) { onProgress ->
            val repo = com.app.hihlo.network_call.repository.ApiRepository()
            when (uploadType) {
                "reel" -> {
                    val r = repo.addReelApiMultiPart(authToken, mediaType, caption, thumbnail, files, onProgress)
                    BackgroundUploadManager.Outcome(r.status == 1 && r.code == 200, r.message)
                }
                "post" -> {
                    val r = repo.addPostApiMultiPart(
                        authToken, mediaType, caption, postHeightSize, thumbnail, files, onProgress
                    )
                    BackgroundUploadManager.Outcome(r.status == 1 && r.code == 200, r.message)
                }
                else -> {
                    val r = repo.addStoryApiMultiPart(authToken, mediaType, caption, files, onProgress)
                    BackgroundUploadManager.Outcome(r.status == 1 && r.code == 200, r.message)
                }
            }
        }
        // Instagram: after Share you land on Home, where the progress ring
        // shows on your profile picture (tap it for the uploading page).
        (activity as? HomeActivity)?.popBackToHome()
    }

    /**
     * An edited video handed over by the editor: render + upload it in the
     * background and go to Home (Instagram), instead of converting on screen.
     */
    private fun startExportedUpload(uploadType: String): Boolean {
        val spec = BackgroundUploadManager.takePendingExport() ?: return false
        com.app.hihlo.upload.ExportedVideoUpload.start(requireContext(), spec, uploadType)
        (activity as? HomeActivity)?.popBackToHome()
        return true
    }

    /** Refreshes this profile when a background upload finishes. */
    private fun observeBackgroundUploads() {
        BackgroundUploadManager.finishedEvents.observe(viewLifecycleOwner) { event ->
            val finished = event.contentIfNotHandled ?: return@observe
            if (!finished.success || isMyProfile == "0") return@observe
            if (finished.uploadType == "status") {
                RTVariable.IS_STORY_UPDATED_FROM_PROFILE = true
                return@observe
            }
            forceMyProfileMediaRefresh = true
            viewModel.hitProfileDataApi(
                "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                    requireContext(),
                    LOGIN_DATA
                )?.payload?.authToken, "1", "14"
            )
        }
    }
    private fun uploadStory(mediaFiles: List<File>, caption: String) {
        val authToken = "Bearer " + Preferences
            .getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)
            ?.payload?.authToken
        val assetType = MultipartUtils.resolveAssetType(mediaFiles)
        viewModel2.hitAddStoryDataApiMultiPart(
            token = authToken,
            assetType = assetType,
            caption = caption,
            mediaFiles = mediaFiles
        )

    }
    private fun uploadReel(mediaFiles: List<File>, caption: String, thumbnail: File, knownType: String? = null) {
        val authToken = "Bearer " + Preferences
            .getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)
            ?.payload?.authToken
        // The editor knows it is a video; the file name may not say so.
        val assetType = if (knownType == "V") "V" else MultipartUtils.resolveAssetType(mediaFiles)
        addReelViewModel.hitAddReelApiMultipart(
            token = authToken,
            assetType = assetType,
            caption = caption,
            thumbnail=thumbnail,
            mediaFiles = mediaFiles
        )

    }
    private fun uploadPost(mediaFiles: List<File>, caption: String, thumbnail: File, knownType: String? = null) {
        val authToken = "Bearer " + Preferences
            .getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)
            ?.payload?.authToken


        // The editor knows it is a video; the file name may not say so.
        val assetType = if (knownType == "V") "V" else MultipartUtils.resolveAssetType(mediaFiles)

        addReelViewModel.hitAddPostApiMultipart(
            token = authToken,
            assetType = assetType,
            caption = caption,
            postHeightSize = UserPreference.selectedCropRatio,
            thumbnailUrl= thumbnail,
            mediaFiles = mediaFiles
        )
    }
    private fun checkGalleryPermissionAndPick(mediaType: String) {
        selectedMediaType = mediaType

        // Clear any previous limited access selections for Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clearPhotoPickerSelections()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Request only the permission we actually need
            val requiredPermissions = when (mediaType) {
                "I" -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
                "V" -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO)
                else -> arrayOf(
                    Manifest.permission.READ_MEDIA_IMAGES,
                    Manifest.permission.READ_MEDIA_VIDEO
                )
            }
            requestMultiplePermissionsLauncher.launch(requiredPermissions)
        } else {
            val permission = Manifest.permission.READ_EXTERNAL_STORAGE
            if (ContextCompat.checkSelfPermission(
                    requireContext(),
                    permission
                ) == PackageManager.PERMISSION_GRANTED
            ) {
                launchMediaPicker()
            } else {
                requestSinglePermissionLauncher.launch(permission)
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun clearPhotoPickerSelections() {
        try {
            // This clears the previous selections in the photo picker
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                // For Android 14+, you can use MediaStore.clearUserSelection() if available
                // MediaStore.clearUserSelection(requireContext().contentResolver)
            }
            // For Android 13, there's no direct API to clear selections
            // The picker will still show previous selections
        } catch (e: Exception) {
            Log.e("PhotoPicker", "Could not clear selections", e)
        }
    }

    private fun launchMediaPicker() {
        val mediaType = when (selectedMediaType) {
            "I" -> ActivityResultContracts.PickVisualMedia.ImageOnly
            "V" -> ActivityResultContracts.PickVisualMedia.VideoOnly
            else -> ActivityResultContracts.PickVisualMedia.ImageAndVideo
        }

        // Configure picker to allow only single selection
        val request = PickVisualMediaRequest.Builder()
            .setMediaType(mediaType)
            .build()

        mediaPickerLauncher.launch(request)
    }

    private val requestMultiplePermissionsLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissions ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val hasImagePermission = permissions[Manifest.permission.READ_MEDIA_IMAGES] ?: false
                val hasVideoPermission = permissions[Manifest.permission.READ_MEDIA_VIDEO] ?: false

                // For Android 13+, if any permission was requested but denied,
                // it might still be limited access which works with media picker
                val wasImageRequested =
                    permissions.containsKey(Manifest.permission.READ_MEDIA_IMAGES)
                val wasVideoRequested =
                    permissions.containsKey(Manifest.permission.READ_MEDIA_VIDEO)

                val canProceed = when (selectedMediaType) {
                    "I" -> hasImagePermission || wasImageRequested
                    "V" -> hasVideoPermission || wasVideoRequested
                    else -> hasImagePermission || hasVideoPermission || wasImageRequested || wasVideoRequested
                }

                if (canProceed) {
                    launchMediaPicker()
                } else {
                    Toast.makeText(
                        requireContext(),
                        "Required permissions not granted",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } else {
                val granted = permissions.values.all { it }
                if (granted) launchMediaPicker()
                else Toast.makeText(requireContext(), "Permissions denied", Toast.LENGTH_SHORT)
                    .show()
            }
        }
    private val mediaPickerLauncher =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) {
                val mimeType = requireContext().contentResolver.getType(uri)
                UserPreference.selectedMediaType = selectedMediaType
                if (::bottomSheetFragment.isInitialized) {
                    bottomSheetFragment.dismiss()
                }
                if (mimeType?.startsWith("video") == true) {
//                UserPreference.seletedUri = uri
                    if (uri != null) {
                        val mimeType = requireContext().contentResolver.getType(uri)
                        Log.e("TAG", "mimeType $mimeType")
                        if (mimeType?.startsWith("video") == true) {
                            UserPreference.seletedUri = Uri.EMPTY
                            val intent = Intent(requireActivity(), TrimVideoActivity::class.java)
                            intent.putExtra("videoUrl", uri.toString())
                            startActivityForResult(intent, REQUEST_CODE_CROP_VIDEO)
                        }
                    } else {
                        Toast.makeText(requireContext(), "No media selected", Toast.LENGTH_SHORT)
                            .show()
                    }
                } else {
                    openCropActivity(uri)
                }
            } else {
                Toast.makeText(requireContext(), "No media selected", Toast.LENGTH_SHORT).show()
            }
        }

    private fun openCropActivity(imageUri: Uri) {
        val options = UCrop.Options().apply {
            setFreeStyleCropEnabled(false)
            setAspectRatioOptions(
                0,
                AspectRatio("1:1", 1f, 1f)
            )
        }

        val destinationUri = Uri.fromFile(
            File(requireActivity().cacheDir, "cropped_${System.currentTimeMillis()}.jpg")
        )

        UCrop.of(imageUri, destinationUri)
            .withOptions(options)
            .start(requireContext(), this)
    }


    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (RTVariable.SELECT_OPTION) {
            RTVariable.SELECT_OPTION = false
            if (resultCode == RESULT_OK) {
                when (requestCode) {
                    REQUEST_CODE_CROP_VIDEO -> {
                        val file = File(UserPreference.seletedUri.path)
                        uploadImage(file, "V")
                    }

                    UCrop.REQUEST_CROP -> {
                        val resultUri = UCrop.getOutput(data!!)
                        Log.i("TAG", "onActivityResult: " + resultUri)
                        val file = MediaUtils.uriToFile(resultUri ?: Uri.EMPTY, requireActivity())
                        uploadImage(file, "I")
                    }
                }
            } else {
                Log.w("HomeFragment", " cropping was cancelled or failed with code: $resultCode")
            }
        } else {
            if (resultCode == RESULT_OK) {
                if (requestCode == REQUEST_CODE_CROP_VIDEO) {
                    UserPreference.selectedMediaToUpload = selectedBottomSheetType
                    findNavController().navigate(R.id.action_profileFragment_to_addReelFragment)

                } else if (requestCode == UCrop.REQUEST_CROP) {
                    val resultUri = UCrop.getOutput(data!!)
                    if (resultUri != null) {
                        // get cropped image info
                        val extras = data.extras
                        val width = extras?.getInt(UCrop.EXTRA_OUTPUT_IMAGE_WIDTH, -1) ?: -1
                        val height = extras?.getInt(UCrop.EXTRA_OUTPUT_IMAGE_HEIGHT, -1) ?: -1

                        var selectedRatio = 0 // default (unknown)

                        if (width > 0 && height > 0) {
                            val ratio = width.toFloat() / height.toFloat()

                            selectedRatio = when {
                                isCloseTo(ratio, 1f) -> 2   // 1:1
                                isCloseTo(ratio, 9f / 16f) -> 1   // 9:16
                                isCloseTo(ratio, 16f / 9f) -> 3   // 16:9
                                else -> 0 // unknown
                            }
                        }

                        Log.d("ProfileFragment", "Cropped ratio int: $selectedRatio")

                        UserPreference.seletedUri = resultUri
                        UserPreference.selectedMediaToUpload = selectedBottomSheetType
                        UserPreference.selectedCropRatio = selectedRatio
                        Log.i("TAG", "postratio: ${UserPreference.selectedCropRatio}")

                        findNavController().navigate(R.id.action_profileFragment_to_addReelFragment)
                    }
                }
            } else {
                Log.w("ProfileFragment", "cropping was cancelled or failed with code: $resultCode")
            }
        }
    }

    private fun isCloseTo(value: Float, target: Float, tolerance: Float = 0.05f): Boolean {
        return kotlin.math.abs(value - target) <= tolerance
    }

    private val requestSinglePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) launchMediaPicker()
        else Toast.makeText(requireContext(), "Permission denied", Toast.LENGTH_SHORT).show()
    }

    /* private val requestMultiplePermissionsLauncher = registerForActivityResult(
         ActivityResultContracts.RequestMultiplePermissions()
     ) { permissions ->
         val granted = permissions.values.all { it }
         if (granted) launchMediaPicker()
         else Toast.makeText(requireContext(), "Permissions denied", Toast.LENGTH_SHORT).show()
             }*/


    /**
     * Tab tap (Ajay 2026-12-16, no fluctuation): slide only to the next tab. A tab two or
     * three away opens straight away; sliding there flashed the pages in between (e.g. Posts
     * to Reposts showed the Clips grid for a moment).
     */
    private fun goToProfileTab(target: Int) {
        val pager = binding.viewPager
        val current = pager.currentItem
        if (current == target) return
        pager.setCurrentItem(target, Math.abs(target - current) == 1)
    }

    /** Shows the tab the Settings drawer asked for (own profile only), once the pager is ready. */
    private fun applyPendingProfileTab() {
        val tab = UserPreference.pendingProfileTab
        if (tab < 0 || isMyProfile == "0" || !::profileMediaViewPager.isInitialized) return
        binding.viewPager.post {
            if (!isAdded || !::profileMediaViewPager.isInitialized) return@post
            val target = tab.coerceIn(0, (profileMediaViewPager.itemCount - 1).coerceAtLeast(0))
            UserPreference.pendingProfileTab = -1
            binding.viewPager.setCurrentItem(target, false)
            updateTabIndicators(target)
        }
    }

    private fun updateTabIndicators(position: Int) {
        selectedMediaTab = position
        // Reposts = page 2 (Ajay 2026-12-14), Saved = page 3 (own profile, Ajay 2026-12-09).
        binding.repostIndicator.visibility = if (position == 2) View.VISIBLE else View.INVISIBLE
        binding.savedIndicator.visibility = if (position == 3) View.VISIBLE else View.INVISIBLE
        binding.savedTab.alpha = if (position == 3) 1f else 0.6f
        // Ajay 2026-12-18: like Posts / Clips, the selected Reposts / Saved icon turns the
        // theme magenta (#B90A66); Saved is also filled. Unselected = white outline.
        binding.repostTab.setImageResource(
            if (position == 2) R.drawable.ic_profile_tab_repost_selected else R.drawable.ic_profile_tab_repost
        )
        binding.savedTab.setImageResource(
            if (position == 3) R.drawable.ic_profile_tab_saved_selected else R.drawable.ic_profile_tab_saved
        )
        when (position) {
            0 -> {
                binding.openReel.setImageResource(R.drawable.reel_icon_unselected)
                binding.gallery.setImageResource(R.drawable.profile_gallery_icon_selected)
                binding.reelIndicator.visibility = View.INVISIBLE
                binding.galleryIndicator.visibility = View.VISIBLE
            }

            1 -> {
                binding.openReel.setImageResource(R.drawable.profile_reel_icon_selected)
                binding.gallery.setImageResource(R.drawable.profile_gallery_icon)
                binding.reelIndicator.visibility = View.VISIBLE
                binding.galleryIndicator.visibility = View.INVISIBLE
            }

            2, 3 -> {
                binding.openReel.setImageResource(R.drawable.reel_icon_unselected)
                binding.gallery.setImageResource(R.drawable.profile_gallery_icon)
                binding.reelIndicator.visibility = View.INVISIBLE
                binding.galleryIndicator.visibility = View.INVISIBLE
            }
        }
    }

    private fun viewPagerCallback() {
        pageChangeCallback?.let { binding.viewPager.unregisterOnPageChangeCallback(it) }
        val callback = object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                super.onPageSelected(position)
                updateTabIndicators(position)
                updatePagerHeight()
            }

            override fun onPageScrollStateChanged(state: Int) {
                if (state == ViewPager2.SCROLL_STATE_IDLE) updatePagerHeight()
            }
        }
        pageChangeCallback = callback
        binding.viewPager.registerOnPageChangeCallback(callback)
        // One scroll for the whole profile (Ajay 2026-12-10): the pager's own list must not
        // take part in vertical nested scrolling either.
        (binding.viewPager.getChildAt(0) as? androidx.recyclerview.widget.RecyclerView)?.apply {
            isNestedScrollingEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        // Home-feed swipe feel for Posts / Clips (Ajay): a slightly crooked swipe still switches.
        com.app.hihlo.utils.SwipePager.attach(binding.viewPager)
    }

    /**
     * Pager height = the CURRENT tab's grid (Ajay, 2026-12-09). The pager is wrap_content
     * inside the page's scroll view, and it kept the height of the last page it measured.
     * Ajay 2026-12-10: the grids must never scroll on their own (inner + outer scroll fought,
     * and the Saved grid scrolled inside itself while the profile stood still). The grids are
     * now locked ([lockProfileGrid]) and the pager is always as tall as ALL rows of the current
     * tab, so the one outer scroll moves the whole profile on every tab. Height = the larger of
     * the measured grid and rows x tile height, never less than ~half the screen.
     */
    fun updatePagerHeight() {
        val b = _binding ?: return
        b.viewPager.post {
            val bb = _binding ?: return@post
            val pager = bb.viewPager
            val w = pager.width.takeIf { it > 0 } ?: return@post
            val pageFragment = childFragmentManager.findFragmentByTag("f${pager.currentItem}")
            val page = pageFragment?.view ?: return@post
            // Reposts / Saved tab = the Settings page inside the profile (Ajay 2026-12-17):
            // the pager takes that page's whole height (chips + every card).
            (pageFragment as? com.app.hihlo.ui.profile.saved.SavedFragment)?.let { tab ->
                val h = maxOf((resources.displayMetrics.heightPixels * 0.45f).toInt(), tab.contentHeight(w))
                if (pager.layoutParams.height != h) pager.layoutParams = pager.layoutParams.apply { height = h }
                return@post
            }
            val rv = page.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.showMediaRecycler)
            var h = (resources.displayMetrics.heightPixels * 0.45f).toInt()
            val count = rv?.adapter?.itemCount ?: 0
            if (rv != null && count > 0) {
                rv.measure(
                    View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                )
                val density = resources.displayMetrics.uiDensity
                val tall = (rv.adapter as? com.app.hihlo.ui.profile.adapter.AdapterProfileMedia)?.tallTiles == true
                val cell = ((w - rv.paddingLeft - rv.paddingRight) / 3f - density)
                val tile = (if (tall) cell * 16f / 9f else cell * 4f / 3f) + density // + 0.5dp margins
                val rows = (count + 2) / 3
                val byRows = (rows * tile).toInt() + rv.paddingTop + rv.paddingBottom + (2 * density).toInt()
                h = maxOf(h, rv.measuredHeight, byRows)
            }
            if (pager.layoutParams.height != h) {
                pager.layoutParams = pager.layoutParams.apply { height = h }
            }
        }
    }

    private fun setShowProfileDetailsRecycler() {
    }

    override fun getLayoutId(): Int {
        return R.layout.fragment_profile
    }

    private fun showRoundProfilePictureDialog(imageUrl: String?) {
        if (imageUrl.isNullOrBlank()) return
        val ctx = context ?: return
        val dialog = android.app.Dialog(ctx, android.R.style.Theme_Translucent_NoTitleBar)
        dialog.setContentView(R.layout.dialog_round_dp_preview)

        dialog.window?.let { window ->
            window.setLayout(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT
            )
            window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        }

        val ivRoundDp = dialog.findViewById<androidx.appcompat.widget.AppCompatImageView>(R.id.ivRoundDp)
        val dialogRoot = dialog.findViewById<android.view.View>(R.id.dialogRoot)
        val cardRoundDp = dialog.findViewById<com.google.android.material.card.MaterialCardView>(R.id.cardRoundDp)

        cardRoundDp?.scaleX = 0.85f
        cardRoundDp?.scaleY = 0.85f
        cardRoundDp?.alpha = 0f
        cardRoundDp?.animate()
            ?.scaleX(1f)
            ?.scaleY(1f)
            ?.alpha(1f)
            ?.setDuration(220)
            ?.setInterpolator(android.view.animation.DecelerateInterpolator())
            ?.start()

        Glide.with(ctx)
            .load(imageUrl)
            .placeholder(R.drawable.profile_placeholder)
            .error(R.drawable.profile_placeholder)
            .into(ivRoundDp)

        dialogRoot?.setOnClickListener {
            dialog.dismiss()
        }
        cardRoundDp?.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun onClick() {
        binding.profileImage.setOnClickListener {
            val imgUrl = userDetails.profile_image ?: userDetails.profileImage
            showRoundProfilePictureDialog(imgUrl)
        }
        binding.shareButton.setOnClickListener {
            shareApp()
        }
        // Social links
        binding.addSocialLinkBtn.setOnClickListener {
            if (isOwnLinks) openSocialLinksSheet() else UserLinks.open(requireContext(), userLinks)
        }
        binding.userLinksBtn.setOnClickListener { UserLinks.open(requireContext(), userLinks) }
        binding.coverCameraButton.setOnClickListener { openCoverGallery() }
        // Tap the (small) cover to see it in its uploaded size: handled by coverTouchHook
        // (HomeActivity.pageTouchHook), see onCoverPageTouch for why a click listener failed.
        // Show the stored cover (or blank) right away, never a logo flash.
        applyCover()
        // Reposts: page 2 (Ajay 2026-12-14). Saved: page 3 (own profile only). On your own
        // profile both tabs ARE the Settings Reposts / Saved page (Ajay 2026-12-17), so a tap
        // just shows the tab (the PR 219 jump to the separate page is gone).
        binding.repostTab.setOnClickListener {
            if ((binding.viewPager.adapter?.itemCount ?: 0) > 2) goToProfileTab(2)
        }
        binding.savedTab.setOnClickListener {
            if ((binding.viewPager.adapter?.itemCount ?: 0) > 3) goToProfileTab(3)
        }

        binding.walletButton.setOnClickListener {
            val intent = Intent(requireActivity(), RechargeCoinsActivity::class.java)
            startActivity(intent)
            // findNavController().navigate(R.id.walletHistoryFragment)
        }
        binding.backButton.setOnClickListener {
            // Always try to pop the back stack first — works from any source
            // (search, home feed, chat, reels, story, etc.).
            // Only fall back to home tab if there's nothing to pop to.
            val popped = findNavController().popBackStack()
            if (!popped) {
                (requireActivity() as HomeActivity).selectBottomNavTab(R.id.home)
            }
        }
        binding.sideOptions.setOnClickListener {
            if (isMyProfile == "1") {
                val homeActivity = activity as? HomeActivity
                if (homeActivity != null) {
                    homeActivity.openSettingsDrawer(gravity = androidx.core.view.GravityCompat.END)
                } else {
                    val bundle = Bundle()
                    bundle.putParcelable("userDetail", userDetails)
                    findNavController().navigate(R.id.profileSettingFragment, bundle)
                }
            } else {
                openSideOptionsPopup(binding.sideOptions)
            }
        }
        binding.editProfileButton.setOnClickListener {
            val bundle = Bundle()
            bundle.putParcelable("userDetail", userDetails)
            Log.e("TAG", "onClick: $userDetails")
            (requireActivity() as? HomeActivity)?.setOnlineStatusVisibility(true)
            findNavController().navigate(R.id.editProfileNewFragment, bundle)
        }
        binding.messageUserButton.setOnClickListener {
            val bundle = Bundle()
            userDetails.profileImage = userDetails.profile_image
            bundle.putParcelable("userDetail", userDetails)
            Log.e("TAG", "onClick: $userDetails")
            (requireActivity() as? HomeActivity)?.setOnlineStatusVisibility(true)
            findNavController().navigate(R.id.action_profileFragment_to_chatFragment, bundle)
        }


    }

    private fun shareApp() {
        val appLink =
            "https://play.google.com/store/apps/details?id=${requireContext().packageName}"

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

    private fun openSideOptionsPopup(anchorView: View? = null) {
        // Same Instagram-style sheet as the Home feed, without "About this account"
        // (we are already on this person's profile). Block / Report ask first.
        com.app.hihlo.utils.FeedUserOptionsSheet.show(
            context = requireContext(),
            name = userDetails.name,
            handle = userDetails.username,
            profileImage = userDetails.profile_image ?: userDetails.profileImage,
            onAboutAccount = null,
            onBlockConfirmed = { openBlockFlagSheet("block", "BlockBottomSheet") },
            onReportConfirmed = { openBlockFlagSheet("flag", "FlagBottomSheet") },
            onClosed = {}
        )
    }

    /** Reason list + API call for Block ("block") or Report ("flag"). */
    private fun openBlockFlagSheet(screen: String, tag: String) {
        val bottomSheetFragment = BlockFlagBottomSheet()
        bottomSheetFragment.arguments = Bundle().apply {
            putString("screen", screen)
            putString("userId", userId)
        }
        bottomSheetFragment.onBlockSuccessful = {
            bottomSheetFragment.dismiss()
            findNavController().popBackStack()
        }
        bottomSheetFragment.show(requireActivity().supportFragmentManager, tag)
    }

    // ─── Social Links ──────────────────────────────────────────────────────

    private fun getEffectiveUserId(): String {
        val myUserId = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId?.toString() ?: ""
        return if (isMyProfile == "1" || userId.isEmpty()) myUserId else userId
    }

    private var socialCarouselAdapter: SocialCarouselAdapter? = null
    private var isOwnLinks = true
    /** Links of the other person whose profile is open. */
    private var userLinks: List<ProfileLinkItem> = emptyList()

    private fun refreshSocialLinks() {
        val ctx = context ?: return
        val effectiveId = getEffectiveUserId()
        val myUserId = Preferences.getCustomModelPreference<LoginResponse>(ctx, LOGIN_DATA)?.payload?.userId?.toString() ?: ""
        val isOwn = isMyProfile == "1" || (effectiveId.isNotEmpty() && effectiveId == myUserId)
        isOwnLinks = isOwn
        binding.userLinksBtn.isVisible = false

        if (!isOwn) {
            // Ajay (2026-12-26): icons of the links; without any the plain Link button stays.
            userLinks = UserLinks.of(ctx, effectiveId, userDetails.links)
            UserLinks.showIcons(binding.userLinkIcons, binding.userLinksMore, userLinks)
            binding.socialLinksContainerLayout.isVisible = true
            binding.socialIconsRecycler.isVisible = false
            binding.addSocialLinkBtn.isVisible = userLinks.isEmpty()
            binding.userLinksBtn.isVisible = userLinks.isNotEmpty()
            binding.editSocialLinksBtn.setImageResource(R.drawable.ic_social_link)
            binding.addSocialLinkText.text = "Link"
            return
        }
        val links = SocialLinkPrefs.loadLinks(ctx, effectiveId)
        if (links.isEmpty()) {
            binding.socialLinksContainerLayout.isVisible = true
            binding.socialIconsRecycler.isVisible = false
            binding.addSocialLinkBtn.isVisible = true
            binding.editSocialLinksBtn.setImageResource(R.drawable.ic_plus_white)
            binding.addSocialLinkText.text = "Link"
        } else {
            binding.socialLinksContainerLayout.isVisible = true
            binding.socialIconsRecycler.isVisible = true
            binding.addSocialLinkBtn.isVisible = isOwn
            binding.editSocialLinksBtn.setImageResource(R.drawable.ic_social_link)
            binding.addSocialLinkText.text = "Edit"
            setupSocialCarousel(links)
        }
    }

    private fun setupSocialCarousel(links: List<ProfileLinkItem>) {
        val ctx = context ?: return
        val recycler = binding.socialIconsRecycler

        if (socialCarouselAdapter == null) {
            socialCarouselAdapter = SocialCarouselAdapter(ctx, links) { item ->
                try {
                    val u = if (!item.url.startsWith("http://") && !item.url.startsWith("https://")) "https://${item.url}" else item.url
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(u))
                    startActivity(intent)
                } catch (e: Exception) {
                    Toast.makeText(ctx, "Cannot open link", Toast.LENGTH_SHORT).show()
                }
            }
            val layoutManager = LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false)
            recycler.layoutManager = layoutManager
            recycler.adapter = socialCarouselAdapter

            val snapHelper = LinearSnapHelper()
            snapHelper.attachToRecyclerView(recycler)

            recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    super.onScrolled(recyclerView, dx, dy)
                    applyCarouselScaleEffect(recyclerView)
                }
            })
        } else {
            socialCarouselAdapter?.updateList(links)
        }

        recycler.post {
            applyCarouselScaleEffect(recycler)
        }
    }

    private fun applyCarouselScaleEffect(recyclerView: RecyclerView) {
        val width = recyclerView.width
        if (width <= 0) return
        val centerX = width / 2f
        val maxDist = width / 2f

        for (i in 0 until recyclerView.childCount) {
            val child = recyclerView.getChildAt(i) ?: continue
            val childCenter = (child.left + child.right) / 2f
            val dist = kotlin.math.abs(centerX - childCenter)
            val factor = 1f - (dist / maxDist).coerceIn(0f, 1f)

            // Scaled dynamically: active/centered icon gets larger (1.18x), neighboring icons scale down (0.85x)
            val scale = 0.85f + 0.33f * factor
            val alpha = 0.70f + 0.30f * factor

            child.scaleX = scale
            child.scaleY = scale
            child.alpha = alpha
            child.pivotX = child.width / 2f
            child.pivotY = child.height / 2f
        }
    }

    private fun openSocialLinksSheet() {
        if (!isAdded || _binding == null) return
        childFragmentManager.setFragmentResultListener(ProfileLinksSheet.CHANGED, viewLifecycleOwner) { _, _ ->
            if (_binding != null) refreshSocialLinks()
        }
        val navBar = androidx.core.view.ViewCompat.getRootWindowInsets(binding.root)
            ?.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        ProfileLinksSheet.show(childFragmentManager, getEffectiveUserId(), requireActivity().window.decorView.height, navBar)
    }

//    override fun onDestroyView() {
//        Log.d("PROFILE_REFRESH_DEBUG", "ProfileFragment onDestroyView")
//        super.onDestroyView()
//    }

    override fun onPause() {
        // Leaving the page (post, settings, another tab): cover back to small, hook off.
        (activity as? HomeActivity)?.let { if (it.pageTouchHook === coverTouchHook) it.pageTouchHook = null }
        coverSwallowGesture = false
        collapseCover(animate = false)
        super.onPause()
    }

    override fun onDestroyView() {
        Log.d("PROFILE_REFRESH_DEBUG", "ProfileFragment onDestroyView")
        collapseCover(animate = false)
        childFragmentManager.unregisterFragmentLifecycleCallbacks(sheetNoDim)
        activity?.supportFragmentManager?.unregisterFragmentLifecycleCallbacks(sheetNoDim)

        pageChangeCallback?.let { callback ->
            binding.viewPager.unregisterOnPageChangeCallback(callback)
        }
        pageChangeCallback = null

        super.onDestroyView()
    }

}


interface PaginatingFragment {
    fun onParentScrolledToBottom()
}

/** Page grids tell the Profile pager to re-fit its height whenever their items change. */
fun pagerHeightObserver(page: Fragment) = object : androidx.recyclerview.widget.RecyclerView.AdapterDataObserver() {
    private fun fit() { (page.parentFragment as? ProfileFragment)?.updatePagerHeight() }
    override fun onChanged() = fit()
    override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = fit()
    override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = fit()
}
/**
 * Profile tab grids never scroll by themselves (Ajay 2026-12-10): only the profile page's
 * outer scroll moves, so Posts, Clips and Saved all scroll the whole profile smoothly.
 */
fun lockProfileGrid(rv: androidx.recyclerview.widget.RecyclerView) {
    rv.layoutManager = object : androidx.recyclerview.widget.GridLayoutManager(rv.context, 3) {
        override fun canScrollVertically(): Boolean = false
    }
    rv.isNestedScrollingEnabled = false
    rv.overScrollMode = View.OVER_SCROLL_NEVER
    rv.setHasFixedSize(false)
}
