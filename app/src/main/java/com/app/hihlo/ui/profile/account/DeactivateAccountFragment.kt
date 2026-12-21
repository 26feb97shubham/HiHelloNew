package com.app.hihlo.ui.profile.account

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.util.Log
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentAccountLeaveBinding
import com.app.hihlo.network_call.RetrofitBuilder
import com.app.hihlo.preferences.LOGIN_TYPE
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.utils.AccountDeactivation
import com.app.hihlo.utils.padForSystemBars
import kotlinx.coroutines.launch
import retrofit2.HttpException
import com.google.android.material.chip.ChipGroup
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Deactivate Account (Account Settings > Deactivate Account, Delete Account > Deactivate),
 * built to Ajay's screenshots (2026-12-17): purple "Take a break" banner, WHAT HAPPENS card,
 * HOW LONG? chips, REASON (OPTIONAL) box, Cancel + Continue pinned; Continue opens the password
 * sheet ("Deactivate your account?").
 *
 * Deactivate (APIs from Ajay 2026-12-21): REASON list = GET account-deactivate-reasons (first
 * one picked by default); Deactivate = POST deactivate-user-account { reasonId, duration }. On
 * success the server's accountStatus / deactivatedAt / deactivatedUntil are saved into the login
 * data and "Your account is deactivated" (AccountDeactivatedFragment) replaces Home now and on
 * every login until Reactivate or the end date (utils/AccountDeactivation). Any server error
 * shows the server's message in red on the sheet; nothing is recorded then.
 * The API takes no password: the sheet still asks for it (approved design) but it is not sent.
 */
class DeactivateAccountFragment : Fragment() {

    companion object {
        private val DURATIONS = AccountDeactivation.OPTIONS
        /** Shown before the server list arrives (same text as the server's first reason). */
        private const val DEFAULT_REASON = "I need a break"
    }

    private lateinit var binding: FragmentAccountLeaveBinding
    private lateinit var kit: AccountLeaveKit

    private var duration = DURATIONS.size - 1
    /** Server reasons (id, text); empty until account-deactivate-reasons answers. */
    private var reasons: List<Pair<Int, String>> = emptyList()
    private var reason: Pair<Int, String>? = null
    private val chipViews = mutableListOf<TextView>()
    private lateinit var hint: TextView
    private lateinit var reasonText: TextView

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentAccountLeaveBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.root.padForSystemBars()
        kit = AccountLeaveKit(requireContext())
        binding.tvPageTitle.text = "Deactivate Account"
        binding.ivBack.setOnClickListener { findNavController().popBackStack() }
        binding.btnCancel.setOnClickListener { findNavController().popBackStack() }
        binding.btnContinue.setBackgroundResource(R.drawable.bg_rr_submit)
        binding.btnContinue.setOnClickListener { openConfirm() }
        build()
        loadReasons()
    }

    private fun token(): String? = AccountDeactivation.current(requireContext())?.authToken?.takeIf { it.isNotBlank() }

    /** GET account-deactivate-reasons; the first one is picked unless the user already chose. */
    private fun loadReasons(onDone: (() -> Unit)? = null) {
        val t = token() ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val list = try {
                RetrofitBuilder.apiService.accountDeactivateReasons("Bearer $t").pairs()
            } catch (e: Exception) {
                Log.e("DeactivateAccount", "account-deactivate-reasons failed: ${e.message}")
                emptyList()
            }
            if (!isAdded || list.isEmpty()) { onDone?.invoke(); return@launch }
            reasons = list
            if (reason == null || list.none { it == reason }) {
                reason = list.first()
                if (::reasonText.isInitialized) reasonText.text = list.first().second
            }
            onDone?.invoke()
        }
    }

    private fun px(id: Int) = kit.px(id)

    private fun build() {
        val root = binding.llContent
        kit.banner(root, R.drawable.ic_sp_deactivate, null, 0xFF5A45A6.toInt(),
            0xFF2E2463.toInt(), 0xFF1B1737.toInt(),
            "Take a break from Hihlo", "Your account will be hidden, not deleted.\nCome back anytime.")

        val blue = AccountLeaveKit.Tone(0xFF8DB7F3.toInt(), 0xFF233760.toInt())
        kit.section(root, "WHAT HAPPENS WHEN YOU DEACTIVATE")
        kit.card(root).apply {
            kit.infoRow(this, R.drawable.ic_sst_eye_off, blue, "Your profile is hidden",
                "No one can find your profile, posts, clips, thoughts or stories.")
            kit.infoRow(this, R.drawable.ic_cx_message_circle, blue, "No messages, calls or gifts",
                "People can\u2019t message, call or send you gifts while you\u2019re away.")
            kit.infoRow(this, R.drawable.ic_sd_buy_coins, blue, "Your coins and earnings are safe",
                "Your balance stays in your wallet. Withdrawals are paused until you return.")
            kit.infoRow(this, R.drawable.ic_ac_users, blue, "Followers and chats are kept",
                "Everything is restored exactly as it was when you come back.")
        }

        kit.section(root, "HOW LONG?")
        val group = ChipGroup(requireContext()).apply {
            chipSpacingHorizontal = px(com.intuit.sdp.R.dimen._4sdp)
            chipSpacingVertical = px(com.intuit.sdp.R.dimen._6sdp)
        }
        DURATIONS.forEachIndexed { i, label ->
            val chip = AppCompatTextView(requireContext()).apply {
                text = label.label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = ResourcesCompat.getFont(requireContext(), R.font.app_font_semibold)
                includeFontPadding = false
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding(px(com.intuit.sdp.R.dimen._9sdp), 0, px(com.intuit.sdp.R.dimen._9sdp), 0)
                setOnClickListener { duration = i; styleChips() }
            }
            group.addView(chip, ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(com.intuit.sdp.R.dimen._23sdp)))
            chipViews.add(chip)
        }
        root.addView(group, LinearLayout.LayoutParams(-1, -2))

        val hintRow = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        hintRow.addView(ImageView(requireContext()).apply {
            setImageResource(R.drawable.ic_ac_login)
            imageTintList = ColorStateList.valueOf(0xFF9C9BA1.toInt())
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(px(com.intuit.sdp.R.dimen._10sdp), px(com.intuit.sdp.R.dimen._10sdp)))
        hint = kit.text("", 11.5f, 0xFF9C9BA1.toInt(), R.font.app_font_regular)
        hintRow.addView(hint, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = px(com.intuit.sdp.R.dimen._5sdp) })
        root.addView(hintRow, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = px(com.intuit.sdp.R.dimen._10sdp)
            marginStart = px(com.intuit.sdp.R.dimen._3sdp)
        })

        kit.section(root, "REASON (OPTIONAL)", com.intuit.sdp.R.dimen._10sdp)
        reasonText = kit.reasonBox(root, reason?.second ?: DEFAULT_REASON) {
            if (reasons.isEmpty()) {
                loadReasons { if (isAdded && reasons.isNotEmpty()) (reasonText.parent as? View)?.performClick() }
                return@reasonBox
            }
            kit.reasonSheet(requireActivity(), "Why are you leaving?", reasons.map { it.second }, reason?.second) { r ->
                reason = reasons.firstOrNull { it.second == r } ?: reason
                reasonText.text = r
            }
        }
        reasonText.setTextColor(Color.WHITE)
        styleChips()
    }

    private fun styleChips() {
        chipViews.forEachIndexed { i, c ->
            c.setBackgroundResource(if (i == duration) R.drawable.bg_saved_chip_selected else R.drawable.bg_saved_chip)
        }
        val until = DURATIONS[duration].until(System.currentTimeMillis())
        hint.text = if (until == null) {
            "Log in and tap Reactivate whenever you want to come back."
        } else {
            val date = SimpleDateFormat("d MMM yyyy", Locale.ENGLISH).format(Date(until))
            "Comes back on $date, or log in and reactivate earlier."
        }
    }

    private fun openConfirm() {
        val googleLogin = Preferences.getStringPreference(requireContext(), LOGIN_TYPE) == "G"
        val sub = if (DURATIONS[duration].amount == 0) "Your profile will be hidden until you reactivate it."
        else "Your profile will be hidden for ${DURATIONS[duration].label}."
        kit.confirmSheet(
            requireActivity(),
            icon = R.drawable.ic_sp_deactivate, iconTint = null, circleColor = 0xFF5A45A6.toInt(),
            title = "Deactivate your account?", sub = sub,
            agreeText = null,
            askPassword = !googleLogin,
            actionText = "Deactivate", actionBg = R.drawable.bg_ac_btn_red,
            onForgot = { findNavController().navigate(R.id.forgotPasswordFragment, Bundle().apply { putString("from", "change_password") }) },
        ) { password, sheet, showError -> deactivate(password, sheet, showError) }
    }

    private var busy = false

    /**
     * POST deactivate-user-account { reasonId, duration }. Success: save the server's status and
     * dates, remember it on this phone, open "Your account is deactivated". Errors stay on the
     * sheet in red with the server's own message.
     */
    @Suppress("UNUSED_PARAMETER")
    private fun deactivate(password: String, sheet: com.google.android.material.bottomsheet.BottomSheetDialog, showError: (String) -> Unit) {
        if (busy) return
        val ctx = requireContext()
        val payload = AccountDeactivation.current(ctx)
        val token = payload?.authToken
        if (payload == null || token.isNullOrBlank() || payload.userId == null) { showError("Please log in again and try once more."); return }
        val opt = DURATIONS[duration]
        busy = true
        sheet.setCancelable(false)
        viewLifecycleOwner.lifecycleScope.launch {
            var result: com.app.hihlo.ui.profile.model.AccountStatusPayload? = null
            val error: String? = try {
                // The API needs a reasonId: fetch the list now if it never arrived.
                if (reason == null) {
                    reasons = RetrofitBuilder.apiService.accountDeactivateReasons("Bearer $token").pairs()
                    reason = reasons.firstOrNull()
                }
                val id = reason?.first
                if (id == null) "Couldn't load the reasons. Please try again."
                else {
                    val r = RetrofitBuilder.apiService.deactivateUserAccount("Bearer $token",
                        com.app.hihlo.ui.profile.model.DeactivateUserRequest(reasonId = id, duration = opt.code))
                    if (r.ok()) { result = r.payload; null }
                    else r.message?.takeIf { it.isNotBlank() } ?: "Couldn't deactivate. Please try again."
                }
            } catch (e: HttpException) {
                Log.e("DeactivateAccount", "deactivate-user-account HTTP ${e.code()}")
                com.app.hihlo.utils.AccountApi.serverMessage(e) ?: "Couldn't deactivate. Please try again."
            } catch (e: Exception) {
                Log.e("DeactivateAccount", "deactivate-user-account failed: ${e.message}")
                "Couldn't deactivate. Check your internet and try again."
            }
            busy = false
            sheet.setCancelable(true)
            if (!isAdded) return@launch
            if (error != null) { showError(error); return@launch }
            val now = System.currentTimeMillis()
            val from = com.app.hihlo.utils.TimeUtils.parseDate(result?.deactivatedAt)?.time ?: now
            val until = com.app.hihlo.utils.TimeUtils.parseDate(result?.deactivatedUntil)?.time ?: opt.until(from)
            val status = result?.accountStatus?.takeIf { it.isNotBlank() } ?: "DEACTIVATED"
            com.app.hihlo.utils.AccountApi.updateLogin(ctx) { p ->
                p.copy(accountStatus = status,
                    deactivatedAt = result?.deactivatedAt ?: AccountDeactivation.iso(from),
                    deactivatedUntil = result?.deactivatedUntil ?: until?.let { AccountDeactivation.iso(it) })
            }
            AccountDeactivation.remember(ctx, payload.userId, AccountDeactivation.State(from, until, serverSide = true))
            sheet.dismiss()
            AccountDeactivation.open(requireActivity())
            requireActivity().finish()
        }
    }
}
