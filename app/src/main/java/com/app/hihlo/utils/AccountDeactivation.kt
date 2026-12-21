package com.app.hihlo.utils

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.app.hihlo.ui.signUpToHome.LoginPayload
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Deactivate Account (Ajay 2026-12-17). After Deactivate, and on every login to a deactivated
 * account, the app shows "Your account is deactivated" (Reactivate my account / Stay deactivated
 * & log out) instead of Home. A timed deactivation ends by itself on its end date.
 *
 * Where the state comes from:
 *  1. The server: deactivate-user-account answers accountStatus DEACTIVATED + deactivatedAt /
 *     deactivatedUntil (saved into the login data), and login should return the same.
 *     accountStatus ACTIVE from the server wins over anything this phone remembers.
 *  2. This phone also remembers the deactivation it made (own prefs file, so log out does not
 *     wipe it), keyed by user id, for logins that don't carry the status yet.
 *     [State.serverSide] = the server accepted it (reactivate-user-account is called then).
 */
object AccountDeactivation {

    private const val PREFS = "hihlo_deactivated"
    private const val DAY_MS = 24L * 60 * 60 * 1000

    data class State(val from: Long, val until: Long?, val serverSide: Boolean) {
        /** Whole days from start to end ("15 days"), null = no end date. */
        fun totalDays(): Int? = until?.let { maxOf(1, Math.round((it - from).toDouble() / DAY_MS).toInt()) }
    }

    /** The chips on the Deactivate page: label, request code, end date from [from] (null = none). */
    data class Option(val label: String, val code: String, val field: Int, val amount: Int) {
        fun until(from: Long): Long? {
            if (amount == 0) return null
            return Calendar.getInstance().apply { timeInMillis = from; add(field, amount) }.timeInMillis
        }
    }

    /**
     * code = "duration" sent to deactivate-user-account. Only "1_MONTH" is confirmed by the
     * backend file (2026-12-21); the others follow the same pattern and must be checked with the
     * backend. A code the server refuses shows the server's message on the sheet.
     */
    val OPTIONS = listOf(
        Option("1 week", "1_WEEK", Calendar.DAY_OF_YEAR, 7),
        Option("2 weeks", "2_WEEKS", Calendar.DAY_OF_YEAR, 14),
        Option("1 month", "1_MONTH", Calendar.MONTH, 1),
        Option("2 months", "2_MONTHS", Calendar.MONTH, 2),
        Option("3 months", "3_MONTHS", Calendar.MONTH, 3),
        Option("Until I reactivate", "UNTIL_REACTIVATE", Calendar.DAY_OF_YEAR, 0),
    )

    fun iso(ms: Long): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(ms))

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun remember(ctx: Context, userId: Int?, state: State) {
        userId ?: return
        prefs(ctx).edit().putString("u_$userId", "${state.from}|${state.until ?: 0L}|${if (state.serverSide) 1 else 0}").apply()
    }

    fun forget(ctx: Context, userId: Int?) {
        userId ?: return
        prefs(ctx).edit().remove("u_$userId").apply()
    }

    fun current(ctx: Context): LoginPayload? = AccountDeletion.current(ctx)

    /** The deactivation of the logged-in account, or null when it is active. */
    fun pending(ctx: Context, p: LoginPayload? = current(ctx)): State? {
        p ?: return null
        val now = System.currentTimeMillis()
        if (p.accountStatus.equals(AccountApi.STATUS_ACTIVE, ignoreCase = true)) {
            // Server says the account is active (reactivated, maybe on another phone).
            forget(ctx, p.userId)
            return null
        }
        val serverFrom = TimeUtils.parseDate(p.deactivatedAt)?.time
        val serverUntil = TimeUtils.parseDate(p.deactivatedUntil)?.time
        val flagged = p.accountStatus?.lowercase()?.let { "deactiv" in it } == true
        val s = if (serverFrom != null || flagged) {
            State(serverFrom ?: now, serverUntil, serverSide = true)
        } else {
            val raw = p.userId?.let { prefs(ctx).getString("u_$it", null) } ?: return null
            val parts = raw.split("|")
            val from = parts.getOrNull(0)?.toLongOrNull() ?: return null
            val until = parts.getOrNull(1)?.toLongOrNull()?.takeIf { it > 0L }
            State(from, until, serverSide = parts.getOrNull(2) == "1")
        }
        if (s.until != null && s.until <= now) {
            // Chosen time is over: the account is active again by itself.
            forget(ctx, p.userId)
            return null
        }
        return s
    }

    /** Opens "Your account is deactivated" as the only screen of the app. */
    fun open(activity: Activity) {
        activity.startActivity(Intent(activity, com.app.hihlo.ui.profile.account.ScheduledDeletionActivity::class.java).apply {
            putExtra(com.app.hihlo.ui.profile.account.ScheduledDeletionActivity.EXTRA_DEACTIVATED, true)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK
        })
    }
}
