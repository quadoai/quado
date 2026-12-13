# Quado

A private-by-design Eisenhower matrix, calendar, notes and assistant app for Android and
the desktop. Everything you write stays on your own device: no accounts, no servers of ours,
no analytics, no advertising. Neither Quado nor its developer receives your data.

Source-available for reading only — Quado is **not** open source. See [LICENSE](LICENSE).

Black and slate grey (or light, if you prefer), functionality first. No accounts, no ads, no tracking, no network permission. All data stays on your device. It's simple I know. That's the whole point lol.

## Features

**First launch** — an animated welcome (the bubbly quadrant logo pops in, then "Welcome to Quado" and its four words), then slides for your name, appearance + accent, and **UI size** (1×–3×; scales everything while keeping the status bar and edges clear). All changeable later in Settings → Profile. No pronouns, no account.

**Backup** — Settings → Backup saves everything (tasks, events, notes, calendars, preferences) to one JSON file and restores from it.

**Matrix**
- All four quadrants visible at once, each filling a quarter of the screen
- *Quick add*: type into a box and press Enter — no button needed
- The **+** in the middle of the grid opens a full task: description, quadrant, colour, due date **and time**, **duration**, **reminder**, and an **"Add to calendar"** tick that keeps a linked event in step
- Swipe a task **right** (or tap) to edit, swipe **left** to delete (asks first, with a "don't ask again" option)
- Each quadrant scrolls independently when it has more tasks than fit
- **Focus timer** (Pomodoro-style) from the header or any task — notifies you when the session ends and counts toward your stats

**Calendar** — four views, switchable any time from the view menu
- *Agenda* — the day-grouped scrolling list with the live "Now" marker (Proton-style cards)
- *Stacked* — iOS-style month grid with event bars in each day; tap a day to open it
- *Compact* — iOS-style month grid with dots and the chosen day's list underneath
- *Detailed* — Proton-style week on a time grid; tap an empty hour to add there
- Browse **50 years back and forward**; "Select a date" leaps anywhere
- **Your own calendars** (School, Work, Gym…) each with a colour; events inherit it, and a calendar can be hidden with one switch
- Events have duration, location, notes, colour, **reminders** and **repeat** (daily, weekdays, weekly, monthly, yearly)
- **"Add to the matrix"** on an event creates a linked task in the quadrant you pick
- **Holiday calendars** generated on-device (US, UK, Canada, Australia, Germany, France, Christian calendar, common observances) — switch on in Settings → Calendars; nothing is downloaded
- Import and export `.ics` files (repeats, notes and all-day events round-trip) — works with Proton Calendar, Google Calendar, Apple Calendar or anything else that speaks `.ics`

**Quado** — the assistant (fifth tab, and a widget)
- **Gemini Nano** on phones that have Google's AICore (Pixel 8+, some Galaxy): a real on-device model, free, private, downloaded once by AICore — Quado itself still has no network permission. Settings → Quado shows availability and a Download button.
- Everywhere else (and whenever Nano stumbles) the **built-in planner** answers; every result says which brain produced it.
- Describe what you need in plain words — "Dentist tomorrow at 3pm for an hour, remind me 15 min before", "Pay rent on the 1st every month", "Ask Sam to send the report asap" — and pick from the options it lays out (event, or task in a suggested quadrant, with a one-line reason)
- Understands dates, times, durations, reminders, repeats, places, calendar names and urgency/importance cues; several requests can be chained with "and then" or new lines

**Notes**
- Tap to open a full-screen editor that saves as you type; press and hold to drag a note into the order you want, or to pin, colour and delete
- Five layouts: **List**, **Compact**, **Detailed**, **Stacked** (grouped by when you edited) and **Boxes** (grid)
- Import and export Markdown; `## Heading` becomes a separate note

**Notifications**
- Reminders for tasks and events fire locally via alarms — "Mark done" straight from the notification
- They survive reboots and re-arm whenever something changes
- Settings → Preferences: master switch and a default reminder offset

**Settings**
- **Profile**: your name, appearance (System / Light / Dark), accent palette, anonymous device ID
- Performance analytics: completion rate, streak, active days, completions per quadrant, focus sessions
- In-app guide, licence and about

**Navigation** — swipe between Matrix, Calendar, Notes and Settings, or tap the bottom bar

**Editors** are compact: title up top, then collapsible sections (Where / When / Remind) that open one at a time. Drag the sheet down to dismiss.

**Widgets** (four, placed separately; they follow your theme and accent)
- *Matrix* — 2×2 quadrants colour-coded by urgency. Tap the ring to complete, the text to edit, × to remove, + on any box to add there — all without opening the app
- *Calendar* — the same four views (Agenda / Stacked / Compact / Detailed), step months or weeks, tap a day, add events from the widget
- *Notes* — latest notes, tap to open, + to jot a new one
- *Assistant* — tap to describe something; the planner opens over the home screen

## Build it yourself

**Option A — Android Studio (recommended)**

1. Install [Android Studio](https://developer.android.com/studio) (free).
2. `File → Open`, select this folder. Let it sync — it downloads the Gradle wrapper and SDK pieces on its own.
3. Plug in your phone with USB debugging on, or start an emulator.
4. Press the green Run button. The app installs directly.

**Option B — command line**

```bash
gradle wrapper --gradle-version 8.7   # first time only
./gradlew assembleDebug
# APK lands in app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease   # optimised R8 build at app/build/outputs/apk/release/
# Signed with keystore.properties (git-ignored) if present, else the debug key.
```

**Option C — let GitHub build it**

Every push runs `.github/workflows/build.yml`, which builds the APK and uploads it as an artifact.
Open the **Actions** tab, click the newest run, and download `quadrant-debug-apk`.
Publishing a GitHub Release also attaches the APK to that release automatically.

## Installing the APK on your phone

1. Download the APK to the phone.
2. Open it. Android will ask permission to install from this source — allow it.
3. Debug APKs are signed with a throwaway debug key. That's fine for personal use; for
   Play Store distribution you need a release key (see below).

## Adding the widgets to your home screen

1. Long-press an empty area of the home screen.
2. Tap **Widgets**.
3. Find **Quado** — there are four entries, *Matrix*, *Calendar*, *Notes* and *Quado*. All are 2×2 except the calendar, which is 4×3.
4. Long-press either and drag it where you want it. Resize by long-pressing and dragging the handles.

## Tech

Kotlin, Jetpack Compose, Material 3, Glance (widgets), DataStore (storage).
`minSdk 26` (Android 8.0), `targetSdk 34`.

## Plans

| Plan | Price | What it adds |
| --- | --- | --- |
| Free | free, for good | the matrix, calendar, to-do list, notes, the assistant and backups — 30 things, then 25 more a week |
| Quado Plus | $4 a month, or $43.20 a year | 3,000 things a month · widgets · Wi-Fi sync · Search · scanning · Quado's memory · purpose themes · encrypted backups |
| Quado Ultra | $9 a month, or $97.20 a year | no limit · all of Quado Plus · app lock · lock-screen widgets · sync through a server |

Paying yearly takes 10% off twelve months. On Google Play the plans are subscriptions paid
inside the app. Elsewhere a plan is a key for a month or a year, bought on the Quado page
and pasted into **Settings → Plan**; the app checks it on the device, with no account and no
connection. One key covers the phone and the desktop app.

The website is in `site/`.

## Licence

Proprietary — © 2026, all rights reserved. See [LICENSE](LICENSE). You may run it on your own
devices; you may not copy, redistribute, reverse-engineer or build derivative works from it.
This repository is private and stays that way.
