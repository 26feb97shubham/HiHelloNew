package com.app.hihlo.utils

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.ContextWrapper
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ReplacementSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.WindowCompat
import androidx.core.widget.TextViewCompat
import com.app.hihlo.R
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.bumptech.glide.Glide
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * "Coins Sent Successfully" popup (Ajay spec 2026-12-12).
 *
 * Centre card 176dp, no dim/overlay, sender DP (left) -> creator DP (right) with a gold coin
 * sliding between them, "Coins Sent Successfully!" title, amount chip, "sent to {name}".
 * Confetti + 3 gold sparkles outside the card. Auto fades out after 2s, any tap closes it.
 *
 * The gift sheet calls [arm] with the coins and creator when Send Gift is pressed; the
 * send-gift success observers then call [showAfterGift]. Built in code, so no layout XML
 * (and no non-ASCII in res/layout).
 */
object CoinsSentPopup {

    private data class Pending(val coins: Int, val name: String, val image: String?)

    private var pending: Pending? = null

    /** Remember what is being sent; called by the gift sheet before the send API. */
    fun arm(coins: Int, creatorName: String?, creatorImage: String?) {
        pending = Pending(coins, creatorName.orEmpty(), creatorImage)
    }

    /**
     * Show the popup for the gift that just went through. Falls back to the values from
     * the API response when the sheet did not arm it.
     */
    fun showAfterGift(context: Context?, fallbackCoins: String? = null, fallbackName: String? = null) {
        val p = pending
        pending = null
        val coins = p?.coins ?: fallbackCoins?.trim()?.toDoubleOrNull()?.toInt() ?: 0
        val name = p?.name?.takeIf { it.isNotBlank() } ?: fallbackName.orEmpty()
        show(context, coins, name, p?.image)
    }

    /** "1 Coin", "50 Coins", "1K Coins", "1.5K Coins", "10K Coins". */
    fun coinsText(n: Int): String {
        if (n == 1) return "1 Coin"
        if (n < 1000) return "$n Coins"
        val k = n / 1000.0
        val num = if (n % 1000 == 0) "${n / 1000}" else {
            val s = String.format(java.util.Locale.US, "%.1f", Math.floor(k * 10) / 10)
            if (s.endsWith(".0")) s.dropLast(2) else s
        }
        return "${num}K Coins"
    }

    // ---- colours -------------------------------------------------------------------------
    private val GOLD = Color.parseColor("#FFD23F")
    private val CARD_TOP = Color.parseColor("#2A1B2E")
    private val CARD_BOTTOM = Color.parseColor("#17141C")
    private val PINK_BORDER = Color.argb(89, 0xFF, 0x40, 0xA0)   // #FF40A0 @ 35%
    private val PINK_GLOW = Color.argb(77, 0xFF, 0x1E, 0x8C)     // #FF1E8C @ 30%
    private val SUB = Color.parseColor("#BDB6C6")
    private val CONFETTI = intArrayOf(
        Color.parseColor("#FF3FA4"), Color.parseColor("#FFD23F"), Color.parseColor("#7C5CFF"),
        Color.parseColor("#3FD0FF"), Color.parseColor("#FF8A3D")
    )

    private const val CARD_W = 176f
    private const val AVATAR = 44f        // image + 1.5dp gold border
    private const val RING = 2f           // dark outer ring
    private const val GLOW = 30f          // room around the card for glow/sparkles
    private const val AUTO_DISMISS_MS = 2000L

    private fun Context.findActivity(): Activity? {
        var c: Context? = this
        while (c is ContextWrapper) {
            if (c is Activity) return c
            c = c.baseContext
        }
        return null
    }

    fun show(context: Context?, coins: Int, creatorName: String?, creatorImage: String?) {
        val activity = context?.findActivity() ?: return
        if (activity.isFinishing || activity.isDestroyed) return
        val ctx: Context = activity
        val dm = ctx.resources.displayMetrics
        fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, dm)
        fun dpi(v: Float) = dp(v).roundToInt()
        fun font(id: Int) = try { ResourcesCompat.getFont(ctx, id) } catch (_: Exception) { null }

        val dialog = Dialog(ctx, android.R.style.Theme_Translucent_NoTitleBar)
        var closing = false

        val root = FrameLayout(ctx).apply {
            clipChildren = false
            clipToPadding = false
            isClickable = true
        }

        // Confetti sits behind the card, so it never covers the text.
        val confetti = ConfettiView(ctx)
        root.addView(confetti, FrameLayout.LayoutParams(-1, -1))

        // Stage = card + avatars + glow + sparkles.
        val stage = FrameLayout(ctx).apply { clipChildren = false; clipToPadding = false }
        val avatarFull = AVATAR + RING * 2          // 48dp
        val overhang = avatarFull / 2f              // half the avatar sits above the card

        stage.addView(GlowView(ctx, dp(GLOW), dp(GLOW + overhang), dp(16f), dp(30f), PINK_GLOW),
            FrameLayout.LayoutParams(-1, -1))

        // Card
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(CARD_TOP, CARD_BOTTOM)).apply {
                cornerRadius = dp(16f)
                setStroke(dpi(1f).coerceAtLeast(1), PINK_BORDER)
            }
            setPadding(dpi(12f), dpi(34f), dpi(12f), dpi(12f))
        }

        // Title: "Coins Sent " white + "Successfully!" pink -> orange, one line.
        val title = TextView(ctx).apply {
            typeface = font(R.font.app_font_bold)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            maxLines = 1
            includeFontPadding = false
            val sb = SpannableStringBuilder("Coins Sent ")
            val s = sb.length
            sb.append("Successfully!")
            sb.setSpan(GradientTextSpan(Color.parseColor("#FF4FAE"), Color.parseColor("#FF8A3D")),
                s, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text = sb
        }
        // Shrinks only if a very narrow font would push it to two lines.
        TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(title, 9, 12, 1, TypedValue.COMPLEX_UNIT_SP)
        card.addView(title, LinearLayout.LayoutParams(-1, dpi(18f)))

        // Amount chip
        val chip = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(100f)
                setColor(Color.argb(31, 0xFF, 0xD2, 0x3F))          // 12%
                setStroke(dpi(1f).coerceAtLeast(1), Color.argb(89, 0xFF, 0xD2, 0x3F)) // 35%
            }
            setPadding(dpi(9f), dpi(4f), dpi(9f), dpi(4f))
        }
        chip.addView(ImageView(ctx).apply { setImageResource(R.drawable.coin_icon) },
            LinearLayout.LayoutParams(dpi(11f), dpi(11f)))
        chip.addView(TextView(ctx).apply {
            typeface = font(R.font.app_font_bold)
            setTextColor(GOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            includeFontPadding = false
            text = coinsText(coins)
        }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dpi(4f) })
        card.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dpi(8f) })

        // "sent to {name}" (no DP here)
        val sentRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        sentRow.addView(TextView(ctx).apply {
            typeface = font(R.font.app_font_regular)
            setTextColor(SUB)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            text = "sent to "
            maxLines = 1
        })
        sentRow.addView(TextView(ctx).apply {
            typeface = font(R.font.app_font_semibold)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            text = creatorName?.takeIf { it.isNotBlank() } ?: "creator"
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = dpi(CARD_W - 24f - 40f)
        })
        card.addView(sentRow, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dpi(8f) })

        stage.addView(card, FrameLayout.LayoutParams(dpi(CARD_W), -2).apply {
            leftMargin = dpi(GLOW); rightMargin = dpi(GLOW)
            topMargin = dpi(GLOW + overhang); bottomMargin = dpi(GLOW)
        })

        // Avatars row (half above the card) with the coin between them.
        val row = FrameLayout(ctx).apply { clipChildren = false; clipToPadding = false }
        val sideInset = 20f
        val travel = CARD_W / 2f - sideInset - avatarFull / 2f   // centre -> avatar centre (44dp)

        val coinBox = FrameLayout(ctx).apply { clipChildren = false }
        coinBox.addView(View(ctx).apply {
            background = GradientDrawable().apply {
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = dp(20f)
                colors = intArrayOf(Color.argb(140, 0xFF, 0xD2, 0x3F), Color.argb(70, 0xFF, 0x4F, 0xAE), Color.TRANSPARENT)
                shape = GradientDrawable.OVAL
            }
        }, FrameLayout.LayoutParams(dpi(40f), dpi(40f), Gravity.CENTER))
        coinBox.addView(TextView(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#FFF6B0"), GOLD, Color.parseColor("#F0A400"))).apply {
                shape = GradientDrawable.OVAL
            }
            gravity = Gravity.CENTER
            includeFontPadding = false
            typeface = font(R.font.app_font_bold)
            setTextColor(Color.parseColor("#9A5A00"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            text = "→"
        }, FrameLayout.LayoutParams(dpi(22f), dpi(22f), Gravity.CENTER))
        row.addView(coinBox, FrameLayout.LayoutParams(dpi(40f), dpi(40f), Gravity.CENTER))

        val myImage = Preferences.getCustomModelPreference<LoginResponse>(ctx, LOGIN_DATA)
            ?.payload?.profileImage?.trim()?.takeIf { it.isNotBlank() && it != "null" }
        val leftAvatar = avatar(ctx, myImage) { dp(it) }
        val rightAvatar = avatar(ctx, creatorImage) { dp(it) }
        row.addView(leftAvatar, FrameLayout.LayoutParams(dpi(avatarFull), dpi(avatarFull),
            Gravity.START or Gravity.CENTER_VERTICAL).apply { marginStart = dpi(sideInset) })
        row.addView(rightAvatar, FrameLayout.LayoutParams(dpi(avatarFull), dpi(avatarFull),
            Gravity.END or Gravity.CENTER_VERTICAL).apply { marginEnd = dpi(sideInset) })
        stage.addView(row, FrameLayout.LayoutParams(dpi(CARD_W), dpi(avatarFull)).apply {
            leftMargin = dpi(GLOW); topMargin = dpi(GLOW)
        })

        // 3 gold sparkles, outside the card.
        val sparkles = listOf(
            Triple(Gravity.TOP or Gravity.START, 13f, Pair(8f, GLOW + 6f)),
            Triple(Gravity.TOP or Gravity.END, 10f, Pair(10f, GLOW + overhang + 26f)),
            Triple(Gravity.BOTTOM or Gravity.START, 11f, Pair(14f, 6f))
        ).map { (g, size, m) ->
            TextView(ctx).apply {
                text = "✦"
                setTextColor(GOLD)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
                includeFontPadding = false
                alpha = 0f
            }.also { tv ->
                stage.addView(tv, FrameLayout.LayoutParams(-2, -2, g).apply {
                    if (g and Gravity.BOTTOM == Gravity.BOTTOM) bottomMargin = dpi(m.second) else topMargin = dpi(m.second)
                    if (g and Gravity.END == Gravity.END) rightMargin = dpi(m.first) else leftMargin = dpi(m.first)
                })
            }
        }

        root.addView(stage, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))

        // ---- dismiss -----------------------------------------------------------------------
        fun close(fade: Boolean) {
            if (closing) return
            closing = true
            if (!fade) {
                try { if (dialog.isShowing) dialog.dismiss() } catch (_: Exception) {}
                return
            }
            root.animate().alpha(0f).setDuration(220).withEndAction {
                try { if (dialog.isShowing) dialog.dismiss() } catch (_: Exception) {}
            }.start()
        }
        root.setOnClickListener { close(false) }   // tap anywhere: close at once
        dialog.setCancelable(true)

        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setWindowAnimations(0)
            // Cover the whole display (behind status + nav bars), so its centre is the screen centre.
            addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
            WindowCompat.setDecorFitsSystemWindows(this, false)
            attributes = attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        try { dialog.show() } catch (_: Exception) { return }

        // ---- entrance ----------------------------------------------------------------------
        // Hidden until it is placed in the exact screen centre (root.post below).
        stage.scaleX = 0.8f; stage.scaleY = 0.8f; stage.alpha = 0f

        root.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
            else HapticFeedbackConstants.VIRTUAL_KEY
        )

        // Coin: out from behind the sender, across to the creator, then pops back in the middle.
        val t = dp(travel)
        coinBox.translationX = -t
        coinBox.alpha = 0f
        val slide = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(coinBox, View.TRANSLATION_X, -t, t).apply {
                    duration = 560; interpolator = DecelerateInterpolator(1.6f)
                },
                ObjectAnimator.ofFloat(coinBox, View.ALPHA, 0f, 1f).apply { duration = 160 }
            )
            startDelay = 180
        }
        slide.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (closing) return
                rightAvatar.animate().scaleX(1.1f).scaleY(1.1f).setDuration(110).withEndAction {
                    rightAvatar.animate().scaleX(1f).scaleY(1f).setDuration(160).start()
                }.start()
                coinBox.translationX = 0f
                coinBox.scaleX = 0f; coinBox.scaleY = 0f
                coinBox.animate().scaleX(1f).scaleY(1f).setDuration(260)
                    .setInterpolator(OvershootInterpolator(2f)).start()
            }
        })
        slide.start()

        sparkles.forEachIndexed { i, s ->
            s.scaleX = 0.3f; s.scaleY = 0.3f
            s.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(200L + i * 140L).setDuration(260)
                .setInterpolator(OvershootInterpolator(2.5f)).withEndAction {
                    ObjectAnimator.ofFloat(s, View.ALPHA, 1f, 0.45f, 1f).apply {
                        duration = 700; repeatCount = ValueAnimator.INFINITE
                    }.start()
                }.start()
        }

        root.post {
            // Put the popup's centre on the centre of the physical screen (Ajay 2026-12-12),
            // whatever screen/scroll it comes from and even if the window doesn't cover the bars.
            val screen = screenSize(activity)
            val rootLoc = IntArray(2)
            root.getLocationOnScreen(rootLoc)
            val cardTopInStage = dp(GLOW + overhang)
            // Visible block = avatars (half above the card) + card; centre that block.
            val blockTopInStage = dp(GLOW)
            val blockCyInStage = (blockTopInStage + cardTopInStage + card.height) / 2f
            val cardCx = stage.left + dp(GLOW) + card.width / 2f
            val blockCy = stage.top + blockCyInStage
            stage.translationX = (screen.first / 2f - rootLoc[0]) - cardCx
            stage.translationY = (screen.second / 2f - rootLoc[1]) - blockCy
            stage.pivotX = dp(GLOW) + card.width / 2f
            stage.pivotY = blockCyInStage
            stage.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(250)
                .setInterpolator(OvershootInterpolator(1.4f)).start()

            val cardTop = stage.top + stage.translationY + cardTopInStage
            confetti.start(cardCx + stage.translationX, cardTop, dp(CARD_W) / 2f + dp(70f)) { dp(it) }
        }

        root.postDelayed({ close(true) }, AUTO_DISMISS_MS)
        dialog.setOnDismissListener { confetti.stop() }
    }

    /** Full physical screen size in px (width, height), system bars included. */
    private fun screenSize(activity: Activity): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = activity.windowManager.maximumWindowMetrics.bounds
            Pair(b.width(), b.height())
        } else {
            val m = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            activity.windowManager.defaultDisplay.getRealMetrics(m)
            Pair(m.widthPixels, m.heightPixels)
        }
    }

    private fun avatar(ctx: Context, url: String?, dp: (Float) -> Float): FrameLayout {
        val outer = FrameLayout(ctx).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(CARD_BOTTOM) }
            val r = dp(RING).roundToInt(); setPadding(r, r, r, r)
        }
        val gold = FrameLayout(ctx).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(GOLD) }
            val b = dp(1.5f).roundToInt(); setPadding(b, b, b, b)
        }
        val img = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        gold.addView(img, FrameLayout.LayoutParams(-1, -1))
        outer.addView(gold, FrameLayout.LayoutParams(-1, -1))
        try {
            Glide.with(ctx).load(url).placeholder(R.drawable.profile_placeholder)
                .error(R.drawable.profile_placeholder).circleCrop().into(img)
        } catch (_: Exception) {
            img.setImageResource(R.drawable.profile_placeholder)
        }
        return outer
    }

    /** Paints its text with a left-to-right gradient, wherever the line puts it. */
    private class GradientTextSpan(private val from: Int, private val to: Int) : ReplacementSpan() {
        override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
            fm?.let { paint.getFontMetricsInt(it) }
            return paint.measureText(text, start, end).roundToInt()
        }

        override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float,
                          top: Int, y: Int, bottom: Int, paint: Paint) {
            val w = paint.measureText(text, start, end)
            val old = paint.shader
            val oldColor = paint.color
            paint.color = Color.WHITE
            paint.shader = LinearGradient(x, 0f, x + w, 0f, from, to, Shader.TileMode.CLAMP)
            canvas.drawText(text, start, end, x, y.toFloat(), paint)
            paint.shader = old
            paint.color = oldColor
        }
    }

    /** Soft pink glow around the card (blur 30dp). Card rect = [inset] from the sides/bottom, [top] from the top. */
    private class GlowView(ctx: Context, private val inset: Float, private val top: Float, private val radius: Float,
                           blur: Float, color: Int) : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
        }
        private val rect = RectF()
        init { setLayerType(LAYER_TYPE_SOFTWARE, null) }
        override fun onDraw(canvas: Canvas) {
            rect.set(inset, top, width - inset, height - inset)
            canvas.drawRoundRect(rect, radius, radius, paint)
        }
    }

    /** Confetti falling from above the card, drawn behind it. */
    private class ConfettiView(ctx: Context) : View(ctx) {
        private class Piece(
            val x: Float, val startY: Float, val dist: Float, val drift: Float, val w: Float, val h: Float,
            val color: Int, val rot0: Float, val spin: Float, val delay: Float, val round: Boolean
        )

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pieces = mutableListOf<Piece>()
        private var progress = 0f
        private var animator: ValueAnimator? = null
        private val r = RectF()
        private val fall = AccelerateInterpolator(1.2f)

        fun start(cx: Float, cardTop: Float, halfSpread: Float, dp: (Float) -> Float) {
            pieces.clear()
            repeat(46) { i ->
                val round = i % 5 == 0
                val w = if (round) dp(5f) else dp(Random.nextDouble(3.5, 5.5).toFloat())
                pieces += Piece(
                    x = cx + Random.nextDouble(-halfSpread.toDouble(), halfSpread.toDouble()).toFloat(),
                    startY = cardTop - dp(Random.nextDouble(40.0, 190.0).toFloat()),
                    dist = dp(Random.nextDouble(230.0, 380.0).toFloat()),
                    drift = dp(Random.nextDouble(-26.0, 26.0).toFloat()),
                    w = w, h = if (round) w else w * 1.9f,
                    color = CONFETTI[i % CONFETTI.size],
                    rot0 = Random.nextFloat() * 360f,
                    spin = Random.nextDouble(-540.0, 540.0).toFloat(),
                    delay = Random.nextFloat() * 0.25f,
                    round = round
                )
            }
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 1900
                interpolator = LinearInterpolator()
                addUpdateListener { progress = it.animatedValue as Float; invalidate() }
                start()
            }
        }

        fun stop() { animator?.cancel(); animator = null }

        override fun onDraw(canvas: Canvas) {
            for (p in pieces) {
                val t = ((progress - p.delay) / (1f - p.delay)).coerceIn(0f, 1f)
                if (t <= 0f) continue
                val y = p.startY + p.dist * fall.getInterpolation(t)
                val x = p.x + p.drift * t + (Math.sin(t * 9.0 + p.rot0).toFloat() * p.w)
                val a = if (t < 0.12f) t / 0.12f else if (t > 0.7f) (1f - t) / 0.3f else 1f
                paint.color = p.color
                paint.alpha = (255 * a.coerceIn(0f, 1f)).toInt()
                canvas.save()
                canvas.translate(x, y)
                canvas.rotate(p.rot0 + p.spin * t)
                r.set(-p.w / 2f, -p.h / 2f, p.w / 2f, p.h / 2f)
                if (p.round) canvas.drawOval(r, paint) else canvas.drawRoundRect(r, p.w / 4f, p.w / 4f, paint)
                canvas.restore()
            }
        }
    }
}
