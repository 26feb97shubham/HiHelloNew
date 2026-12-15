package com.app.hihlo.utils

import android.content.Context
import android.location.Geocoder
import android.os.Handler
import android.os.Looper
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Search tile km chip (Ajay 2026-12-15): "x km" after the topic, on every tile.
 *
 * 1. The server value wins: creatorDetail.distance (number or "3.2 km"), once getNewCreatorsList
 *    sends it.
 * 2. Until then the phone works it out from REAL data it already has: my own profile city
 *    (login payload city + country) and the creator's city + country. Both places are turned
 *    into coordinates by the phone's own Geocoder (cached), and the straight-line distance
 *    between them is shown. Same city = no km (city centre to city centre would say 0 km,
 *    which is not true), so that tile keeps Online / Offline in the chip.
 *
 * The app has no location permission in the manifest, so the phone's GPS is never used.
 */
object CreatorDistance {

    private const val PREFS = "creator_distance_geo"
    private val memory = ConcurrentHashMap<String, DoubleArray>()
    private val missing = ConcurrentHashMap.newKeySet<String>()
    private val pending = ConcurrentHashMap.newKeySet<String>()
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /** "3.2 km" / "12 km" from the server value, or null when it sent none. */
    fun serverText(raw: String?): String? {
        val t = raw?.trim().orEmpty()
        if (t.isEmpty() || t.equals("null", true)) return null
        if (t.contains("km", true) || t.endsWith("m")) return t
        val d = t.toDoubleOrNull() ?: return t
        if (d < 0) return null
        return format(d)
    }

    /**
     * Km text from my city to theirs, or null when it is not known yet / same city / no city.
     * When a city still has to be looked up, [onReady] runs on the main thread once it is.
     */
    fun cityText(context: Context, city: String?, country: String?, onReady: () -> Unit): String? {
        val mine = myPlace(context) ?: return null
        val theirs = place(city, country) ?: return null
        if (mine == theirs) return null
        val a = coords(context, mine, onReady)
        val b = coords(context, theirs, onReady)
        if (a == null || b == null) return null
        return format(haversineKm(a[0], a[1], b[0], b[1]))
    }

    private fun myPlace(context: Context): String? {
        val p = com.app.hihlo.preferences.Preferences
            .getCustomModelPreference<com.app.hihlo.ui.signUpToHome.LoginResponse>(
                context, com.app.hihlo.preferences.LOGIN_DATA
            )?.payload ?: return null
        return place(p.city, p.country)
    }

    private fun place(city: String?, country: String?): String? {
        val c = city?.trim().orEmpty()
        if (c.isEmpty() || c.equals("null", true)) return null
        val k = country?.trim().orEmpty().takeUnless { it.equals("null", true) }.orEmpty()
        return (if (k.isEmpty()) c else "$c, $k").lowercase(Locale.US)
    }

    private fun coords(context: Context, key: String, onReady: () -> Unit): DoubleArray? {
        memory[key]?.let { return it }
        if (key in missing) return null
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(key, null)?.let { saved ->
            if (saved.isEmpty()) { missing += key; return null }
            val parts = saved.split(',').mapNotNull { it.toDoubleOrNull() }
            if (parts.size == 2) {
                val c = doubleArrayOf(parts[0], parts[1]); memory[key] = c; return c
            }
        }
        if (!Geocoder.isPresent() || !pending.add(key)) return null
        val app = context.applicationContext
        worker.execute {
            val found = try {
                @Suppress("DEPRECATION")
                Geocoder(app, Locale.US).getFromLocationName(key, 1)?.firstOrNull()
            } catch (_: Exception) { null }
            if (found != null) {
                memory[key] = doubleArrayOf(found.latitude, found.longitude)
                prefs.edit().putString(key, "${found.latitude},${found.longitude}").apply()
            } else {
                missing += key
            }
            pending -= key
            if (found != null) main.post(onReady)
        }
        return null
    }

    private fun format(km: Double): String =
        if (km < 10) String.format(Locale.US, "%.1f km", km) else "${km.toInt()} km"

    private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val h = Math.sin(dLat / 2).let { it * it } +
            Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
            Math.sin(dLon / 2).let { it * it }
        return 2 * r * Math.asin(Math.sqrt(h))
    }
}
