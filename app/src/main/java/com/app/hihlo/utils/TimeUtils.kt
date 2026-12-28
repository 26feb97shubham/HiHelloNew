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

    private val LONG_FRACTION = Regex("(\\.\\d{3})\\d+")

    fun parseDate(createdAt: String?): Date? {
        if (createdAt.isNullOrBlank()) return null
        // More than 3 digits would be read as that many milliseconds, minutes or days off.
        val text = createdAt.replace(LONG_FRACTION, "$1")
        for (pattern in ISO_FORMATS) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = sdf.parse(text)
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

    /**
     * The one short time of the whole app (Ajay 2026-12-28): "38m", "12h", after 24 hours "1d",
     * after 7 days "1w", and never anything above weeks, however old. The full date and time is
     * in the header of the comment and caption sheets ([fullDateTime]).
     */
    fun getRelativeTime(createdAt: String?): String {
        val date = parseDate(createdAt) ?: return ""
        val minutes = maxOf(0L, Date().time - date.time) / 60_000
        val hours = minutes / 60
        val days = hours / 24
        return when {
            hours < 1 -> "${maxOf(1L, minutes)}m"
            days < 1 -> "${hours}h"
            days < 7 -> "${days}d"
            else -> "${days / 7}w"
        }
    }
}
