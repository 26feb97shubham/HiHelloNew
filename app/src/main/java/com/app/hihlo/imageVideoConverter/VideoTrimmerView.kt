package com.app.hihlo.imageVideoConverter

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.toColorInt
import com.app.hihlo.R
import kotlin.math.max

@SuppressLint("ViewConstructor")
class VideoTrimmerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = context.resources.displayMetrics.density
    private val cornerRadius = 6f * density
    private val handleWidth = 14f * density
    private val borderH = 3f * density
    private val textPadding = 10f * density
    private val meterHeight = 24f * density
    private val minDurationMs = 1000L
    private var maxTrimDurationMs = 150_000L  // 2:30 minutes

    init {
        // Hardware-accelerated rounded clipping for smooth corners
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, cornerRadius)
            }
        }
        clipToOutline = true
    }

    private var videoDurationMs = 0L
    private var startMs = 0L
    private var endMs = 0L

    private var totalVideoWidth = 0f
    private var scrollOffset = 0f

    private var leftX = 0f
    private var rightX = 0f
    private var progressX = 0f

    private var draggingLeft = false
    private var draggingRight = false
    private var draggingProgress = false
    private var draggingFrames = false
    private var lastTouchX = 0f
    private var downX = 0f
    private var downY = 0f

    private var isPendingLongPress = false

    private val longPressHandler = Handler(Looper.getMainLooper())
    private val longPressRunnable = Runnable {
        if (!draggingLeft && !draggingRight && !draggingFrames) {
            isPendingLongPress = false
            draggingProgress = true
            showMeter = true
            moveProgress(lastTouchX)
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            invalidate()
        }
    }

    private var showMeter = false
    private var meterText = "00:00"

    private val thumbnails = mutableListOf<Bitmap>()

    private var trimListener: ((Long, Long) -> Unit)? = null
    private var scrubListener: ((Long) -> Unit)? = null

    private var isAutoScrolling = false
    private var autoScrollSpeed = 0f
    private val autoScrollRunnable = object : Runnable {
        override fun run() {
            if (isAutoScrolling && autoScrollSpeed != 0f) {
                val oldOffset = scrollOffset
                val maxScroll = max(0f, totalVideoWidth - width)
                scrollOffset = (scrollOffset + autoScrollSpeed).safeIn(0f, maxScroll)

                if (scrollOffset != oldOffset) {
                    if (draggingLeft) {
                        moveLeft(lastTouchX)
                    } else if (draggingRight) {
                        moveRight(lastTouchX)
                    }
                    invalidate()
                    postOnAnimation(this)
                } else {
                    isAutoScrolling = false
                    autoScrollSpeed = 0f
                }
            }
        }
    }

    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
    }
    private val progressPipeWidth = 5.5f * density
    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        strokeWidth = progressPipeWidth
        strokeCap = Paint.Cap.ROUND
    }
    private val meterBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
    }
    private val meterTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = "#000000".toColorInt()
        textSize = 12f * density
        typeface = ResourcesCompat.getFont(context, R.font.manrope_semibold)
    }

    fun setMaxTrimDurationMs(durationMs: Long) {
        maxTrimDurationMs = durationMs
    }

    /** Frames wait for the first real width (see [setVideoUri]). */
    private var pendingFramesUri: Uri? = null

    fun setVideoUri(uri: Uri, durationMs: Long) {
        videoDurationMs = durationMs
        startMs = 0L
        endMs = minOf(durationMs, maxTrimDurationMs)
        meterText = formatMs(endMs - startMs)
        post {
            // Not laid out yet (e.g. still hidden): onSizeChanged sets the
            // handles once the bar has a width. Frames are loaded either way.
            if (width <= 0) {
                totalVideoWidth = 0f
                trimListener?.invoke(startMs, endMs)
                pendingFramesUri = uri
                return@post
            }
            calculateTotalVideoWidth()
            scrollOffset = 0f
            leftX = 0f
            rightX = timeToScreenX(endMs).safeIn(minGapPx(), width.toFloat())
            progressX = leftX + handleWidth
            invalidate()
            trimListener?.invoke(startMs, endMs)
            generateFrames(uri)
        }
    }

    private fun calculateTotalVideoWidth() {
        if (width <= 0 || videoDurationMs <= 0) return
        totalVideoWidth = if (videoDurationMs > maxTrimDurationMs) {
            width * (videoDurationMs.toFloat() / maxTrimDurationMs)
        } else {
            width.toFloat()
        }
    }

    private fun timeToScreenX(timeMs: Long): Float {
        if (videoDurationMs == 0L || totalVideoWidth == 0f) return 0f
        val absX = (timeMs.toFloat() / videoDurationMs) * totalVideoWidth
        return (absX - scrollOffset).safeIn(0f, width.toFloat())
    }

    private fun screenXToTime(x: Float): Long {
        if (totalVideoWidth == 0f || videoDurationMs == 0L) return 0L
        val absX = (x + scrollOffset).safeIn(0f, totalVideoWidth)
        return ((absX / totalVideoWidth) * videoDurationMs).toLong().safeIn(0L, videoDurationMs)
    }

    fun setOnTrimChangedListener(listener: (Long, Long) -> Unit) {
        trimListener = listener
    }

    fun setOnScrubChangedListener(listener: (Long) -> Unit) {
        scrubListener = listener
    }

    fun getTrimStartMs(): Long = startMs
    fun getTrimEndMs(): Long = endMs

    fun updateProgress(currentMs: Long) {
        if (videoDurationMs <= 0 || width == 0 || draggingProgress) return
        val safe = currentMs.safeIn(startMs, endMs)
        progressX = timeToProgressX(safe)
        invalidate()
    }

    private fun timeToProgressX(timeMs: Long): Float {
        val minX = leftX + handleWidth
        val maxX = rightX - handleWidth
        val range = endMs - startMs
        if (range <= 0L || maxX <= minX) return minX
        val ratio = (timeMs - startMs).toFloat() / range.toFloat()
        return minX + ratio * (maxX - minX)
    }

    private fun safeCoerceProgressX(x: Float): Float {
        val minX = leftX + handleWidth
        val maxX = maxOf(minX, rightX - handleWidth)
        return x.safeIn(minX, maxX)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // Re-measure whenever the bar gets a (new) width, not only the first time:
        // it can be laid out at one width and then moved into the Next row.
        if (w > 0 && w != oldw && videoDurationMs > 0) {
            calculateTotalVideoWidth()
            // Keep the selected range in view.
            scrollOffset = ((startMs.toFloat() / videoDurationMs) * totalVideoWidth)
                .safeIn(0f, max(0f, totalVideoWidth - width))
            leftX = timeToScreenX(startMs).safeIn(0f, width.toFloat())
            rightX = timeToScreenX(endMs).safeIn(leftX + minGapPx(), width.toFloat())
            progressX = leftX + handleWidth
            pendingFramesUri?.let { pending ->
                pendingFramesUri = null
                generateFrames(pending)
            }
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return

        if (thumbnails.isNotEmpty() && videoDurationMs > 0 && totalVideoWidth > 0f) {
            val frameWidth = totalVideoWidth / thumbnails.size
            for (i in thumbnails.indices) {
                val left = i * frameWidth - scrollOffset
                val right = left + frameWidth
                if (right > 0 && left < width) {
                    canvas.drawBitmap(thumbnails[i], null, RectF(left, 0f, right, height.toFloat()), null)
                }
            }
        }

        drawOverlay(canvas)
        drawHandles(canvas)
        drawProgress(canvas)

        if (showMeter) {
            drawDurationMeter(canvas)
        }
    }

    private fun drawOverlay(canvas: Canvas) {
        val h = height.toFloat()
        val w = width.toFloat()

        // Dimmed area outside the selection
        val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#99000000")
        }
        if (leftX > 0f) {
            canvas.drawRect(0f, 0f, leftX, h, overlayPaint)
        }
        if (rightX < w) {
            canvas.drawRect(rightX, 0f, w, h, overlayPaint)
        }

        // White top & bottom borders spanning seamlessly between leftX and rightX
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawRect(leftX, 0f, rightX, borderH, barPaint)
        canvas.drawRect(leftX, h - borderH, rightX, h, barPaint)
    }

    private fun drawHandles(canvas: Canvas) {
        val hw = handleWidth
        val h = height.toFloat()
        val cr = cornerRadius

        // Left handle: solid rounded pill on left edge (outer corners rounded), flat inner edge
        val leftPath = Path().apply {
            val leftRadii = floatArrayOf(
                cr, cr,   // top-left
                0f, 0f,   // top-right (inner)
                0f, 0f,   // bottom-right (inner)
                cr, cr    // bottom-left
            )
            addRoundRect(RectF(leftX, 0f, leftX + hw, h), leftRadii, Path.Direction.CW)
        }
        canvas.drawPath(leftPath, handlePaint)

        // Right handle: solid rounded pill on right edge (outer corners rounded), flat inner edge
        val rightPath = Path().apply {
            val rightRadii = floatArrayOf(
                0f, 0f,   // top-left (inner)
                cr, cr,   // top-right
                cr, cr,   // bottom-right
                0f, 0f    // bottom-left (inner)
            )
            addRoundRect(RectF(rightX - hw, 0f, rightX, h), rightRadii, Path.Direction.CW)
        }
        canvas.drawPath(rightPath, handlePaint)

        // Grip: A single sleek vertical pill line in the center of each handle
        val gripPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#77000000")
            strokeWidth = 2.5f * density
            strokeCap = Paint.Cap.ROUND
        }
        val gripLen = 14f * density
        val cy = h / 2f
        val leftGripX = leftX + hw / 2f
        val rightGripX = rightX - hw / 2f

        canvas.drawLine(leftGripX, cy - gripLen / 2f, leftGripX, cy + gripLen / 2f, gripPaint)
        canvas.drawLine(rightGripX, cy - gripLen / 2f, rightGripX, cy + gripLen / 2f, gripPaint)
    }

    private fun drawProgress(canvas: Canvas) {
        val pX = safeCoerceProgressX(progressX)

        // Subtle shadow line
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#44000000")
            strokeWidth = progressPipeWidth + 2.5f * density
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(pX, 0f, pX, height.toFloat(), shadowPaint)

        // Clean white progress line
        canvas.drawLine(pX, 0f, pX, height.toFloat(), progressPaint)
    }

    private fun drawDurationMeter(canvas: Canvas) {
        val text = meterText
        val textWidth = meterTextPaint.measureText(text)
        val boxW = textWidth + textPadding * 2f
        val pX = safeCoerceProgressX(progressX)
        val centerX = if (draggingProgress) pX else (leftX + rightX) / 2f
        val left = (centerX - boxW / 2f).safeIn(0f, width.toFloat() - boxW)
        val rect = RectF(left, 4f * density, left + boxW, 4f * density + meterHeight)
        canvas.drawRoundRect(rect, meterHeight / 2f, meterHeight / 2f, meterBgPaint)
        val textY = rect.centerY() - (meterTextPaint.descent() + meterTextPaint.ascent()) / 2f
        canvas.drawText(text, rect.left + textPadding, textY, meterTextPaint)
    }

    private fun formatMs(ms: Long): String {
        val sec = ms / 1000
        val min = sec / 60
        val rem = sec % 60
        return String.format("%02d:%02d", min, rem)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x
                downY = y
                lastTouchX = x

                val nearLeft = isNearLeft(x)
                val nearRight = !nearLeft && isNearRight(x)
                val nearProgress = !nearLeft && !nearRight && isNearProgress(x)

                if (nearLeft) {
                    longPressHandler.removeCallbacks(longPressRunnable)
                    isPendingLongPress = false
                    draggingLeft = true
                    draggingRight = false
                    draggingProgress = false
                    draggingFrames = false
                    showMeter = true
                    meterText = formatMs(endMs - startMs)
                } else if (nearRight) {
                    longPressHandler.removeCallbacks(longPressRunnable)
                    isPendingLongPress = false
                    draggingLeft = false
                    draggingRight = true
                    draggingProgress = false
                    draggingFrames = false
                    showMeter = true
                    meterText = formatMs(endMs - startMs)
                } else if (nearProgress) {
                    longPressHandler.removeCallbacks(longPressRunnable)
                    isPendingLongPress = false
                    draggingLeft = false
                    draggingRight = false
                    draggingProgress = true
                    draggingFrames = false
                    showMeter = true
                    moveProgress(x)
                } else if (x < leftX || x > rightX) {
                    // Dimmed area outside handles -> immediately drag frames
                    longPressHandler.removeCallbacks(longPressRunnable)
                    isPendingLongPress = false
                    draggingLeft = false
                    draggingRight = false
                    draggingProgress = false
                    draggingFrames = true
                    showMeter = false
                } else {
                    // Inside selection [leftX..rightX] -> schedule long press to grab progress pipe
                    draggingLeft = false
                    draggingRight = false
                    draggingProgress = false
                    draggingFrames = false
                    showMeter = false
                    isPendingLongPress = true
                    longPressHandler.removeCallbacks(longPressRunnable)
                    longPressHandler.postDelayed(longPressRunnable, 180L)
                }

                invalidate()
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (isPendingLongPress) {
                    val dist = Math.hypot((x - downX).toDouble(), (y - downY).toDouble()).toFloat()
                    if (dist > 18f * density) {
                        // User swiped quickly before long press -> cancel long press and start dragging frames
                        longPressHandler.removeCallbacks(longPressRunnable)
                        isPendingLongPress = false
                        draggingFrames = true
                    }
                }

                when {
                    draggingLeft     -> moveLeft(x)
                    draggingRight    -> moveRight(x)
                    draggingProgress -> moveProgress(x)
                    draggingFrames   -> moveFrames(x)
                }
                lastTouchX = x
                showMeter = draggingLeft || draggingRight || draggingProgress
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                longPressHandler.removeCallbacks(longPressRunnable)
                if (isPendingLongPress && !draggingLeft && !draggingRight && !draggingFrames) {
                    // Tap inside the trimmer selection window -> seek progress pipe to tap position
                    moveProgress(x)
                }
                isPendingLongPress = false
                draggingLeft = false
                draggingRight = false
                draggingProgress = false
                draggingFrames = false
                showMeter = false
                stopAutoScroll()
                invalidate()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                longPressHandler.removeCallbacks(longPressRunnable)
                isPendingLongPress = false
                draggingLeft = false
                draggingRight = false
                draggingProgress = false
                draggingFrames = false
                showMeter = false
                stopAutoScroll()
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun checkAutoScroll(x: Float) {
        val edgeThreshold = 30f * density
        if (x > width - edgeThreshold) {
            autoScrollSpeed = 12f * density
            startAutoScroll()
        } else if (x < edgeThreshold) {
            autoScrollSpeed = -12f * density
            startAutoScroll()
        } else {
            stopAutoScroll()
        }
    }

    private fun startAutoScroll() {
        if (!isAutoScrolling) {
            isAutoScrolling = true
            postOnAnimation(autoScrollRunnable)
        }
    }

    private fun stopAutoScroll() {
        isAutoScrolling = false
        autoScrollSpeed = 0f
        removeCallbacks(autoScrollRunnable)
    }

    private fun moveLeft(x: Float) {
        val minGap = minGapPx()
        leftX = x.safeIn(0f, rightX - minGap)
        checkAutoScroll(x)

        startMs = screenXToTime(leftX)
        val maxAllowed = allowedTrimDuration()
        if (endMs - startMs > maxAllowed) {
            endMs = startMs + maxAllowed
            rightX = timeToScreenX(endMs).safeIn(leftX + minGap, width.toFloat())
        }
        if (progressX < leftX + handleWidth) progressX = leftX + handleWidth
        meterText = formatMs(endMs - startMs)
        trimListener?.invoke(startMs, endMs)
    }

    private fun moveRight(x: Float) {
        val minGap = minGapPx()
        rightX = x.safeIn(leftX + minGap, width.toFloat())
        checkAutoScroll(x)

        endMs = screenXToTime(rightX)
        val maxAllowed = allowedTrimDuration()
        if (endMs - startMs > maxAllowed) {
            startMs = endMs - maxAllowed
            leftX = timeToScreenX(startMs).safeIn(0f, rightX - minGap)
        }
        if (progressX > rightX - handleWidth) progressX = rightX - handleWidth
        meterText = formatMs(endMs - startMs)
        trimListener?.invoke(startMs, endMs)
    }

    private fun moveFrames(x: Float) {
        val shift = x - lastTouchX
        if (shift == 0f) return

        val maxScroll = max(0f, totalVideoWidth - width)
        val cropperWidth = rightX - leftX

        if (maxScroll > 0f) {
            var newScroll = scrollOffset - shift
            val overflow: Float
            if (newScroll < 0f) {
                overflow = newScroll
                newScroll = 0f
            } else if (newScroll > maxScroll) {
                overflow = newScroll - maxScroll
                newScroll = maxScroll
            } else {
                overflow = 0f
            }
            scrollOffset = newScroll

            var newLeftX = (leftX - overflow).safeIn(0f, width.toFloat() - cropperWidth)
            var newRightX = newLeftX + cropperWidth
            if (newRightX > width.toFloat()) {
                newRightX = width.toFloat()
                newLeftX = newRightX - cropperWidth
            }
            val actualShift = newLeftX - leftX
            leftX = newLeftX
            rightX = newRightX
            progressX = safeCoerceProgressX(progressX + actualShift)
        } else {
            var newLeftX = (leftX + shift).safeIn(0f, width.toFloat() - cropperWidth)
            var newRightX = newLeftX + cropperWidth
            if (newRightX > width.toFloat()) {
                newRightX = width.toFloat()
                newLeftX = newRightX - cropperWidth
            }
            val actualShift = newLeftX - leftX
            leftX = newLeftX
            rightX = newRightX
            progressX = safeCoerceProgressX(progressX + actualShift)
        }

        startMs = screenXToTime(leftX)
        endMs = screenXToTime(rightX)

        meterText = formatMs(endMs - startMs)
        trimListener?.invoke(startMs, endMs)
    }

    private fun isNearLeft(x: Float): Boolean {
        val touchMargin = handleWidth + 12f * density
        val distLeft = Math.abs(x - leftX)
        val distRight = Math.abs(x - rightX)
        val pX = safeCoerceProgressX(progressX)
        val distProgress = Math.abs(x - pX)
        return distLeft <= touchMargin && distLeft <= distRight && distLeft <= distProgress
    }

    private fun isNearRight(x: Float): Boolean {
        val touchMargin = handleWidth + 12f * density
        val distLeft = Math.abs(x - leftX)
        val distRight = Math.abs(x - rightX)
        val pX = safeCoerceProgressX(progressX)
        val distProgress = Math.abs(x - pX)
        return distRight <= touchMargin && distRight < distLeft && distRight <= distProgress
    }

    private fun isNearProgress(x: Float): Boolean {
        val pX = safeCoerceProgressX(progressX)
        val distProgress = Math.abs(x - pX)
        val distLeft = Math.abs(x - leftX)
        val distRight = Math.abs(x - rightX)
        return distProgress <= 28f * density && distProgress < distLeft && distProgress < distRight
    }

    private fun progressXToTime(x: Float): Long {
        val minX = leftX + handleWidth
        val maxX = maxOf(minX + 1f, rightX - handleWidth)
        val clampedX = x.safeIn(minX, maxX)
        val range = endMs - startMs
        if (range <= 0L || maxX <= minX) return startMs
        val ratio = (clampedX - minX) / (maxX - minX)
        return (startMs + ratio * range).toLong().safeIn(startMs, endMs)
    }

    private fun moveProgress(x: Float) {
        progressX = safeCoerceProgressX(x)
        val ms = progressXToTime(progressX)
        meterText = formatMs(ms)
        scrubListener?.invoke(ms)
    }

    private fun minGapPx(): Float {
        if (videoDurationMs <= 0) return handleWidth * 2
        val minWidthFromDuration = (minDurationMs.toFloat() / videoDurationMs) * totalVideoWidth
        return maxOf(handleWidth * 2, minWidthFromDuration)
    }

    @SuppressLint("UseKtx")
    private fun generateFrames(uri: Uri) {
        Thread {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val list = mutableListOf<Bitmap>()
                val count = max(15, (totalVideoWidth / (50f * density)).toInt())
                val each = videoDurationMs / count
                for (i in 0 until count) {
                    val bmp = retriever.getFrameAtTime(
                        i * each * 1000L,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                    )
                    if (bmp != null) {
                        list.add(Bitmap.createScaledBitmap(bmp, 160, max(1, height), true))
                    }
                }
                Handler(Looper.getMainLooper()).post {
                    thumbnails.clear()
                    thumbnails.addAll(list)
                    invalidate()
                }
            } catch (e: Exception) {
                Log.e("VideoTrimmerView", "frame error", e)
            } finally {
                retriever.release()
            }
        }.start()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stopAutoScroll()
        thumbnails.forEach {
            if (!it.isRecycled) it.recycle()
        }
        thumbnails.clear()
    }

    private fun allowedTrimDuration(): Long {
        return minOf(videoDurationMs, maxTrimDurationMs)
    }
}

/**
 * coerceIn that never throws: when the range is empty (for example the bar
 * has no width yet) it returns the lower bound instead of crashing.
 */
private fun Float.safeIn(min: Float, max: Float): Float = if (max < min) min else coerceIn(min, max)

private fun Long.safeIn(min: Long, max: Long): Long = if (max < min) min else coerceIn(min, max)
