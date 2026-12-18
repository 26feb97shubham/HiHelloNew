package com.app.hihlo.ui.reels.view

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import androidx.media3.ui.PlayerView
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * ZoomablePlayerView — fluid pinch/pan/rotate gesture handling for video player.
 *
 * Uses hardware-accelerated View properties (scaleX/scaleY/rotation/translationX/Y).
 * Anchors touch pointers accurately across POINTER_DOWN, MOVE, and POINTER_UP to
 * prevent any jump or erratic offset shifts when lifting fingers.
 */
class ZoomablePlayerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : PlayerView(context, attrs, defStyle) {

    var onRotationChanged: ((Float) -> Unit)? = null

    /** Set to false when caption section is visible to lock all zoom/pan/rotate. */
    var isEditingEnabled: Boolean = true

    /**
     * When false (default) pinch gestures only scale/pan.
     * Set to true to also allow two-finger rotation.
     */
    var isRotationEnabled: Boolean = false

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

    companion object {
        private const val MODE_NONE = 0
        private const val MODE_DRAG = 1
        private const val MODE_ZOOM = 2
        private const val MIN_SCALE = 0.2f
        private const val MAX_SCALE = 5.0f
    }

    private fun getRawDistance(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        val dx = event.getRawX(0) - event.getRawX(1)
        val dy = event.getRawY(0) - event.getRawY(1)
        return hypot(dx.toDouble(), dy.toDouble()).toFloat()
    }

    private fun getRawAngle(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        val dx = (event.getRawX(1) - event.getRawX(0)).toDouble()
        val dy = (event.getRawY(1) - event.getRawY(0)).toDouble()
        return Math.toDegrees(atan2(dy, dx)).toFloat()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEditingEnabled) return super.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                mode = MODE_DRAG
                initialRawX = event.rawX
                initialRawY = event.rawY
                initialTransX = translationX
                initialTransY = translationY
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
                        translationX = initialTransX + (event.rawX - initialRawX)
                        translationY = initialTransY + (event.rawY - initialRawY)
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
                            }

                            // Only apply rotation when rotation mode is enabled
                            if (isRotationEnabled) {
                                val newRotation = com.app.hihlo.utils.RotationSnap.snap(initialRotation + (currentAngle - initialAngle))
                                rotation = newRotation
                                onRotationChanged?.invoke(newRotation)
                            }

                            translationX = initialTransX + (currentMidX - initialMidX)
                            translationY = initialTransY + (currentMidY - initialMidY)
                        }
                    }
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                val releasedIndex = event.actionIndex
                val remainingIndex = if (releasedIndex == 0) 1 else 0
                if (event.pointerCount > 1 && remainingIndex < event.pointerCount) {
                    try {
                        initialRawX = event.getRawX(remainingIndex)
                        initialRawY = event.getRawY(remainingIndex)
                        initialTransX = translationX
                        initialTransY = translationY
                        mode = MODE_DRAG
                    } catch (e: Exception) {
                        mode = MODE_NONE
                    }
                } else {
                    mode = MODE_NONE
                }
                parent?.requestDisallowInterceptTouchEvent(mode != MODE_NONE)
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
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

    fun resetTransform() {
        animate()
            .scaleX(1f)
            .scaleY(1f)
            .translationX(0f)
            .translationY(0f)
            .rotation(0f)
            .setDuration(200)
            .start()
        onRotationChanged?.invoke(0f)
    }
}
