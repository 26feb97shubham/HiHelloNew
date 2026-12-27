package com.app.hihlo.ui.HomeNew

import android.content.res.Resources
import android.graphics.drawable.ColorDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import com.app.hihlo.R
import com.app.hihlo.model.home.response.Post
import com.app.hihlo.model.reel.response.Reel
import com.app.hihlo.utils.UiScale
import com.app.hihlo.utils.uiDensity

/** One row of a Choose Feed menu. */
interface FeedOption {
    val title: String
    val subtitle: String
    val icon: Int
    /** Icon box in sdp: the pictures fill their boxes differently, so each has its measured size. */
    val iconSdp: Float
}

/**
 * Home "Choose Feed" menu (Ajay 2026-12-07; look and Liked 2026-12-26), opened from the Hihlo
 * logo. Where each feed comes from: [FeedSources.posts].
 */
enum class FeedType(
    override val title: String,
    override val subtitle: String,
    override val icon: Int,
    override val iconSdp: Float,
    val emptyText: String
) : FeedOption {
    ALL("All", "Everything in one feed", R.drawable.ic_nav_home_filled, 17.6f, "No posts yet"),
    THOUGHTS("Thoughts", "Only thought posts", R.drawable.ic_thought_cloud, 15.3f, "No thoughts yet"),
    REPOSTS("Reposts", "Posts you reposted", R.drawable.ic_feed_reposts, 14f, "You haven't reposted any posts yet"),
    TRENDING("Trending", "Most watched right now", R.drawable.ic_feed_trending, 14f, "Nothing trending yet"),
    FOLLOWING("Following", "From people you follow", R.drawable.ic_following_check, 14f, "No posts from people you follow yet"),
    LIKED("Liked", "Posts you have liked", R.drawable.ic_feed_liked, 14f, "You haven't liked any posts yet"),
    SAVED("Saved", "Posts you have saved", R.drawable.ic_feed_saved, 14f, "You haven't saved any posts yet");

    /** Is [post] of the main feed part of this feed? (Reposts and Saved have their own lists.) */
    fun matches(post: Post): Boolean = when (this) {
        ALL, TRENDING -> true
        THOUGHTS -> ThoughtComposer.isThought(post)
        FOLLOWING -> post.is_follow == 1
        LIKED -> post.isLiked == 1
        REPOSTS, SAVED -> false
    }
}

/** Clips tab "Choose Clip Feed" menu (Ajay 2026-12-26), opened from the title on top. */
enum class ClipFeedType(
    override val title: String,
    override val subtitle: String,
    override val icon: Int,
    override val iconSdp: Float,
    val emptyText: String
) : FeedOption {
    ALL("All", "Every clip in one place", R.drawable.ic_nav_clip_filled, 16.8f, "No clips yet"),
    FOLLOWING("Following", "From people you follow", R.drawable.ic_following_check, 14f, "No clips from people you follow yet"),
    TRENDING("Trending", "Most watched right now", R.drawable.ic_feed_trending, 14f, "Nothing trending yet"),
    REPOSTS("Reposts", "Clips people reposted", R.drawable.ic_feed_reposts, 14f, "No reposted clips yet"),
    LIKED("Liked", "Clips you have liked", R.drawable.ic_feed_liked, 14f, "You haven't liked any clips yet"),
    SAVED("Saved", "Clips you have saved", R.drawable.ic_feed_saved, 14f, "You haven't saved any clips yet");

    /** Name on top of the Clips page: "Clips", or the feed that was chosen. */
    val pageTitle: String get() = if (this == ALL) "Clips" else title

    /** Is [clip] of the Clips list part of this feed? (Saved has its own list.) */
    fun matches(clip: Reel): Boolean = when (this) {
        ALL, TRENDING -> true
        FOLLOWING -> clip.isFollowing == 1
        REPOSTS -> clip.repostedBy != null || (clip.repostsCount ?: 0) > 0
        LIKED -> clip.isLiked == 1
        SAVED -> false
    }
}

object FeedChooser {

    /** [value] sdp in px, also for sizes between two sdp steps. */
    private fun sdp(res: Resources, value: Float) = UiScale.dp(res, value * UiScale.CALIBRATION)

    /** Text sizes grow with the screen like the boxes around them. */
    private fun TextView.menuTextSize(sp: Float) =
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp * UiScale.factor(resources))

    /** Feed name on top of the Clips page (layout view_clip_feed_pill). */
    fun bindPill(pill: View, name: String) {
        pill.findViewById<TextView>(R.id.clipFeedName).apply {
            menuTextSize(18.9f)
            text = name
        }
        pill.contentDescription = "Choose clip feed, $name"
    }

    /**
     * Shows the menu under [anchor]; [onPick] gets the chosen feed. [pillName] is set when the
     * anchor is the Clips pill: it stays bright over the dimmed page, chevron up.
     */
    fun <T : FeedOption> show(
        anchor: View,
        title: String,
        options: List<T>,
        current: T,
        pillName: String? = null,
        onPick: (T) -> Unit,
        onClosed: () -> Unit = {}
    ): PopupWindow {
        val ctx = anchor.context
        val res = ctx.resources
        val dm = res.displayMetrics
        val root = LayoutInflater.from(ctx).inflate(R.layout.popup_choose_feed, null) as FrameLayout
        val card = root.findViewById<LinearLayout>(R.id.feedMenuCard)
        val rows = root.findViewById<LinearLayout>(R.id.feedMenuRows)

        val popup = PopupWindow(
            root, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, true
        ).apply {
            setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
            isClippingEnabled = false
            animationStyle = android.R.style.Animation_Dialog
            setOnDismissListener { onClosed() }
        }

        root.findViewById<TextView>(R.id.feedMenuTitle).apply {
            text = title
            menuTextSize(16.1f)
            minimumHeight = sdp(res, 32.2f).toInt()
            // The title sits a little below the middle of the space above the first row.
            setPadding(0, sdp(res, 4.8f).toInt(), 0, 0)
        }

        var widestSubtitle = 0f
        options.forEachIndexed { index, option ->
            val row = LayoutInflater.from(ctx).inflate(R.layout.item_choose_feed, rows, false)
            val selected = option == current
            val pill = row.findViewById<View>(R.id.feedRowPill)
            pill.minimumHeight = sdp(res, 40f).toInt()
            val gap = sdp(res, 2.25f).toInt()
            pill.updateLayoutParams<FrameLayout.LayoutParams> { topMargin = gap; bottomMargin = gap }
            row.minimumHeight = sdp(res, 44.5f).toInt()

            row.findViewById<ImageView>(R.id.ivFeedIcon).apply {
                setImageResource(option.icon)
                val size = sdp(res, option.iconSdp).toInt()
                updateLayoutParams<FrameLayout.LayoutParams> { width = size; height = size }
            }
            row.findViewById<TextView>(R.id.tvFeedTitle).apply {
                text = option.title
                menuTextSize(17f)
            }
            row.findViewById<TextView>(R.id.tvFeedSubtitle).apply {
                text = option.subtitle
                menuTextSize(12.8f)
                updateLayoutParams<LinearLayout.LayoutParams> { topMargin = sdp(res, 2.6f).toInt() }
                widestSubtitle = maxOf(widestSubtitle, paint.measureText(option.subtitle))
            }
            if (selected) {
                pill.setBackgroundResource(R.drawable.bg_feed_menu_row_selected)
                row.findViewById<View>(R.id.feedIconTile).background = null
                row.findViewById<View>(R.id.ivFeedCheck).isVisible = true
            }
            // Thin line between two rows, none next to the chosen one and none after the last.
            row.findViewById<View>(R.id.feedRowLine).isVisible =
                !selected && index < options.lastIndex && options[index + 1] != current
            pill.isSelected = selected
            pill.setOnClickListener {
                popup.dismiss()
                if (!selected) onPick(option)
            }
            rows.addView(row)
        }

        // 216sdp = 72% of the screen, as on the screenshot; never narrower than the longest
        // description on one line (bigger phone font), never wider than the screen.
        val besideText = sdp(res, 6f + 8f + 25f + 9f + 4f + 12f + 12f + 6f) + 4 * dm.density
        val width = maxOf(sdp(res, 216f), widestSubtitle + besideText).toInt()
            .coerceAtMost(dm.widthPixels - (24 * dm.uiDensity).toInt())
        val loc = IntArray(2)
        anchor.getLocationOnScreen(loc)
        val below = if (pillName == null) 4 * dm.uiDensity else sdp(res, 5.9f)
        card.updateLayoutParams<FrameLayout.LayoutParams> {
            this.width = width
            topMargin = loc[1] + anchor.height + below.toInt()
        }

        val pill = root.findViewById<View>(R.id.feedMenuPill)
        if (pillName != null) {
            pill.isVisible = true
            bindPill(pill, pillName)
            pill.findViewById<View>(R.id.clipFeedChevron).rotation = 180f
            pill.updateLayoutParams<FrameLayout.LayoutParams> {
                gravity = Gravity.TOP or Gravity.LEFT
                leftMargin = loc[0]
                topMargin = loc[1]
            }
            pill.setOnClickListener { popup.dismiss() }
        }

        root.setOnClickListener { popup.dismiss() }
        popup.showAtLocation(anchor.rootView, Gravity.TOP or Gravity.START, 0, 0)
        return popup
    }
}
