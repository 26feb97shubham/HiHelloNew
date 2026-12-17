package com.app.hihlo.ui.profile.account

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentScheduledDeletionBinding
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.preferences.FCM_TOKEN
import com.app.hihlo.preferences.IS_LOGIN
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.preferences.SAVED_ACCOUNTS_LIST
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.ui.signUpToHome.SignupFlowActivity
import com.app.hihlo.utils.AccountDeletion
import com.app.hihlo.utils.AccountSessionManager
import com.app.hihlo.utils.padForSystemBars
import kotlinx.coroutines.launch
import retrofit2.HttpException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * "Your account is scheduled for deletion", built to Ajay's screenshot (2026-12-17).
 *
 * - Days left, a bar of how much of the 15 days has passed, the date it is erased for good.
 * - Restore my account: POST restore-account; on success the account is normal again at once
 *   and Home opens. BACKEND ASK: restore-account does not exist yet, so for now this shows
 *   "Restore isn't available yet" (nothing pretends to be restored).
 * - Delete permanently & log out: logs out only. The account stays scheduled and is erased when
 *   the 15 days end; logging in before that shows this screen again.
 * - Need help? Contact support: Contact Us page.
 * Back leaves the app (Home is not reachable while the account waits to be deleted).
 */
class ScheduledDeletionFragment : Fragment() {

    private var _binding: FragmentScheduledDeletionBinding? = null
    private val binding get() = _binding!!
    private var busy = false

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentScheduledDeletionBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.llMain.padForSystemBars()
        val schedule = AccountDeletion.pending(requireContext())
        if (schedule == null) {
            // Not waiting to be deleted (restored elsewhere / window over): normal app.
            openHome()
            return
        }
        bind(schedule)
        binding.btnRestore.setOnClickListener { restore() }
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

    private fun bind(s: AccountDeletion.Schedule) {
        val fmt = SimpleDateFormat("d MMM yyyy", Locale.ENGLISH)
        binding.tvAsked.text = "You asked to delete your Hihlo account\non ${fmt.format(Date(s.requestedAt))}."
        val days = s.daysLeft()
        binding.tvDays.text = if (days == 1) "1 day" else "$days days"
        binding.tvDeleteOn.text = "Permanently deleted on ${fmt.format(Date(s.deleteAt))}"
        binding.tvAfter.text = "After ${AccountDeletion.GRACE_DAYS} days, all data linked to your email is erased for " +
            "good. Logging in again will start a fresh new account."
        // Bar = time already passed; never thinner than a round dot (like his screenshot on day 1).
        binding.track.post {
            val b = _binding ?: return@post
            val w = b.track.width
            val min = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._14sdp)
            val want = maxOf(min, (w * s.passed()).toInt()).coerceAtMost(w)
            val lp = b.fill.layoutParams
            if (lp.width != want) { lp.width = want; b.fill.layoutParams = lp }
        }
    }

    private fun login(): LoginResponse? = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)

    private fun setBusy(on: Boolean) {
        busy = on
        val b = _binding ?: return
        b.btnRestore.isEnabled = !on
        b.btnRestore.alpha = if (on) 0.8f else 1f
        b.pbRestore.isVisible = on
        b.tvRestore.text = if (on) "Restoring\u2026" else "Restore my account"
    }

    private fun showError(text: String?) {
        val b = _binding ?: return
        b.tvError.text = text.orEmpty()
        b.tvError.isVisible = text != null
    }

    private fun restore() {
        if (busy) return
        val saved = login() ?: run { logOut(); return }
        val token = saved.payload?.authToken
        if (token.isNullOrBlank()) { logOut(); return }
        showError(null)
        setBusy(true)
        viewLifecycleOwner.lifecycleScope.launch {
            val error: String? = try {
                val r = RetrofitBuilder.apiService.restoreAccount("Bearer $token")
                if (r.status == 1 && r.code == 200) null
                else r.message.takeIf { it.isNotBlank() } ?: "Couldn't restore your account. Please try again."
            } catch (e: HttpException) {
                Log.e("ScheduledDeletion", "restore-account HTTP ${e.code()}")
                if (e.code() == 404) "Restore isn't available yet. Please try again later."
                else "Couldn't restore your account. Please try again."
            } catch (e: Exception) {
                Log.e("ScheduledDeletion", "restore-account failed: ${e.message}")
                "Couldn't restore. Check your internet and try again."
            }
            if (_binding == null) return@launch
            if (error != null) {
                setBusy(false)
                showError(error)
                return@launch
            }
            // Account is normal again: drop the delete marks everywhere, then Home.
            val ctx = requireContext()
            AccountDeletion.forget(ctx, saved.payload?.userId)
            val clean = saved.copy(payload = saved.payload?.copy(
                deleteRequestedAt = null, deleteScheduledAt = null, accountStatus = null))
            Preferences.setCustomModelPreference(ctx, LOGIN_DATA, clean)
            AccountSessionManager.saveSession(ctx, clean)
            openHome()
        }
    }

    /** Log out only; the account stays scheduled for deletion (this phone remembers it). */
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
