package com.app.hihlo.ui.repost

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputFilter
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.app.hihlo.R
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.bumptech.glide.Glide
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.shape.CornerFamily
import com.google.android.material.snackbar.Snackbar

/**
 * Repost flow (Ajay, 2026-12-09): the Repost icon on a Home post card or on a Clip opens
 * this full page (was a bottom sheet until 2026-12-09). It previews the repost card from Ajay's mockup ("<you> reposted" over the
 * original post: creator, media, caption), lets you add an optional caption, then
 * Repost. If you already reposted it, the button is "Undo repost".
 *
 * Backend has NO repost API yet, so the repost is kept on this phone ([RepostStore]) and
 * [onChanged] updates the icon (pink) and count. Wire the API in [sendToServer].
 */
object RepostSheet {

    const val KIND_POST = "post"
    const val KIND_CLIP = "clip"
    private const val MAX_CAPTION = 500

    data class Target(
        val kind: String,
        val id: Int,
        val creatorName: String?,
        val creatorImage: String?,
        val mediaUrl: String?,
        val caption: String?,
        val isThought: Boolean = false,
        val alreadyReposted: Boolean = false,
    )

    fun isRepostedLocally(context: Context, kind: String, id: Int?): Boolean =
        id != null && RepostStore.isReposted(context, RepostStore.key(kind, id))

    /**
     * Opens the Repost PAGE (Ajay, 2026-12-09: a full page, not a bottom sheet): Back + title
     * on top, a roomy caption box, the "<you> reposted" preview card, and the Repost button
     * fixed at the bottom (it rides above the keyboard).
     */
    fun show(context: Context, target: Target, onChanged: (reposted: Boolean) -> Unit) {
        val activity = context.findActivity() ?: return
        val dm = activity.resources.displayMetrics
        fun dp(v: Float) = (v * dm.density).toInt()
        val pink = ContextCompat.getColor(activity, R.color.theme)
        val key = RepostStore.key(target.kind, target.id)
        val reposted = target.alreadyReposted || RepostStore.isReposted(activity, key)
        val me = Preferences.getCustomModelPreference<LoginResponse>(activity, LOGIN_DATA)?.payload
        val myName = me?.name?.takeIf { it.isNotBlank() } ?: me?.username.orEmpty()
        val what = if (target.kind == KIND_CLIP) "Clip" else if (target.isThought) "Thought" else "Post"
        val semibold = try { androidx.core.content.res.ResourcesCompat.getFont(activity, R.font.manrope_semibold) } catch (e: Exception) { null }

        val dialog = androidx.activity.ComponentDialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val page = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(activity, R.color.screen_background_black))
            fitsSystemWindows = true
        }

        // ---- Header: Back + title
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), 0, dp(12f), 0)
        }
        val back = ImageView(activity).apply {
            setImageResource(R.drawable.ic_story_back_arrow)
            setPadding(dp(12f), dp(12f), dp(12f), dp(12f))
            contentDescription = "Back"
            val tv = TypedValue()
            activity.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)
            if (tv.resourceId != 0) setBackgroundResource(tv.resourceId)
        }
        header.addView(back, LinearLayout.LayoutParams(dp(48f), dp(48f)))
        header.addView(TextView(activity).apply {
            text = if (reposted) "Reposted" else "Repost"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = semibold ?: Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { marginStart = dp(8f) })
        page.addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56f)))

        // ---- Scrolling body
        val scroll = android.widget.ScrollView(activity).apply { isFillViewport = true; overScrollMode = View.OVER_SCROLL_NEVER }
        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(8f), dp(16f), dp(16f))
        }
        scroll.addView(body, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Caption: your avatar + a big box (room for a few lines) + counter.
        val captionRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        val myAvatar = ShapeableImageView(activity).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            shapeAppearanceModel = shapeAppearanceModel.toBuilder()
                .setAllCorners(CornerFamily.ROUNDED, dp(20f).toFloat()).build()
        }
        captionRow.addView(myAvatar, LinearLayout.LayoutParams(dp(40f), dp(40f)).apply { marginEnd = dp(12f) })
        Glide.with(activity).load(me?.profileImage?.takeIf { it.isNotBlank() }?.let(::https))
            .placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder)
            .into(myAvatar)
        val captionInput = EditText(activity).apply {
            hint = "Write a caption..."
            setHintTextColor(Color.parseColor("#80FFFFFF"))
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            gravity = Gravity.TOP or Gravity.START
            minHeight = dp(130f)
            maxLines = 8
            isVerticalScrollBarEnabled = true
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1C1C1E"))
                cornerRadius = dp(14f).toFloat()
                setStroke(dp(1f), Color.parseColor("#2C2C2E"))
            }
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            filters = arrayOf(InputFilter.LengthFilter(MAX_CAPTION))
            setText(RepostStore.caption(activity, key))
            isEnabled = !reposted
        }
        val captionCol = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        captionCol.addView(captionInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val counter = TextView(activity).apply {
            setTextColor(Color.parseColor("#80FFFFFF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.END
        }
        fun updateCounter() { counter.text = "${captionInput.text?.length ?: 0}/$MAX_CAPTION" }
        updateCounter()
        captionInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) = updateCounter()
        })
        captionCol.addView(counter, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(6f) })
        captionRow.addView(captionCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        body.addView(captionRow)

        // ---- Preview card (mockup): "<me> reposted", then the original post.
        body.addView(TextView(activity).apply {
            text = "Preview"
            setTextColor(Color.parseColor("#99FFFFFF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(18f); bottomMargin = dp(8f) })
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1C1C1E")); cornerRadius = dp(14f).toFloat()
            }
            clipToOutline = true
        }
        val repostedRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(10f), dp(14f), dp(4f))
        }
        repostedRow.addView(ImageView(activity).apply {
            setImageResource(R.drawable.ic_clip_repost)
            setColorFilter(Color.parseColor("#B3FFFFFF"))
        }, LinearLayout.LayoutParams(dp(18f), dp(18f)).apply { marginEnd = dp(10f) })
        repostedRow.addView(TextView(activity).apply {
            text = if (myName.isNotBlank()) "$myName reposted" else "You reposted"
            setTextColor(Color.parseColor("#B3FFFFFF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        })
        card.addView(repostedRow)
        // Your caption shows on the preview as you type.
        val previewCaption = TextView(activity).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(14f), dp(2f), dp(14f), dp(4f))
        }
        fun syncPreview() {
            val t = captionInput.text?.toString()?.trim().orEmpty()
            previewCaption.text = t
            previewCaption.visibility = if (t.isEmpty()) View.GONE else View.VISIBLE
        }
        syncPreview()
        captionInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) = syncPreview()
        })
        card.addView(previewCaption)

        val creatorRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
        }
        val avatar = ShapeableImageView(activity).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            shapeAppearanceModel = shapeAppearanceModel.toBuilder()
                .setAllCorners(CornerFamily.ROUNDED, dp(18f).toFloat()).build()
        }
        creatorRow.addView(avatar, LinearLayout.LayoutParams(dp(36f), dp(36f)).apply { marginEnd = dp(10f) })
        creatorRow.addView(TextView(activity).apply {
            text = target.creatorName.orEmpty()
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
        })
        card.addView(creatorRow)
        Glide.with(activity).load(target.creatorImage?.let(::https))
            .placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder)
            .into(avatar)

        val media = target.mediaUrl?.trim()?.takeIf { it.isNotEmpty() && !target.isThought }
        if (media != null) {
            val box = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
            val img = ImageView(activity).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
            box.addView(img, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            card.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(260f)))
            // Glide takes a frame from a video URL too.
            Glide.with(activity).load(https(media)).into(img)
        }
        val originalCaption = target.caption?.trim().orEmpty()
        if (originalCaption.isNotEmpty()) {
            card.addView(TextView(activity).apply {
                text = originalCaption
                setTextColor(Color.parseColor("#E6FFFFFF"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (target.isThought) 15f else 13f)
                maxLines = if (target.isThought) 6 else 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(dp(14f), dp(10f), dp(14f), dp(12f))
            })
        }
        body.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        page.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // ---- Bottom: Repost button
        val button = TextView(activity).apply {
            text = if (reposted) "Undo repost" else "Repost"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = semibold ?: Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(if (reposted) Color.parseColor("#2C2C2E") else pink)
                cornerRadius = dp(24f).toFloat()
            }
        }
        page.addView(button, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50f))
            .apply { setMargins(dp(16f), dp(8f), dp(16f), dp(16f)) })

        fun close() {
            (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)
                ?.hideSoftInputFromWindow(captionInput.windowToken, 0)
            dialog.dismiss()
        }
        back.setOnClickListener { close() }
        com.app.hihlo.utils.DialogBack.handle(dialog) { close() }

        button.setOnClickListener {
            if (reposted) {
                RepostStore.remove(activity, key)
                sendToServer(target, null)
                onChanged(false)
                close()
                snack(activity, "Repost removed")
            } else {
                val cap = captionInput.text?.toString()?.trim().orEmpty()
                RepostStore.save(activity, key, cap)
                sendToServer(target, cap)
                onChanged(true)
                close()
                snack(activity, "$what reposted")
            }
        }

        dialog.setContentView(page)
        dialog.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.BLACK))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            statusBarColor = Color.BLACK
            navigationBarColor = Color.BLACK
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        dialog.show()
    }

    /**
     * Placeholder for the backend. Needed (not built yet):
     *  POST repost {postId | reelId, caption}  -> repost (caption null/empty allowed)
     *  DELETE repost {postId | reelId}         -> undo
     *  and in GET home / reels: reposted_by {id, name, username, profile_image, is_creator},
     *  repost_caption, reposted_at, repostsCount, isReposted (the app already parses these).
     */
    @Suppress("UNUSED_PARAMETER")
    private fun sendToServer(target: Target, caption: String?) = Unit

    private fun https(url: String) =
        if (url.startsWith("http://") || url.startsWith("https://") || url.startsWith("/")) url else "https://$url"

    private fun snack(activity: Activity, text: String) {
        val root = activity.findViewById<View>(android.R.id.content) ?: return
        Snackbar.make(root, text, Snackbar.LENGTH_SHORT).show()
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
