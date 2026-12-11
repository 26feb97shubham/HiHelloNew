package com.app.hihlo.ui.repost

import android.graphics.Color
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import com.app.hihlo.R

/**
 * Instagram-style repost icon animation (Ajay 2026-12-11).
 * Repost: the arrows spin a full turn while shrinking a little; halfway the icon becomes the
 * pink "arrows + check" one, then it pops back to size. Undo: the same spin the other way and
 * the check goes away (plain white arrows).
 */
object RepostAnimator {

    val PINK: Int = Color.parseColor("#FF2D55")

    /** Draws the resting state: pink arrows with the check, or plain white arrows. */
    fun applyState(icon: ImageView, reposted: Boolean) {
        icon.setImageResource(if (reposted) R.drawable.ic_repost_checked else R.drawable.ic_clip_repost)
        // Always white, arrows and check (Ajay 2026-12-12): no red/pink when reposted.
        icon.clearColorFilter()
    }

    /**
     * Plays the spin on [icon]. [applyFinal] draws the new state; it runs at the half turn
     * (defaults to [applyState]).
     */
    fun play(icon: ImageView, reposted: Boolean, applyFinal: () -> Unit = { applyState(icon, reposted) }) {
        icon.animate().cancel()
        icon.rotation = 0f
        icon.scaleX = 1f
        icon.scaleY = 1f
        val dir = if (reposted) 1f else -1f
        icon.animate()
            .rotation(180f * dir)
            .scaleX(0.72f).scaleY(0.72f)
            .setDuration(210)
            .setInterpolator(AccelerateInterpolator())
            .withEndAction {
                applyFinal()
                icon.animate()
                    .rotation(360f * dir)
                    .scaleX(1f).scaleY(1f)
                    .setDuration(320)
                    .setInterpolator(if (reposted) OvershootInterpolator(2.6f) else DecelerateInterpolator())
                    .withEndAction { icon.rotation = 0f }
                    .start()
            }
            .start()
    }
}
