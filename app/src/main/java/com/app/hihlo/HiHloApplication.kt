package com.app.hihlo

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.Context
import androidx.lifecycle.LifecycleObserver
import androidx.lifecycle.ProcessLifecycleOwner
import com.app.hihlo.constant.IntentConstant
import com.app.hihlo.firebase.AppLifecycleTracker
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

    override fun onCreate() {
        super.onCreate()
        appContext = this
        com.app.hihlo.utils.UiScale.init(this)
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
        AppLifecycleTracker.init(this)

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: android.os.Bundle?) {
                applyBlackSystemBars(activity)
            }

            override fun onActivityStarted(activity: Activity) {
                applyBlackSystemBars(activity)
            }

            override fun onActivityResumed(activity: Activity) {
                applyBlackSystemBars(activity)
            }

            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: android.os.Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}

            private fun applyBlackSystemBars(activity: Activity) {
                try {
                    activity.window.statusBarColor = android.graphics.Color.BLACK
                    // Phone navigation buttons: same 70% black glass as the app's bottom nav on
                    // every screen (Ajay 2026-12-12). Before, this forced solid BLACK on every
                    // activity start/resume and wiped out HomeActivity's transparent glass bar.
                    if (activity is com.app.hihlo.ui.home.activity.HomeActivity) {
                        activity.window.navigationBarColor = android.graphics.Color.TRANSPARENT
                    } else {
                        activity.window.navigationBarColor =
                            androidx.core.content.ContextCompat.getColor(activity, com.app.hihlo.R.color.nav_bar_glass)
                    }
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