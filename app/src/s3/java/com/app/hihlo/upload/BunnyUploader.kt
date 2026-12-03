package com.app.hihlo.upload

import android.content.Context
import java.io.File

/**
 * Stub — never called in the s3 flavor.
 * Real implementation lives in src/bunny/ and uses the official Bunny SDK.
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
    override fun upload(
        file: File,
        assetType: String,
        uploadType: String,
        onProgress: (Int) -> Unit,
        onSuccess: (String) -> Unit,
        onError: (Exception) -> Unit,
    ) {
        onError(UnsupportedOperationException("Bunny uploader not available in s3 flavor"))
    }
}
