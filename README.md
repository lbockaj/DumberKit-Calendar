# DumberKit: Calendar
<img alt="Logo" src="graphics/icon.png" width="120" />

[![Buy Me a Coffee](https://img.shields.io/badge/Buy%20Me%20a%20Coffee-ffdd00?style=for-the-badge&logo=buy-me-a-coffee&logoColor=black)](https://ko-fi.com/lbockaj)

A calendar made for **keypad phones** – the Qin F21, Dumber Mini, Doov R77 Pro and other small Android phones with a
D-pad and a T9 keypad. It shows the phone's own calendars (the ones of your accounts, DAVx5 or a calendar kept on the
phone) and saves new events into them, so other apps see them too. Everything works with the keys: the start screen
lists the upcoming events day by day, + in the top bar adds one, a month moves with the arrows, holding OK shows an event's actions and the Menu key
holds everything else. There are no floating buttons, and the layout fits a 480×640 screen.

It's built on [Fossify Calendar](https://github.com/FossifyOrg/Calendar) and works like the other DumberKit apps
([Contacts](https://github.com/lbockaj/DumberKit-Contacts), [Phone](https://github.com/lbockaj/DumberKit-Phone),
[Messages](https://github.com/lbockaj/DumberKit-Messages)). Touch is switched off inside the app, so nothing gets
pressed by accident in your pocket.

<div align="center">
<img alt="Upcoming events" src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="19%">
<img alt="Month" src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="19%">
<img alt="An event" src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="19%">
<img alt="Editing an event" src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="19%">
<img alt="Picking a time" src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" width="19%">
</div>

## The phone's calendars

The app uses Android's calendar storage, the one shared by all calendar apps:

- At every start it shows **all the phone's calendars**, also ones added later (e.g. after adding an account).
- **New events** go into one of them: the first time into the phone's own calendar, later into the one you used last
  (the calendar row of an event changes it).
- A phone without any calendar gets one called **Phone**, kept on the phone only.
- Syncing with a server is up to the account (Google, or e.g. [DAVx5](https://www.davx5.com/) for CalDAV).

Picking calendars by hand in the settings (*Manage synced calendars*) ends showing all of them.

## Using it with the keys

### Upcoming events

The app opens on the events from today on, split by days (*Today*, *Tomorrow*, then the dates), with the first one
selected. Each event shows a dot in its calendar's color, its title, the time and the place. **+** in the top bar adds
a new event.

| Key | What it does |
| --- | --- |
| **↑ / ↓** | Move through the events; above the first one: the top bar (+ new event, month, search, menu) |
| **OK** | Show the event; on **+**: a new event today |
| **Hold OK** | Edit, duplicate, share, delete |
| **\*** | Go to a date (the upcoming events from that day on) |
| **#** | Back to today |
| **Menu** | New event, month, go to a date, search, shown calendars, holidays, contact birthdays, settings, about |
| **Back** | Jump to the first event; Back again leaves the app |

Search looks through the titles, places and descriptions.

### Month

| Key | What it does |
| --- | --- |
| **← / → / ↑ / ↓** | Move the selected day (also into the next or previous month); its events are shown under the month |
| **OK** | The day's events; **+** in its top bar adds one on that day |
| **\*** / **#** | Go to a date / to today |
| **Back** | Back to the upcoming events |

Today has a ring, days with events up to three dots in their calendars' colors.

### An event

An event opens for reading: when, how often, the reminders, the place, the calendar and the description. **↑ / ↓**
scroll, **OK** edits it, **Menu** shows edit, duplicate, share and delete.

While editing, **↑ / ↓** move through the rows (also out of the text fields), **OK** changes the row and the form ends
with **Cancel** and **Save** (also in the Menu). Dates and times are picked in columns: **↑ / ↓** change the number,
the number keys type it (`0930` sets 09:30), **OK** or **→** moves on and after the last column to *Save*. Guests,
availability and access level, which need typed e-mail addresses, aren't shown.

<div align="center">
<img alt="Event actions" src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" width="19%">
<img alt="A day" src="fastlane/metadata/android/en-US/images/phoneScreenshots/7.png" width="19%">
<img alt="Go to date" src="fastlane/metadata/android/en-US/images/phoneScreenshots/8.png" width="19%">
<img alt="Menu" src="fastlane/metadata/android/en-US/images/phoneScreenshots/9.png" width="19%">
<img alt="About" src="fastlane/metadata/android/en-US/images/phoneScreenshots/10.png" width="19%">
</div>

### Settings

Every option is a row you can reach with the arrows, the lists open as dialogs with the current choice selected.

- **Allow touch input** – off by default.
- The usual Fossify options: calendars and their colors, first day of the week, 24-hour time, weekends, reminder sound,
  vibration and snooze, default start time, duration (1 hour) and reminders, font size, time zones, automatic backups,
  exporting and importing events (.ics).
- **Colors** – *System* (follows Android), light, dark and other themes; the app icon is teal by default and any other
  color can be picked.
- **About** – the version and the keys of every screen.
- **Language** – on Android 13 and newer the app's own language can be picked; it comes in over 50 languages from
  Fossify's translations, the keypad texts are in English and Slovak.

## Install

1. Download `dumberkit-calendar.apk` from the [latest release](../../releases/latest).
2. Open it on the phone and allow installing apps from that source when Android asks.
3. Start **Calendar** with the teal icon and allow access to the calendar.

Requires Android 8.0 or newer.

## Build

```bash
./gradlew assembleFossRelease
```

The release build is signed with the key from `keystore.properties` (see `keystore.properties_sample`), the APK ends
up in `app/build/outputs/apk/foss/release/`.

## License

DumberKit: Calendar is free software under the [GNU General Public License v3.0](LICENSE).

## Credits

The core of the app is [Fossify Calendar](https://github.com/FossifyOrg/Calendar) and its
[Commons](https://github.com/FossifyOrg/Commons) library (GPL-3.0) – the events, repeating rules, reminders, CalDAV
sync, holidays, import and export, themes and translations come from there. DumberKit: Calendar is a modified version,
reworked in 2026 for keypad navigation and small screens. Thanks to the Fossify team and its translators.
