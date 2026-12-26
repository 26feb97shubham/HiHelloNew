package com.app.hihlo.ui.profile.feed

import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.fragment.app.Fragment
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.app.hihlo.model.get_profile.Data
import com.app.hihlo.model.get_profile.Payload2
import com.app.hihlo.model.get_profile.Posts
import com.app.hihlo.model.reel.response.Creator
import com.app.hihlo.model.reel.response.Reel
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.CoverPhotoCache
import com.app.hihlo.utils.CoverPost
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.RepostedStore
import com.app.hihlo.utils.SavedStore
import kotlinx.coroutines.launch

/**
 * One person's Posts, Clips and Reposts for the opened page ([ProfileFeedFragment]). Starts with
 * what the profile grids had loaded and reads the next pages from the same profile API: the
 * first ones right away (the chips show how many there are), the rest while the user scrolls.
 * Also keeps the tab and the place in each list, so Back from another page returns to the same
 * spot. My own saved items come from SavedFragment.
 */
class ProfileFeedViewModel : ViewModel() {

    /** What the profile page hands over; [reposts] null = that grid has not loaded yet. */
    class Seed(val posts: List<Data>, val clips: List<Data>, val reposts: List<Data>?)

    companion object {
        const val TAB_POSTS = 0
        const val TAB_CLIPS = 1
        const val TAB_REPOSTS = 2
        /** Own profile only: nobody else's saved items can be seen. */
        const val TAB_SAVED = 3
        private const val TAG = "ProfileFeed"
        private const val LIMIT = 14
        /** Pages read in one go while they only bring items already shown. */
        private const val MAX_PAGES_AT_ONCE = 4
        /** Pages read on open without scrolling, so that the numbers on the chips are right. */
        private const val PAGES_AHEAD = 10

        /** Set in the arguments of a page shown inside [ProfileFeedFragment]. */
        const val ARG_IN_FEED = "inProfileFeed"

        /** Lists for the page about to open (too big for navigation arguments). */
        var pendingSeed: Seed? = null

        /** The shared lists when [page] is one of the tabs, else null. */
        fun of(page: Fragment): ProfileFeedViewModel? =
            if (page.arguments?.getBoolean(ARG_IN_FEED) != true) null
            else ViewModelProvider(page.requireParentFragment())[ProfileFeedViewModel::class.java]
    }

    private class Cursor {
        /** Last page read here; 0 = none yet. */
        var page = 0
        var loading = false
        var ended = false
        /** How many there are on the server; null = not told yet. */
        var total: Int? = null
    }
    private val cursors = Array(3) { Cursor() }
    private val changes = Array(3) { MutableLiveData<Unit>() }

    val posts = Posts()
    val clips: MutableList<Reel> = mutableListOf()
    /** The same clips as cards of the Post tab, which shows posts, thoughts and clips together. */
    private val clipCards: MutableList<Data> = mutableListOf()
    /** Someone else's reposts. My own come from my-reposts (SavedFragment / RepostedStore). */
    val reposts: MutableList<Data> = mutableListOf()

    var currentTab = TAB_POSTS
    var clipPosition = 0

    /** Place in a list page of SavedFragment: first card on screen and how far it is scrolled. */
    class Place(val position: Int, val offset: Int)
    val places = HashMap<String, Place>()
    /** Cover posts read so far: the server counts them, the lists never show them. */
    private val coverIds = HashSet<Int>()
    /** My own profile, also when it was opened like someone else's. */
    var isMine = false
        private set
    private var started = false
    private var ownApi = true
    private var userId = ""

    /** Called when the list of [tab] grew or its loading ended. */
    fun changed(tab: Int): LiveData<Unit> = changes[tab]

    /** True once everything of [tab] was read (an empty list is then really empty). */
    fun ended(tab: Int): Boolean = cursors[tab].ended

    /** Posts, thoughts and clips of this person in one list, newest first (Post tab). */
    fun postsAndClips(): List<Data> = (posts.data + clipCards).sortedByDescending { it.created_at.orEmpty() }

    /** How many [tab] has: the server's number until the whole list is here. */
    fun total(tab: Int): Int {
        val here = size(tab)
        if (cursors[tab].ended) return here
        val server = cursors[tab].total ?: return here
        return maxOf(here, if (tab == TAB_POSTS) server - coverIds.size else server)
    }

    /** The card of a clip changed on the Post tab (like, comment, repost ...): same on Clips. */
    fun cardChanged(card: Data) {
        val clip = clips.firstOrNull { it.id == card.id } ?: return
        clip.isLiked = card.isLiked ?: clip.isLiked
        clip.likesCount = card.likesCount ?: clip.likesCount
        clip.commentsCount = card.commentsCount ?: clip.commentsCount
        clip.repostsCount = card.repostsCount
        clip.isReposted = card.isReposted
        clip.isCommentOff = card.isCommentOff
        clip.isSaved = card.isSaved
    }

    /** The other way round: brings the cards up to date with what was done on Clips. */
    fun syncClipCards() {
        val byId = clips.associateBy { it.id }
        for (card in clipCards) {
            val clip = byId[card.id] ?: continue
            card.isLiked = clip.isLiked
            card.isPostLiked = clip.isLiked
            card.likesCount = clip.likesCount
            card.commentsCount = clip.commentsCount
            card.repostsCount = clip.repostsCount
            card.isReposted = clip.isReposted
            card.isCommentOff = clip.isCommentOff
            card.isSaved = clip.isSaved
        }
    }

    /** A deleted post, thought or clip leaves every tab. */
    fun remove(id: Int?, clip: Boolean) {
        val tab = if (clip) TAB_CLIPS else TAB_POSTS
        val before = size(tab)
        if (clip) {
            clips.removeAll { it.id == id }
            clipCards.removeAll { it.id == id }
        } else posts.data.removeAll { it.id == id }
        if (size(tab) == before) return
        cursors[tab].total = cursors[tab].total?.minus(1)
        changes[tab].value = Unit
    }

    fun start(context: Context, args: Bundle) {
        if (started) return
        started = true
        ownApi = args.getString(ProfileFeedFragment.ARG_IS_MY_PROFILE, "1") == "1"
        userId = args.getString(ProfileFeedFragment.ARG_USER_ID).orEmpty()
        val me = login(context)?.userId?.toString()
        isMine = ownApi || (me != null && me == userId)
        currentTab = args.getInt(ProfileFeedFragment.ARG_TAB, TAB_POSTS)

        val seed = pendingSeed
        pendingSeed = null
        if (seed != null) {
            posts.data.addAll(seed.posts)
            addClips(context, seed.clips)
            // The profile already read page 1: nothing there means nothing at all.
            cursors[TAB_POSTS].ended = seed.posts.isEmpty()
            cursors[TAB_CLIPS].ended = seed.clips.isEmpty()
            if (!isMine) seed.reposts?.let { reposts.addAll(it) }
        }
        val startId = args.getInt(ProfileFeedFragment.ARG_START_ID)
        if (currentTab == TAB_CLIPS) clipPosition = clips.indexOfFirst { it.id == startId }.coerceAtLeast(0)
        readAhead(context.applicationContext)
    }

    /**
     * Reads on from page to page without waiting for a scroll. One answer of the profile API
     * holds a page of all three lists, so one call serves every tab that is at that page.
     */
    private fun readAhead(context: Context) {
        viewModelScope.launch {
            var pages = 0
            while (pages++ < PAGES_AHEAD) {
                val tab = (TAB_POSTS..TAB_REPOSTS).filter { canLoad(it) }.minByOrNull { nextPage(it) } ?: break
                if (!loadPage(context, tab)) break
            }
        }
    }

    private fun canLoad(tab: Int) =
        !(tab == TAB_REPOSTS && isMine) && !cursors[tab].ended && !cursors[tab].loading

    /** First page of a tab that has nothing yet (also a retry after a failed read). */
    fun ensureLoaded(context: Context, tab: Int) {
        if (tab != TAB_SAVED && size(tab) == 0) loadMore(context, tab)
    }

    private fun size(tab: Int) = when (tab) {
        TAB_POSTS -> posts.data.size
        TAB_CLIPS -> clips.size
        else -> reposts.size
    }

    /**
     * The grid may have read some pages: go on from the last one it can have filled (items
     * already here are skipped).
     */
    private fun nextPage(tab: Int): Int = (if (cursors[tab].page == 0) size(tab) / LIMIT else cursors[tab].page) + 1

    /** Reads on until something new came or the list ended. */
    fun loadMore(context: Context, tab: Int) {
        if (tab == TAB_SAVED || !canLoad(tab)) return
        val app = context.applicationContext
        viewModelScope.launch {
            val before = size(tab)
            var tries = 0
            while (canLoad(tab) && size(tab) == before && tries++ < MAX_PAGES_AT_ONCE) {
                if (!loadPage(app, tab)) break
            }
        }
    }

    /** Reads the next page of [tab] and gives it to every tab that waits for the same page. */
    private suspend fun loadPage(context: Context, tab: Int): Boolean {
        val page = nextPage(tab)
        val tabs = (TAB_POSTS..TAB_REPOSTS).filter { it == tab || (canLoad(it) && nextPage(it) == page) }
        tabs.forEach { cursors[it].loading = true }
        var ok = false
        try {
            fetch(context, page)?.let { payload ->
                for (t in tabs) {
                    cursors[t].page = page
                    add(context, t, payload, cursors[t])
                }
                ok = true
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "tab $tab page $page failed", e)
        } finally {
            tabs.forEach { cursors[it].loading = false }
        }
        tabs.forEach { changes[it].value = Unit }
        return ok
    }

    private suspend fun fetch(context: Context, page: Int): Payload2? {
        val token = login(context)?.authToken?.takeIf { it.isNotBlank() }?.let { "Bearer $it" } ?: return null
        val api = RetrofitBuilder.apiService
        val res = if (ownApi) api.getProfile(token, page.toString(), LIMIT.toString())
            else api.getOtherUserProfile(token, userId, page.toString(), LIMIT.toString())
        return if (res.status == 1) res.payload else null
    }

    /** Adds the new items of one page. */
    private fun add(context: Context, tab: Int, payload: Payload2, cursor: Cursor) {
        if (tab == TAB_REPOSTS) {
            val page = RepostedStore.parse(payload.reposts, mine = false)
            val items = page?.items.orEmpty()
            val last = page?.totalPages ?: if (items.size >= LIMIT) cursor.page + 1 else cursor.page
            cursor.total = page?.total
            cursor.ended = items.isEmpty() || cursor.page >= last
            val known = reposts.mapTo(HashSet()) { "${it.id}:${it.savedKind}" }
            reposts.addAll(items.filter { known.add("${it.id}:${it.savedKind}") })
            return
        }
        val list = if (tab == TAB_POSTS) payload.posts else payload.reels
        val pages = list.pagination.total_pages
        cursor.total = list.pagination.total
        cursor.ended = list.data.isEmpty() || (pages != null && cursor.page >= pages)
        if (tab == TAB_CLIPS) {
            addClips(context, list.data)
            return
        }
        // The cover post is never shown as a post (Ajay 2026-12-11).
        val (hidden, shown) = list.data.partition { CoverPost.isCover(it.is_cover) }
        coverIds.addAll(hidden.mapNotNull { it.id })
        val known = posts.data.mapTo(HashSet()) { it.id }
        posts.data.addAll(shown.filter { known.add(it.id) })
    }

    private fun addClips(context: Context, items: List<Data>) {
        val known = clips.mapTo(HashSet()) { it.id }
        val fresh = items.filter { it.id != null && known.add(it.id) }
        clips.addAll(fresh.map { it.toReel(context, userId) })
        clipCards.addAll(fresh.map { d ->
            d.copy(
                savedKind = SavedStore.KIND_CLIP,
                user_id = d.user_id ?: d.creator_id ?: userId.toIntOrNull(),
                thumbnail = d.thumbnail ?: CoverPhotoCache.getCover(context, d.asset_url)
            )
        })
    }

    private fun login(context: Context) =
        Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload
}

/** A clip from a profile grid as the Clips player shows it. */
private fun Data.toReel(context: Context, profileUserId: String) = Reel(
    assetType = asset_type ?: "",
    assetUrl = asset_url ?: "",
    caption = caption ?: "",
    commentsCount = commentsCount ?: 0,
    isCommentOff = isCommentOff,
    isLiked = isLiked ?: isPostLiked ?: 0,
    // Someone I follow: no Follow button on their clips (same rule as their post cards).
    isFollowing = if (RTVariable.USER_IS_FOLLOWING) 1 else 0,
    createdAt = created_at ?: "",
    creator = Creator(
        name = creator_name ?: "",
        profileImage = creator_profile_image ?: "",
        username = creator_username ?: "",
        city = userCity ?: "",
        country = userCountry ?: "",
        user_live_status = status ?: "",
        isStoryUploaded = is_story_uploaded ?: 0
    ),
    creatorId = creator_id ?: user_id ?: profileUserId.toIntOrNull() ?: 0,
    id = id ?: 0,
    likesCount = likesCount ?: 0,
    status = status ?: "",
    updatedAt = updated_at ?: "",
    // Server state from GET profile (2026-12-19): saved / reposted by me + count.
    isSaved = isSaved,
    isReposted = isReposted,
    repostsCount = repostsCount,
    lastPlaybackPosition = 0L,
    thumbnail = thumbnail ?: CoverPhotoCache.getCover(context, asset_url)
)
