package com.app.hihlo.ui.profile.account

import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.app.hihlo.R

/**
 * Account waiting to be deleted (15 days to restore, Ajay 2026-12-17). Replaces Home while the
 * account is in that state: opened after Delete Account and by HomeActivity on any login to such
 * an account (see utils/AccountDeletion). Holds the "scheduled for deletion" screen and Contact Us
 * ("Need help? Contact support") in its own small nav graph.
 */
class ScheduledDeletionActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        window.decorView.setBackgroundColor(Color.BLACK)
        setContentView(R.layout.activity_scheduled_deletion)
    }
}
