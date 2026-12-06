# Changelog

## [1.0.0] - 2026-12-06
Based on Fossify Calendar 1.12.2.

### Added
- Start screen with the upcoming events split by days (Today, Tomorrow, the dates): a dot in the calendar's color, the
  title, time and place; "+" in the top bar adds an event, the first event selected at start, holding OK shows the event's
  actions (edit, duplicate, share, delete), the next months load at the end of the list
- Month for the keys: the arrows move the selected day (also into other months), today has a ring, days with events
  dots in the calendars' colors, the selected day's events under the month, OK opens the day ("+" adds an event on it);
  the month's top bar only shows its name, the Menu key has the rest
- Events open for reading (when, repetition, reminders, place, calendar, description), OK edits, Menu shows the actions
- Keys everywhere: `*` goes to a date, `#` to today, Menu lists the screen's actions, search through titles, places and
  descriptions
- Dates and times picked in number columns: arrows change, the number keys type, OK moves on to Save
- The phone's calendars by default: all of them are shown at every start (also ones added later) and new events go into
  them; a phone without any gets a calendar of its own, "Phone"
- Settings and dialogs for the keys, *Allow touch input* (off by default), own About page with the keypad shortcuts
- Launcher icon in the DumberKit style (a calendar page), teal by default

### Changed
- Touch is ignored inside the app unless allowed in the settings
- The event form: compact top bar, ↑ / ↓ through all rows (also out of the text fields), OK in the title goes on,
  Cancel / Save rows at the end and in the Menu; no map button, guests, status, availability or access level
- New events last an hour by default (Fossify: 0 minutes)
- No question about the phone's battery settings at the first reminder
- Opens straight on the events: no splash screen with the app icon (also not Android 12+'s), the events load and the
  calendars sync once per start (Fossify did both twice); the first starts after installing are as fast as the later
  ones (baseline profile); the days' labels are kept while scrolling instead of formatted at every frame

### Removed
- Day, week, year and the touch month views, the floating button, swiping, pull to refresh, the quick filter bar
  (with their code, layouts and pictures, the swipe-refresh and print libraries)
- The home screen widgets (not much use on keypad phones) and creating tasks
- Fossify's About, FAQ, donation and contributor screens, "What's new", translations with less than ~10 % of the texts
