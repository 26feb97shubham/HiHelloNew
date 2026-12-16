package com.app.hihlo.utils

import android.content.Context

/**
 * Real picture size of each clip (width x height as shown), saved the first time the player
 * reports it, kept across app restarts.
 *
 * Why (Ajay 2026-12-16 recording): an old 16:9 clip has a 9:16 cover picture. The cover was
 * shown filling the whole card (it is screen shaped), then the video faded in at its own
 * 16:9 size: "pehle badi, phir apne size". With the video's own shape known here, the cover
 * is drawn in exactly the box where the video will play, so nothing changes size.
 * The server sends no width/height for clips; if it ever does, use that first.
 */
object ClipSizeCache {
    private const val PREFS = "clip_sizes"
    private const val MAX = 600
    private val mem = HashMap<String, Pair<Float, Float>>()
    private var loaded = false

    private fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val all = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all
        for ((k, v) in all) {
            val p = (v as? String)?.split('x') ?: continue
            val w = p.getOrNull(0)?.toFloatOrNull() ?: continue
            val h = p.getOrNull(1)?.toFloatOrNull() ?: continue
            if (w > 0f && h > 0f) mem[k] = w to h
        }
    }

    fun get(ctx: Context, key: String?): Pair<Float, Float>? {
        if (key.isNullOrBlank()) return null
        load(ctx)
        return mem[key]
    }

    fun put(ctx: Context, key: String?, w: Float, h: Float) {
        if (key.isNullOrBlank() || w <= 0f || h <= 0f) return
        load(ctx)
        val old = mem[key]
        if (old != null && kotlin.math.abs(old.first / old.second - w / h) < 0.01f) return
        mem[key] = w to h
        val prefs = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val e = prefs.edit()
        if (prefs.all.size > MAX) e.clear()
        e.putString(key, "${w}x${h}").apply()
    }
}
