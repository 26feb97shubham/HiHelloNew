package com.app.hihlo.ui.profile.thoughts

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentMyThoughtsBinding
import com.app.hihlo.model.get_profile.Data
import com.app.hihlo.model.get_reel_comments.response.Payload
import com.app.hihlo.model.home.response.CreatorDetail
import com.app.hihlo.model.home.response.Post
import com.app.hihlo.model.recharge_package.response.RechargePackageListResponse
import com.app.hihlo.model.send_gift.SendGiftRequest
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import CommentPrefs
import com.app.hihlo.ui.chat.bottom_sheet.SendCoinsBottomSheetFragment
import com.app.hihlo.ui.common.EmptyState
import com.app.hihlo.ui.home.view_model.UserPostListViewModel
import com.app.hihlo.ui.profile.adapter.AdapterProfileMedia
import com.app.hihlo.ui.reels.bottom_sheet.CommentMediaHeader
import com.app.hihlo.ui.reels.bottom_sheet.CommentReelBottomSheet
import com.app.hihlo.ui.reels.view_model.ReelsViewModel
import com.app.hihlo.ui.repost.RepostSheet
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.CommentsOff
import com.app.hihlo.utils.CommonUtils.showCustomDialogWithBinding
import com.app.hihlo.utils.DeleteConfirmDialog
import com.app.hihlo.utils.PostOptionsMenu
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.SavedStore
import com.app.hihlo.utils.TimeUtils
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status
import com.app.hihlo.utils.padForSystemBars
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * My Thoughts page (Settings drawer > YOUR CONTENT > Thoughts), built to Ajay's screenshot
 * (2026-12-17): ringed back button, "My Thoughts", "N thoughts", then one navy card per Thought.
 *
 * Data: the server has no "my thoughts" endpoint, so the page reads every page of GET profile
 * (the same call as my profile) and keeps the Thought posts (AdapterProfileMedia.isThought),
 * newest first. The count is the number of Thoughts found that way. Nothing is made up: a
 * count the server doesn't send (repost count) shows 0, or 1 after my own repost on this phone.
 *
 * Every action uses what the rest of the app already uses:
 * - Like: like-posts (same toggle as Home), heart + count change at once.
 * - Comment: the one shared CommentReelBottomSheet (plain sheet, like Home Thoughts).
 * - Repost: RepostSheet popup + spin, toggle-repost (targetType POST), rolled back on failure.
 * - Gift: the gift sheet (SendCoinsBottomSheetFragment) + send-gift + Coins Sent popup.
 * - Three dots: the own-post menu (PostOptionsMenu.showOwn); Delete removes the card.
 * - Read more: the inline chevron after 5 lines opens the whole text in the card.
 */
class MyThoughtsFragment : Fragment() {

    companion object {
        private const val TAG = "MyThoughts"
        /** Safety stop for paging the profile. */
        private const val MAX_PAGES = 30
        private const val PAGE_SIZE = 30
    }

    private lateinit var binding: FragmentMyThoughtsBinding
    private val postViewModel: UserPostListViewModel by viewModels()
    private val reelsViewModel: ReelsViewModel by viewModels()
    private lateinit var adapter: MyThoughtsAdapter
    private var loaded = false

    private var totalAvailableCoins: Int? = null
    private var commentsSheet: CommentReelBottomSheet? = null
    private var commentItem: Data? = null
    private var commentPostId = ""
    private var isCommentPosted = false
    private var isLoadMore = false
    private var deletingId: Int? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentMyThoughtsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // Header below the status bar, list above the nav bar (shared helper, PR 162).
        binding.root.padForSystemBars()
        binding.ivBack.setOnClickListener { findNavController().popBackStack() }

        EmptyState.bind(binding.emptyState, R.drawable.ic_thought_cloud, R.string.empty_thoughts_title, R.string.empty_thoughts_subtitle)
        // The cloud is wider than tall (24 x 20.5).
        val iconW = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._26sdp)
        EmptyState.size(
            binding.emptyState,
            resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._49sdp),
            iconW, iconW * 205 / 240
        )

        adapter = MyThoughtsAdapter { item, action, position, v -> onAction(item, action, position, v) }
        binding.rvThoughts.layoutManager = LinearLayoutManager(requireContext())
        binding.rvThoughts.itemAnimator = null
        binding.rvThoughts.adapter = adapter

        setObservers()
        token()?.let { reelsViewModel.hitCoinDetailsApi(it) }
        if (loaded) render() else loadThoughts()

        // A comment deleted inside the sheet: its count here goes down too.
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(1000)
                    if (RTVariable.COMMENT_DELETED) {
                        val item = adapter.items.firstOrNull { it.id?.toString() == RTVariable.POST_ID }
                        if (item != null) {
                            RTVariable.COMMENT_DELETED = false
                            item.commentsCount = RTVariable.COMMENT_COUNT
                            adapter.refresh(item)
                        }
                    }
                }
            }
        }
    }

    private fun me() = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload
    private fun token(): String? = me()?.authToken?.takeIf { it.isNotBlank() }?.let { "Bearer $it" }

    // ── Loading ──────────────────────────────────────────────────────────────────────────

    /** Every page of my profile posts (until the server says that was the last page). */
    private fun loadThoughts() {
        val token = token() ?: return
        ProcessDialog.showDialog(requireContext(), true)
        viewLifecycleOwner.lifecycleScope.launch {
            val rows = LinkedHashMap<Int, Data>()
            var page = 1
            try {
                while (page <= MAX_PAGES) {
                    val res = ApiRepository().getProfileApi(token, page.toString(), PAGE_SIZE.toString())
                    if (res.status != 1) break
                    val posts = res.payload.posts
                    val before = rows.size
                    posts.data.forEach { d -> d.id?.let { rows.getOrPut(it) { d } } }
                    val total = posts.pagination.total_pages ?: 1
                    if (rows.size == before || page >= total || posts.data.isEmpty()) break
                    page++
                }
            } catch (e: Exception) {
                Log.e(TAG, "profile page $page failed: ${e.message}")
            }
            ProcessDialog.dismissDialog(true)
            if (!isAdded) return@launch
            val thoughts = rows.values
                .filter { AdapterProfileMedia.isThought(it) }
                .sortedByDescending { TimeUtils.parseDate(it.created_at)?.time ?: 0L }
            Log.d(TAG, "thoughts ${thoughts.size} of ${rows.size} posts, pages read: $page")
            adapter.submit(thoughts)
            loaded = true
            render()
        }
    }

    /** Count line + empty state, after the list is known (both keep their space: no jump). */
    private fun render() {
        val n = adapter.itemCount
        binding.tvCount.text = if (n == 1) "1 thought" else "${RTVariable.formatCount(n)} thoughts"
        binding.tvCount.visibility = if (loaded) View.VISIBLE else View.INVISIBLE
        binding.emptyState.root.isVisible = loaded && n == 0
    }

    // ── Actions ──────────────────────────────────────────────────────────────────────────

    private fun onAction(item: Data, action: MyThoughtsAdapter.Action, position: Int, view: View) {
        when (action) {
            MyThoughtsAdapter.Action.LIKE -> toggleLike(item)
            MyThoughtsAdapter.Action.COMMENT -> openComments(item)
            MyThoughtsAdapter.Action.REPOST -> repost(item, view)
            MyThoughtsAdapter.Action.GIFT -> openGiftSheet(item)
            MyThoughtsAdapter.Action.MENU -> openMenu(item, view)
            // Double tap likes only, never unlikes (Home Thought rule).
            MyThoughtsAdapter.Action.DOUBLE_TAP_LIKE ->
                if ((item.isLiked ?: item.isPostLiked) != 1) toggleLike(item)
        }
    }

    /** Same like-posts toggle as Home: heart and count change at once. */
    private fun toggleLike(item: Data) {
        val token = token() ?: return
        val liked = (item.isLiked ?: item.isPostLiked) == 1
        val now = if (liked) 0 else 1
        item.isLiked = now
        item.isPostLiked = now
        item.likesCount = ((item.likesCount ?: 0) + if (now == 1) 1 else -1).coerceAtLeast(0)
        adapter.refresh(item)
        postViewModel.hitLikeReelApi(token, item.id.toString())
    }

    private fun repost(item: Data, view: View) {
        val id = item.id ?: return
        val icon = view.findViewById<android.widget.ImageView>(R.id.ivRepost)
        val me = me()
        RepostSheet.show(
            requireContext(),
            RepostSheet.Target(
                kind = RepostSheet.KIND_POST,
                id = id,
                creatorName = item.creator_name?.takeIf { it.isNotBlank() } ?: item.creator_username ?: me?.name,
                creatorImage = item.creator_profile_image ?: me?.profileImage,
                creatorLocation = listOfNotNull(
                    item.userCity?.trim()?.takeIf { it.isNotEmpty() && it != "null" },
                    item.userCountry?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
                ).joinToString(", "),
                mediaUrl = null,
                caption = item.caption,
                isThought = true,
                alreadyReposted = item.isReposted == 1
            ),
            icon = icon,
            onServer = { res ->
                // Failure: back to the state before the tap. Success: the server's count if sent.
                val now = res.reposted ?: (item.isReposted == 1)
                val was = item.isReposted == 1
                item.isReposted = if (now) 1 else 0
                when {
                    res.ok && res.count != null -> item.repostsCount = res.count
                    was != now -> item.repostsCount = ((item.repostsCount ?: 0) + if (now) 1 else -1).coerceAtLeast(0)
                }
                if (isAdded) adapter.refresh(item)
            },
            // Reposts page copy (Settings > Reposts): this Thought with its creator filled in.
            snapshot = {
                item.copy(
                    creator_name = item.creator_name ?: me?.name,
                    creator_username = item.creator_username ?: me?.username,
                    creator_profile_image = item.creator_profile_image ?: me?.profileImage,
                    user_id = item.user_id ?: me?.userId,
                    creator_id = item.creator_id ?: me?.userId
                )
            }
        ) { reposted ->
            val was = item.isReposted == 1
            item.isReposted = if (reposted) 1 else 0
            if (was != reposted) {
                item.repostsCount = ((item.repostsCount ?: 0) + if (reposted) 1 else -1).coerceAtLeast(0)
            }
            // Only the number: the icon is drawn by the repost spin.
            val holder = binding.rvThoughts.findContainingViewHolder(view) as? MyThoughtsAdapter.Holder
            holder?.b?.tvReposts?.text = RTVariable.formatCount(item.repostsCount ?: 0)
        }
    }

    // ── Comments (the one shared comment sheet) ─────────────────────────────────────────

    private fun openComments(item: Data) {
        val token = token() ?: return
        commentItem = item
        commentPostId = item.id.toString()
        RTVariable.POST_ID = commentPostId
        RTVariable.COMMENT_FROM = false
        isCommentPosted = false
        isLoadMore = false
        postViewModel.hitGetReelCommentsApi(token, commentPostId, "1", "10")
    }

    private fun showCommentsSheet(payload: Payload) {
        if (!isAdded) return
        val existing = childFragmentManager.findFragmentByTag("RoundedBottomSheet")
        if (existing is CommentReelBottomSheet && existing.isAdded) {
            existing.updateComments(payload)
            return
        }
        val item = commentItem ?: return
        val post = item.toPost()
        val sheet = CommentReelBottomSheet().apply {
            arguments = Bundle().apply {
                putParcelable("comments", payload)
                putParcelableArrayList("stories", ArrayList())
                putBoolean("comments_off", CommentsOff.isOff(context, CommentsOff.KIND_POST, item.id, item.isCommentOff))
                putString("comments_off_owner", post.creatorDetail?.name?.takeIf { it.isNotBlank() } ?: post.creatorDetail?.username)
                putString("comments_off_kind", "post")
                putBoolean("is_post", true)
                CommentMediaHeader.putPost(this@MyThoughtsFragment.requireContext(), this, post, null, withMedia = false)
            }
            onGiftAction = { this@MyThoughtsFragment.openGiftSheet(item) }
            onCommentAction = { request ->
                isCommentPosted = true
                token()?.let { postViewModel.hitPostCommentApi(it, request, commentPostId) }
            }
            onReplyAction = { request ->
                isCommentPosted = true
                token()?.let { postViewModel.hitReplyToCommentsApi(it, request, commentPostId) }
            }
            onLoadMore = { page, limit ->
                isLoadMore = true
                token()?.let { postViewModel.hitGetReelCommentsApi(it, commentPostId, page.toString(), limit.toString()) }
            }
        }
        commentsSheet = sheet
        sheet.show(childFragmentManager, "RoundedBottomSheet")
    }

    // ── Gift ─────────────────────────────────────────────────────────────────────────────

    private fun openGiftSheet(item: Data) {
        val me = me()
        val name = item.creator_name?.takeIf { it.isNotBlank() } ?: item.creator_username ?: me?.name.orEmpty()
        val image = item.creator_profile_image ?: me?.profileImage
        val sheet = SendCoinsBottomSheetFragment(totalAvailableCoins).apply {
            setCreator(name, image, false, null, null)
        }
        sheet.onCoinsSelected = { pack ->
            confirmGift(pack, item, name)
            sheet.dismiss()
        }
        sheet.show(requireActivity().supportFragmentManager, "")
    }

    private fun confirmGift(pack: RechargePackageListResponse.Payload, item: Data, name: String) {
        val recipient = (item.user_id ?: item.creator_id ?: me()?.userId)?.toString() ?: return
        val postId = item.id?.toString() ?: return
        showCustomDialogWithBinding(
            requireContext(), "Do you want to send ${pack.coins} coins to $name",
            onYes = {
                token()?.let {
                    reelsViewModel.hitSendGiftApi(
                        it,
                        SendGiftRequest(
                            coins = pack.coins.toString(),
                            recipientId = recipient,
                            recipient_id = recipient,
                            type = "post",
                            postId = postId,
                            post_id = postId
                        )
                    )
                }
            },
            onNo = {}
        )
    }

    // ── Three dots: own post menu ───────────────────────────────────────────────────────

    private fun openMenu(item: Data, anchor: View) {
        val post = item.toPost()
        val ctx = requireContext()
        val off = CommentsOff.isOff(ctx, CommentsOff.KIND_POST, item.id, item.isCommentOff)
        PostOptionsMenu.showOwn(
            anchor,
            onSave = {
                activity?.let { act ->
                    val now = SavedStore.toggle(act, post)
                    PostOptionsMenu.snackbar(act, if (now) "Saved" else "Removed from saved",
                        onUndo = { SavedStore.toggle(act, post) })
                }
            },
            isSaved = SavedStore.resolve(ctx, item.id, false, item.isSaved),
            onShare = { shareText(item.caption.orEmpty()) },
            onTurnOffComments = {
                activity?.let { act ->
                    CommentsOff.toggleFromMenu(act, CommentsOff.KIND_POST, item.id, off) { now ->
                        item.isCommentOff = if (now) 1 else 0
                    }
                }
            },
            commentsOff = off,
            onDelete = { confirmDelete(item) }
        )
    }

    /** A Thought has no media: share its text. */
    private fun shareText(text: String) {
        if (text.isBlank()) return
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(send, "Share thought"))
    }

    private fun confirmDelete(item: Data) {
        DeleteConfirmDialog.show(
            requireContext(),
            title = "Delete thought?",
            message = "This thought will be permanently deleted.\nYou can't undo this.",
        ) {
            val token = token() ?: return@show
            deletingId = item.id
            postViewModel.hitDeletePostDataApi(token = token, postId = item.id.toString())
        }
    }

    // ── Observers ────────────────────────────────────────────────────────────────────────

    private fun setObservers() {
        postViewModel.getLikeReelLiveData().observe(viewLifecycleOwner) {
            if (it.status == Status.ERROR) Log.e(TAG, "like failed: ${it.message}")
        }

        postViewModel.getReelCommentsLiveData().observe(viewLifecycleOwner) {
            if (it.status != Status.SUCCESS || it.data?.code != 200) return@observe
            val newPayload = it.data.payload ?: return@observe
            val id = commentPostId.toIntOrNull() ?: return@observe
            val ctx = context ?: return@observe
            when {
                isCommentPosted -> {
                    isCommentPosted = false
                    postViewModel.commentPayloadCache = newPayload
                    CommentPrefs.savePayload(ctx, id, newPayload)
                    commentsSheet?.takeIf { s -> s.isAdded }?.updateComments(newPayload)
                }
                isLoadMore -> {
                    isLoadMore = false
                    val old = postViewModel.commentPayloadCache ?: CommentPrefs.getPayload(ctx, id)
                    if (old != null) {
                        val (merged, newOnly) = CommentPrefs.mergeComments(old.comments, newPayload.comments)
                        val updated = old.copy(comments = merged)
                        postViewModel.commentPayloadCache = updated
                        CommentPrefs.savePayload(ctx, id, updated)
                        if (newOnly.isNotEmpty()) commentsSheet?.takeIf { s -> s.isAdded }?.appendComments(newOnly)
                    } else {
                        postViewModel.commentPayloadCache = newPayload
                        CommentPrefs.savePayload(ctx, id, newPayload)
                    }
                }
                else -> {
                    postViewModel.commentPayloadCache = newPayload
                    CommentPrefs.clear(ctx)
                    CommentPrefs.savePayload(ctx, id, newPayload)
                    showCommentsSheet(newPayload)
                }
            }
        }

        postViewModel.getPostCommentLiveData().observe(viewLifecycleOwner) {
            if (it.status != Status.SUCCESS) return@observe
            if (it.data?.status == 1 && it.data.code == 200) {
                isCommentPosted = true
                commentItem?.let { item ->
                    item.commentsCount = (item.commentsCount ?: 0) + 1
                    adapter.refresh(item)
                }
                token()?.let { t -> postViewModel.hitGetReelCommentsApi(t, commentPostId, "1", "10") }
            }
            ProcessDialog.dismissDialog(true)
        }

        postViewModel.getReplyToCommentLiveData().observe(viewLifecycleOwner) {
            if (it.status != Status.SUCCESS) return@observe
            if (it.data?.status == 1 && it.data.code == 200) {
                isCommentPosted = true
                token()?.let { t -> postViewModel.hitGetReelCommentsApi(t, commentPostId, "1", "10") }
            }
        }

        postViewModel.getDeletePostLiveData().observe(viewLifecycleOwner) {
            if (it.status != Status.SUCCESS) return@observe
            if (it.data?.status == 1 && it.data.code == 200) {
                adapter.remove(deletingId)
                deletingId = null
                render()
            }
        }

        reelsViewModel.getCoinDetailsLiveData().observe(viewLifecycleOwner) {
            if (it.status == Status.SUCCESS && it.data?.status == 1) totalAvailableCoins = it.data.payload.coins
        }

        reelsViewModel.getSendGiftLiveData().observe(viewLifecycleOwner) {
            if (it.status != Status.SUCCESS) return@observe
            if (it.data?.status == 1) {
                com.app.hihlo.utils.CoinsSentPopup.showAfterGift(
                    requireContext(), it.data.payload?.gift?.coins, it.data.payload?.gift?.recipientName
                )
                token()?.let { t -> reelsViewModel.hitCoinDetailsApi(t) }
            } else {
                // The server's own reason (e.g. not enough coins), same as every other gift screen.
                Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** The shared comment sheet / menus take a feed Post. */
    private fun Data.toPost(): Post {
        val me = me()
        val creator = CreatorDetail(
            interest_id = 0,
            interest_name = "",
            user_live_status = "",
            profile_image = creator_profile_image ?: me?.profileImage ?: "",
            name = creator_name ?: me?.name ?: "",
            city = userCity ?: "",
            country = userCountry ?: "",
            gender_id = 0,
            gender_name = "",
            interest_image = "",
            is_creator = 0,
            isStoryUploaded = is_story_uploaded,
            myStory = null,
            username = creator_username ?: me?.username ?: ""
        )
        return Post(
            asset_url = asset_url,
            asset_type = asset_type,
            isLiked = isLiked ?: isPostLiked,
            is_follow = 1,
            likesCount = likesCount,
            commentsCount = commentsCount,
            isCommentOff = isCommentOff,
            caption = caption,
            created_at = created_at,
            id = id,
            user_id = user_id ?: creator_id,
            creatorDetail = creator,
            repostsCount = repostsCount,
            isReposted = isReposted,
            isSaved = isSaved
        )
    }
}
