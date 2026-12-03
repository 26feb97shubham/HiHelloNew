package com.app.hihlo.ui.HomeNew.utility

import android.annotation.SuppressLint
import java.time.Duration
import java.time.Instant

object UpdateTimerAgo {

    @SuppressLint("NewApi")
    fun getTimeAgo(isoTime: String): String {
        return try {
            val past = Instant.parse(isoTime)
            val now = Instant.now()

            val duration = Duration.between(past, now)

            val seconds = duration.seconds
            val minutes = seconds / 60
            val hours = minutes / 60
            val days = hours / 24
            val weeks = days / 7
            val months = days / 30
            val years = days / 365

            when {
                seconds < 1 -> "1s"
                seconds < 60 -> "${seconds}s"
                minutes < 60 -> "${minutes}m"
                hours < 24 -> "${hours}h"
                days < 7 -> "${days}d"
                weeks < 5 -> "${weeks}w"
                months < 12 -> "${months}mo"
                else -> "${years}y"
            }
        } catch (e: Exception) {
            e.printStackTrace()
            ""
        }
    }
}