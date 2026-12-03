package com.app.hihlo.ui.home.activity

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import com.app.hihlo.R
import com.app.hihlo.base.BaseActivity
import com.app.hihlo.databinding.ActivityUploadStatusBinding
import com.app.hihlo.ui.home.fragment.UploadStatusFragment

class UploadStatusActivity : BaseActivity<ActivityUploadStatusBinding>() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.dark(getColor(R.color.black)),
            navigationBarStyle = androidx.activity.SystemBarStyle.dark(getColor(R.color.black))
        )
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = true
        }
        window.navigationBarColor = getColor(R.color.black)
        val ft = supportFragmentManager.beginTransaction()
        ft.replace(R.id.fl_upload_status, UploadStatusFragment())
        ft.commit()
    }

    override fun getLayoutId(): Int {
        return R.layout.activity_upload_status
    }

}