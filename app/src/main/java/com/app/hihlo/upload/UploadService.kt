package com.app.hihlo.upload

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.app.hihlo.R

/**
 * Foreground service that runs while [BackgroundUploadManager] has a job, so
 * Android keeps the app process alive when the user leaves the app (for
 * example to take a call). It does no work itself: the manager does the
 * upload and tells this service what to show in the notification.
 */
class UploadService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val active = BackgroundUploadManager.currentState
        if (active == null) {
            // Nothing to do (the upload finished before the service started).
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildProgressNotification(this, active),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                } else {
                    0
                }
            )
        } catch (e: Exception) {
            // The upload still runs while the app is open; only the
            // background protection is lost.
            Log.e(TAG, "startForeground failed", e)
            stopSelf()
        }
        // If Android kills the process anyway, don't restart an empty service.
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15 limits dataSync services; stop cleanly instead of crashing.
        stopSelf()
    }

    companion object {
        private const val TAG = "UploadService"
        private const val CHANNEL_ID = "media_upload"
        private const val NOTIFICATION_ID = 7301
        private const val FAILED_NOTIFICATION_ID = 7302

        @Volatile
        private var started = false

        fun start(context: Context, active: BackgroundUploadManager.State.Active) {
            ensureChannel(context)
            if (started) {
                update(context, active)
                return
            }
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, UploadService::class.java)
                )
                started = true
            } catch (e: Exception) {
                // e.g. ForegroundServiceStartNotAllowedException if the app is
                // already in the background. The upload continues without it.
                Log.e(TAG, "Could not start upload service", e)
            }
        }

        fun update(context: Context, active: BackgroundUploadManager.State.Active) {
            if (!started) return
            try {
                NotificationManagerCompat.from(context)
                    .notify(NOTIFICATION_ID, buildProgressNotification(context, active))
            } catch (e: SecurityException) {
                // Notification permission not granted: nothing to update.
            }
        }

        fun stop(context: Context) {
            if (!started) return
            started = false
            context.stopService(Intent(context, UploadService::class.java))
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        }

        fun notifyFailed(context: Context, uploadType: String, message: String) {
            ensureChannel(context)
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_push_notification_bell)
                .setContentTitle("${label(uploadType)} not uploaded")
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setContentIntent(launchIntent(context))
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            try {
                NotificationManagerCompat.from(context).notify(FAILED_NOTIFICATION_ID, notification)
            } catch (e: SecurityException) {
                // No notification permission; the toast was shown instead.
            }
        }

        private fun label(uploadType: String) = when (uploadType) {
            "status" -> "Story"
            "reel" -> "Video"
            else -> "Post"
        }

        private fun buildProgressNotification(
            context: Context,
            active: BackgroundUploadManager.State.Active
        ): android.app.Notification {
            ensureChannel(context)
            val what = label(active.uploadType)
            val title = if (active.phase == BackgroundUploadManager.Phase.CONVERTING) {
                "Preparing your ${what.lowercase()}…"
            } else {
                "Uploading your ${what.lowercase()}…"
            }
            val text = buildString {
                append("${active.percent}%")
                if (active.queued > 0) append(" · ${active.queued} more waiting")
            }
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_push_notification_bell)
                .setContentTitle(title)
                .setContentText(text)
                .setProgress(100, active.percent, false)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentIntent(launchIntent(context))
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()
        }

        private fun launchIntent(context: Context): PendingIntent? {
            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
                ?: return null
            launch.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            return PendingIntent.getActivity(
                context, 0, launch,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Uploads", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Progress of posts, stories and videos being uploaded"
                    setShowBadge(false)
                }
            )
        }
    }
}
