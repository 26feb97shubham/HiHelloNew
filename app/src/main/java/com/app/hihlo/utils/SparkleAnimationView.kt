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
import android.view.animation.DecelerateInterpolator
import kotlin.math.cos
import kotlin.math.sin

/**
 * Lightweight Twitter (X) style sparkling burst animation view.
 * Draws an expanding fading ring and 14 sparkling colorful dots bursting outward.
 */
class SparkleAnimationView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private var progress = 0f
    private var animator: ValueAnimator? = null
    private val dp = context.resources.displayMetrics.uiDensity

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    // 7 primary angles + 7 secondary offset angles
    private val primaryAngles = (0 until 7).map { it * (360f / 7f) }
    private val secondaryAngles = primaryAngles.map { it + (360f / 14f) }

    // Color palette for sparkles (hot pink, gold, violet, coral)
    private val colorsPrimary = intArrayOf(
        Color.parseColor("#FF1493"), // Deep Pink
        Color.parseColor("#FFB300"), // Amber Gold
        Color.parseColor("#E040FB"), // Electric Violet
        Color.parseColor("#FF4081"), // Pink Accent
        Color.parseColor("#FFD700"), // Gold
        Color.parseColor("#FF1744"), // Red Pink
        Color.parseColor("#FF6D00")  // Deep Orange
    )

    private val colorsSecondary = intArrayOf(
        Color.parseColor("#FFB300"),
        Color.parseColor("#FF4081"),
        Color.parseColor("#FFD700"),
        Color.parseColor("#E040FB"),
        Color.parseColor("#FF6D00"),
        Color.parseColor("#FF1493"),
        Color.parseColor("#FF80AB")
    )

    fun play() {
        animator?.cancel()
        progress = 0f
        visibility = VISIBLE

        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 550
            interpolator = DecelerateInterpolator()
            addUpdateListener { va ->
                progress = va.animatedValue as Float
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    progress = 0f
                    visibility = GONE
                    invalidate()
                }
            })
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (progress <= 0f || progress >= 1f) return

        val cx = width / 2f
        val cy = height / 2f

        drawRing(canvas, cx, cy)
        drawDots(canvas, cx, cy)
    }

    private fun drawRing(canvas: Canvas, cx: Float, cy: Float) {
        // Ring expands from 4dp to 22dp between 0% and 55%
        val ringPhase = (progress / 0.55f).coerceIn(0f, 1f)
        if (ringPhase >= 1f) return

        val radius = (4f + 18f * ringPhase) * dp
        val strokeW = (3.5f * (1f - ringPhase)) * dp
        val alpha = ((1f - ringPhase) * 255).toInt()

        ringPaint.strokeWidth = strokeW
        ringPaint.color = Color.argb(alpha, 233, 30, 99) // #E91E63
        canvas.drawCircle(cx, cy, radius, ringPaint)
    }

    private fun drawDots(canvas: Canvas, cx: Float, cy: Float) {
        // Dots burst outward between 15% and 100%
        val dotPhase = ((progress - 0.15f) / 0.85f).coerceIn(0f, 1f)
        if (dotPhase <= 0f || dotPhase >= 1f) return

        val maxPrimaryDist = 24f * dp
        val maxSecondaryDist = 18f * dp
        val curPrimaryDist = maxPrimaryDist * dotPhase
        val curSecondaryDist = maxSecondaryDist * dotPhase
        val alpha = ((1f - dotPhase) * 255).toInt()
        val basePrimaryRadius = (3.2f * (1f - dotPhase * 0.7f)) * dp
        val baseSecondaryRadius = (2.2f * (1f - dotPhase * 0.7f)) * dp

        // Primary sparkles
        primaryAngles.forEachIndexed { i, angle ->
            val rad = Math.toRadians(angle.toDouble())
            val c = colorsPrimary[i % colorsPrimary.size]
            dotPaint.color = Color.argb(alpha, Color.red(c), Color.green(c), Color.blue(c))
            canvas.drawCircle(
                cx + (curPrimaryDist * cos(rad)).toFloat(),
                cy + (curPrimaryDist * sin(rad)).toFloat(),
                basePrimaryRadius,
                dotPaint
            )
        }

        // Secondary smaller sparkles
        secondaryAngles.forEachIndexed { i, angle ->
            val rad = Math.toRadians(angle.toDouble())
            val c = colorsSecondary[i % colorsSecondary.size]
            dotPaint.color = Color.argb((alpha * 0.85f).toInt(), Color.red(c), Color.green(c), Color.blue(c))
            canvas.drawCircle(
                cx + (curSecondaryDist * cos(rad)).toFloat(),
                cy + (curSecondaryDist * sin(rad)).toFloat(),
                baseSecondaryRadius,
                dotPaint
            )
        }
    }
}
