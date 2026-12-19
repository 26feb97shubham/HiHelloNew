package com.app.hihlo.ui.profile.fragment

import android.content.DialogInterface
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.app.hihlo.R
import com.app.hihlo.databinding.BottomSheetBuyCoinsBinding
import com.app.hihlo.model.recharge_package.response.RechargePackageListResponse
import com.app.hihlo.ui.profile.activity.RechargeCoinsActivity
import com.app.hihlo.ui.profile.adapter.AdapterRechargeCoins
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/**
 * Buy Coins sheet (Ajay 2026-12-19): the Wallet page's bottom "Buy Coins" button opens this.
 * Same coin pack tiles as before; a tile tap only selects it, the gradient "Buy N coins" button
 * starts the Razorpay payment. Payment, add-coins API and the pack list stay in
 * [RechargeCoinsActivity] (it is the Razorpay PaymentResultListener); this sheet only shows
 * them. Opens fully (no half state); the page behind is dimmed and, on Android 12+, blurred.
 */
class BuyCoinsBottomSheet : BottomSheetDialogFragment() {

    companion object {
        const val TAG = "BuyCoinsBottomSheet"
    }

    private var _binding: BottomSheetBuyCoinsBinding? = null
    private val binding get() = _binding!!
    private var blurredView: View? = null

    private val host get() = activity as? RechargeCoinsActivity

    override fun getTheme(): Int = R.style.BuyCoinsSheetTheme

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = BottomSheetBuyCoinsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        showPackages(host?.currentPackages() ?: emptyList())
        binding.btnBuy.setOnClickListener {
            val activity = host ?: return@setOnClickListener
            if (activity.selectedCoins.isBlank()) return@setOnClickListener
            dismiss()
            activity.startPayment(activity)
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
        _binding?.btnBuy?.text = "Buy $count coins  \u00B7  \u20B9$count"
    }

    override fun onStart() {
        super.onStart()
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
        setPageBlur(true)
    }

    override fun onDismiss(dialog: DialogInterface) {
        setPageBlur(false)
        super.onDismiss(dialog)
    }

    override fun onDestroyView() {
        setPageBlur(false)
        super.onDestroyView()
        _binding = null
    }

    /** Blur the Wallet page behind the sheet, as in Ajay's screenshot (Android 12+ only). */
    private fun setPageBlur(on: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (on) {
            val page = activity?.findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0) ?: return
            val radius = 10f * page.resources.displayMetrics.density
            page.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP))
            blurredView = page
        } else {
            blurredView?.setRenderEffect(null)
            blurredView = null
        }
    }
}
