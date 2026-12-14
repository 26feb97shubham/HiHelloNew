package com.app.hihlo.ui.profile.fragment

import android.graphics.Paint
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import com.app.hihlo.databinding.FragmentCompleteKycBinding

/**
 * Complete KYC page (Ajay reference 2026-12-14), opened from the Withdraw Money
 * "Complete KYC" pill. UI only for now: there is no KYC / DigiLocker API in the app yet,
 * so every action shows a "coming soon" message and nothing is marked verified.
 */
class CompleteKycFragment : Fragment() {

    private lateinit var binding: FragmentCompleteKycBinding

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentCompleteKycBinding.inflate(inflater, container, false)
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
    }

    private fun comingSoon(what: String) {
        Toast.makeText(requireContext(), "$what is coming soon", Toast.LENGTH_SHORT).show()
    }
}
