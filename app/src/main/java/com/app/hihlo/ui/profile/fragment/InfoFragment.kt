package com.app.hihlo.ui.profile.fragment

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigation.fragment.findNavController
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentInfoBinding

class InfoFragment : Fragment() {
    private var _binding: FragmentInfoBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentInfoBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val baseTopPadding = binding.root.paddingTop
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { root, insets ->
            root.setPadding(
                root.paddingLeft,
                baseTopPadding + insets.getInsets(WindowInsetsCompat.Type.statusBars()).top,
                root.paddingRight,
                root.paddingBottom
            )
            insets
        }
        binding.backButton.setOnClickListener { findNavController().popBackStack() }
        binding.aboutUs.setOnClickListener { openWebContent("about") }
        binding.contactUs.setOnClickListener {
            findNavController().navigate(R.id.contactUsFragment)
        }
        binding.termsAndConditions.setOnClickListener { openWebContent("termsCondition") }
        binding.privacyPolicy.setOnClickListener { openWebContent("privacy") }
        binding.faq.setOnClickListener { findNavController().navigate(R.id.faqFragment) }
    }

    private fun openWebContent(screen: String) {
        val url = when (screen) {
            "about" -> "https://hihlo.com/about-us"
            "termsCondition" -> "https://hihlo.com/terms-condition"
            else -> "https://hihlo.com/privacy-policy"
        }
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

        // findNavController().navigate(
        //     R.id.termsConditionsFragment,
        //     Bundle().apply { putString("screen", screen) }
        // )
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
