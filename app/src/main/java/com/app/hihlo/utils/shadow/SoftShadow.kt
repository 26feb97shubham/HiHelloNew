package com.app.hihlo.utils.shadow

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import android.widget.LinearLayout
import androidx.appcompat.widget.AppCompatImageView
import androidx.appcompat.widget.AppCompatTextView
import com.app.hihlo.R
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The very light grey shadow around the white icons and texts on Clips and Stories (Ajay
 * 2026-12-27, 6 screenshots). It replaces the thin dark line: it is only there while the picture
 * behind is about as white as the icon itself, and gone on every other colour.
 * How white the picture is comes from [LightBackdrop]; without one there is no shadow at all.
 */
interface SoftShadowView {
    /** 0 = no shadow, 1 = the full (still very light) shadow of a white background. */
    val shadowFade: ShadowFade
}

/** Shadow strength of one view; changes run smoothly so the shadow never pops in or out. */
class ShadowFade(private val onChange: (Float) -> Unit) {
    var strength = 0f
        private set
    private var target = 0f
    private var animator: ValueAnimator? = null

    fun to(value: Float, animate: Boolean = true) {
        val goal = value.coerceIn(0f, 1f)
        // Small changes of a moving video are not worth a redraw, reaching 0 or 1 is.
        if (goal == target || (abs(goal - target) < 0.06f && goal != 0f && goal != 1f)) return
        target = goal
        animator?.cancel()
        if (!animate) return set(goal)
        animator = ValueAnimator.ofFloat(strength, goal).apply {
            duration = 220
            addUpdateListener { set(it.animatedValue as Float) }
            start()
        }
    }

    private fun set(value: Float) {
        strength = value
        onChange(value)
    }
}

/** Blur of the shadow and how dark it gets, measured on Ajay's white screenshot. */
internal object SoftShadow {
    private const val BLUR_DP = 2.6f

    /** Darkest point right beside an icon or a bold text. */
    const val ICON_PEAK = 0.135f

    fun blurPx(view: View) = BLUR_DP * view.resources.displayMetrics.density

    /** Room the shadow needs around its icon. */
    fun marginPx(view: View) = ceil(blurPx(view) * 2f).toInt()

    fun black(alpha: Float) = Color.argb((alpha * 255).roundToInt().coerceIn(0, 255), 0, 0, 0)
}

/** White icon with the soft shadow. An icon in another colour (red heart) gets none. */
class SoftShadowImageView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : AppCompatImageView(context, attrs, defStyleAttr), SoftShadowView {

    override val shadowFade = ShadowFade { invalidate() }

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val peak = shadowPeak(attrs)
    private var mask: Bitmap? = null
    private var maskPeak = 1f
    private var maskOf: List<Any?>? = null

    override fun onDraw(canvas: Canvas) {
        if (shadowFade.strength > 0f && width > 0 && height > 0) {
            prepareMask()
            mask?.let {
                val margin = SoftShadow.marginPx(this)
                paint.color = SoftShadow.black(shadowFade.strength * peak / maskPeak)
                canvas.drawBitmap(it, -margin.toFloat(), -margin.toFloat(), paint)
            }
        }
        super.onDraw(canvas)
    }

    /** The blurred icon, made once and again only when the icon or its size changes. */
    private fun prepareMask() {
        val d: Drawable = drawable ?: run { mask = null; maskOf = null; return }
        val key = listOf(d, d.level, width, height, paddingLeft, paddingTop, imageTintList, colorFilter as ColorFilter?)
        if (key == maskOf) return
        maskOf = key
        mask = null
        val margin = SoftShadow.marginPx(this)
        val icon = Bitmap.createBitmap(width + 2 * margin, height + 2 * margin, Bitmap.Config.ARGB_8888)
        Canvas(icon).let {
            it.translate(margin.toFloat(), margin.toFloat())
            super.onDraw(it)
        }
        val pixels = IntArray(icon.width * icon.height)
        icon.getPixels(pixels, 0, icon.width, 0, 0, icon.width, icon.height)
        val solid = pixels.filter { Color.alpha(it) > 200 }
        val white = solid.isNotEmpty() && solid.count {
            minOf(Color.red(it), Color.green(it), Color.blue(it)) > 180
        } > solid.size / 2
        if (white) {
            val alpha = icon.extractAlpha()
            val blurred = Bitmap.createBitmap(icon.width, icon.height, Bitmap.Config.ALPHA_8)
            Canvas(blurred).drawBitmap(alpha, 0f, 0f, Paint().apply {
                maskFilter = BlurMaskFilter(SoftShadow.blurPx(this@SoftShadowImageView), BlurMaskFilter.Blur.NORMAL)
            })
            maskPeak = peakBeside(pixels, blurred)
            mask = blurred
            alpha.recycle()
        }
        icon.recycle()
    }

    /** Darkest shadow that shows beside the icon, so thick and thin icons end up equally light. */
    private fun peakBeside(icon: IntArray, blurred: Bitmap): Float {
        val shadow = IntArray(icon.size)
        val argb = blurred.copy(Bitmap.Config.ARGB_8888, false)
        argb.getPixels(shadow, 0, blurred.width, 0, 0, blurred.width, blurred.height)
        argb.recycle()
        var most = 0
        for (i in icon.indices) if (Color.alpha(icon[i]) < 8) most = max(most, Color.alpha(shadow[i]))
        return (most * 0.9f / 255f).coerceAtLeast(0.15f)
    }
}

/** White text with the soft shadow; an outlined pill (app:softShadowOutline) gets it as well. */
class SoftShadowTextView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = android.R.attr.textViewStyle
) : AppCompatTextView(context, attrs, defStyleAttr), SoftShadowView {

    private val peak = shadowPeak(attrs)
    private val outline = OutlineShadow.from(this, attrs)

    override val shadowFade = ShadowFade { strength ->
        if (strength <= 0f) setShadowLayer(0f, 0f, 0f, 0)
        else setShadowLayer(SoftShadow.blurPx(this), 0f, 0f, SoftShadow.black(strength * peak * TEXT_FILL))
    }

    override fun draw(canvas: Canvas) {
        outline?.draw(canvas, shadowFade.strength)
        super.draw(canvas)
    }

    private companion object {
        /** Letters cover only part of the blur, so the paint is darker than what shows. */
        const val TEXT_FILL = 2.2f
    }
}

/** Outlined pill around other views (feed name on the Clips tab). */
class SoftShadowPill @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : LinearLayout(context, attrs, defStyleAttr), SoftShadowView {

    private val outline = OutlineShadow(this)
    override val shadowFade = ShadowFade { invalidate() }

    override fun draw(canvas: Canvas) {
        outline.draw(canvas, shadowFade.strength)
        super.draw(canvas)
    }
}

/** Shadow of a fully round 1dp outline drawn by the view's own background. */
private class OutlineShadow(private val view: View) {
    private val line = view.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = line
        maskFilter = BlurMaskFilter(SoftShadow.blurPx(view), BlurMaskFilter.Blur.NORMAL)
    }

    fun draw(canvas: Canvas, strength: Float) {
        if (strength <= 0f) return
        paint.color = SoftShadow.black(strength * SoftShadow.ICON_PEAK * 3.5f)
        val r = view.height / 2f
        canvas.drawRoundRect(line / 2, line / 2, view.width - line / 2, view.height - line / 2, r, r, paint)
    }

    companion object {
        fun from(view: View, attrs: AttributeSet?): OutlineShadow? {
            val a = view.context.obtainStyledAttributes(attrs, R.styleable.SoftShadow)
            val on = a.getBoolean(R.styleable.SoftShadow_softShadowOutline, false)
            a.recycle()
            return if (on) OutlineShadow(view) else null
        }
    }
}

private fun View.shadowPeak(attrs: AttributeSet?): Float {
    val a = context.obtainStyledAttributes(attrs, R.styleable.SoftShadow)
    val peak = a.getFloat(R.styleable.SoftShadow_softShadowPeak, SoftShadow.ICON_PEAK)
    a.recycle()
    return peak
}
