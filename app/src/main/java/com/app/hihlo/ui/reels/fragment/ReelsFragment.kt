package com.app.hihlo.ui.reels.fragment

import com.app.hihlo.utils.uiDensity
import com.app.hihlo.utils.UiScale
import android.animation.ValueAnimator
import android.Manifest
import android.app.Activity.RESULT_OK
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Outline
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.navigation.fragment.findNavController
import androidx.viewpager2.widget.ViewPager2
import com.app.hihlo.R
import com.app.hihlo.base.BaseFragment
import com.app.hihlo.databinding.FragmentReelsBinding
import com.app.hihlo.model.follow.request.FollowRequest
import com.app.hihlo.model.get_reel_comments.response.Payload
import com.app.hihlo.model.home.response.MyStory
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.model.recharge_package.response.RechargePackageListResponse
import androidx.core.widget.addTextChangedListener
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import com.app.hihlo.model.post_comments.request.PostCommentsRequest
import com.app.hihlo.model.reel.response.Reel
import androidx.core.net.toUri
import com.app.hihlo.ui.profile.fragment.ProfileFragment
import com.app.hihlo.model.send_gift.SendGiftRequest
import com.app.hihlo.model.story_response.StoryUser
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.preferences.UserPreference
import com.app.hihlo.preferences.UserPreference.AGORA_TOKEN
import com.app.hihlo.preferences.UserPreference.CALLER_USER_IMAGE
import com.app.hihlo.preferences.UserPreference.CALL_TYPE
import com.app.hihlo.preferences.UserPreference.CALL_USER_NAME
import com.app.hihlo.preferences.UserPreference.CHANNEL_NAME
import com.app.hihlo.preferences.UserPreference.OTHER_USER_ID
import com.app.hihlo.preferences.UserPreference.U_ID
import com.app.hihlo.ui.HomeNew.ClipFeedType
import com.app.hihlo.ui.HomeNew.FeedChooser
import com.app.hihlo.ui.HomeNew.FeedLoader
import com.app.hihlo.ui.HomeNew.FeedSources
import com.app.hihlo.ui.HomeNew.StatusModel.StatusViewModel
import com.app.hihlo.ui.HomeNew.activity.PlayStatusActivity
import com.app.hihlo.ui.calling.activity.OutgoingVideoCallActivity
import com.app.hihlo.ui.chat.bottom_sheet.SendCoinsBottomSheetFragment
import com.app.hihlo.ui.profile.feed.ProfileFeedViewModel
import com.app.hihlo.ui.home.bottom_sheet.UploadMediaBottomSheet
import com.app.hihlo.ui.home.view_model.HomeViewModel
import com.app.hihlo.ui.profile.fragment.ProfileFragment.Companion.REQUEST_CODE_CROP_VIDEO
import com.app.hihlo.ui.reels.adapter.ReelAdapter
import com.app.hihlo.ui.reels.bottom_sheet.BlockFlagBottomSheet
import com.app.hihlo.ui.reels.bottom_sheet.CommentReelBottomSheet
import com.app.hihlo.ui.reels.view_model.ReelsViewModel
import com.app.hihlo.ui.trim_video.TrimVideoActivity
import com.app.hihlo.utils.CommonUtils.showCustomDialogWithBinding
import com.app.hihlo.HiHloApplication
import com.app.hihlo.utils.MoreTextSheet
import com.app.hihlo.utils.OwnerHeaderView
import com.app.hihlo.utils.TimeUtils
import com.app.hihlo.utils.PrivateAccount
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.UnfollowUserDialog
import com.app.hihlo.utils.BlockReportUserDialog
import com.app.hihlo.utils.ReusablePopup
import com.app.hihlo.utils.UserDataManager
import com.app.hihlo.utils.VideoCacheManager
import com.app.hihlo.utils.applyCustomSpinner
import com.app.hihlo.utils.createPinkProgressDrawable
import com.app.hihlo.utils.logD
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.app.hihlo.utils.network_utils.Status
import com.bumptech.glide.Glide
import com.google.gson.Gson
import com.yalantis.ucrop.UCrop
import com.yalantis.ucrop.model.AspectRatio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.getValue
import kotlin.isInitialized
import kotlin.toString


class ReelsFragment : BaseFragment<FragmentReelsBinding>() {
    private var lastRefreshTime = 0L
    private lateinit var bottomSheetFragment: UploadMediaBottomSheet
    private lateinit var exoPlayer: ExoPlayer
    private lateinit var adapter: ReelAdapter
    private var reelsList: MutableList<Reel> = mutableListOf()
    private val viewModel: ReelsViewModel by viewModels()
    private var reelId = ""
    private var userId = ""
    var isCommentPosted = false
    private var isCommentsSheetOpen = false
    /** The clip shrinking for / growing back from the comments; only one runs at a time. */
    private var cardAnimator: ValueAnimator? = null
    private var isCardRestoring = false
    lateinit var commentsBottomSheetFragment: CommentReelBottomSheet
    private var selectedMediaType: String = "I"
    private var selectedBottomSheetType = ""
    private var callerName = ""
    private var callerImage = ""
    private var isLoading = false
    private var currentPage = 1

    /**
     * Reel index + time to continue from after coming back to the Reels tab.
     * Only that reel resumes; any reel reached by swiping starts from 0.
     */
    private var pendingResumeIndex = -1
    private var pendingResumeMs = 0L

    private fun takeResumeFor(position: Int): Long {
        if (position != pendingResumeIndex) return 0L
        val ms = pendingResumeMs
        pendingResumeIndex = -1
        pendingResumeMs = 0L
        return ms
    }

    private val isMainReelsTab: Boolean
        get() = from != "profile" && from != "homeVideo"

    /** Set when this is the Clips tab of an opened profile (ProfileFeedFragment, Ajay 2026-12-26). */
    private val profileFeed by lazy { ProfileFeedViewModel.of(this) }

    private val currentReelsList: MutableList<Reel>
        get() = profileFeed?.clips
            ?: if (from == "profile") RTVariable.profileReelsCache
            else if (isChosenFeed) chosenClips
            else RTVariable.reelsCache

    // ── Choose Clip Feed (All pill, Ajay 2026-12-26) ────────────────────────
    /** Lasts while you stay on the Clips tab, like the Home menu; back on the tab it is All. */
    private var clipFeed = ClipFeedType.ALL
    private val isChosenFeed: Boolean get() = isMainReelsTab && clipFeed != ClipFeedType.ALL
    /** Clips of the chosen feed; All stays in RTVariable.reelsCache with its place. */
    private val chosenClips = mutableListOf<Reel>()
    private var clipLoader: FeedLoader<Reel>? = null
    private var clipFeedMenu: android.widget.PopupWindow? = null


    var totalAvailableCoins: Int? = null
    private var isLoadMore = false

    private val viewModel2: HomeViewModel by viewModels()

    private val args by lazy {
        try {
            ReelsFragmentArgs.fromBundle(requireArguments())
        } catch (e: Exception) {
            null
        }
    }
    private var from = ""
    private var reelPosition = ""
    private var commentOnReelPosition = 0
    private var targetPosition = 0
    private val viewModel6: StatusViewModel by activityViewModels()
    private lateinit var statusListGlobal: List<StoryUser>

    private val progressHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val progressUpdateRunnable = object : Runnable {
        override fun run() {
            if (::exoPlayer.isInitialized && isAdded && !isDetached) {
                val duration = exoPlayer.duration
                val position = exoPlayer.currentPosition
                if (duration > 0 && ::adapter.isInitialized) {
                    val holder = adapter.currentViewHolder
                        ?: (binding.viewPager.getChildAt(0) as? androidx.recyclerview.widget.RecyclerView)
                            ?.findViewHolderForAdapterPosition(binding.viewPager.currentItem) as? ReelAdapter.ReelViewHolder
                    holder?.updateProgress(position, duration)
                }
            }
            progressHandler.postDelayed(this, 50)
        }
    }
    private fun Reel.mediaUrl(): String =
        if (assetType == "I") assetUrl
        else (playback_url?.takeIf { it.isNotBlank() } ?: assetUrl)

    /** Volume button pressed on a muted Clip: sound back, speaker icon follows (Ajay 2026-12-24). */
    private fun unmuteClip() {
        val ctx = context ?: return
        if (!::exoPlayer.isInitialized || !UserDataManager.isReelMute(ctx)) return
        UserDataManager.setReelMute(ctx, false)
        exoPlayer.volume = 1f
        if (::adapter.isInitialized) adapter.currentViewHolder?.updateMuteIcon()
    }

    private fun startProgressUpdates() {
        progressHandler.removeCallbacks(progressUpdateRunnable)
        progressHandler.post(progressUpdateRunnable)
    }

    private fun stopProgressUpdates() {
        progressHandler.removeCallbacks(progressUpdateRunnable)
    }

    @OptIn(UnstableApi::class)
    override fun initView(savedInstanceState: Bundle?) {
    }

    private fun hitGetReelsApi(currentPage: Int) {
        RTVariable.REELS_CURRENT_PAGE = currentPage
        viewModel.commentPayloadCache = null
        UserDataManager.setReelsPosition(requireContext(), 0)
        Log.e("PAGE", "PAGE>>> " + currentPage.toString())
        viewModel.hitGetReelsApi(
            "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                requireContext(),
                LOGIN_DATA
            )?.payload?.authToken, currentPage.toString(), "6"
        )
    }

    override fun getLayoutId(): Int {
        return R.layout.fragment_reels
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        com.app.hihlo.utils.VolumeUnmute.whileResumed(viewLifecycleOwner) { unmuteClip() }
        com.app.hihlo.utils.shadow.LightBackdrop(view).follow(viewLifecycleOwner.lifecycle)
        RTVariable.bottom_page = 2
        com.app.hihlo.utils.ClipSizeLog.d("ClipsPage onViewCreated")
        // TEMPORARY (HihloClipSize): page + pager size/position/scale every frame they change.
        com.app.hihlo.utils.ClipSizeLog.watchFrames(binding.root, "ClipsPage") {
            "root=${com.app.hihlo.utils.ClipSizeLog.size(binding.root)} pager=${com.app.hihlo.utils.ClipSizeLog.size(binding.viewPager)} " +
                "sc=${binding.viewPager.scaleX} ty=${binding.viewPager.translationY} a=${binding.viewPager.alpha} item=${binding.viewPager.currentItem} " +
                "resumed=${isResumed}"
        }
        setObserver()
        viewPagerCallback()
        binding.swipeRefresh.applyCustomSpinner()
        binding.swipeRefresh.setOnRefreshListener {
            if (System.currentTimeMillis() - lastRefreshTime < 2000) {
                binding.swipeRefresh.finishRefresh()
                return@setOnRefreshListener
            }
            lastRefreshTime = System.currentTimeMillis()
            refreshReels()
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (::commentsBottomSheetFragment.isInitialized &&
                    (commentsBottomSheetFragment.isVisible || commentsBottomSheetFragment.dialog?.isShowing == true)
                ) {
                    commentsBottomSheetFragment.dismissAllowingStateLoss()
                    return
                }
                isEnabled = false
                requireActivity().onBackPressedDispatcher.onBackPressed()
                isEnabled = true
            }
        })
        from = args?.from ?: arguments?.getString("from") ?: "home"
        RTVariable.REELS_FROM = from

        val passedPos = args?.reelPosition?.takeIf { it.isNotBlank() }
            ?: arguments?.getString("reelPosition")?.takeIf { it.isNotBlank() }

        if (RTVariable.REELS_FROM == "profile"||
            RTVariable.REELS_FROM == "homeVideo") {
            val source = profileFeed
            if (source != null) {
                reelPosition = source.clipPosition.toString()
            } else {
                reelPosition = passedPos ?: "0"
                currentReelsList.clear()
                currentReelsList.addAll(args?.reels?.reels ?: mutableListOf())
            }
        } else {
            targetPosition = UserDataManager.getReelsPosition(requireContext())
            reelPosition = when {
                passedPos != null -> passedPos
                targetPosition >= 0 -> targetPosition.toString()
                reelPosition.isNotEmpty() -> reelPosition
                else -> "0"
            }
        }

        // Stream reels in chunks: keep only a few seconds buffered ahead instead of
        // pulling up to 2 minutes (effectively the whole file) for every reel.
        exoPlayer = ExoPlayer.Builder(requireContext())
            .setLoadControl(com.app.hihlo.utils.MediaStreaming.chunkedLoadControl())
            .setBandwidthMeter(com.app.hihlo.utils.MediaStreaming.bandwidthMeter(requireContext()))
            .setMediaSourceFactory(com.app.hihlo.utils.MediaStreaming.mediaSourceFactory(requireContext()))
            .build()
        exoPlayer.repeatMode = Player.REPEAT_MODE_ONE
        com.app.hihlo.utils.VideoRestart.register(exoPlayer)
        Log.i("TAG", "initView: " + currentReelsList)
        Log.i("TAG", "initView: " + RTVariable.REELS_FROM)
        if (RTVariable.REELS_FROM == "profile"|| RTVariable.REELS_FROM == "homeVideo") {
            binding.swipeRefresh.isEnabled = false
            binding.viewPager.isUserInputEnabled = from != "homeVideo"
            updateBottomCommentBarPadding()
            binding.root.post {
                updateBottomCommentBarPadding()
                ViewCompat.requestApplyInsets(binding.root)
            }
            viewPagerAdapter(mutableListOf())
            adapter.updateList(currentReelsList)

            val initialPos = reelPosition.toIntOrNull()?.coerceIn(0, (currentReelsList.size - 1).coerceAtLeast(0)) ?: 0
            binding.viewPager.setCurrentItem(initialPos, false)
            adapter.currentPlayingPosition = initialPos

            viewLifecycleOwner.lifecycleScope.launch {
                delay(200)
                binding.viewPager.setCurrentItem(initialPos, false)
            }

//             Show transparent back button when coming from profile
            // Show transparent back button for profile and home video
            // (inside the profile tabs, Back is in the header above this page)
            binding.backButton.isVisible = profileFeed == null
            binding.backButton.setOnClickListener {
                findNavController().popBackStack()
            }
            setProfileCommentBarUI()
            profileFeed?.let { observeProfileFeed(it) }

            val openComment = arguments?.getBoolean("openComment") == true
            if (openComment) {
                viewLifecycleOwner.lifecycleScope.launch {
                    delay(400)
                    val targetReel = currentReelsList.getOrNull(initialPos)
                    if (targetReel != null) {
                        commentOnReelPosition = initialPos
                        this@ReelsFragment.reelId = targetReel.id.toString()
                        val cached = CommentPrefs.getPayload(requireContext(), targetReel.id)
                            ?: Payload(comments = emptyList())
                        openCommentsBottomSheet(cached, isMoreMode = false)
                    }
                }
            }
        } else {
            binding.bottomCommentBar.isVisible = false
            binding.swipeRefresh.isEnabled = true
            viewPagerAdapter(mutableListOf())
            setReelsAdapterPagination()
            // Coming back to the Reels tab: stay on the same reel, at the same
            // time, instead of reloading from the first reel.
            if (!restoreReelsSession()) refreshReels()
            setupClipFeedPill()
        }

        viewModel.hitCoinDetailsApi(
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
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(1000)
                    // Another tab is on screen: this news is for that one.
                    if (profileFeed != null && !isResumed) continue
                    if (RTVariable.COMMENT_DELETED) {
                        RTVariable.COMMENT_DELETED = false
                        //hitGetReelsApi(currentPage)
                        adapter.updateCommentCount(
                            RTVariable.POST_POSITION,
                            RTVariable.COMMENT_COUNT
                        )
                        updateCommentBar(binding.viewPager.currentItem)
                    } else if (!isChosenFeed && !isCommentsSheetOpen) {
                        // A chosen feed is not in these pages. Not while the comments are open
                        // (Ajay 2026-12-27): a clips list every second made typing stutter.
                        Log.e("RRRRR", "RRRRR>>>" + RTVariable.REELS_CURRENT_PAGE)
                        getReels(RTVariable.REELS_CURRENT_PAGE, 6)
                    }
                }
            }
        }
        requireActivity().supportFragmentManager.setFragmentResultListener(
            "self",
            viewLifecycleOwner
        ) { _, _ ->
            Log.i("TAG", "onViewCreated: chatIconTap")
            refreshReels()
        }
        requireActivity().supportFragmentManager.setFragmentResultListener(
            "other",
            viewLifecycleOwner
        ) { _, _ ->
            Log.i("TAG", "onViewCreated: chatIconTap")
            RTVariable.REELS_INSTANCE_KEY_ID = 0
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(500)
                    if (profileFeed != null && !isResumed) continue
                    if (RTVariable.IS_STATUS_VIEWER_ACTIVATED) {
                        RTVariable.IS_STATUS_VIEWER_ACTIVATED = false
                        getRefreshStory(1, 0)
                        getRefreshMainStory(0)
                    }
                    if (!RTVariable.IS_STORY_CLICKED_FRON_REELS) {
                        RTVariable.IS_STORY_CLICKED_FRON_REELS = true
                        exoPlayer.play()
                    }
                }
            }
        }
    }

    /** Clips tab: more clips were read, or the person has none. */
    private fun observeProfileFeed(source: ProfileFeedViewModel) {
        com.app.hihlo.ui.common.EmptyState.bind(
            binding.emptyState, R.drawable.ic_empty_clips, R.string.empty_clips_title,
            if (source.isMine) R.string.empty_clips_subtitle else null
        )
        // The strip behind the tab pills stays black: the clip starts under it and is never
        // drawn in it, also while swiping up and down.
        // The page reaches the screen bottom (Ajay 2026-12-27); the clip still ends above the
        // phone's own buttons.
        binding.root.setPadding(
            0, com.app.hihlo.ui.profile.feed.ProfileFeedFragment.headerHeight(resources),
            0, (activity as? com.app.hihlo.ui.home.activity.HomeActivity)?.phoneButtonsSpace() ?: 0
        )
        (binding.root as ViewGroup).clipToPadding = true
        val icon = androidx.core.content.ContextCompat.getDrawable(requireContext(), R.drawable.ic_saved_clip)?.mutate()
        val iconSize = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._10sdp)
        icon?.setBounds(0, 0, iconSize, iconSize)
        binding.clipCounter.setCompoundDrawablesRelative(icon, null, null, null)
        binding.clipCounter.setTextSize(TypedValue.COMPLEX_UNIT_PX, 9.6f * resources.getDimension(com.intuit.sdp.R.dimen._1sdp))
        fun update() {
            val shown = adapter.itemCount
            if (source.clips.size > shown) {
                adapter.appendReels(source.clips.drop(shown).toMutableList())
            } else if (source.clips.size < shown) {
                // Deleted, here or on the Post tab: the same clip stays, or the next one comes.
                val at = binding.viewPager.currentItem
                val same = adapter.getReel(at)?.id?.let { id -> source.clips.indexOfFirst { it.id == id } } ?: -1
                showClipsAfterDelete(source, if (same >= 0) same else at)
            }
            binding.emptyState.root.isVisible = source.clips.isEmpty() && source.ended(ProfileFeedViewModel.TAB_CLIPS)
            updateClipCounter()
        }
        update()
        source.changed(ProfileFeedViewModel.TAB_CLIPS).observe(viewLifecycleOwner) { update() }
    }

    /** "Clips 3/7": the clip on screen and how many this person has. */
    private fun updateClipCounter() {
        val source = profileFeed ?: return
        if (_binding == null) return
        val total = source.total(ProfileFeedViewModel.TAB_CLIPS)
        binding.clipCounter.isVisible = source.clips.isNotEmpty()
        binding.clipCounter.text = "Clips ${source.clipPosition + 1}/$total"
    }

    /** Back from the Post tab: a clip liked or commented on there shows it here. */
    private fun refreshLikesAndComments() {
        val rv = binding.viewPager.getChildAt(0) as? androidx.recyclerview.widget.RecyclerView ?: return
        for (i in 0 until rv.childCount) {
            val holder = rv.getChildViewHolder(rv.getChildAt(i)) as? ReelAdapter.ReelViewHolder ?: continue
            val clip = adapter.getReel(holder.bindingAdapterPosition) ?: continue
            holder.sideOptionAdapter?.update(clip.isLiked, clip.likesCount)
            holder.sideOptionAdapter?.updateCommentCountDeleted(clip.commentsCount)
        }
    }

    /** The clip's icons, name ... step aside for the comments; the counter goes with them. */
    private fun setClipControlsVisible(visible: Boolean, animate: Boolean) {
        (binding.viewPager.adapter as? ReelAdapter)?.setReelControlsVisible(visible, animate)
        val alpha = if (visible) 1f else 0f
        listOf(binding.clipCounter, binding.clipFeedPill).forEach {
            it.animate().cancel()
            if (animate) it.animate().alpha(alpha).setDuration(200).start() else it.alpha = alpha
        }
        binding.clipFeedPill.isEnabled = visible
    }

    private var titleHidden = false
    private var titleAnim: android.animation.ObjectAnimator? = null

    /**
     * Clips tab: the "Clips" title slides away while swiping up to the next clip and comes back
     * while swiping down, as the header of the Home feed does (Ajay 2026-12-28).
     */
    private fun followSwipeWithTitle() {
        binding.viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            private var last = binding.viewPager.currentItem.toFloat()
            private var swiping = false

            override fun onPageScrollStateChanged(state: Int) {
                swiping = state != ViewPager2.SCROLL_STATE_IDLE
            }

            override fun onPageScrolled(position: Int, positionOffset: Float, positionOffsetPixels: Int) {
                val at = position + positionOffset
                val moved = (at - last) * (_binding?.viewPager?.height ?: return)
                if (at > 0f && kotlin.math.abs(moved) <= 6) return
                last = at
                // Without a finger the list jumped to another place: a fresh start.
                setTitleHidden(swiping && at > 0f && moved > 0)
            }
        })
    }

    private fun setTitleHidden(hide: Boolean) {
        val pill = _binding?.clipFeedPill ?: return
        if (hide == titleHidden) return
        titleHidden = hide
        titleAnim?.cancel()
        titleAnim = android.animation.ObjectAnimator.ofFloat(
            pill, View.TRANSLATION_Y, if (hide) -pill.bottom.toFloat() else 0f
        ).setDuration(180).also { it.start() }
    }

    private fun setupClipFeedPill() {
        titleHidden = false
        followSwipeWithTitle()
        val pill = binding.clipFeedPill
        FeedChooser.bindPill(pill, clipFeed.pageTitle)
        pill.isVisible = true
        binding.clipFeedLoading.indeterminateDrawable = requireContext().createPinkProgressDrawable()
        pill.setOnClickListener {
            if (clipFeedMenu?.isShowing == true) return@setOnClickListener
            // The menu draws the same pill over this one: chevron up on both.
            binding.clipFeedPill.findViewById<View>(R.id.clipFeedChevron).rotation = 180f
            clipFeedMenu = FeedChooser.show(
                anchor = pill,
                title = "Choose Clip Feed",
                options = ClipFeedType.entries,
                current = clipFeed,
                pillName = clipFeed.pageTitle,
                onPick = { applyClipFeed(it) },
                onClosed = {
                    clipFeedMenu = null
                    _binding?.clipFeedPill?.findViewById<View>(R.id.clipFeedChevron)?.rotation = 0f
                }
            )
        }
    }

    private fun applyClipFeed(type: ClipFeedType) {
        if (_binding == null || type == clipFeed) return
        if (clipFeed == ClipFeedType.ALL) rememberAllPlace() else keepChosenClipChanges()
        clipLoader?.cancel()
        clipLoader = null
        clipFeed = type
        FeedChooser.bindPill(binding.clipFeedPill, type.pageTitle)
        if (type == ClipFeedType.ALL) {
            chosenClips.clear()
            updateClipFeedState()
            val all = RTVariable.reelsCache
            if (all.isEmpty()) return refreshReels()
            showClips(all.indexOfFirst { it.id.toString() == RTVariable.REELS_RESUME_ID }.coerceAtLeast(0))
            return
        }
        // Clips of this feed that are already here start at once, the rest follows after them.
        // Trending is put in order first, so nothing of it is shown before.
        val here = if (type == ClipFeedType.TRENDING) emptyList()
            else RTVariable.reelsCache.filter { type.matches(it) }.distinctBy { it.id }
        chosenClips.clear()
        chosenClips.addAll(here)
        showClips(0)
        loadChosenClips(type, here, replace = false)
    }

    /** [replace] (pull to refresh): the clips on screen stay until the first new ones are there. */
    private fun loadChosenClips(type: ClipFeedType, here: List<Reel>, replace: Boolean) {
        val app = requireContext().applicationContext
        clipLoader?.cancel()
        var old = replace
        clipLoader = FeedLoader(
            scope = viewLifecycleOwner.lifecycleScope,
            keyOf = { it.id },
            shown = here,
            pagesFirst = if (type == ClipFeedType.TRENDING) 3 else 1,
            order = { clips -> clips.sortedByDescending { FeedSources.score(it) } },
            fetch = { page -> FeedSources.clips(app, type, page) },
            onItems = { clips ->
                val first = old || chosenClips.isEmpty()
                if (old) chosenClips.clear()
                old = false
                chosenClips.addAll(clips)
                if (first) showClips(0) else adapter.appendReels(clips.toMutableList())
                updateClipFeedState()
            },
            onIdle = { loader ->
                if (old && !loader.failed) {
                    chosenClips.clear()
                    showClips(0)
                }
                old = false
                binding.swipeRefresh.finishRefresh()
                updateClipFeedState()
            }
        ).also { it.loadMore() }
        updateClipFeedState()
    }

    /** Spinner while the first clips of a chosen feed are read, a line of text when it has none. */
    private fun updateClipFeedState() {
        val b = _binding ?: return
        val loader = clipLoader
        val none = isChosenFeed && chosenClips.isEmpty()
        b.clipFeedLoading.isVisible = none && loader?.loading == true
        b.clipFeedEmpty.isVisible = none && loader?.loading == false
        b.clipFeedEmpty.text = if (loader?.failed == true) "Couldn't load. Pull down to try again." else clipFeed.emptyText
    }

    /** The list on screen changed as a whole: [position] of [currentReelsList] plays from its start. */
    private fun showClips(position: Int) {
        setTitleHidden(false)
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        adapter.currentViewHolder = null
        adapter.updateList(currentReelsList.toMutableList())
        binding.viewPager.setCurrentItem(position, false)
        // The page number often stays the same, so the pager reports nothing: start the clip here.
        binding.viewPager.post {
            if (_binding != null && currentReelsList.isNotEmpty()) pageCallback?.onPageSelected(position)
        }
    }

    /** All: the clip on screen, for coming back to it (tab opened again, or All chosen again). */
    private fun rememberAllPlace() {
        val position = binding.viewPager.currentItem
        // Ajay 2026-12-17: back on the Clips tab the same clip starts from the beginning.
        RTVariable.REELS_RESUME_MS = 0L
        RTVariable.REELS_RESUME_ID = RTVariable.reelsCache.getOrNull(position)?.id?.toString() ?: ""
        UserDataManager.setReelsPosition(requireContext(), position)
    }

    /** Likes, follows ... made in a chosen feed also show in All (its clips are other objects). */
    private fun keepChosenClipChanges() {
        val byId = chosenClips.associateBy { it.id }
        val follow = chosenClips.associate { it.creatorId to it.isFollowing }
        RTVariable.reelsCache.forEach { clip ->
            follow[clip.creatorId]?.let { clip.isFollowing = it }
            val now = byId[clip.id] ?: return@forEach
            clip.isLiked = now.isLiked
            clip.likesCount = now.likesCount
            clip.commentsCount = now.commentsCount
            clip.isReposted = now.isReposted
            clip.repostsCount = now.repostsCount
            clip.isSaved = now.isSaved
            clip.isCommentOff = now.isCommentOff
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
                    viewModel2.stories = response.payload.stories
                    adapter.updateStories(viewModel2.stories)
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

    /** Shows the reels list kept from the last visit, at the saved reel. */
    private fun restoreReelsSession(): Boolean {
        val saved = RTVariable.reelsCache
        val savedId = RTVariable.REELS_RESUME_ID
        if (saved.isEmpty() || !RTVariable.IS_REELS_LOADED || savedId.isEmpty()) return false
        // The shared cache can be replaced by a single-video viewer; only
        // restore when the reel the user left is still in it.
        val index = saved.indexOfFirst { it.id.toString() == savedId }
        if (index < 0) return false
        currentPage = RTVariable.REELS_CURRENT_PAGE.coerceAtLeast(1)
        isLoading = true // allow loading the next page from here
        val reel = saved[index]
        pendingResumeIndex = index
        pendingResumeMs = RTVariable.REELS_RESUME_MS
        adapter.updateList(saved.toMutableList())
        adapter.currentPlayingPosition = index
        binding.viewPager.setCurrentItem(index, false)
        binding.viewPager.postDelayed({
            // onPageSelected normally starts it; do it here if it didn't fire.
            if (pendingResumeIndex != index || !isAdded || view == null) return@postDelayed
            val rv = binding.viewPager.getChildAt(0) as? androidx.recyclerview.widget.RecyclerView
            val holder = rv?.findViewHolderForAdapterPosition(index) as? ReelAdapter.ReelViewHolder
            if (holder != null) {
                holder.showThumbnail()
                holder.showLoader()
                holder.playerView.isVisible = true
                holder.playerView.alpha = 0f
                holder.playerView.setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                holder.attachPlayer()
                // Posted size from the first frame (cover shape until the video reports its own).
                holder.applyNormalResizeMode()
                adapter.applyCornerRadiusToViewHolder(holder)
                holder.updateMuteIcon()
                holder.updateProgress(0f)
                adapter.currentViewHolder = holder
            }
            RTVariable.REELS_POSITION = index
            RTVariable.REELS_ID = reel.id.toString()
            updateCommentBar(index)
            playVideo(reel.mediaUrl(), takeResumeFor(index))
        }, 400)
        return true
    }

    private fun refreshReels() {
        if (isChosenFeed) return loadChosenClips(clipFeed, emptyList(), replace = true)
        pendingResumeIndex = -1
        pendingResumeMs = 0L
        currentPage = 1
        currentReelsList.clear()
        if (::adapter.isInitialized) {
            adapter.updateList(mutableListOf())
        }
        RTVariable.REELS_CURRENT_PAGE = 1
        binding.swipeRefresh.isEnabled = true
        UserDataManager.setReelsPosition(requireContext(), 0)
        hitGetReelsApi(1)
    }

    private fun getReels(current_page: Int, limit: Int) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val response = RetrofitBuilder.apiService.getReels(
                    token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        requireContext(),
                        LOGIN_DATA
                    )?.payload?.authToken,
                    page = current_page.toString(),
                    limit = limit.toString()
                )
                if (response.status == 1 && response.code == 200) {
                    if (response.payload.reels?.isNotEmpty() == true) {
                        val commentsCount =
                            response.payload.reels.find { reel -> reel.id == RTVariable.REELS_ID.toInt() }?.commentsCount
                                ?: 0
                        Log.e("TTTTT", "TTTTT>>>" + commentsCount)
                        adapter.updateCommentCount(RTVariable.POST_POSITION, commentsCount)
                    }
                }
            } catch (e: Exception) {
                logD(e.message?:"Issue in getting reels")
            }
        }
    }

    private fun viewPagerAdapter(reels: MutableList<Reel>) {
        adapter = ReelAdapter(
            Preferences.getCustomModelPreference<LoginResponse>(
                requireContext(),
                LOGIN_DATA
            )?.payload?.userId.toString(),
            reels,
            exoPlayer,
            ::followSelected,
            ::openUploadBottomSheet,
            ::openSideOptions,
            ::openUserProfile,
            ::openStatusFromReel,
            ::shareReelSelected,
            from
        ) { position, reelId, reelPosition, isLikedStatus ->
            commentOnReelPosition = reelPosition
            when (position) {
                0 -> {
                    val currentStatus = adapter.getReel(reelPosition)?.isLiked
                        ?: currentReelsList.getOrNull(reelPosition)?.isLiked
                        ?: isLikedStatus
                    val newStatus = if (currentStatus == 1) 2 else 1
                    adapter.updateLike(reelPosition, newStatus)
                    currentReelsList.getOrNull(reelPosition)?.isLiked = newStatus
//                    viewModel.hitLikeReelApi(
//                        "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
//                            requireContext(),
//                            LOGIN_DATA
//                        )?.payload?.authToken, reelId.toString()
//                    )
                    if (from == "homeVideo") {
                        val targetReel = currentReelsList.getOrNull(reelPosition) ?: adapter.getReel(reelPosition)
                        if (targetReel != null) {
                            viewLifecycleOwner.lifecycleScope.launch {
                                try {
                                    Log.d(
                                        "HOME_REEL_LIKE_DEBUG",
                                        "likePost -> postId=${targetReel.id}, " +
                                                "imageIndex=0, " +
                                                "assetUrl=${targetReel.assetUrl}"
                                    )

                                    val response = RetrofitBuilder.apiService.likePost(
                                        token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                                            requireContext(),
                                            LOGIN_DATA
                                        )?.payload?.authToken,
                                        postId = targetReel.id.toString(),
                                        image_index = 0,
                                        asset_url = targetReel.assetUrl
                                    )

                                    Log.d(
                                        "HOME_REEL_LIKE_DEBUG",
                                        "response -> status=${response.status}, " +
                                                "code=${response.code}, " +
                                                "message=${response.message}"
                                    )

                                } catch (e: Exception) {
                                    Log.e(
                                        "HOME_REEL_LIKE_DEBUG",
                                        "likePost exception",
                                        e
                                    )
                                }
                            }
                        }

                    } else {
                        viewModel.hitLikeReelApi(
                            "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                                requireContext(),
                                LOGIN_DATA
                            )?.payload?.authToken,
                            reelId.toString()
                        )
                    }
                }

                1 -> {
                    if (!isAdded || context == null) return@ReelAdapter
                    this.reelId = reelId.toString()
                    this.commentOnReelPosition = reelPosition
                    val cached = CommentPrefs.getPayload(requireContext(), reelId)
                        ?: Payload(comments = emptyList())
                    openCommentsBottomSheet(cached, isMoreMode = false)
                    viewModel.hitGetReelCommentsApi(
                        "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                            requireContext(),
                            LOGIN_DATA
                        )?.payload?.authToken, reelId.toString(), "1", "10"
                    )
                }

                11 -> {
                    if (!isAdded || context == null) return@ReelAdapter
                    this.reelId = reelId.toString()
                    this.commentOnReelPosition = reelPosition
                    openCaptionSheet(reelPosition)
                }

                2 -> {
                    val targetReel = currentReelsList.getOrNull(reelPosition)
                        ?: currentReelsList.find { it.id == reelId }
                    val creatorId = targetReel?.creatorId ?: 0
                    val creatorName = targetReel?.creator?.name ?: targetReel?.creator?.username ?: ""
                    openCoinsBottomSheet(
                        reelId,
                        creatorId,
                        creatorName
                    )
                }
            }
        }
        binding.viewPager.adapter = adapter
        binding.viewPager.offscreenPageLimit = 1
        binding.viewPager.setPageTransformer(null)
        binding.viewPager.clipToPadding = false
        binding.viewPager.clipChildren = false
        (binding.viewPager.getChildAt(0) as? androidx.recyclerview.widget.RecyclerView)?.apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            setPadding(0, 0, 0, 0)
            clipToPadding = false
            clipChildren = false
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            // The keyboard here always belongs to the comment sheet on top. This page used to
            // follow it too: its bar grew by the keyboard on every frame and the clips could be
            // bound again, all unseen behind the sheet (Ajay 2026-12-27, laggy comments).
            // restoreReelVideo asks for the insets again when the sheet has closed.
            if (_binding == null || isCommentsSheetOpen || insets.isVisible(WindowInsetsCompat.Type.ime())) {
                return@setOnApplyWindowInsetsListener insets
            }
            val statusBarHeight = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            val navBarHeight = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val effectiveNav = if (navBarHeight > 0) navBarHeight else getSystemNavigationBarHeight()

            binding.backButton.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = if (statusBarHeight > 0) statusBarHeight + (8f * resources.displayMetrics.uiDensity).toInt() else (44f * resources.displayMetrics.uiDensity).toInt()
            }

            // Same line as the clip's share icon (ReelsAdapter puts it there).
            binding.clipFeedPill.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = if (statusBarHeight > 0) statusBarHeight + (10f * resources.displayMetrics.uiDensity).toInt()
                    else (44f * resources.displayMetrics.uiDensity).toInt()
            }

            updateBottomCommentBarPadding()

            // Under the profile tabs the clip starts below the status bar: only the usual small
            // gap on top (0 would mean "height unknown" to the adapter).
            adapter.setSystemInsets(if (profileFeed != null) 1 else statusBarHeight, effectiveNav)
            insets
        }

        exoPlayer.addListener(object : Player.Listener {
            private fun getActiveHolder(): ReelAdapter.ReelViewHolder? {
                return adapter.currentViewHolder ?: (binding.viewPager.getChildAt(0) as? androidx.recyclerview.widget.RecyclerView)?.findViewHolderForAdapterPosition(binding.viewPager.currentItem) as? ReelAdapter.ReelViewHolder
            }

            override fun onPlaybackStateChanged(state: Int) {
                val holder = getActiveHolder() ?: return

                when (state) {
                    Player.STATE_BUFFERING -> {
                        holder.showLoader()
                    }

                    Player.STATE_READY -> {
                        // Shown only once its posted size is known (no full-screen first frame).
                        holder.revealVideo()
                        startProgressUpdates()
                    }

                    Player.STATE_ENDED -> {
                        exoPlayer.seekTo(0)
                        exoPlayer.play()
                    }

                    Player.STATE_IDLE -> {
                    }
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: androidx.media3.common.Player.PositionInfo,
                newPosition: androidx.media3.common.Player.PositionInfo,
                reason: Int
            ) {
                // Rewound while the app was away: the line is at the start before the page shows.
                val duration = exoPlayer.duration
                if (!isResumed && duration > 0) getActiveHolder()?.updateProgress(newPosition.positionMs, duration)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    val holder = getActiveHolder()
                    holder?.revealVideo()
                    startProgressUpdates()
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                Log.e("REELS_EXO", "ExoPlayer Error: ${error.message}", error)
                getActiveHolder()?.hideLoader()
                try {
                    val pos = exoPlayer.currentPosition
                    exoPlayer.prepare()
                    if (pos > 0) exoPlayer.seekTo(pos)
                    // Never start behind another app; onResume plays it.
                    if (isResumed) exoPlayer.play()
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }

            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                com.app.hihlo.utils.ClipSizeLog.d("ClipsPage player video size ${videoSize.width}x${videoSize.height}")
                val holder = getActiveHolder() ?: return
                // A rotated clip must stay FIT (whole video). This listener used to force ZOOM on
                // every size change (first frame, and each HLS quality switch), which cropped
                // the rotated video (Ajay 2026-12-14).
                if (holder.isRotated) return
                // Clip shape known now: ZOOM only for screen-shaped clips, others whole (FIT).
                holder.applyNormalResizeMode()
            }

            override fun onRenderedFirstFrame() {
                val holder = getActiveHolder()
                holder?.onFirstFrameRendered()
                startProgressUpdates()
                // Current clip is on screen: now prepare the next clip's first frame.
                binding.viewPager.postDelayed({ if (_binding != null) makeNextPoster(binding.viewPager.currentItem + 1) }, 700)
            }
        })
    }

    fun openSideOptions(reelId: Int, position: Int, view: View) {
        val reel = currentReelsList.getOrNull(position)
            ?: currentReelsList.getOrNull(binding.viewPager.currentItem)

        val reelCreatorId = reel?.creatorId?.toString() ?: ""
        // Own clip = creator is the LOGGED-IN user. (Before, this compared with `userId`,
        // which this screen sets to the current clip's creator on every swipe, so every
        // clip, others' too, got the own menu: Edit / Turn off commenting / Delete.)
        val loginUserId = Preferences.getCustomModelPreference<LoginResponse>(
            requireContext(), LOGIN_DATA
        )?.payload?.userId?.toString().orEmpty()
        val isOwnReel = reelCreatorId.isNotEmpty() && reelCreatorId != "0" &&
            loginUserId.isNotEmpty() && reelCreatorId == loginUserId

        if (isOwnReel) {
            // Own clip (Ajay reference 2026-12-09): Edit, Pin to profile, Save, Share,
            // Turn off commenting, Delete. Only Share and Delete have an API.
            com.app.hihlo.utils.PostOptionsMenu.showOwn(
                view,
                // Save (Ajay 2026-12-17): saved Clips show on the Settings > Saved page.
                onSave = { reel?.let { toggleSavedClip(it) } },
                isSaved = com.app.hihlo.utils.SavedStore.resolve(requireContext(), reel?.id, true, reel?.isSaved),
                onShare = { reel?.assetUrl?.let { shareReelSelected(it) } },
                // Turn off / on commenting (Ajay 2026-12-15): rail comment row + bar follow.
                onTurnOffComments = {
                    val r = reel ?: return@showOwn
                    activity?.let { act ->
                        com.app.hihlo.utils.CommentsOff.toggleFromMenu(
                            act, commentsKind(), r.id, commentsOffFor(r)
                        ) { now ->
                            r.isCommentOff = if (now) 1 else 0
                            if (_binding != null) {
                                adapter.refreshCommentsOff()
                                updateCommentBar(binding.viewPager.currentItem)
                            }
                        }
                    }
                },
                commentsOff = reel?.let { commentsOffFor(it) } ?: false,
                onDelete = { confirmDeleteClip(reelId.toString()) }
            )
            return
        }

        // Other user's clip: same menu as a Home post (Ajay reference 2026-12-09).
        // Save uses save-content / unsave-content; Interested / Not interested have no API yet.
        val targetUser = reelCreatorId.ifEmpty { userId }
        com.app.hihlo.utils.PostOptionsMenu.show(
            view,
            com.app.hihlo.utils.PostOptionsMenu.Actions(
                onSave = { reel?.let { toggleSavedClip(it) } },
                isSaved = com.app.hihlo.utils.SavedStore.resolve(requireContext(), reel?.id, true, reel?.isSaved),
                onShare = { reel?.assetUrl?.let { shareReelSelected(it) } },
                onCopyLink = {
                    val raw = reel?.assetUrl
                    if (!raw.isNullOrBlank()) {
                        val url = if (raw.startsWith("http")) raw else "https://$raw"
                        val cm = requireContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                            as android.content.ClipboardManager
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("Clip link", url))
                        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
                            com.app.hihlo.utils.PostOptionsMenu.snackbar(requireActivity(), "Link copied")
                        }
                    }
                },
                onInterested = {
                    com.app.hihlo.utils.PostOptionsMenu.snackbar(
                        requireActivity(), "We'll suggest more clips like this for 30 days.", onUndo = {}
                    )
                },
                onNotInterested = {
                    com.app.hihlo.utils.PostOptionsMenu.snackbar(
                        requireActivity(), "We'll suggest fewer clips like this.", onUndo = {}
                    )
                },
                // Follow / Unfollow row (Ajay reference 2026-12-14): same flow as the
                // Follow pill on the clip (Unfollow asks first).
                isFollowing = reel?.isFollowing == 1,
                onFollowToggle = if (reel == null || reel.creatorId == 0) null else ({
                    val pos = currentReelsList.indexOf(reel).takeIf { it >= 0 }
                        ?: binding.viewPager.currentItem
                    followSelected(reel.creatorId, pos, if (reel.isFollowing == 1) 1 else 2)
                }),
                onBlock = { openClipBlockFlag("block", targetUser) },
                onReport = { openClipBlockFlag("flag", targetUser) }
            )
        )
    }

    /** Reason list + API for Block ("block") / Report ("flag") from the clip menu. */
    private fun openClipBlockFlag(screen: String, targetUser: String) {
        val bottomSheetFragment = BlockFlagBottomSheet()
        bottomSheetFragment.arguments = Bundle().apply {
            putString("screen", screen)
            putString("userId", targetUser)
        }
        bottomSheetFragment.onBlockSuccessful = {
            bottomSheetFragment.dismiss()
            if (screen == "block" && from == "profile") findNavController().popBackStack()
        }
        bottomSheetFragment.show(
            requireActivity().supportFragmentManager,
            if (screen == "block") "BlockBottomSheet" else "FlagBottomSheet"
        )
    }

    fun openStatusFromReel(creatorId: String, isStoryUploaded: Int, imageView: View) {
        reelPosition = binding.viewPager.currentItem.toString()
        if (isStoryUploaded == 1) {
            RTVariable.IS_STORY_CLICKED_FRON_REELS = true
            exoPlayer.pause()
            val list = if (::statusListGlobal.isInitialized && statusListGlobal.isNotEmpty()) {
                statusListGlobal
            } else if (RTVariable.statusListGlobal.isNotEmpty()) {
                RTVariable.statusListGlobal
            } else {
                emptyList()
            }
            val hasUserStory = list.any { it.user_id.toString() == creatorId }
            if (list.isEmpty() || !hasUserStory) {
                openUserProfile(creatorId)
                return
            }
            val location = IntArray(2)
            imageView.getLocationOnScreen(location)
            val centerX = location[0] + imageView.width / 2
            val centerY = location[1] + imageView.height / 2
            val intent = Intent(requireContext(), PlayStatusActivity::class.java)
            val json = Gson().toJson(list)
            intent.putExtra("story_list", json)
            intent.putExtra("is_play_single", true)
            intent.putExtra("user_id", creatorId)
            intent.putExtra("start_x", centerX)
            intent.putExtra("start_y", centerY)
            intent.putExtra("start_width", imageView.width)
            intent.putExtra("start_height", imageView.height)
            startActivity(intent)
            requireActivity().overridePendingTransition(0, 0)
        } else {
            openUserProfile(creatorId)
        }
    }

    fun openUserProfile(userId: String) {
        reelPosition = binding.viewPager.currentItem.toString()
        val currentUserId = Preferences.getCustomModelPreference<LoginResponse>(
            requireContext(),
            LOGIN_DATA
        )?.payload?.userId.toString()
        val isMyProfile = if (userId == currentUserId) "1" else "0"
        findNavController().navigate(
            R.id.profileFragment, android.os.Bundle().apply {
                putString("isMyProfile", isMyProfile)
                putString("userId", userId)
                putString("from", "reels")
            }
        )
    }

    fun shareReelSelected(assetUrl: String) {
        shareReel(assetUrl)
    }

    private fun removeDeletedClip(position: Int) {
        val source = profileFeed ?: return
        val clip = source.clips.getOrNull(position) ?: return
        source.remove(clip.id, clip = true) // redraws this page: showClipsAfterDelete
    }

    private fun showClipsAfterDelete(source: ProfileFeedViewModel, position: Int) {
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        source.clipPosition = position.coerceIn(0, (source.clips.size - 1).coerceAtLeast(0))
        val next = source.clipPosition
        adapter.currentViewHolder = null
        adapter.updateList(source.clips.toMutableList())
        binding.viewPager.setCurrentItem(next, false)
        // The page number often stays the same, so the pager reports nothing: start the clip here.
        binding.viewPager.post {
            if (_binding != null && source.clips.isNotEmpty()) pageCallback?.onPageSelected(next)
        }
    }

    private fun confirmDeleteClip(reelId: String) {
        com.app.hihlo.utils.DeleteConfirmDialog.show(
            requireContext(),
            title = "Delete clip?",
            message = "This clip will be permanently deleted.\nYou can't undo this.",
            onYes = {
                viewModel.hitDeleteReelDataApi(
                    token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        requireContext(),
                        LOGIN_DATA
                    )?.payload?.authToken.toString(), reelId
                )
            }
        )
    }

    fun openDeletePostConfirmationDialog(reelId: String, view: View) {
        val popup = ReusablePopup(
            context = requireContext(),
            anchorView = view,
            onOption1Click = {
                com.app.hihlo.utils.DeleteConfirmDialog.show(
                    requireContext(),
                    title = "Delete clip?",
                    message = "This clip will be permanently deleted.\nYou can't undo this.",
                    onYes = {
                        viewModel.hitDeleteReelDataApi(
                            token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                                requireContext(),
                                LOGIN_DATA
                            )?.payload?.authToken.toString(), reelId.toString()
                        )
                    },
                )
            },
            onOption2Click = {},
            option1Text = "Delete",
            option2Text = "Cancel",
            option1ImageRes = R.drawable.delete_icon,
            option2ImageRes = R.drawable.ic_cancel_red,
            alignEnd = true,
            forceShowAbove = true
        )
        popup.show()
    }

    private fun openCoinsBottomSheet(reelId: Int, creatorId: Int, name: String) {
        val c = currentReelsList.find { it.id == reelId }?.creator
        val bottomSheetFragment = SendCoinsBottomSheetFragment(totalAvailableCoins).apply {
            // The clips list does not say who has the blue tick; like the Clip screen, always show it.
            setCreator(name, c?.profileImage, true, c?.city, c?.country)
            onCoinsSelected = { data ->
                openSendCoinsDialog(data, reelId, creatorId, name)
                dismiss()
            }
        }
        bottomSheetFragment.show(requireActivity().supportFragmentManager, "")
    }

    fun openSendCoinsDialog(
        data: RechargePackageListResponse.Payload,
        reelId: Int,
        creatorId: Int,
        name: String,
    ) {
        showCustomDialogWithBinding(
            requireContext(), "Do you want to send ${data.coins} coins to ${name}",
            onYes = {
                viewModel.hitSendGiftApi(
                    "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        HiHloApplication.appContext, LOGIN_DATA
                    )?.payload?.authToken,
                    SendGiftRequest(
                        coins = data.coins.toString(),
                        recipientId = creatorId.toString(),
                        recipient_id = creatorId.toString(),
                        type = "reel",
                        reelId = reelId.toString(),
                        reel_id = reelId.toString()
                    )
                )
            },
            onNo = {

            }
        )
    }

    private fun setReelsAdapterPagination() {

    }

    private fun shareReel(assetUrl: String) {
        lifecycleScope.launch {
            try {
                val imageFile = File(requireContext().cacheDir, "video_thumbnail.jpg")

                withContext(Dispatchers.IO) {
                    val bitmap = Glide.with(requireContext())
                        .asBitmap()
                        .load(assetUrl) // Your video URL
                        .frame(1_000_000) // get frame at 1s (optional)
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
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_TEXT, "Check out more such reels on: $appLink")
                    type = "image/*"
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(shareIntent, "Share Media"))

            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(requireContext(), "Thumbnail sharing failed", Toast.LENGTH_SHORT)
                    .show()
            }
        }
    }

    private var pageCallback: ViewPager2.OnPageChangeCallback? = null

    private fun viewPagerCallback() {
        val callback = object : ViewPager2.OnPageChangeCallback() {
            var currentPosition = 0

            override fun onPageScrollStateChanged(state: Int) {
                super.onPageScrollStateChanged(state)
                if (state == ViewPager2.SCROLL_STATE_DRAGGING) {
                    if (::commentsBottomSheetFragment.isInitialized && commentsBottomSheetFragment.isAdded && commentsBottomSheetFragment.isVisible) {
                        try {
                            commentsBottomSheetFragment.dismissAllowingStateLoss()
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                        restoreReelVideo()
                    }
                }
            }

            override fun onPageSelected(position: Int) {
                super.onPageSelected(position)
                // The silent poster player must be off every card before the real one moves.
                stopPoster()
                if (::commentsBottomSheetFragment.isInitialized && commentsBottomSheetFragment.isAdded && commentsBottomSheetFragment.isVisible) {
                    try {
                        commentsBottomSheetFragment.dismissAllowingStateLoss()
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                    restoreReelVideo()
                }
                setOnlyCurrentReelVisible(false)
                val totalItems = currentReelsList.size
                Log.i("TAG", "onPageSelected: $totalItems   $position")
                if (isChosenFeed) {
                    if (position >= totalItems - 3) clipLoader?.loadMore()
                } else if (position == totalItems - 2 && isLoading) {
                    currentPage++
                    RTVariable.REELS_CURRENT_PAGE = currentPage
                    hitGetReelsApi(currentPage)
                    isLoading = false
                }
                // Swiping to another reel: the one left behind starts from 0
                // when it is shown again (Instagram behaviour).
                if (currentPosition < currentReelsList.size) {
                    currentReelsList[currentPosition].lastPlaybackPosition = 0L
                }
                if (currentReelsList.isEmpty() || position >= currentReelsList.size) {
                    return
                }
                profileFeed?.let {
                    it.clipPosition = position
                    updateClipCounter()
                    if (position >= totalItems - 3) it.loadMore(requireContext(), ProfileFeedViewModel.TAB_CLIPS)
                }
                userId = currentReelsList[position].creatorId.toString()
                val previousPosition = currentPosition
                currentPosition = position
                adapter.currentPlayingPosition = position
                
                val rv = binding.viewPager.getChildAt(0) as? androidx.recyclerview.widget.RecyclerView
                for (i in 0 until (rv?.childCount ?: 0)) {
                    val child = rv?.getChildAt(i) ?: continue
                    val holder = rv.getChildViewHolder(child) as? ReelAdapter.ReelViewHolder ?: continue
                    if (holder.bindingAdapterPosition != position) {
                        // The clip being left shows its own first frame as cover: it starts
                        // again from the beginning when you come back to it (Ajay 2026-12-17).
                        if (holder === adapter.currentViewHolder) holder.showFirstFrameCover()
                        holder.detachPlayer()
                        holder.playerView.isVisible = false
                        holder.playerView.alpha = 0f
                        holder.hideLoader()
                        holder.showThumbnail()
                    }
                }

                exoPlayer.stop()
                exoPlayer.clearMediaItems()

                val newHolder = rv?.findViewHolderForAdapterPosition(position) as? ReelAdapter.ReelViewHolder
                if (newHolder != null) {
                    newHolder.showThumbnail()
                    newHolder.showLoader()
                    newHolder.playerView.isVisible = true
                    newHolder.playerView.alpha = 0f
                    newHolder.playerView.setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                    newHolder.attachPlayer()
                    // Posted size from the first frame (cover shape until the video reports its own).
                    newHolder.applyNormalResizeMode()
                    adapter.applyCornerRadiusToViewHolder(newHolder)
                    newHolder.updateMuteIcon()
                    newHolder.updateProgress(0f)
                    adapter.currentViewHolder = newHolder
                } else {
                    binding.viewPager.post {
                        val h = rv?.findViewHolderForAdapterPosition(position) as? ReelAdapter.ReelViewHolder
                        if (h != null) {
                            h.showThumbnail()
                            h.showLoader()
                            h.playerView.isVisible = true
                            h.playerView.alpha = 0f
                            h.playerView.setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                            h.attachPlayer()
                            // Posted size from the first frame (cover shape until the video reports its own).
                            h.applyNormalResizeMode()
                            adapter.applyCornerRadiusToViewHolder(h)
                            h.updateMuteIcon()
                            h.updateProgress(0f)
                            adapter.currentViewHolder = h
                        }
                    }
                }

                val reel = adapter.getReel(position) ?: currentReelsList.getOrNull(position) ?: return
                RTVariable.REELS_POSITION = position
                RTVariable.REELS_ID = reel.id.toString()
                updateCommentBar(position)
                com.app.hihlo.utils.ViewCountHelper.markReelSeen(context, reel.id, reel.creatorId)
                //playVideo(reel.assetUrl, reel.lastPlaybackPosition)
                playVideo(reel.mediaUrl(), takeResumeFor(position))
            }
        }
        pageCallback = callback
        binding.viewPager.registerOnPageChangeCallback(callback)
    }

    fun openUploadBottomSheet(check: String) {
        /*if(Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.isCreator ==1){
            selectedBottomSheetType = "reel"
            openUploadBottomSheet("reel")
        }else{
            Toast.makeText(requireContext(), "You are not a creator", Toast.LENGTH_SHORT).show()
        }*/
//        bottomSheetFragment = UploadMediaBottomSheet.newInstance(check).apply {
//            onGallerySelected = {
//                dismiss()
//                when(it){
//                    0->{
//                        selectedBottomSheetType = "post"
//                        openUploadBottomSheet("post")
//                    }
//                    1->{
//                        if(Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.isCreator ==1){
//                            selectedBottomSheetType = "reel"
//                            openUploadBottomSheet("reel")
//                        }else{
//                            Toast.makeText(requireContext(), "You are not a creator", Toast.LENGTH_SHORT).show()
//                        }
//
//                    }
//                }
//            }
//            onUploadTypeSelected = {
//                dismiss()
//                when(it){
//                    0->{
//                        checkGalleryPermissionAndPick("I")
//                    }
//                    1->{
//                        checkGalleryPermissionAndPick("V")
//                    }
//                }
//            }
//        }
//        bottomSheetFragment.show(requireActivity().supportFragmentManager, "RoundedBottomSheet")
        val popup = UploadMediaBottomSheet(requireContext(), check, binding.root).apply {
            onGallerySelected = {
                dismiss()
                when (it) {
                    0 -> {
                        selectedBottomSheetType = "post"
                        openUploadBottomSheet("post")
                    }

                    1 -> {
                        if (Preferences.getCustomModelPreference<LoginResponse>(
                                requireContext(),
                                LOGIN_DATA
                            )?.payload?.isCreator == 1
                        ) {
                            selectedBottomSheetType = "reel"
                            openUploadBottomSheet("reel")
                        } else {
                            Toast.makeText(
                                requireContext(),
                                "You are not a creator",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
            }
            onUploadTypeSelected = {
                dismiss()
                when (it) {
                    0 -> {
                        checkGalleryPermissionAndPick("I")
                    }

                    1 -> {
                        checkGalleryPermissionAndPick("V")
                    }
                }
            }
        }
        popup.show()
    }

    private fun checkGalleryPermissionAndPick(mediaType: String) {
        selectedMediaType = mediaType
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
//            val permissions = arrayOf(
//                Manifest.permission.READ_MEDIA_IMAGES,
//                Manifest.permission.READ_MEDIA_VIDEO
//            )
//            requestMultiplePermissionsLauncher.launch(permissions)
            launchMediaPicker()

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

    private fun launchMediaPicker() {
        if (selectedMediaType == "I") {
            // Multi-image picker (up to 10)
            multiImagePickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } else {
            val mediaType = when (selectedMediaType) {
                "V" -> ActivityResultContracts.PickVisualMedia.VideoOnly
                else -> ActivityResultContracts.PickVisualMedia.ImageAndVideo
            }
            mediaPickerLauncher.launch(PickVisualMediaRequest(mediaType))
        }
    }

    // Multi-image launcher (images only, up to 10)
    private val multiImagePickerLauncher =
        registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
            if (uris.isNotEmpty()) {
                UserPreference.selectedMediaType = "I"
                UserPreference.selectedMediaList = uris.toMutableList()
                UserPreference.seletedUri = uris.first()
                if (::bottomSheetFragment.isInitialized) bottomSheetFragment.dismiss()
                UserPreference.selectedMediaToUpload = selectedBottomSheetType
                findNavController().navigate(R.id.action_reelsFragment_to_addReelFragment)
            } else {
                Toast.makeText(requireContext(), "No media selected", Toast.LENGTH_SHORT).show()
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
                        Log.e("TAG", "mimmeType $mimeType")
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

        if (resultCode == RESULT_OK) {
            if (requestCode == REQUEST_CODE_CROP_VIDEO) { // Check if it's the result for our request
                val trimmedUriString = data?.getStringExtra(ProfileFragment.EXTRA_CROPPED_URI)
                if (!trimmedUriString.isNullOrEmpty()) {
                    val uri = trimmedUriString.toUri()
                    UserPreference.seletedUri = uri
                    UserPreference.selectedMediaList = mutableListOf(uri)
                }
                UserPreference.selectedMediaType = "V"
                UserPreference.selectedMediaToUpload = selectedBottomSheetType
                findNavController().navigate(R.id.action_reelsFragment_to_addReelFragment)
            } else if (requestCode == UCrop.REQUEST_CROP) {
                val resultUri = UCrop.getOutput(data!!)
                UserPreference.seletedUri = resultUri ?: Uri.EMPTY
                UserPreference.selectedMediaList = if (resultUri != null) mutableListOf(resultUri) else mutableListOf()
                UserPreference.selectedMediaType = "I"
                UserPreference.selectedMediaToUpload = selectedBottomSheetType
                findNavController().navigate(R.id.action_reelsFragment_to_addReelFragment)
            }
        } else {
            Log.w("ReelFragment", " cropping was cancelled or failed with code: $resultCode")
        }
    }

    private val requestSinglePermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) launchMediaPicker()
            else Toast.makeText(requireContext(), "Permission denied", Toast.LENGTH_SHORT).show()
        }

    private fun openCommentSheet() =
        childFragmentManager.findFragmentByTag("RoundedBottomSheet") as? CommentReelBottomSheet

    private var followAskedFor = 0

    /** The clip shows a follow at once; when it was not taken, it and the comment sheet say so. */
    private fun followNotTaken() {
        currentReelsList.forEach { if (it.creatorId == followAskedFor) it.isFollowing = 2 }
        openCommentSheet()?.showFollowing(false)
        captionSheet?.showFollowing(false)
    }

    fun followSelected(id: Int, reelPosition: Int, isAlreadyFollowed: Int) {
        followAskedFor = id
        if (isAlreadyFollowed == 2) {
            adapter.updateFollow(reelPosition, isAlreadyFollowed)
            openCommentSheet()?.showFollowing(true)
            captionSheet?.showFollowing(true)
            viewModel.hitFollowUserDataApi(
                "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                    requireContext(),
                    LOGIN_DATA
                )?.payload?.authToken, FollowRequest(following_id = id.toString())
            )
        } else {
            val reel = adapter.getReel(reelPosition)
            val targetName = reel?.creator?.username ?: reel?.creator?.name
            val targetPic = reel?.creator?.profileImage
            UnfollowUserDialog.show(requireContext(), targetName, targetPic) {
                adapter.updateFollow(reelPosition, isAlreadyFollowed)
                openCommentSheet()?.showFollowing(false)
                captionSheet?.showFollowing(false)
                viewModel.hitUnfollowUserDataApi(
                    "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                        requireContext(),
                        LOGIN_DATA
                    )?.payload?.authToken, FollowRequest(unfollowId = id.toString())
                )
            }
        }
    }

    fun showOptionsPopup(
        view: View,
        creatorName: String? = null,
        creatorImage: String? = null,
        targetUserId: String? = null
    ) {
        val targetUser = targetUserId ?: userId
        BlockReportUserDialog.show(
            context = requireContext(),
            anchorView = view,
            onBlock = {
                val bottomSheetFragment = BlockFlagBottomSheet()
                val bundle = Bundle().apply {
                    putString("screen", "block")  // Add your arguments here
                    putString("userId", targetUser)  // Add your arguments here
                }
                bottomSheetFragment.arguments = bundle
                bottomSheetFragment.onBlockSuccessful = {
                    bottomSheetFragment.dismiss()
                    if (from == "profile") {
                        findNavController().popBackStack()
                    }
                }
                bottomSheetFragment.show(
                    requireActivity().supportFragmentManager,
                    "BlockBottomSheet"
                )
            },
            onReport = {
                val bottomSheetFragment = BlockFlagBottomSheet()
                val bundle = Bundle().apply {
                    putString("screen", "flag")  // Add your arguments here
                    putString("userId", targetUser)  // Add your arguments here
                }
                bottomSheetFragment.arguments = bundle
                bottomSheetFragment.onBlockSuccessful = {
                    bottomSheetFragment.dismiss()
                }
                bottomSheetFragment.show(
                    requireActivity().supportFragmentManager,
                    "FlagBottomSheet"
                )
            }
        )
    }

    @OptIn(UnstableApi::class)
    private fun playVideo(url: String, resumePosition: Long = 0L) {
        if (url.isBlank()) return
        val validUrl = when {
            url.startsWith("http://") || url.startsWith("https://") -> url
            url.startsWith("file://") || url.startsWith("content://") || url.startsWith("/") -> url
            else -> "https://$url"
        }
        try {
            adapter.currentViewHolder?.showThumbnail()

            //added later commented upside
            val mediaItem = MediaItem.fromUri(validUrl)
            val cacheFactory = VideoCacheManager.buildCacheDataSource(requireContext())
            val mediaSource = if (validUrl.contains(".m3u8")) {
                androidx.media3.exoplayer.hls.HlsMediaSource.Factory(cacheFactory)
                    .setAllowChunklessPreparation(true)
                    .createMediaSource(mediaItem)
            } else {
                ProgressiveMediaSource.Factory(cacheFactory).createMediaSource(mediaItem)
            }
            exoPlayer.setMediaSource(mediaSource)
            exoPlayer.prepare()
            prefetchNeighbourReels(binding.viewPager.currentItem)

            // Only a reel restored after coming back to the tab gets a
            // position; a global "last position" used to leak into the next
            // reel and start it in the middle.
            exoPlayer.seekTo(resumePosition.coerceAtLeast(0L))
            if (UserDataManager.isPaused(requireActivity())) {
                val savedPos = UserDataManager.getPosition(requireContext())
                Log.e("REEL_POS", "REEL_POS>>>> $savedPos  ${RTVariable.REELS_POSITION}")
                if (savedPos == RTVariable.REELS_POSITION) {
                    exoPlayer.playWhenReady = false
                } else {
                    UserDataManager.setPause(requireContext(), false)
                    exoPlayer.playWhenReady = true
                }
            } else {
                exoPlayer.playWhenReady = true
            }
            // A reel that finishes loading after the app went to the background must not
            // start playing there; onResume starts it when the user is back.
            if (!isResumed) exoPlayer.playWhenReady = false
            val isMuted = UserDataManager.isReelMute(requireContext())
            exoPlayer.volume = if (isMuted) 0f else 1f
            adapter.currentViewHolder?.updateMuteIcon()
            val currentReel = currentReelsList.getOrNull(binding.viewPager.currentItem)
            com.app.hihlo.utils.ViewCountHelper.markReelSeen(context, currentReel?.id, currentReel?.creatorId)
        } catch (e: Exception) {
            Log.e("REELS_EXO", "Error in playVideo: ${e.message}", e)
        }
    }

    /**
     * Fetch only the first chunk of the next three reels (and the previous one) so a swipe
     * starts instantly, without downloading whole files the user may never watch.
     */
    private fun prefetchNeighbourReels(position: Int) {
        val ctx = context ?: return
        val urls = listOf(position + 1, position + 2, position + 3, position - 1)
            .mapNotNull { currentReelsList.getOrNull(it) }
            .filter { it.assetType != "I" }
            .map { it.mediaUrl() }
        com.app.hihlo.utils.MediaStreaming.cancelPrefetchesExcept(urls)
        urls.forEach { com.app.hihlo.utils.MediaStreaming.prefetch(ctx, it) }
    }

    private fun setObserver() {
        viewModel2.getHomeLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Home success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            // ✅ SAVE EVERYTHING IN VIEWMODEL
                            viewModel2.myStory = it.data.payload.my_story ?: MyStory()
                            viewModel2.stories = it.data.payload.stories
                            viewModel2.isStoryUploaded = it.data.payload.is_story_uploaded
                            viewModel2.profileImage = it.data.payload.myProfile.profileImage
                            val reelsProfileImg = it.data.payload.myProfile.profileImage
                            if (!reelsProfileImg.isNullOrBlank()) {
                                (activity as? com.app.hihlo.ui.home.activity.HomeActivity)?.updateProfileImage(reelsProfileImg)
                            }
                            adapter.updateStories(viewModel2.stories)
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

        viewModel.getSendGiftLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "sent coins user success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        com.app.hihlo.utils.CoinsSentPopup.showAfterGift(requireContext(), it.data?.payload?.gift?.coins, it.data?.payload?.gift?.recipientName)
//                        Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT).show()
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

        viewModel.getDeleteReelLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "delete reel success: ${Gson().toJson(it)}")

                    if (it.data?.status == 1) {

                        val currentPosition = binding.viewPager.currentItem

                        if (profileFeed != null) {
                            // Clips tab: the deleted clip leaves, the next one takes its place.
                            ProcessDialog.dismissDialog(true)
                            removeDeletedClip(currentPosition)
                            return@observe
                        }

                        if (isMainReelsTab) {
                            // Clips tab: the deleted clip leaves, the next one takes its place.
                            ProcessDialog.dismissDialog(true)
                            val gone = currentReelsList.getOrNull(currentPosition)?.id
                            RTVariable.reelsCache.removeAll { clip -> clip.id == gone }
                            chosenClips.removeAll { clip -> clip.id == gone }
                            showClips(currentPosition.coerceIn(0, (currentReelsList.size - 1).coerceAtLeast(0)))
                            updateClipFeedState()
                            return@observe
                        }

                        if (currentPosition in reelsList.indices) {
                            reelsList.removeAt(currentPosition)
                        }

                        if (reelsList.isNotEmpty()) {
                            adapter.updateList(reelsList)

                            // Ensure ViewPager position remains valid
                            val newPosition =
                                currentPosition.coerceAtMost(reelsList.lastIndex)

                            binding.viewPager.setCurrentItem(newPosition, false)
                        } else {
                            // No reels left
                            adapter.updateList(mutableListOf())

                            // Optional: close screen or show empty state
                            // findNavController().popBackStack()
                            // showEmptyState()
                        }

                    } else {
                        Toast.makeText(
                            requireContext(),
                            it.data?.message ?: "",
                            Toast.LENGTH_SHORT
                        ).show()
                    }

                    ProcessDialog.dismissDialog(true)
                }

                Status.LOADING -> {
                    ProcessDialog.showDialog(requireContext(), true)
                }

                Status.ERROR -> {
                    Log.e("TAG", "Delete Reel Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
            }
        }

        viewModel.getCoinDetailsLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "coins details success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        totalAvailableCoins = it.data.payload.coins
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

        viewModel.getReelsLiveData().observe(viewLifecycleOwner) { response ->

            when (response.status) {

                Status.LOADING -> {
                    isLoading = true
                    if (currentPage == 1 && currentReelsList.isEmpty() && !isChosenFeed) {
                        ProcessDialog.showDialog(requireContext(), true)
                    }
                }

                Status.SUCCESS -> {
                    isLoading = true
                    binding.swipeRefresh.finishRefresh()
                    ProcessDialog.dismissDialog(true)

                    val data = response.data

                    if (data?.status == 1 && data.code == 200) {
                        val newReels = data.payload.reels ?: mutableListOf()

                        if (newReels.isNotEmpty() && isChosenFeed) {
                            // Asked before another feed was chosen: keep it for All.
                            if (currentPage == 1) RTVariable.reelsCache.clear()
                            RTVariable.reelsCache.addAll(newReels)
                            RTVariable.REELS_LAST_POSITION = currentPage
                            RTVariable.IS_REELS_LOADED = true
                        } else if (newReels.isNotEmpty()) {

                            if (currentPage == 1) {
                                // First page → full reset
                                currentReelsList.clear()
                                currentReelsList.addAll(newReels)

                                adapter.updateList(currentReelsList.toMutableList())

                                // Play first reel
                                if (currentReelsList.isNotEmpty()) {
                                    val firstReel = currentReelsList[0]
                                    adapter.currentPlayingPosition = 0
                                    binding.viewPager.post {
                                        binding.viewPager.setCurrentItem(0, false)
                                        val rv = binding.viewPager.getChildAt(0) as? androidx.recyclerview.widget.RecyclerView
                                        val holder = rv?.findViewHolderForAdapterPosition(0) as? ReelAdapter.ReelViewHolder
                                        if (holder != null) {
                                            holder.showThumbnail()
                                            holder.showLoader()
                                            holder.playerView.isVisible = true
                                            holder.playerView.alpha = 0f
                                            holder.playerView.setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                                            holder.attachPlayer()
                                            // Posted size from the first frame (cover shape until the video reports its own).
                                            holder.applyNormalResizeMode()
                                            adapter.applyCornerRadiusToViewHolder(holder)
                                            holder.updateMuteIcon()
                                            holder.updateProgress(0f)
                                            adapter.currentViewHolder = holder
                                        }
                                        /*playVideo(
                                            firstReel.assetUrl ?: "",
                                            firstReel.lastPlaybackPosition ?: 0L
                                        )*/
                                        playVideo(firstReel.mediaUrl(), takeResumeFor(0))
                                    }
                                }
                            } else {
                                // Pagination → append only (this fixes your bug)
                                val oldSize = currentReelsList.size
                                currentReelsList.addAll(newReels)

                                // Use the new append method
                                adapter.appendReels(newReels)
                                // Optional: smooth scroll if needed
                                // binding.viewPager.setCurrentItem(oldSize, false)
                            }
                            RTVariable.REELS_LAST_POSITION = currentPage
                            RTVariable.IS_REELS_LOADED = true
                        } else {
                            // No more data
                            isLoading = false
                        }
                    }
                }

                Status.ERROR -> {
                    isLoading = false
                    binding.swipeRefresh.finishRefresh()
                    ProcessDialog.dismissDialog(true)
                }
            }
        }

        viewModel.getReelCommentsLiveData().observe(viewLifecycleOwner) {
            when (it.status) {

                Status.SUCCESS -> {

                    if (it.data?.code == 200) {

                        val newPayload = it.data.payload ?: return@observe

                        when {

                            // ✅ COMMENT POSTED
                            isCommentPosted -> {

                                isCommentPosted = false

                                viewModel.commentPayloadCache = newPayload

                                CommentPrefs.savePayload(
                                    requireContext(),
                                    reelId.toInt(),
                                    newPayload
                                )

                                if (::commentsBottomSheetFragment.isInitialized &&
                                    commentsBottomSheetFragment.isAdded
                                ) {
                                    commentsBottomSheetFragment.updateComments(newPayload)
                                }
                            }

                            // ✅ LOAD MORE (FIXED 🔥)
                            isLoadMore -> {

                                isLoadMore = false

                                val oldPayload =
                                    viewModel.commentPayloadCache
                                        ?: CommentPrefs.getPayload(requireContext(), reelId.toInt())

                                if (oldPayload != null) {

                                    val (mergedList, newItemsOnly) =
                                        CommentPrefs.mergeComments(
                                            oldPayload.comments ?: emptyList(),
                                            newPayload.comments ?: emptyList()
                                        )

                                    val updatedPayload = oldPayload.copy(
                                        comments = mergedList
                                    )

                                    viewModel.commentPayloadCache = updatedPayload

                                    // ✅ Save correct list
                                    CommentPrefs.savePayload(
                                        requireContext(),
                                        reelId.toInt(),
                                        updatedPayload
                                    )

                                    if (::commentsBottomSheetFragment.isInitialized &&
                                        commentsBottomSheetFragment.isAdded
                                    ) {

                                        // 🔥 IMPORTANT: append ONLY new items (no duplicate)
                                        if (newItemsOnly.isNotEmpty()) {
                                            commentsBottomSheetFragment.appendComments(newItemsOnly)
                                        } else {
                                            Log.e("PAGINATION", "No new items to append")
                                        }
                                    }

                                } else {
                                    viewModel.commentPayloadCache = newPayload
                                    CommentPrefs.savePayload(
                                        requireContext(),
                                        reelId.toInt(),
                                        newPayload
                                    )
                                }
                            }

                            // ✅ FIRST LOAD
                            else -> {

                                viewModel.commentPayloadCache = newPayload
                                CommentPrefs.savePayload(
                                    requireContext(),
                                    reelId.toInt(),
                                    newPayload
                                )

                                if (::commentsBottomSheetFragment.isInitialized &&
                                    commentsBottomSheetFragment.isAdded
                                ) {
                                    commentsBottomSheetFragment.updateComments(newPayload)
                                }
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

        viewModel.getPostCommentLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Reel post comment success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            isCommentPosted = true
                            viewModel.hitGetReelCommentsApi(
                                "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                                    requireContext(),
                                    LOGIN_DATA
                                )?.payload?.authToken, reelId, "1", "10"
                            )
                            adapter.updateComment(commentOnReelPosition)
                            updateCommentBar(commentOnReelPosition)
                        } else {
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT)
                                .show()
                        }
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT)
                            .show()
                    }
                }

                Status.LOADING -> {
                    // No full-screen spinner (Ajay 2026-12-27): its window took the keyboard away
                    // from the comment box and gave it back, on every comment. Same as on posts.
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
                                )?.payload?.authToken, reelId, "1", "10")
                        } else {
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT)
                                .show()
                        }
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT)
                            .show()
                    }
                }

                Status.LOADING -> {
                    // No full-screen spinner (Ajay 2026-12-27): its window took the keyboard away
                    // from the comment box and gave it back, on every comment. Same as on posts.
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                }
            }
        }

        viewModel.getLikeReelLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Reel reply to comment success: ${Gson().toJson(it)}")
                    if (it.data?.status != 1) {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT)
                            .show()
                    }
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                }

                Status.LOADING  -> {

                }
            }
        }

        viewModel.getGenerateAgoraTokenLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Agora token success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            Log.i("TAG", "setObserver: " + it.data.payload.calleeId)
                            val intent =
                                Intent(requireContext(), OutgoingVideoCallActivity::class.java)
                            intent.putExtra(OTHER_USER_ID, it.data.payload.calleeId)
                            intent.putExtra(AGORA_TOKEN, it.data.payload.agoraToken)
                            intent.putExtra(CHANNEL_NAME, it.data.payload.channelName)
                            intent.putExtra(U_ID, it.data.payload.uid)
                            intent.putExtra(CALL_TYPE, it.data.payload.callType)
                            intent.putExtra(CALL_USER_NAME, callerName)
                            intent.putExtra(CALLER_USER_IMAGE, callerImage)
                            startActivity(intent)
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

        viewModel.getFollowUserLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "follow user success: ${Gson().toJson(it)}")
                    if (PrivateAccount.isRequested(it.data)) {
                        followNotTaken()
                        PrivateAccount.toastRequestSent(requireContext())
                    } else if (it.data?.status != 1) {
                        followNotTaken()
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT)
                            .show()
                    }
                    ProcessDialog.dismissDialog(true)
                }

                Status.LOADING -> {
                }

                Status.ERROR -> {
                    followNotTaken()
                    Log.e("TAG", "Login Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
            }
        }

        viewModel.getUnfollowUserLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "follow user success: ${Gson().toJson(it)}")
                    if (it.data?.status != 1) {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT)
                            .show()
                    }
                    ProcessDialog.dismissDialog(true)
                }

                Status.LOADING -> {
                }

                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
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
    }

    private fun getTargetVideoScale(isMoreMode: Boolean, sheetHeightPx: Float = 0f): Float {
        val screenWidth = resources.displayMetrics.widthPixels.toFloat()
        val screenHeight = resources.displayMetrics.heightPixels.toFloat()
        val density = resources.displayMetrics.uiDensity
        val vpHeight = if (binding.viewPager.height > 0) binding.viewPager.height.toFloat() else screenHeight

        // 16dp left and 16dp right gap like Instagram
        val horizontalGapTotal = 32f * density
        val scaleByWidth = (screenWidth - horizontalGapTotal) / screenWidth

        // Clean gap between video and comment box (68% sheet height like Instagram)
        val effectiveSheetHeight = if (sheetHeightPx > 0f) sheetHeightPx else if (isMoreMode) screenHeight * 0.35f else screenHeight * 0.68f
        val gapAboveSheetPx = 10f * density
        val statusBarHeight = ViewCompat.getRootWindowInsets(binding.root)?.getInsets(WindowInsetsCompat.Type.statusBars())?.top?.toFloat() ?: (28f * density)
        val topPaddingPx = 8f * density
        val availableHeight = screenHeight - effectiveSheetHeight - gapAboveSheetPx - statusBarHeight - topPaddingPx
        val scaleByHeight = (availableHeight / vpHeight)

        return minOf(scaleByWidth, scaleByHeight).coerceIn(0.20f, 0.85f)
    }

    private fun getTargetTranslationY(isMoreMode: Boolean = false, sheetHeightPx: Float = 0f): Float {
        val screenHeight = resources.displayMetrics.heightPixels.toFloat()
        val density = resources.displayMetrics.uiDensity
        val effectiveSheetHeight = if (sheetHeightPx > 0f) sheetHeightPx else if (isMoreMode) screenHeight * 0.35f else screenHeight * 0.68f
        val gapAboveSheetPx = 10f * density
        val statusBarHeight = ViewCompat.getRootWindowInsets(binding.root)?.getInsets(WindowInsetsCompat.Type.statusBars())?.top?.toFloat() ?: (28f * density)
        val topPaddingPx = 8f * density
        val targetScale = getTargetVideoScale(isMoreMode, sheetHeightPx)
        val vpHeight = if (binding.viewPager.height > 0) binding.viewPager.height.toFloat() else screenHeight

        val sheetTopPx = screenHeight - effectiveSheetHeight
        val availableTopAreaCenter = (statusBarHeight + topPaddingPx + (sheetTopPx - gapAboveSheetPx)) / 2f
        return availableTopAreaCenter - (vpHeight / 2f)
    }

    private fun getAvailableVideoHeight(isMoreMode: Boolean, sheetHeightPx: Float = 0f): Float {
        val displayMetrics = resources.displayMetrics
        val screenHeight = displayMetrics.heightPixels.toFloat()
        val density = displayMetrics.uiDensity
        val topMarginPx = 10f * density
        val gapAboveSheetPx = 10f * density

        val effectiveSheetHeight = if (isMoreMode && sheetHeightPx > 0f) {
            sheetHeightPx
        } else if (isMoreMode) {
            screenHeight * 0.35f
        } else if (sheetHeightPx > 0f) {
            sheetHeightPx
        } else {
            screenHeight * 0.68f
        }

        val sheetTopPx = screenHeight - effectiveSheetHeight
        return (sheetTopPx - topMarginPx - gapAboveSheetPx).coerceAtLeast(100f)
    }

    private fun setOnlyCurrentReelVisible(onlyCurrent: Boolean) {
        val currentPos = binding.viewPager.currentItem
        (binding.viewPager.adapter as? ReelAdapter)?.setOnlyCurrentReelVisible(onlyCurrent, currentPos)
        val rv = binding.viewPager.getChildAt(0) as? androidx.recyclerview.widget.RecyclerView ?: return
        for (i in 0 until rv.childCount) {
            val child = rv.getChildAt(i)
            val vh = rv.getChildViewHolder(child)
            if (vh != null) {
                if (onlyCurrent) {
                    if (vh.bindingAdapterPosition == currentPos) {
                        child.visibility = View.VISIBLE
                        child.alpha = 1f
                    } else {
                        child.visibility = View.INVISIBLE
                        child.alpha = 0f
                    }
                } else {
                    child.visibility = View.VISIBLE
                    child.alpha = 1f
                }
            }
        }
    }

    private fun calculateReelCardMargins(sheetHeightPx: Float): Triple<Int, Int, Int> {
        val displayMetrics = resources.displayMetrics
        val screenHeight = displayMetrics.heightPixels.toFloat()
        val screenWidth = displayMetrics.widthPixels.toFloat()
        val density = displayMetrics.uiDensity

        val statusBarHeight = ViewCompat.getRootWindowInsets(binding.root)?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: (28 * density).toInt()
        val viewPagerLoc = IntArray(2)
        binding.viewPager.getLocationOnScreen(viewPagerLoc)
        val viewPagerTopOnScreen = viewPagerLoc[1]
        val vpHeight = binding.viewPager.height.takeIf { it > 0 } ?: (screenHeight - 56 * density).toInt()

        val topMargin = maxOf((8 * density).toInt(), statusBarHeight + (10 * density).toInt() - viewPagerTopOnScreen)
        val gapPx = 20 * density
        val targetBottomOnScreen = screenHeight - sheetHeightPx - gapPx
        val targetBottomInViewPager = targetBottomOnScreen - viewPagerTopOnScreen
        val bottomMargin = maxOf(0, (vpHeight - targetBottomInViewPager).toInt())

        val availHeight = maxOf(1f, vpHeight - topMargin - bottomMargin.toFloat())
        val targetVideoWidth = availHeight * (9f / 16f)
        val horizMargin = maxOf((12 * density).toInt(), ((screenWidth - targetVideoWidth) / 2f).toInt())

        return Triple(topMargin, bottomMargin, horizMargin)
    }

    private fun moveReelVideoUp(isMoreMode: Boolean = false, instant: Boolean = false) {
        // Opened again while the clip was still growing back: finish that first.
        cardAnimator?.takeIf { it.isStarted }?.end()
        val displayMetrics = resources.displayMetrics
        val screenHeight = displayMetrics.heightPixels.toFloat()
        val density = displayMetrics.uiDensity

        binding.viewPager.isUserInputEnabled = false
        binding.swipeRefresh.isEnabled = false
        setOnlyCurrentReelVisible(true)

        val standardRadius = (TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            22f,
            resources.displayMetrics
        ) * UiScale.factor())

        val effectiveSheetHeight = if (isMoreMode) screenHeight * 0.35f else screenHeight * 0.65f
        val (topMargin, bottomMargin, horizMargin) = calculateReelCardMargins(effectiveSheetHeight)

        isCommentsSheetOpen = true
        (binding.viewPager.adapter as? ReelAdapter)?.setVideoCornerRadius(standardRadius)
        setClipControlsVisible(false, animate = true)
        (binding.viewPager.adapter as? ReelAdapter)?.setVideoResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT)

        val currentVh = (binding.viewPager.adapter as? ReelAdapter)?.currentViewHolder
            ?: run {
                val rv = binding.viewPager.getChildAt(0) as? androidx.recyclerview.widget.RecyclerView
                rv?.findViewHolderForAdapterPosition(binding.viewPager.currentItem) as? ReelAdapter.ReelViewHolder
            }

        currentVh?.let { vh ->
            vh.setControlsVisibility(false, animate = true)
            (binding.viewPager.adapter as? ReelAdapter)?.applyCornerRadiusToViewHolder(vh, standardRadius)
            vh.binding.playerView.resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
        }

        binding.viewPager.scaleX = 1f
        binding.viewPager.scaleY = 1f
        binding.viewPager.translationY = 0f

        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 240
            interpolator = androidx.interpolator.view.animation.FastOutSlowInInterpolator()
            addUpdateListener { anim ->
                if (_binding == null) return@addUpdateListener
                val p = anim.animatedValue as Float
                val curTop = (topMargin * p).toInt()
                val curBottom = (bottomMargin * p).toInt()
                val curHoriz = (horizMargin * p).toInt()
                (binding.viewPager.adapter as? ReelAdapter)?.setVideoCardMargins(curTop, curBottom, curHoriz, curHoriz)
                (binding.viewPager.adapter as? ReelAdapter)?.setVideoCornerRadius(standardRadius * p)
            }
        }
        cardAnimator = animator
        animator.start()
        if (instant) animator.end()
    }

    /** The clip above the comments follows the sheet's top edge; [sheetHeightPx] = what shows. */
    private fun fitReelAboveSheet(sheetHeightPx: Float) {
        val screenHeight = resources.displayMetrics.heightPixels.toFloat()
        val screenWidth = resources.displayMetrics.widthPixels.toFloat()
        val vpHeight = binding.viewPager.height.takeIf { it > 0 } ?: return
        val (top, restBottom, restSide) = calculateReelCardMargins(screenHeight * 0.65f)
        val (_, bottom, side) = calculateReelCardMargins(sheetHeightPx)
        val restHeight = (vpHeight - top - restBottom).toFloat()
        val restWidth = screenWidth - 2 * restSide
        if (restHeight <= 0f || restWidth <= 0f) return
        val scale = minOf((vpHeight - top - bottom) / restHeight, (screenWidth - 2 * side) / restWidth)
        (binding.viewPager.adapter as? ReelAdapter)?.setVideoCardScale(scale.coerceIn(0.05f, 3f))
    }

    private fun restoreReelVideo(instant: Boolean = false) {
        if (_binding == null) return
        // Closing the sheet asks for this from more than one place: once is enough.
        if (isCardRestoring && !instant) return
        cardAnimator?.cancel()
        cardAnimator = null
        val displayMetrics = resources.displayMetrics
        val screenHeight = displayMetrics.heightPixels.toFloat()

        val isMore = commentsBottomSheetFragment.arguments?.getBoolean("is_more_mode", false) ?: false
        if (isMore || instant) {
            // Caption "more" (Ajay, 2026-12-09): the sheet only lies over the video, which
            // never moved or shrank. Closing it used to run the shrink-back animation from
            // margins of a 35% sheet, so the clip did a zoom-out. Now: no animation at all,
            // the video just stays exactly as it is.
            isCommentsSheetOpen = false
            (binding.viewPager.adapter as? ReelAdapter)?.setVideoCardScale(1f)
            (binding.viewPager.adapter as? ReelAdapter)?.setVideoCardMargins(0, 0, 0, 0)
            (binding.viewPager.adapter as? ReelAdapter)?.setVideoCornerRadius(0f)
            setClipControlsVisible(true, animate = false)
            (binding.viewPager.adapter as? ReelAdapter)?.setVideoResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM)
            binding.viewPager.isUserInputEnabled = true
            binding.swipeRefresh.isEnabled = profileFeed == null
            binding.viewPager.scaleX = 1f
            binding.viewPager.scaleY = 1f
            binding.viewPager.translationY = 0f
            ViewCompat.requestApplyInsets(binding.root)
            return
        }

        // Already back at full size.
        if (!isCommentsSheetOpen) return
        setClipControlsVisible(true, animate = true)
        val effectiveSheetHeight = if (isMore) screenHeight * 0.35f else screenHeight * 0.65f
        val (topMargin, bottomMargin, horizMargin) = calculateReelCardMargins(effectiveSheetHeight)
        val standardRadius = (TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            22f,
            resources.displayMetrics
        ) * UiScale.factor())

        val fromScale = (binding.viewPager.adapter as? ReelAdapter)?.currentViewHolder?.cardReelContainer?.scaleX ?: 1f
        val animator = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 240
            interpolator = androidx.interpolator.view.animation.FastOutSlowInInterpolator()
            addUpdateListener { anim ->
                if (_binding == null) return@addUpdateListener
                val p = anim.animatedValue as Float
                (binding.viewPager.adapter as? ReelAdapter)?.setVideoCardScale(1f + (fromScale - 1f) * p)
                val curTop = (topMargin * p).toInt()
                val curBottom = (bottomMargin * p).toInt()
                val curHoriz = (horizMargin * p).toInt()
                (binding.viewPager.adapter as? ReelAdapter)?.setVideoCardMargins(curTop, curBottom, curHoriz, curHoriz)
                (binding.viewPager.adapter as? ReelAdapter)?.setVideoCornerRadius(standardRadius * p)
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    isCardRestoring = false
                    if (_binding == null) return
                    isCommentsSheetOpen = false
                    (binding.viewPager.adapter as? ReelAdapter)?.setVideoCardScale(1f)
                    (binding.viewPager.adapter as? ReelAdapter)?.setVideoCardMargins(0, 0, 0, 0)
                    (binding.viewPager.adapter as? ReelAdapter)?.setVideoCornerRadius(0f)
                    setClipControlsVisible(true, animate = false)
                    (binding.viewPager.adapter as? ReelAdapter)?.setVideoResizeMode(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM)
                    binding.viewPager.isUserInputEnabled = true
                    binding.swipeRefresh.isEnabled = profileFeed == null
                    binding.viewPager.scaleX = 1f
                    binding.viewPager.scaleY = 1f
                    binding.viewPager.translationY = 0f
                    ViewCompat.requestApplyInsets(binding.root)
                }
            })
        }
        cardAnimator = animator
        isCardRestoring = true
        animator.start()
    }

    private var captionSheet: MoreTextSheet.Sheet? = null

    /**
     * Whole caption of the clip over the playing video (Ajay 2026-12-27): photo, name, full
     * date and time, Follow / Following, a line, then the text.
     */
    private fun openCaptionSheet(position: Int) {
        val ctx = context ?: return
        if (captionSheet?.isShowing == true) return
        val reel = currentReelsList.getOrNull(position) ?: adapter.getReel(position) ?: return
        val me = Preferences.getCustomModelPreference<LoginResponse>(ctx, LOGIN_DATA)?.payload
        val isMine = reel.creatorId == me?.userId
        val creator = reel.creator
        // Some lists come without the follow state: asked once, as in the comment sheet.
        val unknown = !isMine && reel.followUnknown && reel.isFollowing != 1
        captionSheet = MoreTextSheet.show(
            ctx,
            MoreTextSheet.Person(
                name = creator.name.ifEmpty { creator.username },
                photo = creator.profileImage,
                // The Clip screen always shows the tick next to the creator's name.
                verified = true,
                createdAt = reel.createdAt,
                onOpenProfile = { if (isAdded) openUserProfile(reel.creatorId.toString()) },
                onFollow = { following -> if (isAdded) followSelected(reel.creatorId, position, if (following) 1 else 2) }
            ),
            reel.caption.orEmpty(),
            follow = when {
                isMine -> OwnerHeaderView.Pill.NONE
                unknown -> OwnerHeaderView.Pill.WAITING
                reel.isFollowing == 1 -> OwnerHeaderView.Pill.FOLLOWING
                else -> OwnerHeaderView.Pill.FOLLOW
            },
            onClosed = { captionSheet = null }
        )
        if (unknown) viewLifecycleOwner.lifecycleScope.launch {
            PrivateAccount.isFollowing(ctx, reel.creatorId)?.let { captionSheet?.showFollowing(it) }
        }
    }

    private fun openCommentsBottomSheet(payload: Payload, isMoreMode: Boolean = false, startExpanded: Boolean = false, focusInput: Boolean = false) {
        val ctx = context ?: return
        if (!isAdded) return
        // Tapped twice: the sheet that is already there stays the one that gets the comments.
        if (childFragmentManager.findFragmentByTag("RoundedBottomSheet")?.isAdded == true) return

        val currentReel = currentReelsList.getOrNull(commentOnReelPosition)
            ?: currentReelsList.getOrNull(binding.viewPager.currentItem)
        val myUserId = Preferences.getCustomModelPreference<LoginResponse>(ctx, LOGIN_DATA)?.payload?.userId

        commentsBottomSheetFragment = CommentReelBottomSheet().apply {
            arguments = Bundle().apply {
                putParcelable("comments", payload)
                putParcelableArrayList("stories", ArrayList(viewModel2.stories))
                putParcelable("myStory", viewModel2.myStory)
                // Comments turned off on this clip (Ajay 2026-12-15): no input box.
                putBoolean("comments_off", currentReel?.let { commentsOffFor(it) } ?: false)
                // "<Name> has turned off comments for this clip." (Ajay 2026-12-16)
                putString("comments_off_owner", currentReel?.creator?.let { c -> c.name.ifEmpty { c.username } })
                putString("comments_off_kind", if (from == "homeVideo") "post" else "clip")
                putBoolean("start_expanded", startExpanded)
                putBoolean("is_more_mode", isMoreMode)
                // "Add comment..." bar tapped: open with the comment box focused, like Instagram.
                putBoolean("focus_input", focusInput && !isMoreMode)
                if (currentReel != null) {
                    val loginData = Preferences.getCustomModelPreference<LoginResponse>(ctx, LOGIN_DATA)?.payload
                    val isOwnReel = currentReel.creatorId == loginData?.userId
                    val locStr = listOfNotNull(
                        currentReel.creator.city?.takeIf { it.isNotBlank() && it != "null" }
                            ?: if (isOwnReel) loginData?.city?.takeIf { it.isNotBlank() && it != "null" } else null,
                        currentReel.creator.country?.takeIf { it.isNotBlank() && it != "null" }
                            ?: if (isOwnReel) loginData?.country?.takeIf { it.isNotBlank() && it != "null" } else null
                    ).joinToString(", ")

                    putString("creator_name", currentReel.creator.name.ifEmpty { currentReel.creator.username })
                    putString("creator_handle", currentReel.creator.username)
                    putString("creator_image", currentReel.creator.profileImage)
                    putString("creator_location", locStr)
                    putInt("creator_id", currentReel.creatorId)
                    // The Clip screen always shows the tick next to the creator's name.
                    putInt("is_verified", 1)
                    putString("caption_text", currentReel.caption)
                    putString("time_ago", currentReel.createdAt)
                    putInt("is_following", currentReel.isFollowing)
                    putBoolean("follow_unknown", currentReel.followUnknown)
                    putBoolean("is_my_reel", isOwnReel)
                }
            }
            onFollowAction = {
                currentReel?.let { reel ->
                    val following = arguments?.getInt("is_following") == 1
                    followSelected(reel.creatorId, commentOnReelPosition, if (following) 1 else 2)
                }
            }
            // Gift next to the comment box (Ajay 2026-12-11): same coins sheet as the Clip rail gift.
            onGiftAction = {
                currentReel?.let { reel ->
                    this@ReelsFragment.openCoinsBottomSheet(
                        reel.id,
                        reel.creatorId,
                        reel.creator.name.ifEmpty { reel.creator.username }
                    )
                }
            }
            onCommentAction = { result ->
                context?.let { c ->
                    isCommentPosted = true
                    currentPage = 1
                    viewModel.hitPostCommentApi(
                        "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                            c,
                            LOGIN_DATA
                        )?.payload?.authToken, result, reelId
                    )
                }
            }
            onReplyAction = { result ->
                context?.let { c ->
                    isCommentPosted = true
                    currentPage = 1
                    viewModel.hitReplyToCommentsApi(
                        "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                            c,
                            LOGIN_DATA
                        )?.payload?.authToken, result, reelId
                    )
                }
            }
            onDismissCallback = {
                restoreReelVideo()
            }
            onLoadMore = { page, limit ->
                context?.let { c ->
                    isLoadMore = true
                    viewModel.hitGetReelCommentsApi(
                        "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                            c,
                            LOGIN_DATA
                        )?.payload?.authToken, reelId, page.toString(), limit.toString()
                    )
                }
            }
            // Caption "more" (Ajay, 2026-12-08): the sheet lies OVER the video; the video keeps
            // its place and size, so the measured sheet height no longer resizes the reel.
            onHeightMeasuredCallback = { _ -> }
            var isSheetSettled = false
            onSlideCallback = { _, _, sheetHeight ->
                // Runs on every frame of a drag and of the keyboard: the clip only gets a new
                // scale here, all the rest was set once when the sheet opened.
                if (isAdded && _binding != null && !isCardRestoring) {
                    if (isMoreMode) setOnlyCurrentReelVisible(true)
                    else if (sheetHeight > 0f) fitReelAboveSheet(sheetHeight)

                    if (::exoPlayer.isInitialized && !exoPlayer.playWhenReady) {
                        val isMuted = UserDataManager.isReelMute(requireContext())
                        exoPlayer.volume = if (isMuted) 0f else 1f
                        exoPlayer.playWhenReady = true
                        exoPlayer.play()
                    }
                }
            }
            onStateChangedCallback = { state ->
                if (_binding != null) when (state) {
                    BottomSheetBehavior.STATE_HALF_EXPANDED,
                    BottomSheetBehavior.STATE_COLLAPSED -> {
                        isSheetSettled = true
                        binding.viewPager.visibility = View.VISIBLE
                        binding.viewPager.alpha = 1f
                        if (::exoPlayer.isInitialized) {
                            val isMuted = UserDataManager.isReelMute(requireContext())
                            exoPlayer.volume = if (isMuted) 0f else 1f
                            exoPlayer.playWhenReady = true
                            exoPlayer.play()
                        }
                    }
                    BottomSheetBehavior.STATE_EXPANDED -> {
                        isSheetSettled = true
                        // Caption "more" overlays the video: keep it on screen and playing.
                        if (!isMoreMode) {
                            binding.viewPager.alpha = 0f
                            binding.viewPager.visibility = View.INVISIBLE
                            if (::exoPlayer.isInitialized) {
                                exoPlayer.pause()
                            }
                        }
                    }
                    BottomSheetBehavior.STATE_HIDDEN -> {
                        restoreReelVideo()
                        context?.let { ctx ->
                            if (::exoPlayer.isInitialized) {
                                val isMuted = UserDataManager.isReelMute(ctx)
                                exoPlayer.volume = if (isMuted) 0f else 1f
                                exoPlayer.playWhenReady = true
                                exoPlayer.play()
                                UserDataManager.setPause(ctx, false)
                            }
                        }
                    }
                }
            }
        }
        commentsBottomSheetFragment.onDismissListener = {
            // Sheet closed only to open a profile (Ajay 2026-12-13): no grow-back animation of
            // the clip, it just goes behind the profile as it is.
            if (RTVariable.COMMENT_LEAVING_FOR_PROFILE) {
                RTVariable.COMMENT_LEAVING_FOR_PROFILE = false
                restoreReelVideo(instant = true)
            } else {
                restoreReelVideo()
            }
        }

        // Caption "more": no move-up, the sheet overlaps the video (Ajay, 2026-12-08).
        // Back from a profile opened from the sheet: clip already small, no shrink animation.
        if (!isMoreMode) moveReelVideoUp(isMoreMode, instant = RTVariable.COMMENT_REOPEN_STILL)
        if (::exoPlayer.isInitialized) {
            val isMuted = UserDataManager.isReelMute(requireContext())
            exoPlayer.volume = if (isMuted) 0f else 1f
            exoPlayer.playWhenReady = true
            exoPlayer.play()
        }

        if (!isAdded || context == null) return

        try {
            val fm = childFragmentManager
            commentsBottomSheetFragment.show(
                fm,
                "RoundedBottomSheet"
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onPause() {
        com.app.hihlo.utils.ClipSizeLog.d("ClipsPage onPause")
        stopProgressUpdates()
        clipFeedMenu?.dismiss()
        val position = binding.viewPager.currentItem
        if (::exoPlayer.isInitialized) {
            RTVariable.REELS_PLAYING_POSITION = exoPlayer.currentPosition
            exoPlayer.pause()
            // Left for the Post / Repost tab: starts from the beginning on return (his rule for
            // every clip you come back to).
            if (profileFeed?.let { it.currentTab != ProfileFeedViewModel.TAB_CLIPS } == true) exoPlayer.seekTo(0)
        }
        // Profile / single-video viewers must not overwrite the Reels tab's place.
        // A chosen feed neither: its likes go to All, which keeps the place it was left at.
        if (isChosenFeed) keepChosenClipChanges() else if (isMainReelsTab) rememberAllPlace()
        super.onPause()
    }

    // ---- Next-clip poster (see ReelViewHolder.attachPoster) ----
    private var posterPlayer: ExoPlayer? = null
    private var posterHolder: ReelAdapter.ReelViewHolder? = null
    private var posterListener: Player.Listener? = null

    private fun stopPoster() {
        val p = posterPlayer ?: return
        posterListener?.let { p.removeListener(it) }
        posterListener = null
        try { p.stop(); p.clearMediaItems() } catch (_: Exception) {}
        posterHolder?.detachPoster(p)
        posterHolder = null
    }

    private fun makeNextPoster(position: Int) {
        if (_binding == null || !isAdded || !isResumed) return
        val reel = currentReelsList.getOrNull(position) ?: return
        if (reel.assetType == "I") return
        val rv = binding.viewPager.getChildAt(0) as? androidx.recyclerview.widget.RecyclerView ?: return
        val holder = rv.findViewHolderForAdapterPosition(position) as? ReelAdapter.ReelViewHolder ?: return
        if (holder === adapter.currentViewHolder || holder.isRotated || holder.hasKeptFrame()) return
        val url = reel.mediaUrl()
        if (url.isBlank()) return
        stopPoster()
        val ctx = context ?: return
        // Tiny buffer: the poster needs only the first frame. It must not pull seconds of the
        // next clip while the current one is still loading (that slowed the current clip).
        val p = posterPlayer ?: ExoPlayer.Builder(ctx)
            .setLoadControl(
                androidx.media3.exoplayer.DefaultLoadControl.Builder()
                    .setBufferDurationsMs(500, 1000, 250, 250)
                    .build()
            )
            .setBandwidthMeter(com.app.hihlo.utils.MediaStreaming.bandwidthMeter(ctx))
            .build().also { posterPlayer = it }
        p.volume = 0f
        p.playWhenReady = false
        val validUrl = if (url.startsWith("http") || url.startsWith("file") || url.startsWith("content") || url.startsWith("/")) url else "https://$url"
        val item = MediaItem.fromUri(validUrl)
        val cacheFactory = VideoCacheManager.buildCacheDataSource(ctx)
        val source = if (validUrl.contains(".m3u8")) {
            androidx.media3.exoplayer.hls.HlsMediaSource.Factory(cacheFactory)
                .setAllowChunklessPreparation(true)
                .createMediaSource(item)
        } else {
            ProgressiveMediaSource.Factory(cacheFactory).createMediaSource(item)
        }
        posterHolder = holder
        holder.attachPoster(p)
        val l = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    holder.onPosterSize(videoSize.width * videoSize.pixelWidthHeightRatio, videoSize.height.toFloat())
                }
            }
            override fun onRenderedFirstFrame() {
                // Two screen frames so the TextureView has really drawn it, then keep it.
                holder.playerView.postOnAnimation {
                    holder.playerView.postOnAnimation {
                        if (posterHolder === holder) {
                            holder.takePoster()
                            stopPoster()
                        }
                    }
                }
            }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                stopPoster()
            }
        }
        posterListener = l
        p.addListener(l)
        p.setMediaSource(source)
        p.prepare()
        com.app.hihlo.utils.ClipSizeLog.d("poster start for $position")
    }

    override fun onDestroyView() {
        com.app.hihlo.utils.ClipSizeLog.d("ClipsPage onDestroyView")
        captionSheet?.dismiss()
        cardAnimator?.cancel()
        cardAnimator = null
        clipLoader?.cancel()
        clipLoader = null
        clipFeed = ClipFeedType.ALL
        chosenClips.clear()
        stopPoster()
        posterPlayer?.release()
        posterPlayer = null
        stopProgressUpdates()
        if (::exoPlayer.isInitialized) {
            exoPlayer.release()
        }
        super.onDestroyView()
    }

    override fun onResume() {
        super.onResume()
        if (profileFeed != null) {
            RTVariable.bottom_page = 2
            if (_binding != null) refreshLikesAndComments()
        }
        com.app.hihlo.utils.ClipSizeLog.d("ClipsPage onResume")
        startProgressUpdates()
        if (RTVariable.IS_MEDIA_UPLOADED && from != "profile") {
            RTVariable.IS_MEDIA_UPLOADED = false
            RTVariable.IS_REELS_LOADED = false
            refreshReels()
        }
        if (!RTVariable.IS_PROFILE_POST_LIST) {
            RTVariable.IS_PROFILE_POST_LIST = false
            if (UserDataManager.get_postCommentShow(requireContext())) {
                binding.swipeRefresh.finishRefresh()
                UserDataManager.postCommentIsShow(requireContext(), false)
                val cached = CommentPrefs.get2Payload(requireContext())

                if (cached != null) {
                    viewModel.commentPayloadCache = cached
                    RTVariable.IS_FROM_RESUME = true
                    openCommentsBottomSheet(cached)
                }
            }
        }

        if (::exoPlayer.isInitialized) {
            val isMuted = UserDataManager.isReelMute(requireContext())
            exoPlayer.volume = if (isMuted) 0f else 1f
            adapter.currentViewHolder?.updateMuteIcon()
            exoPlayer.play()
        }
    }

    /**
     * Comment bar under the clip: only when a Home video is opened here. Clips opened from a
     * profile had it too until Ajay had it removed (2026-12-26).
     */
    private fun isCommentBarMode(): Boolean = profileFeed == null && (from == "profile" || from == "homeVideo")

    private fun setProfileCommentBarUI() {
        if (!isCommentBarMode()) {
            binding.bottomCommentBar.isVisible = false
            // Profile tabs (Ajay 2026-12-27): the video is a clean box between the black strip with
            // the pills and the black at the bottom, its progress line just under it. Everything
            // over the video keeps its place.
            val gap = if (profileFeed == null) 0 else resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._6sdp)
            adapter.setVideoGaps(gap, gap)
            return
        }

        updateBottomCommentBarPadding()
        binding.bottomCommentBar.isVisible = true
        // Instagram: the progress line sits in a thin strip just under the video, above the
        // comment bar, instead of on top of the video (and its bottom gradient).
        adapter.setVideoGaps(0, (4f * resources.displayMetrics.uiDensity).toInt())

        // Someone else's clip: tap "Add comment..." -> comments sheet opens with the keyboard up.
        binding.addCommentPill.setOnClickListener { openCommentsFromBar(focusInput = true) }
        // Own clip: tap "View comments" -> comments sheet.
        binding.viewCommentsContainer.setOnClickListener { openCommentsFromBar(focusInput = false) }

        updateCommentBar(binding.viewPager.currentItem)
    }

    private fun openCommentsFromBar(focusInput: Boolean) {
        val pos = binding.viewPager.currentItem
        val reel = currentReelsList.getOrNull(pos) ?: return
        commentOnReelPosition = pos
        this.reelId = reel.id.toString()
        val cached = CommentPrefs.getPayload(requireContext(), reel.id)
            ?: Payload(comments = emptyList())
        openCommentsBottomSheet(cached, isMoreMode = false, focusInput = focusInput)
        viewModel.hitGetReelCommentsApi(
            "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                requireContext(),
                LOGIN_DATA
            )?.payload?.authToken, reel.id.toString(), "1", "10"
        )
    }

    /** Own clip -> "View comments", someone else's clip -> "Add comment...". Decided per clip. */
    private fun updateCommentBar(pos: Int) {
        if (!isCommentBarMode() || _binding == null) return
        val reel = currentReelsList.getOrNull(pos)
        val myUserId = Preferences.getCustomModelPreference<LoginResponse>(
            requireContext(), LOGIN_DATA
        )?.payload?.userId
        val isOwnReel = reel != null && reel.creatorId == myUserId
        // Comments turned off (Ajay 2026-12-15): the bar stays (no jump) and only says so.
        if (reel != null && commentsOffFor(reel)) {
            binding.viewCommentsContainer.isVisible = false
            binding.addCommentPill.isVisible = true
            binding.addCommentPill.text = "Comments are turned off"
            // Tap still opens the sheet (read the comments; it says turned off, no input).
            binding.addCommentPill.isClickable = true
            binding.addCommentPill.setOnClickListener { openCommentsFromBar(focusInput = false) }
            return
        }
        binding.addCommentPill.text = "Add comment\u2026"
        binding.addCommentPill.setOnClickListener { openCommentsFromBar(focusInput = true) }
        binding.viewCommentsContainer.isVisible = isOwnReel
        binding.addCommentPill.isVisible = !isOwnReel
    }

    /** A Home video opened here is a POST; everything else on this screen is a clip (REEL). */
    private fun commentsKind(): String =
        if (from == "homeVideo") com.app.hihlo.utils.CommentsOff.KIND_POST
        else com.app.hihlo.utils.CommentsOff.KIND_REEL

    private fun commentsOffFor(reel: Reel): Boolean =
        com.app.hihlo.utils.CommentsOff.isOff(context, commentsKind(), reel.id, reel.isCommentOff)

    private fun getSystemNavigationBarHeight(): Int {
        val insets = ViewCompat.getRootWindowInsets(binding.root)
        val fromInsets = insets?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        if (fromInsets > 0) return fromInsets

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val windowInsets = activity?.window?.decorView?.rootWindowInsets
            val nav = windowInsets?.getInsets(android.view.WindowInsets.Type.navigationBars())?.bottom ?: 0
            if (nav > 0) return nav
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val windowInsets = activity?.window?.decorView?.rootWindowInsets
            val nav = windowInsets?.stableInsetBottom ?: 0
            if (nav > 0) return nav
        }

        val ctx = context ?: return (48f * resources.displayMetrics.uiDensity).toInt()
        val resourceId = ctx.resources.getIdentifier("navigation_bar_height", "dimen", "android")
        if (resourceId > 0) {
            val h = ctx.resources.getDimensionPixelSize(resourceId)
            if (h > 0) return h
        }
        return (48f * resources.displayMetrics.uiDensity).toInt()
    }

    private fun updateBottomCommentBarPadding() {
        val baseVerticalPadding = (6f * resources.displayMetrics.uiDensity).toInt()
        val horizontalPadding = (14f * resources.displayMetrics.uiDensity).toInt()
        binding.bottomCommentBar.setPadding(
            horizontalPadding,
            baseVerticalPadding,
            horizontalPadding,
            baseVerticalPadding
        )
    }

    /** Clip menu Save / Remove from saved: save-content / unsave-content REEL via SavedStore (2026-12-19). */
    private fun toggleSavedClip(reel: Reel) {
        val act = activity ?: return
        val now = com.app.hihlo.utils.SavedStore.toggleClip(act, reel)
        com.app.hihlo.utils.PostOptionsMenu.snackbar(
            act, if (now) "Saved" else "Removed from saved",
            onUndo = { com.app.hihlo.utils.SavedStore.toggleClip(act, reel) }
        )
    }

}