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
    uris: List<Uri>
) : RecyclerView.Adapter<PostPhotoPagerAdapter.PageHolder>() {

    class Photo(val uri: Uri, val crop: PostCropImageView.CropState = PostCropImageView.CropState())

    val photos: MutableList<Photo> = uris.map { Photo(it) }.toMutableList()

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

    class PageHolder(val container: FrameLayout, val image: PostCropImageView) :
        RecyclerView.ViewHolder(container)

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
        return PageHolder(container, image)
    }

    override fun onBindViewHolder(holder: PageHolder, position: Int) {
        bound.entries.removeAll { it.value === holder.image }
        bound[position] = holder.image
        val photo = photos[position]
        holder.image.state = photo.crop
        holder.image.colorFilter = colorFilter
        holder.image.isEditingEnabled = isEditingEnabled
        Glide.with(holder.image.context)
            .load(photo.uri)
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

    /** New ratio: every photo starts again from a centre crop. */
    fun resetCrops() {
        photos.forEach { it.crop.reset() }
        bound.values.forEach { it.state = it.state }
    }

    fun addPhotos(uris: List<Uri>) {
        val start = photos.size
        photos.addAll(uris.map { Photo(it) })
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
            outFile: File
        ): File? {
            val bitmap = PostImagePagerAdapter.decodeUpright(context, uri) ?: return null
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
    }
}
