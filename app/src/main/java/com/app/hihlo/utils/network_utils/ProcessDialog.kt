package com.app.hihlo.utils.network_utils

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import com.app.hihlo.R

object ProcessDialog {
    private var progressDialog: Dialog? = null

    fun showDialog(context: Context?, isDialog: Boolean) {
        if (isDialog) {
            if (context != null) {
                start(context)
            }
        }
    }

    fun dismissDialog(isDialog: Boolean) {
        if (isDialog) {
            dismiss()
        }
    }
    fun start(context: Context) {
        if (!isShowing()) {
            if (!(context as Activity).isFinishing) {
                progressDialog = Dialog(context)
                progressDialog?.setCancelable(false)
                progressDialog?.window!!.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                progressDialog?.setContentView(R.layout.view_progress_dialog)
                progressDialog?.findViewById<android.widget.ImageView>(R.id.iv_spinner)?.let { iv ->
                    val rotateAnimation = android.view.animation.RotateAnimation(
                        0f, 360f,
                        android.view.animation.RotateAnimation.RELATIVE_TO_SELF, 0.5f,
                        android.view.animation.RotateAnimation.RELATIVE_TO_SELF, 0.5f
                    ).apply {
                        duration = 800
                        repeatCount = android.view.animation.RotateAnimation.INFINITE
                        interpolator = android.view.animation.LinearInterpolator()
                    }
                    iv.startAnimation(rotateAnimation)
                }
                progressDialog?.show()
            }
        }
    }


    fun dismiss() {
        try {
            if (progressDialog != null && progressDialog!!.isShowing) {
                progressDialog!!.dismiss()
            }
        } catch (e: IllegalArgumentException) {
            // Handle or log or ignore
        } catch (e: Exception) {
            // Handle or log or ignore
        } finally {
            progressDialog = null
        }
    }


    fun isShowing(): Boolean {
        return if (progressDialog != null) {
            progressDialog!!.isShowing
        } else {
            false
        }
    }
}
