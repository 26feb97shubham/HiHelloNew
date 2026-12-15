package com.app.hihlo.utils

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build

/**
 * On-device copy of the Notifications page switches (Ajay screenshot 2026-12-15).
 *
 * - Rows that have a server field (get/set notification-settings) are cached here after every
 *   load/save, so MyFirebaseService can decide what to show without a network call.
 * - Rows without a server field yet (missed calls, message requests, likes, reposts, clips,
 *   withdrawals) are kept ONLY here: they hide those pushes on this phone, nothing is sent
 *   to the server until backend adds the fields.
 * - Sound and Vibration are truly local: they pick the notification channel used for pushes.
 *
 * true always means "this kind of notification is ON" (for PAUSE_ALL: notifications are paused).
 */
object NotificationPrefs {

    private const val FILE = "hihlo_notification_prefs_v2"

    enum class Key(val default: Boolean) {
        PAUSE_ALL(false), GENERAL(true),
        AUDIO_CALLS(true), VIDEO_CALLS(true), MISSED_CALLS(true),
        MESSAGES(true), MESSAGE_REQUESTS(true),
        NEW_FOLLOWERS(true), LIKES(true), COMMENTS(true), REPOSTS(true),
        FOLLOWING_ACTIVITY(true), NEW_POSTS(true), STORIES(true), CLIPS(true),
        GIFTS(true), WITHDRAWALS(true),
        SOUND(true), VIBRATION(true)
    }

    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun get(ctx: Context, key: Key): Boolean = sp(ctx).getBoolean(key.name, key.default)

    fun set(ctx: Context, key: Key, value: Boolean) {
        sp(ctx).edit().putBoolean(key.name, value).apply()
    }

    /**
     * Should a push of this backend `notificationType` (and `callType` for call pushes) be shown?
     * Unknown types follow General notifications. The type names for missed call / message
     * request / repost / clip / gift / withdrawal pushes are not confirmed with backend yet.
     */
    fun shouldShow(ctx: Context, notificationType: String?, callType: String?): Boolean {
        if (get(ctx, Key.PAUSE_ALL)) return false
        val type = notificationType?.trim()?.lowercase().orEmpty()
        val key = when (type) {
            "like", "like_post", "like_reel" -> Key.LIKES
            "comment", "reply", "comment_reply" -> Key.COMMENTS
            "message", "chat" -> Key.MESSAGES
            "message_request" -> Key.MESSAGE_REQUESTS
            "follow" -> Key.NEW_FOLLOWERS
            "following", "following_activity" -> Key.FOLLOWING_ACTIVITY
            "post", "new_post", "thought" -> Key.NEW_POSTS
            "story", "new_story" -> Key.STORIES
            "reel", "clip", "new_reel", "new_clip" -> Key.CLIPS
            "repost" -> Key.REPOSTS
            "gift", "send_gift", "payment" -> Key.GIFTS
            "withdrawal", "withdraw" -> Key.WITHDRAWALS
            "missed_call" -> Key.MISSED_CALLS
            "display" -> if (callType.equals("video", true)) Key.VIDEO_CALLS else Key.AUDIO_CALLS
            else -> Key.GENERAL
        }
        return get(ctx, key)
    }

    /**
     * Channel for normal pushes. Android fixes a channel's sound / vibration once it is created,
     * so each Sound x Vibration combination gets its own channel id.
     */
    fun ensureChannel(ctx: Context, nm: NotificationManager): String {
        val sound = get(ctx, Key.SOUND)
        val vibrate = get(ctx, Key.VIBRATION)
        val id = "hihlo_alerts_" + (if (sound) "s" else "n") + (if (vibrate) "v" else "n")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(id) == null) {
            val channel = NotificationChannel(id, "Notifications", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Likes, comments, messages and other alerts"
                if (sound) {
                    setSound(
                        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                } else {
                    setSound(null, null)
                }
                enableVibration(vibrate)
                if (!vibrate) vibrationPattern = longArrayOf(0L)
            }
            nm.createNotificationChannel(channel)
        }
        return id
    }
}

/**
 * Server switches of get/set notification-settings, as used by the Notifications page.
 * Values: "1" = on, "2" = off. pauseAll is the exception: "2" = paused (that is what the old
 * page sent when its Pause All switch was turned on; NOT confirmed by backend).
 */
enum class NotificationServerField(val key: NotificationPrefs.Key) {
    PAUSE_ALL(NotificationPrefs.Key.PAUSE_ALL),
    GENERAL(NotificationPrefs.Key.GENERAL),
    AUDIO_CALL(NotificationPrefs.Key.AUDIO_CALLS),
    VIDEO_CALL(NotificationPrefs.Key.VIDEO_CALLS),
    MESSAGE_ONLY(NotificationPrefs.Key.MESSAGES),
    FOLLOW(NotificationPrefs.Key.NEW_FOLLOWERS),
    COMMENTS(NotificationPrefs.Key.COMMENTS),
    FOLLOWING(NotificationPrefs.Key.FOLLOWING_ACTIVITY),
    POST(NotificationPrefs.Key.NEW_POSTS),
    STORIES(NotificationPrefs.Key.STORIES),
    PAYMENTS(NotificationPrefs.Key.GIFTS);

    /** Switch state from the server value; null when the server did not send this field. */
    fun read(p: com.app.hihlo.model.get_notification_setting.response.GetNotificationSettingResponse.Payload): Boolean? {
        val raw: String? = when (this) {
            PAUSE_ALL -> p.pauseAll
            GENERAL -> p.generalNotification
            AUDIO_CALL -> p.audioCall
            VIDEO_CALL -> p.videoCall
            MESSAGE_ONLY -> p.messageOnly
            FOLLOW -> p.followers
            COMMENTS -> p.comments
            FOLLOWING -> p.following
            POST -> p.post
            STORIES -> p.stories
            PAYMENTS -> p.payments
        }
        val v = raw?.trim()
        if (v.isNullOrEmpty() || v == "null") return null
        return if (this == PAUSE_ALL) v == "2" else v != "2"
    }

    /** Request that saves only this switch. */
    fun request(on: Boolean): com.app.hihlo.model.set_notification.SetNotificationRequest {
        val value = if (this == PAUSE_ALL) (if (on) 2 else 1) else (if (on) 1 else 2)
        return when (this) {
            PAUSE_ALL -> com.app.hihlo.model.set_notification.SetNotificationRequest(pauseAll = value)
            GENERAL -> com.app.hihlo.model.set_notification.SetNotificationRequest(generalNotification = value)
            AUDIO_CALL -> com.app.hihlo.model.set_notification.SetNotificationRequest(audioCall = value)
            VIDEO_CALL -> com.app.hihlo.model.set_notification.SetNotificationRequest(videoCall = value)
            MESSAGE_ONLY -> com.app.hihlo.model.set_notification.SetNotificationRequest(messageOnly = value)
            FOLLOW -> com.app.hihlo.model.set_notification.SetNotificationRequest(follow = value)
            COMMENTS -> com.app.hihlo.model.set_notification.SetNotificationRequest(comments = value)
            FOLLOWING -> com.app.hihlo.model.set_notification.SetNotificationRequest(following = value)
            POST -> com.app.hihlo.model.set_notification.SetNotificationRequest(post = value)
            STORIES -> com.app.hihlo.model.set_notification.SetNotificationRequest(stories = value)
            PAYMENTS -> com.app.hihlo.model.set_notification.SetNotificationRequest(payments = value)
        }
    }

    companion object {
        fun forKey(key: NotificationPrefs.Key) = values().firstOrNull { it.key == key }

        /** Cache every field the server sent, so pushes follow it without a network call. */
        fun cache(ctx: android.content.Context, p: com.app.hihlo.model.get_notification_setting.response.GetNotificationSettingResponse.Payload?) {
            p ?: return
            values().forEach { f -> f.read(p)?.let { NotificationPrefs.set(ctx, f.key, it) } }
        }
    }
}
