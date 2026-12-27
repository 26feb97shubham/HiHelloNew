package com.app.hihlo.ui.profile.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.app.hihlo.R
import com.app.hihlo.databinding.BottomSheetBuyCoinsBinding
import com.app.hihlo.model.recharge_package.response.RechargePackageListResponse
import com.app.hihlo.ui.profile.adapter.AdapterRechargeCoins
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/**
 * Buy Coins sheet, opened by "Buy Coins" on the Wallet page and "Add" on Transaction History.
 * A tile tap only selects it; the "Buy N coins" button starts the Razorpay payment. Payment,
 * add-coins API and the pack list stay in the [BuyCoinsHost] activity (it is the Razorpay
 * PaymentResultListener); this sheet only shows them. Opens fully (no half state); the page
 * behind is dimmed (Ajay 2026-12-27: no blur).
 */
class BuyCoinsBottomSheet : BottomSheetDialogFragment() {

    companion object {
        const val TAG = "BuyCoinsBottomSheet"
    }

    private var _binding: BottomSheetBuyCoinsBinding? = null
    private val binding get() = _binding!!

    private val host get() = activity as? BuyCoinsHost

    override fun getTheme(): Int = R.style.BuyCoinsSheetTheme

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = BottomSheetBuyCoinsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        showPackages(host?.currentPackages() ?: emptyList())
        binding.btnBuy.setOnClickListener {
            val h = host ?: return@setOnClickListener
            if (h.selectedCoins.isBlank()) return@setOnClickListener
            dismiss()
            h.startCoinPayment()
        }
    }

    /** Called again by the activity when the pack list arrives after the sheet opened. */
    fun showPackages(packages: List<RechargePackageListResponse.Payload>) {
        val b = _binding ?: return
        if (packages.isEmpty()) return
        val adapter = AdapterRechargeCoins(packages) { pack -> select(pack) }
        val keep = packages.indexOfFirst { it.coins.toString() == host?.selectedCoins }
        adapter.selectedPosition = if (keep >= 0) keep else 0
        b.rvPacks.adapter = adapter
        packages.getOrNull(adapter.selectedPosition)?.let { select(it) }
    }

    private fun select(pack: RechargePackageListResponse.Payload) {
        host?.selectedCoins = pack.coins.toString()
        val count = AdapterRechargeCoins.formatCount(pack.coins)
        // 1 Rupee per coin
        _binding?.tvPrice?.text = "\u20B9$count"
        _binding?.btnBuy?.text = "Buy $count coins"
    }

    override fun onStart() {
        super.onStart()
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
