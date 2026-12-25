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
import com.app.hihlo.utils.RepostedStore
import kotlinx.coroutines.launch

/**
 * One person's Posts, Clips and Reposts for the opened page ([ProfileFeedFragment]). Starts with
 * what the profile grids had loaded and reads the next pages from the same profile API while the
 * user scrolls. Also keeps the tab and the place in each list, so Back from another page returns
 * to the same spot.
 */
class ProfileFeedViewModel : ViewModel() {

    /** What the profile page hands over; [reposts] null = that grid has not loaded yet. */
    class Seed(val posts: List<Data>, val clips: List<Data>, val reposts: List<Data>?)

    companion object {
        const val TAB_POSTS = 0
        const val TAB_CLIPS = 1
        const val TAB_REPOSTS = 2
        private const val TAG = "ProfileFeed"
        private const val LIMIT = 14
        /** Pages read in one go while they only bring items already shown. */
        private const val MAX_PAGES_AT_ONCE = 4

        /** Set in the arguments of a page shown inside [ProfileFeedFragment]. */
        const val ARG_IN_FEED = "inProfileFeed"

        /** Lists for the page about to open (too big for navigation arguments). */
        var pendingSeed: Seed? = null

        /** The shared lists when [page] is one of the three tabs, else null. */
        fun of(page: Fragment): ProfileFeedViewModel? =
            if (page.arguments?.getBoolean(ARG_IN_FEED) != true) null
            else ViewModelProvider(page.requireParentFragment())[ProfileFeedViewModel::class.java]
    }

    private class Cursor {
        /** Last page read here; 0 = none yet. */
        var page = 0
        var loading = false
        var ended = false
    }
    private val cursors = Array(3) { Cursor() }
    private val changes = Array(3) { MutableLiveData<Unit>() }

    val posts = Posts()
    val clips: MutableList<Reel> = mutableListOf()
    /** Someone else's reposts. My own come from my-reposts (SavedFragment / RepostedStore). */
    val reposts: MutableList<Data> = mutableListOf()

    var currentTab = TAB_POSTS
    var postPosition = 0
    var postOffset = 0
    var clipPosition = 0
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
            clips.addAll(seed.clips.map { it.toReel(context, userId) })
            // The profile already read page 1: nothing there means nothing at all.
            cursors[TAB_POSTS].ended = seed.posts.isEmpty()
            cursors[TAB_CLIPS].ended = seed.clips.isEmpty()
            if (!isMine) seed.reposts?.let { reposts.addAll(it) }
        }
        val startId = args.getInt(ProfileFeedFragment.ARG_START_ID)
        when (currentTab) {
            TAB_POSTS -> postPosition = posts.data.indexOfFirst { it.id == startId }.coerceAtLeast(0)
            TAB_CLIPS -> clipPosition = clips.indexOfFirst { it.id == startId }.coerceAtLeast(0)
        }
        for (tab in TAB_POSTS..TAB_REPOSTS) ensureLoaded(context, tab)
    }

    /** First page of a tab that has nothing yet (also a retry after a failed read). */
    fun ensureLoaded(context: Context, tab: Int) {
        if (size(tab) == 0) loadMore(context, tab)
    }

    private fun size(tab: Int) = when (tab) {
        TAB_POSTS -> posts.data.size
        TAB_CLIPS -> clips.size
        else -> reposts.size
    }

    /** Reads on until something new came or the list ended. */
    fun loadMore(context: Context, tab: Int) {
        if (tab == TAB_REPOSTS && isMine) return
        val cursor = cursors[tab]
        if (cursor.loading || cursor.ended) return
        cursor.loading = true
        val app = context.applicationContext
        viewModelScope.launch {
            try {
                // The grid may have read some pages: go on from the last one it can have filled
                // (items already here are skipped).
                if (cursor.page == 0) cursor.page = size(tab) / LIMIT
                var tries = 0
                while (!cursor.ended && tries++ < MAX_PAGES_AT_ONCE) {
                    val payload = fetch(app, cursor.page + 1) ?: break
                    cursor.page++
                    if (add(app, tab, payload, cursor)) break
                }
            } catch (e: Exception) {
                Log.e(TAG, "tab $tab page ${cursor.page + 1} failed", e)
            } finally {
                cursor.loading = false
            }
            changes[tab].value = Unit
        }
    }

    private suspend fun fetch(context: Context, page: Int): Payload2? {
        val token = login(context)?.authToken?.takeIf { it.isNotBlank() }?.let { "Bearer $it" } ?: return null
        val api = RetrofitBuilder.apiService
        val res = if (ownApi) api.getProfile(token, page.toString(), LIMIT.toString())
            else api.getOtherUserProfile(token, userId, page.toString(), LIMIT.toString())
        return if (res.status == 1) res.payload else null
    }

    /** Adds the new items of one page; true when there were any. */
    private fun add(context: Context, tab: Int, payload: Payload2, cursor: Cursor): Boolean {
        if (tab == TAB_REPOSTS) {
            val page = RepostedStore.parse(payload.reposts, mine = false)
            val items = page?.items.orEmpty()
            val last = page?.totalPages ?: if (items.size >= LIMIT) cursor.page + 1 else cursor.page
            cursor.ended = items.isEmpty() || cursor.page >= last
            val known = reposts.mapTo(HashSet()) { "${it.id}:${it.savedKind}" }
            return reposts.addAll(items.filter { known.add("${it.id}:${it.savedKind}") })
        }
        val list = if (tab == TAB_POSTS) payload.posts else payload.reels
        val pages = list.pagination.total_pages
        cursor.ended = list.data.isEmpty() || (pages != null && cursor.page >= pages)
        if (tab == TAB_CLIPS) {
            val known = clips.mapTo(HashSet()) { it.id }
            return clips.addAll(list.data.filter { it.id != null && known.add(it.id) }.map { it.toReel(context, userId) })
        }
        // The cover post is never shown as a post (Ajay 2026-12-11).
        val known = posts.data.mapTo(HashSet()) { it.id }
        return posts.data.addAll(list.data.filter { !CoverPost.isCover(it.is_cover) && known.add(it.id) })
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
    isFollowing = 0,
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
