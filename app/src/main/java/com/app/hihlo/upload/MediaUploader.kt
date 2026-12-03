package com.app.hihlo.upload

import java.io.File

/**
 * Common contract for all media upload backends (AWS S3, Bunny.net, etc.).
 * Switch between implementations via [UploaderFactory] — no changes to call sites required.
 */
interface MediaUploader {

    /**
     * @param file       Local file to upload.
     * @param assetType  "I" for image, "V" for video.
     * @param uploadType One of "post", "reel", "status".
     * @param onProgress Percentage complete 0-100.
     * @param onSuccess  Public CDN URL of the uploaded asset.
     * @param onError    Exception describing the failure.
     */
    fun upload(
        file: File,
        assetType: String,
        uploadType: String,
        onProgress: (percent: Int) -> Unit,
        onSuccess: (url: String) -> Unit,
        onError: (ex: Exception) -> Unit,
    )
}
