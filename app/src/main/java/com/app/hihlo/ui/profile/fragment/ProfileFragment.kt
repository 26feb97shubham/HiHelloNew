package com.app.hihlo.ui.profile.fragment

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
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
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
import com.app.hihlo.ui.profile.adapter.ShowProfileDetailsAdapter
import com.app.hihlo.ui.profile.fragment.profile_view_pager.ProfilePostsFragment
import com.app.hihlo.ui.profile.view_model.GetProfileViewModel
import com.app.hihlo.ui.reels.bottom_sheet.BlockFlagBottomSheet
import com.app.hihlo.ui.trim_video.TrimVideoActivity
import com.app.hihlo.utils.ImageThumbnailUtils
import com.app.hihlo.utils.MediaUtils
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.UnfollowUserDialog
import com.app.hihlo.utils.ReusablePopup
import com.app.hihlo.utils.UserDataManager
import com.app.hihlo.utils.Utils
import com.app.hihlo.utils.applyCustomSpinner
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
        if (::profileMediaViewPager.isInitialized) {
            binding.viewPager.post {
                when (UserPreference.selectedMediaToUpload) {
                    "post" -> {
                        binding.viewPager.currentItem = 0
                        updateTabIndicators(0)
                        UserPreference.selectedMediaToUpload = ""
                    }
                    "reel" -> {
                        binding.viewPager.currentItem = 1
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
                val view = v.getChildAt(v.childCount - 1)
                val diff = view.bottom - (v.height + scrollY)

                if (diff <= 300) { // Close to bottom
                    val currentFragment = getCurrentViewPagerFragment()
                    if (currentFragment is ProfilePostsFragment) {
                        currentFragment.onParentScrolledToBottom()
                    }
                }
            }
        )

    }

    fun getCurrentViewPagerFragment(): Fragment? {
        val currentItem = binding.viewPager.currentItem
        binding.viewPager.adapter as FragmentStateAdapter
        "f$currentItem" // Default tag format

        return childFragmentManager.findFragmentByTag("f$currentItem")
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
                creatorId = data.creator_id ?: data.user_id ?: 0,
                id = data.id ?: 0,
                likesCount = data.likesCount ?: 0,
                status = data.status ?: "",
                updatedAt = data.updated_at ?: "",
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
            findNavController().navigate(
                ProfileFragmentDirections.actionProfileFragmentToFollowersFragment(
                    screenCheck = "followers",
                    isMyProfile = if ((userId == Preferences.getCustomModelPreference<LoginResponse>(
                            requireContext(),
                            LOGIN_DATA
                        )?.payload?.userId.toString()) || userId.isEmpty()
                    ) "1" else "0",
                    userId = userId
                )
            )
        }
    }

    private fun onClickFollowing() {
        binding.following.setOnClickListener {
            findNavController().navigate(
                ProfileFragmentDirections.actionProfileFragmentToFollowersFragment(
                    screenCheck = "following",
                    isMyProfile = if ((userId == Preferences.getCustomModelPreference<LoginResponse>(
                            requireContext(),
                            LOGIN_DATA
                        )?.payload?.userId.toString()) || userId.isEmpty()
                    ) "1" else "0",
                    userId = userId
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

        restoreExistingProfileMediaViewPagerIfAvailable()

        UserDataManager.setUserInnerPostIsResume(requireContext(), false)
        if (isMyProfile == "0") {
            binding.backButton.isVisible = true
            (requireActivity() as? HomeActivity)?.apply {
                clearBottomBarPadding()
                hideNavigationView()
            }
            if (userId == Preferences.getCustomModelPreference<LoginResponse>(
                    requireContext(),
                    LOGIN_DATA
                )?.payload?.userId.toString()
            ) {
                onMyProfileOpened()
            } else {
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
            reels.text = statText(reelsCount, "Reels")
            // No icons on Followers / Following (Ajay, 2026-12-08), same as Post / Reels.
            followers.text = statText(followersCount, "Followers")
            following.text = statText(followingCount, "Following")
        }
    }

    // ───────────── Cover (profile design) ─────────────

    private var coverExpanded = false
    private var coverAnimator: android.animation.ValueAnimator? = null

    /** Tap on the cover: grow to the photo's full height, tap again: back to 150dp. */
    private fun toggleCoverExpanded() {
        val cover = binding.coverPhoto
        val small = (150 * resources.displayMetrics.density).toInt()
        val target = if (coverExpanded) {
            small
        } else {
            val d = cover.drawable
            val w = cover.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
            val full = if (d != null && d.intrinsicWidth > 0 && d.intrinsicHeight > 0) {
                w * d.intrinsicHeight / d.intrinsicWidth
            } else w
            // Same on every profile (yours or someone else's): always opens up, at least to a
            // square, never taller than most of the screen.
            full.coerceAtLeast(w).coerceAtMost((resources.displayMetrics.heightPixels * 0.8f).toInt())
        }
        coverExpanded = !coverExpanded
        setCoverHeight(target, animate = true)
    }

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

    /**
     * Camera on the cover (own profile): pick one of your photo posts as the cover.
     * The backend's cover is always one of your posts (set-cover-photo), so this lists them.
     */
    private fun openCoverPicker() {
        val ctx = requireContext()
        val photos = if (::profileMediaViewPager.isInitialized) {
            profileMediaViewPager.posts.data.filter { !it.asset_type.equals("V", true) && !it.asset_url.isNullOrBlank() }
        } else emptyList()
        if (photos.isEmpty()) {
            Toast.makeText(ctx, "Post a photo first, then you can set it as your cover", Toast.LENGTH_LONG).show()
            return
        }
        val dm = resources.displayMetrics
        fun dp(v: Int) = (v * dm.density).toInt()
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
            background = android.graphics.drawable.GradientDrawable().apply { setColor(0xFF4A4A52.toInt()); cornerRadius = dp(3).toFloat() }
        }, android.widget.LinearLayout.LayoutParams(dp(44), dp(5)).apply {
            gravity = android.view.Gravity.CENTER_HORIZONTAL; bottomMargin = dp(12)
        })
        root.addView(android.widget.TextView(ctx).apply {
            text = "Choose cover photo"
            setTextColor(android.graphics.Color.WHITE)
            textSize = 17f
            typeface = resources.getFont(R.font.manrope_semibold)
            setPadding(dp(4), 0, 0, dp(10))
        })
        val cell = (dm.widthPixels - dp(24) - dp(6)) / 3
        val grid = androidx.recyclerview.widget.RecyclerView(ctx).apply {
            layoutManager = androidx.recyclerview.widget.GridLayoutManager(ctx, 3)
            adapter = object : androidx.recyclerview.widget.RecyclerView.Adapter<androidx.recyclerview.widget.RecyclerView.ViewHolder>() {
                override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int) =
                    object : androidx.recyclerview.widget.RecyclerView.ViewHolder(
                        android.widget.ImageView(parent.context).apply {
                            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                            layoutParams = android.view.ViewGroup.MarginLayoutParams(-1, cell * 4 / 3).apply {
                                setMargins(dp(1), dp(1), dp(1), dp(1))
                            }
                            clipToOutline = true
                            background = android.graphics.drawable.GradientDrawable().apply {
                                setColor(0xFF151518.toInt()); cornerRadius = dp(4).toFloat()
                            }
                        }
                    ) {}

                override fun onBindViewHolder(holder: androidx.recyclerview.widget.RecyclerView.ViewHolder, position: Int) {
                    val post = photos[position]
                    val url = coverUrlOf(post.asset_url)
                    Glide.with(holder.itemView).load(url).centerCrop().into(holder.itemView as android.widget.ImageView)
                    holder.itemView.setOnClickListener {
                        dialog.dismiss()
                        setCoverFromPost(post, url)
                    }
                }

                override fun getItemCount() = photos.size
            }
        }
        root.addView(grid, android.widget.LinearLayout.LayoutParams(-1, (dm.heightPixels * 0.55f).toInt()))
        dialog.setContentView(root)
        (root.parent as? View)?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        dialog.show()
        // No dim and no white behind the sheet's corners / nav bar (Ajay, 2026-12-07).
        com.app.hihlo.utils.SheetChrome.clean(dialog)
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

    // ───────────── Cover: Camera / Gallery ─────────────

    /** Camera icon on the cover: choose Camera or Gallery first. */
    private fun openCoverOptions() {
        val ctx = requireContext()
        val dm = resources.displayMetrics
        fun dp(v: Int) = (v * dm.density).toInt()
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
            background = android.graphics.drawable.GradientDrawable().apply { setColor(0xFF4A4A52.toInt()); cornerRadius = dp(3).toFloat() }
        }, android.widget.LinearLayout.LayoutParams(dp(44), dp(5)).apply {
            gravity = android.view.Gravity.CENTER_HORIZONTAL; bottomMargin = dp(12)
        })
        root.addView(android.widget.TextView(ctx).apply {
            text = "Change cover photo"
            setTextColor(android.graphics.Color.WHITE)
            textSize = 17f
            typeface = resources.getFont(R.font.manrope_semibold)
            setPadding(dp(4), 0, 0, dp(6))
        })
        fun row(icon: Int, label: String, onClick: () -> Unit) {
            root.addView(android.widget.LinearLayout(ctx).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(dp(4), 0, dp(4), 0)
                val ta = ctx.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
                background = ta.getDrawable(0)
                ta.recycle()
                addView(android.widget.ImageView(ctx).apply {
                    setImageResource(icon)
                    imageTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.WHITE)
                }, android.widget.LinearLayout.LayoutParams(dp(24), dp(24)))
                addView(android.widget.TextView(ctx).apply {
                    text = label
                    setTextColor(android.graphics.Color.WHITE)
                    textSize = 15f
                    typeface = resources.getFont(R.font.manrope_medium)
                }, android.widget.LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(14) })
                setOnClickListener {
                    dialog.dismiss()
                    onClick()
                }
            }, android.widget.LinearLayout.LayoutParams(-1, dp(52)))
        }
        row(R.drawable.ic_cover_camera, "Camera") { openCoverCamera() }
        row(R.drawable.ic_cover_gallery, "Gallery") { openCoverPicker() }
        dialog.setContentView(root)
        (root.parent as? View)?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        dialog.show()
        // No dim and no white behind the sheet's corners / nav bar (Ajay, 2026-12-07).
        com.app.hihlo.utils.SheetChrome.clean(dialog)
    }

    private var pendingCoverPhoto: File? = null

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
            if (result.resultCode != android.app.Activity.RESULT_OK || file == null || _binding == null) {
                return@registerForActivityResult
            }
            val out = result.data?.let { UCrop.getOutput(it) }
            val cropped = out?.path?.let { File(it) }?.takeIf { it.exists() && it.length() > 0 }
                ?: file.takeIf { it.exists() && it.length() > 0 }
                ?: return@registerForActivityResult
            uploadCameraCover(cropped)
        }

    /**
     * Ratio page for the cover. The cover shows full width and 150dp tall (about 2.4:1
     * on a phone) and opens to the whole photo on tap, so wide ratios fit best:
     * 3:1 (default, like Facebook / X covers), 2:1, 16:9 (YouTube), 4:3.
     */
    private fun openCoverCropper(source: Uri) {
        try {
            val dir = File(requireContext().cacheDir, "cover").apply { mkdirs() }
            val out = File(dir, "cover_${System.currentTimeMillis()}.jpg")
            pendingCoverCrop = out
            val pink = androidx.core.content.ContextCompat.getColor(requireContext(), R.color.theme)
            val options = UCrop.Options().apply {
                setFreeStyleCropEnabled(false)
                setAspectRatioOptions(
                    0,
                    AspectRatio("3:1", 3f, 1f),
                    AspectRatio("2:1", 2f, 1f),
                    AspectRatio("16:9", 16f, 9f),
                    AspectRatio("4:3", 4f, 3f)
                )
                setToolbarTitle("Cover photo")
                setToolbarColor(android.graphics.Color.BLACK)
                setToolbarWidgetColor(android.graphics.Color.WHITE)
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

    /** After a camera cover is uploaded: the next profile load makes the newest photo post the cover. */
    private var setNewestPhotoAsCover = false

    private val coverCameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) launchCoverCamera()
            else Toast.makeText(requireContext(), "Camera permission is needed", Toast.LENGTH_SHORT).show()
        }

    private val coverTakePicture =
        registerForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
            val file = pendingCoverPhoto
            pendingCoverPhoto = null
            if (!saved || file == null || !file.exists() || file.length() == 0L || _binding == null) return@registerForActivityResult
            uploadCameraCover(file)
        }

    private fun openCoverCamera() {
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            requireContext(), android.Manifest.permission.CAMERA
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) launchCoverCamera() else coverCameraPermission.launch(android.Manifest.permission.CAMERA)
    }

    private fun launchCoverCamera() {
        try {
            val dir = File(requireContext().cacheDir, "camera").apply { mkdirs() }
            val file = File(dir, "cover_camera_${System.currentTimeMillis()}.jpg")
            val uri = androidx.core.content.FileProvider.getUriForFile(
                requireContext(), "${requireContext().packageName}.provider", file
            )
            pendingCoverPhoto = file
            coverTakePicture.launch(uri)
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(requireContext(), "Can't open the camera", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * There is no "upload cover" API: the cover must be one of your photo posts
     * (set-cover-photo takes a post id). So the camera photo is shown as the cover
     * right away, posted as a photo post, and once the profile reloads the newest
     * photo post is set as the cover.
     */
    private fun uploadCameraCover(file: File) {
        coverExpanded = false
        setCoverHeight((150 * resources.displayMetrics.density).toInt(), animate = false)
        Glide.with(this).load(file).centerCrop().into(binding.coverPhoto)
        val appContext = requireContext().applicationContext
        val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
            appContext, LOGIN_DATA
        )?.payload?.authToken
        lifecycleScope.launch {
            val ok = try {
                val thumb = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    ImageThumbnailUtils.createImageThumbnail(appContext, file)
                } ?: File("")
                val r = com.app.hihlo.network_call.repository.ApiRepository().addPostApiMultiPart(
                    token, "I", "", coverRatioCode(file), thumb, listOf(file)
                )
                r.status == 1
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
            if (!ok) {
                Toast.makeText(appContext, "Couldn't update the cover", Toast.LENGTH_SHORT).show()
                return@launch
            }
            if (_binding == null) return@launch
            setNewestPhotoAsCover = true
            forceMyProfileMediaRefresh = true
            viewModel.hitProfileDataApi(token, "1", "14")
        }
    }

    /** Post ratio closest to the cover photo's own shape (a cropped wide cover isn't 3:4). */
    private fun coverRatioCode(file: File): Int {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(file.absolutePath, o)
        return if (o.outWidth > 0 && o.outHeight > 0) {
            com.app.hihlo.utils.PostRatio.closestTo(o.outWidth.toFloat() / o.outHeight)
        } else com.app.hihlo.utils.PostRatio.PORTRAIT_3_4
    }

    private fun coverUrlOf(assetUrl: String?): String? {
        val raw = assetUrl?.split(",")?.firstOrNull()?.trim()
        return if (!raw.isNullOrEmpty() && !raw.startsWith("http://") && !raw.startsWith("https://")) "https://$raw" else raw
    }

    private fun setCoverFromPost(post: com.app.hihlo.model.get_profile.Data, url: String?) {
        val postId = post.id ?: return
        val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
            requireContext(), LOGIN_DATA
        )?.payload?.authToken
        // Show it right away; the server call makes it stick.
        if (::profileMediaViewPager.isInitialized) {
            profileMediaViewPager.posts.data.forEach { if (it.is_cover == "TRUE") it.is_cover = "FALSE" }
        }
        post.is_cover = "TRUE"
        coverExpanded = false
        setCoverHeight((150 * resources.displayMetrics.density).toInt(), animate = false)
        Glide.with(this).load(url).placeholder(binding.coverPhoto.drawable).centerCrop().into(binding.coverPhoto)
        // Called directly (not through the shared HomeViewModel) so Home's own
        // set-cover observer doesn't react to it.
        val appContext = requireContext().applicationContext
        lifecycleScope.launch {
            val ok = try {
                com.app.hihlo.network_call.repository.ApiRepository()
                    .setRemoveCoverApi(token, postId.toString(), "TRUE").status == 1
            } catch (e: Exception) {
                false
            }
            if (!ok) Toast.makeText(appContext, "Couldn't update the cover", Toast.LENGTH_SHORT).show()
        }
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
                val size = (18 * resources.displayMetrics.density).toInt()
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
            setSpan(android.text.style.RelativeSizeSpan(1.2f), start, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            append("\n")
            append(label)
        }
    }

    /** "Bio : " in bold, then the bio, so wrapped lines start at the left edge like the design. */
    /** Bio as plain text, no "Bio :" label (reference 2026-12-08). */
    private fun bioText(about: String?): CharSequence = about?.trim().orEmpty()

    /**
     * Detail chips like the reference: "Male", pin + "Delhi, India", "Art".
     * Empty / "null" values are left out.
     */
    private fun profileDetailChips(u: UserDetailsX): List<com.app.hihlo.model.staticModel.ProfileDetailModel> {
        fun clean(v: String?) = v?.trim()?.takeUnless { it.isEmpty() || it.equals("null", true) }
        val chips = mutableListOf<com.app.hihlo.model.staticModel.ProfileDetailModel>()
        clean(u.gender)?.let { chips.add(com.app.hihlo.model.staticModel.ProfileDetailModel(0, it)) }
        val place = listOfNotNull(clean(u.city), clean(u.country)).joinToString(", ")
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

                            val forceRefresh = forceOtherProfileMediaRefresh
                            forceOtherProfileMediaRefresh = false
                            setProfileMediaViewPager(it.data.payload.reels, it.data.payload.posts, forceRefresh = forceRefresh)


                            isFollowing = it.data.payload.userDetails.is_following == 1
                            if (it.data.payload.userDetails.is_following == 1) {
                                binding.followUserButton.text = "Unfollow"
                                RTVariable.USER_IS_FOLLOWING = true
                            } else {
                                binding.followUserButton.text = "Follow"
                                RTVariable.USER_IS_FOLLOWING = false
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

        val tab = selectedMediaTab.coerceIn(0, 1)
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
            name.text = userDetails.name
            val rawUsername = (userDetails.username ?: "").trim()
            username.text = when {
                rawUsername.startsWith("@") -> rawUsername
                rawUsername.isNotEmpty() -> "@$rawUsername"
                else -> ""
            }
            bioEditText.text = bioText(userDetails.about)
            bioEditText.isVisible = !userDetails.about.isNullOrBlank()
            com.app.hihlo.utils.MoreTextSheet.bindChevron(
                bioEditText, bioMoreChevron, "Bio", userDetails.about?.trim()
            )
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


    private fun setProfileMediaViewPager(reels: Posts, posts: Posts, forceRefresh: Boolean = false) {

        Log.d(
            "PROFILE_REFRESH_DEBUG",
            "setProfileMediaViewPager called: posts=${posts.data.size}, reels=${reels.data.size}, forceRefresh=$forceRefresh"
        )

        val isSameProfile =
            ::profileMediaViewPager.isInitialized &&
                    profileMediaViewPager.isMyProfile == isMyProfile &&
                    profileMediaViewPager.userId == userId

        val reuseExistingAdapter = isSameProfile && !forceRefresh

        val tabToRestore = selectedMediaTab.coerceIn(0, 1)
        selectedMediaTab = tabToRestore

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

        binding.viewPager.setCurrentItem(tabToRestore, false)
        updateTabIndicators(tabToRestore)

        // Use the retained posts for the cover when reusing the adapter.
        val postsForCover = if (reuseExistingAdapter) {
            profileMediaViewPager.posts
        } else {
            posts
        }

        var coverHandled = false
        if (setNewestPhotoAsCover) {
            setNewestPhotoAsCover = false
            postsForCover.data.firstOrNull { !it.asset_type.equals("V", true) && !it.asset_url.isNullOrBlank() }
                ?.let { newest ->
                    setCoverFromPost(newest, coverUrlOf(newest.asset_url))
                    coverHandled = true
                }
        }

        val coverPost = postsForCover.data.firstOrNull { post ->
            post.is_cover?.equals("TRUE", ignoreCase = true) == true ||
                    post.is_cover == "1" ||
                    post.is_cover?.equals("true", ignoreCase = true) == true ||
                    post.is_cover?.equals("Y", ignoreCase = true) == true
        }

        val rawCoverUrl = coverPost?.asset_url?.split(",")?.firstOrNull()?.trim()
        val coverImageUrl = if (!rawCoverUrl.isNullOrEmpty() && !rawCoverUrl.startsWith("http://") && !rawCoverUrl.startsWith("https://")) {
            "https://$rawCoverUrl"
        } else {
            rawCoverUrl
        }

        if (coverHandled) {
            // The camera cover was just set from the newest post (setCoverFromPost).
        } else if (!coverImageUrl.isNullOrEmpty()) {
            Glide.with(this)
                .load(coverImageUrl)
                .placeholder(R.drawable.app_logo)
                .error(R.drawable.app_logo)
                .centerCrop()
                .into(binding.coverPhoto)
        } else {
            // No cover photo set — use the user's profile picture (DP) as the cover
            val dpUrl = userDetails.profile_image?.takeIf { it.isNotBlank() }
            Glide.with(this)
                .load(dpUrl ?: R.drawable.app_logo)
                .placeholder(R.drawable.app_logo)
                .error(R.drawable.app_logo)
                .centerCrop()
                .into(binding.coverPhoto)
        }

        lifecycleScope.launch {
            delay(300)
            if (UserPreference.navigatedToMyProfile) {
                UserPreference.navigatedToMyProfile = false
                binding.viewPager.currentItem = 1
                updateTabIndicators(1)
            }
        }

    }

    private fun setTabsClick() {
        binding.apply {
            gallery.setOnClickListener {
                if (viewPager.currentItem != 0) {
                    viewPager.currentItem = 0
                }
            }
            openReel.setOnClickListener {
                if (viewPager.currentItem != 1) {
                    viewPager.currentItem = 1
                }
            }
            addReel.setOnClickListener {
                selectedBottomSheetType = "profile"
                openUploadBottomSheet()
            }
            followUserButton.setOnClickListener {
                if (isFollowing) {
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

    private fun openUploadBottomSheet() {
        // Upload menu from the design, above the + button. The + turns into an x while open.
        binding.addReel.animate().rotation(45f).setDuration(180).start()
        com.app.hihlo.utils.UploadMenuPopup(
            context = requireContext(),
            anchor = binding.addReel,
            placement = com.app.hihlo.utils.UploadMenuPopup.Placement.ABOVE_END,
            onThought = {
                com.app.hihlo.ui.HomeNew.ThoughtComposer.show(requireActivity(), viewLifecycleOwner.lifecycleScope) {}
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


    private fun updateTabIndicators(position: Int) {
        selectedMediaTab = position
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
        }
    }

    private fun viewPagerCallback() {
        pageChangeCallback?.let { binding.viewPager.unregisterOnPageChangeCallback(it) }
        val callback = object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                super.onPageSelected(position)
                updateTabIndicators(position)
            }
        }
        pageChangeCallback = callback
        binding.viewPager.registerOnPageChangeCallback(callback)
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
        binding.addSocialLinkBtn.setOnClickListener { openSocialLinksSheet() }
        binding.coverCameraButton.setOnClickListener { openCoverGallery() }
        binding.coverPhoto.setOnClickListener { toggleCoverExpanded() }
        // Reposts / Saved: no API yet, so the tabs do nothing for now (no toast, Ajay round 6).
        binding.repostTab.setOnClickListener(null)
        binding.savedTab.setOnClickListener(null)
        binding.editSocialLinksBtn.setOnClickListener { openSocialLinksSheet() }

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

    private fun refreshSocialLinks() {
        val ctx = context ?: return
        val effectiveId = getEffectiveUserId()
        val myUserId = Preferences.getCustomModelPreference<LoginResponse>(ctx, LOGIN_DATA)?.payload?.userId?.toString() ?: ""
        val isOwn = isMyProfile == "1" || (effectiveId.isNotEmpty() && effectiveId == myUserId)
        val links = SocialLinkPrefs.loadLinks(ctx, effectiveId)

        if (links.isEmpty()) {
            if (isOwn) {
                binding.socialLinksContainerLayout.isVisible = true
                binding.socialIconsRecycler.isVisible = false
                binding.addSocialLinkBtn.isVisible = true
                binding.editSocialLinksBtn.setImageResource(R.drawable.ic_plus_white)
                binding.addSocialLinkText.text = "Link"
            } else {
                binding.socialLinksContainerLayout.isVisible = false
                binding.addSocialLinkBtn.isVisible = false
            }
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
        if (!isAdded) return
        val ctx = context ?: return
        val effectiveId = getEffectiveUserId()
        val links = SocialLinkPrefs.loadLinks(ctx, effectiveId)

        if (links.isEmpty()) {
            val addSheet = AddEditLinkBottomSheet.newInstance(effectiveId)
            addSheet.onSaved = { refreshSocialLinks() }
            addSheet.onDeleted = { refreshSocialLinks() }
            addSheet.show(childFragmentManager, "AddEditLinkBottomSheet")
        } else {
            val sheet = LinksBottomSheet.newInstance(effectiveId)
            sheet.onLinksChanged = { refreshSocialLinks() }
            sheet.show(childFragmentManager, "LinksBottomSheet")
        }
    }

//    override fun onDestroyView() {
//        Log.d("PROFILE_REFRESH_DEBUG", "ProfileFragment onDestroyView")
//        super.onDestroyView()
//    }

    override fun onDestroyView() {
        Log.d("PROFILE_REFRESH_DEBUG", "ProfileFragment onDestroyView")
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