package com.app.hihlo.ui.home.fragment

import com.app.hihlo.utils.uiDensity
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.addTextChangedListener
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.base.BaseFragment
import com.app.hihlo.databinding.FragmentUserPostListBinding
import com.app.hihlo.model.follow.request.FollowRequest
import com.app.hihlo.model.get_profile.Data
import com.app.hihlo.model.get_profile.Posts
import com.app.hihlo.model.get_reel_comments.response.Payload
import com.app.hihlo.model.home.response.MyStory
import com.app.hihlo.model.home.response.Post
import com.app.hihlo.model.home.response.Story
import com.app.hihlo.model.post_comments.request.PostCommentsRequest
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.model.recharge_package.response.RechargePackageListResponse
import com.app.hihlo.model.send_gift.SendGiftRequest
import com.app.hihlo.model.story_response.StoryUser
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.HomeNew.StatusModel.StatusViewModel
import com.app.hihlo.ui.HomeNew.activity.PlayStatusActivity
import com.app.hihlo.ui.chat.bottom_sheet.SendCoinsBottomSheetFragment
import com.app.hihlo.ui.HomeNew.adapter.PostsAdapter
import com.app.hihlo.ui.home.view_model.HomeViewModel
import com.app.hihlo.ui.profile.feed.ProfileFeedViewModel
import com.app.hihlo.ui.home.view_model.UserPostListViewModel
import com.app.hihlo.ui.reels.bottom_sheet.BlockFlagBottomSheet
import com.app.hihlo.ui.reels.bottom_sheet.CommentReelBottomSheet
import com.app.hihlo.ui.reels.bottom_sheet.CommentMediaHeader
import com.app.hihlo.ui.reels.view_model.ReelsViewModel
import com.app.hihlo.utils.CommonUtils.showCustomDialogWithBinding
import com.app.hihlo.HiHloApplication
import com.app.hihlo.utils.PrivateAccount
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.ReusablePopup
import com.app.hihlo.utils.UnfollowUserDialog
import com.app.hihlo.utils.BlockReportUserDialog
import com.app.hihlo.utils.UserDataManager
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status
import com.bumptech.glide.Glide
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.getValue

class UserPostListFragment : BaseFragment<FragmentUserPostListBinding>() {
    private val viewModel: UserPostListViewModel by viewModels()
    private val viewModel2: UserPostListViewModel by viewModels()
    private val homeViewModel: HomeViewModel by activityViewModels()
    var isCommentPosted = false
    lateinit var commentsBottomSheetFragment: CommentReelBottomSheet
    val args: UserPostListFragmentArgs by navArgs()
    var homePosts: MutableList<Post> = mutableListOf()
    var profilePosts: Posts = Posts()
    var from: String = ""
    var position: Int = 0
    var positionToComment: Int = 0
    var postId = ""
    /** Same feed cards as Home (Ajay, 2026-12-08): photos, carousels and videos. */
    var adapter: PostsAdapter? = null
    private var feedPosts: List<Post> = emptyList()
    /** Set when this is the Post tab of an opened profile (ProfileFeedFragment, Ajay 2026-12-26). */
    private val profileFeed by lazy { ProfileFeedViewModel.of(this) }
    private var activeFeedHolder: PostsAdapter.PostViewHolder? = null
    private var forcedFeedHolder: PostsAdapter.PostViewHolder? = null
    private val viewModel4: ReelsViewModel by viewModels()
    private val viewModel5: HomeViewModel by viewModels()
    var totalAvailableCoins: Int? = null
    private var isLoadMore = false
    private var myStoryData: MyStory = MyStory()
    private var allStory: List<Story>? = null
    private var currentVisiblePosition = 0
    private val viewModel6: StatusViewModel by activityViewModels()
    private lateinit var statusListGlobal: List<StoryUser>
    private var coverPostPosition: Int = 0
    private var coverPostId: Int = 0
    private var coverPostIsCover: String = ""

//    override fun initView(savedInstanceState: Bundle?) {
//        homePosts = args.homePosts.toMutableList()
//        from = args.from
//        position = args.position.toIntOrNull() ?: 0
//        profilePosts = args.profilePosts
//        val imagePosition = arguments?.getString("imagePosition")?.toIntOrNull() ?: 0
//        setAdapter(imagePosition)
//        setUI()
//    }


    override fun initView(savedInstanceState: Bundle?) {
        homePosts = args.homePosts.toMutableList()
        from = args.from
        position = args.position.toIntOrNull() ?: 0
        profilePosts = args.profilePosts
        profileFeed?.let {
            profilePosts = it.posts
            position = it.postPosition
        }

        Log.d("POST_TYPE_DEBUG", "Source: $from")
        Log.d("POST_TYPE_DEBUG", "Profile posts count: ${profilePosts.data.size}")

        profilePosts.data.forEachIndexed { index, post ->
            Log.d("POST_TYPE_DEBUG", "Profile post index=$index, id=${post.id}, asset_type=${post.asset_type}")
        }

        homePosts.forEachIndexed { index, post ->
            Log.d("POST_TYPE_DEBUG", "Home post index=$index, id=${post.id}, asset_url=${post.asset_url}")
        }

        val imagePosition = arguments?.getString("imagePosition")?.toIntOrNull() ?: 0
        setAdapter(imagePosition)
        setUI()
    }


    private fun setUI() {
        if (profileFeed != null) {
            // Back and the tabs are above this page; the first card starts right under them.
            binding.postListRecycler.setPadding(0, 0, 0, binding.postListRecycler.paddingBottom)
            return
        }
        // Ajay (2026-12-08): an opened post always has the Back button on top.
        binding.headerLayout.isVisible = true
        binding.backButton.setOnClickListener { findNavController().popBackStack() }
        // Back floats at the top-left; the list starts under it (Ajay 2026-12-10, see applyTop).
        val dm = resources.displayMetrics
        fun statusBar(): Int {
            val inset = androidx.core.view.ViewCompat.getRootWindowInsets(binding.root)
                ?.getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars())?.top ?: 0
            if (inset > 0) return inset
            val id = resources.getIdentifier("status_bar_height", "dimen", "android")
            return if (id > 0) resources.getDimensionPixelSize(id) else (24 * dm.uiDensity).toInt()
        }
        fun applyTop() {
            val b = _binding ?: return
            val top = statusBar()
            // Ajay 2026-12-10: avatars start at the left edge like Home (no 36dp shift), so
            // the first card begins just under the floating Back (11dp + 36dp + 5dp gap)
            // instead of beside it; cards still scroll up under the Back.
            val backRow = (52 * dm.uiDensity).toInt()
            b.postListRecycler.setPadding(b.postListRecycler.paddingLeft, top + backRow,
                b.postListRecycler.paddingRight, b.postListRecycler.paddingBottom)
            b.headerLayout.setPadding(0, top, 0, 0)
        }
        applyTop()
        binding.root.post { applyTop() }
    }

    override fun onDestroyView() {
        activeFeedHolder = null
        forcedFeedHolder = null
        adapter?.releaseSharedPlayer()
        super.onDestroyView()
    }

    private fun setAdapter(imagePosition: Int = 0) {
        feedPosts = if (from == "home") homePosts else profilePosts.data.map { it.toFeedPost() }
        feedPosts.getOrNull(position)?.selectedImageIndex = imagePosition
        val feed = PostsAdapter(
            actionListener = object : PostsAdapter.PostActionListener {
                override fun onPostAction(post: Post, action: PostsAdapter.PostClickAction, position: Int, view: View) {
                    onFeedAction(post, action, position, view)
                }
            },
            onPostClick = null
        )
        // Ajay 2026-12-10: no extra start space; the avatar row starts exactly like Home.
        // Back keeps floating on its own (the list starts just below it, see setUI).
        feed.headerStartInsetPx = 0
        feed.onVideoFocusRequest = { holder ->
            forcedFeedHolder = holder
            updateActiveFeedVideo()
        }
        adapter = feed
        binding.postListRecycler.itemAnimator = null
        binding.postListRecycler.adapter = feed
        feed.setPosts(feedPosts, emptyList(), viewModel5.stories)
        profileFeed?.let {
            startAt(feed, position, it.postOffset)
            return
        }
        scrollToRecyclerPosition(position)
        viewLifecycleOwner.lifecycleScope.launch {
            delay(50)
            scrollToRecyclerPosition(position)
            delay(200)
            scrollToRecyclerPosition(position)
            delay(150)
            updateActiveFeedVideo()
        }
    }

    /** Opens the list at [at] before it is drawn (the adapter may fill its list a moment later). */
    private fun startAt(feed: PostsAdapter, at: Int, offset: Int) {
        if (at == 0 && offset == 0) return
        val lm = binding.postListRecycler.layoutManager as? LinearLayoutManager ?: return
        if (feed.itemCount > at) {
            lm.scrollToPositionWithOffset(at, offset)
            return
        }
        feed.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) {
                if (feed.itemCount <= at) return
                feed.unregisterAdapterDataObserver(this)
                lm.scrollToPositionWithOffset(at, offset)
            }
        })
    }

    /** Post tab: more posts were read, or the person has none. */
    private fun observeProfileFeed(source: ProfileFeedViewModel) {
        com.app.hihlo.ui.common.EmptyState.bind(
            binding.emptyState, R.drawable.ic_empty_posts, R.string.empty_posts_title,
            if (source.isMine) R.string.empty_posts_subtitle else null
        )
        fun update() {
            val more = profilePosts.data.drop(feedPosts.size).map { it.toFeedPost() }
            if (more.isNotEmpty()) {
                feedPosts = feedPosts + more
                adapter?.addPosts(more, emptyList(), emptyList())
                binding.postListRecycler.post { if (_binding != null) updateActiveFeedVideo() }
            }
            binding.emptyState.root.isVisible = feedPosts.isEmpty() && source.ended(ProfileFeedViewModel.TAB_POSTS)
        }
        update()
        source.changed(ProfileFeedViewModel.TAB_POSTS).observe(viewLifecycleOwner) { update() }
    }

    /** A profile grid post shown as a Home feed post. */
    private fun Data.toFeedPost(): Post {
        val myId = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)
            ?.payload?.userId
        val creator = com.app.hihlo.model.home.response.CreatorDetail(
            interest_id = 0,
            interest_name = "",
            user_live_status = "",
            profile_image = creator_profile_image ?: "",
            name = creator_name ?: "",
            city = userCity ?: "",
            country = userCountry ?: "",
            gender_id = 0,
            gender_name = "",
            interest_image = "",
            is_creator = 0,
            isStoryUploaded = is_story_uploaded,
            myStory = null,
            username = creator_username ?: ""
        )
        return Post(
            asset_url = asset_url,
            asset_type = asset_type,
            playback_url = playback_url,
            media = media.map {
                com.app.hihlo.model.home.response.PostMedia(
                    id = it.id, post_id = it.post_id, media_type = it.media_type,
                    original_url = it.original_url, thumbnail_url = it.thumbnail_url,
                    playback_url = it.playback_url, sort_order = it.sort_order, created_at = it.created_at
                )
            }.takeIf { it.isNotEmpty() },
            thumbnail = thumbnail,
            isLiked = isLiked ?: isPostLiked,
            is_follow = if (user_id != null && user_id == myId) 1 else if (RTVariable.USER_IS_FOLLOWING) 1 else 0,
            likesCount = likesCount,
            commentsCount = commentsCount,
            isCommentOff = isCommentOff,
            caption = caption,
            created_at = created_at,
            id = id,
            user_id = user_id ?: creator_id,
            post_height_size = post_height_size,
            creatorDetail = creator,
            is_cover = is_cover,
            selectedImageIndex = selectedImageIndex,
            selectedImageUrl = selectedImageUrl,
            // Server state from GET profile (2026-12-19).
            repostsCount = repostsCount,
            isReposted = isReposted,
            isSaved = isSaved
        )
    }

    private fun onFeedAction(post: Post, action: PostsAdapter.PostClickAction, position: Int, view: View) {
        positionToComment = position
        val data = if (from == "home") Data() else profilePosts.data.getOrNull(position) ?: Data()
        val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)
            ?.payload?.authToken
        when (action) {
            PostsAdapter.PostClickAction.LIKE, PostsAdapter.PostClickAction.UNLIKE -> {
                viewModel.hitLikeReelApi(token, post.id.toString())
                data.isLiked = post.isLiked
                data.likesCount = post.likesCount
            }
            PostsAdapter.PostClickAction.OPTIONS_MENU -> {
                activeFeedHolder?.pauseVideo()
                val loginUserId = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)
                    ?.payload?.userId.toString()
                if (post.user_id.toString() == loginUserId) {
                    ownPostMenu(view, post)
                } else {
                    otherPostMenu(view, post)
                }
            }
            PostsAdapter.PostClickAction.SHARE -> {
                activeFeedHolder?.pauseVideo()
                sharePost(post.asset_url.toString())
            }
            PostsAdapter.PostClickAction.COMMENT -> {
                // Video keeps playing behind the comment sheet (Ajay 2026-12-11).
                commentHeaderImage = (binding.postListRecycler.adapter as? PostsAdapter)?.commentHeaderImage(post)
                getSelectedPost(post, data, 3, position, view, view)
            }
            PostsAdapter.PostClickAction.POST_PROFILE, PostsAdapter.PostClickAction.POST_PROFILE_NAME -> {
                getSelectedPost(post, data, 1, position, view, view)
            }
            PostsAdapter.PostClickAction.POST_FOLLOW -> getSendFollow(post.user_id.toString(), position)
            PostsAdapter.PostClickAction.POST_UNFOLLOW -> {
                UnfollowUserDialog.show(
                    requireContext(),
                    post.creatorDetail?.username ?: post.creatorDetail?.name,
                    post.creatorDetail?.profile_image
                ) { getSendUnFollow(post.user_id.toString(), position) }
            }
            PostsAdapter.PostClickAction.GIFT -> {
                // Video keeps playing behind the gift sheet (Ajay 2026-12-15, same as Home).
                openCoinsBottomSheet(
                    post.id ?: 0,
                    post.user_id ?: 0,
                    post.creatorDetail?.name ?: post.creatorDetail?.username ?: "",
                    post.creatorDetail?.profile_image
                )
            }
            PostsAdapter.PostClickAction.TOWARDS_STORY -> {
                if (!::statusListGlobal.isInitialized || statusListGlobal.isEmpty()) return
                val location = IntArray(2)
                view.getLocationOnScreen(location)
                val intent = Intent(requireContext(), PlayStatusActivity::class.java)
                intent.putExtra("story_list", Gson().toJson(RTVariable.statusListGlobal.drop(1)))
                intent.putExtra("is_play_single", true)
                intent.putExtra("user_id", post.user_id.toString())
                intent.putExtra("start_x", location[0] + view.width / 2)
                intent.putExtra("start_y", location[1] + view.height / 2)
                intent.putExtra("start_width", view.width)
                intent.putExtra("start_height", view.height)
                startActivity(intent)
                requireActivity().overridePendingTransition(0, 0)
            }
            else -> Unit
        }
    }

    /** Every post of [userId] on this page shows the new follow state. */
    private fun setFollowState(userId: String, following: Boolean) {
        val v = if (following) 1 else 0
        feedPosts.forEachIndexed { i, p ->
            if (p.user_id.toString() == userId) adapter?.updateFollow(i, v)
        }
    }

    /** Home's autoplay rule: the video more than half on screen plays, only one at a time. */
    private fun updateActiveFeedVideo() {
        if (_binding == null) return
        if (!isResumed) {
            activeFeedHolder?.pauseVideo()
            return
        }
        val rv = binding.postListRecycler
        val rvRect = android.graphics.Rect()
        if (!rv.getGlobalVisibleRect(rvRect)) return
        rvRect.top += rv.paddingTop
        val mediaRect = android.graphics.Rect()
        fun visibleFraction(holder: PostsAdapter.PostViewHolder): Float {
            val media = holder.mediaView
            if (!holder.itemView.isAttachedToWindow || !media.isShown || media.height <= 0) return 0f
            if (!media.getGlobalVisibleRect(mediaRect)) return 0f
            if (!mediaRect.intersect(rvRect)) return 0f
            return mediaRect.height().toFloat() / media.height
        }
        val holders = ArrayList<PostsAdapter.PostViewHolder>()
        for (i in 0 until rv.childCount) {
            (rv.getChildViewHolder(rv.getChildAt(i)) as? PostsAdapter.PostViewHolder)?.let { holders.add(it) }
        }
        val current = activeFeedHolder
        val forced = forcedFeedHolder
        forcedFeedHolder = null
        var best: PostsAdapter.PostViewHolder? = null
        if (forced != null && forced in holders && forced.hasVideoInFocus()) {
            best = forced
        } else if (current != null && current in holders && current.hasVideoInFocus() &&
            visibleFraction(current) >= 0.5f
        ) {
            best = current
        } else {
            var bestFraction = 0f
            for (h in holders) {
                if (!h.hasVideoInFocus()) continue
                val f = visibleFraction(h)
                if (f >= 0.5f && f > bestFraction) {
                    bestFraction = f
                    best = h
                }
            }
        }
        if (current != null && current !== best) current.deactivateForScroll()
        for (h in holders) if (h !== best && h.isFeedActive) h.deactivateForScroll()
        best?.activate()
        activeFeedHolder = best
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        com.app.hihlo.utils.VolumeUnmute.whileResumed(viewLifecycleOwner) { adapter?.unmuteFeed() }
        RTVariable.bottom_page = 3
        super.onViewCreated(view, savedInstanceState)
        setObserver()
        profileFeed?.let { observeProfileFeed(it) }
        onClick()
        hitServiceListApi()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(1000)
                    // Another tab is on screen: this news is for that one.
                    if (profileFeed != null && !isResumed) continue
                    if (RTVariable.COMMENT_DELETED) {
                        RTVariable.COMMENT_DELETED = false
                        feedPosts.getOrNull(RTVariable.POST_POSITION)?.let { p ->
                            p.commentsCount = RTVariable.COMMENT_COUNT
                            adapter?.refreshPost(p)
                        }
                    }

                    if (RTVariable.IS_STATUS_VIEWER_ACTIVATED) {
                        RTVariable.IS_STATUS_VIEWER_ACTIVATED = false
                        getRefreshStory(1, 0)
                        getRefreshMainStory(0)
                    }
                }
            }
        }

        binding.postListRecycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                updateActiveFeedVideo()
                val source = profileFeed ?: return
                val last = (recyclerView.layoutManager as LinearLayoutManager).findLastVisibleItemPosition()
                if (last >= feedPosts.size - 4) source.loadMore(requireContext(), ProfileFeedViewModel.TAB_POSTS)
            }

            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                super.onScrollStateChanged(recyclerView, newState)

                if (newState == RecyclerView.SCROLL_STATE_IDLE) {

                    val layoutManager = recyclerView.layoutManager as LinearLayoutManager

                    val firstCompletelyVisible =
                        layoutManager.findFirstCompletelyVisibleItemPosition()

                    val fallback = layoutManager.findFirstVisibleItemPosition()

                    currentVisiblePosition =
                        if (firstCompletelyVisible != RecyclerView.NO_POSITION)
                            firstCompletelyVisible
                        else
                            fallback
                    UserDataManager.postCommentSPR(requireContext(), currentVisiblePosition)
                    Log.d("SCROLL", "Saved Position = $currentVisiblePosition")
                }
            }
        })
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
                    viewModel5.stories = response.payload.stories
                    adapter?.updateStories(viewModel5.stories)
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

    override fun onPause() {
        Log.d("BACK_DELAY_DEBUG", "UserPostListFragment onPause: ${System.currentTimeMillis()}")
        activeFeedHolder?.deactivateForScroll()
        activeFeedHolder = null
        val layoutManager = binding.postListRecycler.layoutManager as LinearLayoutManager
        val firstVisible = layoutManager.findFirstVisibleItemPosition()
        val lastVisible = layoutManager.findLastVisibleItemPosition()
        Log.d("SCROLL", "First: $firstVisible  Last: $lastVisible")
        val source = profileFeed
        if (source == null) {
            UserDataManager.setUserInnerPostIsResume(requireContext(), true)
        } else if (firstVisible != RecyclerView.NO_POSITION) {
            // Back from another page builds this list again: same post, same place.
            source.postPosition = firstVisible
            source.postOffset = (layoutManager.findViewByPosition(firstVisible)?.top ?: 0) - binding.postListRecycler.paddingTop
        }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (profileFeed != null) RTVariable.bottom_page = 3
        binding.postListRecycler.post { updateActiveFeedVideo() }
        if (profileFeed == null && UserDataManager.isUserInnerPostIsResume(requireContext())) {
            UserDataManager.setUserInnerPostIsResume(requireContext(), false)
            scrollToRecyclerPosition(UserDataManager.get_postCommentPosition(requireContext()))
        }
        if (!RTVariable.IS_PROFILE_POST_LIST) {
            RTVariable.IS_PROFILE_POST_LIST = false
            if (UserDataManager.get_postCommentShow(requireContext())) {
                UserDataManager.postCommentIsShow(requireContext(), false)
                val cached = CommentPrefs.get2Payload(requireContext())

                if (cached != null) {
                    viewModel2.commentPayloadCache = cached
                    RTVariable.IS_FROM_RESUME = true
                    openCommentsBottomSheet(cached)
                }
            }
        }
    }

    fun scrollToRecyclerPosition(position: Int) {
        binding.postListRecycler.post {
            val layoutManager = binding.postListRecycler.layoutManager as? LinearLayoutManager
                ?: return@post
            layoutManager.scrollToPositionWithOffset(position, 0)
            binding.postListRecycler.post {
                val viewHolder = binding.postListRecycler.findViewHolderForAdapterPosition(position)
                val itemView = viewHolder?.itemView ?: return@post
                val y = itemView.y + binding.postListRecycler.y
                UserDataManager.setGetBackToHome(requireContext(), false)
            }
        }
    }

    private fun hitServiceListApi() {
        viewModel5.hitHomeDataApi(
            "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                requireContext(),
                LOGIN_DATA
            )?.payload?.authToken, "1", "10", "0"
        )
        viewModel4.hitCoinDetailsApi(
            "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                requireContext(),
                LOGIN_DATA
            )?.payload?.authToken
        )
        viewModel6.hitStatusDataApi(
            "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                requireContext(),
                LOGIN_DATA
            )?.payload?.authToken, "0"
        )
    }

    private fun onClick() {
        binding.backButton.setOnClickListener {
            Log.d("BACK_DELAY_DEBUG", "Back clicked: ${System.currentTimeMillis()}")
            findNavController().popBackStack()
        }
    }

    private fun setObserver() {
        viewModel5.getHomeLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Home success: ${Gson().toJson(it)}")
                    Log.e("TAG", "Home success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            myStoryData = it.data.payload.my_story ?: MyStory()
                            allStory = it.data.payload.stories
                            viewModel5.myStory = it.data.payload.my_story ?: MyStory()
                            viewModel5.stories = it.data.payload.stories
                            viewModel5.isStoryUploaded = it.data.payload.is_story_uploaded
                            viewModel5.profileImage = it.data.payload.myProfile.profileImage
                            Log.e("TAG", "Home success: ${myStoryData}")
                            Log.e("TAG", "Home success: ${allStory}")
                            adapter?.updateStories(it.data.payload.stories)
                        }
                    }
                }

                Status.LOADING -> {
                }

                Status.ERROR -> {
                }
            }
        }

        viewModel.getLikeReelLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Post like success: ${Gson().toJson(it)}")
                }

                Status.LOADING -> {
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                }
            }
        }

        viewModel.getPostCommentLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Reel post comment success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            isCommentPosted = true
                            adapter?.updateCommentCount(positionToComment)
                            // Increment count in profilePosts for the bar pill
                            profilePosts.data.getOrNull(positionToComment)?.let { d ->
                                d.commentsCount = (d.commentsCount ?: 0) + 1
                            }
                            viewModel.hitGetReelCommentsApi(
                                "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                                    requireContext(),
                                    LOGIN_DATA
                                )?.payload?.authToken, postId, "1", "10"
                            ) // Initial call with page 1, limit 10
                        }
                    }
                    ProcessDialog.dismissDialog(true)
                }

                Status.LOADING -> {
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                }
            }
        }

        viewModel.getReplyToCommentLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Reel reply to comment success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            isCommentPosted = true
                            viewModel.hitGetReelCommentsApi(
                                "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                                    requireContext(),
                                    LOGIN_DATA
                                )?.payload?.authToken, postId, "1", "10"
                            ) // Initial call with page 1, limit 10
                        }
                    }
                }

                Status.LOADING -> {
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                }
            }
        }

        viewModel.getReelCommentsLiveData().observe(viewLifecycleOwner) {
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
                                    postId.toInt(),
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
                                        ?: CommentPrefs.getPayload(requireContext(), postId.toInt())

                                if (oldPayload != null) {
                                    val (mergedList, newItemsOnly) =
                                        CommentPrefs.mergeComments(
                                            oldPayload.comments,
                                            newPayload.comments
                                        )
                                    val updatedPayload = oldPayload.copy(
                                        comments = mergedList
                                    )

                                    viewModel2.commentPayloadCache = updatedPayload
                                    CommentPrefs.savePayload(
                                        requireContext(),
                                        postId.toInt(),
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
                                        postId.toInt(),
                                        newPayload
                                    )
                                }
                            }

                            else -> {
                                viewModel2.commentPayloadCache = newPayload
                                CommentPrefs.clear(requireContext())
                                CommentPrefs.savePayload(
                                    requireContext(),
                                    postId.toInt(),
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

        viewModel.getDeletePostLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "delete post success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            findNavController().popBackStack()
                        }
                    }
                }

                Status.LOADING -> {
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                }
            }
        }

        viewModel4.getCoinDetailsLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "coins details success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        totalAvailableCoins = it.data.payload.coins
                    }
                }

                Status.LOADING -> {
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                }
            }
        }

        viewModel4.getSendGiftLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "sent coins user success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        com.app.hihlo.utils.CoinsSentPopup.showAfterGift(requireContext(), it.data?.payload?.gift?.coins, it.data?.payload?.gift?.recipientName)
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT)
                            .show()
                    }
                }

                Status.LOADING -> {
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                }
            }
        }

        viewModel6.getStatusLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Status success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            statusListGlobal = it.data.payload
                            RTVariable.statusListGlobal = statusListGlobal
                            Log.e("TAG", "Status success: ${statusListGlobal}")
                        }
                    }
                }

                Status.LOADING -> {
                }

                Status.ERROR -> {
                }
            }
        }

        homeViewModel.setRemoveCoverApi().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            val loginUserId = Preferences.getCustomModelPreference<LoginResponse>(
                                requireContext(),
                                LOGIN_DATA
                            )?.payload?.userId.toString()

                            // Remove previous cover
                            val oldCoverIndex = profilePosts.data.indexOfFirst { post ->
                                post.user_id.toString() == loginUserId && post.is_cover == "TRUE"
                            }

                            if (oldCoverIndex != -1) {
                                profilePosts.data[oldCoverIndex].is_cover = "FALSE"
                                adapter?.updateCover(oldCoverIndex, "FALSE")
                            }

                            // Set new cover
                            profilePosts.data[coverPostPosition].is_cover = coverPostIsCover
                            adapter?.updateCover(coverPostPosition, coverPostIsCover)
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
                    putParcelableArrayList("stories", ArrayList(viewModel5.stories ?: emptyList()))
                    putParcelable("myStory", viewModel5.myStory)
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
                    CommentMediaHeader.putPost(this@UserPostListFragment.requireContext(), this, commentPost, commentHeaderImage, withMedia = false)
                }
                // Gift next to the comment box (Ajay reference 2026-12-11): same coins sheet as the post's gift.
                onGiftAction = {
                    commentPost?.let { p ->
                        this@UserPostListFragment.openCoinsBottomSheet(
                            p.id ?: 0,
                            p.user_id ?: 0,
                            p.creatorDetail?.name ?: p.creatorDetail?.username ?: "",
                            p.creatorDetail?.profile_image
                        )
                    }
                }
                onCommentAction = { result ->
                    isCommentPosted = true // Set flag before post
                    viewModel.hitPostCommentApi(
                        "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                            requireContext(),
                            LOGIN_DATA
                        )?.payload?.authToken, result, postId
                    )
                }
                onReplyAction = { result ->
                    isCommentPosted = true // Assuming same flag for reply, adjust if separate
                    viewModel.hitReplyToCommentsApi(
                        "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                            requireContext(),
                            LOGIN_DATA
                        )?.payload?.authToken, result, postId
                    )
                }
                onLoadMore = { page, limit ->
                    isLoadMore = true // Set flag before load more API call
                    viewModel.hitGetReelCommentsApi(
                        "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                            requireContext(),
                            LOGIN_DATA
                        )?.payload?.authToken, postId, page.toString(), limit.toString()
                    )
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

    override fun getLayoutId(): Int {
        return R.layout.fragment_user_post_list
    }

    /** Post whose comments are open: its media shows above the sheet (Instagram). */
    private var commentPost: Post? = null
    /** Carousel page the user was on when opening comments (shown on top). */
    private var commentHeaderImage: String? = null

    private fun getSelectedPost(
        post: Post,
        data: Data,
        click: Int,
        position: Int,
        view: View,
        clickView: View,
    ) {
        positionToComment = position
        if (click == 3) commentPost = post

        when (click) {
            0 -> {
                openSideOptionsPopup(position, data, view)
            }

            1 -> {
                when (from) {
                    "home" -> {
                        findNavController().navigate(
                            UserPostListFragmentDirections.actionUserPostListFragmentToProfileFragment(
                                "0",
                                post.user_id.toString()
                            )
                        )
                    }

                    else -> {
                        findNavController().popBackStack()

                    }
                }
            }

            2 -> {
                when (from) {
                    "home" -> {
                        viewModel.hitLikeReelApi(
                            "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                                requireContext(),
                                LOGIN_DATA
                            )?.payload?.authToken, post.id.toString()
                        )
                    }

                    else -> {
                        viewModel.hitLikeReelApi(
                            "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                                requireContext(),
                                LOGIN_DATA
                            )?.payload?.authToken, data.id.toString()
                        )
                    }
                }
            }

            3 -> {
                when (from) {
                    "home" -> {
                        this.postId = post.id.toString()
                        viewModel.hitGetReelCommentsApi(
                            "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                                requireContext(),
                                LOGIN_DATA
                            )?.payload?.authToken, postId, "1", "10"
                        )
                    }

                    else -> {
                        this.postId = data.id.toString()
                        viewModel5.posr_id = post.id.toString()
                        viewModel5.scroll_position = position
                        RTVariable.P_PID = post.id.toString()
                        UserDataManager.postCommentExpandState(requireContext(), false)
                        UserDataManager.postCommentSP(
                            requireContext(),
                            viewModel5.currentPage,
                            position,
                            postId
                        )
                        viewModel.hitGetReelCommentsApi(
                            "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                                requireContext(),
                                LOGIN_DATA
                            )?.payload?.authToken, postId, "1", "10"
                        )
                    }
                }
            }

            4 -> {
                when (from) {
                    "home" -> {
                        sharePost(post.asset_url.toString())
                    }

                    else -> {
                        sharePost(data.asset_url.toString())
                    }
                }
            }

            5 -> {
                //Toast.makeText(requireActivity(), "A ${data.user_id}", Toast.LENGTH_LONG).show()
                getSendFollow(data.user_id.toString(), position)
            }

            6 -> {
                val targetName = data.creator_username ?: data.creator_name
                val targetPic = data.creator_profile_image
                UnfollowUserDialog.show(requireContext(), targetName, targetPic) {
                    getSendUnFollow(data.user_id.toString(), position)
                }
            }

            7 -> {
                val creatorId = data.user_id ?: 0
                val creatorName = data.creator_name ?: data.creator_username ?: ""
                openCoinsBottomSheet(data.id ?: 0, creatorId, creatorName, data.creator_profile_image)
            }

            8 -> {
                if (statusListGlobal.isEmpty()) {
                    return
                }
                val location = IntArray(2)
                clickView.getLocationOnScreen(location)
                val centerX = location[0] + clickView.width / 2
                val centerY = location[1] + clickView.height / 2
                val targetUserId = data.user_id.toString()
                val newList = RTVariable.statusListGlobal.drop(1)
                val intent = Intent(requireContext(), PlayStatusActivity::class.java)
                //intent.putExtra("play_position", storyPosition)
                val json = Gson().toJson(newList)
                intent.putExtra("story_list", json)
                intent.putExtra("is_play_single", true)
                intent.putExtra("user_id", targetUserId)
                intent.putExtra("start_x", centerX)
                intent.putExtra("start_y", centerY)
                intent.putExtra("start_width", clickView.width)
                intent.putExtra("start_height", clickView.height)
                startActivity(intent)
                requireActivity().overridePendingTransition(0, 0)
            }
        }
    }

    private fun getSendFollow(user_id: String, position: Int) {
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
                    Toast.makeText(
                        requireContext(),
                        "Follow successfully",
                        Toast.LENGTH_SHORT
                    ).show()
                    RTVariable.USER_IS_FOLLOWING = true
                    setFollowState(user_id, true)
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

    private fun getSendUnFollow(user_id: String, position: Int) {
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
                    Toast.makeText(
                        requireContext(),
                        "Unfollow successfully",
                        Toast.LENGTH_SHORT
                    ).show()
                    setFollowState(user_id, false)
                    RTVariable.USER_IS_FOLLOWING = false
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

                startActivity(Intent.createChooser(shareIntent, "Share Post"))

            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(requireContext(), "Image sharing failed", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun openSideOptionsPopup(pos: Int, data: Data, view: View) {
        val loginUserId = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)
            ?.payload?.userId.toString()
        val post = feedPosts.getOrNull(pos)?.takeIf { it.id == data.id } ?: data.toFeedPost()
        val ownerId = (data.user_id ?: data.creator_id)?.toString()
        if (ownerId != null && ownerId == loginUserId) ownPostMenu(view, post) else otherPostMenu(view, post)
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

    /** Resumes the video that the menu paused. */
    private fun resumeFeedVideo() {
        if (_binding != null && isResumed) updateActiveFeedVideo()
    }

    /**
     * Own post: the same menu as Home and Clips (Ajay, 2026-12-09): Edit, Pin to profile,
     * Save, Share, Turn off commenting, Delete. Only Share and Delete have an API.
     */
    private fun ownPostMenu(view: View, post: Post) {
        com.app.hihlo.utils.PostOptionsMenu.showOwn(
            view,
            onEdit = { resumeFeedVideo() },
            onPin = { resumeFeedVideo() },
            onSave = { toggleSavedPost(post); resumeFeedVideo() },
            isSaved = com.app.hihlo.utils.SavedStore.resolve(requireContext(), post.id, false, post.isSaved),
            onShare = { sharePost(post.asset_url.toString()) },
            // Turn off / on commenting (Ajay 2026-12-15): hides the comment button on this post.
            onTurnOffComments = {
                resumeFeedVideo()
                val off = com.app.hihlo.utils.CommentsOff.isOff(
                    context, com.app.hihlo.utils.CommentsOff.KIND_POST, post.id, post.isCommentOff
                )
                activity?.let { act ->
                    com.app.hihlo.utils.CommentsOff.toggleFromMenu(
                        act, com.app.hihlo.utils.CommentsOff.KIND_POST, post.id, off
                    ) { now ->
                        post.isCommentOff = if (now) 1 else 0
                        if (_binding != null) adapter?.refreshPost(post)
                    }
                }
            },
            commentsOff = com.app.hihlo.utils.CommentsOff.isOff(
                context, com.app.hihlo.utils.CommentsOff.KIND_POST, post.id, post.isCommentOff
            ),
            onDelete = { openDeletePostConfirmationDialog(post.id.toString()) },
            onClosed = { resumeFeedVideo() }
        )
    }

    /**
     * Someone else's post: the same menu as Home and Clips (Ajay, 2026-12-09): Save, Share,
     * Copy link, Interested, Not interested, Block, Report.
     */
    private fun otherPostMenu(anchor: View, post: Post) {
        val ctx = requireContext()
        val userId = post.user_id.toString()
        val who = (post.creatorDetail?.name?.takeIf { it.isNotBlank() } ?: post.creatorDetail?.username)
            ?.trim().orEmpty().ifEmpty { "this account" }
        com.app.hihlo.utils.PostOptionsMenu.show(
            anchor,
            com.app.hihlo.utils.PostOptionsMenu.Actions(
                onSave = { toggleSavedPost(post); resumeFeedVideo() },
                isSaved = com.app.hihlo.utils.SavedStore.resolve(ctx, post.id, false, post.isSaved),
                onShare = { sharePost(post.asset_url.toString()) },
                onCopyLink = {
                    copyPostLink(post)
                    resumeFeedVideo()
                },
                onInterested = {
                    resumeFeedVideo()
                    com.app.hihlo.utils.PostOptionsMenu.snackbar(
                        requireActivity(), "We'll suggest more posts like this for 30 days.", onUndo = {}
                    )
                },
                onNotInterested = {
                    activeFeedHolder?.deactivateForScroll()
                    activeFeedHolder = null
                    val where = adapter?.hidePost(post)
                    binding.postListRecycler.post { resumeFeedVideo() }
                    com.app.hihlo.utils.PostOptionsMenu.snackbar(
                        requireActivity(), "We'll suggest fewer posts like this.",
                        onUndo = if (where == null) null else ({
                            if (_binding != null) adapter?.restorePost(post, where)
                        })
                    )
                },
                // Follow / Unfollow row (Ajay reference 2026-12-14): same API and
                // Unfollow confirm as the Follow pill on the post header.
                isFollowing = post.is_follow == 1,
                onFollowToggle = {
                    if (post.is_follow == 1) {
                        UnfollowUserDialog.show(
                            ctx,
                            post.creatorDetail?.username ?: post.creatorDetail?.name,
                            post.creatorDetail?.profile_image
                        ) { getSendUnFollow(userId, 0) }
                    } else {
                        getSendFollow(userId, 0)
                    }
                    resumeFeedVideo()
                },
                onBlock = {
                    com.app.hihlo.utils.DeleteConfirmDialog.show(
                        ctx,
                        title = "Block $who?",
                        message = "They won't be able to find your profile, posts or story. They won't be notified that you blocked them.",
                        yesText = "Block",
                        iconRes = R.drawable.ic_confirm_block_white,
                        onDismissWithoutDelete = { resumeFeedVideo() },
                        onYes = { openBlockFlagSheet("block", userId) }
                    )
                },
                onReport = {
                    com.app.hihlo.utils.DeleteConfirmDialog.show(
                        ctx,
                        title = "Report $who?",
                        message = "Your report is anonymous. Next, choose why you are reporting this account.",
                        yesText = "Report",
                        iconRes = R.drawable.ic_confirm_report_white,
                        onDismissWithoutDelete = { resumeFeedVideo() },
                        onYes = { openBlockFlagSheet("flag", userId) }
                    )
                },
                onClosed = { resumeFeedVideo() }
            )
        )
    }

    /** Copies the post's media link (there is no post web page / deep link yet). */
    private fun copyPostLink(post: Post) {
        val raw = post.media?.firstOrNull()?.original_url ?: post.asset_url ?: return
        val url = if (raw.startsWith("http")) raw else "https://$raw"
        val cm = requireContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE)
            as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("Post link", url))
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
            com.app.hihlo.utils.PostOptionsMenu.snackbar(requireActivity(), "Link copied")
        }
    }

    /** Reason list + API for Block ("block") / Report ("flag"). A block closes this page. */
    private fun openBlockFlagSheet(screen: String, userId: String) {
        val sheet = BlockFlagBottomSheet()
        sheet.arguments = Bundle().apply {
            putString("screen", screen)
            putString("userId", userId)
        }
        sheet.onBlockSuccessful = {
            sheet.dismiss()
            findNavController().popBackStack()
        }
        sheet.show(
            requireActivity().supportFragmentManager,
            if (screen == "block") "BlockBottomSheet" else "FlagBottomSheet"
        )
    }

    fun openDeletePostConfirmationDialog(postId: String) {
        com.app.hihlo.utils.DeleteConfirmDialog.show(
            requireContext(),
            title = "Delete post?",
            message = "This post will be permanently deleted.\nYou can't undo this.",
            onYes = {
                viewModel.hitDeletePostDataApi(
                    token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        requireContext(),
                        LOGIN_DATA
                    )?.payload?.authToken.toString(), postId = postId
                )
            }
        )
    }

    private fun openCoinsBottomSheet(postId: Int, creatorId: Int, name: String, image: String? = null) {
        val bottomSheetFragment = SendCoinsBottomSheetFragment(totalAvailableCoins).apply {
            setCreator(name, image, false, null, null)
            onCoinsSelected = { data ->
                openSendCoinsDialog(data, postId, creatorId, name)
                dismiss()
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
}