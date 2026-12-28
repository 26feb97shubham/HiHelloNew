package com.app.hihlo.ui.profile.saved

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentSavedBinding
import com.app.hihlo.databinding.LayoutEmptyStateBinding
import com.app.hihlo.model.follow.request.FollowRequest
import com.app.hihlo.model.get_profile.Data
import com.app.hihlo.model.get_reel_comments.response.Payload
import com.app.hihlo.model.home.response.Post
import com.app.hihlo.model.recharge_package.response.RechargePackageListResponse
import com.app.hihlo.model.send_gift.SendGiftRequest
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import CommentPrefs
import com.app.hihlo.ui.profile.feed.ProfileFeedViewModel
import com.app.hihlo.ui.HomeNew.ThoughtComposer
import com.app.hihlo.ui.HomeNew.adapter.PostsAdapter
import com.app.hihlo.ui.HomeNew.toFeedPost
import com.app.hihlo.ui.chat.bottom_sheet.SendCoinsBottomSheetFragment
import com.app.hihlo.ui.common.EmptyState
import com.app.hihlo.ui.home.view_model.UserPostListViewModel
import com.app.hihlo.ui.reels.bottom_sheet.BlockFlagBottomSheet
import com.app.hihlo.ui.reels.bottom_sheet.CommentMediaHeader
import com.app.hihlo.ui.reels.bottom_sheet.CommentReelBottomSheet
import com.app.hihlo.ui.reels.view_model.ReelsViewModel
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.CommentsOff
import com.app.hihlo.utils.CommonUtils.showCustomDialogWithBinding
import com.app.hihlo.utils.DeleteConfirmDialog
import com.app.hihlo.utils.PostOptionsMenu
import com.app.hihlo.utils.PrivateAccount
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.SaveApi
import com.app.hihlo.utils.SavedStore
import com.app.hihlo.utils.RepostedStore
import com.app.hihlo.utils.UnfollowUserDialog
import com.app.hihlo.utils.network_utils.Status
import com.app.hihlo.utils.padForSystemBars
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Saved page (Settings drawer > YOUR CONTENT > Saved), built to Ajay's screenshots (2026-12-17).
 * Header (ringed back, "Saved", count at the right that follows the chip), chips All / Posts /
 * Clips / Thoughts (tap or swipe the pages), and on each page the saved items as full feed
 * cards: the Home card (PostsAdapter) in its Saved look ([PostsAdapter.savedMode]), so video
 * play / mute / progress line, carousels, Read more, like, comment, repost and gift all work
 * exactly as on Home. The profile Saved tab is a different screen and is unchanged.
 *
 * Data (Ajay 2026-12-19): the Saved list comes from the server, fetch-saved-content page by
 * page ([SaveApi]); the copy on this phone ([SavedStore]) shows at once on open so nothing
 * jumps, and the server pages then replace it. Saves made before the API are sent to the
 * server once first. Bookmark / menu unsave = unsave-content, Undo = save-content.
 * Like / comment / repost / gift / delete / follow use the live APIs (posts: like-posts,
 * post comments, toggle-repost POST, gift type post; Clips: like-reels, reel comments,
 * toggle-repost REEL, gift type reel). New numbers are kept on the saved copy too.
 */
class SavedFragment : Fragment() {

    /**
     * Reposts page (Settings > Reposts, Ajay 2026-12-17): this same page with mode "reposts".
     * Same header, chips, swipe and cards; title "Reposts", list = [RepostedStore] (what you
     * reposted from this app; the backend has no "my reposts" list yet), header icon = blue
     * repost (tap = undo repost), reposted icon + count blue. Undo takes the card away.
     */
    private val repostsPage by lazy {
        arguments?.getString("mode").let { it == MODE_REPOSTS || it == MODE_OTHER_REPOSTS }
    }

    /**
     * Someone else's reposts (Ajay 2026-12-18: tile tap on ANY profile's Reposts tab opens this
     * view). List = [profileFeed] (profile-detail/{userId}); read-only: no undo icon
     * in the header and nothing is written to this phone's Saved / Reposts lists.
     */
    private val otherReposts by lazy { arguments?.getString("mode") == MODE_OTHER_REPOSTS }

    /**
     * Post tab of an opened profile (Ajay 2026-12-26): that person's posts and thoughts from
     * [profileFeed], as normal Home cards (no bookmark / repost icon in the header). Clips have
     * their own tab, so here the chips Posts / Clips are Photos / Videos of the posts.
     */
    private val profilePosts by lazy { arguments?.getString("mode") == MODE_PROFILE_POSTS }

    /**
     * Inside the profile Reposts / Saved tab (Ajay 2026-12-17): the same page with no header
     * (back / title / count). Its lists never scroll by themselves; the profile page scroll
     * moves everything and the profile pager takes this page's full height ([contentHeight]).
     */
    private val embedded by lazy { arguments?.getBoolean(ARG_EMBEDDED) == true }
    /** Set when this is a tab of an opened profile (ProfileFeedFragment, Ajay 2026-12-26): no
     *  header, the cards start under the tab pills and the chips lie over them at the bottom. */
    private val profileFeed by lazy { ProfileFeedViewModel.of(this) }
    private var startId: Int? = null
    private var startClip = false

    private enum class Tab(val label: String, val icon: Int, val emptyTitle: Int, val emptySub: Int) {
        ALL("All", R.drawable.ic_saved_grid, R.string.empty_saved_all_title, R.string.empty_saved_all_subtitle),
        POSTS("Posts", R.drawable.ic_cx_photo, R.string.empty_saved_title, R.string.empty_saved_subtitle),
        CLIPS("Clips", R.drawable.ic_saved_clip, R.string.empty_saved_clips_title, R.string.empty_saved_clips_subtitle),
        THOUGHTS("Thoughts", R.drawable.ic_thought_cloud, R.string.empty_saved_thoughts_title, R.string.empty_saved_thoughts_subtitle);
    }

    companion object {
        private const val TAG = "SavedPage"
        const val MODE_REPOSTS = "reposts"
        const val MODE_OTHER_REPOSTS = "otherReposts"
        const val MODE_PROFILE_POSTS = "profilePosts"
        /** Optional: the item to start at (profile Saved / Reposts grid tap). */
        const val ARG_START_ID = "startId"
        const val ARG_START_CLIP = "startClip"
        const val ARG_EMBEDDED = "embedded"

        /** The profile Reposts ([reposts] true) or Saved tab. */
        fun newProfileTab(reposts: Boolean) = SavedFragment().apply {
            arguments = Bundle().apply {
                if (reposts) putString("mode", MODE_REPOSTS)
                putBoolean(ARG_EMBEDDED, true)
            }
        }

        /** [mode] null = my saved items. */
        fun args(mode: String?, startId: Int?, startClip: Boolean) = Bundle().apply {
            if (mode != null) putString("mode", mode)
            if (startId != null) putInt(ARG_START_ID, startId)
            putBoolean(ARG_START_CLIP, startClip)
        }
    }

    private lateinit var binding: FragmentSavedBinding
    private val postViewModel: UserPostListViewModel by viewModels()
    private val reelsViewModel: ReelsViewModel by viewModels()

    /** The saved copies and the feed Posts made from them (same order, shared by every page). */
    private var saved: List<Data> = emptyList()
    private var posts: List<Post> = emptyList()
    private val pageAdapters = arrayOfNulls<PostsAdapter>(Tab.values().size)
    private val pageLists = arrayOfNulls<RecyclerView>(Tab.values().size)
    private val pageEmpty = arrayOfNulls<LayoutEmptyStateBinding>(Tab.values().size)
    private var currentTab = 0

    private var activeHolder: PostsAdapter.PostViewHolder? = null
    private var forcedHolder: PostsAdapter.PostViewHolder? = null

    private var totalAvailableCoins: Int? = null
    private var commentsSheet: CommentReelBottomSheet? = null
    private var commentPost: Post? = null
    private var isCommentPosted = false
    private var isLoadMore = false
    private var commentCache: Payload? = null
    private var deleting: Post? = null

    /** Volume button pressed: sound back on every tab, icons included (Ajay 2026-12-24). */
    private fun unmuteSaved() {
        if (pageAdapters.none { it?.isVideoMuted == true }) return
        pageAdapters.forEach { it?.setFeedMuted(false) }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentSavedBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        com.app.hihlo.utils.VolumeUnmute.whileResumed(viewLifecycleOwner) { unmuteSaved() }
        super.onViewCreated(view, savedInstanceState)
        // Clips in these lists have their icons over the video, as on the Clips tab.
        if (profileListLook) com.app.hihlo.utils.shadow.LightBackdrop(view).follow(viewLifecycleOwner.lifecycle)
        if (embedded) {
            binding.headerRow.visibility = View.GONE
            binding.ivBack.visibility = View.GONE
            (binding.chipsScroll.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.topMargin = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._9sdp)
                binding.chipsScroll.layoutParams = lp
            }
        } else if (profileFeed != null) {
            binding.topBar.visibility = View.GONE
            (binding.pagerHost.layoutParams as ViewGroup.MarginLayoutParams).topMargin = 0
            // No bottom padding: the cards run on behind the phone's own buttons.
        } else {
            binding.root.padForSystemBars()
        }
        binding.ivBack.setOnClickListener { findNavController().popBackStack() }
        if (repostsPage) binding.tvTitle.text = "Reposts"
        setUpTitleIcons()
        if (savedInstanceState == null && arguments?.containsKey(ARG_START_ID) == true) {
            startId = arguments?.getInt(ARG_START_ID)
            startClip = arguments?.getBoolean(ARG_START_CLIP) == true
            // Only the first open starts there; Back + return keeps the page where it was.
            arguments?.remove(ARG_START_ID)
        }

        loadSaved()
        setUpChips()
        if (profileFeed != null) setUpFeedChips()
        binding.pager.offscreenPageLimit = Tab.values().size
        binding.pager.adapter = PagesAdapter()
        binding.pager.setCurrentItem(currentTab, false)
        binding.pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageScrolled(position: Int, positionOffset: Float, positionOffsetPixels: Int) {
                if (profileFeed != null) binding.feedChips.setSelected(position + positionOffset)
            }

            override fun onPageSelected(position: Int) {
                currentTab = position
                // A page that sits at its top shows the title row again.
                pageLists[position]?.let { if (!it.canScrollVertically(-1)) setCollapsed(false) }
                selectChip(position)
                updateCount()
                fitInProfile()
                maybeLoadMore()
                // Only the page on screen may play: stop the one left behind.
                activeHolder?.deactivateForScroll()
                activeHolder = null
                pageLists[position]?.post { updateActiveVideo() }
            }
        })
        selectChip(currentTab)
        updateCount()

        setObservers()
        token()?.let { reelsViewModel.hitCoinDetailsApi(it) }

        if (savedList) SaveApi.addListener(onSaveRolledBack)
        // Saved: fetch-saved-content. My reposts: my-reposts (Ajay 2026-12-20). The copy on
        // this phone shows first, each chip's server list replaces it when it differs.
        if (serverList) startServerLoad()
        if (otherReposts) profileFeed?.let { source ->
            source.changed(ProfileFeedViewModel.TAB_REPOSTS).observe(viewLifecycleOwner) { showMoreReposts(source) }
        }
        if (profilePosts) profileFeed?.let { source ->
            source.changed(ProfileFeedViewModel.TAB_POSTS).observe(viewLifecycleOwner) { showProfilePosts(source) }
        }

        // A comment deleted inside the sheet: the count here goes down too.
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(1000)
                    // Another tab is on screen: this news is for that one.
                    if (profileFeed != null && !isResumed) continue
                    if (RTVariable.COMMENT_DELETED) {
                        val p = commentPost?.takeIf { it.id?.toString() == RTVariable.POST_ID }
                        if (p != null) {
                            RTVariable.COMMENT_DELETED = false
                            p.commentsCount = RTVariable.COMMENT_COUNT
                            remember(p)
                            refreshEverywhere(p)
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        profileFeed?.let { source ->
            RTVariable.bottom_page = 3
            // Something may have been saved / reposted on another tab of this page.
            if (serverList && ::binding.isInitialized && storeChanged()) {
                loadSaved()
                refreshPages()
                startServerLoad()
            }
        }
        // Profile tab: something may have been saved / reposted elsewhere since last time.
        if (embedded && ::binding.isInitialized && storeChanged()) {
            loadSaved()
            refreshPages()
        }
        fitInProfile()
        pageLists[currentTab]?.post { updateActiveVideo() }
    }

    // ── Inside the profile tabs ──────────────────────────────────────────────────────────

    private fun storeIds(items: List<Data>) = items.map { "${it.id}:${it.savedKind}" }

    private fun storeChanged(): Boolean {
        val now = if (otherReposts) profileFeed?.reposts.orEmpty()
            else if (repostsPage) RepostedStore.list(requireContext()) else SavedStore.list(requireContext())
        return storeIds(now) != storeIds(saved)
    }

    private var fitPosted = false

    /** Tells the profile pager to take this page's new height (embedded only, once per frame). */
    private fun fitInProfile() {
        if (!embedded || fitPosted) return
        val root = view ?: return
        fitPosted = true
        root.post {
            fitPosted = false
            (parentFragment as? com.app.hihlo.ui.profile.fragment.ProfileFragment)?.updatePagerHeight()
        }
    }

    /**
     * Height the profile pager gives this tab: chips + the current chip's whole list (all cards,
     * nothing scrolls inside), or room for the empty state.
     */
    fun contentHeight(width: Int): Int {
        if (!::binding.isInitialized || width <= 0) return 0
        val res = resources
        val chips = binding.chipsScroll
        val chipsLp = chips.layoutParams as? ViewGroup.MarginLayoutParams
        val top = (chipsLp?.topMargin ?: 0) + chips.layoutParams.height.coerceAtLeast(0) +
            ((binding.pagerHost.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin ?: 0)
        val minList = (res.displayMetrics.heightPixels * 0.45f).toInt()
        val list = pageLists[currentTab]
        // Read from the cards the list itself laid out (embedded lists lay out EVERY card, see
        // PagesAdapter). Never measure the live list here: that extra pass left cards laid out
        // later as empty grey boxes (Ajay 2026-12-17 screenshots).
        val listH = if (list == null || postsFor(Tab.values()[currentTab]).isEmpty() || list.childCount == 0) minList else {
            val lm = list.layoutManager
            var bottom = 0
            for (i in 0 until list.childCount) {
                val c = list.getChildAt(i)
                val b = (lm?.getDecoratedBottom(c) ?: c.bottom) + ((c.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin ?: 0)
                if (b > bottom) bottom = b
            }
            bottom + list.paddingBottom
        }
        return top + listH
    }

    /** The profile page scrolled: the card most on screen plays (like Home). */
    fun onProfileScrolled() {
        if (embedded) {
            updateActiveVideo()
            maybeLoadMore()
        }
    }

    override fun onPause() {
        profileFeed?.let(::keepPlaces)
        activeHolder?.deactivateForScroll()
        activeHolder = null
        super.onPause()
    }

    override fun onDestroyView() {
        SaveApi.removeListener(onSaveRolledBack)
        feeds.forEach { it.loading = false }
        collapseAnim?.cancel()
        collapseAnim = null
        collapsed = false
        collapseProgress = 0f
        scrollAccum = 0
        activeHolder = null
        forcedHolder = null
        pageAdapters.firstOrNull { it != null }?.releaseSharedPlayer()
        pageAdapters.fill(null)
        pageLists.fill(null)
        pageEmpty.fill(null)
        super.onDestroyView()
    }

    private fun me() = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload
    private fun token(): String? = me()?.authToken?.takeIf { it.isNotBlank() }?.let { "Bearer $it" }

    // ── Data ─────────────────────────────────────────────────────────────────────────────

    private fun loadSaved() {
        saved = if (profilePosts) profileFeed?.postCards().orEmpty()
            else if (otherReposts) profileFeed?.reposts?.toList().orEmpty()
            else if (repostsPage) RepostedStore.list(requireContext()) else SavedStore.list(requireContext())
        postCache.clear()
        posts = saved.map(::feedPost)
    }

    /** Repost tab of someone else's profile: the next page goes under the cards already shown. */
    private fun showMoreReposts(source: ProfileFeedViewModel) {
        val more = source.reposts.size > saved.size
        if (more) {
            saved = source.reposts.toList()
            posts = saved.map(::feedPost)
        }
        showGrown(more)
    }

    /**
     * Post tab: more posts were read, or one was deleted. The list is sorted by time, so
     * new cards can also come in between; the cards on screen stay where they are.
     */
    private fun showProfilePosts(source: ProfileFeedViewModel) {
        val now = source.postCards()
        val changed = storeIds(now) != storeIds(saved)
        if (changed) {
            saved = now
            posts = saved.map(::feedPost)
        }
        showGrown(changed)
    }

    private fun showGrown(changed: Boolean) {
        Tab.values().forEachIndexed { i, tab ->
            val list = postsFor(tab)
            if (changed) pageAdapters[i]?.setPosts(list, emptyList(), emptyList())
            pageEmpty[i]?.root?.isVisible = showEmpty(list)
        }
        updateCount()
        if (changed) pageLists[currentTab]?.postDelayed({ if (view != null) updateActiveVideo() }, 150)
        // A chip with few cards in the pages read so far: read on until it fills the screen.
        binding.root.post { if (view != null) maybeLoadMore() }
    }

    /** Items still being read are not "nothing here" yet. */
    private fun showEmpty(list: List<Post>): Boolean {
        val source = profileFeed
        if (list.isNotEmpty() || source == null) return list.isEmpty()
        return when {
            profilePosts -> source.ended(ProfileFeedViewModel.TAB_POSTS)
            otherReposts -> source.ended(ProfileFeedViewModel.TAB_REPOSTS)
            else -> true
        }
    }

    // Back from another page builds these lists again: same chip, same card, same place.

    private fun placeKey(chip: Int) = "${arguments?.getString("mode")}:$chip"

    private fun keepPlaces(source: ProfileFeedViewModel) {
        pageLists.forEachIndexed { i, list ->
            val lm = list?.layoutManager as? LinearLayoutManager ?: return@forEachIndexed
            val first = lm.findFirstVisibleItemPosition()
            if (first == RecyclerView.NO_POSITION) return@forEachIndexed
            val top = lm.findViewByPosition(first)?.top ?: 0
            source.places[placeKey(i)] = ProfileFeedViewModel.Place(first, top - list.paddingTop)
        }
    }

    /**
     * One card object per item for every tab (All + its own tab), so a like / comment on one
     * tab redraws the same card on the other (PostsAdapter.refreshPost compares objects).
     */
    private val postCache = HashMap<String, Post>()
    private fun feedPost(d: Data): Post = postCache.getOrPut(keyOf(d)) { d.toFeedPost() }

    private fun isClip(p: Post) = p.savedKind == SavedStore.KIND_CLIP

    // ── Server list (fetch-saved-content, Ajay 2026-12-19) ───────────────────────────────

    /** This page shows my saved items (Settings > Saved or the profile Saved tab). */
    private val savedList get() = !repostsPage && !profilePosts

    /** Repost / Saved tab of an opened profile item; the Settings pages keep their own look. */
    private val profileListLook get() = profileFeed != null && !profilePosts

    /** My reposts (Settings > Reposts or the own profile Reposts tab): GET my-reposts. */
    private val myReposts get() = repostsPage && !otherReposts

    /** Chips, pages and totals come from the server (Saved or my reposts). */
    private val serverList get() = savedList || myReposts

    /**
     * One server list per chip (Ajay 2026-12-19): fetch-saved-content?status=All / Posts /
     * Clips / Thoughts, each with its own pages and its own total (the count in the header).
     * The Reposts page does the same with my-reposts?status=... (Ajay 2026-12-20).
     * All also refreshes the copy on this phone; the other chips are read when first opened.
     */
    private class TabFeed {
        val items = mutableListOf<Data>()
        val keys = HashSet<String>()
        var page = 0
        var hasNext = true
        var loading = false
        var total: Int? = null
        fun reset() { items.clear(); keys.clear(); page = 0; hasNext = true; loading = false; total = null }
    }
    private val feeds = Array(Tab.values().size) { TabFeed() }

    /** Unsaved / deleted / blocked on this page: a page already on its way must not bring them back. */
    private val removedHere = HashSet<String>()

    private fun keyOf(d: Data) = "${d.id}:${d.savedKind == SavedStore.KIND_CLIP}"
    private fun keyOf(p: Post) = "${p.id}:${isClip(p)}"

    private fun statusOf(tab: Tab) = when (tab) {
        Tab.ALL -> "All"
        Tab.POSTS -> "Posts"
        Tab.CLIPS -> "Clips"
        Tab.THOUGHTS -> "Thoughts"
    }

    /** A save / unsave call failed and the phone copy was put back: show it again. */
    private val onSaveRolledBack: () -> Unit = {
        if (isAdded && view != null) {
            removedHere.clear()
            loadSaved()
            refreshPages()
        }
    }

    /** Old phone-only saves go to the server once, then page 1 of All (and the open chip). */
    private fun startServerLoad() {
        val ctx = requireContext().applicationContext
        // Every open reads from page 1 again (the page may come back from the back stack).
        feeds.forEach { it.reset() }
        removedHere.clear()
        feeds[Tab.ALL.ordinal].loading = true
        viewLifecycleOwner.lifecycleScope.launch {
            if (savedList) SaveApi.migrateOnce(ctx)
            feeds[Tab.ALL.ordinal].loading = false
            loadNextPage(Tab.ALL)
            val open = Tab.values()[currentTab]
            if (open != Tab.ALL) loadNextPage(open)
            // Every chip shows its number here, not only the open one.
            if (profileFeed != null) Tab.values().forEach { if (feeds[it.ordinal].page == 0) loadNextPage(it) }
        }
    }

    /** Reads the next server page of [tab] and shows it (redraws only when the list changed). */
    private fun loadNextPage(tab: Tab) {
        val f = feeds[tab.ordinal]
        if (!serverList || f.loading || !f.hasNext || view == null) return
        f.loading = true
        val ctx = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val page = if (savedList) SaveApi.fetchPage(ctx, f.page + 1, status = statusOf(tab))
                else RepostedStore.fetchPage(ctx, f.page + 1, status = statusOf(tab))
            if (view == null) return@launch
            f.loading = false
            if (page == null) return@launch // offline / error: keep what is shown, retry on scroll
            val before = postsFor(tab).map(::keyOf)
            f.page++
            f.hasNext = page.hasNext && page.items.isNotEmpty()
            if (page.total != null) f.total = page.total
            page.items.forEach { d -> if (f.keys.add(keyOf(d))) f.items.add(d) }
            if (tab == Tab.ALL) {
                val shown = f.items.filter { keyOf(it) !in removedHere }
                val merged = if (savedList) SavedStore.mergeFromServer(ctx, shown, complete = !f.hasNext)
                    else RepostedStore.mergeFromServer(ctx, shown, complete = !f.hasNext)
                if (storeIds(merged) != storeIds(saved)) {
                    saved = merged
                    loadSavedFrom(merged)
                }
            }
            if (postsFor(tab).map(::keyOf) != before) refreshPages() else updateCount()
            binding.root.post { maybeLoadMore() }
        }
    }

    private fun loadSavedFrom(items: List<Data>) {
        saved = items
        postCache.clear()
        posts = saved.map(::feedPost)
    }

    /**
     * Next page when the last server card of the chip on screen is near the bottom of the
     * screen. A chip not read yet is read now.
     */
    private fun maybeLoadMore() {
        val source = profileFeed
        if (source != null && !serverList) {
            // Only the tab on screen reads on.
            if (!isResumed) return
            val lm = pageLists[currentTab]?.layoutManager as? LinearLayoutManager ?: return
            val tab = Tab.values()[currentTab]
            if (lm.findLastVisibleItemPosition() < postsFor(tab).size - 4) return
            val ctx = requireContext()
            if (otherReposts) source.loadMore(ctx, ProfileFeedViewModel.TAB_REPOSTS)
            else source.loadMore(ctx, ProfileFeedViewModel.TAB_POSTS)
            return
        }
        if (!serverList) return
        val tab = Tab.values()[currentTab]
        val f = feeds[tab.ordinal]
        if (f.loading || !f.hasNext) return
        if (f.page == 0) {
            // All waits for the one-time upload of old phone saves (startServerLoad).
            if (tab != Tab.ALL) loadNextPage(tab)
            return
        }
        val rv = pageLists[currentTab] ?: return
        val list = postsFor(tab)
        val lastServer = list.indexOfLast { keyOf(it) in f.keys }
        if (lastServer < 0) {
            loadNextPage(tab)
            return
        }
        val rect = android.graphics.Rect()
        var lastVisible = -1
        for (i in 0 until rv.childCount) {
            val c = rv.getChildAt(i)
            if (c.getGlobalVisibleRect(rect)) lastVisible = maxOf(lastVisible, rv.getChildAdapterPosition(c))
        }
        if (lastVisible >= lastServer - 2) loadNextPage(tab)
    }

    private fun tabOf(p: Post): Tab = when {
        isClip(p) -> Tab.CLIPS
        ThoughtComposer.isThought(p) -> Tab.THOUGHTS
        // Post tab of a profile: this chip is Videos.
        profilePosts && PostsAdapter.isVideoPost(p) -> Tab.CLIPS
        else -> Tab.POSTS
    }

    private fun postsFor(tab: Tab): List<Post> {
        if (tab == Tab.ALL) return posts
        // Saved / my Reposts: the chip's own server list once read (status filter), else All
        // filtered. The type is checked here too, in case the server ignores the status.
        val f = feeds[tab.ordinal]
        if (serverList && f.page > 0) return f.items.filter { keyOf(it) !in removedHere }.map(::feedPost)
            .filter { tabOf(it) == tab }
        return posts.filter { tabOf(it) == tab }
    }

    /** Keeps the new like / comment / repost numbers on the saved copy (shown next time too). */
    private fun remember(p: Post) {
        val d = saved.firstOrNull { it.id == p.id && (it.savedKind == SavedStore.KIND_CLIP) == isClip(p) } ?: return
        d.isLiked = p.isLiked
        d.isPostLiked = p.isLiked
        d.likesCount = p.likesCount
        d.commentsCount = p.commentsCount
        d.repostsCount = p.repostsCount
        d.isReposted = p.isReposted
        d.isCommentOff = p.isCommentOff
        d.isSaved = p.isSaved
        if (profilePosts || otherReposts) return
        if (repostsPage) RepostedStore.replaceAll(requireContext(), saved)
        else SavedStore.replaceAll(requireContext(), saved)
    }

    /** The same item may be on two pages (All + its own): redraw it on the others. */
    private fun refreshEverywhere(p: Post, except: PostsAdapter? = null) {
        pageAdapters.forEach { a -> if (a != null && a !== except) a.refreshPost(p) }
    }

    // ── Header: count + chips ────────────────────────────────────────────────────────────

    private fun updateCount() {
        profileFeed?.let {
            showChipCounts(it)
            return
        }
        val tab = Tab.values()[currentTab]
        // Saved page: the server's total for this chip (status filter), else what is listed.
        val n = feeds[tab.ordinal].total?.takeIf { serverList }?.coerceAtLeast(0) ?: postsFor(tab).size
        val word = when (tab) {
            Tab.ALL -> if (repostsPage) (if (n == 1) "repost" else "reposts") else "saved"
            Tab.POSTS -> if (n == 1) "post" else "posts"
            Tab.CLIPS -> if (n == 1) "clip" else "clips"
            Tab.THOUGHTS -> if (n == 1) "thought" else "thoughts"
        }
        binding.tvCount.text = "${RTVariable.formatCount(n)} $word"
        binding.tvCount.visibility = View.VISIBLE
    }

    /**
     * Icons before "Saved" / "Reposts" and before the count (Ajay 2026-12-18 shots): filled
     * bookmark / repost arrows, white on the title, grey on the count.
     */
    private fun setUpTitleIcons() {
        val ctx = requireContext()
        val iconRes = if (repostsPage) R.drawable.ic_clip_repost else R.drawable.ic_saved_bookmark_filled
        fun icon(sizeRes: Int, color: Int) = ContextCompat.getDrawable(ctx, iconRes)?.mutate()?.apply {
            val sz = resources.getDimensionPixelSize(sizeRes)
            val w = if (intrinsicHeight > 0) sz * intrinsicWidth / intrinsicHeight else sz
            setBounds(0, 0, w, sz)
            setTint(color)
        }
        binding.tvTitle.setCompoundDrawablesRelative(icon(com.intuit.sdp.R.dimen._14sdp, Color.WHITE), null, null, null)
        binding.tvTitle.compoundDrawablePadding = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._5sdp)
        binding.tvCount.setCompoundDrawablesRelative(icon(com.intuit.sdp.R.dimen._9sdp, Color.parseColor("#B3B2B8")), null, null, null)
        binding.tvCount.compoundDrawablePadding = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._3sdp)
    }

    // ── Chips over an opened profile item (Ajay 2026-12-26) ──────────────────────────────

    /** Height of the phone's own buttons / gesture handle (opened profile item only, else 0). */
    private var phoneButtonsHeight = 0

    /**
     * The page reaches the bottom of the screen (Ajay 2026-12-27): the cards run on behind the
     * phone's own buttons under a light shade; the chips and the end of the list stay above them.
     */
    private fun fitPhoneButtons() {
        val height = androidx.core.view.ViewCompat.getRootWindowInsets(requireActivity().window.decorView)
            ?.getInsetsIgnoringVisibility(androidx.core.view.WindowInsetsCompat.Type.navigationBars())?.bottom ?: return
        val more = height - phoneButtonsHeight
        if (more == 0) return
        phoneButtonsHeight = height
        binding.feedShade.updateLayoutParams { this.height += more }
        binding.feedChips.updateLayoutParams<ViewGroup.MarginLayoutParams> { bottomMargin += more }
        pageLists.forEach { it?.updatePadding(bottom = it.paddingBottom + more) }
        pageEmpty.forEach { it?.root?.updateLayoutParams<ViewGroup.MarginLayoutParams> { bottomMargin += more } }
    }

    private fun setUpFeedChips() {
        phoneButtonsHeight = 0   // fresh views
        fitPhoneButtons()
        // Checked again on a layout: the phone can switch between buttons and gestures.
        binding.root.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            v.post { if (isAdded && view != null) fitPhoneButtons() }
        }
        binding.feedShade.visibility = View.VISIBLE
        binding.feedChips.visibility = View.VISIBLE
        binding.feedChips.setItems(Tab.values().map {
            val photos = profilePosts && it == Tab.POSTS
            val videos = profilePosts && it == Tab.CLIPS
            com.app.hihlo.ui.profile.feed.PillBar.Item(
                if (videos) R.drawable.ic_feed_video else it.icon,
                if (photos) "Photos" else if (videos) "Videos" else it.label,
                if (videos) 8.7f else 8.1f,
                iconWidth = if (it == Tab.THOUGHTS) 1.17f else 1f, iconGap = 3.1f
            )
        }, small = true)
        binding.feedChips.onPillClick = { binding.pager.setCurrentItem(it, true) }
        binding.feedChips.setSelected(currentTab.toFloat())
        // The chips change by a tap only, like the tabs on top (Ajay 2026-12-26 / 28).
        binding.pager.isUserInputEnabled = false
    }

    /** Opened profile item: moves the chips against the swipe, so they stand still on the screen. */
    fun holdFeedChips(shift: Float) {
        if (::binding.isInitialized) binding.feedChips.translationX = shift
    }

    /** The server's number of each chip where it sends one, else how many are here. */
    private fun showChipCounts(source: ProfileFeedViewModel) {
        Tab.values().forEachIndexed { i, tab ->
            val here = postsFor(tab).size
            val n = when {
                serverList -> feeds[i].total?.coerceAtLeast(0) ?: here
                otherReposts -> if (tab == Tab.ALL) source.total(ProfileFeedViewModel.TAB_REPOSTS) else here
                tab == Tab.ALL -> source.total(ProfileFeedViewModel.TAB_POSTS)
                else -> here
            }
            binding.feedChips.setCount(i, RTVariable.formatCount(n))
        }
    }

    // ── Collapsing top bar (Ajay 2026-12-18) ─────────────────────────────────────────────
    // Scroll the list up a little: the title row folds away and the chips move up next to
    // the back button. Scroll down (or reach the top): the title row comes back. One
    // animated value drives every size, so nothing jumps; only on the full Saved / Reposts
    // page (the profile tabs have no header).

    private var collapsed = false
    private var collapseProgress = 0f
    private var collapseAnim: android.animation.ValueAnimator? = null
    private var scrollAccum = 0

    private fun onListScrolled(list: RecyclerView, dy: Int) {
        if (embedded || profileFeed != null || dy == 0) return
        if (!list.canScrollVertically(-1)) {
            scrollAccum = 0
            setCollapsed(false)
            return
        }
        // Count only movement in one direction; a turn starts the count again.
        scrollAccum = if ((dy > 0) == (scrollAccum > 0)) scrollAccum + dy else dy
        val slop = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._6sdp)
        if (scrollAccum > slop) setCollapsed(true)
        else if (scrollAccum < -slop) setCollapsed(false)
    }

    private fun setCollapsed(want: Boolean) {
        if (embedded || want == collapsed || !bindingReady()) return
        collapsed = want
        collapseAnim?.cancel()
        collapseAnim = android.animation.ValueAnimator.ofFloat(collapseProgress, if (want) 1f else 0f).apply {
            duration = 200L
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { applyCollapse(it.animatedValue as Float) }
            start()
        }
    }

    private fun bindingReady(): Boolean = this::binding.isInitialized && view != null

    /** [p] 0 = title row shown, 1 = folded (back button + chips in one row). */
    private fun applyCollapse(p: Float) {
        if (!bindingReady()) return
        collapseProgress = p
        fun sdp(res: Int) = resources.getDimensionPixelSize(res).toFloat()
        val rowH = sdp(com.intuit.sdp.R.dimen._25sdp)
        val rowTop = sdp(com.intuit.sdp.R.dimen._8sdp)
        // Title row height + its top gap fold to 0; title and count fade out first.
        (binding.headerRow.layoutParams as ViewGroup.MarginLayoutParams).let { lp ->
            lp.height = (rowH * (1f - p)).toInt()
            lp.topMargin = (rowTop * (1f - p)).toInt()
            binding.headerRow.layoutParams = lp
        }
        val fade = (1f - p * 1.6f).coerceIn(0f, 1f)
        binding.tvTitle.alpha = fade
        binding.tvCount.alpha = fade
        // Chips: 7sdp under the title row -> centred on the back button (8 + 12.5 - 11.5 = 9sdp),
        // and their row starts after the back button (11 + 25 + 6 = 42sdp; the row keeps its
        // own 11sdp padding).
        (binding.chipsScroll.layoutParams as ViewGroup.MarginLayoutParams).let { lp ->
            lp.topMargin = (sdp(com.intuit.sdp.R.dimen._7sdp) + (sdp(com.intuit.sdp.R.dimen._9sdp) - sdp(com.intuit.sdp.R.dimen._7sdp)) * p).toInt()
            lp.marginStart = (sdp(com.intuit.sdp.R.dimen._31sdp) * p).toInt()
            binding.chipsScroll.layoutParams = lp
        }
    }

    private fun chips(): List<TextView> = listOf(binding.chipAll, binding.chipPosts, binding.chipClips, binding.chipThoughts)

    private fun setUpChips() {
        val size = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._9sdp)
        chips().forEachIndexed { i, chip ->
            val tab = Tab.values()[i]
            val icon = ContextCompat.getDrawable(requireContext(), tab.icon)?.mutate()
            // The cloud is wider than tall (24 x 20.5).
            icon?.setBounds(0, 0, if (tab == Tab.THOUGHTS) size * 12 / 10 else size, size)
            chip.setCompoundDrawablesRelative(icon, null, null, null)
            chip.compoundDrawableTintList = ColorStateList.valueOf(Color.WHITE)
            chip.setOnClickListener { binding.pager.setCurrentItem(i, true) }
        }
    }

    private fun selectChip(position: Int) {
        chips().forEachIndexed { i, chip ->
            chip.setBackgroundResource(if (i == position) R.drawable.bg_saved_chip_selected else R.drawable.bg_saved_chip)
        }
    }

    // ── Pages ────────────────────────────────────────────────────────────────────────────

    private inner class PagesAdapter : RecyclerView.Adapter<PagesAdapter.PageHolder>() {
        inner class PageHolder(val root: FrameLayout, val list: RecyclerView, val empty: LayoutEmptyStateBinding) :
            RecyclerView.ViewHolder(root)

        override fun getItemCount() = Tab.values().size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder {
            val ctx = parent.context
            val root = FrameLayout(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
            // Cards full screen width, like the opened profile post list (Ajay 2026-12-17 videos;
            // was 11sdp each side).
            val side = 0
            val list = object : RecyclerView(ctx) {
                // Cards laid out again (new list, caption opened, media sized): the profile pager
                // takes the new height after the list's own layout pass.
                override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
                    super.onLayout(changed, l, t, r, b)
                    if (embedded) fitInProfile()
                }
            }.apply {
                layoutManager = if (embedded) object : LinearLayoutManager(ctx) {
                    // The page scrolls, not this list. But RecyclerView measures a wrap_content
                    // card AT_MOST the list height when the list can't scroll: cards got cut to
                    // the list's height and showed as empty grey boxes (Ajay 2026-12-17). While a
                    // card is measured the list says it scrolls, so every card gets its full
                    // height exactly like Settings > Saved.
                    private var measuringCard = false
                    override fun canScrollVertically(): Boolean = measuringCard
                    override fun measureChildWithMargins(child: View, widthUsed: Int, heightUsed: Int) {
                        measuringCard = true
                        try {
                            super.measureChildWithMargins(child, widthUsed, heightUsed)
                        } finally {
                            measuringCard = false
                        }
                    }
                    // Inside the profile the list never scrolls: lay out every card in the
                    // list's normal layout pass (also the ones below its current height), so the
                    // whole height is known and every card is drawn once the pager grows.
                    override fun calculateExtraLayoutSpace(state: RecyclerView.State, extraLayoutSpace: IntArray) {
                        extraLayoutSpace[0] = 0
                        extraLayoutSpace[1] = 50_000_000
                    }
                } else LinearLayoutManager(ctx)
                if (embedded) isNestedScrollingEnabled = false
                itemAnimator = null
                overScrollMode = View.OVER_SCROLL_NEVER
                clipToPadding = false
                // Opened profile item: the first card starts under the tab pills, the last one
                // ends above the chips; in between the cards pass behind both.
                val inFeed = profileFeed != null
                // Repost and Saved start a little lower (measured on Ajay's screenshots, 2026-12-27).
                val top = if (!inFeed) 0 else com.app.hihlo.ui.profile.feed.ProfileFeedFragment.headerHeight(resources) +
                    if (profileListLook) resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._4sdp) else 0
                setPadding(
                    side, top,
                    side, if (inFeed) resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._50sdp) + phoneButtonsHeight
                    else resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._12sdp)
                )
            }
            root.addView(list, FrameLayout.LayoutParams(-1, -1))
            val empty = LayoutEmptyStateBinding.inflate(LayoutInflater.from(ctx), root, false)
            root.addView(empty.root, FrameLayout.LayoutParams(-1, -2, android.view.Gravity.CENTER).apply {
                bottomMargin = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._47sdp) + phoneButtonsHeight
            })
            return PageHolder(root, list, empty)
        }

        override fun onBindViewHolder(holder: PageHolder, position: Int) {
            val tab = Tab.values()[position]
            val adapter = PostsAdapter(
                actionListener = object : PostsAdapter.PostActionListener {
                    override fun onPostAction(post: Post, action: PostsAdapter.PostClickAction, position: Int, view: View) {
                        onAction(tab, post, action, view)
                    }
                },
                onPostClick = null
            )
            adapter.savedMode = !profilePosts
            adapter.repostsMode = repostsPage
            adapter.repostIconIsMark = otherReposts
            adapter.profileListLook = profileListLook
            adapter.savedFullSize = true
            // Card = screen width minus the list's side padding (known before the first draw: no jump).
            val screenW = PostsAdapter.cardMediaWidth(requireContext())
            adapter.savedCardWidthPx = screenW - holder.list.paddingLeft - holder.list.paddingRight
            adapter.headerStartInsetPx = 0
            adapter.onVideoFocusRequest = { h ->
                forcedHolder = h
                updateActiveVideo()
            }
            holder.list.adapter = adapter
            holder.list.clearOnScrollListeners()
            holder.list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    if (position == currentTab) {
                        updateActiveVideo()
                        onListScrolled(recyclerView, dy)
                        maybeLoadMore()
                    }
                }
            })
            pageAdapters[position] = adapter
            pageLists[position] = holder.list
            pageEmpty[position] = holder.empty
            if (repostsPage) {
                val (title, sub) = when (tab) {
                    Tab.ALL -> R.string.empty_reposts_title to R.string.empty_reposts_all_subtitle
                    Tab.POSTS -> R.string.empty_reposts_posts_title to R.string.empty_reposts_subtitle
                    Tab.CLIPS -> R.string.empty_reposts_clips_title to R.string.empty_reposts_clips_subtitle
                    Tab.THOUGHTS -> R.string.empty_reposts_thoughts_title to R.string.empty_reposts_thoughts_subtitle
                }
                EmptyState.bind(holder.empty, if (tab == Tab.ALL) R.drawable.ic_empty_reposts else tab.icon, title,
                    if (otherReposts) null else sub)
            } else if (profilePosts) {
                val (title, sub) = when (tab) {
                    Tab.POSTS -> R.string.empty_photos_title to R.string.empty_posts_subtitle
                    Tab.CLIPS -> R.string.empty_videos_title to R.string.empty_posts_subtitle
                    Tab.THOUGHTS -> R.string.empty_thoughts_title to R.string.empty_posts_subtitle
                    else -> R.string.empty_posts_title to R.string.empty_posts_subtitle
                }
                val icon = when (tab) {
                    Tab.CLIPS -> R.drawable.ic_feed_video
                    Tab.THOUGHTS -> tab.icon
                    else -> R.drawable.ic_empty_posts
                }
                EmptyState.bind(holder.empty, icon, title, sub.takeIf { profileFeed?.isMine == true })
            } else {
                EmptyState.bind(holder.empty, if (tab == Tab.ALL) R.drawable.ic_empty_saved else tab.icon, tab.emptyTitle, tab.emptySub)
            }
            val list = postsFor(tab)
            holder.empty.root.isVisible = showEmpty(list)
            adapter.setPosts(list, emptyList(), emptyList())
            if (embedded) {
                adapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
                    override fun onChanged() = fitInProfile()
                    override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = fitInProfile()
                    override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = fitInProfile()
                })
            }
            // Opened from a profile grid tile: start at that item (All tab), no visible jump.
            if (tab == Tab.ALL && startId != null) {
                val at = list.indexOfFirst { it.id == startId && isClip(it) == startClip }
                startId = null
                if (at > 0) startAt(holder.list, adapter, at)
            } else profileFeed?.places?.get(placeKey(position))?.let { place ->
                if (place.position in list.indices) startAt(holder.list, adapter, place.position, place.offset)
            }
            if (position == currentTab) holder.list.post { updateActiveVideo() }
        }
    }

    /**
     * Puts item [at] at the top. The feed adapter fills its list a moment later (list differ),
     * so this waits for the rows to be there, then jumps before they are drawn.
     */
    private fun startAt(list: RecyclerView, adapter: PostsAdapter, at: Int, offset: Int = 0) {
        val lm = list.layoutManager as LinearLayoutManager
        if (adapter.itemCount > at) {
            lm.scrollToPositionWithOffset(at, offset)
            return
        }
        adapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
            private fun check() {
                if (adapter.itemCount > at) {
                    adapter.unregisterAdapterDataObserver(this)
                    lm.scrollToPositionWithOffset(at, offset)
                }
            }
            override fun onChanged() = check()
            override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = check()
        })
    }

    /** Re-reads every page after an item left or came back. */
    private fun refreshPages() {
        Tab.values().forEachIndexed { i, tab ->
            val list = postsFor(tab)
            pageAdapters[i]?.setPosts(list, emptyList(), emptyList())
            pageEmpty[i]?.root?.isVisible = showEmpty(list)
        }
        updateCount()
        fitInProfile()
        activeHolder?.deactivateForScroll()
        activeHolder = null
        pageLists[currentTab]?.postDelayed({ updateActiveVideo() }, 150)
    }

    /** Home's autoplay rule on the page on screen: the video more than half visible plays. */
    private fun updateActiveVideo() {
        if (!isResumed) {
            activeHolder?.pauseVideo()
            return
        }
        val rv = pageLists[currentTab] ?: return
        val rvRect = android.graphics.Rect()
        if (!rv.getGlobalVisibleRect(rvRect)) return
        val mediaRect = android.graphics.Rect()
        fun visibleFraction(h: PostsAdapter.PostViewHolder): Float {
            val media = h.mediaView
            if (!h.itemView.isAttachedToWindow || !media.isShown || media.height <= 0) return 0f
            if (!media.getGlobalVisibleRect(mediaRect)) return 0f
            if (!mediaRect.intersect(rvRect)) return 0f
            return mediaRect.height().toFloat() / media.height
        }
        val holders = ArrayList<PostsAdapter.PostViewHolder>()
        for (i in 0 until rv.childCount) {
            (rv.getChildViewHolder(rv.getChildAt(i)) as? PostsAdapter.PostViewHolder)?.let { holders.add(it) }
        }
        val current = activeHolder
        val forced = forcedHolder
        forcedHolder = null
        var best: PostsAdapter.PostViewHolder? = null
        if (forced != null && forced in holders && forced.hasVideoInFocus()) {
            best = forced
        } else if (current != null && current in holders && current.hasVideoInFocus() && visibleFraction(current) >= 0.5f) {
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
        activeHolder = best
    }

    // ── Actions ──────────────────────────────────────────────────────────────────────────

    private fun onAction(tab: Tab, post: Post, action: PostsAdapter.PostClickAction, view: View) {
        val from = pageAdapters[tab.ordinal]
        when (action) {
            PostsAdapter.PostClickAction.LIKE, PostsAdapter.PostClickAction.UNLIKE -> {
                // The card already shows the new heart + count; send it and copy it everywhere.
                val token = token() ?: return
                val id = post.id?.toString() ?: return
                viewLifecycleOwner.lifecycleScope.launch {
                    try {
                        if (isClip(post)) ApiRepository().likeReelApi(token, id)
                        else ApiRepository().likePostApi(token, id, null, null)
                    } catch (e: Exception) {
                        Log.e(TAG, "like failed: ${e.message}")
                    }
                }
                remember(post)
                refreshEverywhere(post, except = from)
            }
            PostsAdapter.PostClickAction.COMMENT -> openComments(post)
            PostsAdapter.PostClickAction.GIFT -> openGiftSheet(post)
            PostsAdapter.PostClickAction.SHARE -> share(post)
            PostsAdapter.PostClickAction.UNSAVE -> unsave(post)
            PostsAdapter.PostClickAction.OPTIONS_MENU -> openMenu(post, view)
            PostsAdapter.PostClickAction.POST_PROFILE, PostsAdapter.PostClickAction.POST_PROFILE_NAME -> openProfile(post)
            PostsAdapter.PostClickAction.POST_FOLLOW -> follow(post, true)
            PostsAdapter.PostClickAction.POST_UNFOLLOW -> follow(post, false)
            PostsAdapter.PostClickAction.TOWARDS_STORY -> openStory(post, view)
            PostsAdapter.PostClickAction.REPOST_CHANGED -> onRepostChanged(post, from)
            else -> Unit
        }
    }

    /**
     * DP tap when the creator has a story up: the same story player as Home / opened posts
     * (PlayStatusActivity, grows from the DP). Story list = the one Home already loaded; if this
     * creator's story isn't in it (expired since saving), the profile opens instead.
     */
    private fun openStory(post: Post, view: View) {
        val stories = RTVariable.statusListGlobal.drop(1)
        if (stories.none { it.user_id == post.user_id }) {
            openProfile(post)
            return
        }
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        val intent = Intent(requireContext(), com.app.hihlo.ui.HomeNew.activity.PlayStatusActivity::class.java)
        intent.putExtra("story_list", com.google.gson.Gson().toJson(stories))
        intent.putExtra("is_play_single", true)
        intent.putExtra("user_id", post.user_id.toString())
        intent.putExtra("start_x", location[0] + view.width / 2)
        intent.putExtra("start_y", location[1] + view.height / 2)
        intent.putExtra("start_width", view.width)
        intent.putExtra("start_height", view.height)
        startActivity(intent)
        requireActivity().overridePendingTransition(0, 0)
    }

    /**
     * Repost / undo from a card. Saved page: keep the numbers. Reposts page: an undo takes the
     * card away once the spin has played (the list copy is already gone, RepostSheet); a
     * failed undo (rolled back) brings it back from the list.
     */
    private fun onRepostChanged(post: Post, from: PostsAdapter?) {
        if (!myReposts) {
            remember(post)
            refreshEverywhere(post, except = from)
            return
        }
        // Undo: out of every chip's server list and the totals; a failed undo (back to
        // reposted) puts it back.
        val key = keyOf(post)
        val item = saved.firstOrNull { keyOf(it) == key }
            ?: feeds.firstNotNullOfOrNull { f -> f.items.firstOrNull { keyOf(it) == key } }
        if (post.isReposted == 1) {
            if (removedHere.remove(key)) item?.let { changeTotals(it, +1) }
        } else if (removedHere.add(key)) {
            item?.let { changeTotals(it, -1) }
        }
        pageLists[currentTab]?.postDelayed({
            if (!isAdded || view == null) return@postDelayed
            loadSaved()
            refreshPages()
        }, if (post.isReposted == 1) 0L else 450L)
    }

    /** Real saved state (the Reposts page menu shows Save / Remove from saved). */
    private fun isSavedHere(post: Post): Boolean =
        if (savedList) true
        else SavedStore.resolve(requireContext(), post.id, isClip(post), post.isSaved)

    /** Menu Save: Saved page = unsave (Undo); Reposts page = save / unsave in SavedStore. */
    private fun onMenuSave(post: Post) {
        if (savedList) {
            unsave(post)
            return
        }
        val act = activity ?: return
        val nowSaved = if (isClip(post)) {
            val item = with(SavedStore) { post.toProfileItem() }.also { it.savedKind = SavedStore.KIND_CLIP }
            if (SavedStore.resolve(act, post.id, true, post.isSaved)) { SavedStore.remove(act, post.id, true, fallback = item); false }
            else { SavedStore.restore(act, item, 0); true }
        } else SavedStore.toggle(act, post)
        post.isSaved = if (nowSaved) 1 else 0
        if (profilePosts) remember(post)
        PostOptionsMenu.snackbar(act, if (nowSaved) "Saved" else "Removed from saved")
    }

    /** Bookmark tap: out of saved at once, Undo puts it back in the same place. */
    private fun unsave(post: Post) {
        val ctx = requireContext()
        val key = keyOf(post)
        val index = posts.indexOfFirst { keyOf(it) == key }
        // The item may be only in a chip's own list (its All page not read yet).
        val item = saved.getOrNull(index)
            ?: feeds.firstNotNullOfOrNull { f -> f.items.firstOrNull { keyOf(it) == key } }
            ?: return
        removedHere.add(key)
        changeTotals(item, -1)
        SavedStore.remove(ctx, post.id, isClip(post), fallback = item)
        if (index >= 0) {
            saved = saved.toMutableList().apply { removeAt(index) }
            posts = posts.toMutableList().apply { removeAt(index) }
        }
        refreshPages()
        activity?.let { act ->
            PostOptionsMenu.snackbar(act, "Removed from saved", onUndo = {
                if (!isAdded) return@snackbar
                removedHere.remove(key)
                changeTotals(item, +1)
                SavedStore.restore(act, item, index.coerceAtLeast(0))
                if (index >= 0) {
                    saved = saved.toMutableList().apply { add(index.coerceIn(0, size), item) }
                    posts = posts.toMutableList().apply { add(index.coerceIn(0, size), post) }
                }
                refreshPages()
            })
        }
    }

    /** Header totals of All and the item's own chip go down / up with an unsave / undo. */
    private fun changeTotals(item: Data, by: Int) {
        val tab = tabOf(feedPost(item))
        for (t in listOf(Tab.ALL, tab)) feeds[t.ordinal].total = feeds[t.ordinal].total?.plus(by)?.coerceAtLeast(0)
    }

    private fun openProfile(post: Post) {
        val uid = post.user_id?.toString() ?: return
        val mine = uid == me()?.userId?.toString()
        try {
            findNavController().navigate(
                R.id.profileFragment,
                Bundle().apply {
                    putString("isMyProfile", if (mine) "1" else "0")
                    putString("userId", uid)
                }
            )
        } catch (e: Exception) {
            Log.e(TAG, "open profile failed", e)
        }
    }

    private fun follow(post: Post, follow: Boolean) {
        val uid = post.user_id?.toString() ?: return
        val run = {
            viewLifecycleOwner.lifecycleScope.launch {
                val token = token() ?: return@launch
                try {
                    val res = if (follow) RetrofitBuilder.apiService.followUser(token, FollowRequest(following_id = uid))
                        else RetrofitBuilder.apiService.unfollowUser(token, FollowRequest(unfollowId = uid))
                    if (follow && PrivateAccount.isRequested(res)) {
                        context?.let { PrivateAccount.toastRequestSent(it) }
                    } else if (res.status == 1) {
                        if (profilePosts) RTVariable.USER_IS_FOLLOWING = follow
                        (posts + postCache.values).filter { it.user_id?.toString() == uid }.forEach { p ->
                            p.is_follow = if (follow) 1 else 0
                            refreshEverywhere(p)
                        }
                        commentsSheet?.takeIf { it.isAdded }?.showFollowing(follow)
                    } else {
                        context?.let { Toast.makeText(it, res.message ?: "Failed", Toast.LENGTH_SHORT).show() }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "follow failed: ${e.message}")
                }
            }
        }
        if (follow) run() else UnfollowUserDialog.show(
            requireContext(), post.creatorDetail?.username ?: post.creatorDetail?.name, post.creatorDetail?.profile_image
        ) { run() }
    }

    // ── Comments (the one shared comment sheet, plain like Home) ────────────────────────

    private fun openComments(post: Post) {
        val token = token() ?: return
        val id = post.id?.toString() ?: return
        commentPost = post
        RTVariable.POST_ID = id
        RTVariable.COMMENT_FROM = false
        isCommentPosted = false
        isLoadMore = false
        if (isClip(post)) reelsViewModel.hitGetReelCommentsApi(token, id, "1", "10")
        else postViewModel.hitGetReelCommentsApi(token, id, "1", "10")
    }

    private fun showCommentsSheet(payload: Payload) {
        if (!isAdded) return
        val existing = childFragmentManager.findFragmentByTag("RoundedBottomSheet")
        if (existing is CommentReelBottomSheet && existing.isAdded) {
            existing.updateComments(payload)
            return
        }
        val post = commentPost ?: return
        val clip = isClip(post)
        val kind = if (clip) CommentsOff.KIND_REEL else CommentsOff.KIND_POST
        val sheet = CommentReelBottomSheet().apply {
            arguments = Bundle().apply {
                putParcelable("comments", payload)
                putParcelableArrayList("stories", ArrayList())
                putBoolean("comments_off", CommentsOff.isOff(context, kind, post.id, post.isCommentOff))
                putString("comments_off_owner", post.creatorDetail?.name?.takeIf { it.isNotBlank() } ?: post.creatorDetail?.username)
                putString("comments_off_kind", if (clip) "clip" else "post")
                putBoolean("is_post", true)
                CommentMediaHeader.putPost(this@SavedFragment.requireContext(), this, post, null, withMedia = false)
                // My saved list never says whom I follow (see toFeedPost).
                if (!profileListLook && !profilePosts && post.is_follow != 1) putBoolean("follow_unknown", true)
            }
            onFollowAction = { follow(post, arguments?.getInt("is_following") != 1) }
            onGiftAction = { this@SavedFragment.openGiftSheet(post) }
            onCommentAction = { request ->
                isCommentPosted = true
                val id = post.id.toString()
                token()?.let { if (clip) reelsViewModel.hitPostCommentApi(it, request, id) else postViewModel.hitPostCommentApi(it, request, id) }
            }
            onReplyAction = { request ->
                isCommentPosted = true
                val id = post.id.toString()
                token()?.let { if (clip) reelsViewModel.hitReplyToCommentsApi(it, request, id) else postViewModel.hitReplyToCommentsApi(it, request, id) }
            }
            onLoadMore = { page, limit ->
                isLoadMore = true
                val id = post.id.toString()
                token()?.let {
                    if (clip) reelsViewModel.hitGetReelCommentsApi(it, id, page.toString(), limit.toString())
                    else postViewModel.hitGetReelCommentsApi(it, id, page.toString(), limit.toString())
                }
            }
        }
        commentsSheet = sheet
        sheet.show(childFragmentManager, "RoundedBottomSheet")
    }

    private fun onCommentsLoaded(newPayload: Payload) {
        val ctx = context ?: return
        val id = commentPost?.id ?: return
        when {
            isCommentPosted -> {
                isCommentPosted = false
                commentCache = newPayload
                CommentPrefs.savePayload(ctx, id, newPayload)
                commentsSheet?.takeIf { it.isAdded }?.updateComments(newPayload)
            }
            isLoadMore -> {
                isLoadMore = false
                val old = commentCache ?: CommentPrefs.getPayload(ctx, id)
                if (old != null) {
                    val (merged, newOnly) = CommentPrefs.mergeComments(old.comments, newPayload.comments)
                    val updated = old.copy(comments = merged)
                    commentCache = updated
                    CommentPrefs.savePayload(ctx, id, updated)
                    if (newOnly.isNotEmpty()) commentsSheet?.takeIf { it.isAdded }?.appendComments(newOnly)
                } else {
                    commentCache = newPayload
                    CommentPrefs.savePayload(ctx, id, newPayload)
                }
            }
            else -> {
                commentCache = newPayload
                CommentPrefs.clear(ctx)
                CommentPrefs.savePayload(ctx, id, newPayload)
                showCommentsSheet(newPayload)
            }
        }
    }

    private fun onCommentPosted() {
        isCommentPosted = true
        val post = commentPost ?: return
        post.commentsCount = (post.commentsCount ?: 0) + 1
        remember(post)
        refreshEverywhere(post)
        reloadComments()
    }

    private fun reloadComments() {
        val post = commentPost ?: return
        val id = post.id?.toString() ?: return
        token()?.let {
            if (isClip(post)) reelsViewModel.hitGetReelCommentsApi(it, id, "1", "10")
            else postViewModel.hitGetReelCommentsApi(it, id, "1", "10")
        }
    }

    // ── Gift ─────────────────────────────────────────────────────────────────────────────

    private fun openGiftSheet(post: Post) {
        val name = post.creatorDetail?.name?.takeIf { it.isNotBlank() } ?: post.creatorDetail?.username.orEmpty()
        val sheet = SendCoinsBottomSheetFragment(totalAvailableCoins).apply {
            // The lists do not always send the tick: people seen in the feed are known by id.
            val tick = post.creatorDetail?.is_creator == 1 ||
                com.app.hihlo.ui.repost.KnownPeople.isVerified(requireContext(), post.user_id)
            setCreator(name, post.creatorDetail?.profile_image, tick,
                post.creatorDetail?.city, post.creatorDetail?.country)
        }
        sheet.onCoinsSelected = { pack ->
            confirmGift(pack, post, name)
            sheet.dismiss()
        }
        sheet.show(requireActivity().supportFragmentManager, "")
    }

    private fun confirmGift(pack: RechargePackageListResponse.Payload, post: Post, name: String) {
        val recipient = post.user_id?.toString() ?: return
        val id = post.id?.toString() ?: return
        val clip = isClip(post)
        showCustomDialogWithBinding(
            requireContext(), "Do you want to send ${pack.coins} coins to $name",
            onYes = {
                token()?.let {
                    reelsViewModel.hitSendGiftApi(
                        it,
                        if (clip) SendGiftRequest(
                            coins = pack.coins.toString(), recipientId = recipient, recipient_id = recipient,
                            type = "reel", reelId = id, reel_id = id
                        ) else SendGiftRequest(
                            coins = pack.coins.toString(), recipientId = recipient, recipient_id = recipient,
                            type = "post", postId = id, post_id = id
                        )
                    )
                }
            },
            onNo = {}
        )
    }

    // ── Three-line menu ──────────────────────────────────────────────────────────────────

    private fun openMenu(post: Post, anchor: View) {
        activeHolder?.pauseVideo()
        val ctx = requireContext()
        val mine = post.user_id != null && post.user_id == me()?.userId
        val kind = if (isClip(post)) CommentsOff.KIND_REEL else CommentsOff.KIND_POST
        val resume = { if (isAdded) updateActiveVideo() }
        if (mine) {
            val off = CommentsOff.isOff(ctx, kind, post.id, post.isCommentOff)
            PostOptionsMenu.showOwn(
                anchor,
                onEdit = { resume() },
                onPin = { resume() },
                onSave = { onMenuSave(post); resume() },
                isSaved = isSavedHere(post),
                onShare = { share(post) },
                onTurnOffComments = {
                    resume()
                    activity?.let { act ->
                        CommentsOff.toggleFromMenu(act, kind, post.id, off) { now ->
                            post.isCommentOff = if (now) 1 else 0
                            remember(post)
                            refreshEverywhere(post)
                        }
                    }
                },
                commentsOff = off,
                onDelete = { confirmDelete(post) },
                onClosed = { resume() }
            )
            return
        }
        val uid = post.user_id?.toString().orEmpty()
        val who = (post.creatorDetail?.name?.takeIf { it.isNotBlank() } ?: post.creatorDetail?.username)
            ?.trim().orEmpty().ifEmpty { "this account" }
        PostOptionsMenu.show(
            anchor,
            PostOptionsMenu.Actions(
                onSave = { onMenuSave(post); resume() },
                isSaved = isSavedHere(post),
                onShare = { share(post) },
                onCopyLink = { copyLink(post); resume() },
                onInterested = {
                    resume()
                    activity?.let { PostOptionsMenu.snackbar(it, "We'll suggest more posts like this for 30 days.", onUndo = {}) }
                },
                onNotInterested = {
                    // Post tab of an opened profile: the card goes away, Undo brings it back.
                    val hidden = if (!profilePosts) emptyList() else {
                        activeHolder?.deactivateForScroll()
                        activeHolder = null
                        pageAdapters.mapNotNull { a -> a?.hidePost(post)?.let { a to it } }
                    }
                    binding.root.post { resume() }
                    activity?.let {
                        PostOptionsMenu.snackbar(it, "We'll suggest fewer posts like this.", onUndo = {
                            if (view != null) hidden.forEach { (adapter, where) -> adapter.restorePost(post, where) }
                        })
                    }
                },
                isFollowing = post.is_follow == 1,
                onFollowToggle = { follow(post, post.is_follow != 1); resume() },
                onBlock = {
                    DeleteConfirmDialog.show(
                        ctx, title = "Block $who?",
                        message = "They won't be able to find your profile, posts or story. They won't be notified that you blocked them.",
                        yesText = "Block", iconRes = R.drawable.ic_confirm_block_white,
                        onDismissWithoutDelete = { resume() }
                    ) { openBlockFlagSheet("block", uid) }
                },
                onReport = {
                    DeleteConfirmDialog.show(
                        ctx, title = "Report $who?",
                        message = "Your report is anonymous. Next, choose why you are reporting this account.",
                        yesText = "Report", iconRes = R.drawable.ic_confirm_report_white,
                        onDismissWithoutDelete = { resume() }
                    ) { openBlockFlagSheet("flag", uid) }
                },
                onClosed = { resume() }
            )
        )
    }

    private fun mediaLink(post: Post): String? {
        val raw = post.media?.firstOrNull()?.original_url ?: post.asset_url ?: return null
        return if (raw.startsWith("http")) raw else "https://$raw"
    }

    /** Share: the media link, or the text of a Thought. */
    private fun share(post: Post) {
        val text = if (ThoughtComposer.isThought(post)) post.caption.orEmpty() else mediaLink(post).orEmpty()
        if (text.isBlank()) return
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(send, "Share"))
    }

    private fun copyLink(post: Post) {
        val url = mediaLink(post) ?: return
        val cm = requireContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("Link", url))
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
            activity?.let { PostOptionsMenu.snackbar(it, "Link copied") }
        }
    }

    private fun openBlockFlagSheet(screen: String, userId: String) {
        val sheet = BlockFlagBottomSheet()
        sheet.arguments = Bundle().apply {
            putString("screen", screen)
            putString("userId", userId)
        }
        sheet.onBlockSuccessful = onBlock@{
            sheet.dismiss()
            if (profilePosts) {
                // Everything on this page is theirs.
                if (screen == "block") findNavController().popBackStack()
                return@onBlock
            }
            // Their items leave the Saved page too.
            val gone = posts.filter { it.user_id?.toString() == userId }
            if (otherReposts) profileFeed?.reposts?.removeAll { it.user_id?.toString() == userId || it.creator_id?.toString() == userId }
            else if (repostsPage) {
                val theirs = saved.filter { (it.user_id ?: it.creator_id)?.toString() == userId } +
                    feeds.flatMap { f -> f.items.filter { (it.user_id ?: it.creator_id)?.toString() == userId } }
                theirs.forEach { d -> if (removedHere.add(keyOf(d))) changeTotals(d, -1) }
                gone.forEach { p -> RepostedStore.remove(requireContext(), p.id, isClip(p)) }
            }
            else {
                // Saved page: every item of theirs (All and each chip's own list) is unsaved on
                // the server too, with no putting it back if that call fails.
                val theirs = saved.filter { (it.user_id ?: it.creator_id)?.toString() == userId } +
                    feeds.flatMap { f -> f.items.filter { (it.user_id ?: it.creator_id)?.toString() == userId } }
                theirs.forEach { d ->
                    if (removedHere.add(keyOf(d))) {
                        SavedStore.remove(requireContext(), d.id, d.savedKind == SavedStore.KIND_CLIP, rollback = false, fallback = d)
                        changeTotals(d, -1)
                    }
                }
            }
            loadSaved()
            refreshPages()
        }
        sheet.show(requireActivity().supportFragmentManager, if (screen == "block") "BlockBottomSheet" else "FlagBottomSheet")
    }

    private fun confirmDelete(post: Post) {
        val what = when {
            isClip(post) -> "clip"
            ThoughtComposer.isThought(post) -> "thought"
            else -> "post"
        }
        DeleteConfirmDialog.show(
            requireContext(),
            title = "Delete $what?",
            message = "This $what will be permanently deleted.\nYou can't undo this.",
        ) {
            val token = token() ?: return@show
            deleting = post
            if (isClip(post)) reelsViewModel.hitDeleteReelDataApi(token, post.id.toString())
            else postViewModel.hitDeletePostDataApi(token = token, postId = post.id.toString())
        }
    }

    private fun onDeleted() {
        val post = deleting ?: return
        deleting = null
        // The item itself is gone: only this phone's copy is cleared (no unsave call).
        SavedStore.remove(requireContext(), post.id, isClip(post), server = false)
        RepostedStore.remove(requireContext(), post.id, isClip(post))
        val key = keyOf(post)
        if (serverList && removedHere.add(key)) {
            (saved.firstOrNull { keyOf(it) == key }
                ?: feeds.firstNotNullOfOrNull { f -> f.items.firstOrNull { keyOf(it) == key } })
                ?.let { changeTotals(it, -1) }
        }
        // Post tab: leaves the shared lists, which redraws this page (showProfilePosts).
        profileFeed?.takeIf { it.isMine }?.remove(post.id, isClip(post))
        val i = posts.indexOfFirst { keyOf(it) == keyOf(post) }
        if (i >= 0) {
            saved = saved.toMutableList().apply { removeAt(i) }
            posts = posts.toMutableList().apply { removeAt(i) }
        }
        refreshPages()
    }

    // ── Observers ────────────────────────────────────────────────────────────────────────

    private fun setObservers() {
        postViewModel.getReelCommentsLiveData().observe(viewLifecycleOwner) {
            if (it.status == Status.SUCCESS && it.data?.code == 200 && commentPost?.let { p -> !isClip(p) } == true) {
                it.data.payload?.let { p -> onCommentsLoaded(p) }
            }
        }
        reelsViewModel.getReelCommentsLiveData().observe(viewLifecycleOwner) {
            if (it.status == Status.SUCCESS && it.data?.code == 200 && commentPost?.let { p -> isClip(p) } == true) {
                it.data.payload?.let { p -> onCommentsLoaded(p) }
            }
        }
        postViewModel.getPostCommentLiveData().observe(viewLifecycleOwner) {
            if (it.status == Status.SUCCESS && it.data?.status == 1 && it.data.code == 200) onCommentPosted()
        }
        reelsViewModel.getPostCommentLiveData().observe(viewLifecycleOwner) {
            if (it.status == Status.SUCCESS && it.data?.status == 1 && it.data.code == 200) onCommentPosted()
        }
        postViewModel.getReplyToCommentLiveData().observe(viewLifecycleOwner) {
            if (it.status == Status.SUCCESS && it.data?.status == 1 && it.data.code == 200) { isCommentPosted = true; reloadComments() }
        }
        reelsViewModel.getReplyToCommentLiveData().observe(viewLifecycleOwner) {
            if (it.status == Status.SUCCESS && it.data?.status == 1 && it.data.code == 200) { isCommentPosted = true; reloadComments() }
        }
        postViewModel.getDeletePostLiveData().observe(viewLifecycleOwner) {
            if (it.status == Status.SUCCESS && it.data?.status == 1 && it.data.code == 200) onDeleted()
        }
        reelsViewModel.getDeleteReelLiveData().observe(viewLifecycleOwner) {
            if (it.status == Status.SUCCESS && it.data?.status == 1 && it.data.code == 200) onDeleted()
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

    /** A saved copy shown as a Home feed card. */
    private fun Data.toFeedPost(): Post {
        val owner = user_id ?: creator_id
        // Saved page shows the bookmark, never a Follow pill; the menu row follows / unfollows.
        val mine = owner != null && owner == me()?.userId
        // An opened profile's Repost and Saved tabs do show it: 0 = not following, null = not told.
        if (profileListLook) {
            return toFeedPost(owner, if (mine) 1 else is_follow, liveStatus = creator_live_status.orEmpty())
        }
        return toFeedPost(owner, if (mine || (profilePosts && RTVariable.USER_IS_FOLLOWING)) 1 else 0, liveStatus = "")
    }
}
