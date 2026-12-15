package com.app.hihlo.utils

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.File

/**
 * Story Settings page (Settings drawer > Story Settings, Ajay screenshot 2026-12-15).
 *
 * Only two rows work on this phone alone, so only those two are stored here:
 *  - SAVE_TO_PHONE: after a story upload succeeds, the uploaded photo / video is copied to the
 *    phone gallery (Pictures/Hihlo or Movies/Hihlo). Default Off.
 *  - SHOW_VIEWERS: shows the views (eye + count) button on my own story. Default On.
 *
 * Every other row (audience, hide from, close friends, replies, reactions, gifts, sharing,
 * archive, hide view count) changes what OTHER people can do, so it needs the server; see
 * [StorySettingsApi]. Nothing for those rows is saved here, to never pretend it was saved.
 */
object StorySettingsPrefs {

    private const val FILE = "hihlo_story_settings"
    private const val KEY_SAVE_TO_PHONE = "save_to_phone"
    private const val KEY_SHOW_VIEWERS = "show_viewers"

    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun saveToPhone(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_SAVE_TO_PHONE, false)
    fun setSaveToPhone(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean(KEY_SAVE_TO_PHONE, on).apply()

    // The Show viewers list row was removed (Ajay 2026-12-15), so the viewers button always
    // shows; an old "off" saved on this phone is ignored.
    @Suppress("UNUSED_PARAMETER")
    fun showViewers(ctx: Context): Boolean = true
    fun setShowViewers(ctx: Context, on: Boolean) = sp(ctx).edit().putBoolean(KEY_SHOW_VIEWERS, on).apply()

    /**
     * Called right after a story upload succeeded (background thread). When "Save to phone" is On,
     * copies [file] into the gallery with MediaStore (minSdk 29: no storage permission needed).
     */
    fun saveUploadedStoryIfWanted(ctx: Context, file: File?, isVideo: Boolean) {
        if (file == null || !file.exists() || !saveToPhone(ctx)) return
        try {
            val resolver = ctx.applicationContext.contentResolver
            val ext = file.extension.ifBlank { if (isVideo) "mp4" else "jpg" }.lowercase()
            val mime = if (isVideo) "video/mp4" else when (ext) {
                "png" -> "image/png"
                "webp" -> "image/webp"
                else -> "image/jpeg"
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "Hihlo_story_${System.currentTimeMillis()}.$ext")
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    (if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/Hihlo"
                )
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = if (isVideo) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val uri = resolver.insert(collection, values) ?: return
            resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) {
            Log.e("StorySettings", "Couldn't save story to phone", e)
        }
    }
}

/**
 * Server side of Story Settings: NOT available yet (2026-12-15). No story-settings field or
 * endpoint exists in ApiService, profile, login or story responses. Until the backend adds one,
 * [READY] stays false and those rows show today's behaviour and say "coming soon" on tap.
 *
 * Proposed contract (for the backend team):
 *   GET  story-settings  -> payload {
 *          audience: "everyone" | "followers" | "close_friends",
 *          hiddenFrom: list of user ids,       closeFriends: list of user ids,
 *          allowReplies: "everyone" | "followers" | "off",
 *          allowReactions: 1|2, allowGifts: 1|2, allowSharing: 1|2,
 *          saveToArchive: 1|2, hideViewCount: 1|2 }      (1 = on, 2 = off, like notification-settings)
 *   POST update-story-settings  JSON with any of the fields above (only the changed ones).
 *   Plus: get-all-status-temp must respect audience / hiddenFrom / closeFriends; story-seen and
 *   the reply / reaction / gift calls must refuse when the owner turned them off; an archive list
 *   API is needed for "Save to archive".
 */
object StorySettingsApi {
    const val READY = false
}
