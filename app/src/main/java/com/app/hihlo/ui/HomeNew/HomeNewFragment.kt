package com.app.hihlo.ui.HomeNew

//import com.app.hihlo.model.reel.response.Payload
import com.app.hihlo.utils.uiDensity
import CommentPrefs
import android.app.Activity.RESULT_OK
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnNextLayout
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.HiHloApplication
import com.app.hihlo.R
import com.app.hihlo.base.BaseFragment
import com.app.hihlo.databinding.FragmentHomeNewBinding
import com.app.hihlo.model.add_post.request.AddPostRequest
import com.app.hihlo.model.add_story.request.AddStoryRequest
import com.app.hihlo.model.follow.request.FollowRequest
import com.app.hihlo.model.get_reel_comments.response.Payload
import com.app.hihlo.model.home.response.MyStory
import com.app.hihlo.model.home.response.Post
import com.app.hihlo.model.home.response.Story
import com.app.hihlo.model.recharge_package.response.RechargePackageListResponse
import com.app.hihlo.model.reel.response.Creator
import com.app.hihlo.model.reel.response.Pagination
import com.app.hihlo.model.reel.response.Reel
import com.app.hihlo.model.send_gift.SendGiftRequest
import com.app.hihlo.model.story_response.StoryUser
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.preferences.UserPreference
import com.app.hihlo.preferences.UserPreference.selectedGender
import com.app.hihlo.ui.HomeNew.StatusModel.StatusViewModel
import com.app.hihlo.ui.HomeNew.activity.PlayStatusActivity
import com.app.hihlo.ui.HomeNew.adapter.PostsAdapter
import com.app.hihlo.ui.HomeNew.adapter.StoriesHeaderAdapter
import com.app.hihlo.ui.HomeNew.utility.FilePickerBottomsheet
import com.app.hihlo.ui.HomeNew.utility.NewPostPickerBottomsheet
import com.app.hihlo.ui.HomeNew.utility.VideoFilePickerBottomsheet
import com.app.hihlo.ui.chat.bottom_sheet.SendCoinsBottomSheetFragment
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.home.adapter.AdapterUserPostList
import com.app.hihlo.ui.home.view_model.HomeViewModel
import com.app.hihlo.ui.home.view_model.UserPostListViewModel
import com.app.hihlo.ui.profile.fragment.ProfileFragment.Companion.REQUEST_CODE_CROP_VIDEO
import com.app.hihlo.ui.reels.bottom_sheet.BlockFlagBottomSheet
import com.app.hihlo.ui.reels.bottom_sheet.CommentReelBottomSheet
import com.app.hihlo.ui.reels.bottom_sheet.CommentMediaHeader
import com.app.hihlo.ui.reels.view_model.AddReelViewModel
import com.app.hihlo.ui.reels.view_model.ReelsViewModel
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.upload.UploaderFactory
import com.app.hihlo.upload.BackgroundUploadManager
import com.app.hihlo.upload.VideoExportSpec
import com.app.hihlo.upload.VideoExporter
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.utils.CommonUtils.showCustomDialogWithBinding
import com.app.hihlo.utils.ImageThumbnailUtils
import com.app.hihlo.utils.MediaUtils
import com.app.hihlo.utils.MultipartUtils
import com.app.hihlo.utils.PrivateAccount
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.ReusablePopup
import com.app.hihlo.utils.UnfollowUserDialog
import com.app.hihlo.utils.UserDataManager
import com.app.hihlo.utils.Utils
import com.app.hihlo.utils.applyCustomSpinner
import com.app.hihlo.utils.common.ScrollDirectionListener
import com.app.hihlo.utils.createPinkProgressDrawable
import com.app.hihlo.utils.network_utils.Status
import com.bumptech.glide.Glide
import com.google.gson.Gson
import com.yalantis.ucrop.UCrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import com.app.hihlo.model.reel.response.Payload as ReelPayload

/** Upload notification permission is asked at most once per app run. */
private var askedUploadNotificationPermission = false

class HomeNewFragment : BaseFragment<FragmentHomeNewBinding>() {
    private var lastRefreshTime = 0L
    private var isMediaUploaded: Int = -1
    private val viewModel: HomeViewModel by activityViewModels()
    private val viewModel2: UserPostListViewModel by viewModels()
    private val addReelViewModel: AddReelViewModel by viewModels()
    private lateinit var postAdapter: PostsAdapter
    private lateinit var storiesHeaderAdapter: StoriesHeaderAdapter
    private lateinit var concatAdapter: ConcatAdapter
    private var allStory: List<Story>? = null
    var isCommentPosted = false
    private var isLoadMore = false
    lateinit var commentsBottomSheetFragment: CommentReelBottomSheet
    var postId = ""
    /** Post whose comments are open: its media shows above the sheet (Instagram). */
    private var commentPost: com.app.hihlo.model.home.response.Post? = null
    /** Carousel page the user was on when opening comments (shown on top, like Instagram). */
    private var commentHeaderImage: String? = null
    var positionToComment: Int = 0
    var adapter: AdapterUserPostList? = null
    var post_position: Int = 0
    private var isLoadingMore = false
    private val viewModel3: ReelsViewModel by viewModels()
    private val viewModel4: ReelsViewModel by viewModels()
    var totalAvailableCoins: Int? = null
    var FIRSTVisiblePosition = -1
    var offsetY = 0
    var isRestoringScroll = false
    private var selectedBottomSheetType = ""
    private val viewModel5: StatusViewModel by activityViewModels()
    private var statusListGlobal: List<StoryUser> = emptyList()
    private var coverPostPosition: Int = 0
    private var coverPostId: Int = 0
    private var coverPostIsCover: String = ""

    private var activeVideoHolder: PostsAdapter.PostViewHolder? = null
    private var isOpeningMediaEditor = false
    private var isUploadBottomSheetOpen = false
    private var isShareActivityOpen = false

    override fun getLayoutId(): Int {
        return R.layout.fragment_home_new
    }

    override fun initView(savedInstanceState: Bundle?) {
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        com.app.hihlo.utils.VolumeUnmute.whileResumed(viewLifecycleOwner) { if (::postAdapter.isInitialized) postAdapter.unmuteFeed() }
        RTVariable.bottom_page = 0
        super.onViewCreated(view, savedInstanceState)
        // Saved list from the server once per app start, so menus say Save / Remove from saved right.
        com.app.hihlo.utils.SaveApi.syncInBackground(requireContext())
        // My reposts too: they decide which Repost icons have the check.
        viewLifecycleOwner.lifecycleScope.launch {
            if (com.app.hihlo.utils.RepostedStore.syncOnce(requireContext()) && ::postAdapter.isInitialized) {
                _binding?.let { postAdapter.refreshReposts(it.rvPost) }
            }
        }

        context?.let { ctx ->
            binding.progressBar.indeterminateDrawable = ctx.createPinkProgressDrawable()
        }
        statusButton = StatusButton.NOT_NEEDED
        isStoriesPanelOpen = false
        setupRecyclerView()
        setupFeedChooser()
        binding.swipeRefresh.finishRefresh()

        setObserver()
        onClick()

        if (viewModel.isHomeDataLoaded && viewModel.postsCache.isNotEmpty()) {
            binding.progressBar.visibility = View.GONE
            UserDataManager.setGetBackToHome(requireContext(), false)
            postAdapter.setPosts(
                viewModel.postsCache,
                listOf(viewModel.myStory ?: MyStory()),
                viewModel.stories
            )
            if (RTVariable.statusListGlobal.isNotEmpty()) {
                storiesHeaderAdapter.updateStories(RTVariable.statusListGlobal)
            }
            val scrollPos = UserDataManager.getHomeScrollPosition(requireContext())
            val scrollOffsetY = UserDataManager.getHomeScrollYPosition(requireContext())
            if (scrollPos >= 0) {
                (binding.rvPost.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(
                    scrollPos,
                    scrollOffsetY
                )
            }
        } else {
            viewModel.currentPage = 1
            viewModel.isRefreshing = false
            binding.progressBar.visibility = View.VISIBLE
            hitServiceListApi(viewModel.currentPage, 0)
        }

        binding.swipeRefresh.applyCustomSpinner()
        binding.swipeRefresh.setOnRefreshListener {
            if (System.currentTimeMillis() - lastRefreshTime < 2000) {
                binding.swipeRefresh.finishRefresh()
                return@setOnRefreshListener
            }
            lastRefreshTime = System.currentTimeMillis()
            refreshData()
        }

        updateHeaderAndListPadding()
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val statusBarHeight = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            updateHeaderAndListPadding(statusBarHeight)
            insets
        }

        requireActivity().supportFragmentManager.setFragmentResultListener(
            "home_click",
            viewLifecycleOwner
        ) { _, _ ->
            // Re-tapping Home when already on Home -> ensure header is visible and scroll to top
            isHeaderHidden = false
            (activity as? HomeActivity)?.setHomeBottomBarHidden(false)
            binding.appBar.setExpanded(true, true)
            binding.appBar.animate().translationY(0f).setDuration(150).start()
            binding.clHeader.animate().translationY(0f).setDuration(150).start()
            binding.rvPost.post { updateStatusButton() }
            (binding.rvPost.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(0, 0)
            binding.rvPost.scrollToPosition(0)
            binding.rvPost.post {
                _binding?.appBar?.setExpanded(true, false)
            }
            lastRefreshTime = 0L
            binding.swipeRefresh.autoRefresh()
        }

        setupScrollListener()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(1000)
                    if (RTVariable.COMMENT_DELETED) {
                        RTVariable.COMMENT_DELETED = false
                        hitServiceListApi(viewModel.currentPage, 0)
                    }
                    if (RTVariable.IS_MEDIA_UPLOADED) {
                        RTVariable.IS_MEDIA_UPLOADED = false
                        viewModel.currentPage = 1
                        viewModel.isRefreshing = false
                        binding.progressBar.visibility = View.VISIBLE
                        hitServiceListApi(viewModel.currentPage, 0)
                    }
                    if (RTVariable.IS_STATUS_DELETED) {
                        RTVariable.IS_STATUS_DELETED = false
                        viewModel5.hitStatusDataApi(
                            "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                                requireContext(),
                                LOGIN_DATA
                            )?.payload?.authToken, "0"
                        )
                    }
                    Log.e(
                        "RTVariable.IS_STATUS_VIEWER_ACTIVATED",
                        "RTVariable.IS_STATUS_VIEWER_ACTIVATED>>> " + RTVariable.IS_STATUS_VIEWER_ACTIVATED
                    )
                    if (RTVariable.IS_STATUS_VIEWER_ACTIVATED) {
                        RTVariable.IS_STATUS_VIEWER_ACTIVATED = false
                        //viewModel5.hitStatusDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, "0")
                        getRefreshStory(1, 0)
                        getRefreshMainStory(0)
                    }
                }
            }
        }
    }

    fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.uiDensity).toInt()
    }

    fun scrollToRecyclerPosition(position: Int) {
        if (position < 0) return
        val binding = _binding ?: return

        binding.rvPost.post {
            val safeBinding = _binding ?: return@post
            val layoutManager =
                safeBinding.rvPost.layoutManager as? LinearLayoutManager ?: return@post
            layoutManager.scrollToPositionWithOffset(position, 0)
            UserDataManager.setGetBackToHome(requireContext(), false)
        }
    }

    private fun refreshData() {
        if (viewModel.isRefreshing) {
            binding.swipeRefresh.finishRefresh()
            return
        }
        allStory?.toMutableList()?.clear()
        viewModel.currentPage = 1
        viewModel.hasNextPage = true
        viewModel.isRefreshing = true
        hitServiceListApi(viewModel.currentPage, 0)
        if (viewModel.feedType != FeedType.ALL) loadChosenFeed(viewModel.feedType, emptyList(), replace = true)
    }

    private var scrollListener: ScrollDirectionListener? = null
    private var isHeaderHidden = false
    private val HEADER_ANIM_MS = 180L

    private fun getSystemStatusBarHeight(): Int {
        val insets = _binding?.let { ViewCompat.getRootWindowInsets(it.root) }
        val fromInsets = insets?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0
        if (fromInsets > 0) return fromInsets

        val ctx = context ?: return (24f * resources.displayMetrics.uiDensity).toInt()
        val resourceId = ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
        if (resourceId > 0) {
            val h = ctx.resources.getDimensionPixelSize(resourceId)
            if (h > 0) return h
        }
        return (24f * resources.displayMetrics.uiDensity).toInt()
    }

    private fun updateHeaderAndListPadding(statusBarHeightOverride: Int? = null) {
        val b = _binding ?: return
        val statusBarHeight = statusBarHeightOverride ?: getSystemStatusBarHeight()
        val density = resources.displayMetrics.uiDensity
        val topPadding =
            if (statusBarHeight > 0) statusBarHeight + (4f * density).toInt() else (36f * density).toInt()
        b.clHeader.setPadding(0, topPadding, 0, (6f * density).toInt())

        (b.ivStatus.layoutParams as ViewGroup.MarginLayoutParams).let { lp ->
            // 17sdp under the Settings circle.
            val top = topPadding + resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._31sdp) +
                resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._17sdp)
            if (lp.topMargin != top) {
                lp.topMargin = top
                b.ivStatus.layoutParams = lp
            }
        }

        b.clHeader.post { padFeedUnderHeader() }
        // The header's height can change after this (insets, logo load): keep the list's top
        // padding equal to it, so the stories row starts right under the glass header and
        // everything after scrolls under it (Ajay 2026-12-11).
        if (b.appBar.getTag(R.id.tag_header_pad) != true) {
            b.appBar.setTag(R.id.tag_header_pad, true)
            b.appBar.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
                if (bottom - top != oldBottom - oldTop) _binding?.root?.post { padFeedUnderHeader() }
            }
        }
    }

    private fun padFeedUnderHeader() {
        val safeBinding = _binding ?: return
        val density = resources.displayMetrics.uiDensity
        // The header (transparent, glass icon circles) sits over the feed: the first item starts just under
        // it, the rest scroll behind it; the pull-to-refresh header starts below it.
        val headerH = safeBinding.appBar.height
        if (headerH <= 0) return
        val rv = safeBinding.rvPost
        // Keep the bottom padding (room for the glass bottom nav, padFeedForBottomBar).
        val bottom = maxOf(rv.paddingBottom, (24f * density).toInt())
        if (rv.paddingTop != headerH || rv.paddingBottom != bottom) rv.setPadding(0, headerH, 0, bottom)
        safeBinding.storiesPanel.setHeaderHeight(headerH)
        safeBinding.swipeRefresh.setHeaderInsetStartPx(headerH)
        safeBinding.swipeRefresh.setHeaderHeightPx((68 * density).toInt())
        safeBinding.swipeRefresh.setHeaderMaxDragRate(2.6f)
    }

    /**
     * Instagram-style header (Ajay, 2026-12-08, replaces "sticky"): it slides away while the
     * feed scrolls down and comes back as soon as it scrolls up, and always at the very top.
     * The header stays transparent and over the feed.
     */
    private fun updateHeaderOnScroll(rv: RecyclerView, dy: Int) {
        val b = _binding ?: return
        // Ajay 2026-12-11: the bottom nav hides / returns with the scroll too (Twitter-style).
        (activity as? HomeActivity)?.onPageScrolled(rv, dy)
        val atTop = !rv.canScrollVertically(-1)
        val hide = when {
            atTop -> false
            dy > 6 -> true
            dy < -6 -> false
            else -> return
        }
        if (hide == isHeaderHidden) return
        isHeaderHidden = hide
        b.appBar.animate().cancel()
        b.appBar.animate()
            .translationY(if (hide) -b.appBar.height.toFloat() else 0f)
            .setDuration(HEADER_ANIM_MS)
            .start()
    }

    private enum class StatusButton { SHOWN, WITH_HEADER_OFF, NOT_NEEDED }

    private var statusButton = StatusButton.NOT_NEEDED
    private var isStoriesPanelOpen = false

    /**
     * Status button under Settings (Ajay 2026-12-27): slides in and out with the header icons, but
     * only while the stories row of the feed is off screen and not already open in the panel.
     */
    private fun updateStatusButton() {
        val b = _binding ?: return
        val headerH = b.appBar.height
        val list = b.rvPost.layoutManager as? LinearLayoutManager ?: return
        if (headerH <= 0 || b.rvPost.childCount == 0) return

        if (isStoriesPanelOpen) {
            if (isHeaderHidden) closeStoriesPanel()
            else if (!b.rvPost.canScrollVertically(-1)) handOverStoriesPanel()
        }

        val row = list.findViewByPosition(0)
        val rowOffScreen = row == null || row.bottom <= headerH
        val next = when {
            isHeaderHidden -> StatusButton.WITH_HEADER_OFF
            rowOffScreen && !isStoriesPanelOpen -> StatusButton.SHOWN
            else -> StatusButton.NOT_NEEDED
        }
        if (next == statusButton) return
        val before = statusButton
        statusButton = next

        val button = b.ivStatus
        val away = -button.bottom.toFloat()
        button.animate().cancel()
        when (next) {
            StatusButton.SHOWN -> {
                if (before == StatusButton.WITH_HEADER_OFF) button.alpha = 1f
                button.isVisible = true
                button.animate().translationY(0f).alpha(1f).setDuration(HEADER_ANIM_MS).start()
            }
            StatusButton.WITH_HEADER_OFF ->
                button.animate().translationY(away).setDuration(HEADER_ANIM_MS)
                    .withEndAction { button.isInvisible = true }.start()
            StatusButton.NOT_NEEDED ->
                if (before == StatusButton.WITH_HEADER_OFF) {
                    button.isInvisible = true
                    button.alpha = 0f
                    button.translationY = 0f
                } else {
                    button.animate().alpha(0f).setDuration(120)
                        .withEndAction { button.isInvisible = true }.start()
                }
        }
    }

    /** Opens the stories row right here, over the feed; the feed does not move. */
    private fun openStoriesPanel() {
        val b = _binding ?: return
        if (isStoriesPanelOpen) return
        isStoriesPanelOpen = true
        val panel = b.storiesPanel
        if (panel.rvStories.adapter == null) {
            panel.feed = b.rvPost
            panel.rvStories.itemAnimator = storiesHeaderAdapter.rowAnimator()
            panel.rvStories.adapter = storiesHeaderAdapter.storiesAdapter()
        }
        panel.animate().cancel()
        panel.translationY = -(panel.coveredHeight - b.appBar.height).toFloat()
        panel.alpha = 0f
        panel.isVisible = true
        panel.animate().translationY(0f).alpha(1f).setDuration(200).start()
        updateStatusButton()
        updateActiveVideo()
    }

    /** The feed scrolls down: the row leaves together with the header. */
    private fun closeStoriesPanel() {
        val panel = _binding?.storiesPanel ?: return
        isStoriesPanelOpen = false
        panel.animate().cancel()
        panel.animate().translationY(-panel.height.toFloat()).alpha(1f).setDuration(HEADER_ANIM_MS)
            .withEndAction { panel.isInvisible = true }.start()
    }

    /** Feed is at its top: its own row sits exactly under the panel now, so the panel just goes. */
    private fun handOverStoriesPanel() {
        val b = _binding ?: return
        isStoriesPanelOpen = false
        val panel = b.storiesPanel
        b.rvPost.findViewById<RecyclerView>(R.id.rv_stories)?.let { panel.copyPositionTo(it) }
        // Two frames later the row has drawn itself at the same sideways position.
        panel.postOnAnimation {
            panel.postOnAnimation { if (!isStoriesPanelOpen) panel.isInvisible = true }
        }
    }

    /** The glass bottom bar floats over the feed, so the list's last post can scroll above it. */
    private fun padFeedForBottomBar() {
        val b = _binding ?: return
        val barH = (activity as? HomeActivity)?.bottomBarHeight() ?: 0
        val base = (24 * resources.displayMetrics.uiDensity).toInt()
        val want = base + barH
        if (b.rvPost.paddingBottom != want) {
            b.rvPost.setPadding(b.rvPost.paddingLeft, b.rvPost.paddingTop, b.rvPost.paddingRight, want)
        }
    }

    private fun setupScrollListener() {
        binding.rvPost.clearOnScrollListeners()
        binding.rvPost.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                if (isRestoringScroll) return

                val layoutManager = recyclerView.layoutManager as? LinearLayoutManager ?: return

                updateActiveVideo()
                updateHeaderOnScroll(recyclerView, dy)
                updateStatusButton()

                val firstVisible = layoutManager.findFirstVisibleItemPosition()

                if (firstVisible != -1) {
                    val child = layoutManager.findViewByPosition(firstVisible)
                    val offset = child?.top ?: 0
                    FIRSTVisiblePosition = firstVisible
                    offsetY = offset
                    RTVariable.SCROLL_POS = FIRSTVisiblePosition
                    RTVariable.OFF_SET = offsetY
                }

                val totalItemCount = layoutManager.itemCount
                val lastVisibleItem = layoutManager.findLastVisibleItemPosition()
                if (dy >= 0 && lastVisibleItem != RecyclerView.NO_POSITION && ::postAdapter.isInitialized) {
                    val headerCount = if (::storiesHeaderAdapter.isInitialized) storiesHeaderAdapter.itemCount else 0
                    postAdapter.preloadAhead(recyclerView.context, lastVisibleItem - headerCount)
                }
                val chosen = feedLoader
                if (chosen != null) {
                    // Another feed is on screen (Choose Feed): it has its own pages.
                    if (!chosen.loading && !chosen.ended && lastVisibleItem >= totalItemCount - 3) {
                        chosen.loadMore()
                        recyclerView.post { if (_binding != null) postAdapter.showLoadingFooter(chosen.loading) }
                    }
                } else if (!isLoadingMore && viewModel.hasNextPage && totalItemCount > 0 && lastVisibleItem >= totalItemCount - 2) {
                    isLoadingMore = true
                    viewModel.currentPage++
                    postAdapter.showLoadingFooter(true)
                    hitServiceListApi(viewModel.currentPage, 0)
                }
            }
        })
    }


    private fun updateActiveVideo() {
        // A scroll/layout callback that lands after onPause must not start a feed video
        // in the background.
        if (!isResumed) {
            activeVideoHolder?.pauseVideo()
            return
        }
        val homeActivity = activity as? HomeActivity

        if (homeActivity?.isDrawerOpen() == true) {
            activeVideoHolder?.pauseVideo()
            return
        }

        if (isUploadBottomSheetOpen || holdFeedVideoForUpload) {
            pauseAllFeedVideos()
            return
        }

        val rv = binding.rvPost
        val rvRect = android.graphics.Rect()
        if (!rv.getGlobalVisibleRect(rvRect)) return
        // The transparent header covers the top of the list: media under it isn't "seen".
        rvRect.top += if (isStoriesPanelOpen) maxOf(rv.paddingTop, binding.storiesPanel.coveredHeight) else rv.paddingTop

        // How much of a post's MEDIA (not the whole card with header and caption) is on screen.
        val mediaRect = android.graphics.Rect()
        fun visibleFraction(holder: PostsAdapter.PostViewHolder): Float {
            val media = holder.mediaView
            if (!holder.itemView.isAttachedToWindow || !media.isShown || media.height <= 0) return 0f
            if (!media.getGlobalVisibleRect(mediaRect)) return 0f
            if (!mediaRect.intersect(rvRect)) return 0f
            return mediaRect.height().toFloat() / media.height
        }

        // Instagram-style (Ajay, 2026-12-08): the video more than half on screen plays.
        // The playing one keeps playing until it drops under half (a 30% scroll doesn't
        // switch); then the next / previous video that is more than half on screen starts.
        val holders = ArrayList<PostsAdapter.PostViewHolder>()
        for (i in 0 until rv.childCount) {
            (rv.getChildViewHolder(rv.getChildAt(i)) as? PostsAdapter.PostViewHolder)?.let { holders.add(it) }
        }

        val current = activeVideoHolder
        val forced = forcedVideoHolder
        forcedVideoHolder = null
        var bestVideoHolder: PostsAdapter.PostViewHolder? = null
        if (forced != null && forced in holders && forced.hasVideoInFocus()) {
            // The user tapped / swiped to this video themselves.
            bestVideoHolder = forced
        } else if (current != null && current in holders && current.hasVideoInFocus() &&
            visibleFraction(current) >= VIDEO_PLAY_FRACTION
        ) {
            bestVideoHolder = current
        } else {
            var bestFraction = 0f
            for (holder in holders) {
                if (!holder.hasVideoInFocus()) continue
                val f = visibleFraction(holder)
                if (f >= VIDEO_PLAY_FRACTION && f > bestFraction) {
                    bestFraction = f
                    bestVideoHolder = holder
                }
            }
        }

        // Only one video plays: every other post stops (and restarts from 0 next time).
        if (current != null && current !== bestVideoHolder) current.deactivateForScroll()
        for (holder in holders) {
            if (holder !== bestVideoHolder && holder.isFeedActive) holder.deactivateForScroll()
        }
        bestVideoHolder?.activate()

        activeVideoHolder = bestVideoHolder
    }

    /**
     * Ajay (2026-12-08): tapping Upload pauses the feed video, and it stays paused on
     * every screen of the upload flow (menu, gallery pickers, editors, Thought composer).
     * It is let go only when the flow closes back to Home ([releaseUploadHoldSoon]) or
     * Home comes back on screen ([onResume]).
     */
    private var holdFeedVideoForUpload = false

    private fun holdFeedVideo() {
        holdFeedVideoForUpload = true
        pauseAllFeedVideos()
    }

    /** Pauses every feed video on screen: single videos and carousel video pages. */
    private fun pauseAllFeedVideos() {
        val rv = _binding?.rvPost ?: return
        for (i in 0 until rv.childCount) {
            (rv.getChildViewHolder(rv.getChildAt(i)) as? PostsAdapter.PostViewHolder)?.pauseVideo()
        }
    }

    /**
     * A menu / picker / composer of the upload flow closed. If nothing else of the
     * flow opened (next picker, editor screen), Home is in front again: play.
     * Waits a moment because the next screen opens right after the dismiss.
     */
    private fun releaseUploadHoldSoon() {
        val rv = _binding?.rvPost ?: return
        rv.postDelayed({
            if (_binding == null || !isAdded) return@postDelayed
            if (!isResumed || isUploadBottomSheetOpen || isOpeningMediaEditor || thoughtComposerOpen) return@postDelayed
            holdFeedVideoForUpload = false
            updateActiveVideo()
        }, 350)
    }

    private var thoughtComposerOpen = false

    /** Set when the user starts a video themselves; the next update plays that one. */
    private var forcedVideoHolder: PostsAdapter.PostViewHolder? = null

    /** A video plays once more than half of it is on screen (Ajay, 2026-12-08). */
    private val VIDEO_PLAY_FRACTION = 0.5f

    private fun releaseAllVisibleVideoPlayers() {
        val recyclerView = _binding?.rvPost ?: return
        for (i in 0 until recyclerView.childCount) {
            val child = recyclerView.getChildAt(i)
            val holder =
                recyclerView.getChildViewHolder(child) as? PostsAdapter.PostViewHolder ?: continue
            Log.d(
                "EXO_DEBUG",
                "HOME release visible player -> " + "holder=${holder.hashCode()} " + "position=${holder.bindingAdapterPosition}"
            )
            holder.releasePlayer()
        }
        activeVideoHolder = null
    }

    fun resumeActiveVideo() {
        updateActiveVideo()
    }

    private fun setupRecyclerView() {
        storiesHeaderAdapter = StoriesHeaderAdapter(::getSelectedTheStory)
        binding.rvPost.apply {
            postAdapter = PostsAdapter(
                actionListener = object : PostsAdapter.PostActionListener {
                    override fun onPostAction(
                        post: Post,
                        action: PostsAdapter.PostClickAction,
                        position: Int,
                        view: View,
                    ) {
                        when (action) {
                            PostsAdapter.PostClickAction.LIKE -> {
                                getSendLikeStatus(
                                    post.id.toString(),
                                    true,
                                    position,
                                    imageIndex = post.selectedImageIndex ?: 0,
                                    assetUrl = post.selectedImageUrl
                                )
                            }

                            PostsAdapter.PostClickAction.UNLIKE -> {
                                getSendLikeStatus(
                                    post.id.toString(),
                                    false,
                                    position,
                                    imageIndex = post.selectedImageIndex ?: 0,
                                    assetUrl = post.selectedImageUrl
                                )
                            }

                            PostsAdapter.PostClickAction.OPTIONS_MENU -> {
                                activeVideoHolder?.pauseVideo()

                                val loginUserId =
                                    Preferences.getCustomModelPreference<LoginResponse>(
                                        requireContext(),
                                        LOGIN_DATA
                                    )?.payload?.userId.toString()
                                val postId = post.id
                                val isCover: String = if (post.is_cover == "TRUE") {
                                    "FALSE"
                                } else {
                                    "TRUE"
                                }
                                if (post.user_id.toString() == loginUserId) {
                                    coverPostPosition = position
                                    coverPostId = postId ?: 0
                                    coverPostIsCover = isCover
                                    profileOptions(view, postId.toString(), isCover, post)
                                } else {
                                    openOtherPostMenu(view, post)
                                }
                            }

                            PostsAdapter.PostClickAction.REPOSTER_PROFILE -> {
                                val userId = post.repostedBy?.user_id ?: return
                                post_position = position
                                viewModel.scroll_position = position
                                UserDataManager.postMainIsSetShow(requireContext(), true)
                                findNavController().navigate(
                                    HomeNewFragmentDirections.actionHomeNewFragmentToProfileFragment("0", userId.toString())
                                )
                            }

                            PostsAdapter.PostClickAction.SHARE -> {
                                activeVideoHolder?.pauseVideo()

                                //Toast.makeText(requireContext(), "Share at position $position", Toast.LENGTH_SHORT).show()
                                sharePost(post.asset_url.toString())
                            }

                            PostsAdapter.PostClickAction.COMMENT -> {
                                // Video keeps playing behind the comment sheet (Ajay 2026-12-11, like Instagram).
                                commentPost = post
                                commentHeaderImage = if (::postAdapter.isInitialized) postAdapter.commentHeaderImage(post) else null

                                postId = post.id.toString()
                                post_position = position
                                viewModel.posr_id = post.id.toString()
                                viewModel.scroll_position = position
                                RTVariable.P_PID = post.id.toString()
                                UserDataManager.postCommentExpandState(requireContext(), false)
                                UserDataManager.postCommentSP(
                                    requireContext(),
                                    viewModel.currentPage,
                                    post_position,
                                    postId
                                )
                                //Toast.makeText(requireContext(), "Comment at position $position", Toast.LENGTH_SHORT).show()
                                viewModel2.hitGetReelCommentsApi(
                                    "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                                        requireContext(),
                                        LOGIN_DATA
                                    )?.payload?.authToken, post.id.toString(), "1", "10"
                                )
                            }

                            PostsAdapter.PostClickAction.POST_BODY -> {
                                //Toast.makeText(requireContext(), "Open post at position $position", Toast.LENGTH_SHORT).show()
                            }

                            PostsAdapter.PostClickAction.POST_PROFILE -> {
                                post_position = position
                                //Toast.makeText(requireContext(), "Open post profile at position $position", Toast.LENGTH_SHORT).show()
                                //UserDataManager.postMainSP(requireContext(), currentPage, post_position)
                                UserDataManager.postMainIsSetShow(requireContext(), true)
                                viewModel.scroll_position = position
                                findNavController().navigate(
                                    HomeNewFragmentDirections.actionHomeNewFragmentToProfileFragment(
                                        "0",
                                        post.user_id.toString()
                                    )
                                )
                            }

                            PostsAdapter.PostClickAction.POST_PROFILE_NAME -> {
                                post_position = position
                                viewModel.scroll_position = position
                                //Toast.makeText(requireContext(), "Open post profile at position $position", Toast.LENGTH_SHORT).show()
                                //UserDataManager.postMainSP(requireContext(), currentPage, post_position)
                                UserDataManager.postMainIsSetShow(requireContext(), true)
                                findNavController().navigate(
                                    HomeNewFragmentDirections.actionHomeNewFragmentToProfileFragment(
                                        "0",
                                        post.user_id.toString()
                                    )
                                )
                            }

                            PostsAdapter.PostClickAction.POST_FOLLOW -> {
                                //Toast.makeText(requireContext(), "Open follow at position $position", Toast.LENGTH_SHORT).show()
                                //viewModel3.hitFollowUserDataApi("Bearer "+ Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken, FollowRequest(following_id = post.user_id.toString()))
                                getSendFollow(post.user_id.toString())
                            }

                            PostsAdapter.PostClickAction.POST_UNFOLLOW -> {
                                val targetName =
                                    post.creatorDetail?.username ?: post.creatorDetail?.name
                                val targetPic = post.creatorDetail?.profile_image
                                UnfollowUserDialog.show(requireContext(), targetName, targetPic) {
                                    getSendUnFollow(post.user_id.toString())
                                }
                            }

                            PostsAdapter.PostClickAction.GIFT -> {
                                // Video keeps playing behind the gift sheet and after it closes
                                // (Ajay 2026-12-15, like comments). The full Thought view's hold
                                // (SinglePlayback.hold) still pauses media when gift is opened there.

                                val postId = post.id ?: 0
                                val creatorId = post.user_id ?: 0
                                val creatorName =
                                    post.creatorDetail?.name ?: post.creatorDetail?.username ?: ""
                                openCoinsBottomSheet(
                                    postId,
                                    creatorId,
                                    creatorName,
                                    post.creatorDetail
                                )
                            }

                            PostsAdapter.PostClickAction.TOWARDS_STORY -> {
                                if (statusListGlobal.isEmpty()) {
                                    return
                                }
                                // clicked view ki position lo
                                val targetUserId = post.user_id.toString()
                                val location = IntArray(2)
                                view.getLocationOnScreen(location)
                                val centerX = location[0] + view.width / 2
                                val centerY = location[1] + view.height / 2
                                val intent =
                                    Intent(requireContext(), PlayStatusActivity::class.java)

                                // normal data
                                intent.putExtra("play_position", position)

                                val json = Gson().toJson(statusListGlobal)
                                intent.putExtra("story_list", json)
                                intent.putExtra("is_play_single", true)
                                intent.putExtra("user_id", targetUserId)

                                // instagram style animation data
                                intent.putExtra("start_x", centerX)
                                intent.putExtra("start_y", centerY)
                                intent.putExtra("start_width", view.width)
                                intent.putExtra("start_height", view.height)

                                startActivity(intent)
                                requireActivity().overridePendingTransition(0, 0)
                            }

                            PostsAdapter.PostClickAction.VIDEO_CLICK -> {

                                Log.d(
                                    "HOME_VIDEO_DEBUG",
                                    "VIDEO_CLICK -> id=${post.id}, " +
                                            "assetType=${post.asset_type}, " +
                                            "selectedImageIndex=${post.selectedImageIndex}, " +
                                            "selectedImageUrl=${post.selectedImageUrl}, " +
                                            "assetUrl=${post.asset_url}"
                                )
//                                Toast.makeText(requireContext(), "Video clicked", Toast.LENGTH_SHORT).show()

                                val reel = post.toReel()

                                findNavController().navigate(
                                    R.id.action_homeNewFragment_to_profileReelsViewerFragment,
                                    Bundle().apply {
                                        putParcelable(
                                            "reels",
                                            ReelPayload(
                                                pagination = Pagination(),
                                                reels = mutableListOf(reel)
                                            )
                                        )
                                        putString("from", "homeVideo")
                                        putString("reelPosition", "0")
                                    }
                                )
                            }

                            // Saved / Reposts page only.
                            PostsAdapter.PostClickAction.UNSAVE,
                            PostsAdapter.PostClickAction.REPOST_CHANGED -> Unit
                        }
                    }
                },
                onPostClick = null
            )
            itemAnimator = null
        }
        // The user tapped a feed video / swiped a carousel to a video: play that one, stop the rest.
        postAdapter.onVideoFocusRequest = { holder ->
            forcedVideoHolder = holder
            updateActiveVideo()
        }
        concatAdapter = ConcatAdapter(storiesHeaderAdapter, postAdapter)
        // The feed list is always full-screen, so item changes never resize the list itself;
        // this skips a full re-layout on every like/comment/follow update.
        binding.rvPost.setHasFixedSize(true)
        binding.rvPost.adapter = concatAdapter
    }

    private fun Post.toReel(): Reel {
        val creatorDetail = creatorDetail

        return Reel(
            assetType = asset_type ?: "",
            assetUrl = asset_url
                ?.split(",")
                ?.firstOrNull()
                ?.trim()
                ?: "",
            thumbnail = thumbnail,
            caption = caption ?: "",
            commentsCount = commentsCount ?: 0,
            isCommentOff = isCommentOff,
            isLiked = isLiked ?: 0,
            isFollowing = is_follow ?: 0,
            followUnknown = is_follow == null || followUnknown,
            createdAt = created_at ?: "",
            creator = Creator(
                name = creatorDetail?.name ?: "",
                profileImage = creatorDetail?.profile_image ?: "",
                user_live_status = creatorDetail?.user_live_status ?: "",
                isStoryUploaded = creatorDetail?.isStoryUploaded ?: 0,
                username = creatorDetail?.username ?: "",
                city = creatorDetail?.city,
                country = creatorDetail?.country
            ),
            creatorId = user_id ?: 0,
            id = id ?: 0,
            likesCount = likesCount ?: 0,
            status = "",
            updatedAt = "",
            // Repost on this screen is still the POST (toggle-repost targetType POST).
            isReposted = isReposted,
            repostsCount = repostsCount,
            repostedBy = repostedBy?.let { it.copy(created_at = repostedAt ?: it.created_at) }
        )
    }

    private fun openCoinsBottomSheet(postId: Int, creatorId: Int, name: String, creator: com.app.hihlo.model.home.response.CreatorDetail? = null) {
        val c = creator ?: commentPost?.takeIf { it.id == postId }?.creatorDetail
        val bottomSheetFragment = SendCoinsBottomSheetFragment(totalAvailableCoins).apply {
            setCreator(name, c?.profile_image, c?.is_creator == 1, c?.city, c?.country)
            onCoinsSelected = { data ->
                openSendCoinsDialog(data, postId, creatorId, name)
                dismiss()
            }

            onBottomSheetDismissed = {
                updateActiveVideo()
            }
        }
        bottomSheetFragment.show(requireActivity().supportFragmentManager, "")
    }

    fun openSendCoinsDialog(
        data: RechargePackageListResponse.Payload,
        postId: Int,
        creatorId: Int,
        name: String,
    ) {
        showCustomDialogWithBinding(
            requireContext(), "Do you want to send ${data.coins} coins to ${name}",
            onYes = {
                viewModel4.hitSendGiftApi(
                    "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        HiHloApplication.appContext, LOGIN_DATA
                    )?.payload?.authToken,
                    SendGiftRequest(
                        coins = data.coins.toString(),
                        recipientId = creatorId.toString(),
                        recipient_id = creatorId.toString(),
                        type = "post",
                        postId = postId.toString(),
                        post_id = postId.toString()
                    )
                )
            },
            onNo = {

            }
        )
    }

    private fun getSendLikeStatus(
        post_id: String,
        isLike: Boolean,
        position: Int,
        imageIndex: Int = 0,
        assetUrl: String? = null
    ) {
        Log.d(
            "HOME_LIKE_DEBUG",
            "likePost -> postId=$post_id, imageIndex=$imageIndex, assetUrl=$assetUrl, isLike=$isLike"
        )
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = RetrofitBuilder.apiService.likePost(
                    token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        requireContext(),
                        LOGIN_DATA
                    )?.payload?.authToken,
                    postId = post_id,
                    image_index = imageIndex,
                    asset_url = assetUrl
                )
                if (response.status == 1 && response.code == 200) {
//                    Toast.makeText(
//                        requireContext(),
//                        if (isLike) "Liked successfully" else "Unliked",
//                        Toast.LENGTH_SHORT
//                    ).show()

//                    postAdapter?.notifyItemChanged(position)
                } else {
                    Toast.makeText(
                        requireContext(),
                        response.message ?: "Failed",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (e: Exception) {
            }
        }
    }

    private fun getSendFollow(user_id: String) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = RetrofitBuilder.apiService.followUser(
                    token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        requireContext(),
                        LOGIN_DATA
                    )?.payload?.authToken,
                    FollowRequest(following_id = user_id)

                )
                if (PrivateAccount.isRequested(response)) {
                    PrivateAccount.toastRequestSent(requireContext())
                } else if (response.status == 1 && response.code == 200) {
                    user_id.toIntOrNull()?.let { postAdapter.setFollowing(it, true) }
                    openCommentSheet()?.showFollowing(true)
                } else {
                    Toast.makeText(
                        requireContext(),
                        response.message ?: "Failed",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (e: Exception) {
            }
        }
    }

    private fun getSendUnFollow(user_id: String) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = RetrofitBuilder.apiService.unfollowUser(
                    token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        requireContext(),
                        LOGIN_DATA
                    )?.payload?.authToken,
                    FollowRequest(unfollowId = user_id)

                )
                if (response.status == 1 && response.code == 200) {
                    user_id.toIntOrNull()?.let { postAdapter.setFollowing(it, false) }
                    openCommentSheet()?.showFollowing(false)
                } else {
                    Toast.makeText(
                        requireContext(),
                        response.message ?: "Failed",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (e: Exception) {
            }
        }
    }

    private fun getRefreshStory(page: Int, gender_id: Int) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = RetrofitBuilder.apiService.getHomeData(
                    token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        requireContext(),
                        LOGIN_DATA
                    )?.payload?.authToken,
                    page.toString(),
                    10.toString(),
                    gender_id.toString()
                )
                if (response.status == 1 && response.code == 200) {
                    viewModel.stories = response.payload.stories
                    postAdapter.updateStories(viewModel.stories)
                } else {
                    Toast.makeText(
                        requireContext(),
                        response.message ?: "Failed",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (e: Exception) {
            }
        }
    }

    /**
     * The stories row as it is now. While the story viewer is open over Home only the rings
     * change; back on Home ([onResume]) the seen ones slide to the back.
     */
    private fun showStories() {
        if (_binding == null || !::storiesHeaderAdapter.isInitialized) return
        if (isResumed) storiesHeaderAdapter.updateStories(RTVariable.statusListGlobal)
        else storiesHeaderAdapter.showWatched()
    }

    private fun getRefreshMainStory(gender_id: Int) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = RetrofitBuilder.apiService.getStatusData(
                    token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        requireContext(),
                        LOGIN_DATA
                    )?.payload?.authToken,
                    gender_id.toString()
                )
                if (response.status == 1 && response.code == 200) {
                    statusListGlobal = response.payload
                    RTVariable.statusListGlobal = statusListGlobal
                    showStories()
                } else {
                    Toast.makeText(
                        requireContext(),
                        response.message ?: "Failed",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (e: Exception) {
            }
        }
    }

    private fun sharePost(imageUrl: String) {
        lifecycleScope.launch {
            try {
                val imageFile = File(requireContext().cacheDir, "shared_image.jpg")
                withContext(Dispatchers.IO) {
                    val bitmap = Glide.with(requireContext())
                        .asBitmap()
                        .load(imageUrl) // load image URL directly
                        .submit()
                        .get()
                    val outputStream = FileOutputStream(imageFile)
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 100, outputStream)
                    outputStream.flush()
                    outputStream.close()
                }
                val uri = FileProvider.getUriForFile(
                    requireContext(),
                    "${requireContext().packageName}.provider",
                    imageFile
                )
                val appLink =
                    "https://play.google.com/store/apps/details?id=${requireContext().packageName}"
                val shareIntent = Intent().apply {
                    action = Intent.ACTION_SEND
                    putExtra(Intent.EXTRA_STREAM, uri) // image file
                    putExtra(Intent.EXTRA_TEXT, "Check out this post!\n\nFind more on: $appLink")
                    type = "image/*"
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }

                isShareActivityOpen = true

                startActivity(Intent.createChooser(shareIntent, "Share Post"))
            } catch (e: Exception) {
                e.printStackTrace()
                //Toast.makeText(requireContext(), "Image sharing failed", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // ── Choose feed (Hihlo logo + chevron, Ajay 2026-12-07) ─────────────────
    private var feedMenu: android.widget.PopupWindow? = null
    /** Reads the chosen feed; null while All is shown. */
    private var feedLoader: FeedLoader<Post>? = null

    private fun setupFeedChooser() {
        postAdapter.bigActionRow = true
        postAdapter.onShownCountChanged = { count -> updateFeedEmpty(count) }
        if (viewModel.feedType != FeedType.ALL) applyFeedType(viewModel.feedType)
        binding.feedSwitcher.setOnClickListener {
            if (feedMenu?.isShowing == true) return@setOnClickListener
            activeVideoHolder?.pauseVideo()
            binding.ivFeedChevron.animate().rotation(180f).setDuration(150).start()
            feedMenu = FeedChooser.show(
                anchor = binding.feedSwitcher,
                title = "Choose Feed",
                options = FeedType.entries,
                current = viewModel.feedType,
                onPick = { type -> applyFeedType(type) },
                onClosed = {
                    feedMenu = null
                    if (_binding == null) return@show
                    binding.ivFeedChevron.animate().rotation(0f).setDuration(150).start()
                    binding.rvPost.post { if (_binding != null && isResumed) updateActiveVideo() }
                }
            )
        }
    }

    private fun applyFeedType(type: FeedType) {
        keepChosenFeedChanges()
        feedLoader?.cancel()
        feedLoader = null
        viewModel.feedType = type
        activeVideoHolder?.deactivateForScroll()
        activeVideoHolder = null
        postAdapter.showLoadingFooter(false)
        // Posts of this feed that are already here show at once, the rest follows below them.
        // Trending is put in order first, so nothing of it is shown before.
        val here = if (type == FeedType.ALL || type == FeedType.TRENDING) emptyList()
            else viewModel.postsCache.filter { type.matches(it) }.distinctBy { FeedSources.postKey(type, it) }
        // The loader exists before the list changes: an empty list is then "loading", not "nothing".
        if (type != FeedType.ALL) loadChosenFeed(type, here, replace = false)
        postAdapter.setFeedType(type, here) {
            if (_binding == null) return@setFeedType
            (binding.rvPost.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(0, 0)
            binding.appBar.setExpanded(true, false)
            binding.rvPost.post { if (_binding != null && isResumed) updateActiveVideo() }
        }
    }

    /**
     * Reads the posts of [type] and adds them below [here]. [replace] (pull to refresh): the
     * posts on screen stay until the first new ones are there.
     */
    private fun loadChosenFeed(type: FeedType, here: List<Post>, replace: Boolean) {
        val app = requireContext().applicationContext
        feedLoader?.cancel()
        var old = replace
        val redraw = {
            _binding?.rvPost?.post { if (_binding != null && isResumed) updateActiveVideo() }
            Unit
        }
        feedLoader = FeedLoader(
            scope = viewLifecycleOwner.lifecycleScope,
            keyOf = { FeedSources.postKey(type, it) },
            shown = here,
            pagesFirst = if (type == FeedType.TRENDING) 3 else 1,
            order = { posts -> posts.sortedByDescending { FeedSources.score(it) } },
            fetch = { page ->
                FeedSources.posts(app, type, page) { user ->
                    viewModel.postsCache.firstOrNull { it.user_id == user }?.is_follow
                }
            },
            onItems = { posts ->
                if (old) postAdapter.setFeedType(type, posts, redraw) else postAdapter.appendChosen(posts, redraw)
                old = false
            },
            onIdle = { loader ->
                if (old && !loader.failed) postAdapter.setFeedType(type)
                old = false
                postAdapter.showLoadingFooter(false)
                updateFeedEmpty(postAdapter.shownPosts.size)
            }
        ).also { it.loadMore() }
        binding.tvFeedEmpty.isVisible = false
        binding.rvPost.post { if (_binding != null) postAdapter.showLoadingFooter(feedLoader?.loading == true) }
    }

    /** Likes, follows ... made in a chosen feed also show in All (its posts are other objects). */
    private fun keepChosenFeedChanges() {
        if (!::postAdapter.isInitialized || postAdapter.feedType == FeedType.ALL) return
        val byId = postAdapter.shownPosts.associateBy { it.id }
        val follow = postAdapter.shownPosts.associate { it.user_id to it.is_follow }
        viewModel.postsCache.forEach { post ->
            follow[post.user_id]?.let { post.is_follow = it }
            val now = byId[post.id] ?: return@forEach
            post.isLiked = now.isLiked
            post.likesCount = now.likesCount
            post.commentsCount = now.commentsCount
            post.isReposted = now.isReposted
            post.repostsCount = now.repostsCount
            post.isSaved = now.isSaved
            post.isCommentOff = now.isCommentOff
        }
    }

    private fun updateFeedEmpty(shownCount: Int) {
        val b = _binding ?: return
        val type = viewModel.feedType
        val loader = feedLoader
        val show = type != FeedType.ALL && shownCount == 0 && loader != null && !loader.loading
        b.tvFeedEmpty.text = if (loader?.failed == true) "Couldn't load. Pull down to try again." else type.emptyText
        b.tvFeedEmpty.isVisible = show
    }

    private fun onClick() {
        // Ajay's Home design: a very light, thin grey glow on the logo. Settings + bell are the
        // old HiHello icons as they were there, plain (2026-12-11), so no glow on them.
        listOf(binding.ivLogo, binding.ivFeedChevron)
            .forEach { com.app.hihlo.utils.ThinHalo.apply(it) }
        binding.ivSetting.setOnClickListener {
            activeVideoHolder?.pauseVideo()

            val homeActivity = activity as? com.app.hihlo.ui.home.activity.HomeActivity
            if (homeActivity != null) {
                homeActivity.openSettingsDrawer(arguments)
            } else {
                findNavController().navigate(R.id.action_homeNewFragment_to_profileSettingFragment)
            }
        }
        binding.ivStatus.setOnClickListener { openStoriesPanel() }
        binding.ivNotification.setOnClickListener {
            binding.notificationDot.isVisible = false
            findNavController().navigate(R.id.action_homeNewFragment_to_notificationFragment)
        }
    }

    private fun hitServiceListApi(page: Int, genderId: Int? = null) {
        val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
            requireContext(),
            LOGIN_DATA
        )?.payload?.authToken

        viewModel.hitHomeDataApi(token, page.toString(), "5", "0")

        if (page == 1) {
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                if (isAdded) {
                    viewModel4.hitCoinDetailsApi(token)
                }
            }, 500)

            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                if (isAdded) {
                    viewModel5.hitStatusDataApi(token, "0")
                }
            }, 1000)
        }
    }

    /** Save / Remove from saved (Ajay, 2026-12-09): save-content / unsave-content via SavedStore (2026-12-19). */
    private fun toggleSavedPost(post: com.app.hihlo.model.home.response.Post) {
        val act = activity ?: return
        val now = com.app.hihlo.utils.SavedStore.toggle(act, post)
        com.app.hihlo.utils.PostOptionsMenu.snackbar(
            act, if (now) "Saved" else "Removed from saved",
            onUndo = { com.app.hihlo.utils.SavedStore.toggle(act, post) }
        )
    }

    /**
     * Own post menu (Ajay reference 2026-12-09, English labels): Edit, Pin to profile,
     * Save, Share, Turn off commenting, Delete. Only Share and Delete have an API;
     * the others just close the menu for now. No "Set Cover" (Ajay, 2026-12-08).
     */
    private fun profileOptions(
        view: View,
        postId: String,
        @Suppress("UNUSED_PARAMETER") isCover: String,
        post: com.app.hihlo.model.home.response.Post
    ) {
        com.app.hihlo.utils.PostOptionsMenu.showOwn(
            view,
            onEdit = { updateActiveVideo() },
            onPin = { updateActiveVideo() },
            onSave = { toggleSavedPost(post); updateActiveVideo() },
            isSaved = com.app.hihlo.utils.SavedStore.resolve(requireContext(), post.id, false, post.isSaved),
            onShare = { sharePost(post.asset_url.toString()) },
            // Turn off / on commenting (Ajay 2026-12-15): hides the comment button on this post.
            onTurnOffComments = {
                updateActiveVideo()
                val off = com.app.hihlo.utils.CommentsOff.isOff(
                    context, com.app.hihlo.utils.CommentsOff.KIND_POST, post.id, post.isCommentOff
                )
                activity?.let { act ->
                    com.app.hihlo.utils.CommentsOff.toggleFromMenu(
                        act, com.app.hihlo.utils.CommentsOff.KIND_POST, post.id, off
                    ) { now ->
                        post.isCommentOff = if (now) 1 else 0
                        if (_binding != null) postAdapter.refreshPost(post)
                    }
                }
            },
            commentsOff = com.app.hihlo.utils.CommentsOff.isOff(
                context, com.app.hihlo.utils.CommentsOff.KIND_POST, post.id, post.isCommentOff
            ),
            onDelete = { openDeletePostConfirmationDialog(postId) },
            onClosed = { updateActiveVideo() }
        )
    }

    fun openDeletePostConfirmationDialog(postId: String) {
        com.app.hihlo.utils.DeleteConfirmDialog.show(
            requireContext(),
            title = "Delete post?",
            message = "This post will be permanently deleted.\nYou can't undo this.",
            onYes = {
                viewModel2.hitDeletePostDataApi(
                    token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        requireContext(),
                        LOGIN_DATA
                    )?.payload?.authToken.toString(), postId = postId
                )
            }
        )
    }

    /**
     * Three-line menu on someone else's post (Ajay reference 2026-12-09):
     * Save / Share / Copy link / Interested / Not interested / Block / Report.
     * Save uses save-content / unsave-content; Interested and Not interested have no API yet (Interested only shows the
     * snackbar, Not interested hides the post from this feed with Undo).
     */
    private fun openOtherPostMenu(
        anchor: View,
        post: com.app.hihlo.model.home.response.Post
    ) {
        // Follow, Block and Report are about the creator, also on a repost.
        val userId = post.user_id.toString()
        val name = post.creatorDetail?.name
        val username = post.creatorDetail?.username
        val image = post.creatorDetail?.profile_image
        val isFollowing = post.is_follow == 1
        val ctx = requireContext()
        val who = (name?.takeIf { it.isNotBlank() } ?: username)
            ?.trim().orEmpty().ifEmpty { "this account" }
        com.app.hihlo.utils.PostOptionsMenu.show(
            anchor,
            com.app.hihlo.utils.PostOptionsMenu.Actions(
                onSave = { toggleSavedPost(post); updateActiveVideo() },
                isSaved = com.app.hihlo.utils.SavedStore.resolve(ctx, post.id, false, post.isSaved),
                onShare = { sharePost(post.asset_url.toString()) },
                onCopyLink = {
                    copyPostLink(post)
                    updateActiveVideo()
                },
                onInterested = {
                    updateActiveVideo()
                    com.app.hihlo.utils.PostOptionsMenu.snackbar(
                        requireActivity(), "We'll suggest more posts like this for 30 days.", onUndo = {}
                    )
                },
                onNotInterested = {
                    activeVideoHolder?.deactivateForScroll()
                    activeVideoHolder = null
                    val where = postAdapter.hidePost(post)
                    binding.rvPost.post { if (_binding != null && isResumed) updateActiveVideo() }
                    com.app.hihlo.utils.PostOptionsMenu.snackbar(
                        requireActivity(), "We'll suggest fewer posts like this.",
                        onUndo = if (where == null) null else ({
                            if (_binding != null) postAdapter.restorePost(post, where)
                        })
                    )
                },
                // Follow / Unfollow row (Ajay reference 2026-12-14): same API and
                // Unfollow confirm as the Follow pill on the post header.
                isFollowing = isFollowing,
                onFollowToggle = {
                    if (isFollowing) {
                        UnfollowUserDialog.show(ctx, username ?: name, image) { getSendUnFollow(userId) }
                    } else {
                        getSendFollow(userId)
                    }
                    updateActiveVideo()
                },
                onBlock = {
                    com.app.hihlo.utils.DeleteConfirmDialog.show(
                        ctx,
                        title = "Block $who?",
                        message = "They won't be able to find your profile, posts or story. They won't be notified that you blocked them.",
                        yesText = "Block",
                        iconRes = R.drawable.ic_confirm_block_white,
                        onDismissWithoutDelete = { updateActiveVideo() },
                        onYes = { openBlockFlagSheet("block", userId, "BlockBottomSheet") }
                    )
                },
                onReport = {
                    com.app.hihlo.utils.DeleteConfirmDialog.show(
                        ctx,
                        title = "Report $who?",
                        message = "Your report is anonymous. Next, choose why you are reporting this account.",
                        yesText = "Report",
                        iconRes = R.drawable.ic_confirm_report_white,
                        onDismissWithoutDelete = { updateActiveVideo() },
                        onYes = { openBlockFlagSheet("flag", userId, "FlagBottomSheet") }
                    )
                },
                onClosed = { updateActiveVideo() }
            )
        )
    }

    /** Copies the post's media link (there is no post web page / deep link yet). */
    private fun copyPostLink(post: com.app.hihlo.model.home.response.Post) {
        val raw = post.media?.firstOrNull()?.original_url ?: post.asset_url ?: return
        val url = if (raw.startsWith("http")) raw else "https://$raw"
        val cm = requireContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE)
            as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("Post link", url))
        // Android 13+ shows its own "Copied" confirmation.
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
            com.app.hihlo.utils.PostOptionsMenu.snackbar(requireActivity(), "Link copied")
        }
    }

    private fun openSideOptionsPopup(
        view: View,
        userId: String,
        profileName: String? = null,
        profileImage: String? = null,
        profileHandle: String? = null
    ) {
        // Instagram-style sheet: About this account / Block / Report (Block and Report
        // ask first, in the same popup design as Delete Story).
        com.app.hihlo.utils.FeedUserOptionsSheet.show(
            context = requireContext(),
            name = profileName,
            handle = profileHandle,
            profileImage = profileImage,
            onAboutAccount = {
                UserDataManager.postMainIsSetShow(requireContext(), true)
                findNavController().navigate(
                    HomeNewFragmentDirections.actionHomeNewFragmentToProfileFragment("0", userId)
                )
            },
            onBlockConfirmed = { openBlockFlagSheet("block", userId, "BlockBottomSheet") },
            onReportConfirmed = { openBlockFlagSheet("flag", userId, "FlagBottomSheet") },
            onClosed = {
                // User closed/cancelled the options
                updateActiveVideo()
            }
        )
    }

    /** Reason list + API call for Block ("block") or Report ("flag"). */
    private fun openBlockFlagSheet(screen: String, userId: String, tag: String) {
        val bottomSheetFragment = BlockFlagBottomSheet()
        bottomSheetFragment.arguments = Bundle().apply {
            putString("screen", screen)
            putString("userId", userId)
        }
        bottomSheetFragment.onBlockSuccessful = {
            bottomSheetFragment.dismiss()
            findNavController().popBackStack()
        }
        bottomSheetFragment.onBottomSheetDismissed = {
            updateActiveVideo()
        }
        bottomSheetFragment.show(requireActivity().supportFragmentManager, tag)
    }

    private fun setObserver() {
        // Instagram-style background upload: ring on the "My Story" avatar.
        BackgroundUploadManager.state.observe(viewLifecycleOwner) { state ->
            storiesHeaderAdapter.setUploadState(state as? BackgroundUploadManager.State.Active)
            if (state is BackgroundUploadManager.State.Active) askUploadNotificationPermission()
        }

        viewModel.getHomeLiveData().observe(viewLifecycleOwner) {
            binding.swipeRefresh.finishRefresh()
            when (it.status) {
                Status.SUCCESS -> {
                    postAdapter.showLoadingFooter(false)
                    binding.progressBar.visibility = View.GONE
                    Log.e("TAG", "HomeLiveData success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            if (it.data.payload.unreadNotificationCount == 0) {
                                binding.notificationDot.isVisible = false
                            } else {
                                binding.notificationDot.isVisible = true
                                binding.notificationDot.text =
                                    it.data.payload.unreadNotificationCount.toString()
                            }
                            viewModel.myStory = it.data.payload.my_story ?: MyStory()
                            viewModel.stories = it.data.payload.stories
                            isMediaUploaded = it.data.payload.is_story_uploaded
                            viewModel.isStoryUploaded = it.data.payload.is_story_uploaded
                            viewModel.profileImage = it.data.payload.myProfile.profileImage
                            val homeProfileImg = it.data.payload.myProfile.profileImage
                            if (!homeProfileImg.isNullOrBlank()) {
                                (activity as? HomeActivity)?.updateProfileImage(homeProfileImg)
                            }
                            //added later by manikant
                            /*_________________________________________________________________________*/
                            val currentLogin = Preferences.getCustomModelPreference<LoginResponse>(
                                requireContext(), LOGIN_DATA
                            )
                            if (currentLogin?.payload != null && it.data.payload.myProfile.isCreator != 0) {
                                currentLogin.payload.isCreator = it.data.payload.myProfile.isCreator
                                Preferences.setCustomModelPreference(
                                    requireContext(),
                                    LOGIN_DATA, currentLogin
                                )
                            }
                            /*_________________________________________________________________________*/

                            val rawPosts = it.data.payload.posts ?: emptyList()
                            viewModel.hasNextPage =
                                it.data.payload.pagination?.hasNextPage ?: rawPosts.isNotEmpty()
                            // Profile cover posts (is_cover) are never shown in the feed (Ajay, 2026-12-11).
                            val newPosts = rawPosts.filterNot { p -> com.app.hihlo.utils.CoverPost.isCover(p.is_cover) }

                            if (viewModel.currentPage == 1) {
                                viewModel.postsCache.clear()
                                viewModel.isRefreshing = false
                                viewModel.postsCache.addAll(newPosts)
                                postAdapter.setPosts(
                                    viewModel.postsCache,
                                    listOf(viewModel.myStory ?: MyStory()),
                                    viewModel.stories
                                )
                            } else {
                                if (newPosts.isNotEmpty()) {
                                    viewModel.postsCache.addAll(newPosts)
                                    postAdapter.addPosts(
                                        newPosts.toMutableList(),
                                        listOf(viewModel.myStory ?: MyStory()),
                                        viewModel.stories
                                    )
                                }
                            }
                            viewModel.isHomeDataLoaded = true
                            isLoadingMore = false
                            if (RTVariable.ISHOMECLICKED) {
                                RTVariable.ISHOMECLICKED = false
                                (binding.rvPost.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(
                                    0,
                                    0
                                )
                                binding.rvPost.scrollToPosition(0)
                            }
                            binding.progressBar.visibility = View.GONE
                            //added later
                            binding.rvPost.post {
                                if (!isAdded || _binding == null) return@post
                                updateActiveVideo()
                            }
                        } else {
                            //Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT).show()
                            isLoadingMore = false  // ← Reset on error too
                            binding.progressBar.visibility = View.GONE
                        }
                    } else {
                        isLoadingMore = false
                        binding.progressBar.visibility = View.GONE
                    }
                }

                Status.LOADING -> {
                    if (viewModel.currentPage > 1) {
                        postAdapter.showLoadingFooter(true)
                    }
                }

                Status.ERROR -> {
                    isLoadingMore = false
                    postAdapter.showLoadingFooter(false)
                    binding.progressBar.visibility = View.GONE
                }
            }
        }

        viewModel.setRemoveCoverApi().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            val loginUserId = Preferences.getCustomModelPreference<LoginResponse>(
                                requireContext(),
                                LOGIN_DATA
                            )?.payload?.userId.toString()

                            // Remove previous cover
                            // The feed can show only part of postsCache (Choose feed), so
                            // posts are matched by object, not by index.
                            val oldCover = viewModel.postsCache.firstOrNull { post ->
                                post.user_id.toString() == loginUserId && post.is_cover == "TRUE"
                            }
                            if (oldCover != null) {
                                oldCover.is_cover = "FALSE"
                                postAdapter.refreshPost(oldCover)
                            }

                            // Set new cover (the shown post at that position; same object as in postsCache)
                            postAdapter.updateCover(coverPostPosition, coverPostIsCover)
                        }
                    }
                }

                Status.LOADING -> {
                }

                Status.ERROR -> {
                }
            }
        }

        viewModel.addStoryLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Add story success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            val uploadedStoryCount = it.data.payload?.uploadedStoryCount
                            Toast.makeText(
                                requireContext(),
                                "Your Story Uploaded Successfully",
                                Toast.LENGTH_SHORT
                            ).show()
                            hitServiceListApi(viewModel.currentPage, selectedGender)
                        } else {
                            Toast.makeText(
                                requireContext(),
                                "${it.data.message}",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT)
                            .show()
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
                        Toast.makeText(
                            requireContext(),
                            "Your Video Uploaded Successfully",
                            Toast.LENGTH_SHORT
                        ).show()
                        hitServiceListApi(1, selectedGender)
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT)
                            .show()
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
                        Toast.makeText(
                            requireContext(),
                            "Your Post Uploaded Successfully",
                            Toast.LENGTH_SHORT
                        ).show()
                        hitServiceListApi(1, selectedGender)
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT)
                            .show()
                    }
                }

                Status.LOADING -> {}
                Status.ERROR -> Log.e("TAG", "Post upload error: ${it.message}")
            }
        }

        viewModel2.getLikeReelLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Post like success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
//                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT).show()
                        } else {
//                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        //Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }
                }

                Status.LOADING -> {
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                }
            }
        }

        viewModel2.getReelCommentsLiveData().observe(viewLifecycleOwner) {

            when (it.status) {

                Status.SUCCESS -> {

                    if (it.data?.code == 200) {

                        val newPayload = it.data.payload ?: return@observe

                        when {

                            isCommentPosted -> {

                                isCommentPosted = false

                                viewModel2.commentPayloadCache = newPayload

                                CommentPrefs.savePayload(
                                    requireContext(),
                                    postId.toIntOrNull() ?: 0,
                                    newPayload
                                )

                                if (::commentsBottomSheetFragment.isInitialized &&
                                    commentsBottomSheetFragment.isAdded
                                ) {
                                    commentsBottomSheetFragment.updateComments(newPayload)
                                }
                            }

                            isLoadMore -> {

                                isLoadMore = false

                                val oldPayload =
                                    viewModel2.commentPayloadCache
                                        ?: CommentPrefs.getPayload(
                                            requireContext(),
                                            postId.toIntOrNull() ?: 0
                                        )

                                if (oldPayload != null) {

                                    val (mergedList, newItemsOnly) =
                                        CommentPrefs.mergeComments(
                                            oldPayload.comments ?: emptyList(),
                                            newPayload.comments ?: emptyList()
                                        )

                                    val updatedPayload = oldPayload.copy(
                                        comments = mergedList
                                    )

                                    viewModel2.commentPayloadCache = updatedPayload

                                    CommentPrefs.savePayload(
                                        requireContext(),
                                        postId.toIntOrNull() ?: 0,
                                        updatedPayload
                                    )

                                    if (::commentsBottomSheetFragment.isInitialized &&
                                        commentsBottomSheetFragment.isAdded
                                    ) {

                                        if (newItemsOnly.isNotEmpty()) {
                                            commentsBottomSheetFragment.appendComments(newItemsOnly)
                                        } else {
                                            Log.e("PAGINATION", "No new items to append")
                                        }
                                    }

                                } else {
                                    viewModel2.commentPayloadCache = newPayload
                                    CommentPrefs.savePayload(
                                        requireContext(),
                                        postId.toIntOrNull() ?: 0,
                                        newPayload
                                    )
                                }
                            }

                            else -> {

                                viewModel2.commentPayloadCache = newPayload
                                CommentPrefs.clear(requireContext())
                                CommentPrefs.savePayload(
                                    requireContext(),
                                    postId.toIntOrNull() ?: 0,
                                    newPayload
                                )

                                openCommentsBottomSheet(newPayload)
                            }
                        }
                    }
                }

                Status.LOADING -> {}

                Status.ERROR -> {
                    Log.e("TAG", "Error: ${it.message}")
                }
            }
        }

        viewModel2.getPostCommentLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Reel home post comment success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            isCommentPosted = true
                            postAdapter?.updateCommentCount(positionToComment)
                            viewModel2.hitGetReelCommentsApi(
                                "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                                    requireContext(),
                                    LOGIN_DATA
                                )?.payload?.authToken, postId, "1", "10"
                            ) // Initial call with page 1, limit 10
                            hitServiceListApi(viewModel.currentPage, 0)
                        } else {
                            //Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        //Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }
                    //ProcessDialog.dismissDialog(true)
                }

                Status.LOADING -> {
                    //ProcessDialog.showDialog(requireContext(), true)
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    //ProcessDialog.dismissDialog(true)
                }
            }
        }

        viewModel2.getReplyToCommentLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Reel reply to comment success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            isCommentPosted = true
                            viewModel2.hitGetReelCommentsApi(
                                "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                                    requireContext(),
                                    LOGIN_DATA
                                )?.payload?.authToken, postId, "1", "10"
                            ) // Initial call with page 1, limit 10
                        } else {
                            //Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        //Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }
                    //ProcessDialog.dismissDialog(true)
                }

                Status.LOADING -> {
                    //ProcessDialog.showDialog(requireContext(), true)
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    //ProcessDialog.dismissDialog(true)
                }
            }
        }

        viewModel2.getDeletePostLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "delete post success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            //findNavController().popBackStack()
                        } else {
                            //Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        //Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }
                    //ProcessDialog.dismissDialog(true)
                }

                Status.LOADING -> {
                    //ProcessDialog.showDialog(requireContext(), true)
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    //ProcessDialog.dismissDialog(true)
                }
            }
        }

        viewModel3.getFollowUserLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "follow user success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                        } else {
                        }
                    } else {
                    }
                }

                Status.LOADING -> {
                }

                Status.ERROR -> {
                }
            }
        }

        viewModel3.getUnfollowUserLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "follow user success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                        } else {
                        }
                    } else {
                    }
                }

                Status.LOADING -> {
                }

                Status.ERROR -> {
                }
            }
        }

        viewModel4.getCoinDetailsLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "coins details success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        totalAvailableCoins = it.data.payload.coins
                    } else {
                        //Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }
                    //ProcessDialog.dismissDialog(true)
                }

                Status.LOADING -> {
                    //ProcessDialog.showDialog(requireContext(), true)
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    //ProcessDialog.dismissDialog(true)
                }
            }
        }

        viewModel4.getSendGiftLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "sent coins user success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        com.app.hihlo.utils.CoinsSentPopup.showAfterGift(requireContext(), it.data?.payload?.gift?.coins, it.data?.payload?.gift?.recipientName)
//                        Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT).show()
                    } else {
                        //Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }
                    //ProcessDialog.dismissDialog(true)
                }

                Status.LOADING -> {
                    //ProcessDialog.showDialog(requireContext(), true)
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    //ProcessDialog.dismissDialog(true)
                }
            }
        }

        com.app.hihlo.utils.StorySeen.changes.observe(viewLifecycleOwner) {
            showStories()
            postAdapter.refreshStoryRings()
        }

        viewModel5.getStatusLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Status success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            statusListGlobal = it.data.payload
                            RTVariable.statusListGlobal = statusListGlobal
                            showStories()
                        }
                    }
                }

                Status.LOADING -> {
                }

                Status.ERROR -> {
                }
            }
        }
    }

    override fun onAttach(context: Context) {
        super.onAttach(context)
        // Safe cast – only HomeActivity implements it
        scrollListener = context as? ScrollDirectionListener
    }

    override fun onDetach() {
        super.onDetach()
        scrollListener = null
    }

    override fun onPause() {
        super.onPause()
        feedMenu?.dismiss()
        keepChosenFeedChanges()
        Log.d(
            "EXO_DEBUG",
            "HOME onPause -> activeHolder=${activeVideoHolder?.hashCode()}"
        )

        releaseAllVisibleVideoPlayers()
        BackgroundUploadManager.finishedListener = null
        uploadDoneDialog?.dismiss()
        uploadDoneDialog = null


        viewModel.isHomeDataLoaded = true
        UserDataManager.setHomeScrollPosition(requireContext(), RTVariable.SCROLL_POS)
        UserDataManager.setHomeScrollYPosition(requireContext(), RTVariable.OFF_SET)
    }

    override fun onResume() {
        super.onResume()
        showStories()
        // Back on Home from an upload screen: the feed video may play again.
        holdFeedVideoForUpload = false
        // Home shows the "Upload Done" card itself while it is on screen.
        BackgroundUploadManager.finishedListener = { finished -> onUploadFinished(finished) }
        (requireActivity() as? HomeActivity)?.let { it.animateShowBottomNav(); it.setHomeBottomBarHidden(false) }
        binding.root.post { padFeedForBottomBar() }
        // Coming back: header and bottom bar both start visible (they move together).
        if (isHeaderHidden) {
            isHeaderHidden = false
            binding.appBar.animate().cancel()
            binding.appBar.translationY = 0f
        }
        binding.rvPost.post { updateStatusButton() }
        // Back on Home after going elsewhere: the feed filter was reset to All (Ajay 2026-12-10).
        if (::postAdapter.isInitialized && postAdapter.feedType != viewModel.feedType) {
            applyFeedType(viewModel.feedType)
        }
        val scrollPos = UserDataManager.getHomeScrollPosition(requireContext())
        val scrollOffsetY = UserDataManager.getHomeScrollYPosition(requireContext())
        if (scrollPos > 0 || scrollOffsetY != 0) {
            (binding.rvPost.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(
                scrollPos,
                scrollOffsetY
            )
        }

        if (RTVariable.REOPEN_GALLERY_ON_BACK) {
            RTVariable.REOPEN_GALLERY_ON_BACK = false
            if (RTVariable.REOPEN_GALLERY_TYPE == "post") {
                openPostImagePicker()
            } else if (RTVariable.REOPEN_GALLERY_TYPE == "reel") {
                openVideoPicker()
            }
        }

        if (UserDataManager.get_postCommentShow(requireContext())) {
            binding.progressBar.visibility = View.GONE
            UserDataManager.postCommentIsShow(requireContext(), false)
            val cached = CommentPrefs.get2Payload(requireContext())

            if (cached != null) {
                viewModel2.commentPayloadCache = cached
                RTVariable.IS_FROM_RESUME = true
                openCommentsBottomSheet(cached)
            }
        }

        if (UserDataManager.get_postMainIsShow(requireContext())) {
            binding.progressBar.visibility = View.GONE
            UserDataManager.postMainIsSetShow(requireContext(), false)
        }
        if (RTVariable.IS_STORY_UPDATED_FROM_PROFILE) {
            RTVariable.IS_STORY_UPDATED_FROM_PROFILE = false
            refreshData()
        }

//        updateActiveVideo()
        binding.rvPost.post {
            updateActiveVideo()
        }

        if (isShareActivityOpen) {
            isShareActivityOpen = false
            updateActiveVideo()
        }
    }

    private fun openCommentSheet() =
        childFragmentManager.findFragmentByTag("RoundedBottomSheet") as? CommentReelBottomSheet

    private fun openCommentsBottomSheet(payload: Payload) {
        if (!isAdded || context == null || activity == null) return
        try {
            val fm = childFragmentManager
            val existing = fm.findFragmentByTag("RoundedBottomSheet")
                ?: parentFragmentManager.findFragmentByTag("RoundedBottomSheet")
                ?: activity?.supportFragmentManager?.findFragmentByTag("RoundedBottomSheet")
            if (existing != null && existing.isAdded) {
                if (existing is CommentReelBottomSheet) {
                    existing.updateComments(payload)
                }
                return
            }
            commentsBottomSheetFragment = CommentReelBottomSheet().apply {
                arguments = Bundle().apply {
                    putParcelable("comments", payload)
                    putParcelableArrayList("stories", ArrayList(viewModel.stories ?: emptyList()))
                    putParcelable("myStory", viewModel.myStory)
                    // Comments turned off on this post (Ajay 2026-12-15): no input box.
                    putBoolean("comments_off", com.app.hihlo.utils.CommentsOff.isOff(
                        context, com.app.hihlo.utils.CommentsOff.KIND_POST,
                        RTVariable.POST_ID.toIntOrNull() ?: commentPost?.id,
                        commentPost?.takeIf { it.id == RTVariable.POST_ID.toIntOrNull() }?.isCommentOff
                    ))
                    // "<Name> has turned off comments for this post." (Ajay 2026-12-16)
                    putString("comments_off_owner", commentPost?.creatorDetail?.name?.takeIf { it.isNotBlank() }
                        ?: commentPost?.creatorDetail?.username)
                    putString("comments_off_kind", "post")
                    putBoolean("is_post", true)
                    CommentMediaHeader.putPost(this@HomeNewFragment.requireContext(), this, commentPost, commentHeaderImage, withMedia = false)
                }
                // Header of the sheet: same API and Unfollow confirm as the post's Follow pill.
                onFollowAction = {
                    commentPost?.let { p ->
                        val userId = p.user_id.toString()
                        val following = arguments?.getInt("is_following") == 1
                        if (!following) getSendFollow(userId)
                        else UnfollowUserDialog.show(
                            requireContext(), p.creatorDetail?.username ?: p.creatorDetail?.name, p.creatorDetail?.profile_image
                        ) { getSendUnFollow(userId) }
                    }
                }
                // Gift next to the comment box (Ajay reference 2026-12-11): same coins sheet as the post's gift.
                onGiftAction = {
                    commentPost?.let { p ->
                        this@HomeNewFragment.openCoinsBottomSheet(
                            p.id ?: 0,
                            p.user_id ?: 0,
                            p.creatorDetail?.name ?: p.creatorDetail?.username ?: ""
                        )
                    }
                }
                onCommentAction = { result ->
                    isCommentPosted = true // Set flag before post
                    viewModel2.hitPostCommentApi(
                        "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                            requireContext(),
                            LOGIN_DATA
                        )?.payload?.authToken, result, postId
                    )
                }
                onReplyAction = { result ->
                    isCommentPosted = true // Assuming same flag for reply, adjust if separate
                    viewModel2.hitReplyToCommentsApi(
                        "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                            requireContext(),
                            LOGIN_DATA
                        )?.payload?.authToken, result, postId
                    )
                }
                onLoadMore = { page, limit ->
                    isLoadMore = true // Set flag before load more API call
                    viewModel2.hitGetReelCommentsApi(
                        "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                            requireContext(),
                            LOGIN_DATA
                        )?.payload?.authToken, postId, page.toString(), limit.toString()
                    )
                }

                onBottomSheetDismissed = {
                    updateActiveVideo()
                }
            }
            commentsBottomSheetFragment.show(
                fm,
                "RoundedBottomSheet"
            )
        } catch (e: Exception) {
            Log.e("TAG", "openCommentsBottomSheet error", e)
        }
    }

    fun openPostImagePicker() {
        if (Preferences.getCustomModelPreference<LoginResponse>(
                requireContext(),
                LOGIN_DATA
            )?.payload?.isCreator == 1
        ) {
            RTVariable.SELECT_OPTION = false
            selectedBottomSheetType = "post"
            holdFeedVideo()

            val bottomSheet = NewPostPickerBottomsheet()
            bottomSheet.onTabSelected = { tab ->
                when (tab) {
                    "post" -> openPostImagePicker()
                    "story" -> openStoryPicker()
                    "reel" -> openVideoPicker()
                }
            }

            isUploadBottomSheetOpen = true

            bottomSheet.setOnDismissListener {
                isUploadBottomSheetOpen = false
                releaseUploadHoldSoon()

                if (!isOpeningMediaEditor) {
                    if (!isAdded || _binding == null) return@setOnDismissListener

                    binding.rvPost.post {
                        if (!isAdded || _binding == null) return@post

                        updateActiveVideo()

                        binding.rvPost.doOnNextLayout {
                            if (!isAdded || _binding == null) return@doOnNextLayout

                            updateActiveVideo()
                        }
                    }
                }
            }
            bottomSheet.setOnVideoPickedListener { uri, headline ->
                isOpeningMediaEditor = true
                activeVideoHolder?.pauseVideo()

                RTVariable.HEADLINE_CAPTION = headline
                UserPreference.seletedUri = uri
                UserPreference.selectedMediaList = mutableListOf(uri)
                UserPreference.selectedMediaToUpload = selectedBottomSheetType
                UserPreference.selectedMediaType = "V"
                UserPreference.mediaUploadSource = "home"
                // Same Instagram editor as stories and reels (9:16 card, tools, trim + Next).
                openPostEditor(uri, isVideo = true)
            }

            bottomSheet.setOnMediaSelectedListener { uri, type, ratio ->
                val resultUri = uri.toUri()
                if (resultUri.scheme == null || resultUri.path == null) {
                    Toast.makeText(requireContext(), "Invalid image", Toast.LENGTH_SHORT).show()
                    return@setOnMediaSelectedListener
                }
                UserPreference.seletedUri = resultUri
                UserPreference.selectedMediaList = mutableListOf(resultUri)
                UserPreference.selectedMediaToUpload = selectedBottomSheetType
                UserPreference.selectedMediaType = "I"
                UserPreference.mediaUploadSource = "home"
                isOpeningMediaEditor = true
                activeVideoHolder?.pauseVideo()
                openPostEditor(resultUri, isVideo = false)
            }
            bottomSheet.setOnMultiMediaSelectedListener { uris ->
                UserPreference.selectedMediaList = uris.toMutableList()
                UserPreference.seletedUri = uris.first()
                UserPreference.selectedMediaToUpload = selectedBottomSheetType
                UserPreference.selectedCropRatio = 1
                UserPreference.selectedMediaType = "I"
                UserPreference.mediaUploadSource = "home"

                findNavController().navigate(R.id.addReelFragment)
            }
            bottomSheet.show(parentFragmentManager, "ImageFilePickerBottomSheet")
        } else {
            Utils.showCustom_Snackbar(
                requireActivity().findViewById(android.R.id.content),
                "You are not a creator"
            )
        }
    }

    fun openVideoPicker() {
        isUploadBottomSheetOpen = true
        holdFeedVideo()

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
            bottomSheet.onTabSelected = { tab ->
                when (tab) {
                    "post" -> openPostImagePicker()
                    "story" -> openStoryPicker()
                    "reel" -> openVideoPicker()
                }
            }

            bottomSheet.setOnDismissListener {
                isUploadBottomSheetOpen = false
                releaseUploadHoldSoon()
            }

            bottomSheet.setOnEditedMediaListener { uri, type, headline ->
                val mediaType = type
                val contentUri = Uri.parse(uri)
                RTVariable.HEADLINE_CAPTION = headline
                val pendingExport = BackgroundUploadManager.takePendingExport()
                if (pendingExport != null) {
                    // Edited video: convert + upload in the background.
                    uploadExportedVideo(pendingExport, "reel")
                    return@setOnEditedMediaListener
                }
                Handler(Looper.getMainLooper()).post {
                    val file = getCacheFileFromContentUri(contentUri)
                    val typeCode = if (mediaType == "video") "V" else "I"
                    file?.let { uploadImage(it, typeCode, "reel") }
                }
            }
            bottomSheet.show(parentFragmentManager, "VideoPickerBottomSheet")
        } else {
            isUploadBottomSheetOpen = false
            releaseUploadHoldSoon()
            Utils.showCustom_Snackbar(
                requireActivity().findViewById(android.R.id.content),
                "You are not a creator"
            )
        }
    }

    private var uploadDoneDialog: android.app.Dialog? = null

    /** Called by [BackgroundUploadManager] when a job ends. Returns true if shown here. */
    private fun onUploadFinished(finished: BackgroundUploadManager.Finished): Boolean {
        if (!isAdded || view == null || !isResumed) return false
        if (!finished.success) return false // error: toast + notification
        storiesHeaderAdapter.showUploadCompleted()
        showUploadDoneCard(finished.uploadType)
        return true
    }

    /** "Upload Done ✓ Your Reel has been uploaded" card from the design. */
    private fun showUploadDoneCard(uploadType: String) {
        uploadDoneDialog?.dismiss()
        val what = when (uploadType) {
            "status" -> "Story"
            "reel" -> "Clip"
            BackgroundUploadManager.TYPE_THOUGHT -> "Thought"
            else -> "Post"
        }
        val dialog = android.app.Dialog(requireContext())
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.dialog_upload_done)
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
            setDimAmount(0f)
            // Doesn't block the feed: taps outside go to the app.
            addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
            setGravity(android.view.Gravity.CENTER)
        }
        dialog.findViewById<android.widget.TextView>(R.id.tvMessage).text =
            "Your $what has been uploaded"
        dialog.setOnDismissListener { if (uploadDoneDialog === dialog) uploadDoneDialog = null }
        uploadDoneDialog = dialog
        dialog.show()
        dialog.findViewById<View>(R.id.ivDone)?.apply {
            scaleX = 0.4f
            scaleY = 0.4f
            animate().scaleX(1f).scaleY(1f).setDuration(350)
                .setInterpolator(android.view.animation.OvershootInterpolator()).start()
        }
        view?.postDelayed({ if (uploadDoneDialog === dialog) dialog.dismiss() }, 2500)
    }

    fun getSelectedTheStory(option: Int, value: StoryUser, position: Int, itemView: View) {
        if (option == com.app.hihlo.ui.HomeNew.adapter.StatusAdapter.OPEN_UPLOAD_PREVIEW) {
            // Tapped own avatar while uploading: "Adding to story • x%" screen.
            activeVideoHolder?.pauseVideo()
            startActivity(
                Intent(requireContext(), com.app.hihlo.upload.UploadPreviewActivity::class.java)
                    .putExtra(com.app.hihlo.upload.UploadPreviewActivity.EXTRA_HAS_OLD_STORIES, value.isStoriesUploaded)
            )
            requireActivity().overridePendingTransition(R.anim.slide_up, 0)
            return
        }
        if (option == 2) {
            val imageView: View = if (position == 0) {
                itemView.findViewById<View>(R.id.myStoryImageView)
            } else {
                itemView.findViewById<View>(R.id.otherStoryImageview)
            }
            val location = IntArray(2)
            imageView.getLocationOnScreen(location)

            val centerX = location[0] + imageView.width / 2
            val centerY = location[1] + imageView.height / 2

            val intent = Intent(requireContext(), PlayStatusActivity::class.java).apply {
                // By person, not by place in the row: the order can have changed since.
                val index = RTVariable.statusListGlobal.indexOfFirst { it.user_id == value.user_id }
                putExtra("play_position", if (index >= 0) index else position)
                putExtra("story_list", Gson().toJson(RTVariable.statusListGlobal))
                putExtra("is_play_single", false)
                putExtra("user_id", "")

                putExtra("start_x", centerX)
                putExtra("start_y", centerY)
                putExtra("start_width", imageView.width)
                putExtra("start_height", imageView.height)
            }
            startActivity(intent)
            requireActivity().overridePendingTransition(R.anim.slide_up, 0)
        }
        if (option == 3) {
            holdFeedVideo()
            // Upload menu from the design: Thought / Post / Story / Clip, under the Upload button.
            com.app.hihlo.utils.UploadMenuPopup(
                context = requireContext(),
                anchor = itemView,
                placement = com.app.hihlo.utils.UploadMenuPopup.Placement.BELOW,
                onThought = { openThoughtComposer() },
                onPost = { openPostImagePicker() },
                onStory = { openStoryPicker() },
                onClip = { openVideoPicker() },
                // Used to call updateActiveVideo() here, which restarted the video
                // right before the chosen gallery opened (Ajay: kept playing).
                onDismiss = { releaseUploadHoldSoon() }
            ).show()
        }
    }

    /** Thought (text post) composer from the Thought Flow design; the feed reloads after posting. */
    private fun openThoughtComposer() {
        holdFeedVideo()
        thoughtComposerOpen = true
        val dialog = ThoughtComposer.show(requireActivity()) {
            // Upload runs in the background; show the avatar ring at the top like
            // other uploads. The feed reloads when it finishes (IS_MEDIA_UPLOADED).
            if (isAdded && _binding != null) {
                (binding.rvPost.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(0, 0)
            }
        }
        dialog.setOnDismissListener {
            thoughtComposerOpen = false
            releaseUploadHoldSoon()
        }
    }

    /** Story gallery (Home "+" -> Story, or the STORY tab of the New post picker). */
    private fun openStoryPicker() {
        isUploadBottomSheetOpen = true
        holdFeedVideo()
        // Story
        if (Preferences.getCustomModelPreference<LoginResponse>(
                requireContext(),
                LOGIN_DATA
            )?.payload?.isCreator == 1
        ) {
            viewLifecycleOwner.lifecycleScope.launch {
                val canUploadStory = isStoryLimitReached()

                if (canUploadStory) {
                    RTVariable.SELECT_OPTION = true
                    selectedBottomSheetType = "status"

                    // Same picker as Post, in Story mode.
                    val bottomSheet = NewPostPickerBottomsheet()
                    bottomSheet.pickerMode = NewPostPickerBottomsheet.MODE_STATUS
                    bottomSheet.backgroundConvert = true
                    bottomSheet.onTabSelected = { tab ->
                        when (tab) {
                            "post" -> openPostImagePicker()
                            "story" -> openStoryPicker()
                            "reel" -> openVideoPicker()
                        }
                    }

//                                isUploadBottomSheetOpen = true

                    bottomSheet.setOnDismissListener {
                        isUploadBottomSheetOpen = false
                        releaseUploadHoldSoon()
                    }

                    bottomSheet.setOnEditedMediaListener { uri, type, headline ->
                        val mediaType = type
                        val contentUri = Uri.parse(uri)
                        RTVariable.HEADLINE_CAPTION = headline
                        val pendingExport = BackgroundUploadManager.takePendingExport()
                        if (pendingExport != null) {
                            // Edited video: convert + upload in the background.
                            uploadExportedVideo(pendingExport, "status")
                            return@setOnEditedMediaListener
                        }
                        Handler(Looper.getMainLooper()).post {
                            val file = getCacheFileFromContentUri(contentUri)
                            val typeCode = if (mediaType == "video") "V" else "I"
                            file?.let { uploadImage(it, typeCode, "status") }
                        }
                    }
                    bottomSheet.show(parentFragmentManager, "FilePickerBottomSheet")
                } else {
                    isUploadBottomSheetOpen = false
                    releaseUploadHoldSoon()

                    Utils.showCustom_Snackbar(
                        requireActivity().findViewById(android.R.id.content),
                        "You can upload 4 stories in 24 hours"
                    )
                }
            }
        } else {
            isUploadBottomSheetOpen = false
            releaseUploadHoldSoon()
            Utils.showCustom_Snackbar(
                requireActivity().findViewById(android.R.id.content),
                "You are not a creator"
            )
        }
    }

    private suspend fun isStoryLimitReached(): Boolean {
        return try {

            val response = RetrofitBuilder.apiService.getStoryUploadStatus(
                token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                    requireContext(),
                    LOGIN_DATA
                )?.payload?.authToken
            )

            if (response.status == 1 && response.code == 200) {

                val remainingStories = response.payload?.remainingStories ?: 0

                RTVariable.STORY_UPLOAD_LIMIT = remainingStories

                Log.e("STORY LIMIT", "STORY LIMIT >>> $remainingStories")

                // true when user can upload more stories
                remainingStories > 0

            } else {
                false
            }

        } catch (e: Exception) {
            e.printStackTrace()
            false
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
                        // The DATA path is often not readable on Android 11+
                        // (photo picker / partial media access): copy instead.
                        val direct = filePath?.let { path -> File(path) }
                        if (direct != null && direct.isFile && direct.canRead() && direct.length() > 0L) {
                            return direct
                        }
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
                    findNavController().navigate(R.id.action_homeNewFragment_to_addReelFragment)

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

                        UserPreference.seletedUri = resultUri
                        UserPreference.selectedMediaToUpload = selectedBottomSheetType
                        UserPreference.selectedCropRatio = selectedRatio
                        Log.i("TAG", "postratio: ${UserPreference.selectedCropRatio}")

                        findNavController().navigate(R.id.action_homeNewFragment_to_addReelFragment)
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


    private fun uploadImage(
        imageFile: File,
        assetType: String,
        uploadType: String = selectedBottomSheetType
    ) {
        val caption = RTVariable.HEADLINE_CAPTION
        RTVariable.HEADLINE_CAPTION = ""

        // A new upload while another runs is queued by BackgroundUploadManager
        // (it used to be refused here, and the user's post was lost).

        // The media and its cover go straight to the multipart API, once.
        // (They used to be uploaded to S3/Bunny first, and that URL was unused.)
        // Video: thumbnail as before. Image: thumbnail only for reel / post (not story).
        val needsImageThumb = assetType == "I" && (uploadType == "reel" || uploadType == "post")
        var thumbnail = File("")
        if (assetType == "V" || needsImageThumb) {
            val coverFile = if (assetType == "I") {
                // Image: build a small JPEG thumbnail from the image itself
                ImageThumbnailUtils.createImageThumbnail(requireContext(), imageFile)
            } else {
                // Video: user-picked cover, else frame extracted from video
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
                    requireContext(),
                    imageFile.absolutePath,
                    null,
                    coverFile.absolutePath
                )
                thumbnail = coverFile
            }
        }

        Log.e(
            "Upload>>",
            "name=${imageFile.name} mime=${MultipartUtils.getMimeType(imageFile)}" +
                    " size=${imageFile.length()}"
        )
        when (uploadType) {
            "reel" -> uploadReel(listOf(imageFile), caption, thumbnail, assetType)
            "post" -> uploadPost(listOf(imageFile), caption, thumbnail, assetType)
            else -> uploadStory(listOf(imageFile), caption)
        }
    }

    // uploadStory(listOf(imageFile), caption)
    private fun uploadStory(mediaFiles: List<File>, caption: String) {
        val authToken = "Bearer " + Preferences
            .getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)
            ?.payload?.authToken
        val assetType = MultipartUtils.resolveAssetType(mediaFiles)
        val appContext = requireContext().applicationContext
        startBackgroundUpload("status", previewOf(mediaFiles)) { onProgress ->
            val response = ApiRepository().addStoryApiMultiPart(
                authToken,
                assetType,
                caption,
                mediaFiles,
                onProgress
            )
            val ok = response.status == 1 && response.code == 200
            // Story Settings > Save to phone (phone-only setting).
            if (ok) com.app.hihlo.utils.StorySettingsPrefs.saveUploadedStoryIfWanted(
                appContext, mediaFiles.firstOrNull(), assetType == "V"
            )
            BackgroundUploadManager.Outcome(
                success = ok,
                message = response.message
            )
        }
    }

    private fun uploadReel(mediaFiles: List<File>, caption: String, thumbnail: File, knownType: String? = null) {
        val authToken = "Bearer " + Preferences
            .getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)
            ?.payload?.authToken
        // The editor knows it is a video; the file name may not say so.
        val assetType = if (knownType == "V") "V" else MultipartUtils.resolveAssetType(mediaFiles)
        startBackgroundUpload("reel", previewOf(mediaFiles)) { onProgress ->
            val response = ApiRepository().addReelApiMultiPart(
                authToken,
                assetType,
                caption,
                thumbnail,
                mediaFiles,
                onProgress
            )
            BackgroundUploadManager.Outcome(
                success = response.status == 1 && response.code == 200,
                message = response.message
            )
        }
    }

    private fun uploadPost(mediaFiles: List<File>, caption: String, thumbnail: File = File(""), knownType: String? = null) {
        val authToken = "Bearer " + Preferences
            .getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)
            ?.payload?.authToken


        // The editor knows it is a video; the file name may not say so.
        val assetType = if (knownType == "V") "V" else MultipartUtils.resolveAssetType(mediaFiles)
        val postHeightSize = UserPreference.selectedCropRatio
        startBackgroundUpload("post", previewOf(mediaFiles)) { onProgress ->
            val response = ApiRepository().addPostApiMultiPart(
                authToken,
                assetType,
                caption,
                postHeightSize,
                thumbnail,
                mediaFiles,
                onProgress
            )
            BackgroundUploadManager.Outcome(
                success = response.status == 1 && response.code == 200,
                message = response.message
            )
        }
    }

    /**
     * Story / Video picked and edited in ImageVideoConverter: render the edit
     * (Converting...) and then upload it (Uploading...) in the background.
     */
    private fun uploadExportedVideo(spec: VideoExportSpec, uploadType: String) {
        com.app.hihlo.upload.ExportedVideoUpload.start(requireContext(), spec, uploadType)
        (binding.rvPost.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(0, 0)
    }

    private fun previewOf(files: List<File>): BackgroundUploadManager.Preview? =
        files.firstOrNull()?.let {
            BackgroundUploadManager.Preview(it.absolutePath, MultipartUtils.isVideo(it))
        }

    /**
     * Single photo / video post: opens the same Instagram-style editor as
     * stories and reels. The result comes back to [postEditorLauncher].
     */
    private fun openPostEditor(uri: Uri, isVideo: Boolean) {
        UserPreference.selectedMediaToUpload = "post"
        // Default only: a post video picks its ratio on the ratio page (ImageVideoConverter).
        UserPreference.selectedCropRatio = 3
        val intent = Intent(requireContext(), com.app.hihlo.imageVideoConverter.ImageVideoConverter::class.java).apply {
            putExtra("uri", uri.toString())
            putExtra("isVideo", isVideo)
            putExtra(com.app.hihlo.imageVideoConverter.ImageVideoConverter.EXTRA_BACKGROUND_CONVERT, true)
        }
        postEditorLauncher.launch(intent)
    }

    private val postEditorLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        isOpeningMediaEditor = false
        if (result.resultCode == com.app.hihlo.imageVideoConverter.ImageVideoConverter.RESULT_BACK_TO_PICKER) {
            // Back from the post video ratio page: open the gallery again (same as photos).
            if (isAdded && _binding != null) openPostImagePicker()
            return@registerForActivityResult
        }
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val data = result.data
        val uriString = data?.getStringExtra(com.app.hihlo.ui.profile.fragment.ProfileFragment.EXTRA_CROPPED_URI)
            ?: data?.getStringExtra("uri")
        val type = data?.getStringExtra("type") ?: ""
        val headline = data?.getStringExtra("headline_caption") ?: ""
        data?.getStringExtra("cover_path")?.takeIf { it.isNotEmpty() }?.let { RTVariable.COVER_PHOTO_PATH = it }
        data?.getStringExtra("cover_uri")?.takeIf { it.isNotEmpty() }?.let { RTVariable.COVER_PHOTO_URI = it }
        RTVariable.HEADLINE_CAPTION = headline
        val pendingExport = BackgroundUploadManager.takePendingExport()
        if (pendingExport != null) {
            uploadExportedVideo(pendingExport, "post")
            return@registerForActivityResult
        }
        if (uriString.isNullOrEmpty()) return@registerForActivityResult
        Handler(Looper.getMainLooper()).post {
            val file = getCacheFileFromContentUri(uriString.toUri())
            val typeCode = if (type == "video") "V" else "I"
            file?.let { uploadImage(it, typeCode, "post") }
        }
    }

    private val uploadNotificationPermission = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { /* Upload runs either way; this only lets the progress show in the notification. */ }

    /**
     * Android 13+: the upload progress notification (seen when the app is in
     * the background, like Instagram) needs the notification permission.
     * Asked once per app run, when an upload starts.
     */
    private fun askUploadNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) return
        if (askedUploadNotificationPermission) return
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            requireContext(), android.Manifest.permission.POST_NOTIFICATIONS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) return
        askedUploadNotificationPermission = true
        try {
            uploadNotificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } catch (e: Exception) {
            Log.w("HomeNewFragment", "notification permission request failed", e)
        }
    }

    /** Runs the upload in the background; progress shows on the My Story avatar. */
    private fun startBackgroundUpload(
        uploadType: String,
        preview: BackgroundUploadManager.Preview?,
        call: suspend (onProgress: (Int) -> Unit) -> BackgroundUploadManager.Outcome
    ) {
        val started = BackgroundUploadManager.start(requireContext(), uploadType, preview, call)
        if (!started) {
            Toast.makeText(
                requireContext(),
                "Please wait, your previous upload is still in progress",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        // Show the ring at once, scrolled to the top like Instagram.
        (binding.rvPost.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(0, 0)
    }

}