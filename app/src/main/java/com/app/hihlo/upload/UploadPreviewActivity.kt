package com.app.hihlo.upload

import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.app.hihlo.R
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.bumptech.glide.Glide
import java.io.File

/**
 * Instagram's "Adding to story • 37%" screen: opened by tapping your own
 * avatar while a story, post or video uploads. Shows the media being
 * uploaded in the 9:16 story card with live progress, and closes by itself
 * a moment after the upload finishes.
 */
class UploadPreviewActivity : AppCompatActivity() {

    private lateinit var placeholderRing: View
    private lateinit var previewImage: AppCompatImageView
    private lateinit var previewPlayer: PlayerView
    private lateinit var spinner: ProgressBar
    private lateinit var ivDone: AppCompatImageView
    private lateinit var tvStatus: TextView

    private var player: ExoPlayer? = null
    private var shownPreview: BackgroundUploadManager.Preview? = null
    private var lastType: String = "status"
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        setContentView(R.layout.activity_upload_preview)

        placeholderRing = findViewById(R.id.placeholderRing)
        previewImage = findViewById(R.id.previewImage)
        previewPlayer = findViewById(R.id.previewPlayer)
        spinner = findViewById(R.id.spinner)
        ivDone = findViewById(R.id.ivDone)
        tvStatus = findViewById(R.id.tvStatus)
        findViewById<View>(R.id.previewFrame).clipToOutline = true
        findViewById<View>(R.id.ivClose).setOnClickListener { finish() }

        val spacer = findViewById<View>(R.id.statusSpacer)
        val statusRow = findViewById<View>(R.id.statusRow)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root)) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            spacer.layoutParams = spacer.layoutParams.apply { height = bars.top }
            statusRow.setPadding(statusRow.paddingLeft, 0, statusRow.paddingRight, bars.bottom)
            statusRow.layoutParams = statusRow.layoutParams.apply {
                height = bars.bottom + (56 * resources.displayMetrics.density).toInt()
            }
            insets
        }

        val payload = Preferences.getCustomModelPreference<LoginResponse>(this, LOGIN_DATA)?.payload
        findViewById<TextView>(R.id.tvName).text =
            payload?.username ?: payload?.userName ?: payload?.name ?: ""
        Glide.with(this)
            .load(payload?.profileImage)
            .placeholder(R.drawable.profile_placeholder)
            .error(R.drawable.profile_placeholder)
            .into(findViewById(R.id.ivAvatar))

        BackgroundUploadManager.state.observe(this) { state ->
            when (state) {
                is BackgroundUploadManager.State.Active -> showActive(state)
                else -> showFinished()
            }
        }
    }

    private fun showActive(state: BackgroundUploadManager.State.Active) {
        lastType = state.uploadType
        spinner.isVisible = true
        ivDone.isVisible = false
        val action = when {
            state.phase == BackgroundUploadManager.Phase.CONVERTING -> "Preparing video"
            state.uploadType == "status" -> "Adding to story"
            state.uploadType == "reel" -> "Sharing video"
            else -> "Sharing post"
        }
        val waiting = if (state.queued > 0) " · ${state.queued} more waiting" else ""
        tvStatus.text = "$action • ${state.percent}%$waiting"
        showPreview(state.preview)
    }

    private fun showFinished() {
        spinner.isVisible = false
        ivDone.isVisible = true
        tvStatus.text = when (lastType) {
            "status" -> "Added to your story"
            "reel" -> "Video shared"
            else -> "Post shared"
        }
        handler.postDelayed({ if (!isFinishing) finish() }, 1200)
    }

    private fun showPreview(preview: BackgroundUploadManager.Preview?) {
        if (preview == shownPreview) return
        shownPreview = preview
        releasePlayer()
        if (preview == null || !File(preview.path).exists()) {
            placeholderRing.isVisible = true
            previewImage.isVisible = false
            previewPlayer.isVisible = false
            return
        }
        placeholderRing.isVisible = false
        if (preview.isVideo) {
            previewImage.isVisible = false
            previewPlayer.isVisible = true
            player = ExoPlayer.Builder(this).build().also { p ->
                p.repeatMode = Player.REPEAT_MODE_ONE
                p.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(preview.path))))
                p.prepare()
                p.playWhenReady = true
                previewPlayer.player = p
            }
        } else {
            previewPlayer.isVisible = false
            previewImage.isVisible = true
            Glide.with(this).load(File(preview.path)).into(previewImage)
        }
    }

    private fun releasePlayer() {
        previewPlayer.player = null
        player?.release()
        player = null
    }

    override fun onPause() {
        super.onPause()
        player?.pause()
    }

    override fun onResume() {
        super.onResume()
        player?.play()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        releasePlayer()
        super.onDestroy()
    }
}
