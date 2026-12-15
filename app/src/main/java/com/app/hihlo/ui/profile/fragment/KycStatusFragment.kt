package com.app.hihlo.ui.profile.fragment

import com.app.hihlo.utils.statusReserve
import com.app.hihlo.utils.keepBelowStatusBar
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import com.app.hihlo.databinding.FragmentKycStatusBinding

/**
 * KYC Status (verified) page, Ajay reference 2026-12-14. Opened from the Withdraw Money
 * "KYC Verified" card. There is no KYC API yet, so the detail rows are filled only from
 * real values passed in the arguments; any row without data stays hidden (no sample data).
 */
class KycStatusFragment : Fragment() {

    private lateinit var binding: FragmentKycStatusBinding

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentKycStatusBinding.inflate(inflater, container, false)
        // Keep the header below the status bar (edge-to-edge). Shared helper: utils/SystemBarPadding.kt
        binding.root.keepBelowStatusBar(binding.root.statusReserve(resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._37sdp)))
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.apply {
            val basePad = bottomBar.paddingBottom
            ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
                val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
                bottomBar.setPadding(bottomBar.paddingLeft, bottomBar.paddingTop, bottomBar.paddingRight, basePad + nav)
                insets
            }
            ViewCompat.requestApplyInsets(root)

            val args = arguments
            val bank = listOfNotNull(
                args?.getString(ARG_BANK_NAME)?.takeIf { it.isNotBlank() },
                args?.getString(ARG_BANK_MASKED)?.takeIf { it.isNotBlank() }
            ).joinToString("  ")
            val rows = listOf(
                Triple(rowName, null, args?.getString(ARG_NAME)),
                Triple(rowAadhaar, divAadhaar, if (args?.getBoolean(ARG_AADHAAR_VERIFIED) == true) "Verified via DigiLocker" else null),
                Triple(rowPan, divPan, args?.getString(ARG_PAN_MASKED)),
                Triple(rowBank, divBank, bank)
            )
            val values = listOf(tvNameValue, tvAadhaarValue, tvPanValue, tvBankValue)
            var anyShown = false
            rows.forEachIndexed { i, (row, divider, value) ->
                val show = !value.isNullOrBlank()
                values[i].text = value
                row.isVisible = show
                divider?.isVisible = show && anyShown
                if (show) anyShown = true
            }
            detailsCard.isVisible = anyShown

            ivBack.setOnClickListener { requireActivity().supportFragmentManager.popBackStack() }
            // Opened on top of Withdraw Money, so going back lands on Withdraw.
            btnGoToWithdraw.setOnClickListener { requireActivity().supportFragmentManager.popBackStack() }
        }
    }

    companion object {
        const val ARG_NAME = "kycName"
        const val ARG_AADHAAR_VERIFIED = "aadhaarVerified"
        const val ARG_PAN_MASKED = "panMasked"
        const val ARG_BANK_NAME = "bankName"
        const val ARG_BANK_MASKED = "bankMasked"
    }
}
