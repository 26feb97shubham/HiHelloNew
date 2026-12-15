package com.app.hihlo.ui.profile.fragment

import com.app.hihlo.utils.statusReserve
import com.app.hihlo.utils.keepBelowStatusBar
import android.os.Bundle
import androidx.fragment.app.Fragment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentBecomeCreatorStatusBinding
import com.app.hihlo.databinding.FragmentProfileSettingBinding
import com.app.hihlo.ui.home.activity.HomeActivity
import com.app.hihlo.ui.test.ui.applyVerifyFlowSystemBarInsets


class BecomeCreatorStatusFragment : Fragment() {
    private lateinit var binding: FragmentBecomeCreatorStatusBinding
    private var status = ""
    val navArgs : BecomeCreatorStatusFragmentArgs by navArgs()
    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentBecomeCreatorStatusBinding.inflate(layoutInflater)
        // Keep the header below the status bar (edge-to-edge). Shared helper: utils/SystemBarPadding.kt
        binding.root.keepBelowStatusBar(binding.root.statusReserve(resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._27sdp)))
        status = navArgs.status
        //(requireContext() as HomeActivity).setOnlineStatusVisibility(true)
        initViews()
        onClick()
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        requireActivity().applyVerifyFlowSystemBarInsets(binding.root)
    }

    private fun onClick() {
        binding.backButton.setOnClickListener {
            //(requireContext() as HomeActivity).setOnlineStatusVisibility(false)
            findNavController().popBackStack()
        }
        binding.exitButton.setOnClickListener {
            //(requireContext() as HomeActivity).setOnlineStatusVisibility(false)
            findNavController().popBackStack()
        }
    }

    private fun initViews() {
        binding.apply {
            when(status){
                "Accepted"->{
                    verifiedLayout.isVisible=true
                    underReviewLayout.isVisible=false
                }
                "Pending"->{
                    verifiedLayout.isVisible=false
                    underReviewLayout.isVisible=true
                }
            }
        }
    }

}