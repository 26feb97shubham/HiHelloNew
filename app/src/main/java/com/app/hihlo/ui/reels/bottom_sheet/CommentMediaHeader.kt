package com.app.hihlo.ui.reels.bottom_sheet

import com.app.hihlo.utils.uiDensity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.app.hihlo.model.home.response.Post
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.bumptech.glide.Glide
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.shape.CornerFamily

/**
 * Instagram comment screen for POSTS (Ajay, 2026-12-09, his IG screenshot): the post's media
 * sits at the top on a dark page and the comments sheet sits below it. Clips already do this
 * live (ReelsFragment shrinks the playing video above the sheet); for Home / profile posts the
 * sheet draws the post's picture (or video cover, or Thought text) in the space above itself.
 * Tapping that space closes the comments, like Instagram.
 */
object CommentMediaHeader {

    private const val ARG_IMAGE = "media_header_image"
    private const val ARG_TEXT = "media_header_text"
    private const val TAG = "comment_media_header"

    /** Fills the sheet arguments from the post: media, and who posted it for the header and the hint. */
    fun putPost(context: Context, args: Bundle, post: Post?, imageOverride: String? = null, withMedia: Boolean = true) {
        post ?: return
        val isThought = com.app.hihlo.ui.HomeNew.ThoughtComposer.isThought(post)
        if (!withMedia) {
            // Ajay 2026-12-10: only Clips (Reels page / profile Clip tab) keep the Instagram screen
            // with media on top; Home, Thoughts, profile / saved / search posts get the plain sheet.
        } else if (isThought) {
            args.putString(ARG_TEXT, post.caption?.trim().orEmpty())
        } else {
            val image = imageOverride?.trim()?.takeIf { it.isNotEmpty() }
                ?: post.selectedImageUrl?.takeIf { it.isNotBlank() && !looksLikeVideo(it) }
                ?: post.thumbnail?.trim()?.takeIf { it.isNotEmpty() }
                ?: post.media?.sortedBy { it.sort_order ?: 0 }?.firstNotNullOfOrNull { m ->
                    m.thumbnail_url?.trim()?.takeIf { it.isNotEmpty() } ?: m.original_url?.trim()?.takeIf { it.isNotEmpty() }
                }
                ?: post.asset_url?.split(",")?.map { it.trim() }?.firstOrNull { it.isNotEmpty() }
            args.putString(ARG_IMAGE, image)
        }
        val me = Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload?.userId
        args.putBoolean("is_my_reel", me != null && post.user_id == me)
        post.creatorDetail?.username?.takeIf { it.isNotBlank() }?.let { args.putString("creator_handle", it) }
        val owner = post.creatorDetail
        args.putInt("creator_id", post.user_id ?: 0)
        args.putString("creator_name", owner?.name?.takeIf { it.isNotBlank() } ?: owner?.username)
        args.putString("creator_image", owner?.profile_image)
        args.putInt("is_verified", owner?.is_creator ?: 0)
        args.putString("time_ago", post.created_at)
        args.putInt("is_following", post.is_follow ?: 0)
        args.putBoolean("follow_unknown", post.is_follow == null || post.followUnknown)
    }

    fun hasMedia(args: Bundle?): Boolean =
        !args?.getString(ARG_IMAGE).isNullOrBlank() || !args?.getString(ARG_TEXT).isNullOrBlank()

    /**
     * Draws the media above the sheet. [sheetHeight] = the sheet's height in px on open.
     * Safe to call more than once (only the first call adds the view).
     */
    fun attach(dialog: Dialog, args: Bundle?, sheetHeight: Int) {
        if (!hasMedia(args)) return
        val coordinator = dialog.findViewById<CoordinatorLayout>(com.google.android.material.R.id.coordinator) ?: return
        // Dark page behind (no grey dim), like Instagram. Re-applied on every onStart.
        dialog.window?.apply {
            clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0f)
        }
        dialog.findViewById<View>(com.google.android.material.R.id.touch_outside)
            ?.setBackgroundColor(Color.parseColor("#0C0C0E"))
        if (coordinator.findViewWithTag<View>(TAG) != null) return
        val ctx = coordinator.context
        val dm = ctx.resources.displayMetrics
        fun dp(v: Float) = (v * dm.uiDensity).toInt()

        val statusTop = ViewCompat.getRootWindowInsets(coordinator)
            ?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: dp(28f)
        val screenH = dm.heightPixels
        val areaH = (screenH - sheetHeight).coerceAtLeast(dp(120f))

        val area = FrameLayout(ctx).apply {
            tag = TAG
            setPadding(dp(16f), statusTop + dp(8f), dp(16f), dp(14f))
            // Not clickable: a tap falls through to the sheet's outside area, which closes it.
            isClickable = false
            isFocusable = false
        }
        val boxH = (areaH - statusTop - dp(22f)).coerceAtLeast(dp(80f))
        val text = args?.getString(ARG_TEXT)?.takeIf { it.isNotBlank() }
        if (text != null) {
            area.addView(TextView(ctx).apply {
                this.text = text
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
                gravity = Gravity.CENTER
                maxLines = 8
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(dp(20f), dp(16f), dp(20f), dp(16f))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.parseColor("#1C1C1E")); cornerRadius = dp(16f).toFloat()
                }
            }, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, boxH, Gravity.CENTER))
        } else {
            val img = ShapeableImageView(ctx).apply {
                adjustViewBounds = true
                scaleType = ImageView.ScaleType.FIT_CENTER
                maxHeight = boxH
                maxWidth = dm.widthPixels - dp(32f)
                shapeAppearanceModel = shapeAppearanceModel.toBuilder()
                    .setAllCorners(CornerFamily.ROUNDED, dp(16f).toFloat()).build()
            }
            area.addView(img, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            val url = args?.getString(ARG_IMAGE)!!.let {
                if (it.startsWith("http://") || it.startsWith("https://") || it.startsWith("/")) it else "https://$it"
            }
            // Glide takes a frame from a video URL too.
            Glide.with(img).load(url).into(img)
        }
        // Index 1: above the outside area, under the sheet.
        coordinator.addView(area, 1, CoordinatorLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, areaH).apply {
            gravity = Gravity.TOP
        })
        // Fit the media to the space ABOVE the sheet as it really is (Ajay, 2026-12-09: it
        // was cut in half). The estimate above used the display height, but the dialog is
        // edge-to-edge, so the real sheet top is different; follow the sheet's top instead
        // (also when it grows for the keyboard and comes back).
        val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
        // A global-layout listener reads the sheet's top AFTER the bottom-sheet behaviour has
        // moved it (a layout-change listener would see the position before that move).
        coordinator.viewTreeObserver.addOnGlobalLayoutListener {
            val v = sheet ?: return@addOnGlobalLayoutListener
            val h = v.top.coerceAtLeast(0)
            if (h <= 0 || v.height <= 0) return@addOnGlobalLayoutListener
            val lp = area.layoutParams
            if (lp.height != h) {
                val inner = (h - area.paddingTop - area.paddingBottom).coerceAtLeast(0)
                (area.getChildAt(0) as? ImageView)?.maxHeight = inner
                (area.getChildAt(0) as? TextView)?.let { tv -> tv.layoutParams = tv.layoutParams.apply { height = inner } }
                area.visibility = if (inner < dp(60f)) View.INVISIBLE else View.VISIBLE
                lp.height = h
                v.post { area.layoutParams = lp }
            }
        }
    }

    private fun looksLikeVideo(url: String): Boolean {
        val u = url.substringBefore('?').lowercase()
        return u.endsWith(".mp4") || u.endsWith(".m3u8") || u.endsWith(".mov") || u.endsWith(".webm")
    }
}
