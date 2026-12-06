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
            // an HLS playlist, and as a last resort a frame from an MP4 file. (Glide can't read frames
            // from .m3u8, which is why video tiles stayed black before.)
            val item = posts.data[position]
            val tileW = cellWidth(root)
            val tileH = image.layoutParams.height.takeIf { it > 0 } ?: tileW
            loadTile(image, tileCandidates(root.context, item, firstUrl), tileW, tileH)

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
            // Last resort: a frame from a progressive video file.
            listOfNotNull(item.asset_url, firstUrl).plus(item.media.mapNotNull { it.original_url })
                .forEach { if (!it.contains(".m3u8", ignoreCase = true)) add(it) }
        } else {
            add(firstUrl)
            item.media.forEach { add(it.original_url); add(it.thumbnail_url) }
            add(item.thumbnail)
        }
        return out.toList()
    }

    private fun isVideoFile(url: String): Boolean {
        val path = url.substringBefore("?").lowercase()
        return path.endsWith(".mp4") || path.endsWith(".mov") || path.endsWith(".m4v") ||
            path.endsWith(".webm") || path.endsWith(".3gp") || path.endsWith(".mkv")
    }

    private fun loadTile(target: android.widget.ImageView, urls: List<String>, w: Int, h: Int) {
        val placeholder = android.graphics.drawable.ColorDrawable(0xFF1C1C1E.toInt())
        if (urls.isEmpty()) {
            Glide.with(target).clear(target)
            target.setImageDrawable(placeholder)
            return
        }
        fun request(i: Int): com.bumptech.glide.RequestBuilder<android.graphics.Bitmap> {
            val url = urls[i]
            var opts = RequestOptions()
                .override(w, h)
                .centerCrop()
                .diskCacheStrategy(DiskCacheStrategy.ALL)
            if (isVideoFile(url)) opts = opts.frame(1_000_000)
            var b = Glide.with(target).asBitmap().load(url).apply(opts)
            if (i + 1 < urls.size) b = b.error(request(i + 1))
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