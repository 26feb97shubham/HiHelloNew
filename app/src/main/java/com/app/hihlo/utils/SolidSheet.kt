package com.app.hihlo.utils

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import com.app.hihlo.R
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

    /**
     * Paints the sheet container [sheet] (design_bottom_sheet) AND its content root in the solid
     * sheet colour, and keeps it that way.
     *
     * Ajay 2026-12-17 (Deactivate / Delete confirm sheets had NO background on another phone:
     * page text showed through the sheet). Cause: the sheet style (CustomBottomSheetStyle) has
     * backgroundTint transparent, so BottomSheetBehavior builds a TRANSPARENT MaterialShapeDrawable
     * and puts it on the container in its first onLayoutChild. [apply] runs right after show(),
     * before that first layout pass, so on phones where the layout came after our call the
     * behaviour replaced our solid colour with its transparent one. Now:
     *  1. the content root (first child) gets the same solid rounded-top background, so the
     *     sheet can never be see-through whatever happens to the container;
     *  2. the container background is put back after every layout if anything replaced it
     *     (the container's bottom padding = nav bar / keyboard must stay sheet coloured).
     */
    fun paint(sheet: ViewGroup, color: Int, radiusPx: Float) {
        val ours = background(color, radiusPx)
        fun put() {
            if (sheet.background !== ours) {
                sheet.backgroundTintList = null
                sheet.background = ours
            }
            val content = sheet.getChildAt(0) ?: return
            if (content.getTag(R.id.tag_solid_sheet_bg) != true) {
                content.setTag(R.id.tag_solid_sheet_bg, true)
                // Only a see-through root: a sheet that already draws its own look keeps it.
                val bg = content.background
                if (bg == null || (bg is ColorDrawable && Color.alpha(bg.color) == 0)) {
                    content.backgroundTintList = null
                    content.background = background(color, radiusPx)
                }
            }
        }
        put()
        sheet.clipToOutline = false
        if (sheet.getTag(R.id.tag_solid_sheet_bg) != true) {
            sheet.setTag(R.id.tag_solid_sheet_bg, true)
            sheet.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> put() }
            sheet.post { put() }
        }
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
            paint(sheet, color, radiusPx)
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
