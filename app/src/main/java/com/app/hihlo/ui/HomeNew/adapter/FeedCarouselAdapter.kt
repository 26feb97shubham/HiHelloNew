package com.app.hihlo.ui.HomeNew.adapter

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
        val progressFill: View
    ) : RecyclerView.ViewHolder(container)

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

    // ----- Video pages: one player for the whole carousel ------------------

    private var player: androidx.media3.exoplayer.ExoPlayer? = null
    private var playingPosition = RecyclerView.NO_POSITION
    private var userPaused = false
    /** The playing page's video has drawn its first frame (its cover can hide). */
    private var firstFrameShown = false
    private var attachedRecycler: RecyclerView? = null
    private var lifecycleObserver: androidx.lifecycle.LifecycleEventObserver? = null
    private var observedLifecycle: androidx.lifecycle.Lifecycle? = null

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
    fun focus(pager: View, position: Int) {
        val item = items.getOrNull(position)
        if (item?.isVideo != true) { stopVideo(); return }
        val p = player
        if (p != null && playingPosition == position) {
            if (!userPaused) {
                p.volume = if (isMuted()) 0f else 1f
                p.play()
            }
            return
        }
        onPageSelected(pager, position)
    }

    /** Screen paused / drawer open: keep the video loaded, just pause it. */
    fun pause() {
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
     * Leaves the playing page but KEEPS the player (and its decoder) alive, so the next
     * video page starts at once instead of building a new player (that was the black
     * screen on swipe). The player is only freed by [stopVideo].
     */
    private fun leavePage() {
        val old = playingPosition
        if (old == RecyclerView.NO_POSITION) return
        playingPosition = RecyclerView.NO_POSITION
        pendingPosition = RecyclerView.NO_POSITION
        stopProgress()
        player?.pause()
        holderAt(old)?.let { resetVideoPage(it) }
    }

    /** Swiped to [position]: a video page starts playing, anything else stops. */
    fun onPageSelected(pager: View, position: Int) {
        if (playingPosition != position) leavePage()
        val item = items.getOrNull(position) ?: return
        if (item.isVideo && pager.isShown) {
            userPaused = false
            play(position)
        }
    }

    private fun play(position: Int, bound: ImageViewHolder? = null) {
        val holder = bound ?: holderAt(position) ?: run { pendingPosition = position; return }
        pendingPosition = RecyclerView.NO_POSITION
        val item = items.getOrNull(position) ?: return
        val url = format(item.videoUrl ?: item.url)
        val ctx = holder.container.context
        // Same streaming setup as Reels: 1 MB range chunks through the disk cache, playback
        // starts after 0.5 s of video (the default waited for 2.5 s, shown as black), and a
        // low first rendition so the first frame comes fast.
        val p = player ?: androidx.media3.exoplayer.ExoPlayer.Builder(ctx.applicationContext)
            .setMediaSourceFactory(com.app.hihlo.utils.MediaStreaming.mediaSourceFactory(ctx))
            .setLoadControl(com.app.hihlo.utils.MediaStreaming.chunkedLoadControl())
            .setBandwidthMeter(com.app.hihlo.utils.MediaStreaming.bandwidthMeter(ctx))
            .build()
            .also { created ->
                created.repeatMode = androidx.media3.common.Player.REPEAT_MODE_ONE
                created.trackSelectionParameters = created.trackSelectionParameters
                    .buildUpon()
                    .setMaxVideoBitrate(2_500_000)
                    .build()
                created.addListener(object : androidx.media3.common.Player.Listener {
                    override fun onRenderedFirstFrame() {
                        // The cover (thumbnail / first frame) sits ON TOP of the video until
                        // the video really draws, so a swipe never shows a black surface.
                        firstFrameShown = true
                        holderAt(playingPosition)?.let { it.imageView.visibility = View.INVISIBLE }
                    }

                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        if (isPlaying) startProgress()
                    }
                })
                player = created
            }
        if (playingPosition != position) {
            // Swiped to (next or previous): always from the start, like Instagram.
            playingPosition = position
            firstFrameShown = false
            holder.imageView.visibility = View.VISIBLE
            p.setMediaItem(androidx.media3.common.MediaItem.fromUri(url))
            p.prepare()
            setProgress(holder, 0f)
        }
        p.volume = if (isMuted()) 0f else 1f
        holder.playerView.player = p
        holder.playerView.visibility = View.VISIBLE
        // Rebound while already playing: the frame is there, drop the cover.
        holder.imageView.visibility = if (firstFrameShown) View.INVISIBLE else View.VISIBLE
        prefetchVideos(ctx, position)
        updateMuteIcon(holder)
        holder.progressTrack.visibility = View.VISIBLE
        p.play()
        startProgress()
        watchLifecycle(holder.container)
    }

    /** Stops and frees the carousel's player (page change, scrolled away, screen left). */
    fun stopVideo() {
        if (player == null && playingPosition == RecyclerView.NO_POSITION && lifecycleObserver == null) return
        val position = playingPosition
        playingPosition = RecyclerView.NO_POSITION
        pendingPosition = RecyclerView.NO_POSITION
        stopProgress()
        holderAt(position)?.let { resetVideoPage(it) }
        player?.release()
        player = null
        firstFrameShown = false
        observedLifecycle?.let { lc -> lifecycleObserver?.let { lc.removeObserver(it) } }
        observedLifecycle = null
        lifecycleObserver = null
    }

    private fun togglePlay(position: Int) {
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
        } else {
            userPaused = false
            p.volume = if (isMuted()) 0f else 1f
            p.play()
            onUserPlay?.invoke()
        }
    }

    private fun resetVideoPage(holder: ImageViewHolder) {
        holder.playerView.player = null
        // Video pages keep their (empty) surface ready under the cover, so the next play
        // doesn't wait for a new surface.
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
            val size = (38f * resources.displayMetrics.density).toInt()
            layoutParams = FrameLayout.LayoutParams(
                size, size, Gravity.CENTER
            )
            elevation = (6f * resources.displayMetrics.density)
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

        val density = parent.resources.displayMetrics.density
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
            container, imageView, progressBar, playerView, muteButton, progressTrack, progressFill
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
        holder.muteButton.visibility = if (item.isVideo) View.VISIBLE else View.GONE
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
            if (position == playingPosition || playWhenBound) play(position, holder)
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
        if (item.isVideo && (position == playingPosition || playWhenBound)) play(position, holder)
    }

    override fun getItemId(position: Int): Long = urls[position].hashCode().toLong()

    override fun getItemCount(): Int = urls.size
}
