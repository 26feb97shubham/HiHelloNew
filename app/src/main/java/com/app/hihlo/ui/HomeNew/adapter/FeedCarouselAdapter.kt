package com.app.hihlo.ui.HomeNew.adapter

import com.app.hihlo.utils.uiDensity
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ProgressBar
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.utils.createPinkProgressDrawable
import com.bumptech.glide.Glide
import com.bumptech.glide.Priority
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target

class FeedCarouselAdapter(
    val items: List<Item>,
    private val onDoubleTap: ((x: Float, y: Float) -> Unit)? = null,
    /** Size the carousel is shown at. When set, images are decoded at exactly this size
     *  (and preloaded at the same size), so swiping hits Glide's memory cache. */
    private val targetWidth: Int = 0,
    private val targetHeight: Int = 0,
    /** Sound of video pages follows the feed's mute setting. */
    private val isMuted: () -> Boolean = { localMuted },
    private val setMuted: (Boolean) -> Unit = { localMuted = it },
    /** The user tapped a video page to play it (the feed then stops any other video). */
    private val onUserPlay: (() -> Unit)? = null
) : RecyclerView.Adapter<FeedCarouselAdapter.ImageViewHolder>() {

    /**
     * One page. A post can mix photos and videos (asset type "H") or hold
     * several videos, like Instagram: video pages show their first frame and
     * play inline when swiped to or tapped.
     */
    data class Item(
        val url: String,
        val isVideo: Boolean = false,
        val videoUrl: String? = null,
        val thumbnailUrl: String? = null
    )

    val urls: List<String> = items.map { it.url }

    companion object {
        @Volatile
        private var localMuted = true

        /** Playing page + one ready neighbour. */
        private const val MAX_PLAYERS = 2
        /** Wait this long after a video starts before readying the next page. */
        private const val WARM_DELAY_MS = 300L

        /** Photos (and videos, told apart by their URL) from plain URLs. */
        fun fromUrls(urls: List<String>): FeedCarouselAdapter =
            FeedCarouselAdapter(urls.map { url ->
                val video = looksLikeVideo(null, url, null)
                Item(url, video, if (video) url else null, null)
            })

        /** True for a video item: by its media type, else by the file name. */
        fun looksLikeVideo(mediaType: String?, url: String?, playbackUrl: String?): Boolean {
            val type = mediaType?.trim()?.lowercase().orEmpty()
            if (type.isNotEmpty()) return type == "v" || type.startsWith("video")
            if (!playbackUrl.isNullOrBlank()) return true
            val path = url?.substringBefore("?")?.lowercase().orEmpty()
            return listOf(".mp4", ".m3u8", ".mov", ".webm", ".3gp", ".m4v").any { path.endsWith(it) }
        }

        fun format(raw: String): String =
            if (!raw.startsWith("http://") && !raw.startsWith("https://")) "https://$raw" else raw

        /** Same request as onBind, so a preloaded image is a memory-cache hit when shown. */
        fun request(
            context: android.content.Context,
            url: String,
            width: Int,
            height: Int
        ): com.bumptech.glide.RequestBuilder<Drawable> {
            val req = Glide.with(context)
                .load(format(url))
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .fitCenter()
            return if (width > 0 && height > 0) req.override(width, height) else req
        }
    }

    /**
     * Downloads the first chunk (1 MB, or the first 2 HLS segments) of the video pages
     * around [position] into the same disk cache the carousel player reads from, like
     * Reels do, so swiping to them starts from disk within milliseconds.
     */
    private fun prefetchVideos(context: android.content.Context, position: Int) {
        for (p in intArrayOf(position + 1, position - 1, position + 2)) {
            val item = items.getOrNull(p) ?: continue
            if (!item.isVideo) continue
            com.app.hihlo.utils.MediaStreaming.prefetch(context, format(item.videoUrl ?: item.url))
        }
    }

    private fun preloadNeighbours(context: android.content.Context, position: Int) {
        if (targetWidth <= 0 || targetHeight <= 0) return
        for (p in intArrayOf(position + 1, position - 1)) {
            val item = items.getOrNull(p) ?: continue
            if (item.isVideo && item.thumbnailUrl == null) continue
            val u = item.thumbnailUrl ?: item.url
            request(context, u, targetWidth, targetHeight)
                .priority(Priority.LOW)
                .preload(targetWidth, targetHeight)
        }
    }

    init {
        setHasStableIds(true)
    }

    inner class ImageViewHolder(
        val container: FrameLayout,
        val imageView: ImageView,
        val progressBar: ProgressBar,
        val playerView: androidx.media3.ui.PlayerView,
        val muteButton: ImageView,
        /** Thin progress line at the bottom of a video page, same as single feed videos. */
        val progressTrack: FrameLayout,
        val progressFill: View,
        /**
         * Play icon, shown ONLY after the user taps to pause (Ajay 2026-12-09): never at the
         * start, while buffering or on a swipe (PR 69), but a paused video must show it,
         * same as single feed videos.
         */
        val playIcon: ImageView
    ) : RecyclerView.ViewHolder(container)

    private fun showPausedIcon(position: Int, show: Boolean) {
        holderAt(position)?.playIcon?.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun setProgress(holder: ImageViewHolder, ratio: Float) {
        holder.progressFill.pivotX = 0f
        holder.progressFill.scaleX = ratio.coerceIn(0f, 1f)
    }

    private val progressTick = object : Runnable {
        override fun run() {
            val p = player ?: return
            val rv = attachedRecycler ?: return
            val dur = p.duration
            if (dur > 0) holderAt(playingPosition)?.let { setProgress(it, p.currentPosition.toFloat() / dur) }
            if (p.playWhenReady) rv.postOnAnimation(this)
        }
    }

    private fun startProgress() {
        val rv = attachedRecycler ?: return
        rv.removeCallbacks(progressTick)
        rv.postOnAnimation(progressTick)
    }

    private fun stopProgress() {
        attachedRecycler?.removeCallbacks(progressTick)
    }

    /** A page that should play but wasn't laid out yet when asked; it plays when bound. */
    private var pendingPosition = RecyclerView.NO_POSITION

    // ----- Video pages: two players, Instagram-style -------------------------
    //
    // One player plays the current page. The second one is already PREPARED on the next
    // video page (paused at 0, muted, drawing its first frame on that page's surface), so
    // a swipe only calls play() on a player that is ready: no new player, no loading, no
    // thumbnail phase. The page you came from keeps its player paused at 0 the same way,
    // so swiping back is instant too. Data comes through the Reels chunk cache.

    private inner class Slot(val player: androidx.media3.exoplayer.ExoPlayer) {
        var position = RecyclerView.NO_POSITION
        var url: String? = null
        /** This player has drawn a frame of its current video on its page's surface. */
        var firstFrame = false
    }

    private val slots = ArrayList<Slot>(MAX_PLAYERS)

    /** The player of the page that is playing now. */
    private val player: androidx.media3.exoplayer.ExoPlayer?
        get() = slotFor(playingPosition)?.player

    private var playingPosition = RecyclerView.NO_POSITION
    private var userPaused = false
    private var attachedRecycler: RecyclerView? = null
    private var lifecycleObserver: androidx.lifecycle.LifecycleEventObserver? = null
    private var observedLifecycle: androidx.lifecycle.Lifecycle? = null

    private fun slotFor(position: Int): Slot? =
        if (position == RecyclerView.NO_POSITION) null else slots.firstOrNull { it.position == position }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        attachedRecycler = recyclerView
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        stopVideo()
        attachedRecycler = null
        super.onDetachedFromRecyclerView(recyclerView)
    }

    private fun holderAt(position: Int): ImageViewHolder? =
        attachedRecycler?.findViewHolderForAdapterPosition(position) as? ImageViewHolder

    /**
     * The feed made this post the playing one (it is more than half on screen):
     * play the current page if it is a video. A video the user paused with a tap
     * stays paused; a photo page stops any video.
     */
    /**
     * True only while Home has made this post the playing one ([focus]) or the user swiped
     * to a video page on it. A page that is (re)bound while this is false never starts its
     * video: a re-bind used to start a carousel video while another feed video was
     * playing (two videos at once, Ajay 2026-12-09).
     */
    private var feedFocused = false

    fun focus(pager: View, position: Int) {
        feedFocused = true
        val item = items.getOrNull(position)
        if (item?.isVideo != true) { stopVideo(); return }
        val p = player
        if (p != null && playingPosition == position) {
            if (!userPaused) {
                showPausedIcon(position, false)
                p.volume = if (isMuted()) 0f else 1f
                p.play()
            }
            return
        }
        onPageSelected(pager, position)
    }

    /** Screen paused / drawer open: keep the video loaded, just pause it. */
    fun pause() {
        feedFocused = false
        player?.pause()
        stopProgress()
    }

    /** The feed's one mute setting changed: follow it (volume + icons). */
    fun refreshMute() {
        player?.volume = if (isMuted()) 0f else 1f
        val rv = attachedRecycler ?: return
        for (i in 0 until rv.childCount) {
            val h = rv.getChildViewHolder(rv.getChildAt(i)) as? ImageViewHolder ?: continue
            if (items.getOrNull(h.bindingAdapterPosition)?.isVideo == true) updateMuteIcon(h)
        }
    }

    /**
     * Leaves the playing page. Its player is NOT freed: it rewinds to 0 and waits,
     * paused and muted, with its frame still on that page, so swiping back plays at once.
     */
    private fun leavePage() {
        val old = playingPosition
        if (old == RecyclerView.NO_POSITION) return
        showPausedIcon(old, false)
        playingPosition = RecyclerView.NO_POSITION
        pendingPosition = RecyclerView.NO_POSITION
        stopProgress()
        slotFor(old)?.player?.let {
            it.pause()
            it.volume = 0f
            it.seekTo(0)
        }
        holderAt(old)?.let { setProgress(it, 0f) }
    }

    /** Swiped to [position]: a video page starts playing, anything else stops. */
    fun onPageSelected(pager: View, position: Int) {
        feedFocused = true
        if (playingPosition != position) leavePage()
        val item = items.getOrNull(position) ?: return
        if (item.isVideo && pager.isShown) {
            userPaused = false
            play(position)
        }
    }

    private fun newSlot(ctx: android.content.Context): Slot {
        // Same streaming setup as Reels: 1 MB range chunks through the disk cache, playback
        // starts after 0.5 s of video (the default waited for 2.5 s), low first rendition.
        val created = androidx.media3.exoplayer.ExoPlayer.Builder(ctx.applicationContext)
            .setMediaSourceFactory(com.app.hihlo.utils.MediaStreaming.mediaSourceFactory(ctx))
            .setLoadControl(com.app.hihlo.utils.MediaStreaming.chunkedLoadControl())
            .setBandwidthMeter(com.app.hihlo.utils.MediaStreaming.bandwidthMeter(ctx))
            .build()
        created.repeatMode = androidx.media3.common.Player.REPEAT_MODE_ONE
        // Only one feed video ever plays (Ajay 2026-12-09): see SinglePlayback.
        com.app.hihlo.utils.SinglePlayback.register(created)
        com.app.hihlo.utils.VideoRestart.register(created)
        created.trackSelectionParameters = created.trackSelectionParameters
            .buildUpon()
            .setMaxVideoBitrate(2_500_000)
            .build()
        val slot = Slot(created)
        created.addListener(object : androidx.media3.common.Player.Listener {
            override fun onRenderedFirstFrame() {
                slot.firstFrame = true
                // Only drop the cover of the page this player is really drawing on.
                holderAt(slot.position)
                    ?.takeIf { it.playerView.player === slot.player }
                    ?.imageView?.visibility = View.INVISIBLE
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying && slot.position == playingPosition) startProgress()
            }

            override fun onPositionDiscontinuity(
                oldPosition: androidx.media3.common.Player.PositionInfo,
                newPosition: androidx.media3.common.Player.PositionInfo,
                reason: Int
            ) {
                // Rewound while paused: the line goes back too.
                val dur = slot.player.duration
                if (slot.position == playingPosition && dur > 0) {
                    holderAt(slot.position)?.let { setProgress(it, newPosition.positionMs.toFloat() / dur) }
                }
            }
        })
        slots.add(slot)
        return slot
    }

    /**
     * The player for [position]: the one already on it, else a new one (up to
     * [MAX_PLAYERS]), else the one farthest away (never [keep]) moves to it.
     */
    private fun obtainSlot(ctx: android.content.Context, position: Int, keep: Int): Slot? {
        slotFor(position)?.let { return it }
        val item = items.getOrNull(position) ?: return null
        val slot = slots.firstOrNull { it.position == RecyclerView.NO_POSITION }
            ?: if (slots.size < MAX_PLAYERS) newSlot(ctx)
            else slots.filter { it.position != keep }
                .maxByOrNull { kotlin.math.abs(it.position - position) } ?: return null
        // Take it off the page it was showing on (that page gets its cover back).
        holderAt(slot.position)?.let { h ->
            if (h.playerView.player === slot.player) resetVideoPage(h)
        }
        slot.position = position
        val url = format(item.videoUrl ?: item.url)
        if (slot.url != url) {
            slot.url = url
            slot.firstFrame = false
            slot.player.setMediaItem(androidx.media3.common.MediaItem.fromUri(url))
            slot.player.prepare()
        } else {
            slot.player.seekTo(0)
        }
        return slot
    }

    /** Shows [slot]'s video on [holder]'s page; the cover stays only until a frame is drawn. */
    private fun bindSurface(holder: ImageViewHolder, slot: Slot) {
        if (holder.playerView.player !== slot.player) holder.playerView.player = slot.player
        holder.playerView.visibility = View.VISIBLE
        holder.imageView.visibility = if (slot.firstFrame) View.INVISIBLE else View.VISIBLE
    }

    /** Gets the next video page (else the previous one) ready, paused at 0 and muted. */
    private fun warmNeighbour(position: Int) {
        if (playingPosition != position) return
        val target = intArrayOf(position + 1, position - 1)
            .firstOrNull { items.getOrNull(it)?.isVideo == true } ?: return
        val ctx = (holderAt(position) ?: return).container.context
        val slot = obtainSlot(ctx, target, keep = position) ?: return
        slot.player.volume = 0f
        slot.player.playWhenReady = false
        holderAt(target)?.let { bindSurface(it, slot) }
    }

    private val warmRunnable = Runnable { warmNeighbour(playingPosition) }

    private fun play(position: Int, bound: ImageViewHolder? = null) {
        val holder = bound ?: holderAt(position) ?: run { pendingPosition = position; return }
        pendingPosition = RecyclerView.NO_POSITION
        val ctx = holder.container.context
        val samePage = playingPosition == position
        val slot = obtainSlot(ctx, position, keep = RecyclerView.NO_POSITION) ?: return
        playingPosition = position
        bindSurface(holder, slot)
        if (!samePage) setProgress(holder, 0f)  // swiped to: from the start, like Instagram
        val p = slot.player
        p.volume = if (isMuted()) 0f else 1f
        prefetchVideos(ctx, position)
        updateMuteIcon(holder)
        holder.progressTrack.visibility = View.VISIBLE
        holder.playIcon.visibility = View.GONE
        p.play()
        startProgress()
        watchLifecycle(holder.container)
        // Ready the next page a moment later, so it doesn't slow this one's start.
        attachedRecycler?.let {
            it.removeCallbacks(warmRunnable)
            it.postDelayed(warmRunnable, WARM_DELAY_MS)
        }
    }

    /** Stops and frees the carousel's players (scrolled away, photo page focused, screen left). */
    fun stopVideo() {
        feedFocused = false
        if (playingPosition != RecyclerView.NO_POSITION) showPausedIcon(playingPosition, false)
        userPaused = false
        if (slots.isEmpty() && playingPosition == RecyclerView.NO_POSITION && lifecycleObserver == null) return
        playingPosition = RecyclerView.NO_POSITION
        pendingPosition = RecyclerView.NO_POSITION
        stopProgress()
        attachedRecycler?.removeCallbacks(warmRunnable)
        for (slot in slots) {
            holderAt(slot.position)?.let { h ->
                if (h.playerView.player === slot.player) resetVideoPage(h)
            }
            com.app.hihlo.utils.SinglePlayback.unregister(slot.player)
            slot.player.release()
        }
        slots.clear()
        observedLifecycle?.let { lc -> lifecycleObserver?.let { lc.removeObserver(it) } }
        observedLifecycle = null
        lifecycleObserver = null
    }

    private fun togglePlay(position: Int) {
        feedFocused = true // the user's own tap
        val p = player
        if (p == null || playingPosition != position) {
            userPaused = false
            leavePage()
            play(position)
            onUserPlay?.invoke()
            return
        }
        if (p.isPlaying) {
            userPaused = true
            p.pause()
            stopProgress()
            showPausedIcon(position, true)
        } else {
            userPaused = false
            showPausedIcon(position, false)
            p.volume = if (isMuted()) 0f else 1f
            p.play()
            onUserPlay?.invoke()
        }
    }

    private fun resetVideoPage(holder: ImageViewHolder) {
        holder.playerView.player = null
        // Video pages keep their (empty) surface ready under the cover.
        val isVideo = items.getOrNull(holder.bindingAdapterPosition)?.isVideo == true
        holder.playerView.visibility = if (isVideo) View.VISIBLE else View.GONE
        holder.imageView.visibility = View.VISIBLE
        setProgress(holder, 0f)
    }

    private fun updateMuteIcon(holder: ImageViewHolder) {
        holder.muteButton.setImageResource(
            // Same icons as the single feed video's mute button.
            if (isMuted()) com.app.hihlo.R.drawable.mute_icon
            else com.app.hihlo.R.drawable.un_mute_icon
        )
    }

    /** Pause when the screen pauses (app in background, another screen on top). */
    private fun watchLifecycle(view: View) {
        if (lifecycleObserver != null) return
        val owner = view.findViewTreeLifecycleOwner() ?: return
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) player?.pause()
            if (event == androidx.lifecycle.Lifecycle.Event.ON_DESTROY) stopVideo()
        }
        owner.lifecycle.addObserver(observer)
        observedLifecycle = owner.lifecycle
        lifecycleObserver = observer
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ImageViewHolder {
        val container = FrameLayout(parent.context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(android.graphics.Color.parseColor("#121212"))
        }

        val progressBar = ProgressBar(parent.context).apply {
            val size = (38f * resources.displayMetrics.uiDensity).toInt()
            layoutParams = FrameLayout.LayoutParams(
                size, size, Gravity.CENTER
            )
            elevation = (6f * resources.displayMetrics.uiDensity)
            isIndeterminate = true
            indeterminateDrawable = parent.context.createPinkProgressDrawable(36f)
            visibility = View.VISIBLE
        }

        val imageView = ImageView(parent.context).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

     //   container.addView(progressBar)

        val density = parent.resources.displayMetrics.uiDensity
        val playerView = androidx.media3.ui.PlayerView(parent.context).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            useController = false
            resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
            isClickable = false
            isFocusable = false
            visibility = View.GONE
        }
        container.addView(playerView)
        // Cover ABOVE the video: it hides only once the video has drawn its first frame.
        container.addView(imageView)

        // No play icon on video pages (Ajay, 2026-12-09): they autoplay and only a tap pauses.

        // Thin progress line at the bottom, same as a single feed video (2dp, white on 25% white).
        val progressTrack = FrameLayout(parent.context).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, (2 * density).toInt().coerceAtLeast(2), Gravity.BOTTOM
            )
            setBackgroundColor(android.graphics.Color.parseColor("#40FFFFFF"))
            visibility = View.GONE
        }
        val progressFill = View(parent.context).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(android.graphics.Color.WHITE)
            pivotX = 0f
            scaleX = 0f
        }
        progressTrack.addView(progressFill)
        container.addView(progressTrack)

        // Same size, place and look as the single feed video's mute button (30dp, 12dp in).
        val muteButton = ImageView(parent.context).apply {
            val size = (30 * density).toInt()
            layoutParams = FrameLayout.LayoutParams(size, size, Gravity.BOTTOM or Gravity.END).apply {
                val m = (12 * density).toInt()
                setMargins(m, m, m, m)
            }
            imageTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.WHITE)
            isClickable = true
            isFocusable = true
            setBackgroundResource(com.app.hihlo.R.drawable.bg_feed_mute_circle)
            val pad = (7 * density).toInt()
            setPadding(pad, pad, pad, pad)
            contentDescription = "Mute"
            visibility = View.GONE
        }
        container.addView(muteButton)

        // Same look as the single feed video's play icon (48dp dark circle, centred).
        val playIcon = ImageView(parent.context).apply {
            val size = (48 * density).toInt()
            layoutParams = FrameLayout.LayoutParams(size, size, Gravity.CENTER)
            setBackgroundResource(com.app.hihlo.R.drawable.bg_reel_play_circle)
            setImageResource(com.app.hihlo.R.drawable.ic_reel_play)
            val pad = (12 * density).toInt()
            setPadding(pad, pad, pad, pad)
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            visibility = View.GONE
        }
        container.addView(playIcon)

        // (Removed: every new page used to preload ALL carousel images at full camera
        //  resolution on the main thread, which caused jank while scrolling the feed.
        //  Neighbouring pages are now preloaded at display size in onBindViewHolder.)

        var holderRef: ImageViewHolder? = null
        val gestureDetector = android.view.GestureDetector(
            parent.context,
            object : android.view.GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean = true
                override fun onDoubleTap(e: MotionEvent): Boolean {
                    onDoubleTap?.invoke(e.x, e.y)
                    return true
                }

                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    // Video page: a tap plays / pauses, like the feed's single videos.
                    val position = holderRef?.bindingAdapterPosition ?: return true
                    if (items.getOrNull(position)?.isVideo == true) togglePlay(position)
                    return true
                }
            }
        )
        // On the page (not the photo), so taps still work while a video covers the photo.
        container.isClickable = true
        container.isFocusable = true
        container.setOnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
        }

        val holder = ImageViewHolder(
            container, imageView, progressBar, playerView, muteButton, progressTrack, progressFill, playIcon
        )
        holderRef = holder
        muteButton.setOnClickListener {
            // One mute setting for the whole feed, like Instagram: the feed's setter
            // also updates every other visible video and this carousel's icons.
            setMuted(!isMuted())
            refreshMute()
        }
        // Scrolled off screen / screen closed: stop this page's video.
        container.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                if (holder.bindingAdapterPosition == playingPosition &&
                    playingPosition != RecyclerView.NO_POSITION
                ) stopVideo()
            }
        })
        return holder
    }

    override fun onBindViewHolder(holder: ImageViewHolder, position: Int) {
        val item = items[position]
        holder.playerView.player = null
        holder.playerView.visibility = if (item.isVideo) View.VISIBLE else View.GONE
        holder.imageView.visibility = View.VISIBLE
        // Opaque cover on video pages, never a see-through black surface while loading.
        holder.imageView.setBackgroundColor(
            if (item.isVideo) android.graphics.Color.parseColor("#121212") else android.graphics.Color.TRANSPARENT
        )
        // First video pages of every carousel get their first chunk early, like the
        // next reel, so the first swipe is instant too.
        if (item.isVideo && position <= 1) {
            com.app.hihlo.utils.MediaStreaming.prefetch(holder.container.context, format(item.videoUrl ?: item.url))
        }
        // A neighbour that is already prepared shows its first frame right away.
        if (item.isVideo && position != playingPosition) slotFor(position)?.let { bindSurface(holder, it) }
        holder.muteButton.visibility = if (item.isVideo) View.VISIBLE else View.GONE
        holder.playIcon.visibility =
            if (item.isVideo && position == playingPosition && userPaused) View.VISIBLE else View.GONE
        holder.progressTrack.visibility = if (item.isVideo) View.VISIBLE else View.GONE
        if (position != playingPosition) setProgress(holder, 0f)
        val playWhenBound = item.isVideo && position == pendingPosition
        if (item.isVideo) updateMuteIcon(holder)
        holder.imageView.scaleType =
            if (item.isVideo) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
        com.app.hihlo.utils.VideoFrameCache.cancel(holder.imageView)
        if (item.isVideo && item.thumbnailUrl == null) {
            // No thumbnail from the API: first frame of the video.
            holder.imageView.setImageDrawable(null)
            Glide.with(holder.imageView).clear(holder.imageView)
            val maxSide = maxOf(targetWidth, targetHeight).takeIf { it > 0 } ?: 1080
            com.app.hihlo.utils.VideoFrameCache.load(
                holder.imageView,
                listOfNotNull(item.url, item.videoUrl).map { format(it) },
                maxSide
            )
            if (feedFocused && (position == playingPosition || playWhenBound)) play(position, holder)
            return
        }
        val url = if (item.isVideo) item.thumbnailUrl!! else item.url
        val formattedUrl = if (!url.startsWith("http://") && !url.startsWith("https://")) {
            "https://$url"
        } else {
            url
        }

     //   holder.progressBar.visibility = View.VISIBLE
        holder.progressBar.visibility = View.GONE
        val progressDrawable = holder.progressBar.context.createPinkProgressDrawable(36f)
        holder.progressBar.indeterminateDrawable = progressDrawable

        request(holder.imageView.context, formattedUrl, targetWidth, targetHeight)
            .priority(Priority.HIGH)
        //    .placeholder(progressDrawable)
            .transition(DrawableTransitionOptions.withCrossFade(150))
            .listener(object : RequestListener<Drawable> {
                override fun onLoadFailed(
                    e: GlideException?,
                    model: Any?,
                    target: Target<Drawable>?,
                    isFirstResource: Boolean
                ): Boolean {
                    holder.progressBar.visibility = View.GONE
                    return false
                }

                override fun onResourceReady(
                    resource: Drawable?,
                    model: Any?,
                    target: Target<Drawable>?,
                    dataSource: DataSource?,
                    isFirstResource: Boolean
                ): Boolean {
                    holder.progressBar.visibility = View.GONE
                    return false
                }
            })
            .into(holder.imageView)
        preloadNeighbours(holder.imageView.context, position)
        if (item.isVideo && feedFocused && (position == playingPosition || playWhenBound)) play(position, holder)
    }

    override fun getItemId(position: Int): Long = urls[position].hashCode().toLong()

    override fun getItemCount(): Int = urls.size
}
