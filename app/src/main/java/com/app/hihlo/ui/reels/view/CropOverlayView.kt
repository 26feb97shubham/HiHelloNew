package com.app.hihlo.ui.reels.view

import com.app.hihlo.utils.uiDensity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class CropOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = dpToPx(1f)
    }

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x99FFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = dpToPx(1f)
    }

    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.FILL
    }

    private val cropRect = RectF()

    private var aspectRatio = 1f

    private var isDragging = false
    private var isResizing = false

    private var resizeHandle = ResizeHandle.NONE

    private var lastX = 0f
    private var lastY = 0f

    private val handleTouchSize = dpToPx(30f)
    private val minCropSize = dpToPx(100f)

    enum class ResizeHandle {
        NONE,
        TOP_LEFT,
        TOP_RIGHT,
        BOTTOM_LEFT,
        BOTTOM_RIGHT,
        TOP,
        BOTTOM,
        LEFT,
        RIGHT
    }

    fun setAspectRatio(ratio: Float) {
        aspectRatio = ratio

        if (width > 0 && height > 0) {
            resetCropRect()
        }

        invalidate()
    }

    private fun resetCropRect() {

//        val padding = dpToPx(24f)
        val padding = dpToPx(0f)

        val availableWidth = width - padding * 2
        val availableHeight = height - padding * 2

        var cropWidth = availableWidth.toFloat()
        var cropHeight = cropWidth / aspectRatio

        if (cropHeight > availableHeight) {
            cropHeight = availableHeight.toFloat()
            cropWidth = cropHeight * aspectRatio
        }

        val left = (width - cropWidth) / 2f
        val top = (height - cropHeight) / 2f

        cropRect.set(
            left,
            top,
            left + cropWidth,
            top + cropHeight
        )
    }

    override fun onSizeChanged(
        w: Int,
        h: Int,
        oldw: Int,
        oldh: Int
    ) {
        super.onSizeChanged(w, h, oldw, oldh)

        resetCropRect()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (cropRect.width() <= 0 || cropRect.height() <= 0) {
            return
        }

        // Outer white crop border
        canvas.drawRect(cropRect, borderPaint)

        // 3 x 3 grid
        val thirdWidth = cropRect.width() / 3f

        canvas.drawLine(
            cropRect.left + thirdWidth,
            cropRect.top,
            cropRect.left + thirdWidth,
            cropRect.bottom,
            gridPaint
        )

        canvas.drawLine(
            cropRect.left + thirdWidth * 2,
            cropRect.top,
            cropRect.left + thirdWidth * 2,
            cropRect.bottom,
            gridPaint
        )

        val thirdHeight = cropRect.height() / 3f

        canvas.drawLine(
            cropRect.left,
            cropRect.top + thirdHeight,
            cropRect.right,
            cropRect.top + thirdHeight,
            gridPaint
        )

        canvas.drawLine(
            cropRect.left,
            cropRect.top + thirdHeight * 2,
            cropRect.right,
            cropRect.top + thirdHeight * 2,
            gridPaint
        )

        drawCornerHandles(canvas)
        drawMiddleHandles(canvas)
    }

    private fun drawCornerHandles(canvas: Canvas) {

        val handleLength = dpToPx(12f)
        val handleThickness = dpToPx(2f)

        // Top-left
        canvas.drawRect(
            cropRect.left,
            cropRect.top,
            cropRect.left + handleLength,
            cropRect.top + handleThickness,
            handlePaint
        )

        canvas.drawRect(
            cropRect.left,
            cropRect.top,
            cropRect.left + handleThickness,
            cropRect.top + handleLength,
            handlePaint
        )

        // Top-right
        canvas.drawRect(
            cropRect.right - handleLength,
            cropRect.top,
            cropRect.right,
            cropRect.top + handleThickness,
            handlePaint
        )

        canvas.drawRect(
            cropRect.right - handleThickness,
            cropRect.top,
            cropRect.right,
            cropRect.top + handleLength,
            handlePaint
        )

        // Bottom-left
        canvas.drawRect(
            cropRect.left,
            cropRect.bottom - handleThickness,
            cropRect.left + handleLength,
            cropRect.bottom,
            handlePaint
        )

        canvas.drawRect(
            cropRect.left,
            cropRect.bottom - handleLength,
            cropRect.left + handleThickness,
            cropRect.bottom,
            handlePaint
        )

        // Bottom-right
        canvas.drawRect(
            cropRect.right - handleLength,
            cropRect.bottom - handleThickness,
            cropRect.right,
            cropRect.bottom,
            handlePaint
        )

        canvas.drawRect(
            cropRect.right - handleThickness,
            cropRect.bottom - handleLength,
            cropRect.right,
            cropRect.bottom,
            handlePaint
        )
    }

    private fun drawMiddleHandles(canvas: Canvas) {

        val handleWidth = dpToPx(12f)
        val handleHeight = dpToPx(2f)

        // Top
        canvas.drawRect(
            cropRect.centerX() - handleWidth / 2,
            cropRect.top - handleHeight / 2,
            cropRect.centerX() + handleWidth / 2,
            cropRect.top + handleHeight / 2,
            handlePaint
        )

        // Bottom
        canvas.drawRect(
            cropRect.centerX() - handleWidth / 2,
            cropRect.bottom - handleHeight / 2,
            cropRect.centerX() + handleWidth / 2,
            cropRect.bottom + handleHeight / 2,
            handlePaint
        )

        // Left
        canvas.drawRect(
            cropRect.left - handleHeight / 2,
            cropRect.centerY() - handleWidth / 2,
            cropRect.left + handleHeight / 2,
            cropRect.centerY() + handleWidth / 2,
            handlePaint
        )

        // Right
        canvas.drawRect(
            cropRect.right - handleHeight / 2,
            cropRect.centerY() - handleWidth / 2,
            cropRect.right + handleHeight / 2,
            cropRect.centerY() + handleWidth / 2,
            handlePaint
        )
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {

        when (event.actionMasked) {

            MotionEvent.ACTION_DOWN -> {

                val x = event.x
                val y = event.y

                resizeHandle = findResizeHandle(x, y)

                if (resizeHandle != ResizeHandle.NONE) {

                    isResizing = true
                    isDragging = false

                    lastX = x
                    lastY = y

                    parent?.requestDisallowInterceptTouchEvent(true)

                    return true
                }

                if (cropRect.contains(x, y)) {

                    isDragging = true
                    isResizing = false

                    lastX = x
                    lastY = y

                    parent?.requestDisallowInterceptTouchEvent(true)

                    return true
                }

                return false
            }

            MotionEvent.ACTION_MOVE -> {

                val x = event.x
                val y = event.y

                if (isDragging) {

                    val dx = x - lastX
                    val dy = y - lastY

                    moveCropRect(dx, dy)

                    lastX = x
                    lastY = y

                    invalidate()

                    return true
                }

                if (isResizing) {

                    resizeCropRect(x, y)

                    lastX = x
                    lastY = y

                    invalidate()

                    return true
                }

                return false
            }

            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {

                isDragging = false
                isResizing = false
                resizeHandle = ResizeHandle.NONE

                parent?.requestDisallowInterceptTouchEvent(false)

                return true
            }
        }

        return false
    }

    private fun findResizeHandle(x: Float, y: Float): ResizeHandle {

        val left = cropRect.left
        val right = cropRect.right
        val top = cropRect.top
        val bottom = cropRect.bottom

        val size = handleTouchSize

        if (
            abs(x - left) <= size &&
            abs(y - top) <= size
        ) {
            return ResizeHandle.TOP_LEFT
        }

        if (
            abs(x - right) <= size &&
            abs(y - top) <= size
        ) {
            return ResizeHandle.TOP_RIGHT
        }

        if (
            abs(x - left) <= size &&
            abs(y - bottom) <= size
        ) {
            return ResizeHandle.BOTTOM_LEFT
        }

        if (
            abs(x - right) <= size &&
            abs(y - bottom) <= size
        ) {
            return ResizeHandle.BOTTOM_RIGHT
        }

        if (
            abs(y - top) <= size &&
            x > left + size &&
            x < right - size
        ) {
            return ResizeHandle.TOP
        }

        if (
            abs(y - bottom) <= size &&
            x > left + size &&
            x < right - size
        ) {
            return ResizeHandle.BOTTOM
        }

        if (
            abs(x - left) <= size &&
            y > top + size &&
            y < bottom - size
        ) {
            return ResizeHandle.LEFT
        }

        if (
            abs(x - right) <= size &&
            y > top + size &&
            y < bottom - size
        ) {
            return ResizeHandle.RIGHT
        }

        return ResizeHandle.NONE
    }

    private fun moveCropRect(dx: Float, dy: Float) {

        var newLeft = cropRect.left + dx
        var newTop = cropRect.top + dy

        val maxLeft = width - cropRect.width()
        val maxTop = height - cropRect.height()

        newLeft = newLeft.coerceIn(0f, maxLeft)
        newTop = newTop.coerceIn(0f, maxTop)

        cropRect.offsetTo(newLeft, newTop)
    }

    private fun resizeCropRect(x: Float, y: Float) {

        val oldRect = RectF(cropRect)

        when (resizeHandle) {

            ResizeHandle.TOP_LEFT -> {

                val maxWidth = oldRect.right
                val maxHeight = oldRect.bottom

                var newWidth = oldRect.right - x
                var newHeight = newWidth / aspectRatio

                if (newWidth < minCropSize) {
                    newWidth = minCropSize
                    newHeight = newWidth / aspectRatio
                }

                if (newHeight > maxHeight) {
                    newHeight = maxHeight
                    newWidth = newHeight * aspectRatio
                }

                cropRect.left = oldRect.right - newWidth
                cropRect.top = oldRect.bottom - newHeight
            }

            ResizeHandle.TOP_RIGHT -> {

                var newWidth = x - oldRect.left
                var newHeight = newWidth / aspectRatio

                if (newWidth < minCropSize) {
                    newWidth = minCropSize
                    newHeight = newWidth / aspectRatio
                }

                if (oldRect.bottom - newHeight < 0) {
                    newHeight = oldRect.bottom
                    newWidth = newHeight * aspectRatio
                }

                cropRect.right = oldRect.left + newWidth
                cropRect.top = oldRect.bottom - newHeight
            }

            ResizeHandle.BOTTOM_LEFT -> {

                var newWidth = oldRect.right - x
                var newHeight = newWidth / aspectRatio

                if (newWidth < minCropSize) {
                    newWidth = minCropSize
                    newHeight = newWidth / aspectRatio
                }

                if (oldRect.top + newHeight > height) {
                    newHeight = height - oldRect.top
                    newWidth = newHeight * aspectRatio
                }

                cropRect.left = oldRect.right - newWidth
                cropRect.bottom = oldRect.top + newHeight
            }

            ResizeHandle.BOTTOM_RIGHT -> {

                var newWidth = x - oldRect.left
                var newHeight = newWidth / aspectRatio

                if (newWidth < minCropSize) {
                    newWidth = minCropSize
                    newHeight = newWidth / aspectRatio
                }

                if (oldRect.top + newHeight > height) {
                    newHeight = height - oldRect.top
                    newWidth = newHeight * aspectRatio
                }

                cropRect.right = oldRect.left + newWidth
                cropRect.bottom = oldRect.top + newHeight
            }

            ResizeHandle.TOP -> {

                var newHeight = oldRect.bottom - y
                var newWidth = newHeight * aspectRatio

                if (newHeight < minCropSize / aspectRatio) {
                    newHeight = minCropSize / aspectRatio
                    newWidth = newHeight * aspectRatio
                }

                val centerX = oldRect.centerX()

                if (centerX - newWidth / 2 < 0) {
                    newWidth = centerX * 2
                    newHeight = newWidth / aspectRatio
                }

                cropRect.left = centerX - newWidth / 2
                cropRect.right = centerX + newWidth / 2
                cropRect.top = oldRect.bottom - newHeight
            }

            ResizeHandle.BOTTOM -> {

                var newHeight = y - oldRect.top
                var newWidth = newHeight * aspectRatio

                if (newHeight < minCropSize / aspectRatio) {
                    newHeight = minCropSize / aspectRatio
                    newWidth = newHeight * aspectRatio
                }

                val centerX = oldRect.centerX()

                if (centerX + newWidth / 2 > width) {
                    newWidth = (width - centerX) * 2
                    newHeight = newWidth / aspectRatio
                }

                cropRect.left = centerX - newWidth / 2
                cropRect.right = centerX + newWidth / 2
                cropRect.bottom = oldRect.top + newHeight
            }

            ResizeHandle.LEFT -> {

                var newWidth = oldRect.right - x
                var newHeight = newWidth / aspectRatio

                if (newWidth < minCropSize) {
                    newWidth = minCropSize
                    newHeight = newWidth / aspectRatio
                }

                val centerY = oldRect.centerY()

                if (centerY - newHeight / 2 < 0) {
                    newHeight = centerY * 2
                    newWidth = newHeight * aspectRatio
                }

                cropRect.top = centerY - newHeight / 2
                cropRect.bottom = centerY + newHeight / 2
                cropRect.left = oldRect.right - newWidth
            }

            ResizeHandle.RIGHT -> {

                var newWidth = x - oldRect.left
                var newHeight = newWidth / aspectRatio

                if (newWidth < minCropSize) {
                    newWidth = minCropSize
                    newHeight = newWidth / aspectRatio
                }

                val centerY = oldRect.centerY()

                if (centerY + newHeight / 2 > height) {
                    newHeight = (height - centerY) * 2
                    newWidth = newHeight * aspectRatio
                }

                cropRect.top = centerY - newHeight / 2
                cropRect.bottom = centerY + newHeight / 2
                cropRect.right = oldRect.left + newWidth
            }

            ResizeHandle.NONE -> Unit
        }

        // Final safety bounds
        cropRect.left = max(0f, cropRect.left)
        cropRect.top = max(0f, cropRect.top)
        cropRect.right = min(width.toFloat(), cropRect.right)
        cropRect.bottom = min(height.toFloat(), cropRect.bottom)
    }

    fun getCropRect(): RectF {
        return RectF(cropRect)
    }

    // ================= NEW MULTI-PHOTO CROP CODE =================

    fun setCropRect(rect: RectF) {
        cropRect.set(rect)
        invalidate()
    }

    fun resetCropForCurrentImage() {
        resetCropRect()
        invalidate()
    }

    private fun dpToPx(dp: Float): Float {
        return dp * resources.displayMetrics.uiDensity
    }
}