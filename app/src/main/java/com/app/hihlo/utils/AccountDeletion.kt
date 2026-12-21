package com.app.hihlo.utils

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginPayload
import com.app.hihlo.ui.signUpToHome.LoginResponse

/**
 * Delete Account = 15-day restore window (Ajay 2026-12-17: "pandrah din mein restore kar sakte
 * hain"). After Delete, and on every login to an account that is waiting to be deleted, the app
 * shows ScheduledDeletionActivity (Restore my account / Delete permanently & log out) instead
 * of Home. After the 15 days the backend erases the data and the same email signs up as new.
 *
 * Where the dates come from:
 *  1. The server: delete-user-account answers accountStatus DELETE_PENDING + deletionRequestedAt /
 *     deletionScheduledAt / restoreDays (saved into the login data), and login should return the
 *     same. accountStatus ACTIVE from the server wins over anything this phone remembers.
 *  2. This phone also remembers the delete it sent (own prefs file, so log out does not wipe
 *     it), keyed by user id, for logins that don't carry the status yet.
 */
object AccountDeletion {

    const val GRACE_DAYS = 15
    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val PREFS = "hihlo_pending_deletion"

    data class Schedule(val requestedAt: Long, val deleteAt: Long) {
        fun daysLeft(now: Long = System.currentTimeMillis()): Int =
            maxOf(0, Math.ceil((deleteAt - now).toDouble() / DAY_MS).toInt())
        /** 0..1, how much of the window has passed. */
        fun passed(now: Long = System.currentTimeMillis()): Float {
            val total = (deleteAt - requestedAt).coerceAtLeast(1)
            return ((now - requestedAt).toFloat() / total).coerceIn(0f, 1f)
        }
    }

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Delete Account succeeded on this phone: remember it for [userId] (server dates when given). */
    fun remember(ctx: Context, userId: Int?, requestedAt: Long = System.currentTimeMillis(),
                 deleteAt: Long = requestedAt + GRACE_DAYS * DAY_MS) {
        userId ?: return
        prefs(ctx).edit().remove("u_$userId").putString("u_$userId", "$requestedAt|$deleteAt").apply()
    }

    /** Stored value: "requested|deleteAt" now; a plain Long (requested) from older builds. */
    private fun stored(ctx: Context, userId: Int): Schedule? = when (val v = prefs(ctx).all["u_$userId"]) {
        is Long -> v.takeIf { it > 0L }?.let { Schedule(it, it + GRACE_DAYS * DAY_MS) }
        is String -> {
            val parts = v.split("|")
            val req = parts.getOrNull(0)?.toLongOrNull()
            val at = parts.getOrNull(1)?.toLongOrNull()
            if (req != null && req > 0L) Schedule(req, at?.takeIf { it > req } ?: (req + GRACE_DAYS * DAY_MS)) else null
        }
        else -> null
    }

    /** Restored (or the window is over): forget it. */
    fun forget(ctx: Context, userId: Int?) {
        userId ?: return
        prefs(ctx).edit().remove("u_$userId").apply()
    }

    fun current(ctx: Context): LoginPayload? =
        Preferences.getCustomModelPreference<LoginResponse>(ctx, LOGIN_DATA)?.payload

    /** The pending delete of the logged-in account, or null when it is a normal account. */
    fun pending(ctx: Context, p: LoginPayload? = current(ctx)): Schedule? {
        p ?: return null
        val now = System.currentTimeMillis()
        if (p.accountStatus.equals(AccountApi.STATUS_ACTIVE, ignoreCase = true)) {
            // Server says the account is active (restored, maybe on another phone).
            forget(ctx, p.userId)
            return null
        }
        val serverReq = TimeUtils.parseDate(p.deleteRequestedAt)?.time
        val serverAt = TimeUtils.parseDate(p.deleteScheduledAt)?.time
        val flagged = p.accountStatus?.lowercase()?.let { "delet" in it } == true
        val s = when {
            serverReq != null || serverAt != null -> {
                val req = serverReq ?: (serverAt!! - GRACE_DAYS * DAY_MS)
                Schedule(req, serverAt ?: (req + GRACE_DAYS * DAY_MS))
            }
            else -> {
                val local = p.userId?.let { stored(ctx, it) }
                when {
                    local != null -> local
                    flagged -> Schedule(now, now + GRACE_DAYS * DAY_MS)
                    else -> null
                }
            }
        } ?: return null
        if (s.deleteAt <= now) {
            // Window over: the server erases the account; nothing to restore here.
            forget(ctx, p.userId)
            return null
        }
        return s
    }

    /** Opens the "scheduled for deletion" screen as the only screen of the app. */
    fun open(activity: Activity) {
        activity.startActivity(Intent(activity, com.app.hihlo.ui.profile.account.ScheduledDeletionActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK
        })
    }
}
