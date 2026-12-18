package com.app.hihlo.ui.profile.adapter

import com.app.hihlo.utils.uiDensity
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.databinding.AdapterShowProfileMediaBinding
import com.app.hihlo.model.get_profile.Posts
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.request.RequestOptions

/**
 * Profile grid, Instagram style. Posts tab: every tile is the same 3:4 portrait rectangle, whatever the
 * post's ratio. Videos tab ([tallTiles] = true): every tile is a 9:16 rectangle.
 * Thin 1dp gap (0.5dp margin per tile), no rounded corners. Each tile shows the photo /
 * video icon top-left and, for videos, the length bottom-right (like the picker).
 */
class AdapterProfileMedia(
    val posts: Posts,
    val tallTiles: Boolean = false,
    /** Saved / Reposts grids (Ajay 2026-12-18): icon by TYPE, Clip / Post / Thought. */
    val typeBadges: Boolean = false,
    val getSelectedItem: (Int) -> Unit
) : RecyclerView.Adapter<AdapterProfileMedia.ViewHolder>() {

    /** Width of one of the 3 grid columns (inside the 0.5dp tile margins). */
    private var cellW = 0

    private fun cellWidth(view: android.view.View): Int {
        if (cellW > 0) return cellW
        val dm = view.resources.displayMetrics
        return ((dm.widthPixels - 4 * dm.uiDensity) / 3f - dm.uiDensity).toInt()
    }

    class ViewHolder(val binding: AdapterShowProfileMediaBinding): RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        if (parent.width > 0) {
            val dm = parent.resources.displayMetrics
            cellW = ((parent.width - parent.paddingLeft - parent.paddingRight) / 3f - dm.uiDensity).toInt()
        }
        return ViewHolder(AdapterShowProfileMediaBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    override fun getItemCount(): Int {
        return posts.data.size
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val isVideo = posts.data[position].asset_type == "V"
        holder.binding.isVideoIcon.isVisible = false
        val thought = isThought(posts.data[position])
        // One badge per tile (Ajay 2026-12-10): single photo = photo icon, several photos /
        // videos = stacked-squares icon, clip / video = play-in-circle icon.
        val multi = !thought && mediaCount(
            posts.data[position],
            (if (isVideo) posts.data[position].playback_url else posts.data[position].asset_url)
                ?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
        ) > 1
        holder.binding.ivMediaType.setImageResource(
            when {
                thought -> com.app.hihlo.R.drawable.ic_upload_menu_thought
                typeBadges && posts.data[position].savedKind == com.app.hihlo.utils.SavedStore.KIND_CLIP ->
                    com.app.hihlo.R.drawable.ic_media_clip
                typeBadges -> if (multi) com.app.hihlo.R.drawable.ic_media_carousel else com.app.hihlo.R.drawable.ic_media_photo
                multi -> com.app.hihlo.R.drawable.ic_media_carousel
                isVideo -> com.app.hihlo.R.drawable.ic_media_clip
                else -> com.app.hihlo.R.drawable.ic_media_photo
            }
        )
        holder.binding.multiImageIcon.isVisible = false
        // No video length ("min") on post or clip tiles (Ajay 2026-12-10).
        com.app.hihlo.utils.VideoFrameCache.cancelDuration(holder.binding.tvDuration)
        holder.binding.tvDuration.isVisible = false
        holder.binding.thoughtTileText.isVisible = thought
        if (thought) {
            // Thought (Ajay 2026-12-09): before, the tile tried to load an image from a post
            // that has none and stayed an empty box. Now its text is the tile.
            bindThoughtTile(holder, position)
            return
        }

        holder.binding.apply {
            /*if (posts.data[position].asset_type == "V") {
                image.updateLayoutParams {
                    height = (200 * holder.binding.root.resources.displayMetrics.uiDensity).toInt()
                }
            } else {
                image.updateLayoutParams {
                    height = (140 * holder.binding.root.resources.displayMetrics.uiDensity).toInt()
                }
            }

            val urls = posts.data[position].asset_url?.split(",")?.map { it.trim() } ?: emptyList()
            val firstUrl = urls.firstOrNull() ?: posts.data[position].asset_url*/
            //added later___________________________________________________
            var urls: List<String>
            var firstUrl: String?

            if (posts.data[position].asset_type == "V") {
                urls = posts.data[position].playback_url?.split(",")?.map { it.trim() } ?: emptyList()
                firstUrl = urls.firstOrNull() ?: posts.data[position].playback_url

            } else {
                urls = posts.data[position].asset_url?.split(",")?.map { it.trim() } ?: emptyList()
                firstUrl = urls.firstOrNull() ?: posts.data[position].asset_url
            }
            // Same size for every tile: 3:4 portrait on Posts, 9:16 on Videos (Instagram).
            image.updateLayoutParams { height = if (tallTiles) cellWidth(root) * 16 / 9 else cellWidth(root) * 4 / 3 }
            //____________________________________________________________________
            // Try every image the API may give for this post, in order, so a tile is never left black:
            // server thumbnail, per-media thumbnails, the locally cached cover, the Bunny thumbnail next to
            // an HLS playlist. If none of them loads (or there is none), a video tile reads a frame from
            // the video itself (VideoFrameCache: Glide can't read frames from online videos).
            val item = posts.data[position]
            val tileW = cellWidth(root)
            val tileH = image.layoutParams.height.takeIf { it > 0 } ?: tileW
            val videos = if (item.asset_type == "V") videoCandidates(item, firstUrl) else emptyList()
            loadTile(image, tileCandidates(root.context, item, firstUrl), tileW, tileH, videos)

            val viewCountValue = posts.data[position].views ?: posts.data[position].viewCount ?: posts.data[position].viewsCount ?: posts.data[position].view_count ?: posts.data[position].views_count ?: posts.data[position].post_views ?: 0
            // Show the pill badge with white eye icon + white count text
            viewCountContainer.isVisible = true
            viewCountText.text = com.app.hihlo.utils.RTVariable.formatCount(viewCountValue)
            image.setOnClickListener {
                getSelectedItem(position)
            }

        }
    }
    private fun mediaCount(item: com.app.hihlo.model.get_profile.Data, urls: List<String>): Int {
        val fromMedia = item.media.count { !it.original_url.isNullOrBlank() || !it.playback_url.isNullOrBlank() }
        val fromAsset = item.asset_url?.split(",")?.count { it.isNotBlank() } ?: 0
        return maxOf(fromMedia, fromAsset, urls.size)
    }

    private fun bindThoughtTile(holder: ViewHolder, position: Int) {
        val item = posts.data[position]
        holder.binding.apply {
            image.updateLayoutParams { height = if (tallTiles) cellWidth(root) * 16 / 9 else cellWidth(root) * 4 / 3 }
            com.app.hihlo.utils.VideoFrameCache.cancel(image)
            Glide.with(image).clear(image)
            image.setImageDrawable(null)
            // Size by letter count (Ajay spec 2026-12-14, own + other profiles):
            //   1-20: 30sp, 2 lines, centred      21-30: 26sp, 3 lines, centred
            //   31-42: 22sp, 4 lines (centred Hindi, left English)
            //   43-60: 18sp, 4      61-75: 16sp, 6      76-100: 14sp, 6
            //   101-150: 12sp, 7    151+: 12sp, 8 lines then "..."; never below 12sp.
            // Line counts are the English ones (Hindi wraps into fewer lines anyway).
            // Only the start of the text is needed: the full Thought opens on tap.
            val full = item.caption?.trim().orEmpty()
            val text = if (full.length > 400) full.substring(0, 400) else full
            val rule = thoughtTileRule(full)
            thoughtTileText.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, rule.sp)
            // Tight lines for the small sizes so 8 lines of 12sp fit the 3:4 tile.
            thoughtTileText.setLineSpacing(
                if (rule.sp <= 16f) 0f else 2f * root.resources.displayMetrics.density, 1f
            )
            thoughtTileText.gravity = if (rule.centred) android.view.Gravity.CENTER
                else android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.START
            thoughtTileText.ellipsize = android.text.TextUtils.TruncateAt.END
            thoughtTileText.maxLines = rule.lines
            thoughtTileText.text = text
            // Fit: if a long word makes the text need more lines than the rule allows (e.g.
            // "Every day is a new chance." at 26sp on a narrow phone), step the size down 1sp
            // at a time, never below 12sp. Also never more lines than fit in the tile.
            val tileHeight = image.layoutParams.height
            val tv = thoughtTileText
            tv.post {
                val w = tv.width - tv.paddingLeft - tv.paddingRight
                val h = (tv.height.takeIf { it > 0 } ?: tileHeight) - tv.paddingTop - tv.paddingBottom
                if (w <= 0 || h <= 0) return@post
                val dm = tv.resources.displayMetrics
                var sp = rule.sp
                while (true) {
                    val px = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, sp, dm)
                    val paint = android.text.TextPaint(tv.paint).apply { textSize = px }
                    val needed = android.text.StaticLayout.Builder
                        .obtain(text, 0, text.length, paint, w)
                        .setLineSpacing(tv.lineSpacingExtra, 1f)
                        .setIncludePad(false)
                        .build().lineCount
                    if (needed <= rule.lines || sp <= 12f || full.length > 150) break
                    sp -= 1f
                }
                if (sp != rule.sp) tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, sp)
                val lh = tv.lineHeight.takeIf { it > 0 } ?: return@post
                val lines = (h / lh).coerceIn(1, rule.lines)
                if (tv.maxLines != lines) tv.maxLines = lines
            }
            com.app.hihlo.utils.VideoFrameCache.cancelDuration(tvDuration)
            tvDuration.isVisible = false
            multiImageIcon.isVisible = false
            val views = item.views ?: item.viewCount ?: item.viewsCount ?: item.view_count ?: item.views_count ?: item.post_views ?: 0
            viewCountContainer.isVisible = true
            viewCountText.text = com.app.hihlo.utils.RTVariable.formatCount(views)
            image.setOnClickListener { getSelectedItem(position) }
            thoughtTileText.setOnClickListener { getSelectedItem(position) }
        }
    }

    private fun tileCandidates(
        context: android.content.Context,
        item: com.app.hihlo.model.get_profile.Data,
        firstUrl: String?
    ): List<String> {
        val out = LinkedHashSet<String>()
        fun add(raw: String?) {
            val u = raw?.split(",")?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() && it != "null" } ?: return
            out += if (u.startsWith("http://") || u.startsWith("https://") || u.startsWith("/") ||
                u.startsWith("content:") || u.startsWith("file:")) u else "https://$u"
        }
        val isVideo = item.asset_type == "V"
        if (isVideo) {
            add(item.thumbnail)
            item.media.forEach { add(it.thumbnail_url) }
            add(com.app.hihlo.utils.CoverPhotoCache.getCover(context, firstUrl))
            add(com.app.hihlo.utils.CoverPhotoCache.getCover(context, item.asset_url))
            // Bunny Stream keeps a thumbnail.jpg next to playlist.m3u8.
            listOfNotNull(item.playback_url, firstUrl).plus(item.media.mapNotNull { it.playback_url })
                .forEach { pb ->
                    val clean = pb.split(",").first().trim().substringBefore("?")
                    if (clean.endsWith(".m3u8", ignoreCase = true)) add(clean.substringBeforeLast("/") + "/thumbnail.jpg")
                }
        } else {
            add(firstUrl)
            item.media.forEach { add(it.original_url); add(it.thumbnail_url) }
            add(item.thumbnail)
        }
        return out.toList()
    }

    /** Video files / playlists of a video post, for reading a frame when there's no thumbnail. */
    private fun videoCandidates(item: com.app.hihlo.model.get_profile.Data, firstUrl: String?): List<String> {
        val out = LinkedHashSet<String>()
        fun add(raw: String?) {
            val u = raw?.split(",")?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() && it != "null" } ?: return
            out += if (u.startsWith("http://") || u.startsWith("https://")) u else "https://$u"
        }
        // Progressive files first (one request), HLS playlists after.
        val all = listOf(item.asset_url, firstUrl, item.playback_url) +
            item.media.flatMap { listOf(it.original_url, it.playback_url) }
        all.filter { it != null && !it.contains(".m3u8", ignoreCase = true) }.forEach { add(it) }
        all.filter { it != null && it.contains(".m3u8", ignoreCase = true) }.forEach { add(it) }
        // Thumbnails that are really video files (some uploads saved the video URL there).
        add(item.thumbnail?.takeIf { isVideoFile(it) })
        return out.filter { isVideoFile(it) || it.contains(".m3u8", ignoreCase = true) || !looksLikeImage(it) }
    }

    private fun looksLikeImage(url: String): Boolean {
        val p = url.substringBefore("?").lowercase()
        return p.endsWith(".jpg") || p.endsWith(".jpeg") || p.endsWith(".png") || p.endsWith(".webp") || p.endsWith(".gif")
    }

    private fun isVideoFile(url: String): Boolean {
        val path = url.substringBefore("?").lowercase()
        return path.endsWith(".mp4") || path.endsWith(".mov") || path.endsWith(".m4v") ||
            path.endsWith(".webm") || path.endsWith(".3gp") || path.endsWith(".mkv")
    }

    private fun loadTile(
        target: android.widget.ImageView,
        urls: List<String>,
        w: Int,
        h: Int,
        videoUrls: List<String> = emptyList()
    ) {
        val placeholder = android.graphics.drawable.ColorDrawable(0xFF1C1C1E.toInt())
        com.app.hihlo.utils.VideoFrameCache.cancel(target)
        val images = urls.filter { !isVideoFile(it) && !it.contains(".m3u8", ignoreCase = true) }
        val frameFallback = {
            if (videoUrls.isNotEmpty()) {
                com.app.hihlo.utils.VideoFrameCache.load(target, videoUrls, maxOf(w, h))
            }
        }
        if (images.isEmpty()) {
            Glide.with(target).clear(target)
            target.setImageDrawable(placeholder)
            frameFallback()
            return
        }
        fun request(i: Int): com.bumptech.glide.RequestBuilder<android.graphics.Bitmap> {
            val opts = RequestOptions()
                .override(w, h)
                .centerCrop()
                .diskCacheStrategy(DiskCacheStrategy.ALL)
            var b = Glide.with(target).asBitmap().load(images[i]).apply(opts)
            b = if (i + 1 < images.size) {
                b.error(request(i + 1))
            } else {
                // Every image failed: read a frame from the video itself.
                b.listener(object : com.bumptech.glide.request.RequestListener<android.graphics.Bitmap> {
                    override fun onLoadFailed(
                        e: com.bumptech.glide.load.engine.GlideException?,
                        model: Any?,
                        t: com.bumptech.glide.request.target.Target<android.graphics.Bitmap>,
                        isFirstResource: Boolean
                    ): Boolean {
                        target.post { frameFallback() }
                        return false
                    }

                    override fun onResourceReady(
                        resource: android.graphics.Bitmap,
                        model: Any,
                        t: com.bumptech.glide.request.target.Target<android.graphics.Bitmap>?,
                        dataSource: com.bumptech.glide.load.DataSource,
                        isFirstResource: Boolean
                    ): Boolean = false
                })
            }
            return b
        }
        request(0).placeholder(placeholder).into(target)
    }

    fun updateList(posts:Posts){
        val start = if (this.posts.data.isNotEmpty())
            this.posts.data.size else 0
        // The cover post (is_cover) is never shown as a post (Ajay, 2026-12-11).
        val visible = posts.data.filterNot { com.app.hihlo.utils.CoverPost.isCover(it.is_cover) }
        this.posts.data.addAll(visible)
        notifyItemRangeInserted(start, visible.size)
    }

    fun clearList(){
        val size = posts.data.size
        posts.data.clear()
        notifyItemRangeRemoved(0, size)
    }

    companion object {
        data class ThoughtTileRule(val sp: Float, val lines: Int, val centred: Boolean)

        /** Thought tile text size / lines / alignment by letter count (Ajay spec 2026-12-14). */
        fun thoughtTileRule(text: String): ThoughtTileRule {
            val n = text.codePointCount(0, text.length)
            val hindi = text.any { it in '\u0900'..'\u097F' }
            return when {
                n <= 20 -> ThoughtTileRule(30f, 2, true)
                n <= 30 -> ThoughtTileRule(26f, 3, true)
                n <= 42 -> ThoughtTileRule(22f, 4, hindi)
                n <= 60 -> ThoughtTileRule(18f, 4, false)
                n <= 75 -> ThoughtTileRule(16f, 6, false)
                n <= 100 -> ThoughtTileRule(14f, 6, false)
                n <= 150 -> ThoughtTileRule(12f, 7, false)
                else -> ThoughtTileRule(12f, 8, false)
            }
        }

        /** Thought post in the profile grid: type T/THOUGHT/TEXT, or a caption with no media at all. */
        fun isThought(item: com.app.hihlo.model.get_profile.Data): Boolean {
            val type = item.asset_type?.trim()?.uppercase().orEmpty()
            if (type == "T" || type == "THOUGHT" || type == "TEXT") return true
            if (type == "I" || type == "V" || type == "H") return false
            val noMedia = item.media.all { it.original_url.isNullOrBlank() } &&
                item.asset_url.isNullOrBlank() && item.playback_url.isNullOrBlank()
            return noMedia && !item.caption.isNullOrBlank()
        }
    }
}
