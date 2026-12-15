package com.app.hihlo.ui.profile.fragment

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.viewModels
import com.app.hihlo.databinding.FragmentLogoutDialogBinding
import com.app.hihlo.preferences.FCM_TOKEN
import com.app.hihlo.preferences.LOGIN_DATA
import com.app.hihlo.preferences.Preferences
import com.app.hihlo.ui.profile.view_model.SettingViewModel
import com.app.hihlo.ui.signUpToHome.LoginResponse
import com.app.hihlo.ui.signUpToHome.SignupFlowActivity
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.network_utils.Status
import com.google.gson.Gson

class LogoutDialogFragment : DialogFragment() {
    private lateinit var binding: FragmentLogoutDialogBinding
    private val viewModel: SettingViewModel by viewModels()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentLogoutDialogBinding.inflate(inflater, container, false)
        initViews()
        return binding.root
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.let { window ->
            window.setBackgroundDrawableResource(android.R.color.transparent)
            // Same window as the Delete all notifications popup: full width (the card's side
            // margins are in the layout), centred, 60% dim.
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            window.setGravity(Gravity.CENTER)
            window.setDimAmount(0.6f)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setObserver()
    }

    private fun initViews() {
        binding.apply {
            btnCancel.setOnClickListener {
                dismiss()
            }
            // Side padding of the full-width window counts as "outside" the card.
            dialogRoot.setOnClickListener { dismiss() }
            btnSignOut.setOnClickListener {
                performLogout()
            }
        }
    }

    fun performLogout() {
        dismiss()
        val currentSession = Preferences.getCustomModelPreference<LoginResponse>(requireContext(), LOGIN_DATA)
        if (currentSession != null) {
            com.app.hihlo.utils.AccountSessionManager.saveSession(requireContext(), currentSession)
        }
        Preferences.removeAllPreferencesExcept(requireContext(), listOf(FCM_TOKEN, com.app.hihlo.preferences.SAVED_ACCOUNTS_LIST))
        Preferences.setStringPreference(requireContext(), com.app.hihlo.preferences.IS_LOGIN, "0")
        val intent = Intent(requireContext(), SignupFlowActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK
        startActivity(intent)
        requireActivity().finish()
    }

    private fun setObserver() {
        viewModel.getLogoutUserLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Logout success: ${Gson().toJson(it)}")
                    performLogout()
                    ProcessDialog.dismissDialog(true)
                }
                Status.LOADING -> {
                    ProcessDialog.showDialog(requireContext(), true)
                }
                Status.ERROR -> {
                    Log.e("TAG", "Logout error: ${it.message}")
                    performLogout()
                    ProcessDialog.dismissDialog(true)
                }
            }
        }
    }
}