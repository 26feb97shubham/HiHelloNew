package com.app.hihlo

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.app.hihlo.constant.IntentConstant
import com.app.hihlo.firebase.AppLifecycleTracker
import com.app.hihlo.network_call.SocketManager
import com.app.hihlo.ui.chat.ChatReceipts
import com.app.hihlo.utils.CustomRefreshHeader
import com.app.hihlo.utils.ProgressDialog
import com.scwang.smart.refresh.layout.SmartRefreshLayout

class HiHloApplication : Application(), LifecycleObserver {

    companion object {
        var appContext: Context? = null
        var isStackMode = false

        // Set global SmartRefreshLayout default header once for the whole app
        init {
            SmartRefreshLayout.setDefaultRefreshHeaderCreator { context, _ ->
                CustomRefreshHeader(context)
            }
        }
    }

    /** Applies SheetChrome.flushToBottom to every BottomSheetDialogFragment once it is shown. */
    private val sheetFlushCallbacks = object : androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
        override fun onFragmentStarted(fm: androidx.fragment.app.FragmentManager, f: androidx.fragment.app.Fragment) {
            val dialog = (f as? androidx.fragment.app.DialogFragment)?.dialog
            dialog?.let { com.app.hihlo.utils.VolumeUnmute.watch(it) }
            if (dialog is com.google.android.material.bottomsheet.BottomSheetDialog) {
                // The comment sheet already lays itself out edge-to-edge with its own keyboard /
                // nav bar handling: it only gets the colour strip.
                val ownInsets = f is com.app.hihlo.ui.reels.bottom_sheet.CommentReelBottomSheet
                com.app.hihlo.utils.SheetChrome.flushToBottom(
                    dialog, extendWindow = !ownInsets, label = f.javaClass.simpleName
                )
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        appContext = this
        com.app.hihlo.utils.UiScale.init(this)
        com.app.hihlo.ui.repost.KnownPeople.init(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
        AppLifecycleTracker.init(this)
        com.app.hihlo.utils.VideoRestart.init(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                SocketManager.closeInBackground()
                ChatReceipts.stop()
            }
        })

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: android.os.Bundle?) {
                applyBlackSystemBars(activity)
                // Ajay 2026-12-14: every bottom sheet opens flush with the screen bottom
                // (sheet colour behind the phone's nav buttons). See SheetChrome.flushToBottom.
                (activity as? androidx.fragment.app.FragmentActivity)?.supportFragmentManager
                    ?.registerFragmentLifecycleCallbacks(sheetFlushCallbacks, true)
            }

            override fun onActivityStarted(activity: Activity) {
                applyBlackSystemBars(activity)
            }

            override fun onActivityResumed(activity: Activity) {
                applyBlackSystemBars(activity)
                // Every login, logout and account switch opens a new activity, so this keeps
                // the socket on the current account.
                SocketManager.sync(activity)
                ChatReceipts.start(activity)
            }

            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: android.os.Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}

            private fun applyBlackSystemBars(activity: Activity) {
                try {
                    activity.window.statusBarColor = android.graphics.Color.BLACK
                    // Phone navigation buttons: one flat 70% black glass strip, exactly the
                    // nav bar's height, content visible through it, on every screen
                    // (Ajay reference 2026-12-12). Drawn as our own view because Android 15+
                    // ignores navigationBarColor for this targetSdk.
                    com.app.hihlo.utils.NavBarGlass.apply(activity)
                    androidx.core.view.WindowInsetsControllerCompat(activity.window, activity.window.decorView).apply {
                        isAppearanceLightStatusBars = false
                        isAppearanceLightNavigationBars = false
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        })
    }
}


@SuppressLint("StaticFieldLeak")
object Global {
    lateinit var baseActivity: Activity
    var selectedLanguage: String? = IntentConstant.ENGLISH
    private var progressDialog: ProgressDialog? = null

    fun setActivity(activity: Activity) {
        baseActivity = activity
    }

    fun setLanguage(language: String) {
        selectedLanguage = language
    }

    fun showProgress(visible: Boolean) {
        if (visible) {
            progressDialog?.dismiss()
            if (!baseActivity.isDestroyed) {
                progressDialog = ProgressDialog(baseActivity)
                progressDialog?.setCancelable(false)
                progressDialog?.show()
            }
        } else {
            progressDialog?.dismiss()
        }
    }
}