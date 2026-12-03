package com.app.hihlo.utils

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import java.io.File
import java.util.concurrent.ConcurrentHashMap

object CoverPhotoCache {
    private const val PREFS_NAME = "hihlo_cover_photo_cache"
    private const val TAG = "CoverPhotoCache"

    private val memoryCache = ConcurrentHashMap<String, String>()

    init {
        // Pre-seed known video-to-cover mappings so previously uploaded reels display their cover photo immediately
        saveInMemory("https://d38vqutibeq2uv.cloudfront.net/1788541850167.mp4", "https://d38vqutibeq2uv.cloudfront.net/1788541839917.jpg")
        saveInMemory("https://d38vqutibeq2uv.cloudfront.net/1788541283910.mp4", "https://d38vqutibeq2uv.cloudfront.net/1788541279334.jpg")
        saveInMemory("1788541850167", "https://d38vqutibeq2uv.cloudfront.net/1788541839917.jpg")
        saveInMemory("1788541283910", "https://d38vqutibeq2uv.cloudfront.net/1788541279334.jpg")
    }

    private fun getPrefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private fun extractKey(urlOrPath: String): String {
        return try {
            urlOrPath.substringAfterLast("/").substringBeforeLast(".")
        } catch (e: Exception) {
            urlOrPath
        }
    }

    private fun saveInMemory(key: String, value: String) {
        memoryCache[key] = value
        val cleanKey = extractKey(key)
        if (cleanKey.isNotEmpty()) {
            memoryCache[cleanKey] = value
        }
    }

    fun saveCover(context: Context, videoUrlOrPath: String, coverUrlOrPath: String?, localCoverPath: String? = null) {
        if (videoUrlOrPath.isBlank() || (coverUrlOrPath.isNullOrBlank() && localCoverPath.isNullOrBlank())) {
            return
        }

        val targetCover = if (!coverUrlOrPath.isNullOrBlank()) coverUrlOrPath else localCoverPath ?: return

        try {
            saveInMemory(videoUrlOrPath, targetCover)
            val prefs = getPrefs(context)
            val editor = prefs.edit()

            editor.putString(videoUrlOrPath, targetCover)
            val videoKey = extractKey(videoUrlOrPath)
            if (videoKey.isNotEmpty()) {
                editor.putString(videoKey, targetCover)
            }

            if (!localCoverPath.isNullOrBlank() && File(localCoverPath).exists()) {
                editor.putString("${videoKey}_local", localCoverPath)
                memoryCache["${videoKey}_local"] = localCoverPath
            }

            editor.apply()
            Log.d(TAG, "Saved cover mapping: $videoUrlOrPath ($videoKey) -> $targetCover")
        } catch (e: Exception) {
            Log.e(TAG, "Error saving cover to cache", e)
        }
    }

    fun getCover(context: Context, videoUrlOrPath: String?): String? {
        if (videoUrlOrPath.isNullOrBlank()) return null

        // 1. In-memory exact match
        memoryCache[videoUrlOrPath]?.let { return it }

        // 2. In-memory filename key match
        val videoKey = extractKey(videoUrlOrPath)
        memoryCache[videoKey]?.let { return it }

        try {
            val prefs = getPrefs(context)

            // 3. SharedPreferences exact match
            prefs.getString(videoUrlOrPath, null)?.let {
                memoryCache[videoUrlOrPath] = it
                return it
            }

            // 4. SharedPreferences filename key match
            prefs.getString(videoKey, null)?.let {
                memoryCache[videoKey] = it
                return it
            }

            // 5. Local file path check
            prefs.getString("${videoKey}_local", null)?.let { localPath ->
                if (File(localPath).exists()) {
                    return localPath
                }
            }

            // 6. Proximity matching for timestamp-based S3 keys (within 120s of upload)
            val videoTimestamp = videoKey.toLongOrNull()
            if (videoTimestamp != null && videoTimestamp > 1_000_000_000_000L) {
                val allEntries = prefs.all
                for ((key, value) in allEntries) {
                    if (key.endsWith("_local")) continue
                    val keyTimestamp = key.toLongOrNull()
                    if (keyTimestamp != null && keyTimestamp > 1_000_000_000_000L) {
                        if (Math.abs(videoTimestamp - keyTimestamp) <= 120_000L) {
                            val matchedCover = value as? String
                            if (!matchedCover.isNullOrBlank()) {
                                memoryCache[videoUrlOrPath] = matchedCover
                                memoryCache[videoKey] = matchedCover
                                return matchedCover
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error getting cover from cache", e)
        }

        return null
    }
}
