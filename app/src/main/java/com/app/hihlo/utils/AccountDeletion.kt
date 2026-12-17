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
 *  1. The server, when login / social login return deleteRequestedAt / deleteScheduledAt (or
 *     accountStatus = "pending_deletion"). BACKEND ASK: not returned yet.
 *  2. Until then, this phone remembers the delete it sent (own prefs file, so log out does not
 *     wipe it), keyed by user id. That works on this phone only.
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

    /** Delete Account succeeded on this phone: remember it for [userId]. */
    fun remember(ctx: Context, userId: Int?, requestedAt: Long = System.currentTimeMillis()) {
        userId ?: return
        prefs(ctx).edit().putLong("u_$userId", requestedAt).apply()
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
        val serverReq = TimeUtils.parseDate(p.deleteRequestedAt)?.time
        val serverAt = TimeUtils.parseDate(p.deleteScheduledAt)?.time
        val flagged = p.accountStatus?.lowercase()?.let { "delet" in it } == true
        val s = when {
            serverReq != null || serverAt != null -> {
                val req = serverReq ?: (serverAt!! - GRACE_DAYS * DAY_MS)
                Schedule(req, serverAt ?: (req + GRACE_DAYS * DAY_MS))
            }
            else -> {
                val local = p.userId?.let { prefs(ctx).getLong("u_$it", 0L) } ?: 0L
                when {
                    local > 0L -> Schedule(local, local + GRACE_DAYS * DAY_MS)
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
