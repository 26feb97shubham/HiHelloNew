package com.app.hihlo.ui.reels.view

import com.app.hihlo.utils.uiDensity
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.animation.DecelerateInterpolator
import androidx.appcompat.widget.AppCompatImageView
import kotlin.math.abs
import kotlin.math.max

/**
 * Instagram-style crop for photo posts.
 *
 * The view is the crop frame. The photo always starts by filling it (centre
 * crop). Pinch zooms, one finger drags. While a finger is down a 3x3 grid is
 * drawn. The photo may be pinched smaller than the frame or dragged past its
 * edge, but on release it springs back so the frame is always fully covered,
 * so no black bars are ever uploaded.
 *
 * The transform is kept in [state] so the pager can restore it when a page is
 * rebound, and [visibleFraction] tells the exporter which part of the photo
 * is inside the frame (as fractions of the photo, so it works on a full
 * resolution decode as well as on the smaller preview Glide loaded).
 */
class PostCropImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : AppCompatImageView(context, attrs, defStyle) {

    /** User transform on top of centre crop: scale and offset in view pixels. */
    class CropState(var scale: Float = 1f, var dx: Float = 0f, var dy: Float = 0f) {
        /**
         * Video (Ajay 2026-12-17): nothing may be cut until the user zooms. The whole video
         * shows inside the frame (black bars on the short side) and it may be pinched in
         * to fill. [scale] <= 0 means "whole video", resolved once the sizes are known.
         */
        var wholeFit = false
        fun reset() { scale = if (wholeFit) 0f else 1f; dx = 0f; dy = 0f }
    }

    var state: CropState = CropState()
        set(value) { field = value; applyMatrix() }

    /** False on the caption step: the photo is shown but can't be moved. */
    var isEditingEnabled = true

    /** Called on every change so the owner can keep its own copy if it wants. */
    var onStateChanged: (() -> Unit)? = null

    /**
     * Drawable -> view matrix after every change, with the drawable's size. A playing
     * video on top (single-video post) uses it to show exactly the same crop.
     */
    var onDrawMatrixChanged: ((Matrix, Float, Float) -> Unit)? = null

    private val drawMatrix = Matrix()
    private var showGrid = false
    private var settleAnimator: ValueAnimator? = null

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(150, 255, 255, 255)
        strokeWidth = resources.displayMetrics.uiDensity * 0.8f
        style = Paint.Style.STROKE
    }

    private var lastFocusX = 0f
    private var lastFocusY = 0f

    private val scaleDetector = ScaleGestureDetector(context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                lastFocusX = detector.focusX
                lastFocusY = detector.focusY
                settleAnimator?.cancel()
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val old = state.scale
                val new = (old * detector.scaleFactor).coerceIn(MIN_GESTURE_SCALE * minScale(), MAX_SCALE)
                val f = new / old
                // Zoom around the fingers: keep the point under the focus still, and
                // move with the fingers too (two-finger pan while pinching, like Instagram).
                val fx = detector.focusX - width / 2f
                val fy = detector.focusY - height / 2f
                state.dx = fx - (fx - state.dx) * f + (detector.focusX - lastFocusX)
                state.dy = fy - (fy - state.dy) * f + (detector.focusY - lastFocusY)
                lastFocusX = detector.focusX
                lastFocusY = detector.focusY
                state.scale = new
                applyMatrix()
                return true
            }
        })

    private var lastX = 0f
    private var lastY = 0f
    private var downX = 0f
    private var downY = 0f
    private var directionDecided = false
    private var handingToPager = false

    init {
        scaleType = ScaleType.MATRIX
    }

    override fun setImageDrawable(drawable: Drawable?) {
        super.setImageDrawable(drawable)
        applyMatrix()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // The frame changed shape (new ratio): keep the zoom but make sure it still covers.
        clampToCover(state)
        applyMatrix()
    }

    /** Size of the photo when it just covers the frame (centre crop, scale 1). */
    private fun baseSize(): Pair<Float, Float>? {
        val d = drawable ?: return null
        val iw = d.intrinsicWidth.toFloat()
        val ih = d.intrinsicHeight.toFloat()
        if (iw <= 0f || ih <= 0f || width <= 0 || height <= 0) return null
        val s = max(width / iw, height / ih)
        return iw * s to ih * s
    }

    private fun applyMatrix() {
        val d = drawable ?: return
        val iw = d.intrinsicWidth.toFloat()
        val ih = d.intrinsicHeight.toFloat()
        if (iw <= 0f || ih <= 0f || width <= 0 || height <= 0) return
        if (state.scale <= 0f) clampToCover(state)
        val s = max(width / iw, height / ih) * state.scale
        drawMatrix.reset()
        drawMatrix.postScale(s, s)
        drawMatrix.postTranslate(
            (width - iw * s) / 2f + state.dx,
            (height - ih * s) / 2f + state.dy
        )
        imageMatrix = drawMatrix
        invalidate()
        onStateChanged?.invoke()
        onDrawMatrixChanged?.invoke(drawMatrix, iw, ih)
    }

    /**
     * Photo: scale >= 1 and no gap between the photo and the frame edges. Video: never
     * smaller than the whole video in the frame; a side shorter than the frame stays centred.
     */
    private fun clampToCover(target: CropState) {
        val d = drawable ?: return
        if (width <= 0 || height <= 0) return
        settleState(d.intrinsicWidth.toFloat(), d.intrinsicHeight.toFloat(), width.toFloat(), height.toFloat(), target)
    }

    /** Smallest scale allowed now (1 = covers the frame). */
    private fun minScale(): Float {
        val d = drawable ?: return 1f
        if (!state.wholeFit || width <= 0 || height <= 0) return 1f
        return fitScale(d.intrinsicWidth.toFloat(), d.intrinsicHeight.toFloat(), width.toFloat(), height.toFloat())
    }

    private fun settle() {
        val target = CropState(state.scale, state.dx, state.dy).also { it.wholeFit = state.wholeFit }
        clampToCover(target)
        if (abs(target.scale - state.scale) < 0.001f &&
            abs(target.dx - state.dx) < 0.5f && abs(target.dy - state.dy) < 0.5f
        ) return
        val from = CropState(state.scale, state.dx, state.dy)
        settleAnimator?.cancel()
        settleAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                state.scale = from.scale + (target.scale - from.scale) * t
                state.dx = from.dx + (target.dx - from.dx) * t
                state.dy = from.dy + (target.dy - from.dy) * t
                applyMatrix()
            }
            start()
        }
    }

    /**
     * Rubber band (same for photo and video, Ajay 2026-12-12): free movement inside the
     * edges; past an edge the media follows the finger slower, then springs back on lift.
     */
    private fun resist(delta: Float, current: Float, horizontal: Boolean): Float {
        val (bw, bh) = baseSize() ?: return delta
        val max = if (horizontal) ((bw * state.scale - width) / 2f).coerceAtLeast(0f)
        else ((bh * state.scale - height) / 2f).coerceAtLeast(0f)
        val outside = (current > max && delta > 0) || (current < -max && delta < 0)
        return if (outside) delta * 0.35f else delta
    }

    /** How far the photo can still move left/right before it would leave a gap. */
    private fun canPanHorizontally(direction: Float): Boolean {
        val (bw, _) = baseSize() ?: return false
        val maxDx = (bw * state.scale - width) / 2f
        if (maxDx <= 1f) return false
        // direction > 0 = finger moving right = photo moving right.
        return if (direction > 0) state.dx < maxDx - 1f else state.dx > -maxDx + 1f
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEditingEnabled || drawable == null) return false

        scaleDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                settleAnimator?.cancel()
                lastX = event.x; lastY = event.y
                downX = event.x; downY = event.y
                directionDecided = false
                handingToPager = false
                showGrid = true
                invalidate()
                // Hold the touch until we know whether this is a pan or a page swipe.
                parent?.requestDisallowInterceptTouchEvent(true)
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                directionDecided = true
                handingToPager = false
                parent?.requestDisallowInterceptTouchEvent(true)
            }

            MotionEvent.ACTION_MOVE -> {
                if (handingToPager) return false
                if (event.pointerCount == 1 && !scaleDetector.isInProgress) {
                    val x = event.x
                    val y = event.y
                    if (!directionDecided) {
                        val tdx = x - downX
                        val tdy = y - downY
                        if (abs(tdx) > TOUCH_SLOP || abs(tdy) > TOUCH_SLOP) {
                            directionDecided = true
                            // A sideways swipe on a photo that can't move sideways
                            // switches page, like Instagram's carousel editor.
                            if (abs(tdx) > abs(tdy) && !canPanHorizontally(tdx)) {
                                handingToPager = true
                                showGrid = false
                                invalidate()
                                parent?.requestDisallowInterceptTouchEvent(false)
                                return false
                            }
                        }
                    }
                    state.dx += resist(x - lastX, state.dx, true)
                    state.dy += resist(y - lastY, state.dy, false)
                    lastX = x; lastY = y
                    applyMatrix()
                } else if (event.pointerCount > 1) {
                    // Keep the single-finger anchor in step for when a finger lifts.
                    lastX = event.x; lastY = event.y
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                // Continue dragging with the finger that stays down.
                val remaining = if (event.actionIndex == 0) 1 else 0
                if (remaining < event.pointerCount) {
                    lastX = event.getX(remaining)
                    lastY = event.getY(remaining)
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                showGrid = false
                invalidate()
                parent?.requestDisallowInterceptTouchEvent(false)
                settle()
                // A tap (no pan, no pinch) is a click: a playing video pauses / resumes.
                if (event.actionMasked == MotionEvent.ACTION_UP && !directionDecided &&
                    !scaleDetector.isInProgress
                ) performClick()
            }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (showGrid && width > 0 && height > 0) {
            val w = width.toFloat()
            val h = height.toFloat()
            for (i in 1..2) {
                val x = w * i / 3f
                val y = h * i / 3f
                canvas.drawLine(x, 0f, x, h, gridPaint)
                canvas.drawLine(0f, y, w, y, gridPaint)
            }
        }
    }

    /**
     * The part of the photo inside the frame, as fractions (0..1) of the
     * photo's width and height. Null until the photo is loaded and laid out.
     */
    fun visibleFraction(): RectF? {
        val d = drawable ?: return null
        val iw = d.intrinsicWidth.toFloat()
        val ih = d.intrinsicHeight.toFloat()
        if (iw <= 0f || ih <= 0f || width <= 0 || height <= 0) return null
        // Export what the user will see once the spring-back has finished.
        val target = CropState(state.scale, state.dx, state.dy).also { it.wholeFit = state.wholeFit }
        clampToCover(target)
        return fractionFor(iw, ih, width.toFloat(), height.toFloat(), target)
    }

    companion object {
        private const val MIN_GESTURE_SCALE = 0.6f
        private const val MAX_SCALE = 5f
        private const val TOUCH_SLOP = 10f

        /** Scale (relative to "covers the frame") at which the whole media fits the frame. */
        fun fitScale(iw: Float, ih: Float, fw: Float, fh: Float): Float {
            if (iw <= 0f || ih <= 0f || fw <= 0f || fh <= 0f) return 1f
            return minOf(fw / iw, fh / ih) / max(fw / iw, fh / ih)
        }

        /** Puts [target] inside the allowed range (see clampToCover), resolving "whole video". */
        fun settleState(iw: Float, ih: Float, fw: Float, fh: Float, target: CropState) {
            if (iw <= 0f || ih <= 0f || fw <= 0f || fh <= 0f) return
            val min = if (target.wholeFit) fitScale(iw, ih, fw, fh) else 1f
            if (target.scale <= 0f || target.scale < min) target.scale = min
            val cover = max(fw / iw, fh / ih)
            val maxDx = ((iw * cover * target.scale - fw) / 2f).coerceAtLeast(0f)
            val maxDy = ((ih * cover * target.scale - fh) / 2f).coerceAtLeast(0f)
            target.dx = target.dx.coerceIn(-maxDx, maxDx)
            target.dy = target.dy.coerceIn(-maxDy, maxDy)
        }

        /** A settled copy of [st] for a frame of [fw] x [fh] (what the editor shows at rest). */
        fun settled(iw: Float, ih: Float, fw: Float, fh: Float, st: CropState): CropState =
            CropState(st.scale, st.dx, st.dy).also { it.wholeFit = st.wholeFit; settleState(iw, ih, fw, fh, it) }

        /** Same maths as [visibleFraction], for a page that isn't on screen. */
        fun fractionFor(iw: Float, ih: Float, fw: Float, fh: Float, st: CropState): RectF {
            val sc = if (st.scale <= 0f) settled(iw, ih, fw, fh, st).scale else st.scale
            val s = max(fw / iw, fh / ih) * sc
            val left = (iw * s - fw) / 2f - st.dx
            val top = (ih * s - fh) / 2f - st.dy
            val r = RectF(
                left / (iw * s),
                top / (ih * s),
                (left + fw) / (iw * s),
                (top + fh) / (ih * s)
            )
            r.left = r.left.coerceIn(0f, 1f)
            r.top = r.top.coerceIn(0f, 1f)
            r.right = r.right.coerceIn(r.left, 1f)
            r.bottom = r.bottom.coerceIn(r.top, 1f)
            return r
        }
    }
}
