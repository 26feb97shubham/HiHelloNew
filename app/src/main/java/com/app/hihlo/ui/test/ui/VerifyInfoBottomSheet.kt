package com.app.hihlo.ui.test.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.app.hihlo.ui.test.ui.VerifyIntroActivity
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.app.hihlo.R
import com.google.android.material.bottomsheet.BottomSheetDialog

class VerifyInfoBottomSheet : BottomSheetDialogFragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.bottomsheet_verify_info, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        view.findViewById<View>(R.id.btnSheetStart).setOnClickListener {
            dismiss()
            (activity as? VerifyIntroActivity)?.goToInstructions()
        }
        view.findViewById<View>(R.id.btnSheetGotIt).setOnClickListener {
            dismiss()
        }
    }

    override fun onStart() {
        super.onStart()
        (dialog as? BottomSheetDialog)?.findViewById<View>(
            com.google.android.material.R.id.design_bottom_sheet
        )?.background = null
    }

    companion object {
        const val TAG = "VerifyInfoBottomSheet"
        fun newInstance() = VerifyInfoBottomSheet()
    }
}
