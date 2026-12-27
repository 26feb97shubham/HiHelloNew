package com.app.hihlo.ui.HomeNew.adapter

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.isVisible
import com.app.hihlo.R
import com.app.hihlo.databinding.AdapterNewUserPostBinding
import com.app.hihlo.utils.shadow.SoftShadowImageView
import com.app.hihlo.utils.uiDensity
import kotlin.math.roundToInt

/**
 * Repost and Saved tabs of an opened profile item (Ajay 2026-12-27): a Clip in them is the
 * clip itself, not a post card. The video fills the card and everything else lies over it where
 * the Clips tab has it (item_reel, adapter_reels_side_options): label and share on top, rail on
 * the right, photo / name / Follow / menu at the bottom, progress line on the bottom edge.
 *
 * It rearranges the feed card's own views once, so [PostsAdapter] binds and handles them as in
 * every other card. Such a card has its own view type and is never reused for a post.
 */
internal class ClipCard(private val binding: AdapterNewUserPostBinding, onShare: () -> Unit) {

    private val context = binding.root.context
    private val sdp = context.resources.getDimension(com.intuit.sdp.R.dimen._1sdp)
    private val giftRow: View

    private fun px(sdps: Float) = (sdps * sdp).roundToInt()

    init {
        val card = binding.root as ConstraintLayout
        fillCardWithVideo()
        placeProfileRow()
        placeCaption()
        binding.likeLayout.isVisible = false

        // The groups the buttons move out of stay in the hidden action row.
        val like = binding.btnLike.also { detach(it) }
        val comment = binding.commentImage.also { detach(it) }
        val repost = binding.repostImage.also { detach(it) }
        val gift = binding.giftImage.also { detach(it) }
        gift.setPadding(0, 0, 0, 0)
        binding.commentImage.setImageResource(R.drawable.ic_clip_comment)
        val icon = (RAIL_ICON_DP * context.resources.displayMetrics.uiDensity).toInt()
        binding.likeImage.layoutParams = FrameLayout.LayoutParams(icon, icon, Gravity.CENTER)
        binding.likeSparkleView.layoutParams = FrameLayout.LayoutParams(px(69f), px(69f), Gravity.CENTER)
        val rail = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            addView(railRow(like, binding.likesCount, FrameLayout.LayoutParams(-1, -1)))
            val iconParams = { FrameLayout.LayoutParams(icon, icon, Gravity.CENTER) }
            addView(railRow(comment, binding.commentsCount, iconParams()))
            addView(railRow(repost, binding.repostCount, iconParams()))
            giftRow = railRow(gift, null, iconParams())
            addView(giftRow)
        }
        card.addView(rail, ConstraintLayout.LayoutParams(-2, -2).apply {
            bottomToTop = R.id.userDetailsLayout
            endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
            marginEnd = px(4f)
            bottomMargin = px(5.5f)
        })

        // 20sdp picture; the rest is touch area.
        val share = SoftShadowImageView(context).apply {
            setImageResource(R.drawable.ic_clip_share)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Share"
            setPadding(px(10f), px(2f), px(13f), px(10f))
            setOnClickListener { onShare() }
        }
        card.addView(share, ConstraintLayout.LayoutParams(px(43f), px(32f)).apply {
            topToTop = ConstraintLayout.LayoutParams.PARENT_ID
            endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
        })
    }

    /** After every bind: what the shared post code sets for a post card. */
    fun afterBind() {
        photoBox()
        giftRow.isVisible = binding.giftImage.isVisible
    }

    /** The photo is 29sdp like in Clips; the 3sdp around it hold the story ring. */
    fun photoBox() = px(3f).let { binding.userImageCardView.setPadding(it, it, it, it) }

    /** While paused: play in the middle, sound under it, as in the Clips tab. */
    fun showPaused(paused: Boolean) {
        binding.videoPlayPauseIcon.isVisible = paused
        binding.videoMuteButton.isVisible = paused
    }

    private fun fillCardWithVideo() {
        change(binding.postMediaContainer) {
            topToBottom = ConstraintLayout.LayoutParams.UNSET
            topToTop = ConstraintLayout.LayoutParams.PARENT_ID
            bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
            topMargin = 0
            goneTopMargin = 0
        }
        // The whole clip, never cut.
        binding.postVideo.resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
        binding.savedTypeBadge.apply {
            layoutParams = FrameLayout.LayoutParams(-2, px(18f), Gravity.TOP or Gravity.START).apply {
                marginStart = px(12f)
                topMargin = px(3.6f)
            }
            setPaddingRelative(px(6.5f), 0, px(8f), 0)
            compoundDrawablePadding = px(6f)
            textSize = 13.5f
        }
        binding.videoPlayPauseIcon.apply {
            layoutParams = FrameLayout.LayoutParams(px(43f), px(43f), Gravity.CENTER).apply { bottomMargin = px(14f) }
            setBackgroundResource(R.drawable.bg_clip_overlay_circle)
            setImageResource(R.drawable.ic_clip_play)
            px(12f).let { setPadding(it, it, it, it) }
        }
        binding.videoMuteButton.apply {
            layoutParams = FrameLayout.LayoutParams(px(28f), px(28f), Gravity.CENTER).apply { topMargin = px(43f) }
            setBackgroundResource(R.drawable.bg_clip_overlay_circle)
            px(6f).let { setPadding(it, it, it, it) }
        }
    }

    private fun placeProfileRow() {
        change(binding.userDetailsLayout) {
            topToBottom = ConstraintLayout.LayoutParams.UNSET
            bottomToTop = R.id.captionContainer
            topMargin = 0
            goneTopMargin = 0
            goneBottomMargin = px(26.5f)
        }
        binding.userDetailsLayout.bringToFront()
        change(binding.userImageCardView) {
            width = px(35f)
            height = px(35f)
            marginStart = px(11f)
        }
        change(binding.onlineStatusImage) {
            marginEnd = px(2f)
            bottomMargin = px(5f)
        }
        change(binding.nameLayout) { marginStart = px(5f) }
        margins(binding.verifiedNameTick) { marginStart = px(5f) }
        margins(binding.locationTimeLayout) { topMargin = px(3f) }
        change(binding.sideOptions) { marginEnd = px(14f) }
        binding.sideOptions.setImageResource(R.drawable.ic_feed_hamburger)
        // Room for the soft shadow around the texts and icons.
        listOf(binding.userDetailsLayout, binding.nameLayout, binding.locationTimeLayout, binding.captionContainer)
            .forEach {
                it.clipChildren = false
                it.clipToPadding = false
            }
        listOf(binding.locationIcon, binding.timeIcon).forEach { it.imageTintList = null }
        (binding.followButtonText.parent as? ViewGroup)?.clipChildren = false
    }

    private fun placeCaption() {
        change(binding.captionContainer) {
            topToBottom = ConstraintLayout.LayoutParams.UNSET
            bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
            topMargin = px(6f)
            bottomMargin = px(10f)
            marginStart = px(8f)
            marginEnd = px(8f)
        }
        // The gap to the profile row belongs to that row: it is gone together with the caption.
        change(binding.userDetailsLayout) { bottomMargin = px(6f) }
        binding.captionContainer.bringToFront()
        binding.captionCollapsed.textSize = 15f
    }

    /** Icon with its count below; the whole row takes the tap. */
    private fun railRow(icon: View, count: TextView?, iconParams: FrameLayout.LayoutParams) =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            clipChildren = false
            clipToPadding = false
            setPadding(0, px(5f), 0, px(5f))
            layoutParams = LinearLayout.LayoutParams(px(38f), -2)
            addView(FrameLayout(context).apply {
                clipChildren = false
                clipToPadding = false
                (icon as? ViewGroup)?.clipChildren = false
                addView(icon, iconParams)
            }, LinearLayout.LayoutParams(px(28f), px(25f)))
            if (count != null) {
                detach(count)
                count.includeFontPadding = false
                count.gravity = Gravity.CENTER_HORIZONTAL
                addView(count, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(4f) })
            }
            setOnClickListener { icon.performClick() }
        }

    private fun detach(view: View) {
        (view.parent as? ViewGroup)?.removeView(view)
    }

    private fun change(view: View, block: ConstraintLayout.LayoutParams.() -> Unit) {
        view.layoutParams = (view.layoutParams as ConstraintLayout.LayoutParams).apply(block)
    }

    private fun margins(view: View, block: ViewGroup.MarginLayoutParams.() -> Unit) {
        view.layoutParams = (view.layoutParams as ViewGroup.MarginLayoutParams).apply(block)
    }

    companion object {
        /** Same as the rail of the Clips tab (SideOptionsAdapter). */
        private const val RAIL_ICON_DP = 28f

        /** The rail, the profile row and the share button need this much height (of the width). */
        const val MIN_HEIGHT_RATIO = 1.05f
    }
}
