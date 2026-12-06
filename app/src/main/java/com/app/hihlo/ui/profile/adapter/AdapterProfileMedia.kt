package com.app.hihlo.ui.profile.adapter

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

class AdapterProfileMedia(val posts: Posts, val getSelectedItem: (Int) -> Unit) :RecyclerView.Adapter<AdapterProfileMedia.ViewHolder>() {

    /** Width of one of the 3 grid columns (screen width minus the page's 2dp side margins). */
    private fun cellWidth(view: android.view.View): Int {
        val dm = view.resources.displayMetrics
        return ((dm.widthPixels - 4 * dm.density) / 3f).toInt()
    }

    private val tileOutline = object : android.view.ViewOutlineProvider() {
        override fun getOutline(view: android.view.View, outline: android.graphics.Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, 4 * view.resources.displayMetrics.density)
        }
    }

    class ViewHolder(val binding: AdapterShowProfileMediaBinding): RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        return ViewHolder(AdapterShowProfileMediaBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    override fun getItemCount(): Int {
        return posts.data.size
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.binding.isVideoIcon.isVisible = posts.data[position].asset_type == "V"

        holder.binding.apply {
            /*if (posts.data[position].asset_type == "V") {
                image.updateLayoutParams {
                    height = (200 * holder.binding.root.resources.displayMetrics.density).toInt()
                }
            } else {
                image.updateLayoutParams {
                    height = (140 * holder.binding.root.resources.displayMetrics.density).toInt()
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
                // Profile design: videos are 9:16 tiles.
                image.updateLayoutParams { height = cellWidth(root) * 16 / 9 }
            } else {
                urls = posts.data[position].asset_url?.split(",")?.map { it.trim() } ?: emptyList()
                firstUrl = urls.firstOrNull() ?: posts.data[position].asset_url
                // Profile design: photo posts are 3:4 tiles.
                image.updateLayoutParams { height = cellWidth(root) * 4 / 3 }
            }
            // 4dp rounded tiles.
            image.clipToOutline = true
            image.outlineProvider = tileOutline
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

            // Show stacked-images icon if this post has multiple images
            multiImageIcon.isVisible = urls.size > 1

            val viewCountValue = posts.data[position].views ?: posts.data[position].viewCount ?: posts.data[position].viewsCount ?: posts.data[position].view_count ?: posts.data[position].views_count ?: posts.data[position].post_views ?: 0
            // Show the pill badge with white eye icon + white count text
            viewCountContainer.isVisible = true
            viewCountText.text = com.app.hihlo.utils.RTVariable.formatCount(viewCountValue)
            image.setOnClickListener {
                getSelectedItem(position)
            }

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
        this.posts.data.addAll(posts.data)
        notifyItemRangeInserted(start, this.posts.data.size)
    }

    fun clearList(){
        val size = posts.data.size
        posts.data.clear()
        notifyItemRangeRemoved(0, size)
    }
}