# Quado on the web, in the browser, and for groups: what it would take

Assessment written 2026-11-22 from a reading of the code (nothing compiled or run). Effort is in working
days for one developer plus Claude. Status: **not scheduled**; all three stay out of the Jan 11 launch build.

## Bottom line
- **Browser extension first:** a thin client to the desktop app over native messaging, about 15 to 20 days,
  with no change to the privacy promise. It reuses `QuadoTools`, `ClaudeLink`, `McpBridge` and `Handoff`.
- **The full web app:** a Compose `wasmJs` target on the same `:shared` and `:ui`. About 25 to 35 days once
  Phase B is done (iOS needs Phase B anyway), 45 to 60 days before.
- **Teams:** an end to end encrypted relay on Cloudflare Workers and Durable Objects. The biggest job, about
  55 to 80 days plus an outside security review and a beta. It is the only one of the three that changes the
  privacy promise, so measure demand in the January market test before building it.

## A. Web and browser extension

### A1. Architecture
- **(a) Compose `wasmJs` target, recommended for the web app.**
  - `:shared` needs web versions of only four platform declarations (`expect`s): `Crypto`,
    `localeFirstDayOfWeek`, `hijriYearOf` and `hijriToGregorian`. Nothing shared depends on the JVM only files;
    the iOS build already proves this.
  - `:ui` needs five small ones: `BackHandler`, `imeVisible`, `NoDialogShade`, `Faces`, `SystemBars`.
  - **Regexes:** Kotlin/Wasm uses the same regex engine as Kotlin/Native (stdlib `native-wasm`), so the
    roughly 560 regexes in `commonMain` (about 100 with an inline `(?i)`) should behave as they do on iOS.
  - **Maturity:** Compose for web and Kotlin/Wasm are still Beta. The project is on Compose 1.9.3, so a
    Compose/Kotlin upgrade is likely, and that upgrade also moves Android, desktop and iOS. After launch only.
  - **Size:** Skia is about 8 MB raw (about 2.5 MB with brotli). Expect a first load of about 5 to 8 MB
    compressed, then cached. This is an estimate; measure it.
  - **Rendering limits:** it draws to a canvas, so screen readers, find in page and phone keyboards are weak
    spots. Aim it at desktop browsers.
  - **Browsers:** needs Wasm GC and exception handling: Chrome or Edge 119+, Firefox 120+, Safari 18.2+.
- **(b) Kotlin/JS export plus a separate web UI: rejected.**
  - The JS backend passes patterns to the browser's RegExp, which rejects a Java style leading `(?i)`, so
    `Refine`/`Slots` would need rewriting.
  - It also means a second UI to keep in step forever.
- **(c) Extension as a thin client to the desktop app: recommended first.**
  - The browser launches `Quado --native-host`, which speaks JSON over stdin and stdout like `Quado --mcp` and
    forwards each call to the running app over the existing loopback link.
  - There is no HTTP port for websites to probe.
  - The limit: it needs the desktop app installed.

### A2. What needs web versions or rework
- **Crypto:**
  - `Crypto` is synchronous and is used where code cannot wait (`NoteLock.guard` inside `Store.update`,
    `Keys.planOf` everywhere). Making it async for WebCrypto would ripple through `BackupCrypto`, `NoteLock`,
    `Licence`, `Identity` and both stores, so don't.
  - Use synchronous pieces instead: `crypto.getRandomValues`, pure Kotlin SHA-256, HMAC and PBKDF2, the
    existing pure Kotlin `Gcm` over a constant time AES block (or audited synchronous JS libraries), and an
    audited P-256 verifier for keys.
  - The `CrossPlatformCryptoTest` vectors prove it. Watch PBKDF2 (120k or 210k rounds) blocking the UI thread.
- **Storage:**
  - `Store` on IndexedDB with an in memory cache, plus Web Locks so only one tab writes at a time.
  - Attachments in the browser's private file system (OPFS), laid out like `attachments/<noteId>/` so backup
    zips stay compatible. That needs a zip writer, because the apps use `java.util.zip`.
  - Ask for persistent storage. Safari wipes script storage after 7 days without a visit unless the site is
    installed to the Dock or Home Screen, so backup nudges are a must.
- **Time zones:**
  - kotlinx-datetime on wasm has only a fixed offset zone unless `@js-joda/timezone` is bundled. Without it,
    daylight saving and `Ics` TZIDs break.
  - First day of the week comes from `Intl.Locale`; Hijri dates from Intl's islamic-umalqura calendar.
- **JVM only pieces:**
  - `Lan` cannot run in a page (UDP beacons, raw sockets).
  - `WebDavRemote` becomes fetch based, and `Remote` turns async: 3 implementations, about 5 call sites.
  - `QuadoChatStore` moves to IndexedDB, `NoteLockFiles` to OPFS, `Licences` to Compose resources,
    `Platform.jvm` to Intl.
- **Fonts:** bundle the six typefaces plus emoji and non Latin fallbacks. Compose's default fallback download
  from Google Fonts must be pointed at quadoai.com or switched off, or the "no outside code" promise breaks.
- **Sounds and notifications:** sounds go to Web Audio. Notifications only fire while a tab is open.
- **Phase B first:** the phone only screens are Quado chat (1,609 lines), Settings (1,866), Onboarding (971),
  and the pager and bar in MainActivity (2,809). The web needs them in `ui/commonMain`, exactly as iOS does.
- **Copy:**
  - The `desktop: Boolean` used by Guide, AppHelp, AppFacts, QuadoTips, AppControl and SettingsCategories
    becomes phone, desktop or web.
  - Amend parity rule 105: the web is a declared subset.

### A3. What "to a lesser degree" means
- **Web app:**
  - matrix and to do list, task sheet, calendar views;
  - notes (checklists, folders, search, links);
  - Quado's instant path (quick add, moves, completes, schedule questions from `Answers`);
  - .ics in and out, backups, offline keys, themes;
  - reminders while open, and install and offline as a PWA.
- **Extension:**
  - **Popup quick add:** through the instant path, with the Confirm line and Undo.
  - **Right click "Add to Quado":** selected text becomes a task with dates read by `Refine`, a page becomes
    a task with its link, a link becomes a note.
  - **Side panel:** today's agenda and Do first ticks.
  - **.ics links:** handed to the desktop's import dialog.
  - **Reminders:** the next 24 hours mirrored into extension alarms, so they fire even with the desktop app
    closed.
  - **New tab page:** only as a separate tiny add-on.
- **Desktop and phone only:**
  - the on device model, voice and lecture notes, the scanner and OCR, the PDF studio, ink and sketching;
  - widgets and tray, WiFi sync, the vault.
- **A model in the browser:**
  - v1 uses the instant path only.
  - Running Gemma would mean about a 0.5 GB download per browser on WebGPU.
  - Chrome's built in Prompt API is at most an experiment.
  - In thin client mode the extension uses the desktop's model.

### A4. Sync for the browser
- **From a web page:** no WiFi sync is possible. WebDAV would need CORS on the person's server, which is rare.
- **From the extension:** host permissions get past CORS, so Ultra's WebDAV sync works with the same sealed
  document.
- **Desktop pairing:** web page to extension to native host to desktop. No localhost HTTP server (CORS,
  Chrome's local network prompt, CSRF and DNS rebinding risks).
- **Relay (from Teams):** an opt in "my devices" group would give the web app and phone only users real sync.
  The default stays serverless.
- **Privacy:**
  - The extension adds one sentence to the Terms, like the Claude one.
  - A hosted web app serves code, not data, from quadoai.com: static assets, logging off, a strict CSP, no
    third party requests.

### A5. Distribution
- **Chrome Web Store:** $5 once, with review. Every permission must be justified.
- **Edge Add-ons:** free, same build. Edge assigns its own extension id, which goes in the host manifest.
- **Firefox AMO:** free, with event page background scripts and `sidebar_action`.
  - Reviewers must rebuild minified code from source, so keep closed source Wasm out of the Firefox build.
- **Safari:** needs the Apple Developer Program.
  - Ship it inside the iOS app. Safari's native messaging only reaches the containing app. Later.
- **Manifest V3 rules:**
  - The service worker stops after about 30 seconds idle, so keep state in `storage.local`. Never use
    `storage.sync`, which uploads to Google.
  - Alarms run at most every 30 seconds.
  - No remote code: Wasm is packaged inside the extension, with `'wasm-unsafe-eval'` in the CSP.
- **Install friction:**
  - The native host needs a manifest per browser and OS (registry entries on Windows).
  - Snap and Flatpak browsers on Linux may block native messaging (unverified).

### A6. Phases, effort, risks, testing
- **W1, extension thin client: 15 to 20 days.**
  - host mode and manifest installer: 5 to 7
  - the extension: 6 to 8
  - the Firefox variant: 1 to 2
  - testing and listings: 3 to 4
- **W2, Wasm spike: 3 days.** Put `shared` on wasmJs, run the crypto vectors, time the instant path, measure
  the bundle.
- **W3, web app MVP:** 25 to 35 days after Phase B.
- **W4, web sync:** 5 to 8 days through the extension bridge, or the relay later.
- **W5, Safari:** 5 to 10 days after iOS Phase C.
- **Risks:**
  - Compose web is Beta and still changing.
  - First load size.
  - Accessibility and phone keyboards.
  - Safari's storage wipe.
  - Regex and PBKDF2 speed on Wasm (not measured).
- **Testing:**
  - Run `commonTest` on wasmJs, and port the `tools/quado-*` runners.
  - Check Chrome, Edge, Firefox and Safari 18.2+.
  - The network panel must show zero third party requests.

## B. Teams

### B1. How data travels, and the privacy wording
- **End to end encrypted relay: recommended.**
  - One Durable Object per group (SQLite storage, WebSocket hibernation).
  - One ordered log per group, ciphertext only, deployed like `keys-worker`, with logging off.
- **Peer to peer (WebRTC): rejected.** It still needs signaling and TURN servers, members are rarely online
  together, and it means heavy native libraries on four platforms.
- **Shared bring your own WebDAV: later, as an advanced option.**
  - Few people have WebDAV, and `WebDavRemote` has no ETag/If-Match, so many writers would churn.
- **Wording that must change for group users only:**
  - "Quado has no servers… nothing passes through anyone else's", and the site's "No cloud" and "not even
    the fact that you opened the app".
  - Proposed replacement: *"Quado keeps no readable copy of anything. If you use Groups, and only then,
    Quado's relay carries your group's changes between members' devices, locked with keys only members hold.
    It sees scrambled data and what any delivery service sees: when a device connects, from what IP address,
    how much it sends and how many people are in a group. Without Groups nothing changes."*
  - No accounts stays true, solo users stay fully serverless, and the relay is opt in per group.

### B2. Crypto design
- **Primitives:**
  - P-256 key agreement (ECDH) and signatures (ECDSA), HKDF-SHA256, AES-256-GCM.
  - `Crypto` gains sign, key agreement, HMAC and HKDF.
  - Backed by the standard Java crypto APIs on Android and desktop, the Security framework on Apple, and
    WebCrypto or audited libraries on the web.
  - Wycheproof test vectors go in `commonTest`.
- **Identity:**
  - A member is a User ID with one identity key pair, carried between that person's devices inside the
    personal sync document sealed with `Identity.secret`.
  - Group keys are random 256 bit, never derived from the passcode.
- **A group:**
  - A random id plus a key for the current "epoch".
  - The member list (keys, roles, epoch, hash of the previous state) is signed by an admin, so the relay
    cannot roll it back or fork it.
  - Every write is sealed with the epoch key and signed by its author, so roles are enforced by the apps.
- **Invites:**
  - A link or QR code, `quadoai.com/j#…`. The secret sits after the `#`, which browsers never send to the
    server.
  - It only authenticates a join request. An admin approves it (the WiFi "Allow / Not mine" pattern) and
    wraps the epoch key to the joiner.
  - Single use, 24 hour expiry, optional safety code.
- **Removal:**
  - A new epoch key goes to each remaining member and live items are re-sealed.
  - The app says honestly that removed members keep what they already saw.
  - Keys also rotate monthly.
- **MLS (RFC 9420):**
  - Better at scale (forward secrecy, recovery after a compromise), but the mature libraries are Rust/C++, so
    bindings for four targets.
  - For groups up to about 25, the simple scheme is enough. Version the envelope so MLS can replace it later.

### B3. Data model
- **Group items live per group,** not in the personal `tasks`/`events`/`notes` keys. The hand written JSON
  codecs drop unknown fields, so an older app would strip `groupId` and `assignee`. Merge them into the views.
- **Task:**
  - `groupId`, `assignee`, `assignedBy`, `createdBy`.
  - A personal overlay (my box, my reminder, my order), so each member sorts a shared task in their own matrix.
  - Moving a task to Delegate asks "Who?". The person who delegated sees its status.
- **Event:**
  - `groupId`, attendees with RSVP.
  - **A time zone.** Events store floating times, and .ics import converts to this device's time, which breaks
    across time zones.
- **Free/busy:** computed on the device, rounded, opt in per calendar, no titles.
- **Comments and reactions:** append only, so they never conflict.
- **Roles:** owner, admin, member, viewer, written into the signed member list.
- **Former members:** kept as "former" so history stays attributed. Their open assignments go back to the
  delegator's Delegate box.
- **Conflicts:**
  - Today each item is last writer wins on wall clock `updatedAt`.
  - Groups need last writer wins per field with hybrid logical clocks.
  - Subtasks become a map by id.
  - No CRDT library unless note bodies are co-edited live; until then keep conflict copies.
  - Each group gets its own graves, and `UserCalendar` needs timestamps.
- **Parity cost:**
  - The group engine lives in shared code (Android's `repo.shared` is a `Content`).
  - Widgets, reminders, the allowance (`Repository.charge`) and Plan my day must learn group items.
  - The UI is built in `ui/commonMain` and in the desktop panes.

### B4. Privacy and quality of life features
- **Privacy:**
  - availability only sharing by default;
  - a "What this group sees about me" screen;
  - per item visibility (later);
  - expiring shares, quiet hours, safety codes;
  - "leave and remove my items".
- **Quality of life:**
  - assigning from the Delegate box;
  - "find a time", computed on the device;
  - chore rotations;
  - meeting notes that turn "who does what" into assigned tasks, with confirmation;
  - "who's free Thursday at 6?" answered from free/busy without a model;
  - digests built on the device;
  - push as content free, opt in wake ups via FCM/APNs, with polling as the fallback. GrapheneOS needs
    UnifiedPush or polling.

### B5. Pricing, costs, legal
- **Packaging:**
  - Ultra includes one group of up to 6; only the creator pays and members can be on Free.
  - A "Group pass" key covers bigger groups, or per seat pricing for work teams.
  - The relay never checks keys, so it never learns who paid. It enforces quotas only.
- **Cloudflare cost:**
  - SQLite Durable Objects are on the Free plan (100k requests a day), enough for a beta.
  - The $5 paid plan includes 1M Durable Object requests, 400k GB-s and 5 GB-month of storage.
  - Hibernated WebSockets cost nothing while idle.
  - Estimate: about $5 to $10 a month for the first thousand active groups.
- **Legal and stores:**
  - Rewrite the Terms, the privacy page and the site's claims.
  - Play's Data safety form exempts end to end encrypted content, but push tokens and IP addresses may need
    declaring. Apple's privacy labels: verify.
  - Under GDPR, IP addresses plus ciphertext are still personal data: Cloudflare's data processing agreement
    and group deletion are needed.
  - Publish a short law enforcement note: only ciphertext and metadata can be handed over.
  - Apple may ask for remove and block controls for shared content.

### B6. MVP phases, risks, market test
- **Phases:**
  - T0, threat model and protocol spec: 3 to 5 days
  - T1, crypto and group protocol with test vectors: 12 to 18
  - T2, the relay: 7 to 10
  - T3, group storage, merge and background sync: 10 to 14
  - T4, the UI (shared screens plus desktop panes): 18 to 25
  - T5, wording and store forms: 3
  - Then an outside security review (2 to 4 weeks, roughly $5k to $15k, estimate) with 5 to 8 days of fixes,
    and a closed beta of 10 to 20 groups over 2 to 3 weeks.
- **Total:** about 55 to 80 days.
- **Lite MVP:** shared lists and tasks with assignment and shared events, no free/busy, push or comments:
  about 40 to 50 days.
- **Risks:**
  - mistakes in key handling, which is why the review is non negotiable;
  - clock skew between devices;
  - the relay is the first server holding user data at all, with the operations, abuse and legal duties that
    come with it;
  - Teams must exist on Android, desktop and iOS.
- **What to test in January:**
  - Interest buttons for Groups and for the browser on the site, counted anonymously.
  - 8 to 10 interviews with families, roommates, study groups and small teams: what they would share, whether
    availability only is enough, whether they would pay.
  - How people react to the reworded privacy sentence.

## C. How it fits the plan
- **Out of the launch build:** wasm targets, Compose/Kotlin upgrades, the `Remote` refactor, crypto changes, the
  relay, Terms changes.
- **Fine now:** anonymous interest buttons on the site and the threat model on paper.
- **Order:**
  1. Launch and the market test.
  2. The extension (February, 3 to 4 weeks).
  3. iOS Phase C and D (finishing Phase B).
  4. The Teams MVP, if validated.
  5. The web app on the shared screens, syncing through the relay.
  6. Safari via the iOS app.
  - If the test shows that "no install" matters most (Chromebooks, schools), do the web app before Teams.

| Item | Dev days | Privacy promise | Reaches | Displaces |
|---|---|---|---|---|
| Extension (thin client) | 15 to 20 | One sentence added | Desktop users | About a month of iOS |
| Web app (wasm) | 25 to 35 after Phase B | Note that code is hosted | Anyone, no install | iOS polish or Teams |
| Teams MVP | 55 to 80, plus review and beta | Changes (opt in relay) | Families, groups; new revenue | About the whole iOS port |

**Extension, first two weeks:**
- **Days 1 to 2:** spec and the Terms sentence. `Quado --native-host` over the loopback link with its own
  token, and a Connections, Browser switch.
- **Day 3:** a `say` call through `Content.perform` returning the Confirm line and an undo handle, plus an
  `import_ics` call that hands off to `Handoff`.
- **Day 4:** native host manifests for Chrome, Edge, Brave, Chromium and Firefox on Linux, macOS and Windows.
- **Days 5 to 6:** the popup with Undo, and "open Quado" when it isn't running.
- **Day 7:** right click menus and a shortcut.
- **Day 8:** the side panel.
- **Day 9:** reminders into alarms, and the Firefox build.
- **Day 10:** the test matrix, store listings, submit.
- **Week 3:** the Wasm spike, to price the web app with real numbers.

## Not verified
- Wasm feasibility comes from reading source and docs, including whether `kotlin.concurrent.atomics` (used by
  `NoteLock.Open`) builds for wasm.
- Bundle size and Wasm speed are not measured.
- The 81% instant path figure comes from a corpus test removed at tag v14.
- Native messaging under Snap and Flatpak is unverified.
- Apple's privacy labels for end to end encrypted data, and the Safari packager, are unverified.
- Costs and review fees are estimates.
