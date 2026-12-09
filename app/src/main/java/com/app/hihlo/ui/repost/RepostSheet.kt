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
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.imageview.ShapeableImageView
import com.google.android.material.shape.CornerFamily
import com.google.android.material.snackbar.Snackbar

/**
 * Repost flow (Ajay, 2026-12-09): the Repost icon on a Home post card or on a Clip opens
 * this sheet. It previews the repost card from Ajay's mockup ("<you> reposted" over the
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

        val dialog = BottomSheetDialog(activity)
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_bottom_sheet)
            setPadding(dp(16f), 0, dp(16f), dp(20f))
        }
        root.addView(View(activity).apply { setBackgroundResource(R.drawable.bg_sheet_handle) },
            LinearLayout.LayoutParams(dp(40f), dp(4f)).apply {
                gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(10f); bottomMargin = dp(12f)
            })
        root.addView(TextView(activity).apply {
            text = if (reposted) "Reposted" else "Repost"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { bottomMargin = dp(14f) })

        // ---- Preview card (mockup): "<me> reposted", then the original post.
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

        val captionInput = EditText(activity).apply {
            hint = "Add a caption (optional)"
            setHintTextColor(Color.parseColor("#80FFFFFF"))
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            background = null
            setPadding(dp(14f), dp(4f), dp(14f), dp(6f))
            maxLines = 4
            filters = arrayOf(InputFilter.LengthFilter(MAX_CAPTION))
            setText(RepostStore.caption(activity, key))
            isEnabled = !reposted
        }
        card.addView(captionInput)
        card.addView(View(activity).apply { setBackgroundColor(Color.parseColor("#2C2C2E")) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1f)))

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
            card.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(200f)))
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
        root.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // ---- Button
        val button = TextView(activity).apply {
            text = if (reposted) "Undo repost" else "Repost"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(if (reposted) Color.parseColor("#2C2C2E") else pink)
                cornerRadius = dp(24f).toFloat()
            }
        }
        root.addView(button, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48f))
            .apply { topMargin = dp(16f) })

        button.setOnClickListener {
            if (reposted) {
                RepostStore.remove(activity, key)
                sendToServer(target, null)
                onChanged(false)
                dialog.dismiss()
                snack(activity, "Repost removed")
            } else {
                val cap = captionInput.text?.toString()?.trim().orEmpty()
                RepostStore.save(activity, key, cap)
                sendToServer(target, cap)
                onChanged(true)
                dialog.dismiss()
                snack(activity, "$what reposted")
            }
        }

        dialog.setContentView(root)
        (root.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)
        dialog.behavior.apply {
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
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
