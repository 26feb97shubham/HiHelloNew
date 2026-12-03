package com.app.hihlo.imageVideoConverter

import android.app.Activity
import android.content.Context
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.app.hihlo.R
import com.app.hihlo.base.BaseDialog
import com.app.hihlo.databinding.PopUpFullScreenCaptionBinding
import com.app.hihlo.utils.CommonUtils
import com.app.hihlo.utils.getString
import com.bumptech.glide.Glide

class FullScreenCaptionDialog(
    context: Context,
    private var selectedUri: Uri?,
    private var caption: String,
    private val uploadClick: (String) -> Unit,
) : BaseDialog<PopUpFullScreenCaptionBinding>(context, R.layout.pop_up_full_screen_caption) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.apply {
            setLayout(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundDrawableResource(android.R.color.transparent)
            addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            clearFlags(android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
            clearFlags(android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION)
            statusBarColor = android.graphics.Color.BLACK
            navigationBarColor = android.graphics.Color.BLACK
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                isNavigationBarContrastEnforced = true
            }
            setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
    }

    override fun initViews(viewBinding: PopUpFullScreenCaptionBinding) {
        selectedUri?.let { uri ->
            Glide.with(context).load(uri).into(viewBinding.ivImage)
        }

        ViewCompat.setOnApplyWindowInsetsListener(viewBinding.root) { _, insets ->
            val statusBarInset = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            val imeHeight = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val navBarHeight = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom

            (viewBinding.headerLayout.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.topMargin = statusBarInset.coerceAtLeast((16 * context.resources.displayMetrics.density).toInt())
                viewBinding.headerLayout.layoutParams = lp
            }

            val bottomInset = if (imeHeight > 0) imeHeight else navBarHeight
            viewBinding.nsvContent.setPadding(0, 0, 0, bottomInset)

            if (imeHeight > 0) {
                viewBinding.btnOk.visibility = View.VISIBLE
                viewBinding.nsvContent.post {
                    viewBinding.nsvContent.smoothScrollTo(0, viewBinding.tvCaption.top)
                }
            } else {
                viewBinding.btnOk.visibility = View.GONE
            }
            insets
        }

        viewBinding.etCaption.setText(caption)
        viewBinding.etCaption.requestFocus()
        viewBinding.etCaption.setSelection(viewBinding.etCaption.getString().length)
        viewBinding.etCaption.movementMethod = android.text.method.ScrollingMovementMethod.getInstance()
        viewBinding.etCaption.setOnTouchListener { v, event ->
            v.parent.requestDisallowInterceptTouchEvent(true)
            if (event.action == android.view.MotionEvent.ACTION_UP || event.action == android.view.MotionEvent.ACTION_CANCEL) {
                v.parent.requestDisallowInterceptTouchEvent(false)
            }
            false
        }
        viewBinding.clCaption.setOnTouchListener { v, event ->
            v.parent.requestDisallowInterceptTouchEvent(true)
            if (event.action == android.view.MotionEvent.ACTION_UP || event.action == android.view.MotionEvent.ACTION_CANCEL) {
                v.parent.requestDisallowInterceptTouchEvent(false)
            }
            false
        }

        onClick(viewBinding)

        setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                if (viewBinding.btnOk.visibility == View.VISIBLE) {
                    viewBinding.btnOk.visibility = View.GONE
                    viewBinding.etCaption.clearFocus()
                    viewBinding.root.clearFocus()
                    window?.let { win ->
                        WindowInsetsControllerCompat(win, viewBinding.etCaption).hide(
                            WindowInsetsCompat.Type.ime()
                        )
                    }
                    CommonUtils.hideEdittextKeyboard(viewBinding.etCaption)
                    (context as? Activity)?.let { CommonUtils.hideKeyboard(it) }
                    true
                } else {
                    false
                }
            } else {
                false
            }
        }
    }

    private fun onClick(viewBinding: PopUpFullScreenCaptionBinding) {
        viewBinding.apply {
            ivBack.setOnClickListener {
                if (btnOk.visibility == View.VISIBLE) {
                    btnOk.visibility = View.GONE
                    etCaption.clearFocus()
                    root.clearFocus()
                    window?.let { win ->
                        WindowInsetsControllerCompat(win, etCaption).hide(
                            WindowInsetsCompat.Type.ime()
                        )
                    }
                    CommonUtils.hideEdittextKeyboard(etCaption)
                    (context as? Activity)?.let { CommonUtils.hideKeyboard(it) }
                    return@setOnClickListener
                }
                dismiss()
            }

            btnOk.setOnClickListener {
                btnOk.visibility = View.GONE
                etCaption.clearFocus()
                root.clearFocus()
                window?.let { win ->
                    WindowInsetsControllerCompat(win, etCaption).hide(
                        WindowInsetsCompat.Type.ime()
                    )
                }
                CommonUtils.hideEdittextKeyboard(etCaption)
                (context as? Activity)?.let { CommonUtils.hideKeyboard(it) }
            }

            btnUpload.setOnClickListener {
                uploadClick(etCaption.getString())
                dismiss()
            }
        }
    }
}