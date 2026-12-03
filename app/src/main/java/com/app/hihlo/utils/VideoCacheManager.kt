package com.app.hihlo.utils

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
//import com.google.android.exoplayer2.databaseProviderase.StandaloneDatabaseProvider
//import com.google.android.exoplayer2.upstream.DataSource
//import com.google.android.exoplayer2.upstream.DefaultDataSource
//import com.google.android.exoplayer2.upstream.cache.CacheDataSource
//import com.google.android.exoplayer2.upstream.cache.LeastRecentlyUsedCacheEvictor
import java.io.File

@UnstableApi
object VideoCacheManager {

    private const val MAX_CACHE_SIZE = 300L * 1024 * 1024 // 300 MB for stories + reels

    @Volatile private var simpleCache: SimpleCache? = null

    @Synchronized
    fun getCache(context: Context): SimpleCache {
        if (simpleCache == null) {
            val cacheDir = File(context.cacheDir, "video_cache")
            val evictor = LeastRecentlyUsedCacheEvictor(MAX_CACHE_SIZE)
            val databaseProvider = StandaloneDatabaseProvider(context.applicationContext)
            simpleCache = SimpleCache(
                cacheDir,
                evictor,
                databaseProvider
            )
        }
        return simpleCache!!
    }

    /** Chunked, cache-backed source shared by stories and reels. See [MediaStreaming]. */
    fun buildCacheDataSource(context: Context): DataSource.Factory =
        MediaStreaming.dataSourceFactory(context)
}
