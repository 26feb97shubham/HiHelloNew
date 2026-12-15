package com.app.hihlo.ui.profile.fragment

import com.app.hihlo.utils.statusReserve
import com.app.hihlo.utils.keepBelowStatusBar
import com.app.hihlo.utils.padForSystemBars
import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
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
        status = navArgs.status
        if (status == "Pending") {
            // Full-screen Pending page (own header): status bar on top, nav bar at the bottom.
            // Shared helper: utils/SystemBarPadding.kt (PR 162).
            binding.root.padForSystemBars()
        } else {
            // Keep the header below the status bar (edge-to-edge). Shared helper: utils/SystemBarPadding.kt
            binding.root.keepBelowStatusBar(binding.root.statusReserve(resources.getDimensionPixelSize(com.intuit.sdp.R.dimen._27sdp)))
        }
        //(requireContext() as HomeActivity).setOnlineStatusVisibility(true)
        initViews()
        onClick()
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // The Pending page is padded by padForSystemBars() above; this older listener would
        // overwrite that padding, so it stays only for the Accepted page.
        if (status != "Pending") requireActivity().applyVerifyFlowSystemBarInsets(binding.root)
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
                    underReviewLayout.isVisible=false
                    headerLayout.isVisible=false
                    pendingScreen.root.isVisible=true
                    initPendingScreen()
                }
            }
        }
    }

    /** Verification Pending page, Ajay screenshot 2026-12-15 (layout_verification_pending.xml). */
    private fun initPendingScreen() {
        val pending = binding.pendingScreen
        // "Request submitted" time comes from the server (created_at of the request).
        val submitted = formatRequestTime(navArgs.requestedAt)
        if (submitted != null) {
            pending.pvpSubmittedAt.text = submitted
        } else {
            pending.pvpSubmittedAt.isVisible = false
        }
        pending.pvpBack.setOnClickListener { findNavController().popBackStack() }
        pending.pvpOkay.setOnClickListener { findNavController().popBackStack() }
        pending.pvpHelp.setOnClickListener {
            try {
                findNavController().navigate(R.id.faqFragment)
            } catch (e: Exception) {
                Log.e("CreatorStatus", "FAQ open failed: ${e.message}")
            }
        }
        pending.pvpSupport.setOnClickListener {
            // Same Contact Us page as Settings > Info > Contact us.
            try {
                findNavController().navigate(R.id.contactUsFragment)
            } catch (e: Exception) {
                Log.e("CreatorStatus", "Contact us open failed: ${e.message}")
            }
        }
    }

    /** "2026-12-15T07:40:12.000Z" (UTC) -> "15 Dec 2026, 1:10 pm" in the phone's time zone. */
    private fun formatRequestTime(iso: String?): String? {
        if (iso.isNullOrBlank()) return null
        val clean = iso.trim().substringBefore('.').removeSuffix("Z").replace(' ', 'T')
        val date: Date = try {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.parse(clean)
        } catch (e: Exception) {
            null
        } ?: return null
        val day = SimpleDateFormat("d MMM yyyy", Locale.US).format(date)
        val time = SimpleDateFormat("h:mm a", Locale.US).format(date).lowercase(Locale.US)
        return "$day, $time"
    }

}