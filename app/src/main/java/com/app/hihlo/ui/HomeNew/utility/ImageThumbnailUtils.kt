package com.app.hihlo.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.util.Log
import java.io.File
import java.io.FileOutputStream

object ImageThumbnailUtils {

    private const val TAG = "ImageThumbnailUtils"

    /**
     * Builds a downscaled JPEG thumbnail from an image file.
     *
     * Safe to call from any thread — does file I/O and Bitmap decoding.
     * Prefer calling it off the main thread (e.g. `withContext(Dispatchers.IO)`).
     *
     * @param context  Used only for [Context.getCacheDir].
     * @param imageFile Source image (must exist and be non-empty).
     * @param maxSize  Longest edge of the thumbnail, in pixels.
     * @return The generated thumbnail file, or `null` if decoding failed.
     */
    @JvmStatic
    fun createImageThumbnail(
        context: Context,
        imageFile: File,
        maxSize: Int = 480
    ): File? {
        if (!imageFile.exists() || imageFile.length() == 0L) return null

        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(imageFile.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxSize &&
                bounds.outHeight / (sample * 2) >= maxSize
            ) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            var bmp: Bitmap = BitmapFactory.decodeFile(imageFile.absolutePath, opts)
                ?: return null

            // Respect EXIF orientation (camera / gallery images)
            val degrees = readExifRotation(imageFile)
            if (degrees != 0f) {
                val m = Matrix().apply { postRotate(degrees) }
                val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                if (rotated != bmp) bmp.recycle()
                bmp = rotated
            }

            val scale = maxSize.toFloat() / maxOf(bmp.width, bmp.height)
            if (scale < 1f) {
                val scaled = Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * scale).toInt().coerceAtLeast(1),
                    (bmp.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                if (scaled != bmp) bmp.recycle()
                bmp = scaled
            }

            val out = File(context.cacheDir, "thumb_${System.currentTimeMillis()}.jpg")
            FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) }
            bmp.recycle()
            out
        } catch (e: Exception) {
            Log.e(TAG, "createImageThumbnail failed for ${imageFile.absolutePath}", e)
            null
        }
    }

    private fun readExifRotation(imageFile: File): Float = try {
        when (ExifInterface(imageFile.absolutePath).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    } catch (e: Exception) {
        0f
    }
}