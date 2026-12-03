package com.app.hihlo.utils

import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import com.app.hihlo.R

object LikeButtonSparkleHelper {

    /**
     * Plays the celebratory sparkling pop animation right on the like button in place.
     * Spring overshoot pop with smooth expansion and particle sparkles.
     */
    fun animateLike(imageView: ImageView, sparkleView: SparkleAnimationView? = null) {
        imageView.animate().cancel()
        imageView.translationY = 0f
        imageView.scaleX = 0.2f
        imageView.scaleY = 0.2f
        imageView.rotation = -15f
        imageView.setImageResource(R.drawable.ic_heart_filled_pink)
        imageView.drawable?.mutate()?.alpha = 255
        imageView.alpha = 1f

        // Play particle sparkles behind the heart
        sparkleView?.play()

        // Spring overshoot pop from 0.2 -> 1.45 -> 1.0 with rotation back to 0
        imageView.animate()
            .scaleX(1.45f)
            .scaleY(1.45f)
            .rotation(0f)
            .setDuration(240)
            .setInterpolator(OvershootInterpolator(4f))
            .withEndAction {
                imageView.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .setDuration(120)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
            }
            .start()
    }

    /**
     * Smooth subtle shrink-and-settle on unlike.
     */
    fun animateUnlike(imageView: ImageView) {
        imageView.animate().cancel()
        imageView.translationY = 0f
        imageView.scaleX = 0.75f
        imageView.scaleY = 0.75f
        imageView.rotation = 0f
        imageView.setImageResource(R.drawable.ic_heart_outline_white)
        imageView.drawable?.mutate()?.alpha = 255
        imageView.alpha = 1f

        imageView.animate()
            .scaleX(1.0f)
            .scaleY(1.0f)
            .setDuration(160)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }
}
