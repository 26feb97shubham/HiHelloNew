package com.app.hihlo.utils

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * Instagram-style chunked streaming for stories and reels.
 *
 * - Videos are never downloaded whole before playing. ExoPlayer reads them over HTTP
 *   as it plays (HLS segments, or byte ranges for MP4), and stops fetching once it
 *   holds [MAX_BUFFER_MS] of video ahead of the playhead.
 * - Every byte read is written to a shared on-disk cache in [CACHE_FRAGMENT_BYTES]
 *   chunks, so replaying or coming back to a story/reel does not hit the network again.
 * - [prefetch] downloads only the first [PREFETCH_BYTES] of the next items (one chunk),
 *   so swiping to them starts instantly without paying for the whole file.
 */
@OptIn(UnstableApi::class)
object MediaStreaming {

    private const val TAG = "MediaStreaming"

    /** Each cache file holds at most this many bytes, so a video is stored as chunks. */
    private const val CACHE_FRAGMENT_BYTES = 1L * 1024 * 1024

    /** How much of an upcoming video we fetch ahead of time (~2-4 s of a 720p clip). */
    const val PREFETCH_BYTES = 1L * 1024 * 1024

    // Buffer window: start after 1 s, keep 5-15 s ahead, never the whole file.
    private const val MIN_BUFFER_MS = 5_000
    private const val MAX_BUFFER_MS = 15_000
    private const val START_BUFFER_MS = 1_000
    private const val REBUFFER_MS = 2_000

    private const val MAX_PARALLEL_PREFETCH = 2

    @Volatile private var cacheFactory: CacheDataSource.Factory? = null
    private val executor: ExecutorService by lazy {
        Executors.newFixedThreadPool(MAX_PARALLEL_PREFETCH)
    }
    private val inFlight = HashMap<String, Future<*>>()
    private val done = HashSet<String>()

    /** Cache-backed data source; reads from disk when a chunk is cached, else from the network. */
    @Synchronized
    fun dataSourceFactory(context: Context): CacheDataSource.Factory {
        cacheFactory?.let { return it }
        val app = context.applicationContext
        val http = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)
        // DefaultDataSource keeps file:// and content:// working (own uploads, local previews).
        val upstream = DefaultDataSource.Factory(app, http)
        val cache = VideoCacheManager.getCache(app)
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstream)
            .setCacheWriteDataSinkFactory(
                CacheDataSink.Factory()
                    .setCache(cache)
                    .setFragmentSize(CACHE_FRAGMENT_BYTES)
            )
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .also { cacheFactory = it }
    }

    /** Handles both HLS (.m3u8) and progressive MP4 through the chunked cache. */
    fun mediaSourceFactory(context: Context): MediaSource.Factory =
        DefaultMediaSourceFactory(dataSourceFactory(context))

    /** Small rolling buffer so the player streams chunk by chunk instead of pulling the whole file. */
    fun chunkedLoadControl(): LoadControl =
        DefaultLoadControl.Builder()
            .setBufferDurationsMs(MIN_BUFFER_MS, MAX_BUFFER_MS, START_BUFFER_MS, REBUFFER_MS)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

    /**
     * Downloads the first chunk of [url] into the cache in the background.
     * HLS playlists and local files are skipped (HLS is already segmented, and local
     * files need no download).
     */
    fun prefetch(context: Context, url: String?, bytes: Long = PREFETCH_BYTES) {
        val clean = normalize(url) ?: return
        if (!clean.startsWith("http", ignoreCase = true)) return
        if (clean.contains(".m3u8", ignoreCase = true)) return
        val factory = dataSourceFactory(context)
        synchronized(inFlight) {
            if (clean in done || inFlight.containsKey(clean)) return
            inFlight[clean] = executor.submit {
                try {
                    val spec = DataSpec.Builder()
                        .setUri(Uri.parse(clean))
                        .setPosition(0)
                        .setLength(bytes)
                        .build()
                    CacheWriter(factory.createDataSource(), spec, null, null).cache()
                    synchronized(inFlight) { done.add(clean) }
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                } catch (e: Exception) {
                    Log.w(TAG, "prefetch failed for $clean: ${e.message}")
                } finally {
                    synchronized(inFlight) { inFlight.remove(clean) }
                }
            }
        }
    }

    /** Stops prefetches for anything not in [keep], so bandwidth goes to what the user sees. */
    fun cancelPrefetchesExcept(keep: Collection<String?>) {
        val keepSet = keep.mapNotNull { normalize(it) }.toSet()
        synchronized(inFlight) {
            inFlight.entries.filter { it.key !in keepSet }.forEach { it.value.cancel(true) }
        }
    }

    fun normalize(url: String?): String? {
        val u = url?.trim().orEmpty()
        if (u.isEmpty()) return null
        return when {
            u.startsWith("http://") || u.startsWith("https://") -> u
            u.startsWith("file://") || u.startsWith("content://") || u.startsWith("/") -> u
            else -> "https://$u"
        }
    }
}
