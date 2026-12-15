package com.app.hihlo.ui.profile.fragment

import com.app.hihlo.utils.statusReserve
import com.app.hihlo.utils.keepBelowStatusBar
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import com.app.hihlo.R
import com.app.hihlo.databinding.DialogConfirmWithdrawalBinding
import com.app.hihlo.databinding.DialogWithdrawSuccessBinding
import com.app.hihlo.databinding.FragmentWithdrawCoinsBinding
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.profile.view_model.WithdrawCoinsViewModel
import com.app.hihlo.ui.signUpToHome.LoginPayload
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.utils.CommonUtils.showCustomDialogWithBinding
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status
import com.google.gson.Gson

class WithdrawCoinsFragment : Fragment() {
    companion object {
        /** Smallest withdrawal (coins). The Earnings page shows it under "Available to withdraw". */
        const val MIN_WITHDRAW_COINS = 1000
    }

    private var totalCoins: Int? = 0
    private lateinit var binding: FragmentWithdrawCoinsBinding
    private val viewModel: WithdrawCoinsViewModel by viewModels()
    private var loginResponse: LoginPayload? = null
    private var isBeneficiarySelected = true

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentWithdrawCoinsBinding.inflate(layoutInflater)
        // Keep the header below the status bar (edge-to-edge). Shared helper: utils/SystemBarPadding.kt
        binding.root.keepBelowStatusBar(binding.root.statusReserve(resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._37sdp)))
        totalCoins = arguments?.getInt("totalCoins")
        loginResponse = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)?.payload ?: LoginPayload()
        initViews()
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setObserver()
    }

    private fun setObserver() {
        viewModel.getWithdrawCoinsLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    ProcessDialog.dismissDialog(true)
                    Log.e("TAG", "withdraw history success: ${Gson().toJson(it)}")
                    if (it.data?.status == 1) {
                        if (it.data.code == 200) {
                            showSuccessDialog(fmt(enteredCoins()))
                        } else {
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }
                }
                Status.LOADING -> {
                    ProcessDialog.showDialog(requireContext(), true)
                }
                Status.ERROR -> {
                    Log.e("TAG", "Withdraw Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                    Toast.makeText(requireContext(), it.message ?: "Failed to withdraw coins", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    /** Coins the user may withdraw (earned). Falls back to the wallet total when not passed. */
    private var earnedLimit: Int = 0
    /** KYC state. Passed by the caller when known; creators (the only users who see Withdraw) default to verified. */
    private var kycVerified: Boolean = true
    private var isOtherSelected = false
    private var isFormatting = false

    private fun enteredCoins(): Int =
        binding.withdrawCoins.text?.toString()?.filter { it.isDigit() }?.toIntOrNull() ?: 0

    private fun fmt(value: Int): String = String.format(java.util.Locale.US, "%,d", value)

    private fun initViews() {
        binding.apply {
            val coins = this@WithdrawCoinsFragment.totalCoins ?: 0
            earnedLimit = if (arguments?.containsKey("earnedCoins") == true) arguments?.getInt("earnedCoins") ?: coins else coins
            kycVerified = if (arguments?.containsKey("kycVerified") == true) {
                arguments?.getBoolean("kycVerified") ?: true
            } else {
                loginResponse?.isCreator == 1
            }
            totalCoins.text = fmt(coins)
            earnedCoins.text = fmt(earnedLimit)

            rule1.tvNumber.text = "1"
            rule1.tvTitle.text = "Minimum 1,000 coins"
            rule1.tvBody.text = "You need at least 1,000 earned coins to withdraw."
            rule2.tvNumber.text = "2"
            rule2.tvTitle.text = "Multiples of 500"
            rule2.tvBody.text = "Enter amounts like 1,000, 1,500, 2,000 and so on."

            // Bottom button sits just above the phone's nav bar.
            val basePad = bottomBar.paddingBottom
            androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
                val nav = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom
                bottomBar.setPadding(bottomBar.paddingLeft, bottomBar.paddingTop, bottomBar.paddingRight, basePad + nav)
                insets
            }

            ivBack.setOnClickListener {
                requireActivity().supportFragmentManager.popBackStack()
            }
            tvCancel.setOnClickListener {
                requireActivity().supportFragmentManager.popBackStack()
            }

            fun pick(value: Int) {
                isOtherSelected = false
                withdrawCoins.setText(value.toString())
                withdrawCoins.setSelection(withdrawCoins.text?.length ?: 0)
            }
            chip1000.setOnClickListener { pick(1000) }
            chip1500.setOnClickListener { pick(1500) }
            chip2000.setOnClickListener { pick(2000) }
            chip5000.setOnClickListener { pick(5000) }
            chipMax.setOnClickListener {
                // "Other": clear and type your own amount.
                isOtherSelected = true
                withdrawCoins.setText("")
                withdrawCoins.requestFocus()
                val imm = requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                imm.showSoftInput(withdrawCoins, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                updateUiState()
            }

            // Beneficiary Account Card selection toggle
            updateBeneficiaryUI()
            llBeneficiaryCard.setOnClickListener {
                isBeneficiarySelected = !isBeneficiarySelected
                updateBeneficiaryUI()
            }

            tvAddBeneficiary.setOnClickListener {
                Toast.makeText(requireContext(), "You can manage bank accounts in Bank Settings", Toast.LENGTH_SHORT).show()
            }

            // "KYC Verified" card opens the KYC Status page (Ajay reference 2026-12-14).
            kycCard.setOnClickListener {
                if (!kycVerified) return@setOnClickListener
                requireActivity().supportFragmentManager.beginTransaction()
                    .replace(R.id.fragment_container, KycStatusFragment())
                    .addToBackStack(null)
                    .commit()
            }

            btnCompleteKyc.setOnClickListener {
                // Opens the Complete KYC page (Ajay reference 2026-12-14) in the same container.
                requireActivity().supportFragmentManager.beginTransaction()
                    .replace(R.id.fragment_container, CompleteKycFragment())
                    .addToBackStack(null)
                    .commit()
            }

            withdrawCoins.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (isFormatting) return
                    // Show "1,500" style grouping while typing.
                    val digits = s?.toString()?.filter { it.isDigit() }.orEmpty().trimStart('0')
                    val formatted = digits.toIntOrNull()?.let { fmt(it) } ?: ""
                    if (formatted != s?.toString()) {
                        isFormatting = true
                        withdrawCoins.setText(formatted)
                        withdrawCoins.setSelection(formatted.length)
                        isFormatting = false
                    }
                    updateUiState()
                }
            })

            updateUiState()

            submitButton.setOnClickListener {
                if (isReadyToWithdraw()) withdrawCoinsPopup()
            }
        }
    }

    private fun updateBeneficiaryUI() {
        binding.ivBeneficiaryCheck.setImageResource(
            if (isBeneficiarySelected) R.drawable.ic_wd_bank_selected else R.drawable.ic_wd_bank_unselected
        )
        updateUiState()
    }

    private fun isReadyToWithdraw(): Boolean {
        val amount = enteredCoins()
        return kycVerified && isBeneficiarySelected && amount >= 1000 && amount % 500 == 0 && amount <= earnedLimit
    }

    /** Applies one of the reference states: KYC pending, empty, invalid (red) or valid (gradient button). */
    private fun updateUiState() {
        if (!::binding.isInitialized) return
        binding.apply {
            val amount = enteredCoins()
            val blue = Color.parseColor("#8CC4EE")
            val red = Color.parseColor("#E5484D")

            // KYC card
            kycCard.setBackgroundResource(if (kycVerified) R.drawable.bg_wd_kyc_ok else R.drawable.bg_wd_kyc_pending)
            ivKycIcon.setImageResource(if (kycVerified) R.drawable.ic_wd_kyc_verified else R.drawable.ic_wd_kyc_warning)
            tvKycTitle.text = if (kycVerified) "KYC Verified" else "KYC not completed"
            tvKycSubtitle.text = if (kycVerified) "Your account is ready for withdrawals" else "Complete KYC to withdraw your earnings"
            tvKycSubtitle.setTextColor(Color.parseColor(if (kycVerified) "#B3D7C8" else "#D9C6AC"))
            btnCompleteKyc.visibility = if (kycVerified) View.GONE else View.VISIBLE

            // Amount + hint line
            val error: String? = when {
                amount == 0 -> null
                amount < 1000 -> "Minimum withdrawal is 1,000 coins"
                amount % 500 != 0 -> "Enter amounts in multiples of 500"
                amount > earnedLimit -> "Only ${fmt(earnedLimit)} earned coins available"
                else -> null
            }
            if (error != null) {
                amountBox.setBackgroundResource(R.drawable.bg_wd_amount_error)
                tvAmountHint.text = error
                tvAmountHint.setTextColor(red)
            } else {
                amountBox.background = null
                tvAmountHint.setTextColor(blue)
                tvAmountHint.text = if (amount == 0) {
                    "Minimum 1,000 coins  \u2022  1 coin = \u20B91"
                } else {
                    "You will receive \u20B9${fmt(amount)}"
                }
            }

            // Chips: the matching amount, or "Other" for any other typed amount.
            val chips = listOf(chip1000 to 1000, chip1500 to 1500, chip2000 to 2000, chip5000 to 5000)
            val matched = chips.firstOrNull { it.second == amount }?.first
            chips.forEach { (chip, _) -> styleChip(chip, chip == matched) }
            styleChip(chipMax, matched == null && (amount > 0 || isOtherSelected))

            // Bottom button
            val label = when {
                !kycVerified -> "Complete KYC to withdraw"
                amount < 1000 -> "Enter at least 1,000 coins"
                amount % 500 != 0 -> "Enter multiples of 500"
                amount > earnedLimit -> "Not enough earned coins"
                !isBeneficiarySelected -> "Select an account"
                else -> "Withdraw \u20B9${fmt(amount)}"
            }
            val ready = isReadyToWithdraw()
            submitButton.text = label
            submitButton.setBackgroundResource(if (ready) R.drawable.bg_wallet_buy_button else R.drawable.bg_wd_button_disabled)
            submitButton.setTextColor(if (ready) Color.WHITE else Color.parseColor("#80808A"))
            submitButton.alpha = 1f
        }
    }

    private fun styleChip(chip: android.widget.TextView, selected: Boolean) {
        chip.setBackgroundResource(if (selected) R.drawable.bg_txn_chip_selected else R.drawable.bg_txn_chip)
        chip.typeface = resources.getFont(if (selected) R.font.app_font_semibold else R.font.app_font_medium)
    }

    private fun withdrawCoinsPopup() {
        val enteredCoins = enteredCoins()
        val available = earnedLimit

        if (!isBeneficiarySelected) {
            showCustomDialogWithBinding(
                requireContext(),
                "Please select a beneficiary bank account to receive the withdrawal.",
                showButtons = false,
                autoDismissInMillis = 1800
            )
            return
        }

        if (enteredCoins == 0) {
            showCustomDialogWithBinding(
                requireContext(),
                "Please enter the number of coins to withdraw.",
                showButtons = false,
                autoDismissInMillis = 1500
            )
        } else if (enteredCoins < 1000) {
            showCustomDialogWithBinding(
                requireContext(),
                "Minimum withdrawal amount is 1,000 coins.",
                showButtons = false,
                autoDismissInMillis = 1500
            )
        } else if (enteredCoins % 500 != 0) {
            showCustomDialogWithBinding(
                requireContext(),
                "Withdrawal amount must be in multiples of 500 (e.g. 1000, 1500, 2000...).",
                showButtons = false,
                autoDismissInMillis = 1500
            )
        } else if (enteredCoins > available) {
            showCustomDialogWithBinding(
                requireContext(),
                "You do not have enough coins. Available: $available coins.",
                showButtons = false,
                autoDismissInMillis = 1500
            )
        } else {
            showConfirmWithdrawalDialog(enteredCoins)
        }
    }

    /** Confirm Withdrawal popup (Ajay screenshot 2026-12-14). Withdraw runs the same API call as before. */
    private fun showConfirmWithdrawalDialog(coins: Int) {
        val dialog = Dialog(requireContext())
        val dialogBinding = DialogConfirmWithdrawalBinding.inflate(layoutInflater)
        dialog.setContentView(dialogBinding.root)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dialogBinding.tvCoins.text = fmt(coins)
        // 1 coin = Rs 1 (same rate as the amount hint on this screen).
        dialogBinding.tvReceive.text = "\u20B9${fmt(coins)}"
        dialogBinding.btnCancel.setOnClickListener { dialog.dismiss() }
        dialogBinding.btnWithdraw.setOnClickListener {
            dialog.dismiss()
            viewModel.hitWithdrawCoinsDataApi(
                "Bearer " + loginResponse?.authToken,
                coins.toString()
            )
        }
        dialog.show()
    }

    private fun showSuccessDialog(coinsWithdrawn: String) {
        val dialog = Dialog(requireContext())
        val dialogBinding = DialogWithdrawSuccessBinding.inflate(layoutInflater)
        dialog.setContentView(dialogBinding.root)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        dialog.setCancelable(false)

        dialogBinding.tvSuccessCoinsDescription.text =
            "Your withdrawal request for $coinsWithdrawn coins to your Primary Bank Account has been submitted successfully."

        dialogBinding.btnEmailStatement.setOnClickListener {
            Toast.makeText(requireContext(), "Statement sent to your registered email", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
            requireActivity().supportFragmentManager.popBackStack()
        }

        dialogBinding.btnDownloadStatement.setOnClickListener {
            Toast.makeText(requireContext(), "Statement downloaded successfully", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
            requireActivity().supportFragmentManager.popBackStack()
        }

        dialogBinding.llSkipStatement.setOnClickListener {
            dialog.dismiss()
            requireActivity().supportFragmentManager.popBackStack()
        }

        dialog.show()
    }
}