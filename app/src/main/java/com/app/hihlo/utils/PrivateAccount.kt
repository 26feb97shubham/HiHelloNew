package com.app.hihlo.utils

import android.content.Context
import android.widget.Toast
import androidx.appcompat.widget.SwitchCompat
import androidx.lifecycle.LifecycleCoroutineScope
import com.app.hihlo.R
import com.app.hihlo.model.common_response.CommonResponse
import com.app.hihlo.model.follow.request.AccountPrivacyRequest
import com.app.hihlo.model.get_profile.UserDetailsX
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.signUpToHome.LoginResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Private accounts and follow requests (Ajay 2026-12-24).
 *
 * Live since 2026-12-26 (Ajay's samples):
 *  - POST update-account-privacy {is_private}
 *  - GET get-follow-requests: who is waiting for my answer, see [FollowRequests]
 *  - POST follow-request-action {user_id, action}
 * Asked for, no sample seen yet:
 *  - is_private and follow_status ("NONE" / "REQUESTED" / "FOLLOWING") in profile and
 *    profile-detail; an account without them behaves as public.
 *  - POST follow on a private account answers payload.follow_status = "REQUESTED";
 *    POST unfollow takes a waiting request back.
 */
object PrivateAccount {

    private const val REQUESTED = "REQUESTED"

    private const val KEY_MINE = "my_account_private_"

    private fun mineKey(context: Context) =
        KEY_MINE + Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload?.userId

    /** My own setting as last seen (kept per account), so pages open with it already in place. */
    fun isMine(context: Context): Boolean = Preferences.getStringPreference(context, mineKey(context)) == "1"

    fun setMine(context: Context, isPrivate: Boolean) =
        Preferences.setStringPreference(context, mineKey(context), if (isPrivate) "1" else "0")

    /** Takes my setting from my own profile. A profile without the field changes nothing. */
    fun readMine(context: Context, me: UserDetailsX) {
        me.is_private?.let { setMine(context, it == 1) }
    }

    /** Follow requests waiting for my answer as last counted, for the number on the Requests chip. */
    fun waiting(context: Context): Int =
        Preferences.getStringPreference(context, "requests_" + mineKey(context))?.toIntOrNull() ?: 0

    fun setWaiting(context: Context, count: Int) =
        Preferences.setStringPreference(context, "requests_" + mineKey(context), count.coerceAtLeast(0).toString())

    fun token(context: Context): String =
        "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(context, LOGIN_DATA)?.payload?.authToken

    fun isRequested(followStatus: String?): Boolean = followStatus.equals(REQUESTED, ignoreCase = true)

    /** The follow call was taken as a request (private account), not as a follow. */
    fun isRequested(response: CommonResponse?): Boolean {
        val payload = response?.payload?.takeIf { it.isJsonObject }?.asJsonObject ?: return false
        val status = payload.get("follow_status")?.takeIf { it.isJsonPrimitive } ?: return false
        return isRequested(status.asString)
    }

    /** Someone else's private account that I don't follow: posts and clips stay hidden. */
    fun isLocked(user: UserDetailsX): Boolean = user.is_private == 1 && user.is_following != 1

    /** Whether I follow [userId], asked from the server; null = no answer. */
    suspend fun isFollowing(context: Context, userId: Int): Boolean? = try {
        RetrofitBuilder.apiService
            .getOtherUserProfile(token(context), userId.toString(), page = "1", limit = "1")
            .payload.userDetails.is_following == 1
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    fun toastRequestSent(context: Context) =
        Toast.makeText(context, "Follow request sent", Toast.LENGTH_SHORT).show()

    /**
     * Private Account switch. Turning it on asks first; turning it off saves at once. The switch
     * goes back when the user cancels or the server doesn't save it, so it never shows a privacy
     * that isn't there.
     */
    fun bindSwitch(
        switch: SwitchCompat,
        scope: LifecycleCoroutineScope,
        onSaved: () -> Unit = {}
    ) {
        switch.isChecked = isMine(switch.context)
        switch.setOnCheckedChangeListener { _, on ->
            if (!on) {
                save(switch, scope, false, onSaved)
                return@setOnCheckedChangeListener
            }
            switch.isEnabled = false
            DeleteConfirmDialog.show(
                context = switch.context,
                title = "Are you sure?",
                message = "Your account will be private. Only followers you accept can see your posts and clips.",
                yesText = "Yes",
                iconRes = R.drawable.ic_private_lock,
                onDismissWithoutDelete = { showSaved(switch, scope, onSaved) }
            ) { save(switch, scope, true, onSaved) }
        }
    }

    /** My profile came from the server: show its value, unless the user is changing it right now. */
    fun onMyProfile(user: UserDetailsX, switch: SwitchCompat, scope: LifecycleCoroutineScope, onSaved: () -> Unit = {}) {
        if (!switch.isEnabled) return
        readMine(switch.context, user)
        showSaved(switch, scope, onSaved)
    }

    /** Puts the switch on the saved value without asking or calling the server. */
    private fun showSaved(switch: SwitchCompat, scope: LifecycleCoroutineScope, onSaved: () -> Unit) {
        switch.isEnabled = true
        switch.setOnCheckedChangeListener(null)
        bindSwitch(switch, scope, onSaved)
    }

    private fun save(
        switch: SwitchCompat,
        scope: LifecycleCoroutineScope,
        makePrivate: Boolean,
        onSaved: () -> Unit
    ) {
        switch.isEnabled = false
        scope.launch {
            var message: String? = null
            var saved = makePrivate
            val ok = try {
                val res = RetrofitBuilder.apiService.updateAccountPrivacy(
                    token(switch.context), AccountPrivacyRequest(if (makePrivate) 1 else 0)
                )
                message = res.message
                res.payload?.is_private?.let { saved = it == 1 }
                !res.error && res.code == 200
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = AccountApi.serverMessage(e)
                false
            }
            if (ok) setMine(switch.context, saved)
            showSaved(switch, scope, onSaved)
            if (ok) {
                onSaved()
            } else {
                Toast.makeText(
                    switch.context,
                    message?.takeIf { it.isNotBlank() } ?: "Couldn't change Private Account. Please try again.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
}
