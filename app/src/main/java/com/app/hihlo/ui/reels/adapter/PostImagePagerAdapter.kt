package com.app.hihlo.ui.reels.adapter

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RectF
import android.net.Uri
import android.util.Log
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.ui.reels.view.ZoomableImageView
import com.bumptech.glide.Glide
import java.io.File
import java.io.FileOutputStream

class PostImagePagerAdapter(
    private val images: List<Uri>
) : RecyclerView.Adapter<PostImagePagerAdapter.ImageViewHolder>() {


    val viewMap = mutableMapOf<Int, ZoomableImageView>()

    inner class ImageViewHolder(
        val container: FrameLayout,
        val imageView: ZoomableImageView
    ) : RecyclerView.ViewHolder(container)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ImageViewHolder {
        val container = FrameLayout(parent.context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.BLACK)
            clipChildren = true
            clipToPadding = true
        }

        val imageView = ZoomableImageView(parent.context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            // Was FIT_XY, which stretched landscape photos into the portrait/square frame.
            // CENTER_CROP shows exactly what getCroppedFiles() will upload.
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
        }

        container.addView(imageView)

        return ImageViewHolder(container, imageView)
    }

    override fun onBindViewHolder(holder: ImageViewHolder, position: Int) {
        viewMap[position] = holder.imageView

        // Load image cleanly without background duplicate watermark
        Glide.with(holder.imageView.context)
            .load(images[position])
            .into(holder.imageView)
    }

    override fun getItemCount(): Int = images.size

    fun updateAspectRatio(ratio: Float) {
        viewMap.values.forEach { view ->
            view.setTargetAspectRatio(ratio)
        }
    }

    /**
     * Render each page into a JPEG File in the exact same order as [images].
     * Pages the user never swiped to (not in viewMap) fall back to the raw URI
     * so the gallery pick order is always preserved.
     */
//    fun getCroppedFiles(context: Context): List<File> {
//        val files = mutableListOf<File>()
//        val baseTs = System.currentTimeMillis()
//
//        for (i in images.indices) {
//            val view = viewMap[i]
//            val file = File(context.cacheDir, "cropped_multi_${baseTs}_$i.jpg")
//
//            if (view != null && view.width > 0 && view.height > 0) {
//                // Page was visited — render the ZoomableImageView (includes any zoom/rotate/pan)
//                val bitmap = view.getCroppedBitmap()
//                FileOutputStream(file).use { out ->
//                    bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
//                    out.flush()
//                }
//                bitmap.recycle()
//            } else {
//                // Page never visited — copy the original URI bytes directly
//                try {
//                    context.contentResolver.openInputStream(images[i])?.use { input ->
//                        FileOutputStream(file).use { out -> input.copyTo(out) }
//                    }
//                } catch (e: Exception) {
//                    e.printStackTrace()
//                    continue
//                }
//            }
//
//            files.add(file)
//        }
//
//        return files
//    }

    // ================= NEW MULTI-PHOTO CROP CODE =================

    /**
     * Instagram-style multi-photo export: every photo is cut to the SAME aspect ratio the
     * user picked (1:1, 4:5, 3:4 or 4:3), so the carousel keeps one consistent shape.
     *
     * Fixes vs. the old version:
     *  - Photos are decoded with their EXIF rotation applied (ImageDecoder). The old
     *    BitmapFactory decode ignored EXIF, so camera photos came out sideways/portrait.
     *  - The editor now shows photos CENTER_CROP (not stretched FIT_XY), and the crop box is
     *    mapped back with the same CENTER_CROP maths, so the upload matches the preview.
     *  - Photos the user never touched are centre-cropped to the chosen ratio instead of
     *    being uploaded at whatever shape they happened to be.
     *  - Output is capped at 1080 px wide (like Instagram) to keep uploads small.
     */
    @SuppressLint("ThreadConstraint")
    fun getCroppedFiles(
        context: Context,
        cropRects: Map<Int, RectF>,
        overlayWidth: Float,
        overlayHeight: Float
    ): List<File> {

        val files = mutableListOf<File>()
        val baseTs = System.currentTimeMillis()
        val targetRatio = if (overlayWidth > 0f && overlayHeight > 0f) overlayWidth / overlayHeight else 1f

        for (i in images.indices) {
            val file = File(context.cacheDir, "cropped_multi_${baseTs}_$i.jpg")
            try {
                val bitmap = decodeUpright(context, images[i]) ?: continue
                val imageW = bitmap.width.toFloat()
                val imageH = bitmap.height.toFloat()

                val cropRect = cropRects[i]
                val src: android.graphics.Rect = if (cropRect != null && overlayWidth > 0f && overlayHeight > 0f) {
                    // CENTER_CROP mapping: overlay (view) coordinates -> bitmap coordinates.
                    val scale = maxOf(overlayWidth / imageW, overlayHeight / imageH)
                    val offsetX = (imageW * scale - overlayWidth) / 2f
                    val offsetY = (imageH * scale - overlayHeight) / 2f
                    val left = ((cropRect.left + offsetX) / scale).toInt().coerceIn(0, bitmap.width - 1)
                    val top = ((cropRect.top + offsetY) / scale).toInt().coerceIn(0, bitmap.height - 1)
                    val right = ((cropRect.right + offsetX) / scale).toInt().coerceIn(left + 1, bitmap.width)
                    val bottom = ((cropRect.bottom + offsetY) / scale).toInt().coerceIn(top + 1, bitmap.height)
                    android.graphics.Rect(left, top, right, bottom)
                } else {
                    centerCropRect(bitmap.width, bitmap.height, targetRatio)
                }

                val outW = minOf(MAX_OUTPUT_WIDTH, src.width())
                val outH = (outW * src.height().toFloat() / src.width()).toInt().coerceAtLeast(1)
                val finalBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                android.graphics.Canvas(finalBitmap).drawBitmap(
                    bitmap, src, android.graphics.Rect(0, 0, outW, outH),
                    android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
                )

                FileOutputStream(file).use { out ->
                    finalBitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                    out.flush()
                }
                Log.d(
                    "MULTI_CROP",
                    "Photo $i -> crop=$src of ${bitmap.width}x${bitmap.height}, out=${outW}x$outH"
                )
                finalBitmap.recycle()
                bitmap.recycle()
                files.add(file)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        return files
    }

    companion object {
        private const val MAX_OUTPUT_WIDTH = 1080
        private const val MAX_DECODE_SIDE = 2160

        /** Decode with EXIF orientation applied and downsampled so big camera photos don't OOM. */
        fun decodeUpright(context: Context, uri: Uri): Bitmap? = try {
            val source = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
            android.graphics.ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = false
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > MAX_DECODE_SIDE) {
                    val f = MAX_DECODE_SIDE.toFloat() / longest
                    decoder.setTargetSize(
                        (info.size.width * f).toInt().coerceAtLeast(1),
                        (info.size.height * f).toInt().coerceAtLeast(1)
                    )
                }
            }
        } catch (e: Exception) {
            Log.w("MULTI_CROP", "ImageDecoder failed for $uri, falling back: ${e.message}")
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        }

        /** Largest centred rect of [ratio] (w/h) inside a w x h image. */
        fun centerCropRect(w: Int, h: Int, ratio: Float): android.graphics.Rect {
            return if (w.toFloat() / h > ratio) {
                val cw = (h * ratio).toInt().coerceIn(1, w)
                val l = (w - cw) / 2
                android.graphics.Rect(l, 0, l + cw, h)
            } else {
                val ch = (w / ratio).toInt().coerceIn(1, h)
                val t = (h - ch) / 2
                android.graphics.Rect(0, t, w, t + ch)
            }
        }

        /** Instagram-like default ratio for a carousel, from the first photo's shape. */
        fun defaultRatioIndexFor(context: Context, uri: Uri): Int {
            // A video (Ajay 2026-12-17, sir's S24): BitmapFactory can't read a video, so the
            // size came back as -1 and every video post started at 1:1 (a 16:9 video too).
            // Read the video's own size (with its rotation) and take the closest post shape.
            videoAspect(context, uri)?.let { return com.app.hihlo.utils.PostRatio.closestTo(it) }
            return try {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                var w = opts.outWidth
                var h = opts.outHeight
                val orientation = context.contentResolver.openInputStream(uri)?.use {
                    android.media.ExifInterface(it).getAttributeInt(
                        android.media.ExifInterface.TAG_ORIENTATION,
                        android.media.ExifInterface.ORIENTATION_NORMAL
                    )
                } ?: android.media.ExifInterface.ORIENTATION_NORMAL
                val sideways = orientation == android.media.ExifInterface.ORIENTATION_ROTATE_90 ||
                    orientation == android.media.ExifInterface.ORIENTATION_ROTATE_270 ||
                    orientation == android.media.ExifInterface.ORIENTATION_TRANSPOSE ||
                    orientation == android.media.ExifInterface.ORIENTATION_TRANSVERSE
                if (sideways) { val t = w; w = h; h = t }
                if (w <= 0 || h <= 0) return 1
                val r = w.toFloat() / h
                when {
                    r > 1.1f -> 4   // landscape -> 4:3
                    r < 0.9f -> 2   // portrait  -> 4:5 (Instagram's tallest feed ratio)
                    else -> 1       // square
                }
            } catch (e: Exception) {
                1
            }
        }

        /** Width / height of a video as shown (rotation applied), or null if [uri] is not a video. */
        private fun videoAspect(context: Context, uri: Uri): Float? {
            val type = try { context.contentResolver.getType(uri) } catch (_: Exception) { null }
            val path = uri.toString().lowercase()
            val looksVideo = type?.startsWith("video/") == true ||
                listOf(".mp4", ".mov", ".3gp", ".mkv", ".webm", ".m4v").any { path.endsWith(it) }
            if (!looksVideo) return null
            val r = android.media.MediaMetadataRetriever()
            return try {
                r.setDataSource(context, uri)
                val w = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toFloatOrNull() ?: 0f
                val h = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toFloatOrNull() ?: 0f
                val rot = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                if (w <= 0f || h <= 0f) null else if (rot == 90 || rot == 270) h / w else w / h
            } catch (_: Exception) {
                null
            } finally {
                try { r.release() } catch (_: Exception) {}
            }
        }
    }
}
