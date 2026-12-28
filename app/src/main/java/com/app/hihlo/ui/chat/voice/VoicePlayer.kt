package com.app.hihlo.ui.chat.voice

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.Log

/** Plays one voice at a time: a message, or the recording before it is sent. */
class VoicePlayer(private val onError: () -> Unit) {

    private var player: MediaPlayer? = null
    private var ready = false
    /** What is playing or was paused last. */
    private var current: String? = null
    var isPlaying = false
        private set

    /** How far each voice got, 0..1. */
    private val progress = HashMap<String, Float>()
    private val listeners = LinkedHashSet<() -> Unit>()
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            readProgress()
            changed()
            if (isPlaying) handler.postDelayed(this, TICK_MS)
        }
    }

    fun isPlaying(id: String) = isPlaying && current == id
    fun progress(id: String) = progress[id] ?: 0f

    fun addListener(listener: () -> Unit) { listeners += listener }
    fun removeListener(listener: () -> Unit) { listeners -= listener }
    private fun changed() = listeners.toList().forEach { it() }

    /** [source] is an address or a file. */
    fun toggle(id: String, source: String) {
        if (isPlaying(id)) pause() else play(id, source)
    }

    private fun play(id: String, source: String) {
        if (current == id && player != null) {
            isPlaying = true
            if (ready) start()
            changed()
            return
        }
        // The one that was playing keeps its place.
        pause()
        closePlayer()
        current = id
        isPlaying = true
        val new = MediaPlayer()
        player = new
        new.setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        )
        new.setOnPreparedListener {
            ready = true
            if (isPlaying) start()
        }
        new.setOnCompletionListener {
            isPlaying = false
            progress.remove(id)
            changed()
        }
        new.setOnErrorListener { _, what, extra ->
            Log.e(TAG, "playing failed: $what $extra")
            failed()
            true
        }
        try {
            new.setDataSource(source)
            new.prepareAsync()
        } catch (e: Exception) {
            Log.e(TAG, "playing failed", e)
            failed()
        }
        changed()
    }

    private fun start() {
        val player = player ?: return
        player.seekTo((progress(current.orEmpty()) * player.duration).toInt())
        player.start()
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    private fun failed() {
        closePlayer()
        changed()
        onError()
    }

    fun pause() {
        if (!isPlaying) return
        readProgress()
        isPlaying = false
        if (ready) player?.pause()
        changed()
    }

    private fun readProgress() {
        val player = player ?: return
        val id = current ?: return
        if (ready && isPlaying && player.duration > 0) {
            progress[id] = (player.currentPosition.toFloat() / player.duration).coerceIn(0f, 1f)
        }
    }

    /** To [fraction] of the voice, playing or not. */
    fun seek(id: String, fraction: Float) {
        // Just before the end, so that it can still finish by itself.
        progress[id] = fraction.coerceIn(0f, 0.99f)
        if (current == id && ready) player?.run { seekTo((progress(id) * duration).toInt()) }
        changed()
    }

    /** [id] starts at its beginning again; its sound may have changed. */
    fun forget(id: String) {
        progress.remove(id)
        if (current == id) closePlayer()
        changed()
    }

    private fun closePlayer() {
        handler.removeCallbacks(tick)
        player?.release()
        player = null
        ready = false
        isPlaying = false
        current = null
    }

    fun release() {
        closePlayer()
        listeners.clear()
    }

    private companion object {
        const val TAG = "VoicePlayer"
        const val TICK_MS = 40L
    }
}
