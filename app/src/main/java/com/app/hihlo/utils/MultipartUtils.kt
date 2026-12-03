package com.app.hihlo.utils

import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File

import android.webkit.MimeTypeMap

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
}