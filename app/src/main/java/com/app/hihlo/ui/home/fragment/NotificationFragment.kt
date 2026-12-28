package com.app.hihlo.ui.home.fragment

import com.app.hihlo.utils.atUsername
import com.app.hihlo.utils.statusReserve
import com.app.hihlo.utils.keepBelowStatusBar
import com.app.hihlo.utils.uiDensity
import android.content.Intent
import android.graphics.Canvas
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.base.BaseFragment
import com.app.hihlo.databinding.FragmentNotificationBinding
import com.app.hihlo.model.follow.request.FollowRequest
import com.app.hihlo.model.follow.request.FollowRequestActionRequest
import com.app.hihlo.model.get_profile.Data
import com.app.hihlo.model.get_profile.Posts
import com.app.hihlo.model.notification.response.GetNotificationActorsResponse
import com.app.hihlo.model.notification.response.GetNotificationListResponse.Actor
import com.app.hihlo.model.notification.response.GetNotificationListResponse.Payload as Notif
import com.app.hihlo.model.reel.response.Creator
import com.app.hihlo.model.reel.response.Pagination
import com.app.hihlo.model.reel.response.Payload
import com.app.hihlo.model.reel.response.Reel
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.home.adapter.AdapterNotification
import com.app.hihlo.ui.home.adapter.NotificationPagesAdapter
import com.app.hihlo.ui.home.bottom_sheet.NotificationActorsBottomSheet
import com.app.hihlo.ui.home.view_model.NotificationViewModel
import com.app.hihlo.ui.profile.activity.RechargeCoinsActivity
import com.app.hihlo.ui.profile.view_model.GetProfileViewModel
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.AccountApi
import com.app.hihlo.utils.FollowRequests
import com.app.hihlo.utils.PrivateAccount
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.UnfollowUserDialog
import com.app.hihlo.utils.applyCustomSpinner
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

//changes applied to AdapterNotification,NotificationViewModel,AdapterLikedUsers,GetNotificationListResponse
// replaced LikedUsersBottomSheet with NotificationActorsBottomSheet
class NotificationFragment : BaseFragment<FragmentNotificationBinding>(), AdapterNotification.SelectHost {

    private val viewModel: NotificationViewModel by viewModels()
    private val profileViewModel: GetProfileViewModel by viewModels()
    /** One list per tab: 0 All, 1 Following, 2 Likes, 3 Comments, 4 Gifts, 5 Reposts. */
    private lateinit var pageAdapters: List<AdapterNotification>
    private lateinit var pagesAdapter: NotificationPagesAdapter

    // ---- select mode (Ajay 2026-12-16): long-press any row, then tap to pick; Select all; delete.
    private var inSelectMode = false
    override val selectMode get() = inSelectMode
    private val selectedKeys = LinkedHashSet<String>()
    private val backInSelectMode = object : androidx.activity.OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = exitSelectMode()
    }

    /** Header button + menu that choose the page; the choice stays when coming back to the page. */
    private var filterMenu: NotificationFilterMenu? = null
    private var filterTab = 0

    /** Where each page was scrolled to when we left for a profile, post, chat... (Ajay 2026-12-28). */
    private var pagePlaces: Map<Int, NotificationPagesAdapter.Place> = emptyMap()
    private val backInFilterMenu = object : androidx.activity.OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            filterMenu?.close()
        }
    }

    private val items = mutableListOf<Notif>()

    /** Follow requests to me (get-follow-requests) plus those accepted since the page was opened. */
    private val requests = mutableListOf<Notif>()

    /** The server has told us the waiting requests; before that the notifications' own rows count. */
    private var requestsKnown = false

    /**
     * The first list waits for the requests (at most [REQUESTS_WAIT_MS]), so they don't push rows
     * down a moment after the page showed.
     */
    private var requestsAwaited = true
    private var listLoaded = false
    private var requestsJob: kotlinx.coroutines.Job? = null

    private var currentPage = 1
    private var pendingPage = 1
    private var isRequesting = false
    private var canLoadMore = true
    private var readMarked = false
    private var deleteAllRequested = false

    /**
     * Quiet reload after a delete (Ajay 2026-12-20: "delete ke turant baad page refresh").
     * While it runs, pages collect here and the list is swapped ONCE at the end, so the
     * page never empties, flashes or jumps (no loader, no shrink-then-grow).
     */
    private var refreshBuffer: MutableList<Notif>? = null
    private var refreshQueued = false
    private var myPosts: Posts? = null
    private var myReels: Posts? = null

    private val followStateByUserId = HashMap<Int, Boolean>()

    private var actorsSheet: NotificationActorsBottomSheet? = null
    private var actorsRequest: Triple<Int, String, String>? = null
    private var actorsOffset = 0
    private var actorsHasMore = true

    private val token
        get() =
            "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(
                requireContext(),
                LOGIN_DATA
            )?.payload?.authToken
    private val myUserId
        get() =
            Preferences.getCustomModelPreference<LoginResponse>(
                requireContext(),
                LOGIN_DATA
            )?.payload?.userId?.toString()

    override fun getLayoutId() = R.layout.fragment_notification

    override fun initView(savedInstanceState: Bundle?) {
        // Keep the header below the status bar (edge-to-edge). Shared helper: utils/SystemBarPadding.kt
        // Header close under it, like Home: at least 4sdp of space (the 44dp header has its own too).
        val headerTop = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._35sdp)
        val headerGap = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._4sdp)
        binding.root.keepBelowStatusBar(binding.root.statusReserve(headerTop, headerGap))
        pageAdapters = List(AdapterNotification.TAB_COUNT) {
            AdapterNotification(
                onRowClick = ::onRowClicked,
                onFollowClick = ::onFollowClicked,
                onRequestAnswer = ::onRequestAnswer,
                onProfileClick = ::openProfile,
                onOthersClick = ::onOthersClicked,
                host = this
            )
        }
        pagesAdapter = NotificationPagesAdapter(pageAdapters) {
            if (canLoadMore && !isRequesting) loadPage(currentPage + 1)
        }
        // A new page view (e.g. back from a profile) starts out of select mode.
        inSelectMode = false
        selectedKeys.clear()
        pagesAdapter.loaded = listLoaded && !requestsAwaited
        pagesAdapter.restorePlaces(pagePlaces)
        setupPagesAndFilter()
        // Requests accepted on the last visit are normal followers now.
        items.replaceAll { if (it.acceptedNow) it.copy(acceptedNow = false) else it }
        requests.replaceAll { if (it.acceptedNow) it.copy(acceptedNow = false) else it }
        showItems()
        // Last row above the phone's nav buttons: pages get the nav bar height as bottom space.
        val navInset = { v: View ->
            androidx.core.view.ViewCompat.getRootWindowInsets(v)
                ?.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        }
        // Known from the window right away: a list left at its very end comes back to its end.
        pagesAdapter.bottomPadding = navInset(requireActivity().window.decorView)
        binding.notificationPager.post { if (_binding != null) pagesAdapter.bottomPadding = navInset(binding.notificationPager) }
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.notificationPager) { v, insets ->
            pagesAdapter.bottomPadding =
                insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom
            insets
        }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backInSelectMode)
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backInFilterMenu)
        binding.closeSelectButton.setOnClickListener { exitSelectMode() }
        binding.deleteSelectedButton.setOnClickListener { deleteSelected() }

        profileViewModel.hitProfileDataApi(token, "1", "100")

        loadRequests()
        if (items.isEmpty()) loadPage(1)

        binding.swipeRefresh.applyCustomSpinner()
        binding.swipeRefresh.setOnRefreshListener {
            loadRequests()
            loadPage(1)
        }

        // Row swipe-to-delete removed: see select mode.
        // Delete = long-press + delete button (select mode).
        binding.backButton.setOnClickListener { findNavController().popBackStack() }
        binding.settingsButton.setOnClickListener { navigateTo(R.id.notificationSettingFragment) }

        //delete all notification button is pressed on NotificationSettingsFragment
        val navController = findNavController()
        navController.currentBackStackEntry?.savedStateHandle?.let { handle ->
            handle.getLiveData<Boolean>("delete_all_notifications").observe(viewLifecycleOwner) { result ->
                if (result) {
                    // The settings page already asked in the Delete all notifications popup.
                    deleteAll()
                }
                handle.remove<Boolean>("delete_all_notifications")
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        observe()
    }

    override fun onStop() {
        // The rows are still laid out here; Back builds the page again.
        if (_binding != null) pagePlaces = pagesAdapter.currentPlaces()
        super.onStop()
    }

    override fun onDestroyView() {
        actorsSheet = null
        actorsRequest = null
        filterMenu = null
        backInFilterMenu.isEnabled = false
        super.onDestroyView()
    }

    private fun loadPage(page: Int) {
        if (isRequesting) return
        isRequesting = true
        pendingPage = page
        viewModel.hitNotificationListDataApi(token, PAGE_SIZE.toString(), page.toString())
    }

    /** Reads the waiting requests again; a failed call keeps what is on screen. */
    private fun loadRequests() {
        val auth = token
        requestsJob?.cancel()
        requestsJob = viewLifecycleOwner.lifecycleScope.launch {
            if (requestsAwaited) launch {
                delay(REQUESTS_WAIT_MS)
                stopAwaitingRequests()
            }
            val waiting = try {
                FollowRequests.loadAll {
                    RetrofitBuilder.apiService.getFollowRequests(auth, it, FollowRequests.LIMIT)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("FOLLOW", "Follow requests not loaded: ${e.message}")
                null
            }
            if (waiting != null) {
                requestsKnown = true
                val senders = waiting.map { it.sender_id }.toSet()
                requests.removeAll { AdapterNotification.isPendingRequest(it) || it.sender_id in senders }
                requests.addAll(waiting)
            }
            if (requestsAwaited) stopAwaitingRequests() else showItems()
            coroutineContext.cancelChildren()
        }
    }

    private fun stopAwaitingRequests() {
        if (!requestsAwaited) return
        requestsAwaited = false
        pagesAdapter.loaded = listLoaded
        showItems()
    }

    private fun observe() {
        profileViewModel.getProfileLiveData().observe(viewLifecycleOwner) {
            if (it.status == Status.SUCCESS && it.data?.status == 1 && it.data.code == 200) {
                myPosts = it.data.payload.posts
                myReels = it.data.payload.reels
                val before = PrivateAccount.isMine(requireContext())
                PrivateAccount.readMine(requireContext(), it.data.payload.userDetails)
                if (before != PrivateAccount.isMine(requireContext())) showItems()
            }
        }

        viewModel.getNotificationLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.LOADING -> {
                    if (refreshBuffer == null && pendingPage == 1 && items.isEmpty() && !binding.swipeRefresh.isRefreshing)
                        ProcessDialog.showDialog(requireContext(), true)
                    // Later pages load by themselves in the background: no bar blinking at the bottom.
                }

                Status.SUCCESS -> {
                    isRequesting = false
                    binding.paginationProgressBar.isVisible = false
                    val body = it.data
                    if (refreshBuffer != null) {
                        onQuietRefreshPage(body)
                        return@observe
                    }
                    Log.e(
                        "NOTIFICATION>>",
                        "add predefined chat user success: ${Gson().toJson(it)}"
                    )
                    if (body?.status == 1 && body.code == 200) {
                        currentPage = pendingPage
                        canLoadMore = body.payload.size >= PAGE_SIZE
                        if (currentPage == 1) items.clear()
                        val seen = items.map { n -> n.rowKey }.toHashSet()
                        items.addAll(body.payload.filter { n -> seen.add(n.rowKey) })
                        listLoaded = true
                        showItems()
                        seedFollowStateCacheFromItems()
                        RTVariable.notificationListGlobal.clear()
                        RTVariable.notificationListGlobal.addAll(items)
                        RTVariable.IS_NOTIFICATION_LOADED = true
                        updateEmptyState()
                        // Read every page (Ajay 2026-12-17): Today / Yesterday / Earlier and each tab
                        // are then complete, and every tab scrolls to its real end even when its
                        // first rows don't fill the screen (scroll-to-load never fired there).
                        if (refreshQueued) startQuietRefresh()
                        else if (canLoadMore && currentPage < MAX_AUTO_PAGES) loadPage(currentPage + 1)
                        if (!readMarked) {
                            readMarked = true
                            viewModel.hitReadNotificationDataApi(token)
                        }
                    } else {
                        canLoadMore = false
                        if (body?.status == 1) updateEmptyState()
                        else Toast.makeText(
                            requireContext(),
                            "${body?.message}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    ProcessDialog.dismissDialog(true)
                    binding.swipeRefresh.finishRefresh()
                }

                Status.ERROR -> {
                    isRequesting = false
                    binding.paginationProgressBar.isVisible = false
                    // A failed quiet reload keeps the list as it is.
                    refreshBuffer = null
                    ProcessDialog.dismissDialog(true)
                    binding.swipeRefresh.finishRefresh()
                    if (refreshQueued) startQuietRefresh()
                }
            }
        }

        viewModel.getNotificationActorsLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.LOADING -> { /* sheet manages its own progress */
                }

                Status.SUCCESS -> {
                    val body = it.data
                    val payload = body?.payload
                    if (body?.status == 1 && body.code == 200 && payload != null) {
                        val myIdInt = myUserId?.toIntOrNull()
                        val mapped = payload.usersList
                            .filter { it.user_id != myIdInt }
                            .map { it.toActor() }

                        actorsHasMore = payload.pagination?.hasNextPage == true
                        if (actorsHasMore) actorsOffset += ACTORS_PAGE_SIZE

                        actorsSheet?.takeIf { it.isAdded }
                            ?.appendActors(mapped, hasMore = actorsHasMore)
                    } else {
                        actorsHasMore = false
                        actorsSheet?.takeIf { it.isAdded }?.showError("Failed to load users")
                    }
                }

                Status.ERROR -> {
                    actorsHasMore = false
                    actorsSheet?.takeIf { it.isAdded }?.showError("Failed to load users")
                }
            }
        }

        viewModel.getDeleteNotificationLiveData().observe(viewLifecycleOwner) {
            if (it.status == Status.SUCCESS || it.status == Status.ERROR) {
                // Every delete answer (ok or not) reloads the page from the server, so the
                // list always shows what the server really has.
                if (!deleteAllRequested && !(it.data?.status == 1 && it.data.code == 200)) {
                    deleteSelectedFailed(it.data?.message ?: it.message)
                }
                requestQuietRefresh()
            }
            if (it.status == Status.SUCCESS) {
                if (deleteAllRequested && it.data?.status == 1 && it.data.code == 200) {
                    deleteAllRequested = false
                    items.clear()
                    exitSelectMode()
                    showItems()
                    RTVariable.notificationListGlobal.clear()
                    RTVariable.IS_NOTIFICATION_LOADED = false
                    updateEmptyState()
                } else if (deleteAllRequested) {
                    // Server said no: the list stays as it was.
                    deleteAllRequested = false
                    deleteAllFailed(it.data?.message)
                }
                ProcessDialog.dismissDialog(true)
            } else if (it.status == Status.ERROR) {
                if (deleteAllRequested) deleteAllFailed(null)
                deleteAllRequested = false
                ProcessDialog.dismissDialog(true)
            }
        }
    }

    private fun seedFollowStateCacheFromItems() {
        items.forEach { n ->
            val sender = n.sender_id ?: return@forEach
            when (n.isFollow) {
                1 -> followStateByUserId[sender] = true
                2, 0 -> followStateByUserId[sender] = false
            }
        }
    }

    /** Each tab shows its own empty state; settings (with Delete all) always shows. */
    private fun updateEmptyState() {
        if (_binding == null) return
        binding.noNotificationFoundPlaceholder.isVisible = false
        if (::pagesAdapter.isInitialized) {
            pagesAdapter.loaded = !requestsAwaited
            pagesAdapter.refreshEmpty()
        }
    }

    private fun onRowClicked(n: Notif) {
        val type = n.notification_type.orEmpty().uppercase()
        val mediaId = n.target_media?.id ?: n.reel_or_post_id
        val isComment = type in COMMENT_TYPES
        when {
            type in AdapterNotification.FOLLOW_TYPES -> openProfile(n.sender_id)
            type in REEL_TYPES -> openReel(mediaId, isComment)
            type in POST_TYPES -> openPost(mediaId, isComment)
            type in GIFT_TYPES -> startActivity(
                Intent(
                    requireContext(),
                    RechargeCoinsActivity::class.java
                )
            )

            else -> openProfile(n.sender_id)
        }
    }

    private fun onOthersClicked(n: Notif) {
        val reelOrPostId = n.target_media?.id ?: n.reel_or_post_id
        val notificationType = n.notification_type.orEmpty().uppercase()

        if (reelOrPostId == null || notificationType.isBlank()) {
            Toast.makeText(requireContext(), "No actor details available", Toast.LENGTH_SHORT)
                .show()
            return
        }

        actorsOffset = 0
        actorsHasMore = true
        actorsRequest = Triple(reelOrPostId, notificationType, n.group_key.orEmpty())

        val sheet = NotificationActorsBottomSheet.newInstance(
            title = n.title ?: "Liked by",
            actors = arrayListOf(),
            groupKey = n.group_key,
            hasMore = false,
            onFollowClick = { actor, action -> followActor(actor, action) },
            onProfileClick = { actor -> openProfile(actor.id) },
            onLoadMore = { s -> loadMoreActorsFromApi(s) },
            onDismiss = { s ->
                if (actorsSheet === s) {
                    actorsSheet = null
                    actorsRequest = null
                }
            }
        )
        actorsSheet = sheet
        sheet.show(childFragmentManager, "NotificationActorsSheet")
        sheet.showInitialLoading()

        loadMoreActorsFromApi(sheet)
    }

    private fun loadMoreActorsFromApi(sheet: NotificationActorsBottomSheet) {
        val req = actorsRequest ?: run {
            sheet.setHasMore(false)
            return
        }
        if (!actorsHasMore) {
            sheet.setHasMore(false)
            return
        }

        val (reelOrPostId, notificationType, _) = req
        val page = (actorsOffset / ACTORS_PAGE_SIZE) + 1

        viewModel.hitNotificationActorsApi(
            token = token,
            reelOrPostId = reelOrPostId,
            notificationType = notificationType,
            limit = ACTORS_PAGE_SIZE,
            offset = actorsOffset,
            page = page
        )
    }

    private fun GetNotificationActorsResponse.NotificationUserItem.toActor(): Actor {
        val location = listOfNotNull(
            city?.takeIf { it.isNotBlank() },
            country?.takeIf { it.isNotBlank() }
        ).joinToString(", ").takeIf { it.isNotBlank() }

        return Actor(
            id = user_id,
            name = name,
            username = username,
            profile_image = profile_image,
            last_activity_at = activity_at,
            is_follow = if (isFollowing == 1) 1 else 2,
            is_creator = isCreator,
            location = location,
            user_live_status = user_live_status
        )
    }

    private fun followActor(actor: Actor, action: Int) {
        val userId = actor.id?.toString() ?: return
        if (userId == myUserId) return
        followStateByUserId[actor.id] = action == 1
        if (action == 1) {
            sendFollow(userId) { actorsSheet?.showNotFollowing(actor.id) }
        } else {
            UnfollowUserDialog.show(requireContext(), actor.name ?: "User", actor.profile_image) {
                viewModel.hitUnfollowUserDataApi(token, FollowRequest(unfollowId = userId))
            }
        }
    }

    private fun openProfile(userId: Int?) {
        if (userId == null || userId.toString() == myUserId) return
        findNavController().navigate(
            R.id.action_notificationFragment_to_profileFragment,
            Bundle().apply {
                putString("isMyProfile", "0")
                putString("userId", userId.toString())
            }
        )
    }

    private fun openReel(mediaId: Int?, openComment: Boolean) {
        val reels = myReels?.data
        val idx = reels?.indexOfFirst { it.id == mediaId } ?: -1
        if (reels == null || mediaId == null || idx < 0) return unavailable()
        findNavController().navigate(
            R.id.action_notificationFragment_to_profileReelsViewerFragment,
            Bundle().apply {
                putParcelable(
                    "reels",
                    Payload(pagination = Pagination(), reels = reels.toReelList().toMutableList())
                )
                putString("from", "profile")
                putString("reelPosition", idx.toString())
                if (openComment) putBoolean("openComment", true)
            }
        )
    }

    private fun openPost(mediaId: Int?, openComment: Boolean) {
        val posts = myPosts?.data
        val idx = posts?.indexOfFirst { it.id == mediaId } ?: -1
        if (posts == null || mediaId == null || idx < 0) return unavailable()
        if (openComment) {
            com.app.hihlo.utils.UserDataManager.postCommentPosition(requireContext(), idx)
            com.app.hihlo.utils.UserDataManager.postCommentIsShow(requireContext(), true)
        }
        RTVariable.IS_PROFILE_POST_LIST = true
        com.app.hihlo.utils.UserDataManager.setUserInnerPostIsResume(requireContext(), false)
        findNavController().navigate(
            R.id.action_notificationFragment_to_userPostListFragment,
            Bundle().apply {
                putParcelableArray("homePosts", arrayOf())
                putParcelable("profilePosts", myPosts)
                putString("from", "profile")
                putString("position", idx.toString())
                putString("imagePosition", "0")
            }
        )
    }

    private fun unavailable() =
        Toast.makeText(requireContext(), "This content is no longer available", Toast.LENGTH_SHORT)
            .show()

    /** Follow call; [onRequested] runs when the account is private and it became a request. */
    private fun sendFollow(userId: String, onRequested: () -> Unit) {
        val auth = token
        viewLifecycleOwner.lifecycleScope.launch {
            val res = try {
                RetrofitBuilder.apiService.followUser(auth, FollowRequest(following_id = userId))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("FOLLOW", "Follow failed: ${e.message}")
                null
            }
            if (PrivateAccount.isRequested(res)) {
                userId.toIntOrNull()?.let { followStateByUserId[it] = false }
                PrivateAccount.toastRequestSent(requireContext())
                onRequested()
            }
        }
    }

    /** Request rows with an answer on its way (stops double taps). */
    private val answeringRequests = mutableSetOf<String>()

    /** Accept: the row turns into a normal follower row. Delete: the row goes away. */
    private fun onRequestAnswer(n: Notif, accept: Boolean) {
        val senderId = n.sender_id ?: return
        if (!answeringRequests.add(n.rowKey)) return
        val auth = token
        viewLifecycleOwner.lifecycleScope.launch {
            var message: String? = null
            val ok = try {
                val res = RetrofitBuilder.apiService.followRequestAction(
                    auth,
                    FollowRequestActionRequest(
                        senderId, if (accept) FollowRequestActionRequest.ACCEPT else FollowRequestActionRequest.DELETE
                    )
                )
                message = res.message
                !res.error && res.code == 200
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = AccountApi.serverMessage(e)
                false
            } finally {
                answeringRequests.remove(n.rowKey)
            }
            if (ok) PrivateAccount.setWaiting(requireContext(), PrivateAccount.waiting(requireContext()) - 1)
            when {
                !ok -> Toast.makeText(
                    requireContext(),
                    message?.takeIf { it.isNotBlank() } ?: "Couldn't answer the request. Please try again.",
                    Toast.LENGTH_SHORT
                ).show()
                accept -> replaceItem(n.copy(request_status = "ACCEPTED", acceptedNow = true))
                else -> {
                    items.removeAll { it.rowKey == n.rowKey }
                    requests.removeAll { it.rowKey == n.rowKey }
                    showItems()
                    updateEmptyState()
                }
            }
        }
    }

    private fun onFollowClicked(n: Notif, action: Int) {
        val targetId = n.sender_id?.toString() ?: return
        followStateByUserId[n.sender_id] = action == 1
        if (action == 1) {
            replaceItem(n.copy(isFollow = 1))
            sendFollow(targetId) { replaceItem(n.copy(isFollow = 2, follow_status = "REQUESTED")) }
        } else if (n.isFollow != 1) {
            // "Requested": take the waiting request back.
            UnfollowUserDialog.show(requireContext(), cancelRequest = true) {
                viewModel.hitUnfollowUserDataApi(token, FollowRequest(unfollowId = targetId))
                replaceItem(n.copy(follow_status = null))
            }
        } else {
            val name = n.actors?.firstOrNull()?.name ?: n.title
            UnfollowUserDialog.show(requireContext(), name, n.profile_image) {
                viewModel.hitUnfollowUserDataApi(token, FollowRequest(unfollowId = targetId))
                replaceItem(n.copy(isFollow = 2))
            }
        }
    }

    private fun navigateTo(actionId: Int, bundle: Bundle? = null) {
        Handler(Looper.getMainLooper()).postDelayed({
            try {
                val navOptions = androidx.navigation.NavOptions.Builder()
                    .setEnterAnim(R.anim.slide_in_right)
                    .setExitAnim(R.anim.slide_out_left)
                    .setPopEnterAnim(R.anim.slide_in_left)
                    .setPopExitAnim(R.anim.slide_out_right)
                    .build()

                findNavController().navigate(actionId, bundle, navOptions)
            } catch (e: Exception) {
                val navOptions = androidx.navigation.NavOptions.Builder()
                    .setEnterAnim(R.anim.slide_in_right)
                    .setExitAnim(R.anim.slide_out_left)
                    .setPopEnterAnim(R.anim.slide_in_left)
                    .setPopExitAnim(R.anim.slide_out_right)
                    .build()

                (activity as? HomeActivity)?.getNavController()?.navigate(actionId, bundle, navOptions)
            }
        }, 150)
    }
    private fun deleteRequests(gone: List<Notif>) {
        if (gone.isEmpty()) return
        val auth = token
        viewLifecycleOwner.lifecycleScope.launch {
            var failed: String? = null
            gone.forEach { n ->
                try {
                    val res = RetrofitBuilder.apiService.followRequestAction(
                        auth, FollowRequestActionRequest(n.sender_id ?: return@forEach, FollowRequestActionRequest.DELETE)
                    )
                    if (res.error || res.code != 200) failed = res.message
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed = AccountApi.serverMessage(e).orEmpty()
                }
            }
            failed?.let {
                Toast.makeText(
                    requireContext(), it.ifBlank { "Couldn't delete the request. Please try again." }, Toast.LENGTH_SHORT
                ).show()
                // The list shows what the server really has.
                loadRequests()
            }
        }
    }

    private fun deleteAllFailed(message: String?) {
        if (!isAdded) return
        android.widget.Toast.makeText(
            requireContext(),
            message?.takeIf { it.isNotBlank() } ?: "Couldn't delete notifications. Please try again.",
            android.widget.Toast.LENGTH_SHORT
        ).show()
    }

    private fun deleteSelectedFailed(message: String?) {
        if (!isAdded) return
        android.widget.Toast.makeText(
            requireContext(),
            message?.takeIf { it.isNotBlank() } ?: "Couldn't delete notification. Please try again.",
            android.widget.Toast.LENGTH_SHORT
        ).show()
    }

    // ---------------------------------------------------------------- quiet refresh after delete

    private fun requestQuietRefresh() {
        if (_binding == null) return
        refreshQueued = true
        if (!isRequesting) startQuietRefresh()
        // else: the page load in flight finishes first, then starts it (see the list observer).
    }

    private fun startQuietRefresh() {
        refreshQueued = false
        refreshBuffer = mutableListOf()
        loadPage(1)
    }

    /** One page of the quiet reload: collect, ask for the next, swap the list once at the end. */
    private fun onQuietRefreshPage(body: com.app.hihlo.model.notification.response.GetNotificationListResponse?) {
        val buffer = refreshBuffer ?: return
        binding.swipeRefresh.finishRefresh()
        if (body?.status != 1 || body.code != 200) {
            refreshBuffer = null // keep the list as it is
            if (refreshQueued) startQuietRefresh()
            return
        }
        val page = pendingPage
        val seen = buffer.map { n -> n.rowKey }.toHashSet()
        buffer.addAll(body.payload.filter { n -> seen.add(n.rowKey) })
        val more = body.payload.size >= PAGE_SIZE
        if (refreshQueued) { startQuietRefresh(); return }
        if (more && page < MAX_AUTO_PAGES) { loadPage(page + 1); return }
        refreshBuffer = null
        currentPage = page
        canLoadMore = more
        items.clear()
        items.addAll(buffer)
        showItems()
        seedFollowStateCacheFromItems()
        RTVariable.notificationListGlobal.clear()
        RTVariable.notificationListGlobal.addAll(items)
        RTVariable.IS_NOTIFICATION_LOADED = true
        updateEmptyState()
    }

    private fun deleteAll() {
        deleteAllRequested = true
        viewModel.hitDeleteNotificationDataApi(token)
    }

    // ---------------------------------------------------------------- filter

    private fun setupPagesAndFilter() {
        val pager = binding.notificationPager
        pager.adapter = pagesAdapter
        // All six pages stay built, so a change never shows a page laying itself out.
        pager.offscreenPageLimit = AdapterNotification.TAB_COUNT - 1
        // Pages change only with the filter menu, not with a sideways swipe (Ajay 2026-12-25).
        pager.isUserInputEnabled = false
        filterMenu = NotificationFilterMenu(
            binding,
            onOpen = { backInFilterMenu.isEnabled = it },
            onPick = { pager.setCurrentItem(it, false) }
        )
        pager.setCurrentItem(filterTab, false)
        filterMenu?.select(filterTab)
        pager.registerOnPageChangeCallback(object : androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                filterTab = position
                filterMenu?.select(position)
            }
        })
    }

    /** Fills every tab from [items] and [requests]. */
    private fun showItems() {
        if (!::pageAdapters.isInitialized) return
        val isPrivate = PrivateAccount.isMine(requireContext())
        val rows = when {
            requestsAwaited -> emptyList()
            requestsKnown -> FollowRequests.merge(items, requests)
            else -> items
        }
        pageAdapters.forEachIndexed { tab, a -> a.setItems(rows.filter { AdapterNotification.inTab(it, tab, isPrivate) }) }
        pagesAdapter.refreshEmpty()
        showRequests(isPrivate)
    }

    /** Private account: Following becomes Requests with the number still waiting. */
    private fun showRequests(isPrivate: Boolean) {
        // Until the server has answered, the last number stays.
        if (requestsKnown) {
            PrivateAccount.setWaiting(requireContext(), requests.count { AdapterNotification.isPendingRequest(it) })
        }
        pagesAdapter.privateAccount = isPrivate
        filterMenu?.setRequests(isPrivate, PrivateAccount.waiting(requireContext()))
    }

    private fun replaceItem(updated: Notif) {
        val list = if (FollowRequests.isRequestRow(updated)) requests else items
        val i = list.indexOfFirst { it.rowKey == updated.rowKey }
        if (i >= 0) {
            list[i] = updated
            showItems()
        }
    }

    // ---------------------------------------------------------------- select mode

    override fun isSelected(item: Notif) = item.rowKey in selectedKeys

    override fun onLongPress(item: Notif) {
        if (!inSelectMode) {
            inSelectMode = true
            backInSelectMode.isEnabled = true
        }
        selectedKeys.add(item.rowKey)
        selectionChanged()
    }

    override fun onToggle(item: Notif) {
        if (!selectedKeys.remove(item.rowKey)) selectedKeys.add(item.rowKey)
        selectionChanged()
    }

    override fun onSelectAll(items: List<Notif>) {
        val keys = items.map { it.rowKey }
        if (keys.isNotEmpty() && selectedKeys.containsAll(keys)) selectedKeys.removeAll(keys.toSet())
        else selectedKeys.addAll(keys)
        selectionChanged()
    }

    private fun exitSelectMode() {
        if (!selectMode && selectedKeys.isEmpty()) return
        inSelectMode = false
        selectedKeys.clear()
        backInSelectMode.isEnabled = false
        selectionChanged()
    }

    private fun selectionChanged() {
        if (_binding == null) return
        binding.normalHeader.isVisible = !selectMode
        binding.selectHeader.isVisible = selectMode
        binding.selectedCountText.text = "${selectedKeys.size} selected"
        binding.deleteSelectedButton.alpha = if (selectedKeys.isEmpty()) 0.4f else 1f
        binding.swipeRefresh.setEnableRefresh(!selectMode)
        pageAdapters.forEach { it.refreshSelection() }
    }

    /**
     * Deletes the picked rows: removed from the list at once, then ONE notification-delete
     * call with all of them, body {notifications: [{id, source}]} (Ajay 2026-12-20). Picked
     * follow requests are not notifications: those that still wait are deleted as requests.
     */
    private fun deleteSelected() {
        if (selectedKeys.isEmpty()) return
        val gone = items.filter { it.rowKey in selectedKeys }
        val goneRequests = requests.filter { it.rowKey in selectedKeys }
        requests.removeAll(goneRequests)
        deleteRequests(goneRequests.filter { AdapterNotification.isPendingRequest(it) })
        // Never send an empty list: the repository would treat that as "delete all".
        if (gone.isEmpty()) {
            exitSelectMode()
            showItems()
            updateEmptyState()
            return
        }
        items.removeAll { it.rowKey in selectedKeys }
        RTVariable.notificationListGlobal.removeAll { it.rowKey in selectedKeys }
        viewModel.hitDeleteNotificationDataApi(
            token,
            gone.map {
                com.app.hihlo.model.notification.request.DeleteNotificationRequest.Item(it.id, it.notification_source)
            }
        )
        exitSelectMode()
        showItems()
        updateEmptyState()
    }

    private fun List<Data>.toReelList(): List<Reel> = map { d ->
        Reel(
            assetType = d.asset_type ?: "",
            assetUrl = d.asset_url ?: "",
            caption = d.caption ?: "",
            commentsCount = d.commentsCount ?: 0,
            isCommentOff = d.isCommentOff,
            isLiked = d.isLiked ?: 0,
            isFollowing = 0,
            createdAt = d.created_at ?: "",
            creator = Creator(
                name = d.creator_name ?: "",
                profileImage = d.creator_profile_image?.toString() ?: "",
                username = d.creator_username ?: "",
                city = d.userCity ?: "",
                country = d.userCountry ?: "",
                user_live_status = d.status?.toString() ?: "1",
                isStoryUploaded = d.is_story_uploaded ?: 0
            ),
            creatorId = d.creator_id ?: 0,
            id = d.id ?: 0,
            likesCount = d.likesCount ?: 0,
            status = d.status ?: "",
            updatedAt = d.updated_at ?: "",
            lastPlaybackPosition = 0L
        )
    }

    companion object {
        private const val REQUESTS_WAIT_MS = 3_000L
        private const val PAGE_SIZE = 100
        /** Safety stop for reading every page in a row. */
        private const val MAX_AUTO_PAGES = 30
        private const val ACTORS_PAGE_SIZE = 20
        private val REEL_TYPES = setOf("REEL_LIKE", "REEL_COMMENT")
        private val POST_TYPES =
            setOf("POST_LIKE", "POST_COMMENT", "LIKE", "COMMENT", "COMMENT_REPLY")
        private val COMMENT_TYPES =
            setOf("COMMENT", "COMMENT_REPLY", "POST_COMMENT", "REEL_COMMENT")
        private val GIFT_TYPES = setOf("GIFT_RECEIVED", "GIFT")
    }
}

/*
package com.app.hihlo.ui.home.fragment

import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.base.BaseFragment
import com.app.hihlo.databinding.FragmentNotificationBinding
import com.app.hihlo.utils.applyCustomSpinner
import com.app.hihlo.model.get_profile.Data
import com.app.hihlo.model.get_profile.Posts
import com.app.hihlo.model.notification.response.GetNotificationListResponse
import com.app.hihlo.model.reel.response.Creator
import com.app.hihlo.model.reel.response.Pagination
import com.app.hihlo.model.reel.response.Payload
import com.app.hihlo.model.reel.response.Reel
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.home.adapter.AdapterNotification
import com.app.hihlo.ui.home.bottom_sheet.LikedUsersBottomSheet
import com.app.hihlo.ui.home.view_model.NotificationViewModel
import com.app.hihlo.ui.profile.activity.RechargeCoinsActivity
import com.app.hihlo.ui.profile.view_model.GetProfileViewModel
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.CommonUtils.showCustomDialogWithBinding
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.UnfollowUserDialog
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.google.gson.Gson

class NotificationFragment : BaseFragment<FragmentNotificationBinding>() {
    private val viewModel: NotificationViewModel by viewModels()
    private val profileViewModel: GetProfileViewModel by viewModels()
    lateinit var adapter: AdapterNotification
    var notificationList: MutableList<GetNotificationListResponse.Payload> = mutableListOf()
    private var isLoading = false
    private var currentPage = 1
    private var canLoadMoreNotifications = true
    private var myPosts: Posts? = null
    private var myReels: Posts? = null

    private var isNotificationInitialized = false

    override fun initView(savedInstanceState: Bundle?) {
//        adapter = AdapterNotification(mutableListOf(), ::getSelectedItem, ::onFollowClicked, ::onProfileImageClicked, ::showLikedUsersBottomSheet)
//        binding.notificationRecycler.adapter = adapter
//        currentPage = 1
//        notificationList.clear()
//        hitNotificationListApi(currentPage)

        if (!isNotificationInitialized) {
            adapter = AdapterNotification(
                mutableListOf(),
                ::getSelectedItem,
                ::onFollowClicked,
                ::onProfileImageClicked,
                ::showLikedUsersBottomSheet
            )

            binding.notificationRecycler.adapter = adapter

            currentPage = 1
            notificationList.clear()
            hitNotificationListApi(currentPage)

            isNotificationInitialized = true
        } else {
            binding.notificationRecycler.adapter = adapter
        }

        val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken
        viewModel.hitReadNotificationDataApi(token)
        profileViewModel.hitProfileDataApi(token, "1", "100")

        // ── Pull-to-refresh ───────────────────────────────────────────────
        binding.swipeRefresh.applyCustomSpinner()
        binding.swipeRefresh.setOnRefreshListener {
            currentPage = 1
            notificationList.clear()
            hitNotificationListApi(currentPage)
        }
        // ─────────────────────────────────────────────────────────────────

        setupSwipeToDelete()
        setPagination()
        onClick()
    }

    private fun setupSwipeToDelete() {
        val swipeHandler = object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
            private val deleteBackground = ColorDrawable(Color.parseColor("#FF2D55"))
            private val deleteIcon = ContextCompat.getDrawable(requireContext(), R.drawable.delete_icon)

            override fun getSwipeDirs(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder
            ): Int {
                if (viewHolder is AdapterNotification.ItemViewHolder) {
                    return ItemTouchHelper.LEFT
                }
                return 0
            }

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean = false

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val position = viewHolder.bindingAdapterPosition
                if (position != RecyclerView.NO_POSITION) {
                    val removedList = adapter.removeItemAt(position)
                    if (removedList.isNotEmpty()) {
                        val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken
                        for (payload in removedList) {
                            notificationList.remove(payload)
                            RTVariable.notificationListGlobal.remove(payload)
                            viewModel.hitDeleteNotificationDataApi(token, payload.id.toString())
                        }
                        if (adapter.getRawItemCount() == 0) {
                            binding.noNotificationFoundPlaceholder.isVisible = true
                            binding.deleteButton.isVisible = false
                        }
                    }
                }
            }

            override fun onChildDraw(
                c: Canvas,
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                dX: Float,
                dY: Float,
                actionState: Int,
                isCurrentlyActive: Boolean
            ) {
                val itemView = viewHolder.itemView
                if (dX < 0) {
                    val right = itemView.right
                    val left = (itemView.right + dX).toInt()
                    val top = itemView.top
                    val bottom = itemView.bottom

                    // Draw full red background for delete action
                    deleteBackground.setBounds(left, top, right, bottom)
                    deleteBackground.draw(c)

                    // Draw centered trash can icon in the exposed swipe region
                    deleteIcon?.let { icon ->
                        val iconMargin = (18 * resources.displayMetrics.uiDensity).toInt()
                        val iconSize = (22 * resources.displayMetrics.uiDensity).toInt()
                        val iconTop = top + ((itemView.height - iconSize) / 2)
                        val iconRight = right - iconMargin
                        val iconLeft = iconRight - iconSize
                        if (left < iconLeft) {
                            icon.setBounds(iconLeft, iconTop, iconRight, iconTop + iconSize)
                            icon.draw(c)
                        }
                    }
                }

                super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
            }
        }
        ItemTouchHelper(swipeHandler).attachToRecyclerView(binding.notificationRecycler)
    }

    private fun resolveTargetUserId(payload: GetNotificationListResponse.Payload): String {
        val myUserId = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId?.toString()
        val effectiveSender = payload.getEffectiveSenderId()?.toString()
        if (!effectiveSender.isNullOrBlank() && effectiveSender != myUserId) {
            return effectiveSender
        }

        val cleanKey = adapter.normalizeUserKey(payload.getEffectiveUsername())
        if (!cleanKey.isNullOrBlank()) {
            val fromCache = adapter.getKnownUserId(cleanKey)?.toString()
            if (!fromCache.isNullOrBlank() && fromCache != myUserId) {
                return fromCache
            }
        }

        if (payload.user_id != null && payload.user_id.toString() != myUserId) {
            return payload.user_id.toString()
        }

        return ""
    }

    private suspend fun resolveTargetUserIdAsync(payload: GetNotificationListResponse.Payload): String {
        val myUserId = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId?.toString()
        val direct = resolveTargetUserId(payload)
        if (direct.isNotBlank() && direct != myUserId) return direct

        val username = payload.getEffectiveUsername()
        if (!username.isNullOrBlank()) {
            val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken
            val cleanSearchKey = username.trim().trimStart('@')
            try {
                val res = ApiRepository().getSearchUsersListApi(token, "1", "10", cleanSearchKey)
                if (res.status == 1 && res.payload.users.isNotEmpty()) {
                    val match = res.payload.users.find {
                        it.username?.equals(cleanSearchKey, ignoreCase = true) == true ||
                        it.name?.equals(cleanSearchKey, ignoreCase = true) == true ||
                        adapter.normalizeUserKey(it.username) == adapter.normalizeUserKey(username) ||
                        adapter.normalizeUserKey(it.name) == adapter.normalizeUserKey(username)
                    } ?: res.payload.users.first()

                    val cleanKey = adapter.normalizeUserKey(username)
                    if (cleanKey != null) {
                        adapter.registerResolvedUser(cleanKey, match.id, match.profile_image, match.is_follow)
                    }
                    adapter.normalizeUserKey(match.username)?.let { adapter.registerResolvedUser(it, match.id, match.profile_image, match.is_follow) }
                    adapter.normalizeUserKey(match.name)?.let { adapter.registerResolvedUser(it, match.id, match.profile_image, match.is_follow) }

                    return match.id.toString()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        return ""
    }

    private fun prefetchMissingUserData(token: String, list: List<GetNotificationListResponse.Payload>) {
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            val myUserId = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId?.toString()

            val updatedUserKeys = mutableSetOf<String>()

            var hasUpdates = false
            for (item in list) {
                val username = item.getEffectiveUsername() ?: continue
                val cleanKey = adapter.normalizeUserKey(username) ?: continue
                val hasAvatar = !item.getEffectiveProfileImage().isNullOrBlank() || adapter.getKnownAvatar(item) != null
                val hasId = (item.getEffectiveSenderId()?.toString() ?: "").let { it.isNotBlank() && it != myUserId } || adapter.getKnownUserId(cleanKey) != null

                if (!hasAvatar || !hasId) {
                    val cleanSearchKey = username.trim().trimStart('@')
                    try {
                        val res = ApiRepository().getSearchUsersListApi(token, "1", "10", cleanSearchKey)
                        if (res.status == 1 && res.payload.users.isNotEmpty()) {
                            val match = res.payload.users.find {
                                it.username?.equals(cleanSearchKey, ignoreCase = true) == true ||
                                it.name?.equals(cleanSearchKey, ignoreCase = true) == true ||
                                adapter.normalizeUserKey(it.username) == cleanKey ||
                                adapter.normalizeUserKey(it.name) == cleanKey
                            } ?: res.payload.users.first()

                            val loc = listOfNotNull(match.city?.takeIf { it.isNotBlank() }, match.country?.takeIf { it.isNotBlank() }).joinToString(", ")
                            val isCreator = match.is_creator || match.is_verified

                            adapter.registerResolvedUser(cleanKey, match.id, match.profile_image, match.is_follow, loc, isCreator)
                            adapter.normalizeUserKey(match.username)?.let { adapter.registerResolvedUser(it, match.id, match.profile_image, match.is_follow, loc, isCreator) }
                            adapter.normalizeUserKey(match.name)?.let { adapter.registerResolvedUser(it, match.id, match.profile_image, match.is_follow, loc, isCreator) }

                            updatedUserKeys.add(cleanKey)
                            adapter.normalizeUserKey(match.username)?.let { updatedUserKeys.add(it) }
                            adapter.normalizeUserKey(match.name)?.let { updatedUserKeys.add(it) }

                            item.is_follow = match.is_follow
                            item.is_following = match.is_follow
                            hasUpdates = true
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }
//            if (hasUpdates) {
//                withContext(Dispatchers.Main) {
//                    adapter.rebuildDisplayList()
//                    adapter.notifyDataSetChanged()
//                }
//            }
//            if (hasUpdates) {
//                withContext(Dispatchers.Main) {
//                    adapter.refreshVisibleItems(binding.notificationRecycler)
//                }
//            }
            if (hasUpdates) {
                withContext(Dispatchers.Main) {
                    // NEW: refresh only rows whose user data was updated
                    adapter.refreshItemsForUsers(updatedUserKeys)
                }
            }
        }
    }

    private fun getSelectedItem(data: GetNotificationListResponse.Payload) {
        val nType = (data.notification_type ?: "").uppercase()
        val message = data.message

        val isFollow = nType in listOf("FOLLOW", "FOLLOWING", "FOLLOW_REQUEST") ||
                message.contains("follow", ignoreCase = true)
        val isReel = nType in listOf("REEL_LIKE", "REEL_COMMENT") || message.contains("reel", ignoreCase = true)
        val isPost = !isReel && (nType in listOf("POST_LIKE", "POST_COMMENT", "COMMENT", "COMMENT_REPLY", "LIKE") ||
                message.contains("post", ignoreCase = true) ||
                message.contains("comment", ignoreCase = true) ||
                message.contains("liked", ignoreCase = true) ||
                message.contains("replied", ignoreCase = true))

        val isComment = nType in listOf("COMMENT", "COMMENT_REPLY", "POST_COMMENT", "REEL_COMMENT") ||
                message.contains("comment", ignoreCase = true) ||
                message.contains("replied", ignoreCase = true)

        when {
            isFollow -> {
                navigateToUser(data)
            }

            isReel -> {
                if (myReels != null && myReels!!.data.isNotEmpty()) {
                    val reelsList = myReels!!.data.toReelList()
                    val targetPos = adapter.findMatchingReelIndex(data)

                    findNavController().navigate(
                        R.id.action_notificationFragment_to_profileReelsViewerFragment,
                        Bundle().apply {
                            putParcelable("reels", Payload(pagination = Pagination(), reels = reelsList.toMutableList()))
                            putString("from", "profile")
                            putString("reelPosition", targetPos.toString())
                            if (isComment) {
                                putBoolean("openComment", true)
                            }
                        }
                    )
                } else {
                    navigateToUser(data)
                }
            }

            isPost -> {
                if (myPosts != null && myPosts!!.data.isNotEmpty()) {
                    val targetPos = adapter.findMatchingPostIndex(data)
                    val targetImageIdx = adapter.findMatchingPostImageIndex(data, myPosts?.data?.getOrNull(targetPos))

                    if (isComment) {
                        com.app.hihlo.utils.UserDataManager.postCommentPosition(requireContext(), targetPos)
                        com.app.hihlo.utils.UserDataManager.postCommentIsShow(requireContext(), true)
                    }

                    RTVariable.IS_PROFILE_POST_LIST = true
                    com.app.hihlo.utils.UserDataManager.setUserInnerPostIsResume(requireContext(), false)
                    findNavController().navigate(
                        R.id.action_notificationFragment_to_userPostListFragment,
                        Bundle().apply {
                            putParcelableArray("homePosts", arrayOf())
                            putParcelable("profilePosts", myPosts)
                            putString("from", "profile")
                            putString("position", targetPos.toString())
                            putString("imagePosition", targetImageIdx.toString())
                        }
                    )
                } else {
                    navigateToUser(data)
                }
            }

            nType == "GIFT_RECEIVED" || message.contains("gift", ignoreCase = true) -> {
                startActivity(Intent(requireContext(), RechargeCoinsActivity::class.java))
            }

            else -> {
                navigateToUser(data)
            }
        }
    }

    private fun navigateToUser(data: GetNotificationListResponse.Payload) {
        val myUserId = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId?.toString()
        val cachedId = resolveTargetUserId(data)
        if (cachedId.isNotBlank() && cachedId != myUserId) {
            findNavController().navigate(
                R.id.action_notificationFragment_to_profileFragment,
                Bundle().apply {
                    putString("isMyProfile", "0")
                    putString("userId", cachedId)
                }
            )
            return
        }

        viewLifecycleOwner.lifecycleScope.launch {
            val resolvedId = resolveTargetUserIdAsync(data)
            if (resolvedId.isNotBlank() && resolvedId != myUserId) {
                findNavController().navigate(
                    R.id.action_notificationFragment_to_profileFragment,
                    Bundle().apply {
                        putString("isMyProfile", "0")
                        putString("userId", resolvedId)
                    }
                )
            } else {
                val username = data.getEffectiveUsername()
                if (!username.isNullOrBlank()) {
                    Toast.makeText(requireContext(), atUsername(username), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private var activeLikedUsersBottomSheet: LikedUsersBottomSheet? = null
    private var activeGroupKey: String? = null

    private fun showLikedUsersBottomSheet(
        users: List<GetNotificationListResponse.Payload>,
        title: String,
        groupKey: String? = null
    ) {

        Log.d(
            "NotificationLikesDebug",
            """
    SHOW_BOTTOM_SHEET
    title=$title
    groupKey=$groupKey
    usersCount=${users.size}
    users=${users.map {
                "${it.getEffectiveUsername()}(id=${it.getEffectiveSenderId()}, mediaId=${it.reel_or_post_id})"
            }}
    """.trimIndent()
        )

        val bottomSheet = LikedUsersBottomSheet.newInstance(ArrayList(users), title, groupKey)
        activeLikedUsersBottomSheet = bottomSheet
        activeGroupKey = groupKey
        bottomSheet.setHasMore(canLoadMoreNotifications)
        bottomSheet.avatarResolver = { user ->
            adapter.getKnownAvatar(user)
        }
        bottomSheet.locationResolver = { user ->
            adapter.getKnownLocation(user)
        }
        bottomSheet.isVerifiedResolver = { user ->
            adapter.getKnownIsCreator(user)
        }
        bottomSheet.onUserClick = { user ->
            navigateToUser(user)
        }
        bottomSheet.onFollowClick = { user, action ->
            onFollowClicked(user, action)
        }
        bottomSheet.onLoadMore = {
            if (isLoading && canLoadMoreNotifications) {
                currentPage++
                hitNotificationListApi(currentPage)
            } else {
                bottomSheet.setHasMore(false)
            }
        }
        bottomSheet.onDismissAction = {
            if (activeLikedUsersBottomSheet == bottomSheet) {
                activeLikedUsersBottomSheet = null
                activeGroupKey = null
            }
        }
        bottomSheet.show(childFragmentManager, "LikedUsersBottomSheet")
    }

    private fun List<Data>.toReelList(): List<Reel> {
        return this.map { data ->
            Reel(
                assetType = data.asset_type ?: "",
                assetUrl = data.asset_url ?: "",
                caption = data.caption ?: "",
                commentsCount = data.commentsCount ?: 0,
                isCommentOff = data.isCommentOff,
                isLiked = data.isLiked ?: 0,
                isFollowing = 0,
                createdAt = data.created_at ?: "",
                creator = Creator(
                    name = data.creator_name ?: "",
                    profileImage = data.creator_profile_image?.toString() ?: "",
                    username = data.creator_username ?: "",
                    city = data.userCity ?: "",
                    country = data.userCountry ?: "",
                    user_live_status = data.status?.toString() ?: "1",
                    isStoryUploaded = data.is_story_uploaded ?: 0
                ),
                creatorId = data.creator_id ?: 0,
                id = data.id ?: 0,
                likesCount = data.likesCount ?: 0,
                status = data.status ?: "",
                updatedAt = data.updated_at ?: "",
                lastPlaybackPosition = 0L
            )
        }
    }

    private fun onFollowClicked(payload: GetNotificationListResponse.Payload, action: Int) {
        val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken
        val myUserId = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.userId?.toString()
        val cachedId = resolveTargetUserId(payload)
        if (cachedId.isNotBlank() && cachedId != myUserId) {
            performFollowAction(token, cachedId, payload, action)
            return
        }

        viewLifecycleOwner.lifecycleScope.launch {
            val resolvedId = resolveTargetUserIdAsync(payload)
            if (resolvedId.isNotBlank() && resolvedId != myUserId) {
                performFollowAction(token, resolvedId, payload, action)
            }
        }
    }

    private fun performFollowAction(token: String, targetId: String, payload: GetNotificationListResponse.Payload, action: Int) {
        if (action == 1) {
            viewModel.hitFollowUserDataApi(token, com.app.hihlo.model.follow.request.FollowRequest(following_id = targetId))
        } else {
            val targetName = payload.title?.takeIf { it.isNotBlank() } ?: payload.getEffectiveUsername()
            val targetPic = payload.getEffectiveProfileImage() ?: adapter.getKnownAvatar(payload)
            UnfollowUserDialog.show(requireContext(), targetName, targetPic) {
                viewModel.hitUnfollowUserDataApi(token, com.app.hihlo.model.follow.request.FollowRequest(unfollowId = targetId))
            }
        }
    }

    private fun onProfileImageClicked(payload: GetNotificationListResponse.Payload) {
        navigateToUser(payload)
    }

    private fun setPagination() {
        binding.notificationRecycler.addOnScrollListener(object :
            RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                val layoutManager = recyclerView.layoutManager as? LinearLayoutManager ?: return
                val lastVisible = layoutManager.findLastVisibleItemPosition()
                val totalItems = adapter.itemCount
                if (lastVisible >= totalItems - 4 && isLoading && canLoadMoreNotifications) {
                    isLoading = false
                    currentPage++
                    hitNotificationListApi(currentPage)
                }
            }
        })
    }

    private fun hitNotificationListApi(page: Int) {
        val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken
        Log.d("NotificationPerf", "TOKEN = $token")
        viewModel.hitNotificationListDataApi(token, "100", page.toString())
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setObserver()
    }

    private fun setObserver() {
        profileViewModel.getProfileLiveData().observe(viewLifecycleOwner) {
            if (it.status == Status.SUCCESS && it.data?.status == 1 && it.data.code == 200) {
                myPosts = it.data.payload.posts
                myReels = it.data.payload.reels
                adapter.setMediaData(myPosts, myReels)
            }
        }

        viewModel.getNotificationLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    binding.paginationProgressBar.isVisible = false
                    Log.e("NotificationLive>>", " success: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        if (it.data.code == 200){
                            if (it.data.payload.isNotEmpty() == true) {
                                canLoadMoreNotifications = it.data.payload.size >= 100
                                activeLikedUsersBottomSheet?.setHasMore(canLoadMoreNotifications)
                                binding.noNotificationFoundPlaceholder.isVisible=false
                                isLoading=true

                                val existingKeys = notificationList.map { notif ->
                                    if (notif.id != null && notif.id != 0) "ID_${notif.id}"
                                    else "RAW_${notif.notification_type}_${notif.getEffectiveSenderId()}_${notif.getEffectiveUsername()}_${notif.created_at}"
                                }.toMutableSet()

                                if (currentPage == 1) {
                                    notificationList.clear()
                                    existingKeys.clear()
                                }

                                val uniquePayload = it.data.payload.filter { notif ->
                                    val key = if (notif.id != null && notif.id != 0) "ID_${notif.id}"
                                    else "RAW_${notif.notification_type}_${notif.getEffectiveSenderId()}_${notif.getEffectiveUsername()}_${notif.created_at}"
                                    existingKeys.add(key)
                                }

                                notificationList.addAll(uniquePayload)
                                RTVariable.notificationListGlobal.clear()
                                RTVariable.notificationListGlobal.addAll(notificationList)
                                RTVariable.IS_NOTIFICATION_LOADED = true
                                if (currentPage == 1) {
                                    adapter.updateCompleteNewList(notificationList)
                                } else {
                                    adapter.updateList(uniquePayload)
                                }
                                val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken
                                prefetchMissingUserData(token, it.data.payload)

                                activeLikedUsersBottomSheet?.let { sheet ->
                                    if (sheet.isAdded && !activeGroupKey.isNullOrBlank()) {
                                        val matchingItems = notificationList.filter { notif ->
                                            adapter.getMediaGroupKeyPublic(notif) == activeGroupKey
                                        }
                                        val distinct = adapter.getDistinctUsersPublic(matchingItems)
                                        sheet.appendUsers(distinct)
                                    }
                                    sheet.showLoadingMore(false)
                                }

                                if (canLoadMoreNotifications && adapter.itemCount < 20) {
                                    isLoading = false
                                    currentPage++
                                    hitNotificationListApi(currentPage)
                                }
                            } else{
                                canLoadMoreNotifications = false
                                activeLikedUsersBottomSheet?.setHasMore(false)
                                activeLikedUsersBottomSheet?.showLoadingMore(false)
                                if (currentPage==1) {
                                    binding.notificationRecycler.adapter = AdapterNotification(mutableListOf(), ::getSelectedItem, ::onFollowClicked, ::onProfileImageClicked, ::showLikedUsersBottomSheet)
                                    binding.noNotificationFoundPlaceholder.isVisible=true
                                    binding.deleteButton.isVisible=false
                                }
                            }
                        }else{
                            canLoadMoreNotifications = false
                            activeLikedUsersBottomSheet?.setHasMore(false)
                            activeLikedUsersBottomSheet?.showLoadingMore(false)
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT).show()
                        }
                    }else{
                        canLoadMoreNotifications = false
                        activeLikedUsersBottomSheet?.setHasMore(false)
                        activeLikedUsersBottomSheet?.showLoadingMore(false)
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }
                    ProcessDialog.dismissDialog(true)
                    binding.swipeRefresh.finishRefresh()
                }
                Status.LOADING -> {
//                    if (currentPage == 1 && notificationList.isEmpty() && !binding.swipeRefresh.isRefreshing) {
//                        ProcessDialog.showDialog(requireContext(), true)
//                    }
                    if (currentPage == 1 && notificationList.isEmpty() && !binding.swipeRefresh.isRefreshing) {
                        ProcessDialog.showDialog(requireContext(), true)
                    } else if (currentPage > 1) {
                        binding.paginationProgressBar.isVisible = true
                    }
                }
                Status.ERROR -> {
                    binding.paginationProgressBar.isVisible = false
                    Log.e("TAG", "Login Failed: ${it.message}")
                    canLoadMoreNotifications = false
                    activeLikedUsersBottomSheet?.setHasMore(false)
                    activeLikedUsersBottomSheet?.showLoadingMore(false)
                    ProcessDialog.dismissDialog(true)
                    binding.swipeRefresh.finishRefresh()
                }
            }
        }

        viewModel.getReadNotificationLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "read notification success: ${Gson().toJson(it)}")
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

        viewModel.getDeleteNotificationLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "delete notification success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            if (it.data.message.contains("Notifications deleted") || adapter.getRawItemCount() == 0) {
                                notificationList.clear()
                                RTVariable.notificationListGlobal.clear()
                                RTVariable.IS_NOTIFICATION_LOADED = false
                                adapter.updateCompleteNewList(mutableListOf())
                                binding.noNotificationFoundPlaceholder.isVisible = true
                                binding.deleteButton.isVisible = false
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
                }
                Status.ERROR -> {
                    Log.e("TAG", "Delete Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
            }
        }
    }

    private fun onClick() {
        binding.apply {
            backButton.setOnClickListener {
                findNavController().popBackStack()
            }
            deleteButton.setOnClickListener {
                openDeleteCompleteConfirmationDialog()
            }
        }
    }

    fun openDeleteCompleteConfirmationDialog() {
        showCustomDialogWithBinding(requireContext(), "Do you want to Delete All Notifications?",
            onYes = {
                viewModel.hitDeleteNotificationDataApi("Bearer "+Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken)
            },
            onNo = {
                //dismiss()
            }
        )
    }

    override fun getLayoutId(): Int {
        return R.layout.fragment_notification
    }

    override fun onResume() {
        super.onResume()
        Log.d("NotificationLifecycle", "NotificationFragment onResume")
    }

    override fun onPause() {
        super.onPause()
        Log.d("NotificationLifecycle", "NotificationFragment onPause")
    }

}
*/
