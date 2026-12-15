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
                if (playWhenReady && holdIfHeld(player)) return
                if (playWhenReady) pauseOthers(player)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying && holdIfHeld(player)) return
                if (isPlaying) pauseOthers(player)
            }
        })
        if (player.playWhenReady && holdIfHeld(player)) return
        if (player.playWhenReady) pauseOthers(player)
    }

    fun unregister(player: Player) {
        players.remove(player)
        heldPlayers.remove(player)
    }

    // ── Hold: pause everything while a popup covers the feed ───────────────────────────────
    // Ajay 2026-12-15: when a Thought's "Read full.." popup opens, any feed video / audio playing
    // behind it pauses; when the popup closes, exactly what was playing before plays again. A video
    // the user had paused (or one that wasn't playing) stays as it was.
    private var holdCount = 0
    private val heldPlayers = LinkedHashSet<Player>()   // cleared on release / unregister

    /** Pauses every playing feed player and keeps them paused until [release]. Calls nest. */
    fun hold() {
        holdCount++
        for (p in players.toList()) {
            if (p.playWhenReady) {
                heldPlayers.add(p)
                p.playWhenReady = false
            }
        }
    }

    /**
     * Ends one [hold]; after the last one, plays again the players that hold paused. [resume] false
     * (the feed is no longer on screen, e.g. the user went to a profile from the comments) just
     * ends the hold and leaves them paused; the feed's own onResume / scroll logic restarts them.
     */
    fun release(resume: Boolean = true) {
        if (holdCount == 0) return
        holdCount--
        if (holdCount > 0) return
        val toResume = heldPlayers.filter { it in players }
        heldPlayers.clear()
        if (!resume) return
        // One player at most (the feed's one-video rule): the last one asked to play wins.
        toResume.lastOrNull()?.playWhenReady = true
    }

    /**
     * While held, a player that is told to play (feed autoplay after a sheet closes, a late
     * carousel bind) stays paused, and is remembered so it plays when the hold ends.
     */
    private fun holdIfHeld(player: Player): Boolean {
        if (holdCount == 0) return false
        heldPlayers.remove(player)
        heldPlayers.add(player)
        player.playWhenReady = false
        return true
    }

    private fun pauseOthers(keep: Player) {
        for (other in players.toList()) {
            if (other !== keep && other.playWhenReady) other.playWhenReady = false
        }
    }
}
