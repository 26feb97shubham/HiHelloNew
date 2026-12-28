package com.app.hihlo.ui.reels.view

import com.app.hihlo.utils.uiDensity
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import kotlin.math.roundToInt

class ReelProgressBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = context.resources.displayMetrics.uiDensity

    private val thinHeightPx = 2.5f * density
    private val thickHeightPx = 4.5f * density
    private var currentTrackHeightPx = thinHeightPx

    private val thumbRadiusPx = 6.0f * density
    private var thumbAlpha = 0f

    private var progressRatio = 0f
    private var currentPositionMs: Long = 0L
    private var currentDurationMs: Long = 0L

    var isScrubbing = false
        private set

    var onScrubStart: ((Float) -> Unit)? = null
    var onScrub: ((Float) -> Unit)? = null
    var onScrubEnd: ((Float) -> Unit)? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(90, 255, 255, 255)
        style = Paint.Style.FILL
    }

    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private val thumbShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(100, 0, 0, 0)
        style = Paint.Style.FILL
    }

    private val timeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 12.5f * density
        typeface = try { androidx.core.content.res.ResourcesCompat.getFont(context, com.app.hihlo.R.font.app_font_bold) } catch (e: Exception) { null } ?: Typeface.DEFAULT_BOLD
        setShadowLayer(4f * density, 0f, 1.5f * density, Color.argb(180, 0, 0, 0))
    }

    private val trackRect = RectF()
    private val progressRect = RectF()

    private var heightAnimator: ValueAnimator? = null
    private var thumbAnimator: ValueAnimator? = null

    init {
        isClickable = true
        isFocusable = true
    }

    /** Middle of the line. The same at rest and while scrubbing: the line only gets thicker (Ajay 2026-12-28). */
    private fun trackCenterY(): Float {
        val bottomOffset = 1.0f * density
        return (height - bottomOffset - thinHeightPx / 2f).coerceAtLeast(0f)
    }

    fun setProgressRatio(ratio: Float) {
        if (!isScrubbing) {
            progressRatio = ratio.coerceIn(0f, 1f)
            invalidate()
        }
    }

    fun setTime(positionMs: Long, durationMs: Long) {
        currentPositionMs = positionMs
        currentDurationMs = durationMs
        if (!isScrubbing) {
            progressRatio = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
            invalidate()
        }
    }

    fun getProgressRatio(): Float = progressRatio

    private fun animateToThick() {
        heightAnimator?.cancel()
        thumbAnimator?.cancel()

        heightAnimator = ValueAnimator.ofFloat(currentTrackHeightPx, thickHeightPx).apply {
            duration = 180
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                currentTrackHeightPx = it.animatedValue as Float
                invalidate()
            }
            start()
        }

        thumbAnimator = ValueAnimator.ofFloat(thumbAlpha, 1f).apply {
            duration = 180
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                thumbAlpha = it.animatedValue as Float
                invalidate()
                placeThumb()
            }
            start()
        }
    }

    private fun animateToThin() {
        heightAnimator?.cancel()
        thumbAnimator?.cancel()

        heightAnimator = ValueAnimator.ofFloat(currentTrackHeightPx, thinHeightPx).apply {
            duration = 200
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                currentTrackHeightPx = it.animatedValue as Float
                invalidate()
            }
            start()
        }

        thumbAnimator = ValueAnimator.ofFloat(thumbAlpha, 0f).apply {
            duration = 200
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                thumbAlpha = it.animatedValue as Float
                invalidate()
                placeThumb()
            }
            start()
        }
    }

    private fun formatTime(millis: Long): String {
        val totalSeconds = (millis.coerceAtLeast(0) / 1000).toInt()
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return String.format("%d:%02d", minutes, seconds)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled || width <= 0) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isScrubbing = true
                parent?.requestDisallowInterceptTouchEvent(true)
                animateToThick()
                val ratio = (event.x / width.toFloat()).coerceIn(0f, 1f)
                progressRatio = ratio
                invalidate()
                placeThumb()
                onScrubStart?.invoke(ratio)
                onScrub?.invoke(ratio)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (isScrubbing) {
                    val ratio = (event.x / width.toFloat()).coerceIn(0f, 1f)
                    progressRatio = ratio
                    invalidate()
                    placeThumb()
                    onScrub?.invoke(ratio)
                    return true
                }
            }

            MotionEvent.ACTION_UP -> {
                if (isScrubbing) {
                    isScrubbing = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                    val ratio = (event.x / width.toFloat()).coerceIn(0f, 1f)
                    progressRatio = ratio
                    animateToThin()
                    onScrubEnd?.invoke(ratio)
                    return true
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                if (isScrubbing) {
                    isScrubbing = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                    animateToThin()
                    onScrubEnd?.invoke(progressRatio)
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return

        val trackCenterY = trackCenterY()
        val top = trackCenterY - currentTrackHeightPx / 2f
        val bottom = trackCenterY + currentTrackHeightPx / 2f
        val cornerRadius = currentTrackHeightPx / 2f

        val progressWidth = w * progressRatio.coerceIn(0f, 1f)

        // Draw time labels above progress bar when scrubbing / expanding
        if (thumbAlpha > 0f && currentDurationMs > 0) {
            val currentMs = (progressRatio * currentDurationMs).toLong()
            val currentStr = formatTime(currentMs)
            val totalStr = formatTime(currentDurationMs)

            val textAlpha = (255 * thumbAlpha).toInt()
            timeTextPaint.alpha = textAlpha

            val textY = trackCenterY - thumbRadiusPx - 6f * density
            val leftMargin = 14f * density
            canvas.drawText(currentStr, leftMargin, textY, timeTextPaint)

            val totalWidth = timeTextPaint.measureText(totalStr)
            val rightMargin = w - 14f * density - totalWidth
            canvas.drawText(totalStr, rightMargin, textY, timeTextPaint)
        }

        // Draw track background (translucent white track)
        val trackAlpha = if (thumbAlpha > 0f) {
            (90 + (30 * thumbAlpha).toInt()).coerceIn(0, 255)
        } else {
            90
        }
        trackPaint.color = Color.argb(trackAlpha, 255, 255, 255)
        trackRect.set(0f, top, w, bottom)
        canvas.drawRoundRect(trackRect, cornerRadius, cornerRadius, trackPaint)

        // Draw progress (solid white bar)
        if (progressWidth > 0) {
            progressRect.set(0f, top, progressWidth, bottom)
            canvas.drawRoundRect(progressRect, cornerRadius, cornerRadius, progressPaint)
        }
    }

    /**
     * The round thumb sits on the line, and the line lies at the very bottom of the clip, so the
     * lower half of the thumb would be cut off here. It is drawn on top of the page instead.
     */
    private val thumb = object : Drawable() {
        override fun draw(canvas: Canvas) {
            val x = bounds.exactCenterX()
            val y = bounds.exactCenterY()
            thumbShadowPaint.alpha = (100 * thumbAlpha).toInt()
            canvas.drawCircle(x, y + 0.5f * density, thumbRadiusPx + 1.2f * density, thumbShadowPaint)
            thumbPaint.alpha = (255 * thumbAlpha).toInt()
            canvas.drawCircle(x, y, thumbRadiusPx, thumbPaint)
        }

        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
    private var thumbPage: ViewGroup? = null

    private fun placeThumb() {
        if (thumbAlpha <= 0f || !isAttachedToWindow || width <= 0) return removeThumb()
        val page = thumbPage ?: (rootView as? ViewGroup ?: return).also {
            it.overlay.add(thumb)
            thumbPage = it
        }
        val at = IntArray(2)
        getLocationInWindow(at)
        val edge = thumbRadiusPx + 4f * density
        val x = at[0] + (width * progressRatio).coerceIn(edge, maxOf(edge, width - edge))
        val y = at[1] + trackCenterY()
        val half = thumbRadiusPx + 2f * density
        thumb.setBounds((x - half).roundToInt(), (y - half).roundToInt(), (x + half).roundToInt(), (y + half).roundToInt())
        page.invalidate()
    }

    private fun removeThumb() {
        thumbPage?.overlay?.remove(thumb)
        thumbPage = null
    }

    /** Swiped away or left while the finger was down: nothing may stay on the page. */
    override fun onDetachedFromWindow() {
        heightAnimator?.cancel()
        thumbAnimator?.cancel()
        isScrubbing = false
        thumbAlpha = 0f
        currentTrackHeightPx = thinHeightPx
        removeThumb()
        super.onDetachedFromWindow()
    }
}
