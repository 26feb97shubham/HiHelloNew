package com.app.hihlo.upload

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.Matrix
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbMatrix
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Everything needed to turn the picked video into the final edited video
 * without the editing screen: the editors capture it when Upload is tapped,
 * then [VideoExporter] renders it in the background with Media3 Transformer.
 *
 * Geometry is in output pixels with y pointing down, like a Canvas:
 * the video is first placed in the [outWidth] x [outHeight] frame using
 * [layout] (a [Presentation] LAYOUT_* constant), then rotated by
 * [rotationDegrees] (clockwise), scaled by [scale] and moved by
 * ([translateX], [translateY]), all around the frame centre.
 */
data class VideoExportSpec(
    val sourceUri: Uri,
    val outWidth: Int,
    val outHeight: Int,
    val layout: Int,
    val scale: Float = 1f,
    val rotationDegrees: Float = 0f,
    val translateX: Float = 0f,
    val translateY: Float = 0f,
    /** Colour filter of the editor, or null. Only the RGB 3x3 part is used. */
    val colorMatrix: ColorMatrix? = null,
    /** Text / sticker layer, exactly [outWidth] x [outHeight], or null. */
    val overlayBitmap: Bitmap? = null,
    /** Trim range; [clipEndMs] <= 0 means "to the end". */
    val clipStartMs: Long = 0L,
    val clipEndMs: Long = 0L,
    /** Music that replaces the video's own sound, as a local file or a URL. */
    val musicFile: File? = null,
    val musicUrl: String? = null,
    /** "Mute volume" in the editor: the upload has no sound. */
    val muteAudio: Boolean = false,
)

object VideoExporter {

    private const val TAG = "VideoExporter"
    private const val PROGRESS_POLL_MS = 250L

    /**
     * Video bitrate of every export, like Instagram's stories and reels
     * (~3.5 Mbps). 1:00 is about 27 MB and 2:30 about 66 MB. Phone cameras
     * record at 15-50 Mbps, and a file that big was refused by the server
     * (HTTP 413: "This file is too large...").
     */
    const val TARGET_VIDEO_BITRATE = 3_500_000

    /** Above this the picked video is re-encoded even with no edits. */
    private const val MAX_UPLOAD_BITRATE = 4_500_000

    /** True when the picked video is so heavy that it must be compressed before upload. */
    fun needsCompression(context: Context, uri: Uri): Boolean {
        val bitrate = sourceBitrate(context, uri)
        // Unknown bitrate: compress to be safe.
        return bitrate <= 0 || bitrate > MAX_UPLOAD_BITRATE
    }

    /** Total bitrate (bits/s) from the file's metadata, or 0 if unknown. */
    private fun sourceBitrate(context: Context, uri: Uri): Int {
        val retriever = android.media.MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toIntOrNull() ?: 0
        } catch (e: Exception) {
            0
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Renders [spec] to a new MP4 in the cache folder and returns it.
     * [onProgress] gets 0-100 on the main thread. Throws on failure.
     */
    suspend fun export(
        context: Context,
        spec: VideoExportSpec,
        onProgress: (Int) -> Unit
    ): File {
        val appContext = context.applicationContext

        val music: File? = spec.musicFile?.takeIf { it.exists() && it.length() > 0 }
            ?: spec.musicUrl?.takeIf { it.isNotBlank() }?.let { url ->
                withContext(Dispatchers.IO) { downloadMusic(appContext, url) }
            }

        val output = File(appContext.cacheDir, "HiHlo_Export_${System.currentTimeMillis()}.mp4")

        // Never above the target, and never above the source (no point making
        // a light video heavier).
        val srcBitrate = withContext(Dispatchers.IO) { sourceBitrate(appContext, spec.sourceUri) }
        val videoBitrate = if (srcBitrate in 500_000 until TARGET_VIDEO_BITRATE) srcBitrate
        else TARGET_VIDEO_BITRATE

        // Transformer must be created and used on a thread with a Looper.
        return withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val handler = Handler(Looper.getMainLooper())
                var transformer: Transformer? = null
                val progressHolder = ProgressHolder()

                val poll = object : Runnable {
                    override fun run() {
                        val t = transformer ?: return
                        if (t.getProgress(progressHolder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                            onProgress(progressHolder.progress.coerceIn(0, 100))
                        }
                        handler.postDelayed(this, PROGRESS_POLL_MS)
                    }
                }

                try {
                    val encoderFactory = DefaultEncoderFactory.Builder(appContext)
                        .setRequestedVideoEncoderSettings(
                            VideoEncoderSettings.Builder()
                                .setBitrate(videoBitrate)
                                .build()
                        )
                        .build()
                    val built = Transformer.Builder(appContext)
                        .setEncoderFactory(encoderFactory)
                        .addListener(object : Transformer.Listener {
                            override fun onCompleted(
                                composition: Composition,
                                exportResult: ExportResult
                            ) {
                                handler.removeCallbacks(poll)
                                onProgress(100)
                                if (cont.isActive) cont.resume(output)
                            }

                            override fun onError(
                                composition: Composition,
                                exportResult: ExportResult,
                                exportException: ExportException
                            ) {
                                handler.removeCallbacks(poll)
                                Log.e(TAG, "Export failed", exportException)
                                output.delete()
                                if (cont.isActive) cont.resumeWithException(exportException)
                            }
                        })
                        .build()
                    transformer = built

                    val videoItem = buildVideoItem(spec, removeAudio = music != null || spec.muteAudio)
                    if (music != null) {
                        val durationMs = if (spec.clipEndMs > spec.clipStartMs) {
                            spec.clipEndMs - spec.clipStartMs
                        } else {
                            videoDurationMs(appContext, spec.sourceUri) - spec.clipStartMs
                        }
                        val audioMediaItem = MediaItem.Builder()
                            .setUri(Uri.fromFile(music))
                            .setClippingConfiguration(
                                MediaItem.ClippingConfiguration.Builder()
                                    .setEndPositionMs(durationMs.coerceAtLeast(1000L))
                                    .build()
                            )
                            .build()
                        val audioItem = EditedMediaItem.Builder(audioMediaItem)
                            .setRemoveVideo(true)
                            .build()
                        val composition = Composition.Builder(
                            EditedMediaItemSequence.Builder(videoItem).build(),
                            EditedMediaItemSequence.Builder(audioItem).build()
                        ).build()
                        built.start(composition, output.absolutePath)
                    } else {
                        built.start(videoItem, output.absolutePath)
                    }
                    handler.post(poll)
                } catch (e: Exception) {
                    handler.removeCallbacks(poll)
                    Log.e(TAG, "Export could not start", e)
                    if (cont.isActive) cont.resumeWithException(e)
                }

                cont.invokeOnCancellation {
                    handler.post {
                        handler.removeCallbacks(poll)
                        transformer?.cancel()
                        output.delete()
                    }
                }
            }
        }
    }

    private fun buildVideoItem(spec: VideoExportSpec, removeAudio: Boolean): EditedMediaItem {
        val mediaItemBuilder = MediaItem.Builder().setUri(spec.sourceUri)
        if (spec.clipStartMs > 0L || spec.clipEndMs > 0L) {
            val clip = MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(spec.clipStartMs.coerceAtLeast(0L))
            if (spec.clipEndMs > spec.clipStartMs) {
                clip.setEndPositionMs(spec.clipEndMs)
            }
            mediaItemBuilder.setClippingConfiguration(clip.build())
        }

        val effects = ArrayList<Effect>()

        spec.colorMatrix?.let { cm ->
            val rgb = toRgbMatrix(cm)
            effects.add(object : RgbMatrix {
                override fun getMatrix(presentationTimeUs: Long, useHdr: Boolean): FloatArray = rgb
            })
        }

        val outW = evenAtLeast2(spec.outWidth)
        val outH = evenAtLeast2(spec.outHeight)
        effects.add(Presentation.createForWidthAndHeight(outW, outH, spec.layout))

        val hasTransform = spec.scale != 1f || spec.rotationDegrees != 0f ||
                spec.translateX != 0f || spec.translateY != 0f
        if (hasTransform) {
            val ndcMatrix = buildNdcMatrix(
                outW.toFloat(), outH.toFloat(),
                spec.scale, spec.rotationDegrees, spec.translateX, spec.translateY
            )
            effects.add(object : MatrixTransformation {
                override fun getMatrix(presentationTimeUs: Long): Matrix = ndcMatrix
            })
        }

        spec.overlayBitmap?.let { bmp ->
            // A bitmap the size of the output frame covers it exactly.
            val overlay: TextureOverlay = BitmapOverlay.createStaticBitmapOverlay(bmp)
            effects.add(OverlayEffect(ImmutableList.of(overlay)))
        }

        return EditedMediaItem.Builder(mediaItemBuilder.build())
            .setRemoveAudio(removeAudio)
            .setEffects(Effects(emptyList(), effects))
            .build()
    }

    /**
     * Pixel-space transform (y down, origin at frame centre) expressed in
     * Media3's normalised device coordinates (-1..1, y up).
     */
    private fun buildNdcMatrix(
        width: Float,
        height: Float,
        scale: Float,
        rotationDegrees: Float,
        translateX: Float,
        translateY: Float
    ): Matrix = Matrix().apply {
        setScale(width / 2f, -height / 2f)  // NDC -> centred pixels
        postRotate(rotationDegrees)
        postScale(scale, scale)
        postTranslate(translateX, translateY)
        postScale(2f / width, -2f / height) // centred pixels -> NDC
    }

    /** Android's 4x5 row-major colour matrix -> Media3's 4x4 column-major RGB matrix. */
    private fun toRgbMatrix(cm: ColorMatrix): FloatArray {
        val a = cm.array
        val out = FloatArray(16)
        for (row in 0 until 4) {
            for (col in 0 until 4) {
                out[col * 4 + row] = a[row * 5 + col]
            }
        }
        return out
    }

    private fun evenAtLeast2(v: Int): Int = ((v / 2) * 2).coerceAtLeast(2)

    private fun videoDurationMs(context: Context, uri: Uri): Long {
        val retriever = android.media.MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 15000L
        } catch (e: Exception) {
            15000L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun downloadMusic(context: Context, url: String): File? {
        return try {
            val response = OkHttpClient().newCall(Request.Builder().url(url).build()).execute()
            response.use { r ->
                if (!r.isSuccessful) return null
                val file = File(context.cacheDir, "temp_custom_audio_${System.currentTimeMillis()}.mp3")
                r.body?.byteStream()?.use { input ->
                    FileOutputStream(file).use { output -> input.copyTo(output) }
                }
                file.takeIf { it.length() > 0 }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Music download failed", e)
            null
        }
    }
}
