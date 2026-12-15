package com.app.hihlo.ui.profile.fragment

import com.app.hihlo.utils.statusReserve
import com.app.hihlo.utils.keepBelowStatusBar
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentCompleteKycBinding

/**
 * Complete KYC page (Ajay reference 2026-12-14), opened from the Withdraw Money
 * "Complete KYC" pill. UI only for now: there is no KYC / DigiLocker API in the app yet,
 * so every action shows a "coming soon" message and nothing is marked verified.
 *
 * Bank step state (second reference shot): shown only when the caller passes the real
 * verified Aadhaar name (ARG_AADHAAR_NAME) and masked PAN (ARG_PAN_MASKED). Steps 1-2 then
 * collapse as green "Verified" cards and step 3 opens the bank form. No sample data is used.
 */
class CompleteKycFragment : Fragment() {

    private lateinit var binding: FragmentCompleteKycBinding

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentCompleteKycBinding.inflate(inflater, container, false)
        // Keep the header below the status bar (edge-to-edge). Shared helper: utils/SystemBarPadding.kt
        binding.root.keepBelowStatusBar(binding.root.statusReserve(resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._37sdp)))
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.apply {
                // Bottom button sits just above the phone's nav bar.
                val basePad = bottomBar.paddingBottom
                ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
                    val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
                    bottomBar.setPadding(bottomBar.paddingLeft, bottomBar.paddingTop, bottomBar.paddingRight, basePad + nav)
                    insets
                }
                ViewCompat.requestApplyInsets(root)

                tvVideoKyc.paintFlags = tvVideoKyc.paintFlags or Paint.UNDERLINE_TEXT_FLAG

                ivBack.setOnClickListener { requireActivity().supportFragmentManager.popBackStack() }
                btnVerify.setOnClickListener { comingSoon("DigiLocker verification") }
                step1.setOnClickListener { comingSoon("DigiLocker verification") }
                step2.setOnClickListener { comingSoon("PAN verification") }
                step3.setOnClickListener { comingSoon("Bank account verification") }
                tvVideoKyc.setOnClickListener { comingSoon("Video KYC") }
        }

        val aadhaarName = arguments?.getString(ARG_AADHAAR_NAME)
        val panMasked = arguments?.getString(ARG_PAN_MASKED)
        if (!aadhaarName.isNullOrBlank() && !panMasked.isNullOrBlank()) {
            showBankStep(aadhaarName, panMasked)
        }
    }

    /** Aadhaar + PAN done: collapse them as verified and open the bank account form. */
    private fun showBankStep(aadhaarName: String, panMasked: String) {
        binding.apply {
            kycInfoCard.isVisible = false
            tvStepsTitle.isVisible = false
            privacyCard.isVisible = false
            tvVideoKycQuestion.isVisible = false
            tvVideoKyc.isVisible = false

            markDone(step1, tvStep1Number, ivStep1Done, tvStep1Title, tvStep1Verified)
            markDone(step2, tvStep2Number, ivStep2Done, tvStep2Title, tvStep2Verified)
            tvStep1Body.text = "Name: $aadhaarName"
            tvStep2Body.text = "$panMasked  \u2022  Name matches"
            step1.setOnClickListener(null)
            step2.setOnClickListener(null)
            // Collapsed verified cards sit tighter in the reference (33sdp tall, 6sdp gaps).
            val cardH = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._33sdp)
            val gap = resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._6sdp)
            listOf(step1, step2).forEach { it.layoutParams.height = cardH }
            (step2.layoutParams as ViewGroup.MarginLayoutParams).topMargin = gap
            (step3Card.layoutParams as ViewGroup.MarginLayoutParams).topMargin = gap
            step1.requestLayout()

            step3Card.setBackgroundResource(R.drawable.bg_kyc_step_active)
            tvStep3Number.setBackgroundResource(R.drawable.bg_kyc_step_number_active)
            tvStep3Number.setTextColor(Color.WHITE)
            tvStep3Title.setTextColor(Color.WHITE)
            tvStep3Body.text = "Enter your bank details to verify"
            ivStep3Chevron.isVisible = true
            bankForm.isVisible = true
            step3.setOnClickListener {
                bankForm.isVisible = !bankForm.isVisible
                ivStep3Chevron.rotation = if (bankForm.isVisible) 0f else 180f
        }

        etHolderName.setText(aadhaarName)
        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = updateBankForm()
        }
        listOf(etHolderName, etAccountNumber, etConfirmAccount, etIfsc).forEach { it.addTextChangedListener(watcher) }
        updateBankForm()

        btnVerifyBank.setOnClickListener {
            if (isBankFormValid()) comingSoon("Bank account verification")
        }
        tvUpiVerify.setOnClickListener { comingSoon("UPI verification") }

        // Bottom button waits for the bank step.
        btnVerify.text = "Verify bank to continue"
        btnVerify.setBackgroundResource(R.drawable.bg_wd_button_disabled)
        btnVerify.setTextColor(Color.parseColor("#95959F"))
        btnVerify.setOnClickListener(null)
        }
    }

    private fun markDone(card: View, number: View, done: View, title: android.widget.TextView, pill: View) {
        card.setBackgroundResource(R.drawable.bg_kyc_step_done)
        number.isVisible = false
        done.isVisible = true
        title.setTextColor(Color.WHITE)
        pill.isVisible = true
    }

    private fun holder() = binding.etHolderName.text?.toString()?.trim().orEmpty()
    private fun account() = binding.etAccountNumber.text?.toString()?.trim().orEmpty()
    private fun confirm() = binding.etConfirmAccount.text?.toString()?.trim().orEmpty()
    private fun ifsc() = binding.etIfsc.text?.toString()?.trim()?.uppercase().orEmpty()

    private fun isAccountValid() = account().length in 9..18 && account().all { it.isDigit() }
    private fun isIfscValid() = IFSC_REGEX.matches(ifsc())

    private fun isBankFormValid() =
        holder().length >= 3 && isAccountValid() && confirm() == account() && isIfscValid()

    private fun updateBankForm() {
        binding.apply {
            ivHolderOk.isVisible = holder().length >= 3
            ivConfirmOk.isVisible = isAccountValid() && confirm() == account()
            ivIfscOk.isVisible = isIfscValid()
            val ready = isBankFormValid()
            btnVerifyBank.alpha = if (ready) 1f else 0.45f
            btnVerifyBank.isEnabled = ready
        }
    }

    companion object {
        const val ARG_AADHAAR_NAME = "aadhaarName"
        const val ARG_PAN_MASKED = "panMasked"
        private val IFSC_REGEX = Regex("^[A-Z]{4}0[A-Z0-9]{6}$")
    }

    private fun comingSoon(what: String) {
        Toast.makeText(requireContext(), "$what is coming soon", Toast.LENGTH_SHORT).show()
    }
}
