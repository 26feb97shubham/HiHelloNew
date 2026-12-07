package com.app.hihlo.utils

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.WindowManager

/**
 * Bottom sheet with nothing behind it (Ajay, 2026-12-07): no grey dim, no white
 * window / sheet-container colour showing at the rounded corners, and the
 * navigation bar takes the sheet's own colour instead of a white strip.
 * Call after dialog.show().
 */
object SheetChrome {

    fun clean(dialog: Dialog, sheetColor: Int = 0xFF1C1C1C.toInt()) {
        dialog.window?.apply {
            setDimAmount(0f)
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            navigationBarColor = sheetColor
        }
        val ids = intArrayOf(
            com.google.android.material.R.id.design_bottom_sheet,
            com.google.android.material.R.id.coordinator,
            com.google.android.material.R.id.container
        )
        for (id in ids) {
            dialog.findViewById<View>(id)?.apply {
                // Material tints the sheet with its surface colour (white here), and a tint
                // turns a transparent background white again: clear both.
                backgroundTintList = null
                setBackgroundColor(Color.TRANSPARENT)
            }
        }
    }
}
