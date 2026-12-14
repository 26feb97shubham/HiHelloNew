package com.app.hihlo.ui.repost

import com.app.hihlo.utils.uiDensity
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
import kotlinx.coroutines.launch

/**
 * Repost flow. Since 2026-12-11 (Ajay) the Repost icon asks in a confirm popup and then
 * spins into the reposted icon ([RepostAnimator]); the older full page below is unused.
 * 2026-12-09: the Repost icon on a Home post card or on a Clip opened
 * this full page (was a bottom sheet until 2026-12-09). It previews the repost card from Ajay's mockup ("<you> reposted" over the
 * original post: creator, media, caption), lets you add an optional caption, then
 * Repost. If you already reposted it, the button is "Undo repost".
 *
 * The repost is kept on this phone ([RepostStore]) so [onChanged] updates the icon (pink) and
 * count at once, and is sent to the backend's toggle-repost API in [sendToServer].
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
        /** "City, Country" under the name, like the Home post header. */
        val creatorLocation: String? = null,
        val creatorVerified: Boolean = false,
    )

    fun isRepostedLocally(context: Context, kind: String, id: Int?): Boolean =
        id != null && RepostStore.isReposted(context, RepostStore.key(kind, id))

    /**
     * Repost / Undo repost (Ajay 2026-12-11, replaces the full Repost page): a confirm popup
     * (same dark card as Delete), then the repost is saved and [icon] (the tapped Repost icon)
     * plays the Instagram-style spin into the pink "arrows + check" icon. Undo is the same:
     * popup, then the reverse spin and the check goes away. [onChanged] runs right after the
     * confirm; when [icon] is given the caller should let the animation draw the new state.
     */
    fun show(
        context: Context,
        target: Target,
        icon: ImageView? = null,
        onChanged: (reposted: Boolean) -> Unit
    ) {
        val activity = context.findActivity() ?: return
        appContext = activity.applicationContext
        val key = RepostStore.key(target.kind, target.id)
        val reposted = target.alreadyReposted || RepostStore.isReposted(activity, key)
        val what = if (target.kind == KIND_CLIP) "Clip" else if (target.isThought) "Thought" else "Post"
        if (reposted) {
            com.app.hihlo.utils.DeleteConfirmDialog.show(
                activity,
                title = "Undo repost?",
                message = "This $what will be removed from your profile and from your followers' feeds.",
                yesText = "Undo",
                iconRes = R.drawable.ic_clip_repost
            ) {
                RepostStore.remove(activity, key)
                sendToServer(target, null)
                icon?.let { RepostAnimator.play(it, false) }
                onChanged(false)
            }
        } else {
            com.app.hihlo.utils.DeleteConfirmDialog.show(
                activity,
                title = "Repost this $what?",
                message = "It will show on your profile and in your followers' feeds.",
                yesText = "Repost",
                iconRes = R.drawable.ic_clip_repost
            ) {
                RepostStore.save(activity, key, "")
                sendToServer(target, "")
                icon?.let { RepostAnimator.play(it, true) }
                onChanged(true)
            }
        }
    }

    /**
     * The old full Repost PAGE (2026-12-09, caption + preview). Not opened any more since
     * Ajay's 2026-12-11 ask (popup + animation instead); kept for when a repost caption
     * comes back.
     */
    @Suppress("unused")
    private fun showFullPage(context: Context, target: Target, onChanged: (reposted: Boolean) -> Unit) {
        val activity = context.findActivity() ?: return
        appContext = activity.applicationContext
        val dm = activity.resources.displayMetrics
        fun dp(v: Float) = (v * dm.uiDensity).toInt()
        val pink = ContextCompat.getColor(activity, R.color.theme)
        val key = RepostStore.key(target.kind, target.id)
        val reposted = target.alreadyReposted || RepostStore.isReposted(activity, key)
        val me = Preferences.getCustomModelPreference<LoginResponse>(activity, LOGIN_DATA)?.payload
        // Ajay (2026-12-09): show the NAME, never the @username. On some accounts the login
        // `name` holds the username, so prefer fullName and skip anything that is the handle.
        val handle = me?.username?.trim()?.removePrefix("@").orEmpty()
        fun isRealName(v: String?) = !v.isNullOrBlank() && !v.trim().startsWith("@") &&
            !v.trim().equals(handle, ignoreCase = true)
        val myName = listOf(me?.fullName, me?.name).firstOrNull { isRealName(it) }?.trim()
            ?: me?.name?.trim()?.removePrefix("@")?.takeIf { it.isNotEmpty() } ?: handle
        val what = if (target.kind == KIND_CLIP) "Clip" else if (target.isThought) "Thought" else "Post"
        val semibold = try { androidx.core.content.res.ResourcesCompat.getFont(activity, R.font.app_font_semibold) } catch (e: Exception) { null }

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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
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

        // ---- You: the same header as a Home post (photo, name + tick, location pin + place),
        // then the caption box across the full width (Ajay, 2026-12-09).
        val myLocation = listOfNotNull(
            me?.city?.trim()?.takeIf { it.isNotEmpty() && it != "null" },
            me?.country?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
        ).joinToString(", ")
        body.addView(postHeaderRow(activity, myName, me?.profileImage, me?.isCreator == 1, myLocation))

        val captionInput = EditText(activity).apply {
            hint = "Write a caption..."
            setHintTextColor(Color.parseColor("#80FFFFFF"))
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            gravity = Gravity.TOP or Gravity.START
            minHeight = dp(140f)
            maxLines = 8
            isVerticalScrollBarEnabled = true
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            background = null
            // Room on the right for the emoji button.
            setPadding(dp(14f), dp(12f), dp(48f), dp(12f))
            filters = arrayOf(InputFilter.LengthFilter(MAX_CAPTION))
            setText(RepostStore.caption(activity, key))
            isEnabled = !reposted
        }
        val captionBox = FrameLayout(activity).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1C1C1E"))
                cornerRadius = dp(14f).toFloat()
                setStroke(dp(1f), Color.parseColor("#2C2C2E"))
            }
        }
        captionBox.addView(captionInput, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        // Emoji button inside the box (bottom-right): opens a row of emojis to add.
        val emojiButton = ImageView(activity).apply {
            setImageResource(R.drawable.ic_story_caption_emoji)
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            contentDescription = "Emoji"
            isEnabled = !reposted
            alpha = if (reposted) 0.4f else 1f
        }
        captionBox.addView(emojiButton, FrameLayout.LayoutParams(dp(40f), dp(40f), Gravity.BOTTOM or Gravity.END)
            .apply { setMargins(0, 0, dp(4f), dp(4f)) })
        body.addView(captionBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(12f) })

        // Emojis (Ajay, 2026-12-09): a plain part of the page, no card / popup look:
        // two rows of 8 right under the box. Picking one adds it and closes the emojis.
        val emojiRow = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        EMOJIS.toList().chunked(8).forEach { chunk ->
            val line = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            chunk.forEach { cp ->
                line.addView(TextView(activity).apply {
                    text = String(Character.toChars(cp))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
                    gravity = Gravity.CENTER
                    setOnClickListener {
                        val start = captionInput.selectionStart.coerceAtLeast(0)
                        captionInput.text?.insert(start, text)
                        emojiRow.visibility = View.GONE
                    }
                }, LinearLayout.LayoutParams(0, dp(46f), 1f))
            }
            emojiRow.addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        body.addView(emojiRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(8f) })
        emojiButton.setOnClickListener {
            emojiRow.visibility = if (emojiRow.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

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
        body.addView(counter, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(6f) })

        // ---- Preview card (mockup): "<me> reposted", then the original post.
        body.addView(TextView(activity).apply {
            text = "Preview"
            setTextColor(Color.parseColor("#99FFFFFF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(18f); bottomMargin = dp(8f) })
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1C1C1E")); cornerRadius = dp(14f).toFloat()
            }
            clipToOutline = true
        }
        // Reposter: the same header as a Home post, then "Reposted" with the repost icon
        // under it (Ajay, 2026-12-09; same font as before).
        card.addView(postHeaderRow(activity, myName, me?.profileImage, me?.isCreator == 1, myLocation).apply {
            setPadding(dp(14f), dp(12f), dp(14f), 0)
        })
        val repostedRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(8f), dp(14f), dp(4f))
        }
        repostedRow.addView(ImageView(activity).apply {
            setImageResource(R.drawable.ic_clip_repost)
            setColorFilter(Color.parseColor("#B3FFFFFF"))
        }, LinearLayout.LayoutParams(dp(16f), dp(16f)).apply { marginEnd = dp(6f) })
        repostedRow.addView(TextView(activity).apply {
            text = "Reposted"
            setTextColor(Color.parseColor("#B3FFFFFF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        })
        card.addView(repostedRow)
        // Your caption shows on the preview as you type.
        val previewCaption = TextView(activity).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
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

        // Original post: its creator's header, same as on Home.
        card.addView(View(activity).apply { setBackgroundColor(Color.parseColor("#2C2C2E")) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1f)).apply { topMargin = dp(8f) })
        card.addView(postHeaderRow(activity, target.creatorName.orEmpty(), target.creatorImage,
            target.creatorVerified, target.creatorLocation.orEmpty()).apply {
            setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
        })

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
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (target.isThought) 16f else 16f)
                maxLines = if (target.isThought) 3 else 2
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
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

    private val EMOJIS = intArrayOf(
        0x2764, 0x1F64C, 0x1F525, 0x1F44F, 0x1F622, 0x1F60D, 0x1F62E, 0x1F602,
        0x1F60A, 0x1F970, 0x1F64F, 0x1F44D, 0x1F4AF, 0x2728, 0x1F389, 0x1F60E
    )

    /**
     * Home post header (adapter_new_user_posts): 38dp photo in the story ring, name
     * (Manrope semibold, white) + blue tick, and under it the pin + "City, Country"
     * (Manrope bold, small). Location row is left out when there is no place.
     */
    private fun postHeaderRow(
        activity: Activity, name: String, image: String?, verified: Boolean, location: String
    ): LinearLayout {
        val dm = activity.resources.displayMetrics
        fun dp(v: Float) = (v * dm.uiDensity).toInt()
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val avatar = ShapeableImageView(activity).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundResource(R.drawable.gredient_circle)
            setPadding(dp(3f), dp(3f), dp(3f), dp(3f))
            shapeAppearanceModel = shapeAppearanceModel.toBuilder()
                .setAllCorners(CornerFamily.ROUNDED, dp(19f).toFloat()).build()
        }
        row.addView(avatar, LinearLayout.LayoutParams(dp(38f), dp(38f)))
        Glide.with(activity).load(image?.takeIf { it.isNotBlank() }?.let(::https))
            .placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder)
            .circleCrop()
            .into(avatar)

        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val nameRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val semibold = try { androidx.core.content.res.ResourcesCompat.getFont(activity, R.font.app_font_semibold) } catch (e: Exception) { null }
        val bold = try { androidx.core.content.res.ResourcesCompat.getFont(activity, R.font.app_font_bold) } catch (e: Exception) { null }
        nameRow.addView(TextView(activity).apply {
            text = name
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            typeface = semibold ?: Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0f))
        if (verified) {
            nameRow.addView(ImageView(activity).apply { setImageResource(R.drawable.ic_verified_badge) },
                LinearLayout.LayoutParams(dp(15f), dp(15f)).apply { marginStart = dp(5f) })
        }
        col.addView(nameRow)
        if (location.isNotBlank()) {
            val locRow = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            locRow.addView(ImageView(activity).apply {
                setImageResource(R.drawable.ic_location_pin)
                setColorFilter(Color.parseColor("#CCCCCC"))
            }, LinearLayout.LayoutParams(dp(11f), dp(11f)).apply { marginEnd = dp(3f) })
            locRow.addView(TextView(activity).apply {
                text = location
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = bold ?: Typeface.DEFAULT_BOLD
                maxLines = 1
            })
            col.addView(locRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(2f) })
        }
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(10f) })
        return row
    }

    private val repostScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
    )

    /**
     * Sends the repost / undo to the backend (Ajay 2026-12-14):
     *   POST toggle-repost, Bearer token, JSON {targetType: "REEL" | "POST", targetId}.
     * The phone copy ([RepostStore]) is already updated so the icon changes at once. If the
     * server answers with its own state (isReposted / is_reposted), the phone copy follows it;
     * if the call fails, the phone copy is put back and a short message says so.
     * [caption] is not sent: the API has no caption field.
     */
    @Suppress("UNUSED_PARAMETER")
    private fun sendToServer(target: Target, caption: String?) {
        val app = appContext ?: return
        val wanted = caption != null
        val key = RepostStore.key(target.kind, target.id)
        val type = if (target.kind == KIND_CLIP) "REEL" else "POST"
        val token = Preferences.getCustomModelPreference<LoginResponse>(app, LOGIN_DATA)
            ?.payload?.authToken?.takeIf { it.isNotBlank() }?.let { "Bearer $it" }
        if (token == null) {
            android.util.Log.e("RepostSheet", "toggle-repost skipped: no login token")
            return
        }
        repostScope.launch {
            val ok = try {
                val res = com.app.hihlo.network_call.repository.ApiRepository()
                    .toggleRepostApi(token, type, target.id)
                android.util.Log.d("RepostSheet", "toggle-repost $type ${target.id} wanted=$wanted -> " +
                    "status=${res.status} message=${res.message} payload=${res.payload}")
                if (res.isSuccess()) {
                    when (res.isReposted()) {
                        true -> if (!RepostStore.isReposted(app, key)) RepostStore.save(app, key, "")
                        false -> RepostStore.remove(app, key)
                        null -> Unit
                    }
                    true
                } else false
            } catch (e: retrofit2.HttpException) {
                val body = try { e.response()?.errorBody()?.string() } catch (ignored: Exception) { null }
                android.util.Log.e("RepostSheet", "toggle-repost HTTP ${e.code()}: $body")
                false
            } catch (e: Exception) {
                android.util.Log.e("RepostSheet", "toggle-repost failed", e)
                false
            }
            if (!ok) {
                // Put the phone copy back to what the server still has.
                if (wanted) RepostStore.remove(app, key) else RepostStore.save(app, key, "")
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    android.widget.Toast.makeText(app,
                        if (wanted) "Couldn't repost. Try again." else "Couldn't undo the repost. Try again.",
                        android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    /** Application context for the background call (set when the popup is shown). */
    private var appContext: Context? = null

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
