package org.fossify.calendar.activities

import android.content.Intent
import android.os.Bundle
import android.text.util.Linkify
import android.util.TypedValue
import android.view.KeyEvent
import android.view.LayoutInflater
import android.widget.ImageView
import android.widget.TextView
import org.fossify.calendar.R
import org.fossify.calendar.databinding.ActivityDpadEventBinding
import org.fossify.calendar.dialogs.DeleteEventDialog
import org.fossify.calendar.extensions.calendarsDB
import org.fossify.calendar.extensions.eventsDB
import org.fossify.calendar.extensions.eventsHelper
import org.fossify.calendar.extensions.getRepetitionText
import org.fossify.calendar.extensions.handleEventDeleting
import org.fossify.calendar.extensions.shareEvents
import org.fossify.calendar.helpers.EVENT_ID
import org.fossify.calendar.helpers.EVENT_OCCURRENCE_TS
import org.fossify.calendar.helpers.Formatter
import org.fossify.calendar.helpers.IS_DUPLICATE_INTENT
import org.fossify.calendar.helpers.REMINDER_OFF
import org.fossify.calendar.helpers.dpadDateLabel
import org.fossify.calendar.helpers.dpadEventTime
import org.fossify.calendar.helpers.dpadPopupMenu
import org.fossify.calendar.helpers.dpadReadableDescription
import org.fossify.calendar.models.Event
import org.fossify.commons.extensions.adjustAlpha
import org.fossify.commons.extensions.applyColorFilter
import org.fossify.commons.extensions.beVisible
import org.fossify.commons.extensions.getFormattedMinutes
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.getTextSize
import org.fossify.commons.extensions.setSystemBarsAppearance
import org.fossify.commons.extensions.toast
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.ensureBackgroundThread

/**
 * DumberKit: an event for reading, opened from the lists. The title is in the top bar, under it when, how often,
 * the reminders, the place, the calendar and the description; ↑ / ↓ scroll, OK edits it (Fossify's event screen), the
 * Menu key shows edit, duplicate, share and delete. Fossify opened events straight for editing.
 */
class DpadEventActivity : SimpleActivity() {
    private val binding by viewBinding(ActivityDpadEventBinding::inflate)

    private var eventId = 0L
    private var occurrenceTS = 0L
    private var event: Event? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        setupEdgeToEdge(padTopSystem = listOf(binding.eventInfoTopBar), padBottomSystem = listOf(binding.eventInfoScroll))
        eventId = intent.getLongExtra(EVENT_ID, 0L)
        occurrenceTS = intent.getLongExtra(EVENT_OCCURRENCE_TS, 0L)
        binding.eventInfoScroll.requestFocus()
    }

    override fun onResume() {
        super.onResume()
        val textColor = getProperTextColor()
        binding.eventInfoRoot.setBackgroundColor(getProperBackgroundColor())
        binding.eventInfoTitle.setTextColor(textColor)
        window.setSystemBarsAppearance(getProperBackgroundColor())
        // edited or deleted meanwhile (also from a reminder): read again
        loadEvent()
    }

    private fun loadEvent() {
        ensureBackgroundThread {
            val stored = eventsDB.getEventWithId(eventId)
            val calendar = stored?.let { calendarsDB.getCalendarWithId(it.calendarId) }
            runOnUiThread {
                if (isDestroyed) {
                    return@runOnUiThread
                }
                if (stored == null) {
                    toast(R.string.dpad_event_not_found)
                    finish()
                    return@runOnUiThread
                }

                // a repeating event is stored once, the occurrence opened has its own start and end
                val duration = stored.endTS - stored.startTS
                if (occurrenceTS != 0L && stored.repeatInterval > 0) {
                    stored.startTS = occurrenceTS
                    stored.endTS = occurrenceTS + duration
                }
                event = stored
                showEvent(stored, calendar?.getDisplayTitle().orEmpty(), if (stored.color != 0) stored.color else calendar?.color ?: getProperPrimaryColor())
            }
        }
    }

    private fun showEvent(event: Event, calendarTitle: String, color: Int) {
        binding.eventInfoTitle.text = event.title.ifBlank { getString(R.string.event) }
        val holder = binding.eventInfoHolder
        holder.removeAllViews()

        val start = Formatter.getDateTimeFromTS(event.startTS)
        addDetail(org.fossify.commons.R.drawable.ic_clock_vector, dpadDateLabel(start), dpadEventTime(event))
        if (event.repeatInterval > 0) {
            addDetail(R.drawable.ic_repeat_outline_vector, getRepetitionText(event.repeatInterval))
        }

        val reminders = listOf(event.reminder1Minutes, event.reminder2Minutes, event.reminder3Minutes)
            .filter { it != REMINDER_OFF }
            .map { getFormattedMinutes(it) }
        addDetail(R.drawable.ic_bell_outline_vector, if (reminders.isEmpty()) getString(R.string.dpad_no_reminder) else reminders.joinToString(", "))

        if (event.location.isNotBlank()) {
            addDetail(org.fossify.commons.R.drawable.ic_place_vector, event.location.trim())
        }
        if (calendarTitle.isNotBlank()) {
            addDetail(R.drawable.ic_circle_vector, calendarTitle, iconColor = color)
        }
        val description = dpadReadableDescription(event.description)
        if (description.isNotBlank()) {
            addDetail(R.drawable.ic_dpad_description, description, linkify = true)
        }
    }

    private fun addDetail(icon: Int, text: String, subtext: String? = null, iconColor: Int? = null, linkify: Boolean = false) {
        val holder = binding.eventInfoHolder
        val row = LayoutInflater.from(this).inflate(R.layout.item_dpad_event_detail, holder, false)
        val textColor = getProperTextColor()
        val textSize = getTextSize()
        row.findViewById<ImageView>(R.id.event_detail_icon).apply {
            setImageResource(icon)
            if (iconColor != null) {
                alpha = 1f
                applyColorFilter(iconColor)
            } else {
                applyColorFilter(textColor)
            }
        }
        row.findViewById<TextView>(R.id.event_detail_text).apply {
            this.text = text
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, textSize)
            if (linkify) {
                setLinkTextColor(getProperPrimaryColor())
                Linkify.addLinks(this, Linkify.WEB_URLS or Linkify.PHONE_NUMBERS or Linkify.EMAIL_ADDRESSES)
                // the links are only marked, the text can't take the focus away from the scrolling
                movementMethod = null
                isFocusable = false
            }
        }
        if (subtext != null) {
            row.findViewById<TextView>(R.id.event_detail_subtext).apply {
                beVisible()
                this.text = subtext
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, textSize * 0.9f)
            }
        }
        holder.addView(row)
    }

    private fun editEvent(duplicate: Boolean = false) {
        val event = event ?: return
        Intent(this, EventActivity::class.java).apply {
            putExtra(EVENT_ID, event.id)
            putExtra(EVENT_OCCURRENCE_TS, event.startTS)
            putExtra(IS_DUPLICATE_INTENT, duplicate)
            startActivity(this)
        }
    }

    private fun showActions() {
        val event = event ?: return
        dpadPopupMenu(binding.eventInfoTitle).apply {
            menu.add(0, ACTION_EDIT, 0, org.fossify.commons.R.string.edit)
            menu.add(0, ACTION_DUPLICATE, 1, R.string.duplicate_event)
            menu.add(0, ACTION_SHARE, 2, org.fossify.commons.R.string.share)
            menu.add(0, ACTION_DELETE, 3, org.fossify.commons.R.string.delete)
            setOnMenuItemClickListener {
                when (it.itemId) {
                    ACTION_EDIT -> editEvent()
                    ACTION_DUPLICATE -> editEvent(duplicate = true)
                    ACTION_SHARE -> shareEvents(listOf(event.id!!))
                    ACTION_DELETE -> deleteEvent(event)
                }
                true
            }
            show()
        }
    }

    private fun deleteEvent(event: Event) {
        val id = event.id ?: return
        DeleteEventDialog(this, listOf(id), event.repeatInterval > 0) { action ->
            ensureBackgroundThread {
                if (event.repeatInterval > 0) {
                    handleEventDeleting(listOf(id), listOf(event.startTS), action)
                } else {
                    eventsHelper.deleteEvents(mutableListOf(id), true)
                }
                runOnUiThread { finish() }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val isUp = event.action == KeyEvent.ACTION_UP && !event.isCanceled
        when (event.keyCode) {
            // on key up: the new window would otherwise get the key up and stop reacting to keys
            KeyEvent.KEYCODE_MENU -> {
                if (isUp) showActions()
                return true
            }

            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (isUp) editEvent()
                return true
            }

            // the details scroll by a few lines, there's nothing to select
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    val step = (getTextSize() * SCROLL_LINES).toInt()
                    binding.eventInfoScroll.smoothScrollBy(0, if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP) -step else step)
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    companion object {
        private const val SCROLL_LINES = 3

        private const val ACTION_EDIT = 1
        private const val ACTION_DUPLICATE = 2
        private const val ACTION_SHARE = 3
        private const val ACTION_DELETE = 4
    }
}
