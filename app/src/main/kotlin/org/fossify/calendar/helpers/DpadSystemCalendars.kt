package org.fossify.calendar.helpers

import android.content.ContentValues
import android.provider.CalendarContract
import android.provider.CalendarContract.Calendars
import androidx.core.content.ContextCompat
import org.fossify.calendar.R
import org.fossify.calendar.activities.SimpleActivity
import org.fossify.calendar.extensions.calDAVHelper
import org.fossify.calendar.extensions.config
import org.fossify.calendar.extensions.eventsHelper
import org.fossify.calendar.models.CalendarEntity
import org.fossify.commons.helpers.PERMISSION_READ_CALENDAR
import org.fossify.commons.helpers.PERMISSION_WRITE_CALENDAR
import org.fossify.commons.helpers.ensureBackgroundThread
import java.util.TimeZone

/**
 * DumberKit: the phone's calendars (Android's calendar storage, shared with other apps and synced by accounts like
 * DAVx5 or Google) are this app's calendars. At every start all of them are shown, also ones added later, and new
 * events go into one of them. A phone without any gets a calendar of its own, "Phone", stored on the phone only.
 * Fossify only synced the calendars picked in its settings and kept new events in its own database.
 *
 * Picking calendars by hand in the settings ends this (see [Config.dpadAllSystemCalendars]).
 */
fun SimpleActivity.useSystemCalendars(onCalendarsChanged: () -> Unit) {
    if (!config.dpadAllSystemCalendars) {
        return
    }

    handlePermission(PERMISSION_WRITE_CALENDAR) { canWrite ->
        if (canWrite) {
            handlePermission(PERMISSION_READ_CALENDAR) { canRead ->
                if (canRead) {
                    ensureBackgroundThread { syncAllSystemCalendars(onCalendarsChanged) }
                }
            }
        }
    }
}

private fun SimpleActivity.syncAllSystemCalendars(onCalendarsChanged: () -> Unit) {
    var calendars = calDAVHelper.getCalDAVCalendars("", false)
    if (calendars.none { it.canWrite() }) {
        createPhoneCalendar()
        calendars = calDAVHelper.getCalDAVCalendars("", false)
    }
    if (calendars.isEmpty()) {
        // no calendar storage on this phone: the app's own database stays
        return
    }

    val ids = calendars.map { it.id }.sorted().joinToString(",")
    val changed = !config.caldavSync || ids != config.caldavSyncedCalendarIds
    config.caldavSyncedCalendarIds = ids
    config.caldavSync = true

    // Fossify's entry for each calendar (name and color), like picking them in its settings
    val existing = eventsHelper.getCalendarsSync().mapNotNull { it.caldavCalendarId.takeIf { id -> id != 0 } }.toSet()
    calendars.filter { it.id !in existing }.forEach {
        eventsHelper.insertOrUpdateCalendar(
            this,
            CalendarEntity(
                id = null,
                title = it.displayName,
                color = it.color,
                caldavCalendarId = it.id,
                caldavDisplayName = it.displayName,
                caldavEmail = it.accountName
            )
        )
    }

    // new events: into the phone's own calendar or the first one that can be written, once; then the last one used
    if (!config.dpadSystemCalendarPicked) {
        val target = calendars.firstOrNull { it.canWrite() && it.accountType == CalendarContract.ACCOUNT_TYPE_LOCAL }
            ?: calendars.firstOrNull { it.canWrite() }
        if (target != null) {
            config.lastUsedCaldavCalendarId = target.id
            config.defaultCalendarId = -1L
            config.dpadSystemCalendarPicked = true
        }
    }

    if (changed) {
        // the events already in the phone's calendars right away (a calendar without an account, like "Phone", has
        // no sync to wait for), then the accounts are asked to sync and their news follow
        calDAVHelper.refreshCalendars(showToasts = false, scheduleNextSync = true) {
            runOnUiThread(onCalendarsChanged)
        }
        runOnUiThread {
            syncCalDAVCalendars {
                calDAVHelper.refreshCalendars(showToasts = false, scheduleNextSync = true) {
                    runOnUiThread(onCalendarsChanged)
                }
            }
        }
    }
}

/** A calendar stored on the phone only (no account), visible to other calendar apps too. */
private fun SimpleActivity.createPhoneCalendar() {
    val name = getString(R.string.dpad_phone_calendar)
    val uri = Calendars.CONTENT_URI.buildUpon()
        .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
        .appendQueryParameter(Calendars.ACCOUNT_NAME, name)
        .appendQueryParameter(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
        .build()
    val values = ContentValues().apply {
        put(Calendars.ACCOUNT_NAME, name)
        put(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
        put(Calendars.NAME, name)
        put(Calendars.CALENDAR_DISPLAY_NAME, name)
        put(Calendars.CALENDAR_COLOR, ContextCompat.getColor(this@createPhoneCalendar, org.fossify.commons.R.color.md_teal_700))
        put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_OWNER)
        put(Calendars.OWNER_ACCOUNT, name)
        put(Calendars.VISIBLE, 1)
        put(Calendars.SYNC_EVENTS, 1)
        put(Calendars.CALENDAR_TIME_ZONE, TimeZone.getDefault().id)
    }
    try {
        contentResolver.insert(uri, values)
    } catch (ignored: Exception) {
    }
}
