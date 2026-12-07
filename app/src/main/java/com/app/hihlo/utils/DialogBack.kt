package com.app.hihlo.utils

import android.app.Dialog
import android.view.KeyEvent
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedCallback

/**
 * Phone back on a full-screen dialog page.
 *
 * The app targets SDK 36, so on Android 13+ (and always on Android 16) the system
 * back no longer reaches a dialog's key listener: the dialog just cancels itself.
 * A page that only listened for KEYCODE_BACK then closed without running its own
 * back step, leaving the screen behind it half way (Ajay, 2026-12-07: the post
 * editor stayed on its bare "New Post" caption state).
 *
 * Use a [ComponentDialog] and this helper: back then runs [onBack] on every
 * Android version, exactly like the page's own back arrow.
 */
object DialogBack {

    fun handle(dialog: Dialog, onBack: () -> Unit) {
        if (dialog is ComponentDialog) {
            dialog.onBackPressedDispatcher.addCallback(dialog, object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = onBack()
            })
            return
        }
        // Plain Dialog: older Androids deliver the key, newer ones cancel the dialog.
        var handled = false
        dialog.setOnKeyListener { _, keyCode, event ->
            if (keyCode != KeyEvent.KEYCODE_BACK) return@setOnKeyListener false
            if (event.action == KeyEvent.ACTION_UP) {
                handled = true
                onBack()
            }
            true
        }
        dialog.setOnCancelListener { if (!handled) onBack() }
    }
}
