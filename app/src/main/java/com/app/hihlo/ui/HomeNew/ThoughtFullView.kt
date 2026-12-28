package com.app.hihlo.ui.HomeNew

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.NestedScrollView
import com.app.hihlo.R
import com.app.hihlo.databinding.AdapterNewUserPostBinding
import com.app.hihlo.utils.LikeAnimationView

/**
 * Full Thought (Ajay 2026-12-14, his screenshot): opened from the feed's "Read more".
 * - "Thought" title with the cloud icon above the card.
 * - The card is as tall as its text, at most 3:4 (width : height), then the text scrolls (Ajay
 *   2026-12-28, was always 5:7). Same dark-blue Thought gradient, with the post header
 *   (DP, name + tick, place + time), a close button (inward arrows) at the top right, the whole
 *   text scrolling inside (thin line at the right), and the like / comment / repost / gift row.
 * - Everything behind the card is solid black, the feed does not show (Ajay 2026-12-25).
 * - No divider lines in the card: the scrolling text is simply cut at the header and at the
 *   action row (Ajay 2026-12-25).
 * - Tap outside the card, the close button or Back: closes and returns to the feed.
 * Header and action row mirror the feed row ([binding]); the action icons tap the feed row's own
 * views, so likes / comments / gifts / reposts work exactly as in the feed.
 * - Title (Ajay 2026-12-14): white cloud + "Thought" in the Hihlo logo's script style (Damion, the
 *   closest open font to the logo lettering) inside a pill like the Home logo pill, whose fill is
 *   the Thought card gradient (bg_thought_title_pill). The text itself has no gradient.
 * - Double tap on the text = like (never unlikes), with the heart burst at the finger, like posts.
 */
object ThoughtFullView {

    private const val CARD_BORDER = "#2E3B57"

    /**
     * Tallest a Thought gets in a list before it ends with "..." + "Read more": a 16:9 box
     * of [width] (Ajay 2026-12-24, was 1:1). Same rule on Home, opened posts, Saved, My Thoughts.
     */
    fun feedMaxHeight(width: Int): Int = width * 9 / 16

    /**
     * @param onDoubleTapLike likes the post in the feed row (never unlikes); the full view plays
     * its own heart and refreshes its counts.
     */
    /**
     * What the full view shows and where its taps go. The Home feed builds it from its post row
     * ([show] with the row binding); My Thoughts (Settings > Thoughts) builds its own, so both
     * open exactly the same full view (Ajay 2026-12-17).
     */
    class Source(
        /** The row the view was opened from (media resumes only if it is still on screen). */
        val anchor: View,
        val avatar: Drawable?,
        /** Loaded into the DP when [avatar] is null (My Thoughts: my own photo). */
        val avatarUrl: String? = null,
        val ring: Drawable?,
        /** Online dot, null = none. */
        val online: Drawable?,
        val name: TextView,
        val verified: Boolean,
        /** Place line: null pieces are left out; the line is hidden when all are null. */
        val location: TextView?,
        val time: TextView?,
        /** Current icons / counts of the source row, read again after every tap. */
        val state: () -> State,
        val onLike: () -> Unit,
        val onComment: () -> Unit,
        val onRepost: () -> Unit,
        val onGift: () -> Unit,
    )

    class State(
        val like: Drawable?, val likes: CharSequence, val likesColor: Int,
        val comment: Drawable?, val comments: CharSequence, val commentVisibility: Int,
        val repost: Drawable?, val reposts: CharSequence, val repostsColor: Int,
        val gift: Drawable?,
    )

    fun show(binding: AdapterNewUserPostBinding, thought: CharSequence, onDoubleTapLike: (() -> Unit)? = null) {
        val placeOn = binding.locationTimeLayout.visibility == View.VISIBLE
        show(binding.root.context, Source(
            anchor = binding.root,
            avatar = copy(binding.userImage.drawable),
            ring = binding.userImageCardView.background?.constantState?.newDrawable()?.mutate(),
            online = if (binding.onlineStatusImage.visibility == View.VISIBLE) copy(binding.onlineStatusImage.drawable) else null,
            name = binding.userName,
            verified = binding.verifiedNameTick.visibility == View.VISIBLE,
            location = if (placeOn && binding.userLocation.visibility == View.VISIBLE) binding.userLocation else null,
            time = if (placeOn && binding.postTime.visibility == View.VISIBLE) binding.postTime else null,
            state = {
                State(
                    copy(binding.likeImage.drawable), binding.likesCount.text, binding.likesCount.currentTextColor,
                    copy(binding.commentImage.drawable), binding.commentsCount.text, binding.btnComment.visibility,
                    copy(binding.repostImage.drawable), binding.repostCount.text, binding.repostCount.currentTextColor,
                    copy(binding.giftImage.drawable),
                )
            },
            onLike = { binding.btnLike.performClick() },
            onComment = { binding.commentImage.performClick() },
            onRepost = { binding.repostImage.performClick() },
            onGift = { binding.giftImage.performClick() },
        ), thought, onDoubleTapLike)
    }

    fun show(ctx: Context, src: Source, thought: CharSequence, onDoubleTapLike: (() -> Unit)? = null) {
        val res = ctx.resources
        fun sdp(id: Int) = res.getDimensionPixelSize(id)
        fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, res.displayMetrics).toInt()

        val dialog = object : Dialog(ctx, android.R.style.Theme_Translucent_NoTitleBar) {
            var onFocus: (() -> Unit)? = null
            override fun onWindowFocusChanged(hasFocus: Boolean) {
                super.onWindowFocusChanged(hasFocus)
                // Back from a comment / gift / repost sheet: show the feed row's new counts.
                if (hasFocus) onFocus?.invoke()
            }
        }

        // ── Sizes: card as wide as the screen (4sdp each side), at most 3:4 tall ─────────
        val decor = (generateSequence(ctx) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<android.app.Activity>().firstOrNull())?.window?.decorView
        val screenW = decor?.width?.takeIf { it > 0 } ?: res.displayMetrics.widthPixels
        val screenH = decor?.height?.takeIf { it > 0 } ?: res.displayMetrics.heightPixels
        val bars = decor?.let { ViewCompat.getRootWindowInsets(it) }
            ?.getInsets(WindowInsetsCompat.Type.systemBars())
        val topInset = bars?.top ?: 0
        val bottomInset = bars?.bottom ?: 0
        // Title: white cloud + "Thought" (logo-style script) inside a pill shaped like the Home
        // Hihlo logo pill (31sdp tall, 11sdp / 8sdp side padding), filled with the Thought gradient.
        val title = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ContextCompat.getDrawable(ctx, R.drawable.bg_thought_title_pill)
            setPadding(sdp(com.intuit.sdp.R.dimen._11sdp), 0, sdp(com.intuit.sdp.R.dimen._8sdp), 0)
        }
        title.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.ic_thought_cloud)
            setColorFilter(Color.WHITE)
        }, LinearLayout.LayoutParams(sdp(com.intuit.sdp.R.dimen._17sdp), sdp(com.intuit.sdp.R.dimen._14sdp)))
        title.addView(text(ctx, "Thought", 22f, R.font.app_font_logo).apply {
            // Script letters lean right and the "g" hangs low: room so nothing is cut.
            setPadding(dp(2f), 0, dp(4f), dp(2f))
        }, LinearLayout.LayoutParams(-2, -2).apply {
            marginStart = sdp(com.intuit.sdp.R.dimen._5sdp)
        })
        val titleH = sdp(com.intuit.sdp.R.dimen._31sdp)

        val titleBlock = titleH + sdp(com.intuit.sdp.R.dimen._12sdp)
        val availH = screenH - topInset - bottomInset - titleBlock - dp(24f)
        val cardW = screenW - 2 * sdp(com.intuit.sdp.R.dimen._4sdp)
        val cardMaxH = minOf(cardW * 4 / 3, availH)

        // ── Root: full screen, tap = close ────────────────────────────────────────────────
        val root = FrameLayout(ctx).apply {
            fitsSystemWindows = true
            isClickable = true
            setOnClickListener { dialog.dismiss() }
        }
        val column = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        root.addView(column, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        column.addView(title, LinearLayout.LayoutParams(-2, titleH))

        // ── Card ──────────────────────────────────────────────────────────────────────────
        val radius = sdp(com.intuit.sdp.R.dimen._11sdp).toFloat()
        val card = TextHeightCard(ctx, cardMaxH).apply {
            isClickable = true   // taps on the card never close it
            background = ContextCompat.getDrawable(ctx, R.drawable.bg_thought_body)?.mutate()?.also {
                (it as? GradientDrawable)?.cornerRadius = radius
            }
            foreground = GradientDrawable().apply {
                cornerRadius = radius
                setColor(Color.TRANSPARENT)
                setStroke(dp(1f), Color.parseColor(CARD_BORDER))
            }
            clipToOutline = true
        }
        column.addView(card, LinearLayout.LayoutParams(cardW, -2).apply {
            topMargin = sdp(com.intuit.sdp.R.dimen._12sdp)
        })
        val inner = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        card.addView(inner, FrameLayout.LayoutParams(-1, -2))

        // Header: DP (+ online dot), name + tick, place + time; close button at the right.
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(sdp(com.intuit.sdp.R.dimen._4sdp), sdp(com.intuit.sdp.R.dimen._8sdp),
                sdp(com.intuit.sdp.R.dimen._6sdp), sdp(com.intuit.sdp.R.dimen._6sdp))
        }
        val dpSize = sdp(com.intuit.sdp.R.dimen._29sdp)
        val dpBox = FrameLayout(ctx)
        val ring = FrameLayout(ctx).apply {
            background = src.ring
            val p = sdp(com.intuit.sdp.R.dimen._3sdp)
            setPadding(p, p, p, p)
        }
        val avatar = ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageDrawable(src.avatar ?: ContextCompat.getDrawable(ctx, R.drawable.profile_placeholder))
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
        }
        ring.addView(avatar, FrameLayout.LayoutParams(-1, -1))
        if (src.avatar == null && !src.avatarUrl.isNullOrBlank()) {
            com.bumptech.glide.Glide.with(avatar).load(src.avatarUrl)
                .placeholder(R.drawable.profile_placeholder).into(avatar)
        }
        dpBox.addView(ring, FrameLayout.LayoutParams(dpSize, dpSize))
        if (src.online != null) {
            dpBox.addView(ImageView(ctx).apply { setImageDrawable(src.online) },
                FrameLayout.LayoutParams(sdp(com.intuit.sdp.R.dimen._8sdp), sdp(com.intuit.sdp.R.dimen._8sdp),
                    Gravity.END or Gravity.BOTTOM).apply { bottomMargin = sdp(com.intuit.sdp.R.dimen._2sdp) })
        }
        header.addView(dpBox, LinearLayout.LayoutParams(dpSize, dpSize))

        val names = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val nameRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        nameRow.addView(mirrorText(ctx, src.name, R.font.app_font_bold), LinearLayout.LayoutParams(-2, -2).apply { weight = 0f })
        if (src.verified) {
            val t = sdp(com.intuit.sdp.R.dimen._11sdp)
            nameRow.addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_verified_badge) },
                LinearLayout.LayoutParams(t, t).apply { marginStart = sdp(com.intuit.sdp.R.dimen._3sdp) })
        }
        names.addView(nameRow)
        if (src.location != null || src.time != null) {
            val place = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val icon = dp(9.5f)
            if (src.location != null) {
                place.addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_location_pin); setColorFilter(Color.parseColor("#CCCCCC")) },
                    LinearLayout.LayoutParams(icon, icon))
                place.addView(mirrorText(ctx, src.location, R.font.app_font_regular).apply {
                    // The feed row may have cut the place to keep its time; this view is wider.
                    (src.location.parent as? com.app.hihlo.utils.PlaceTimeRow)?.let { text = it.fullPlace }
                },
                    LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(2.4f) })
            }
            if (src.time != null) {
                place.addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_watch_time); setColorFilter(Color.parseColor("#CCCCCC")) },
                    LinearLayout.LayoutParams(icon, icon).apply { marginStart = if (src.location != null) dp(3.5f) else 0 })
                place.addView(mirrorText(ctx, src.time, R.font.app_font_regular),
                    LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(2.4f) })
            }
            names.addView(place, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(1f) })
        }
        header.addView(names, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = sdp(com.intuit.sdp.R.dimen._6sdp) })

        val closeSize = sdp(com.intuit.sdp.R.dimen._22sdp)
        val close = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_thought_collapse)
            val p = sdp(com.intuit.sdp.R.dimen._5sdp)
            setPadding(p, p, p, p)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#0C1220"))
                setStroke(dp(1f), Color.parseColor(CARD_BORDER))
            }
            contentDescription = "Close"
            setOnClickListener { dialog.dismiss() }
        }
        header.addView(close, LinearLayout.LayoutParams(closeSize, closeSize).apply { marginStart = sdp(com.intuit.sdp.R.dimen._6sdp) })
        inner.addView(header, LinearLayout.LayoutParams(-1, -2))

        // Whole text, scrolling inside, thin line at the right.
        val scroll = NestedScrollView(ctx).apply {
            isVerticalScrollBarEnabled = true
            isScrollbarFadingEnabled = false
            scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY
            scrollBarSize = sdp(com.intuit.sdp.R.dimen._2sdp)
            verticalScrollbarThumbDrawable = ContextCompat.getDrawable(ctx, R.drawable.thought_scroll_thumb)
            verticalScrollbarTrackDrawable = ContextCompat.getDrawable(ctx, R.drawable.thought_scroll_track)
            overScrollMode = View.OVER_SCROLL_NEVER
            setPadding(0, 0, sdp(com.intuit.sdp.R.dimen._3sdp), 0)
        }
        val body = TextView(ctx).apply {
            this.text = thought
            setTextColor(ContextCompat.getColor(ctx, R.color.white_FEFEFF))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = ResourcesCompat.getFont(ctx, R.font.app_font_regular)
            setLineSpacing(dp(4f).toFloat(), 1f)
            val h = sdp(com.intuit.sdp.R.dimen._12sdp)
            setPadding(h, sdp(com.intuit.sdp.R.dimen._8sdp), h - sdp(com.intuit.sdp.R.dimen._3sdp), sdp(com.intuit.sdp.R.dimen._10sdp))
            setTextIsSelectable(false)
        }
        scroll.isFillViewport = true   // a short Thought still takes double taps under its text
        scroll.addView(body, FrameLayout.LayoutParams(-1, -2))
        inner.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        // Like / comment / repost / gift: taps go to the feed row's own buttons.
        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(sdp(com.intuit.sdp.R.dimen._10sdp), 0, sdp(com.intuit.sdp.R.dimen._10sdp), 0)
        }
        val like = icon(ctx, sdp(com.intuit.sdp.R.dimen._20sdp))
        val likes = count(ctx)
        val comment = icon(ctx, sdp(com.intuit.sdp.R.dimen._18sdp))
        val comments = count(ctx)
        val repost = icon(ctx, sdp(com.intuit.sdp.R.dimen._19sdp))
        val reposts = count(ctx)
        val gift = icon(ctx, sdp(com.intuit.sdp.R.dimen._24sdp))
        sdp(com.intuit.sdp.R.dimen._1sdp).let { gift.first.setPadding(it, it, it, it) }
        val gap = sdp(com.intuit.sdp.R.dimen._11sdp)
        val small = sdp(com.intuit.sdp.R.dimen._3sdp)
        actions.addView(like.first, like.second)
        actions.addView(likes, LinearLayout.LayoutParams(-2, -2).apply { marginStart = small })
        actions.addView(comment.first, comment.second.apply { marginStart = gap })
        actions.addView(comments, LinearLayout.LayoutParams(-2, -2).apply { marginStart = small })
        actions.addView(repost.first, repost.second.apply { marginStart = gap })
        actions.addView(reposts, LinearLayout.LayoutParams(-2, -2).apply { marginStart = small })
        actions.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        actions.addView(gift.first, gift.second)
        inner.addView(actions, LinearLayout.LayoutParams(-1, sdp(com.intuit.sdp.R.dimen._40sdp)))

        val refresh = {
            val st = src.state()
            like.first.setImageDrawable(st.like)
            comment.first.setImageDrawable(st.comment)
            repost.first.setImageDrawable(st.repost)
            gift.first.setImageDrawable(st.gift)
            likes.text = st.likes
            likes.setTextColor(st.likesColor)
            comments.text = st.comments
            // Comments turned off (Ajay 2026-12-15): hidden here too, like the feed row.
            comment.first.visibility = st.commentVisibility
            comments.visibility = st.commentVisibility
            reposts.text = st.reposts
            reposts.setTextColor(st.repostsColor)
        }
        refresh()
        like.first.setOnClickListener {
            src.onLike()
            it.postDelayed({ refresh() }, 120)
        }
        likes.setOnClickListener { like.first.performClick() }
        comment.first.setOnClickListener { src.onComment() }
        comments.setOnClickListener { src.onComment() }
        repost.first.setOnClickListener { src.onRepost(); it.postDelayed({ refresh() }, 120) }
        gift.first.setOnClickListener { src.onGift() }
        dialog.onFocus = { refresh() }

        // Double tap on the text = like + heart burst at the finger (Ajay 2026-12-14). Drags still
        // scroll the text (NestedScrollView takes them past the touch slop); single taps do nothing.
        val heart = LikeAnimationView(ctx).apply {
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        card.addView(heart, FrameLayout.LayoutParams(-1, -1))
        val tapDetector = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true
            override fun onDoubleTap(e: MotionEvent): Boolean {
                val b = IntArray(2).also { body.getLocationInWindow(it) }
                val c = IntArray(2).also { card.getLocationInWindow(it) }
                heart.playAt(e.x + b[0] - c[0], e.y + b[1] - c[1])
                onDoubleTapLike?.invoke()
                body.postDelayed({ refresh() }, 120)
                return true
            }
        })
        body.setOnTouchListener { _, e -> tapDetector.onTouchEvent(e); true }

        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.BLACK))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            WindowCompat.setDecorFitsSystemWindows(this, false)
            @Suppress("DEPRECATION")
            statusBarColor = Color.TRANSPARENT
            @Suppress("DEPRECATION")
            navigationBarColor = Color.TRANSPARENT
            isNavigationBarContrastEnforced = false
            // Full dim too, so any strip this window does not reach (display cutout) is black.
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(1f)
        }
        // Ajay 2026-12-15: background video / audio pauses while this popup is open and the same
        // media plays again when it closes (close button, outside tap or Back). Only what was
        // playing comes back; a video the user had paused stays paused.
        com.app.hihlo.utils.SinglePlayback.hold()
        // Ajay 2026-12-16: the bottom navigation bar hides while the Thought is open and comes
        // back as soon as it closes (any way: close button, outside tap, Back).
        val home = generateSequence(ctx) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<com.app.hihlo.ui.home.activity.HomeActivity>().firstOrNull()
        home?.holdBottomBarForOverlay(true)
        var barReleased = false
        fun releaseBar() {
            if (barReleased) return
            barReleased = true
            home?.holdBottomBarForOverlay(false)
        }
        var released = false
        val owner = generateSequence(ctx) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<androidx.lifecycle.LifecycleOwner>().firstOrNull()
        // If the screen is destroyed with the popup still open, the dismiss callback never comes:
        // end the hold anyway so the feed is not left paused for good.
        val destroyWatch = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_DESTROY) releaseBar()
            if (event == androidx.lifecycle.Lifecycle.Event.ON_DESTROY && !released) {
                released = true
                com.app.hihlo.utils.SinglePlayback.release(resume = false)
            }
        }
        owner?.lifecycle?.addObserver(destroyWatch)
        dialog.setOnDismissListener {
            owner?.lifecycle?.removeObserver(destroyWatch)
            releaseBar()
            if (!released) {
                released = true
                // Resume only if the post row is still on screen (not after leaving the feed).
                com.app.hihlo.utils.SinglePlayback.release(resume = src.anchor.isShown)
            }
        }
        dialog.show()
    }

    /** Card as tall as its first child (the post) needs, never above [maxH]; the heart covers it. */
    private class TextHeightCard(ctx: Context, private val maxH: Int) : FrameLayout(ctx) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val post = getChildAt(0)
            post.measure(
                MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST),
            )
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(post.measuredHeight, MeasureSpec.EXACTLY))
        }
    }

    private fun text(ctx: Context, s: String, sp: Float, font: Int) = TextView(ctx).apply {
        text = s
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        typeface = ResourcesCompat.getFont(ctx, font)
        includeFontPadding = false
        maxLines = 1
    }

    /** Same text, size and colour as the feed header view. */
    private fun mirrorText(ctx: Context, src: TextView, font: Int) = TextView(ctx).apply {
        text = src.text
        setTextColor(src.currentTextColor)
        setTextSize(TypedValue.COMPLEX_UNIT_PX, src.textSize)
        typeface = src.typeface ?: ResourcesCompat.getFont(ctx, font)
        includeFontPadding = false
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
    }

    private fun count(ctx: Context) = TextView(ctx).apply {
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        typeface = ResourcesCompat.getFont(ctx, R.font.app_font_bold)
        text = "0"
    }

    private fun icon(ctx: Context, size: Int): Pair<ImageView, LinearLayout.LayoutParams> =
        ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER } to LinearLayout.LayoutParams(size, size)

    private fun copy(d: Drawable?): Drawable? = d?.constantState?.newDrawable()?.mutate() ?: d
}
