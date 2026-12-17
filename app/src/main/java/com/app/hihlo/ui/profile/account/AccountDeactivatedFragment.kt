package com.app.hihlo.ui.profile.account

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentAccountDeactivatedBinding
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.preferences.FCM_TOKEN
import com.app.hihlo.preferences.IS_LOGIN
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.preferences.SAVED_ACCOUNTS_LIST
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.ui.signUpToHome.SignupFlowActivity
import com.app.hihlo.utils.AccountDeactivation
import com.app.hihlo.utils.AccountSessionManager
import com.app.hihlo.utils.padForSystemBars
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * "Your account is deactivated", built to Ajay's screenshots (2026-12-17).
 *
 * - Date it was deactivated; card "Deactivated for" = "N days" + pink "Till <date>", or
 *   "Until I reactivate" + "No end date".
 * - Reactivate my account: the account is active again at once and Home opens. If the server
 *   took the deactivation (deactivate-account), POST reactivate-account first (BACKEND ASK, not
 *   live). If only this phone recorded it (API not live yet), nothing on the server needs undoing.
 * - Stay deactivated & log out: logs out; logging in again shows this screen again.
 * - Need help? Contact support: Contact Us page.
 * Back leaves the app (Home is not reachable while the account is deactivated).
 */
class AccountDeactivatedFragment : Fragment() {

    private var _binding: FragmentAccountDeactivatedBinding? = null
    private val binding get() = _binding!!
    private var busy = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentAccountDeactivatedBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.llMain.padForSystemBars()
        val state = AccountDeactivation.pending(requireContext())
        if (state == null) {
            // Active again (end date passed / reactivated elsewhere): normal app.
            openHome()
            return
        }
        bind(state)
        binding.btnRestore.setOnClickListener { reactivate(state) }
        binding.btnLogout.setOnClickListener { if (!busy) logOut() }
        binding.tvHelp.setOnClickListener { findNavController().navigate(R.id.contactUsFragment) }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { requireActivity().finish() }
        })
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun bind(s: AccountDeactivation.State) {
        val fmt = SimpleDateFormat("d MMM yyyy", Locale.ENGLISH)
        binding.tvAsked.text = "You deactivated your Hihlo account\non ${fmt.format(Date(s.from))}."
        val days = s.totalDays()
        if (days == null || s.until == null) {
            binding.tvDays.text = "Until I reactivate"
            binding.tvDeleteOn.text = "No end date"
        } else {
            binding.tvDays.text = if (days == 1) "1 day" else "$days days"
            binding.tvDeleteOn.text = "Till ${fmt.format(Date(s.until))}"
        }
        fitOneLine()
    }

    /** "Until I reactivate" stays on one line on narrow screens: shrink from 28sp, never below 18sp. */
    private fun fitOneLine() {
        val tv = binding.tvDays
        tv.post {
            if (_binding == null) return@post
            val avail = tv.width - tv.paddingLeft - tv.paddingRight
            if (avail <= 0) return@post
            var sp = 28f
            val dm = resources.displayMetrics
            while (sp > 18f) {
                tv.paint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, dm)
                if (tv.paint.measureText(tv.text.toString()) <= avail) break
                sp -= 1f
            }
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        }
    }

    private fun login(): LoginResponse? = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)

    private fun setBusy(on: Boolean) {
        busy = on
        val b = _binding ?: return
        b.btnRestore.isEnabled = !on
        b.btnRestore.alpha = if (on) 0.8f else 1f
        b.pbRestore.isVisible = on
        b.tvRestore.text = if (on) "Reactivating\u2026" else "Reactivate my account"
    }

    private fun showError(text: String?) {
        val b = _binding ?: return
        b.tvError.text = text.orEmpty()
        b.tvError.isVisible = text != null
    }

    private fun reactivate(state: AccountDeactivation.State) {
        if (busy) return
        val saved = login() ?: run { logOut(); return }
        val token = saved.payload?.authToken
        if (token.isNullOrBlank()) { logOut(); return }
        if (!state.serverSide) {
            // Only this phone deactivated it (server API not live): active again right away.
            done(saved)
            return
        }
        showError(null)
        setBusy(true)
        viewLifecycleOwner.lifecycleScope.launch {
            val error: String? = try {
                val r = RetrofitBuilder.apiService.reactivateAccount("Bearer $token")
                if (r.status == 1 && r.code == 200) null
                else r.message.takeIf { it.isNotBlank() } ?: "Couldn't reactivate your account. Please try again."
            } catch (e: HttpException) {
                Log.e("AccountDeactivated", "reactivate-account HTTP ${e.code()}")
                if (e.code() == 404) "Reactivate isn't available yet. Please try again later."
                else "Couldn't reactivate your account. Please try again."
            } catch (e: Exception) {
                Log.e("AccountDeactivated", "reactivate-account failed: ${e.message}")
                "Couldn't reactivate. Check your internet and try again."
            }
            if (_binding == null) return@launch
            if (error != null) {
                setBusy(false)
                showError(error)
                return@launch
            }
            done(saved)
        }
    }

    /** Account is active again: drop the deactivation marks everywhere, then Home. */
    private fun done(saved: LoginResponse) {
        val ctx = requireContext()
        AccountDeactivation.forget(ctx, saved.payload?.userId)
        val p = saved.payload
        val clean = saved.copy(payload = p?.copy(
            deactivatedAt = null, deactivatedUntil = null,
            accountStatus = p.accountStatus?.takeUnless { "deactiv" in it.lowercase() }))
        Preferences.setCustomModelPreference(ctx, LOGIN_DATA, clean)
        AccountSessionManager.saveSession(ctx, clean)
        openHome()
    }

    /** Log out only; the account stays deactivated (this phone remembers it). */
    private fun logOut() {
        val ctx = requireContext()
        val userId = login()?.payload?.userId
        AccountSessionManager.removeSession(ctx, userId)
        Preferences.removeAllPreferencesExcept(ctx, listOf(FCM_TOKEN, SAVED_ACCOUNTS_LIST))
        Preferences.setStringPreference(ctx, IS_LOGIN, "0")
        startActivity(Intent(ctx, SignupFlowActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK
        })
        activity?.finish()
    }

    private fun openHome() {
        val act = activity ?: return
        startActivity(Intent(act, HomeActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK
        })
        act.finish()
    }
}
