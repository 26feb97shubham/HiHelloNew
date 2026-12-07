package com.app.hihlo.utils

import android.content.Intent
import android.net.Uri
import com.app.hihlo.imageVideoConverter.ImageVideoConverter1

/**
 * Remembers, for each trimmed post video, the picked (untrimmed) video and the part
 * that was kept, so tapping the clip in the post editor opens the trimmer again with
 * the whole video and the same selection (Ajay, 2026-12-07).
 */
object PostTrimRegistry {

    data class Entry(val source: Uri, val startMs: Long, val endMs: Long)

    private val entries = HashMap<String, Entry>()

    /** Saves the trimmer's answer [data] for its result uri; returns that uri or null. */
    fun record(data: Intent?): Uri? {
        val result = data?.getStringExtra("uri")?.takeIf { it.isNotEmpty() } ?: return null
        val source = data.getStringExtra(ImageVideoConverter1.EXTRA_SOURCE_URI)
            ?.takeIf { it.isNotEmpty() } ?: result
        val start = data.getLongExtra(ImageVideoConverter1.EXTRA_TRIM_START_MS, 0L)
        val end = data.getLongExtra(ImageVideoConverter1.EXTRA_TRIM_END_MS, 0L)
        synchronized(entries) {
            // Re-trimming a clip: keep the very first source.
            val original = entries[source]?.source ?: Uri.parse(source)
            entries[result] = Entry(original, start, end)
        }
        return Uri.parse(result)
    }

    fun get(uri: Uri): Entry? = synchronized(entries) { entries[uri.toString()] }
}
