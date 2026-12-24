package com.app.hihlo.utils

import android.app.Dialog
import android.view.KeyEvent
import android.view.Window
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/**
 * Ajay 2026-12-24: a video muted with its speaker icon gets its sound back when the phone's volume
 * up or down button is pressed, like Instagram. The press still changes the phone's volume.
 *
 * A page that has a mute icon calls [whileResumed]; the screens (and the sheets over them, which
 * get the keys in their own window) pass their key events to [onKey].
 * Not used on the upload editors: mute there removes the sound from the uploaded video.
 */
object VolumeUnmute {

    private val actions = LinkedHashSet<() -> Unit>()

    /** Runs [unmute] on a volume press while [owner] is the page on screen. */
    fun whileResumed(owner: LifecycleOwner, unmute: () -> Unit) {
        owner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) { actions.add(unmute) }
            override fun onPause(owner: LifecycleOwner) { actions.remove(unmute) }
        })
    }

    /** Never consumes the key. */
    fun onKey(event: KeyEvent) {
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return
        if (event.keyCode != KeyEvent.KEYCODE_VOLUME_UP && event.keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) return
        actions.toList().forEach { it() }
    }

    /** A sheet over a video (e.g. comments on a Clip): its volume presses count too. */
    fun watch(dialog: Dialog) {
        val window = dialog.window ?: return
        val original = window.callback ?: return
        if (original is KeyWatcher) return
        window.callback = KeyWatcher(original)
    }

    private class KeyWatcher(private val original: Window.Callback) : Window.Callback by original {
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            onKey(event)
            return original.dispatchKeyEvent(event)
        }

        // Default methods of the interface are not forwarded by "by".
        override fun onProvideKeyboardShortcuts(
            data: MutableList<android.view.KeyboardShortcutGroup>?, menu: android.view.Menu?, deviceId: Int
        ) = original.onProvideKeyboardShortcuts(data, menu, deviceId)

        override fun onPointerCaptureChanged(hasCapture: Boolean) {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                original.onPointerCaptureChanged(hasCapture)
            }
        }
    }
}
