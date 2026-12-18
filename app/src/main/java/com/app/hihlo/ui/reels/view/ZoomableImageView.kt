package com.app.hihlo.ui.reels.view

import com.app.hihlo.utils.uiDensity
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.MotionEvent
import androidx.appcompat.widget.AppCompatImageView
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * ZoomableImageView — fluid pinch/pan/rotate gesture handling.
 *
 * Uses hardware-accelerated View properties (scaleX/scaleY/rotation/translationX/Y).
 * Anchors touch pointers accurately across POINTER_DOWN, MOVE, and POINTER_UP to
 * prevent any jump or erratic offset shifts when lifting fingers.
 */
class ZoomableImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : AppCompatImageView(context, attrs, defStyle) {

    init {
//        scaleType = ScaleType.CENTER_CROP
        scaleType = ScaleType.FIT_XY
//        scaleType = ScaleType.CENTER
//        scaleType = ScaleType.FIT_CENTER
    }

    var onRotationChanged: ((Float) -> Unit)? = null

    /** Set to false when caption section is visible to lock all zoom/pan/rotate. */
    var isEditingEnabled: Boolean = true

    /**
     * When false (default) pinch gestures only scale/pan.
     * Set to true to also allow two-finger rotation.
     */
    var isRotationEnabled: Boolean = false

    // Whether the swipe direction has been determined for the current drag
    private var dragDirectionLocked = false
    private var isDraggingHorizontally = false

    private var mode = MODE_NONE

    // single-finger drag
    private var initialRawX = 0f
    private var initialRawY = 0f
    private var initialTransX = 0f
    private var initialTransY = 0f

    // two-finger pinch/rotate/pan
    private var initialDistance = 0f
    private var initialAngle = 0f
    private var initialScaleX = 1f
    private var initialScaleY = 1f
    private var initialRotation = 0f
    private var initialMidX = 0f
    private var initialMidY = 0f
    private var isClampingTranslation = false

    companion object {
        private const val MODE_NONE = 0
        private const val MODE_DRAG = 1
        private const val MODE_ZOOM = 2
        private const val MIN_SCALE = 1.0f
        private const val MAX_SCALE = 5.0f
    }

    @SuppressLint("NewApi")
    private fun getRawDistance(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        val dx = event.getRawX(0) - event.getRawX(1)
        val dy = event.getRawY(0) - event.getRawY(1)
        return hypot(dx.toDouble(), dy.toDouble()).toFloat()
    }

    @SuppressLint("NewApi")
    private fun getRawAngle(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        val dx = (event.getRawX(1) - event.getRawX(0)).toDouble()
        val dy = (event.getRawY(1) - event.getRawY(0)).toDouble()
        return Math.toDegrees(atan2(dy, dx)).toFloat()
    }

    private fun getTranslationLimits(): Pair<Float, Float>? {
        if (drawable == null) return null
        if (width <= 0 || height <= 0) return null

        val safetyInset = resources.displayMetrics.uiDensity * 3f
        val horizontalLimit = ((width * scaleX - width) / 2f - safetyInset).coerceAtLeast(0f)
        val verticalLimit = ((height * scaleY - height) / 2f - safetyInset).coerceAtLeast(0f)
        return horizontalLimit to verticalLimit
    }
    private fun clampTranslation() {
        val limits = getTranslationLimits() ?: return
        val horizontalLimit = limits.first
        val verticalLimit = limits.second

        isClampingTranslation = true
        translationX = translationX.coerceIn(-horizontalLimit, horizontalLimit)
        translationY = translationY.coerceIn(-verticalLimit, verticalLimit)
        isClampingTranslation = false
    }

    override fun setTranslationX(translationX: Float) {
        if (isClampingTranslation) {
            super.setTranslationX(translationX)
            return
        }
        val limit = getTranslationLimits()?.first
        super.setTranslationX(
            if (limit != null) translationX.coerceIn(-limit, limit) else translationX
        )
    }

    override fun setTranslationY(translationY: Float) {
        if (isClampingTranslation) {
            super.setTranslationY(translationY)
            return
        }
        val limit = getTranslationLimits()?.second
        super.setTranslationY(
            if (limit != null) translationY.coerceIn(-limit, limit) else translationY
        )
    }

    private fun settleTranslation() {
        val limits = getTranslationLimits() ?: return
        val targetX = translationX.coerceIn(-limits.first, limits.first)
        val targetY = translationY.coerceIn(-limits.second, limits.second)

        animate()
            .translationX(targetX)
            .translationY(targetY)
            .setDuration(180L)
            .start()
    }

    override fun onDraw(canvas: Canvas) {
        if (!isClampingTranslation) clampTranslation()
        super.onDraw(canvas)
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        pivotX = width / 2f
        pivotY = height / 2f
        clampTranslation()
    }
    override fun setImageDrawable(drawable: Drawable?) {
        super.setImageDrawable(drawable)
        post { clampTranslation() }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEditingEnabled) return false

        when (event.actionMasked) {

            MotionEvent.ACTION_DOWN -> {
                mode = MODE_DRAG
                initialRawX = event.rawX
                initialRawY = event.rawY
                initialTransX = translationX
                initialTransY = translationY
                dragDirectionLocked = false
                isDraggingHorizontally = false
                // Tentatively block parent scroll — we'll release if horizontal
                parent?.requestDisallowInterceptTouchEvent(true)
                setLayerType(LAYER_TYPE_HARDWARE, null)
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.pointerCount >= 2) {
                    mode = MODE_ZOOM
                    initialDistance = getRawDistance(event)
                    initialAngle = getRawAngle(event)
                    initialScaleX = scaleX
                    initialScaleY = scaleY
                    initialRotation = rotation
                    initialMidX = (event.getRawX(0) + event.getRawX(1)) / 2f
                    initialMidY = (event.getRawY(0) + event.getRawY(1)) / 2f
                    initialTransX = translationX
                    initialTransY = translationY
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
            }

            MotionEvent.ACTION_MOVE -> {
                when (mode) {
                    MODE_DRAG -> {
                        val dx = event.rawX - initialRawX
                        val dy = event.rawY - initialRawY

                        // Lock drag direction on first significant move
                        if (!dragDirectionLocked && (Math.abs(dx) > 8f || Math.abs(dy) > 8f)) {
                            isDraggingHorizontally = Math.abs(dx) > Math.abs(dy)
                            dragDirectionLocked = true
                            if (isDraggingHorizontally) {
                                // Let ViewPager2 handle horizontal swipes
                                parent?.requestDisallowInterceptTouchEvent(false)
                            }
                        }

                        if (!isDraggingHorizontally) {
                            translationX = initialTransX + dx
                            translationY = initialTransY + dy
                            clampTranslation()
                        }
                    }

                    MODE_ZOOM -> {
                        if (event.pointerCount >= 2) {
                            val currentDistance = getRawDistance(event)
                            val currentAngle = getRawAngle(event)
                            val currentMidX = (event.getRawX(0) + event.getRawX(1)) / 2f
                            val currentMidY = (event.getRawY(0) + event.getRawY(1)) / 2f

                            if (initialDistance > 0) {
                                val scaleFactor = currentDistance / initialDistance
                                val newScale = (initialScaleX * scaleFactor).coerceIn(MIN_SCALE, MAX_SCALE)
                                scaleX = newScale
                                scaleY = newScale
                                clampTranslation()
                            }

                            // Only apply rotation when rotation mode is enabled
                            if (isRotationEnabled) {
                                val newRotation = com.app.hihlo.utils.RotationSnap.snap(initialRotation + (currentAngle - initialAngle))
                                rotation = newRotation
                                onRotationChanged?.invoke(newRotation)
                                clampTranslation()
                            }

                            translationX = initialTransX + (currentMidX - initialMidX)
                            translationY = initialTransY + (currentMidY - initialMidY)
                            clampTranslation()
                            clampTranslation()
                            post { clampTranslation() }
                        }
                    }
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                clampTranslation()
                // When one finger lifts, smoothly anchor the remaining finger to prevent position jumps
                val releasedIndex = event.actionIndex
                val remainingIndex = if (releasedIndex == 0) 1 else 0
                if (event.pointerCount > 1 && remainingIndex < event.pointerCount) {
                    try {
                        initialRawX = event.getRawX(remainingIndex)
                        initialRawY = event.getRawY(remainingIndex)
                        initialTransX = translationX
                        initialTransY = translationY
                        mode = MODE_DRAG
                        clampTranslation()
                    } catch (e: Exception) {
                        mode = MODE_NONE
                    }
                } else {
                    mode = MODE_NONE
                }
                parent?.requestDisallowInterceptTouchEvent(mode != MODE_NONE)
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    settleTranslation()
                } else {
                    clampTranslation()
                }
                mode = MODE_NONE
                parent?.requestDisallowInterceptTouchEvent(false)
                setLayerType(LAYER_TYPE_NONE, null)
            }
        }

        return true
    }

    /** Smoothly animate rotation back to 0°. */
    fun resetRotation() {
        animate().rotation(0f).setDuration(200).start()
        onRotationChanged?.invoke(0f)
    }

    /** No-op — aspect ratio is controlled by parent container LayoutParams. */
    fun setTargetAspectRatio(@Suppress("UNUSED_PARAMETER") ratio: Float) {}

    /** Render the view with current transform into a Bitmap for upload. */
    fun getCroppedBitmap(): Bitmap {
        val w = if (width > 0) width else 1080
        val h = if (height > 0) height else 1080
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(android.graphics.Color.BLACK)
        canvas.save()
        canvas.concat(matrix)
        draw(canvas)
        canvas.restore()
        return bmp
    }
}
