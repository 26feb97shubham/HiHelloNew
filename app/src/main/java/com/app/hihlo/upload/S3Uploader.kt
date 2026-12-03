package com.app.hihlo.upload

import android.content.Context
import com.amazonaws.auth.BasicAWSCredentials
import com.amazonaws.mobileconnectors.s3.transferutility.TransferListener
import com.amazonaws.mobileconnectors.s3.transferutility.TransferNetworkLossHandler
import com.amazonaws.mobileconnectors.s3.transferutility.TransferState
import com.amazonaws.mobileconnectors.s3.transferutility.TransferUtility
import com.amazonaws.services.s3.AmazonS3Client
import java.io.File

/**
 * AWS S3 upload backend — extracted from the original Fragment code.
 * This is the production-tested, safe fallback implementation.
 */
class S3Uploader(
    private val context: Context,
    private val accessKey: String,
    private val secretKey: String,
    private val bucketName: String,
    private val cdnBaseUrl: String,          // e.g. "https://d1234.cloudfront.net"
) : MediaUploader {

    override fun upload(
        file: File,
        assetType: String,
        uploadType: String,
        onProgress: (Int) -> Unit,
        onSuccess: (String) -> Unit,
        onError: (Exception) -> Unit,
    ) {
        val extension = if (assetType == "V") ".mp4" else ".jpg"
        val objectKey  = "${System.currentTimeMillis()}$extension"

        val credentials  = BasicAWSCredentials(accessKey, secretKey)
        val clientConfig = com.amazonaws.ClientConfiguration().apply {
            connectionTimeout = 120_000
            socketTimeout     = 120_000
            maxErrorRetry     = 5
        }
        val s3Client = AmazonS3Client(credentials, clientConfig)

        val transferUtility = TransferUtility.builder()
            .context(context)
            .s3Client(s3Client)
            .build()
        TransferNetworkLossHandler.getInstance(context)

        val observer = transferUtility.upload(bucketName, objectKey, file)
        observer.setTransferListener(object : TransferListener {
            override fun onStateChanged(id: Int, state: TransferState) {
                when (state) {
                    TransferState.COMPLETED -> {
                        val base = cdnBaseUrl.trim().trimEnd('/')
                        val url = if (base.isNotEmpty()) {
                            if (base.startsWith("http://") || base.startsWith("https://")) "$base/$objectKey" else "https://$base/$objectKey"
                        } else if (bucketName.isNotEmpty()) {
                            "https://${bucketName}.s3.amazonaws.com/$objectKey"
                        } else {
                            "https://s3.amazonaws.com/$objectKey"
                        }
                        onSuccess(url)
                    }
                    TransferState.FAILED -> onError(Exception("S3 upload failed"))
                    else -> Unit
                }
            }

            override fun onProgressChanged(id: Int, bytesCurrent: Long, bytesTotal: Long) {
                if (bytesTotal > 0) {
                    val pct = ((bytesCurrent.toFloat() / bytesTotal.toFloat()) * 100).toInt()
                    onProgress(pct)
                }
            }

            override fun onError(id: Int, ex: Exception) {
                onError(ex)
            }
        })
    }
}
