package com.app.hihlo.upload

import android.content.Context
import android.net.Uri
import android.util.Log
import net.bunny.api.BunnyStreamApi
import net.bunny.api.upload.model.UploadError
import net.bunny.api.upload.service.PauseState
import net.bunny.api.upload.service.UploadListener
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Bunny.net upload backend powered by the official [BunnyStreamApi] SDK (v3.3.1).
 *
 * Videos → Bunny Stream (TUS resumable upload via SDK)
 * Images → Bunny Storage (OkHttp PUT)
 */
class BunnyUploader(
    private val context: Context,
    private val libraryId: String,
    private val streamApiKey: String,
    private val streamCdn: String,
    private val storageZone: String,
    private val storageApiKey: String,
    private val storageCdn: String,
) : MediaUploader {

    private val storageClient = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(300, TimeUnit.SECONDS)
        .writeTimeout(300, TimeUnit.SECONDS)
        .build()

    private fun initSdk() {
        BunnyStreamApi.initialize(context, streamApiKey, libraryId.toLong())
    }

    override fun upload(
        file: File,
        assetType: String,
        uploadType: String,
        onProgress: (Int) -> Unit,
        onSuccess: (String) -> Unit,
        onError: (Exception) -> Unit,
    ) {
        if (assetType == "V") {
            // Video upload routes to AWS S3
            uploadVideoViaS3(file, uploadType, onProgress, onSuccess, onError)
        } else {
            initSdk()
            uploadImageViaStorage(file, onProgress, onSuccess, onError)
        }
    }

    // ── Video → AWS S3 ────────────────────────────────────────────────────────
    private fun uploadVideoViaS3(
        file: File,
        uploadType: String,
        onProgress: (Int) -> Unit,
        onSuccess: (String) -> Unit,
        onError: (Exception) -> Unit,
    ) {
        val loginPayload = com.app.hihlo.preferences.Preferences.getCustomModelPreference<com.app.hihlo.ui.signUpToHome.LoginResponse>(
            context, com.app.hihlo.preferences.LOGIN_DATA
        )?.payload

        val s3 = loginPayload?.storage_config?.S3Details ?: loginPayload?.S3Details
        val cdnBaseUrl = loginPayload?.storage_config?.AWS_CDN_URL
            ?: loginPayload?.AWS_CDN_URL ?: ""

        val accessKey = s3?.ACCESS_KEY ?: ""
        val secretKey = s3?.SECRET_KEY ?: ""
        val bucketName = s3?.BUCKET_NAME ?: ""

        if (accessKey.isEmpty() || secretKey.isEmpty() || bucketName.isEmpty()) {
            Log.e("BunnyUploader", "AWS S3 credentials not found in login payload, falling back to Bunny SDK")
            initSdk()
            uploadVideoViaSdk(file, onProgress, onSuccess, onError)
            return
        }

        Log.d("BunnyUploader", "Uploading video to AWS S3 bucket: $bucketName")
        val s3Uploader = S3Uploader(
            context = context,
            accessKey = accessKey,
            secretKey = secretKey,
            bucketName = bucketName,
            cdnBaseUrl = cdnBaseUrl
        )
        s3Uploader.upload(file, "V", uploadType, onProgress, onSuccess, onError)
    }

    // ── Video → Bunny Stream TUS (Fallback) ───────────────────────────────────

    private fun uploadVideoViaSdk(
        file: File,
        onProgress: (Int) -> Unit,
        onSuccess: (String) -> Unit,
        onError: (Exception) -> Unit,
    ) {
        val videoUri = Uri.fromFile(file)
        onProgress(5)

        BunnyStreamApi.getInstance().tusVideoUploader.uploadVideo(
            libraryId.toLong(),
            videoUri,
            object : UploadListener {
                override fun onUploadStarted(uploadId: String, videoId: String) {
                    Log.d("BunnyUploader", "Started — videoId=$videoId uploadId=$uploadId")
                    onProgress(10)
                }

                override fun onProgressUpdated(percentage: Int, videoId: String, pauseState: PauseState) {
                    // Map 0-100 → 10-95 so the bar doesn't reset
                    onProgress(10 + (percentage * 85 / 100))
                }

                override fun onUploadDone(videoId: String) {
                    onProgress(100)
                    val url = "https://$streamCdn/$videoId/play_720p.mp4"
                    Log.d("BunnyUploader", "Done → $url")
                    onSuccess(url)
                }

                override fun onUploadError(error: UploadError, videoId: String?) {
                    Log.e("BunnyUploader", "Error: $error  videoId=$videoId")
                    onError(Exception("Bunny upload error: $error"))
                }

                override fun onUploadCancelled(videoId: String) {
                    onError(Exception("Upload cancelled"))
                }
            }
        )
    }

    // ── Image → Bunny Storage PUT ────────────────────────────────────────────

    private fun uploadImageViaStorage(
        file: File,
        onProgress: (Int) -> Unit,
        onSuccess: (String) -> Unit,
        onError: (Exception) -> Unit,
    ) {
        val objectKey = "${System.currentTimeMillis()}.jpg"
        onProgress(10)

        val requestBody = ProgressRequestBody(
            delegate   = file.asRequestBody("image/jpeg".toMediaTypeOrNull()),
            totalBytes = file.length(),
        ) { bytesWritten, contentLength ->
            val pct = (bytesWritten.toFloat() / contentLength * 80).toInt()
            onProgress(10 + pct)
        }

        val request = Request.Builder()
            .url("https://storage.bunnycdn.com/$storageZone/$objectKey")
            .addHeader("AccessKey", storageApiKey)
            .put(requestBody)
            .build()

        try {
            storageClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    onError(Exception("Storage upload failed: ${response.code}"))
                    return
                }
            }
            onProgress(100)
            onSuccess("https://$storageCdn/$objectKey")
        } catch (e: Exception) {
            Log.e("BunnyUploader", "Storage upload error", e)
            onError(e)
        }
    }
}
