package com.app.hihlo.utils

import android.content.Context
import android.content.res.Resources
import android.util.DisplayMetrics

/**
 * App-wide size scaling that matches the intuit sdp/ssp libraries used in the XML layouts.
 *
 * sdp/ssp scale every size by (smallest screen width bucket / 300dp). The old dp/sp values were
 * converted with N / [CALIBRATION] (rounded), so a 390-419dp wide phone (factor 1.3) looks the same
 * as before, smaller phones shrink and bigger screens grow.
 *
 * Kotlin code that turns dp/sp numbers into pixels goes through [DisplayMetrics.uiDensity] or
 * [UiScale.factor], so code-built views scale together with the layouts.
 */
object UiScale {
    /** sdp factor of the 390-419dp bucket, the screen size the current design was made on. */
    const val CALIBRATION = 1.3f

    @Volatile
    private var cached = 0f

    /** Call once from Application.onCreate. */
    fun init(context: Context) {
        cached = compute(context.applicationContext.resources)
    }

    /** Multiplier for a dp or sp value written for the reference phone. 1.0 on 390-419dp phones. */
    fun factor(): Float {
        if (cached == 0f) return 1f
        return cached
    }

    /** Same as [factor], computing it from [res] if [init] did not run yet. */
    fun factor(res: Resources): Float {
        if (cached == 0f) cached = compute(res)
        return cached
    }

    /** dp value (as written for the reference phone) to pixels, scaled like @dimen/_Nsdp. */
    fun dp(res: Resources, value: Float): Float = value * res.displayMetrics.density * factor(res)

    private fun compute(res: Resources): Float = try {
        val sdp300 = res.getDimension(com.intuit.sdp.R.dimen._300sdp)
        val f = sdp300 / (300f * res.displayMetrics.density) / CALIBRATION
        if (f.isFinite() && f > 0f) f else 1f
    } catch (_: Resources.NotFoundException) {
        1f
    }
}

/** Pixels per scaled dp: use in place of [DisplayMetrics.density] for UI sizes. */
val DisplayMetrics.uiDensity: Float
    get() = density * UiScale.factor()
