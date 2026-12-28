package com.app.hihlo.ui.HomeNew.adapter

import com.app.hihlo.utils.uiDensity
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Paint
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.TextUtils
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.style.MetricAffectingSpan
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.isVisible
import androidx.media3.common.Player
import androidx.recyclerview.widget.AsyncListDiffer
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.utils.showFollowState
import com.app.hihlo.databinding.AdapterNewUserPostBinding
import com.app.hihlo.model.home.response.MyStory
import com.app.hihlo.model.home.response.Post
import com.app.hihlo.model.home.response.Story
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.UserDataManager
import com.app.hihlo.utils.TimeUtils
import com.app.hihlo.utils.createPinkProgressDrawable
import com.bumptech.glide.Glide
import com.bumptech.glide.Priority
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.app.hihlo.utils.LikeButtonSparkleHelper


class PostsAdapter(
    private val actionListener: PostActionListener? = null,
    private val onPostClick: ((Post) -> Unit)? = null,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private var appContext: Context? = null

    /**
     * Feed sound on/off. Kept for the whole app and saved, so muting once
     * isn't undone when Home rebuilds this adapter (it used to start
     * unmuted again every time).
     */
    var isVideoMuted: Boolean
        get() = feedMuted
            ?: appContext?.let { ctx -> UserDataManager.isPostMute(ctx).also { feedMuted = it } }
            ?: false
        set(value) {
            feedMuted = value
            appContext?.let { UserDataManager.setPostMute(it, value) }
        }

    /**
     * The user started a video themselves (tap on a feed video, or swiped a
     * carousel to a video page). Home makes that post the playing one and
     * stops any other video.
     */
    var onVideoFocusRequest: ((PostViewHolder) -> Unit)? = null

    private var attachedRv: RecyclerView? = null

    /** Feed mute toggled anywhere: one setting for every feed video, like Instagram. */
    fun setFeedMuted(muted: Boolean) {
        isVideoMuted = muted
        FeedPlayer.peek()?.let { if (FeedPlayer.owner != null) it.volume = if (muted) 0f else 1f }
        val rv = attachedRv ?: return
        for (i in 0 until rv.childCount) {
            val vh = rv.getChildViewHolder(rv.getChildAt(i))
            if (vh is PostViewHolder) vh.applyMute()
        }
    }

    /** Volume button pressed: muted feed videos get their sound back (Ajay 2026-12-24). */
    fun unmuteFeed() {
        if (isVideoMuted) setFeedMuted(false)
    }

    private fun prebufferFirstVideo(posts: List<Post>) {
        val ctx = appContext ?: return
        val first = posts.firstOrNull { isSingleVideo(it) } ?: return
        videoUrlOf(first)?.let { FeedPlayer.prebuffer(ctx, it) }
    }
    private val videoPositions = HashMap<String, Long>()

    /** [com.app.hihlo.utils.VideoRestart.leaveCount] when [videoPositions] was last valid. */
    private var positionsLeaveCount = com.app.hihlo.utils.VideoRestart.leaveCount

    /** Where to start this post's video: 0 once the app was minimised or closed (Ajay 2026-12-24). */
    private fun savedPosition(id: String): Long {
        val leaves = com.app.hihlo.utils.VideoRestart.leaveCount
        if (positionsLeaveCount != leaves) {
            positionsLeaveCount = leaves
            videoPositions.clear()
        }
        return videoPositions[id] ?: 0L
    }
    private val carouselPages = HashMap<String, Int>()
    private val expandedCaptions = HashSet<String>()

    private var cachedUsername: String? = null
    private fun myUsername(ctx: Context): String? {
        if (cachedUsername == null) {
            cachedUsername = Preferences.getCustomModelPreference<LoginResponse>(
                ctx, LOGIN_DATA
            )?.payload?.username
        }
        return cachedUsername
    }

    /** My reposts were read from the server: draws the Repost icons on screen again, nothing else. */
    fun refreshReposts(list: RecyclerView) {
        for (i in 0 until list.childCount) {
            val holder = list.getChildViewHolder(list.getChildAt(i)) as? PostViewHolder ?: continue
            postsList.getOrNull(holder.bindingAdapterPosition)?.let { holder.bindRepost(it) }
        }
    }

    private var cachedUserId: Int? = null
    private fun myUserId(ctx: Context): Int? {
        if (cachedUserId == null) {
            cachedUserId = Preferences.getCustomModelPreference<LoginResponse>(ctx, LOGIN_DATA)?.payload?.userId
        }
        return cachedUserId
    }

    private fun videoUrlOf(post: Post): String? =
        (post.playback_url ?: post.media?.firstOrNull()?.playback_url ?: post.asset_url)
            ?.trim()
            ?.substringBefore(",")
            ?.takeIf { it.isNotEmpty() }

    companion object {
        /** Height for a width of 1: a clip in a list is never taller than 9:16. */
        private const val MAX_CLIP_RATIO = 16f / 9f

        /** A video post (Post tab chips Photos / Videos). A post with several goes by its first one. */
        fun isVideoPost(post: Post): Boolean = isSingleVideo(post) || carouselItems(post).firstOrNull()?.isVideo == true

        /** One video (the feed player plays it). Several videos, or photos + videos ("H"), use the carousel. */
        private fun isSingleVideo(post: Post): Boolean {
            val urls = getMediaUrls(post)
            if (urls.size > 1) return false
            val type = post.asset_type?.trim()?.uppercase()
            if (com.app.hihlo.ui.HomeNew.ThoughtComposer.isThought(post)) return false
            if (type == "V") return true
            // Ajay (2026-12-09): a video opened from a profile showed an empty dark box. The
            // profile API can mark a one-video post as something other than "V" (e.g. a
            // mixed "H" post with one page), so the card loaded the video file as a photo.
            // Decide from the media itself too.
            val m = post.media?.firstOrNull()
            if (m != null) return FeedCarouselAdapter.looksLikeVideo(m.media_type, m.original_url, m.playback_url)
            return FeedCarouselAdapter.looksLikeVideo(null, urls.firstOrNull(), null) ||
                (type != "I" && !post.playback_url.isNullOrBlank())
        }

        /** Carousel items of a post, with video pages marked. */
        private fun carouselItems(post: Post): List<FeedCarouselAdapter.Item> {
            val media = post.media
                ?.sortedBy { it.sort_order ?: 0 }
                ?.filter { !it.original_url.isNullOrBlank() }
                .orEmpty()
            if (media.isNotEmpty()) {
                return media.map { m ->
                    val url = m.original_url!!
                    val video = FeedCarouselAdapter.looksLikeVideo(m.media_type, url, m.playback_url)
                    FeedCarouselAdapter.Item(
                        url = url,
                        isVideo = video,
                        videoUrl = if (video) (m.playback_url?.takeIf { it.isNotBlank() } ?: url) else null,
                        thumbnailUrl = m.thumbnail_url?.takeIf { it.isNotBlank() }
                    )
                }
            }
            return getMediaUrls(post).map { url ->
                val video = FeedCarouselAdapter.looksLikeVideo(null, url, null)
                FeedCarouselAdapter.Item(url, video, if (video) url else null, null)
            }
        }

        private fun getMediaUrls(post: Post): List<String> {
            val fromMedia = post.media
                ?.sortedBy { it.sort_order ?: 0 }
                ?.mapNotNull { it.original_url }
                ?.filter { it.isNotBlank() }
                .orEmpty()
            if (fromMedia.isNotEmpty()) return fromMedia

            return post.asset_url
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()
        }

        /** Reposts page blue (Ajay screenshot 2026-12-17), same as the selected chip. */
        private val REPOSTS_BLUE = android.graphics.Color.parseColor("#5AB5FF")
        /** Thought posts show this many lines before "See more". */

        /**
         * Feed cards are the FULL screen width on every phone (Ajay, 2026-12-08), with rounded
         * corners; the media is as wide as the window.
         */
        fun cardMediaWidth(context: Context): Int {
            val activity = generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }
                .filterIsInstance<android.app.Activity>().firstOrNull()
            if (activity != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                val w = activity.windowManager.currentWindowMetrics.bounds.width()
                if (w > 0) return w
            }
            return context.resources.displayMetrics.widthPixels
        }

        @Volatile
        private var feedMuted: Boolean? = null
        private const val TYPE_POST = 0
        private const val TYPE_LOADING = 1
        private const val TYPE_CLIP_CARD = 2
    }

    init {
        setHasStableIds(true)
    }

    private var isLoadingFooter = false

    fun showLoadingFooter(show: Boolean) {
        if (isLoadingFooter != show) {
            isLoadingFooter = show
            if (show) notifyItemInserted(differ.currentList.size)
            else notifyItemRemoved(differ.currentList.size)
        }
    }

    /** Cover for a video before it plays: the post's thumbnail, else its media's thumbnail. */
    private fun videoThumbOf(post: Post): String? =
        post.thumbnail?.trim()?.takeIf { it.isNotEmpty() }
            ?: post.media?.firstNotNullOfOrNull { it.thumbnail_url?.trim()?.takeIf { t -> t.isNotEmpty() } }

    /**
     * Picture for the comment screen header: for a carousel, the page the user is on (like
     * Instagram); null = let the comment screen pick the post's first picture.
     */
    fun commentHeaderImage(post: Post): String? {
        val items = carouselItems(post)
        if (items.size <= 1) return null
        val page = (carouselPages[post.id.toString()] ?: 0).coerceIn(0, items.size - 1)
        val item = items[page]
        return if (item.isVideo) item.thumbnailUrl else item.url
    }

    private val differ = AsyncListDiffer(this, object : DiffUtil.ItemCallback<Post>() {
        override fun areItemsTheSame(old: Post, new: Post) = itemKey(old) == itemKey(new)
        override fun areContentsTheSame(old: Post, new: Post) =
            old.id == new.id &&
                    old.likesCount == new.likesCount &&
                    old.commentsCount == new.commentsCount &&
                    old.isLiked == new.isLiked &&
                    old.is_follow == new.is_follow &&
                    old.repostedBy == new.repostedBy
    })

    private val postsList: List<Post> get() = differ.currentList

    override fun getItemCount(): Int = differ.currentList.size + if (isLoadingFooter) 1 else 0

    override fun getItemViewType(position: Int): Int =
        if (isLoadingFooter && position == differ.currentList.size) TYPE_LOADING
        else if (postsList.getOrNull(position)?.let(::isClipCard) == true) TYPE_CLIP_CARD
        else TYPE_POST

    override fun getItemId(position: Int): Long {
        if (getItemViewType(position) == TYPE_LOADING) return -9999L
        return postsList.getOrNull(position)?.let(::itemKey) ?: position.toLong()
    }

    /**
     * The feed can hold one post several times: the post itself and each person's repost of it.
     * Lists that mix posts and clips can hold a post and a clip with the same number.
     */
    private fun itemKey(post: Post): Long? =
        post.id?.let {
            val clip = if (post.savedKind == com.app.hihlo.ui.repost.RepostSheet.KIND_CLIP) 1L shl 62 else 0L
            clip or ((post.repostedBy?.user_id ?: 0).toLong() shl 32) or it.toLong()
        }

    enum class PostClickAction {
        LIKE, UNLIKE, OPTIONS_MENU, SHARE, COMMENT, POST_BODY,
        POST_PROFILE, POST_FOLLOW, POST_UNFOLLOW, GIFT,
        POST_PROFILE_NAME, TOWARDS_STORY, VIDEO_CLICK,
        /** The same for the person who reposted ([Post.repostedBy]). */
        REPOSTER_PROFILE,
        /** Saved page: the filled bookmark was tapped (remove from saved). */
        UNSAVE,
        /** Repost / undo confirmed (or rolled back): post.isReposted holds the new state. */
        REPOST_CHANGED
    }

    /**
     * Saved page look (Ajay screenshots 2026-12-17). Home never sets it.
     * - Cards sit inside the list padding; [savedCardWidthPx] is that card width.
     * - Media inset 5sdp each side with 6sdp rounded corners and a "Clip" / "Post" badge.
     * - Filled bookmark instead of the Follow pill (tap = UNSAVE), no time after the place.
     * - Thought in a bordered navy box with cloud + "Thought" at its top left.
     */
    var savedMode = false
    var savedCardWidthPx = 0

    /**
     * Saved / Reposts pages at the ORIGINAL card size (Ajay 2026-12-17 videos): the card is as
     * wide as the screen like the opened profile post list, media edge to edge, Home text +
     * icon sizes. Only the Saved extras stay (Clip / Post badge, bookmark or blue repost in
     * place of Follow, Thought label + box).
     */
    var savedFullSize = false

    /**
     * Reposts page (Settings > Reposts, Ajay 2026-12-17): the Saved look ([savedMode] is also
     * set) with a blue repost icon in the header (tap = undo repost, same confirm) and the
     * reposted icon + count in the action row blue (#5AB5FF) instead of white + check.
     */
    var repostsMode = false

    /**
     * Someone else's Reposts: the blue repost icon in the header only marks the card (Ajay
     * 2026-12-26 screenshot), a tap on it does nothing: it is not my repost to undo.
     */
    var repostIconIsMark = false

    /**
     * Repost and Saved tabs of an opened profile item (Ajay 2026-12-27, 2 screenshots each), set
     * together with [savedMode] (and [repostsMode] on the Repost tab): "Repost" / "Saved" with
     * its icon in place of city / country and time, white icons, no extra icon in the header (an
     * unsave is in the menu), a label on every kind of card, Follow where I don't follow yet, and
     * a Clip shown as the clip itself ([ClipCard]).
     */
    var profileListLook = false

    /**
     * Home: like, comment, repost, gift and their counts in the size of Ajay's screenshot of
     * 2026-12-28, a little bigger than on an opened profile post. The row keeps its height.
     */
    var bigActionRow = false

    private fun isSavedClip(post: Post) = post.savedKind == com.app.hihlo.ui.repost.RepostSheet.KIND_CLIP

    private fun isClipCard(post: Post) = profileListLook && isSavedClip(post)

    /** Media width: the window width on Home, the inset width inside a Saved card. */
    private fun mediaWidth(context: Context): Int {
        if (savedMode && savedCardWidthPx > 0) {
            if (savedFullSize) return savedCardWidthPx
            return savedCardWidthPx - 2 * context.resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._5sdp)
        }
        return cardMediaWidth(context)
    }

    var currentViewHolder: PostViewHolder? = null

    interface PostActionListener {
        fun onPostAction(post: Post, action: PostClickAction, position: Int, view: View)
    }

    private val my_storiesList: MutableList<MyStory> = mutableListOf()
    private val storiesList: MutableList<Story> = mutableListOf()

    fun getMyStoriesList(): List<MyStory> = my_storiesList.toList()
    fun getStoriesList(): List<Story> = storiesList.toList()

    // ── Choose feed (Home logo menu) ───────────────────────────────────────
    /** Every loaded post of the All feed. */
    private val allPosts = mutableListOf<Post>()
    /** What is shown while another feed is chosen (HomeNewFragment fills it). */
    private val chosenPosts = mutableListOf<Post>()
    val shownPosts: List<Post> get() = if (feedType == com.app.hihlo.ui.HomeNew.FeedType.ALL) allPosts else chosenPosts

    var feedType: com.app.hihlo.ui.HomeNew.FeedType = com.app.hihlo.ui.HomeNew.FeedType.ALL
        private set

    /** Called with the number of posts shown after each change (empty state). */
    var onShownCountChanged: ((Int) -> Unit)? = null

    private fun submitShown(list: List<Post>, onDone: (() -> Unit)? = null) {
        com.app.hihlo.ui.repost.KnownPeople.learn(list)
        differ.submitList(list) {
            onShownCountChanged?.invoke(differ.currentList.size)
            onDone?.invoke()
        }
    }

    /** Switches to [type], starting with [posts] (ignored for All, which has its own list). */
    fun setFeedType(type: com.app.hihlo.ui.HomeNew.FeedType, posts: List<Post> = emptyList(), onDone: (() -> Unit)? = null) {
        feedType = type
        chosenPosts.clear()
        if (type != com.app.hihlo.ui.HomeNew.FeedType.ALL) {
            chosenPosts.addAll(posts)
            prebufferFirstVideo(posts)
        }
        submitShown(shownPosts.toList(), onDone)
    }

    /** More posts of the chosen feed, always at the end. */
    fun appendChosen(posts: List<Post>, onDone: (() -> Unit)? = null) {
        if (chosenPosts.isEmpty()) prebufferFirstVideo(posts)
        chosenPosts.addAll(posts)
        submitShown(chosenPosts.toList(), onDone)
    }

    fun setPosts(newPosts: List<Post>, my_story: List<MyStory>, stories_List: List<Story>) {
        isLoadingFooter = false
        my_storiesList.clear()
        storiesList.clear()
        my_storiesList.addAll(my_story)
        storiesList.addAll(stories_List)
        allPosts.clear()
        allPosts.addAll(newPosts)
        // Another feed is on screen: it stays as it is.
        if (feedType != com.app.hihlo.ui.HomeNew.FeedType.ALL) return
        submitShown(allPosts.toList())
        prebufferFirstVideo(allPosts)
    }

    fun addPosts(morePosts: List<Post>, my_story: List<MyStory>, stories_List: List<Story>) {
        isLoadingFooter = false
        allPosts.addAll(morePosts)
        my_storiesList.addAll(my_story)
        storiesList.addAll(stories_List)
        if (feedType != com.app.hihlo.ui.HomeNew.FeedType.ALL) return
        submitShown(differ.currentList.toMutableList().apply { addAll(morePosts) })
    }

    /** "Not interested": take the post out of the feed. Returns what [restorePost] needs for Undo. */
    fun hidePost(post: Post): Pair<Int, Int>? {
        val allIndex = allPosts.indexOfFirst { itemKey(it) == itemKey(post) }
        val shownIndex = differ.currentList.indexOfFirst { itemKey(it) == itemKey(post) }
        if (allIndex < 0 && shownIndex < 0) return null
        if (allIndex >= 0) allPosts.removeAt(allIndex)
        chosenPosts.removeAll { itemKey(it) == itemKey(post) }
        if (shownIndex >= 0) submitShown(differ.currentList.toMutableList().apply { removeAt(shownIndex) })
        return allIndex to shownIndex
    }

    /** Undo of [hidePost]: puts the post back where it was. */
    fun restorePost(post: Post, where: Pair<Int, Int>) {
        if (allPosts.none { itemKey(it) == itemKey(post) }) {
            allPosts.add(where.first.coerceIn(0, allPosts.size), post)
        }
        if (where.second >= 0 && differ.currentList.none { itemKey(it) == itemKey(post) }) {
            if (feedType != com.app.hihlo.ui.HomeNew.FeedType.ALL) {
                chosenPosts.add(where.second.coerceIn(0, chosenPosts.size), post)
            }
            val list = differ.currentList.toMutableList()
            list.add(where.second.coerceIn(0, list.size), post)
            submitShown(list)
        }
    }

    fun updateStories(newStories: List<Story>) {
        storiesList.clear()
        storiesList.addAll(newStories)
        differ.currentList.forEachIndexed { index, post ->
            val hasStory = storiesList.any { it.user_id == post.user_id }
            if (hasStory) notifyItemChanged(index, "STORY_UPDATE")
        }
    }

    /** Stories were watched: rings of people without a new story turn grey. */
    fun refreshStoryRings() = updateStories(storiesList.toList())

    fun clearList() {
        allPosts.clear()
        chosenPosts.clear()
        differ.submitList(emptyList())
    }

    private var lastPreloadedFrom = -1

    /**
     * Instagram-style lookahead: decode the photos of the next few posts at the exact size
     * they will be shown, so they are already in memory when they scroll on screen.
     * [lastVisible] is this adapter's own position (not the ConcatAdapter one).
     */
    fun preloadAhead(context: Context, lastVisible: Int, count: Int = 3) {
        if (lastVisible < 0 || lastVisible == lastPreloadedFrom) return
        lastPreloadedFrom = lastVisible
        val width = mediaWidth(context)
        for (i in lastVisible + 1..lastVisible + count) {
            val post = postsList.getOrNull(i) ?: break
            if (com.app.hihlo.ui.HomeNew.ThoughtComposer.isThought(post) || isSingleVideo(post)) continue
            val height = mediaHeightFor(post, width)
            val urls = getMediaUrls(post)
            if (urls.size > 1) {
                FeedCarouselAdapter.request(context, urls[0], width, height)
                    .priority(Priority.LOW)
                    .preload(width, height)
            } else {
                val raw = urls.firstOrNull() ?: post.thumbnail ?: post.asset_url ?: continue
                singleImageRequest(context, raw, width, height)
                    .priority(Priority.LOW)
                    .preload(width, height)
            }
            post.creatorDetail?.profile_image?.let {
                Glide.with(context).load(it).override(120, 120)
                    .diskCacheStrategy(DiskCacheStrategy.ALL).preload(120, 120)
            }
        }
    }

    /**
     * Every post (photo, carousel or video) is shown in the ratio it was uploaded in:
     * the ratio picked on the ratio page is saved as post_height_size. A video post
     * without a ratio code (older posts) is shown 4:5, like Instagram's tallest feed
     * shape; a photo without one stays square as before.
     */
    private fun mediaHeightFor(post: Post, width: Int): Int {
        // Ajay 2026-12-18: a saved / reposted CLIP shows in its own size, exactly like in the
        // Clips tab (it was squeezed to the 4:5 video-post shape). Its real picture size from
        // ClipSizeCache (saved when it played in Clips, any ratio: 9:16, 3:4, 1:1, 16:9 ...),
        // else 9:16, the only Clip upload shape. Fixed at bind, so the card never resizes.
        // Never taller than 9:16 (Ajay 2026-12-28): a longer clip is shown whole inside 9:16,
        // as the Clips tab does.
        if (isSavedClip(post)) {
            val key = post.playback_url?.takeIf { it.isNotBlank() } ?: post.asset_url
            val size = appContext?.let { com.app.hihlo.utils.ClipSizeCache.get(it, key) }
            val hw = size?.takeIf { it.first > 0f && it.second > 0f }?.let { it.second / it.first }
                ?.coerceAtMost(MAX_CLIP_RATIO) ?: MAX_CLIP_RATIO
            // A wide clip under the clip's own buttons: whole video in a card they fit in.
            val shown = if (profileListLook) maxOf(hw, ClipCard.MIN_HEIGHT_RATIO) else hw
            return kotlin.math.round(width * shown).toInt()
        }
        val code = post.post_height_size
        val known = code != null && code in com.app.hihlo.utils.PostRatio.ALL
        return if (!known && isSingleVideo(post)) {
            com.app.hihlo.utils.PostRatio.heightFor(com.app.hihlo.utils.PostRatio.PORTRAIT_4_5, width)
        } else {
            com.app.hihlo.utils.PostRatio.heightFor(code, width)
        }
    }

    private fun singleImageRequest(context: Context, raw: String, width: Int, height: Int) =
        Glide.with(context)
            .load(if (!raw.startsWith("http://") && !raw.startsWith("https://")) "https://$raw" else raw)
            .override(width, height)
            .diskCacheStrategy(DiskCacheStrategy.ALL)
            .fitCenter()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return if (viewType == TYPE_LOADING) {
            // Same small spinner as pull-to-refresh (28dp), instead of the old 96dp ring in a 220dp row.
            val density = parent.context.resources.displayMetrics.uiDensity
            val frame = android.widget.FrameLayout(parent.context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                val pad = (14f * density).toInt()
                setPadding(0, pad, 0, pad)
            }
            val spinner = com.app.hihlo.utils.PullRefreshSpinnerView(parent.context).apply {
                val size = (28f * density).toInt()
                layoutParams = android.widget.FrameLayout.LayoutParams(
                    size, size, android.view.Gravity.CENTER
                )
            }
            frame.addView(spinner)
            LoadingViewHolder(frame)
        } else {
            val binding = AdapterNewUserPostBinding.inflate(
                LayoutInflater.from(parent.context), parent, false
            )
            PostViewHolder(binding, isClipCard = viewType == TYPE_CLIP_CARD)
                .also { if (bigActionRow) it.applyBigActionRow() }
        }
    }
    /**
     * Extra start padding for every card's header row (avatar + name). The posts list opened
     * from a profile (Ajay, 2026-12-09) starts right at the top with a floating Back button
     * on the left; this keeps the avatar clear of it. 0 everywhere else.
     */
    var headerStartInsetPx = 0

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (holder is PostViewHolder && position < postsList.size) {
            holder.bind(postsList[position])
            holder.applyHeaderInset(headerStartInsetPx)
        }
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
        payloads: MutableList<Any>,
    ) {
        if (holder is PostViewHolder && position < postsList.size) {
            if (payloads.isNotEmpty() && payloads.contains("STORY_UPDATE")) {
                holder.updateStoryUI(postsList[position])
            } else {
                holder.bind(postsList[position])
            }
            holder.applyHeaderInset(headerStartInsetPx)
        }
    }

    class LoadingViewHolder(view: View) : RecyclerView.ViewHolder(view)

    fun updateFollow(position: Int, isAlreadyFollowed: Int) {
        val target = postsList.getOrNull(position) ?: return
        target.is_follow = isAlreadyFollowed
        notifyItemChanged(position)
        // Every other post of the same person follows too (Follow button goes away on all).
        val uid = target.user_id ?: return
        postsList.forEachIndexed { i, p ->
            if (i != position && p.user_id == uid && p.is_follow != isAlreadyFollowed) {
                p.is_follow = isAlreadyFollowed
                notifyItemChanged(i)
            }
        }
    }

    /** I follow / unfollowed [userId]: on all their posts. */
    fun setFollowing(userId: Int, isFollowing: Boolean) {
        val state = if (isFollowing) 1 else 2
        postsList.forEachIndexed { i, p ->
            if (p.user_id == userId) {
                p.is_follow = state
                notifyItemChanged(i)
            }
        }
    }

    fun updateCover(position: Int, isCover: String) {
        val post = postsList.getOrNull(position) ?: return
        post.is_cover = isCover
        notifyItemChanged(position)
    }

    /** Redraws [post] if it is shown in the current feed. */
    fun refreshPost(post: Post) {
        val i = postsList.indexOfFirst { it === post }
        if (i >= 0) notifyItemChanged(i)
    }

    fun updateCommentCount(position: Int) {
        if (position in postsList.indices) {
            postsList[position].commentsCount = postsList[position].commentsCount?.plus(1)
            notifyItemChanged(position)
        }
    }

    fun Int.toPx(context: Context): Int =
        (this * context.resources.displayMetrics.uiDensity).toInt()

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        if (holder is PostViewHolder) holder.pauseVideo()
        super.onViewRecycled(holder)
    }

    override fun onViewAttachedToWindow(holder: RecyclerView.ViewHolder) {
        super.onViewAttachedToWindow(holder)
        if (holder is PostViewHolder) {
            holder.applyMute()
            // Transient detach/reattach (layout pass, item animation, diff) — pick up where we left off
            if (FeedPlayer.owner === holder) holder.resumeVideo()
        }
    }

    override fun onViewDetachedFromWindow(holder: RecyclerView.ViewHolder) {
        if (holder is PostViewHolder) holder.pauseVideo()
        super.onViewDetachedFromWindow(holder)
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        appContext = recyclerView.context.applicationContext
        attachedRv = recyclerView
        // Keep a few more bound posts around so scrolling back up doesn't rebind/reload.
        recyclerView.setItemViewCacheSize(6)
        FeedPlayer.warmUp(recyclerView.context)
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        releaseSharedPlayer()
        if (attachedRv === recyclerView) attachedRv = null
        super.onDetachedFromRecyclerView(recyclerView)
    }

    fun releaseSharedPlayer() {
        val owner = FeedPlayer.owner
        if (owner == null || owner === currentViewHolder) {
            owner?.detachPlayer(false)
            FeedPlayer.release()
        }
    }

    inner class PostViewHolder(private val binding: AdapterNewUserPostBinding, isClipCard: Boolean = false) :
        RecyclerView.ViewHolder(binding.root) {

        /** Set when this holder shows a reposted / saved Clip as the clip itself. */
        private val clipCard = if (!isClipCard) null else ClipCard(binding) {
            getPost()?.let { actionListener?.onPostAction(it, PostClickAction.SHARE, bindingAdapterPosition, binding.root) }
        }

        private fun showPausedIcon(paused: Boolean) {
            clipCard?.showPaused(paused) ?: run { binding.videoPlayPauseIcon.isVisible = paused }
        }

        /** See [headerStartInsetPx]: shifts the header rows right, never their content. */
        fun applyHeaderInset(px: Int) {
            binding.userDetailsLayout.setPadding(px, binding.userDetailsLayout.paddingTop,
                binding.userDetailsLayout.paddingRight, binding.userDetailsLayout.paddingBottom)
            binding.repostHeader.setPadding(px, binding.repostHeader.paddingTop,
                binding.repostHeader.paddingRight, binding.repostHeader.paddingBottom)
        }

        private var shownMuteIcon: Boolean? = null

        private fun updateMuteIcon() {
            if (shownMuteIcon == isVideoMuted) return
            shownMuteIcon = isVideoMuted
            binding.videoMuteButton.setImageResource(
                if (isVideoMuted) R.drawable.mute_icon else R.drawable.un_mute_icon
            )
        }

        fun applyMute() {
            if (FeedPlayer.owner === this) {
                val v = if (isVideoMuted) 0f else 1f
                FeedPlayer.peek()?.let { if (it.volume != v) it.volume = v }
            }
            updateMuteIcon()
            carousel()?.refreshMute()
        }

        // ── Home autoplay (Ajay, 2026-12-08) ────────────────────────────────
        /** Home picked this post as the one whose video plays (more than half on screen). */
        var isFeedActive = false
            private set

        private fun carousel(): FeedCarouselAdapter? =
            if (binding.postViewPager.isVisible) binding.postViewPager.adapter as? FeedCarouselAdapter else null

        /** The media area; Home measures how much of it is on screen. */
        val mediaView: View get() = binding.postMediaContainer

        /** True when this post shows a video right now: a video post, or a carousel on a video page. */
        fun hasVideoInFocus(): Boolean {
            val post = getPost() ?: return false
            if (isSingleVideo(post)) return true
            val c = carousel() ?: return false
            return c.items.getOrNull(binding.postViewPager.currentItem)?.isVideo == true
        }

        /** Play this post's visible video (single video, or the carousel's current video page). */
        fun activate() {
            isFeedActive = true
            val post = getPost() ?: return
            if (isSingleVideo(post)) {
                resumeVideo()
            } else {
                carousel()?.focus(binding.postViewPager, binding.postViewPager.currentItem)
            }
        }

        /** Another video took over (or this one went under half visible): stop, restart from 0 next time. */
        fun deactivateForScroll() {
            isFeedActive = false
            stopForScroll()
            carousel()?.stopVideo()
        }

        init {
            // Rounded FB-style card: clip the media to the card corners.
            binding.root.clipToOutline = true
            binding.userImage.setOnClickListener {
                val post = postsList.getOrNull(adapterPosition) ?: return@setOnClickListener
                val user = Preferences.getCustomModelPreference<LoginResponse>(
                    binding.root.context, LOGIN_DATA
                )?.payload?.username
                if (post.creatorDetail?.username == user) {
                    actionListener?.onPostAction(post, PostClickAction.POST_PROFILE, adapterPosition, binding.userImage)
                } else if (post.creatorDetail?.isStoryUploaded == 1) {
                    actionListener?.onPostAction(post, PostClickAction.TOWARDS_STORY, adapterPosition, binding.userImage)
                } else {
                    actionListener?.onPostAction(post, PostClickAction.POST_PROFILE, adapterPosition, binding.userImage)
                }
            }
            binding.userName.setOnClickListener {
                val post = postsList.getOrNull(adapterPosition) ?: return@setOnClickListener
                actionListener?.onPostAction(post, PostClickAction.POST_PROFILE, adapterPosition, binding.userImage)
            }

            binding.repostSideOptions.setOnClickListener {
                val post = postsList.getOrNull(adapterPosition) ?: return@setOnClickListener
                actionListener?.onPostAction(post, PostClickAction.OPTIONS_MENU, adapterPosition, binding.repostSideOptions)
            }

            binding.likeImage.setOnClickListener { handleLikeClick(binding.likeImage) }
            binding.btnLike.setOnClickListener { handleLikeClick(binding.likeImage) }

            val singleImageGestureDetector = android.view.GestureDetector(
                binding.root.context,
                object : android.view.GestureDetector.SimpleOnGestureListener() {
                    override fun onDown(e: android.view.MotionEvent): Boolean = true
                    override fun onDoubleTap(e: android.view.MotionEvent): Boolean {
                        toggleDoubleTapLike(e.x, e.y)
                        return true
                    }
                    override fun onSingleTapConfirmed(e: android.view.MotionEvent): Boolean {
                        val position = bindingAdapterPosition
                        if (position == RecyclerView.NO_POSITION) return true
                        val post = postsList.getOrNull(position) ?: return true
                        if (isSingleVideo(post)) {
                            // Ajay (2026-12-07): a tap plays / pauses the feed video.
                            if (!isFeedActive && onVideoFocusRequest != null) {
                                // Not the playing post yet: Home makes it the one and plays it.
                                onVideoFocusRequest?.invoke(this@PostViewHolder)
                            } else {
                                togglePlayPause()
                            }
                        } else {
                            binding.postImage.performClick()
                        }
                        return true
                    }
                }
            )

            // Thought double tap = like (Ajay 2026-12-14), like photo / video posts: a double tap
            // likes (never unlikes) and plays the heart burst where the finger is. Single taps do
            // nothing new ("Read more" keeps its own click); drags still scroll the feed
            // because the RecyclerView takes them past the touch slop.
            val thoughtGestureDetector = android.view.GestureDetector(
                binding.root.context,
                object : android.view.GestureDetector.SimpleOnGestureListener() {
                    override fun onDown(e: android.view.MotionEvent): Boolean = true
                    override fun onDoubleTap(e: android.view.MotionEvent): Boolean {
                        // e is in thoughtBg coordinates; the heart view may start higher (min height).
                        val anim = binding.thoughtLikeAnim
                        val bg = binding.thoughtBg
                        toggleDoubleTapLike(e.x + (bg.left - anim.left), e.y + (bg.top - anim.top))
                        return true
                    }
                }
            )
            val thoughtTouch = View.OnTouchListener { v, e ->
                // One coordinate space (thoughtBg) for taps on the text or on the card around it.
                val ev = android.view.MotionEvent.obtain(e)
                ev.offsetLocation((v.left - binding.thoughtBg.left).toFloat(), (v.top - binding.thoughtBg.top).toFloat())
                thoughtGestureDetector.onTouchEvent(ev)
                ev.recycle()
                true
            }
            binding.thoughtBg.setOnTouchListener(thoughtTouch)
            binding.root.setTag(R.id.thoughtBg, thoughtTouch)

            binding.postImage.isClickable = true
            binding.postImage.isFocusable = true
            binding.postImage.setOnTouchListener { _, event -> singleImageGestureDetector.onTouchEvent(event) }
            binding.postVideo.setOnTouchListener { _, event -> singleImageGestureDetector.onTouchEvent(event) }

            binding.commentImage.setOnClickListener {
                val post = postsList.getOrNull(adapterPosition) ?: return@setOnClickListener
                RTVariable.POST_ID = post.id.toString()
                RTVariable.COMMENT_FROM = false
                actionListener?.onPostAction(post, PostClickAction.COMMENT, adapterPosition, binding.commentImage)
            }
            binding.btnComment.setOnClickListener {
                val post = postsList.getOrNull(adapterPosition) ?: return@setOnClickListener
                RTVariable.POST_ID = post.id.toString()
                RTVariable.COMMENT_FROM = false
                actionListener?.onPostAction(post, PostClickAction.COMMENT, adapterPosition, binding.commentImage)
            }
            // Repost (Ajay 2026-12-11): confirm popup + spin. Since 2026-12-14 the confirm
            // calls POST toggle-repost (targetType POST, Thoughts too), rolled back on failure.
            val repostClick = View.OnClickListener {
                val pos = adapterPosition
                val post = postsList.getOrNull(pos) ?: return@OnClickListener
                val ctx = binding.root.context
                val isThought = com.app.hihlo.ui.HomeNew.ThoughtComposer.isThought(post)
                val media = if (isThought) null else
                    videoThumbOf(post) ?: getMediaUrls(post).firstOrNull()
                com.app.hihlo.ui.repost.RepostSheet.show(
                    ctx,
                    com.app.hihlo.ui.repost.RepostSheet.Target(
                        // Saved page: a saved Clip reposts as a REEL.
                        kind = if (post.savedKind == com.app.hihlo.ui.repost.RepostSheet.KIND_CLIP)
                            com.app.hihlo.ui.repost.RepostSheet.KIND_CLIP else com.app.hihlo.ui.repost.RepostSheet.KIND_POST,
                        id = post.id ?: return@OnClickListener,
                        creatorName = post.creatorDetail?.name?.takeIf { it.isNotBlank() }
                            ?: post.creatorDetail?.username,
                        creatorImage = post.creatorDetail?.profile_image,
                        creatorLocation = listOfNotNull(
                            (post.creatorDetail?.city as String?)?.trim()?.takeIf { it.isNotEmpty() && it != "null" },
                            (post.creatorDetail?.country as String?)?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
                        ).joinToString(", "),
                        creatorVerified = post.creatorDetail?.is_creator == 1,
                        mediaUrl = media,
                        caption = post.caption,
                        isThought = isThought,
                        alreadyReposted = post.isReposted == 1
                    ),
                    icon = binding.repostImage,
                    onServer = { res ->
                        // toggle-repost answered. Failure: back to the old state (reposted
                        // = state before the tap), with the old count. Success: take the
                        // server's state / count when it sends them.
                        val now = res.reposted ?: (post.isReposted == 1)
                        val was = post.isReposted == 1
                        post.isReposted = if (now) 1 else 0
                        when {
                            res.ok && res.count != null -> post.repostsCount = res.count
                            was != now -> post.repostsCount =
                                ((post.repostsCount ?: 0) + if (now) 1 else -1).coerceAtLeast(0)
                        }
                        if (adapterPosition == pos && postsList.getOrNull(pos)?.id == post.id) {
                            // Redraw the icon only when the state changed (a rollback).
                            bindRepost(post, drawIcon = was != now)
                        }
                        if (was != now) actionListener?.onPostAction(post, PostClickAction.REPOST_CHANGED, pos, binding.repostImage)
                    },
                    // Reposts page copy (Settings > Reposts): this card as a list item.
                    snapshot = { with(com.app.hihlo.utils.SavedStore) { post.toProfileItem() } }
                ) { reposted ->
                    val was = post.isReposted == 1
                    post.isReposted = if (reposted) 1 else 0
                    if (was != reposted) {
                        post.repostsCount = ((post.repostsCount ?: 0) + if (reposted) 1 else -1).coerceAtLeast(0)
                    }
                    // The icon itself is drawn by the repost spin (RepostAnimator).
                    if (adapterPosition == pos) bindRepost(post, drawIcon = false)
                    actionListener?.onPostAction(post, PostClickAction.REPOST_CHANGED, pos, binding.repostImage)
                }
            }
            binding.repostImage.setOnClickListener(repostClick)
            binding.repostCount.setOnClickListener(repostClick)

            val followClickListener = View.OnClickListener {
                val post = postsList.getOrNull(adapterPosition) ?: return@OnClickListener
                if (post.is_follow != 1) {
                    // Instagram: the Follow button goes away as soon as it is tapped.
                    binding.followButtonLayout.isVisible = false
                    actionListener?.onPostAction(post, PostClickAction.POST_FOLLOW, adapterPosition, binding.sideOptions)
                } else {
                    actionListener?.onPostAction(post, PostClickAction.POST_UNFOLLOW, adapterPosition, binding.sideOptions)
                }
            }
            binding.followButtonLayout.setOnClickListener(followClickListener)

            binding.sideOptions.setOnClickListener {
                val post = postsList.getOrNull(adapterPosition) ?: return@setOnClickListener
                actionListener?.onPostAction(post, PostClickAction.OPTIONS_MENU, adapterPosition, binding.sideOptions)
            }
            binding.giftImage.setOnClickListener {
                val post = postsList.getOrNull(adapterPosition) ?: return@setOnClickListener
                actionListener?.onPostAction(post, PostClickAction.GIFT, adapterPosition, binding.sideOptions)
            }
            binding.savedBookmark.setOnClickListener {
                // Reposts page: the header repost icon = the row's repost button (undo).
                if (repostIconIsMark) return@setOnClickListener
                if (repostsMode) {
                    binding.repostImage.performClick()
                    return@setOnClickListener
                }
                val post = postsList.getOrNull(adapterPosition) ?: return@setOnClickListener
                actionListener?.onPostAction(post, PostClickAction.UNSAVE, adapterPosition, binding.savedBookmark)
            }

            binding.videoMuteButton.setOnClickListener {
                setFeedMuted(!isVideoMuted)
            }
        }

        private fun handleLikeClick(likeView: View) {
            val post = postsList.getOrNull(adapterPosition) ?: return
            val currentIdx = binding.postViewPager.currentItem
            val urls = getMediaUrls(post)
            post.selectedImageIndex = if (urls.size > 1) currentIdx else 0
            post.selectedImageUrl = if (urls.size > 1) urls.getOrNull(currentIdx) else urls.firstOrNull()
            val action = if (post.isLiked == 1) PostClickAction.UNLIKE else PostClickAction.LIKE
            if (post.isLiked == 1) {
                post.isLiked = 2
                post.likesCount?.let {
                    post.likesCount = it - 1
                    binding.likesCount.text = RTVariable.formatCount(it - 1)
                }
                LikeButtonSparkleHelper.animateUnlike(binding.likeImage)
            } else {
                post.isLiked = 1
                post.likesCount?.let {
                    post.likesCount = it + 1
                    binding.likesCount.text = RTVariable.formatCount(it + 1)
                }
                LikeButtonSparkleHelper.animateLike(binding.likeImage, binding.likeSparkleView)
                showDoubleTapHeart()
            }
            actionListener?.onPostAction(post, action, adapterPosition, likeView)
        }

        private var boundPost: Post? = null
        private var activePostId: String? = null

        private val playerListener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_BUFFERING) showBufferingUI() else hideBufferingUI()
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) startProgress()
            }
            override fun onPositionDiscontinuity(
                oldPosition: androidx.media3.common.Player.PositionInfo,
                newPosition: androidx.media3.common.Player.PositionInfo,
                reason: Int
            ) {
                // Rewound while paused: the line goes back too.
                val dur = FeedPlayer.peek()?.duration ?: return
                if (FeedPlayer.owner === this@PostViewHolder && dur > 0) {
                    setProgress(newPosition.positionMs.toFloat() / dur)
                }
            }
            override fun onRenderedFirstFrame() {
                binding.postVideo.alpha = 1f
                binding.postImage.visibility = View.GONE
            }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                hideBufferingUI()
            }
        }

        private fun isContextAlive(): Boolean {
            var ctx: Context? = binding.root.context
            while (ctx is ContextWrapper) {
                if (ctx is Activity) return !ctx.isDestroyed && !ctx.isFinishing
                ctx = ctx.baseContext
            }
            return true
        }

        private fun setupVideo(post: Post) {
            boundPost = post
            val playingThis = FeedPlayer.owner === this && activePostId == post.id.toString()
            if (!playingThis) {
                showThumbnail(post)
                userPaused = false
                setProgress(0f)
            }
            binding.videoProgressTrack.visibility = View.VISIBLE
            showPausedIcon(playingThis && userPaused)
            if (clipCard == null) binding.videoMuteButton.visibility = View.VISIBLE
            updateMuteIcon()
        }

        // ── Tap to play / pause + thin progress line (Ajay, 2026-12-07) ──────────
        /** The user paused this video with a tap; scrolling back to it doesn't restart it. */
        private var userPaused = false

        private val progressTick = object : Runnable {
            override fun run() {
                if (FeedPlayer.owner !== this@PostViewHolder) return
                val p = FeedPlayer.peek() ?: return
                val dur = p.duration
                if (dur > 0) setProgress(p.currentPosition.toFloat() / dur)
                if (p.playWhenReady) binding.videoProgressTrack.postOnAnimation(this)
            }
        }

        private fun setProgress(ratio: Float) {
            val fill = binding.videoProgressFill
            fill.pivotX = 0f
            fill.scaleX = ratio.coerceIn(0f, 1f)
        }

        private fun startProgress() {
            binding.videoProgressTrack.removeCallbacks(progressTick)
            binding.videoProgressTrack.postOnAnimation(progressTick)
        }

        private fun stopProgress() {
            binding.videoProgressTrack.removeCallbacks(progressTick)
        }

        fun togglePlayPause() {
            val post = getPost() ?: return
            if (!isSingleVideo(post)) return
            val p = FeedPlayer.peek()
            if (FeedPlayer.owner !== this || p == null || activePostId != post.id.toString()) {
                userPaused = false
                resumeVideo()
                return
            }
            if (p.isPlaying || p.playWhenReady) {
                userPaused = true
                p.pause()
                activePostId?.let { videoPositions[it] = p.currentPosition }
                stopProgress()
                showPausedIcon(true)
            } else {
                userPaused = false
                applyMute()
                p.play()
                showPausedIcon(false)
                startProgress()
            }
        }

        // FIX #1: never expose an empty PlayerView — keep a dark image there instead
        private fun showThumbnail(post: Post) {
            binding.postVideo.alpha = 0f
            binding.postImage.visibility = View.VISIBLE
            binding.postImage.setBackgroundColor(android.graphics.Color.BLACK)

            val raw = videoThumbOf(post)
            if (raw == null || !isContextAlive()) {
                binding.postImage.setImageDrawable(null)
                return
            }

            val url = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
            val w = mediaWidth(binding.root.context)
            val h = binding.postMediaContainer.layoutParams.height.takeIf { it > 0 } ?: w

            // Fill the post's frame like the video does (PlayerView resize_mode zoom).
            // fitCenter left black bars left and right when the cover's ratio
            // differs from the post's ratio (Ajay).
            Glide.with(binding.root)
                .load(url)
                .override(w, h)
                .priority(Priority.HIGH)
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .let { if (clipCard != null || isSavedClip(post)) it.fitCenter() else it.centerCrop() }
                .into(binding.postImage)
        }

        fun playVideo() {
            if (FeedPlayer.owner === this) FeedPlayer.peek()?.play()
        }

        fun resumeVideo() {
            val post = getPost() ?: return
            if (!isSingleVideo(post)) return
            val url = videoUrlOf(post) ?: return
            val id = post.id.toString()
            val startAt = savedPosition(id)

            if (FeedPlayer.owner === this && activePostId == id) {
                applyMute()
                if (userPaused) {
                    // Paused with a tap: stay paused until the next tap.
                    FeedPlayer.peek()?.pause()
                    showPausedIcon(true)
                    return
                }
                FeedPlayer.peek()?.play()
                showPausedIcon(false)
                startProgress()
                return
            }

            // 1) hand off from the previous row (pauses its player; its media stays buffered).
            //    That row scrolled out of focus, so it restarts when it comes back.
            FeedPlayer.owner?.giveUpPlayer(restart = true)

            // 2) get a player that already has this URL buffered, or load it now
            val player = FeedPlayer.acquire(binding.root.context, url, startAt)

            FeedPlayer.owner = this
            currentViewHolder = this
            activePostId = id
            boundPost = post

            player.removeListener(playerListener)
            player.addListener(playerListener)
            binding.postVideo.player = player

            applyMute()
            userPaused = false
            showPausedIcon(false)
            player.play()
            startProgress()
            preloadNext()
        }

        fun pauseVideo() {
            carousel()?.pause()
            if (FeedPlayer.owner !== this) return
            FeedPlayer.peek()?.let { p ->
                activePostId?.let { videoPositions[it] = p.currentPosition }
                p.pause()
            }
            stopProgress()
        }

        /**
         * The feed scrolled this video out of focus. Like Instagram, it plays
         * from the start again when the user scrolls back to it. (Leaving the
         * screen uses [pauseVideo] instead, which keeps the position.)
         */
        fun stopForScroll() {
            if (FeedPlayer.owner !== this) return
            FeedPlayer.peek()?.let { p ->
                p.pause()
                if (p.currentPosition > 0L) p.seekTo(0L)
            }
            activePostId?.let { videoPositions[it] = 0L }
            // Like Instagram it starts again from 0 when it comes back, so the tap-pause ends.
            userPaused = false
            stopProgress()
            setProgress(0f)
            showPausedIcon(false)
        }

        fun giveUpPlayer(restoreThumb: Boolean = true, restart: Boolean = false) {
            if (FeedPlayer.owner !== this) return
            FeedPlayer.peek()?.let { p ->
                activePostId?.let { videoPositions[it] = if (restart) 0L else p.currentPosition }
                p.pause()
                p.removeListener(playerListener)
            }
            // Ajay 2026-12-16 (no fluctuation): keep the last frame on screen while the
            // player is taken away, so leaving Home never flashes the video box black.
            binding.postVideo.setKeepContentOnPlayerReset(true)
            binding.postVideo.player = null
            FeedPlayer.owner = null
            if (currentViewHolder === this) currentViewHolder = null
            activePostId = null
            hideBufferingUI()
            resetTapState()
            if (restoreThumb) boundPost?.let { showThumbnail(it) }
        }

        private fun resetTapState() {
            userPaused = false
            stopProgress()
            setProgress(0f)
            showPausedIcon(false)
        }

        fun detachPlayer(restoreThumb: Boolean = true) {
            if (FeedPlayer.owner !== this) { hideBufferingUI(); return }
            FeedPlayer.peek()?.let { p ->
                activePostId?.let { videoPositions[it] = p.currentPosition }
                p.removeListener(playerListener)
            }
            FeedPlayer.resetActive()
            // Ajay 2026-12-16 (no fluctuation): keep the last frame on screen while the
            // player is taken away, so leaving Home never flashes the video box black.
            binding.postVideo.setKeepContentOnPlayerReset(true)
            binding.postVideo.player = null
            FeedPlayer.owner = null
            if (currentViewHolder === this) currentViewHolder = null
            activePostId = null
            hideBufferingUI()
            resetTapState()
            if (restoreThumb) boundPost?.let { showThumbnail(it) }
        }


        private fun preloadNext() {
            val start = bindingAdapterPosition
            if (start == RecyclerView.NO_POSITION) return
            val ctx = binding.root.context
            var buffered = false
            val last = minOf(start + 4, postsList.lastIndex)
            for (i in (start + 1)..last) {
                val p = postsList[i]
                if (!isSingleVideo(p)) continue
                val url = videoUrlOf(p) ?: continue
                if (!buffered) {
                    FeedPlayer.prebuffer(ctx, url)   // next video: a real player buffers it (HLS + MP4)
                    buffered = true
                } else {
                    FeedPlayer.preload(ctx, url)     // later ones: first bytes into disk cache (MP4 only)
                }
            }
        }

        private var loaderShown = false
        private var loaderPending = false
        private val showLoaderRunnable = Runnable { displayLoader() }

        private fun showBufferingUI() {
            if (loaderShown || loaderPending) return
            loaderPending = true
            binding.videoLoader.postDelayed(showLoaderRunnable, 400)
        }

        private fun displayLoader() {
            loaderPending = false
            if (!isContextAlive()) return
            loaderShown = true
            binding.videoLoader.visibility = View.VISIBLE
            Glide.with(binding.root).asGif().load(R.drawable.spinner_gif).into(binding.videoLoader)
        }

        private fun hideBufferingUI() {
            binding.videoLoader.removeCallbacks(showLoaderRunnable)
            loaderPending = false
            loaderShown = false
            binding.videoLoader.visibility = View.GONE
            if (isContextAlive()) Glide.with(binding.root).clear(binding.videoLoader)
        }

        fun releasePlayer() {
            isFeedActive = false
            carousel()?.stopVideo()
            giveUpPlayer(restoreThumb = binding.root.isAttachedToWindow)
        }

        fun getPost(): Post? = postsList.getOrNull(bindingAdapterPosition)

        fun toggleDoubleTapLike(tapX: Float = -1f, tapY: Float = -1f, showHeart: Boolean = true) {
            val post = postsList.getOrNull(adapterPosition) ?: return
            val currentIdx = binding.postViewPager.currentItem
            val urls = getMediaUrls(post)
            post.selectedImageIndex = if (urls.size > 1) currentIdx else 0
            post.selectedImageUrl = if (urls.size > 1) urls.getOrNull(currentIdx) else urls.firstOrNull()

            if (post.isLiked == 1) {
                if (showHeart) showDoubleTapHeart(tapX, tapY)
            } else {
                post.isLiked = 1
                post.likesCount?.let {
                    post.likesCount = it + 1
                    binding.likesCount.text = RTVariable.formatCount(it + 1)
                }
                LikeButtonSparkleHelper.animateLike(binding.likeImage, binding.likeSparkleView)
                actionListener?.onPostAction(post, PostClickAction.LIKE, adapterPosition, binding.likeImage)
                if (showHeart) showDoubleTapHeart(tapX, tapY)
            }
        }

        fun bind(post: Post) {
            com.app.hihlo.utils.ViewCountHelper.markPostSeen(binding.root.context, post.id, post.user_id)
            // Post changed under the same holder -> reset the player
            if (FeedPlayer.owner === this && activePostId != post.id.toString()) {
                detachPlayer(false)
            }
            with(binding) {
                captionContainer.visibility = View.GONE
                post.creatorDetail?.let {
                    userName.text = it.name
                    val timeStr = TimeUtils.getRelativeTime(post.created_at)
                    val locStr = "${it.city}, ${it.country}".trim().removePrefix(", ").removeSuffix(", ")
                    if (locStr.isNotEmpty() && locStr != "null, null" && locStr != "null") {
                        locationIcon.visibility = View.VISIBLE
                        userLocation.visibility = View.VISIBLE
                        userLocation.text = com.app.hihlo.utils.PlaceName.pretty(locStr)
                    } else {
                        locationIcon.visibility = View.GONE
                        userLocation.visibility = View.GONE
                    }
                    if (timeStr.isNotEmpty()) {
                        timeIcon.visibility = View.VISIBLE
                        postTime.visibility = View.VISIBLE
                        postTime.text = timeStr
                    } else {
                        timeIcon.visibility = View.GONE
                        postTime.visibility = View.GONE
                    }
                    verifiedNameTick.isVisible = it.is_creator == 1
                }
                val user = myUsername(root.context)
                // Ajay (2026-12-09): after Follow the button goes away (no "Following"),
                // like Instagram. Shown only for people you don't follow yet.
                if (post.creatorDetail?.username == user || post.is_follow == 1) {
                    followButtonLayout.isVisible = false
                } else {
                    followButtonLayout.isVisible = true
                    followButtonText.showFollowState(false)
                }
                giftImage.isVisible = post.creatorDetail?.username != user
                onlineStatusImage.isVisible =
                    post.creatorDetail?.user_live_status != com.app.hihlo.ui.HomeNew.FeedSources.LIVE_UNKNOWN
                when (post.creatorDetail?.user_live_status) {
                    "1" -> onlineStatusImage.setImageResource(R.drawable.online_status_green)
                    "2", "3" -> onlineStatusImage.setImageResource(R.drawable.offline_status_red)
                }
                Glide.with(root.context)
                    .load(post.creatorDetail?.profile_image)
                    .override(120, 120)
                    .placeholder(R.drawable.profile_placeholder)
                    .error(R.drawable.profile_placeholder)
                    .priority(Priority.LOW)
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .into(userImage)

                val width = mediaWidth(root.context)
                val calculatedHeight = mediaHeightFor(post, width)
                val mediaLp = postMediaContainer.layoutParams
                val wantWidth = if (savedMode) width else ViewGroup.LayoutParams.MATCH_PARENT
                if (mediaLp.height != calculatedHeight || mediaLp.width != wantWidth) {
                    mediaLp.height = calculatedHeight
                    mediaLp.width = wantWidth
                    postMediaContainer.layoutParams = mediaLp
                }
                if (savedMode) applySavedLook(post)

                val assetType = post.asset_type?.uppercase()
                val mediaUrls = getMediaUrls(post)
                // Thought (text-only) post: no media at all.
                val isThought = com.app.hihlo.ui.HomeNew.ThoughtComposer.isThought(post)
                postMediaContainer.isVisible = !isThought
                if (isThought) {
                    postImage.visibility = View.GONE
                    postViewPager.visibility = View.GONE
                    postImageCounter.visibility = View.GONE
                    postDotIndicator.visibility = View.GONE
                    postVideo.visibility = View.GONE
                    videoMuteButton.visibility = View.GONE
                    videoPlayPauseIcon.visibility = View.GONE
                    videoProgressTrack.visibility = View.GONE
                } else if (isSingleVideo(post)) {
                    postImage.visibility = View.GONE
                    postViewPager.visibility = View.GONE
                    postImageCounter.visibility = View.GONE
                    postDotIndicator.visibility = View.GONE
                    postVideo.visibility = View.VISIBLE
                    // A clip is always shown whole, a video post fills its own ratio.
                    postVideo.resizeMode = if (isSavedClip(post)) androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                        else androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    if (clipCard == null) videoMuteButton.visibility = View.VISIBLE
                    setupVideo(post)
                } else {
                    postVideo.visibility = View.GONE
                    videoMuteButton.visibility = View.GONE
                    videoPlayPauseIcon.visibility = View.GONE
                    videoProgressTrack.visibility = View.GONE
                    if (mediaUrls.size > 1) {
                        postImage.visibility = View.GONE
                        postViewPager.visibility = View.VISIBLE
                        postViewPager.offscreenPageLimit = 2
                        postImageCounter.visibility = View.VISIBLE
                        postDotIndicator.visibility = View.VISIBLE

                        CarouselTouchLock.attach(postViewPager)
                        // A recycled carousel must not keep a half-finished edge bounce.
                        postViewPager.getChildAt(0)?.let { it.animate().cancel(); it.translationX = 0f }

                        val oldCallback = postViewPager.getTag(com.app.hihlo.R.id.postViewPager) as? androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback
                        if (oldCallback != null) postViewPager.unregisterOnPageChangeCallback(oldCallback)

                        val postKey = post.id.toString()
                        val savedPage = (carouselPages[postKey] ?: 0).coerceIn(0, mediaUrls.size - 1)

                        // Rebinding the same post (like/comment/follow update) used to build a
                        // new adapter, which reloaded every photo and snapped the carousel back
                        // mid-swipe. Keep the existing adapter when the photos are the same.
                        val existing = postViewPager.adapter as? FeedCarouselAdapter
                        if (existing == null || existing.urls != mediaUrls) {
                            existing?.stopVideo()
                            postViewPager.adapter = FeedCarouselAdapter(
                                carouselItems(post),
                                { tapX, tapY -> toggleDoubleTapLike(tapX, tapY) },
                                width,
                                calculatedHeight,
                                isMuted = { isVideoMuted },
                                // Was missing, so the carousel's mute button changed nothing.
                                setMuted = { setFeedMuted(it) },
                                onUserPlay = {
                                    if (!isFeedActive) onVideoFocusRequest?.invoke(this@PostViewHolder)
                                }
                            )
                            postViewPager.setCurrentItem(savedPage, false)
                            postDotIndicator.attachToPager(postViewPager)
                        } else if (postViewPager.currentItem != savedPage) {
                            postViewPager.setCurrentItem(savedPage, false)
                        }
                        postImageCounter.text = "${savedPage + 1}/${mediaUrls.size}"

                        val newCallback = object : androidx.viewpager2.widget.ViewPager2.OnPageChangeCallback() {
                            override fun onPageSelected(p: Int) {
                                carouselPages[postKey] = p
                                // A video page plays when swiped to, like Instagram, but only
                                // one video plays in the feed: Home decides which one.
                                val ca = postViewPager.adapter as? FeedCarouselAdapter
                                if (isFeedActive) {
                                    ca?.onPageSelected(postViewPager, p)
                                } else {
                                    ca?.stopVideo()
                                    if (ca?.items?.getOrNull(p)?.isVideo == true) {
                                        onVideoFocusRequest?.invoke(this@PostViewHolder)
                                    }
                                }
                                postImageCounter.text = "${p + 1}/${mediaUrls.size}"
                            }
                        }
                        postViewPager.registerOnPageChangeCallback(newCallback)
                        postViewPager.setTag(com.app.hihlo.R.id.postViewPager, newCallback)
                    } else {
                        postViewPager.visibility = View.GONE
                        postImageCounter.visibility = View.GONE
                        postDotIndicator.visibility = View.GONE
                        postImage.visibility = View.VISIBLE

                        val rawImgUrl = mediaUrls.firstOrNull() ?: post.thumbnail ?: post.asset_url
                        val imgUrl = if (!rawImgUrl.isNullOrEmpty() && !rawImgUrl.startsWith("http://") && !rawImgUrl.startsWith("https://")) {
                            "https://$rawImgUrl"
                        } else rawImgUrl

                        singleImageRequest(root.context, imgUrl ?: "", width, calculatedHeight)
                            .transition(com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade(150))
                            .error(R.drawable.app_logo)
                            .priority(Priority.HIGH)
                            .into(postImage)
                    }
                }

                val story = storiesList.find { it.user_id == post.user_id }
                userImageCardView.background =
                    if (post.creatorDetail?.isStoryUploaded == 1) {
                        val ring = if (savedMode && !savedFullSize) root.context.resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._2sdp) else 4.toPx(root.context)
                        userImageCardView.setPadding(ring, ring, ring, ring)
                        if (com.app.hihlo.utils.StorySeen.isUnseen(story)) root.context.resources.getDrawable(R.drawable.gredient_circle, null)
                        else root.context.resources.getDrawable(R.drawable.gredient_circle_black, null)
                    } else {
                        if (savedMode && !savedFullSize) {
                            val pad = root.context.resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._2sdp)
                            userImageCardView.setPadding(pad, pad, pad, pad)
                        } else userImageCardView.setPadding(0, 0, 0, 0)
                        root.context.resources.getDrawable(R.drawable.gredient_circle_transparent, null)
                    }
                likesCount.text = RTVariable.formatCount(post.likesCount ?: 0)
                commentsCount.text = RTVariable.formatCount(post.commentsCount ?: 0)
                // Comments turned off (Ajay 2026-12-16, replaces the 12-15 hide): the comment
                // button and count always stay, so old comments can still be read; the sheet
                // itself says "Comments are turned off" and has no input.
                btnComment.visibility = View.VISIBLE
                commentsCount.visibility = View.VISIBLE
                bindRepost(post)
                likeImage.setImageResource(
                    if (post.isLiked == 1) R.drawable.ic_heart_filled_pink else R.drawable.ic_heart_outline_white
                )
                likeImage.drawable?.mutate()?.alpha = 255
                likeImage.alpha = 1f

                if (!post.caption?.trim().isNullOrEmpty()) {
                    val fullText = post.caption
                    binding.captionCollapsed.text = fullText
                    binding.captionCollapsed.maxLines = 1
                    binding.captionCollapsed.ellipsize = TextUtils.TruncateAt.END
                    binding.captionCollapsed.visibility = View.VISIBLE
                    binding.captionExpanded.visibility = View.GONE
                    binding.moreLessText.visibility = View.GONE
                    binding.captionContainer.visibility = View.VISIBLE
                    // Feed "more" (Ajay, 2026-12-08): the chevron opens the rest of the caption
                    // right below the first line, in the card; again closes it.
                    val captionKey = post.id.toString()
                    val startOpen = expandedCaptions.contains(captionKey)
                    com.app.hihlo.utils.MoreTextSheet.bindInlineCaption(
                        binding.captionCollapsed, binding.moreLessText, fullText.orEmpty(), 1,
                        startExpanded = startOpen
                    ) { open ->
                        if (open) expandedCaptions.add(captionKey) else expandedCaptions.remove(captionKey)
                    }
                } else {
                    binding.captionCollapsed.text = ""
                    binding.captionExpanded.text = ""
                    binding.moreLessText.visibility = View.GONE
                    binding.captionContainer.visibility = View.GONE
                }
                bindThought(post, isThought)
            }
            clipCard?.afterBind()
        }

        /**
         * Repost card: who reposted and the original author in one header + repost caption on top,
         * then the original post as usual. Also the Repost count / pink state in the
         * action row. Shows when the feed item carries who reposted it (`repostDetail` on
         * Home since 2026-12-19, or `reposted_by`).
         */
        internal fun bindRepost(post: Post, drawIcon: Boolean = true) {
            val by = post.repostedBy
            binding.repostHeader.isVisible = by != null
            binding.userDetailsLayout.isVisible = by == null
            if (by != null) {
                val author = post.creatorDetail
                com.app.hihlo.ui.repost.RepostHeader.bind(
                    binding.repostWho, by,
                    com.app.hihlo.ui.repost.RepostHeader.Author(
                        post.user_id, author?.name, author?.profile_image, author?.is_creator == 1, author?.user_live_status
                    ),
                    TimeUtils.getRelativeTime(post.created_at),
                    openReposter = {
                        actionListener?.onPostAction(post, PostClickAction.REPOSTER_PROFILE, adapterPosition, binding.repostWho.reposterImage)
                    },
                    openAuthor = {
                        actionListener?.onPostAction(post, PostClickAction.POST_PROFILE, adapterPosition, binding.repostWho.authorImage)
                    }
                )
                // The full Thought view copies the hidden author row: no city / country there too.
                binding.locationIcon.visibility = View.GONE
                binding.userLocation.visibility = View.GONE
                val cap = post.repostCaption?.trim().orEmpty()
                binding.repostCaption.isVisible = cap.isNotEmpty()
                binding.repostCaption.text = cap
            }
            // Reposted by me? See RepostStore.
            val postId = post.id
            if (postId != null) {
                val kind = if (post.savedKind == com.app.hihlo.ui.repost.RepostSheet.KIND_CLIP)
                    com.app.hihlo.ui.repost.RepostSheet.KIND_CLIP else com.app.hihlo.ui.repost.RepostSheet.KIND_POST
                val key = com.app.hihlo.ui.repost.RepostStore.key(kind, postId)
                val cur = post.isReposted
                val resolved = com.app.hihlo.ui.repost.RepostStore.resolve(binding.root.context, key, cur)
                // No count from the feed: at least your own repost.
                post.repostsCount = com.app.hihlo.ui.repost.RepostStore.countNow(key, cur, resolved, post.repostsCount)
                    ?: if (resolved) 1 else null
                post.isReposted = if (resolved) 1 else 0
            }
            binding.repostCount.text = RTVariable.formatCount(post.repostsCount ?: 0)
            val reposted = post.isReposted == 1
            val tint = android.graphics.Color.WHITE
            // Reposted = pink arrows with a check in the middle (Instagram-style, 2026-12-11).
            if (drawIcon) {
                binding.repostImage.animate().cancel()
                binding.repostImage.rotation = 0f
                binding.repostImage.scaleX = 1f
                binding.repostImage.scaleY = 1f
                com.app.hihlo.ui.repost.RepostAnimator.applyState(binding.repostImage, reposted)
            }
            binding.repostCount.setTextColor(tint)
            // Reposts page: reposted = blue arrows (no check) + blue count (Ajay screenshot).
            if (repostsMode && !profileListLook) {
                if (reposted) {
                    if (drawIcon) {
                        binding.repostImage.setImageResource(R.drawable.ic_clip_repost)
                        binding.repostImage.setColorFilter(REPOSTS_BLUE)
                    }
                    binding.repostCount.setTextColor(REPOSTS_BLUE)
                } else {
                    binding.repostImage.clearColorFilter()
                }
            }
        }

        /** Saved page header + media look (see [savedMode]). */
        private fun applySavedLook(post: Post) {
            val ctx = binding.root.context
            val res = ctx.resources
            fun sdp(id: Int) = res.getDimensionPixelSize(id)
            if (profileListLook) {
                applyProfileListLook(post)
                return
            }
            binding.followButtonLayout.isVisible = false
            binding.savedBookmark.isVisible = true
            binding.savedBookmark.isClickable = !repostIconIsMark
            if (repostsMode) {
                binding.savedBookmark.setImageResource(R.drawable.ic_clip_repost)
                binding.savedBookmark.setColorFilter(REPOSTS_BLUE)
                val p2 = sdp(com.intuit.sdp.R.dimen._2sdp)
                binding.savedBookmark.setPadding(p2, p2, p2, p2)
                binding.savedBookmark.contentDescription = if (repostIconIsMark) "Reposted" else "Undo repost"
            }
            binding.timeIcon.visibility = View.GONE
            binding.postTime.visibility = View.GONE
            if (!savedFullSize) applySavedSmallSizes()
            // Media: rounded corners only on the small (inset) card; full size = square, edge to edge.
            val media = binding.postMediaContainer
            if (!savedFullSize && media.getTag(R.id.savedTypeBadge) == null) {
                val radius = sdp(com.intuit.sdp.R.dimen._6sdp).toFloat()
                media.outlineProvider = object : android.view.ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: android.graphics.Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, radius)
                    }
                }
                media.clipToOutline = true
                media.setTag(R.id.savedTypeBadge, true)
            }
            showTypeBadge(post, !com.app.hihlo.ui.HomeNew.ThoughtComposer.isThought(post))
        }

        /** Header and label of a card on an opened profile's Repost / Saved tab (see [profileListLook]). */
        private fun applyProfileListLook(post: Post) {
            // Not told whether I follow them: no Follow button rather than a wrong one.
            if (post.is_follow == null) binding.followButtonLayout.isVisible = false
            binding.savedBookmark.isVisible = false
            binding.timeIcon.visibility = View.GONE
            binding.postTime.visibility = View.GONE
            // Repost tab: arrows with a check; Saved tab: bookmark.
            val sdp = binding.root.resources.getDimension(com.intuit.sdp.R.dimen._1sdp)
            val iconWidth = ((if (repostsMode) 11.5f else 8f) * sdp).toInt()
            val iconHeight = ((if (repostsMode) 11.5f else 10.7f) * sdp).toInt()
            val iconStart = if (repostsMode) 0 else sdp.toInt()
            binding.locationIcon.apply {
                visibility = View.VISIBLE
                setImageResource(if (repostsMode) R.drawable.ic_repost_checked else R.drawable.ic_saved_outline)
                imageTintList = null
                val lp = layoutParams as ViewGroup.MarginLayoutParams
                if (lp.width != iconWidth || lp.height != iconHeight || lp.marginStart != iconStart) {
                    lp.width = iconWidth
                    lp.height = iconHeight
                    lp.marginStart = iconStart
                    layoutParams = lp
                }
            }
            binding.userLocation.visibility = View.VISIBLE
            binding.userLocation.text = if (repostsMode) "Repost" else "Saved"
            (binding.userLocation.layoutParams as ViewGroup.MarginLayoutParams).let { lp ->
                val gap = ((if (repostsMode) 1f else 2.4f) * sdp).toInt()
                if (lp.marginStart != gap) { lp.marginStart = gap; binding.userLocation.layoutParams = lp }
            }
            showTypeBadge(post, !com.app.hihlo.ui.HomeNew.ThoughtComposer.isThought(post))
        }

        /** "Clip" / "Post" pill at the top left of the media. */
        private fun showTypeBadge(post: Post, show: Boolean) {
            val badge = binding.savedTypeBadge
            badge.isVisible = show
            if (!show) return
            val ctx = binding.root.context
            val clip = post.savedKind == com.app.hihlo.ui.repost.RepostSheet.KIND_CLIP
            badge.text = if (clip) "Clip" else "Post"
            val icon = androidx.core.content.ContextCompat.getDrawable(
                ctx, if (clip) R.drawable.ic_saved_clip else R.drawable.ic_cx_photo
            )?.mutate()
            val size = ctx.resources.getDimensionPixelSize(
                if (clipCard != null) com.intuit.sdp.R.dimen._10sdp else com.intuit.sdp.R.dimen._9sdp
            )
            icon?.setBounds(0, 0, size, size)
            badge.setCompoundDrawablesRelative(icon, null, null, null)
        }

        /** See [bigActionRow]. */
        fun applyBigActionRow() {
            val sdp = binding.root.resources.getDimension(com.intuit.sdp.R.dimen._1sdp)
            fun size(v: View, sdpSize: Float) {
                v.layoutParams = v.layoutParams.apply {
                    width = (sdpSize * sdp).toInt()
                    height = (sdpSize * sdp).toInt()
                }
            }
            size(binding.likeImage, 21.6f)
            size(binding.commentImage, 19.3f)
            size(binding.repostImage, 20.8f)
            size(binding.giftImage, 25.5f)
            fun start(v: View, sdpSize: Float) = v.updateLayoutParams<ViewGroup.MarginLayoutParams> { marginStart = (sdpSize * sdp).toInt() }
            start(binding.actionsGroup, 13.6f)
            start(binding.likesCount, 4.4f)
            start(binding.btnComment, 16.6f)
            start(binding.commentsCount, 5f)
            start(binding.repostImage, 11.8f)
            start(binding.repostCount, 3.4f)
            (binding.giftImage.parent as View).updateLayoutParams<ViewGroup.MarginLayoutParams> { marginEnd = (10.2f * sdp).toInt() }
            for (count in listOf(binding.likesCount, binding.commentsCount, binding.repostCount)) count.textSize = 15f
        }

        /** The small Saved card sizes measured on his first Saved screenshots (not at full size). */
        private fun applySavedSmallSizes() {
            val res = binding.root.context.resources
            fun sdp(id: Int) = res.getDimensionPixelSize(id)
            // Text sizes measured on his Saved screenshots (name 12.5sp, grey place 10sp,
            // caption 12sp, counts 14.5sp).
            binding.userName.textSize = 12.5f
            binding.userLocation.textSize = 10f
            binding.userLocation.setTextColor(android.graphics.Color.parseColor("#ABAAB0"))
            binding.captionCollapsed.textSize = 12f
            binding.captionExpanded.textSize = 12f
            binding.likesCount.textSize = 14.5f
            binding.commentsCount.textSize = 14.5f
            binding.repostCount.textSize = 14.5f
            // Smaller header + action icons, measured on his screenshots (DP 21sdp picture
            // 5sdp from the card edge; heart 16.5, comment 15, repost 15.5, gift 19.5sdp).
            fun size(v: View, sdpPx: Int) {
                val lp = v.layoutParams
                if (lp.width != sdpPx || lp.height != sdpPx) { lp.width = sdpPx; lp.height = sdpPx; v.layoutParams = lp }
            }
            fun px(v: Float) = (v * res.getDimension(com.intuit.sdp.R.dimen._1sdp)).toInt()
            size(binding.userImageCardView, px(25f))
            binding.userImageCardView.setPadding(px(2f), px(2f), px(2f), px(2f))
            (binding.userImageCardView.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                if (lp.marginStart != px(5f)) { lp.marginStart = px(5f); binding.userImageCardView.layoutParams = lp }
            }
            // The gone margin is the one in use while the repost header above is hidden.
            (binding.userDetailsLayout.layoutParams as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams)?.let { lp ->
                if (lp.goneTopMargin != px(5f)) { lp.goneTopMargin = px(5f); binding.userDetailsLayout.layoutParams = lp }
            }
            (binding.nameLayout.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                if (lp.marginStart != px(5f)) { lp.marginStart = px(5f); binding.nameLayout.layoutParams = lp }
            }
            size(binding.likeImage, px(16.5f))
            size(binding.commentImage, px(15f))
            size(binding.repostImage, px(15.5f))
            size(binding.giftImage, px(19.5f))
            (binding.root.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                val gap = sdp(com.intuit.sdp.R.dimen._7sdp)
                if (lp.bottomMargin != gap) { lp.bottomMargin = gap; binding.root.layoutParams = lp }
            }
        }

        /** "Thoughts" in the same pill as "Clip" / "Post" (see [profileListLook]). */
        private fun showThoughtsPill() {
            val pill = binding.savedThoughtLabel
            fun sdp(id: Int) = pill.resources.getDimensionPixelSize(id)
            pill.setBackgroundResource(R.drawable.bg_saved_type_badge)
            pill.setPaddingRelative(sdp(com.intuit.sdp.R.dimen._5sdp), 0, sdp(com.intuit.sdp.R.dimen._6sdp), 0)
            (pill.layoutParams as ViewGroup.MarginLayoutParams).let { lp ->
                lp.height = sdp(com.intuit.sdp.R.dimen._15sdp)
                lp.topMargin = sdp(com.intuit.sdp.R.dimen._7sdp)
                pill.layoutParams = lp
            }
            binding.savedThoughtIcon.imageTintList =
                android.content.res.ColorStateList.valueOf(android.graphics.Color.WHITE)
            binding.savedThoughtText.text = "Thoughts"
            binding.savedThoughtText.setTextColor(android.graphics.Color.WHITE)
        }

        /** Saved page Thought: bordered box, "Thought" label on top, text inside (see [savedMode]). */
        private fun applySavedThoughtBox() {
            val res = binding.root.context.resources
            fun sdp(id: Int) = res.getDimensionPixelSize(id)
            binding.thoughtBg.setBackgroundResource(R.drawable.bg_saved_thought_box)
            (binding.thoughtBg.layoutParams as ViewGroup.MarginLayoutParams).let { lp ->
                if (lp.marginStart != 0 || lp.marginEnd != 0) {
                    lp.marginStart = 0; lp.marginEnd = 0; binding.thoughtBg.layoutParams = lp
                }
            }
            val tv = binding.thoughtText
            (tv.layoutParams as ViewGroup.MarginLayoutParams).let { lp ->
                val start = sdp(com.intuit.sdp.R.dimen._13sdp)
                val end = sdp(com.intuit.sdp.R.dimen._8sdp)
                if (lp.marginStart != start || lp.marginEnd != end) {
                    lp.marginStart = start; lp.marginEnd = end; tv.layoutParams = lp
                }
            }
            tv.setPadding(0, sdp(com.intuit.sdp.R.dimen._28sdp), sdp(com.intuit.sdp.R.dimen._5sdp), sdp(com.intuit.sdp.R.dimen._9sdp))
            // Full size = the Home Thought text size (14.5sp); the small card kept 14.3sp.
            tv.textSize = if (savedFullSize) 14.5f else 14.3f
        }

        /**
         * Thought post (Thought Flow design): the text is the post. Natural height up to a
         * 16:9 box of its width, then "..." + "Read more" (full view); #hashtags in blue.
         */
        private fun bindThought(post: Post, isThought: Boolean) {
            val tv = binding.thoughtText
            val more = binding.thoughtMore
            if (!isThought) {
                tv.visibility = View.GONE
                more.visibility = View.GONE
                binding.thoughtBg.visibility = View.GONE
                binding.thoughtCloud.visibility = View.GONE
                binding.thoughtReadMore.visibility = View.GONE
                binding.thoughtLikeAnim.visibility = View.GONE
                return
            }
            binding.thoughtBg.visibility = View.VISIBLE
            binding.thoughtLikeAnim.visibility = View.VISIBLE
            binding.thoughtCloud.visibility = if (savedMode) View.GONE else View.VISIBLE
            binding.savedThoughtLabel.visibility = if (savedMode) View.VISIBLE else View.GONE
            if (savedMode) applySavedThoughtBox()
            if (profileListLook) showThoughtsPill()
            binding.captionContainer.visibility = View.GONE
            val text = post.caption?.trim().orEmpty()
            val spannable = SpannableStringBuilder(text)
            Regex("#\\w+").findAll(text).forEach { m ->
                spannable.setSpan(
                    android.text.style.ForegroundColorSpan(0xFF5AA9FF.toInt()),
                    m.range.first, m.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            tv.text = spannable
            tv.visibility = View.VISIBLE
            more.visibility = View.GONE
            // Ajay 2026-12-14 (replaces the inner scroll of 2026-12-11/12): the feed shows a Thought
            // up to a 16:9 box of its width (Ajay 2026-12-24, was a 1:1 square). A longer one stops at the last line that fits,
            // ends with "..." and "Read more" right behind it ([ThoughtReadMore]), which opens the
            // whole Thought in ThoughtFullView (5:7 card on solid black, scrolls inside).
            val ctx = tv.context
            val res = ctx.resources
            val cardWidth = if (savedMode && savedCardWidthPx > 0) savedCardWidthPx
                else if (binding.root.width > 0) binding.root.width
                else ctx.resources.displayMetrics.widthPixels
            // Tallest box: 16:9 of the blue box you see (thoughtBg: the card minus its 2sdp sides).
            // Saved page: of the text width (card width - 12dp - 12dp), as the label is extra.
            val maxBoxHeight = com.app.hihlo.ui.HomeNew.ThoughtFullView.feedMaxHeight(
                if (savedMode) cardWidth - 24.toPx(ctx)
                else cardWidth - 2 * res.getDimensionPixelSize(com.intuit.sdp.R.dimen._2sdp)
            )
            tv.maxLines = Int.MAX_VALUE
            tv.ellipsize = null
            tv.maxHeight = Int.MAX_VALUE
            tv.setOnClickListener(null)
            tv.scrollTo(0, 0)
            setThoughtScrollable(tv, false)
            // Double tap on the text likes (the listener is set in init, kept on the root's tag).
            tv.setOnTouchListener(binding.root.getTag(R.id.thoughtBg) as? View.OnTouchListener)
            val readMore = binding.thoughtReadMore
            readMore.visibility = View.GONE
            readMore.setOnClickListener(null)

            // Text area: the card minus the view's own margins and paddings. Exactly what the view
            // gets, so its lines break as measured here ("Read more" stands behind the last one).
            val tlp = tv.layoutParams as ViewGroup.MarginLayoutParams
            val textWidth = cardWidth - tlp.marginStart - tlp.marginEnd - tv.paddingLeft - tv.paddingRight
            if (textWidth <= 0 || text.isEmpty()) return
            // Line 1 stops before the cloud at the top right (Ajay 2026-12-14): same indent the
            // cloud takes (its 19sdp width + 20sdp end margin, minus the text's 12dp end inset, + 6dp).
            val cloudIndent = if (savedMode) 0 else (res.getDimensionPixelSize(com.intuit.sdp.R.dimen._19sdp) +
                res.getDimensionPixelSize(com.intuit.sdp.R.dimen._20sdp) -
                12.toPx(ctx) + 6.toPx(ctx)).coerceIn(0, textWidth - 1)
            val shown = breakFirstLine(spannable, tv, textWidth, cloudIndent)
            val full = thoughtLayout(shown, tv, textWidth)
            // Saved / Reposts pages (Ajay 2026-12-17: read-more the SAME as Home everywhere): the
            // text itself gets the full 16:9 box; the "Thought" label above it is extra.
            val availH = if (savedMode) maxBoxHeight else maxBoxHeight - tv.paddingTop - tv.paddingBottom
            if (full.height <= availH) {
                tv.text = shown
                return
            }
            // Last line that fits in the box. Never an empty one: the dots and "Read more" go at
            // the end of real text.
            var last = full.getLineForVertical(availH)
            while (last > 0 && (full.getLineBottom(last) > availH ||
                    shown.subSequence(full.getLineStart(last), full.getLineEnd(last)).isBlank())) last--
            com.app.hihlo.ui.HomeNew.ThoughtReadMore.show(tv, readMore, shown, full, last, textWidth) {
                thoughtLayout(it, tv, textWidth)
            }
            readMore.setOnClickListener {
                com.app.hihlo.ui.HomeNew.ThoughtFullView.show(binding, spannable) {
                    // Double tap inside the full view: like here too (its own heart plays there).
                    toggleDoubleTapLike(showHeart = false)
                }
            }
        }

        /** Same layout TextView will make for [text] at [width] (line spacing, fallback fonts). */
        private fun thoughtLayout(text: CharSequence, tv: android.widget.TextView, width: Int, firstIndent: Int = 0): android.text.StaticLayout {
            val b = android.text.StaticLayout.Builder
                .obtain(text, 0, text.length, tv.paint, width)
                .setLineSpacing(tv.lineSpacingExtra, tv.lineSpacingMultiplier)
                .setIncludePad(tv.includeFontPadding)
                .setBreakStrategy(tv.breakStrategy)
                .setHyphenationFrequency(tv.hyphenationFrequency)
                .setUseLineSpacingFromFallbacks(tv.isFallbackLineSpacing)
            if (firstIndent > 0) b.setIndents(null, intArrayOf(firstIndent, 0))
            return b.build()
        }

        /**
         * Puts a line break where line 1 must end to stay clear of the cloud (right indent on
         * line 1 only). Returns [text] unchanged when line 1 already ends there.
         */
        private fun breakFirstLine(text: SpannableStringBuilder, tv: android.widget.TextView, width: Int, indent: Int): SpannableStringBuilder {
            if (indent <= 0) return text
            val indented = thoughtLayout(text, tv, width, indent)
            val plain = thoughtLayout(text, tv, width)
            if (indented.lineCount == 0 || plain.lineCount == 0) return text
            var end = indented.getLineEnd(0)
            if (end >= plain.getLineEnd(0) || end >= text.length || end <= 0) return text
            if (text[end - 1] == '\n') return text
            val out = SpannableStringBuilder(text)
            while (end > 0 && out[end - 1] == ' ') { out.delete(end - 1, end); end-- }
            if (end <= 0) return text
            out.insert(end, "\n")
            return out
        }

        /**
         * Lays the Thought out with a right indent on line 1 only (the cloud's width); if line 1
         * then ends earlier than it does now, shows a line break there. Returns true if changed.
         */
        private fun breakFirstLineBeforeCloud(tv: android.widget.TextView, text: CharSequence): Boolean {
            val cloud = binding.thoughtCloud
            val width = tv.width - tv.compoundPaddingLeft - tv.compoundPaddingRight
            if (width <= 0 || text.isEmpty() || cloud.width <= 0) return false
            val contentRight = tv.right - tv.compoundPaddingRight
            val indent = (contentRight - cloud.left + 6.toPx(tv.context)).coerceAtLeast(0)
            if (indent <= 0 || indent >= width) return false
            val indented = android.text.StaticLayout.Builder
                .obtain(text, 0, text.length, tv.paint, width)
                .setLineSpacing(tv.lineSpacingExtra, tv.lineSpacingMultiplier)
                .setIncludePad(tv.includeFontPadding)
                .setBreakStrategy(tv.breakStrategy)
                .setHyphenationFrequency(tv.hyphenationFrequency)
                .setIndents(null, intArrayOf(indent, 0))
                .build()
            val current = tv.layout ?: return false
            if (indented.lineCount == 0 || current.lineCount == 0) return false
            var end = indented.getLineEnd(0)
            if (end >= current.getLineEnd(0) || end >= text.length || end <= 0) return false
            if (text[end - 1] == '\n') return false
            val out = SpannableStringBuilder(text)
            // Drop the space the break replaces so line 2 doesn't start with it.
            while (end > 0 && out[end - 1] == ' ') { out.delete(end - 1, end); end-- }
            if (end <= 0) return false
            out.insert(end, "\n")
            tv.text = out
            return true
        }

        @android.annotation.SuppressLint("ClickableViewAccessibility")
        private fun setThoughtScrollable(tv: android.widget.TextView, scrollable: Boolean) {
            tv.isVerticalScrollBarEnabled = scrollable
            tv.isScrollbarFadingEnabled = false
            // The view runs to 4dp from the card's right edge and the scroll line is drawn at the
            // view edge (outsideOverlay), so it sits at the card edge (Ajay 2026-12-12: it was too
            // far inside). Text always keeps 8dp end padding = ends 12dp from the card edge.
            tv.setPadding(tv.paddingLeft, tv.paddingTop, 8.toPx(tv.context), tv.paddingBottom)
            tv.setScroller(null)
            (tv.getTag(R.id.thoughtText) as? android.widget.OverScroller)?.forceFinished(true)
            if (!scrollable) {
                tv.movementMethod = null
                tv.setOnTouchListener(null)
                return
            }
            // Kept only so TextView never snaps its scroll back to the top on redraw; it gets
            // no touches (attachThoughtScrollChain consumes them).
            tv.movementMethod = android.text.method.ScrollingMovementMethod.getInstance()
            attachThoughtScrollChain(tv)
        }

        /**
         * Thought inner scroll chained to the feed (Ajay 2026-12-12, replaces "inner never moves
         * the feed"): a drag on a long Thought scrolls the Thought first; once its text hits the
         * end (or the top), the REST of the same drag scrolls the whole feed, and a fling that
         * runs out of text carries on as a feed fling. Same both ways (down and up).
         * We drive both ourselves (no ScrollingMovementMethod), so there is no hand-off jump.
         */
        @android.annotation.SuppressLint("ClickableViewAccessibility")
        private fun attachThoughtScrollChain(tv: android.widget.TextView) {
            val ctx = tv.context
            val vc = android.view.ViewConfiguration.get(ctx)
            val slop = vc.scaledTouchSlop
            val flinger = (tv.getTag(R.id.thoughtText) as? android.widget.OverScroller)
                ?: android.widget.OverScroller(ctx).also { tv.setTag(R.id.thoughtText, it) }
            var tracker: android.view.VelocityTracker? = null
            var downY = 0f
            var lastY = 0f
            var dragging = false

            fun feed(): RecyclerView? {
                var p = tv.parent
                while (p != null && p !is RecyclerView) p = p.parent
                return p as? RecyclerView
            }
            fun textMax(): Int {
                val layout = tv.layout ?: return 0
                val inner = tv.height - tv.compoundPaddingTop - tv.compoundPaddingBottom
                return (layout.height - inner).coerceAtLeast(0)
            }
            /** Positive [d] = content moves towards the end (finger going up). */
            fun scrollChain(d: Int) {
                if (d == 0) return
                val cur = tv.scrollY
                val target = (cur + d).coerceIn(0, textMax())
                if (target != cur) tv.scrollTo(0, target)
                val rest = d - (target - cur)
                if (rest != 0) feed()?.scrollBy(0, rest)
            }
            val flingStep = object : Runnable {
                override fun run() {
                    if (!flinger.computeScrollOffset()) return
                    val y = flinger.currY
                    val max = textMax()
                    if (y in 0..max) {
                        tv.scrollTo(0, y)
                        tv.postOnAnimation(this)
                    } else {
                        // Text ran out mid-fling: park it at its edge and let the feed carry on.
                        tv.scrollTo(0, y.coerceIn(0, max))
                        val v = flinger.currVelocity.toInt()
                        flinger.forceFinished(true)
                        if (v > 0) feed()?.fling(0, if (y > max) v else -v)
                    }
                }
            }

            tv.setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> {
                        flinger.forceFinished(true)
                        tv.removeCallbacks(flingStep)
                        feed()?.stopScroll()
                        tracker?.recycle()
                        tracker = android.view.VelocityTracker.obtain().also { it.addMovement(e) }
                        downY = e.rawY
                        lastY = e.rawY
                        dragging = false
                        // We move the feed ourselves for this whole drag.
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    android.view.MotionEvent.ACTION_MOVE -> {
                        tracker?.addMovement(e)
                        if (!dragging && kotlin.math.abs(e.rawY - downY) > slop) {
                            dragging = true
                            lastY = e.rawY
                        }
                        if (dragging) {
                            val d = (lastY - e.rawY).toInt()
                            if (d != 0) {
                                lastY -= d   // keep the sub-pixel rest for the next move
                                scrollChain(d)
                            }
                        }
                    }
                    android.view.MotionEvent.ACTION_UP -> {
                        tracker?.let { t ->
                            t.addMovement(e)
                            t.computeCurrentVelocity(1000, vc.scaledMaximumFlingVelocity.toFloat())
                            val vy = -t.yVelocity.toInt()   // positive = towards the end
                            if (dragging && kotlin.math.abs(vy) > vc.scaledMinimumFlingVelocity) {
                                val max = textMax()
                                val textCanGo = if (vy > 0) tv.scrollY < max else tv.scrollY > 0
                                if (textCanGo) {
                                    flinger.fling(0, tv.scrollY, 0, vy, 0, 0, Int.MIN_VALUE / 4, Int.MAX_VALUE / 4)
                                    tv.postOnAnimation(flingStep)
                                } else {
                                    feed()?.fling(0, vy)
                                }
                            }
                            t.recycle()
                        }
                        tracker = null
                        dragging = false
                        v.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                    android.view.MotionEvent.ACTION_CANCEL -> {
                        tracker?.recycle()
                        tracker = null
                        dragging = false
                        v.parent?.requestDisallowInterceptTouchEvent(false)
                    }
                }
                true
            }
        }

        fun showDoubleTapHeart(tapX: Float = -1f, tapY: Float = -1f) {
            // A Thought has no media area: its heart plays over the Thought body.
            val anim = if (binding.thoughtLikeAnim.visibility == View.VISIBLE) binding.thoughtLikeAnim
                else binding.likeAnimationView
            anim.playAt(
                if (tapX >= 0f) tapX else anim.width / 2f,
                if (tapY >= 0f) tapY else anim.height / 2f
            )
        }

        fun updateStoryUI(post: Post) {
            drawStoryRing(post)
            clipCard?.photoBox()
        }

        private fun drawStoryRing(post: Post) {
            val context = binding.root.context
            val story = storiesList.find { it.user_id == post.user_id }
            binding.userImageCardView.background =
                if (post.creatorDetail?.isStoryUploaded == 1) {
                    val ring = if (savedMode && !savedFullSize) context.resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._2sdp) else 4.toPx(context)
                    binding.userImageCardView.setPadding(ring, ring, ring, ring)
                    if (com.app.hihlo.utils.StorySeen.isUnseen(story)) context.getDrawable(R.drawable.gredient_circle)
                    else context.getDrawable(R.drawable.gredient_circle_black)
                } else {
                    val pad = if (savedMode && !savedFullSize) context.resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._2sdp) else 0
                    binding.userImageCardView.setPadding(pad, pad, pad, pad)
                    context.getDrawable(R.drawable.gredient_circle_transparent)
                }
        }
    }

    class CustomTypefaceSpan(private val typeface: Typeface) : MetricAffectingSpan() {
        override fun updateDrawState(tp: TextPaint) { apply(tp) }
        override fun updateMeasureState(tp: TextPaint) { apply(tp) }
        private fun apply(paint: TextPaint) {
            paint.typeface = typeface
            paint.flags = paint.flags or Paint.SUBPIXEL_TEXT_FLAG
        }
    }
}


@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object FeedPlayer {
    private const val CACHE_BYTES = 200L * 1024 * 1024
    private const val PRELOAD_BYTES = 1024L * 1024

    private class Slot(val player: androidx.media3.exoplayer.ExoPlayer) {
        var url: String? = null
    }
    private var hlsFactory: androidx.media3.exoplayer.hls.HlsMediaSource.Factory? = null
    private var cache: androidx.media3.datasource.cache.SimpleCache? = null
    private var cacheFactory: androidx.media3.datasource.cache.CacheDataSource.Factory? = null
    @Volatile private var slots: List<Slot>? = null
    private var active: Slot? = null
    private val preloaded = HashSet<String>()
    private val executor by lazy { java.util.concurrent.Executors.newSingleThreadExecutor() }

    @Volatile var owner: PostsAdapter.PostViewHolder? = null

    fun peek(): androidx.media3.exoplayer.ExoPlayer? = active?.player

    fun warmUp(context: Context) {
        if (slots != null) return
        val app = context.applicationContext
        executor.execute {
            factory(app)
            android.os.Handler(android.os.Looper.getMainLooper()).post { ensureSlots(app) }
        }
    }

    @Synchronized
    private fun factory(context: Context): androidx.media3.datasource.cache.CacheDataSource.Factory {
        cacheFactory?.let { return it }
        val app = context.applicationContext
        val c = cache ?: androidx.media3.datasource.cache.SimpleCache(
            java.io.File(app.cacheDir, "feed_video"),
            androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor(CACHE_BYTES),
            androidx.media3.database.StandaloneDatabaseProvider(app)
        ).also { cache = it }

        return androidx.media3.datasource.cache.CacheDataSource.Factory()
            .setCache(c)
            .setUpstreamDataSourceFactory(
                androidx.media3.datasource.DefaultHttpDataSource.Factory()
                    .setAllowCrossProtocolRedirects(true)
            )
            .setFlags(androidx.media3.datasource.cache.CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .also { cacheFactory = it }
    }

    // Two players: one plays, the other pre-buffers the next video
    @Synchronized
    private fun ensureSlots(context: Context): List<Slot> {
        slots?.let { return it }
        val app = context.applicationContext
        val dataSourceFactory = factory(app)

        // Start on a low rendition, let ABR climb afterwards -> much faster first frame
        val bandwidthMeter = androidx.media3.exoplayer.upstream.DefaultBandwidthMeter.Builder(app)
            .setInitialBitrateEstimate(1_500_000L)
            .build()

        // Skip downloading every variant's playlist before starting
        hlsFactory = androidx.media3.exoplayer.hls.HlsMediaSource.Factory(dataSourceFactory)
            .setAllowChunklessPreparation(true)

        val created = List(2) {
            val player = androidx.media3.exoplayer.ExoPlayer.Builder(app)
                .setBandwidthMeter(bandwidthMeter)
                .setMediaSourceFactory(
                    androidx.media3.exoplayer.source.DefaultMediaSourceFactory(dataSourceFactory)
                )
                .setLoadControl(
                    androidx.media3.exoplayer.DefaultLoadControl.Builder()
                        .setBufferDurationsMs(3_000, 8_000, 250, 1_000)
                        .setPrioritizeTimeOverSizeThresholds(true)
                        .build()
                )
                .build()
            player.repeatMode = Player.REPEAT_MODE_ONE
            // Only one feed video ever plays (Ajay 2026-12-09): see SinglePlayback.
            com.app.hihlo.utils.SinglePlayback.register(player)
            com.app.hihlo.utils.VideoRestart.register(player)
            // Feed videos don't need more than ~720p; avoids huge segments on mobile data
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setMaxVideoBitrate(2_500_000)
                .build()
            Slot(player)
        }
        slots = created
        return created
    }

    private fun load(slot: Slot, url: String, startPositionMs: Long) {
        val item = androidx.media3.common.MediaItem.fromUri(url)
        val hls = hlsFactory
        if (hls != null && url.contains(".m3u8", ignoreCase = true)) {
            slot.player.setMediaSource(hls.createMediaSource(item), startPositionMs)
        } else {
            slot.player.setMediaItem(item, startPositionMs)   // MP4 fallback (asset_url)
        }
        slot.player.prepare()
        slot.url = url
    }

    fun acquire(
        context: Context,
        url: String,
        startPositionMs: Long
    ): androidx.media3.exoplayer.ExoPlayer {
        val list = ensureSlots(context)
        val slot = list.firstOrNull { it.url == url }
            ?: list.firstOrNull { it !== active }
            ?: list[0]
        if (slot.url != url) {
            load(slot, url, startPositionMs)
        } else if (kotlin.math.abs(slot.player.currentPosition - startPositionMs) > 300L) {
            // Same video still loaded in this player: start where asked
            // (from 0 after it was scrolled away), not where it was left.
            slot.player.seekTo(startPositionMs)
        }
        active = slot
        return slot.player
    }

    fun prebuffer(context: Context, url: String) {
        val list = ensureSlots(context)
        if (list.any { it.url == url }) return
        val slot = list.firstOrNull { it !== active } ?: return
        slot.player.playWhenReady = false
        load(slot, url, 0L)
    }

    fun resetActive() {
        active?.let {
            it.player.stop()
            it.player.clearMediaItems()
            it.url = null
        }
    }

    @Synchronized
    fun release() {
        slots?.forEach {
            com.app.hihlo.utils.SinglePlayback.unregister(it.player)
            it.player.release()
        }
        slots = null
        active = null
        owner = null
    }

    fun preload(context: Context, url: String) {
        if (url.contains(".m3u8", ignoreCase = true)) return
        synchronized(preloaded) { if (!preloaded.add(url)) return }
        val dataSourceFactory = factory(context)
        executor.execute {
            try {
                val dataSource = dataSourceFactory.createDataSource()
                val spec = androidx.media3.datasource.DataSpec.Builder()
                    .setUri(android.net.Uri.parse(url))
                    .setLength(PRELOAD_BYTES)
                    .build()
                androidx.media3.datasource.cache.CacheWriter(dataSource, spec, null, null).cache()
            } catch (e: Exception) {
                synchronized(preloaded) { preloaded.remove(url) }
            }
        }
    }
}
