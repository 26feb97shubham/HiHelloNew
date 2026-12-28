package com.app.hihlo.ui.HomeNew

import com.app.hihlo.utils.uiDensity
import com.app.hihlo.utils.UiScale
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import com.app.hihlo.R
import com.app.hihlo.imageVideoConverter.StoryCaptionEditor.NEW_LINE_LETTERS
import com.app.hihlo.network_call.repository.ApiRepository
import com.app.hihlo.upload.BackgroundUploadManager
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.bumptech.glide.Glide

/**
 * "Thought" composer from Ajay's Thought Flow design (a Twitter-like text post):
 *  - full screen, slides up; close, "New Thought", a done check at the top right and an
 *    Upload button at the bottom (both grey until there is text; both post)
 *  - avatar, name and an audience chip: Everyone / Followers / Following
 *  - big full-width text box, "What's on your mind?", in a NestedScrollView so long
 *    text scrolls smoothly
 *  - counter "n/2000" with a ring; over 2000 turns red and Post is disabled
 *
 * Post sends add-post with only assetType "T" and the text as the caption (what the
 * backend asked for, 2026-12-09), as a background upload like posts and clips.
 * The audience chip is not sent yet.
 */
object ThoughtComposer {

    const val MAX_LENGTH = 2000
    const val ASSET_TYPE_THOUGHT = "T"

    /**
     * A Thought in the feed: asset type "T" (also "THOUGHT" / "TEXT", any case), or a post
     * that has a caption but no media at all (the backend may send T posts without the
     * type). Before, only an exact "T" counted, and any other shape drew an empty media box.
     */
    fun isThought(post: com.app.hihlo.model.home.response.Post): Boolean {
        val type = post.asset_type?.trim()?.uppercase().orEmpty()
        if (type == ASSET_TYPE_THOUGHT || type == "THOUGHT" || type == "TEXT") return true
        if (type == "I" || type == "V" || type == "H") return false
        val noMedia = post.media.orEmpty().all { it.original_url.isNullOrBlank() } &&
            post.asset_url.isNullOrBlank() && post.playback_url.isNullOrBlank()
        return noMedia && !post.caption.isNullOrBlank()
    }

    private data class Audience(val key: String, val title: String, val subtitle: String, val icon: Int)

    private val AUDIENCES = listOf(
        Audience("everyone", "Everyone", "Anyone on Hihlo can see", R.drawable.ic_audience_everyone),
        Audience("followers", "Followers", "Only people who follow you", R.drawable.ic_profile_followers),
        Audience("following", "Following", "Only people you follow", R.drawable.ic_following_check)
    )

    fun show(activity: Activity, onPosted: () -> Unit): Dialog {
        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_thought_composer, null)
        val dialog = Dialog(activity, R.style.FullWidthDialog2).apply { setContentView(view) }
        dialog.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawableResource(android.R.color.black)
            addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
            statusBarColor = Color.BLACK
            navigationBarColor = Color.BLACK
            setDimAmount(0f)
            setWindowAnimations(R.style.ThoughtComposerAnimation)
            setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                    // VISIBLE, not ALWAYS_VISIBLE: shown once on open; after the user hides it,
                    // it must not pop back up by itself.
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
            )
        }
        var onImeChange: (() -> Unit)? = null
        var lastIme = -1
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            // Upload stays fixed at the bottom (Ajay 2026-12-11): the keyboard covers it
            // instead of pushing it up. Only the text scroll gets room for the keyboard.
            v.setPadding(0, bars.top, 0, bars.bottom)
            v.findViewById<View>(R.id.thoughtScroll)?.let { sc ->
                val upload = v.findViewById<View>(R.id.btnThoughtUpload)
                // The "Turn off commenting" row sits on Upload and is covered with it.
                val row = v.findViewById<View>(R.id.rowCommentsOff)
                fun h(x: View?) = (x?.height ?: 0) + (x?.let {
                    (it.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin } ?: 0)
                val under = h(upload) + h(row)
                sc.setPadding(0, 0, 0, maxOf(0, ime.bottom - bars.bottom - under))
                (sc as? ViewGroup)?.clipToPadding = false
            }
            if (ime.bottom != lastIme) { lastIme = ime.bottom; onImeChange?.invoke() }
            insets
        }

        val dm = activity.resources.displayMetrics
        fun dp(v: Float) = (TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, dm) * UiScale.factor()).toInt()

        val et = view.findViewById<EditText>(R.id.etThought)
        val btnDone = view.findViewById<ImageView>(R.id.btnThoughtDone)
        val btnUpload = view.findViewById<View>(R.id.btnThoughtUpload)
        val tvCount = view.findViewById<TextView>(R.id.tvThoughtCount)
        val ring = CounterRing(activity)
        view.findViewById<FrameLayout>(R.id.thoughtRingHolder).addView(ring, FrameLayout.LayoutParams(-1, -1))
        val chip = view.findViewById<View>(R.id.btnThoughtAudience)
        val chipIcon = view.findViewById<ImageView>(R.id.ivThoughtAudience)
        val chipText = view.findViewById<TextView>(R.id.tvThoughtAudience)
        val menu = view.findViewById<LinearLayout>(R.id.thoughtAudienceMenu)
        // "Turn off commenting" switch (Ajay 2026-12-15), sent with the Thought.
        com.app.hihlo.utils.CommentsOff.bindCaptionRow(view.findViewById(R.id.rowCommentsOff))

        // Who is posting
        val me = Preferences.getCustomModelPreference<LoginResponse>(activity, LOGIN_DATA)?.payload
        view.findViewById<TextView>(R.id.tvThoughtName).text =
            // Name, not username (Ajay 2026-12-11).
            me?.fullName?.takeIf { it.isNotBlank() } ?: me?.name?.takeIf { it.isNotBlank() }
                ?: me?.username ?: me?.userName ?: ""
        Glide.with(activity).load(me?.profileImage)
            .placeholder(R.drawable.profile_placeholder).error(R.drawable.profile_placeholder)
            .circleCrop().into(view.findViewById(R.id.ivThoughtAvatar))

        // Audience
        var audience = AUDIENCES[0]
        fun showAudience() {
            chipIcon.setImageResource(audience.icon)
            chipText.text = "${audience.title} ▾"
        }
        fun buildMenu() {
            menu.removeAllViews()
            AUDIENCES.forEach { a ->
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(8f), dp(9f), dp(8f), dp(9f))
                    if (a == audience) setBackgroundResource(R.drawable.bg_thought_audience_selected)
                    setOnClickListener {
                        audience = a
                        showAudience()
                        menu.isVisible = false
                        et.requestFocus()
                    }
                }
                row.addView(ImageView(activity).apply {
                    setImageResource(a.icon)
                    setBackgroundResource(R.drawable.bg_thought_audience_tile)
                    setPadding(dp(7f), dp(7f), dp(7f), dp(7f))
                }, LinearLayout.LayoutParams(dp(36f), dp(36f)))
                val texts = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
                texts.addView(TextView(activity).apply {
                    text = a.title
                    setTextColor(Color.WHITE)
                    textSize = 15.5f
                    typeface = activity.resources.getFont(R.font.app_font_bold)
                })
                texts.addView(TextView(activity).apply {
                    text = a.subtitle
                    setTextColor(0xFFA1A1AA.toInt())
                    textSize = 14f
                    typeface = activity.resources.getFont(R.font.app_font_regular)
                })
                row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(10f) })
                row.addView(TextView(activity).apply {
                    text = "✓"
                    setTextColor(0xFFFF3D85.toInt())
                    textSize = 15.5f
                    typeface = activity.resources.getFont(R.font.app_font_bold)
                    visibility = if (a == audience) View.VISIBLE else View.INVISIBLE
                })
                menu.addView(row)
            }
        }
        showAudience()
        chip.setOnClickListener {
            if (menu.isVisible) {
                menu.isVisible = false
            } else {
                buildMenu()
                menu.isVisible = true
            }
        }
        view.findViewById<View>(R.id.thoughtRoot).setOnClickListener { menu.isVisible = false }

        // Counter + Post state
        fun update() {
            val text = et.text?.toString().orEmpty()
            val n = letters(text)
            // Upload is on whenever there is text; over 2000 a popup explains (Ajay 2026-12-11).
            val ok = text.isNotBlank()
            tvCount.text = "$n/$MAX_LENGTH"
            tvCount.setTextColor(if (n > MAX_LENGTH) 0xFFFF4D4D.toInt() else 0xFF8B8B94.toInt())
            ring.progress = (n.toFloat() / MAX_LENGTH).coerceIn(0f, 1f)
            ring.over = n > MAX_LENGTH
            btnDone.setBackgroundResource(if (ok) R.drawable.bg_story_caption_done else R.drawable.bg_thought_done_off)
            btnDone.imageTintList = android.content.res.ColorStateList.valueOf(
                if (ok) Color.WHITE else 0xFF6B6B74.toInt()
            )
            btnUpload.isEnabled = ok
            btnUpload.alpha = if (ok) 1f else 0.45f
        }
        // Cursor always in view (Ajay 2026-12-11): after a paste or while typing, the
        // NestedScrollView scrolls by itself to the cursor line, so the user never has to
        // scroll down by hand before pasting / typing again. Also on tap / focus and when
        // the keyboard opens (the scroll gets smaller then).
        val scroll = view.findViewById<androidx.core.widget.NestedScrollView>(R.id.thoughtScroll)
        fun keepCursorInView() {
            et.post {
                val layout = et.layout ?: return@post
                val sel = et.selectionEnd.coerceAtLeast(0)
                val line = layout.getLineForOffset(sel)
                val top = et.top + et.paddingTop + layout.getLineTop(line)
                val bottom = et.top + et.paddingTop + layout.getLineBottom(line) + dp(12f)
                val visTop = scroll.scrollY
                val visBottom = scroll.scrollY + scroll.height - scroll.paddingBottom
                when {
                    bottom > visBottom -> scroll.smoothScrollTo(0, bottom - (scroll.height - scroll.paddingBottom))
                    top < visTop -> scroll.smoothScrollTo(0, top)
                }
            }
        }
        et.setOnFocusChangeListener { _, has -> if (has) keepCursorInView() }
        onImeChange = { if (et.hasFocus()) keepCursorInView() }
        scroll.addOnLayoutChangeListener { _, _, _, _, b, _, _, _, ob -> if (b != ob && et.hasFocus()) keepCursorInView() }
        et.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                menu.isVisible = false
            }
            override fun afterTextChanged(s: Editable?) {
                update()
                keepCursorInView()
            }
        })
        update()

        fun hideKeyboard() {
            (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .hideSoftInputFromWindow(et.windowToken, 0)
        }

        view.findViewById<View>(R.id.btnThoughtClose).setOnClickListener {
            hideKeyboard()
            dialog.dismiss()
        }

        // Scrolling the text must not open the keyboard (Ajay 2026-12-11). An EditText
        // shows the keyboard on every ACTION_UP that reaches it, and a drag that starts on
        // the text can end with an UP there. So once the finger has moved past the touch
        // slop, the UP is turned into a CANCEL: a drag only scrolls, a tap still opens it.
        val slop = android.view.ViewConfiguration.get(activity).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var dragged = false
        et.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; dragged = false
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    if (Math.abs(e.rawY - downY) > slop || Math.abs(e.rawX - downX) > slop) dragged = true
                }
                android.view.MotionEvent.ACTION_UP -> if (dragged) {
                    val cancel = android.view.MotionEvent.obtain(e)
                    cancel.action = android.view.MotionEvent.ACTION_CANCEL
                    v.onTouchEvent(cancel)
                    cancel.recycle()
                    return@setOnTouchListener true
                }
            }
            false
        }

        // The cursor line stays in view by itself: the EditText asks the NestedScrollView
        // (thoughtScroll) for its rectangle as it grows.
        val post = View.OnClickListener {
            val text = et.text?.toString()?.trim().orEmpty()
            if (text.isEmpty()) return@OnClickListener
            if (letters(text) > MAX_LENGTH) {
                hideKeyboard()
                showOverLimit(activity)
                return@OnClickListener
            }
            val token = "Bearer " + (me?.authToken ?: "")
            hideKeyboard()
            // Same as posts / clips / stories: the composer closes at once and the
            // upload runs in BackgroundUploadManager, so Home shows the progress on
            // the profile pic (blurred DP, %, ring, "Uploading...") and the
            // "Upload Done" card, then reloads the feed with the new Thought.
            BackgroundUploadManager.start(activity, BackgroundUploadManager.TYPE_THOUGHT) { onProgress ->
                onProgress(30)
                val res = postThought(token, text)
                if (res.status == 1) {
                    BackgroundUploadManager.Outcome(true, null)
                } else {
                    BackgroundUploadManager.Outcome(false, (res.message as String?)?.takeIf { it.isNotBlank() } ?: "Couldn't post your Thought")
                }
            }
            dialog.dismiss()
            onPosted()
        }
        // Tick only closes the keyboard; Upload is the one button that posts (Ajay 2026-12-11).
        btnDone.setOnClickListener {
            hideKeyboard()
            et.clearFocus()
        }
        btnUpload.setOnClickListener(post)

        dialog.show()
        et.requestFocus()
        return dialog
    }

    /** How much of [MAX_LENGTH] a Thought takes: a new line [NEW_LINE_LETTERS], all else one. */
    private fun letters(text: String): Int =
        text.codePointCount(0, text.length) + text.count { it == '\n' } * (NEW_LINE_LETTERS - 1)

    /** Popup when the Thought is longer than [MAX_LENGTH]. */
    private fun showOverLimit(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        android.app.AlertDialog.Builder(activity)
            .setTitle("Word limit exceeded")
            .setMessage("Word limit $MAX_LENGTH se jyada hai. Apna Thought $MAX_LENGTH tak chhota karke upload karein. Ek Enter $NEW_LINE_LETTERS letter leta hai.")
            .setPositiveButton("OK", null)
            .show()
    }

    /** The only place that talks to the backend for Thoughts. */
    private suspend fun postThought(token: String, text: String) =
        ApiRepository().addThoughtApi(token, text)


    /** Small ring that fills pink as the text grows (red once over the limit). */
    private class CounterRing(context: Context) : View(context) {
        var progress = 0f
            set(value) { field = value; invalidate() }
        var over = false
            set(value) { field = value; invalidate() }

        private val stroke = 3f * context.resources.displayMetrics.uiDensity
        private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = stroke; color = 0xFF2C2C33.toInt()
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND
        }
        private val box = RectF()

        override fun onDraw(canvas: Canvas) {
            val half = stroke / 2f
            box.set(half, half, width - half, height - half)
            canvas.drawOval(box, track)
            fill.color = if (over) 0xFFFF4D4D.toInt() else 0xFFFF3D85.toInt()
            if (progress > 0f) canvas.drawArc(box, -90f, 360f * progress, false, fill)
        }
    }
}
