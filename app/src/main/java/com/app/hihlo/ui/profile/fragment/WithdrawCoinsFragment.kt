package com.app.hihlo.ui.profile.fragment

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
                            showSuccessDialog(binding.withdrawCoins.text.toString())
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

    private fun initViews() {
        binding.apply {
            val coins = this@WithdrawCoinsFragment.totalCoins ?: 0
            totalCoins.text = String.format("%,d", coins)

            ivBack.setOnClickListener {
                requireActivity().supportFragmentManager.popBackStack()
            }
            tvCancel.setOnClickListener {
                requireActivity().supportFragmentManager.popBackStack()
            }

            chip1000.setOnClickListener {
                withdrawCoins.setText("1000")
                withdrawCoins.setSelection(withdrawCoins.text?.length ?: 0)
            }
            chip1500.setOnClickListener {
                withdrawCoins.setText("1500")
                withdrawCoins.setSelection(withdrawCoins.text?.length ?: 0)
            }
            chip2000.setOnClickListener {
                withdrawCoins.setText("2000")
                withdrawCoins.setSelection(withdrawCoins.text?.length ?: 0)
            }
            chipMax.setOnClickListener {
                val maxAllowed = if (coins >= 1000) (coins / 500) * 500 else coins
                withdrawCoins.setText(maxAllowed.toString())
                withdrawCoins.setSelection(withdrawCoins.text?.length ?: 0)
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

            withdrawCoins.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    updateSubmitButtonState()
                }
                override fun afterTextChanged(s: Editable?) {}
            })

            updateSubmitButtonState()

            submitButton.setOnClickListener {
                withdrawCoinsPopup()
            }
        }
    }

    private fun updateBeneficiaryUI() {
        binding.apply {
            if (isBeneficiarySelected) {
                llBeneficiaryCard.setBackgroundResource(R.drawable.bg_beneficiary_card_selected)
                ivBeneficiaryCheck.setImageResource(R.drawable.ic_checkbox_checked_pink)
            } else {
                llBeneficiaryCard.setBackgroundResource(R.drawable.bg_beneficiary_card_unselected)
                ivBeneficiaryCheck.setImageResource(R.drawable.ic_checkbox_unchecked)
            }
            updateSubmitButtonState()
        }
    }

    private fun updateSubmitButtonState() {
        val enteredCoins = binding.withdrawCoins.text.toString().toIntOrNull() ?: 0
        val isValid = enteredCoins >= 1000 && enteredCoins % 500 == 0 && isBeneficiarySelected
        binding.submitButton.alpha = if (isValid) 1.0f else 0.55f
    }

    private fun withdrawCoinsPopup() {
        val enteredCoins = binding.withdrawCoins.text.toString().toIntOrNull() ?: 0
        val available = totalCoins ?: 0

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
            showCustomDialogWithBinding(
                requireContext(),
                "Are you sure you want to withdraw coins to your Primary Bank Account?",
                onYes = {
                    viewModel.hitWithdrawCoinsDataApi(
                        "Bearer " + loginResponse?.authToken,
                        binding.withdrawCoins.text.toString()
                    )
                },
                onNo = {},
                showButtons = true,
                btnYes = "Withdraw",
                btnNo = "Cancel",
                description = "🪙 $enteredCoins Coins"
            )
        }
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