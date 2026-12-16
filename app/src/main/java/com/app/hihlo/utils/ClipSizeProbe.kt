package com.app.hihlo.utils

import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.Handler
import android.os.Looper
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Finds a clip's real picture size BEFORE it is played, on the phone only (Ajay 2026-12-16:
 * "exact solution mobile end par hi"). Used for the clips around the one on screen, so by the
 * time a clip comes up its size is usually known and its cover is drawn in the video's own box.
 *  - HLS (.m3u8, Bunny Stream): the playlist text lists RESOLUTION=WxH for each quality; all
 *    qualities have the same shape, so the first one is enough (a few hundred bytes).
 *  - Plain files (.mp4 etc.): MediaMetadataRetriever reads width/height/rotation from the
 *    file header.
 * Results go to ClipSizeCache; [onFound] runs on the main thread.
 */
object ClipSizeProbe {
    private val pool = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    private val running = HashSet<String>()
    private val failed = HashSet<String>()
    private val RES = Regex("RESOLUTION=(\\d+)x(\\d+)")

    fun probe(ctx: Context, url: String?, onFound: ((String) -> Unit)? = null) {
        if (url.isNullOrBlank() || !url.startsWith("http")) return
        val app = ctx.applicationContext
        if (ClipSizeCache.get(app, url) != null) return
        synchronized(running) {
            if (url in running || url in failed) return
            running.add(url)
        }
        pool.execute {
            val size = try {
                if (url.contains(".m3u8", ignoreCase = true)) fromPlaylist(url) else fromFile(url)
            } catch (e: Exception) {
                null
            }
            synchronized(running) {
                running.remove(url)
                if (size == null) failed.add(url)
            }
            if (size != null) {
                main.post {
                    ClipSizeCache.put(app, url, size.first, size.second)
                    ClipSizeLog.d("probe $url -> ${size.first}x${size.second}")
                    onFound?.invoke(url)
                }
            }
        }
    }

    /** Probes every video clip of [reels] (sizes are tiny reads). */
    fun probeReels(ctx: Context, reels: List<com.app.hihlo.model.reel.response.Reel>, onFound: ((String) -> Unit)? = null) {
        for (r in reels) {
            if (r.assetType == "I") continue
            probe(ctx, r.playback_url?.takeIf { it.isNotBlank() } ?: r.assetUrl, onFound)
        }
    }

    /**
     * Called once when the app opens (Home): fetches the first Clips page in the background
     * and reads every clip's size, so even the first clip opened on the Clips tab already has
     * its size known. Only the sizes are read, no video is downloaded.
     */
    fun warmUp(ctx: Context, token: String?) {
        if (token.isNullOrBlank() || warmed) return
        warmed = true
        val app = ctx.applicationContext
        Thread {
            try {
                val res = kotlinx.coroutines.runBlocking {
                    com.app.hihlo.network_call.RetrofitBuilder.apiService.getReels(
                        token = "Bearer $token", page = "1", limit = "10"
                    )
                }
                val list = res.payload.reels ?: return@Thread
                main.post { probeReels(app, list) }
            } catch (e: Exception) {
                ClipSizeLog.d("warmUp failed ${e.message}")
            }
        }.start()
    }

    @Volatile private var warmed = false

    private fun fromPlaylist(url: String): Pair<Float, Float>? {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 6000
        c.readTimeout = 6000
        return try {
            val text = c.inputStream.bufferedReader().use { it.readText() }
            val m = RES.find(text) ?: return null
            val w = m.groupValues[1].toFloat()
            val h = m.groupValues[2].toFloat()
            if (w > 0f && h > 0f) w to h else null
        } finally {
            c.disconnect()
        }
    }

    private fun fromFile(url: String): Pair<Float, Float>? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(url, HashMap())
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toFloatOrNull() ?: return null
            val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toFloatOrNull() ?: return null
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (w <= 0f || h <= 0f) null
            else if (rot == 90 || rot == 270) h to w else w to h
        } finally {
            try { r.release() } catch (_: Exception) {}
        }
    }
}
