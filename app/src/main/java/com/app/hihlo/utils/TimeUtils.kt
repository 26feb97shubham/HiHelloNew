package com.app.hihlo.utils

import java.text.SimpleDateFormat
import java.util.*

object TimeUtils {

    private val ISO_FORMATS = arrayOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSSSSXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSSSSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ss.SSSSSS",
        "yyyy-MM-dd'T'HH:mm:ss.SSS",
        "yyyy-MM-dd'T'HH:mm:ss",
        "yyyy-MM-dd HH:mm:ssXXX",
        "yyyy-MM-dd HH:mm:ss"
    )

    private val DAY_MONTH_FORMAT = SimpleDateFormat("d MMM", Locale.ENGLISH)
    private val DAY_MONTH_YEAR_FORMAT = SimpleDateFormat("d MMM yyyy", Locale.ENGLISH)
    private val RELATIVE_MONTHS = arrayOf(
        "jan", "feb", "mar", "april", "may", "jun",
        "july", "aug", "sep", "oct", "nov", "dec"
    )

    fun parseDate(createdAt: String?): Date? {
        if (createdAt.isNullOrBlank()) return null
        for (pattern in ISO_FORMATS) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = sdf.parse(createdAt)
                if (parsed != null) return parsed
            } catch (_: Exception) {}
        }
        return null
    }

    /** "12 December 2026, 6:45 PM" in the phone's time zone; "" when the date can't be read. */
    fun fullDateTime(createdAt: String?): String {
        val date = parseDate(createdAt) ?: return ""
        return SimpleDateFormat("d MMMM yyyy, h:mm a", Locale.ENGLISH).format(date)
    }

    fun getOrdinal(day: Int): String {
        return when {
            day in 11..13 -> "${day}th"
            day % 10 == 1 -> "${day}st"
            day % 10 == 2 -> "${day}nd"
            day % 10 == 3 -> "${day}rd"
            else -> "${day}th"
        }
    }

    fun formatOrdinalDate(date: Date): String {
        val cal = Calendar.getInstance().apply { time = date }
        val nowCal = Calendar.getInstance()
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val ordinal = getOrdinal(day)
        val monthFormat = SimpleDateFormat("MMM", Locale.ENGLISH)
        val month = monthFormat.format(date)
        return if (cal.get(Calendar.YEAR) == nowCal.get(Calendar.YEAR)) {
            "$ordinal $month"
        } else {
            val year = cal.get(Calendar.YEAR)
            "$ordinal $month $year"
        }
    }

    /** Converts ISO 8601 date string to Instagram-style relative display text.
     *    < 1 sec   → "1s"
     *    < 60 sec  → "10s" / "15s" / "${diffSec}s"
     *    < 60 min  → "1m" / "38m" / "${diffMin}m"
     *    < 24 hr   → "1h" / "12h" / "${diffHr}h"
     *    < 7 day   → "1d" / "${diffDay}d"
     *    < 5 week  → "1w" / "${diffWeek}w"
     *    < 12 mo   → "1mo" / "${diffMonth}mo"
     *    older     → "${diffYear}y"
     */
    fun getRelativeTime(createdAt: String?): String {
        val date = parseDate(createdAt) ?: return ""
        val now = Date()
        val diffMs = maxOf(0L, now.time - date.time)
        val diffSec = diffMs / 1000
        val diffMin = diffSec / 60
        val diffHr = diffMin / 60
        val diffDay = diffHr / 24
        val diffWeek = diffDay / 7
        val diffMonth = diffDay / 30
        val diffYear = diffDay / 365

        return when {
            diffSec < 1 -> "1s"
            diffSec < 60 -> "${diffSec}s"
            diffMin < 60 -> "${diffMin}m"
            diffHr < 24 -> "${diffHr}h"
            diffDay < 7 -> "${diffDay}d"
            diffWeek < 5 -> "${diffWeek}w"
            diffMonth < 12 -> "${diffMonth}mo"
            else -> "${diffYear}y"
        }
    }

    fun getCompactRelativeTime(createdAt: String?): String {
        val date = parseDate(createdAt) ?: return ""
        val now = Date()
        val diffMs = maxOf(0L, now.time - date.time)
        val diffSec = diffMs / 1000
        val diffMin = diffSec / 60
        val diffHr = diffMin / 60
        val diffDay = diffHr / 24
        val diffWeek = diffDay / 7
        val diffMonth = diffDay / 30
        val diffYear = diffDay / 365

        return when {
            diffSec < 10 -> "just now"
            diffSec < 60 -> "${diffSec}s"
            diffMin < 60 -> "${diffMin}m"
            diffHr < 24 -> "${diffHr}h"
            diffDay < 7 -> "${diffDay}d"
            diffWeek < 5 -> "${diffWeek}w"
            diffMonth < 12 -> "${diffMonth}mo"
            else -> "${diffYear}y"
        }
    }

    fun getNotificationRelativeTime(createdAt: String?): String {
        val date = parseDate(createdAt) ?: return ""
        val diffMs = maxOf(0L, Date().time - date.time)
        val diffMin = diffMs / 60_000
        val diffHr = diffMin / 60
        val diffDay = diffHr / 24
        val diffWeek = diffDay / 7

        return when {
            diffMin < 1 -> "just now"
            diffHr < 1 -> "${diffMin}m"
            diffDay < 1 -> "${diffHr}h"
            diffDay < 7 -> "${diffDay}d"
            diffWeek < 5 -> "${diffWeek}w"
            else -> {
                val calendar = Calendar.getInstance().apply { time = date }
                "${calendar.get(Calendar.DAY_OF_MONTH)} ${RELATIVE_MONTHS[calendar.get(Calendar.MONTH)]}"
            }
        }
    }
}
