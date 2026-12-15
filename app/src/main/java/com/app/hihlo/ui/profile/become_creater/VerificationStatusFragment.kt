package com.app.hihlo.ui.profile.become_creater

import com.app.hihlo.utils.keepBelowStatusBar
import android.os.Bundle
import androidx.fragment.app.Fragment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentVerificationStatusBinding

class VerificationStatusFragment : Fragment() {
    private lateinit var binding: FragmentVerificationStatusBinding
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {

        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        binding = FragmentVerificationStatusBinding.inflate(layoutInflater)
        // Keep the header below the status bar (edge-to-edge). Shared helper: utils/SystemBarPadding.kt
        binding.root.keepBelowStatusBar()
        initViews()
        return binding.root
    }

    private fun initViews() {
        binding.ivBack.setOnClickListener {
            findNavController().popBackStack()
        }
    }
}