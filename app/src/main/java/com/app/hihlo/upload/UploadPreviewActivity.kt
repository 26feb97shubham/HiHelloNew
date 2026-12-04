package com.app.hihlo.upload

import android.content.Intent
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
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
 * Instagram-style "Adding to Story" screen (per the design screenshot):
 * opened by tapping your own avatar while a story, post or video uploads.
 * Dark full-screen page with the story header, a big gradient ring with a
 * glowing head, "Adding to Story" and the percentage (one decimal) in a
 * gradient pill. Closes by itself a moment after the upload finishes.
 */
class UploadPreviewActivity : AppCompatActivity() {

    companion object {
        /** Opened from the upload notification, maybe with no app screen under it. */
        const val EXTRA_FROM_NOTIFICATION = "from_notification"

        /** The user already has stories: tap / swipe goes on to them (Instagram). */
        const val EXTRA_HAS_OLD_STORIES = "has_old_stories"
    }

    private lateinit var ring: GradientRingProgressView
    private lateinit var tvTitle: TextView
    private lateinit var tvPercent: TextView
    private lateinit var tvWhen: TextView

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
        findViewById<TextView>(R.id.tvName).text =
            // Display name next to the profile picture; username only if there is no name.
            payload?.name?.takeIf { it.isNotBlank() }
                ?: payload?.username ?: payload?.userName ?: ""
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
                    if (dx < -60 * resources.displayMetrics.density) openOldStories()
                } else if (dy > 80 * resources.displayMetrics.density) {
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

    private fun showActive(state: BackgroundUploadManager.State.Active) {
        finished = false
        lastType = state.uploadType
        ring.glowing = false
        tvTitle.text = when {
            state.phase == BackgroundUploadManager.Phase.CONVERTING -> "Preparing Video"
            state.uploadType == "status" -> "Adding to Story"
            state.uploadType == "reel" -> "Sharing Video"
            else -> "Sharing Post"
        }
        ring.setProgress(state.percent)
    }

    private fun showFinished() {
        if (finished) return
        finished = true
        ring.setProgress(100)
        ring.glowing = true
        tvTitle.text = when (lastType) {
            "status" -> "Added to Story"
            "reel" -> "Video Shared"
            else -> "Post Shared"
        }
        handler.postDelayed({ if (!isFinishing) finish() }, 1300)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
