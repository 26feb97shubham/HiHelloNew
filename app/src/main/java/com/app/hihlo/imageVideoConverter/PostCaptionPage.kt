package com.app.hihlo.imageVideoConverter

import com.app.hihlo.utils.uiDensity
import android.app.Activity
import android.graphics.Bitmap
import android.app.Dialog
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.widget.AppCompatButton
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.CompositePageTransformer
import androidx.viewpager2.widget.MarginPageTransformer
import androidx.viewpager2.widget.ViewPager2
import com.app.hihlo.R
import com.bumptech.glide.Glide
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * New Post caption page (client design 2026-12-05), same look as the New Story
 * caption page: a carousel of the post's items (photos, videos or a mix) with
 * the selected one in the middle and the others peeking in from the left and
 * right, the Caption box that opens [StoryCaptionEditor] full screen, and the
 * gradient Upload button. Videos show a duration pill and can be played and
 * paused here.
 */
class PostCaptionPage private constructor(
    private val activity: Activity,
    private val items: List<Item>,
    /** Width / height of every card (the post's ratio). */
    private val ratio: Float,
    startIndex: Int,
    initialCaption: String,
    private val onBack: () -> Unit,
    private val onUpload: (caption: String) -> Unit
) {

    /**
     * [preview] = the item exactly as cropped on the edit page (a video's cropped cover frame).
     * A video's [uri] is still the picked clip (for the cover picker); the card shows [preview]
     * so nothing more is cut than on the edit page (Ajay 2026-12-18, "side se video cut").
     */
    data class Item(
        val uri: Uri,
        val isVideo: Boolean,
        val preview: Uri? = null,
        val clipStartMs: Long = 0L,
        val clipEndMs: Long = 0L,
        val renderFrame: ((Long) -> Bitmap?)? = null
    )

    private val view: View = LayoutInflater.from(activity).inflate(R.layout.pop_up_post_caption, null)
    private val dialog = androidx.activity.ComponentDialog(activity, R.style.FullWidthDialog2).apply { setContentView(view) }
    private val pager: ViewPager2 = view.findViewById(R.id.mediaPager)
    private val tvCounter: TextView = view.findViewById(R.id.tvMediaCounter)
    private val tvCount: TextView = view.findViewById(R.id.tvCaptionCount)
    private val tvCaptionPreview: TextView = view.findViewById(R.id.tvCaptionPreview)
    private val btnUpload: AppCompatButton = view.findViewById(R.id.btnUpload)
    private var caption: String = initialCaption.take(StoryCaptionEditor.MAX_CAPTION_LENGTH)
    private var editor: Dialog? = null

    private var player: ExoPlayer? = null
    private var playingPosition = RecyclerView.NO_POSITION
    private val durations = HashMap<Int, Long>()
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val adapter = MediaAdapter()
    /** Cover picked with "Edit cover" (first item), shown on its card. */
    private var pickedCover: Bitmap? = null

    init {
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawableResource(android.R.color.black)
            addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
            clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
            // Grey page like the Story caption page (Ajay 2026-12-18), down behind the
            // phone's nav buttons too.
            statusBarColor = PAGE_GREY
            navigationBarColor = PAGE_GREY
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(PAGE_GREY))
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                isNavigationBarContrastEnforced = false
            }
            setDimAmount(0f)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        }
        view.setBackgroundColor(PAGE_GREY)
        styleTitle()
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }

        setupPager(startIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)))
        renderCaption()

        fun openEditor(action: StoryCaptionEditor.StartAction) {
            if (editor?.isShowing == true) return
            editor = StoryCaptionEditor.open(activity, "Add a new post", caption, action, greyPage = true) { text ->
                caption = text
                renderCaption()
            }
        }
        view.findViewById<View>(R.id.captionBox).setOnClickListener { openEditor(StoryCaptionEditor.StartAction.NONE) }
        tvCaptionPreview.setOnClickListener { openEditor(StoryCaptionEditor.StartAction.NONE) }
        view.findViewById<View>(R.id.btnCaptionEmoji).setOnClickListener { openEditor(StoryCaptionEditor.StartAction.EMOJI) }
        view.findViewById<View>(R.id.btnCaptionMention).setOnClickListener { openEditor(StoryCaptionEditor.StartAction.MENTION) }
        view.findViewById<View>(R.id.btnCaptionHash).setOnClickListener { openEditor(StoryCaptionEditor.StartAction.HASHTAG) }

        view.findViewById<View>(R.id.ivBack).setOnClickListener { goBack() }
        // Phone back = the back arrow (a key listener never sees it on Android 13+).
        com.app.hihlo.utils.DialogBack.handle(dialog) { goBack() }
        dialog.setOnDismissListener { release() }

        // "Turn off commenting" switch (Ajay 2026-12-15), sent with the upload.
        com.app.hihlo.utils.CommentsOff.bindCaptionRow(view.findViewById(R.id.rowCommentsOff))

        btnUpload.setOnClickListener {
            if (!btnUpload.isEnabled) return@setOnClickListener
            stopPlayback()
            setUploading(true)
            onUpload(caption)
        }
    }

    /** Post icon + "Add a new post", like the Story / Clip caption titles (Ajay 2026-12-18). */
    private fun styleTitle() {
        val title = view.findViewById<TextView>(R.id.tvTitle) ?: return
        title.text = "Add a new post"
        CaptionPageStyle.titleIcon(title, CaptionPageStyle.Kind.POST)
    }

    val isShowing: Boolean get() = dialog.isShowing

    fun show() = dialog.show()

    fun dismiss() {
        if (dialog.isShowing) dialog.dismiss() else release()
    }

    /** Called by the screen when the upload could not start, so Upload works again. */
    fun setUploading(uploading: Boolean) {
        btnUpload.isEnabled = !uploading
        btnUpload.alpha = if (uploading) 0.7f else 1f
        btnUpload.text = if (uploading) "Uploading..." else "Upload"
    }

    private fun goBack() {
        if (!btnUpload.isEnabled) return
        dialog.dismiss()
        onBack()
    }

    private fun renderCaption() {
        tvCaptionPreview.text = caption
        tvCount.text = StoryCaptionEditor.countText(caption.length)
    }

    // ---------------------------------------------------------------- carousel

    /** Card height in px once the pager has its size (-1 = fill the pager). */
    private var cardHeightPx = -1

    /** Card width in px once the pager has its size (-1 = not known yet). */
    private var cardWidthPx = -1

    /**
     * Ajay 2026-12-16: a single video always previews in a FIXED 9:16 frame, whatever the
     * video's own ratio; the video sits inside it in the shape it will be posted in.
     */
    private val singleVideo: Boolean by lazy { items.singleOrNull()?.isVideo == true }

    /** Shape the single video is posted in: the editor frame, else the clip's own ratio. */
    private val singleVideoShape: Float by lazy {
        (if (ratio > 0f) ratio else items.singleOrNull()?.let { mediaRatio(it) })
            ?.takeIf { it > 0f } ?: (9f / 16f)
    }

    private fun setupPager(startIndex: Int) {
        val dm = activity.resources.displayMetrics
        val gap = (12 * dm.uiDensity).toInt()
        // The pager fills all the free height between the header and the caption; the card
        // gets the biggest size that fits it with the post's ratio (see applyCardSize).
        pager.post { applyCardSize() }
        pager.offscreenPageLimit = 1
        (pager.getChildAt(0) as? RecyclerView)?.apply {
            clipToPadding = false
            clipChildren = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        pager.setPageTransformer(CompositePageTransformer().apply {
            addTransformer(MarginPageTransformer(gap))
            addTransformer { page, position ->
                val d = abs(position).coerceAtMost(1f)
                page.scaleY = 1f - 0.12f * d
                page.alpha = 1f - 0.4f * d
            }
        })
        pager.adapter = adapter
        pager.setCurrentItem(startIndex, false)
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                if (position != playingPosition) stopPlayback()
                updateCounter(position)
            }
        })
        updateCounter(startIndex)
    }

    private fun applyCardSize() {
        val dm = activity.resources.displayMetrics
        val screenW = dm.widthPixels
        val freeH = pager.height.takeIf { it > 0 } ?: return
        // Same small card as the story / video caption page (at most 60% of the screen
        // wide), so the neighbours peek in on both sides when there are several items.
        val (w, h) = if (items.size == 1) singleCardSize(screenW, freeH)
            else com.app.hihlo.utils.StoryCardLayout.captionPreviewSize(activity, ratio, freeH)
        val cardW = w.toFloat()
        val cardH = h.toFloat()
        val sidePad = ((screenW - cardW) / 2f).toInt().coerceAtLeast(0)
        (pager.getChildAt(0) as? RecyclerView)?.setPadding(sidePad, 0, sidePad, 0)
        cardHeightPx = cardH.toInt()
        cardWidthPx = cardW.toInt()
        // Ajay design 2026-12-12: one fixed preview area (the height of a full-width 4:3
        // card). Every ratio sits centred in it: wide ones (16:9) full width, tall ones
        // (4:5, 3:4, 5:7, 1:1) full area height. Caption always starts at the same place.
        val zoneH = if (items.size == 1) singleZoneHeight(screenW, freeH) else cardHeightPx
        (pager.layoutParams as? androidx.constraintlayout.widget.ConstraintLayout.LayoutParams)?.let { lp ->
            lp.height = zoneH
            pager.layoutParams = lp
        }
        // Caption box: fixed height like the design (~200dp), smaller only when the phone
        // has no room above Upload.
        val box = view.findViewById<View>(R.id.captionBox)
        box.post {
            val d = activity.resources.displayMetrics.uiDensity
            val loc = IntArray(2); val up = IntArray(2)
            // Room ends at the "Turn off commenting" row above Upload (Ajay 2026-12-15).
            val below = view.findViewById<View>(R.id.rowCommentsOff)?.takeIf { it.visibility == View.VISIBLE } ?: btnUpload
            box.getLocationOnScreen(loc); below.getLocationOnScreen(up)
            val room = up[1] - (16 * d).toInt() - loc[1]
            val want = minOf((200 * d).toInt(), room).coerceAtLeast((88 * d).toInt())
            if (box.layoutParams.height != want) box.layoutParams = box.layoutParams.apply { height = want }
        }
        adapter.notifyDataSetChanged()
        // The pager was placed on the start item before the side padding existed, so the
        // selected card sat off-centre with the neighbour overlapping it and the scale of
        // the old place (Ajay screenshot, 2026-12-07). Snap it to the centre again and
        // redo the page scale once the new size is laid out.
        pager.post {
            val rv = pager.getChildAt(0) as? RecyclerView ?: return@post
            (rv.layoutManager as? androidx.recyclerview.widget.LinearLayoutManager)
                ?.scrollToPositionWithOffset(pager.currentItem, 0)
            rv.post { pager.requestTransform() }
        }
    }

    /**
     * Single photo / video (Ajay 2026-12-11): the card is the screen width with a small
     * side margin and its height follows the post's ratio, like the post will look in the
     * feed. Only when that is taller than the free space does it shrink, keeping the ratio.
     * The 3dp gradient ring sits outside the media, so the ratio is applied inside it.
     */
    /**
     * The single item's OWN width / height. The editor frame ratio the screen passes can
     * differ from the prepared file (Ajay 2026-12-11 screenshot: the photo's left side was
     * cut by centerCrop), so the card follows the real picture / video and nothing is cut.
     */
    private val singleRatio: Float by lazy {
        // A video here is still the picked (uncropped) clip; its post shape is the ratio
        // chosen in the editor (Ajay 2026-12-12: video must look exactly like photos).
        // Ajay 2026-12-16: one video = fixed 9:16 card (the video's shape sits inside it).
        if (singleVideo) return@lazy 9f / 16f
        items.singleOrNull()?.let { if (it.isVideo && ratio > 0f) ratio else mediaRatio(it) }
            ?.takeIf { it > 0f } ?: (if (ratio > 0f) ratio else 1f)
    }

    private fun mediaRatio(item: Item): Float? = try {
        if (item.isVideo) {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(activity, item.uri)
                val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toFloatOrNull() ?: 0f
                val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toFloatOrNull() ?: 0f
                val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                if (w <= 0f || h <= 0f) null else if (rot == 90 || rot == 270) h / w else w / h
            } finally {
                try { r.release() } catch (_: Exception) {}
            }
        } else {
            val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            activity.contentResolver.openInputStream(item.uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, o) }
            val rotated = activity.contentResolver.openInputStream(item.uri)?.use {
                when (android.media.ExifInterface(it).getAttributeInt(
                    android.media.ExifInterface.TAG_ORIENTATION,
                    android.media.ExifInterface.ORIENTATION_NORMAL
                )) {
                    android.media.ExifInterface.ORIENTATION_ROTATE_90,
                    android.media.ExifInterface.ORIENTATION_ROTATE_270,
                    android.media.ExifInterface.ORIENTATION_TRANSPOSE,
                    android.media.ExifInterface.ORIENTATION_TRANSVERSE -> true
                    else -> false
                }
            } ?: false
            val w = o.outWidth.toFloat()
            val h = o.outHeight.toFloat()
            if (w <= 0f || h <= 0f) null else if (rotated) h / w else w / h
        }
    } catch (_: Exception) {
        null
    }

    /** Height of the preview area: a full-width 4:3 card, capped by the free space. */
    private fun singleZoneHeight(screenW: Int, freeH: Int): Int {
        val d = activity.resources.displayMetrics.uiDensity
        // No pink ring any more (PR 227): no extra room for it, so the media fills the card.
        val ring = 0f
        val w = screenW - 2 * (12 * d)
        return minOf(((w - ring) * 3f / 4f + ring).toInt(), freeH)
    }

    private fun singleCardSize(screenW: Int, freeH: Int): Pair<Int, Int> {
        val d = activity.resources.displayMetrics.uiDensity
        // No pink ring any more (PR 227): no extra room for it, so the media fills the card.
        val ring = 0f
        val r = singleRatio
        val zoneH = singleZoneHeight(screenW, freeH).toFloat()
        var w = screenW - 2 * (12 * d)
        var h = (w - ring) / r + ring
        if (h > zoneH) {
            h = zoneH
            w = (h - ring) * r + ring
        }
        return Pair(w.toInt(), h.toInt())
    }

    private fun updateCounter(position: Int) {
        tvCounter.visibility = if (items.size > 1) View.VISIBLE else View.GONE
        tvCounter.text = "${position + 1} / ${items.size}"
    }

    private inner class MediaHolder(v: View) : RecyclerView.ViewHolder(v) {
        val image: ImageView = v.findViewById(R.id.ivMedia)
        val playerView: PlayerView = v.findViewById(R.id.mediaPlayerView)
        val duration: TextView = v.findViewById(R.id.tvDuration)
        val playPause: ImageView = v.findViewById(R.id.btnMediaPlayPause)
        val card: View = v.findViewById(R.id.mediaCard)
        val editCover: View = v.findViewById(R.id.btnEditCover)
    }

    private inner class MediaAdapter : RecyclerView.Adapter<MediaHolder>() {
        override fun getItemCount() = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            MediaHolder(LayoutInflater.from(parent.context).inflate(R.layout.item_post_caption_media, parent, false).also { v ->
                // No pink ring, small rounded black card like the Story caption page (Ajay 2026-12-18).
                v.findViewById<View>(R.id.mediaBorder)?.apply { background = null; setPadding(0, 0, 0, 0) }
                v.findViewById<androidx.cardview.widget.CardView>(R.id.mediaCard)?.radius =
                    v.resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._5sdp).toFloat()
                // Length pill = the number only, 40% smaller and higher; Edit cover 20% smaller
                // (Ajay 2026-12-18, same as the Story / Clip caption pages).
                v.findViewById<TextView>(R.id.tvDuration)?.let { CaptionPageStyle.durationPill(it) }
                v.findViewById<View>(R.id.btnEditCover)?.let { CaptionPageStyle.editCoverPill(it) }
            })

        override fun onBindViewHolder(holder: MediaHolder, position: Int) {
            val item = items[position]
            if (cardHeightPx > 0) {
                val border = holder.itemView.findViewById<View>(R.id.mediaBorder)
                if (border.layoutParams.height != cardHeightPx) {
                    border.layoutParams = border.layoutParams.apply { height = cardHeightPx }
                }
            }
            // One item: the card already has the picture's ratio; fitCenter makes sure no
            // edge is ever cut. Several items keep the filled (centerCrop) cards.
            // A video shows its edit-page crop whole (fitCenter): the old centre crop of the
            // picked clip cut the sides (Ajay 2026-12-18).
            val shown = item.preview ?: item.uri
            if (singleVideo && item.isVideo && item.preview != null) {
                // The box already has the video's posted shape (fitSingleVideoBox): fill it
                // edge to edge, no thin side gap (Ajay 2026-12-18).
                holder.image.scaleType = ImageView.ScaleType.FIT_XY
                Glide.with(activity).load(shown).into(holder.image)
            } else if (item.isVideo || items.size == 1) {
                holder.image.scaleType = ImageView.ScaleType.FIT_CENTER
                Glide.with(activity).load(shown).fitCenter().into(holder.image)
            } else {
                holder.image.scaleType = ImageView.ScaleType.CENTER_CROP
                Glide.with(activity).load(shown).centerCrop().into(holder.image)
            }
            fitSingleVideoBox(holder)
            holder.image.visibility = View.VISIBLE
            holder.playerView.visibility = View.GONE
            holder.playerView.player = null

            holder.playPause.visibility = View.GONE
            holder.card.setOnClickListener(null)
            holder.card.isClickable = false
            holder.editCover.visibility = View.GONE
            if (!item.isVideo) {
                holder.duration.visibility = View.GONE
                return
            }
            // Post video (Ajay 2026-12-18): no play option here, the video does not play;
            // only "Edit cover". The post's cover comes from its first item, so the button
            // shows on the first page when that is a video.
            showDuration(holder, position, item)
            pickedCover?.takeIf { position == 0 }?.let { holder.image.setImageBitmap(it) }
            if (position == 0) {
                holder.editCover.visibility = View.VISIBLE
                holder.editCover.setOnClickListener {
                    PostCoverPicker.show(activity, item.uri, item.clipStartMs, item.clipEndMs, item.renderFrame) { bmp ->
                        pickedCover = bmp
                        holder.image.setImageBitmap(bmp)
                        if (!singleVideo) CaptionPageStyle.fillWhenClose(holder.image)
                    }
                }
            }
        }

        override fun onViewRecycled(holder: MediaHolder) {
            if (holder.playerView.player != null) holder.playerView.player = null
        }
    }

    /**
     * Single video: the 9:16 card stays black and the video (cover + player) gets a centred
     * box in the shape it is posted in, fitted whole: a 16:9 video full width with black above
     * and below, a 1:1 / 4:5 one full width, a 9:16 one fills the card. Size is set before the
     * first draw from the known card size, so nothing jumps.
     */
    private fun fitSingleVideoBox(holder: MediaHolder) {
        if (!singleVideo || cardWidthPx <= 0 || cardHeightPx <= 0) return
        // No inner gap: the video reaches the card's edges (Ajay 2026-12-18, "side se
        // thodi chhut rahi"; the pink ring that needed the gap is gone).
        val innerW = cardWidthPx.toFloat()
        val innerH = cardHeightPx.toFloat()
        if (innerW <= 0f || innerH <= 0f) return
        val shape = singleVideoShape
        var w = innerW
        var h = w / shape
        if (h > innerH) {
            h = innerH
            w = h * shape
        }
        for (v in listOf<View>(holder.image, holder.playerView)) {
            val lp = v.layoutParams as? FrameLayout.LayoutParams ?: continue
            if (lp.width != w.toInt() || lp.height != h.toInt() || lp.gravity != Gravity.CENTER) {
                v.layoutParams = FrameLayout.LayoutParams(w.toInt(), h.toInt(), Gravity.CENTER)
            }
        }
    }

    private fun showDuration(holder: MediaHolder, position: Int, item: Item) {
        val uri = item.uri
        // Trimmed clip: the pill shows the trimmed length.
        if (item.clipEndMs > item.clipStartMs) durations[position] = item.clipEndMs - item.clipStartMs
        durations[position]?.let {
            holder.duration.text = formatTime(it)
            holder.duration.visibility = View.VISIBLE
            return
        }
        holder.duration.visibility = View.GONE
        io.execute {
            val r = MediaMetadataRetriever()
            val ms = try {
                r.setDataSource(activity, uri)
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            } catch (_: Exception) {
                0L
            } finally {
                try { r.release() } catch (_: Exception) {}
            }
            main.post {
                durations[position] = ms
                if (holder.bindingAdapterPosition == position && ms > 0) {
                    holder.duration.text = formatTime(ms)
                    holder.duration.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun togglePlayback(holder: MediaHolder, position: Int) {
        if (pager.currentItem != position) {
            pager.currentItem = position
            return
        }
        val p = player ?: ExoPlayer.Builder(activity).build().also { created ->
            player = created
            created.repeatMode = Player.REPEAT_MODE_ONE
            created.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) = refreshPlayingHolder()
                override fun onRenderedFirstFrame() {
                    currentHolder()?.image?.visibility = View.GONE
                }
            })
        }
        if (playingPosition != position) {
            stopPlayback()
            playingPosition = position
            p.setMediaItem(MediaItem.fromUri(items[position].uri))
            p.prepare()
            attach(holder)
            p.play()
            return
        }
        if (p.isPlaying) p.pause() else p.play()
    }

    private fun attach(holder: MediaHolder) {
        val p = player ?: return
        holder.playerView.visibility = View.VISIBLE
        holder.playerView.player = p
        refreshPlayingHolder()
    }

    private fun currentHolder(): MediaHolder? {
        if (playingPosition == RecyclerView.NO_POSITION) return null
        val rv = pager.getChildAt(0) as? RecyclerView ?: return null
        return rv.findViewHolderForAdapterPosition(playingPosition) as? MediaHolder
    }

    private fun refreshPlayingHolder() {
        val holder = currentHolder() ?: return
        val playing = player?.isPlaying == true
        holder.playPause.setImageResource(if (playing) R.drawable.ic_story_caption_pause else R.drawable.ic_story_caption_play)
        holder.playPause.visibility = View.VISIBLE
        holder.playPause.removeCallbacks(hidePlayButton)
        if (playing) holder.playPause.postDelayed(hidePlayButton, 1200L)
    }

    private val hidePlayButton = Runnable {
        if (player?.isPlaying == true) currentHolder()?.playPause?.visibility = View.GONE
    }

    private fun stopPlayback() {
        val holder = currentHolder()
        player?.pause()
        player?.stop()
        holder?.let {
            it.playerView.player = null
            it.playerView.visibility = View.GONE
            it.image.visibility = View.VISIBLE
            it.playPause.visibility = View.VISIBLE
            it.playPause.setImageResource(R.drawable.ic_story_caption_play)
        }
        playingPosition = RecyclerView.NO_POSITION
    }

    private fun release() {
        stopPlayback()
        player?.release()
        player = null
        editor?.dismiss()
        io.shutdownNow()
    }

    private fun formatTime(ms: Long): String {
        val total = (ms + 500L) / 1000L
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) String.format("%02d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
    }

    companion object {
        private val PAGE_GREY = 0xFF1C1C1C.toInt()

        fun show(
            activity: Activity,
            items: List<Item>,
            ratio: Float,
            startIndex: Int,
            initialCaption: String,
            onBack: () -> Unit,
            onUpload: (caption: String) -> Unit
        ): PostCaptionPage = PostCaptionPage(
            activity, items, if (ratio > 0f) ratio else 4f / 5f, startIndex, initialCaption, onBack, onUpload
        ).also { it.show() }
    }
}
