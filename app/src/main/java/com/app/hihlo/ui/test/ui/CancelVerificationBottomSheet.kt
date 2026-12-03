package com.app.hihlo.ui.test.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.app.hihlo.R
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

/**
 * Screen 6 — "Cancel Verification?" confirmation, shown when the user taps close (X)
 * while [VerifyCameraActivity] is actively recording.
 */
class CancelVerificationBottomSheet(
    private val onContinue: () -> Unit,
    private val onBackToProfile: () -> Unit
) : BottomSheetDialogFragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.bottomsheet_cancel_verification, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<View>(R.id.btnContinueVerification).setOnClickListener {
            dismiss()
            onContinue()
        }
        view.findViewById<View>(R.id.btnBackToProfile).setOnClickListener {
            dismiss()
            onBackToProfile()
        }
    }

    companion object {
        const val TAG = "CancelVerificationBottomSheet"
    }
}
