package com.quadrant.desktop

import kotlinx.coroutines.flow.collectLatest
import com.quadrant.ui.*

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.quadrant.core.Log
import com.quadrant.core.data.AnimationLevel
import com.quadrant.core.data.AppPalette
import com.quadrant.core.data.Content
import com.quadrant.core.data.Event
import com.quadrant.core.data.Note
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Settings
import com.quadrant.core.data.Task
import com.quadrant.core.data.ThemeMode
import kotlinx.coroutines.launch
import com.quadrant.core.time.*

fun main(args: Array<String>) {
    // Started by Claude Desktop or Claude Code: speak the Model Context Protocol and nothing else (7.7.7).
    if (args.any { it == "--mcp" }) { McpBridge.run(); return }
    // The browser extension starts Quado this way (native messaging); the browser passes its own arguments after it.
    if (args.any { it == "--native-host" } || args.any { it.startsWith("chrome-extension://") } || args.any { it.endsWith("browser-extension@quadoai.com") }) { NativeHost.run(); return }
    // One Quado per person (7.1.0): a second launch, or a calendar file opened while Quado is
    // running, goes to the window that's already open (Handoff), and this copy stops here.
    // `--quick-add` goes to the running copy too ("quick" opens its window there), so two processes never share quado.json.
    val quick = args.any { it == "--quick-add" }
    val requests = if (quick) listOf("quick") else Handoff.requestsFrom(args)
    if (Handoff.passOn(requests)) return
    if (!quick) {
        Handoff.listen()
        requests.forEach(Handoff::deliver)
        // macOS opens files in a running app through an event, not the command line.
        runCatching {
            if (java.awt.Desktop.isDesktopSupported() && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.APP_OPEN_FILE)) {
                java.awt.Desktop.getDesktop().setOpenFileHandler { e -> e.files.forEach { Handoff.deliver("ics:" + it.absolutePath) } }
            }
        }
    }
    // The model's native library goes in before Compose's (Stage F): loaded after it, its C++ runtime clashed and crashed.
    // On Windows it needs Microsoft's OpenMP runtime (vcomp140.dll), shipped in the resources and loaded first.
    // The library is loaded from there too: its own unpack to a temp folder failed on Windows.
    if (System.getProperty("os.name").startsWith("Windows")) runCatching {
        System.getProperty("compose.application.resources.dir")?.let {
            System.load(java.io.File(it, "vcomp140.dll").absolutePath)
            System.setProperty("de.kherud.llama.lib.path", it)
        }
    }
    runCatching { Class.forName("de.kherud.llama.LlamaModel") }
    runQuado(args)
}

private fun runQuado(args: Array<String>) = application {
    // `--quick-add` with no Quado running opens only the one-line window: something to bind to a
    // system shortcut, which is what a tray icon would otherwise be for. It runs nothing else
    // (no model, sync, mail, reminders or lock clean up): the full app does those.
    val quickOnly = remember { args.any { it == "--quick-add" } }
    Log.handler = { tag, message, error -> println("[$tag] $message${error?.let { ": $it" } ?: ""}") }
    val store = remember { FileStore(FileStore.defaultLocation()) }
    val content = remember { Content(store) }
    val brain = remember { LocalServerBrain() }
    // Quado's answers about the app use the computer's words ("click", "this computer").
    remember { com.quadrant.core.assist.Quado.desktop = true }
    // Any plain copy of a locked note's files left by a crash is wiped before anything opens.
    remember { Attachments.root = store.file.parentFile; if (!quickOnly) { NoteLocks.closeAll(); DesktopVault.wipeOpen(store.file.parentFile) } }
    val scope = rememberCoroutineScope()
    val state = remember { AppState(content, brain, scope) }
    // The tabs and split as they were left (2026-11-29), and kept a second after each change.
    val wsFile = remember { java.io.File(store.file.parentFile, "workspace.json") }
    if (!quickOnly) LaunchedEffect(Unit) {
        val notesThere = content.allNotesNow().map { it.id }.toSet()
        runCatching { wsFile.readText() }.getOrNull()?.let { t -> state.ws.restore(t) { p -> p.kind !in setOf(PageKind.NOTE, PageKind.INK) || p.id in notesThere } }
        androidx.compose.runtime.snapshotFlow { state.ws.snapshot() }.collectLatestSnap { snap ->
            kotlinx.coroutines.delay(1_000)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { writeAtomic(wsFile, snap.toByteArray()) } }
        }
    }
    val settings by content.settings.collectAsState(Settings())
    Sfx.enabled = settings.soundEnabled
    // Easy days pause habit streaks everywhere a streak is drawn (7.21.0).
    com.quadrant.core.data.Gentle.restDays = com.quadrant.core.data.Gentle.restSet(settings)
    // Goals (7.21.0): Quado and the Brief read them through Goals.live.
    val goalsNow by content.goals.collectAsState(emptyList())
    com.quadrant.core.data.Goals.live = goalsNow

    // A model on this machine is a bonus, not a requirement: Quado reads the words either way.
    var model by remember { mutableStateOf<LocalServerBrain.Server?>(null) }
    LaunchedEffect(Unit) {
        if (quickOnly) return@LaunchedEffect
        // First run on this computer: size the app to the screen it is on. A 4K panel with no
        // system scaling made everything unreadably small at 1×.
        if (store.read(com.quadrant.core.data.Store.SETTINGS).isNullOrBlank()) {
            // A modest computer starts with minimal motion; it can be turned up in Settings.
            val light = com.quadrant.core.data.DeviceBudget.light(totalRamMb(), Runtime.getRuntime().availableProcessors(), phone = false)
            content.editSettings { it.copy(uiScale = suggestedScale(), animations = if (light) com.quadrant.core.data.AnimationLevel.MINIMAL.key else it.animations) }
        }
        // Once, on this computer (Evergreen, 2026-11-23): the old default accent moves to the brand's.
        val evergreen = java.io.File(store.file.parentFile, "evergreen-adopted")
        if (!evergreen.exists()) {
            content.editSettings { if (it.palette == com.quadrant.core.data.AppPalette.SLATE.key) it.copy(palette = com.quadrant.core.data.AppPalette.EVERGREEN.key) else it }
            runCatching { evergreen.writeText("1") }
        }
        // Once, on this computer (7.7.8): everything a notch smaller, as the first run now sizes it.
        val tuned = java.io.File(store.file.parentFile, "scale-778")
        if (!tuned.exists()) {
            content.editSettings { s -> if (s.uiScale > 1.05f) s.copy(uiScale = (Math.round(s.uiScale * 0.88f * 20f) / 20f).coerceAtLeast(1f)) else s }
            runCatching { tuned.writeText("done") }
        }
        // Once, on this computer (7.15): a size picked for the wrong screen comes down to the right one.
        // The user's ultrawide had been given 175%, which made everything far bigger than other apps.
        val sized = java.io.File(store.file.parentFile, "scale-715")
        if (!sized.exists()) {
            val right = suggestedScale()
            content.editSettings { s -> if (s.uiScale > right + 0.2f) s.copy(uiScale = right) else s }
            runCatching { sized.writeText("done") }
        }
        // This computer's own id, and the account it belongs to (7.0.0): a User ID and a sync
        // passcode, made once. Before this every desktop called itself "this-computer".
        content.editSettings { s ->
            // A computer that synced before 7.0.0 keeps its pairing (Identity.carriedOver).
            val carried = if (s.userId.isBlank()) com.quadrant.core.sync.Identity.carriedOver(s) else null
            s.copy(
                deviceId = s.deviceId.ifBlank { com.quadrant.core.sync.Identity.newDeviceId() },
                userId = s.userId.ifBlank { carried?.first ?: com.quadrant.core.sync.Identity.newUserId() },
                lanCode = if (carried != null) carried.second else s.lanCode.ifBlank { com.quadrant.core.sync.Identity.newPasscode() },
            )
        }
        // Use the model without being asked: if one is already serving, take it; if a local
        // runtime is installed but idle, start it. Quado answers either way, but when a model
        // is there it should be in use.
        // Starting a model runtime takes a gigabyte or more: only on a computer with room for it.
        // Quado's own model first (Stage F), so every computer answers like the phone; a server already running after it.
        val roomy = com.quadrant.core.data.DeviceBudget.modelUnasked(totalRamMb(), phone = false)
        model = (if (roomy) brain.startBundled() else null) ?: brain.discover() ?: if (roomy) brain.startLmStudio() else null
        content.purgeTrash(settings.trashKeepDays)
    }
    // The tray is the desktop's answer to the phone's widgets: the app is one click away
    // even when the window is closed, and reminders arrive through it.
    val trayState = rememberTrayState()
    // Java's X11 tray paints an opaque plate behind whatever icon it is given — a single dot
    // on a transparent image comes out on a white card — so Linux gets no tray icon at all
    // rather than a bad one. Windows and macOS render it properly.
    val trayAvailable = remember {
        val linux = System.getProperty("os.name").orEmpty().lowercase().contains("linux")
        !linux && runCatching { java.awt.SystemTray.isSupported() }.getOrDefault(false)
    }
    var quickAdd by remember { mutableStateOf(false) }
    var windowOpen by remember { mutableStateOf(true) }
    // Bumped to bring the window forward (a clicked reminder), even when it is open but behind.
    var raise by remember { mutableStateOf(0) }
    // What other launches handed over: come forward, and bring a calendar file in.
    LaunchedEffect(Unit) {
        for (r in Handoff.inbox) {
            // Another `--quick-add`: this copy opens its own quick add window (D1).
            if (r == "quick") { quickAdd = true; continue }
            windowOpen = true
            raise++
            if (r.startsWith("ics:")) {
                val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { java.io.File(r.removePrefix("ics:")).readText() }.getOrNull() }
                if (text != null && text.contains("BEGIN:VCALENDAR", ignoreCase = true)) state.incomingIcs.add(text)
                else state.say("That file isn't a calendar Quado can read.")
            }
        }
    }
    if (trayAvailable) Tray(
        icon = MarkPainter,
        state = trayState,
        tooltip = "Quado",
        // A click on a reminder lands here too (the tray can't say which one): open what the last
        // one was about, if it was shown in the last two minutes.
        onAction = { windowOpen = true; Reminders.takeRecent()?.let { Reminders.onOpen?.invoke(it) } },
        menu = {
            Item("Open Quado") { windowOpen = true }
            // Behind the app lock, Quick add brings up the window to unlock first.
            Item("Quick add…") { if (settings.appLock && !state.unlockedNow) { windowOpen = true; raise++ } else quickAdd = true }
            // Quick scan (7.5.0): the window comes up with the photo picker for the pages.
            Item("Quick scan…") {
                windowOpen = true
                if (com.quadrant.core.licence.Keys.planOf(settings.licenceKey).has(com.quadrant.core.data.Feature.SCAN)) PdfFlow.quickScan(state)
                else state.nudge = com.quadrant.core.data.Feature.SCAN
            }
            Separator()
            Item("Quit") { exitApplication() }
        },
    )
    // Sync, on the same terms as the phone: only when it is switched on and pointed
    // somewhere, and a change settles for a few seconds before it travels.
    LaunchedEffect(settings.syncEnabled, settings.syncOnStart, settings.syncUrl, settings.syncCloud) {
        if (!quickOnly && settings.syncOnStart && canServerSync(settings)) state.syncNow(settings)
    }
    val tasksNow by content.tasks.collectAsState(emptyList())
    val notesNow by content.notes.collectAsState(emptyList())
    val eventsNow by content.events.collectAsState(emptyList())
    // Keyed on what changed, not how many there are: an edit or a tick must travel too.
    val changeKey = listOf(tasksNow, notesNow, eventsNow).sumOf { l -> l.size.toLong() } +
        (tasksNow.maxOfOrNull { it.updatedAt } ?: 0L) + (notesNow.maxOfOrNull { it.updatedAt } ?: 0L) + (eventsNow.maxOfOrNull { it.updatedAt } ?: 0L)
    LaunchedEffect(changeKey, settings.syncEnabled, settings.syncOnChange, settings.syncCloud) {
        if (quickOnly || !settings.syncOnChange || !canServerSync(settings)) return@LaunchedEffect
        kotlinx.coroutines.delay(2_000)
        state.syncNow(settings)
    }
    // What another device changed arrives without a restart: a light check every 30 seconds through
    // Quado (2026-11-28; nothing is uploaded when nothing changed), or the person's own interval.
    LaunchedEffect(settings.syncEnabled, settings.syncCloud, settings.syncEveryMinutes, settings.licenceKey) {
        // Every 5 seconds through Quado (2026-11-29): one database row on the server, never R2.
        val every = if (settings.syncCloud) 5_000L else settings.syncEveryMinutes.takeIf { it > 0 }?.let { it * 60_000L } ?: 0L
        if (quickOnly || every <= 0 || !canServerSync(settings)) return@LaunchedEffect
        var lastHidden = 0L
        while (true) {
            kotlinx.coroutines.delay((every shl state.syncMisses).coerceAtMost(60_000L).coerceAtLeast(every))
            val now = content.settingsNow()
            // Hidden in the tray, a check every 5 minutes is plenty.
            if (!windowOpen) { if (System.currentTimeMillis() - lastHidden < 300_000L) continue; lastHidden = System.currentTimeMillis() }
            if (canServerSync(now)) state.syncQuiet(now)
        }
    }

    // Found for you (2026-11-29): the connected mail is read every 5 minutes while Quado is open.
    if (!quickOnly) LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(20_000)
        while (true) {
            if (MailReader.load() != null) {
                val n = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { MailReader.check(content) }
                state.mailTick++
                if (n > 0) state.say(if (n == 1) "Quado found something in your mail" else "Quado found $n things in your mail")
            }
            kotlinx.coroutines.delay(5 * 60_000L)
        }
    }
    // Reminders fire while Quadrant is running; nothing is scheduled outside it.
    Reminders.useNotifySend = !trayAvailable && System.getProperty("os.name").orEmpty().lowercase().contains("linux")
    if (!quickOnly) { Reminders.watch(content, scope, trayState); LinkedDesk.watch(scope) }
    Reminders.onOpen = { o ->
        windowOpen = true
        raise++
        when (o) {
            is Reminders.Opens.TaskItem -> { state.pane = Pane.MATRIX; state.viewingTask = o.id }
            is Reminders.Opens.EventItem -> { state.pane = Pane.CALENDAR; state.viewingEvent = o.id to o.date }
            Reminders.Opens.Habits -> state.habitsOpen = true
            Reminders.Opens.Tomorrow -> state.tomorrowOpen = true
            is Reminders.Opens.Day -> { state.calendarDate = o.date; state.pane = Pane.CALENDAR }
            Reminders.Opens.Today -> { state.calendarDate = com.quadrant.core.time.Dates.today().toString(); state.pane = Pane.CALENDAR }
            is Reminders.Opens.TakeNotes -> takeNotes(state, o.event)
        }
    }
    // The data file couldn't be read: say so plainly instead of quietly working from nothing.
    // A save that failed keeps what is on screen and says so (D6); a damaged file says so on every change it refuses (D25).
    remember { store.onProblem = { msg -> scope.launch { state.say(msg) } } }
    LaunchedEffect(Unit) {
        store.damagedMessage?.let { state.say(it) }
    }

    if (quickAdd || quickOnly) {
        QuickAddWindow(state, settings, onShow = { windowOpen = true; raise++ }) { if (quickOnly) exitApplication() else quickAdd = false }
    }

    // Kept outside the `if`, so closing to the tray and opening again keeps the window's size and place.
    val windowState = rememberWindowState(
        // Sized and placed from the primary screen: a big panel gets a big window, and it
        // opens in the middle of *that* screen rather than across a two-monitor desk.
        width = windowSize().first, height = windowSize().second,
        position = androidx.compose.ui.window.WindowPosition(androidx.compose.ui.Alignment.Center),
    )
    if (quickOnly || !windowOpen) return@application
    Window(
        // Closing the window keeps Quadrant in the tray — but only where there is a tray to
        // keep it in; otherwise the X button has to mean what it says.
        onCloseRequest = {
            if (trayAvailable) {
                windowOpen = false
                trayState.sendNotification(
                    androidx.compose.ui.window.Notification("Quado is still here", "In the tray: open it again, or add something quickly."),
                )
            } else {
                exitApplication()
            }
        },
        title = "Quado",
        state = windowState,
        icon = MarkPainter,
        onKeyEvent = { e ->
            if (e.type != KeyEventType.KeyDown) return@Window false
            when {
                e.key == Key.Escape && state.anythingOpen -> { state.closeTop(); true }
                // Split view from the keyboard (2026-11-29): Ctrl Alt 1 to 4, and Down for top and bottom.
                e.isCtrlPressed && e.isAltPressed && e.key == Key.One -> { state.ws.useSplit(Split.ONE); true }
                e.isCtrlPressed && e.isAltPressed && e.key == Key.Two -> { state.ws.useSplit(Split.SIDE); true }
                e.isCtrlPressed && e.isAltPressed && e.key == Key.Three -> { state.ws.useSplit(Split.THREE); true }
                e.isCtrlPressed && e.isAltPressed && e.key == Key.Four -> { state.ws.useSplit(Split.QUAD); true }
                e.isCtrlPressed && e.isAltPressed && e.key == Key.DirectionDown -> { state.ws.useSplit(Split.STACK); true }
                e.isCtrlPressed && e.key == Key.One -> { state.pane = Pane.MATRIX; true }
                e.isCtrlPressed && e.key == Key.Two -> { state.pane = Pane.CALENDAR; true }
                e.isCtrlPressed && e.key == Key.Three -> { state.pane = Pane.NOTES; true }
                e.isCtrlPressed && e.key == Key.Four -> { state.pane = Pane.QUADO; true }
                e.isCtrlPressed && e.key == Key.F -> { state.pane = Pane.SEARCH; true }
                e.isCtrlPressed && e.key == Key.Comma -> { state.pane = Pane.SETTINGS; true }
                e.isCtrlPressed && e.key == Key.N -> { newThing(state); true }
                // The workspace's keys (7.7.7): palette, switcher, tabs, sidebar, today's note, a new chat.
                e.isCtrlPressed && e.key == Key.P && com.quadrant.core.data.CorePlugin.on(settings, com.quadrant.core.data.CorePlugin.PALETTE) -> { state.ws.palette = true; true }
                e.isCtrlPressed && e.key == Key.O && com.quadrant.core.data.CorePlugin.on(settings, com.quadrant.core.data.CorePlugin.SWITCHER) -> { state.ws.switcher = true; true }
                e.isCtrlPressed && e.key == Key.T && state.style != com.quadrant.core.data.DesktopStyle.CLASSIC -> { state.ws.newTab(); true }
                e.isCtrlPressed && e.key == Key.W && state.style != com.quadrant.core.data.DesktopStyle.CLASSIC -> { state.ws.close(state.ws.active); true }
                e.isCtrlPressed && e.key == Key.Tab && state.ws.tabs.size > 1 -> { state.ws.active = (state.ws.active + if (e.isShiftPressed) state.ws.tabs.size - 1 else 1) % state.ws.tabs.size; true }
                e.isCtrlPressed && e.key == Key.Backslash -> { state.ws.sidebarOpen = !state.ws.sidebarOpen; true }
                e.isCtrlPressed && e.key == Key.D -> { openDaily(state, kotlinx.datetime.LocalDate.now()); true }
                e.isCtrlPressed && e.key == Key.J -> { newChat(state); true }
                e.isAltPressed && e.key == Key.DirectionLeft -> { state.ws.back(); true }
                e.isAltPressed && e.key == Key.DirectionRight -> { state.ws.forward(); true }
                e.isCtrlPressed && e.isShiftPressed && e.key == Key.A -> { if (!(settings.appLock && !state.unlockedNow)) quickAdd = true; true }
                else -> false
            }
        },
    ) {
        LaunchedEffect(raise) {
            if (raise > 0) { window.isMinimized = false; window.toFront(); window.requestFocus() }
        }
        QuadrantTheme(
            mode = ThemeMode.fromKey(settings.themeMode),
            palette = AppPalette.fromKey(settings.palette),
            font = com.quadrant.core.data.AppFont.fromKey(settings.font),
            noteFont = settings.noteFont.takeIf { it.isNotBlank() }?.let { com.quadrant.core.data.AppFont.fromKey(it) },
            uiScale = settings.uiScale,
            scaleRange = 0.8f..2f,
            animations = AnimationLevel.fromKey(settings.animations),
        ) {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.LocalContextMenuRepresentation provides QuadoContextMenu) {
            QuadrantApp(state, settings, model) {
                scope.launch {
                    state.say("Waking Quado up…")
                    model = brain.startBundled() ?: brain.startLmStudio()
                    state.say(if (model != null) "Quado is thinking on this computer" else "Nothing to wake up on this computer.")
                }
            }
            }
        }
    }
}

/** A window that suits the screen: most of it, but never unwieldy. */
private fun windowSize(): Pair<androidx.compose.ui.unit.Dp, androidx.compose.ui.unit.Dp> = runCatching {
    val b = primaryBounds()
    ((b.width * 0.78f).coerceIn(1100f, 2000f).dp) to ((b.height * 0.86f).coerceIn(760f, 1300f).dp)
}.getOrDefault(1180.dp to 800.dp)

private fun primaryBounds(): java.awt.Rectangle =
    java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration.bounds

/**
 * How big to draw everything on this screen, before the person has said. Desktops sit further
 * away than a phone and often run a big panel at 1:1, so the taller the screen the more this
 * asks for — the same reasoning a system display-scaling setting uses.
 */
/**
 * The size to start at, from the main screen's height alone (2026-11-28, the user: "it looks way too
 * big on the desktop"). Before this it read the whole desktop's size, so two monitors side by side, or
 * one ultrawide, counted as a 4K panel and got 175%. Desktop apps (Notion, Linear, Things) sit at 100%
 * on a 1080p or 1152p screen; 1440p takes a little more, and only a true 4K panel with no system
 * scaling needs 150%. Java already reports scaled sizes where the system scales (Windows, macOS).
 */
/** This computer's memory in MB, or 0 when Java can't say. */
internal fun totalRamMb(): Long = runCatching {
    (java.lang.management.ManagementFactory.getOperatingSystemMXBean() as com.sun.management.OperatingSystemMXBean).totalMemorySize / 1_048_576
}.getOrDefault(0L)

internal fun suggestedScale(): Float = runCatching {
    val mode = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.displayMode
    when {
        mode.height >= 2000 -> 1.5f
        mode.height >= 1400 -> 1.15f
        else -> 1f
    }
}.getOrDefault(1f)

/** Ctrl+N makes the kind of thing the pane in front is about. */
private fun newThing(state: AppState) {
    when (state.pane) {
        Pane.CALENDAR -> state.edit(EventEdit(Event(title = "", date = kotlinx.datetime.LocalDate.now().toString(), time = "09:00"), isNew = true))
        Pane.NOTES -> state.edit(Note(title = "", body = ""))
        else -> if (state.style != com.quadrant.core.data.DesktopStyle.CLASSIC && state.ws.page.kind in setOf(PageKind.NOTE, PageKind.HOME, PageKind.INK)) state.edit(Note(title = "", body = "")) else state.edit(Task(text = "", quadrant = Quadrant.DO.id))
    }
}

/** Server sync is Ultra's: checked when it runs, not only when the switch is flipped. */
private fun canServerSync(settings: Settings): Boolean = com.quadrant.core.sync.Cloud.serverReady(settings)

/** Waits out a burst of changes and keeps only the last (the workspace file). */
private suspend fun kotlinx.coroutines.flow.Flow<String>.collectLatestSnap(block: suspend (String) -> Unit) =
    collectLatest { block(it) }
