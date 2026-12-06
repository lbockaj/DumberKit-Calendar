package org.fossify.calendar.helpers

import android.content.Context
import android.text.format.DateUtils
import androidx.core.text.HtmlCompat
import org.fossify.calendar.R
import org.fossify.calendar.models.Event
import org.joda.time.DateTime

/**
 * An event in the keypad lists (start screen, a day, search), listed under [dayCode]: its first day, or the first day
 * shown when it started before and still goes on.
 */
data class DpadEventRow(val event: Event, val dayCode: String) {
    /** Occurrences of a repeating event share the id, the start tells them apart. */
    val key get() = "${event.id}-${event.startTS}"
}

/** The events as rows sorted like Fossify's list: by day, all-day events first, then by start and end. */
fun dpadEventRows(events: List<Event>, firstDayCode: String = ""): List<DpadEventRow> {
    return events.map { event ->
        val code = Formatter.getDayCodeFromTS(event.startTS)
        DpadEventRow(event, if (firstDayCode.isNotEmpty() && code < firstDayCode) firstDayCode else code)
    }.sortedWith(
        compareBy<DpadEventRow> { it.dayCode }
            .thenBy { !it.event.getIsAllDay() }
            .thenBy { it.event.startTS }
            .thenBy { it.event.endTS }
            .thenBy { it.event.title }
    )
}

/**
 * "Today", "Tomorrow", "Yesterday", else the weekday and date (with the year when it isn't this year); [short] with
 * abbreviated names, for the top bar.
 */
fun Context.dpadDayLabel(dayCode: String, short: Boolean = false): String {
    val todayCode = Formatter.getTodayCode()
    val day = Formatter.getLocalDateTimeFromCode(dayCode)
    val today = Formatter.getLocalDateTimeFromCode(todayCode)
    return when (dayCode) {
        todayCode -> getString(org.fossify.commons.R.string.today)
        Formatter.getDayCodeFromDateTime(today.plusDays(1)) -> getString(org.fossify.commons.R.string.tomorrow)
        Formatter.getDayCodeFromDateTime(today.minusDays(1)) -> getString(org.fossify.commons.R.string.yesterday)
        else -> dpadDateLabel(day, short)
    }
}

/** The weekday and date, the year only when it isn't this year. */
fun Context.dpadDateLabel(day: DateTime, short: Boolean = false): String {
    val sameYear = day.year == DateTime().year
    val flags = DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or
        (if (sameYear) DateUtils.FORMAT_NO_YEAR else DateUtils.FORMAT_SHOW_YEAR) or
        if (short) DateUtils.FORMAT_ABBREV_ALL else 0
    return DateUtils.formatDateTime(this, day.millis, flags)
}

/** "All day", "9:30 – 10:30", or with the end's date when it ends on another day. */
fun Context.dpadEventTime(event: Event): String {
    val start = Formatter.getDateTimeFromTS(event.startTS)
    val end = Formatter.getDateTimeFromTS(event.endTS)
    val sameDay = Formatter.getDayCodeFromDateTime(start) == Formatter.getDayCodeFromDateTime(end)
    return when {
        event.getIsAllDay() && sameDay -> getString(R.string.all_day)
        event.getIsAllDay() -> "${getString(R.string.all_day)} – ${dpadShortDate(end)}"
        event.startTS == event.endTS -> Formatter.getTime(this, start)
        sameDay -> "${Formatter.getTime(this, start)} – ${Formatter.getTime(this, end)}"
        else -> "${Formatter.getTime(this, start)} – ${dpadShortDate(end)} ${Formatter.getTime(this, end)}"
    }
}

/** A short date like "12. 12." in the phone's order. */
fun Context.dpadShortDate(day: DateTime): String =
    DateUtils.formatDateTime(this, day.millis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NUMERIC_DATE or DateUtils.FORMAT_NO_YEAR)

/**
 * An event's description as text: other calendar apps store HTML in it (line breaks as <br>) and their own data, like
 * Business Calendar 2's "BC2-Color: …" lines; both are left out of what's shown.
 */
fun dpadReadableDescription(raw: String): String {
    if (raw.isBlank()) {
        return ""
    }
    val text = if (HTML_TAG.containsMatchIn(raw)) HtmlCompat.fromHtml(raw, HtmlCompat.FROM_HTML_MODE_LEGACY).toString() else raw
    return text.lines().filterNot { it.trim().startsWith(BC2_DATA) }.joinToString("\n").trim()
}

private val HTML_TAG = Regex("<(br|p|div|b|i|u|a|span|ul|li)\\b[^>]*>", RegexOption.IGNORE_CASE)
private const val BC2_DATA = "BC2-"
