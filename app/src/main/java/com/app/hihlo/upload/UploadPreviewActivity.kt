package com.app.hihlo.upload

import com.app.hihlo.utils.uiDensity
import com.app.hihlo.utils.UiScale
import android.content.Intent
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.app.hihlo.R
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.bumptech.glide.Glide
import java.util.Locale

/**
 * Uploading screen (per Ajay's design): opened by tapping your own avatar while
 * a clip, post or story uploads. Header (DP, name, time, X), a big gradient ring
 * with "Uploading Clip/Post/Story", the % pill and a status line, a Clip / Post /
 * Story selector showing the current kind, and a step checklist (selected,
 * preparing, uploading, processing, finalizing). Closes a moment after it finishes.
 */
class UploadPreviewActivity : AppCompatActivity() {

    companion object {
        /** Opened from the upload notification, maybe with no app screen under it. */
        const val EXTRA_FROM_NOTIFICATION = "from_notification"

        /** The user already has stories: tap / swipe goes on to them (Instagram). */
        const val EXTRA_HAS_OLD_STORIES = "has_old_stories"

        private const val STEP_COUNT = 5
    }

    private lateinit var ring: GradientRingProgressView
    private lateinit var tvTitle: TextView
    private lateinit var tvPercent: TextView
    private lateinit var tvWhen: TextView
    private lateinit var tvStatus: TextView
    private lateinit var stepsList: android.widget.LinearLayout
    private var isVideoUpload = true

    private var lastType: String = "status"
    private var finished = false
    private val handler = Handler(Looper.getMainLooper())

    private val clockTick = object : Runnable {
        override fun run() {
            val started = BackgroundUploadManager.jobStartedAt
            if (started > 0L && !finished) {
                val secs = ((SystemClock.elapsedRealtime() - started) / 1000L).coerceAtLeast(0L)
                tvWhen.text = if (secs < 60) "${secs}s" else "${secs / 60}m"
            }
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.parseColor("#0B0D1A")
        setContentView(R.layout.activity_upload_preview)

        ring = findViewById(R.id.bigRing)
        tvTitle = findViewById(R.id.tvTitle)
        tvPercent = findViewById(R.id.tvPercent)
        tvWhen = findViewById(R.id.tvWhen)
        tvStatus = findViewById(R.id.tvStatus)
        stepsList = findViewById(R.id.stepsList)
        findViewById<View>(R.id.ivClose).setOnClickListener { finish() }
        setupStoryGestures()

        ring.setStrokeWidthDp(7f)
        ring.setTrackColor(Color.parseColor("#594F7A"))
        ring.showHead = true
        ring.onFrame = { value -> tvPercent.text = formatPercent(value) }

        // Purple → magenta text, like the design.
        tvPercent.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            val tv = v as TextView
            if (tv.width > 0) {
                tv.paint.shader = LinearGradient(
                    0f, 0f, tv.width.toFloat(), 0f,
                    intArrayOf(Color.parseColor("#B04DFF"), Color.parseColor("#F013B8")),
                    null, Shader.TileMode.CLAMP
                )
                tv.invalidate()
            }
        }

        val spacer = findViewById<View>(R.id.statusSpacer)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root)) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            spacer.layoutParams = spacer.layoutParams.apply { height = bars.top }
            insets
        }

        val payload = Preferences.getCustomModelPreference<LoginResponse>(this, LOGIN_DATA)?.payload
        // Display name next to the profile picture, like the story viewer header. The
        // home story list has the fresh name from the server; the saved login data can
        // be stale or hold only the username. Username is the last resort.
        val ownStoryName = com.app.hihlo.utils.RTVariable.statusListGlobal
            .firstOrNull { it.user_id == payload?.userId }
            ?.userDetail?.name
        findViewById<TextView>(R.id.tvName).text = listOf(
            ownStoryName, payload?.name, payload?.fullName,
            payload?.username, payload?.userName
        ).firstOrNull { !it.isNullOrBlank() && !it.trim().startsWith("@") }
            ?: (payload?.username ?: payload?.userName ?: "")
        Glide.with(this)
            .load(payload?.profileImage)
            .placeholder(R.drawable.profile_placeholder)
            .error(R.drawable.profile_placeholder)
            .into(findViewById(R.id.ivAvatar))

        // Start from where the upload already is, without animating from 0.
        BackgroundUploadManager.currentState?.let {
            ring.setProgress(it.percent, animate = false)
        }

        BackgroundUploadManager.state.observe(this) { state ->
            when (state) {
                is BackgroundUploadManager.State.Active -> showActive(state)
                else -> showFinished()
            }
        }
        handler.post(clockTick)

        // Opened from the notification after the upload already ended.
        if (BackgroundUploadManager.currentState == null && savedInstanceState == null) {
            showFinished()
        }
    }

    override fun finish() {
        // From the notification with the app closed: land on the app, not the launcher.
        if (isTaskRoot && intent.getBooleanExtra(EXTRA_FROM_NOTIFICATION, false)) {
            packageManager.getLaunchIntentForPackage(packageName)?.let {
                it.flags = Intent.FLAG_ACTIVITY_NEW_TASK
                startActivity(it)
            }
        }
        super.finish()
    }

    /**
     * Like Instagram's story viewer: the uploading story comes first; a tap
     * on the right side or a swipe left goes on to the stories you already
     * have. Swipe down closes.
     */
    private fun setupStoryGestures() {
        val detector = android.view.GestureDetector(this, object : android.view.GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: android.view.MotionEvent): Boolean = true

            override fun onSingleTapUp(e: android.view.MotionEvent): Boolean {
                val w = findViewById<View>(R.id.root).width
                if (w > 0 && e.x > w / 3f) openOldStories()
                return true
            }

            override fun onFling(
                e1: android.view.MotionEvent?,
                e2: android.view.MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                val dx = e2.x - (e1?.x ?: e2.x)
                val dy = e2.y - (e1?.y ?: e2.y)
                if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                    if (dx < -60 * resources.displayMetrics.uiDensity) openOldStories()
                } else if (dy > 80 * resources.displayMetrics.uiDensity) {
                    finish()
                }
                return true
            }
        })
        findViewById<View>(R.id.root).setOnTouchListener { v, event ->
            val handled = detector.onTouchEvent(event)
            if (event.action == android.view.MotionEvent.ACTION_UP) v.performClick()
            handled
        }
    }

    private var openedOldStories = false

    private fun openOldStories() {
        if (openedOldStories) return
        val stories = com.app.hihlo.utils.RTVariable.statusListGlobal
        val mine = stories.firstOrNull()
        if (!intent.getBooleanExtra(EXTRA_HAS_OLD_STORIES, false) || mine == null || !mine.isStoriesUploaded) {
            return
        }
        openedOldStories = true
        startActivity(
            Intent(this, com.app.hihlo.ui.HomeNew.activity.PlayStatusActivity::class.java)
                .putExtra("play_position", 0)
                .putExtra("story_list", com.google.gson.Gson().toJson(stories))
                .putExtra("is_play_single", false)
                .putExtra("user_id", "")
        )
        overridePendingTransition(0, 0)
        // The upload keeps going; tapping the avatar again shows this screen.
        handler.removeCallbacksAndMessages(null)
        super.finish()
    }

    private fun formatPercent(value: Float): String =
        String.format(Locale.US, "%.1f%%", value.coerceIn(0f, 100f))

    /** "reel" -> Clip, "post" -> Post, "status" -> Story, "thought" -> Thought. */
    private fun typeLabel(type: String): String = when (type) {
        "reel" -> "Clip"
        "status" -> "Story"
        BackgroundUploadManager.TYPE_THOUGHT -> "Thought"
        else -> "Post"
    }

    private val isThought get() = lastType == BackgroundUploadManager.TYPE_THOUGHT

    private fun showActive(state: BackgroundUploadManager.State.Active) {
        finished = false
        lastType = state.uploadType
        val converting = state.phase == BackgroundUploadManager.Phase.CONVERTING
        isVideoUpload = converting || state.preview?.isVideo ?: (state.uploadType == "reel")
        ring.glowing = false
        tvTitle.text = "Uploading ${typeLabel(state.uploadType)}"
        ring.setProgress(state.percent)
        highlightType(state.uploadType)
        // Steps: 0 selected, 1 preparing, 2 uploading, 3 processing, 4 finalizing.
        val active = when {
            converting -> 1
            state.percent >= 99 -> 3
            else -> 2
        }
        renderSteps(active, state.percent)
    }

    private fun showFinished() {
        if (finished) return
        finished = true
        ring.setProgress(100)
        ring.glowing = true
        tvTitle.text = when (lastType) {
            "status" -> "Added to Story"
            "reel" -> "Clip Shared"
            BackgroundUploadManager.TYPE_THOUGHT -> "Thought Shared"
            else -> "Post Shared"
        }
        highlightType(lastType)
        renderSteps(4, null)
        handler.postDelayed({ if (!isFinishing) renderSteps(STEP_COUNT, null) }, 500)
        handler.postDelayed({ if (!isFinishing) finish() }, 1300)
    }

    private fun stepLabels(): List<String> {
        if (isThought) {
            return listOf(
                "Thought written",
                "Preparing thought…",
                "Uploading to server",
                "Processing",
                "Finalizing…"
            )
        }
        val media = if (isVideoUpload) "video" else "photo"
        return listOf(
            if (isVideoUpload) "Video selected" else "Photo selected",
            "Preparing $media…",
            "Uploading to server",
            "Processing & optimization",
            "Finalizing…"
        )
    }

    /** Clip / Post / Story / Thought: the current kind gets the pink outline, icon and label. */
    private fun highlightType(type: String) {
        val pink = Color.parseColor("#F013B8")
        listOf(
            Triple(R.id.segClip, R.id.ivSegClip, R.id.tvSegClip) to "reel",
            Triple(R.id.segPost, R.id.ivSegPost, R.id.tvSegPost) to "post",
            Triple(R.id.segStory, R.id.ivSegStory, R.id.tvSegStory) to "status",
            Triple(R.id.segThought, R.id.ivSegThought, R.id.tvSegThought) to BackgroundUploadManager.TYPE_THOUGHT,
        ).forEach { (ids, segType) ->
            val selected = segType == type ||
                (segType == "post" && type !in setOf("reel", "status", BackgroundUploadManager.TYPE_THOUGHT))
            findViewById<View>(ids.first).setBackgroundResource(
                if (selected) R.drawable.bg_upload_type_selected else 0
            )
            findViewById<android.widget.ImageView>(ids.second).imageTintList =
                android.content.res.ColorStateList.valueOf(if (selected) pink else Color.WHITE)
            findViewById<TextView>(ids.third).setTextColor(if (selected) pink else Color.WHITE)
        }
    }

    /**
     * Steps before [active] are done (green), [active] is highlighted with its %
     * (preparing / uploading only), later ones are pending.
     */
    private fun renderSteps(active: Int, percent: Int?) {
        val labels = stepLabels()
        val d = resources.displayMetrics.uiDensity
        fun dp(v: Int) = (v * d).toInt()
        val font = androidx.core.content.res.ResourcesCompat.getFont(this, R.font.manrope_medium)
        stepsList.removeAllViews()
        labels.forEachIndexed { i, label ->
            val done = i < active
            val isActive = i == active
            val row = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(9), dp(14), dp(9))
                if (isActive) setBackgroundResource(R.drawable.bg_upload_step_active)
            }
            row.addView(android.widget.ImageView(this).apply {
                setImageResource(
                    when {
                        done -> R.drawable.ic_upload_step_done
                        isActive -> R.drawable.ic_upload_step_active
                        else -> R.drawable.ic_upload_step_pending
                    }
                )
            }, android.widget.LinearLayout.LayoutParams(dp(22), dp(22)))
            row.addView(TextView(this).apply {
                text = label
                textSize = 15f * UiScale.factor()
                typeface = font
                setTextColor(if (done || isActive) Color.WHITE else Color.parseColor("#D9D9E3"))
                maxLines = 1
            }, android.widget.LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(16)
            })
            when {
                done -> row.addView(android.widget.ImageView(this).apply {
                    setImageResource(R.drawable.ic_upload_tick)
                }, android.widget.LinearLayout.LayoutParams(dp(20), dp(20)))
                isActive && percent != null && i in 1..2 -> row.addView(TextView(this).apply {
                    text = formatPercent(percent.toFloat())
                    textSize = 15f * UiScale.factor()
                    typeface = font
                    setTextColor(Color.parseColor("#F013B8"))
                })
            }
            stepsList.addView(row, android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = if (i == 0) 0 else dp(2) })
        }
        // The current step is already highlighted in the list below, so the ring
        // doesn't repeat it (tvStatus stays hidden).
        tvStatus.visibility = View.GONE
        tvStatus.text = when {
            active >= labels.size -> "Done"
            active == 2 -> "Uploading to server…"
            active == 3 -> "Processing & optimization…"
            else -> labels[active]
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
