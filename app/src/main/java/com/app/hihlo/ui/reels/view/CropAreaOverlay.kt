package com.app.hihlo.ui.reels.view

import com.app.hihlo.utils.uiDensity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

class CropAreaOverlay @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var targetAspectRatio = 1f
    private val cropBounds = RectF()
    private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x99000000.toInt()
        style = Paint.Style.FILL
    }
    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFF4081.toInt()
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.uiDensity * 1.5f
    }

    fun setTargetAspectRatio(ratio: Float) {
        if (ratio <= 0f || !ratio.isFinite()) return
        targetAspectRatio = ratio
        updateCropBounds()
        invalidate()
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        updateCropBounds()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (cropBounds.isEmpty) return

        canvas.drawRect(0f, 0f, width.toFloat(), cropBounds.top, dimPaint)
        canvas.drawRect(0f, cropBounds.bottom, width.toFloat(), height.toFloat(), dimPaint)
        canvas.drawRect(0f, cropBounds.top, cropBounds.left, cropBounds.bottom, dimPaint)
        canvas.drawRect(cropBounds.right, cropBounds.top, width.toFloat(), cropBounds.bottom, dimPaint)
        canvas.drawRect(cropBounds, framePaint)
    }

    private fun updateCropBounds() {
        if (width <= 0 || height <= 0) {
            cropBounds.setEmpty()
            return
        }

        val availableWidth = width.toFloat()
        val availableHeight = height.toFloat()
        val viewRatio = availableWidth / availableHeight
        if (viewRatio > targetAspectRatio) {
            val cropWidth = availableHeight * targetAspectRatio
            val left = (width - cropWidth) / 2f
            val top = (height - availableHeight) / 2f
            cropBounds.set(left, top, left + cropWidth, top + availableHeight)
        } else {
            val cropHeight = availableWidth / targetAspectRatio
            val top = (height - cropHeight) / 2f
            val left = (width - availableWidth) / 2f
            cropBounds.set(left, top, left + availableWidth, top + cropHeight)
        }
    }
}
