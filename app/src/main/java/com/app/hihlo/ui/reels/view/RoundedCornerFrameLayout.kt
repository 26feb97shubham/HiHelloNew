package com.app.hihlo.ui.reels.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout

/**
 * RoundedCornerFrameLayout — clips all child views (including TextureView, PlayerView,
 * ImageView, etc.) to smoothly rounded corners via both ViewOutlineProvider (hardware clipping)
 * and Canvas clipPath (canvas clipping).
 */
class RoundedCornerFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val clipPath = Path()
    private val boundsRect = RectF()

    var cornerRadius: Float = 0f
        set(value) {
            if (field != value) {
                field = value
                updateClipping()
                invalidate()
            }
        }

    /** Compatibility property matching CardView.radius */
    var radius: Float
        get() = cornerRadius
        set(value) {
            cornerRadius = value
        }

    init {
        setWillNotDraw(false)
        updateClipping()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateClipping()
    }

    private fun updateClipping() {
        if (width > 0 && height > 0) {
            clipPath.reset()
            boundsRect.set(0f, 0f, width.toFloat(), height.toFloat())
            clipPath.addRoundRect(boundsRect, cornerRadius, cornerRadius, Path.Direction.CW)
        }

        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, cornerRadius)
            }
        }
        clipToOutline = cornerRadius > 0f
    }

    override fun draw(canvas: Canvas) {
        if (cornerRadius > 0f && !clipPath.isEmpty) {
            val save = canvas.save()
            canvas.clipPath(clipPath)
            super.draw(canvas)
            canvas.restoreToCount(save)
        } else {
            super.draw(canvas)
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (cornerRadius > 0f && !clipPath.isEmpty) {
            val save = canvas.save()
            canvas.clipPath(clipPath)
            super.dispatchDraw(canvas)
            canvas.restoreToCount(save)
        } else {
            super.dispatchDraw(canvas)
        }
    }
}
