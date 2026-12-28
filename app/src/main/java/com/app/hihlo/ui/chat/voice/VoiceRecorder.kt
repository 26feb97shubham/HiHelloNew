package com.app.hihlo.ui.chat.voice

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID

/**
 * Records a voice message with pauses. An .m4a can only be played once it is closed, so every
 * pause closes a part, and the parts are joined to listen to it or to send it.
 */
class VoiceRecorder(private val context: Context) {

    private val dir = File(context.cacheDir, "voice")
    private val parts = mutableListOf<File>()
    private var recorder: MediaRecorder? = null
    private var partStartedAt = 0L
    private var finishedMs = 0L

    /** Loudness so far, one level for each [sample]. */
    val levels = mutableListOf<Int>()
    val isRecording get() = recorder != null
    val lengthMs get() = finishedMs + if (isRecording) SystemClock.elapsedRealtime() - partStartedAt else 0L

    /** Starts, or goes on after [pause]. False when the microphone can't be used. */
    fun record(): Boolean {
        if (isRecording) return true
        dir.mkdirs()
        val file = File(dir, "${UUID.randomUUID()}.m4a")
        val new = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        return try {
            new.setAudioSource(MediaRecorder.AudioSource.MIC)
            new.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            new.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            new.setAudioChannels(1)
            new.setAudioSamplingRate(44_100)
            new.setAudioEncodingBitRate(64_000)
            new.setOutputFile(file.absolutePath)
            new.prepare()
            new.start()
            recorder = new
            parts += file
            partStartedAt = SystemClock.elapsedRealtime()
            true
        } catch (e: Exception) {
            Log.e(TAG, "recording did not start", e)
            new.release()
            file.delete()
            false
        }
    }

    /** The loudness since the last call, for [times] levels: more than one when the phone was busy. */
    fun sample(times: Int = 1) {
        val amplitude = try { recorder?.maxAmplitude ?: return } catch (e: IllegalStateException) { 0 }
        repeat(times) { levels += Voice.level(amplitude) }
    }

    fun pause() {
        val old = recorder ?: return
        recorder = null
        try {
            old.stop()
            finishedMs += SystemClock.elapsedRealtime() - partStartedAt
        } catch (e: RuntimeException) {
            // Too short: nothing was written.
            Log.i(TAG, "empty part dropped", e)
            parts.removeAt(parts.lastIndex).delete()
        } finally {
            old.release()
        }
    }

    /** All that was recorded, as one file that stays when this recorder is cleared. Null when there is nothing. */
    suspend fun joined(): File? {
        val sources = parts.toList()
        if (sources.isEmpty()) return null
        return withContext(Dispatchers.IO) {
            val out = File(dir, "${UUID.randomUUID()}.m4a")
            try {
                if (sources.size == 1) sources[0].copyTo(out) else join(sources, out)
                out
            } catch (e: Exception) {
                Log.e(TAG, "parts not joined", e)
                out.delete()
                null
            }
        }
    }

    fun clear() {
        pause()
        parts.forEach { it.delete() }
        parts.clear()
        levels.clear()
        finishedMs = 0
    }

    private fun join(sources: List<File>, out: File) {
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            var track = -1
            var offsetUs = 0L
            val info = MediaCodec.BufferInfo()
            for (source in sources) {
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(source.absolutePath)
                    val format = extractor.getTrackFormat(0)
                    extractor.selectTrack(0)
                    if (track < 0) {
                        track = muxer.addTrack(format)
                        muxer.start()
                    }
                    val buffer = ByteBuffer.allocate(MAX_SAMPLE_BYTES)
                    val frameUs = AAC_FRAME * 1_000_000L / format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    var lastUs = offsetUs
                    while (true) {
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) break
                        lastUs = offsetUs + extractor.sampleTime.coerceAtLeast(0)
                        info.set(0, size, lastUs, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                        muxer.writeSampleData(track, buffer, info)
                        extractor.advance()
                    }
                    offsetUs = lastUs + frameUs
                } finally {
                    extractor.release()
                }
            }
            muxer.stop()
        } finally {
            muxer.release()
        }
    }

    private companion object {
        const val TAG = "VoiceRecorder"
        const val MAX_SAMPLE_BYTES = 64 * 1024
        /** Sound samples in one AAC frame. */
        const val AAC_FRAME = 1024
    }
}
