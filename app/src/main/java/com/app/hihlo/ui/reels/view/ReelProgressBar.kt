package com.app.hihlo.ui.reels.view

import com.app.hihlo.utils.uiDensity
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator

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

    private var currentTrackCenterY = -1f

    private var progressRatio = 0f
    private var currentPositionMs: Long = 0L
    private var currentDurationMs: Long = 0L

    var isScrubbing = false
        private set

    var onScrubStart: ((Float) -> Unit)? = null
    var onScrub: ((Float) -> Unit)? = null
    var onScrubEnd: ((Float) -> Unit)? = null

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.BLACK
    }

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
    private var trackYAnimator: ValueAnimator? = null

    init {
        isClickable = true
        isFocusable = true
    }

    private fun getRestingTrackY(): Float {
        val h = height.toFloat()
        val bottomOffset = 1.0f * density
        return (h - bottomOffset - thinHeightPx / 2f).coerceAtLeast(0f)
    }

    private fun getScrubbingTrackY(): Float {
        // Move half height of scrubber (thumbRadiusPx) up
        return (getRestingTrackY() - thumbRadiusPx).coerceAtLeast(0f)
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
        trackYAnimator?.cancel()

        val startY = if (currentTrackCenterY > 0f) currentTrackCenterY else getRestingTrackY()
        val targetY = getScrubbingTrackY()

        trackYAnimator = ValueAnimator.ofFloat(startY, targetY).apply {
            duration = 180
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                currentTrackCenterY = it.animatedValue as Float
                invalidate()
            }
            start()
        }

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
            }
            start()
        }
    }

    private fun animateToThin() {
        heightAnimator?.cancel()
        thumbAnimator?.cancel()
        trackYAnimator?.cancel()

        val startY = if (currentTrackCenterY > 0f) currentTrackCenterY else getScrubbingTrackY()
        val targetY = getRestingTrackY()

        trackYAnimator = ValueAnimator.ofFloat(startY, targetY).apply {
            duration = 200
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                currentTrackCenterY = it.animatedValue as Float
                invalidate()
            }
            start()
        }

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
                onScrubStart?.invoke(ratio)
                onScrub?.invoke(ratio)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (isScrubbing) {
                    val ratio = (event.x / width.toFloat()).coerceIn(0f, 1f)
                    progressRatio = ratio
                    invalidate()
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

        val restingY = getRestingTrackY()
        val trackCenterY = if (currentTrackCenterY > 0f) currentTrackCenterY else restingY
        val top = trackCenterY - currentTrackHeightPx / 2f
        val bottom = trackCenterY + currentTrackHeightPx / 2f
        val cornerRadius = currentTrackHeightPx / 2f

        // Draw black background below progress bar when scrubber started moving
        if (thumbAlpha > 0f) {
            val bgAlpha = (255 * thumbAlpha).toInt().coerceIn(0, 255)
            bgPaint.color = Color.BLACK
            bgPaint.alpha = bgAlpha
            canvas.drawRect(0f, top, w, h, bgPaint)
        }

        val progressWidth = w * progressRatio.coerceIn(0f, 1f)

        val thumbY = trackCenterY
        val thumbX = progressWidth.coerceIn(thumbRadiusPx + 4f * density, w - thumbRadiusPx - 4f * density)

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

        // Draw thumb when scrubbing / expanded
        if (thumbAlpha > 0f) {
            thumbShadowPaint.alpha = (100 * thumbAlpha).toInt()
            canvas.drawCircle(thumbX, thumbY + 0.5f * density, thumbRadiusPx + 1.2f * density, thumbShadowPaint)

            thumbPaint.alpha = (255 * thumbAlpha).toInt()
            canvas.drawCircle(thumbX, thumbY, thumbRadiusPx, thumbPaint)
        }
    }
}
