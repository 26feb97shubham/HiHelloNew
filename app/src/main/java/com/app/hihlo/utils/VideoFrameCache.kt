package com.app.hihlo.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.LruCache
import android.widget.ImageView
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.Executors

/**
 * Thumbnail for a remote video when the server sends no thumbnail image.
 *
 * Glide can't do this: its video-frame decoder only works on local files, so
 * `Glide.load(httpUrl).frame(..)` always fails for an online video (that is why the
 * profile video tiles stayed empty). Here a frame is read with MediaMetadataRetriever:
 *  - MP4 / MOV etc.: straight from the URL (it only reads the bytes it needs).
 *  - HLS (.m3u8): the playlist is read, the lowest quality stream is picked and its first
 *    segment (a few hundred KB) is downloaded, then the frame is read from that file.
 * Frames are kept in memory and on disk (cacheDir/video_frames), so each video is only
 * read once.
 */
object VideoFrameCache {

    private const val TAG = "VideoFrameCache"
    private const val MAX_SEGMENT_BYTES = 6L * 1024 * 1024

    private val memory = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 1024 / 16).toInt()
    ) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }
    private val executor = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())

    /** Which video each ImageView is waiting for (recycled views must not get an old frame). */
    private val pending = Collections.synchronizedMap(WeakHashMap<ImageView, String>())

    /** Shows the first usable frame of [videoUrls] (tried in order) in [target]. */
    fun load(target: ImageView, videoUrls: List<String>, maxSidePx: Int) {
        val urls = videoUrls.map { it.trim() }.filter { it.startsWith("http") }.distinct()
        if (urls.isEmpty()) return
        val key = urls.first()
        pending[target] = key
        memory.get(key)?.let { target.setImageBitmap(it); return }
        val appContext = target.context.applicationContext
        executor.execute {
            val bmp = urls.firstNotNullOfOrNull { frameFor(appContext, it, maxSidePx) }
            if (bmp != null) {
                memory.put(key, bmp)
                main.post { if (pending[target] == key) target.setImageBitmap(bmp) }
            }
        }
    }

    /** Forget what [target] was waiting for (call when the view is rebound to something else). */
    fun cancel(target: ImageView) {
        pending.remove(target)
    }

    // ---------------------------------------------------------------------
    // Duration ("0:42" on profile tiles). The API sends no duration, so it is read
    // from the video: MP4 from its header, HLS by adding up the #EXTINF lengths of a
    // stream playlist (a few KB, no video download). Kept in memory and in prefs.
    // ---------------------------------------------------------------------

    private val durations = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val pendingText = Collections.synchronizedMap(WeakHashMap<android.widget.TextView, String>())

    /** Shows the length of [videoUrls] (first that works) in [target]; hidden until known. */
    fun loadDuration(target: android.widget.TextView, videoUrls: List<String>) {
        val urls = videoUrls.map { it.trim() }.filter { it.startsWith("http") }.distinct()
        if (urls.isEmpty()) {
            pendingText.remove(target)
            target.visibility = android.view.View.GONE
            return
        }
        val key = urls.first()
        pendingText[target] = key
        val appContext = target.context.applicationContext
        val prefs = appContext.getSharedPreferences("video_durations", Context.MODE_PRIVATE)
        val known = durations[key] ?: prefs.getLong(md5(key), -1L).takeIf { it > 0 }
        if (known != null) {
            durations[key] = known
            showDuration(target, known)
            return
        }
        target.visibility = android.view.View.GONE
        executor.execute {
            val ms = urls.firstNotNullOfOrNull { u ->
                try { durationFor(u)?.takeIf { it > 0 } } catch (e: Throwable) {
                    Log.w(TAG, "no duration for $u: ${e.message}"); null
                }
            } ?: return@execute
            durations[key] = ms
            prefs.edit().putLong(md5(key), ms).apply()
            main.post { if (pendingText[target] == key) showDuration(target, ms) }
        }
    }

    fun cancelDuration(target: android.widget.TextView) {
        pendingText.remove(target)
    }

    /** "0:42", "12:05" or "1:02:05". */
    fun formatDuration(ms: Long): String {
        val total = (ms + 500) / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val sec = total % 60
        return if (h > 0) String.format(java.util.Locale.getDefault(), "%d:%02d:%02d", h, m, sec)
        else String.format(java.util.Locale.getDefault(), "%d:%02d", m, sec)
    }

    private fun showDuration(target: android.widget.TextView, ms: Long) {
        target.text = formatDuration(ms)
        target.visibility = android.view.View.VISIBLE
    }

    private fun durationFor(url: String): Long? {
        if (url.substringBefore("?").endsWith(".m3u8", ignoreCase = true)) return hlsDuration(url, 0)
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(url, HashMap())
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } finally {
            try { mmr.release() } catch (_: Exception) {}
        }
    }

    /** Sum of the segment lengths of an HLS stream (follows a master playlist to its first stream). */
    private fun hlsDuration(playlistUrl: String, depth: Int): Long? {
        if (depth > 2) return null
        val text = fetchText(playlistUrl) ?: return null
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.any { it.startsWith("#EXT-X-STREAM-INF") }) {
            val i = lines.indexOfFirst { it.startsWith("#EXT-X-STREAM-INF") }
            val variant = lines.getOrNull(i + 1)?.takeIf { !it.startsWith("#") } ?: return null
            return hlsDuration(URL(URL(playlistUrl), variant).toString(), depth + 1)
        }
        var seconds = 0.0
        lines.filter { it.startsWith("#EXTINF:") }.forEach { line ->
            seconds += line.removePrefix("#EXTINF:").substringBefore(",").trim().toDoubleOrNull() ?: 0.0
        }
        return if (seconds > 0) (seconds * 1000).toLong() else null
    }

    private fun frameFor(context: Context, url: String, maxSidePx: Int): Bitmap? {
        memory.get(url)?.let { return it }
        val disk = File(File(context.cacheDir, "video_frames").apply { mkdirs() }, md5(url) + ".jpg")
        if (disk.exists() && disk.length() > 0) {
            BitmapFactory.decodeFile(disk.path)?.let { return it }
        }
        val bmp = try {
            if (url.substringBefore("?").endsWith(".m3u8", ignoreCase = true)) frameFromHls(context, url, maxSidePx)
            else frameFromUrl(url, maxSidePx)
        } catch (e: Throwable) {
            Log.w(TAG, "no frame for $url: ${e.message}")
            null
        } ?: return null
        try {
            FileOutputStream(disk).use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        } catch (_: Exception) {
        }
        return bmp
    }

    private fun frameFromUrl(url: String, maxSidePx: Int): Bitmap? {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(url, HashMap())
            grab(mmr, maxSidePx)
        } finally {
            try { mmr.release() } catch (_: Exception) {}
        }
    }

    private fun frameFromHls(context: Context, playlistUrl: String, maxSidePx: Int): Bitmap? {
        val segmentUrl = firstSegment(playlistUrl, depth = 0) ?: return null
        val tmp = File.createTempFile("seg", ".ts", context.cacheDir)
        try {
            download(segmentUrl, tmp)
            val mmr = MediaMetadataRetriever()
            return try {
                mmr.setDataSource(tmp.path)
                grab(mmr, maxSidePx)
            } finally {
                try { mmr.release() } catch (_: Exception) {}
            }
        } finally {
            tmp.delete()
        }
    }

    private fun grab(mmr: MediaMetadataRetriever, maxSidePx: Int): Bitmap? {
        val opt = MediaMetadataRetriever.OPTION_CLOSEST_SYNC
        return mmr.getScaledFrameAtTime(1_000_000, opt, maxSidePx, maxSidePx)
            ?: mmr.getScaledFrameAtTime(0, opt, maxSidePx, maxSidePx)
            ?: mmr.frameAtTime
    }

    /** First media segment of an HLS playlist (follows a master playlist to its lowest stream). */
    private fun firstSegment(playlistUrl: String, depth: Int): String? {
        if (depth > 2) return null
        val text = fetchText(playlistUrl) ?: return null
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.any { it.startsWith("#EXT-X-STREAM-INF") }) {
            // Master playlist: pick the lowest bandwidth stream (smallest segment).
            var best: Pair<Long, String>? = null
            lines.forEachIndexed { i, line ->
                if (line.startsWith("#EXT-X-STREAM-INF")) {
                    val bw = Regex("BANDWIDTH=(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: Long.MAX_VALUE
                    val uri = lines.getOrNull(i + 1)?.takeIf { !it.startsWith("#") } ?: return@forEachIndexed
                    if (best == null || bw < best!!.first) best = bw to uri
                }
            }
            val variant = best?.second ?: return null
            return firstSegment(URL(URL(playlistUrl), variant).toString(), depth + 1)
        }
        val seg = lines.firstOrNull { !it.startsWith("#") } ?: return null
        return URL(URL(playlistUrl), seg).toString()
    }

    private fun fetchText(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 8000
            c.readTimeout = 8000
            if (c.responseCode !in 200..299) null else c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun download(url: String, into: File) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000
            c.readTimeout = 10000
            c.inputStream.use { input ->
                FileOutputStream(into).use { out ->
                    val buf = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        total += n
                        if (total >= MAX_SEGMENT_BYTES) break
                    }
                }
            }
        } finally {
            c.disconnect()
        }
    }

    private fun md5(s: String): String =
        MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
