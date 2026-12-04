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

    /** Size of each HTTP byte-range request ("Range: bytes=x-y"). */
    private const val HTTP_CHUNK_BYTES = 1L * 1024 * 1024

    /** Start reels/stories on a low rendition (fast first frame, matches the HLS prefetch). */
    private const val INITIAL_BITRATE_ESTIMATE = 1_000_000L

    /** How many HLS segments of an upcoming reel to prefetch (~2 x 2-6 s). */
    private const val HLS_PREFETCH_SEGMENTS = 2

    /** How much of an upcoming video we fetch ahead of time (~2-4 s of a 720p clip). */
    const val PREFETCH_BYTES = 1L * 1024 * 1024

    // Same window as the Home feed player: start after 0.5 s of video, keep 3-10 s
    // ahead, never the whole file. Starts fast and keeps scrolling light.
    private const val MIN_BUFFER_MS = 3_000
    private const val MAX_BUFFER_MS = 10_000
    private const val START_BUFFER_MS = 500
    private const val REBUFFER_MS = 1_000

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
        // Network reads go out as 1 MB byte-range requests (see ChunkedDataSource), and
        // DefaultDataSource keeps file:// and content:// working (own uploads, local previews).
        val upstream = DefaultDataSource.Factory(app, ChunkedDataSource.Factory(http, HTTP_CHUNK_BYTES))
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

    /** Bandwidth meter that starts low so playback begins on a small rendition, like Instagram. */
    fun bandwidthMeter(context: Context): androidx.media3.exoplayer.upstream.DefaultBandwidthMeter =
        androidx.media3.exoplayer.upstream.DefaultBandwidthMeter.Builder(context.applicationContext)
            .setInitialBitrateEstimate(INITIAL_BITRATE_ESTIMATE)
            .build()

    /**
     * Downloads only the beginning of [url] into the cache in the background:
     *  - MP4: the first [bytes] (one chunk);
     *  - HLS (.m3u8): the playlists plus the first [HLS_PREFETCH_SEGMENTS] segments of the
     *    lowest-bitrate rendition, which is what the player starts on.
     * Local files are skipped.
     */
    fun prefetch(context: Context, url: String?, bytes: Long = PREFETCH_BYTES) {
        val clean = normalize(url) ?: return
        if (!clean.startsWith("http", ignoreCase = true)) return
        val isHls = clean.contains(".m3u8", ignoreCase = true)
        val factory = dataSourceFactory(context)
        synchronized(inFlight) {
            if (clean in done || inFlight.containsKey(clean)) return
            inFlight[clean] = executor.submit {
                try {
                    if (isHls) {
                        prefetchHls(factory, clean)
                    } else {
                        val spec = DataSpec.Builder()
                            .setUri(Uri.parse(clean))
                            .setPosition(0)
                            .setLength(bytes)
                            .build()
                        CacheWriter(factory.createDataSource(), spec, null, null).cache()
                    }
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

    /** Reads a whole (small) text resource through the cache, so the player gets it from disk later. */
    private fun readText(factory: CacheDataSource.Factory, url: String): String {
        val ds = factory.createDataSource()
        try {
            ds.open(DataSpec(Uri.parse(url)))
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            while (true) {
                if (Thread.currentThread().isInterrupted) throw InterruptedException()
                val n = ds.read(buf, 0, buf.size)
                if (n == androidx.media3.common.C.RESULT_END_OF_INPUT) break
                out.write(buf, 0, n)
            }
            return out.toString("UTF-8")
        } finally {
            ds.close()
        }
    }

    private fun resolve(base: String, ref: String): String =
        java.net.URI(base).resolve(ref.trim()).toString()

    private fun prefetchHls(factory: CacheDataSource.Factory, masterUrl: String) {
        var playlistUrl = masterUrl
        var text = readText(factory, playlistUrl)
        if (text.contains("#EXT-X-STREAM-INF")) {
            // Master playlist: pick the rendition the player will start on. With the low
            // initial bandwidth estimate, ExoPlayer takes the highest variant that fits in
            // ~70% of it, or the lowest one if none fits.
            val lines = text.lines()
            val variants = ArrayList<Pair<Long, String>>()
            for (i in lines.indices) {
                val line = lines[i]
                if (!line.startsWith("#EXT-X-STREAM-INF")) continue
                val bw = Regex("(?<![-A-Z])BANDWIDTH=(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull()
                    ?: Long.MAX_VALUE
                val uri = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") } ?: continue
                variants.add(bw to uri)
            }
            val budget = (INITIAL_BITRATE_ESTIMATE * 0.7).toLong()
            val variant = (variants.filter { it.first <= budget }.maxByOrNull { it.first }
                ?: variants.minByOrNull { it.first })?.second ?: return
            playlistUrl = resolve(masterUrl, variant)
            text = readText(factory, playlistUrl)
        }
        // Optional init segment (fMP4 HLS).
        Regex("#EXT-X-MAP:.*URI=\"([^\"]+)\"").find(text)?.groupValues?.get(1)?.let { init ->
            CacheWriter(factory.createDataSource(), DataSpec(Uri.parse(resolve(playlistUrl, init))), null, null).cache()
        }
        text.lines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .take(HLS_PREFETCH_SEGMENTS)
            .forEach { seg ->
                if (Thread.currentThread().isInterrupted) throw InterruptedException()
                CacheWriter(factory.createDataSource(), DataSpec(Uri.parse(resolve(playlistUrl, seg))), null, null).cache()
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
