package com.app.hihlo.ui.chat.voice

import android.graphics.Color
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.core.view.isVisible
import com.app.hihlo.R
import com.app.hihlo.databinding.LayoutVoiceRecorderBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

/**
 * The recording panel, like WhatsApp in the app's own colours (Ajay 2026-12-28): time and moving
 * bars, Pause / Resume, listening to it while paused, delete and send.
 */
class VoiceRecorderPanel(
    private val panel: LayoutVoiceRecorderBinding,
    private val scope: CoroutineScope,
    private val player: VoicePlayer,
    private val listener: Listener,
) {
    interface Listener {
        /** The panel opened or closed. */
        fun onRecording(open: Boolean)
        fun onNoMicrophone()
        fun onTooShort()
        /** [file] is the receiver's to delete. */
        fun onSend(file: File, lengthMs: Long, waveform: String)
    }

    private val recorder = VoiceRecorder(panel.root.context.applicationContext)
    private var sampling: Job? = null
    private var sending = false
    /** What the play button plays; made on the first tap after a pause. */
    private var preview: File? = null
    private var previewJob: Job? = null
    private val showPlayback = ::showPreview

    val isOpen get() = panel.root.isVisible

    init {
        panel.recLiveWave.style(big = true, played = BAR, rest = BAR, dotColor = PURPLE)
        panel.recReviewWave.style(big = true, played = Color.WHITE, rest = BAR_WAITING, dotColor = PURPLE)
        panel.recReviewWave.onSeek = { player.seek(PREVIEW, it) }
        panel.recDelete.setOnClickListener {
            close()
            it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
        panel.recToggle.setOnClickListener {
            if (recorder.isRecording) pause() else record()
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
        panel.recPlay.setOnClickListener { playPreview() }
        panel.recSend.setOnClickListener { send() }
        player.addListener(showPlayback)
    }

    fun open() {
        if (isOpen) return
        recorder.clear()
        if (!record()) return
        panel.root.isVisible = true
        panel.root.keepScreenOn = true
        listener.onRecording(true)
    }

    private fun record(): Boolean {
        if (sending) return false
        dropPreview()
        // It would be heard in the recording.
        player.pause()
        if (!recorder.record()) {
            listener.onNoMicrophone()
            return false
        }
        showState()
        sampling = scope.launch {
            // By the clock, not by counting waits: each wait is a little late and the bars would fall behind.
            val start = SystemClock.elapsedRealtime()
            var taken = 0
            while (recorder.isRecording) {
                delay(start + (taken + 1) * SAMPLE_MS - SystemClock.elapsedRealtime())
                val due = ((SystemClock.elapsedRealtime() - start) / SAMPLE_MS).toInt() - taken
                if (due <= 0) continue
                recorder.sample(due)
                taken += due
                showLive()
            }
        }
        return true
    }

    /** Also when the person leaves the app: the recording waits, like in WhatsApp. */
    fun pause() {
        if (!recorder.isRecording) return
        sampling?.cancel()
        recorder.pause()
        showState()
    }

    /** Throws the recording away. */
    fun close() {
        if (!isOpen) return
        sampling?.cancel()
        dropPreview()
        recorder.clear()
        panel.root.isVisible = false
        panel.root.keepScreenOn = false
        listener.onRecording(false)
    }

    /** The chat is closed. */
    fun release() {
        sampling?.cancel()
        previewJob?.cancel()
        player.removeListener(showPlayback)
        recorder.clear()
        preview?.delete()
    }

    private fun send() {
        if (sending) return
        pause()
        player.pause()
        if (recorder.lengthMs < SHORTEST_MS) {
            close()
            listener.onTooShort()
            return
        }
        sending = true
        scope.launch {
            val file = recorder.joined()
            val length = recorder.lengthMs
            val waveform = Voice.encode(recorder.levels)
            sending = false
            close()
            if (file == null) listener.onNoMicrophone() else listener.onSend(file, length, waveform)
        }
    }

    private fun playPreview() {
        preview?.let {
            player.toggle(PREVIEW, it.path)
            return
        }
        if (previewJob?.isActive == true) return
        previewJob = scope.launch {
            preview = recorder.joined() ?: return@launch
            preview?.let { player.toggle(PREVIEW, it.path) }
        }
    }

    private fun dropPreview() {
        previewJob?.cancel()
        player.forget(PREVIEW)
        preview?.delete()
        preview = null
    }

    private fun showLive() {
        val time = Voice.length(recorder.lengthMs)
        // The same text again would lay out the panel ten times a second.
        if (panel.recTime.text.toString() != time) panel.recTime.text = time
        panel.recLiveWave.showLive(recorder.levels)
    }

    private fun showPreview() {
        if (!isOpen || recorder.isRecording) return
        val playing = player.isPlaying(PREVIEW)
        val progress = player.progress(PREVIEW)
        panel.recPlay.setImageResource(if (playing) R.drawable.ic_voice_pause else R.drawable.ic_voice_play)
        panel.recPlay.contentDescription = if (playing) "Pause" else "Play"
        panel.recReviewWave.show(recorder.levels, progress)
        panel.recLength.text = Voice.length(if (progress > 0f) (recorder.lengthMs * progress).toLong() else recorder.lengthMs)
    }

    private fun showState() {
        val recording = recorder.isRecording
        panel.recLive.isVisible = recording
        panel.recReview.isVisible = !recording
        panel.recToggle.setBackgroundResource(if (recording) R.drawable.bg_rec_pause else R.drawable.bg_rec_resume)
        panel.recToggleIcon.setImageResource(if (recording) R.drawable.ic_rec_pause else R.drawable.ic_rec_mic)
        panel.recToggleText.text = if (recording) "Pause" else "Resume"
        val color = if (recording) Color.WHITE else RESUME
        panel.recToggleIcon.setColorFilter(color)
        panel.recToggleText.setTextColor(color)
        if (recording) {
            panel.recLiveWave.startLive(recorder.levels, SAMPLE_MS)
            showLive()
        } else {
            panel.recReviewWave.show(recorder.levels, 0f)
            panel.recLength.text = Voice.length(recorder.lengthMs)
        }
    }

    private companion object {
        const val PREVIEW = "recording"
        const val SAMPLE_MS = 100L
        const val SHORTEST_MS = 1000L
        val BAR = Color.parseColor("#9A95C0")
        val BAR_WAITING = Color.parseColor("#57527C")
        /** Of the mic and send buttons. */
        val PURPLE = Color.parseColor("#7A69E0")
        val RESUME = Color.parseColor("#D6D0FF")
    }
}
