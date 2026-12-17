package com.app.hihlo.ui.reels.adapter

import com.app.hihlo.utils.uiDensity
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
    /** The clip, for the Repost sheet (null = repost does nothing). */
    private val repostTarget: com.app.hihlo.ui.repost.RepostSheet.Target? = null,
    /** The clip model: repost state + count live here so they survive scrolling. */
    private val repostReel: com.app.hihlo.model.reel.response.Reel? = null,
    private val getSelected: (Int) -> Unit,
): RecyclerView.Adapter<SideOptionsAdapter.ViewHolder>() {
    inner class ViewHolder(val binding:AdapterReelsSideOptionsBinding):RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        return ViewHolder(AdapterReelsSideOptionsBinding.inflate(LayoutInflater.from(parent.context), parent, false))
    }

    override fun getItemCount(): Int {
        return list.size
    }

    /** Set by [update] when the like state really changed, so the next bind animates. */
    private var pendingLikeAnimation = false
    private var pendingRepostAnimation = false

    /** Comments turned off on this clip (Ajay 2026-12-15): the comment row is removed. */
    fun commentsOffHere(context: android.content.Context): Boolean =
        com.app.hihlo.utils.CommentsOff.isOff(
            context,
            if (from == "homeVideo") com.app.hihlo.utils.CommentsOff.KIND_POST
            else com.app.hihlo.utils.CommentsOff.KIND_REEL,
            reels_id,
            repostReel?.isCommentOff
        )

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.binding.apply {
            // Comments off (Ajay 2026-12-16): the comment row STAYS (old comments can be read;
            // the sheet says "Comments are turned off"). Undo any earlier hidden state.
            run {
                if (root.visibility != View.VISIBLE) root.visibility = View.VISIBLE
                root.layoutParams?.let { lp ->
                    if (lp.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
                        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT; root.layoutParams = lp
                    }
                }
            }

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
                    // Server count when the feed sends it, else 1 if you reposted it.
                    count.visibility = View.VISIBLE
                    count.text = RTVariable.formatCount(repostCountHere(root.context))
                }
                else -> count.visibility = View.GONE
            }
            root.alpha = 1f
            when (position) {
                REEL_SIDE_ROW_REPOST -> {
                    // Ajay (2026-12-09): opens the Repost sheet (preview, caption, Repost).
                    val target = repostTarget
                    if (target == null) {
                        root.setOnClickListener(null)
                    } else {
                        root.setOnClickListener {
                            val ctx = root.context
                            val reel = repostReel
                            com.app.hihlo.ui.repost.RepostSheet.show(
                                ctx,
                                target.copy(alreadyReposted = isRepostedHere(ctx)),
                                onServer = { res ->
                                    // The store already holds the final state (server's, or
                                    // the old one after a failure); the rebind's
                                    // isRepostedHere() moves the clip model + count to it.
                                    if (res.ok && res.count != null) reel?.repostsCount = res.count
                                    notifyDataSetChanged()
                                },
                                // Reposts page copy (Settings > Reposts): this Clip as a list item.
                                snapshot = { reel?.let { with(com.app.hihlo.utils.SavedStore) { it.toClipItem() } } }
                            ) { reposted ->
                                if (reel != null) {
                                    val was = reel.isReposted == 1
                                    reel.isReposted = if (reposted) 1 else 0
                                    val c = reel.repostsCount
                                    if (c != null && was != reposted) {
                                        reel.repostsCount = (c + if (reposted) 1 else -1).coerceAtLeast(0)
                                    }
                                }
                                // Rebind (same holders) and spin the icon into its new state.
                                pendingRepostAnimation = true
                                notifyDataSetChanged()
                            }
                        }
                    }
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
            val density = image.resources.displayMetrics.uiDensity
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
            if (position == REEL_SIDE_ROW_REPOST) {
                // Reposted = pink arrows with a check (Ajay 2026-12-11); after the popup the
                // icon spins from the old state into the new one (RepostAnimator).
                val reposted = isRepostedHere(root.context)
                val animate = pendingRepostAnimation
                pendingRepostAnimation = false
                image.animate().cancel()
                image.rotation = 0f
                image.scaleX = 1f
                image.scaleY = 1f
                if (animate) {
                    com.app.hihlo.ui.repost.RepostAnimator.applyState(image, !reposted)
                    com.app.hihlo.ui.repost.RepostAnimator.play(image, reposted)
                } else {
                    com.app.hihlo.ui.repost.RepostAnimator.applyState(image, reposted)
                }
            } else {
                image.clearColorFilter()
            }
            if (position == REEL_SIDE_ROW_LIKE) {
                // Animate only when the user really taps like / unlike. A plain bind (swipe to
                // this clip, count refresh) draws the heart still, so the rail never moves
                // (Ajay 2026-12-09: "halka bhi nahi hilna chahiye").
                val animate = pendingLikeAnimation
                pendingLikeAnimation = false
                if (animate && isLiked == 1) {
                    LikeButtonSparkleHelper.animateLike(image, sparkleView)
                } else if (animate) {
                    LikeButtonSparkleHelper.animateUnlike(image)
                } else {
                    image.animate().cancel()
                    image.scaleX = 1f
                    image.scaleY = 1f
                    image.rotation = 0f
                    image.translationY = 0f
                    image.setImageResource(
                        if (isLiked == 1) R.drawable.ic_heart_filled_pink else R.drawable.ic_heart_outline_white
                    )
                    image.drawable?.mutate()?.alpha = 255
                }
            } else if (position != REEL_SIDE_ROW_REPOST) {
                // (The repost row resets itself above, and may be mid-spin.)
                image.animate().cancel()
                image.scaleX = 1f
                image.scaleY = 1f
                image.rotation = 0f
            }
        }
    }
    /** This session's own tap, then the feed's isReposted, then this phone's store. */
    private fun isRepostedHere(context: android.content.Context): Boolean {
        val t = repostTarget ?: return false
        val key = com.app.hihlo.ui.repost.RepostStore.key(t.kind, t.id)
        val reel = repostReel
        val cur = reel?.isReposted
        val resolved = com.app.hihlo.ui.repost.RepostStore.resolve(context, key, cur)
        if (reel != null && cur != null && (cur == 1) != resolved) {
            // Clip loaded before a repost / undo on another screen: fix its count too.
            reel.repostsCount?.let { reel.repostsCount = (it + if (resolved) 1 else -1).coerceAtLeast(0) }
        }
        if (reel != null) reel.isReposted = if (resolved) 1 else 0
        return resolved
    }

    private fun repostCountHere(context: android.content.Context): Int {
        val reposted = isRepostedHere(context) // first: it may correct the clip's count
        return repostReel?.repostsCount ?: if (reposted) 1 else 0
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
        pendingLikeAnimation = previousStatus != updatedLikeStatus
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