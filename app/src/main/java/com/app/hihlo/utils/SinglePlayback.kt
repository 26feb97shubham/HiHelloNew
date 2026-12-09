package com.app.hihlo.utils

import androidx.media3.common.Player
import java.util.Collections
import java.util.WeakHashMap

/**
 * Exactly ONE feed video plays at a time (Ajay + sir, 2026-12-09, major: two Home videos
 * sometimes played together). The feed decides which post plays by the >50%-visible rule
 * (HomeNewFragment.updateActiveVideo), but several players exist: the feed's two single-video
 * players (one plays, one pre-buffers) and two per carousel (playing page + next page
 * ready). A carousel re-bind, a tap or a late "ready" could start a second one.
 *
 * Every feed player registers here; the moment one is told to play, every other one is
 * paused. This is a last guard at the player level, whatever path started it.
 */
object SinglePlayback {
    private val players: MutableSet<Player> = Collections.newSetFromMap(WeakHashMap())

    fun register(player: Player) {
        if (!players.add(player)) return
        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady) pauseOthers(player)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) pauseOthers(player)
            }
        })
        if (player.playWhenReady) pauseOthers(player)
    }

    fun unregister(player: Player) {
        players.remove(player)
    }

    private fun pauseOthers(keep: Player) {
        for (other in players.toList()) {
            if (other !== keep && other.playWhenReady) other.playWhenReady = false
        }
    }
}
