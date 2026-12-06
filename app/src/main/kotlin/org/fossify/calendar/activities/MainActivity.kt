package org.fossify.calendar.activities

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.graphics.drawable.Icon
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.provider.ContactsContract.CommonDataKinds
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.Data
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.doOnNextLayout
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.fossify.calendar.R
import org.fossify.calendar.adapters.DpadEventsAdapter
import org.fossify.calendar.databases.EventsDatabase
import org.fossify.calendar.databinding.ActivityMainBinding
import org.fossify.calendar.dialogs.DeleteEventDialog
import org.fossify.calendar.dialogs.DpadDatePickerDialog
import org.fossify.calendar.dialogs.ManageHolidaysDialog
import org.fossify.calendar.dialogs.SelectCalendarsDialog
import org.fossify.calendar.dialogs.SetRemindersDialog
import org.fossify.calendar.extensions.addImportIdsToTasks
import org.fossify.calendar.extensions.calDAVHelper
import org.fossify.calendar.extensions.config
import org.fossify.calendar.extensions.eventsDB
import org.fossify.calendar.extensions.eventsHelper
import org.fossify.calendar.extensions.handleEventDeleting
import org.fossify.calendar.extensions.launchNewEventIntent
import org.fossify.calendar.extensions.seconds
import org.fossify.calendar.extensions.shareEvents
import org.fossify.calendar.extensions.tryImportEventsFromFile
import org.fossify.calendar.helpers.ANNIVERSARY_EVENT
import org.fossify.calendar.helpers.BIRTHDAY_EVENT
import org.fossify.calendar.helpers.DAY_CODE
import org.fossify.calendar.helpers.DpadEventRow
import org.fossify.calendar.helpers.EVENT_ID
import org.fossify.calendar.helpers.EVENT_OCCURRENCE_TS
import org.fossify.calendar.helpers.FLAG_ALL_DAY
import org.fossify.calendar.helpers.FLAG_MISSING_YEAR
import org.fossify.calendar.helpers.Formatter
import org.fossify.calendar.helpers.HolidayHelper
import org.fossify.calendar.helpers.IS_DUPLICATE_INTENT
import org.fossify.calendar.helpers.IcsImporter.ImportResult
import org.fossify.calendar.helpers.REPEAT_SAME_DAY
import org.fossify.calendar.helpers.SHORTCUT_NEW_EVENT
import org.fossify.calendar.helpers.SOURCE_CONTACT_ANNIVERSARY
import org.fossify.calendar.helpers.SOURCE_CONTACT_BIRTHDAY
import org.fossify.calendar.helpers.SectionHeaders
import org.fossify.calendar.helpers.YEAR
import org.fossify.calendar.helpers.applyDpadButtonFocusHighlight
import org.fossify.calendar.helpers.dpadDayLabel
import org.fossify.calendar.helpers.dpadEventRows
import org.fossify.calendar.helpers.dpadEventTime
import org.fossify.calendar.helpers.dpadPopupMenu
import org.fossify.calendar.helpers.focusItem
import org.fossify.calendar.helpers.focusedAdapterPosition
import org.fossify.calendar.helpers.useSystemCalendars
import org.fossify.calendar.jobs.CalDAVUpdateListener
import org.fossify.calendar.models.Event
import org.fossify.commons.dialogs.ConfirmationDialog
import org.fossify.commons.extensions.adjustAlpha
import org.fossify.commons.extensions.appLaunched
import org.fossify.commons.extensions.applyColorFilter
import org.fossify.commons.extensions.areDigitsOnly
import org.fossify.commons.extensions.beGone
import org.fossify.commons.extensions.beVisible
import org.fossify.commons.extensions.beVisibleIf
import org.fossify.commons.extensions.convertToBitmap
import org.fossify.commons.extensions.getIntValue
import org.fossify.commons.extensions.getLongValue
import org.fossify.commons.extensions.getMyContactsCursor
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.getStringValue
import org.fossify.commons.extensions.getTextSize
import org.fossify.commons.extensions.hasPermission
import org.fossify.commons.extensions.hideKeyboard
import org.fossify.commons.extensions.queryCursor
import org.fossify.commons.extensions.setSystemBarsAppearance
import org.fossify.commons.extensions.shortcutManager
import org.fossify.commons.extensions.showErrorToast
import org.fossify.commons.extensions.showKeyboard
import org.fossify.commons.extensions.toast
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.extensions.isAutoTheme
import org.fossify.commons.extensions.isSystemInDarkMode
import org.fossify.commons.extensions.baseConfig
import org.fossify.commons.helpers.MyContactsContentProvider
import org.fossify.commons.helpers.PERMISSION_READ_CALENDAR
import org.fossify.commons.helpers.PERMISSION_READ_CONTACTS
import org.fossify.commons.helpers.PERMISSION_WRITE_CALENDAR
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.commons.helpers.getDateFormats
import org.fossify.commons.helpers.getDateFormatsWithYear
import org.fossify.commons.helpers.isNougatMR1Plus
import org.fossify.commons.helpers.isNougatPlus
import org.fossify.commons.models.SimpleContact
import org.joda.time.DateTime
import org.joda.time.DateTimeZone
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * DumberKit: the calendar for the keys, one screen with
 * - the upcoming events split by days (the start screen), "+" in the top bar adds one,
 * - a month: the arrows move the selected day, its events are shown under it, OK opens the day,
 * - a day: its events, "+" adds one on that day,
 * - search results.
 * OK opens an event, holding OK shows its actions, the Menu key the screen's menu, `*` goes to a date, `#` to today.
 * Fossify's data stays: its events, calendars, CalDAV sync, holidays and contact birthdays.
 */
class MainActivity : SimpleActivity() {
    private enum class Screen { UPCOMING, MONTH, DAY, SEARCH }

    private val binding by viewBinding(ActivityMainBinding::inflate)

    private var screen = Screen.UPCOMING
    // the screen Back returns to from a day or from the search
    private var screenBefore = Screen.UPCOMING

    /** The first day of the upcoming events: today, or the day picked by "Go to date". */
    private var upcomingFrom: DateTime = today()
    private var upcomingMonths = UPCOMING_MONTHS
    /** The day shown by the day screen (also the month's selected day when it's opened from there). */
    private var shownDay: DateTime = today()

    private lateinit var eventsAdapter: DpadEventsAdapter
    private var rows: List<DpadEventRow> = emptyList()
    // a refresh started while another one runs: only the newest one is shown
    private var loadGeneration = 0
    /** The event focused before a refresh (e.g. coming back from editing it), it gets the focus again. */
    private var focusAfterLoad: String? = null

    private var latestSearchQuery = ""
    private var showCalDAVRefreshToast = false
    private var updatingHolidays = false

    private var storedTextColor = 0
    private var storedBackgroundColor = 0
    private var storedPrimaryColor = 0
    private var storedDayCode = ""
    private var storedSettings = ""

    private val toolbarButtons get() = listOf(binding.dpadNewEvent, binding.dpadViewToggle, binding.dpadSearch, binding.dpadMore)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        useAutoThemeColors()
        setContentView(binding.root)
        appLaunched(org.fossify.calendar.BuildConfig.APPLICATION_ID)
        setupEdgeToEdge(
            padTopSystem = listOf(binding.mainTopBar),
            padBottomImeAndSystem = listOf(binding.dpadEventsList, binding.dpadMonthHolder)
        )
        config.initializeHolidayManagementNotice(org.fossify.calendar.BuildConfig.VERSION_CODE)
        setupTopBar()
        setupList()
        setupMonth()
        storeStateVariables()

        if (!hasPermission(PERMISSION_WRITE_CALENDAR) || !hasPermission(PERMISSION_READ_CALENDAR)) {
            config.caldavSync = false
        }

        if (config.caldavSync) {
            refreshCalDAVCalendars(false)
        }

        checkIsViewIntent()
        if (!checkIsOpenIntent()) {
            showUpcoming()
        }

        if (savedInstanceState == null) {
            checkCalDAVUpdateListener()
        }

        // DumberKit: the phone's calendars are shown, new events go into them
        useSystemCalendars { refreshEvents() }
        addBirthdaysAnniversariesAtStart()
        refreshHolidays()
        addImportIdsToTasks { refreshEvents() }
        maybeRequestExactAlarmPermission()
    }

    override fun onResume() {
        super.onResume()
        // colors, settings or the day changed meanwhile: draw everything again; events edited elsewhere: reload
        val colorsChanged = storedTextColor != getProperTextColor() || storedBackgroundColor != getProperBackgroundColor() ||
            storedPrimaryColor != getProperPrimaryColor()
        if (storedDayCode != Formatter.getTodayCode() && upcomingFrom.isBefore(today())) {
            upcomingFrom = today()
        }
        if (colorsChanged || storedSettings != settingsKey()) {
            updateColors()
            binding.dpadEventsList.adapter = binding.dpadEventsList.adapter
        }
        storeStateVariables()
        checkShortcuts()
        // right after onCreate the events are loading and the calendars syncing already, once is enough
        if (justCreated) {
            justCreated = false
            return
        }

        dayLabels.clear()
        refreshEvents()
        if (config.caldavSync) {
            updateCalDAVEvents()
        }
    }

    private var justCreated = true

    /**
     * The days' labels by day code: drawn above the rows at every frame of a scroll, formatting dates each time was
     * slow on keypad phones. Cleared when the screen comes back (the day or the language may have changed).
     */
    private val dayLabels = HashMap<String, String>()

    private fun dayLabel(dayCode: String) = dayLabels.getOrPut(dayCode) { dpadDayLabel(dayCode) }

    override fun onDestroy() {
        super.onDestroy()
        if (!isChangingConfigurations) {
            EventsDatabase.destroyInstance()
            stopCalDAVUpdateListener()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        checkIsOpenIntent()
        checkIsViewIntent()
    }

    override fun onBackPressedCompat(): Boolean {
        when (screen) {
            Screen.SEARCH -> closeSearch()
            Screen.DAY -> if (screenBefore == Screen.MONTH) showMonth(shownDay) else showUpcoming()
            Screen.MONTH -> showUpcoming(focusFirst = true)
            Screen.UPCOMING -> {
                // anywhere else than on the first event, Back first jumps there; then back to today; then it leaves
                val first = 0
                when {
                    !isSameDay(upcomingFrom, today()) -> showUpcoming(today(), focusFirst = true)
                    rows.isNotEmpty() && binding.dpadEventsList.focusedAdapterPosition() != first -> focusRowAt(first)
                    else -> return false
                }
            }
        }
        return true
    }

    private fun storeStateVariables() {
        storedTextColor = getProperTextColor()
        storedBackgroundColor = getProperBackgroundColor()
        storedPrimaryColor = getProperPrimaryColor()
        storedDayCode = Formatter.getTodayCode()
        storedSettings = settingsKey()
    }

    /** The settings the screens depend on, a change redraws them. */
    private fun settingsKey() = config.run {
        "$firstDayOfWeek $use24HourFormat $dimPastEvents $highlightWeekends $highlightWeekendsColor $fontSize"
    }

    // ---- top bar ----

    private fun setupTopBar() = binding.apply {
        (toolbarButtons + dpadSearchClose).forEach { it.applyDpadButtonFocusHighlight() }
        dpadNewEvent.setOnClickListener { newEvent() }
        dpadViewToggle.setOnClickListener { if (screen == Screen.MONTH) showUpcoming() else showMonth(focusedDay()) }
        dpadSearch.setOnClickListener { openSearch() }
        dpadMore.setOnClickListener { showMenu() }
        dpadSearchClose.setOnClickListener { closeSearch() }
        dpadSearchInput.doAfterTextChanged { if (screen == Screen.SEARCH) searchQueryChanged(it.toString().trim()) }
        updateColors()
    }

    private fun updateColors() = binding.apply {
        val textColor = getProperTextColor()
        val backgroundColor = getProperBackgroundColor()
        root.setBackgroundColor(backgroundColor)
        mainTopBar.setBackgroundColor(backgroundColor)
        dpadTitle.setTextColor(textColor)
        dpadSearchInput.setTextColor(textColor)
        dpadSearchInput.setHintTextColor(textColor.adjustAlpha(0.5f))
        dpadNoEvents.setTextColor(textColor)
        dpadMonthDayTitle.setTextColor(textColor)
        dpadMonthDivider.setBackgroundColor(textColor.adjustAlpha(0.2f))
        (toolbarButtons + dpadSearchClose).forEach { it.applyColorFilter(textColor) }
        dpadMonth.invalidate()
        window.setSystemBarsAppearance(backgroundColor)
    }

    private fun updateTopBar() = binding.apply {
        dpadTitle.text = when (screen) {
            Screen.MONTH -> monthTitle(dpadMonth.selectedDay)
            Screen.DAY -> dpadDayLabel(Formatter.getDayCodeFromDateTime(shownDay), short = true)
            else -> getString(R.string.app_launcher_name)
        }
        val isMonth = screen == Screen.MONTH
        dpadViewToggle.setImageResource(if (isMonth) R.drawable.ic_dpad_agenda else R.drawable.ic_dpad_month)
        dpadViewToggle.contentDescription = getString(if (isMonth) R.string.dpad_show_list else R.string.dpad_show_month)
        dpadViewToggle.applyColorFilter(getProperTextColor())
        dpadToolbar.beVisibleIf(screen != Screen.SEARCH)
        // the month's arrows move the day, its top bar can't be reached: only the month's name, the Menu key has the rest
        toolbarButtons.forEach { it.beVisibleIf(!isMonth) }
        dpadSearchBar.beVisibleIf(screen == Screen.SEARCH)
    }

    private fun monthTitle(day: DateTime): String {
        val month = Formatter.getMonthName(this, day.monthOfYear)
        return if (day.year == DateTime().year) month else "$month ${day.year}"
    }

    // ---- screens ----

    /** The upcoming events from [from] (today unless a date was picked). */
    private fun showUpcoming(from: DateTime = upcomingFrom, focusFirst: Boolean = false) {
        if (!isSameDay(from, upcomingFrom)) {
            upcomingMonths = UPCOMING_MONTHS
        }
        val sameDay = isSameDay(from, upcomingFrom)
        upcomingFrom = from.withTimeAtStartOfDay()
        screen = Screen.UPCOMING
        if (focusFirst) {
            focusAfterLoad = null
            pendingFirstFocus = true
        }
        // back from the month or a day: the events shown before right away, the reload only brings changes
        showListScreen(if (sameDay) upcomingRows else emptyList())
        refreshEvents()
    }

    private fun showDay(day: DateTime, from: Screen) {
        shownDay = day.withTimeAtStartOfDay()
        screenBefore = from
        screen = Screen.DAY
        // opened from the month: its events are known already, shown at once (the reload finds the same ones)
        val code = Formatter.getDayCodeFromDateTime(shownDay)
        val known = if (from == Screen.MONTH) dpadEventRows(monthEvents[code].orEmpty(), code) else emptyList()
        pendingFirstFocus = true
        showListScreen(known)
        refreshEvents()
    }

    /**
     * The list instead of the month. The list itself holds the focus (without a frame) until its rows are there, the
     * focus would otherwise jump to the top bar for a moment and blink there.
     */
    private fun showListScreen(initialRows: List<DpadEventRow> = emptyList()) = binding.apply {
        dpadEventsList.beVisible()
        holdFocusInList()
        dpadMonthHolder.beGone()
        rows = initialRows
        dpadNoEvents.beGone()
        eventsAdapter.submitList(initialRows) {
            if (initialRows.isNotEmpty()) {
                restoreFocus()
            }
        }
        updateTopBar()
    }

    private var listFocusableBefore = false

    private fun holdFocusInList() {
        val list = binding.dpadEventsList
        if (list.descendantFocusability != ViewGroup.FOCUS_BLOCK_DESCENDANTS) {
            listFocusableBefore = list.isFocusable
            list.isFocusable = true
            list.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        }
        list.requestFocus()
    }

    private fun releaseListFocus() {
        val list = binding.dpadEventsList
        if (list.descendantFocusability == ViewGroup.FOCUS_BLOCK_DESCENDANTS) {
            list.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            list.isFocusable = listFocusableBefore
        }
    }

    private fun showMonth(day: DateTime) = binding.apply {
        screen = Screen.MONTH
        dpadEventsList.beGone()
        dpadNoEvents.beGone()
        dpadMonthHolder.beVisible()
        dpadMonth.selectDay(day)
        dpadMonth.requestFocus()
        updateTopBar()
        refreshEvents()
    }

    /** The day of the focused event (or the first day shown), the month opens on it. */
    private fun focusedDay(): DateTime {
        val position = binding.dpadEventsList.focusedAdapterPosition()
        val row = rows.getOrNull(position)
        return when {
            row != null -> Formatter.getLocalDateTimeFromCode(row.dayCode)
            screen == Screen.DAY -> shownDay
            else -> upcomingFrom
        }
    }

    private fun goToToday() {
        when (screen) {
            Screen.MONTH -> binding.dpadMonth.selectDay(today())
            Screen.DAY -> showDay(today(), screenBefore)
            else -> showUpcoming(today(), focusFirst = true)
        }
    }

    private fun showGoToDateDialog() {
        val current = when (screen) {
            Screen.MONTH -> binding.dpadMonth.selectedDay
            Screen.DAY -> shownDay
            else -> focusedDay()
        }
        DpadDatePickerDialog(this, current, R.string.go_to_date) { date ->
            when (screen) {
                Screen.MONTH -> binding.dpadMonth.selectDay(date)
                Screen.DAY -> showDay(date, screenBefore)
                else -> showUpcoming(date, focusFirst = true)
            }
        }
    }

    // ---- loading ----

    /** Loads the events of the screen shown; the focused event keeps the focus. */
    private fun refreshEvents() {
        if (screen != Screen.MONTH) {
            rows.getOrNull(binding.dpadEventsList.focusedAdapterPosition())?.let { focusAfterLoad = it.key }
        }

        val generation = ++loadGeneration
        when (screen) {
            Screen.UPCOMING -> {
                val fromCode = Formatter.getDayCodeFromDateTime(upcomingFrom)
                eventsHelper.getEvents(upcomingFrom.seconds(), upcomingFrom.plusMonths(upcomingMonths).seconds()) { events ->
                    // events already over (an earlier one today, or one that started before the first day) stay out
                    val shown = events.filter { it.endTS >= upcomingFrom.seconds() || it.getIsAllDay() }
                    showRows(generation, dpadEventRows(shown, fromCode))
                }
            }

            Screen.DAY -> {
                val code = Formatter.getDayCodeFromDateTime(shownDay)
                eventsHelper.getEvents(Formatter.getDayStartTS(code), Formatter.getDayEndTS(code)) { events ->
                    showRows(generation, dpadEventRows(events, code))
                }
            }

            Screen.SEARCH -> searchQueryChanged(latestSearchQuery)
            Screen.MONTH -> loadMonth(generation)
        }
    }

    /** The upcoming events last shown, the list returns to them without loading first. */
    private var upcomingRows: List<DpadEventRow> = emptyList()

    private fun showRows(generation: Int, newRows: List<DpadEventRow>) {
        runOnUiThread {
            if (isDestroyed || generation != loadGeneration) {
                return@runOnUiThread
            }

            if (screen == Screen.UPCOMING) {
                upcomingRows = newRows
            }
            rows = newRows
            eventsAdapter.submitList(newRows) {
                binding.dpadNoEvents.apply {
                    setText(
                        when (screen) {
                            Screen.SEARCH -> org.fossify.commons.R.string.no_items_found
                            Screen.DAY -> R.string.dpad_no_events_day
                            else -> R.string.no_upcoming_events
                        }
                    )
                    beVisibleIf(newRows.isEmpty() && (screen != Screen.SEARCH || latestSearchQuery.length >= MIN_SEARCH_LENGTH))
                }
                restoreFocus()
            }
        }
    }

    /** At the start of a screen the first event (or "+" in the top bar) gets the focus. */
    private var pendingFirstFocus = true
    // until the first key press, events loaded later (synced calendars) still move the focus to the first one
    private var keyPressed = false

    private fun restoreFocus() {
        val list = binding.dpadEventsList
        val key = focusAfterLoad
        focusAfterLoad = null
        releaseListFocus()
        if (screen == Screen.SEARCH && binding.dpadSearchInput.hasFocus()) {
            return
        }

        val index = rows.indexOfFirst { it.key == key }
        if (!keyPressed && screen == Screen.UPCOMING) {
            pendingFirstFocus = true
        }
        when {
            !pendingFirstFocus && index >= 0 -> focusRowAt(index)
            pendingFirstFocus || list.focusedAdapterPosition() == RecyclerView.NO_POSITION -> {
                pendingFirstFocus = false
                focusFirstRow()
            }
        }
    }

    private fun loadMonth(generation: Int) {
        val month = binding.dpadMonth
        val from = month.firstShownDay()
        val to = month.lastShownDay().plusDays(1)
        eventsHelper.getEvents(from.seconds(), to.seconds()) { events ->
            val colors = HashMap<String, ArrayList<Int>>()
            val byDay = HashMap<String, ArrayList<Event>>()
            events.forEach { event ->
                // an event of several days gets a dot on each of them
                var day = Formatter.getDateTimeFromTS(event.startTS).withTimeAtStartOfDay()
                val last = Formatter.getDateTimeFromTS(if (event.endTS > event.startTS && !event.getIsAllDay()) event.endTS - 1 else event.endTS)
                    .withTimeAtStartOfDay()
                var count = 0
                while (!day.isAfter(last) && count++ < MAX_EVENT_DAYS) {
                    val code = Formatter.getDayCodeFromDateTime(day)
                    colors.getOrPut(code) { ArrayList() }.add(event.color)
                    byDay.getOrPut(code) { ArrayList() }.add(event)
                    day = day.plusDays(1)
                }
            }

            runOnUiThread {
                if (isDestroyed || generation != loadGeneration || screen != Screen.MONTH) {
                    return@runOnUiThread
                }
                monthEvents = byDay
                month.eventColors = colors
                showMonthDay(month.selectedDay)
            }
        }
    }

    /** The events of the month's days, by day code; shown under the month for the selected day. */
    private var monthEvents: Map<String, List<Event>> = emptyMap()

    private fun showMonthDay(day: DateTime) = binding.apply {
        val code = Formatter.getDayCodeFromDateTime(day)
        dpadMonthDayTitle.text = dpadDayLabel(code)
        val holder = dpadMonthDayEvents
        holder.removeAllViews()
        val events = dpadEventRows(monthEvents[code].orEmpty(), code).map { it.event }
        val textColor = getProperTextColor()
        val textSize = getTextSize() * 0.9f
        if (events.isEmpty()) {
            holder.addView(monthEventRow(holder, null, getString(R.string.dpad_no_events_day), textColor, textSize))
            return@apply
        }

        // as many as fit, the rest is counted
        holder.post {
            if (screen != Screen.MONTH || dpadMonth.selectedDay != day) {
                return@post
            }
            holder.removeAllViews()
            val available = dpadMonthHolder.height - holder.top
            var used = 0
            events.forEachIndexed { index, event ->
                val text = "${dpadEventTime(event)}  ${event.title.ifBlank { getString(R.string.event) }}"
                val row = monthEventRow(holder, event.color, text, textColor, textSize)
                row.measure(
                    View.MeasureSpec.makeMeasureSpec(holder.width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                )
                val left = events.size - index
                val needed = row.measuredHeight * (if (left > 1) 2 else 1)
                if (used + needed > available && index > 0) {
                    holder.addView(monthEventRow(holder, null, getString(R.string.dpad_more_events, left), textColor, textSize))
                    return@post
                }
                holder.addView(row)
                used += row.measuredHeight
            }
        }
    }

    private fun monthEventRow(parent: ViewGroup, color: Int?, text: String, textColor: Int, textSize: Float): View {
        val row = LayoutInflater.from(this).inflate(R.layout.item_dpad_month_event, parent, false)
        row.findViewById<ImageView>(R.id.dpad_month_event_color).apply {
            if (color == null) visibility = View.INVISIBLE else applyColorFilter(color)
        }
        row.findViewById<TextView>(R.id.dpad_month_event_text).apply {
            this.text = text
            setTextColor(if (color == null) textColor.adjustAlpha(0.6f) else textColor)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, textSize)
        }
        return row
    }

    // ---- list ----

    /** The first event, or "+" in the top bar when there's none (not in the search, its field keeps the focus). */
    private fun focusFirstRow() {
        if (rows.isNotEmpty()) {
            focusRowAt(0)
        } else if (screen != Screen.SEARCH && screen != Screen.MONTH) {
            moveFocusOutOfList { binding.dpadNewEvent.requestFocus() }
        }
    }

    private fun setupList() {
        eventsAdapter = DpadEventsAdapter(onClick = { openEvent(it) }, onLongClick = { row -> onOkReleased { showEventActions(row) } })
        binding.dpadEventsList.apply {
            adapter = eventsAdapter
            itemAnimator = null
            // the day screen has its day in the top bar already
            addItemDecoration(SectionHeaders { _, position ->
                if (screen == Screen.DAY) null else rows.getOrNull(position)?.let { dayLabel(it.dayCode) }
            })
        }
        keepFocusInList()
    }

    private fun setupMonth() = binding.dpadMonth.apply {
        onSelectedDayChanged = { day, monthChanged ->
            if (screen == Screen.MONTH) {
                if (monthChanged) {
                    updateTopBar()
                    refreshEvents()
                } else {
                    showMonthDay(day)
                }
            }
        }
        onDayOpened = { showDay(it, Screen.MONTH) }
    }

    /** "+" in the top bar: on the day shown, else today (at the next full hour, see the settings). */
    private fun newEvent() {
        val day = when (screen) {
            Screen.DAY -> shownDay
            Screen.MONTH -> binding.dpadMonth.selectedDay
            else -> today()
        }
        hideKeyboard()
        launchNewEventIntent(Formatter.getDayCodeFromDateTime(day))
    }

    private fun openEvent(row: DpadEventRow) {
        hideKeyboard()
        Intent(this, DpadEventActivity::class.java).apply {
            putExtra(EVENT_ID, row.event.id)
            putExtra(EVENT_OCCURRENCE_TS, row.event.startTS)
            startActivity(this)
        }
    }

    private fun editEvent(row: DpadEventRow, duplicate: Boolean = false) {
        hideKeyboard()
        Intent(this, EventActivity::class.java).apply {
            putExtra(EVENT_ID, row.event.id)
            putExtra(EVENT_OCCURRENCE_TS, row.event.startTS)
            putExtra(IS_DUPLICATE_INTENT, duplicate)
            startActivity(this)
        }
    }

    /** Held OK on an event: edit, duplicate, share, delete. */
    private fun showEventActions(row: DpadEventRow) {
        val anchor = currentFocus ?: binding.dpadEventsList
        dpadPopupMenu(anchor).apply {
            menu.add(0, ACTION_EDIT, 0, org.fossify.commons.R.string.edit)
            menu.add(0, ACTION_DUPLICATE, 1, R.string.duplicate_event)
            menu.add(0, ACTION_SHARE, 2, org.fossify.commons.R.string.share)
            menu.add(0, ACTION_DELETE, 3, org.fossify.commons.R.string.delete)
            setOnMenuItemClickListener {
                when (it.itemId) {
                    ACTION_EDIT -> editEvent(row)
                    ACTION_DUPLICATE -> editEvent(row, duplicate = true)
                    ACTION_SHARE -> shareEvents(listOf(row.event.id!!))
                    ACTION_DELETE -> deleteEvent(row)
                }
                true
            }
            show()
        }
    }

    private fun deleteEvent(row: DpadEventRow) {
        val event = row.event
        val id = event.id ?: return
        DeleteEventDialog(this, listOf(id), event.repeatInterval > 0) { action ->
            ensureBackgroundThread {
                if (event.repeatInterval > 0) {
                    handleEventDeleting(listOf(id), listOf(event.startTS), action)
                } else {
                    eventsHelper.deleteEvents(mutableListOf(id), true)
                }
                runOnUiThread { refreshEvents() }
            }
        }
    }

    // ---- menu ----

    /** The Menu key and ⋮: new event, month or list, dates, calendars, contact birthdays, settings, about. */
    private fun showMenu() {
        val anchor = when {
            binding.dpadMore.isShown -> binding.dpadMore
            binding.dpadSearchClose.isShown -> binding.dpadSearchClose
            else -> binding.dpadTitle
        }
        dpadPopupMenu(anchor).apply {
            var order = 0
            fun add(id: Int, title: Int) = menu.add(0, id, order++, title)
            add(MENU_NEW_EVENT, R.string.new_event)
            add(MENU_TOGGLE_VIEW, if (screen == Screen.MONTH) R.string.dpad_show_list else R.string.dpad_show_month)
            add(MENU_GO_TO_DATE, R.string.go_to_date)
            add(MENU_GO_TO_TODAY, R.string.go_to_today)
            add(MENU_SEARCH, org.fossify.commons.R.string.search)
            add(MENU_FILTER, R.string.dpad_shown_calendars)
            if (config.caldavSync) {
                add(MENU_REFRESH_CALDAV, R.string.dpad_sync_calendars)
            }
            add(MENU_HOLIDAYS, R.string.dpad_holidays)
            add(MENU_BIRTHDAYS, R.string.add_birthdays)
            add(MENU_ANNIVERSARIES, R.string.add_anniversaries)
            add(MENU_SETTINGS, org.fossify.commons.R.string.settings)
            add(MENU_ABOUT, org.fossify.commons.R.string.about)
            setOnMenuItemClickListener {
                when (it.itemId) {
                    MENU_NEW_EVENT -> newEvent()
                    MENU_TOGGLE_VIEW -> binding.dpadViewToggle.performClick()
                    MENU_GO_TO_DATE -> showGoToDateDialog()
                    MENU_GO_TO_TODAY -> goToToday()
                    MENU_SEARCH -> openSearch()
                    MENU_FILTER -> showFilterDialog()
                    MENU_REFRESH_CALDAV -> refreshCalDAVCalendars(true)
                    MENU_HOLIDAYS -> manageHolidays()
                    MENU_BIRTHDAYS -> tryAddBirthdays()
                    MENU_ANNIVERSARIES -> tryAddAnniversaries()
                    MENU_SETTINGS -> launchSettings()
                    MENU_ABOUT -> startActivity(Intent(this@MainActivity, DpadAboutActivity::class.java))
                }
                true
            }
            show()
        }
    }

    // ---- search ----

    private fun openSearch() {
        if (screen != Screen.SEARCH) {
            screenBefore = if (screen == Screen.MONTH) Screen.UPCOMING else screen
        }
        screen = Screen.SEARCH
        latestSearchQuery = ""
        binding.dpadSearchInput.setText("")
        showListScreen()
        releaseListFocus()
        binding.dpadSearchInput.requestFocus()
        showKeyboard(binding.dpadSearchInput)
    }

    private fun closeSearch() {
        hideKeyboard()
        binding.dpadSearchInput.setText("")
        latestSearchQuery = ""
        if (screenBefore == Screen.DAY) showDay(shownDay, Screen.UPCOMING) else showUpcoming(focusFirst = true)
    }

    /** Titles, places and descriptions; first two years around today, then all if there are only a few. */
    private fun searchQueryChanged(text: String) {
        latestSearchQuery = text
        val generation = ++loadGeneration
        if (text.length < MIN_SEARCH_LENGTH) {
            showRows(generation, emptyList())
            return
        }

        val now = DateTime()
        eventsHelper.getEvents(now.minusYears(2).seconds(), now.plusYears(2).seconds(), searchQuery = text) { events ->
            if (events.size >= MIN_SEARCH_RESULTS) {
                showRows(generation, dpadEventRows(events))
            } else {
                eventsHelper.getEvents(0L, now.plusYears(SEARCH_YEARS_AHEAD).seconds(), searchQuery = text) { all ->
                    showRows(generation, dpadEventRows(all))
                }
            }
        }
    }

    // ---- focus ----

    /** The row the focus is put back on when a refresh throws it to the top bar. */
    private var lastListPosition = -1
    private var allowLeavingList = false

    private fun keepFocusInList() {
        binding.root.viewTreeObserver.addOnGlobalFocusChangeListener { _, newFocus ->
            val list = binding.dpadEventsList
            val item = newFocus?.let { list.findContainingItemView(it) }
            when {
                item != null -> lastListPosition = list.getChildAdapterPosition(item)
                allowLeavingList || screen == Screen.MONTH || newFocus == null || newFocus == binding.dpadSearchInput ->
                    lastListPosition = -1

                lastListPosition >= 0 && newFocus in toolbarButtons -> {
                    val position = lastListPosition
                    val row = list.findViewHolderForAdapterPosition(position)?.itemView
                    if (row != null) row.requestFocus() else list.post { list.focusItem(position) }
                }
            }
        }
    }

    private fun moveFocusOutOfList(action: () -> Unit) {
        allowLeavingList = true
        try {
            action()
        } finally {
            allowLeavingList = false
        }
    }

    /** Focuses the row at [position], scrolled to the top of the list unless it's fully on screen already. */
    private fun focusRowAt(position: Int) {
        val list = binding.dpadEventsList
        val holder = list.findViewHolderForAdapterPosition(position)?.itemView
        val fullyShown = holder != null && holder.top >= 0 && holder.bottom <= list.height
        if (holder != null && (fullyShown || position <= 1)) {
            holder.requestFocus()
            if (position <= 1) {
                list.scrollToPosition(0)
            }
            return
        }

        // a jump recycles the focused row, the list itself holds the focus meanwhile
        val wasFocusable = list.isFocusable
        list.isFocusable = true
        list.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        list.requestFocus()
        list.doOnNextLayout {
            list.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            list.findViewHolderForAdapterPosition(position)?.itemView?.requestFocus()
            list.isFocusable = wasFocusable
        }
        // the first event with its day's label above it still in view
        val scrollTo = if (position <= 1) 0 else position
        (list.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(scrollTo, 0) ?: list.scrollToPosition(scrollTo)
    }

    /**
     * ↑ / ↓ in the list: the list scrolls right away and only then the row gets the focus (Android's own way animates
     * and a held arrow made the focus jump around). Past the last upcoming event the next months are loaded.
     */
    private fun stepInList(direction: Int): Boolean {
        val list = binding.dpadEventsList
        val adapter = list.adapter ?: return false
        val target = list.focusedAdapterPosition() + direction
        if (target < 0) {
            list.scrollToPosition(0)
            moveFocusOutOfList {
                if (screen == Screen.SEARCH) binding.dpadSearchInput.requestFocus() else binding.dpadNewEvent.requestFocus()
            }
            return true
        }

        if (target >= adapter.itemCount) {
            if (screen == Screen.UPCOMING && upcomingMonths < MAX_UPCOMING_MONTHS) {
                upcomingMonths += UPCOMING_MONTHS
                refreshEvents()
            }
            return true
        }

        var row = list.findViewHolderForAdapterPosition(target)?.itemView
        if (row == null) {
            val focusedRow = currentFocus?.let { list.findContainingItemView(it) }
            list.scrollBy(0, direction * (focusedRow?.height ?: (list.height / 4)))
            row = list.findViewHolderForAdapterPosition(target)?.itemView
        }

        if (row == null) {
            (list.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(target, 0)
            list.post { list.findViewHolderForAdapterPosition(target)?.itemView?.requestFocus() }
            return true
        }

        // fully into view before the focus moves (the day's label above a row too), so nothing animates afterwards
        val top = list.paddingTop + if (target == 0) 0 else row.top - list.layoutManager!!.getDecoratedTop(row)
        val bottom = list.height - list.paddingBottom
        when {
            row.bottom > bottom -> list.scrollBy(0, row.bottom - bottom)
            list.layoutManager!!.getDecoratedTop(row) < list.paddingTop -> list.scrollBy(0, list.layoutManager!!.getDecoratedTop(row) - list.paddingTop)
            row.top < top -> list.scrollBy(0, row.top - top)
        }
        row.requestFocus()
        return true
    }

    // ---- keys ----

    /** Held OK on an event: its actions are shown when OK is released, see dispatchKeyEvent. */
    private var onOkReleaseAction: (() -> Unit)? = null

    private fun onOkReleased(action: () -> Unit) {
        onOkReleaseAction = action
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val focused = currentFocus
        val inEditText = focused is EditText
        val isOk = event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER
        val isUp = event.action == KeyEvent.ACTION_UP && !event.isCanceled
        if (event.action == KeyEvent.ACTION_DOWN) {
            keyPressed = true
        }

        // the popups and dialogs open on key up, otherwise the new window gets the key up and stops reacting to keys
        if (event.keyCode == KeyEvent.KEYCODE_MENU) {
            if (isUp) showMenu()
            return true
        }

        val releaseAction = onOkReleaseAction
        if (isOk && event.action == KeyEvent.ACTION_UP && releaseAction != null) {
            super.dispatchKeyEvent(event)
            onOkReleaseAction = null
            releaseAction()
            return true
        }

        if (!inEditText && (event.keyCode == KeyEvent.KEYCODE_STAR || event.keyCode == KeyEvent.KEYCODE_POUND)) {
            if (isUp) {
                if (event.keyCode == KeyEvent.KEYCODE_STAR) showGoToDateDialog() else goToToday()
            }
            return true
        }

        // ↓ in the search field goes to the results
        if (focused == binding.dpadSearchInput && event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN && event.action == KeyEvent.ACTION_DOWN) {
            if (rows.isNotEmpty()) {
                focusRowAt(0)
            }
            return true
        }

        val list = binding.dpadEventsList
        if (event.action == KeyEvent.ACTION_DOWN && focused != null && list.findContainingItemView(focused) != null &&
            (event.keyCode == KeyEvent.KEYCODE_DPAD_UP || event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN)
        ) {
            return stepInList(if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP) -1 else 1)
        }

        // ↓ from the top bar back to the list or the month
        if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN && focused in toolbarButtons) {
            if (screen == Screen.MONTH) binding.dpadMonth.requestFocus() else focusRowAt(lastListPosition.coerceAtLeast(0))
            return true
        }

        return super.dispatchKeyEvent(event)
    }

    // ---- intents ----

    private fun checkIsOpenIntent(): Boolean {
        // the launcher's "New event" shortcut
        if (intent.action == SHORTCUT_NEW_EVENT) {
            intent.action = null
            launchNewEventIntent(Formatter.getTodayCode())
        }

        val dayCodeToOpen = intent.getStringExtra(DAY_CODE) ?: ""
        intent.removeExtra(DAY_CODE)
        if (dayCodeToOpen.isNotEmpty()) {
            showDay(Formatter.getLocalDateTimeFromCode(dayCodeToOpen), Screen.UPCOMING)
            return true
        }

        val eventIdToOpen = intent.getLongExtra(EVENT_ID, 0L)
        val eventOccurrenceToOpen = intent.getLongExtra(EVENT_OCCURRENCE_TS, 0L)
        intent.removeExtra(EVENT_ID)
        intent.removeExtra(EVENT_OCCURRENCE_TS)
        if (eventIdToOpen != 0L && eventOccurrenceToOpen != 0L) {
            hideKeyboard()
            Intent(this, DpadEventActivity::class.java).apply {
                putExtra(EVENT_ID, eventIdToOpen)
                putExtra(EVENT_OCCURRENCE_TS, eventOccurrenceToOpen)
                startActivity(this)
            }
        }
        return false
    }

    private fun openDayAt(timestamp: Long) {
        showDay(Formatter.getDateTimeFromTS(timestamp / 1000L), Screen.UPCOMING)
    }

    /**
     * The launcher opens this screen directly (no splash screen with the app's icon): what Commons' splash screen did,
     * the light or dark colors of the "Auto light / dark" theme, is done here.
     */
    private fun useAutoThemeColors() {
        if (isAutoTheme()) {
            val dark = isSystemInDarkMode()
            baseConfig.textColor = getColor(if (dark) org.fossify.commons.R.color.theme_dark_text_color else org.fossify.commons.R.color.theme_light_text_color)
            baseConfig.backgroundColor = getColor(
                if (dark) org.fossify.commons.R.color.theme_dark_background_color else org.fossify.commons.R.color.theme_light_background_color
            )
        }
    }

    private fun today() = DateTime().withTimeAtStartOfDay()

    private fun isSameDay(a: DateTime, b: DateTime) = Formatter.getDayCodeFromDateTime(a) == Formatter.getDayCodeFromDateTime(b)

    // ---- Fossify: calendars, CalDAV, holidays, contact birthdays ----

    private fun checkCalDAVUpdateListener() {
        if (isNougatPlus()) {
            val updateListener = CalDAVUpdateListener()
            if (config.caldavSync) {
                if (!updateListener.isScheduled(applicationContext)) {
                    updateListener.scheduleJob(applicationContext)
                }
            } else {
                updateListener.cancelJob(applicationContext)
            }
        }
    }

    private fun stopCalDAVUpdateListener() {
        if (isNougatPlus()) {
            if (!config.caldavSync) {
                val updateListener = CalDAVUpdateListener()
                updateListener.cancelJob(applicationContext)
            }
        }
    }

    @SuppressLint("NewApi")
    private fun checkShortcuts() {
        val appIconColor = config.appIconColor
        if (isNougatMR1Plus() && config.lastHandledShortcutColor != appIconColor) {
            val newEvent = getNewEventShortcut(appIconColor)
            val shortcuts = arrayListOf(newEvent)

            try {
                shortcutManager.dynamicShortcuts = shortcuts
                config.lastHandledShortcutColor = appIconColor
            } catch (ignored: Exception) {
            }
        }
    }

    @SuppressLint("NewApi")
    private fun getNewEventShortcut(appIconColor: Int): ShortcutInfo {
        val newEvent = getString(R.string.new_event)
        val newEventDrawable = resources.getDrawable(R.drawable.shortcut_event, theme)
        (newEventDrawable as LayerDrawable).findDrawableByLayerId(R.id.shortcut_event_background)
            .applyColorFilter(appIconColor)
        val newEventBitmap = newEventDrawable.convertToBitmap()

        val newEventIntent = Intent(this, MainActivity::class.java)
        newEventIntent.action = SHORTCUT_NEW_EVENT
        return ShortcutInfo.Builder(this, "new_event")
            .setShortLabel(newEvent)
            .setLongLabel(newEvent)
            .setIcon(Icon.createWithBitmap(newEventBitmap))
            .setIntent(newEventIntent)
            .build()
    }

    private fun checkIsViewIntent() {
        if (intent?.action == Intent.ACTION_VIEW && intent.data != null) {
            val uri = intent.data
            if (
                uri?.authority?.equals("com.android.calendar") == true
                || uri?.authority?.substringAfter("@") == "com.android.calendar"
            ) {
                if (uri.path!!.startsWith("/events")) {
                    ensureBackgroundThread {
                        // intents like content://com.android.calendar/events/1756
                        val eventId = uri.lastPathSegment
                        val id = eventsDB.getEventIdWithLastImportId("%-$eventId")
                        if (id != null) {
                            hideKeyboard()
                            Intent(this, EventActivity::class.java).apply {
                                putExtra(EVENT_ID, id)
                                startActivity(this)
                            }
                        } else {
                            toast(R.string.caldav_event_not_found, Toast.LENGTH_LONG)
                        }
                    }
                } else if (
                    uri.path!!.startsWith("/time")
                    || intent?.extras?.getBoolean("DETAIL_VIEW", false) == true
                ) {
                    // clicking date on a third party widget: content://com.android.calendar/time/1507309245683
                    // or content://0@com.android.calendar/time/1584958526435
                    val timestamp = uri.pathSegments.last()
                    if (timestamp.areDigitsOnly()) {
                        openDayAt(timestamp.toLong())
                        return
                    }
                }
            } else {
                tryImportEventsFromFile(uri!!) {
                    if (it) {
                        runOnUiThread {
                            refreshEvents()
                        }
                    }
                }
            }
        }
    }

    private fun showFilterDialog() {
        SelectCalendarsDialog(activity = this, selectedCalendars = config.displayCalendars) {
            if (config.displayCalendars != it) {
                config.displayCalendars = it

                refreshEvents()
            }
        }
    }

    private fun updateCalDAVEvents() {
        ensureBackgroundThread {
            calDAVHelper.refreshCalendars(showToasts = false, scheduleNextSync = true) {
                refreshEvents()
            }
        }
    }

    private fun refreshCalDAVCalendars(showRefreshToast: Boolean) {
        showCalDAVRefreshToast = showRefreshToast
        if (showRefreshToast) {
            toast(R.string.refreshing)
        }
        updateCalDAVEvents()
        syncCalDAVCalendars {
            calDAVHelper.refreshCalendars(showToasts = true, scheduleNextSync = true) {
                calDAVChanged()
            }
        }
    }

    private fun calDAVChanged() {
        refreshEvents()
        if (showCalDAVRefreshToast) {
            toast(R.string.refreshing_complete)
        }
    }

    private fun manageHolidays() {
        if (updatingHolidays) {
            toast(org.fossify.commons.R.string.importing)
            return
        }
        if (config.showHolidayManagementNotice) {
            ConfirmationDialog(
                activity = this,
                messageId = R.string.holiday_management_notice,
                positive = org.fossify.commons.R.string.ok,
                negative = 0,
                dialogTitle = getString(R.string.manage_holidays)
            ) {
                config.showHolidayManagementNotice = false
                manageHolidays()
            }
            return
        }
        ensureBackgroundThread {
            val countries = HolidayHelper(this).load().countries
            runOnUiThread {
                if (!isDestroyed && !isFinishing) {
                    ManageHolidaysDialog(this, countries) { paths, reminders -> refreshHolidays(paths, reminders) }
                }
            }
        }
    }

    private fun refreshHolidays(paths: Set<String>? = null, reminders: ArrayList<Int> = config.holidayReminders) {
        updatingHolidays = true
        ensureBackgroundThread {
            val helper = HolidayHelper(this)
            val result = if (paths == null) helper.refreshIfNeeded() else helper.updateSelection(paths, reminders)
            runOnUiThread {
                updatingHolidays = false
                if (isDestroyed || isFinishing) return@runOnUiThread
                if (paths != null) {
                    toast(
                        if (result == ImportResult.IMPORT_FAIL) R.string.importing_holidays_failed
                        else R.string.holidays_updated
                    )
                }
                if (result == ImportResult.IMPORT_OK) {
                    refreshEvents()
                }
            }
        }
    }

    private fun tryAddBirthdays() {
        handlePermission(PERMISSION_READ_CONTACTS) {
            if (it) {
                SetRemindersDialog(this, BIRTHDAY_EVENT) {
                    val reminders = it
                    val privateCursor = getMyContactsCursor(false, false)

                    ensureBackgroundThread {
                        val privateContacts =
                            MyContactsContentProvider.getSimpleContacts(this, privateCursor)
                        addPrivateEvents(
                            birthdays = true,
                            contacts = privateContacts,
                            reminders = reminders
                        ) { eventsFound, eventsAdded ->
                            addContactEvents(
                                birthdays = true,
                                reminders = reminders,
                                initEventsFound = eventsFound,
                                initEventsAdded = eventsAdded
                            ) {
                                when {
                                    it > 0 -> {
                                        toast(R.string.birthdays_added)
                                        refreshEvents()
                                    }

                                    it == -1 -> toast(R.string.no_new_birthdays)
                                    else -> toast(R.string.no_birthdays)
                                }
                            }
                        }
                    }
                }
            } else {
                toast(org.fossify.commons.R.string.no_contacts_permission)
            }
        }
    }

    private fun tryAddAnniversaries() {
        handlePermission(PERMISSION_READ_CONTACTS) {
            if (it) {
                SetRemindersDialog(this, ANNIVERSARY_EVENT) {
                    val reminders = it
                    val privateCursor = getMyContactsCursor(false, false)

                    ensureBackgroundThread {
                        val privateContacts =
                            MyContactsContentProvider.getSimpleContacts(this, privateCursor)
                        addPrivateEvents(
                            birthdays = false,
                            contacts = privateContacts,
                            reminders = reminders
                        ) { eventsFound, eventsAdded ->
                            addContactEvents(
                                birthdays = false,
                                reminders = reminders,
                                initEventsFound = eventsFound,
                                initEventsAdded = eventsAdded
                            ) {
                                when {
                                    it > 0 -> {
                                        toast(R.string.anniversaries_added)
                                        refreshEvents()
                                    }

                                    it == -1 -> toast(R.string.no_new_anniversaries)
                                    else -> toast(R.string.no_anniversaries)
                                }
                            }
                        }
                    }
                }
            } else {
                toast(org.fossify.commons.R.string.no_contacts_permission)
            }
        }
    }

    private fun addBirthdaysAnniversariesAtStart() {
        if (
            (!config.addBirthdaysAutomatically && !config.addAnniversariesAutomatically)
            || !hasPermission(PERMISSION_READ_CONTACTS)
        ) {
            return
        }

        val privateCursor = getMyContactsCursor(false, false)

        ensureBackgroundThread {
            val privateContacts = MyContactsContentProvider.getSimpleContacts(this, privateCursor)
            if (config.addBirthdaysAutomatically) {
                addPrivateEvents(
                    birthdays = true,
                    contacts = privateContacts,
                    reminders = config.birthdayReminders
                ) { eventsFound, eventsAdded ->
                    addContactEvents(
                        birthdays = true,
                        reminders = config.birthdayReminders,
                        initEventsFound = eventsFound,
                        initEventsAdded = eventsAdded
                    ) {
                        if (it > 0) {
                            toast(R.string.birthdays_added)
                            refreshEvents()
                        }
                    }
                }
            }

            if (config.addAnniversariesAutomatically) {
                addPrivateEvents(
                    birthdays = false,
                    contacts = privateContacts,
                    reminders = config.anniversaryReminders
                ) { eventsFound, eventsAdded ->
                    addContactEvents(
                        birthdays = false,
                        reminders = config.anniversaryReminders,
                        initEventsFound = eventsFound,
                        initEventsAdded = eventsAdded
                    ) {
                        if (it > 0) {
                            toast(R.string.anniversaries_added)
                            refreshEvents()
                        }
                    }
                }
            }
        }
    }

    private fun addContactEvents(
        birthdays: Boolean,
        reminders: ArrayList<Int>,
        initEventsFound: Int,
        initEventsAdded: Int,
        callback: (Int) -> Unit
    ) {
        var eventsFound = initEventsFound
        var eventsAdded = initEventsAdded
        val uri = Data.CONTENT_URI
        val projection = arrayOf(
            Contacts.DISPLAY_NAME,
            CommonDataKinds.Event.CONTACT_ID,
            CommonDataKinds.Event.CONTACT_LAST_UPDATED_TIMESTAMP,
            CommonDataKinds.Event.START_DATE
        )

        val selection = "${Data.MIMETYPE} = ? AND ${CommonDataKinds.Event.TYPE} = ?"
        val type =
            if (birthdays) CommonDataKinds.Event.TYPE_BIRTHDAY else CommonDataKinds.Event.TYPE_ANNIVERSARY
        val selectionArgs = arrayOf(CommonDataKinds.Event.CONTENT_ITEM_TYPE, type.toString())

        val dateFormats = getDateFormats()
        val yearDateFormats = getDateFormatsWithYear()
        val existingEvents = if (birthdays) eventsDB.getBirthdays() else eventsDB.getAnniversaries()
        val importIDs = HashMap<String, Long>()
        existingEvents.forEach {
            importIDs[it.importId] = it.startTS
        }

        val calendarId =
            if (birthdays) eventsHelper.getLocalBirthdaysCalendarId() else eventsHelper.getAnniversariesCalendarId()
        val source = if (birthdays) SOURCE_CONTACT_BIRTHDAY else SOURCE_CONTACT_ANNIVERSARY

        queryCursor(
            uri = uri,
            projection = projection,
            selection = selection,
            selectionArgs = selectionArgs,
            showErrors = true
        ) { cursor ->
            val contactId = cursor.getIntValue(CommonDataKinds.Event.CONTACT_ID).toString()
            val name = cursor.getStringValue(Contacts.DISPLAY_NAME)
            val startDate = cursor.getStringValue(CommonDataKinds.Event.START_DATE)

            for (format in dateFormats) {
                try {
                    val formatter = SimpleDateFormat(format, Locale.getDefault())
                    val date = formatter.parse(startDate)
                    val flags = if (format in yearDateFormats) {
                        FLAG_ALL_DAY
                    } else {
                        FLAG_ALL_DAY or FLAG_MISSING_YEAR
                    }

                    val timestamp = date.time / 1000L
                    val lastUpdated =
                        cursor.getLongValue(CommonDataKinds.Event.CONTACT_LAST_UPDATED_TIMESTAMP)
                    val event = Event(
                        id = null,
                        startTS = timestamp,
                        endTS = timestamp,
                        title = name,
                        reminder1Minutes = reminders[0],
                        reminder2Minutes = reminders[1],
                        reminder3Minutes = reminders[2],
                        importId = contactId,
                        timeZone = DateTimeZone.getDefault().id,
                        flags = flags,
                        repeatInterval = YEAR,
                        repeatRule = REPEAT_SAME_DAY,
                        calendarId = calendarId,
                        source = source,
                        lastUpdated = lastUpdated
                    )

                    val importIDsToDelete = ArrayList<String>()
                    for ((key, value) in importIDs) {
                        if (key == contactId && value != timestamp) {
                            val deleted = eventsDB.deleteBirthdayAnniversary(source, key)
                            if (deleted == 1) {
                                importIDsToDelete.add(key)
                            }
                        }
                    }

                    importIDsToDelete.forEach {
                        importIDs.remove(it)
                    }

                    eventsFound++
                    if (!importIDs.containsKey(contactId)) {
                        // avoid adding duplicate birthdays/anniversaries
                        if (existingEvents.none { it.title == event.title && it.startTS == event.startTS }) {
                            eventsHelper.insertEvent(event, false, false) {
                                eventsAdded++
                            }
                        }
                    }
                    break
                } catch (e: Exception) {
                }
            }
        }

        runOnUiThread {
            callback(if (eventsAdded == 0 && eventsFound > 0) -1 else eventsAdded)
        }
    }

    private fun addPrivateEvents(
        birthdays: Boolean,
        contacts: ArrayList<SimpleContact>,
        reminders: ArrayList<Int>,
        callback: (eventsFound: Int, eventsAdded: Int) -> Unit
    ) {
        var eventsAdded = 0
        var eventsFound = 0
        if (contacts.isEmpty()) {
            callback(0, 0)
            return
        }

        try {
            val calendarId =
                if (birthdays) eventsHelper.getLocalBirthdaysCalendarId() else eventsHelper.getAnniversariesCalendarId()
            val source = if (birthdays) SOURCE_CONTACT_BIRTHDAY else SOURCE_CONTACT_ANNIVERSARY

            val existingEvents =
                if (birthdays) eventsDB.getBirthdays() else eventsDB.getAnniversaries()
            val importIDs = HashMap<String, Long>()
            existingEvents.forEach {
                importIDs[it.importId] = it.startTS
            }

            contacts.forEach { contact ->
                val events = if (birthdays) contact.birthdays else contact.anniversaries
                events.forEach { birthdayAnniversary ->
                    var missingYear = false
                    // private contacts are created in Simple Contacts Pro, so we can guarantee that they exist only in these 2 formats
                    val format = if (birthdayAnniversary.startsWith("--")) {
                        missingYear = true
                        "--MM-dd"
                    } else {
                        "yyyy-MM-dd"
                    }

                    val flags = if (missingYear) {
                        FLAG_ALL_DAY or FLAG_MISSING_YEAR
                    } else {
                        FLAG_ALL_DAY
                    }

                    val formatter = SimpleDateFormat(format, Locale.getDefault())
                    val date = formatter.parse(birthdayAnniversary)

                    val timestamp = date.time / 1000L
                    val lastUpdated = System.currentTimeMillis()
                    val event = Event(
                        id = null,
                        startTS = timestamp,
                        endTS = timestamp,
                        title = contact.name,
                        reminder1Minutes = reminders[0],
                        reminder2Minutes = reminders[1],
                        reminder3Minutes = reminders[2],
                        importId = contact.contactId.toString(),
                        timeZone = DateTimeZone.getDefault().id,
                        flags = flags,
                        repeatInterval = YEAR,
                        repeatRule = REPEAT_SAME_DAY,
                        calendarId = calendarId,
                        source = source,
                        lastUpdated = lastUpdated
                    )

                    val importIDsToDelete = ArrayList<String>()
                    for ((key, value) in importIDs) {
                        if (key == contact.contactId.toString() && value != timestamp) {
                            val deleted = eventsDB.deleteBirthdayAnniversary(source, key)
                            if (deleted == 1) {
                                importIDsToDelete.add(key)
                            }
                        }
                    }

                    importIDsToDelete.forEach {
                        importIDs.remove(it)
                    }

                    eventsFound++
                    if (!importIDs.containsKey(contact.contactId.toString())) {
                        eventsHelper.insertEvent(event, false, false) {
                            eventsAdded++
                        }
                    }
                }
            }
        } catch (e: Exception) {
            showErrorToast(e)
        }

        callback(eventsFound, eventsAdded)
    }

    private fun launchSettings() {
        hideKeyboard()
        startActivity(Intent(applicationContext, SettingsActivity::class.java))
    }

    companion object {
        private const val UPCOMING_MONTHS = 6
        private const val MAX_UPCOMING_MONTHS = 10 * 12
        private const val MAX_EVENT_DAYS = 62
        private const val MIN_SEARCH_LENGTH = 2
        private const val MIN_SEARCH_RESULTS = 20
        private const val SEARCH_YEARS_AHEAD = 10

        private const val ACTION_EDIT = 1
        private const val ACTION_DUPLICATE = 2
        private const val ACTION_SHARE = 3
        private const val ACTION_DELETE = 4

        private const val MENU_NEW_EVENT = 10
        private const val MENU_TOGGLE_VIEW = 11
        private const val MENU_GO_TO_DATE = 12
        private const val MENU_GO_TO_TODAY = 13
        private const val MENU_SEARCH = 14
        private const val MENU_FILTER = 15
        private const val MENU_REFRESH_CALDAV = 16
        private const val MENU_HOLIDAYS = 17
        private const val MENU_BIRTHDAYS = 18
        private const val MENU_ANNIVERSARIES = 19
        private const val MENU_SETTINGS = 20
        private const val MENU_ABOUT = 21
    }
}
