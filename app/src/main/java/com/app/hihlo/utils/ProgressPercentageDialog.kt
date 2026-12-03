package com.app.hihlo.utils

import android.content.Context
import com.app.hihlo.base.BaseDialog
import com.app.hihlo.R
import com.app.hihlo.databinding.PopUpProgressPercentageBinding

class ProgressPercentageDialog(context: Context) :
    BaseDialog<PopUpProgressPercentageBinding>(context, R.layout.pop_up_progress_percentage) {

    override fun initViews(viewBinding: PopUpProgressPercentageBinding) {

    }

    fun uploadPercentageChange(percentage: Int) {
        // Once every byte is sent the server still has to answer, so say that
        // instead of leaving "100%" on screen while nothing seems to happen.
        val percentageText = if (percentage >= 100) {
            "Finishing upload…"
        } else {
            "Uploading : $percentage%"
        }
        binding.tvUploadingPercentage.text = percentageText
    }

    /** Shows a plain status line, e.g. while a video is being prepared. */
    fun showStatus(text: String) {
        binding.tvUploadingPercentage.text = text
    }
}
