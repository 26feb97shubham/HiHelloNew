package com.app.hihlo.ui.reels.adapter

import android.animation.ObjectAnimator
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.R
import com.app.hihlo.model.staticModel.REEL_SIDE_ACTION_GIFT
import com.app.hihlo.model.staticModel.REEL_SIDE_ROW_COMMENT
import com.app.hihlo.model.staticModel.REEL_SIDE_ROW_GIFT
import com.app.hihlo.model.staticModel.REEL_SIDE_ROW_LIKE
import com.app.hihlo.model.staticModel.REEL_SIDE_ROW_REPOST
import com.app.hihlo.databinding.AdapterReelsSideOptionsBinding
import com.app.hihlo.utils.LikeButtonSparkleHelper
import com.app.hihlo.utils.RTVariable

class SideOptionsAdapter(
    val list: List<Int>,
    val reels_id: Int,
    val adapterPosition: Int,
    private var isLiked: Int,
    val from: String,
    val otherUserId: Int,
    val currentUserId: String,
    var likeCount: Int,
    var commentsCount: Int,
    private val getSelected: (Int) -> Unit,
): RecyclerView.Adapter<SideOptionsAdapter.ViewHolder>() {
    inner class ViewHolder(val binding:AdapterReelsSideOptionsBinding):RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        return ViewHolder(AdapterReelsSideOptionsBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    override fun getItemCount(): Int {
        return list.size
    }

    private var lastAnimatedReelId: Int? = null

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.binding.apply {

            when (position) {
                REEL_SIDE_ROW_LIKE -> {
                    count.visibility = View.VISIBLE
                    count.text = RTVariable.formatCount(likeCount)
                }
                REEL_SIDE_ROW_COMMENT -> {
                    count.visibility = View.VISIBLE
                    count.text = RTVariable.formatCount(commentsCount)
                }
                REEL_SIDE_ROW_REPOST -> {
                    // Reference shows a repost count; there is no repost API yet, so it reads 0.
                    count.visibility = View.VISIBLE
                    count.text = RTVariable.formatCount(0)
                }
                else -> count.visibility = View.GONE
            }
            root.alpha = 1f
            when (position) {
                REEL_SIDE_ROW_REPOST -> {
                    // No repost API yet: nothing to do on tap (no toast, same as the profile tab).
                    root.setOnClickListener(null)
                }
                REEL_SIDE_ROW_GIFT -> {
                    if (from == "profile" && currentUserId == otherUserId.toString()) {
                        root.setOnClickListener(null)
                    } else {
                        root.setOnClickListener { getSelected(REEL_SIDE_ACTION_GIFT) }
                    }
                }
                else -> {
                    root.setOnClickListener {
                        if (position == REEL_SIDE_ROW_COMMENT) {
                            RTVariable.POST_ID = reels_id.toString()
                            RTVariable.COMMENT_FROM = true
                            RTVariable.POST_POSITION = adapterPosition
                        }
                        getSelected(position)
                    }
                }
            }
            image.setPadding(0, 0, 0, 0)
            image.background = null
            val density = image.resources.displayMetrics.density
            // Every rail icon is 28dp with the same 1.8/24 line, so all strokes match (reference).
            val iconSizeDp = 28f
            val sizePx = (iconSizeDp * density).toInt()
            if (image.layoutParams.width != sizePx || image.layoutParams.height != sizePx) {
                image.layoutParams.width = sizePx
                image.layoutParams.height = sizePx
                image.requestLayout()
            }

            image.setImageResource(list[position])
            image.drawable?.mutate()?.alpha = 255
            if (position==REEL_SIDE_ROW_LIKE){
                if (isLiked==1){
                    if (lastAnimatedReelId != reels_id) {
                        lastAnimatedReelId = reels_id
                        LikeButtonSparkleHelper.animateLike(image, sparkleView)
                    } else {
                        image.setImageResource(R.drawable.ic_heart_filled_pink)
                        image.drawable?.mutate()?.alpha = 255
                    }
                } else {
                    LikeButtonSparkleHelper.animateUnlike(image)
                }
            }
        }
    }
    fun update(updatedLikeStatus: Int, newLikeCount: Int? = null) {
        val previousStatus = isLiked
        isLiked = updatedLikeStatus
        if (newLikeCount != null) {
            likeCount = newLikeCount
        } else if (previousStatus != updatedLikeStatus) {
            if (isLiked == 1) {
                likeCount++
            } else {
                likeCount = (likeCount - 1).coerceAtLeast(0)
            }
        }
        if (isLiked != 1) {
            // Reset guard so the animation fires again on the next like of this reel
            lastAnimatedReelId = -1
        }
        notifyDataSetChanged()
    }

    fun updateCommentCountDeleted(count:Int){
        commentsCount = count
        notifyDataSetChanged()
    }
    fun updateCommentCount(){
        commentsCount++
        notifyDataSetChanged()
    }
}