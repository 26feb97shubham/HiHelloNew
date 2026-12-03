package com.app.hihlo.ui.test.widget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Draws a lightweight animated "face landmark" mesh (dots connected by thin lines) over
 * whatever sits behind it — used on the intro screen to imply live face scanning without
 * pulling in a real ML face-detection dependency. Points gently drift so the mesh feels alive.
 */
class FaceMeshOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        style = Paint.Style.FILL
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x99FFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
    }

    // Normalized (0..1) landmark positions roughly outlining a face oval + features.
    private val basePoints: List<PointF> = buildList {
        // Jawline
        val jaw = listOf(
            0.30f to 0.30f, 0.26f to 0.42f, 0.25f to 0.55f, 0.28f to 0.67f,
            0.35f to 0.78f, 0.50f to 0.85f, 0.65f to 0.78f, 0.72f to 0.67f,
            0.75f to 0.55f, 0.74f to 0.42f, 0.70f to 0.30f
        )
        jaw.forEach { (x, y) -> add(PointF(x, y)) }
        // Eyes
        add(PointF(0.38f, 0.42f)); add(PointF(0.45f, 0.42f))
        add(PointF(0.55f, 0.42f)); add(PointF(0.62f, 0.42f))
        // Eyebrows
        add(PointF(0.36f, 0.36f)); add(PointF(0.46f, 0.35f))
        add(PointF(0.54f, 0.35f)); add(PointF(0.64f, 0.36f))
        // Nose
        add(PointF(0.50f, 0.45f)); add(PointF(0.50f, 0.55f))
        add(PointF(0.46f, 0.58f)); add(PointF(0.54f, 0.58f))
        // Mouth
        add(PointF(0.42f, 0.68f)); add(PointF(0.50f, 0.66f))
        add(PointF(0.58f, 0.68f)); add(PointF(0.50f, 0.73f))
    }

    // Edges as index pairs into basePoints, forming the mesh lines.
    private val edges: List<Pair<Int, Int>> = buildList {
        for (i in 0 until 10) add(i to i + 1) // jaw chain
        add(11 to 12); add(13 to 14) // eyes
        add(19 to 20); add(20 to 21) // nose bridge
        add(22 to 23); add(23 to 24); add(24 to 25); add(25 to 22) // mouth
        add(0 to 15); add(10 to 18) // jaw-to-brow ties
    }

    private val jitterSeeds = FloatArray(basePoints.size) { Random.nextFloat() * 1000f }
    private var phase = 0f

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 4000
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w == 0f || h == 0f) return

        val jitterAmplitude = 0.004f
        val resolved = basePoints.mapIndexed { i, p ->
            val dx = sin((phase * 2 * Math.PI + jitterSeeds[i]).toFloat()) * jitterAmplitude
            val dy = cos((phase * 2 * Math.PI + jitterSeeds[i]).toFloat()) * jitterAmplitude
            PointF((p.x + dx) * w, (p.y + dy) * h)
        }

        edges.forEach { (a, b) ->
            canvas.drawLine(resolved[a].x, resolved[a].y, resolved[b].x, resolved[b].y, linePaint)
        }
        resolved.forEach { canvas.drawCircle(it.x, it.y, 3f, dotPaint) }
    }
}
