package com.app.hihlo.ui.calls

import android.os.Bundle
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.ui.signUpToHome.LoginResponse
import kotlinx.coroutines.launch

/**
 * "Call again" / row call button on Call History. Calls need the other person's live status,
 * call on/off settings and rates, which only the profile has, so: load profile-detail, open the
 * chat with them, and the chat starts the call with its normal checks (ChatFragment autoCall).
 */
object CallAgain {

    fun start(fragment: Fragment, userId: Long?, video: Boolean) {
        val id = userId ?: return
        val ctx = fragment.requireContext()
        val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(ctx, LOGIN_DATA)?.payload?.authToken
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            try {
                val res = RetrofitBuilder.apiService.getOtherUserProfile(token, id.toString(), "1", "1")
                if (res.status != 1) {
                    Toast.makeText(ctx, res.message, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val user = res.payload.userDetails.also { u -> if (u.profileImage == null) u.profileImage = u.profile_image }
                if (fragment.view == null) return@launch
                fragment.findNavController().navigate(R.id.chatFragment, Bundle().apply {
                    putParcelable("userDetail", user)
                    putString("from", "inbox")
                    putString("autoCall", if (video) "video" else "audio")
                })
            } catch (e: Exception) {
                Toast.makeText(ctx, "Could not start the call, check your connection", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
