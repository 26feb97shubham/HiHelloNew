package com.app.hihlo.utils

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast

/**
 * Testing aid (Ajay 2026-12-24: "Toast banana", he has no Logcat). When the app crashes, the
 * reason (error + the app line it came from) is saved, and the next time the app opens it is
 * shown as a Toast. Crashlytics still gets every crash (its handler is called after ours).
 * Set [ENABLED] to false before going live.
 */
object CrashToast {

    private const val ENABLED = true
    private const val PREFS = "hihlo_last_crash"
    private const val KEY = "text"

    fun install(ctx: Context) {
        if (!ENABLED) return
        val app = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                // commit(), not apply(): the process is about to die.
                app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(KEY, describe(error)).commit()
            } catch (_: Throwable) {}
            previous?.uncaughtException(thread, error)
        }
        showSaved(app)
    }

    /** "Crash: IllegalStateException: <message> at SomeFragment.kt:123" (the root cause). */
    private fun describe(error: Throwable): String {
        var root = error
        while (root.cause != null && root.cause !== root) root = root.cause!!
        val appLine = (root.stackTrace + error.stackTrace).firstOrNull { it.className.startsWith("com.app.hihlo") }
            ?: root.stackTrace.firstOrNull()
        val where = appLine?.let { " at ${it.fileName}:${it.lineNumber} (${it.methodName})" }.orEmpty()
        return "Crash: ${root.javaClass.simpleName}: ${root.message.orEmpty().take(200)}$where"
    }

    private fun showSaved(app: Context) {
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val text = prefs.getString(KEY, null) ?: return
        prefs.edit().remove(KEY).apply()
        val main = Handler(Looper.getMainLooper())
        // Shown twice in a row (a long Toast lasts ~3.5 s) so there is time to read it.
        main.postDelayed({ Toast.makeText(app, text, Toast.LENGTH_LONG).show() }, 1500)
        main.postDelayed({ Toast.makeText(app, text, Toast.LENGTH_LONG).show() }, 5200)
    }
}
