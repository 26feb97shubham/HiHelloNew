package com.app.hihlo.ui.reels.adapter
import com.app.hihlo.utils.uiDensity
import android.annotation.SuppressLint
import android.graphics.Outline
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.TextUtils
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.util.Log
import android.view.GestureDetector
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.RotateAnimation
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.utils.showFollowState
import com.app.hihlo.databinding.ItemReelBinding
import com.app.hihlo.model.home.response.Story
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.model.reel.response.Reel
import com.app.hihlo.model.staticModel.reelSideOptionsList
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.utils.createPinkProgressDrawable
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.HomeNew.adapter.PostsAdapter.CustomTypefaceSpan
import com.app.hihlo.utils.RTVariable
import com.app.hihlo.utils.UserDataManager
import android.graphics.Bitmap
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.request.RequestOptions
import com.bumptech.glide.Glide
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class ReelAdapter(
    private val currentUserId: String,
    private val reels: MutableList<Reel>,
    private val exoPlayer: ExoPlayer,
    private val followSelected: (Int, Int, Int) -> Unit,
    private val addReelSelected: (String) -> Unit,
    private val openSideOptions: (Int, Int, View) -> Unit,
    private val openProfile: (String) -> Unit,
    private val openStatus: (String, Int, View) -> Unit,
    private val shareReelSelected: (String) -> Unit,
    val from: String,
    private val getSelected: (Int, Int, Int, Int) -> Unit
) : RecyclerView.Adapter<ReelAdapter.ReelViewHolder>() {

    var currentPlayingPosition: Int = -1
    var currentViewHolder: ReelViewHolder? = null
    var adapterPosition: Int = 0
    private val storiesList: MutableList<Story> = mutableListOf()
    private var systemStatusBarHeight = 0
    private var systemNavBarHeight = 0
    var currentResizeMode: Int = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM

    /** Picture area inside each clip's frame (black bars excluded), by video url; see detectPictureRect. */
    private val pictureRectCache = HashMap<String, android.graphics.RectF>()

    /**
     * Black strip under the video (px). When the clip has the "Add comment..." bar under it,
     * the progress line sits in this strip, just below the video, not over it (Instagram).
     * In the profile tabs too, with more black above the video ([videoTopGapPx]).
     */
    private var videoBottomGapPx = 0
    private var videoTopGapPx = 0

    fun setVideoGaps(top: Int, bottom: Int) {
        if (videoTopGapPx == top && videoBottomGapPx == bottom) return
        videoTopGapPx = top
        videoBottomGapPx = bottom
        setVideoCardMargins(0, 0, 0, 0)
    }

    fun setSystemInsets(statusBarHeight: Int, navBarHeight: Int) {
        if (systemStatusBarHeight != statusBarHeight || systemNavBarHeight != navBarHeight) {
            systemStatusBarHeight = statusBarHeight
            systemNavBarHeight = navBarHeight
            notifyItemRangeChanged(0, reels.size)
        }
    }

    inner class ReelViewHolder(val binding: ItemReelBinding) : RecyclerView.ViewHolder(binding.root) {
        val playerView = binding.playerView
        val loader = binding.videoLoader

        init {
            applyCornerRadiusToViewHolder(this)
        }

        // Like Instagram (and the Home feed), short buffering is covered by the reel's
        // thumbnail; the spinner only appears if a reel is still stuck after a while.
        private val showLoaderRunnable = Runnable {
            loader.indeterminateDrawable = loader.context.createPinkProgressDrawable(42f)
            loader.visibility = View.VISIBLE
        }

        fun showLoader() {
            if (loader.visibility == View.VISIBLE) return
            loader.removeCallbacks(showLoaderRunnable)
            // Ajay 2026-12-16 (c198: "blink ki jagah progress bar"): while a still picture of the
            // clip is on the card (kept frame / first-frame poster / cover), nothing is shown
            // over it, like Instagram; the spinner only appears after a long real stall.
            val pictureShown = reelImageView.isVisible && reelImageView.alpha > 0f && reelImageView.drawable != null
            loader.postDelayed(showLoaderRunnable, if (pictureShown) LOADER_DELAY_OVER_PICTURE_MS else LOADER_DELAY_MS)
        }

        fun hideLoader() {
            loader.removeCallbacks(showLoaderRunnable)
            loader.visibility = View.GONE
        }
//        private val title = binding.title
        private val userName = binding.userName
        private val locationIcon = binding.locationIcon
        private val userLocation = binding.userLocation
        private val timeIcon = binding.timeIcon
        private val postTime = binding.postTime
        private val captionCollapsed = binding.captionCollapsed
        private val moreLessText = binding.moreLessText
        private val captionExpanded = binding.captionExpanded
        private val lessText = binding.lessText
//        private val addReelButton = binding.addReelButton
        private val sideOptions = binding.sideOptions
        private val userImageCardView = binding.userImageCardView
        private val userImage = binding.userImage
        private val nameLayout = binding.nameLayout
        private val onlineStatusImage = binding.onlineStatusImage
        val cardReelContainer = binding.cardReelContainer
        private val captionContainer = binding.captionContainer
        val muteUnmuteIcon = binding.muteUnmuteIcon
        val muteVolumeButton = binding.muteVolumeButton
        /** Paused state: rotate + play + speaker, centred (Ajay reference 2026-12-09). */
        private val pausedOverlay = binding.pausedOverlay
        private val rotateButton = binding.rotateButton
        /** True while the rotate button has turned the video sideways (landscape view). */
        var isRotated = false
            private set

        /**
         * Where the real picture sits inside the video frame (0..1 of the frame as shown), found
         * at the rotate tap; null = the whole frame. See [detectPictureRect].
         */
        private var rotatedPicture: android.graphics.RectF? = null

        /** Re-reads the picture area when it could not be read at the tap (frame not drawn yet). */
        private var pictureRetries = 0
        private val pictureRetryRunnable = Runnable { retryPictureRect() }

        init {
            // Ajay 2026-12-15 (rotate still wrong): the rotated box was sized once, from the card
            // size at the tap. When the card changes size afterwards (comment sheet opens and
            // shrinks it, margins / insets change), the turned video kept the old box and spilled
            // out or was cut. Now the box is re-fitted whenever the card's size changes.
            cardReelContainer.addOnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
                if (isRotated && (r - l != oldR - oldL || b - t != oldB - oldT)) {
                    cardReelContainer.post { if (isRotated) refitRotatedBox() }
                }
            }
        }
        private val reelImageView = binding.reelImageView
        private val userDetailsLayout = binding.userDetailsLayout
        private val repostLayout = binding.repostLayout
        /** True when the bound clip is a repost, so the repost header takes the creator row's place. */
        var hasRepost = false
            private set
        val followButtonLayout = binding.followButtonLayout
        val shadowLayerLayout = binding.shadowLayerLayout
        val followButtonText = binding.followButtonText
        val sideOptionsRecycler = binding.sideOptionsRecycler
        val shareReel = binding.shareReel
        val heartOverlay = binding.heartOverlay
        val likeAnimationView = binding.likeAnimationView
        val videoTouchArea = binding.videoTouchArea
        val reelProgressBar = binding.reelProgressBar
        var sideOptionAdapter:SideOptionsAdapter?=null


        private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
        private var muteIconJob: Job? = null
        private var muteIconJob2: Job? = null

        private val playerListener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (bindingAdapterPosition != currentPlayingPosition) return
                // The shared player now reports THIS clip's own size.
                if (videoSize.width > 0 && videoSize.height > 0) ownSizeKnown = true
                com.app.hihlo.utils.ClipSizeLog.d("clip $bindingAdapterPosition video size ${videoSize.width}x${videoSize.height}")
                playerView.resizeMode = if (isRotated) {
                    androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                } else {
                    normalResizeMode()
                }
                // Rotated before the size was known (or a new size): re-fit the box to the real
                // video. Only when the box really changes, so a quality switch with the same
                // shape doesn't cut a running rotate animation.
                if (isRotated && videoSize.width > 0 && videoSize.height > 0) {
                    refitRotatedBox()
                }
                if (videoSize.width > 0 && videoSize.height > 0) {
                    currentVideoShape()?.let {
                        com.app.hihlo.utils.ClipSizeCache.put(itemView.context, sizeKey, it.first, it.second)
                    }
                    fitCoverNow()
                }
                applyCornerRadiusToViewHolder(this@ReelViewHolder)
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (bindingAdapterPosition != currentPlayingPosition) return

                when (state) {
                    Player.STATE_BUFFERING -> {
                        showLoader()
                    }
                    Player.STATE_READY -> {
                        revealVideo()
                    }
                    Player.STATE_ENDED -> {
                        exoPlayer.seekTo(0)
                        exoPlayer.play()
                    }

                    Player.STATE_IDLE -> {
                    }
                }
            }

            override fun onRenderedFirstFrame() {
                // The first frame is drawn only after the player reported this clip's size,
                // so its final size is known here for sure.
                if (bindingAdapterPosition == currentPlayingPosition) onFirstFrameRendered()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (bindingAdapterPosition == currentPlayingPosition && isPlaying) {
                    muteIconJob?.cancel()
                    showPausedUi(false)
                    revealVideo()
                }
            }
        }


        @OptIn(UnstableApi::class)
        fun bind(reel: Reel, isCurrent: Boolean, adapter_position: Int) {
            sizeKey = reel.playback_url?.takeIf { it.isNotBlank() } ?: reel.assetUrl
            isVideoReel = reel.assetType != "I"
            usingLastFrame = false
            coverIsVideoFrame = false
            //RTVariable.REELS_POSITION = adapterPosition
            if (from=="profile"){
//                addReelButton.alpha = 0.5f
                if (reel.creatorId== Preferences.getCustomModelPreference<LoginResponse>(userLocation.context, LOGIN_DATA)?.payload?.userId) userLocation.isVisible=false else userLocation.isVisible=true
                Log.e("LOCATION", "LOCATION>>>${ reel.creator.city}, ${reel.creator.country}")
                val loginData = Preferences.getCustomModelPreference<LoginResponse>(userLocation.context, LOGIN_DATA)?.payload
                val isOwnReel = reel.creatorId == loginData?.userId
                val locStr = listOfNotNull(
                    reel.creator.city?.takeIf { it.isNotBlank() && it != "null" }
                        ?: if (isOwnReel) loginData?.city?.takeIf { it.isNotBlank() && it != "null" } else null,
                    reel.creator.country?.takeIf { it.isNotBlank() && it != "null" }
                        ?: if (isOwnReel) loginData?.country?.takeIf { it.isNotBlank() && it != "null" } else null
                ).joinToString(", ")
                if (locStr.isNotEmpty()) {
                    locationIcon.visibility = android.view.View.VISIBLE
                    userLocation.visibility = android.view.View.VISIBLE
                    userLocation.text = com.app.hihlo.utils.PlaceName.pretty(locStr)
                } else {
                    locationIcon.visibility = android.view.View.GONE
                    userLocation.visibility = android.view.View.GONE
                }
                
                val timeStr = com.app.hihlo.utils.TimeUtils.getRelativeTime(reel.createdAt)
                if (timeStr.isNotEmpty()) {
                    timeIcon.visibility = android.view.View.VISIBLE
                    postTime.visibility = android.view.View.VISIBLE
                    postTime.text = timeStr
                } else {
                    timeIcon.visibility = android.view.View.GONE
                    postTime.visibility = android.view.View.GONE
                }
            }else{
                Log.e("LOCATION", "LOCATION>>>${ reel.creator.city}, ${reel.creator.country}")
                val loginData2 = Preferences.getCustomModelPreference<LoginResponse>(userLocation.context, LOGIN_DATA)?.payload
                val isOwnReel2 = reel.creatorId == loginData2?.userId
                val locStr2 = listOfNotNull(
                    reel.creator.city?.takeIf { it.isNotBlank() && it != "null" }
                        ?: if (isOwnReel2) loginData2?.city?.takeIf { it.isNotBlank() && it != "null" } else null,
                    reel.creator.country?.takeIf { it.isNotBlank() && it != "null" }
                        ?: if (isOwnReel2) loginData2?.country?.takeIf { it.isNotBlank() && it != "null" } else null
                ).joinToString(", ")
                if (locStr2.isNotEmpty()) {
                    locationIcon.visibility = android.view.View.VISIBLE
                    userLocation.visibility = android.view.View.VISIBLE
                    userLocation.text = com.app.hihlo.utils.PlaceName.pretty(locStr2)
                } else {
                    locationIcon.visibility = android.view.View.GONE
                    userLocation.visibility = android.view.View.GONE
                }
                
                val timeStr = com.app.hihlo.utils.TimeUtils.getRelativeTime(reel.createdAt)
                if (timeStr.isNotEmpty()) {
                    timeIcon.visibility = android.view.View.VISIBLE
                    postTime.visibility = android.view.View.VISIBLE
                    postTime.text = timeStr
                } else {
                    timeIcon.visibility = android.view.View.GONE
                    postTime.visibility = android.view.View.GONE
                }
//                addReelButton.alpha = 1f
            }
            userName.text = reel.creator.name
//            caption.text = reel.caption
            Glide.with(itemView.context).load(reel.creator.profileImage).placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder).into(userImage)
            val story = storiesList?.find { story -> story.user_id == reel.creatorId }
            userImageCardView.background =
                if(reel.creator.isStoryUploaded==1){
                    /*val padding = 6.toPx(root.context)
                    userImageCardView.setPadding(
                        padding,
                        padding,
                        padding,
                        padding
                    )
                    val sizeInDp = 42
                    val scale = root.context.resources.displayMetrics.uiDensity
                    val sizeInPx = (sizeInDp * scale).toInt()
                    val params = innerCard.layoutParams
                    params.width = sizeInPx
                    params.height = sizeInPx
                    innerCard.layoutParams = params */
                    if (com.app.hihlo.utils.StorySeen.isUnseen(story)) {
                        itemView.context.resources.getDrawable(R.drawable.gredient_circle, null)
                    } else {
                        itemView.context.resources.getDrawable(R.drawable.gredient_circle_black, null)
                    }
                }else{
                    /*userImageCardView.setPadding(0, 0, 0, 0)
                    val sizeInDp = 55
                    val scale = root.context.resources.displayMetrics.uiDensity
                    val sizeInPx = (sizeInDp * scale).toInt()
                    val params = innerCard.layoutParams
                    params.width = sizeInPx
                    params.height = sizeInPx
                    innerCard.layoutParams = params */
                    itemView.context.resources.getDrawable(R.drawable.gredient_circle_transparent, null)
                }
            // Ajay (2026-12-09): after Follow the button goes away (no "Following").
            if (reel.creatorId.toString() == currentUserId || reel.isFollowing == 1){
                followButtonLayout.isVisible = false
            }else{
                // Recycled holders may come from the user's own reel, so show it again.
                followButtonLayout.isVisible = true
                followButtonText.showFollowState(false)
            }
            when (reel.creator.user_live_status) {
                "1" -> onlineStatusImage.setImageResource(R.drawable.online_status_green)
                "2", "3" -> onlineStatusImage.setImageResource(R.drawable.offline_status_red)
//                "3" -> onlineStatusImage.setImageResource(R.drawable.busy_status)
            }
            followButtonLayout.setOnClickListener {
                if (reel.isFollowing!=1){
//                    localFollowList.add(reel.creatorId)
                    updateFollowingStatus(reel.creatorId, 1)
                    followSelected(reel.creatorId, position, 2)
                }else{
                    updateFollowingStatus(reel.creatorId, 2)
                    followSelected(reel.creatorId, position, 1)
                }
            }
            val dpClickListener = View.OnClickListener {
                RTVariable.USER_ID = reel.creatorId.toString()
                openStatus(reel.creatorId.toString(), reel.creator.isStoryUploaded, userImage)
            }
            userImage.setOnClickListener(dpClickListener)
            userImageCardView.setOnClickListener(dpClickListener)

            val nameClickListener = View.OnClickListener {
                RTVariable.USER_ID = reel.creatorId.toString()
                openProfile(reel.creatorId.toString())
            }
            userName.setOnClickListener(nameClickListener)

            // Blank space in user details area (below name, country, date timestamp) does nothing (no profile, no status, no play/pause)
            nameLayout.setOnClickListener(null)
            userLocation.setOnClickListener(null)
            locationIcon.setOnClickListener(null)
            postTime.setOnClickListener(null)
            timeIcon.setOnClickListener(null)
            userDetailsLayout.setOnClickListener { /* no-op */ }
            bindReposter(reel)

            val density = itemView.resources.displayMetrics.uiDensity
            val dynamicTopMargin = if (systemStatusBarHeight > 0) {
                systemStatusBarHeight + (10f * density).toInt()
            } else {
                (44f * density).toInt()
            }
            shareReel.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = dynamicTopMargin
            }
            videoTouchArea.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = dynamicTopMargin + (30f * density).toInt()
            }

            /*shareReel.setOnClickListener {
                shareReelSelected(reel.assetUrl)
            }*/

            shareReel.setOnClickListener {
                shareReelSelected(reel.mediaUrl())
            }

            val lp = cardReelContainer.layoutParams as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams
            if (lp != null && (lp.topMargin != videoTopGapPx || lp.bottomMargin != videoBottomGapPx || lp.leftMargin != 0 || lp.rightMargin != 0)) {
                lp.topMargin = videoTopGapPx
                lp.bottomMargin = videoBottomGapPx
                lp.leftMargin = 0
                lp.rightMargin = 0
                cardReelContainer.layoutParams = lp
            }

            if (!reel.caption.isNullOrEmpty()) {
                val fullText = reel.caption
                captionContainer.visibility = View.VISIBLE
                captionCollapsed.text = fullText
                captionCollapsed.maxLines = 1
                captionCollapsed.ellipsize = TextUtils.TruncateAt.END
                captionCollapsed.visibility = View.VISIBLE
                captionExpanded.visibility = View.GONE
                moreLessText.visibility = View.GONE
                lessText.visibility = View.GONE
                shadowLayerLayout.visibility = View.GONE

                val openMoreAction = View.OnClickListener {
                    getSelected(11, reel.id, position, reel.isLiked)
                }
                moreLessText.setOnClickListener(openMoreAction)
                lessText.setOnClickListener(openMoreAction)
                captionCollapsed.setOnClickListener(openMoreAction)
                captionContainer.setOnClickListener(openMoreAction)

                val hasNewlines = fullText.contains("\n")
                if (hasNewlines) {
                    moreLessText.visibility = View.VISIBLE
                }

                captionCollapsed.post {
                    val layout = captionCollapsed.layout
                    if (layout != null) {
                        val isTruncated = hasNewlines || layout.lineCount > 1 || (layout.lineCount == 1 && layout.getEllipsisCount(0) > 0)
                        moreLessText.visibility = if (isTruncated) View.VISIBLE else View.GONE
                    }
                }
            } else {
                captionContainer.visibility = View.GONE
                captionCollapsed.text = ""
                captionExpanded.text = ""
                captionCollapsed.setOnClickListener(null)
                captionContainer.setOnClickListener(null)
                moreLessText.setOnClickListener(null)
                lessText.setOnClickListener(null)
                moreLessText.visibility = View.GONE
                lessText.visibility = View.GONE
                shadowLayerLayout.visibility = View.GONE
            }

            playerView.useController = false
            playerView.resizeMode = currentResizeMode

            val gestureDetector = GestureDetector(
                itemView.context,
                object : GestureDetector.SimpleOnGestureListener() {
                    override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                        setPlayerViewClick(muteUnmuteIcon, false, adapterPosition)
                        return true
                    }

                    override fun onDoubleTap(e: MotionEvent): Boolean {
                        likeAnimationView.playAt(e.x, e.y)
                        if (reels[position].isLiked != 1) {
                            getSelected(0, reel.id, position, reels[position].isLiked)
                        }
                        return true
                    }
                }
            )

            // Pinch zoom like Instagram Reels (Ajay 2026-12-14): the whole video card follows
            // the two fingers (scale around the pinch point + pan with it) and springs back to
            // its original size when the fingers lift. See [pinchZoom].
            resetZoom(animated = false)

            val touchListener = View.OnTouchListener { _, event ->
                val zooming = pinchZoom(event)
                if (zooming) {
                    // Drop any pending tap / double tap so a pinch never pauses or likes.
                    if (!tapCancelled) {
                        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                        gestureDetector.onTouchEvent(cancel)
                        cancel.recycle()
                        tapCancelled = true
                    }
                } else if (!pinchHappened) {
                    gestureDetector.onTouchEvent(event)
                }
                true
            }
            // Only set touch on videoTouchArea (the designated center green-bordered box area)
            // so top bar, side action buttons, and bottom user details do NOT trigger play/pause.
            videoTouchArea.setOnTouchListener(touchListener)

            Glide.with(itemView.context).clear(reelImageView)
            reelImageView.setImageDrawable(null)

            if (reel.assetType == "I") {
                reelImageView.isVisible = true
                reelImageView.alpha = 1f
                playerView.isVisible = false
                hideLoader()
                Glide.with(itemView.context)
                    .load(reel.assetUrl)
                    .listener(object : com.bumptech.glide.request.RequestListener<android.graphics.drawable.Drawable> {
                        override fun onLoadFailed(e: com.bumptech.glide.load.engine.GlideException?, model: Any?, target: com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable>, isFirstResource: Boolean): Boolean = false
                        override fun onResourceReady(resource: android.graphics.drawable.Drawable, model: Any, target: com.bumptech.glide.request.target.Target<android.graphics.drawable.Drawable>?, dataSource: com.bumptech.glide.load.DataSource, isFirstResource: Boolean): Boolean {
                            fitCover()
                            return false
                        }
                    })
                    .into(reelImageView)
            } else {
                // Video reel: ALWAYS load video thumbnail / preview frame into reelImageView with zoom/centerCrop
                reelImageView.isVisible = true
                reelImageView.alpha = 1f

                val loadVideoFrameThumbnail = {
                    Glide.with(itemView.context)
                        .asBitmap()
                        //.load(reel.assetUrl)
                        .load(reel.playback_url)
                        .apply(
                            RequestOptions()
                                .frame(1_000_000)
                                .diskCacheStrategy(DiskCacheStrategy.ALL)
                        )
                        .listener(object : com.bumptech.glide.request.RequestListener<Bitmap> {
                            override fun onLoadFailed(
                                e: com.bumptech.glide.load.engine.GlideException?,
                                model: Any?,
                                target: com.bumptech.glide.request.target.Target<Bitmap>,
                                isFirstResource: Boolean
                            ): Boolean {
                                // Fallback to frame 0 if video is shorter than 1s
                                itemView.post {
                                    Glide.with(itemView.context)
                                        .asBitmap()
                                        //.load(reel.assetUrl)
                                        .load(reel.playback_url)
                                        .apply(
                                            RequestOptions()
                                                .frame(0)
                                                .diskCacheStrategy(DiskCacheStrategy.ALL)
                                        )
                                        .listener(object : com.bumptech.glide.request.RequestListener<Bitmap> {
                                            override fun onLoadFailed(e2: com.bumptech.glide.load.engine.GlideException?, m2: Any?, t2: com.bumptech.glide.request.target.Target<Bitmap>, f2: Boolean): Boolean = false
                                            override fun onResourceReady(res: Bitmap, m2: Any, t2: com.bumptech.glide.request.target.Target<Bitmap>?, d2: com.bumptech.glide.load.DataSource, f2: Boolean): Boolean {
                                                fitCover()
                                                return false
                                            }
                                        })
                                        .into(reelImageView)
                                }
                                return false
                            }
                            override fun onResourceReady(
                                resource: Bitmap,
                                model: Any,
                                target: com.bumptech.glide.request.target.Target<Bitmap>?,
                                dataSource: com.bumptech.glide.load.DataSource,
                                isFirstResource: Boolean
                            ): Boolean {
                                fitCover()
                                return false
                            }
                        })
                        .into(reelImageView)
                }

                // Cover order: 1) this clip's own FIRST frame, kept when it last started (Ajay
                // 2026-12-17: a clip you come back to starts from the beginning), 2) Bunny Stream's own
                // thumbnail.jpg, which is a frame OF THE VIDEO in the video's own shape, 3) the
                // uploaded cover picture (may be another shape), 4) a frame read from the file.
                coverIsVideoFrame = false
                usingLastFrame = false
                val last = LastFrame.firstFor(sizeKey)
                if (last != null) {
                    usingLastFrame = true
                    coverIsVideoFrame = true
                    reelImageView.setImageBitmap(last.bitmap)
                    showLastFrame(last)
                } else {
                    val candidates = ArrayList<Pair<String, Boolean>>() // url to isVideoFrame
                    bunnyThumbOf(reel.playback_url)?.let { candidates += it to true }
                    reel.thumbnail?.trim()?.takeIf { it.isNotEmpty() && it != "null" }?.let { candidates += it to false }
                    com.app.hihlo.utils.CoverPhotoCache.getCover(itemView.context, reel.playback_url)
                        ?.takeIf { it.isNotBlank() }?.let { candidates += it to false }
                    loadCoverFrom(candidates, 0) { loadVideoFrameThumbnail() }
                }

                if (isCurrent) {
                    playerView.isVisible = true
                    if (exoPlayer.isPlaying || exoPlayer.playbackState == Player.STATE_READY) {
                        // Already playing this clip: keep it on screen, in its posted size.
                        revealVideo(sizeSure = true)
                    } else if (playerView.alpha != 1f) {
                        playerView.alpha = 0f
                        showLoader()
                    }
                    playerView.setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                    if (playerView.player != exoPlayer) {
                        attachPlayer()
                    }
                    currentViewHolder = this
                } else {
                    detachPlayer()
                    playerView.isVisible = false
                    playerView.alpha = 0f
                    hideLoader()
                    userDetailsLayout.isVisible = true
                    sideOptionsRecycler.isVisible = true
                }
            }
            sideOptionAdapter = SideOptionsAdapter(reelSideOptionsList, reel.id, adapterPosition, reels[position].isLiked, from, reels[position].creatorId, currentUserId, reels[position].likesCount, reels[position].commentsCount,
                com.app.hihlo.ui.repost.RepostSheet.Target(
                    // A Home feed video opened here is a POST (like uses like-posts too).
                    kind = if (from == "homeVideo") com.app.hihlo.ui.repost.RepostSheet.KIND_POST
                        else com.app.hihlo.ui.repost.RepostSheet.KIND_CLIP,
                    id = reel.id,
                    // Gson can leave these null despite the non-null types.
                    creatorName = (reel.creator?.name as String?)?.takeIf { it.isNotBlank() }
                        ?: (reel.creator?.username as String?),
                    creatorImage = reel.creator?.profileImage as String?,
                    mediaUrl = reel.thumbnail?.takeIf { it.isNotBlank() } ?: (reel.assetUrl as String?),
                    caption = reel.caption,
                    creatorLocation = listOfNotNull(
                        reel.creator?.city?.trim()?.takeIf { it.isNotEmpty() && it != "null" },
                        reel.creator?.country?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
                    ).joinToString(", "),
                    // The Clip screen always shows the tick next to the creator's name.
                    creatorVerified = true
                ),
                reels[position]
            ) {
                if (it == 0 && reels[position].isLiked != 1) {
                    likeAnimationView.playAt()
                }
                getSelected(it, reel.id, position, reels[position].isLiked)
            }
            sideOptionsRecycler.adapter = sideOptionAdapter

            val isMuted = UserDataManager.isReelMute(itemView.context)
            exoPlayer.volume = if (isMuted) 0f else 1f
            muteVolumeButton.setImageResource(speakerIcon(isMuted))
            muteVolumeButton.setOnClickListener {
                checkVolume(exoPlayer, muteVolumeButton)
            }
            muteUnmuteIcon.setOnClickListener {
                setPlayerViewClick(muteUnmuteIcon, false, adapterPosition)
            }
            setRotated(false)
            rotateButton.setOnClickListener { toggleRotation() }
            sideOptions.setOnClickListener {
                openSideOptions(reel.id, position, sideOptions)
            }
            showPausedUi(UserDataManager.isPaused(itemView.context) || !exoPlayer.playWhenReady)

            reelProgressBar.setProgressRatio(0f)
            reelProgressBar.onScrubStart = { ratio ->
                val duration = exoPlayer.duration
                if (duration > 0) {
                    val targetMs = (ratio * duration).toLong()
                    exoPlayer.seekTo(targetMs)
                }
            }
            reelProgressBar.onScrub = { ratio ->
                val duration = exoPlayer.duration
                if (duration > 0) {
                    val targetMs = (ratio * duration).toLong()
                    exoPlayer.seekTo(targetMs)
                }
            }
            reelProgressBar.onScrubEnd = { ratio ->
                val duration = exoPlayer.duration
                if (duration > 0) {
                    val targetMs = (ratio * duration).toLong()
                    exoPlayer.seekTo(targetMs)
                    if (exoPlayer.playWhenReady) {
                        exoPlayer.play()
                    }
                }
            }
        }
        // Image post -> asset_url, video post -> playback_url (falls back to asset_url if HLS isn't ready)
        fun Reel.mediaUrl(): String =
            if (assetType == "I") assetUrl
            else (playback_url?.takeIf { it.isNotBlank() } ?: assetUrl)

        /**
         * Reposted clip (Ajay 2026-12-26): who reposted it and its creator in one header, in
         * place of the creator's row. Normal row when the server sends no name.
         */
        private fun bindReposter(reel: Reel) {
            val by = reel.repostedBy?.takeIf { com.app.hihlo.ui.repost.RepostHeader.nameOf(it) != null }
            hasRepost = by != null
            repostLayout.isVisible = hasRepost
            userImageCardView.isInvisible = hasRepost
            nameLayout.isInvisible = hasRepost
            onlineStatusImage.isInvisible = hasRepost ||
                reel.creator.user_live_status == com.app.hihlo.ui.HomeNew.FeedSources.LIVE_UNKNOWN
            if (by == null) return
            followButtonLayout.isVisible = false
            fun open(userId: String) {
                RTVariable.USER_ID = userId
                openProfile(userId)
            }
            com.app.hihlo.ui.repost.RepostHeader.bind(
                binding.repostWho, by,
                com.app.hihlo.ui.repost.RepostHeader.Author(
                    // The Clip screen always shows the tick next to the creator's name.
                    reel.creatorId, reel.creator.name, reel.creator.profileImage, verified = true, reel.creator.user_live_status
                ),
                com.app.hihlo.utils.TimeUtils.getRelativeTime(reel.createdAt),
                openReposter = { by.user_id?.let { open(it.toString()) } },
                openAuthor = { open(reel.creatorId.toString()) }
            )
        }

        fun setControlsVisibility(visible: Boolean, animate: Boolean = true) {
            val targetAlpha = if (visible) 1f else 0f
            val duration = if (animate) 180L else 0L

            userDetailsLayout.animate().cancel()
            sideOptionsRecycler.animate().cancel()
            sideOptions.animate().cancel()
            shareReel.animate().cancel()
            reelProgressBar.animate().cancel()
            shadowLayerLayout.animate().cancel()

            controlsShown = visible
            if (!visible) rotateButton.visibility = View.GONE
            if (visible) {
                updateRotateButton()
                userDetailsLayout.visibility = View.VISIBLE
                sideOptionsRecycler.visibility = View.VISIBLE
                sideOptions.visibility = View.VISIBLE
                shareReel.visibility = View.VISIBLE
                reelProgressBar.visibility = View.VISIBLE
                videoTouchArea.visibility = View.VISIBLE
            }

            if (duration > 0) {
                userDetailsLayout.animate().alpha(targetAlpha).setDuration(duration).withEndAction {
                    if (!visible) userDetailsLayout.visibility = View.GONE
                }.start()
                sideOptionsRecycler.animate().alpha(targetAlpha).setDuration(duration).withEndAction {
                    if (!visible) sideOptionsRecycler.visibility = View.GONE
                }.start()
                sideOptions.animate().alpha(targetAlpha).setDuration(duration).withEndAction {
                    if (!visible) sideOptions.visibility = View.GONE
                }.start()
                shareReel.animate().alpha(targetAlpha).setDuration(duration).withEndAction {
                    if (!visible) shareReel.visibility = View.GONE
                }.start()
                reelProgressBar.animate().alpha(targetAlpha).setDuration(duration).withEndAction {
                    if (!visible) reelProgressBar.visibility = View.GONE
                }.start()
                if (!visible) {
                    videoTouchArea.visibility = View.GONE
                    shadowLayerLayout.visibility = View.GONE
                    pausedOverlay.visibility = View.GONE
                }
            } else {
                userDetailsLayout.alpha = targetAlpha
                sideOptionsRecycler.alpha = targetAlpha
                sideOptions.alpha = targetAlpha
                shareReel.alpha = targetAlpha
                reelProgressBar.alpha = targetAlpha
                if (!visible) {
                    userDetailsLayout.visibility = View.GONE
                    sideOptionsRecycler.visibility = View.GONE
                    sideOptions.visibility = View.GONE
                    shareReel.visibility = View.GONE
                    reelProgressBar.visibility = View.GONE
                    videoTouchArea.visibility = View.GONE
                    shadowLayerLayout.visibility = View.GONE
                    pausedOverlay.visibility = View.GONE
                }
            }
        }

        // ---- Pinch zoom (Instagram style) -------------------------------------------------
        // Why the old zoom stuttered and stuck: it scaled playerView from a ScaleGestureDetector
        // without telling the ViewPager2 to stop intercepting, so any vertical drift of the
        // fingers let the pager steal the gesture (ACTION_CANCEL: zoom froze mid-way and the
        // page twitched). The scale was also applied around the view centre with no pan, and
        // nothing ever reset it on release.
        private var pinchHappened = false
        private var tapCancelled = false
        private var pinchActive = false
        private var pinchStartScale = 1f
        private var pinchStartDist = 0f
        private var pinchContentX = 0f
        private var pinchContentY = 0f

        private fun pointerInContainer(event: MotionEvent, index: Int): Pair<Float, Float> {
            val area = binding.videoTouchArea
            return Pair(
                event.getX(index) + area.left - cardReelContainer.left,
                event.getY(index) + area.top - cardReelContainer.top
            )
        }

        private fun pinchMetrics(event: MotionEvent): Triple<Float, Float, Float> {
            val (x0, y0) = pointerInContainer(event, 0)
            val (x1, y1) = pointerInContainer(event, 1)
            val dist = kotlin.math.hypot(x1 - x0, y1 - y0)
            return Triple((x0 + x1) / 2f, (y0 + y1) / 2f, dist)
        }

        /** Returns true while a two-finger zoom owns the touch. */
        fun pinchZoom(event: MotionEvent): Boolean {
            val c = cardReelContainer
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pinchHappened = false
                    tapCancelled = false
                    pinchActive = false
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (event.pointerCount == 2) {
                        c.animate().cancel()
                        // The pager must not take the gesture while two fingers are down.
                        itemView.parent?.requestDisallowInterceptTouchEvent(true)
                        c.pivotX = 0f
                        c.pivotY = 0f
                        val (fx, fy, dist) = pinchMetrics(event)
                        pinchStartScale = c.scaleX
                        pinchStartDist = dist.coerceAtLeast(1f)
                        // The video point under the fingers stays under the fingers.
                        pinchContentX = (fx - c.translationX) / pinchStartScale
                        pinchContentY = (fy - c.translationY) / pinchStartScale
                        pinchActive = true
                        pinchHappened = true
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (pinchActive && event.pointerCount >= 2) {
                        val (fx, fy, dist) = pinchMetrics(event)
                        val scale = (pinchStartScale * dist / pinchStartDist).coerceIn(1f, MAX_ZOOM)
                        c.scaleX = scale
                        c.scaleY = scale
                        c.translationX = fx - scale * pinchContentX
                        c.translationY = fy - scale * pinchContentY
                    }
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    if (pinchActive && event.pointerCount <= 2) {
                        pinchActive = false
                        resetZoom(animated = true)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (pinchHappened) resetZoom(animated = true)
                    pinchActive = false
                    itemView.parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            return pinchActive
        }

        /** Back to the original size; animated = smooth spring back like Instagram. */
        fun resetZoom(animated: Boolean) {
            val c = cardReelContainer
            c.animate().cancel()
            c.pivotX = 0f
            c.pivotY = 0f
            if (!animated) {
                c.scaleX = 1f; c.scaleY = 1f; c.translationX = 0f; c.translationY = 0f
                return
            }
            c.animate()
                .scaleX(1f).scaleY(1f).translationX(0f).translationY(0f)
                .setDuration(280)
                .setInterpolator(android.view.animation.DecelerateInterpolator(1.8f))
                .start()
        }

        /** Shows / hides the centred paused controls (rotate, play, speaker). */
        fun showPausedUi(show: Boolean) {
            if (show) updateMuteIcon()
            pausedOverlay.isVisible = show
            updateRotateButton()
        }

        /** False while the Clip controls are hidden (setControlsVisibility(false)). */
        private var controlsShown = true

        /**
         * Ajay 2026-12-16: the rotate button sits at the bottom left. Upright clip = expand
         * arrows, only with the paused controls. Turned clip = collapse arrows in the same place,
         * always showing, and a tap brings the normal Clip back.
         */
        private fun updateRotateButton() {
            rotateButton.setImageResource(if (isRotated) R.drawable.ic_clip_collapse else R.drawable.ic_clip_expand)
            rotateButton.isVisible = controlsShown && (isRotated || pausedOverlay.isVisible)
        }

        private fun speakerIcon(isMuted: Boolean): Int =
            // Same speaker icons as Home post videos and Story (Ajay 2026-12-09).
            if (isMuted) R.drawable.mute_icon else R.drawable.un_mute_icon

        /**
         * Rotate button: turns the video 90 degrees so a landscape clip fills the screen
         * sideways; tap again to go back. Resets whenever the holder binds a clip.
         */
        fun setRotated(rotated: Boolean) {
            setRotatedInternal(rotated, animated = false)
            updateRotateButton()
        }

        /**
         * Rotate button tap (Ajay 2026-12-14): the video turns smoothly, keeping its own
         * aspect ratio, and ends at full size: the box becomes screen-height x screen-width,
         * the video fits inside it (FIT, no crop) and the box is turned 90 degrees, so a
         * landscape clip fills the whole screen sideways. Before, it jumped and could stay
         * at the size it had before rotating (zoom was not reset, and resize mode was applied
         * before the new box was measured).
         */
        fun toggleRotation() {
            setRotatedInternal(!isRotated, animated = true)
            updateRotateButton()
        }

        private fun setRotatedInternal(rotated: Boolean, animated: Boolean) {
            com.app.hihlo.utils.ClipSizeLog.d("clip $bindingAdapterPosition rotate=$rotated animated=$animated")
            resetZoom(animated = false)
            playerView.animate().cancel()
            val lp = playerView.layoutParams as? android.widget.FrameLayout.LayoutParams ?: return
            val w = cardReelContainer.width
            val h = cardReelContainer.height
            if (rotated) {
                if (w <= 0 || h <= 0) {
                    isRotated = false
                    return
                }
                isRotated = true
                playerView.resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                // The cover picture is not turned: once the video is on screen it must go,
                // or the upright cover stays over the turned video.
                if (playerView.alpha > 0f && reelImageView.isVisible) {
                    reelImageView.animate().cancel()
                    reelImageView.isVisible = false
                }
                // Found once per rotate tap, while the clip is still upright and on screen.
                // Ajay 2026-12-15 (second recording): this read sometimes failed at the tap, the
                // whole 9:16 frame was then fitted and a 16:9 clip turned into a tiny box, and
                // grew to the right size only later when a layout change read it again. Now:
                // cached per clip, thumbnail as second source, and re-read shortly after.
                if (animated || rotatedPicture == null) {
                    rotatedPicture = detectPictureRect()
                    playerView.removeCallbacks(pictureRetryRunnable)
                    pictureRetries = 0
                    if (rotatedPicture == null) playerView.postDelayed(pictureRetryRunnable, 120)
                }
                val box = rotatedBox(w, h)
                lp.width = box.width
                lp.height = box.height
                lp.gravity = android.view.Gravity.CENTER
                playerView.layoutParams = lp
                if (animated) {
                    // Start exactly as the clip looks now (unrotated, filling the card like ZOOM),
                    // then turn and settle at the fitted size. Never via a small box (Ajay 2026-12-14).
                    val start = maxOf(w.toFloat() / box.width, h.toFloat() / box.height)
                    playerView.rotation = 0f
                    playerView.translationX = 0f
                    playerView.translationY = 0f
                    playerView.scaleX = start
                    playerView.scaleY = start
                    playerView.animate()
                        .rotation(90f).scaleX(1f).scaleY(1f)
                        .translationX(box.shiftX).translationY(box.shiftY)
                        .setDuration(300)
                        .setInterpolator(android.view.animation.DecelerateInterpolator(1.5f))
                        .withEndAction { ensureRotatedFinal() }
                        .start()
                    // An animation cancelled half way (new layout, size change, tap) skips its
                    // end action and left the video at a part scale: a small box (Ajay
                    // 2026-12-15, square clip). Check again once it should be done.
                    playerView.removeCallbacks(ensureRotatedFinalRunnable)
                    playerView.postDelayed(ensureRotatedFinalRunnable, 360)
                } else {
                    playerView.rotation = 90f
                    playerView.scaleX = 1f
                    playerView.scaleY = 1f
                    playerView.translationX = box.shiftX
                    playerView.translationY = box.shiftY
                }
            } else {
                isRotated = false
                rotatedPicture = null
                playerView.removeCallbacks(pictureRetryRunnable)
                playerView.removeCallbacks(ensureRotatedFinalRunnable)
                if (playerView.rotation == 0f && playerView.translationY == 0f &&
                    lp.width == ViewGroup.LayoutParams.MATCH_PARENT &&
                    lp.height == ViewGroup.LayoutParams.MATCH_PARENT
                ) {
                    playerView.scaleX = 1f
                    playerView.scaleY = 1f
                    playerView.translationX = 0f
                    playerView.resizeMode = normalResizeMode()
                    return
                }
                val restore = {
                    lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                    lp.height = ViewGroup.LayoutParams.MATCH_PARENT
                    playerView.layoutParams = lp
                    playerView.rotation = 0f
                    playerView.translationX = 0f
                    playerView.translationY = 0f
                    playerView.scaleX = 1f
                    playerView.scaleY = 1f
                    playerView.resizeMode = normalResizeMode()
                }
                if (animated && w > 0 && h > 0 && lp.width > 0 && lp.height > 0) {
                    // Turn back while growing straight to the size the clip has after restore
                    // (ZOOM = box scaled until it covers the card). The old end scale w/h shrank
                    // the box first, so a small box flashed before the video filled again.
                    val end = maxOf(w.toFloat() / lp.width, h.toFloat() / lp.height)
                    playerView.animate()
                        .rotation(0f).scaleX(end).scaleY(end).translationX(0f).translationY(0f)
                        .setDuration(260)
                        .setInterpolator(android.view.animation.DecelerateInterpolator(1.5f))
                        .withEndAction { restore() }
                        .start()
                } else {
                    restore()
                }
            }
        }

        /**
         * Size of the player box for the rotated clip (Ajay 2026-12-14: after rotating, the
         * WHOLE video must show, as big as possible).
         *
         * Why it was cut before: ReelsFragment's player listener set RESIZE_MODE_ZOOM on every
         * video size change (first frame, each HLS quality switch), overriding FIT on the
         * rotated clip, so ZOOM cropped the turned video (fixed there: skipped when rotated).
         * Also the box was simply screen-height x screen-width, centred in the whole card,
         * which runs up under the status bar, and never matched the video's own shape.
         *
         * Now: take the video's real shape (videoSize incl. pixel ratio), turn it 90 degrees and fit it inside the part of the card that
         * is actually visible (below the status bar, above the strip under the video):
         * scale = min(visibleW / videoH, visibleH / videoW). The box gets exactly that size
         * (before the turn: width = videoW * scale, height = videoH * scale), so FIT has
         * nothing to crop, and it is moved down so it is centred in the visible part.
         *   Card 392x780dp, status bar 24dp -> visible 392x756.
         *   16:9 landscape 1920x1080: turned it is 1080 wide x 1920 tall,
         *     scale = min(392/1080, 756/1920) = 0.363 -> 392 wide x 697 tall, whole video.
         *   9:16 portrait 1080x1920: turned it is 1920 wide x 1080 tall,
         *     scale = min(392/1920, 756/1080) = 0.204 -> 392 wide x 220 tall, whole video.
         * Unknown video size (not loaded yet): falls back to the visible area, FIT inside it.
         */
        /**
         * Re-fits the turned box to the card's current size and the video's current shape,
         * without animation and without touching zoom. Nothing happens if the box is already right.
         */
        private fun refitRotatedBox() {
            if (!isRotated) return
            val lp = playerView.layoutParams as? android.widget.FrameLayout.LayoutParams ?: return
            val w = cardReelContainer.width
            val h = cardReelContainer.height
            if (w <= 0 || h <= 0) return
            val box = rotatedBox(w, h)
            if (lp.width == box.width && lp.height == box.height) return
            setRotatedInternal(true, animated = false)
        }

        private val ensureRotatedFinalRunnable = Runnable { ensureRotatedFinal() }

        /** Rotated clip must end turned 90 degrees at scale 1 in the right box, never part way. */
        private fun ensureRotatedFinal() {
            if (!isRotated) return
            if (playerView.rotation != 90f || playerView.scaleX != 1f || playerView.scaleY != 1f) {
                setRotatedInternal(true, animated = false)
            } else {
                refitRotatedBox()
            }
        }

        /**
         * Shape of the clip now on the player, as shown on screen (width, height), or null.
         * The shared player's videoSize can still hold the PREVIOUS clip's size for a moment
         * after a switch (Ajay 2026-12-15: a square clip rotated into a box made for the
         * clip before). The current video track's format is used first (rotation applied).
         */
        private fun currentVideoShape(): Pair<Float, Float>? {
            val f = try { exoPlayer.videoFormat } catch (e: Exception) { null }
            if (f != null && f.width > 0 && f.height > 0) {
                val par = if (f.pixelWidthHeightRatio > 0f) f.pixelWidthHeightRatio else 1f
                var fw = f.width * par
                var fh = f.height.toFloat()
                if (f.rotationDegrees == 90 || f.rotationDegrees == 270) {
                    val t = fw; fw = fh; fh = t
                }
                return fw to fh
            }
            val vs = exoPlayer.videoSize
            if (vs.width <= 0 || vs.height <= 0) return null
            val vw = vs.width * (if (vs.pixelWidthHeightRatio > 0f) vs.pixelWidthHeightRatio else 1f)
            return vw to vs.height.toFloat()
        }

        private fun rotatedBox(w: Int, h: Int): ReelRotatedBox {
            // Only the part of the status bar that really lies over the card (none when the card
            // is moved down, e.g. comment sheet open), not always the full status bar height.
            val cardLoc = IntArray(2).also { cardReelContainer.getLocationOnScreen(it) }
            val cardTop = cardLoc[1] - cardReelContainer.translationY.toInt()
            val top = (systemStatusBarHeight - cardTop).coerceIn(0, h / 4)
            val visH = (h - top).coerceAtLeast(1)
            val shiftY = top / 2f
            val shape = currentVideoShape() ?: return ReelRotatedBox(visH, w, 0f, shiftY)
            val vw = shape.first
            val vh = shape.second
            // Ajay 2026-12-15 (1:1 clip turned small): fit the PICTURE, not the whole frame.
            // A 1:1 clip stored in a tall frame with black bars (e.g. 1080x1920, picture
            // 1080x1080 in the middle) was fitted as a 1920-long frame turned across the
            // 392dp-wide screen: scale 392/1920 = 0.204, so the 1080 picture came out only
            // 220dp, about half the width. Now the turned picture fills the screen width and
            // the black bars simply run off the card.
            val pic = rotatedPicture ?: android.graphics.RectF(0f, 0f, 1f, 1f)
            val picW = vw * pic.width()
            val picH = vh * pic.height()
            // Turned 90 degrees, the picture is picH wide and picW tall on screen.
            val scale = minOf(w / picH, visH / picW)
            val bw = (vw * scale).toInt().coerceAtLeast(1)
            val bh = (vh * scale).toInt().coerceAtLeast(1)
            // Picture centre relative to the box centre, before the turn; turned 90 degrees
            // clockwise (x, y) -> (-y, x). Move the box so the picture lands in the middle.
            val dx = (pic.centerX() - 0.5f) * bw
            val dy = (pic.centerY() - 0.5f) * bh
            val box = ReelRotatedBox(bw, bh, dy, shiftY - dx)
            Log.d("ReelRotate", "frame=${vw.toInt()}x${vh.toInt()} picture=$pic card=${w}x$h visH=$visH " +
                "scale=$scale box=${bw}x$bh shift=(${box.shiftX}, ${box.shiftY})")
            return box
        }

        /**
         * Upright resize mode (Ajay 2026-12-15: "jaisi video hai waisi full screen pe"): a clip
         * about the screen's own shape (9:16 on a 9:19.5 card: within 15%) fills the card (ZOOM,
         * tiny crop); any other shape (1:1, 3:4, 4:3, 16:9 files) is shown whole and as large
         * as fits (FIT), never cropped to the card. Comment-sheet FIT stays as it is.
         */
        fun normalResizeMode(): Int {
            val zoom = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            if (currentResizeMode != zoom) return currentResizeMode
            // The shared player's shape belongs to the clip that is playing only.
            if (bindingAdapterPosition != currentPlayingPosition) return zoom
            // Ajay 2026-12-16 (no fluctuation): until the player reports this clip's own size
            // (it may still hold the previous clip's), go by the cover picture's shape, so
            // the first frame already sits in its posted size and never shrinks after.
            val shape = (if (ownSizeKnown) currentVideoShape() else null)
                ?: savedVideoShape() ?: coverContentShape() ?: currentVideoShape() ?: return zoom
            val w = cardReelContainer.width
            val h = cardReelContainer.height
            if (w <= 0 || h <= 0 || shape.second <= 0f) return zoom
            return if (fillsCard(shape.first, shape.second, w.toFloat(), h.toFloat())) zoom
            else androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
        }

        /**
         * Cover picture loaded: size it by the clip rule and, for the clip that is starting,
         * set the video to the same size before its first frame (no jump on open).
         */
        fun fitCover() {
            fitCoverNow()
            // Posted: Glide sets the drawable only after its listener returns.
            reelImageView.post {
                if (bindingAdapterPosition == currentPlayingPosition) applyNormalResizeMode()
            }
        }

        /** True once the shared player has reported this clip's own size (reset on attach). */
        private var ownSizeKnown = false

        private val revealFallback = Runnable {
            if (bindingAdapterPosition == currentPlayingPosition && playerView.player != null) revealVideo(sizeSure = true)
        }

        /**
         * Ajay 2026-12-16 (bug 2, "pehle full screen, phir original size", Clips tab left and
         * opened again): the video used to be made visible as soon as the player was READY or
         * playing. On a freshly opened Clips page that is before the player has told this new
         * screen the clip's size, and before the card is measured, so the first frames were
         * drawn filling the whole screen (zoom) and then shrank to the posted size.
         * Now the video stays hidden behind its cover (already in the posted size) until
         * its size is known and the card is measured; then the size rule is applied and only
         * then the video is shown. Nothing on screen changes size.
         */
        fun revealVideo(sizeSure: Boolean = false) {
            com.app.hihlo.utils.ClipSizeLog.d("clip $bindingAdapterPosition reveal sure=$sizeSure own=$ownSizeKnown card=${cardReelContainer.width}x${cardReelContainer.height}")
            hideLoader()
            if (!sizeSure && !ownSizeKnown) {
                // Size not reported yet: onRenderedFirstFrame shows it. Safety net if the
                // player never reports a new size (same size as the clip before).
                playerView.removeCallbacks(revealFallback)
                playerView.postDelayed(revealFallback, 700)
                return
            }
            if (cardReelContainer.width <= 0 || cardReelContainer.height <= 0) {
                cardReelContainer.doOnLayout { revealVideo(sizeSure = true) }
                return
            }
            playerView.removeCallbacks(revealFallback)
            applyNormalResizeMode()
            playerView.alpha = 1f
            removeCoverOnceDrawn()
        }

        /** True once the player has put a frame of this clip on this card's surface. */
        private var frameRendered = false

        /** Player: a frame of this clip is on this card's surface now. */
        fun onFirstFrameRendered() {
            frameRendered = true
            revealVideo(sizeSure = true)
        }

        /**
         * Ajay 2026-12-16 recording (5:05 PM), frame by frame: coming back to Clips the kept
         * frame showed, then for 2 frames the picture went to ~55% and ~77% brightness and
         * back: the cover was faded out on READY, before the video's surface had drawn
         * anything, so for those frames neither was fully there ("halka sa blink").
         * Now the cover stays fully on until the player has put a frame on the surface AND
         * the screen has drawn it (two screen frames later); then the kept last frame (same
         * pixels) is removed at once, any other cover fades over a video already drawn.
         */
        private fun removeCoverOnceDrawn() {
            if (!frameRendered) return
            val key = sizeKey
            playerView.postOnAnimation {
                playerView.postOnAnimation {
                    if (sizeKey != key || playerView.alpha < 1f) return@postOnAnimation
                    // Started from the beginning: keep this first frame for when the clip is
                    // shown again (scroll back / back to the tab), before the cover goes.
                    if (!LastFrame.hasFirst(key) && exoPlayer.currentPosition < FIRST_FRAME_MAX_MS) {
                        grabFrame()?.let { LastFrame.rememberFirst(it) }
                    }
                    if (usingLastFrame) {
                        reelImageView.animate().cancel()
                        reelImageView.isVisible = false
                        reelImageView.alpha = 0f
                    } else {
                        hideThumbnail()
                    }
                }
            }
        }

        /** URL this holder's clip is saved under in ClipSizeCache. */
        private var sizeKey: String? = null

        /** The clip's own picture shape, as saved the first time it played (null = never played). */
        private fun savedVideoShape(): Pair<Float, Float>? =
            com.app.hihlo.utils.ClipSizeCache.get(itemView.context, sizeKey)

        /**
         * Ajay 2026-12-16 recording: the cover of an old 16:9 clip is a 9:16 picture, so it
         * filled the whole card and then the video faded in smaller. The cover is now drawn in
         * the box the VIDEO will use (its own shape, by the same fill/whole rule), cropped to
         * that box, so the swap from cover to video changes nothing in size.
         */
        fun fitCoverNow() {
            if (usingLastFrame) return
            val shape = knownShape() ?: if (coverIsVideoFrame) coverShape() else null
            applyFixedWidth(reelImageView, shape)
        }

        /** The cover now showing is a frame of the video itself (same shape as the video). */
        private var coverIsVideoFrame = false
        /** The cover now showing is the exact last frame captured when the tab was left. */
        private var usingLastFrame = false

        private fun bunnyThumbOf(playback: String?): String? {
            val clean = playback?.split(",")?.firstOrNull()?.trim()?.substringBefore("?") ?: return null
            if (!clean.endsWith(".m3u8", ignoreCase = true) || !clean.startsWith("http")) return null
            return clean.substringBeforeLast("/") + "/thumbnail.jpg"
        }

        /** Loads the first cover that works from [list]; all failed = a frame from the file. */
        private fun loadCoverFrom(list: List<Pair<String, Boolean>>, i: Int, last: () -> Unit) {
            val item = list.getOrNull(i)
            if (item == null) { last(); return }
            val key = sizeKey
            Glide.with(itemView.context)
                .asBitmap()
                .load(item.first)
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .disallowHardwareConfig()
                .listener(object : com.bumptech.glide.request.RequestListener<Bitmap> {
                    override fun onLoadFailed(
                        e: com.bumptech.glide.load.engine.GlideException?,
                        model: Any?,
                        target: com.bumptech.glide.request.target.Target<Bitmap>,
                        isFirstResource: Boolean
                    ): Boolean {
                        itemView.post { if (sizeKey == key) loadCoverFrom(list, i + 1, last) }
                        return true
                    }
                    override fun onResourceReady(
                        resource: Bitmap,
                        model: Any,
                        target: com.bumptech.glide.request.target.Target<Bitmap>?,
                        dataSource: com.bumptech.glide.load.DataSource,
                        isFirstResource: Boolean
                    ): Boolean {
                        coverIsVideoFrame = item.second
                        if (item.second && resource.width > 0 && resource.height > 0 &&
                            com.app.hihlo.utils.ClipSizeCache.get(itemView.context, key) == null
                        ) {
                            // A frame of the video: its size IS the video's shape.
                            com.app.hihlo.utils.ClipSizeCache.put(itemView.context, key, resource.width.toFloat(), resource.height.toFloat())
                        }
                        fitCover()
                        return false
                    }
                })
                .into(reelImageView)
        }

        /**
         * Shows the captured last frame exactly where it was on screen (same pixels, same
         * place), like Instagram keeping the reel when you come back to the tab.
         */
        private fun showLastFrame(last: LastFrame) {
            reelImageView.setPadding(0, 0, 0, 0)
            reelImageView.scaleType = ImageView.ScaleType.MATRIX
            val place = {
                val m = android.graphics.Matrix()
                val w = reelImageView.width
                val h = reelImageView.height
                if (w == last.cardW && h == last.cardH) {
                    m.setScale(last.boxW / last.bitmap.width.toFloat(), last.boxH / last.bitmap.height.toFloat())
                    m.postTranslate(last.boxX, last.boxY)
                } else if (w > 0 && h > 0) {
                    // Card changed size (should not happen): keep the box by the same rule.
                    val s = minOf(w / last.boxW, h / last.boxH).coerceAtMost(1f)
                    m.setScale(last.boxW * s / last.bitmap.width, last.boxH * s / last.bitmap.height)
                    m.postTranslate((w - last.boxW * s) / 2f, (h - last.boxH * s) / 2f)
                }
                reelImageView.imageMatrix = m
            }
            if (reelImageView.width > 0) place() else reelImageView.doOnLayout { place() }
        }

        private fun grabFrame(): LastFrame? {
            if (playerView.alpha < 1f || isRotated || playerView.player == null) return null
            val tv = playerView.videoSurfaceView as? android.view.TextureView ?: return null
            if (tv.width <= 0 || tv.height <= 0 || !tv.isAvailable) return null
            val bmp = try { tv.getBitmap(tv.width, tv.height) } catch (e: Exception) { null } ?: return null
            val a = IntArray(2); val b = IntArray(2)
            tv.getLocationInWindow(a)
            reelImageView.getLocationInWindow(b)
            return LastFrame(sizeKey, bmp, (a[0] - b[0]).toFloat(), (a[1] - b[1]).toFloat(),
                tv.width * tv.scaleX, tv.height * tv.scaleY, reelImageView.width, reelImageView.height)
        }

        /**
         * Swiping away from this clip. Ajay 2026-12-17: when you come back to it, it starts
         * again from the beginning. So its cover becomes its own FIRST frame (kept when it
         * started), same place and size as the video, and not the moment it was left at;
         * coming back then shows exactly the picture the video starts with.
         */
        fun showFirstFrameCover() {
            val f = LastFrame.firstFor(sizeKey) ?: return
            Glide.with(itemView.context).clear(reelImageView)
            reelImageView.animate().cancel()
            usingLastFrame = true
            coverIsVideoFrame = true
            reelImageView.setImageBitmap(f.bitmap)
            showLastFrame(f)
            reelImageView.alpha = 1f
            reelImageView.isVisible = true
        }

        /**
         * NEXT-CLIP POSTER (Ajay 2026-12-16, 5:05 PM recording: on arriving at a clip its cover
         * was another moment of the video, then the video's first frame replaced it, a visible
         * change). While the current clip plays, a second silent player puts the NEXT clip's
         * own first frame on this (still off-screen) card; that frame is kept as the cover in
         * the exact video box. The clip then starts on that very frame: nothing changes.
         */
        var posterKey: String? = null
            private set

        fun attachPoster(p: androidx.media3.common.Player) {
            posterKey = sizeKey
            // Transparent shutter: until its frame is drawn the cover below stays seen (never black).
            playerView.setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
            playerView.player = p
            playerView.isVisible = true
            playerView.alpha = 1f // the card is off screen; it must draw to keep the frame
        }

        fun onPosterSize(w: Float, h: Float) {
            if (w <= 0f || h <= 0f) return
            com.app.hihlo.utils.ClipSizeCache.put(itemView.context, sizeKey, w, h)
            val cw = cardReelContainer.width.toFloat()
            val ch = cardReelContainer.height.toFloat()
            playerView.resizeMode = if (fillsCard(w, h, cw, ch))
                androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            else androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
        }

        /** Poster frame drawn: keep it as this clip's cover. True when it was taken. */
        fun takePoster(): Boolean {
            if (posterKey == null || posterKey != sizeKey) return false
            val tv = playerView.videoSurfaceView as? android.view.TextureView ?: return false
            if (tv.width <= 0 || tv.height <= 0 || !tv.isAvailable) return false
            val bmp = try { tv.getBitmap(tv.width, tv.height) } catch (e: Exception) { null } ?: return false
            val a = IntArray(2); val b = IntArray(2)
            tv.getLocationInWindow(a)
            reelImageView.getLocationInWindow(b)
            val f = LastFrame(sizeKey, bmp, (a[0] - b[0]).toFloat(), (a[1] - b[1]).toFloat(),
                tv.width * tv.scaleX, tv.height * tv.scaleY, reelImageView.width, reelImageView.height)
            Glide.with(itemView.context).clear(reelImageView)
            reelImageView.animate().cancel()
            usingLastFrame = true
            coverIsVideoFrame = true
            reelImageView.setImageBitmap(f.bitmap)
            showLastFrame(f)
            reelImageView.alpha = 1f
            reelImageView.isVisible = true
            // The poster is the clip's first frame: keep it for later visits too.
            LastFrame.rememberFirst(f)
            com.app.hihlo.utils.ClipSizeLog.d("clip $bindingAdapterPosition poster taken")
            return true
        }

        /** This card already shows a kept frame of its own clip (poster or last frame). */
        fun hasKeptFrame(): Boolean = usingLastFrame

        /** Takes the silent poster player off this card (before it comes on screen). */
        fun detachPoster(p: androidx.media3.common.Player) {
            if (playerView.player === p) {
                playerView.player = null
                if (bindingAdapterPosition != currentPlayingPosition) {
                    playerView.alpha = 0f
                    playerView.isVisible = false
                }
            }
            posterKey = null
        }

        /** True for a video clip. Picture clips are their own cover and never wait. */
        private var isVideoReel = false

        /**
         * Best known picture shape: the player's own report, else the size read ahead or
         * saved (ClipSizeProbe / ClipSizeCache), else the picture area inside the cover itself
         * (black bars cut off). Ajay 2026-12-16: no black card while waiting, ever.
         */
        private fun knownShape(): Pair<Float, Float>? =
            (if (ownSizeKnown) currentVideoShape() else null) ?: savedVideoShape()
                ?: if (isVideoReel) coverContentShape() else null

        /**
         * Shape of the picture inside the cover, without black bars (a cover that is a frame
         * of a 16:9 video saved in a tall picture has bars above and below). Null when the
         * cover is not loaded.
         */
        private var contentShapeFor: android.graphics.drawable.Drawable? = null
        private var contentShape: Pair<Float, Float>? = null

        private fun coverContentShape(): Pair<Float, Float>? {
            val d = reelImageView.drawable ?: return null
            if (d === contentShapeFor) return contentShape
            val found = findCoverContentShape(d)
            contentShapeFor = d
            contentShape = found
            return found
        }

        private fun findCoverContentShape(d: android.graphics.drawable.Drawable): Pair<Float, Float>? {
            val bmp = (d as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: return coverShape()
            val bw = bmp.width
            val bh = bmp.height
            if (bw <= 0 || bh <= 0) return null
            val cols = 24
            fun rowDark(y: Int): Boolean {
                for (i in 0 until cols) {
                    val c = bmp.getPixel((i * (bw - 1)) / (cols - 1), y)
                    val l = (android.graphics.Color.red(c) + android.graphics.Color.green(c) + android.graphics.Color.blue(c)) / 3
                    if (l > 18) return false
                }
                return true
            }
            fun colDark(x: Int, top: Int, bottom: Int): Boolean {
                for (i in 0 until cols) {
                    val y = top + (i * (bottom - top - 1).coerceAtLeast(0)) / (cols - 1)
                    val c = bmp.getPixel(x, y)
                    val l = (android.graphics.Color.red(c) + android.graphics.Color.green(c) + android.graphics.Color.blue(c)) / 3
                    if (l > 18) return false
                }
                return true
            }
            return try {
                val step = (bh / 200).coerceAtLeast(1)
                var top = 0
                while (top < bh / 2 && rowDark(top)) top += step
                var bottom = bh
                while (bottom > bh / 2 && rowDark(bottom - 1)) bottom -= step
                val xs = (bw / 200).coerceAtLeast(1)
                var left = 0
                while (left < bw / 2 && colDark(left, top, bottom)) left += xs
                var right = bw
                while (right > bw / 2 && colDark(right - 1, top, bottom)) right -= xs
                val w = (right - left).toFloat()
                val h = (bottom - top).toFloat()
                // Tiny or almost nothing cut: use the cover's own shape.
                if (w < bw * 0.3f || h < bh * 0.3f) coverShape() else w to h
            } catch (e: Exception) {
                coverShape()
            }
        }

        /** ClipSizeProbe found this clip's size: place the cover (and video mode) in it now. */
        fun onSizeLearned() {
            fitCoverNow()
            if (bindingAdapterPosition == currentPlayingPosition && !isRotated) applyNormalResizeMode()
        }

        fun sizeKeyOf(): String? = sizeKey

        /** Shape of the loaded cover picture, or null while it is not loaded. */
        private fun coverShape(): Pair<Float, Float>? {
            val d = reelImageView.drawable ?: return null
            if (d.intrinsicWidth <= 0 || d.intrinsicHeight <= 0) return null
            return d.intrinsicWidth.toFloat() to d.intrinsicHeight.toFloat()
        }

        /** Applies [normalResizeMode] unless the clip is turned (turned = always FIT). */
        fun applyNormalResizeMode() {
            if (isRotated) return
            val mode = normalResizeMode()
            if (playerView.resizeMode != mode) {
                com.app.hihlo.utils.ClipSizeLog.d("clip $bindingAdapterPosition mode ${playerView.resizeMode} -> $mode card ${cardReelContainer.width}x${cardReelContainer.height} own=$ownSizeKnown cover=${coverShape()} shown=${playerView.alpha > 0f}")
            }
            playerView.resizeMode = mode
        }

        init {
            // TEMPORARY (logcat tag HihloClipSize): every frame where anything that sizes this
            // clip on screen differs from the frame before (card, video box, video picture
            // area, cover picture scale, what is visible, zoom/rotate). See ClipSizeLog.
            val contentFrame = playerView.findViewById<View>(androidx.media3.ui.R.id.exo_content_frame)
            com.app.hihlo.utils.ClipSizeLog.watchFrames(cardReelContainer, "clip") {
                if (!itemView.isShown) "hidden"
                else {
                    val vs = exoPlayer.videoSize
                    "pos=$bindingAdapterPosition cur=$currentPlayingPosition " +
                        "card=${com.app.hihlo.utils.ClipSizeLog.size(cardReelContainer)} " +
                        "player=${com.app.hihlo.utils.ClipSizeLog.size(playerView)} a=${playerView.alpha} sc=${playerView.scaleX} rot=${playerView.rotation} " +
                        "mode=${playerView.resizeMode} video=${com.app.hihlo.utils.ClipSizeLog.size(contentFrame)} " +
                        "vsize=${vs.width}x${vs.height} own=$ownSizeKnown " +
                        "cover=${if (reelImageView.isVisible) "on a=${reelImageView.alpha}" else "off"} ${com.app.hihlo.utils.ClipSizeLog.matrixScale(reelImageView)} " +
                        "rotated=$isRotated"
                }
            }
        }

        /** Picture area not readable at the tap: try again a few times, then re-fit once found. */
        private fun retryPictureRect() {
            if (!isRotated || rotatedPicture != null) return
            val found = detectPictureRect()
            if (found != null) {
                rotatedPicture = found
                setRotatedInternal(true, animated = false)
            } else if (++pictureRetries < 6) {
                playerView.postDelayed(pictureRetryRunnable, 250L * pictureRetries)
            } else {
                Log.d("ReelRotate", "picture area never readable, whole frame used")
            }
        }

        /**
         * Part of the video frame that has picture, as 0..1 of the frame shown; RectF(0,0,1,1)
         * when there are no bars; null when it could not be read (nothing drawn yet).
         * Black bars round the picture (a 16:9, 1:1 or 4:5 clip saved inside a 9:16 frame) are
         * rows / columns with no pixel brighter than [BAR_LUMA]. Sources, in order: the
         * answer already found for this clip, the player's TextureView (the live frame), then
         * the clip's thumbnail when it has the frame's own shape.
         */
        private fun detectPictureRect(): android.graphics.RectF? {
            val key = try { exoPlayer.currentMediaItem?.localConfiguration?.uri?.toString() } catch (e: Exception) { null }
            key?.let { k -> pictureRectCache[k]?.let { return android.graphics.RectF(it) } }
            val found = pictureFromTexture() ?: pictureFromThumbnail()
            Log.d("ReelRotate", "picture inside frame = $found")
            if (found != null && key != null) pictureRectCache[key] = android.graphics.RectF(found)
            return found
        }

        private fun pictureFromTexture(): android.graphics.RectF? {
            val tv = playerView.videoSurfaceView as? android.view.TextureView ?: return null
            if (!tv.isAvailable || tv.width <= 0 || tv.height <= 0) return null
            val bw = 96
            val bh = (bw.toFloat() * tv.height / tv.width).toInt().coerceIn(24, 400)
            val bmp = try { tv.getBitmap(bw, bh) } catch (e: Exception) { null } ?: return null
            val rect = try { scanBars(bmp) } finally { bmp.recycle() } ?: return null
            // Bitmap -> TextureView pixels -> through the view's own transform (the player turns
            // phone-rotated videos there) -> 0..1 of the frame shown.
            val px = android.graphics.RectF(rect.left * tv.width, rect.top * tv.height,
                rect.right * tv.width, rect.bottom * tv.height)
            tv.getTransform(null).mapRect(px)
            return android.graphics.RectF(
                (px.left / tv.width).coerceIn(0f, 1f), (px.top / tv.height).coerceIn(0f, 1f),
                (px.right / tv.width).coerceIn(0f, 1f), (px.bottom / tv.height).coerceIn(0f, 1f)
            )
        }

        private fun pictureFromThumbnail(): android.graphics.RectF? {
            val src = (reelImageView.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: return null
            if (src.isRecycled || src.width <= 0 || src.height <= 0) return null
            // Only when the thumbnail is the frame itself (same shape), not a cropped cover.
            val shape = currentVideoShape() ?: return null
            val frameRatio = shape.first / shape.second
            val thumbRatio = src.width.toFloat() / src.height
            if (kotlin.math.abs(thumbRatio / frameRatio - 1f) > 0.04f) return null
            val bw = 96
            val bh = (bw / thumbRatio).toInt().coerceIn(24, 400)
            val small = try { android.graphics.Bitmap.createScaledBitmap(src, bw, bh, true) } catch (e: Exception) { null } ?: return null
            return try { scanBars(small) } finally { if (small !== src) small.recycle() }
        }

        /** Lit area of [bmp] as 0..1, full rect when no bars, null when it is all dark. */
        private fun scanBars(bmp: android.graphics.Bitmap): android.graphics.RectF? {
            val bw = bmp.width
            val bh = bmp.height
            val px = IntArray(bw * bh)
            bmp.getPixels(px, 0, bw, 0, 0, bw, bh)
            fun lit(c: Int): Boolean {
                val l = (((c shr 16) and 255) * 3 + ((c shr 8) and 255) * 6 + (c and 255)) / 10
                return l > BAR_LUMA
            }
            val rowLit = BooleanArray(bh) { y -> (0 until bw).any { x -> lit(px[y * bw + x]) } }
            val colLit = BooleanArray(bw) { x -> (0 until bh).any { y -> lit(px[y * bw + x]) } }
            val t = rowLit.indexOfFirst { it }
            val l = colLit.indexOfFirst { it }
            if (t < 0 || l < 0) return null
            val r = android.graphics.RectF(
                l.toFloat() / bw, t.toFloat() / bh,
                (colLit.indexOfLast { it } + 1).toFloat() / bw, (rowLit.indexOfLast { it } + 1).toFloat() / bh
            )
            // A dark scene is not a bar: tiny results = unreadable. Almost all = no bars.
            if (r.width() < 0.3f || r.height() < 0.3f) return null
            if (r.width() > 0.97f && r.height() > 0.97f) return android.graphics.RectF(0f, 0f, 1f, 1f)
            return r
        }

        fun attachPlayer() {
            ownSizeKnown = false
            frameRendered = false
            playerView.player = exoPlayer
            exoPlayer.removeListener(playerListener)
            exoPlayer.addListener(playerListener)
        }

        fun detachPlayer() {
            playerView.removeCallbacks(revealFallback)
            exoPlayer.removeListener(playerListener)
            playerView.player = null
            // Leaving this clip: it comes back upright (the shared player will show another
            // video of another shape, and the next clip must never open turned or cropped).
            if (isRotated) setRotated(false)
            rotatedPicture = null
            playerView.removeCallbacks(pictureRetryRunnable)
        }

        fun updateProgress(positionMs: Long, durationMs: Long) {
            reelProgressBar.setTime(positionMs, durationMs)
        }

        fun updateProgress(ratio: Float) {
            reelProgressBar.setProgressRatio(ratio)
        }

        fun showThumbnail() {
            // The cover isn't turned with the video; don't lay it over a rotated clip.
            if (isRotated) return
            reelImageView.animate().cancel()
            fitCoverNow()
            reelImageView.alpha = 1f
            reelImageView.isVisible = true
        }

        fun hideThumbnail() {
            if (reelImageView.isVisible || reelImageView.alpha > 0f) {
                reelImageView.animate().cancel()
                reelImageView.animate()
                    .alpha(0f)
                    .setDuration(120)
                    .withEndAction {
                        reelImageView.isVisible = false
                        reelImageView.alpha = 0f
                    }
                    .start()
            }
        }

        fun updateMuteIcon() {
            val isMuted = UserDataManager.isReelMute(itemView.context)
            muteVolumeButton.setImageResource(speakerIcon(isMuted))
        }

        fun updateFollowingStatus(creatorIdToMatch: Int, status: Int) {
            reels.forEach { reel ->
                if (reel.creatorId == creatorIdToMatch) {
                    reel.isFollowing = status
                }
            }
            notifyDataSetChanged()
        }

        private fun checkVolume(exoPlayer: ExoPlayer, muteVolumeButton: ImageView) {
            val isCurrentlyMuted = UserDataManager.isReelMute(itemView.context) || exoPlayer.volume == 0f
            val newMuteState = !isCurrentlyMuted
            UserDataManager.setReelMute(itemView.context, newMuteState)
            exoPlayer.volume = if (newMuteState) 0f else 1f
            muteVolumeButton.setImageResource(speakerIcon(newMuteState))
        }

        fun setPlayerViewClick(muteUnmuteIcon: ImageView, forcePause: Boolean, adapter_position: Int) {
            val isActuallyPlaying = if (forcePause) true else (exoPlayer.isPlaying || exoPlayer.playWhenReady)

            if (isActuallyPlaying) {
                exoPlayer.playWhenReady = false
                UserDataManager.setPause(itemView.context, true)
                showPausedUi(true)
            } else {
                exoPlayer.playWhenReady = true
                UserDataManager.setPause(itemView.context, false)
                showPausedUi(false)
            }
            val pos = bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) {
                UserDataManager.setPosition(itemView.context, pos)
            }
        }
        fun release() {
            scope.cancel()
        }
        @SuppressLint("ClickableViewAccessibility")
        private fun setLongPressBehavior() {
            playerView.setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        exoPlayer.playWhenReady = false
                        userDetailsLayout.isVisible=false
                        sideOptionsRecycler.isVisible=false
//                        playerView.hideController()
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        exoPlayer.playWhenReady = true
                        userDetailsLayout.isVisible=true
                        sideOptionsRecycler.isVisible=true
//                        playerView.showController()
                        true
                    }
                    else -> false
                }
            }
        }
    }

    /** Instagram-style double-tap heart burst animation. */
    private fun showHeartOverlay(heartView: View) {
        heartView.animate().cancel()
        heartView.scaleX = 0f
        heartView.scaleY = 0f
        heartView.alpha = 0f
        heartView.animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(300)
            .setInterpolator(OvershootInterpolator(2f))
            .withEndAction {
                heartView.animate()
                    .alpha(0f)
                    .setDuration(500)
                    .setStartDelay(300)
                    .start()
            }
            .start()
    }

    private fun setDescriptionText(
        fullCaption: String,
        captionTextView: TextView,
        moreLessTextView: TextView,
        shadowLayerLayout: ConstraintLayout
    ) {
        // Set initial state: show full text to measure, hide More/Less button
        captionTextView.text = fullCaption
        captionTextView.maxLines = 1 // Initially limit to one line
        moreLessTextView.visibility = View.GONE

        // Post to ensure layout is available
        captionTextView.post {
            val layout = captionTextView.layout
            if (layout != null) {
                // Check if text exceeds one line
                val isTruncated = layout.lineCount > 1 ||
                        (layout.lineCount == 1 && layout.getEllipsisCount(0) > 0)

                if (isTruncated) {
                    // Text exceeds one line, show "More" button
                    moreLessTextView.visibility = View.VISIBLE
                    moreLessTextView.text = "More"

                    // Ensure initial display is one line with ellipsis
                    captionTextView.maxLines = 1
                    captionTextView.ellipsize = android.text.TextUtils.TruncateAt.END

                    moreLessTextView.setOnClickListener {
                        if (moreLessTextView.text == "More") {
                            // Show full text
                            captionTextView.maxLines = Integer.MAX_VALUE
                            captionTextView.ellipsize = null
                            captionTextView.text = fullCaption
                            moreLessTextView.text = "Less"
                            shadowLayerLayout.isVisible = true
//                            userDetailsLayout.setBackgroundColor(userDetailsLayout.context.getColor(R.color.white))
                        } else {
                            // Revert to one line with ellipsis
                            captionTextView.maxLines = 1
                            captionTextView.ellipsize = android.text.TextUtils.TruncateAt.END
                            captionTextView.text = fullCaption
                            moreLessTextView.text = "More"
                            shadowLayerLayout.isVisible = false
//                            userDetailsLayout.setBackgroundColor(userDetailsLayout.context.getColor(R.color.transparent))
                        }
                    }
                } else {
                    // Text fits in one line, no need for "More" button
                    captionTextView.maxLines = 1
                    captionTextView.ellipsize = null
                    captionTextView.text = fullCaption
                    moreLessTextView.visibility = View.GONE
                }
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ReelViewHolder {
        val binding = ItemReelBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ReelViewHolder(binding)
    }

    var isOnlyCurrentReelVisible: Boolean = false
    var activeReelPosition: Int = -1
    private var attachedRecyclerView: androidx.recyclerview.widget.RecyclerView? = null

    override fun onAttachedToRecyclerView(recyclerView: androidx.recyclerview.widget.RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        attachedRecyclerView = recyclerView
    }

    override fun onDetachedFromRecyclerView(recyclerView: androidx.recyclerview.widget.RecyclerView) {
        super.onDetachedFromRecyclerView(recyclerView)
        if (attachedRecyclerView == recyclerView) {
            attachedRecyclerView = null
        }
    }

    fun setOnlyCurrentReelVisible(onlyCurrent: Boolean, activePos: Int = currentPlayingPosition) {
        isOnlyCurrentReelVisible = onlyCurrent
        activeReelPosition = activePos
        val rv = attachedRecyclerView ?: return
        for (i in 0 until rv.childCount) {
            val child = rv.getChildAt(i)
            val vh = rv.getChildViewHolder(child)
            if (vh != null) {
                if (onlyCurrent) {
                    if (vh.bindingAdapterPosition == activePos) {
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

    override fun onBindViewHolder(holder: ReelViewHolder, position: Int) {
        val reel = reels[position]
        adapterPosition = position
        val isCurrent = position == currentPlayingPosition

        // Properly detach player from previous view
        if (isCurrent && holder != currentViewHolder) {
            currentViewHolder?.detachPlayer()
            currentViewHolder = holder
        }

        applyCornerRadiusToViewHolder(holder)
        holder.bind(reel, isCurrent, position)
        probeSizesAround(holder.itemView.context, position)
        if (!areControlsVisible) {
            holder.setControlsVisibility(false, animate = false)
        }

        if (isOnlyCurrentReelVisible) {
            if (position == activeReelPosition) {
                holder.itemView.visibility = View.VISIBLE
                holder.itemView.alpha = 1f
            } else {
                holder.itemView.visibility = View.INVISIBLE
                holder.itemView.alpha = 0f
            }
        } else {
            holder.itemView.visibility = View.VISIBLE
            holder.itemView.alpha = 1f
        }
    }

    override fun onViewRecycled(holder: ReelViewHolder) {
        super.onViewRecycled(holder)
        Glide.with(holder.itemView.context).clear(holder.binding.reelImageView)
        holder.binding.reelImageView.setImageDrawable(null)
        holder.detachPlayer()
        if (holder == currentViewHolder) {
            currentViewHolder = null
        }
//        holder.release()
    }

    fun updateList(list: MutableList<Reel>){
        this.reels.clear()
        this.reels.addAll(list)
        notifyDataSetChanged()
        // Read every clip's real size right away (tiny reads), so none shows in a guessed size.
        attachedRecyclerView?.context?.let { ctx ->
            com.app.hihlo.utils.ClipSizeProbe.probeReels(ctx, list.take(40)) { onProbeFound(it) }
        }
    }

    fun updateReels(position: Int, isLike: Boolean) {
        reels[position].isLiked = if(isLike) 1 else 0
        notifyItemChanged(position)
    }

    fun appendReels(newReels: MutableList<Reel>) {
        val startIndex = reels.size                    // your internal list name (whatever you use)
        this.reels.addAll(newReels)
        notifyItemRangeInserted(startIndex, newReels.size)
    }

    fun getReel(position: Int): Reel? = reels.getOrNull(position)

    fun addItems(newItems: List<Reel>) {
        val start = this.reels.size
        this.reels.addAll(newItems)
        notifyItemRangeInserted(start, newItems.size)
    }
    fun updateLike(position: Int, updatedLikeStatus: Int) {
        if (position < 0 || position >= reels.size) return
        val previousStatus = reels[position].isLiked
        reels[position].isLiked = updatedLikeStatus
        if (previousStatus != updatedLikeStatus) {
            if (updatedLikeStatus == 1) {
                reels[position].likesCount++
            } else {
                reels[position].likesCount = (reels[position].likesCount - 1).coerceAtLeast(0)
            }
        }
        currentViewHolder?.sideOptionAdapter?.update(updatedLikeStatus, reels[position].likesCount)
    }
    fun updateComment(position: Int){
        (reels.getOrNull(position) ?: return).commentsCount++
        currentViewHolder?.sideOptionAdapter?.updateCommentCount()
    }

    /** Comments turned off / on for the clip on screen (Ajay 2026-12-15): redraw its rail. */
    fun refreshCommentsOff() {
        currentViewHolder?.sideOptionAdapter?.notifyDataSetChanged()
    }

    fun updateCommentCount(position: Int, count: Int){
        (reels.getOrNull(position) ?: return).commentsCount = count
        currentViewHolder?.sideOptionAdapter?.updateCommentCountDeleted(count)
    }

    fun updateFollow(position: Int, isAlreadyFollowed: Int){
        if (isAlreadyFollowed==2){
            reels[position].isFollowing = 1
            currentViewHolder?.followButtonLayout?.isVisible = false
        }else{
            reels[position].isFollowing = 2
            currentViewHolder?.followButtonText?.showFollowState(false)
            currentViewHolder?.followButtonLayout?.isVisible =
                reels[position].creatorId.toString() != currentUserId && currentViewHolder?.hasRepost != true
        }
    }

    fun updateStories(stories_List: List<Story>) {
        Log.e("TAG", "updateStories size = ${stories_List.size}")
        storiesList.clear()
        storiesList.addAll(stories_List)
    }

    fun getDefaultVideoCornerRadius(context: android.content.Context): Float {
        return 0f
    }

    fun applyCornerRadiusToViewHolder(vh: ReelViewHolder, radiusPx: Float? = null) {
        val finalRadius = if (radiusPx != null && radiusPx > 0f) radiusPx else 0f

        fun clearOutlineRecursively(view: View) {
            view.clipToOutline = false
            view.outlineProvider = ViewOutlineProvider.BACKGROUND
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    clearOutlineRecursively(view.getChildAt(i))
                }
            }
        }

        if (finalRadius <= 0f) {
            vh.binding.cardReelContainer.radius = 0f
            vh.binding.cardReelContainer.cornerRadius = 0f
            clearOutlineRecursively(vh.binding.cardReelContainer)
            clearOutlineRecursively(vh.binding.playerView)
            clearOutlineRecursively(vh.binding.reelImageView)
            vh.binding.cardReelContainer.invalidate()
            return
        }

        vh.binding.cardReelContainer.radius = finalRadius
        vh.binding.cardReelContainer.cornerRadius = finalRadius

        val outline = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, finalRadius)
            }
        }

        fun applyRecursively(view: View) {
            view.outlineProvider = outline
            view.clipToOutline = true
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    applyRecursively(view.getChildAt(i))
                }
            }
        }

        applyRecursively(vh.binding.cardReelContainer)
        vh.binding.cardReelContainer.invalidate()
    }

    fun setVideoCornerRadius(radiusPx: Float) {
        currentViewHolder?.let { vh ->
            applyCornerRadiusToViewHolder(vh, radiusPx)
        }
        val rv = attachedRecyclerView ?: return
        for (i in 0 until rv.childCount) {
            val child = rv.getChildAt(i)
            val vh = rv.getChildViewHolder(child) as? ReelViewHolder
            if (vh != null) {
                applyCornerRadiusToViewHolder(vh, radiusPx)
            }
        }
    }

    fun setVideoCardMargins(topRequested: Int, bottomRequested: Int, left: Int, right: Int) {
        com.app.hihlo.utils.ClipSizeLog.d("adapter setVideoCardMargins t=$topRequested b=$bottomRequested l=$left r=$right")
        val top = topRequested.coerceAtLeast(videoTopGapPx)
        val bottom = bottomRequested.coerceAtLeast(videoBottomGapPx)
        val applyTo = { vh: ReelViewHolder ->
            val lp = vh.binding.cardReelContainer.layoutParams as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams
            if (lp != null) {
                if (lp.topMargin != top || lp.bottomMargin != bottom || lp.leftMargin != left || lp.rightMargin != right) {
                    lp.topMargin = top
                    lp.bottomMargin = bottom
                    lp.leftMargin = left
                    lp.rightMargin = right
                    vh.binding.cardReelContainer.layoutParams = lp
                    vh.binding.cardReelContainer.requestLayout()
                }
            }
        }
        currentViewHolder?.let { applyTo(it) }
        val rv = attachedRecyclerView ?: return
        for (i in 0 until rv.childCount) {
            val child = rv.getChildAt(i)
            val vh = rv.getChildViewHolder(child) as? ReelViewHolder
            if (vh != null) {
                applyTo(vh)
            }
        }
    }

    /**
     * The small clip above the comments follows the sheet by scale only (Ajay 2026-12-27, laggy
     * comments): a new card size laid the whole clip and its video out again on every frame.
     */
    fun setVideoCardScale(scale: Float) {
        fun apply(vh: ReelViewHolder) {
            val card = vh.binding.cardReelContainer
            if (card.scaleX == scale && card.scaleY == scale) return
            card.pivotX = card.width / 2f
            card.pivotY = 0f
            card.scaleX = scale
            card.scaleY = scale
        }
        currentViewHolder?.let { apply(it) }
        val rv = attachedRecyclerView ?: return
        for (i in 0 until rv.childCount) (rv.getChildViewHolder(rv.getChildAt(i)) as? ReelViewHolder)?.let { apply(it) }
    }

    var areControlsVisible: Boolean = true
        private set

    fun setReelControlsVisible(visible: Boolean, animate: Boolean = true) {
        areControlsVisible = visible
        val vh = currentViewHolder ?: (attachedRecyclerView?.findViewHolderForAdapterPosition(currentPlayingPosition) as? ReelViewHolder)
        vh?.setControlsVisibility(visible, animate)
        val rv = attachedRecyclerView ?: return
        for (i in 0 until rv.childCount) {
            val child = rv.getChildAt(i)
            val childVh = rv.getChildViewHolder(child) as? ReelViewHolder
            childVh?.setControlsVisibility(visible, animate)
        }
    }

    /**
     * Reads ahead the real picture size of the clip at [position] and the next few (and the
     * one before), so their covers can be drawn in the video's own box before they show.
     */
    private fun probeSizesAround(ctx: android.content.Context, position: Int) {
        for (i in (position - 1)..(position + 3)) {
            val r = reels.getOrNull(i) ?: continue
            if (r.assetType == "I") continue
            val url = r.playback_url?.takeIf { it.isNotBlank() } ?: r.assetUrl
            com.app.hihlo.utils.ClipSizeProbe.probe(ctx, url) { onProbeFound(it) }
        }
    }

    private fun onProbeFound(found: String) {
        val rv = attachedRecyclerView ?: return
        for (c in 0 until rv.childCount) {
            val vh = rv.getChildViewHolder(rv.getChildAt(c)) as? ReelViewHolder ?: continue
            if (vh.sizeKeyOf() == found) vh.onSizeLearned()
        }
    }

    fun setVideoResizeMode(resizeMode: Int) {
        com.app.hihlo.utils.ClipSizeLog.d("adapter setVideoResizeMode $resizeMode")
        currentResizeMode = resizeMode
        currentViewHolder?.takeIf { !it.isRotated }?.applyNormalResizeMode()
        val rv = attachedRecyclerView ?: return
        for (i in 0 until rv.childCount) {
            val child = rv.getChildAt(i)
            val vh = rv.getChildViewHolder(child) as? ReelViewHolder
            if (vh?.isRotated == true) continue
            vh?.applyNormalResizeMode()
        }
    }

    companion object {
        /** Buffering shorter than this shows only the thumbnail, no spinner. */
        private const val LOADER_DELAY_MS = 800L
        /** A frame taken this early in a clip counts as its first frame. */
        private const val FIRST_FRAME_MAX_MS = 400L
        /** Same, while a still picture of the clip is showing (only a real, long stall). */
        private const val LOADER_DELAY_OVER_PICTURE_MS = 2500L
        /** Largest pinch zoom on a Clip. */
        private const val MAX_ZOOM = 4f

        /** A picture within 15% of the card's own shape fills it; any other shape is shown whole. */
        fun fillsCard(srcW: Float, srcH: Float, cardW: Float, cardH: Float): Boolean {
            if (srcW <= 0f || srcH <= 0f || cardW <= 0f || cardH <= 0f) return true
            val r = (srcW / srcH) / (cardW / cardH)
            return r in 0.85f..1.18f
        }

        /**
         * [videoShape] = the clip's own picture shape when known: the cover is then drawn only
         * inside the box the video will use (padding + cropToPadding), filling that box.
         */
        fun applyFixedWidth(imageView: ImageView, videoShape: Pair<Float, Float>? = null) {
            imageView.post {
                val d = imageView.drawable ?: return@post
                val fullW = imageView.width
                val fullH = imageView.height
                if (fullW > 0 && fullH > 0) {
                    var padX = 0
                    var padY = 0
                    if (videoShape != null && videoShape.first > 0f && videoShape.second > 0f &&
                        !fillsCard(videoShape.first, videoShape.second, fullW.toFloat(), fullH.toFloat())
                    ) {
                        // Same box AspectRatioFrameLayout FIT gives the video.
                        val s = minOf(fullW / videoShape.first, fullH / videoShape.second)
                        padX = ((fullW - videoShape.first * s) / 2f).toInt().coerceAtLeast(0)
                        padY = ((fullH - videoShape.second * s) / 2f).toInt().coerceAtLeast(0)
                    }
                    if (imageView.paddingLeft != padX || imageView.paddingTop != padY ||
                        imageView.paddingRight != padX || imageView.paddingBottom != padY
                    ) {
                        imageView.setPadding(padX, padY, padX, padY)
                    }
                    imageView.cropToPadding = true
                    if (videoShape != null && (padX > 0 || padY > 0)) {
                        // Fill the video's box (crop the cover to it).
                        val vw = fullW - 2 * padX
                        val vh = fullH - 2 * padY
                        val dw = d.intrinsicWidth
                        val dh = d.intrinsicHeight
                        if (dw > 0 && dh > 0 && vw > 0 && vh > 0) {
                            val sc = maxOf(vw.toFloat() / dw, vh.toFloat() / dh)
                            imageView.scaleType = ImageView.ScaleType.MATRIX
                            val m = android.graphics.Matrix()
                            m.setScale(sc, sc)
                            m.postTranslate(padX + (vw - dw * sc) * 0.5f, padY + (vh - dh * sc) * 0.5f)
                            imageView.imageMatrix = m
                            return@post
                        }
                    }
                    if (videoShape != null) {
                        // Screen-shaped video: it fills the card, so the cover fills it too.
                        val dw = d.intrinsicWidth
                        val dh = d.intrinsicHeight
                        if (dw > 0 && dh > 0) {
                            val sc = maxOf(fullW.toFloat() / dw, fullH.toFloat() / dh)
                            imageView.scaleType = ImageView.ScaleType.MATRIX
                            val m = android.graphics.Matrix()
                            m.setScale(sc, sc)
                            m.postTranslate((fullW - dw * sc) * 0.5f, (fullH - dh * sc) * 0.5f)
                            imageView.imageMatrix = m
                            return@post
                        }
                    }
                }
                val dwidth = d.intrinsicWidth
                val dheight = d.intrinsicHeight
                val vwidth = imageView.width - imageView.paddingLeft - imageView.paddingRight
                val vheight = imageView.height - imageView.paddingTop - imageView.paddingBottom
                if (dwidth <= 0 || dheight <= 0 || vwidth <= 0 || vheight <= 0) return@post

                // Same rule as the video (normalResizeMode): a screen-shaped cover fills the card
                // (RESIZE_MODE_ZOOM), any other shape is shown whole (RESIZE_MODE_FIT). It used
                // to always fill, so a 16:9 clip opened zoomed in and then shrank when the
                // video started (Ajay 2026-12-16, "shuru mein badi, phir chhoti").
                val scaleX = vwidth.toFloat() / dwidth.toFloat()
                val scaleY = vheight.toFloat() / dheight.toFloat()
                val fill = fillsCard(dwidth.toFloat(), dheight.toFloat(), vwidth.toFloat(), vheight.toFloat())
                val scale = if (fill) maxOf(scaleX, scaleY) else minOf(scaleX, scaleY)
                val dx = imageView.paddingLeft + (vwidth - dwidth * scale) * 0.5f
                val dy = imageView.paddingTop + (vheight - dheight * scale) * 0.5f

                imageView.scaleType = ImageView.ScaleType.MATRIX
                val m = android.graphics.Matrix()
                m.setScale(scale, scale)
                m.postTranslate(dx, dy)
                imageView.imageMatrix = m
            }
        }
    }

    override fun getItemCount(): Int = reels.size
}

/** Player box for a rotated clip (see ReelViewHolder.rotatedBox). Top level: an inner class can't hold a nested class. */
internal class ReelRotatedBox(val width: Int, val height: Int, val shiftX: Float, val shiftY: Float)

/** Rows / columns darker than this (0-255) count as black bars round a clip's picture. */
private const val BAR_LUMA = 28
