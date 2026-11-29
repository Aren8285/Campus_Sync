package com.campussync.app.feature.events

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** "Mon, Nov 30" */
fun formatEventDate(millis: Long): String =
    SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date(millis))

/** "6:30 PM" */
fun formatEventTime(millis: Long): String =
    SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(millis))

/** "Mon, Nov 30 · 6:30 PM" */
fun formatEventMoment(millis: Long): String =
    SimpleDateFormat("EEE, MMM d · h:mm a", Locale.getDefault()).format(Date(millis))

/** One line for a list row: same-day events show the end time only. */
fun formatEventRange(startsAt: Long, endsAt: Long): String {
    if (startsAt <= 0L) return "Date to be announced"
    if (endsAt <= startsAt) return formatEventMoment(startsAt)

    val start = Calendar.getInstance().apply { timeInMillis = startsAt }
    val end = Calendar.getInstance().apply { timeInMillis = endsAt }
    val sameDay = start.get(Calendar.YEAR) == end.get(Calendar.YEAR) &&
        start.get(Calendar.DAY_OF_YEAR) == end.get(Calendar.DAY_OF_YEAR)

    return if (sameDay) {
        "${formatEventMoment(startsAt)} – ${formatEventTime(endsAt)}"
    } else {
        "${formatEventMoment(startsAt)} – ${formatEventMoment(endsAt)}"
    }
}

/** "2d 04h 12m", "04h 12m", or "12m" for the time left before an event starts. */
fun formatEventCountdown(remainingMillis: Long): String {
    val totalMinutes = (remainingMillis / 60_000L).coerceAtLeast(0L)
    val days = totalMinutes / (24 * 60)
    val hours = (totalMinutes / 60) % 24
    val minutes = totalMinutes % 60

    return buildString {
        if (days > 0) append("${days}d ")
        if (days > 0 || hours > 0) {
            append(String.format(Locale.US, "%02dh ", hours))
        }
        append(String.format(Locale.US, "%02dm", minutes))
    }
}

/**
 * Replaces only the calendar day of [currentMillis]. The date picker returns
 * UTC midnight, so its year, month, and day are copied into the local zone.
 */
fun replaceEventDate(currentMillis: Long, utcMidnight: Long): Long {
    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        timeInMillis = utcMidnight
    }

    return Calendar.getInstance().apply {
        timeInMillis = currentMillis
        set(Calendar.YEAR, utc.get(Calendar.YEAR))
        set(Calendar.MONTH, utc.get(Calendar.MONTH))
        set(Calendar.DAY_OF_MONTH, utc.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
}

/** Replaces only the time of day of [currentMillis]. */
fun replaceEventTime(currentMillis: Long, hourOfDay: Int, minute: Int): Long =
    Calendar.getInstance().apply {
        timeInMillis = currentMillis
        set(Calendar.HOUR_OF_DAY, hourOfDay)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

/** The UTC midnight the date picker expects for the local day of [localMillis]. */
fun toUtcMidnight(localMillis: Long): Long {
    val local = Calendar.getInstance().apply { timeInMillis = localMillis }

    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(
            local.get(Calendar.YEAR),
            local.get(Calendar.MONTH),
            local.get(Calendar.DAY_OF_MONTH)
        )
    }.timeInMillis
}
