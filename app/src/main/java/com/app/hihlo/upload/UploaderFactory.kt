package com.app.hihlo.upload

import android.content.Context
import com.app.hihlo.BuildConfig
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse

/**
 * Selects the correct [MediaUploader] implementation at runtime.
 *
 * Priority order:
 *  1. Server `storage_config.type` from login payload  — allows server-side switching
 *  2. [BuildConfig.USE_BUNNY] flavor flag               — compile-time default
 *
 * This means you can flip the backend just by changing STORAGE_DRIVER in the
 * server .env, without rebuilding the APK.
 *
 * Flavors:
 *  - **s3 flavor**    → S3Uploader  (Bunny SDK not compiled in, server override ignored for Bunny)
 *  - **bunny flavor** → BunnyUploader via SDK, or S3Uploader if server says type=s3
 */
object UploaderFactory {

    fun create(context: Context): MediaUploader {
        val loginPayload = Preferences.getCustomModelPreference<LoginResponse>(
            context, LOGIN_DATA
        )?.payload

        // ── Read server-provided storage_config (overrides BuildConfig) ────────
        val serverType = loginPayload?.storage_config?.type   // "s3" or "bunny"

        return when {
            // Server says bunny AND we have the Bunny SDK (bunny flavor only)
            serverType == "bunny" && BuildConfig.USE_BUNNY -> {
                val b = loginPayload?.storage_config?.BunnyDetails
                BunnyUploader(
                    context       = context,
                    libraryId     = b?.LIBRARY_ID      ?: BuildConfig.BUNNY_LIBRARY_ID,
                    streamApiKey  = b?.STREAM_API_KEY  ?: BuildConfig.BUNNY_STREAM_API_KEY,
                    streamCdn     = b?.STREAM_CDN      ?: BuildConfig.BUNNY_STREAM_CDN,
                    storageZone   = b?.STORAGE_ZONE    ?: BuildConfig.BUNNY_STORAGE_ZONE,
                    storageApiKey = b?.STORAGE_API_KEY ?: BuildConfig.BUNNY_STORAGE_API_KEY,
                    storageCdn    = b?.STORAGE_CDN     ?: BuildConfig.BUNNY_STORAGE_CDN,
                )
            }

            // BuildConfig says bunny flavor (server hasn't overridden)
            BuildConfig.USE_BUNNY && serverType != "s3" -> {
                BunnyUploader(
                    context       = context,
                    libraryId     = BuildConfig.BUNNY_LIBRARY_ID,
                    streamApiKey  = BuildConfig.BUNNY_STREAM_API_KEY,
                    streamCdn     = BuildConfig.BUNNY_STREAM_CDN,
                    storageZone   = BuildConfig.BUNNY_STORAGE_ZONE,
                    storageApiKey = BuildConfig.BUNNY_STORAGE_API_KEY,
                    storageCdn    = BuildConfig.BUNNY_STORAGE_CDN,
                )
            }

            // Default → AWS S3 (credentials from server login payload)
            else -> {
                val s3 = loginPayload?.storage_config?.S3Details ?: loginPayload?.S3Details
                S3Uploader(
                    context    = context,
                    accessKey  = s3?.ACCESS_KEY  ?: "",
                    secretKey  = s3?.SECRET_KEY  ?: "",
                    bucketName = s3?.BUCKET_NAME ?: "",
                    cdnBaseUrl = loginPayload?.storage_config?.AWS_CDN_URL
                                 ?: loginPayload?.AWS_CDN_URL ?: "",
                )
            }
        }
    }
}
