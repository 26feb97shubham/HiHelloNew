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

    @SuppressLint("ThreadConstraint")
    fun getCroppedFiles(
        context: Context,
        cropRects: Map<Int, RectF>,
        overlayWidth: Float,
        overlayHeight: Float
    ): List<File> {

        val files = mutableListOf<File>()
        val baseTs = System.currentTimeMillis()

        for (i in images.indices) {

            val file = File(context.cacheDir, "cropped_multi_${baseTs}_$i.jpg")

            try {

                // ============================================================
                // 1. Get ORIGINAL bitmap from URI
                // Do NOT use ZoomableImageView.getCroppedBitmap()
                // ============================================================

                val bitmap = BitmapFactory.decodeStream(context.contentResolver.openInputStream(images[i]))

                if (bitmap == null) {
                    continue
                }

                // ============================================================
                // 2. Get saved crop rectangle for this photo
                // ============================================================

                val cropRect = cropRects[i]

                val finalBitmap = if (
                    cropRect != null &&
                    overlayWidth > 0f &&
                    overlayHeight > 0f
                ) {

                    // ========================================================
                    // SAME LOGIC AS SINGLE POST IMAGE CROPPER
                    // ========================================================

//                    val scaleX =
//                        bitmap.width.toFloat() / overlayWidth
//
//                    val scaleY =
//                        bitmap.height.toFloat() / overlayHeight
//
//                    val left = (cropRect.left * scaleX)
//                        .toInt()
//                        .coerceIn(0, bitmap.width - 1)
//
//                    val top = (cropRect.top * scaleY)
//                        .toInt()
//                        .coerceIn(0, bitmap.height - 1)
//
//                    val right = (cropRect.right * scaleX)
//                        .toInt()
//                        .coerceIn(left + 1, bitmap.width)
//
//                    val bottom = (cropRect.bottom * scaleY)
//                        .toInt()
//                        .coerceIn(top + 1, bitmap.height)

                    // ========================================================
// Convert CropOverlay coordinates to the ORIGINAL bitmap
// using the same CENTER_CROP mapping used by the ImageView.
// ========================================================

//                    val imageWidth = bitmap.width.toFloat()
//                    val imageHeight = bitmap.height.toFloat()
//
//                    val viewWidth = overlayWidth
//                    val viewHeight = overlayHeight
//
//// CENTER_CROP scale
//                    val scale = maxOf(
//                        viewWidth / imageWidth,
//                        viewHeight / imageHeight
//                    )
//
//                    // Size of bitmap after CENTER_CROP scaling
//                    val displayedWidth = imageWidth * scale
//                    val displayedHeight = imageHeight * scale
//
//                    // CENTER_CROP offset inside the ImageView
//                    val offsetX = (displayedWidth - viewWidth) / 2f
//                    val offsetY = (displayedHeight - viewHeight) / 2f
//
//                    // Convert overlay coordinates -> original bitmap coordinates
//                    val left = ((cropRect.left + offsetX) / scale)
//                        .toInt()
//                        .coerceIn(0, bitmap.width - 1)
//
//                    val top = ((cropRect.top + offsetY) / scale)
//                        .toInt()
//                        .coerceIn(0, bitmap.height - 1)
//
//                    val right = ((cropRect.right + offsetX) / scale)
//                        .toInt()
//                        .coerceIn(left + 1, bitmap.width)
//
//                    val bottom = ((cropRect.bottom + offsetY) / scale)
//                        .toInt()
//                        .coerceIn(top + 1, bitmap.height)

                    // ========================================================
// FIT_XY mapping
// ZoomableImageView uses ScaleType.FIT_XY,
// so the bitmap is stretched exactly to the ImageView size.
// Therefore there is no CENTER_CROP offset.
// ========================================================

                    val scaleX = bitmap.width.toFloat() / overlayWidth
                    val scaleY = bitmap.height.toFloat() / overlayHeight

                    val left = (cropRect.left * scaleX)
                        .toInt()
                        .coerceIn(0, bitmap.width - 1)

                    val top = (cropRect.top * scaleY)
                        .toInt()
                        .coerceIn(0, bitmap.height - 1)

                    val right = (cropRect.right * scaleX)
                        .toInt()
                        .coerceIn(left + 1, bitmap.width)

                    val bottom = (cropRect.bottom * scaleY)
                        .toInt()
                        .coerceIn(top + 1, bitmap.height)

                    Log.d(
                        "MULTI_CROP",
                        "Photo $i -> cropRect=$cropRect, " +
                                "bitmap=${bitmap.width}x${bitmap.height}, " +
                                "overlay=${overlayWidth}x${overlayHeight}"
                    )

                    Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)

                } else {
                    // No saved crop → use original image
                    bitmap
                }

                // ============================================================
                // 3. Save actual cropped bitmap
                // ============================================================

                FileOutputStream(file).use { out ->

                    finalBitmap.compress(
                        Bitmap.CompressFormat.JPEG,
                        90,
                        out
                    )

                    out.flush()
                }

                // Recycle only newly-created bitmap
                if (finalBitmap !== bitmap) {
                    finalBitmap.recycle()
                }

                bitmap.recycle()

                files.add(file)

            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        return files
    }

}
