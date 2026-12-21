package com.app.hihlo.utils

import android.content.Context
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginPayload
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.google.gson.Gson
import org.json.JSONObject
import retrofit2.HttpException

/**
 * Small helpers shared by the Deactivate / Delete / Reactivate / Restore account screens and the
 * login screens (account APIs from Ajay, 2026-12-21).
 */
object AccountApi {

    const val STATUS_ACTIVE = "ACTIVE"

    /**
     * Error body text WITHOUT using it up (read from a copy of the buffer), so the app's normal
     * error toast (ErrorUtil / displayError) can still read it afterwards.
     */
    fun errorText(e: Throwable): String? = try {
        (e as? HttpException)?.response()?.errorBody()?.source()?.let { src ->
            src.request(Long.MAX_VALUE)
            src.buffer.clone().readUtf8()
        }
    } catch (_: Exception) { null }

    /** The server's own "message" from an error answer (Ajay prefers that text on screen). */
    fun serverMessage(e: Throwable): String? = errorText(e)?.let {
        try { JSONObject(it).optString("message") } catch (_: Exception) { null }
    }?.takeIf { it.isNotBlank() }

    /** Rewrites the saved login (prefs + saved-accounts list) with [change] applied to its payload. */
    fun updateLogin(ctx: Context, change: (LoginPayload) -> LoginPayload) {
        val saved = Preferences.getCustomModelPreference<LoginResponse>(ctx, LOGIN_DATA) ?: return
        val p = saved.payload ?: return
        val next = saved.copy(payload = change(p))
        Preferences.setCustomModelPreference(ctx, LOGIN_DATA, next)
        AccountSessionManager.saveSession(ctx, next)
    }

    /** True when login handed out a token for an account that is deactivated or waiting to be deleted. */
    fun isHeldAccount(r: LoginResponse?): Boolean {
        val p = r?.payload ?: return false
        if (p.authToken.isNullOrBlank()) return false
        val s = p.accountStatus?.lowercase().orEmpty()
        return "deactiv" in s || "delet" in s || p.deactivatedAt != null || p.deleteRequestedAt != null ||
            p.deleteScheduledAt != null
    }

    /**
     * Login / social login answered with an HTTP error. If the server still sent a token for a
     * deactivated or delete-pending account, use it as a normal login so the app can show the
     * Reactivate / Restore screen; otherwise null (the normal error path runs).
     */
    fun heldLoginFromError(e: Throwable): LoginResponse? {
        val body = errorText(e) ?: return null
        val r = try { Gson().fromJson(body, LoginResponse::class.java) } catch (_: Exception) { null }
        return r?.takeIf { isHeldAccount(it) }
    }
}
