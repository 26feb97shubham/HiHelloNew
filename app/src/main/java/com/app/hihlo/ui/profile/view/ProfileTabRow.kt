package com.app.hihlo.ui.profile.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.util.AttributeSet
import android.widget.LinearLayout
import androidx.core.view.children
import androidx.core.view.isVisible

/**
 * The icons Posts / Clips / Reposts / Saved on a profile, with one grey pill behind the chosen
 * one (Ajay 2026-12-28 screenshots, replaces the pink icon and line). The pill follows the finger
 * from icon to icon ([position]); the icons stand still. Cells that are gone (Saved on someone
 * else's profile) don't count.
 *
 * Measured on his 738px-wide shot (1sdp = 2.46px): pill 57 x 26sdp, #5E5F64 to #39393E.
 */
class ProfileTabRow @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    private val sdp = resources.getDimension(com.intuit.sdp.R.dimen._1sdp)
    private val pillWidth = 57f * sdp
    private val pillHeight = 26f * sdp
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** 1f = on the second icon, 1.5f = half way between the second and the third. */
    var position = 0f
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    init {
        setWillNotDraw(false)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        val top = pillCentre() - pillHeight / 2f
        paint.shader = LinearGradient(
            0f, top, 0f, top + pillHeight, 0xFF5E5F64.toInt(), 0xFF39393E.toInt(), Shader.TileMode.CLAMP
        )
    }

    /** Middle of the icons. */
    private fun pillCentre(): Float {
        val cell = getChildAt(0) as? android.view.ViewGroup ?: return height / 2f
        val icon = cell.getChildAt(0) ?: return height / 2f
        return cell.top + (icon.top + icon.bottom) / 2f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val centres = children.filter { it.isVisible }.map { (it.left + it.right) / 2f }.toList()
        if (centres.isEmpty()) return
        val at = position.coerceIn(0f, centres.lastIndex.toFloat())
        val from = centres[at.toInt()]
        val to = centres[(at.toInt() + 1).coerceAtMost(centres.lastIndex)]
        val x = from + (to - from) * (at - at.toInt())
        val y = pillCentre()
        canvas.drawRoundRect(
            x - pillWidth / 2f, y - pillHeight / 2f, x + pillWidth / 2f, y + pillHeight / 2f,
            pillHeight / 2f, pillHeight / 2f, paint
        )
    }
}
