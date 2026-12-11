package com.app.hihlo.utils

import android.content.Context
import android.graphics.BitmapFactory
import java.io.File

/**
 * Profile cover kept on this phone (Ajay, 2026-12-08): the cover must never become a post.
 * Your own cover is stored in the app's files and shown from there instantly; CoverSync
 * also sends it to the server (update-cover-photo, 2026-12-11) so others can see it.
 */
object CoverStore {
    private const val PREFS = "profile_cover"

    data class Cover(val file: File, val ratio: Float) // ratio = height / width

    fun load(context: Context, userId: String): Cover? {
        if (userId.isBlank()) return null
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val path = prefs.getString("path_$userId", null) ?: return null
        val file = File(path)
        if (!file.exists() || file.length() == 0L) return null
        val ratio = prefs.getFloat("ratio_$userId", 0f).takeIf { it > 0f } ?: ratioOf(file) ?: 1f
        return Cover(file, ratio)
    }

    /** Copies the cropped photo into the app's files as this user's cover. */
    fun save(context: Context, userId: String, cropped: File): Cover? {
        if (userId.isBlank()) return null
        return try {
            val dir = File(context.filesDir, "cover").apply { mkdirs() }
            // New name every time so image caches never show the old cover.
            val target = File(dir, "cover_${userId}_${System.currentTimeMillis()}.jpg")
            cropped.copyTo(target, overwrite = true)
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs.getString("path_$userId", null)?.let { old -> if (old != target.path) File(old).delete() }
            val ratio = ratioOf(target) ?: 1f
            prefs.edit().putString("path_$userId", target.path).putFloat("ratio_$userId", ratio).apply()
            Cover(target, ratio)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun ratioOf(file: File): Float? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, o)
        return if (o.outWidth > 0 && o.outHeight > 0) o.outHeight.toFloat() / o.outWidth else null
    }
}
