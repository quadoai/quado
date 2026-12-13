# The Quado browser extension

Built 23 November 2026 (ahead of the 3 to 16 December schedule). One source, `extension/src`, built for every browser by `python3 extension/build.py` into `extension/dist/` (not in git).

## How it works

```
popup / right click / side panel ──runtime messages──▶ background.js
background.js ──native messaging──▶ `Quado --native-host` (a new process per message)
Quado --native-host ──loopback link, caller "browser"──▶ the running Quado app (ClaudeLink, port 47631)
```

- No server and no open port for websites: the browser only starts programs that a host manifest names, and the link needs the secret in Quado's own folder.
- The app answers only while **Settings → Connections → Your browser** is on (`Settings.browserLink`, off by default). Turning it on writes the host manifests (`BrowserLink.install`): Chrome, Chromium, Edge, Brave (including the Snap copy), Vivaldi, Opera and Arc on macOS, plus Firefox. On Windows it writes registry keys under `HKCU\Software\…\NativeMessagingHosts`. **Set up my browsers again** does it again.
- `quick` reads the line exactly as Quado does (`Quado.plan` without the model on the computer: day, time, reminder, box). It adds the page address to the task, note or event, and returns the Confirm line and an Undo token. Deletes are never done from the browser.
- The side panel uses the existing tools: `list_tasks` (Do first, tick to finish) and `get_agenda` (seven days).
- When Quado is closed, a request made by a person (`wake`) opens it and waits up to 12 seconds. Background refreshes never open it.

## What is in version 1.0.0

- Toolbar popup: type a line (Enter adds, Shift Enter makes a new line), Add this page, Undo, the connection state, and Today, which opens the side panel.
- Right click: Add “selection” to Quado, Add this page to Quado, Save this link to Quado (as a note).
- Shortcuts: Ctrl+Shift+Y opens Quado; Ctrl+Shift+U adds the selected words.
- Side panel (Chrome family) / sidebar (Firefox): quick add, Do first with ticks, and the next seven days.
- Reminders when Quado is closed (1.2.0): every 15 minutes the extension copies the next 24 hours of reminders (`upcoming`, `BrowserLink.upcoming`) into `chrome.alarms`; when one fires it pings Quado first and only notifies if the app is closed, so a reminder never shows twice.
- Tabs to a reading list (1.1.0): every open tab in the window becomes one checklist note, then they can be closed; the `tabs` permission is optional and asked on that click.

## IDs

- Chrome family id `kneejcdjimeeijijpkcojdmmgkkjhdba`, from the key in `manifest.json` (private half `~/.config/quado/extension-key.pem`, mode 600, never in git). For the Chrome Web Store first upload, put that file in the zip as `key.pem` so the store keeps this id. `quado-chrome-*.zip` has no `key` field.
- Edge id `filhnakldcliljolpeiocjncdmkfhlpm` (assigned 2026-12-01, in `BrowserLink.CHROME_IDS`; the listing waits on Microsoft verifying Dubsar LLC, rejected once on 2026-12-01, reapply in January). Until then Edge users install from the Chrome Web Store, which uses the Chrome id.
- Firefox id `browser-extension@quadoai.com` (`browser_specific_settings`).

## Testing it

1. Build the app (`./gradlew :desktopApp:createDistributable`). Run a copy on scratch data: `XDG_DATA_HOME=<dir> …/bin/Quado`, with `settings.browserLink` true in `<dir>/Quado/quado.json`.
2. Point a host manifest at a script that exports the same `XDG_DATA_HOME` and runs `Quado --native-host "$@"`. Playwright's Chromium reads hosts from `<profile>/NativeMessagingHosts`.
3. `~/.local/share/shots/ext-test.mjs <dist/chrome> <dir>` loads the extension, adds a line from the popup and reads the side panel.

Verified 23 November: popup connected, "Pay the electric bill Friday, it's urgent" went into Do first due Friday, Undo worked, the side panel listed it with its day, and "delete everything" was refused. Firefox and Safari still need a manual check: load `dist/firefox` in `about:debugging`. `web-ext lint` was not run, because downloading it was not allowed in this session.

## Stores (owner steps, as Dubsar LLC)

1. **Chrome Web Store** ($5 once): upload `quado-chrome-<v>.zip` with `key.pem` the first time. It covers Chrome, Brave, Vivaldi, Arc and Opera.
2. **Edge Add-ons** (free): `quado-edge-<v>.zip`, then add Edge's id (see IDs).
3. **Firefox Add-ons** (free): `quado-firefox-<v>.zip`. Source is plain JavaScript, so there is nothing to rebuild.
4. **Safari** (Apple Developer Program): on the Mac, run `xcrun safari-web-extension-converter extension/dist/firefox`. Safari only messages its own containing app, so the container forwards to Quado's link. Planned for 22 and 23 December, after Dubsar LLC is enrolled.
5. Each listing: privacy says no data collected; permission reasons are native messaging (talk to Quado on this computer), context menus, storage (the last Undo), notifications (the result of a right click), scripting and activeTab (read the selected words for the shortcut), and side panel.
