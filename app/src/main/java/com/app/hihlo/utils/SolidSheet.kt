package com.app.hihlo.utils

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog

/**
 * Ajay 2026-12-17: a bottom sheet must be ONE solid colour down to the very bottom of the
 * screen. No transparent band under its content (that band showed the dimmed page = grey, as
 * on the Search Filters sheet) and no grey anywhere.
 *
 * Root cause of the band: the Material sheet container (design_bottom_sheet) was transparent,
 * and SheetChrome.flushToBottom gives that container bottom padding (nav bar / keyboard height)
 * so the buttons sit above the system buttons; the padding area therefore showed the page.
 * Fix: the container itself gets the sheet's solid rounded-top background, so its padding is
 * painted in the sheet colour, and SheetChrome's strip continues the same colour behind the
 * nav buttons.
 *
 * Call [apply] right after dialog.show() (or in a BottomSheetDialogFragment's onStart).
 */
object SolidSheet {

    /** Rounded-top solid background for a sheet container. */
    fun background(color: Int, radiusPx: Float): Drawable = GradientDrawable().apply {
        setColor(color or 0xFF000000.toInt())
        cornerRadii = floatArrayOf(radiusPx, radiusPx, radiusPx, radiusPx, 0f, 0f, 0f, 0f)
    }

    fun apply(dialog: BottomSheetDialog, color: Int, radiusPx: Float, expand: Boolean = true, dim: Float = 0.6f) {
        val window = dialog.window
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            // Black dim only (never a grey veil), like his screenshots.
            setDimAmount(dim)
            if (dim > 0f) addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        intArrayOf(com.google.android.material.R.id.coordinator, com.google.android.material.R.id.container).forEach { id ->
            dialog.findViewById<View>(id)?.apply {
                backgroundTintList = null
                setBackgroundColor(Color.TRANSPARENT)
            }
        }
        val sheet = dialog.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)
        if (sheet != null) {
            sheet.backgroundTintList = null
            sheet.background = background(color, radiusPx)
            sheet.clipToOutline = false
            if (expand) {
                val behavior = BottomSheetBehavior.from(sheet)
                behavior.skipCollapsed = true
                behavior.isFitToContents = true
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
            }
        }
        SheetChrome.flushToBottom(dialog, color or 0xFF000000.toInt())
        // White system buttons on top of the dark sheet colour (never hidden, never dark icons).
        window?.let {
            androidx.core.view.WindowInsetsControllerCompat(it, it.decorView).apply {
                isAppearanceLightNavigationBars = false
                show(androidx.core.view.WindowInsetsCompat.Type.navigationBars())
            }
        }
    }
}
