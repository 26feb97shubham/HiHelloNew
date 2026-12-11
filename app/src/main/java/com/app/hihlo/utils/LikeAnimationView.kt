package com.app.hihlo.utils

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.app.hihlo.R
import kotlin.math.cos
import kotlin.math.sin

/**
 * Draws an X (Twitter/Instagram)-style heart-like burst animation at any (x, y) position.
 *
 * Animation timeline (progress 0→1, duration 750ms):
 *   0.00 – 0.30 : Heart pops in, scaling 0 → 1.5×
 *   0.25 – 0.45 : Heart bounces back to 1.0× (overshoot settle)
 *   0.25 – 0.70 : Ring circle expands outward and fades
 *   0.30 – 0.85 : Radial dots burst outward and fade
 *   0.75 – 1.00 : Heart fades out
 */
class LikeAnimationView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : View(context, attrs, defStyle) {

    // ── state ──────────────────────────────────────────────────────────────────
    private var tapX = 0f
    private var tapY = 0f
    private var progress = 0f
    private var animator: ValueAnimator? = null

    // ── resources ──────────────────────────────────────────────────────────────
    private val heartDrawable = ContextCompat.getDrawable(context, R.drawable.ic_heart_filled_pink)?.mutate()
    private val dp = context.resources.displayMetrics.uiDensity

    // ── paints ─────────────────────────────────────────────────────────────────
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    // 7 primary dots + 7 secondary half-size dots between them
    private val primaryAngles  = (0 until 7).map { it * (360f / 7f) }
    private val secondaryAngles = primaryAngles.map { it + (360f / 14f) }

    // ── public API ─────────────────────────────────────────────────────────────
    /** Start the burst animation centred on [x], [y] (coords relative to this view). */
    fun playAt(x: Float = -1f, y: Float = -1f) {
        if (width == 0 || height == 0) {
            post {
                val targetX = if (x >= 0f) x else width / 2f
                val targetY = if (y >= 0f) y else height / 2f
                startBurst(targetX, targetY)
            }
            return
        }
        val targetX = if (x >= 0f) x else width / 2f
        val targetY = if (y >= 0f) y else height / 2f
        startBurst(targetX, targetY)
    }

    private fun startBurst(x: Float, y: Float) {
        animator?.cancel()
        tapX = x
        tapY = y
        progress = 0f

        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 750
            addUpdateListener { va ->
                progress = va.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    progress = 0f
                    invalidate()
                }
            })
            start()
        }
    }

    // ── drawing ────────────────────────────────────────────────────────────────
    override fun onDraw(canvas: Canvas) {
        if (progress <= 0f) return

        drawRing(canvas)
        drawDots(canvas)
        drawHeart(canvas)
    }

    private fun drawHeart(canvas: Canvas) {
        // Scale: 0 → 1.5 over first 30%, then 1.5 → 1.0 by 50%, hold, fade after 75%
        val scale = when {
            progress < 0.30f -> (progress / 0.30f) * 1.5f
            progress < 0.50f -> 1.5f - ((progress - 0.30f) / 0.20f) * 0.5f
            progress < 0.75f -> 1.0f
            else             -> 1.0f - ((progress - 0.75f) / 0.25f)
        }.coerceAtLeast(0f)

        val alpha = when {
            progress < 0.10f -> progress / 0.10f
            progress < 0.75f -> 1.0f
            else             -> 1.0f - ((progress - 0.75f) / 0.25f)
        }.coerceIn(0f, 1f)

        if (scale <= 0f || alpha <= 0f) return

        val size = 85f * dp * scale
        val hw = (size / 2).toInt()
        heartDrawable?.setBounds(
            (tapX - hw).toInt(), (tapY - hw).toInt(),
            (tapX + hw).toInt(), (tapY + hw).toInt()
        )
        heartDrawable?.alpha = (255 * alpha).toInt()
        heartDrawable?.draw(canvas)
    }

    private fun drawRing(canvas: Canvas) {
        // Ring appears at 25%, expands and fades by 70%
        val phase = ((progress - 0.25f) / 0.45f).coerceIn(0f, 1f)
        if (phase <= 0f || phase >= 1f) return

        val radius = (18f + 60f * phase) * dp
        val strokeW = (10f - 7f * phase) * dp
        val alpha   = ((1f - phase) * 255f).toInt()

        ringPaint.strokeWidth = strokeW
        ringPaint.color = Color.argb(alpha, 233, 30, 99)   // Material Pink 600
        canvas.drawCircle(tapX, tapY, radius, ringPaint)
    }

    private fun drawDots(canvas: Canvas) {
        // Dots appear at 30%, reach 75 dp, fade by 85%
        val phase = ((progress - 0.30f) / 0.55f).coerceIn(0f, 1f)
        if (phase <= 0f || phase >= 1f) return

        val maxDist  = 75f * dp
        val curDist  = maxDist * phase
        val alpha    = ((1f - phase) * 255f).toInt()
        val baseRad  = (7f - 4f * phase) * dp          // shrinks as they fly out

        // Primary dots — hot pink & light pink alternating
        primaryAngles.forEachIndexed { i, angle ->
            val rad = Math.toRadians(angle.toDouble())
            dotPaint.color = if (i % 2 == 0)
                Color.argb(alpha, 233, 30,  99)   // hot pink
            else
                Color.argb(alpha, 255, 182, 193)  // light pink
            canvas.drawCircle(
                tapX + (curDist * cos(rad)).toFloat(),
                tapY + (curDist * sin(rad)).toFloat(),
                baseRad, dotPaint
            )
        }

        // Secondary (smaller, gold/orange) dots in between
        secondaryAngles.forEach { angle ->
            val rad = Math.toRadians(angle.toDouble())
            val dist = curDist * 0.70f
            dotPaint.color = Color.argb((alpha * 0.75f).toInt(), 255, 165, 0)  // gold
            canvas.drawCircle(
                tapX + (dist * cos(rad)).toFloat(),
                tapY + (dist * sin(rad)).toFloat(),
                baseRad * 0.55f, dotPaint
            )
        }
    }
}
