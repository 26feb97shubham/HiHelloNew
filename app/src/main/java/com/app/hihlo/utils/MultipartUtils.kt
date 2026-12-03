package com.app.hihlo.utils

import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File

import android.webkit.MimeTypeMap
import com.app.hihlo.upload.ProgressRequestBody

object MultipartUtils {

    fun text(value: String): RequestBody =
        value.toRequestBody("text/plain".toMediaTypeOrNull())

    fun isVideo(file: File): Boolean {
        val ext = file.extension.lowercase()
        return ext in listOf("mp4", "mov", "mkv", "3gp", "webm", "avi")
    }

    fun resolveAssetType(files: List<File>): String {
        val hasVideo = files.any { isVideo(it) }
        val hasImage = files.any { !isVideo(it) }
        return when {
            hasVideo && hasImage -> "H"//both
            hasVideo -> "V"//video
            else -> "I"//image
        }
    }

    /** Real MIME type from the file extension, with a safe fallback */
    fun getMimeType(file: File): String {
        val ext = file.extension.lowercase()
        val fromExt = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        return when {
            fromExt != null -> fromExt
            isVideo(file) -> "video/mp4"
            else -> "image/jpeg"
        }
    }

    fun mediaPart(file: File, fieldName: String = "media"): MultipartBody.Part {
        val body = file.asRequestBody(getMimeType(file).toMediaTypeOrNull())
        return MultipartBody.Part.createFormData(fieldName, file.name, body)
    }

    /**
     * Same as [mediaPart] for every file, but reports the combined upload
     * progress (0-100) of all parts through [onProgress]. The callback runs on
     * an OkHttp background thread and is only called when the percentage changes.
     */
    fun mediaPartsWithProgress(
        files: List<File>,
        fieldName: String = "media",
        onProgress: (Int) -> Unit
    ): List<MultipartBody.Part> {
        val totalBytes = files.sumOf { it.length() }.coerceAtLeast(1L)
        val writtenPerFile = LongArray(files.size)
        var lastPercent = -1
        return files.mapIndexed { index, file ->
            val body = file.asRequestBody(getMimeType(file).toMediaTypeOrNull())
            val progressBody = ProgressRequestBody(body, file.length()) { bytesWritten, _ ->
                synchronized(writtenPerFile) {
                    // A retried write starts again from 0, so store the latest
                    // value instead of adding to it.
                    writtenPerFile[index] = bytesWritten
                    val percent = ((writtenPerFile.sum() * 100L) / totalBytes)
                        .toInt()
                        .coerceIn(0, 100)
                    if (percent != lastPercent) {
                        lastPercent = percent
                        onProgress(percent)
                    }
                }
            }
            MultipartBody.Part.createFormData(fieldName, file.name, progressBody)
        }
    }
}
