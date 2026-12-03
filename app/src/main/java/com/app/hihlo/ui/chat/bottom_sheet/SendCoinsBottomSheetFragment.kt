package com.app.hihlo.ui.chat.bottom_sheet

import android.app.Dialog
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.content.ContextCompat
import com.app.hihlo.R
import com.app.hihlo.databinding.FragmentSendCoinsBottomSheetBinding
import com.app.hihlo.model.recharge_package.response.RechargePackageListResponse
import com.app.hihlo.ui.chat.adapter.AdapterSendCoinsBottomSheet
import com.app.hihlo.utils.CommonUtils.toPx
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel

class SendCoinsBottomSheetFragment(val totalAvailableCoins: Int?) : BottomSheetDialogFragment() {
    private var screen: String = ""
    private var userId: String = ""
    private var _binding: FragmentSendCoinsBottomSheetBinding? = null
    private val binding get() = _binding!!
    var onCoinsSelected: ((RechargePackageListResponse.Payload) -> Unit)? = null

    var onBottomSheetDismissed: (() -> Unit)? = null

    private val coinOptions = listOf(1, 5, 10, 20, 50, 100, 200, 500, 1000).map { coinsCount ->
        RechargePackageListResponse.Payload(
            base_price = "0",
            coins = coinsCount,
            final_price = "0",
            gst_rate = "0",
            id = coinsCount,
            is_most_popular = 0
        )
    }

    override fun getTheme(): Int = R.style.BottomSheetDialogTheme

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentSendCoinsBottomSheetBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog

        dialog.setOnShowListener {
            val bottomSheet = dialog.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)
            bottomSheet?.let {
                val behavior = BottomSheetBehavior.from(it)

                val cornerRadius = 25f.toPx(requireContext())
                val shapeDrawable = MaterialShapeDrawable(
                    ShapeAppearanceModel.Builder()
                        .setTopLeftCorner(CornerFamily.ROUNDED, cornerRadius)
                        .setTopRightCorner(CornerFamily.ROUNDED, cornerRadius)
                        .build()
                )
                shapeDrawable.fillColor = ColorStateList.valueOf(ContextCompat.getColor(requireContext(), R.color.bottom_sheet_color))
                it.background = shapeDrawable
            }
        }

        return dialog
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        onClick()
        binding.totalCoins.text = "${totalAvailableCoins ?: 0}"
        screen = arguments?.getString("screen") ?: ""
        userId = arguments?.getString("userId") ?: ""

        binding.coinsTypeRecycler.adapter = AdapterSendCoinsBottomSheet(coinOptions, ::getSelectedCoins)
    }

    private fun onClick() {
        binding.closePredefined.setOnClickListener {
            dismiss()
        }
    }

    fun getSelectedCoins(data: RechargePackageListResponse.Payload) {
        dismiss()
        onCoinsSelected?.invoke(data)
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        onBottomSheetDismissed?.invoke()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}