package com.app.hihlo.ui.HomeNew

import android.content.Context
import android.util.Log
import com.app.hihlo.model.get_profile.Data
import com.app.hihlo.model.home.response.CreatorDetail
import com.app.hihlo.model.home.response.Post
import com.app.hihlo.model.home.response.PostMedia
import com.app.hihlo.model.reel.response.Creator
import com.app.hihlo.model.reel.response.Reel
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.CoverPhotoCache
import com.app.hihlo.utils.CoverPost
import com.app.hihlo.utils.RepostedStore
import com.app.hihlo.utils.SaveApi
import com.app.hihlo.utils.SavedStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * One page read from the server for a chosen feed. [items] belong to the feed, [keys] are all
 * items of the page (also the ones left out).
 */
class FeedPage<T>(val items: List<T>, val keys: List<Any>, val hasNext: Boolean)

/**
 * Fills one chosen feed (Choose Feed menus). The server has no Liked / Following / Trending /
 * Thoughts list, so those are picked out of the normal feed page by page: it keeps reading until
 * [ENOUGH] new items were found or the feed ended. New items only ever go to the end, so what is
 * on screen never moves.
 *
 * [pagesFirst] > 1: that many pages are read together and put in [order] before they are shown.
 */
class FeedLoader<T>(
    private val scope: CoroutineScope,
    private val keyOf: (T) -> Any,
    shown: List<T>,
    private val pagesFirst: Int = 1,
    private val order: (List<T>) -> List<T> = { it },
    private val fetch: suspend (page: Int) -> FeedPage<T>?,
    private val onItems: (List<T>) -> Unit,
    /** Loading ended: [failed] / [ended] say how. */
    private val onIdle: (FeedLoader<T>) -> Unit
) {
    companion object {
        const val PAGE_SIZE = 20
        private const val ENOUGH = 8
        private const val MAX_PAGES_AT_ONCE = 40
    }

    private val known = shown.mapTo(HashSet()) { keyOf(it) }
    private val read = HashSet<Any>()
    private var page = 0
    private var job: Job? = null
    private var cancelled = false

    var loading = false
        private set
    var ended = false
        private set
    var failed = false
        private set

    fun loadMore() {
        if (loading || ended || cancelled) return
        loading = true
        failed = false
        job = scope.launch {
            val held = ArrayList<T>()
            var found = 0
            var pages = 0
            while (!ended && pages < MAX_PAGES_AT_ONCE && (found < ENOUGH || pages < pagesFirst)) {
                val next = fetch(page + 1)
                if (next == null) {
                    failed = true
                    break
                }
                page++
                pages++
                // A page that brings nothing unread is the end too (server without a page count).
                val unread = next.keys.count { read.add(it) }
                ended = !next.hasNext || unread == 0
                val fresh = next.items.filter { known.add(keyOf(it)) }
                found += fresh.size
                if (pagesFirst > 1) held.addAll(fresh)
                else if (fresh.isNotEmpty()) onItems(fresh)
            }
            if (held.isNotEmpty()) onItems(order(held))
            loading = false
            onIdle(this@FeedLoader)
        }
    }

    fun cancel() {
        cancelled = true
        job?.cancel()
    }
}

/** Where the feeds of the two Choose Feed menus are read. */
object FeedSources {
    private const val TAG = "FeedSources"

    private fun login(context: Context) =
        Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload

    private fun token(context: Context) =
        login(context)?.authToken?.takeIf { it.isNotBlank() }?.let { "Bearer $it" }

    fun score(post: Post) = (post.likesCount ?: 0) + 2 * (post.commentsCount ?: 0)
    fun score(clip: Reel) = clip.likesCount + 2 * clip.commentsCount

    /**
     * A post can be in the feed several times: itself and each repost of it. Liked and Trending
     * show it once.
     */
    fun postKey(type: FeedType, post: Post): Any =
        if (type == FeedType.LIKED || type == FeedType.TRENDING) post.id ?: post
        else "${post.id}:${post.repostedBy?.user_id ?: 0}"

    /** One page of a Home feed; null = could not be read. [following]: do I follow this person? */
    suspend fun posts(context: Context, type: FeedType, page: Int, following: (Int?) -> Int?): FeedPage<Post>? =
        guarded("posts $type $page") {
            when (type) {
                FeedType.REPOSTS -> mine(RepostedStore.fetchPage(context, page, FeedLoader.PAGE_SIZE)) { it.toPost(context, following) }
                FeedType.SAVED -> mine(SaveApi.fetchPage(context, page, FeedLoader.PAGE_SIZE)) { it.toPost(context, following) }
                else -> {
                    val auth = token(context) ?: return@guarded null
                    val res = RetrofitBuilder.apiService.getHomeData(
                        auth, page.toString(), FeedLoader.PAGE_SIZE.toString(), "0"
                    )
                    if (res.status != 1 || res.code != 200) return@guarded null
                    val all = res.payload.posts ?: emptyList()
                    com.app.hihlo.ui.repost.RepostStore.markPosts(all)
                    FeedPage(
                        all.filter { !CoverPost.isCover(it.is_cover) && type.matches(it) },
                        all.map { "${it.id}:${it.repostedBy?.user_id ?: 0}" },
                        res.payload.pagination?.hasNextPage ?: all.isNotEmpty()
                    )
                }
            }
        }

    /** One page of a Clips feed; null = could not be read. */
    suspend fun clips(context: Context, type: ClipFeedType, page: Int): FeedPage<Reel>? =
        guarded("clips $type $page") {
            if (type == ClipFeedType.SAVED) {
                return@guarded SaveApi.fetchPage(context, page, FeedLoader.PAGE_SIZE, "Clips")?.let { p ->
                    FeedPage(p.items.filter { it.isClip() }.map { it.toClip(context) }, p.items.map { key(it) }, p.hasNext)
                }
            }
            val auth = token(context) ?: return@guarded null
            val res = RetrofitBuilder.apiService.getReels(
                token = auth, page = page.toString(), limit = FeedLoader.PAGE_SIZE.toString()
            )
            if (res.status != 1 || res.code != 200) return@guarded null
            val all = res.payload.reels ?: emptyList<Reel>()
            com.app.hihlo.ui.repost.RepostStore.markClips(all)
            FeedPage(
                all.filter { type.matches(it) },
                all.map { "${it.id}:${it.repostedBy?.user_id ?: 0}" },
                all.isNotEmpty() && (res.payload.pagination?.totalPages?.let { page < it } ?: true)
            )
        }

    private suspend fun <T> guarded(what: String, read: suspend () -> FeedPage<T>?): FeedPage<T>? =
        try {
            read()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "$what failed", e)
            null
        }

    /** My reposts / saved list for Home: posts and thoughts, no clips. */
    private fun mine(p: SaveApi.Page?, toPost: (Data) -> Post): FeedPage<Post>? = p?.let {
        FeedPage(it.items.filter { d -> !d.isClip() }.map(toPost), it.items.map { d -> key(d) }, it.hasNext)
    }

    private fun key(d: Data) = "${d.id}:${d.savedKind}"
    private fun Data.isClip() = savedKind == SavedStore.KIND_CLIP

    private fun Data.toPost(context: Context, following: (Int?) -> Int?): Post {
        val owner = user_id ?: creator_id
        // Not told by the server and not seen in the feed: no Follow button rather than a wrong one.
        val follow = if (owner == login(context)?.userId) 1 else is_follow ?: following(owner) ?: 1
        return toFeedPost(owner, follow, creator_live_status ?: LIVE_UNKNOWN)
            .copy(followUnknown = is_follow == null && following(owner) == null)
    }

    private fun Data.toClip(context: Context) = Reel(
        assetType = asset_type ?: "",
        assetUrl = asset_url ?: "",
        playback_url = playback_url,
        thumbnail = thumbnail ?: CoverPhotoCache.getCover(context, asset_url),
        caption = caption ?: "",
        commentsCount = commentsCount ?: 0,
        isLiked = isLiked ?: isPostLiked ?: 0,
        isFollowing = is_follow ?: 1,
        followUnknown = is_follow == null,
        createdAt = created_at ?: "",
        creator = Creator(
            name = creator_name ?: "",
            profileImage = creator_profile_image ?: "",
            user_live_status = creator_live_status ?: LIVE_UNKNOWN,
            isStoryUploaded = is_story_uploaded ?: 0,
            username = creator_username ?: "",
            city = userCity,
            country = userCountry
        ),
        creatorId = creator_id ?: user_id ?: 0,
        id = id ?: 0,
        likesCount = likesCount ?: 0,
        status = status ?: "",
        updatedAt = updated_at ?: "",
        isReposted = isReposted,
        repostsCount = repostsCount,
        isCommentOff = isCommentOff,
        isSaved = isSaved
    )

    /** user_live_status when a list doesn't send it: the cards then show no online dot. */
    const val LIVE_UNKNOWN = "0"
}

/** A profile / saved / repost list item as a Home feed card. */
fun Data.toFeedPost(owner: Int?, isFollow: Int?, liveStatus: String): Post = Post(
    asset_url = asset_url,
    asset_type = asset_type,
    playback_url = playback_url,
    media = media.map {
        PostMedia(
            id = it.id, post_id = it.post_id, media_type = it.media_type,
            original_url = it.original_url, thumbnail_url = it.thumbnail_url,
            playback_url = it.playback_url, sort_order = it.sort_order, created_at = it.created_at
        )
    }.takeIf { it.isNotEmpty() },
    thumbnail = thumbnail,
    isLiked = isLiked ?: isPostLiked,
    is_follow = isFollow,
    likesCount = likesCount,
    commentsCount = commentsCount,
    isCommentOff = isCommentOff,
    caption = caption,
    created_at = created_at,
    id = id,
    user_id = owner,
    post_height_size = post_height_size,
    creatorDetail = CreatorDetail(
        interest_id = 0,
        interest_name = "",
        user_live_status = liveStatus,
        profile_image = creator_profile_image ?: "",
        name = creator_name ?: "",
        city = userCity ?: "",
        country = userCountry ?: "",
        gender_id = 0,
        gender_name = "",
        interest_image = "",
        is_creator = creator_verified ?: 0,
        isStoryUploaded = is_story_uploaded,
        myStory = null,
        username = creator_username ?: ""
    ),
    repostsCount = repostsCount,
    isReposted = isReposted,
    savedKind = savedKind,
    isSaved = isSaved
)
