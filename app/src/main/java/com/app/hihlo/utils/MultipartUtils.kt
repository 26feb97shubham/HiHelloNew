package com.app.hihlo.utils

import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File

import android.graphics.Bitmap
import android.graphics.Color
import android.webkit.MimeTypeMap
import com.app.hihlo.HiHloApplication
import com.app.hihlo.upload.ProgressRequestBody
import com.app.hihlo.upload.UploadFileException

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

    /**
     * Fails early, with a clear message, when a picked file is gone or empty
     * (cache cleared, file moved, no permission) instead of failing half way.
     */
    fun checkReadable(files: List<File>) {
        if (files.isEmpty()) throw UploadFileException("Nothing selected to upload.")
        files.forEach { f ->
            if (!f.isFile || !f.canRead() || f.length() <= 0L) {
                throw UploadFileException("The selected file can't be read. Please pick it again.")
            }
        }
    }

    /**
     * Thumbnail part that never fails. The thumbnail used to be sent as
     * File("") when the cover could not be made (some videos, HEIC photos),
     * and reading that file threw, so the whole upload failed.
     * Falls back to: the first photo, a frame of the first video, a plain
     * black image.
     */
    fun thumbnailPart(thumbnail: File, mediaFiles: List<File>): MultipartBody.Part {
        val usable = thumbnail.takeIf { it.isFile && it.canRead() && it.length() > 0L }
            ?: mediaFiles.firstOrNull { !isVideo(it) && it.isFile && it.length() > 0L }
            ?: mediaFiles.firstOrNull { isVideo(it) }?.let { video ->
                HiHloApplication.appContext?.let { ctx ->
                    try {
                        MediaUtils.extractVideoThumbnail(ctx, video)
                    } catch (e: Exception) {
                        null
                    }
                }
            }?.takeIf { it.isFile && it.length() > 0L }
            ?: placeholderThumbnail()
        return mediaPart(usable, "thumbnail")
    }

    private fun placeholderThumbnail(): File {
        val dir = HiHloApplication.appContext?.cacheDir
            ?: File(System.getProperty("java.io.tmpdir") ?: ".")
        val file = File(dir, "thumb_placeholder.jpg")
        if (file.isFile && file.length() > 0L) return file
        val bmp = Bitmap.createBitmap(90, 160, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.BLACK)
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        bmp.recycle()
        return file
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
