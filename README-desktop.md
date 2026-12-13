# Quado on the desktop

    ./gradlew :desktopApp:run                                # run it
    ./gradlew :desktopApp:createDistributable                # an app image under build/compose/binaries
    ./gradlew :desktopApp:packageDistributionForCurrentOS    # .deb / .msi / .dmg

The Windows and macOS packages have to be built on those systems; the task is the same.

## What is here

Everything the phone has, laid out for a window rather than a thumb:

| Phone | Desktop |
|---|---|
| Matrix tab (matrix or list) | **Matrix** — all four quadrants at once, each with its own quick-add line |
| Calendar tab, four views | **Calendar** — agenda, stacked, compact and the week grid, with the day beside it |
| Notes tab, five views | **Notes** — shelves and folders down the side, grid or list, search |
| Quado tab | **Quado** — the same conversation, instant-apply and Undo, history, profile |
| Research | **Search** — one search across notes, tasks and events, with saved searches |
| Settings | **Settings** — the same preferences, plus where the file lives |
| Widgets | **quick add** — `Ctrl+Shift+A`, the "Add to Quado" launcher, or `Quadrant --quick-add` (bind it to a system shortcut). On Windows and macOS there is also a tray icon; Linux has none, because Java's X11 tray draws every icon on an opaque plate. |
| Reminders (AlarmManager) | tray notifications, while Quado is running |
| Biometric lock | a password lock (nothing on a desktop to ask for a fingerprint) |
| Document scanner | Add → Image / PDF; there is no camera to scan with |
| Drawing in notes | the same pad, with a mouse or a trackpad |

Keyboard: `Ctrl+1..4` the first four sections, `Ctrl+F` search, `Ctrl+,` settings,
`Ctrl+N` a new thing in whatever section is in front, `Ctrl+Shift+A` quick add, `Esc` closes
what is open.

## Your data

One JSON file, written whole on every change, with attachments beside it:

| system  | file |
|---------|------|
| Linux   | `~/.local/share/Quadrant/quadrant.json` |
| Windows | `%APPDATA%\Quado\quadrant.json` |
| macOS   | `~/Library/Application Support/Quadrant/quadrant.json` |

Backups are the same zip the phone writes (`backup.json` plus the attachments, optionally
sealed with a password), so a backup from either one opens on the other.

## Quado's model

The desktop does not carry a model of its own. It looks for one already running on the
machine — the usual local ports, spoken to in the OpenAI shape — and uses it if it finds one.
Nothing leaves the computer either way, and with no model Quado still reads dates, times,
repeats, colours and the rest straight from the words, which is most of what gets typed.

"Wake it up" in the sidebar starts a local server if one is installed and idle.
