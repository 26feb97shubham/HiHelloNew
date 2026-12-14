package com.app.hihlo.ui.HomeNew

import com.app.hihlo.utils.uiDensity
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import com.app.hihlo.R
import com.app.hihlo.model.home.response.Post

/**
 * Home "Choose feed" menu (Ajay, 2026-12-07), opened from the Hihlo logo + chevron.
 *
 * The backend has only one feed API (GET home: page, pageSize, genderId), so:
 * - All: the normal feed.
 * - Thoughts: Thought posts (asset type "T") from the loaded feed.
 * - Trending: the loaded feed, most liked + commented first.
 * - Following: posts from people you follow (is_follow == 1) in the loaded feed.
 * - Reposts, Saved: no API yet, so they show an empty message.
 * When the backend adds real endpoints, only [matches] / [arrange] need to change.
 */
enum class FeedType(
    val title: String,
    val subtitle: String,
    val icon: Int,
    val emptyText: String,
    /** True when the backend has the data for this feed. */
    val hasApi: Boolean = true
) {
    ALL("All", "Everything in one feed", R.drawable.ic_feed_all, "No posts yet"),
    THOUGHTS("Thoughts", "Only thought posts", R.drawable.ic_feed_thoughts, "No thoughts yet"),
    REPOSTS(
        "Reposts", "Posts you reposted", R.drawable.ic_feed_reposts,
        "Reposted posts will show here soon", hasApi = false
    ),
    TRENDING("Trending", "Most watched right now", R.drawable.ic_feed_trending, "Nothing trending yet"),
    FOLLOWING("Following", "From people you follow", R.drawable.ic_following_check, "No posts from people you follow yet"),
    SAVED(
        "Saved", "Posts you have saved", R.drawable.ic_feed_saved,
        "Saved posts will show here soon", hasApi = false
    );

    fun matches(post: Post): Boolean = when (this) {
        ALL, TRENDING -> true
        THOUGHTS -> ThoughtComposer.isThought(post)
        FOLLOWING -> post.is_follow == 1
        REPOSTS, SAVED -> false
    }

    fun arrange(posts: List<Post>): List<Post> {
        val kept = posts.filter { matches(it) }
        return if (this == TRENDING) {
            kept.sortedByDescending { (it.likesCount ?: 0) + 2 * (it.commentsCount ?: 0) }
        } else kept
    }
}

object FeedChooser {

    /** Shows the menu under [anchor]; [onPick] gets the chosen feed. */
    fun show(
        anchor: View,
        current: FeedType,
        onPick: (FeedType) -> Unit,
        onClosed: () -> Unit = {}
    ): PopupWindow {
        val ctx = anchor.context
        val root = LayoutInflater.from(ctx).inflate(R.layout.popup_choose_feed, null) as FrameLayout
        val card = root.findViewById<LinearLayout>(R.id.feedMenuCard)
        val rows = root.findViewById<LinearLayout>(R.id.feedMenuRows)
        val dm = ctx.resources.displayMetrics

        val popup = PopupWindow(
            root, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, true
        ).apply {
            setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
            isClippingEnabled = false
            animationStyle = android.R.style.Animation_Dialog
            setOnDismissListener { onClosed() }
        }

        // Ajay's reference (2026-12-09): thin line between rows, none next to the
        // selected (pink) row, none after the last row.
        val types = FeedType.values()
        var widestSubtitle = 0f
        types.forEachIndexed { index, type ->
            if (index > 0 && type != current && types[index - 1] != current) {
                rows.addView(View(ctx).apply {
                    setBackgroundColor(0xFF2C2C34.toInt())
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, maxOf(1, (0.8f * dm.uiDensity).toInt())
                    ).apply { marginStart = (48 * dm.uiDensity).toInt(); marginEnd = (6 * dm.uiDensity).toInt() }
                })
            }
            val row = LayoutInflater.from(ctx).inflate(R.layout.item_choose_feed, rows, false)
            val selected = type == current
            row.findViewById<ImageView>(R.id.ivFeedIcon).setImageResource(type.icon)
            row.findViewById<TextView>(R.id.tvFeedTitle).text = type.title
            row.findViewById<TextView>(R.id.tvFeedSubtitle).apply {
                text = type.subtitle
                widestSubtitle = maxOf(widestSubtitle, paint.measureText(type.subtitle))
            }
            row.findViewById<View>(R.id.feedIconTile).setBackgroundResource(
                if (selected) R.drawable.bg_feed_menu_tile_selected else R.drawable.bg_feed_menu_tile
            )
            row.findViewById<View>(R.id.ivFeedCheck).visibility =
                if (selected) View.VISIBLE else View.INVISIBLE
            if (selected) row.setBackgroundResource(R.drawable.bg_feed_menu_row_selected)
            row.setOnClickListener {
                popup.dismiss()
                if (type != current) onPick(type)
            }
            rows.addView(row)
        }

        // Width from the screen (device independent). Ajay 2026-12-09: 20% smaller than
        // before (was 68% of the screen, min 280dp). Ajay 2026-12-14: 5% wider, and never
        // narrower than the longest description on one line (they wrapped to 2 lines on
        // All / Trending / Following / Saved), so every row keeps one line on any phone
        // or font size. Capped at the screen width minus 12dp each side.
        val minW = (224 * 1.05f * dm.uiDensity).toInt()
        val res = ctx.resources
        fun d(id: Int) = res.getDimension(id)
        val fixed = 2 * d(com.intuit.sdp.R.dimen._5sdp) +   // card padding
            2 * d(com.intuit.sdp.R.dimen._5sdp) +           // row padding
            d(com.intuit.sdp.R.dimen._25sdp) +              // icon tile
            d(com.intuit.sdp.R.dimen._8sdp) +               // text margin
            d(com.intuit.sdp.R.dimen._12sdp) + d(com.intuit.sdp.R.dimen._6sdp) + // check + margin
            4 * dm.density                                  // rounding slack
        val needed = (widestSubtitle + fixed).toInt()
        val width = maxOf((dm.widthPixels * 0.544f * 1.05f).toInt(), minW, needed)
            .coerceAtMost(dm.widthPixels - (24 * dm.uiDensity).toInt())
        (card.layoutParams as FrameLayout.LayoutParams).apply {
            this.width = width
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            val loc = IntArray(2)
            anchor.getLocationOnScreen(loc)
            topMargin = loc[1] + anchor.height + (4 * dm.uiDensity).toInt()
            card.layoutParams = this
        }
        root.setOnClickListener { popup.dismiss() }
        popup.showAtLocation(anchor.rootView, Gravity.TOP or Gravity.START, 0, 0)
        return popup
    }
}
