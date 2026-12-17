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
import android.widget.Toast
import androidx.appcompat.widget.AppCompatTextView
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentAccountLeaveBinding
import com.app.hihlo.preferences.LOGIN_TYPE
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.utils.padForSystemBars
import com.google.android.material.chip.ChipGroup
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Deactivate Account (Account Settings > Deactivate Account, Delete Account > Deactivate),
 * built to Ajay's screenshots (2026-12-17): purple "Take a break" banner, WHAT HAPPENS card,
 * HOW LONG? chips, REASON (OPTIONAL) box, Cancel + Continue pinned; Continue opens the password
 * sheet ("Deactivate your account?").
 *
 * BACKEND NOT LIVE: there is no deactivate API yet ([API_READY] false), so the sheet's
 * Deactivate button says "coming soon" and nothing changes on the account. Needed from backend:
 * POST deactivate-account { password, duration: "1w" | "1m" | "3m" | "login", reason } that
 * checks the password, hides the profile / content / search, blocks messages, calls and gifts,
 * pauses withdrawals, and reactivates on next login (or when the chosen time ends).
 */
class DeactivateAccountFragment : Fragment() {

    companion object {
        const val API_READY = false

        private val DURATIONS = listOf("1 week", "1 month", "3 months", "Until I log in again")
        val REASONS = listOf(
            "I need a break",
            "Too many notifications",
            "I spend too much time here",
            "Privacy concerns",
            "I have another account",
            "Something else",
        )
    }

    private lateinit var binding: FragmentAccountLeaveBinding
    private lateinit var kit: AccountLeaveKit

    private var duration = DURATIONS.size - 1
    private var reason: String = REASONS[0]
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
                text = label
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
        reasonText = kit.reasonBox(root, reason) {
            kit.reasonSheet(requireActivity(), "Why are you leaving?", REASONS, reason) { r ->
                reason = r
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
        hint.text = if (duration == DURATIONS.size - 1) {
            "Just log in again to reactivate your account."
        } else {
            val cal = Calendar.getInstance()
            when (duration) {
                0 -> cal.add(Calendar.DAY_OF_YEAR, 7)
                1 -> cal.add(Calendar.MONTH, 1)
                else -> cal.add(Calendar.MONTH, 3)
            }
            val date = SimpleDateFormat("d MMM yyyy", Locale.ENGLISH).format(cal.time)
            "Comes back on $date, or log in earlier to return."
        }
    }

    private fun openConfirm() {
        val googleLogin = Preferences.getStringPreference(requireContext(), LOGIN_TYPE) == "G"
        val sub = if (duration == DURATIONS.size - 1) "Your profile will be hidden until you log in again."
        else "Your profile will be hidden for ${DURATIONS[duration]}."
        kit.confirmSheet(
            requireActivity(),
            icon = R.drawable.ic_sp_deactivate, iconTint = null, circleColor = 0xFF5A45A6.toInt(),
            title = "Deactivate your account?", sub = sub,
            agreeText = null,
            askPassword = !googleLogin,
            actionText = "Deactivate", actionBg = R.drawable.bg_ac_btn_red,
            onForgot = { findNavController().navigate(R.id.forgotPasswordFragment, Bundle().apply { putString("from", "change_password") }) },
        ) { _, sheet, _ ->
            if (!API_READY) {
                Toast.makeText(requireContext(), "Deactivate account is coming soon", Toast.LENGTH_SHORT).show()
                sheet.dismiss()
            }
        }
    }
}
