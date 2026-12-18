package com.app.hihlo.imageVideoConverter

import com.app.hihlo.utils.uiDensity
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.Log
import android.util.LruCache
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.core.content.res.ResourcesCompat
import com.app.hihlo.R
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Instagram-style video trimmer.
 *
 * Layout, top to bottom (see the design Ajay shared):
 *  - "Total 2:30"   [Selected 0:50]   "Max 1:00"
 *  - time bubbles above the two handles (start / end of the selection)
 *  - a frame strip with a white selection window; outside it is dimmed and
 *    the selected length is written inside it.
 *
 * Works for any length of video (hours too):
 *  - the strip shows at most [maxTrimDurationMs] x 2.5 at a time and scrolls
 *    for longer videos, so the window never gets too thin to grab;
 *  - frames are loaded lazily, only for the part of the strip on screen, at
 *    thumbnail size (getScaledFrameAtTime), into a memory-bounded cache.
 *    The old code decoded one full-size frame for every 50dp of the whole
 *    video up front (1000+ frames for a 3 hour video), which ran out of memory.
 *
 * Touch:
 *  - drag a handle: trim that side (the other side follows if the max is hit);
 *  - drag inside the window: move the whole selection anywhere;
 *  - drag outside the window: scroll the strip, the selection moves with it;
 *  - tap inside the window: seek; long press + drag: scrub.
 */
@SuppressLint("ViewConstructor")
class VideoTrimmerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = context.resources.displayMetrics.uiDensity
    private fun dp(v: Float) = v * density

    // ── Geometry (dp) ──────────────────────────────────────────────────────
    private val headerH = dp(32f)
    private val bubbleH = dp(24f)
    private val pointerH = dp(5f)
    private val bubbleTop = headerH + dp(12f)
    private val stripTopY = bubbleTop + bubbleH + pointerH + dp(4f)
    private val frameExtra = dp(3f)          // window frame sticks out above/below the strip

    /** Top of the picture strip's white frame, in px from this view's top (the Post trim card ends just above it). */
    val stripFrameTop: Float get() = stripTopY - frameExtra
    private val handleW = dp(12f)
    private val frameCorner = dp(8f)
    private val stripCorner = dp(8f)
    private val slotWidthPx = dp(40f)
    private val edgeScrollZone = dp(28f)

    private val minDurationMs = 1000L
    private var maxTrimDurationMs = 150_000L  // 2:30 minutes

    // ── Time state (the source of truth; pixels are derived from it) ────────
    private var videoDurationMs = 0L
    private var startMs = 0L
    private var endMs = 0L
    private var scrollMs = 0L                // time at the strip's left edge
    private var progressMs = 0L

    // ── Touch state ────────────────────────────────────────────────────────
    private enum class Drag { NONE, LEFT, RIGHT, WINDOW, STRIP, PROGRESS }

    private var drag = Drag.NONE
    private var pendingTap = false
    private var downX = 0f
    private var downY = 0f
    private var lastTouchX = 0f
    private var grabOffsetMs = 0L

    private val longPressHandler = Handler(Looper.getMainLooper())
    private val longPressRunnable = Runnable {
        if (pendingTap) {
            pendingTap = false
            drag = Drag.PROGRESS
            scrubTo(lastTouchX)
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            invalidate()
        }
    }

    private var autoScrollDir = 0
    private val autoScrollRunnable = object : Runnable {
        override fun run() {
            if (autoScrollDir == 0 || drag == Drag.NONE) return
            val stepMs = (dp(6f) / pxPerMs()).toLong().coerceAtLeast(1L)
            val old = scrollMs
            scrollMs = (scrollMs + autoScrollDir * stepMs).safeIn(0L, maxScrollMs())
            if (scrollMs == old) {
                autoScrollDir = 0
                return
            }
            applyDrag(lastTouchX)
            invalidate()
            postOnAnimation(this)
        }
    }

    private var trimListener: ((Long, Long) -> Unit)? = null
    private var scrubListener: ((Long) -> Unit)? = null

    // ── Paints ─────────────────────────────────────────────────────────────
    private val semibold: Typeface? = try {
        ResourcesCompat.getFont(context, R.font.app_font_semibold)
    } catch (e: Exception) { null }
    private val bold: Typeface? = try {
        ResourcesCompat.getFont(context, R.font.app_font_bold)
    } catch (e: Exception) { null }

    private val accent = Color.parseColor("#FF4FA3")
    private val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = dp(14f)
        typeface = semibold
    }
    private val headerAccentPaint = Paint(headerPaint).apply { color = accent }
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#5A0A33") }
    private val placeholderPaint = Paint().apply { color = Color.parseColor("#262626") }
    private val dimPaint = Paint().apply { color = Color.parseColor("#8C000000") }
    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val gripPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#555555")
        strokeWidth = dp(2.5f)
        strokeCap = Paint.Cap.ROUND
    }
    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val bubbleTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = dp(12f)
        typeface = semibold
    }
    private val centerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = dp(14f)
        typeface = bold
        setShadowLayer(dp(3f), 0f, dp(1f), Color.parseColor("#AA000000"))
    }
    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        strokeWidth = dp(3f)
        strokeCap = Paint.Cap.ROUND
        setShadowLayer(dp(2f), 0f, 0f, Color.parseColor("#88000000"))
    }
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    // Reused objects (no allocations while drawing)
    private val stripRect = RectF()
    private val stripClip = Path()
    private val framePath = Path()
    private val tmpRect = RectF()
    private val srcRect = Rect()
    private val bubbleL = RectF()
    private val bubbleR = RectF()
    private val pointerPath = Path()

    fun setMaxTrimDurationMs(durationMs: Long) {
        maxTrimDurationMs = durationMs.coerceAtLeast(minDurationMs)
        if (videoDurationMs > 0) {
            if (endMs - startMs > allowedTrimDuration()) endMs = startMs + allowedTrimDuration()
            onGeometryChanged()
        }
    }

    fun setVideoUri(uri: Uri, durationMs: Long) {
        videoDurationMs = durationMs.coerceAtLeast(0L)
        startMs = 0L
        endMs = allowedTrimDuration()
        scrollMs = 0L
        progressMs = 0L
        frameUri = uri
        retrieverFailed = false
        onGeometryChanged()
        // Not laid out yet is fine: everything is time based and frames load
        // from onDraw once the strip has a size.
        post { trimListener?.invoke(startMs, endMs) }
    }

    fun setOnTrimChangedListener(listener: (Long, Long) -> Unit) {
        trimListener = listener
    }

    fun setOnScrubChangedListener(listener: (Long) -> Unit) {
        scrubListener = listener
    }

    /** Starts with this part selected (trimming a clip again keeps its last trim). */
    fun setSelection(start: Long, end: Long) {
        if (videoDurationMs <= 0) return
        val s0 = start.coerceIn(0L, videoDurationMs)
        val e0 = end.coerceIn(s0, videoDurationMs)
        if (e0 - s0 < minDurationMs) return
        startMs = s0
        endMs = minOf(e0, s0 + allowedTrimDuration())
        progressMs = startMs
        scrollMs = (startMs - (spanMs() - (endMs - startMs)) / 2).coerceIn(0L, maxOf(0L, maxScrollMs()))
        onGeometryChanged()
        invalidate()
        trimListener?.invoke(startMs, endMs)
    }

    fun getTrimStartMs(): Long = startMs
    fun getTrimEndMs(): Long = endMs

    fun updateProgress(currentMs: Long) {
        if (videoDurationMs <= 0 || drag == Drag.PROGRESS) return
        val safe = currentMs.safeIn(startMs, endMs)
        if (safe == progressMs) return
        progressMs = safe
        invalidate()
    }

    // ── Time <-> pixels ────────────────────────────────────────────────────

    private fun stripLeft() = handleW
    private fun stripRight() = max(stripLeft() + 1f, width - handleW)
    private fun stripW() = stripRight() - stripLeft()
    private fun stripBottomY() = max(stripTopY + dp(24f), height - frameExtra)

    /** How much video the strip shows at once. */
    private fun spanMs(): Long {
        if (videoDurationMs <= 0) return 1L
        return min(videoDurationMs, maxTrimDurationMs * 5 / 2).coerceAtLeast(1L)
    }

    private fun maxScrollMs() = max(0L, videoDurationMs - spanMs())
    private fun pxPerMs(): Float = stripW() / spanMs().toFloat()
    private fun timeToX(t: Long): Float = stripLeft() + (t - scrollMs) * pxPerMs()
    private fun xToTime(x: Float): Long =
        (scrollMs + ((x - stripLeft()) / pxPerMs()).toLong()).safeIn(0L, videoDurationMs)

    private fun minSelectionMs(): Long =
        min(videoDurationMs, max(minDurationMs, (dp(6f) / pxPerMs()).toLong()))

    private fun allowedTrimDuration(): Long = min(videoDurationMs, maxTrimDurationMs)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        onGeometryChanged()
    }

    /** Width, duration or max changed: keep the selection on screen, reload frames. */
    private fun onGeometryChanged() {
        if (videoDurationMs > 0) {
            if (startMs < scrollMs || endMs > scrollMs + spanMs()) {
                // Centre the selection in the strip.
                val sel = endMs - startMs
                scrollMs = (startMs - (spanMs() - sel) / 2).safeIn(0L, maxScrollMs())
            } else {
                scrollMs = scrollMs.safeIn(0L, maxScrollMs())
            }
        }
        resetFrames()
        invalidate()
    }

    // ── Drawing ────────────────────────────────────────────────────────────

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0 || videoDurationMs <= 0) return

        val sTop = stripTopY
        val sBottom = stripBottomY()
        stripRect.set(stripLeft(), sTop, stripRight(), sBottom)

        drawHeader(canvas)

        // Strip (rounded), frames, dim outside the window
        canvas.save()
        stripClip.reset()
        stripClip.addRoundRect(stripRect, stripCorner, stripCorner, Path.Direction.CW)
        canvas.clipPath(stripClip)
        canvas.drawRect(stripRect, placeholderPaint)
        drawFrames(canvas, sTop, sBottom)
        val wl = timeToX(startMs)
        val wr = timeToX(endMs)
        if (wl > stripRect.left) canvas.drawRect(stripRect.left, sTop, wl, sBottom, dimPaint)
        if (wr < stripRect.right) canvas.drawRect(wr, sTop, stripRect.right, sBottom, dimPaint)
        canvas.restore()

        drawWindow(canvas, wl, wr, sTop, sBottom)
        drawProgress(canvas, wl, wr, sTop, sBottom)
        drawCenterLabel(canvas, wl, wr, sBottom)
        drawBubbles(canvas, wl, wr)
    }

    private fun drawHeader(canvas: Canvas) {
        val baseline = headerH / 2f - (headerPaint.descent() + headerPaint.ascent()) / 2f

        // Total (left)
        val totalLabel = "Total "
        val totalValue = formatMs(videoDurationMs)
        canvas.drawText(totalLabel, 0f, baseline, headerPaint)
        canvas.drawText(totalValue, headerPaint.measureText(totalLabel), baseline, headerPaint)

        // Max (right)
        val maxText = "Max " + formatMs(maxTrimDurationMs)
        canvas.drawText(maxText, width - headerPaint.measureText(maxText), baseline, headerPaint)

        // Selected pill (centre)
        val selLabel = "Selected "
        val selValue = formatMs(endMs - startMs)
        val textW = headerPaint.measureText(selLabel) + headerAccentPaint.measureText(selValue)
        val padH = dp(14f)
        val pillW = textW + padH * 2
        val left = (width - pillW) / 2f
        tmpRect.set(left, 0f, left + pillW, headerH)
        canvas.drawRoundRect(tmpRect, headerH / 2f, headerH / 2f, pillPaint)
        canvas.drawText(selLabel, left + padH, baseline, headerPaint)
        canvas.drawText(selValue, left + padH + headerPaint.measureText(selLabel), baseline, headerAccentPaint)
    }

    private fun drawFrames(canvas: Canvas, top: Float, bottom: Float) {
        val slotMs = currentSlotMs()
        if (slotMs <= 0L) return
        val first = floor(scrollMs.toDouble() / slotMs).toInt().coerceAtLeast(0)
        val last = ceil((scrollMs + spanMs()).toDouble() / slotMs).toInt()
            .coerceAtMost(slotCount() - 1)
        val slotH = bottom - top
        for (i in first..last) {
            val l = timeToX(i * slotMs)
            val r = timeToX((i + 1) * slotMs)
            val bmp = frameCache.get(i) ?: continue
            tmpRect.set(l, top, r, bottom)
            centerCropSrc(bmp, (r - l) / slotH)
            canvas.drawBitmap(bmp, srcRect, tmpRect, bitmapPaint)
        }
        // Ask for the visible frames first, plus a few either side.
        requestFrames(max(0, first - 4), min(slotCount() - 1, last + 4))
    }

    private fun centerCropSrc(bmp: Bitmap, destAspect: Float) {
        val bw = bmp.width
        val bh = bmp.height
        if (bw <= 0 || bh <= 0 || destAspect <= 0f) {
            srcRect.set(0, 0, bw, bh)
            return
        }
        if (bw.toFloat() / bh > destAspect) {
            val w = (bh * destAspect).toInt().coerceIn(1, bw)
            val l = (bw - w) / 2
            srcRect.set(l, 0, l + w, bh)
        } else {
            val h = (bw / destAspect).toInt().coerceIn(1, bh)
            val t = (bh - h) / 2
            srcRect.set(0, t, bw, t + h)
        }
    }

    private fun drawWindow(canvas: Canvas, wl: Float, wr: Float, sTop: Float, sBottom: Float) {
        val outerL = wl - handleW
        val outerR = wr + handleW
        val outerT = sTop - frameExtra
        val outerB = sBottom + frameExtra
        framePath.reset()
        framePath.fillType = Path.FillType.EVEN_ODD
        tmpRect.set(outerL, outerT, outerR, outerB)
        framePath.addRoundRect(tmpRect, frameCorner, frameCorner, Path.Direction.CW)
        if (wr - wl > 1f) {
            tmpRect.set(wl, sTop, wr, sBottom)
            framePath.addRoundRect(tmpRect, dp(3f), dp(3f), Path.Direction.CW)
        }
        canvas.drawPath(framePath, framePaint)

        // Grips
        val cy = (sTop + sBottom) / 2f
        val gl = dp(8f)
        val lx = wl - handleW / 2f
        val rx = wr + handleW / 2f
        canvas.drawLine(lx, cy - gl, lx, cy + gl, gripPaint)
        canvas.drawLine(rx, cy - gl, rx, cy + gl, gripPaint)
    }

    private fun drawProgress(canvas: Canvas, wl: Float, wr: Float, sTop: Float, sBottom: Float) {
        if (wr - wl < dp(4f)) return
        val pad = dp(2f)
        val x = timeToX(progressMs).safeIn(wl + pad, wr - pad)
        canvas.drawLine(x, sTop + pad, x, sBottom - pad, progressPaint)
    }

    private fun drawCenterLabel(canvas: Canvas, wl: Float, wr: Float, sBottom: Float) {
        val text = formatMs(endMs - startMs)
        val tw = centerTextPaint.measureText(text)
        if (wr - wl < tw + dp(10f)) return
        val cx = ((wl + wr) / 2f).safeIn(stripLeft() + tw / 2f, stripRight() - tw / 2f)
        canvas.drawText(text, cx - tw / 2f, sBottom - dp(8f), centerTextPaint)
    }

    private fun drawBubbles(canvas: Canvas, wl: Float, wr: Float) {
        if (drag == Drag.PROGRESS) {
            val x = timeToX(progressMs).safeIn(wl, wr)
            layoutBubble(bubbleL, formatMs(progressMs), x)
            clampBubble(bubbleL)
            drawBubble(canvas, bubbleL, formatMs(progressMs), x)
            return
        }
        val lx = wl - handleW / 2f
        val rx = wr + handleW / 2f
        val lText = formatMs(startMs)
        val rText = formatMs(endMs)
        layoutBubble(bubbleL, lText, lx)
        layoutBubble(bubbleR, rText, rx)
        // Keep the two bubbles from overlapping.
        val gap = dp(4f)
        if (bubbleL.right + gap > bubbleR.left) {
            val mid = (lx + rx) / 2f
            bubbleL.offset(mid - gap / 2f - bubbleL.right, 0f)
            bubbleR.offset(mid + gap / 2f - bubbleR.left, 0f)
        }
        clampBubble(bubbleL)
        clampBubble(bubbleR)
        if (bubbleL.right + gap > bubbleR.left) {
            // Clamped into each other at an edge: push the other one back.
            if (bubbleL.left <= 0.5f) bubbleR.offsetTo(bubbleL.right + gap, bubbleR.top)
            else bubbleL.offsetTo(bubbleR.left - gap - bubbleL.width(), bubbleL.top)
        }
        drawBubble(canvas, bubbleL, lText, lx)
        drawBubble(canvas, bubbleR, rText, rx)
    }

    private fun layoutBubble(out: RectF, text: String, centerX: Float) {
        val w = bubbleTextPaint.measureText(text) + dp(20f)
        out.set(centerX - w / 2f, bubbleTop, centerX + w / 2f, bubbleTop + bubbleH)
    }

    private fun clampBubble(r: RectF) {
        if (r.left < 0f) r.offset(-r.left, 0f)
        if (r.right > width) r.offset(width - r.right, 0f)
    }

    private fun drawBubble(canvas: Canvas, r: RectF, text: String, pointerX: Float) {
        canvas.drawRoundRect(r, bubbleH / 2f, bubbleH / 2f, bubblePaint)
        val px = pointerX.safeIn(r.left + dp(8f), r.right - dp(8f))
        pointerPath.reset()
        pointerPath.moveTo(px - dp(5f), r.bottom - 1f)
        pointerPath.lineTo(px + dp(5f), r.bottom - 1f)
        pointerPath.lineTo(px, r.bottom + pointerH)
        pointerPath.close()
        canvas.drawPath(pointerPath, bubblePaint)
        val baseline = r.centerY() - (bubbleTextPaint.descent() + bubbleTextPaint.ascent()) / 2f
        canvas.drawText(text, r.centerX() - bubbleTextPaint.measureText(text) / 2f, baseline, bubbleTextPaint)
    }

    private fun formatMs(ms: Long): String {
        val totalSec = (ms.coerceAtLeast(0L) + 500L) / 1000L
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }

    // ── Touch ──────────────────────────────────────────────────────────────

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (videoDurationMs <= 0) return false
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x
                downY = y
                lastTouchX = x
                pendingTap = false
                longPressHandler.removeCallbacks(longPressRunnable)

                val wl = timeToX(startMs)
                val wr = timeToX(endMs)
                val reach = dp(14f)
                val dl = abs(x - (wl - handleW / 2f))
                val dr = abs(x - (wr + handleW / 2f))
                val inLeftZone = x >= wl - handleW - reach && x <= wl + reach
                val inRightZone = x >= wr - reach && x <= wr + handleW + reach
                drag = when {
                    inLeftZone && (!inRightZone || dl <= dr) -> Drag.LEFT
                    inRightZone -> Drag.RIGHT
                    x > wl && x < wr -> {
                        // Inside the window: drag moves it, tap seeks, long press scrubs.
                        grabOffsetMs = xToTime(x) - startMs
                        pendingTap = true
                        longPressHandler.postDelayed(longPressRunnable, 250L)
                        Drag.NONE
                    }
                    else -> Drag.STRIP
                }
                invalidate()
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (pendingTap && Math.hypot((x - downX).toDouble(), (y - downY).toDouble()) > dp(8f)) {
                    longPressHandler.removeCallbacks(longPressRunnable)
                    pendingTap = false
                    drag = Drag.WINDOW
                }
                if (drag == Drag.STRIP) {
                    scrollStrip(x - lastTouchX)
                } else if (drag != Drag.NONE) {
                    applyDrag(x)
                    updateAutoScroll(x)
                }
                lastTouchX = x
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                longPressHandler.removeCallbacks(longPressRunnable)
                if (event.actionMasked == MotionEvent.ACTION_UP && pendingTap) scrubTo(x)
                pendingTap = false
                drag = Drag.NONE
                stopAutoScroll()
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    /** Re-applies the current drag at [x] (also used while auto-scrolling). */
    private fun applyDrag(x: Float) {
        val cx = x.safeIn(stripLeft(), stripRight())
        val minSel = minSelectionMs()
        val maxSel = allowedTrimDuration()
        when (drag) {
            Drag.LEFT -> {
                startMs = xToTime(cx).safeIn(0L, endMs - minSel)
                if (endMs - startMs > maxSel) endMs = startMs + maxSel
                notifyTrim()
            }
            Drag.RIGHT -> {
                endMs = xToTime(cx).safeIn(startMs + minSel, videoDurationMs)
                if (endMs - startMs > maxSel) startMs = endMs - maxSel
                notifyTrim()
            }
            Drag.WINDOW -> {
                val sel = endMs - startMs
                val newStart = (xToTime(cx) - grabOffsetMs).safeIn(0L, videoDurationMs - sel)
                if (newStart != startMs) {
                    startMs = newStart
                    endMs = newStart + sel
                    notifyTrim()
                }
            }
            Drag.PROGRESS -> scrubTo(x)
            else -> Unit
        }
    }

    /** Finger dragged outside the window: scroll the strip; the window keeps its place on screen. */
    private fun scrollStrip(dx: Float) {
        if (dx == 0f) return
        val deltaMs = (-dx / pxPerMs()).toLong()
        val newScroll = (scrollMs + deltaMs).safeIn(0L, maxScrollMs())
        val applied = newScroll - scrollMs
        if (applied == 0L) return
        val sel = endMs - startMs
        scrollMs = newScroll
        startMs = (startMs + applied).safeIn(0L, videoDurationMs - sel)
        endMs = startMs + sel
        notifyTrim()
    }

    private fun scrubTo(x: Float) {
        progressMs = xToTime(x.safeIn(stripLeft(), stripRight())).safeIn(startMs, endMs)
        scrubListener?.invoke(progressMs)
    }

    private fun notifyTrim() {
        progressMs = progressMs.safeIn(startMs, endMs)
        trimListener?.invoke(startMs, endMs)
    }

    private fun updateAutoScroll(x: Float) {
        if (drag == Drag.PROGRESS) {
            stopAutoScroll()
            return
        }
        val dir = when {
            x > width - edgeScrollZone -> 1
            x < edgeScrollZone -> -1
            else -> 0
        }
        if (dir == 0) {
            stopAutoScroll()
        } else if (autoScrollDir != dir) {
            removeCallbacks(autoScrollRunnable)
            autoScrollDir = dir
            postOnAnimation(autoScrollRunnable)
        }
    }

    private fun stopAutoScroll() {
        autoScrollDir = 0
        removeCallbacks(autoScrollRunnable)
    }

    // ── Lazy, bounded frame loading ──────────────────────────────────────────

    private var frameUri: Uri? = null
    @Volatile private var generation = 0
    @Volatile private var wantFirst = 0
    @Volatile private var wantLast = -1
    @Volatile private var loadSlotMs = 0L
    @Volatile private var loadDurationMs = 0L
    @Volatile private var thumbBound = 0
    @Volatile private var retrieverFailed = false
    private val failedSlots: MutableSet<Int> = Collections.synchronizedSet(HashSet())

    /**
     * One background thread with its own retriever. A new loader is made after
     * the view is detached and attached again, so an old thread that is still
     * finishing a frame grab never shares (or releases) the new one's retriever.
     */
    private class FrameLoader {
        val executor: ExecutorService = Executors.newSingleThreadExecutor()
        val busy = AtomicBoolean(false)
        @Volatile var closed = false
        var retriever: MediaMetadataRetriever? = null   // loader thread only
        var retrieverUri: Uri? = null                   // loader thread only
    }

    private var loader: FrameLoader? = null

    /** At most 1/16 of the heap and never more than 32 MB of thumbnails. */
    private val frameCache = object : LruCache<Int, Bitmap>(
        min(32L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 16).toInt()
    ) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.byteCount
    }

    private fun currentSlotMs(): Long =
        if (width <= 0 || videoDurationMs <= 0) 0L
        else (slotWidthPx / pxPerMs()).toLong().coerceAtLeast(1L)

    private fun slotCount(): Int {
        val slotMs = currentSlotMs()
        if (slotMs <= 0L) return 0
        return ceil(videoDurationMs.toDouble() / slotMs).toInt().coerceAtLeast(1)
    }

    private fun resetFrames() {
        generation++
        frameCache.evictAll()
        failedSlots.clear()
        loadSlotMs = currentSlotMs()
        loadDurationMs = videoDurationMs
        val stripH = (stripBottomY() - stripTopY).coerceAtLeast(1f)
        // A square bound: the frame keeps its aspect and is centre-cropped when drawn.
        thumbBound = (max(slotWidthPx, stripH) * 1.5f).toInt().coerceAtLeast(64)
        wantFirst = 0
        wantLast = -1
    }

    private fun requestFrames(first: Int, last: Int) {
        if (frameUri == null || retrieverFailed || !isAttachedToWindow || last < first) return
        wantFirst = first
        wantLast = last
        if (nextMissingSlot() == null) return
        val l = loader ?: FrameLoader().also { loader = it }
        if (l.busy.compareAndSet(false, true)) {
            try {
                l.executor.execute { runLoader(l) }
            } catch (e: Exception) {
                l.busy.set(false)
            }
        }
    }

    /** Visible slots first, from the middle outwards. */
    private fun nextMissingSlot(): Int? {
        val f = wantFirst
        val l = wantLast
        if (l < f) return null
        val mid = (f + l) / 2
        for (d in 0..(l - f)) {
            val a = mid - d
            val b = mid + d + 1
            if (a >= f && frameCache.get(a) == null && !failedSlots.contains(a)) return a
            if (b <= l && frameCache.get(b) == null && !failedSlots.contains(b)) return b
        }
        return null
    }

    /** Runs on the loader's own thread. */
    private fun runLoader(l: FrameLoader) {
        try {
            while (!l.closed) {
                val r = ensureRetriever(l) ?: break
                val slot = nextMissingSlot() ?: break
                val gen = generation
                val slotMs = loadSlotMs
                val bound = thumbBound
                if (slotMs <= 0L) break
                val timeMs = min(slot * slotMs + slotMs / 2, max(0L, loadDurationMs - 1))
                val bmp = try {
                    r.getScaledFrameAtTime(
                        timeMs * 1000L,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        bound,
                        bound
                    )
                } catch (e: Throwable) {
                    Log.w("VideoTrimmerView", "frame $slot failed", e)
                    null
                }
                if (gen != generation || l.closed) continue
                if (bmp == null) {
                    failedSlots.add(slot)
                } else {
                    frameCache.put(slot, bmp)
                    postInvalidateOnAnimation()
                }
            }
        } finally {
            l.busy.set(false)
        }
        // A request that came in while we were finishing would otherwise be lost.
        if (!l.closed && nextMissingSlot() != null) postInvalidateOnAnimation()
    }

    private fun ensureRetriever(l: FrameLoader): MediaMetadataRetriever? {
        val uri = frameUri ?: return null
        l.retriever?.let { if (l.retrieverUri == uri) return it }
        try {
            l.retriever?.release()
        } catch (_: Exception) {
        }
        l.retriever = null
        return try {
            MediaMetadataRetriever().also {
                it.setDataSource(context, uri)
                l.retriever = it
                l.retrieverUri = uri
            }
        } catch (e: Exception) {
            Log.e("VideoTrimmerView", "cannot open video for frames", e)
            retrieverFailed = true
            null
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stopAutoScroll()
        longPressHandler.removeCallbacks(longPressRunnable)
        generation++
        loader?.let { l ->
            l.closed = true
            // Release on the loader thread so it never races a running frame grab.
            try {
                l.executor.execute {
                    try {
                        l.retriever?.release()
                    } catch (_: Exception) {
                    }
                    l.retriever = null
                }
            } catch (_: Exception) {
            }
            l.executor.shutdown()
        }
        loader = null
        // Bitmaps are not recycled by hand: one may still be drawn this frame.
        frameCache.evictAll()
    }
}

/**
 * coerceIn that never throws: when the range is empty (for example the bar
 * has no width yet) it returns the lower bound instead of crashing.
 */
private fun Float.safeIn(min: Float, max: Float): Float = if (max < min) min else coerceIn(min, max)

private fun Long.safeIn(min: Long, max: Long): Long = if (max < min) min else coerceIn(min, max)
