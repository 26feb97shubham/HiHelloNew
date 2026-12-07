package com.app.hihlo.ui.reels.adapter

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.recyclerview.widget.RecyclerView
import com.app.hihlo.ui.reels.view.PostCropImageView
import com.bumptech.glide.Glide
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

/**
 * Pages of the photo post editor. Each photo keeps its own crop (zoom and
 * position), like Instagram's carousel editor. Filter and Edit adjustments
 * apply to every photo.
 */
class PostPhotoPagerAdapter(
    uris: List<Uri>,
    /** Tells videos apart: a post can mix photos and videos, like Instagram. */
    private val isVideoOf: (Uri) -> Boolean = { false }
) : RecyclerView.Adapter<PostPhotoPagerAdapter.PageHolder>() {

    class Photo(
        val uri: Uri,
        val crop: PostCropImageView.CropState = PostCropImageView.CropState(),
        val isVideo: Boolean = false
    ) {
        /** Video only (Edit sheet): posted part (end 0 = to the end) and the cover frame. */
        var clipStartMs: Long = 0L
        var clipEndMs: Long = 0L
        var coverMs: Long = 0L
    }

    val photos: MutableList<Photo> = uris.map { Photo(it, isVideo = isVideoOf(it)) }.toMutableList()

    /** Views currently bound, by position. */
    private val bound = mutableMapOf<Int, PostCropImageView>()

    var colorFilter: ColorFilter? = null
        set(value) {
            field = value
            bound.values.forEach { it.colorFilter = value }
        }

    var isEditingEnabled = true
        set(value) {
            field = value
            bound.values.forEach { it.isEditingEnabled = value }
        }

    class PageHolder(
        val container: FrameLayout,
        val image: PostCropImageView,
        val videoBadge: android.widget.ImageView
    ) : RecyclerView.ViewHolder(container)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder {
        val container = FrameLayout(parent.context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.BLACK)
            clipChildren = true
        }
        val image = PostCropImageView(parent.context).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        container.addView(image)
        // Video pages show the first frame (cropped like a photo) with a play
        // badge; the clip itself is rendered with the same crop on upload.
        val density = parent.resources.displayMetrics.density
        val badgeSize = (48 * density).toInt()
        val badge = android.widget.ImageView(parent.context).apply {
            layoutParams = FrameLayout.LayoutParams(badgeSize, badgeSize, android.view.Gravity.CENTER)
            setBackgroundResource(com.app.hihlo.R.drawable.bg_reel_play_circle)
            setImageResource(com.app.hihlo.R.drawable.ic_reel_play)
            val pad = (12 * density).toInt()
            setPadding(pad, pad, pad, pad)
            isClickable = false
            isFocusable = false
            visibility = android.view.View.GONE
        }
        container.addView(badge)
        return PageHolder(container, image, badge)
    }

    override fun onBindViewHolder(holder: PageHolder, position: Int) {
        bound.entries.removeAll { it.value === holder.image }
        bound[position] = holder.image
        val photo = photos[position]
        holder.image.state = photo.crop
        holder.image.colorFilter = colorFilter
        holder.image.isEditingEnabled = isEditingEnabled
        holder.videoBadge.visibility = if (photo.isVideo) android.view.View.VISIBLE else android.view.View.GONE
        // Glide reads a frame of a local video: the chosen cover (first frame by default).
        Glide.with(holder.image.context)
            .load(photo.uri)
            .apply(com.bumptech.glide.request.RequestOptions.frameOf(if (photo.isVideo) photo.coverMs * 1000 else 0L))
            .override(PREVIEW_SIDE, PREVIEW_SIDE)
            .fitCenter()
            .into(holder.image)
    }

    override fun onViewRecycled(holder: PageHolder) {
        bound.entries.removeAll { it.value === holder.image }
        super.onViewRecycled(holder)
    }

    override fun getItemCount(): Int = photos.size

    fun viewAt(position: Int): PostCropImageView? = bound[position]

    /** Trim / cover changed in the Edit sheet: show the new cover frame. */
    fun refreshAt(position: Int) {
        if (position in photos.indices) notifyItemChanged(position)
    }

    /** New ratio: every photo starts again from a centre crop. */
    fun resetCrops() {
        photos.forEach { it.crop.reset() }
        bound.values.forEach { it.state = it.state }
    }

    /** Trimmed again: the page shows the new clip (crop starts fresh). */
    fun replaceAt(position: Int, uri: Uri) {
        if (position !in photos.indices) return
        photos[position] = Photo(uri, isVideo = isVideoOf(uri))
        bound.remove(position)
        notifyItemChanged(position)
    }

    fun addPhotos(uris: List<Uri>) {
        val start = photos.size
        photos.addAll(uris.map { Photo(it, isVideo = isVideoOf(it)) })
        notifyItemRangeInserted(start, uris.size)
    }

    fun removePhoto(position: Int) {
        if (position !in photos.indices) return
        photos.removeAt(position)
        bound.clear()
        notifyDataSetChanged()
    }

    companion object {
        private const val PREVIEW_SIDE = 1440
        private const val MAX_OUTPUT_WIDTH = 1080

        /**
         * Renders one photo the way the editor shows it: the crop from
         * [crop] inside a frame of [frameW] x [frameH], the colour filter,
         * and [overlay] (text/stickers drawn at frame size) on top.
         * Runs off the main thread.
         */
        fun renderPhoto(
            context: Context,
            uri: Uri,
            crop: PostCropImageView.CropState,
            frameW: Int,
            frameH: Int,
            colorFilter: ColorFilter?,
            overlay: Bitmap?,
            outFile: File,
            isVideo: Boolean = false,
            frameMs: Long = 0L
        ): File? {
            val bitmap = (if (isVideo) decodeVideoFrame(context, uri, frameMs)
            else PostImagePagerAdapter.decodeUpright(context, uri)) ?: return null
            try {
                val iw = bitmap.width.toFloat()
                val ih = bitmap.height.toFloat()
                val frac = PostCropImageView.fractionFor(iw, ih, frameW.toFloat(), frameH.toFloat(), crop)
                val src = Rect(
                    (frac.left * iw).roundToInt().coerceIn(0, bitmap.width - 1),
                    (frac.top * ih).roundToInt().coerceIn(0, bitmap.height - 1),
                    (frac.right * iw).roundToInt(),
                    (frac.bottom * ih).roundToInt()
                )
                src.right = src.right.coerceIn(src.left + 1, bitmap.width)
                src.bottom = src.bottom.coerceIn(src.top + 1, bitmap.height)

                // Output keeps the frame's exact ratio, max 1080 wide like Instagram.
                val outW = minOf(MAX_OUTPUT_WIDTH, src.width()).coerceAtLeast(1)
                val outH = (outW * frameH.toFloat() / frameW).roundToInt().coerceAtLeast(1)
                val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                paint.colorFilter = colorFilter
                canvas.drawBitmap(bitmap, src, Rect(0, 0, outW, outH), paint)
                if (overlay != null) {
                    canvas.drawBitmap(
                        overlay, null, Rect(0, 0, outW, outH),
                        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    )
                }
                FileOutputStream(outFile).use { stream ->
                    out.compress(Bitmap.CompressFormat.JPEG, 92, stream)
                }
                out.recycle()
                return outFile
            } finally {
                bitmap.recycle()
            }
        }

        /** True when [uri] is a video (by MIME type, then by file name). */
        fun isVideoUri(context: Context, uri: Uri): Boolean {
            val type = try {
                context.contentResolver.getType(uri)
            } catch (_: Exception) {
                null
            }
            if (type != null) return type.startsWith("video")
            val path = (uri.lastPathSegment ?: uri.toString()).lowercase()
            return listOf(".mp4", ".mov", ".3gp", ".mkv", ".webm", ".m4v").any { path.endsWith(it) }
        }

        /** First frame of a video, upright, at most 1440 on the long side. */
        fun decodeVideoFrame(context: Context, uri: Uri, timeMs: Long = 0L): Bitmap? {
            val retriever = android.media.MediaMetadataRetriever()
            return try {
                retriever.setDataSource(context, uri)
                val frame = retriever.getFrameAtTime(
                    timeMs * 1000,
                    if (timeMs > 0) android.media.MediaMetadataRetriever.OPTION_CLOSEST
                    else android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                )
                    ?: return null
                val longest = maxOf(frame.width, frame.height)
                if (longest <= PREVIEW_SIDE) frame else {
                    val f = PREVIEW_SIDE.toFloat() / longest
                    Bitmap.createScaledBitmap(
                        frame,
                        (frame.width * f).roundToInt().coerceAtLeast(1),
                        (frame.height * f).roundToInt().coerceAtLeast(1),
                        true
                    ).also { if (it !== frame) frame.recycle() }
                }
            } catch (e: Exception) {
                android.util.Log.e("PostPhotoPager", "video frame failed for $uri", e)
                null
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
        }

        /** Upright (rotation applied) width x height of a video, or null. */
        private fun uprightVideoSize(context: Context, uri: Uri): Pair<Int, Int>? {
            val retriever = android.media.MediaMetadataRetriever()
            return try {
                retriever.setDataSource(context, uri)
                val w = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: return null
                val h = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: return null
                val rotation = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                    ?.toIntOrNull() ?: 0
                if (w <= 0 || h <= 0) null
                else if (rotation % 180 != 0) h to w else w to h
            } catch (e: Exception) {
                null
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
        }

        /**
         * Export settings that crop a post video exactly like the editor shows
         * it (same zoom / position inside the ratio frame), with the filter and
         * that page's text / stickers. [overlayFor] draws the overlay at the
         * output size it is given, or returns null. Runs off the main thread.
         */
        fun videoSpecFor(
            context: Context,
            uri: Uri,
            crop: PostCropImageView.CropState,
            frameW: Int,
            frameH: Int,
            colorMatrix: android.graphics.ColorMatrix?,
            overlay: Bitmap?,
            clipStartMs: Long = 0L,
            clipEndMs: Long = 0L
        ): com.app.hihlo.upload.VideoExportSpec? {
            val (vw, vh) = uprightVideoSize(context, uri) ?: return null
            if (frameW <= 0 || frameH <= 0) return null
            val frac = PostCropImageView.fractionFor(vw.toFloat(), vh.toFloat(), frameW.toFloat(), frameH.toFloat(), crop)
            val outW = (minOf(MAX_OUTPUT_WIDTH, (frac.width() * vw).roundToInt()).coerceAtLeast(2) / 2) * 2
            val outH = ((outW * frameH.toFloat() / frameW).roundToInt().coerceAtLeast(2) / 2) * 2

            // Media3 first fits the whole video into the output frame (letterbox),
            // then this zoom / move makes the cropped part fill it.
            val fit = minOf(outW.toFloat() / vw, outH.toFloat() / vh)
            val fittedW = vw * fit
            val fittedH = vh * fit
            val scale = outW / (fittedW * frac.width().coerceAtLeast(0.0001f))
            val tx = -(frac.centerX() - 0.5f) * fittedW * scale
            val ty = -(frac.centerY() - 0.5f) * fittedH * scale

            val scaledOverlay = overlay?.let {
                if (it.width == outW && it.height == outH) it
                else Bitmap.createScaledBitmap(it, outW, outH, true)
            }
            return com.app.hihlo.upload.VideoExportSpec(
                sourceUri = uri,
                outWidth = outW,
                outHeight = outH,
                layout = androidx.media3.effect.Presentation.LAYOUT_SCALE_TO_FIT,
                scale = scale,
                translateX = tx,
                translateY = ty,
                colorMatrix = colorMatrix,
                overlayBitmap = scaledOverlay,
                clipStartMs = clipStartMs.coerceAtLeast(0L),
                clipEndMs = if (clipEndMs > clipStartMs) clipEndMs else 0L
            )
        }
    }
}
