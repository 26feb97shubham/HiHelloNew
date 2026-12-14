package com.app.hihlo.ui.HomeNew

import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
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
 * Full Thought (Ajay 2026-12-14, his screenshot): opened from the feed's "Read full.." pill.
 * - "Thought" title with the cloud icon above the card.
 * - The card is 5:7 (width : height), the same dark-blue Thought gradient, with the post header
 *   (DP, name + tick, place + time), a close button (inward arrows) at the top right, the whole
 *   text scrolling inside (thin line at the right), and the like / comment / repost / gift row.
 * - The feed stays visible behind it at 60% (40% dark scrim, light blur where the phone has it).
 * - Tap outside the card, the close button or Back: closes and returns to the feed.
 * Header and action row mirror the feed row ([binding]); the action icons tap the feed row's own
 * views, so likes / comments / gifts / reposts work exactly as in the feed.
 * - Title (Ajay 2026-12-14): "Thought" in the Hihlo logo's script style (Damion, the closest open
 *   font to the logo lettering) with a blue gradient from the Thought card's colours, brightened so
 *   it reads on the dimmed feed; the cloud next to it carries the same gradient.
 * - Double tap on the text = like (never unlikes), with the heart burst at the finger, like posts.
 */
object ThoughtFullView {

    private const val CARD_BORDER = "#2E3B57"
    private const val LINE = "#3A4152"

    /** Title gradient: deeper Thought blue at the left (cloud) to light blue at the end. */
    private val TITLE_GRADIENT = intArrayOf(
        Color.parseColor("#3D7BDB"),
        Color.parseColor("#7AAFEF"),
        Color.parseColor("#CFE5FF")
    )

    /**
     * @param onDoubleTapLike likes the post in the feed row (never unlikes); the full view plays
     * its own heart and refreshes its counts.
     */
    fun show(binding: AdapterNewUserPostBinding, thought: CharSequence, onDoubleTapLike: (() -> Unit)? = null) {
        val ctx = binding.root.context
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

        // ── Sizes: card 5:7, as wide as the screen allows (4sdp each side) ───────────────
        val decor = (generateSequence(ctx) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<android.app.Activity>().firstOrNull())?.window?.decorView
        val screenW = decor?.width?.takeIf { it > 0 } ?: res.displayMetrics.widthPixels
        val screenH = decor?.height?.takeIf { it > 0 } ?: res.displayMetrics.heightPixels
        val bars = decor?.let { ViewCompat.getRootWindowInsets(it) }
            ?.getInsets(WindowInsetsCompat.Type.systemBars())
        val topInset = bars?.top ?: 0
        val bottomInset = bars?.bottom ?: 0
        // Title: cloud + "Thought" in the logo-style script, both with the blue gradient.
        val title = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val cloud = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_thought_cloud)
            setColorFilter(TITLE_GRADIENT[0])
        }
        title.addView(cloud, LinearLayout.LayoutParams(sdp(com.intuit.sdp.R.dimen._19sdp), sdp(com.intuit.sdp.R.dimen._16sdp)))
        val label = text(ctx, "Thought", 25f, R.font.app_font_logo).apply {
            // Script letters lean right and the "g" hangs low: room so nothing is cut.
            setPadding(dp(2f), 0, dp(6f), dp(2f))
        }
        title.addView(label, LinearLayout.LayoutParams(-2, -2).apply {
            marginStart = sdp(com.intuit.sdp.R.dimen._5sdp)
        })
        title.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        title.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, oR, ob ->
            if (r - l != oR - ol || b - t != ob - ot) applyTitleGradient(title, cloud, label)
        }

        val titleBlock = title.measuredHeight + sdp(com.intuit.sdp.R.dimen._12sdp)
        val availH = screenH - topInset - bottomInset - titleBlock - dp(24f)
        val cardW = minOf(screenW - 2 * sdp(com.intuit.sdp.R.dimen._4sdp), availH * 5 / 7)
        val cardH = cardW * 7 / 5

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

        column.addView(title, LinearLayout.LayoutParams(-2, -2))

        // ── Card ──────────────────────────────────────────────────────────────────────────
        val radius = sdp(com.intuit.sdp.R.dimen._11sdp).toFloat()
        val card = FrameLayout(ctx).apply {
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
        column.addView(card, LinearLayout.LayoutParams(cardW, cardH).apply {
            topMargin = sdp(com.intuit.sdp.R.dimen._12sdp)
        })
        val inner = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        card.addView(inner, FrameLayout.LayoutParams(-1, -1))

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
            background = binding.userImageCardView.background?.constantState?.newDrawable()?.mutate()
            val p = sdp(com.intuit.sdp.R.dimen._3sdp)
            setPadding(p, p, p, p)
        }
        val avatar = ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageDrawable(copy(binding.userImage.drawable) ?: ContextCompat.getDrawable(ctx, R.drawable.profile_placeholder))
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
        }
        ring.addView(avatar, FrameLayout.LayoutParams(-1, -1))
        dpBox.addView(ring, FrameLayout.LayoutParams(dpSize, dpSize))
        if (binding.onlineStatusImage.visibility == View.VISIBLE) {
            dpBox.addView(ImageView(ctx).apply { setImageDrawable(copy(binding.onlineStatusImage.drawable)) },
                FrameLayout.LayoutParams(sdp(com.intuit.sdp.R.dimen._8sdp), sdp(com.intuit.sdp.R.dimen._8sdp),
                    Gravity.END or Gravity.BOTTOM).apply { bottomMargin = sdp(com.intuit.sdp.R.dimen._2sdp) })
        }
        header.addView(dpBox, LinearLayout.LayoutParams(dpSize, dpSize))

        val names = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val nameRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        nameRow.addView(mirrorText(ctx, binding.userName, R.font.app_font_bold), LinearLayout.LayoutParams(-2, -2).apply { weight = 0f })
        if (binding.verifiedNameTick.visibility == View.VISIBLE) {
            val t = sdp(com.intuit.sdp.R.dimen._11sdp)
            nameRow.addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_verified_badge) },
                LinearLayout.LayoutParams(t, t).apply { marginStart = sdp(com.intuit.sdp.R.dimen._3sdp) })
        }
        names.addView(nameRow)
        if (binding.locationTimeLayout.visibility == View.VISIBLE) {
            val place = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val icon = dp(9.5f)
            if (binding.locationIcon.visibility == View.VISIBLE) {
                place.addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_location_pin); setColorFilter(Color.parseColor("#CCCCCC")) },
                    LinearLayout.LayoutParams(icon, icon))
            }
            if (binding.userLocation.visibility == View.VISIBLE) {
                place.addView(mirrorText(ctx, binding.userLocation, R.font.app_font_regular),
                    LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(2.4f) })
            }
            if (binding.timeIcon.visibility == View.VISIBLE) {
                place.addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_watch_time); setColorFilter(Color.parseColor("#CCCCCC")) },
                    LinearLayout.LayoutParams(icon, icon).apply { marginStart = dp(3.5f) })
            }
            if (binding.postTime.visibility == View.VISIBLE) {
                place.addView(mirrorText(ctx, binding.postTime, R.font.app_font_regular),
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
        inner.addView(line(ctx), lineParams(ctx))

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
        inner.addView(line(ctx), lineParams(ctx))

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
            like.first.setImageDrawable(copy(binding.likeImage.drawable))
            comment.first.setImageDrawable(copy(binding.commentImage.drawable))
            repost.first.setImageDrawable(copy(binding.repostImage.drawable))
            gift.first.setImageDrawable(copy(binding.giftImage.drawable))
            likes.text = binding.likesCount.text
            likes.setTextColor(binding.likesCount.currentTextColor)
            comments.text = binding.commentsCount.text
            reposts.text = binding.repostCount.text
            reposts.setTextColor(binding.repostCount.currentTextColor)
        }
        refresh()
        like.first.setOnClickListener {
            binding.btnLike.performClick()
            it.postDelayed({ refresh() }, 120)
        }
        likes.setOnClickListener { like.first.performClick() }
        comment.first.setOnClickListener { binding.commentImage.performClick() }
        comments.setOnClickListener { binding.commentImage.performClick() }
        repost.first.setOnClickListener { binding.repostImage.performClick(); it.postDelayed({ refresh() }, 120) }
        gift.first.setOnClickListener { binding.giftImage.performClick() }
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
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            WindowCompat.setDecorFitsSystemWindows(this, false)
            @Suppress("DEPRECATION")
            statusBarColor = Color.TRANSPARENT
            @Suppress("DEPRECATION")
            navigationBarColor = Color.TRANSPARENT
            // Feed behind at 60% visibility.
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.4f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                attributes = attributes.also { it.blurBehindRadius = dp(8f) }
            }
        }
        dialog.show()
    }

    /** One left-to-right gradient across the cloud and the word, slightly rising like the card's. */
    private fun applyTitleGradient(title: View, cloud: ImageView, label: TextView) {
        val w = title.width.toFloat()
        val h = title.height.toFloat()
        if (w <= 0f || h <= 0f) return
        fun gradient(dx: Float, dy: Float) =
            LinearGradient(-dx, h - dy, w - dx, -dy, TITLE_GRADIENT, null, Shader.TileMode.CLAMP)

        val tx = (label.left + label.totalPaddingLeft).toFloat()
        val ty = (label.top + label.totalPaddingTop).toFloat()
        label.paint.shader = gradient(tx, ty)
        label.invalidate()

        val cw = cloud.width
        val ch = cloud.height
        val icon = ContextCompat.getDrawable(cloud.context, R.drawable.ic_thought_cloud)?.mutate()
        if (cw > 0 && ch > 0 && icon != null) {
            val bmp = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            // Keep the cloud's aspect ratio, centred, like FIT_CENTER.
            val scale = minOf(cw.toFloat() / icon.intrinsicWidth, ch.toFloat() / icon.intrinsicHeight)
            val iw = (icon.intrinsicWidth * scale).toInt()
            val ih = (icon.intrinsicHeight * scale).toInt()
            icon.setBounds((cw - iw) / 2, (ch - ih) / 2, (cw + iw) / 2, (ch + ih) / 2)
            icon.draw(canvas)
            canvas.drawRect(0f, 0f, cw.toFloat(), ch.toFloat(), Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = gradient(cloud.left.toFloat(), cloud.top.toFloat())
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            })
            cloud.clearColorFilter()
            cloud.setImageBitmap(bmp)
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

    private fun line(ctx: Context) = View(ctx).apply { setBackgroundColor(Color.parseColor(LINE)) }

    private fun lineParams(ctx: Context) = LinearLayout.LayoutParams(-1, 1.coerceAtLeast(
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 1f, ctx.resources.displayMetrics).toInt()
    )).apply {
        val m = ctx.resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._12sdp)
        marginStart = m; marginEnd = m
    }

    private fun copy(d: Drawable?): Drawable? = d?.constantState?.newDrawable()?.mutate() ?: d
}
