package com.app.hihlo.utils

import android.content.Context
import android.widget.ImageView
import com.app.hihlo.R

/**
 * Hihlo Premium (Ajay screenshots 2026-12-16): two plans, Hihlo Plus and Hihlo Pro.
 *
 * NOT LIVE: there is no subscription backend and no billing for it yet (Razorpay is only used
 * for coin recharges). Until the backend exists:
 *  - [READY] is false, the Get button / Manage / Restore say "coming soon", nothing is charged.
 *  - [current] is always NONE, so the drawer banner shows "Hihlo Premium / Upgrade" and nobody
 *    gets a white / green tick.
 *
 * What the backend needs to send (then flip READY and fill [current] / [tierOf]):
 *  - plans + prices (or Play Billing product ids), a purchase / verify call,
 *  - on the logged-in profile: subscription tier (none / plus / pro) and the renew date,
 *  - on every user object shown with a name tick: the tier, so Plus = white tick, Pro = green.
 * The prices and benefits on the page are copied from Ajay's screenshots.
 */
object Premium {

    /** Subscription backend + billing live? */
    const val READY = false

    enum class Tier { NONE, PLUS, PRO }

    data class State(val tier: Tier, val renewsOn: String?)

    /** The logged-in user's subscription. Always NONE until the backend sends it. */
    fun current(@Suppress("UNUSED_PARAMETER") context: Context): State =
        if (!READY) State(Tier.NONE, null) else State(Tier.NONE, null)

    /** Tier from a server value ("plus" / "pro" / 1 / 2); NONE while not live. */
    fun tierOf(raw: Any?): Tier {
        if (!READY) return Tier.NONE
        return when (raw?.toString()?.trim()?.lowercase()) {
            "plus", "1" -> Tier.PLUS
            "pro", "2" -> Tier.PRO
            else -> Tier.NONE
        }
    }

    /**
     * Name tick for a subscriber: Plus = white tick, Pro = green tick (Ajay 2026-12-16).
     * Returns false (and leaves the view alone) for NONE, so the normal blue verified tick logic
     * stays in charge. Ready for when tiers arrive; nothing calls it with a real tier yet.
     */
    fun applyNameTick(view: ImageView, tier: Tier): Boolean {
        val res = when (tier) {
            Tier.PLUS -> R.drawable.ic_pm_badge_white
            Tier.PRO -> R.drawable.ic_pm_badge_green
            Tier.NONE -> return false
        }
        view.setImageResource(res)
        view.visibility = android.view.View.VISIBLE
        return true
    }

    fun comingSoon(context: Context, what: String = "Hihlo Premium") {
        android.widget.Toast.makeText(
            context, "$what is coming soon. Payments are not live yet.", android.widget.Toast.LENGTH_SHORT
        ).show()
    }
}
