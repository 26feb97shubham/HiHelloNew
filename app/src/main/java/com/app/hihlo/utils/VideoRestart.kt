package com.app.hihlo.utils

import android.app.Activity
import android.app.Application
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import java.lang.ref.WeakReference
import java.util.IdentityHashMap

/**
 * Ajay 2026-12-24: when the app is minimised or closed and opened again, a video starts from the
 * beginning on every page, instead of going on from where it stopped.
 *
 * Every page that plays video registers its player once with [register]. When the last screen of
 * the app goes away, all of them are rewound right then, while nobody is looking, so the first
 * frame is already in place when the app opens again (no old frame, no jump). Moving between
 * screens inside the app does not count.
 */
@OptIn(UnstableApi::class)
object VideoRestart : Application.ActivityLifecycleCallbacks {

    /** Player -> where its video starts (null = leave it alone now, e.g. while exporting). */
    private val players = IdentityHashMap<ExoPlayer, () -> Long?>()

    /** Players that were still playing when the app went away, and the screen they were on. */
    private val toResume = ArrayList<ExoPlayer>()
    private var resumeIn: WeakReference<Activity>? = null

    private var startedActivities = 0

    /** Goes up each time the app leaves the screen; positions saved before that are out of date. */
    var leaveCount = 0
        private set

    fun init(application: Application) = application.registerActivityLifecycleCallbacks(this)

    /** [startMs] is where the video begins: 0, or the trim start on the upload pages. */
    fun register(player: ExoPlayer, startMs: () -> Long? = { 0L }) {
        players[player] = startMs
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onPlayerReleased(eventTime: AnalyticsListener.EventTime) {
                players.remove(player)
                toResume.remove(player)
            }
        })
    }

    private fun onAppLeft(activity: Activity) {
        leaveCount++
        toResume.clear()
        for ((player, startMs) in players.entries.map { it.key to it.value }) {
            val start = startMs() ?: continue
            // Pages that don't pause themselves kept playing (with sound) behind other apps.
            if (player.playWhenReady) {
                player.playWhenReady = false
                toResume.add(player)
            }
            if (player.mediaItemCount > 0) player.seekTo(start)
        }
        resumeIn = WeakReference(activity)
    }

    override fun onActivityStarted(activity: Activity) {
        startedActivities++
        if (toResume.isNotEmpty() && resumeIn?.get() === activity) {
            val resume = toResume.toList()
            toResume.clear()
            resume.forEach { it.playWhenReady = true }
        }
    }

    override fun onActivityStopped(activity: Activity) {
        startedActivities--
        // A rotation also stops and starts the screen; the app has not gone anywhere.
        if (startedActivities == 0 && !activity.isChangingConfigurations) onAppLeft(activity)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityResumed(activity: Activity) {}
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}
}
