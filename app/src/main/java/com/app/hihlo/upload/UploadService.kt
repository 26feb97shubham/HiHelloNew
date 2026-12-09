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

        @Volatile
        private var lastShown: Pair<Int, BackgroundUploadManager.Phase>? = null

        @Volatile
        private var lastShownAt = 0L

        fun update(context: Context, active: BackgroundUploadManager.State.Active) {
            if (!started) return
            // Android drops notification updates sent too often; only post
            // when the number changes, at most a few times a second.
            val key = active.percent to active.phase
            val now = android.os.SystemClock.elapsedRealtime()
            if (key == lastShown || (now - lastShownAt < 300 && active.percent in 1..98)) return
            lastShown = key
            lastShownAt = now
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
            lastShown = null
            thumbPath = null
            thumb = null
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
            "reel" -> "Clip"
            BackgroundUploadManager.TYPE_THOUGHT -> "Thought"
            else -> "Post"
        }

        private fun buildProgressNotification(
            context: Context,
            active: BackgroundUploadManager.State.Active
        ): android.app.Notification {
            ensureChannel(context)
            // Instagram style: "Sharing to your story…", the media thumbnail
            // and a progress bar; tapping it opens the uploading page.
            val title = when {
                active.phase == BackgroundUploadManager.Phase.CONVERTING -> "Preparing your ${label(active.uploadType).lowercase()}…"
                active.uploadType == "status" -> "Sharing to your story…"
                active.uploadType == "reel" -> "Sharing your video…"
                active.uploadType == BackgroundUploadManager.TYPE_THOUGHT -> "Sharing your thought…"
                else -> "Sharing your post…"
            }
            val text = buildString {
                append("${active.percent}%")
                if (active.queued > 0) append(" · ${active.queued} more waiting")
            }
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_push_notification_bell)
                .setColor(0xFFF013B8.toInt())
                .setContentTitle(title)
                .setContentText(text)
                .setLargeIcon(thumbnailFor(context, active.preview))
                .setProgress(100, active.percent, active.percent <= 0)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setShowWhen(false)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setContentIntent(uploadPageIntent(context))
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build()
        }

        @Volatile
        private var thumbPath: String? = null

        @Volatile
        private var thumb: android.graphics.Bitmap? = null

        /**
         * Small thumbnail of the media being uploaded. Made once per file on
         * a background thread; the notification is refreshed when it's ready.
         */
        private fun thumbnailFor(
            context: Context,
            preview: BackgroundUploadManager.Preview?
        ): android.graphics.Bitmap? {
            val path = preview?.path ?: return null
            if (path == thumbPath) return thumb
            thumbPath = path
            thumb = null
            val appContext = context.applicationContext
            Thread {
                val bmp = try {
                    makeThumb(path, preview.isVideo)
                } catch (e: Exception) {
                    null
                }
                if (thumbPath == path && bmp != null) {
                    thumb = bmp
                    lastShown = null
                    BackgroundUploadManager.currentState?.let { update(appContext, it) }
                }
            }.start()
            return null
        }

        private fun makeThumb(path: String, isVideo: Boolean): android.graphics.Bitmap? {
            val size = 192
            val full = if (isVideo) {
                val r = android.media.MediaMetadataRetriever()
                try {
                    r.setDataSource(path)
                    r.getFrameAtTime(0, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } finally {
                    try { r.release() } catch (_: Exception) {}
                }
            } else {
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(path, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= size && bounds.outHeight / (sample * 2) >= size) sample *= 2
                android.graphics.BitmapFactory.decodeFile(
                    path, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
                )
            } ?: return null
            return android.media.ThumbnailUtils.extractThumbnail(
                full, size, size, android.media.ThumbnailUtils.OPTIONS_RECYCLE_INPUT
            )
        }

        /** Opens the "Adding to Story" page on top of the app. */
        private fun uploadPageIntent(context: Context): PendingIntent {
            val intent = Intent(context, UploadPreviewActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(UploadPreviewActivity.EXTRA_FROM_NOTIFICATION, true)
            }
            return PendingIntent.getActivity(
                context, 1, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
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
