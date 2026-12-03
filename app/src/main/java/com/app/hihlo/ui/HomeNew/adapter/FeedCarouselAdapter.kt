package com.app.hihlo.ui.HomeNew.adapter

import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ProgressBar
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
    private val urls: List<String>,
    private val onDoubleTap: ((x: Float, y: Float) -> Unit)? = null
) : RecyclerView.Adapter<FeedCarouselAdapter.ImageViewHolder>() {

    init {
        setHasStableIds(true)
    }

    inner class ImageViewHolder(
        val container: FrameLayout,
        val imageView: ImageView,
        val progressBar: ProgressBar
    ) : RecyclerView.ViewHolder(container)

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

        container.addView(imageView)
     //   container.addView(progressBar)

        // Preload all carousel images in background threads
        urls.forEach { raw ->
            val formatted = if (!raw.startsWith("http://") && !raw.startsWith("https://")) "https://$raw" else raw
            Glide.with(parent.context)
                .load(formatted)
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .preload()
        }

        val gestureDetector = android.view.GestureDetector(
            parent.context,
            object : android.view.GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent): Boolean = true
                override fun onDoubleTap(e: MotionEvent): Boolean {
                    onDoubleTap?.invoke(e.x, e.y)
                    return true
                }
            }
        )
        imageView.isClickable = true
        imageView.isFocusable = true
        imageView.setOnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
        }

        return ImageViewHolder(container, imageView, progressBar)
    }

    override fun onBindViewHolder(holder: ImageViewHolder, position: Int) {
        val url = urls[position]
        val formattedUrl = if (!url.startsWith("http://") && !url.startsWith("https://")) {
            "https://$url"
        } else {
            url
        }

     //   holder.progressBar.visibility = View.VISIBLE
        holder.progressBar.visibility = View.GONE
        val progressDrawable = holder.progressBar.context.createPinkProgressDrawable(36f)
        holder.progressBar.indeterminateDrawable = progressDrawable

        Glide.with(holder.imageView.context)
            .load(formattedUrl)
            .priority(Priority.HIGH)
            .diskCacheStrategy(DiskCacheStrategy.ALL)
        //    .placeholder(progressDrawable)
            .transition(DrawableTransitionOptions.withCrossFade(150))
            .fitCenter()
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
    }

    override fun getItemId(position: Int): Long = urls[position].hashCode().toLong()

    override fun getItemCount(): Int = urls.size
}
