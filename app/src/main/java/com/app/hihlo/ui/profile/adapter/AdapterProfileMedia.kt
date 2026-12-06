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
            val serverThumbnail = posts.data[position].thumbnail?.trim()
            val effectiveThumbnail = if (!serverThumbnail.isNullOrEmpty()) {
                serverThumbnail
            } else {
                com.app.hihlo.utils.CoverPhotoCache.getCover(root.context, firstUrl)
            }

            if (posts.data[position].asset_type == "V") {
                if (!effectiveThumbnail.isNullOrEmpty()) {
                    Glide.with(root.context)
                        .load(effectiveThumbnail)
                        .diskCacheStrategy(DiskCacheStrategy.ALL)
                        .error(
                            Glide.with(root.context)
                                .asBitmap()
                                .load(firstUrl)
                                .apply(
                                    RequestOptions()
                                        .frame(1_000_000)
                                        .diskCacheStrategy(DiskCacheStrategy.ALL)
                                        .centerCrop()
                                )
                        )
                        .centerCrop()
                        .into(image)
                } else {
                    Glide.with(root.context)
                        .asBitmap()
                        .load(firstUrl)
                        .apply(
                            RequestOptions()
                                .frame(1_000_000)
                                .diskCacheStrategy(DiskCacheStrategy.ALL)
                                .centerCrop()
                        )
                        .into(image)
                }
            } else {
                Glide.with(root.context)
                    .load(firstUrl)
                    .centerCrop()
                    .into(image)
            }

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