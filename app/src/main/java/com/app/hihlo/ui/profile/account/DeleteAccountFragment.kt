package com.app.hihlo.ui.profile.account

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentAccountLeaveBinding
import com.app.hihlo.preferences.FCM_TOKEN
import com.app.hihlo.preferences.IS_LOGIN
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.LOGIN_TYPE
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.preferences.SAVED_ACCOUNTS_LIST
import com.app.hihlo.ui.profile.model.DeleteAccountRequest
import com.app.hihlo.ui.reels.view_model.BlockFlagViewModel
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.ui.signUpToHome.SignupFlowActivity
import com.app.hihlo.utils.AccountSessionManager
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status
import com.app.hihlo.utils.padForSystemBars
import com.google.android.material.bottomsheet.BottomSheetDialog

/**
 * Delete Account (Account Settings > Delete Account), built to Ajay's screenshots (2026-12-17):
 * red banner, "Just need a break? Deactivate" card, WHAT WILL BE DELETED card, "15 days to
 * change your mind" card, REASON (OPTIONAL) from GET delete-reasons, Cancel + red Continue
 * pinned. Continue opens the sheet: required "I understand" checkbox + password, then
 * POST delete-account (same API as before) and log out on success.
 *
 * Ajay 2026-12-17: the account can be restored for 15 days (ScheduledDeletionActivity opens after
 * Delete and on any login before then). Backend limits (told Ajay): delete-account only reads reasonId. The password is sent as an
 * extra field but the server does NOT check it yet, and the app cannot confirm that the server
 * keeps the account for 15 days. Backend asks: check password (wrong = error message), keep a
 * 15-day restore window (restore-account API, dates in the login response).
 */
class DeleteAccountFragment : Fragment() {

    private lateinit var binding: FragmentAccountLeaveBinding
    private lateinit var kit: AccountLeaveKit
    private val viewModel: BlockFlagViewModel by viewModels()

    private var reasons: List<Pair<Int, String>> = emptyList()
    private var reason: Pair<Int, String>? = null
    private lateinit var reasonText: TextView
    private var sheet: BottomSheetDialog? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentAccountLeaveBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.root.padForSystemBars()
        kit = AccountLeaveKit(requireContext())
        binding.tvPageTitle.text = "Delete Account"
        binding.ivBack.setOnClickListener { findNavController().popBackStack() }
        binding.btnCancel.setOnClickListener { findNavController().popBackStack() }
        binding.btnContinue.setBackgroundResource(R.drawable.bg_ac_btn_red)
        binding.btnContinue.setOnClickListener { openConfirm() }
        build()
        observe()
        viewModel.hitDeleteAccountReason()
    }

    private fun px(id: Int) = kit.px(id)

    private fun build() {
        val root = binding.llContent
        kit.banner(root, R.drawable.ic_sp_delete, null, 0xFF7A1F31.toInt(),
            0xFF5A1526.toInt(), 0xFF35101B.toInt(),
            "Delete your account", "You can restore it within ${com.app.hihlo.utils.AccountDeletion.GRACE_DAYS} days.")

        // "Just need a break?" card
        val brk = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(0xFF14152B.toInt())
                setStroke(maxOf(1, resources.displayMetrics.density.toInt()), 0xFF3D3A7C.toInt())
                cornerRadius = px(com.intuit.sdp.R.dimen._9sdp).toFloat()
            }
            setPadding(px(com.intuit.sdp.R.dimen._8sdp), px(com.intuit.sdp.R.dimen._8sdp),
                px(com.intuit.sdp.R.dimen._8sdp), px(com.intuit.sdp.R.dimen._8sdp))
        }
        brk.addView(ImageView(requireContext()).apply {
            setImageResource(R.drawable.ic_sp_deactivate)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(px(com.intuit.sdp.R.dimen._16sdp), px(com.intuit.sdp.R.dimen._16sdp)))
        val t = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
        t.addView(kit.text("Just need a break?", 14f, Color.WHITE, R.font.app_font_bold))
        t.addView(kit.text("Deactivate instead, nothing is lost.", 12f, 0xFFB9B8C2.toInt(), R.font.app_font_regular),
            LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(com.intuit.sdp.R.dimen._4sdp) })
        brk.addView(t, LinearLayout.LayoutParams(0, -2, 1f).apply {
            marginStart = px(com.intuit.sdp.R.dimen._7sdp)
            marginEnd = px(com.intuit.sdp.R.dimen._6sdp)
        })
        brk.addView(kit.text("Deactivate", 12.5f, Color.WHITE, R.font.app_font_bold).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(0xFF4B3B98.toInt())
                cornerRadius = px(com.intuit.sdp.R.dimen._10sdp).toFloat()
            }
            setPadding(px(com.intuit.sdp.R.dimen._8sdp), 0, px(com.intuit.sdp.R.dimen._8sdp), 0)
            setOnClickListener { findNavController().navigate(R.id.deactivateAccountFragment) }
        }, LinearLayout.LayoutParams(-2, px(com.intuit.sdp.R.dimen._18sdp)))
        root.addView(brk, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(com.intuit.sdp.R.dimen._8sdp) })

        val red = AccountLeaveKit.Tone(0xFFE25A6E.toInt(), 0xFF4A1B27.toInt())
        kit.section(root, "WHAT WILL BE DELETED")
        kit.card(root).apply {
            kit.infoRow(this, R.drawable.ic_sp_user, red, "Profile, posts, clips and thoughts",
                "Your profile and everything you uploaded will be removed.")
            kit.infoRow(this, R.drawable.ic_cx_message_circle, red, "Chats, followers and call history",
                "All messages, followers, following and calls will be erased.")
            kit.infoRow(this, R.drawable.ic_sd_buy_coins, red, "Coins and earnings",
                "Any coins or earnings left in your account will be lost. Withdraw them first.")
        }

        // "15 days to change your mind" (Ajay 2026-12-17: 15-day restore window)
        val grace = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xFF14295A.toInt(), 0xFF0E1A3A.toInt())).apply {
                cornerRadius = px(com.intuit.sdp.R.dimen._9sdp).toFloat()
            }
            setPadding(px(com.intuit.sdp.R.dimen._9sdp), px(com.intuit.sdp.R.dimen._8sdp),
                px(com.intuit.sdp.R.dimen._9sdp), px(com.intuit.sdp.R.dimen._8sdp))
        }
        grace.addView(ImageView(requireContext()).apply {
            setImageResource(R.drawable.ic_ac_undo)
            imageTintList = ColorStateList.valueOf(0xFF6DB8FF.toInt())
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(px(com.intuit.sdp.R.dimen._12sdp), px(com.intuit.sdp.R.dimen._12sdp)))
        val g = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
        g.addView(kit.text("${com.app.hihlo.utils.AccountDeletion.GRACE_DAYS} days to change your mind", 14f, Color.WHITE, R.font.app_font_bold))
        g.addView(kit.text("Log in within ${com.app.hihlo.utils.AccountDeletion.GRACE_DAYS} days and tap Restore to keep it.", 12f, 0xFFB7C3DE.toInt(), R.font.app_font_regular),
            LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(com.intuit.sdp.R.dimen._4sdp) })
        grace.addView(g, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = px(com.intuit.sdp.R.dimen._9sdp) })
        root.addView(grace, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(com.intuit.sdp.R.dimen._10sdp) })

        kit.section(root, "REASON (OPTIONAL)")
        reasonText = kit.reasonBox(root, "Select a reason") {
            if (reasons.isEmpty()) {
                viewModel.hitDeleteAccountReason()
                return@reasonBox
            }
            kit.reasonSheet(requireActivity(), "Why are you leaving?", reasons.map { it.second }, reason?.second) { r ->
                reason = reasons.firstOrNull { it.second == r }
                reasonText.text = r
                reasonText.setTextColor(Color.WHITE)
            }
        }
    }

    private fun observe() {
        viewModel.getDeleteAccountReasonLiveData().observe(viewLifecycleOwner) {
            if (it.status == Status.SUCCESS && it.data?.status == 1) {
                reasons = it.data.payload.deleteReasons.orEmpty().mapNotNull { r ->
                    r.delete_reason?.takeIf { s -> s.isNotBlank() }?.let { s -> r.id to s.trim() }
                }
            }
        }
        viewModel.getDeleteAccountLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.LOADING -> ProcessDialog.showDialog(requireContext(), true)
                Status.SUCCESS -> {
                    ProcessDialog.dismissDialog(true)
                    if (it.data?.status == 1) {
                        sheet?.dismiss()
                        showScheduled()
                    } else {
                        Toast.makeText(requireContext(), it.data?.message ?: "Could not delete account, try again", Toast.LENGTH_SHORT).show()
                    }
                }
                Status.ERROR -> {
                    ProcessDialog.dismissDialog(true)
                    Toast.makeText(requireContext(), it.message ?: "Could not delete account, try again", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun openConfirm() {
        val googleLogin = Preferences.getStringPreference(requireContext(), LOGIN_TYPE) == "G"
        kit.confirmSheet(
            requireActivity(),
            icon = R.drawable.ic_sp_delete, iconTint = null, circleColor = 0xFF8A1E30.toInt(),
            title = "Delete your account?", sub = "You can restore it within ${com.app.hihlo.utils.AccountDeletion.GRACE_DAYS} days.",
            agreeText = "I understand any coins or earnings in my account will be lost.",
            askPassword = !googleLogin,
            actionText = "Delete account", actionBg = R.drawable.bg_ac_btn_red_bright,
            onForgot = { findNavController().navigate(R.id.forgotPasswordFragment, Bundle().apply { putString("from", "change_password") }) },
        ) { password, s, _ ->
            sheet = s
            val token = "Bearer " + Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload?.authToken
            viewModel.hitDeleteAccount(token, DeleteAccountRequest(
                reasonId = reason?.first?.toString(),
                password = password.takeIf { it.isNotEmpty() },
            ))
        }
    }

    /**
     * Ajay 2026-12-17: delete = 15 days to restore, not gone at once. The phone remembers the
     * delete (until the backend returns the dates on login) and shows the "scheduled for
     * deletion" screen right away; its buttons restore the account or log out.
     */
    private fun showScheduled() {
        val ctx = requireContext()
        val userId = Preferences.getCustomModelPreference<LoginResponse>(ctx, LOGIN_DATA)?.payload?.userId
        com.app.hihlo.utils.AccountDeletion.remember(ctx, userId)
        com.app.hihlo.utils.AccountDeletion.open(requireActivity())
        activity?.finish()
    }
}
