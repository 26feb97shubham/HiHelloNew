package com.app.hihlo.ui.profile.become_creater

import android.os.Bundle
import android.util.Log
import androidx.fragment.app.Fragment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentBenifitsOfCreatersBinding
import com.app.hihlo.model.get_profile.UserDetails
import com.app.hihlo.ui.profile.adapter.BeniftsAdapter
import com.app.hihlo.ui.profile.become_creater.view_model.CreatorsBenefitsViewModel
import com.app.hihlo.utils.network_utils.ProcessDialog
import com.app.hihlo.utils.padForSystemBars
import com.app.hihlo.utils.network_utils.Status
import com.google.gson.Gson
import kotlin.getValue

class BenifitsOfCreatersFragment : Fragment() {
    private lateinit var binding: FragmentBenifitsOfCreatersBinding
    private lateinit var beniftsAdapter: BeniftsAdapter
    private val viewModel: CreatorsBenefitsViewModel by viewModels()

    private var creatorStatus: String? = null
    private var rejectReason: String? = null

    var data = mutableListOf<UserDetails>()

//    override fun onCreate(savedInstanceState: Bundle?) {
//        super.onCreate(savedInstanceState)
//        arguments?.let {
//
//        }
//    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        arguments?.let {
            creatorStatus = it.getString("status")
            rejectReason = it.getString("reject_reason")

            Log.d("CreatorStatus", "status = $creatorStatus, rejectReason = $rejectReason")
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        binding = FragmentBenifitsOfCreatersBinding.inflate(layoutInflater)
        // Edge-to-edge: keep the header below the status bar and Cancel above the nav bar
        // (Ajay 2026-12-14: header and back button were cut at the top).
        binding.root.padForSystemBars()
        initViews()
        return binding.root
    }

    private fun initViews() {
        initViews1()

        rejectViews()

        loadRcv()
        binding.nexrButton.setOnClickListener {
            findNavController().navigate(R.id.addPhoneNumberFragment)
        }
        binding.cancelButton.setOnClickListener {
            findNavController().popBackStack()
        }
        binding.backButton.setOnClickListener {
            findNavController().popBackStack()
        }
        hitCreatorBenefitsApi()
    }

    private fun hitCreatorBenefitsApi() {
        viewModel.hitCreatorsBenefits()
        viewModel.getCreatorBenefitsLiveData().observe(viewLifecycleOwner) {
            when (it.status) {
                Status.SUCCESS -> {
                    Log.e("TAG", "Reels success: ${Gson().toJson(it)}")
                    if (it.data?.status==1){
                        if (it.data.code == 200){
                            val list = it.data.payload?.benefitsList
                            beniftsAdapter.setData(list)
                            Log.e("TAG", "hitCreatorBenefitsApi: $list", )
                        }else{
                            Toast.makeText(requireContext(), it.data.message, Toast.LENGTH_SHORT).show()
                        }
                    }else{
                        Toast.makeText(requireContext(), "${it.data?.message}", Toast.LENGTH_SHORT).show()
                    }
                    ProcessDialog.dismissDialog(true)
                }
                Status.LOADING -> {
                    ProcessDialog.showDialog(requireContext(), true)
                }
                Status.ERROR -> {
                    Log.e("TAG", "Login Failed: ${it.message}")
                    ProcessDialog.dismissDialog(true)
                }
            }
        }
    }

    private fun loadRcv() {
        binding.rcvBenifits.layoutManager = LinearLayoutManager(requireActivity(),
            LinearLayoutManager.VERTICAL,false)
        beniftsAdapter = BeniftsAdapter(requireActivity())
        binding.rcvBenifits.adapter = beniftsAdapter
    }

    private fun initViews1() {
        binding.apply {
            when(creatorStatus){
                "Rejected" -> {
                    normalLyt.isVisible = false
                    rejectLyt.isVisible = false
                    rejectedScreen.root.isVisible = true
                }

                else -> {
                    rejectLyt.isVisible = false
                    rejectedScreen.root.isVisible = false
                    normalLyt.isVisible = true
                }
            }
        }
    }

    private fun rejectViews() {
        binding.becomeCreatorAgainBtn.setOnClickListener {
            findNavController().navigate(R.id.addPhoneNumberFragment)
        }

        binding.becomeCreatorAgainCancelBtn.setOnClickListener {
            findNavController().popBackStack()
        }

        Log.d("CreatorStatus", rejectReason.toString())
        binding.rejectReason.text = rejectReason.orEmpty()

        // Rejected page per Ajay's 2026-12-14 screenshot (full screen, own header).
        val rejected = binding.rejectedScreen
        val reason = rejectReason?.trim().orEmpty()
        if (reason.isNotEmpty()) {
            // Server reason replaces the sample text.
            rejected.pvReasonTitle.text = reason
            rejected.pvReasonText.isVisible = false
        }
        rejected.pvBack.setOnClickListener { findNavController().popBackStack() }
        rejected.pvCancel.setOnClickListener { findNavController().popBackStack() }
        rejected.pvTryAgain.setOnClickListener {
            // Same restart as the old "Try Again" button.
            findNavController().navigate(R.id.addPhoneNumberFragment)
        }
        rejected.pvHelp.setOnClickListener {
            try {
                findNavController().navigate(R.id.faqFragment)
            } catch (e: Exception) {
                Log.e("CreatorStatus", "FAQ open failed: ${e.message}")
            }
        }
    }
}