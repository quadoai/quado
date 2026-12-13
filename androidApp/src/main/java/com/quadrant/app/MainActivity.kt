package com.quadrant.app

import androidx.compose.foundation.verticalScroll
import com.quadrant.core.data.helper
import com.quadrant.core.data.withHelper

import com.quadrant.ui.*

import com.quadrant.core.data.EventSource
import com.quadrant.core.time.Dates
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.lifecycleScope
import com.quadrant.core.data.AnimationLevel
import com.quadrant.core.data.AppPalette
import com.quadrant.app.data.Backup
import com.quadrant.core.data.CalendarView
import com.quadrant.core.data.Event
import com.quadrant.core.data.Note
import com.quadrant.core.data.NotesView
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Reminder
import com.quadrant.core.data.Repeat
import com.quadrant.app.data.Repository
import com.quadrant.core.data.Settings
import com.quadrant.core.data.Stats
import com.quadrant.core.data.Task
import com.quadrant.core.data.ThemeMode
import com.quadrant.core.data.UserCalendar
import com.quadrant.core.assist.Suggestion
import com.quadrant.core.ics.Ics
import com.quadrant.core.ics.NotesFile
import com.quadrant.app.notify.Reminders
import com.quadrant.app.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlin.math.absoluteValue
import com.quadrant.core.time.*

/** Which backup password we're asking for. */
private sealed interface PasswordAsk {
    data object Create : PasswordAsk
    data class Restore(val text: String) : PasswordAsk
}

/**
 * Where a widget or a notification sends the app. [view] opens the task or event to read first,
 * the way a note opens, rather than straight into its editor; [date] is the day of a repeating
 * event's occurrence. [habits] and [day] are the habit nudge's and the morning summary's.
 */
data class Deeplink(
    val tab: Int = 0, val taskId: String? = null, val eventId: String? = null, val noteId: String? = null,
    val newEvent: Boolean = false, val newTask: Boolean = false,
    val view: Boolean = false, val date: String? = null, val habits: Boolean = false, val day: String? = null,
    /** Opens Quado ready to listen ([MainActivity.EXTRA_LISTEN]) or to type ([MainActivity.EXTRA_ASK]). */
    val listen: Boolean = false, val ask: Boolean = false,
    val newNote: Boolean = false,
    /** The Plan tomorrow sheet, from its evening nudge (7.2.0). */
    val tomorrow: Boolean = false,
    /** The scanner, from Quick scan when the plan doesn't have it yet (7.5.0): the app explains. */
    val scan: Boolean = false,
    /** A whole list from quick capture, to check over in Schedule it (7.7.0). */
    val schedule: String? = null,
    /** Something said to Quado for the person, from a notification's button ("Brief me", 7.7.6). */
    val say: String? = null,
    /** Straight into lecture and meeting notes, from an event reminder's Take notes (7.19.0). */
    val notes: Boolean = false,
    /** [schedule] came from inside the app, so it's read at once; words from another app wait for the person. */
    val scheduleCheck: Boolean = false,
)

class MainActivity : androidx.fragment.app.FragmentActivity() {

    companion object {
        const val EXTRA_TAB = "tab"
        /** Quado's page with the microphone on: the Quado listens tile (7.0.8). */
        const val EXTRA_LISTEN = "listen"
        const val EXTRA_NOTES = "take_notes"
        /** Quado's page with the keyboard up: the Ask Quado tile. */
        const val EXTRA_ASK = "ask"
        /** Notes with a new note open: the New note tile (7.0.9). */
        const val EXTRA_NEW_NOTE = "newNote"
        /** The Plan tomorrow sheet (7.2.0). */
        const val EXTRA_TOMORROW = "planTomorrow"
        /** Quado's page, asked for a brief (7.7.6: Auto Brief's "Brief me"). A flag, never words: this activity is exported. */
        const val EXTRA_BRIEF = "brief"
        /** Proof an intent came from inside this process (another app can't read it): carried with [EXTRA_SCHEDULE] and quick capture's from app. */
        val TOKEN: String = java.util.UUID.randomUUID().toString()
        const val EXTRA_TOKEN = "token"
        const val EXTRA_SCAN = "scan"
        /** Words for Schedule it's check over: a list typed or pasted into quick capture (7.7.0). */
        const val EXTRA_SCHEDULE = "schedule"
        const val EXTRA_TASK = "openTask"
        const val EXTRA_EVENT = "openEvent"
        const val EXTRA_NOTE = "openNote"
        const val EXTRA_NEW_EVENT = "newEvent"
        const val EXTRA_NEW_TASK = "newTask"
        /** Open the task or event to read, not to edit (a notification's tap). */
        const val EXTRA_VIEW = "view"
        const val EXTRA_DATE = "date"
        const val EXTRA_HABITS = "habits"
        const val EXTRA_DAY = "day"
    }

    private val deeplink = mutableStateOf<Deeplink?>(null)
    /** A calendar file opened from an email or a file manager, waiting to be brought in (7.1.0). */
    private val incomingIcs = androidx.compose.runtime.mutableStateListOf<String>()

    /**
     * Reads a calendar file Quado was opened with. The words are taken now, while the sender's
     * permission to read them holds, and the intent forgets the file so turning the phone or
     * coming back to the app never offers it twice.
     */
    private fun takeCalendarFile(intent: Intent?) {
        intent ?: return
        // Opened (an attachment's Open), or shared (some mail apps only offer Share).
        val uri = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> if (intent.type?.contains("calendar") == true || intent.type?.contains("ics") == true)
                androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) else null
            else -> null
        } ?: return
        intent.data = null
        intent.removeExtra(Intent.EXTRA_STREAM)
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val text = runCatching {
                contentResolver.openInputStream(uri)?.use { s ->
                    // Four megabytes is far beyond any invitation; a bigger file isn't one.
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    while (out.size() < 4 * 1024 * 1024) { val n = s.read(buf); if (n < 0) break; out.write(buf, 0, n) }
                    out.toString(Charsets.UTF_8.name())
                }
            }.getOrNull()
            // Queued: a second invite opened before the first is answered waits its turn.
            if (text != null && text.contains("BEGIN:VCALENDAR", ignoreCase = true)) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { incomingIcs.add(text) }
            else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                android.widget.Toast.makeText(this@MainActivity, "That file isn't a calendar Quado can read.", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    // ---- App lock ----
    // Locked from cold start; re-locks after the app has been in the background a while.
    private val locked = mutableStateOf(true)
    /** Once unlocked, a later re-lock covers the app instead of tearing it down (work in flight survives). */
    private val unlockedOnce = mutableStateOf(false)
    private var stoppedAt = 0L
    private val relockAfterMs = 30_000L

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // A rotation or a font change rebuilds the activity: it shouldn't ask for a fingerprint again.
        outState.putBoolean("unlocked", !locked.value)
        outState.putLong("stoppedAt", stoppedAt)
    }

    override fun onStop() {
        super.onStop()
        stoppedAt = nowMillis()
    }

    override fun onStart() {
        super.onStart()
        if (stoppedAt > 0L && nowMillis() - stoppedAt > relockAfterMs) {
            locked.value = true
            // Open locked notes seal again too.
            com.quadrant.app.data.NoteLocks.closeAll(this)
        }
    }

    /** Fingerprint, face, or the device PIN as a fallback. [onSuccess] runs on the main thread. */
    fun authenticate(title: String, onSuccess: () -> Unit, onFail: (String) -> Unit) {
        val allowed = androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or
            androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
        val can = androidx.biometric.BiometricManager.from(this).canAuthenticate(allowed)
        if (can != androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS) {
            onFail("Set up a screen lock or fingerprint in Android settings first.")
            return
        }
        val prompt = androidx.biometric.BiometricPrompt(
            this, androidx.core.content.ContextCompat.getMainExecutor(this),
            object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: androidx.biometric.BiometricPrompt.AuthenticationResult) = onSuccess()
                override fun onAuthenticationError(code: Int, msg: CharSequence) {
                    if (code != androidx.biometric.BiometricPrompt.ERROR_USER_CANCELED && code != androidx.biometric.BiometricPrompt.ERROR_NEGATIVE_BUTTON) onFail(msg.toString())
                }
            },
        )
        prompt.authenticate(
            androidx.biometric.BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setAllowedAuthenticators(allowed)
                .build(),
        )
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) Sfx.release()
    }

    /**
     * Back on a tab other than the bar's first goes to that tab (7.18.3). Added here, before any screen, so it is
     * always the last Back asked: a Compose BackHandler for it got re-added on top when the keyboard rebuilt part of
     * the screen, and took Back from an open note.
     */
    internal var toFirstTab: () -> Unit = {}
    internal val firstTabBack = object : androidx.activity.OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = toFirstTab()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(this, firstTabBack)
        // The shared code's few warnings go to Logcat, so a problem on someone's phone can be read.
        com.quadrant.core.Log.handler = { tag, message, error -> android.util.Log.w(tag, message, error) }
        // The tones load in the background; nothing waits on them.
        Sfx.init(this)
        enableEdgeToEdge()
        Reminders.ensureChannels(this)
        val repo = Repository(applicationContext)
        com.quadrant.app.account.AccountPhone.repo = repo
        // Linking asks for the fingerprint, face or PIN first; no screen lock means nothing to ask for.
        com.quadrant.app.account.AccountPhone.gate = { title, ok ->
            val can = androidx.biometric.BiometricManager.from(this).canAuthenticate(
                androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            if (can == androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS) authenticate(title, ok) { m -> com.quadrant.app.account.AccountPhone.message.value = m }
            else ok()
        }
        com.quadrant.app.account.AccountPhone.prefs = getSharedPreferences("quado-account", MODE_PRIVATE)
        com.quadrant.app.account.AccountPhone.systemId = runCatching { android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.ANDROID_ID) }.getOrNull()
        // A copy from Google Play loads Play's plans and finishes any purchase the server hasn't heard about yet.
        if (PhonePlatform.fromPlay(this)) { com.quadrant.core.data.Plan.storeCopy = true; com.quadrant.app.account.PlayBilling.start(this) }
        if (savedInstanceState == null) com.quadrant.app.account.AccountPhone.handle(intent)
        // Only a fresh launch: a recreation or a reopening from Recents would replay it (Brief me again, another new note).
        if (savedInstanceState == null && ((intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) deeplink.value = intent?.toDeeplink()
        if (savedInstanceState == null) takeCalendarFile(intent)
        if (savedInstanceState?.getBoolean("unlocked") == true) { locked.value = false; unlockedOnce.value = true }
        // A fresh start: any plain copy of a locked note's files left by a crash is wiped.
        if (savedInstanceState == null) com.quadrant.app.data.NoteLocks.closeAll(this)
        savedInstanceState?.getLong("stoppedAt")?.let { stoppedAt = it }
        // Android may have dropped alarms while Quado was closed (a force stop, a restore): arm them all again.
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.quadrant.app.notify.Reminders.reschedule(applicationContext, repo, force = true) } }

        setContent {
            val settings by repo.settings.collectAsStateWithLifecycle(initialValue = null)
            // Easy days pause habit streaks everywhere a streak is drawn (7.21.0).
            LaunchedEffect(settings?.restDays) { com.quadrant.core.data.Gentle.restDays = com.quadrant.core.data.Gentle.restSet(settings) }
            // Onboarding previews theme choices live; once saved the stored values win.
            var previewTheme by remember { mutableStateOf<ThemeMode?>(null) }
            var previewPalette by remember { mutableStateOf<AppPalette?>(null) }
            var previewScale by remember { mutableStateOf<Float?>(null) }
            val s = settings
            if (s == null) {
                // While DataStore loads: the system splash picture held, so nothing flashes (the opening lifts it after).
                QuadrantTheme(ThemeMode.SYSTEM, AppPalette.EVERGREEN) { com.quadrant.ui.SplashHold(androidx.compose.ui.graphics.Color(0xFF00292B)) }
                return@setContent
            }
            com.quadrant.app.assist.SpeechAccess.allowService = s.allowSpeechService
            com.quadrant.app.assist.SpeechAccess.saveAllow = { v -> this@MainActivity.lifecycleScope.launch { repo.setAllowSpeechService(v) } }
            val theme = if (!s.onboarded) previewTheme ?: ThemeMode.SYSTEM else ThemeMode.fromKey(s.themeMode)
            val palette = if (!s.onboarded) previewPalette ?: AppPalette.EVERGREEN else AppPalette.fromKey(s.palette)
            val scale = if (!s.onboarded) previewScale ?: 1f else s.uiScale
            // If the system has animations off (developer options / accessibility), every
            // Compose animation snaps — so treat motion as Off here too rather than let
            // loops and springs degrade into flicker.
            val systemScale = android.provider.Settings.Global.getFloat(
                contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f,
            )
            val animations = if (systemScale <= 0f) AnimationLevel.NONE else AnimationLevel.fromKey(s.animations)
            QuadrantTheme(mode = theme, palette = palette, font = com.quadrant.core.data.AppFont.fromKey(s.font), noteFont = s.noteFont.takeIf { it.isNotBlank() }?.let { com.quadrant.core.data.AppFont.fromKey(it) }, uiScale = scale, animations = animations) {
                val lockedNow = s.appLock && locked.value
                val unlock = { authenticate("Unlock Quado", onSuccess = { locked.value = false; unlockedOnce.value = true }, onFail = {}) }
                if (lockedNow && !unlockedOnce.value) {
                    // From cold: nothing of the app is drawn until it's unlocked.
                    LaunchedEffect(Unit) { unlock() }
                    LockScreen(onUnlock = unlock)
                    return@QuadrantTheme
                }
                Box(Modifier.fillMaxSize()) {
                AppRoot(
                    repo = repo,
                    settings = s,
                    contentResolverProvider = { contentResolver },
                    deeplink = deeplink.value,
                    onDeeplinkHandled = { deeplink.value = null },
                    incomingIcs = incomingIcs.firstOrNull(),
                    onIcsTaken = { if (incomingIcs.isNotEmpty()) incomingIcs.removeAt(0) },
                    appLocked = lockedNow,
                    previewTheme = theme,
                    previewPalette = palette,
                    previewScale = scale,
                    onPreviewTheme = { previewTheme = it },
                    onPreviewPalette = { previewPalette = it },
                    onPreviewScale = { previewScale = it },
                )
                // The cold start opening (launch set): only once set up and unlocked.
                com.quadrant.ui.ColdOpen(enabled = s.onboarded && !lockedNow, splash = androidx.compose.ui.graphics.Color(0xFF00292B))
                if (lockedNow) {
                    // Re-locked after a while away: cover the app, which keeps running underneath.
                    LaunchedEffect(Unit) { unlock() }
                    androidx.activity.compose.BackHandler { moveTaskToBack(true) }
                    Box(
                        Modifier.fillMaxSize().clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                        ) {},
                    ) { LockScreen(onUnlock = unlock) }
                }
                }
            }
        }
    }

    /** Every touch's starting point, for the cards that grow out of what was tapped ([TapOrigin]). */
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) com.quadrant.ui.TapOrigin.at = androidx.compose.ui.geometry.Offset(ev.x, ev.y)
        return super.dispatchTouchEvent(ev)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (com.quadrant.app.account.AccountPhone.handle(intent)) return
        intent.toDeeplink()?.let { deeplink.value = it }
        takeCalendarFile(intent)
    }

    private fun Intent.toDeeplink(): Deeplink? {
        val task = getStringExtra(EXTRA_TASK)
        val event = getStringExtra(EXTRA_EVENT)
        val note = getStringExtra(EXTRA_NOTE)
        val newEvent = getBooleanExtra(EXTRA_NEW_EVENT, false)
        val newTask = getBooleanExtra(EXTRA_NEW_TASK, false)
        val tab = getIntExtra(EXTRA_TAB, -1)
        val habits = getBooleanExtra(EXTRA_HABITS, false)
        val day = getStringExtra(EXTRA_DAY)
        val listen = getBooleanExtra(EXTRA_LISTEN, false)
        val ask = getBooleanExtra(EXTRA_ASK, false)
        val newNote = getBooleanExtra(EXTRA_NEW_NOTE, false)
        val tomorrow = getBooleanExtra(EXTRA_TOMORROW, false)
        val scan = getBooleanExtra(EXTRA_SCAN, false)
        val schedule = getStringExtra(EXTRA_SCHEDULE)?.takeIf { it.isNotBlank() }
        val say = if (getBooleanExtra(EXTRA_BRIEF, false)) "Brief me" else null
        val notes = getBooleanExtra(EXTRA_NOTES, false)
        if (!notes && task == null && event == null && note == null && !newEvent && !newTask && tab < 0 && !habits && day == null && !listen && !ask && !newNote && !tomorrow && !scan && schedule == null && say == null) return null
        val resolvedTab = when {
            tab >= 0 -> tab
            task != null || newTask || habits -> 0
            event != null || newEvent || day != null -> 1
            note != null || newNote || scan -> 2
            schedule != null || say != null -> 3
            else -> 0
        }
        return Deeplink(resolvedTab, task, event, note, newEvent, newTask, getBooleanExtra(EXTRA_VIEW, false), getStringExtra(EXTRA_DATE), habits, day, listen, ask, newNote, tomorrow, scan, schedule, say, notes = notes, scheduleCheck = getStringExtra(EXTRA_TOKEN) == TOKEN)
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun AppRoot(
    repo: Repository,
    settings: Settings,
    contentResolverProvider: () -> android.content.ContentResolver,
    deeplink: Deeplink?,
    onDeeplinkHandled: () -> Unit,
    incomingIcs: String? = null,
    onIcsTaken: () -> Unit = {},
    /** The app lock is up: an invite waits behind it rather than showing (or going in) over it. */
    appLocked: Boolean = false,
    previewTheme: ThemeMode,
    previewPalette: AppPalette,
    previewScale: Float,
    onPreviewTheme: (ThemeMode) -> Unit,
    onPreviewPalette: (AppPalette) -> Unit,
    onPreviewScale: (Float) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // The plan, from the key (never Settings.plan, CLAUDE.md), verified once per key rather than on every frame.
    val keyPlan = remember(settings.licenceKey) { com.quadrant.core.licence.Keys.planOf(settings.licenceKey) }
    // The pager's page order, and which of those pages the bottom bar offers as buttons.
    //
    // Settings is not in the bar: a copy is parked at *both* ends of the pager, which is what
    // makes "swipe out from either end tab" land on Settings either way, and keeps the tabs
    // themselves one swipe apart (7.7.0: the five tab bar with Settings in the middle is gone,
    // the user's play testers found it broke the swipe between Matrix, Quado, Calendar and Notes).
    // The bar is the person's: which tabs are in it and in what order. Settings is never theirs to
    // hide, so it can't be lost by accident.
    val chosen = remember(settings.navOrder) {
        com.quadrant.core.data.NavTab.order(settings.navOrder).map { t ->
            when (t) {
                com.quadrant.core.data.NavTab.MATRIX -> Tab.MATRIX
                com.quadrant.core.data.NavTab.QUADO -> Tab.ASSISTANT
                com.quadrant.core.data.NavTab.NOTES -> Tab.NOTES
                com.quadrant.core.data.NavTab.CALENDAR -> Tab.CALENDAR
            }
        }
    }
    val pages = remember(chosen) { listOf(Tab.SETTINGS) + chosen + listOf(Tab.SETTINGS) }
    val navSlots = remember(chosen) { (1..chosen.size).toList() }
    fun pageFor(tab: Tab): Int = pages.indexOf(tab).coerceAtLeast(0)

    // Rearranging the bar must not move the person. The pager is *not* rebuilt when the
    // order changes: its pages are keyed by what they are (see `pageKey`), so Settings keeps
    // its own state — its tab, its scroll — and the pager is simply put back on whatever was
    // showing, at its new position. Rebuilding it threw you onto whichever tab now sat where
    // Settings used to be, and reset Settings to its first tab.
    var shownTab by remember { mutableStateOf<Tab?>(null) }
    val pager = rememberPagerState(
        initialPage = pageFor(shownTab ?: Tab.entries.getOrElse(deeplink?.tab ?: 0) { Tab.MATRIX }),
    ) { pages.size }
    val latestPages by androidx.compose.runtime.rememberUpdatedState(pages)
    // Back on any page but the bar's first tab goes to that tab, as Android apps do; only there does Back leave
    // (7.18.3: it left from every tab). The callback lives on the activity (see firstTabBack), under every screen's own Back.
    val activity = context as? MainActivity
    // Read in a flow, not in composition, so a swipe doesn't redraw the whole app.
    LaunchedEffect(pager, settings.onboarded) {
        activity?.toFirstTab = { scope.launch { pager.animateScrollToPage(1) } }
        androidx.compose.runtime.snapshotFlow { pager.currentPage }.collect { activity?.firstTabBack?.isEnabled = settings.onboarded && it != 1 }
    }
    LaunchedEffect(pager) {
        androidx.compose.runtime.snapshotFlow { pager.currentPage }.collect { shownTab = latestPages.getOrNull(it) }
    }
    // A phone with no speech recognition of its own listens with Quado's. Its model loads in the
    // background the first time Quado's page is opened, not on every start (7.6.10): most opens
    // never touch the mic, and a mic elsewhere loads it on its first tap.
    LaunchedEffect(shownTab == Tab.ASSISTANT) {
        if (shownTab == Tab.ASSISTANT && !com.quadrant.app.assist.SpeechAccess.onDeviceAvailable(context)) com.quadrant.app.assist.OwnEars.warmUp(context)
    }
    LaunchedEffect(pages) {
        val want = shownTab ?: return@LaunchedEffect
        val at = pages.indexOf(want)
        if (at >= 0 && pager.currentPage != at && latestPages.getOrNull(pager.currentPage) != want) pager.scrollToPage(at)
    }
    // Settings is parked at both ends, so a page's key carries which end it is.
    fun pageKey(index: Int): Any {
        val tab = pages.getOrNull(index) ?: return index
        return if (tab == Tab.SETTINGS) "settings-$index" else tab
    }
    var banner by remember { mutableStateOf<String?>(null) }
    // A date the calendar should jump to (from the to-do list's date chips).
    var calendarJump by remember { mutableStateOf<LocalDate?>(null) }
    // An action offered on the banner, for the few seconds after a delete.
    var bannerUndo by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun say(text: String, undo: (() -> Unit)? = null) { bannerUndo = undo; banner = text }

    // Overlays live here (above the nav bar) rather than inside a page.
    var taskSheetOpen by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<Task?>(null) }
    var pendingDelete by remember { mutableStateOf<Task?>(null) }
    var pendingDeleteEvent by remember { mutableStateOf<Event?>(null) }
    /** A repeating event the person asked to delete — the occurrence they tapped, series id inside. */
    var pendingSeriesDelete by remember { mutableStateOf<Event?>(null) }
    /** The note a finger drawing is being made for, or null. */
    var drawingFor by remember { mutableStateOf<String?>(null) }
    /** The occurrence date the open event sheet came from, so "delete" / "delay" act on that one. */
    var openOccurrence by remember { mutableStateOf<String?>(null) }
    var delayTask by remember { mutableStateOf<Task?>(null) }
    var delayEvent by remember { mutableStateOf<Event?>(null) }
    var eventSheetOpen by remember { mutableStateOf(false) }
    // A task or event opened to read (from a notification), by id so it shows edits as they land.
    var editingEvent by remember { mutableStateOf<Event?>(null) }
    /** The event sheet holds a new event made elsewhere (from a note), not one being edited. */
    var eventDraft by remember { mutableStateOf(false) }
    var eventDate by remember { mutableStateOf(LocalDate.now()) }
    var eventTime by remember { mutableStateOf<String?>(null) }
    var generatedEvent by remember { mutableStateOf<Event?>(null) }
    var openNoteId by remember { mutableStateOf<String?>(null) }
    // Locked notes: the lock being set up, and the passcode being asked for.
    var lockingNote by remember { mutableStateOf<Note?>(null) }
    var unlockingNote by remember { mutableStateOf<Note?>(null) }
    /** Opens a note, asking for its lock first when it has one. */
    fun openNote(n: Note) {
        if (!n.isLocked || com.quadrant.core.data.NoteLock.Open.isOpen(n.id)) { openNoteId = n.id; return }
        if (!com.quadrant.app.data.NoteLocks.opensHere(context, n)) { say(com.quadrant.core.data.NoteLock.elsewhere(n)); return }
        if (n.lock == com.quadrant.core.data.NoteLock.CODE) { unlockingNote = n; return }
        (context as? MainActivity)?.authenticate("Open \u201c" + com.quadrant.core.data.NoteLock.shownTitle(n) + "\u201d", onSuccess = {
            scope.launch {
                val s = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    com.quadrant.core.data.NoteLock.openWithDevice(n, com.quadrant.app.data.NoteLocks.device(context))?.also { com.quadrant.app.data.NoteLocks.open(context, n, it) }
                }
                if (s != null) openNoteId = n.id else say("That note couldn't be opened on this phone")
            }
        }, onFail = { say(it) })
    }
    var daySheetDate by remember { mutableStateOf<LocalDate?>(null) }
    var completedOpen by remember { mutableStateOf(false) }
    var focusOpen by remember { mutableStateOf(false) }
    var focusTask by remember { mutableStateOf<Task?>(null) }
    // Habits, templates, the weekly review, the list builder, listening mode and the vault.
    var settingsJump by remember { mutableStateOf<String?>(null) }
    var habitsOpen by remember { mutableStateOf(false) }
    var templatesOpen by remember { mutableStateOf(false) }
    var vaultOpen by remember { mutableStateOf(false) }
    var reviewShown by remember { mutableStateOf<com.quadrant.core.data.WeeklyReview.Review?>(null) }
    var listOpen by remember { mutableStateOf(false) }
    val listLines = remember { androidx.compose.runtime.mutableStateListOf("") }
    // Schedule it (7.7.0): open, the words it starts with, a tick to read them at once, and what
    // came back checked over for Quado's page to add.
    var scheduleOpen by remember { mutableStateOf(false) }
    /** Ticks to open Quado's chats panel (Quado asked to "open my chats"). */
    var quadoChats by remember { mutableStateOf(0) }
    var scheduleSeed by remember { mutableStateOf("") }
    var scheduleCheck by remember { mutableStateOf(0) }
    var quadoSchedule by remember { mutableStateOf<Pair<String, com.quadrant.core.assist.Quado.Answer>?>(null) }
    fun openSchedule(words: String, check: Boolean) {
        scheduleSeed = words
        scheduleCheck = if (check) scheduleCheck + 1 else 0
        scheduleOpen = true
    }
    var listenKind by remember { mutableStateOf<ListenKind?>(null) }
    /** The evening Plan tomorrow sheet (7.2.0). */
    var tomorrowOpen by remember { mutableStateOf(false) }
    /** The task a voice note is being recorded on (7.2.0). */
    var taskVoice by remember { mutableStateOf<Task?>(null) }
    /** The model, for breaking a task into steps (7.2.0). */
    val stepsBrain = remember(context) { com.quadrant.app.assist.DeviceBrain(context) }
    /** Something to hand Quado as soon as its tab is up: a list, a note sent its way. */
    var quadoPending by remember { mutableStateOf<String?>(null) }
    // The tour's practice step: whether it is on screen, how many asks it has had, the words a
    // shape puts in Quado's box, and how far its card reaches into the chat (7.0.5).
    var tourPracticing by remember { mutableStateOf(false) }
    var tourTries by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var quadoFill by remember { mutableStateOf<String?>(null) }
    // The two Quado tiles: tick up to start listening, or to put the keyboard up, on Quado's page.
    var quadoListen by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var quadoFocus by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    // The tiles read their look from a copy they can reach at once; a restore or a sync can change the setting too.
    LaunchedEffect(settings.tileLook) { com.quadrant.app.widget.QuickTile.setLook(context, com.quadrant.core.data.TileLook.fromKey(settings.tileLook)) }
    var tourInset by remember { mutableStateOf(0.dp) }
    // The practice asks: how many are still waiting for an answer, what they made, and whether
    // the tour ended with one still out (it is tidied when that answer lands). Nothing from the
    // tutorial stays (7.0.3, the user).
    var tourAwaiting by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val tourMade = remember { androidx.compose.runtime.mutableStateListOf<Suggestion>() }
    var tourTidyLate by remember { mutableStateOf(false) }
    var quadoClear by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    fun tidyTour() {
        val made = tourMade.toList()
        tourMade.clear()
        if (made.isNotEmpty()) quadoClear++
        scope.launch { repo.tidyTourPractice(made) }
    }
    var signPdf by remember { mutableStateOf<PickedPdf?>(null) }
    var fillPdf by remember { mutableStateOf<PickedPdf?>(null) }
    var splitPdf by remember { mutableStateOf<Pair<PickedPdf, Int>?>(null) }

    val tasks by repo.tasks.collectAsStateWithLifecycle(initialValue = emptyList())
    val events by repo.events.collectAsStateWithLifecycle(initialValue = emptyList())
    val notes by repo.notes.collectAsStateWithLifecycle(initialValue = emptyList())
    val storedFiles by repo.files.collectAsStateWithLifecycle(initialValue = emptyList())
    val trashedTasks by repo.trashedTasks.collectAsStateWithLifecycle(initialValue = emptyList())
    val trashedEvents by repo.trashedEvents.collectAsStateWithLifecycle(initialValue = emptyList())
    val calendars by repo.calendars.collectAsStateWithLifecycle(initialValue = emptyList())
    val stats by repo.stats.collectAsStateWithLifecycle(initialValue = Stats())
    val habits by repo.habits.collectAsStateWithLifecycle(initialValue = emptyList())
    val templates by repo.templates.collectAsStateWithLifecycle(initialValue = emptyList())
    // Connected calendars (7.19.0): the phone's own and private links, read only, refreshed on each opening.
    var linkedEvents by remember { mutableStateOf(emptyList<com.quadrant.core.data.Event>()) }
    var calendarLinks by remember { mutableStateOf(emptyList<com.quadrant.core.data.LinkedCalendars.Link>()) }
    var linkedTick by remember { mutableIntStateOf(0) }
    val source = remember(events, settings.holidayRegions, calendars, linkedEvents) { EventSource(events, settings.holidayRegions, calendars, linkedEvents) }
    var calendarDialog by remember { mutableStateOf<Pair<Boolean, UserCalendar?>?>(null) } // (show, editing)

    LaunchedEffect(Unit) { repo.ensureDeviceId() }

    // Whether the app is on screen (7.6.10): the timers below rest while it's out of sight, so a
    // phone with Quado left open in the background isn't woken every few seconds for nothing.
    val lifeState by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val resumedNow = lifeState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    LaunchedEffect(settings.phoneCalendars, resumedNow, linkedTick) {
        if (!resumedNow) return@LaunchedEffect
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            calendarLinks = com.quadrant.app.calendar.PhoneCalendars.links(context).load()
            linkedEvents = com.quadrant.app.calendar.PhoneCalendars.events(context, settings.phoneCalendars)
            com.quadrant.app.calendar.CalendarChangeJob.watch(context, settings.phoneCalendars)
        }
        // Their events change outside Quado: Up next is armed again each time it comes to the front.
        if (linkedEvents.isNotEmpty() || calendarLinks.isNotEmpty()) Reminders.reschedule(context, repo)
    }
    // Links are fetched again at most every 30 minutes, while Quado is in front.
    LaunchedEffect(resumedNow) {
        while (resumedNow) {
            val links = com.quadrant.app.calendar.PhoneCalendars.links(context)
            val stale = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                links.load().any { nowMillis() - it.fetched > 30 * 60_000L }.also { if (it) links.refresh() }
            }
            if (stale) linkedTick++
            kotlinx.coroutines.delay(5 * 60_000L)
        }
    }
    val inSight = lifeState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)

    // Live clock so the agenda's "Now" line and past-event dimming stay accurate.
    var nowHHMM by remember { mutableStateOf(Dates.nowHHMM()) }
    LaunchedEffect(inSight) {
        while (inSight) {
            nowHHMM = Dates.nowHHMM()
            delay(30_000)
        }
    }

    // ---- Notification permission (Android 13+) ----
    var notificationsGranted by remember { mutableStateOf(Reminders.hasPermission(context)) }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsGranted = granted
        if (!granted) say("Reminders are off until notifications are allowed")
    }
    // Asked once per run when something with a reminder is made, not on every one: once declined,
    // Android still opens and shuts its permission screen for each ask, which takes the window's
    // focus and drops the keyboard (6.33.0, the user: "it drops my keyboard every time I send").
    // The Settings switch asks every time, since there it is what was tapped.
    var notificationsAsked by remember { mutableStateOf(false) }
    fun ensureNotificationPermission(always: Boolean = false) {
        if (Build.VERSION.SDK_INT < 33 || notificationsGranted || (notificationsAsked && !always)) return
        notificationsAsked = true
        askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
    // Up next is a notification, so connecting a calendar also asks for those (stock Android 13+ starts with them off).
    val askCalendar = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        scope.launch { repo.setPhoneCalendars(granted); Reminders.reschedule(context, repo) }
        if (granted) ensureNotificationPermission(always = true)
        else say("Your phone's calendars stay hidden until Quado may read them. You can allow Calendar for Quado in your phone's Settings, Apps.")
    }

    // ---- Deep links from widgets and notifications ----
    // Quick scan asked for from outside (counted, so the same ask twice still opens it).
    var scanAsked by remember { mutableStateOf(0) }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    // Whatever was being typed when the app was left stays typed, but its keyboard shouldn't come
    // up over the thing just opened. Once per link: the effect below runs again as lists change.
    LaunchedEffect(deeplink) {
        val d = deeplink ?: return@LaunchedEffect
        // Ask Quado comes for the keyboard; everything else starts with it down.
        if (!d.ask) { focusManager.clearFocus(); keyboard?.hide(); com.quadrant.app.ui.dropKeyboard(context) }
        // A tile goes straight to what it names (7.0.9): whatever sheet was left open is put away first,
        // or the new note would open under yesterday's event editor.
        if (d.notes || d.newNote || d.newTask || d.newEvent || d.listen || d.ask || d.tomorrow || d.schedule != null || d.say != null || (d.taskId == null && d.eventId == null && d.noteId == null && !d.habits && d.day == null)) {
            taskSheetOpen = false; eventSheetOpen = false; openNoteId = null; daySheetDate = null
            completedOpen = false; habitsOpen = false; templatesOpen = false; listOpen = false; scheduleOpen = false
        }
    }
    LaunchedEffect(deeplink, tasks.size, events.size, notes.size, linkedEvents.size) {
        val d = deeplink ?: return@LaunchedEffect
        val target = pageFor(Tab.entries.getOrElse(d.tab) { Tab.MATRIX })
        if (pager.currentPage != target) pager.scrollToPage(target)
        var handled = true
        when {
            d.newTask -> { editingTask = null; taskSheetOpen = true }
            d.newEvent -> { editingEvent = null; eventDate = LocalDate.now(); eventTime = null; eventSheetOpen = true }
            d.taskId != null && d.view -> tasks.firstOrNull { it.id == d.taskId }?.let { editingTask = it; taskSheetOpen = true } ?: run { handled = tasks.isNotEmpty() }
            d.eventId != null && d.view -> events.firstOrNull { it.id == d.eventId }?.let { ev ->
                // A reminder armed before the day was carried along: the next one from today is the one it meant.
                openOccurrence = com.quadrant.core.data.ItemView.occurrence(ev, d.date) ?: ev.date
                editingEvent = ev; eventDraft = false; eventSheetOpen = true
            } ?: linkedEvents.firstOrNull { it.id == d.eventId }?.let { generatedEvent = it.copy(date = com.quadrant.core.data.ItemView.occurrence(it, d.date) ?: it.date) }
                // An Up next for a connected calendar: its events arrive a moment after the app opens.
                ?: run { handled = if (d.eventId.startsWith("ph:") || d.eventId.startsWith("lk:")) linkedEvents.isNotEmpty() else events.isNotEmpty() }
            d.taskId != null -> tasks.firstOrNull { it.id == d.taskId }?.let { editingTask = it; taskSheetOpen = true } ?: run { handled = tasks.isNotEmpty() }
            // From a widget: the day it was tapped on (or its next one), never a day left from an earlier opening (7.6.10).
            d.eventId != null -> events.firstOrNull { it.id == d.eventId }?.let { ev ->
                openOccurrence = com.quadrant.core.data.ItemView.occurrence(ev, d.date) ?: ev.date
                editingEvent = ev; eventSheetOpen = true
            } ?: linkedEvents.firstOrNull { it.id == d.eventId }?.let { generatedEvent = it.copy(date = com.quadrant.core.data.ItemView.occurrence(it, d.date) ?: it.date) }
                // An Up next for a connected calendar: its events arrive a moment after the app opens.
                ?: run { handled = if (d.eventId.startsWith("ph:") || d.eventId.startsWith("lk:")) linkedEvents.isNotEmpty() else events.isNotEmpty() }
            d.habits -> habitsOpen = true
            d.tomorrow -> tomorrowOpen = true
            d.scan -> scanAsked++
            d.newNote -> { Sfx.play(Sound.ADD); scope.launch { repo.addNote().takeIf { it.isNotBlank() }?.let { openNoteId = it } } }
            d.notes -> listenKind = ListenKind.LECTURE
            d.listen -> quadoListen++
            d.ask -> quadoFocus++
            d.schedule != null -> openSchedule(d.schedule, d.scheduleCheck)
            d.say != null -> quadoPending = d.say
            d.day != null -> daySheetDate = com.quadrant.core.time.Dates.parseIso(d.day) ?: LocalDate.now()
            d.noteId != null -> notes.firstOrNull { it.id == d.noteId }?.let { openNote(it) } ?: run { handled = notes.isNotEmpty() }
        }
        if (handled) onDeeplinkHandled()
    }

    // ---- File pickers ----
    // A calendar file picked here goes through the same merge as one opened from an email (no
    // notice: picking it was the choice), so bringing the same file in twice changes nothing.
    var pickedIcs by remember { mutableStateOf<String?>(null) }
    /** A picked file's text, read off the main thread; null when it can't be read or runs past 10 million characters. */
    suspend fun textOf(uri: Uri): String? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            contentResolverProvider().openInputStream(uri)?.bufferedReader()?.use { r ->
                val buf = CharArray(8192); val out = StringBuilder()
                while (true) {
                    val n = r.read(buf); if (n < 0) break
                    out.append(buf, 0, n); if (out.length > 10_000_000) return@use null
                }
                out.toString()
            }
        }.getOrNull()
    }
    val importIcs = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = textOf(uri)
            if (text == null || !text.contains("BEGIN:VCALENDAR", ignoreCase = true)) say("No events found in that file") else pickedIcs = text
        }
    }
    // Which calendars the transfer dialog chose; null means "everything".
    var exportCalendarIds by remember { mutableStateOf<Set<String>?>(null) }
    val exportIcs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")) { uri: Uri? ->
        val ids = exportCalendarIds
        exportCalendarIds = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            // "" is the Personal bucket — events that belong to no user calendar.
            val chosen = if (ids == null) events else events.filter { it.calendarId in ids }
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { contentResolverProvider().openOutputStream(uri)!!.use { it.write(Ics.export(chosen).toByteArray()) } }.isSuccess
            }
            say(if (ok) "Exported ${chosen.size} event${if (chosen.size == 1) "" else "s"}" else "That file couldn't be written. Nothing was exported.")
        }
    }
    // A file kept in a folder on its own. The folder it lands in is the one being looked at.
    var fileFolder by remember { mutableStateOf("") }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val made = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val name = runCatching {
                    contentResolverProvider().query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                }.getOrNull().orEmpty()
                com.quadrant.app.data.Attachments.importFile(context, uri, name, fileFolder)
            }
            if (made != null) {
                repo.addFile(made)
                Sfx.play(Sound.ADD)
                say(if (fileFolder.isBlank()) "File added" else "File added to $fileFolder")
            } else say("That file could not be read")
        }
    }

    // A key arrives by email as often as on a web page, so a saved file counts as a way in.
    val importKey = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = textOf(uri).orEmpty()
            val candidate = text.lines().map { it.trim() }.firstOrNull { it.startsWith("QD1.") } ?: text
            when (val r = com.quadrant.core.licence.Keys.check(candidate)) {
                is com.quadrant.core.licence.KeyResult.Good -> {
                    repo.setLicenceKey(candidate)
                    com.quadrant.app.account.AccountPhone.keyTyped()
                    Sfx.play(Sound.DONE)
                    say("${r.licence.tier.label} unlocked")
                }
                is com.quadrant.core.licence.KeyResult.Bad -> say(r.reason)
                com.quadrant.core.licence.KeyResult.Empty -> say("That file has no key in it")
            }
        }
    }
    val importNotes = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = textOf(uri)
            val parsed = text?.let { NotesFile.import(it, "Imported note") }.orEmpty()
            if (parsed.isEmpty()) say("No notes found in that file")
            else {
                val n = repo.addNotes(parsed)
                say(when {
                    n == 0 -> "No room for more this week"
                    n < parsed.size -> "Imported $n of ${parsed.size} notes. That's all the room this week has."
                    else -> "Imported $n note${if (n == 1) "" else "s"}"
                })
            }
        }
    }
    // ---- Bringing things in: files from other apps, and pictures of lists and pages ----
    var importChooser by remember { mutableStateOf(false) }
    var importFound by remember { mutableStateOf<com.quadrant.core.data.Importers.Found?>(null) }
    suspend fun nameOf(uri: Uri): String = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            contentResolverProvider().query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull().orEmpty()
    }
    fun review(found: com.quadrant.core.data.Importers.Found, what: String) {
        if (found.isEmpty) say("No $what found there") else { importChooser = false; importFound = found }
    }
    // ---- PDFs: a viewer, pictures into a PDF, a PDF into a note ----
    var pdfToolsOpen by remember { mutableStateOf(false) }
    var pdfBusy by remember { mutableStateOf<String?>(null) }
    var viewingPdf by remember { mutableStateOf<Pair<java.io.File, String>?>(null) }
    // A PDF's password being put on (false) or taken off (true) from its menu (7.6.7).
    var pdfPassword by remember { mutableStateOf<Pair<com.quadrant.core.data.StoredFile, Boolean>?>(null) }
    var pdfPasswordError by remember { mutableStateOf<String?>(null) }
    var pdfPasswordBusy by remember { mutableStateOf(false) }
    fun pdfUri(f: java.io.File): Uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", f)
    /**
     * Shares [f] under the name it has in Quado (7.7.6, the user: a renamed PDF was still shared
     * under its old name, because the file on disk keeps the name it came with). A copy named
     * [shown] goes to the cache and that copy is what the other app receives.
     */
    fun shareAs(f: java.io.File, shown: String, mime: String) {
        if (!com.quadrant.app.data.Attachments.shareNamed(context, f, shown, mime)) say("That file couldn't be shared")
    }
    /** A picked document copied where the app can read it as a file (the renderer needs one). */
    fun cachedCopy(uri: Uri, name: String): java.io.File? = runCatching {
        val out = com.quadrant.app.data.PdfOps.out(context, name.substringBeforeLast('.'))
        contentResolverProvider().openInputStream(uri)!!.use { i -> out.outputStream().use { i.copyTo(it) } }
        out
    }.getOrNull()
    /** A PDF's words as a note, with the PDF attached so nothing is lost in the reading. */
    fun pdfToNote(uri: Uri, name: String) {
        scope.launch {
            pdfBusy = "Reading the PDF…"
            val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                runCatching {
                    com.quadrant.app.data.PdfTools.readText(context, uri) { page, of -> pdfBusy = "Reading page $page of $of…" }
                }.getOrDefault("")
            }
            pdfBusy = null
            val title = name.substringBeforeLast('.').ifBlank { "PDF" }
            val id = repo.addNote(title, text.ifBlank { "(No words could be read from this PDF. It's attached below.)" })
            if (id.isBlank()) { say("No room for more this week"); return@launch }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.quadrant.app.data.Attachments.importPdf(context, id, uri, name) }
                ?.let { repo.addAttachment(id, it) }
            pdfToolsOpen = false; viewingPdf = null
            say(if (text.isBlank()) "Saved as a note (no words found)" else "Saved as a note")
            openNoteId = id
        }
    }
    val pdfPickToView = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        // Copied off the main thread: a big PDF from a cloud drive takes a while to arrive.
        scope.launch {
            val name = nameOf(uri).ifBlank { "document.pdf" }
            pdfBusy = "Opening the PDF…"
            val copy = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { cachedCopy(uri, name) }
            pdfBusy = null
            copy?.let { pdfToolsOpen = false; viewingPdf = it to name } ?: say("That PDF couldn't be opened")
        }
    }
    val pdfPickToNote = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch { pdfToNote(uri, nameOf(uri)) }
    }
    val pdfFromPictures = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            pdfBusy = "Making the PDF…"
            val name = "Pictures ${Dates.prettyIso(LocalDate.now().toString())}"
            val made = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val pdf = com.quadrant.app.data.PdfTools.fromImages(context, uris, name)
                    com.quadrant.app.data.Attachments.importFile(context, Uri.fromFile(pdf), pdf.name, "")?.let { it to pdf }
                }.getOrNull()
            }
            pdfBusy = null
            if (made == null) { say("Those pictures couldn't be made into a PDF"); return@launch }
            repo.addFile(made.first)
            Sfx.play(Sound.ADD)
            pdfToolsOpen = false
            say("PDF of ${uris.size} picture${if (uris.size == 1) "" else "s"} saved to Files")
            viewingPdf = made.second to made.second.name
        }
    }

    // Merge, split, sign, fill: what's made opens in the viewer and is kept in Files.
    fun keepPdf(f: java.io.File, line: String, folder: String = "") {
        scope.launch {
            val stored = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.quadrant.app.data.Attachments.importFile(context, Uri.fromFile(f), f.name, folder) }
            stored?.let { repo.addFile(it) }
            Sfx.play(Sound.DONE)
            pdfToolsOpen = false
            say(line)
            viewingPdf = f to f.name
        }
    }
    val pdfPickToMerge = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.size < 2) { if (uris.isNotEmpty()) say("Pick two or more PDFs to merge"); return@rememberLauncherForActivityResult }
        scope.launch {
            pdfBusy = "Merging ${uris.size} PDFs…"
            val f = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { com.quadrant.app.data.PdfEdit.merge(context, uris, "Merged ${Dates.prettyIso(LocalDate.now().toString())}") }.getOrNull()
            }
            pdfBusy = null
            if (f == null) say("Those PDFs couldn't be merged") else keepPdf(f, "${uris.size} PDFs merged and saved to Files")
        }
    }
    // The viewer's "Save a copy": wherever the person picks, outside the app.
    var savingPdf by remember { mutableStateOf<java.io.File?>(null) }
    val savePdfCopy = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri: Uri? ->
        val f = savingPdf ?: return@rememberLauncherForActivityResult
        savingPdf = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { contentResolverProvider().openOutputStream(uri)!!.use { o -> f.inputStream().use { it.copyTo(o) } }; true }.getOrDefault(false)
            }
            say(if (ok) "Saved a copy" else "That copy couldn't be saved")
        }
    }
    // Every other tool: one picker, then the tool's own screen, choices or straight to work.
    var pendingTool by remember { mutableStateOf<com.quadrant.core.data.PdfTool?>(null) }
    var pageJob by remember { mutableStateOf<PageJob?>(null) }
    var optionJob by remember { mutableStateOf<OptionJob?>(null) }
    var addTextPdf by remember { mutableStateOf<PickedPdf?>(null) }
    var redactPdf by remember { mutableStateOf<PickedPdf?>(null) }
    var watermarkPdf by remember { mutableStateOf<PickedPdf?>(null) }
    var cropPdf by remember { mutableStateOf<PickedPdf?>(null) }
    fun sizeOf(uri: Uri): Long = runCatching { contentResolverProvider().openFileDescriptor(uri, "r")?.use { it.statSize } }.getOrNull() ?: -1L
    /** Runs one PDF job off the main thread; [work] gives back the file and the line to say. */
    fun runPdf(label: String, fail: String, work: suspend () -> Pair<java.io.File, String>?) {
        scope.launch {
            pdfBusy = label
            val got = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { work() }.onFailure { android.util.Log.w("PdfTools", "$label failed", it) }.getOrNull()
            }
            pdfBusy = null
            if (got == null) say(fail) else keepPdf(got.first, got.second)
        }
    }
    fun onPdfPicked(tool: com.quadrant.core.data.PdfTool, uri: Uri) {
        scope.launch {
            val pdf = PickedPdf(uri, nameOf(uri).ifBlank { "document.pdf" })
            val base = pdf.name.substringBeforeLast('.').ifBlank { "Document" }
            if (tool != com.quadrant.core.data.PdfTool.UNLOCK) {
                val locked = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.quadrant.app.data.PdfOps.needsPassword(context, uri) }
                if (locked) {
                    optionJob = OptionJob(pdf, com.quadrant.core.data.PdfTool.UNLOCK, note = "This PDF has a password. Unlock it first, then use ${tool.title} on the unlocked copy.")
                    return@launch
                }
            }
            when (tool) {
                com.quadrant.core.data.PdfTool.SPLIT -> {
                    val n = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.quadrant.app.data.PdfEdit.pageCount(context, uri) }.getOrDefault(0) }
                    if (n == 0) say("That PDF couldn't be opened") else splitPdf = pdf to n
                }
                com.quadrant.core.data.PdfTool.SIGN -> signPdf = pdf
                com.quadrant.core.data.PdfTool.FILL -> fillPdf = pdf
                com.quadrant.core.data.PdfTool.TO_NOTE -> pdfToNote(uri, pdf.name)
                com.quadrant.core.data.PdfTool.ADD_TEXT -> addTextPdf = pdf
                com.quadrant.core.data.PdfTool.REDACT -> redactPdf = pdf
                com.quadrant.core.data.PdfTool.WATERMARK -> watermarkPdf = pdf
                com.quadrant.core.data.PdfTool.CROP -> cropPdf = pdf
                com.quadrant.core.data.PdfTool.ORGANISE, com.quadrant.core.data.PdfTool.REMOVE,
                com.quadrant.core.data.PdfTool.EXTRACT, com.quadrant.core.data.PdfTool.ROTATE -> pageJob = PageJob(pdf, tool)
                com.quadrant.core.data.PdfTool.OCR -> runPdf("Reading the pages…", "That PDF couldn't be read") {
                    val (f, words) = com.quadrant.app.data.PdfOps.makeSearchable(context, uri, base) { p, n -> pdfBusy = "Reading page $p of $n…" }
                    f to if (words == 0) "No words were found to make searchable. Saved a copy to Files" else "Searchable copy saved to Files"
                }
                com.quadrant.core.data.PdfTool.REPAIR -> runPdf("Repairing…", "Nothing in that PDF could be read") {
                    val (f, whole) = com.quadrant.app.data.PdfOps.repair(context, uri, base)
                    f to if (whole) "Repaired and saved to Files" else "Rebuilt from what could be read, as pictures of the pages. Saved to Files"
                }
                com.quadrant.core.data.PdfTool.TO_PICTURES -> scope.launch {
                    pdfBusy = "Drawing the pages…"
                    val made = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching {
                            com.quadrant.app.data.PdfOps.toPictures(context, uri, base) { p, n -> pdfBusy = "Drawing page $p of $n…" }.mapNotNull { f ->
                                com.quadrant.app.data.Attachments.importFile(context, Uri.fromFile(f), f.name, "")
                            }
                        }.getOrDefault(emptyList())
                    }
                    pdfBusy = null
                    made.forEach { repo.addFile(it) }
                    if (made.isEmpty()) say("That PDF couldn't be drawn") else { Sfx.play(Sound.DONE); say("${made.size} picture${if (made.size == 1) "" else "s"} saved to Files") }
                }
                else -> optionJob = OptionJob(pdf, tool)
            }
        }
    }
    val pdfPickFor = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val tool = pendingTool ?: return@rememberLauncherForActivityResult
        pendingTool = null
        if (uri != null) onPdfPicked(tool, uri)
    }
    fun pickPdfFor(tool: com.quadrant.core.data.PdfTool) {
        pendingTool = tool
        runCatching { pdfPickFor.launch(arrayOf("application/pdf")) }.onFailure { say("No file picker on this phone") }
    }
    fun runOption(job: OptionJob, choice: PdfChoice) {
        val uri = job.pdf.uri
        val base = job.pdf.name.substringBeforeLast('.').ifBlank { "Document" }
        val ops = com.quadrant.app.data.PdfOps
        when (choice) {
            is PdfChoice.Compress -> runPdf("Compressing…", "That PDF couldn't be compressed") {
                val before = sizeOf(uri)
                val f = ops.compress(context, uri, base, choice.level)
                f to if (before > 0 && f.length() < before * 0.97) "Compressed from ${com.quadrant.core.data.sizeWords(before)} to ${com.quadrant.core.data.sizeWords(f.length())}. Saved to Files"
                else "It was already about as small as it gets (${com.quadrant.core.data.sizeWords(f.length())}). Saved a copy to Files"
            }
            is PdfChoice.Numbers -> runPdf("Numbering the pages…", "That PDF couldn't be numbered") {
                ops.pageNumbers(context, uri, base, choice.spot, choice.startAt, choice.ofTotal) to "Numbered and saved to Files"
            }
            is PdfChoice.Watermark -> runPdf("Stamping…", "That PDF couldn't be stamped") {
                ops.watermark(context, uri, base, choice.text, choice.opacity, choice.slant) to "Watermarked and saved to Files"
            }
            is PdfChoice.Crop -> runPdf("Cropping…", "That PDF couldn't be cropped") {
                ops.crop(context, uri, base, choice.fraction) to "Cropped and saved to Files"
            }
            is PdfChoice.Password -> if (job.tool == com.quadrant.core.data.PdfTool.PROTECT) {
                runPdf("Locking…", "That PDF couldn't be locked") { ops.protect(context, uri, base, choice.value) to "Locked with your password and saved to Files" }
            } else scope.launch {
                pdfBusy = "Unlocking…"
                val got = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { ops.unlock(context, uri, base, choice.value) } }
                pdfBusy = null
                got.onSuccess { keepPdf(it, "Unlocked and saved to Files") }
                    .onFailure { e -> if (e is com.quadrant.app.data.PdfOps.Locked) { say("That password isn't right"); optionJob = job } else say("That PDF couldn't be unlocked") }
            }
        }
    }

    val importTaskFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val found = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                textOf(uri)?.let { com.quadrant.core.data.Importers.tasksFromFile(nameOf(uri), it) }.orEmpty()
            }
            review(com.quadrant.core.data.Importers.Found(tasks = found), "tasks")
        }
    }
    val importNoteFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            // A PDF is read page by page into a note of its own; everything else is text.
            val (pdfs, texts) = uris.partition { u -> nameOf(u).lowercase().endsWith(".pdf") || contentResolverProvider().getType(u) == "application/pdf" }
            pdfs.forEach { u -> pdfToNote(u, nameOf(u)) }
            if (texts.isEmpty()) return@launch
            val found = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                texts.flatMap { u -> textOf(u)?.let { com.quadrant.core.data.Importers.notesFromFile(nameOf(u), it) }.orEmpty() }
            }
            review(com.quadrant.core.data.Importers.Found(notes = found), "notes")
        }
    }
    // A picture: read on the phone, then a list of tasks or a note.
    var pictureFor by remember { mutableStateOf("tasks") }
    fun readPicture(uri: Uri) {
        say("Reading the picture…")
        scope.launch {
            val read = com.quadrant.app.data.TextReader.read(context, uri)
            val r = read.getOrNull()
            if (r == null || r.text.isBlank()) {
                val why = read.exceptionOrNull()?.message.orEmpty()
                say(if (why.contains("download", true) || why.contains("unavailable", true)) "The text reader is still getting ready on this phone. Try again in a minute" else "No words found in that picture")
                return@launch
            }
            val found = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                if (pictureFor == "tasks") com.quadrant.core.data.Importers.Found(tasks = com.quadrant.core.data.Importers.tasksFromLines(r.items))
                else com.quadrant.core.data.Importers.Found(notes = listOfNotNull(com.quadrant.core.data.Importers.noteFromText(r.text, "Note from a picture")))
            }
            review(found, pictureFor)
        }
    }
    val pickPicture = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? -> if (uri != null) readPicture(uri) }
    var importPhotoUri by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Uri?>(null) }
    val importCamera = com.quadrant.app.ui.rememberTakePhoto(onFail = { say(it) }) { taken ->
        val uri = importPhotoUri ?: return@rememberTakePhoto
        importPhotoUri = null
        if (taken) readPicture(uri)
    }
    fun startImport(source: ImportSource) {
        when (source) {
            ImportSource.TASK_FILE -> importTaskFile.launch(arrayOf("text/*", "application/json", "application/octet-stream", "*/*"))
            ImportSource.NOTE_FILE -> importNoteFiles.launch(arrayOf("text/*", "application/json", "application/xml", "application/octet-stream", "*/*"))
            ImportSource.TASK_PICTURE, ImportSource.NOTE_PICTURE -> {
                pictureFor = if (source == ImportSource.TASK_PICTURE) "tasks" else "notes"
                pickPicture.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            ImportSource.TASK_CAMERA, ImportSource.NOTE_CAMERA -> {
                pictureFor = if (source == ImportSource.TASK_CAMERA) "tasks" else "notes"
                val file = java.io.File(context.cacheDir, "import-${nowMillis()}.jpg")
                val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                importPhotoUri = uri
                importCamera(uri)
            }
            ImportSource.CALENDAR -> importIcs.launch(arrayOf("text/calendar", "application/octet-stream", "*/*"))
            ImportSource.SCHEDULE -> openSchedule("", false)
        }
    }

    val exportNotes = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { contentResolverProvider().openOutputStream(uri)!!.use { it.write(NotesFile.export(notes).toByteArray()) } }.isSuccess
            }
            say(if (ok) "Notes exported" else "That file couldn't be written. Nothing was exported.")
        }
    }

    // Recordings in and out (7.0.7, the user). One brought in is heard on this phone by Quado's own
    // ears and written up as a voice note with the recording kept; out, every voice note's recording
    // goes into one zip. Locked notes stay out of the zip: their recordings are sealed.
    var hearing by remember { mutableStateOf<String?>(null) }
    var hearingProgress by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var hearingCancel by remember { mutableStateOf(false) }
    val importRecording = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val name = runCatching {
            contentResolverProvider().query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: "Recording"
        hearingCancel = false
        hearingProgress = 0f
        hearing = name.substringBeforeLast('.')
        scope.launch {
            val tmp = java.io.File(context.cacheDir, "import-${nowMillis()}." + name.substringAfterLast('.', "m4a"))
            val heard = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    contentResolverProvider().openInputStream(uri)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                    var shown = 0f
                    com.quadrant.app.assist.AudioImport.hear(context, tmp, progress = { p -> if (p - shown >= 0.01f || p >= 1f) { shown = p; hearingProgress = p } }, cancelled = { hearingCancel })
                }
            }
            val got = heard.getOrNull()
            if (got == null) {
                tmp.delete()
                hearing = null
                say(if (hearingCancel) "Stopped. Nothing was added." else "That recording couldn't be read. Try an MP3, M4A, WAV or OGG file.")
                return@launch
            }
            val today = LocalDate.now()
            val minutes = got.seconds / 60
            val note = if (got.words.isNotBlank()) com.quadrant.core.assist.Listen.organise(com.quadrant.core.assist.ListenMode.VOICE_NOTE, got.words, today, minutes).note!!
            else com.quadrant.core.data.Note(
                title = name.substringBeforeLast('.').ifBlank { "Recording" },
                body = "> Voice note · ${Dates.prettyIsoLong(today.toString())} · ${if (minutes < 1) "under a minute" else "$minutes min"}\n\n" +
                    if (!got.listened) "Quado writes up recordings in English on this phone. This one is kept as it is." else "Quado couldn't make out any words in this recording.",
            )
            val id = repo.addNote(note.title, note.body)
            if (id.isBlank()) { tmp.delete(); hearing = null; say("No room for more this week"); return@launch }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.quadrant.app.data.Attachments.importRecording(context, id, tmp, name) }?.let { repo.addAttachment(id, it) }
            tmp.delete()
            hearing = null
            Sfx.play(Sound.ADD)
            say("Saved to Notes")
            openNoteId = id
        }
    }
    val exportRecordings = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val count = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    var n = 0
                    val used = mutableSetOf<String>()
                    contentResolverProvider().openOutputStream(uri)!!.use { os ->
                        java.util.zip.ZipOutputStream(os).use { zip ->
                            notes.filter { it.lock.isBlank() && it.trashedAt == 0L }.forEach { note ->
                                note.attachments.filter { it.isAudio }.forEach { a ->
                                    val f = com.quadrant.app.data.Attachments.file(context, note.id, a.name)
                                    if (!f.isFile) return@forEach
                                    val base = (note.title.ifBlank { a.label.ifBlank { "Recording" } }).replace(":", "").replace(Regex("""[/\\*?"<>|]"""), " ").replace(Regex("""\s+"""), " ").take(80).trim()
                                    val ext = a.name.substringAfterLast('.', "wav")
                                    var entry = "$base.$ext"
                                    var k = 2
                                    while (!used.add(entry.lowercase())) entry = "$base ${k++}.$ext"
                                    zip.putNextEntry(java.util.zip.ZipEntry(entry))
                                    f.inputStream().use { it.copyTo(zip) }
                                    zip.closeEntry()
                                    n++
                                }
                            }
                        }
                    }
                    n
                }.getOrNull()
            }
            say(when (count) { null -> "That file couldn't be written. Nothing was exported."; 1 -> "1 recording exported"; else -> "$count recordings exported" })
        }
    }

    // Backup password flow: ask before creating (when encryption is on) and after picking an
    // encrypted file to restore. The password only lives in this state while the dialog is up.
    var backupPassword by remember { mutableStateOf<String?>(null) }
    var passwordAsk by remember { mutableStateOf<PasswordAsk?>(null) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var safetyAt by remember { mutableStateOf(Backup.latestSafety(context)?.lastModified()) }

    suspend fun restoreJson(json: String): Boolean {
        // Safety copy first, so a bad file can always be undone.
        runCatching { Backup.writeSafety(context, repo.exportAll(includeSettings = true)) }
        safetyAt = Backup.latestSafety(context)?.lastModified()
        return repo.importAll(json)
    }

    // ---- Note attachments: images, PDFs and the document scanner ----
    var attachTarget by remember { mutableStateOf<String?>(null) }   // note id awaiting a file
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        val id = attachTarget ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val att = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.quadrant.app.data.Attachments.importImage(context, id, uri, com.quadrant.core.data.ImageMode.fromKey(settings.imageMode))
            }
            if (att != null) { repo.addAttachment(id, att); say("Image added") } else say("Couldn't read that image")
        }
    }
    val pickPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val id = attachTarget ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val label = runCatching {
                contentResolverProvider().query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull().orEmpty()
            val att = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.quadrant.app.data.Attachments.importPdf(context, id, uri, label) }
            if (att != null) { repo.addAttachment(id, att); say("PDF added") } else say("Couldn't read that file")
        }
    }
    // The scanner is the app's own (ui/ScanScreen.kt): no Play services, nothing leaves the phone.
    var scanJob by remember { mutableStateOf<ScanJob?>(null) }
    fun startScan(noteId: String) { scanJob = ScanJob(noteId) }

    // Found for you (2026-11-29): offers read from notifications, and whether the system allows it.
    val foundContent = remember(repo) { com.quadrant.core.data.Content(repo.asStore()) }
    val finds by foundContent.finds.collectAsStateWithLifecycle(initialValue = emptyList())
    var foundOpen by remember { mutableStateOf(false) }
    var noticeAccess by remember { mutableStateOf(com.quadrant.app.notify.FoundListener.allowed(context)) }
    LaunchedEffect(inSight) { if (inSight) noticeAccess = com.quadrant.app.notify.FoundListener.allowed(context) }
    // A modest phone starts with minimal motion (2026-11-29, light devices); Settings can turn it up.
    LaunchedEffect(Unit) {
        val am = context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mem = android.app.ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val light = am.isLowRamDevice || com.quadrant.core.data.DeviceBudget.light(mem.totalMem / 1_048_576, Runtime.getRuntime().availableProcessors(), phone = true)
        if (light && !repo.settingsNow().onboarded) repo.setAnimations(com.quadrant.core.data.AnimationLevel.MINIMAL)
    }
    // Quado's model ships in the APK and is unpacked once, in the background, on first launch.
    var quadoReady by remember { mutableStateOf(com.quadrant.app.assist.LocalModel.isReady(context)) }
    LaunchedEffect(inSight) {
        // A failed unpack (low storage) is tried again, so the ready light under Quado's box can't
        // stick on "getting ready" for the whole session (review, 7.6.2). Only while the app is in
        // sight, and further apart each time, so a full phone isn't kept busy copying (7.6.10).
        var wait = 30_000L
        // A phone under 6 GB keeps Quado on words alone: the model needs about a gigabyte while it
        // runs, and copying it out costs 555 MB of storage (2026-11-29, light devices).
        val mem = android.app.ActivityManager.MemoryInfo().also { (context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(it) }
        // Words only for good (light phone, or one that can't run the model): Quado is as ready as it will
        // be, so say ready rather than "getting ready" forever (7.18.3 play test).
        if (!com.quadrant.core.data.DeviceBudget.modelUnasked(mem.totalMem / 1_048_576, phone = true) || !com.quadrant.app.assist.LlamaNative.available) {
            quadoReady = true; return@LaunchedEffect
        }
        while (!quadoReady && inSight) {
            quadoReady = com.quadrant.app.assist.LocalModel.ensureUnpacked(context)
            if (!quadoReady) { kotlinx.coroutines.delay(wait); wait = (wait * 2).coerceAtMost(10 * 60_000L) }
        }
    }

    val exportBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        val pw = backupPassword
        backupPassword = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val json = repo.exportAll(includeSettings = settings.backupIncludeSettings)
            // Deriving the key from the password takes a moment; off the main thread, the screen keeps moving.
            val payload = if (pw != null) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { Backup.encrypt(json, pw.toCharArray()) } else json
            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { contentResolverProvider().openOutputStream(uri)?.use { Backup.writeZip(context, payload, it) } }.isSuccess
            }
            say(if (!ok) "Couldn't write the backup" else if (pw != null) "Encrypted backup saved" else "Backup saved")
        }
    }
    val importBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            // Zips (with attachments) and the older plain JSON files both restore.
            val text = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val head = ByteArray(2).also { b -> contentResolverProvider().openInputStream(uri)!!.use { it.read(b) } }
                    if (Backup.looksLikeZip(head)) contentResolverProvider().openInputStream(uri)!!.use { Backup.readZip(context, it) }
                    else contentResolverProvider().openInputStream(uri)!!.bufferedReader().use { it.readText() }
                }.getOrNull()
            }
            when {
                text == null -> say("Couldn't read that file")
                Backup.isEncrypted(text) -> { passwordError = null; passwordAsk = PasswordAsk.Restore(text) }
                else -> say(if (restoreJson(text)) "Backup restored" else "That file isn't a Quado backup")
            }
        }
    }

    LaunchedEffect(Unit) { repo.repairDuplicates(); repo.purgeTrash() }

    LaunchedEffect(banner) {
        if (banner != null) { delay(if (bannerUndo != null) 5000 else 2200); banner = null; bannerUndo = null }
    }

    fun undoTask(task: Task): () -> Unit = { Sfx.play(Sound.UNDO); scope.launch { repo.restoreTask(task) }; banner = null; bannerUndo = null }
    fun undoEvent(ev: Event): () -> Unit = { Sfx.play(Sound.UNDO); scope.launch { repo.restoreEvent(ev) }; banner = null; bannerUndo = null }
    fun undoNote(n: Note): () -> Unit = { Sfx.play(Sound.UNDO); scope.launch { repo.restoreNote(n) }; banner = null; bannerUndo = null }
    fun undoing(block: suspend () -> Unit): () -> Unit = { Sfx.play(Sound.UNDO); scope.launch { block() }; banner = null; bannerUndo = null }

    // ---- A calendar file opened from an email (7.1.0) ----
    // Quado opens on the calendar, says what the file holds and what an invitation keeps (unless
    // the person said not to ask), then adds it, moves it or takes it off, with Undo, and opens
    // the day it lands on so it can be seen.
    var icsAsk by remember { mutableStateOf<Pair<com.quadrant.core.ics.IcsMerge.Plan, Boolean>?>(null) }
    fun applyIcs(plan: com.quadrant.core.ics.IcsMerge.Plan) {
        scope.launch {
            val n = if (plan.added.isNotEmpty()) repo.addEvents(plan.added) else 0
            val addedNow = plan.added.take(n)
            plan.updated.forEach { (before, after) -> repo.perform(Suggestion.UpdateEvent(before, after, "From a calendar file")) }
            if (plan.removed.isNotEmpty()) repo.trashEvents(plan.removed.map { it.id }.toSet())
            plan.linked.forEach { repo.updateEvent(it) }
            Sfx.play(Sound.ADD)
            // During onboarding (its import step) the person stays where they are.
            if (settings.onboarded) {
                pager.animateScrollToPage(pageFor(Tab.CALENDAR))
                plan.firstDate?.let { d -> daySheetDate = com.quadrant.core.time.Dates.parseIso(d) }
            }
            val line = com.quadrant.core.ics.IcsMerge.doneLine(plan, n)
            say(line, undoing {
                if (addedNow.isNotEmpty()) repo.deleteEventsForever(addedNow.map { it.id }.toSet())
                plan.updated.forEach { (before, after) -> repo.perform(Suggestion.UpdateEvent(after, before, "Undone")) }
                plan.removed.forEach { repo.restoreEvent(it) }
            })
        }
    }
    // Keyed on what's waiting; the work itself runs in the screen's scope, because taking the file
    // off the queue changes the keys and would otherwise cancel this halfway (the review's finding).
    LaunchedEffect(incomingIcs, pickedIcs, settings.onboarded, appLocked, icsAsk == null) {
        val picked = pickedIcs
        val text = picked ?: incomingIcs ?: return@LaunchedEffect
        // Onboarding and the app lock come first; a file opened from an email waits for both.
        // One question at a time: the next file waits until this one is answered.
        if (picked == null && (!settings.onboarded || appLocked || icsAsk != null)) return@LaunchedEffect
        if (picked != null) pickedIcs = null else onIcsTaken()
        val onboarded = settings.onboarded
        val ask = settings.icsNotice && picked == null
        val usual = settings.defaultReminderMin
        scope.launch {
            val invite = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { com.quadrant.core.ics.Ics.read(text) }
            if (invite.events.isEmpty() && invite.cancelled.isEmpty() && invite.skipped.isEmpty()) { say("No events found in that file"); return@launch }
            val plan = com.quadrant.core.ics.IcsMerge.plan(invite, repo.eventsNow(), usual)
            if (plan.isEmpty) {
                // Already here, exactly as the file has it: show it rather than add a second copy.
                plan.linked.forEach { repo.updateEvent(it) }
                if (onboarded) {
                    pager.animateScrollToPage(pageFor(Tab.CALENDAR))
                    plan.firstDate?.let { d -> daySheetDate = com.quadrant.core.time.Dates.parseIso(d) }
                }
                say(if (plan.unchanged.size == 1) "Already in your calendar" else "These are already in your calendar")
                return@launch
            }
            if (ask) icsAsk = plan to invite.invitation else applyIcs(plan)
        }
    }

    /** Hands something to whatever the person shares things with. */
    fun shareText(title: String, body: String) {
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_SUBJECT, title)
            putExtra(android.content.Intent.EXTRA_TEXT, body)
        }
        runCatching { context.startActivity(android.content.Intent.createChooser(intent, "Share")) }
            .onFailure { say("Nothing on this phone to share with") }
    }

    fun requestDelete(task: Task): Boolean =
        if (settings.confirmDelete) { Sfx.play(Sound.OPEN); pendingDelete = task; false }
        else { Sfx.play(Sound.DELETE); scope.launch { repo.deleteTask(task.id) }; say("Task deleted", undoTask(task)); true }

    // Events honour the same "confirm before deleting" setting as tasks — swipe or long press.
    /** Returns true when the event was removed straight away (so a swiped row may slide off). */
    fun requestDeleteEvent(ev: Event): Boolean {
        // A series is a question (this one? all?), never a straight delete.
        val stored = events.firstOrNull { it.id == ev.id }
        if (stored != null && Repeat.fromKey(stored.repeat) != Repeat.NONE) { pendingSeriesDelete = ev; return false }
        return if (settings.confirmDelete) { Sfx.play(Sound.OPEN); pendingDeleteEvent = ev; false }
        else { Sfx.play(Sound.DELETE); scope.launch { repo.deleteEvent(ev.id) }; say("Event deleted", undoEvent(ev)); true }
    }

    fun openEvent(ev: Event) {
        if (ev.isGenerated) { generatedEvent = ev; return }
        // Occurrences carry the series id; edit the stored event, but remember which day was tapped.
        openOccurrence = ev.date
        editingEvent = events.firstOrNull { it.id == ev.id } ?: ev
        eventSheetOpen = true
    }

    val calendarActions = CalendarActions(
        onImport = { importIcs.launch(arrayOf("text/calendar", "application/octet-stream", "*/*")) },
        onExport = { ids -> exportCalendarIds = ids; exportIcs.launch("Quado calendar.ics") },
        onNewCalendar = { calendarDialog = true to null },
        onAdd = { date, time -> editingEvent = null; eventDate = date ?: LocalDate.now(); eventTime = time; eventSheetOpen = true },
        onOpen = ::openEvent,
        onDelete = ::requestDeleteEvent,
        onViewChange = { v -> scope.launch { repo.setCalendarView(v) } },
        onOpenDay = { d -> daySheetDate = d },
        onBlock = { t, d, time ->
            // Time blocking: the task gets the day and time, and a linked event keeps step.
            Sfx.play(Sound.ADD)
            val before = t
            scope.launch { repo.saveTaskWithCalendar(t.copy(dueDate = d.toString(), dueTime = time, durationMin = t.durationMin.takeIf { it > 0 } ?: 60), linkToCalendar = true) }
            say("“${t.text}” blocked for ${Dates.weekdayShort(d).take(3)} ${Dates.timeShort(time)}", undo = {
                scope.launch {
                    repo.tasksNow().firstOrNull { it.id == before.id }?.let { now ->
                        // A block made the event: it goes. The task had one already: it goes back with the task (7.6.10).
                        if (now.linkedEventId.isNotBlank() && before.linkedEventId.isBlank()) { repo.deleteEventsForever(setOf(now.linkedEventId)); repo.updateTask(before) }
                        else if (before.linkedEventId.isNotBlank()) repo.saveTaskWithCalendar(before, linkToCalendar = true)
                        else repo.updateTask(before)
                    }
                }
                banner = null; bannerUndo = null
            })
        },
    )

    /** Quado (or a chip) asking to go somewhere in the app. */
    fun openPlace(place: com.quadrant.core.assist.AppControl.Place) {
        fun tab(t: Tab) { scope.launch { pager.animateScrollToPage(pageFor(t)) } }
        fun settingsAt(key: String) { settingsJump = key; tab(Tab.SETTINGS) }
        when (place) {
            com.quadrant.core.assist.AppControl.Place.MATRIX -> tab(Tab.MATRIX)
            com.quadrant.core.assist.AppControl.Place.CALENDAR -> tab(Tab.CALENDAR)
            com.quadrant.core.assist.AppControl.Place.NOTES -> tab(Tab.NOTES)
            com.quadrant.core.assist.AppControl.Place.QUADO -> tab(Tab.ASSISTANT)
            com.quadrant.core.assist.AppControl.Place.SETTINGS -> tab(Tab.SETTINGS)
            com.quadrant.core.assist.AppControl.Place.COMPLETED -> completedOpen = true
            com.quadrant.core.assist.AppControl.Place.PERFORMANCE -> settingsAt("performance")
            com.quadrant.core.assist.AppControl.Place.PDF_TOOLS -> pdfToolsOpen = true
            com.quadrant.core.assist.AppControl.Place.PLAN -> settingsAt("plans")
            com.quadrant.core.assist.AppControl.Place.SYNC -> settingsAt("sync")
            com.quadrant.core.assist.AppControl.Place.BACKUP -> settingsAt("privacy")
            com.quadrant.core.assist.AppControl.Place.GUIDE -> settingsAt("help")
            com.quadrant.core.assist.AppControl.Place.TUTORIAL -> scope.launch { repo.setSeenTutorial(false) }
            com.quadrant.core.assist.AppControl.Place.FOCUS -> { focusTask = null; focusOpen = true }
            com.quadrant.core.assist.AppControl.Place.LIST -> listOpen = true
            com.quadrant.core.assist.AppControl.Place.SCHEDULE -> openSchedule("", false)
            com.quadrant.core.assist.AppControl.Place.CHATS -> { tab(Tab.ASSISTANT); quadoChats++ }
            com.quadrant.core.assist.AppControl.Place.LISTEN -> listenKind = ListenKind.LECTURE
            com.quadrant.core.assist.AppControl.Place.HABITS -> habitsOpen = true
            com.quadrant.core.assist.AppControl.Place.TEMPLATES -> templatesOpen = true
            com.quadrant.core.assist.AppControl.Place.VAULT -> vaultOpen = true // AppControl refuses this place on plans without the vault
            com.quadrant.core.assist.AppControl.Place.REVIEW -> reviewShown = com.quadrant.core.data.WeeklyReview.build(tasks, events, habits, stats)
            com.quadrant.core.assist.AppControl.Place.TOMORROW -> tomorrowOpen = true
            com.quadrant.core.assist.AppControl.Place.SCAN -> scanAsked++
        }
    }

    fun acceptSuggestion(sug: Suggestion) {
        if (sug is Suggestion.OpenPlace) { Sfx.play(Sound.OPEN); openPlace(sug.place); return }
        val wantsReminder = (sug is Suggestion.NewTask && sug.task.reminderMin != Reminder.NONE) ||
            (sug is Suggestion.NewEvent && sug.event.reminderMin != Reminder.NONE)
        if (wantsReminder) ensureNotificationPermission()
        Sfx.play(if (sug is Suggestion.CompleteTask) Sound.DONE else if (sug is Suggestion.DeleteTask || sug is Suggestion.DeleteEvent || sug is Suggestion.DeleteNote) Sound.DELETE else Sound.ADD)
        scope.launch { say(repo.perform(sug)) }
    }

    val imeVisible = WindowInsets.isImeVisible
    val focusRunning = settings.focusEndAt > nowMillis()
    val lines = com.quadrant.core.assist.Greetings.forNow(settings.userName, tasks, events, currentStreak(stats.activeDays))
    val greeting: String? = lines.headline


    // Sync: what the last round did, and the two triggers that start one.
    val syncContent = remember(repo) { com.quadrant.core.data.Content(repo.asStore()) }
    // Goals (7.21.0): Quado and the Brief read them through Goals.live.
    val goals by repo.shared.goals.collectAsStateWithLifecycle(initialValue = emptyList())
    LaunchedEffect(goals) { com.quadrant.core.data.Goals.live = goals }
    val lastSync by syncContent.syncState.collectAsStateWithLifecycle(initialValue = null)
    // A key that lapses stops server sync at the engine, not only in the settings screen.
    // Through Quado on every plan (device limits on the server), the person's own server Ultra.
    val serverSync = com.quadrant.core.sync.Cloud.serverReady(settings)
    LaunchedEffect(serverSync, settings.syncOnStart) {
        if (serverSync && settings.syncOnStart) {
            val outcome = com.quadrant.app.data.SyncRunner.run(context, repo, settings)
            if (!outcome.ok && outcome.message.isNotBlank()) say(outcome.message)
        }
    }
    // A change settles for a few seconds before it travels, so a burst of edits is one round.
    // Keyed on what changed, not how many there are: a tick, a rename or a move must travel too.
    val changeStamp = tasks.size.toLong() + events.size + notes.size +
        (tasks.maxOfOrNull { it.updatedAt } ?: 0L) + (events.maxOfOrNull { it.updatedAt } ?: 0L) + (notes.maxOfOrNull { it.updatedAt } ?: 0L)
    LaunchedEffect(changeStamp, serverSync, settings.syncOnChange) {
        if (!serverSync || !settings.syncOnChange) return@LaunchedEffect
        delay(2_000)
        com.quadrant.app.data.SyncRunner.run(context, repo, repo.settingsNow())
    }
    LaunchedEffect(settings.syncEveryMinutes, settings.syncCloud, serverSync, inSight) {
        // Through Quado, a light check every 30 seconds while in sight (2026-11-28, the user: "there is
        // no active syncing"), and one the moment the app comes into sight. A check that finds nothing
        // new uploads nothing. Their own server keeps the person's interval.
        // Every 5 seconds through Quado (2026-11-29, the user: "every 5 seconds"); each check reads one
        // database row on the server and never R2, and a failure backs off to a minute.
        // Every 5 seconds, battery saver or not (2026-11-29, the user: "get rid of this").
        val every = if (settings.syncCloud) 5_000L else settings.syncEveryMinutes.takeIf { it > 0 }?.let { it * 60_000L } ?: 0L
        // Timed rounds run while the app is in sight; a change made meanwhile still travels on its own.
        if (!serverSync || every <= 0 || !inSight) return@LaunchedEffect
        var misses = 0
        while (true) {
            // Read fresh each round: a new address, password or WiFi only switch applies at once.
            val ok = com.quadrant.app.data.SyncRunner.run(context, repo, repo.settingsNow(), quiet = true).ok
            misses = if (ok) 0 else (misses + 1).coerceAtMost(4)
            delay((every shl misses).coerceAtMost(60_000L).coerceAtLeast(every))
        }
    }

    var nudge by remember { mutableStateOf<com.quadrant.core.data.Feature?>(null) }
    // Quick scan (7.5.0): the scanner at once, or the plan card when the plan hasn't got it.
    fun quickScan(folder: String = "") {
        // From Quado's box the keyboard would stay up over the scanner.
        focusManager.clearFocus(); keyboard?.hide(); com.quadrant.app.ui.dropKeyboard(context)
        if (keyPlan.has(com.quadrant.core.data.Feature.SCAN)) scanJob = ScanJob(null, folder, session = true)
        else nudge = com.quadrant.core.data.Feature.SCAN
    }
    LaunchedEffect(scanAsked) { if (scanAsked > 0) quickScan() }
    // The sounds follow the setting, and every screen reaches them the same way.
    Sfx.enabled = settings.soundEnabled
    androidx.compose.runtime.CompositionLocalProvider(
        // The plan comes from the key, never Settings.plan (CLAUDE.md).
        LocalPlan provides keyPlan,
        LocalNudge provides { f -> nudge = f },
        LocalSfx provides { sound -> Sfx.play(sound) },
        // The shared screens' maps, files and voice note player (Phase B).
        LocalPlatform provides remember(context) { PhonePlatform(context) },
        LocalAudioRow provides { id, att, editable, onRemove -> com.quadrant.app.ui.AudioRow(id, att, editable, onRemove) },
        LocalAttachmentUi provides PhoneAttachmentUi,
        // Quado's shared chat: the phone's model, chats, voice and text box (Phase B).
        LocalQuadoHost provides remember(context) { com.quadrant.app.ui.AndroidQuadoHost(context) },
        // A long press anywhere can hand a note, task or event to Quado.
        com.quadrant.ui.LocalAskQuado provides { token ->
            openNoteId = null
            daySheetDate = null
            quadoPending = token
            scope.launch { pager.animateScrollToPage(pageFor(Tab.ASSISTANT)) }
        },
    ) {
    PageBackground {
        // Nav bar + keyboard insets are handled once here; pages only pad for the status bar.
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                AppPages(
                    pager = pager,
                    // The tour walks the pages itself; a stray swipe mid tour would leave it pointing at nothing.
                    userScrollEnabled = !(settings.onboarded && !settings.seenTutorial),
                    key = { pageKey(it) },
                ) { page ->
                        when (pages[page]) {
                            Tab.MATRIX -> MatrixScreen(
                                tasks = tasks,
                                carry = LocalDate.now().let { d -> if (com.quadrant.core.data.Gentle.asksToday(settings, tasks, d)) com.quadrant.core.data.Gentle.carried(tasks, d) else emptyList() },
                                onCarry = { bring ->
                                    val today = LocalDate.now()
                                    val moving = if (bring) com.quadrant.core.data.Gentle.carried(tasks, today) else emptyList()
                                    scope.launch {
                                        repo.applySetting("carryAskedOn", today.toString())
                                        moving.forEach { repo.delayTask(it.id, today.toString()) }
                                    }
                                },
                                found = if (settings.readNotifications && noticeAccess) finds.count { it.status == "new" } else 0,
                                onFound = { foundOpen = true },
                                onQuickAdd = { text, q ->
                                    Sfx.play(Sound.ADD)
                                    // Read the way Quado reads it ("Dentist Friday 3pm" keeps its day and time), in the box it was typed into.
                                    val read = (com.quadrant.core.assist.Quado.quick(text, LocalDate.now(), "task")?.suggestion as? com.quadrant.core.assist.Suggestion.NewTask)?.task
                                    scope.launch { repo.addTask(read?.copy(quadrant = q) ?: Task(text = text, quadrant = q)) }
                                },
                                onToggle = { id ->
                                    // The tick sounds like finishing; un-ticking is just a tap.
                                    val finishing = tasks.firstOrNull { it.id == id }?.done == false
                                    Sfx.play(if (finishing) Sound.DONE else Sound.TAP)
                                    scope.launch { repo.toggleTask(id) }
                                    // A mis-tap shouldn't need hunting down in the Completed list.
                                    if (finishing) say("Done", undo = undoing { repo.toggleTask(id) })
                                },
                                onNew = { editingTask = null; taskSheetOpen = true },
                                onEdit = { t -> editingTask = t; taskSheetOpen = true },
                                onDeleteRequest = ::requestDelete,
                                onShowDone = { completedOpen = true },
                                onFocus = { focusTask = null; focusOpen = true },
                                onMoveQuadrant = { task, q ->
                                    scope.launch { repo.moveTask(task.id, q) }
                                    say("Moved to ${com.quadrant.core.data.boxName(q)}")
                                },
                                focusRunning = focusRunning,
                                greeting = greeting,
                                mode = settings.matrixMode,
                                onMode = { m -> scope.launch { repo.setMatrixMode(m) } },
                                onOpenDay = { d -> calendarJump = d; scope.launch { pager.animateScrollToPage(pageFor(Tab.CALENDAR)) } },
                                onDelay = { t -> delayTask = t },
                                habitsToday = habits.filter { it.isFor(LocalDate.now()) }.let { h -> h.count { it.doneOn(LocalDate.now()) } to h.size },
                                onHabits = { habitsOpen = true },
                            )
                            Tab.CALENDAR -> CalendarScreen(
                                source = source,
                                view = CalendarView.fromKey(settings.calendarView),
                                nowHHMM = nowHHMM,
                                calendars = calendars,
                                jumpTo = calendarJump,
                                onJumped = { calendarJump = null },
                                actions = calendarActions,
                                tasks = tasks,
                            )
                            Tab.NOTES -> NotesScreen(
                                notes = notes,
                                view = NotesView.fromKey(settings.notesView),
                                trashKeepDays = settings.trashKeepDays,
                                trashedTasks = trashedTasks,
                                trashedEvents = trashedEvents,
                                actions = NotesActions(
                                    onImport = { startImport(ImportSource.NOTE_FILE) },
                                    onExport = { exportNotes.launch("Quado notes.md") },
                                    onReorder = { ids -> scope.launch { repo.reorderNotes(ids) } },
                                    onAdd = { folder -> Sfx.play(Sound.ADD); scope.launch { repo.addNote(folder = folder).takeIf { it.isNotBlank() }?.let { openNoteId = it } } },
                                    onOpen = { n -> openNote(n) },
                                    onDelete = { n -> scope.launch { repo.deleteNote(n.id) }; say("Note moved to trash", undoNote(n)) },
                                    onPin = { n, p -> scope.launch { repo.setNotePinned(n.id, p) } },
                                    onColor = { n, c -> scope.launch { repo.setNoteColor(n.id, c.key) } },
                                    onViewChange = { v -> scope.launch { repo.setNotesView(v) } },
                                    onBulk = { action, ids ->
                                        val n = ids.size
                                        val noun = if (n == 1) "note" else "notes"
                                        scope.launch {
                                            when (action) {
                                                is BulkAction.Pin -> { repo.setNotesPinned(ids, action.pinned); say(if (action.pinned) "Pinned $n $noun" else "Unpinned $n $noun") }
                                                is BulkAction.Colour -> { repo.setNotesColor(ids, action.color.key); say("Colour set") }
                                                is BulkAction.Archive -> { repo.setNotesArchived(ids, action.archived); say(if (action.archived) "Archived $n $noun" else "Unarchived $n $noun") }
                                                is BulkAction.Folder -> {
                                                    val was = notes.filter { it.id in ids }.associate { it.id to it.folder }
                                                    repo.setNotesFolder(ids, action.name)
                                                    say(if (action.name.isBlank()) "Removed from folder" else "Moved to ${com.quadrant.core.data.Folders.name(action.name)}",
                                                        undo = undoing { was.forEach { (id, f) -> repo.setNotesFolder(setOf(id), f) } })
                                                }
                                                BulkAction.Trash -> {
                                                    val before = notes.filter { it.id in ids }
                                                    repo.trashNotes(ids)
                                                    say("$n $noun moved to trash") { scope.launch { repo.untrashNotes(before.map { it.id }.toSet()) }; banner = null; bannerUndo = null }
                                                }
                                                BulkAction.Restore -> { repo.untrashNotes(ids); say("Restored $n $noun") }
                                                BulkAction.DeleteForever -> { repo.deleteNotesForever(ids); say("Deleted $n $noun for good") }
                                            }
                                        }
                                    },
                                    onEmptyTrash = { scope.launch { repo.emptyTrash(); say("Trash emptied") } },
                                    onRenameFolder = { from, to -> scope.launch { repo.renameFolder(from, to) } },
                                    onTrashDays = { d -> scope.launch { repo.setTrashKeepDays(d) } },
                                    onRestoreTasks = { ids -> scope.launch { repo.untrashTasks(ids); say("Task restored") } },
                                    onDeleteTasksForever = { ids -> scope.launch { repo.deleteTasksForever(ids); say("Deleted for good") } },
                                    onRestoreEvents = { ids -> scope.launch { repo.untrashEvents(ids); say("Event restored") } },
                                    onDeleteEventsForever = { ids -> scope.launch { repo.deleteEventsForever(ids); say("Deleted for good") } },
                                    onSaveFilter = { f -> scope.launch { repo.saveFilter(f); say("Filter saved") } },
                                    onDeleteFilter = { n -> scope.launch { repo.deleteFilter(n) } },
                                    onNewFolder = { name -> scope.launch { repo.addFolder(name) } },
                                    onDeleteFolder = { name -> scope.launch { repo.deleteFolder(name); say("Folder removed") } },
                                    onMoveFolder = { f, into ->
                                        scope.launch {
                                            val to = com.quadrant.core.data.Folders.moveInto(f, into) ?: return@launch
                                            repo.moveFolder(f, into)
                                            Sfx.play(Sound.ADD)
                                            say(if (into.isBlank()) "${com.quadrant.core.data.Folders.name(f)} is a top folder now" else "${com.quadrant.core.data.Folders.name(f)} moved into ${com.quadrant.core.data.Folders.name(into)}",
                                                undo = undoing { repo.renameFolder(to, f) })
                                        }
                                    },
                                    onAddFile = { folder -> fileFolder = folder; pickFile.launch(arrayOf("*/*")) },
                                    onOpenFile = { f ->
                                        if (f.isPdf) viewingPdf = com.quadrant.app.data.Attachments.file(context, "file-" + f.id, f.name) to f.label.ifBlank { f.name }
                                        else com.quadrant.app.data.Attachments.openFile(context, f)
                                    },
                                    onOpenTask = { t -> editingTask = tasks.firstOrNull { it.id == t.id } ?: t; taskSheetOpen = true },
                                    onOpenEvent = { e -> openEvent(e) },
                                    onPdfTools = { pdfToolsOpen = true },
                                    onQuickScan = { folder -> quickScan(folder) },
                                    onQuickCapture = {
                                        context.startActivity(android.content.Intent(context, com.quadrant.app.widget.QuickCaptureActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(com.quadrant.app.widget.QuickCaptureActivity.EXTRA_FROM_APP, MainActivity.TOKEN))
                                    },
                                    onRenameFile = { f, name -> scope.launch { repo.renameFile(f.id, name) } },
                                    onShareFile = { f ->
                                        Sfx.play(Sound.TAP)
                                        val mime = when { f.isPdf -> "application/pdf"; f.isImage -> "image/*"; else -> android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream" }
                                        shareAs(com.quadrant.app.data.Attachments.file(context, "file-" + f.id, f.name), f.label.ifBlank { f.name }, mime)
                                    },
                                    onMoveFile = { f, folder -> scope.launch { repo.moveFile(f.id, folder); say(if (folder.isBlank()) "Moved out of the folder" else "Moved to ${com.quadrant.core.data.Folders.name(folder)}", undo = undoing { repo.moveFile(f.id, f.folder) }) } },
                                    onTrashFile = { f ->
                                        scope.launch {
                                            repo.trashFile(f.id)
                                            say("${f.label} moved to trash") { scope.launch { repo.restoreFile(f.id) }; banner = null; bannerUndo = null }
                                        }
                                    },
                                    onRestoreFile = { f -> scope.launch { repo.restoreFile(f.id); say("File restored") } },
                                    onDeleteFileForever = { f -> scope.launch { repo.deleteFileForever(f.id); say("Deleted for good") } },
                                    onFilePassword = { f, locked -> pdfPasswordError = null; pdfPassword = f to locked },
                                    onTemplates = { templatesOpen = true },
                                    onVoiceNote = { listenKind = ListenKind.VOICE_NOTE },
                                    onImportRecording = {
                                        if (hearing != null) say("Quado is still listening to the last one")
                                        else importRecording.launch(arrayOf("audio/*", "video/mp4", "application/ogg"))
                                    },
                                    onExportRecordings = {
                                        if (notes.none { n -> n.lock.isBlank() && n.trashedAt == 0L && n.attachments.any { it.isAudio } }) say("No recordings to export yet")
                                        else exportRecordings.launch("Quado recordings.zip")
                                    },
                                    onVault = { if (keyPlan.has(com.quadrant.core.data.Feature.VAULT)) vaultOpen = true else nudge = com.quadrant.core.data.Feature.VAULT },
                                ),
                                savedFilters = settings.savedFilters,
                                files = storedFiles,
                                madeFolders = settings.folders,
                                tasks = tasks, events = events,
                            )
                            Tab.ASSISTANT -> AssistantScreen(
                                calendars = calendars,
                                defaultReminder = settings.defaultReminderMin,
                                userName = settings.userName,
                                prompt = lines.prompt,
                                ready = quadoReady,
                                active = pager.currentPage == page,
                                dueToday = tasks.count { !it.done && it.dueDate == LocalDate.now().toString() },
                                overdue = tasks.count { !it.done && it.dueDate.isNotBlank() && it.dueDate < LocalDate.now().toString() },
                                nextUp = Dates.eventsOn(events, LocalDate.now())
                                    .firstOrNull { it.allDay || it.time >= nowHHMM }
                                    ?.let { ev -> if (ev.allDay) "${ev.title} · all day" else "${ev.title} · ${Dates.time12(ev.time)}" },
                                tasks = tasks,
                                events = events,
                                notes = notes,
                                profile = com.quadrant.core.assist.Quado.Profile(settings.quadoProfile, com.quadrant.core.data.Purpose.fromKey(settings.purpose), settings.userName),
                                history = if (keyPlan.has(com.quadrant.core.data.Feature.QUADO_HISTORY)) settings.quadoHistory else emptyList(),
                                onRemember = { t -> if (tourAwaiting == 0 && keyPlan.has(com.quadrant.core.data.Feature.QUADO_HISTORY)) scope.launch { repo.addQuadoHistory(t) } },
                                onForget = { t -> scope.launch { repo.removeQuadoHistory(t) } },
                                onUndo = { s -> Sfx.play(Sound.UNDO); scope.launch { repo.undo(s); say("Undone") } },
                                onSay = { line -> say(line) },
                                onAccept = ::acceptSuggestion,
                                room = com.quadrant.core.data.Quota.of(settings),
                                onRoomFull = { repo.quotaRefusedAt.value = nowMillis() },
                                settings = settings,
                                habits = habits,
                                templates = templates,
                                stats = stats,
                                pendingSend = quadoPending,
                                onPendingSent = { quadoPending = null },
                                onAnswered = { _, made ->
                                    if (tourAwaiting > 0) {
                                        tourAwaiting--
                                        tourMade += made
                                        if (tourTidyLate && tourAwaiting == 0) { tourTidyLate = false; tidyTour() }
                                    }
                                },
                                clearChat = quadoClear,
                                // The tour's practice asks are typed here, in Quado's own box, and counted as they go.
                                onAsked = { if (tourPracticing) { tourTries++; tourAwaiting++ } },
                                fill = quadoFill,
                                onFilled = { quadoFill = null },
                                topInset = if (tourPracticing) tourInset else 0.dp,
                                listenNow = quadoListen,
                                focusNow = quadoFocus,
                                // Done once: back to nothing, so Quado's page coming back doesn't do it again.
                                onListenedNow = { quadoListen = 0 },
                                onFocusedNow = { quadoFocus = 0 },
                                onOpenList = { typed -> listLines.clear(); listLines.add(typed); if (typed.isNotBlank()) listLines.add(""); listOpen = true },
                                onScheduleIt = { words, check -> openSchedule(words, check) },
                                schedule = quadoSchedule,
                                onScheduleTaken = { quadoSchedule = null },
                                chatsNow = quadoChats,
                                onChatsNow = { quadoChats = 0 },
                                onListen = { listenKind = it },
                            )
                            Tab.SETTINGS -> SettingsScreen(
                                settings = settings,
                                stats = stats,
                                tasks = tasks,
                                trashedTasks = trashedTasks,
                                onShowCompleted = { completedOpen = true },
                                eventCount = events.size,
                                noteCount = notes.size,
                                calendars = calendars,
                                notificationsGranted = notificationsGranted,
                                safetyBackupAt = safetyAt,
                                quadoReady = quadoReady,
                                lastSync = lastSync,
                                jumpTo = settingsJump,
                                onJumped = { settingsJump = null },
                                actions = SettingsActions(
                                    onName = { scope.launch { repo.setUserName(it) } },
                                    onLastName = { scope.launch { repo.setUserLastName(it) } },
                                    onBringIn = { importChooser = true },
                                    onTheme = { scope.launch { repo.setThemeMode(it) } },
                                    onPalette = { scope.launch { repo.setPalette(it) } },
                                    onConfirmDeleteChange = { v -> scope.launch { repo.setConfirmDelete(v) } },
                                    onNotifications = { v -> if (v) ensureNotificationPermission(always = true); scope.launch { repo.setNotificationsEnabled(v) } },
                                    onNavOrder = { tabs -> scope.launch { repo.setNavOrder(tabs) } },
                                    onFont = { face -> Sfx.play(Sound.TAP); scope.launch { repo.setFont(face) } },
                                    onNoteFont = { face -> Sfx.play(Sound.TAP); scope.launch { repo.setNoteFont(face) } },
                                    onSyncField = { field ->
                                        scope.launch {
                                            when (field) {
                                                is SyncField.Enabled -> repo.setSync(enabled = field.value)
                                                is SyncField.Url -> repo.setSync(url = field.value)
                                                is SyncField.Cloud -> repo.setSync(cloud = field.value)
                                                is SyncField.User -> repo.setSync(user = field.value)
                                                is SyncField.Password -> repo.setSync(password = field.value)
                                                is SyncField.Folder -> repo.setSync(folder = field.value)
                                                is SyncField.Timeout -> repo.setSync(timeout = field.value)
                                                is SyncField.OnStart -> repo.setSync(onStart = field.value)
                                                is SyncField.OnChange -> repo.setSync(onChange = field.value)
                                                is SyncField.WifiOnly -> repo.setSync(wifiOnly = field.value)
                                                is SyncField.Every -> repo.setSync(everyMinutes = field.value)
                                            }
                                        }
                                    },
                                    onSyncNow = {
                                        say("Syncing…")
                                        scope.launch {
                                            val outcome = com.quadrant.app.data.SyncRunner.run(context, repo, settings, force = true)
                                            say(outcome.message)
                                            Sfx.play(if (outcome.ok) Sound.DONE else Sound.NOPE)
                                        }
                                    },
                                    onLanField = { field ->
                                        scope.launch {
                                            when (field) {
                                                is LanField.Code -> repo.setLan(code = field.value)
                                                is LanField.SetPin -> com.quadrant.app.account.AccountPhone.setPin(field.pin)
                                                is LanField.Join -> { com.quadrant.app.account.AccountPhone.join(field.userId, field.passcode, field.pin); say("Joined. Pick what this phone brings in, then it syncs.") }
                                                LanField.NewPasscode -> { com.quadrant.app.account.AccountPhone.newPasscode { repo.newPasscode() }; say("New passcode made. Your other devices need to join again.") }
                                            }
                                        }
                                    },
                                    onSyncForget = {
                                        scope.launch {
                                            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.quadrant.core.sync.CloudSync.forget(settings) }
                                            say(result.fold({ "Removed from the server. Everything on your devices stays." }, { it.message ?: "The server didn't answer. Try again later." }))
                                            Sfx.play(if (result.isSuccess) Sound.DONE else Sound.NOPE)
                                        }
                                    },
                                    onSyncTest = {
                                        say("Trying the server…")
                                        scope.launch {
                                            val result = com.quadrant.app.data.SyncRunner.test(settings)
                                            say(result.fold({ "The server answered. You're set." }, { it.message ?: "No answer from that address." }))
                                            Sfx.play(if (result.isSuccess) Sound.DONE else Sound.NOPE)
                                        }
                                    },
                                    onSound = { v ->
                                        Sfx.enabled = v
                                        // Play the tick as it goes on, so the setting demonstrates itself.
                                        if (v) Sfx.play(Sound.TAP)
                                        scope.launch { repo.setSoundEnabled(v) }
                                    },
                                    onDefaultReminder = { v -> scope.launch { repo.setDefaultReminder(v) } },
                                    onMorningSummary = { on, time -> if (on) ensureNotificationPermission(always = true); scope.launch { repo.setMorningSummary(on, time) } },
                                    onAutoBriefDays = { d -> ensureNotificationPermission(always = true); scope.launch { repo.setAutoBriefDays(d) } },
                                    onAutoBriefWeek = { v -> scope.launch { repo.setAutoBriefWeek(v) } },
                                    onMoreBriefs = { k -> ensureNotificationPermission(always = true); scope.launch { repo.setMoreBriefs(k) } },
                                    onBriefNow = {
                                        ensureNotificationPermission(always = true)
                                        scope.launch {
                                            val sent = com.quadrant.app.notify.Reminders.postMorning(context, repo, force = true)
                                            if (!sent) say("Notifications are off for Quado. Turn them on to get Auto Brief.")
                                        }
                                    },
                                    briefPreview = { com.quadrant.core.data.AutoBrief.build(settings, tasks, events, habits, force = true) },
                                    onHolidayRegion = { key, on -> scope.launch { repo.setHolidayRegion(key, on) } },
                                    calendarLinks = calendarLinks,
                                    phoneCalendars = settings.phoneCalendars && com.quadrant.app.calendar.PhoneCalendars.allowed(context),
                                    onPhoneCalendars = { on ->
                                        if (on && !com.quadrant.app.calendar.PhoneCalendars.allowed(context)) askCalendar.launch(android.Manifest.permission.READ_CALENDAR)
                                        else {
                                            scope.launch { repo.setPhoneCalendars(on); Reminders.reschedule(context, repo) }
                                            if (on) ensureNotificationPermission(always = true) else com.quadrant.app.calendar.CalendarChangeJob.watch(context, false)
                                        }
                                    },
                                    onAddCalendarLink = { url, done ->
                                        scope.launch {
                                            val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.quadrant.app.calendar.PhoneCalendars.links(context).add(url) }
                                            done(r.exceptionOrNull()?.let { it.message ?: "Couldn't reach that calendar" })
                                            if (r.isSuccess) { linkedTick++; Reminders.reschedule(context, repo); ensureNotificationPermission(always = true) }
                                        }
                                    },
                                    onRemoveCalendarLink = { url ->
                                        scope.launch {
                                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.quadrant.app.calendar.PhoneCalendars.links(context).remove(url) }
                                            linkedTick++; Reminders.reschedule(context, repo)
                                        }
                                    },
                                    onNewCalendar = { calendarDialog = true to null },
                                    onEditCalendar = { c -> calendarDialog = true to c },
                                    onReplayTutorial = { scope.launch { repo.replayIntro(tutorialOnly = true) } },
                                    onQuadoProfile = { t -> scope.launch { repo.setQuadoProfile(t); say("Quado will keep that in mind") } },
                                    onTailorAllowed = { v -> scope.launch { repo.setTailorAllowed(v) } },
                                    onTailorNow = { quadoPending = "Set the app up for me"; scope.launch { pager.animateScrollToPage(pageFor(Tab.ASSISTANT)) } },
                                    onWorkingDay = { a, b -> scope.launch { repo.setWorkingDay(a, b) } },
                                    onClearQuadoHistory = { scope.launch { repo.clearQuadoHistory(); say("History cleared") } },
                                    onClearQuadoCache = { done -> scope.launch { val freed = com.quadrant.app.assist.LocalModel.clearCache(context); if (freed < 0) say("Quado is busy answering. Try again in a moment.") else { done(freed); say(if (freed < 1_000_000) "Nothing much to clear" else "Freed ${freed / 1_048_576} MB") } } },
                                    onAnimations = { v -> scope.launch { repo.setAnimations(v) } },
                                    onReadNotifications = { on ->
                                        scope.launch { repo.setReadNotifications(on) }
                                        if (on && !noticeAccess) runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                                    },
                                    notificationAccess = noticeAccess,
                                    onOpenFound = { foundOpen = true },
                                    onTileLook = { v -> scope.launch { repo.setTileLook(v) } },
                                    onIcsNotice = { v -> scope.launch { repo.setIcsNotice(v) } },
                                    onPlanTomorrowAt = { v -> if (v.isNotBlank()) ensureNotificationPermission(always = true); scope.launch { repo.setPlanTomorrowAt(v) } },
                                    onReplanWatch = { v -> scope.launch { repo.setReplanWatch(v) } },
                                    onBriefCard = { v -> scope.launch { repo.setBriefCard(v) } },
                                    onHelper = { h, v -> scope.launch { repo.setHelpersOff(with(com.quadrant.core.data.Helper) { repo.settingsNow().withHelper(h, v) }) } },
                                    onCalendarVisible = { c, v -> scope.launch { repo.updateCalendar(c.copy(visible = v)) } },
                                    onDeleteCalendar = { c -> scope.launch { repo.deleteCalendar(c.id) }; say("Calendar removed. Its events are back in Personal") },
                                    onUiScale = { v -> scope.launch { repo.setUiScale(v) } },
                                    onExportBackup = {
                                        if (settings.backupEncrypt) { passwordError = null; passwordAsk = PasswordAsk.Create }
                                        else exportBackup.launch("Quado backup.zip")
                                    },
                                    onImportBackup = { importBackup.launch(arrayOf("application/zip", "application/json", "*/*")) },
                                    onBackupEncrypt = { v -> scope.launch { repo.setBackupEncrypt(v) } },
                                    onBackupIncludeSettings = { v -> scope.launch { repo.setBackupIncludeSettings(v) } },
                                    onRestoreSafety = {
                                        scope.launch {
                                            val f = Backup.latestSafety(context)
                                            val text = f?.readText()
                                            say(if (text != null && repo.importAll(text)) "Safety copy restored" else "No safety copy found")
                                        }
                                    },
                                    onAppLock = { on ->
                                        // Both ways ask for the fingerprint or PIN: someone holding the open phone can't switch it off.
                                        (context as? MainActivity)?.authenticate(
                                            "Confirm it's you",
                                            onSuccess = { scope.launch { repo.setAppLock(on); say(if (on) "Biometric unlock is on" else "Biometric unlock is off") } },
                                            onFail = { msg -> say(msg) },
                                        )
                                    },
                                    onNotesAutosave = { v -> scope.launch { repo.setNotesAutosave(v) } },
                                    onNotesOpenPreview = { v -> scope.launch { repo.setNotesOpenPreview(v) } },
                                    onNotesCursorInBody = { v -> scope.launch { repo.setNotesCursorInBody(v) } },
                                    onNotesScrollTop = { v -> scope.launch { repo.setNotesScrollTopOnUncheck(v) } },
                                    onAllowSpeechService = { v -> scope.launch { repo.setAllowSpeechService(v) } },
                                    onNotesDefaultColor = { c -> scope.launch { repo.setNotesDefaultColor(c.key) } },
                                    onTrashDays = { d -> scope.launch { repo.setTrashKeepDays(d) } },
                                    onImageMode = { m -> scope.launch { repo.setImageMode(m) } },
                                    onPlan = { pl -> scope.launch { repo.setPlan(pl.key); say("${pl.label} plan selected") } },
                                    onLicenceKey = { key ->
                                        scope.launch {
                                            repo.setLicenceKey(key)
                                            if (key.isNotBlank()) com.quadrant.app.account.AccountPhone.keyTyped()
                                            val l = com.quadrant.core.licence.Keys.licenceOf(key)
                                            Sfx.play(if (l != null) Sound.DONE else Sound.TAP)
                                            say(if (l != null) "${l.tier.label} unlocked" else "Key removed")
                                        }
                                    },
                                    onOpenLink = { url, comingSoon ->
                                        if (url.isBlank()) say(comingSoon)
                                        else runCatching {
                                            context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                                        }.onFailure { say("No browser to open that with") }
                                    },
                                    onOpenKeyFile = { importKey.launch(arrayOf("text/plain", "application/octet-stream", "*/*")) },
                                    onBuyKey = { plan, term -> com.quadrant.app.account.AccountPhone.buy(context, plan, term) },
                                    onResetStats = { scope.launch { repo.resetStats() }; say("Analytics reset") },
                                    onDeleteAllContent = { scope.launch { repo.deleteAllContent(); com.quadrant.app.assist.ChatStore.clear(context); say("Everything deleted") } },
                                    onCopied = { say("ID copied") },
                                ),
                            )
                        }
                        }
                Box(modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)) {
                    Banner(banner, action = bannerUndo?.let { "Undo" to it }, onDismiss = { banner = null; bannerUndo = null })
                }
            }
            // Hidden while typing so the matrix keeps its height above the keyboard.
            AnimatedVisibility(visible = !imeVisible, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                AppBottomBar(
                    pages = pages,
                    slots = navSlots,
                    currentPage = pager.currentPage,
                    showLabels = settings.uiScale < 2f,
                    onSelect = { i -> scope.launch { pager.animateScrollToPage(i, animationSpec = spring(dampingRatio = 0.9f, stiffness = 300f)) } },
                )
            }
        }

        // ---- Overlays ----
        lockingNote?.let { n ->
            LockNoteDialog(n, canUseDevice = true, onDismiss = { lockingNote = null }) { code, hide, hint ->
                lockingNote = null
                scope.launch {
                    repo.settle()
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.quadrant.app.data.NoteLocks.lock(context, repo, n, code, hide, hint) }
                    Sfx.play(Sound.DONE); say("Locked. It seals again when you leave it.")
                }
            }
        }
        unlockingNote?.let { n ->
            UnlockNoteDialog(n, onDismiss = { unlockingNote = null }) { code ->
                val s = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    com.quadrant.core.data.NoteLock.openWithCode(n, code)?.also { com.quadrant.app.data.NoteLocks.open(context, n, it) }
                }
                if (s != null) { unlockingNote = null; openNoteId = n.id }
                s != null
            }
        }
        NoteEditor(
            note = openNoteId?.let { id -> notes.firstOrNull { it.id == id } }?.let { com.quadrant.core.data.NoteLock.Open.shown(it) },
            prefs = NotesPrefs(
                autosave = settings.notesAutosave,
                openPreview = settings.notesOpenPreview,
                cursorInBody = settings.notesCursorInBody,
                scrollTopOnUncheck = settings.notesScrollTopOnUncheck,
            ),
            onSave = { id, title, body -> scope.launch { repo.updateNote(id, title, body) } },
            onPin = { n, p -> scope.launch { repo.setNotePinned(n.id, p) } },
            onColor = { n, c -> scope.launch { repo.setNoteColor(n.id, c.key) } },
            onDelete = { n -> scope.launch { repo.deleteNote(n.id) }; say("Note moved to trash", undoNote(n)) },
            onClose = {
                val id = openNoteId
                openNoteId = null
                // A locked note seals again once its last save has landed.
                if (id != null && com.quadrant.core.data.NoteLock.Open.isOpen(id)) scope.launch {
                    repo.settle()
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.quadrant.app.data.NoteLocks.close(context, id) }
                }
            },
            onLock = { n -> if (keyPlan.has(com.quadrant.core.data.Feature.NOTE_LOCK)) lockingNote = n else nudge = com.quadrant.core.data.Feature.NOTE_LOCK },
            onRemoveLock = { n -> scope.launch { repo.settle(); repo.notesNow().firstOrNull { it.id == n.id }?.let { com.quadrant.app.data.NoteLocks.unlock(context, repo, it) }; say("The lock is off") } },
            onArchive = { n, a -> scope.launch { repo.setNotesArchived(setOf(n.id), a); say(if (a) "Note archived" else "Note unarchived") } },
            onAddImage = { n -> attachTarget = n.id; pickImage.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onAddPdf = { n -> attachTarget = n.id; pickPdf.launch(arrayOf("application/pdf")) },
            onScan = { n -> startScan(n.id) },
            onDraw = { n -> drawingFor = n.id },
            onOpenAttachment = { n, a ->
                if (a.kind == "pdf") viewingPdf = com.quadrant.app.data.Attachments.file(context, n.id, a.name) to a.label.ifBlank { a.name }
                else com.quadrant.app.data.Attachments.open(context, n.id, a)
            },
            onShare = { note ->
                Sfx.play(Sound.TAP)
                shareText(note.title.ifBlank { "Note" }, buildString {
                    if (note.title.isNotBlank()) appendLine(note.title).appendLine()
                    append(note.body.replace("[ ] ", "· ").replace("[x] ", "✓ "))
                })
            },
            onSharePdf = { note ->
                Sfx.play(Sound.TAP)
                scope.launch {
                    val file = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.quadrant.app.data.NotePdf.write(context, note) }.getOrNull() }
                    if (file == null) { say("That note couldn't be made into a PDF"); return@launch }
                    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "application/pdf"
                        putExtra(android.content.Intent.EXTRA_STREAM, uri)
                        putExtra(android.content.Intent.EXTRA_SUBJECT, note.title.ifBlank { "Note" })
                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    runCatching { context.startActivity(android.content.Intent.createChooser(intent, "Share as PDF")) }
                        .onFailure { say("Nothing on this phone to share with") }
                }
            },
            onSendToQuado = { note ->
                // Quado is handed the note and asks what to do with it.
                if (note.title.isBlank() && note.body.isBlank()) say("That note is empty")
                else { openNoteId = null; quadoPending = com.quadrant.core.assist.NoteHandoff.token(note); scope.launch { pager.animateScrollToPage(pageFor(Tab.ASSISTANT)) } }
            },
            onSaveTemplate = { note -> scope.launch { repo.shared.noteAsTemplate(note); Sfx.play(Sound.ADD); say("Saved as a template") { templatesOpen = true; banner = null; bannerUndo = null } } },
            onPrint = { note ->
                scope.launch {
                    val file = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.quadrant.app.data.NotePdf.write(context, note) }.getOrNull() }
                    file?.let { com.quadrant.app.data.Printing.printPdf(context, it, note.title.ifBlank { "Note" }) } ?: say("That note couldn't be prepared for printing")
                }
            },
            onCopy = { note ->
                val text = buildString {
                    if (note.title.isNotBlank()) appendLine(note.title).appendLine()
                    append(note.body.replace("[ ] ", "· ").replace("[x] ", "✓ "))
                }
                val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                clip?.setPrimaryClip(android.content.ClipData.newPlainText(note.title.ifBlank { "Note" }, text))
                say("Copied")
            },
            onAddToCalendar = { note ->
                // The note becomes an event; any day or time it mentions comes with it.
                val words = listOf(note.title, note.body.lineSequence().firstOrNull().orEmpty()).joinToString(". ")
                val read = (com.quadrant.core.assist.Quado.quick(words, LocalDate.now(), "event")?.suggestion as? com.quadrant.core.assist.Suggestion.NewEvent)?.event
                editingEvent = Event(
                    title = note.title.ifBlank { note.body.lineSequence().firstOrNull().orEmpty().take(60) }.ifBlank { "From a note" },
                    date = read?.date ?: LocalDate.now().toString(),
                    time = read?.time ?: "09:00",
                    durationMin = read?.durationMin ?: 60,
                    allDay = read?.allDay ?: false,
                    notes = note.body.replace("[ ] ", "· ").replace("[x] ", "✓ "),
                    reminderMin = settings.defaultReminderMin,
                )
                eventDraft = true
                eventSheetOpen = true
            },
            onRemoveAttachment = { n, a -> scope.launch { repo.removeAttachment(n.id, a.name); say("File removed") } },
            onCaptionAttachment = { n, a, text -> scope.launch { repo.setAttachment(n.id, a.name, caption = text) } },
            onSizeAttachment = { n, a, size -> Sfx.play(Sound.TAP); scope.launch { repo.setAttachment(n.id, a.name, size = size) } },
        )
        val placesUsed = remember(tasks, events) { com.quadrant.core.data.recentPlaces(tasks, events) }
        TaskSheet(
            goals = goals,
            recentPlaces = placesUsed,
            visible = taskSheetOpen,
            // The task as it is now, so steps ticked while reading it show their ticks.
            existing = editingTask?.let { e -> tasks.firstOrNull { it.id == e.id } ?: e },
            // From the to do list, a new task is a to do; from the matrix, it starts in Do first.
            defaultQuadrant = if (settings.matrixMode == "list") com.quadrant.core.data.TODO_LIST else Quadrant.DO.id,
            defaultReminder = settings.defaultReminderMin,
            onDismiss = { taskSheetOpen = false },
            onSave = { t, link ->
                if (t.reminderMin != Reminder.NONE) ensureNotificationPermission()
                scope.launch { repo.saveTaskWithCalendar(t, link) }
                taskSheetOpen = false
                if (link) say("Task added to calendar")
            },
            onDelete = { t -> taskSheetOpen = false; requestDelete(t) },
            onDelay = { t -> taskSheetOpen = false; delayTask = t },
            onFocus = { t -> taskSheetOpen = false; focusTask = t; focusOpen = true },
            onToggleDone = { t ->
                Sfx.play(if (t.done) Sound.TAP else Sound.DONE)
                scope.launch { repo.toggleTask(t.id) }
                if (!t.done) { taskSheetOpen = false; say("Done", undo = undoing { repo.toggleTask(t.id) }) }
            },
            onToggleStep = { t, i ->
                Sfx.play(Sound.TAP)
                scope.launch { repo.toggleStep(t.id, i) }
            },
            // Steps are Plus (7.20.0): on Free the button opens the plan card instead.
            breakDown = { t -> if (keyPlan.has(com.quadrant.core.data.Feature.BREAKDOWN)) com.quadrant.core.assist.Breakdown.steps(t, stepsBrain) else { nudge = com.quadrant.core.data.Feature.BREAKDOWN; emptyList() } },
            onVoiceNote = { t -> taskSheetOpen = false; taskVoice = t },
        )
        EventSheet(
            recentPlaces = placesUsed,
            visible = eventSheetOpen,
            existing = editingEvent?.let { e -> if (eventDraft) e else events.firstOrNull { it.id == e.id } ?: e },
            occurrenceDate = openOccurrence,
            initialDate = eventDate,
            initialTime = eventTime,
            defaultReminder = settings.defaultReminderMin,
            calendars = calendars,
            onNewCalendar = { calendarDialog = true to null },
            onDismiss = { eventSheetOpen = false; eventDraft = false },
            onSave = { ev, link, q ->
                if (ev.reminderMin != Reminder.NONE) ensureNotificationPermission()
                scope.launch { repo.saveEventWithTask(ev, link, q) }
                eventSheetOpen = false
                if (eventDraft) say("On the calendar, ${Dates.prettyIso(ev.date)}") else if (link) say("Event added to the matrix")
                eventDraft = false
            },
            onDelete = if (eventDraft) null else { ev -> eventSheetOpen = false; requestDeleteEvent(ev.copy(date = openOccurrence ?: ev.date)) },
            onDelay = if (eventDraft) null else { ev -> eventSheetOpen = false; delayEvent = ev.copy(date = openOccurrence ?: ev.date) },
            isDraft = eventDraft,
        )
        DaySheet(date = daySheetDate, source = source, nowHHMM = nowHHMM, actions = calendarActions, onDismiss = { daySheetDate = null })
        CompletedSheet(
            visible = completedOpen,
            tasks = tasks,
            onRestore = { t ->
                scope.launch { repo.toggleTask(t.id) }
                say("Back in ${com.quadrant.core.data.boxName(t.quadrant)}", undo = undoing { repo.toggleTask(t.id) })
            },
            onDelete = { t ->
                scope.launch { repo.deleteTask(t.id) }
                say("Moved to the trash", undo = undoing { repo.untrashTasks(setOf(t.id)) })
            },
            onClear = { list ->
                val ids = list.map { it.id }.toSet()
                scope.launch { repo.trashTasks(ids) }
                say("Cleared ${ids.size} finished", undo = undoing { repo.untrashTasks(ids) })
            },
            onDismiss = { completedOpen = false },
        )
        GeneratedEventSheet(visible = generatedEvent != null, event = generatedEvent, onDismiss = { generatedEvent = null }, onTakeNotes = { ev ->
            com.quadrant.core.data.LinkedCalendars.existingNote(notes, ev)?.let { openNoteId = it.id }
                ?: scope.launch {
                    // Meeting memory (Plus): the new note starts with what was left open last time.
                    val last = if (keyPlan.has(com.quadrant.core.data.Feature.MEETING_MEMORY)) com.quadrant.core.data.LinkedCalendars.lastTime(notes, ev) else null
                    repo.addNote(com.quadrant.core.data.LinkedCalendars.noteTitle(ev), com.quadrant.core.data.LinkedCalendars.noteBody(ev, last)).takeIf { it.isNotBlank() }?.let { openNoteId = it }
                }
        })
        FocusSheet(
            visible = focusOpen,
            settings = settings,
            tasks = tasks,
            preselected = focusTask,
            onStart = { t, minutes ->
                ensureNotificationPermission()
                scope.launch {
                    repo.startFocus(t?.id.orEmpty(), minutes)
                    val start = nowMillis()
                    Reminders.scheduleFocusEnd(context, start + minutes * 60_000L, t?.text.orEmpty(),
                        if (com.quadrant.core.data.FocusBuddy.on(settings, minutes)) com.quadrant.core.data.FocusBuddy.halfwayAt(start, minutes) else 0L)
                }
                say(com.quadrant.core.data.Gentle.comeback(settings.focusDay, LocalDate.now()) ?: "Focus started · $minutes min")
            },
            onStop = { completed ->
                scope.launch {
                    val elapsed = ((settings.focusLengthMin * 60_000L - (settings.focusEndAt - nowMillis())) / 60_000L).toInt().coerceIn(0, settings.focusLengthMin)
                    repo.stopFocus(completed, if (completed) elapsed.coerceAtLeast(1) else elapsed)
                    Reminders.scheduleFocusEnd(context, 0L, "")
                }
                focusOpen = false
                say(if (completed) "Session logged" else "Stopped. Every minute you focused counts")
            },
            onLengths = { f, b -> scope.launch { repo.setFocusLengths(f, b) } },
            onDismiss = { focusOpen = false },
        )
        calendarDialog?.let { (show, editing) ->
            if (show) CalendarDialog(
                existing = editing,
                onDismiss = { calendarDialog = null },
                onSave = { name, color ->
                    scope.launch {
                        if (editing == null) repo.addCalendar(name, color) else repo.updateCalendar(editing.copy(name = name, color = color))
                    }
                    say(if (editing == null) "Calendar “$name” created" else "Calendar updated")
                },
            )
        }
        pendingDelete?.let { task ->
            ConfirmDeleteDialog(
                taskText = task.text,
                onConfirm = { dontAsk ->
                    scope.launch {
                        repo.deleteTask(task.id)
                        if (dontAsk) repo.setConfirmDelete(false)
                    }
                    say("Task deleted", undoTask(task))
                    pendingDelete = null
                },
                onDismiss = { pendingDelete = null },
            )
        }
        passwordAsk?.let { ask ->
            PasswordDialog(
                title = if (ask is PasswordAsk.Create) "Password for this backup" else "This backup is encrypted",
                confirm = ask is PasswordAsk.Create,
                error = passwordError,
                onDismiss = { passwordAsk = null; passwordError = null },
                onDone = { pw ->
                    when (ask) {
                        PasswordAsk.Create -> { backupPassword = pw; passwordAsk = null; exportBackup.launch("Quado backup.zip") }
                        is PasswordAsk.Restore -> scope.launch {
                            // The key takes a moment to work out: off the main thread, so the screen doesn't freeze.
                            val json = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { Backup.decrypt(ask.text, pw.toCharArray()) }
                            if (json == null) passwordError = "That password didn't open it. Try again."
                            else { passwordAsk = null; say(if (restoreJson(json)) "Backup restored" else "That file isn't a Quado backup") }
                        }
                    }
                },
            )
        }
        pendingSeriesDelete?.let { ev ->
            val stored = events.firstOrNull { it.id == ev.id } ?: ev
            SeriesDeleteDialog(
                event = stored, occurrenceDate = ev.date,
                onChoose = { choice ->
                    scope.launch {
                        when (choice) {
                            is SeriesDelete.One -> { repo.skipOccurrences(ev.id, setOf(choice.date)); say("Removed ${Dates.prettyIso(choice.date)}") }
                            is SeriesDelete.From -> { repo.endSeriesBefore(ev.id, choice.date); say("Series ends before ${Dates.prettyIso(choice.date)}") }
                            is SeriesDelete.Some -> { repo.skipOccurrences(ev.id, choice.dates); say("Removed ${choice.dates.size} ${if (choice.dates.size == 1) "occurrence" else "occurrences"}") }
                            SeriesDelete.All -> { repo.deleteEvent(ev.id); say("Series deleted", undoEvent(stored)) }
                        }
                    }
                    pendingSeriesDelete = null
                },
                onDismiss = { pendingSeriesDelete = null },
            )
        }
        delayTask?.let { t ->
            DelayDialog(
                title = t.text, current = Dates.parseIso(t.dueDate), hasTime = t.dueTime.isNotBlank(),
                onPick = { d ->
                    Sfx.play(Sound.SWIPE)
                    scope.launch { repo.delayTask(t.id, d.date.toString(), d.time?.toString()?.take(5)) }
                    say("Delayed to ${Dates.prettyIso(d.date.toString())}")
                    delayTask = null
                },
                onDismiss = { delayTask = null },
            )
        }
        delayEvent?.let { ev ->
            DelayDialog(
                title = ev.title, current = Dates.parseIso(ev.date), hasTime = !ev.allDay,
                onPick = { d ->
                    scope.launch { repo.delayEvent(ev, ev.date, d.date.toString(), d.time?.toString()?.take(5)) }
                    say("Moved to ${Dates.prettyIso(d.date.toString())}")
                    delayEvent = null
                },
                onDismiss = { delayEvent = null },
            )
        }
        pendingDeleteEvent?.let { ev ->
            ConfirmDeleteDialog(
                noun = "event",
                taskText = ev.title,
                onConfirm = { dontAsk ->
                    scope.launch {
                        repo.deleteEvent(ev.id)
                        if (dontAsk) repo.setConfirmDelete(false)
                    }
                    say("Event deleted", undoEvent(ev))
                    pendingDeleteEvent = null
                },
                onDismiss = { pendingDeleteEvent = null },
            )
        }

        if (foundOpen) {
            androidx.activity.compose.BackHandler { foundOpen = false }
            Box(Modifier.fillMaxSize().background(AppBg)) {
                Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 12.dp)) {
                        IconChip(QIcons.Close, "Close", onClick = { foundOpen = false })
                        Spacer(Modifier.width(10.dp))
                        Text("Found for you", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    }
                    FoundList(
                        finds,
                        onAdd = { f -> scope.launch { if (foundContent.acceptFind(f)) say(if (f.kind == "event") "On the calendar" else "Added to To sort") } },
                        onDismiss = { f -> scope.launch { foundContent.setFindStatus(f.id, "dismissed") } },
                        empty = "Nothing to offer yet. When a notification brings an appointment, a booking or a deadline, it shows up here for you to add.",
                    )
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
        SketchSheet(
            visible = drawingFor != null,
            onDismiss = { drawingFor = null },
            onSave = { bmp ->
                val id = drawingFor ?: return@SketchSheet
                scope.launch {
                    com.quadrant.app.data.Attachments.saveDrawing(context, id, bmp)?.let { repo.addAttachment(id, it); say("Drawing added") }
                }
            },
        )
        Onboarding(
            visible = !settings.onboarded,
            theme = previewTheme,
            palette = previewPalette,
            uiScale = previewScale,
            calendarView = CalendarView.fromKey(settings.calendarView),
            notesView = NotesView.fromKey(settings.notesView),
            onThemePreview = onPreviewTheme,
            onPalettePreview = onPreviewPalette,
            onScalePreview = onPreviewScale,
            onCalendarView = { v -> scope.launch { repo.setCalendarView(v) } },
            onNotesView = { v -> scope.launch { repo.setNotesView(v) } },
            onImport = ::startImport,
            licenceKey = settings.licenceKey,
            onKey = { key -> scope.launch { repo.setLicenceKey(key); com.quadrant.app.account.AccountPhone.keyTyped(); Sfx.play(Sound.DONE) } },
            onOpenKeyFile = { importKey.launch(arrayOf("text/plain", "application/octet-stream", "*/*")) },
            onAskNotifications = { ensureNotificationPermission(always = true) },
            notificationsOn = notificationsGranted,
            onDone = { name, last, t, p, sc, order -> scope.launch { repo.completeOnboarding(name, last, t, p, sc, order) } },
        )
        // Drawn after onboarding, so what its import slide found shows over it.
        ImportChooser(visible = importChooser, onPick = ::startImport, onDismiss = { importChooser = false })
        icsAsk?.takeIf { !appLocked }?.let { (plan, invitation) ->
            com.quadrant.ui.IcsImportDialog(
                plan = plan, invitation = invitation,
                onAdd = { dontAsk ->
                    icsAsk = null
                    if (dontAsk) scope.launch { repo.setIcsNotice(false) }
                    applyIcs(plan)
                },
                onDismiss = { icsAsk = null },
            )
        }
        ImportReview(
            found = importFound,
            onAdd = { pickedTasks, pickedNotes ->
                importFound = null
                scope.launch {
                    val t = if (pickedTasks.isNotEmpty()) repo.addTasks(pickedTasks) else 0
                    if (pickedNotes.isNotEmpty()) repo.addNotes(pickedNotes)
                    Sfx.play(Sound.ADD)
                    say(listOfNotNull(
                        t.takeIf { it > 0 }?.let { "$it task${if (it == 1) "" else "s"}" },
                        pickedNotes.size.takeIf { it > 0 }?.let { "$it note${if (it == 1) "" else "s"}" },
                    ).joinToString(" and ").let { if (it.isBlank()) "Nothing brought in" else "$it brought in" })
                }
            },
            onDismiss = { importFound = null },
        )
        PdfToolsScreen(
            visible = pdfToolsOpen,
            busy = pdfBusy,
            onOpen = { pdfPickToView.launch(arrayOf("application/pdf")) },
            onPick = { tool ->
                when (tool) {
                    com.quadrant.core.data.PdfTool.SCAN -> scanJob = ScanJob(null, session = true)
                    com.quadrant.core.data.PdfTool.FROM_PICTURES -> pdfFromPictures.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    com.quadrant.core.data.PdfTool.MERGE -> pdfPickToMerge.launch(arrayOf("application/pdf"))
                    else -> pickPdfFor(tool)
                }
            },
            onClose = { pdfToolsOpen = false },
        )
        PageGridScreen(pageJob, onClose = { pageJob = null }, onSave = { job, pages ->
            pageJob = null
            val suffix = when (job.tool) {
                com.quadrant.core.data.PdfTool.REMOVE -> "pages removed"
                com.quadrant.core.data.PdfTool.EXTRACT -> "${pages.size} page${if (pages.size == 1) "" else "s"}"
                com.quadrant.core.data.PdfTool.ROTATE -> "rotated"
                else -> "organised"
            }
            runPdf("Saving…", "That PDF couldn't be saved") {
                com.quadrant.app.data.PdfOps.arrange(context, job.pdf.uri, "${job.pdf.name.substringBeforeLast('.')} ($suffix)", pages) to
                    "${pages.size} page${if (pages.size == 1) "" else "s"} saved to Files"
            }
        })
        PdfOptionsDialog(optionJob, onRun = { job, choice -> optionJob = null; runOption(job, choice) }, onDismiss = { optionJob = null })
        AddTextScreen(addTextPdf, onDone = { f -> addTextPdf = null; keepPdf(f, "Text added and saved to Files") }, onClose = { addTextPdf = null })
        RedactScreen(redactPdf, onDone = { f -> redactPdf = null; keepPdf(f, "Blacked out and saved to Files") }, onClose = { redactPdf = null })
        WatermarkScreen(watermarkPdf, onDone = { f -> watermarkPdf = null; keepPdf(f, "Watermarked and saved to Files") }, onClose = { watermarkPdf = null })
        CropScreen(cropPdf, onDone = { f -> cropPdf = null; keepPdf(f, "Cropped and saved to Files") }, onClose = { cropPdf = null }, onTrim = { pdf ->
            cropPdf = null
            runPdf("Cropping…", "That PDF couldn't be cropped") {
                com.quadrant.app.data.PdfOps.crop(context, pdf.uri, pdf.name.substringBeforeLast('.'), null) to "Trimmed to what's printed and saved to Files"
            }
        })
        ScanScreen(scanJob, onClose = { scanJob = null }, onDone = { job, docs ->
            scanJob = null
            scope.launch {
                val reading = docs.any { it.searchable }
                pdfBusy = if (docs.size > 1) "Making ${docs.size} PDFs…" else "Making the PDF…"
                say(if (reading) "${pdfBusy?.removeSuffix("…")} and reading the words…" else pdfBusy.orEmpty())
                // Each document of a Quick scan session is its own PDF, unless they were merged (7.5.7).
                val made = docs.mapNotNull { d ->
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching { com.quadrant.app.data.PdfOps.scansToPdf(context, d.pages, d.name, d.searchable) }.onFailure { android.util.Log.w("Scan", "pdf failed", it) }.getOrNull()
                    }?.let { d to it }
                }
                pdfBusy = null
                val noteId = job.noteId
                val where = job.folder.takeIf { it.isNotBlank() }?.let { com.quadrant.core.data.Folders.name(it) } ?: "Files"
                when {
                    made.isEmpty() -> say("The scan couldn't be saved")
                    noteId != null -> {
                        val (d, f) = made.first()
                        val att = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.quadrant.app.data.Attachments.importPdf(context, noteId, Uri.fromFile(f), d.name) }
                        if (att != null) { repo.addAttachment(noteId, att); Sfx.play(Sound.DONE); say("Scanned into the note") } else say("The scan couldn't be saved")
                    }
                    made.size == 1 -> made.first().let { (d, f) -> keepPdf(f, "${d.pages.size} page scan saved to $where", job.folder) }
                    else -> {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            made.mapNotNull { (_, f) -> com.quadrant.app.data.Attachments.importFile(context, Uri.fromFile(f), f.name, job.folder) }
                        }.forEach { repo.addFile(it) }
                        Sfx.play(Sound.DONE)
                        pdfToolsOpen = false
                        say("${made.size} PDFs saved to $where" + if (made.size < docs.size) ". ${docs.size - made.size} couldn't be made" else "")
                    }
                }
            }
        })
        pdfPassword?.let { (f, locked) ->
            PasswordDialog(
                title = if (locked) "Remove the password" else "Add a password",
                confirm = !locked,
                error = pdfPasswordError,
                hint = if (locked) "The password this PDF opens with." else "It will open only with this password, here and anywhere it is shared. There is no way to recover a forgotten one.",
                action = if (locked) "Remove" else "Lock it",
                onDismiss = { pdfPassword = null },
            ) { pw ->
                // One job at a time: a second tap mid way would read the file while it is rewritten.
                if (pdfPasswordBusy) return@PasswordDialog
                pdfPasswordBusy = true
                scope.launch {
                    val target = com.quadrant.app.data.Attachments.file(context, "file-" + f.id, f.name)
                    val done = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching {
                            val made = if (locked) com.quadrant.app.data.PdfOps.unlock(context, Uri.fromFile(target), f.label, pw)
                                else com.quadrant.app.data.PdfOps.protect(context, Uri.fromFile(target), f.label, pw)
                            made.copyTo(target, overwrite = true); made.delete()
                            target.length()
                        }
                    }
                    pdfPasswordBusy = false
                    done.onSuccess { bytes ->
                        repo.fileChanged(f.id, bytes)
                        pdfPassword = null
                        Sfx.play(Sound.DONE)
                        say(if (locked) "${f.label} opens without a password now" else "${f.label} is locked with a password")
                    }.onFailure { e ->
                        pdfPasswordError = if (e is com.quadrant.app.data.PdfOps.Locked) "That isn't the password." else "That couldn't be done to this PDF."
                    }
                }
            }
        }
        PdfViewer(
            file = viewingPdf?.first,
            title = viewingPdf?.second.orEmpty(),
            onClose = { viewingPdf = null },
            // Under the name it has here, not the one it had on arrival (7.7.6).
            onShare = { f -> shareAs(f, viewingPdf?.second?.takeIf { it.isNotBlank() } ?: f.name, "application/pdf") },
            onToNote = { f -> pdfToNote(Uri.fromFile(f), f.name) },
            onPrint = { f -> com.quadrant.app.data.Printing.printPdf(context, f, f.nameWithoutExtension) },
            onSaveCopy = { f -> savingPdf = f; runCatching { savePdfCopy.launch(viewingPdf?.second?.takeIf { it.endsWith(".pdf", true) } ?: f.name) }.onFailure { say("No file picker on this phone") } },
            onOpenElsewhere = { f ->
                val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(pdfUri(f), "application/pdf").addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                runCatching { context.startActivity(intent) }.onFailure { say("No other app here opens PDFs") }
            },
        )
        SignPdfScreen(signPdf, onDone = { f -> signPdf = null; keepPdf(f, "Signed and saved to Files") }, onClose = { signPdf = null })
        FillFormScreen(fillPdf, onDone = { f -> fillPdf = null; keepPdf(f, "Filled in and saved to Files") }, onClose = { fillPdf = null })
        splitPdf?.let { (pdf, pages) ->
            SplitPdfDialog(pdf, pages, onDismiss = { splitPdf = null }, onSplit = { each, from, to ->
                splitPdf = null
                scope.launch {
                    pdfBusy = "Splitting…"
                    val made = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching {
                            com.quadrant.app.data.PdfEdit.split(context, pdf.uri, pdf.name.substringBeforeLast('.'), each, from, to).mapNotNull { f ->
                                com.quadrant.app.data.Attachments.importFile(context, Uri.fromFile(f), f.name, "")
                            }
                        }.getOrDefault(emptyList())
                    }
                    pdfBusy = null
                    made.forEach { repo.addFile(it) }
                    pdfToolsOpen = false
                    say(if (made.isEmpty()) "That PDF couldn't be split" else "${made.size} PDF${if (made.size == 1) "" else "s"} saved to Files")
                }
            })
        }
        HabitsSheet(
            visible = habitsOpen, habits = habits,
            onToggle = { h, d ->
                val finishing = !h.doneOn(d)
                Sfx.play(if (finishing) Sound.DONE else Sound.TAP)
                scope.launch { repo.toggleHabit(h.id, d) }
            },
            onSave = { h ->
                val isNew = habits.none { it.id == h.id }
                Sfx.play(Sound.ADD); scope.launch { repo.saveHabit(h) }; say(if (isNew) "Habit added" else "Habit saved")
            },
            onDelete = { h -> Sfx.play(Sound.DELETE); scope.launch { repo.deleteHabit(h.id) }; say("Habit deleted") },
            onDismiss = { habitsOpen = false },
            goals = goals, tasks = tasks,
            onSaveGoal = { g -> val isNew = goals.none { it.id == g.id }; Sfx.play(if (g.done) Sound.DONE else Sound.ADD); scope.launch { repo.shared.saveGoal(g) }; say(if (g.done) "Goal reached" else if (isNew) "Goal set" else "Goal saved") },
            onTrashGoal = { g -> Sfx.play(Sound.DELETE); scope.launch { repo.shared.trashGoal(g.id) }; say("Goal removed") },
        )
        TemplatesSheet(
            visible = templatesOpen, templates = templates,
            onUse = { t -> scope.launch { val line = repo.useTemplate(t); Sfx.play(Sound.ADD); templatesOpen = false; say(line) } },
            onSave = { t -> scope.launch { repo.shared.saveTemplate(t); say("Template saved") } },
            onDelete = { t -> scope.launch { repo.shared.deleteTemplate(t.id); say("Template deleted", undo = { scope.launch { repo.shared.saveTemplate(t) } }) } },
            onDismiss = { templatesOpen = false },
        )
        ReviewSheet(
            visible = reviewShown != null, review = reviewShown,
            onSaveNote = { rv ->
                scope.launch {
                    val body = rv.sections.filter { it.second.isNotEmpty() }.joinToString("\n\n") { (h, l) -> "## $h\n" + l.joinToString("\n") { "- $it" } } +
                        if (rv.suggestions.isEmpty()) "" else "\n\n## Suggestions\n" + rv.suggestions.joinToString("\n") { "- $it" }
                    repo.addNote(rv.title, body)
                    reviewShown = null
                    say("Review saved to Notes")
                }
            },
            onDismiss = { reviewShown = null },
        )
        ListBuilderScreen(
            visible = listOpen, lines = listLines, defaultReminder = settings.defaultReminderMin,
            onSend = { text ->
                listOpen = false
                listLines.clear(); listLines.add("")
                // A long list is checked over in Schedule it first (7.7.0); a short one goes straight to Quado.
                if (com.quadrant.core.assist.ScheduleIt.wants(text)) openSchedule(text, true)
                else {
                    quadoPending = text
                    scope.launch { pager.animateScrollToPage(pageFor(Tab.ASSISTANT)) }
                }
            },
            onClose = { listOpen = false },
        )
        ScheduleItScreen(
            visible = scheduleOpen, seed = scheduleSeed, check = scheduleCheck,
            calendars = calendars, defaultReminder = settings.defaultReminderMin,
            tasks = tasks, events = events, notes = notes,
            onAdd = { list, rows ->
                scheduleOpen = false
                // Added here, not on Quado's page, so it goes in even when that page was never opened
                // (from onboarding or quick capture); the page then shows it in the chat with Undo on each.
                val kept = rows.filter { it.keep && it.proposal != null }
                val items = kept.map { it.proposal!! }
                val applied = com.quadrant.core.data.Quota.fits(items.map { it.suggestion }, items.indices.toSet(), com.quadrant.core.data.Quota.of(settings)).sorted()
                val left = items.size - applied.size
                if (applied.any { val s = items[it].suggestion; (s is Suggestion.NewTask && s.task.reminderMin != Reminder.NONE) || (s is Suggestion.NewEvent && s.event.reminderMin != Reminder.NONE) }) ensureNotificationPermission()
                val made = applied.map { items[it] }
                scope.launch {
                    made.forEach { repo.perform(it.suggestion) }
                    Sfx.play(Sound.ADD)
                    if (left > 0) repo.quotaRefusedAt.value = nowMillis()
                    val reply = com.quadrant.core.assist.ScheduleIt.reply(applied.map { kept[it] }, left)
                    say(reply, undo = if (made.isEmpty()) null else undoing { made.reversed().forEach { repo.undo(it.suggestion) } })
                    // Onboarding covers the banner: say it where it can be seen.
                    if (!settings.onboarded) android.widget.Toast.makeText(context, reply, android.widget.Toast.LENGTH_LONG).show()
                    quadoSchedule = list to com.quadrant.core.assist.Quado.Answer(made, reply = reply)
                    if (settings.onboarded) pager.animateScrollToPage(pageFor(Tab.ASSISTANT))
                }
            },
            onClose = { scheduleOpen = false },
            onSay = { say(it) },
        )
        // Lectures and meetings are Plus; a voice note is for everyone.
        val listenPlan = keyPlan
        LaunchedEffect(listenKind) {
            val needs = listenKind?.feature
            if (needs != null && !listenPlan.has(needs)) {
                nudge = needs
                listenKind = null
            }
        }
        ListenScreen(
            kind = listenKind?.takeIf { k -> k.feature == null || listenPlan.has(k.feature!!) },
            defaultReminder = settings.defaultReminderMin,
            onSave = { note, adds, recording ->
                scope.launch {
                    var id = ""
                    if (note != null) {
                        id = repo.addNote(note.title, note.body)
                        if (id.isBlank()) { say("No room for more this week"); return@launch }
                        recording?.let { f ->
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.quadrant.app.data.Attachments.importAudio(context, id, f) }?.let { repo.addAttachment(id, it) }
                        }
                    }
                    // What the listen found goes in the way everything Quado makes does: counted, and undoable.
                    adds.forEach { repo.perform(it) }
                    listenKind = null
                    Sfx.play(Sound.ADD)
                    val line = com.quadrant.core.assist.Listen.Result(null, adds).addsLine
                    say(when {
                        note == null -> "Added $line"
                        adds.isEmpty() -> "Saved to Notes"
                        else -> "Saved to Notes, with $line"
                    })
                    if (id.isNotBlank()) openNoteId = id
                }
            },
            onClose = { listenKind = null },
        )
        PlanTomorrowSheet(
            visible = tomorrowOpen, tasks = tasks, events = events,
            onApply = { sorts, picks ->
                tomorrowOpen = false
                scope.launch {
                    val today = kotlinx.datetime.LocalDate.now()
                    val before = tasks.filter { it.id in sorts.keys || picks.any { p -> p.id == it.id } }
                    val dropped = sorts.filterValues { it == com.quadrant.core.assist.Tomorrow.Sort.DROP }.keys
                    sorts.forEach { (id, how) ->
                        val t = tasks.firstOrNull { it.id == id } ?: return@forEach
                        // Done goes the usual way, so it counts towards streaks and Performance.
                        if (how == com.quadrant.core.assist.Tomorrow.Sort.DONE) { if (!t.done) repo.toggleTask(id) }
                        else com.quadrant.core.assist.Tomorrow.sorted(t, how, today)?.let { repo.updateTask(it) }
                    }
                    if (dropped.isNotEmpty()) repo.trashTasks(dropped)
                    picks.forEach { p -> repo.tasksNow().firstOrNull { it.id == p.id }?.let { repo.updateTask(com.quadrant.core.assist.Tomorrow.picked(it, today)) } }
                    Sfx.play(Sound.DONE)
                    say(if (picks.isEmpty()) "Tomorrow is set" else "Tomorrow is set: ${picks.size} to do first", undo = undoing {
                        if (dropped.isNotEmpty()) repo.untrashTasks(dropped)
                        before.forEach { repo.updateTask(it) }
                    })
                }
            },
            onDismiss = { tomorrowOpen = false },
        )
        // A voice note on a task (7.2.0): the recording kept on the task, a summary in its notes.
        ListenScreen(
            kind = if (taskVoice != null) ListenKind.VOICE_NOTE else null,
            forTask = taskVoice?.text,
            onSave = { note, _, recording ->
                val t = taskVoice ?: return@ListenScreen
                taskVoice = null
                scope.launch {
                    val now = tasks.firstOrNull { it.id == t.id } ?: t
                    val att = recording?.let { f -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.quadrant.app.data.Attachments.importAudio(context, now.filesKey, f) } }
                        ?.let { it.copy(label = note?.title?.takeIf { n -> n.isNotBlank() && n != "Voice note" } ?: "Voice note, ${com.quadrant.core.time.Dates.prettyIso(kotlinx.datetime.LocalDate.now().toString())}") }
                    val summary = note?.body.orEmpty().trim()
                    val desc = if (summary.isBlank()) now.description else (now.description.trimEnd() + (if (now.description.isBlank()) "" else "\n\n") + "Voice note: " + summary).trim()
                    repo.updateTask(now.copy(description = desc, recordings = now.recordings + listOfNotNull(att), updatedAt = nowMillis()))
                    Sfx.play(Sound.ADD)
                    say("Voice note saved on the task")
                    editingTask = now; taskSheetOpen = true
                }
            },
            onClose = { taskVoice = null },
        )
        VaultScreen(
            visible = vaultOpen,
            unlock = { ok, fail -> (context as? MainActivity)?.authenticate("Open the vault", onSuccess = ok, onFail = fail) ?: fail("This screen can't ask for a fingerprint.") },
            onViewPdf = { f, name -> viewingPdf = f to name },
            onSay = { say(it) },
            onClose = { vaultOpen = false },
        )
        // A sheet covers the usual banner, so while one is up the banner sits at the top. Onboarding covers it
        // too (7.18.3 play test: "Quado needs the camera" and import messages showed nowhere while setting up).
        if (!settings.onboarded || daySheetDate != null || completedOpen || importChooser || importFound != null || pdfToolsOpen || viewingPdf != null || scanJob != null || pageJob != null || addTextPdf != null || redactPdf != null || watermarkPdf != null || cropPdf != null || habitsOpen || templatesOpen || reviewShown != null || listOpen || scheduleOpen || listenKind != null || taskVoice != null || tomorrowOpen || vaultOpen) {
            Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
                Banner(banner, action = bannerUndo?.let { "Undo" to it }, onDismiss = { banner = null; bannerUndo = null })
            }
        }

        // A recording being heard: what it is, how far along, and a way to stop.
        hearing?.let { name ->
            Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 96.dp, start = 16.dp, end = 16.dp), contentAlignment = Alignment.BottomCenter) {
                com.quadrant.app.ui.HearingCard(name, hearingProgress, onCancel = { hearingCancel = true })
            }
        }

        // The short tour runs once onboarding is done, and again on request from Settings.
        Tutorial(
            visible = settings.onboarded && !settings.seenTutorial,
            onNavigate = { t ->
                val tab = when (t) { TourTarget.MATRIX -> Tab.MATRIX; TourTarget.CALENDAR -> Tab.CALENDAR; TourTarget.NOTES -> Tab.NOTES; TourTarget.QUADO -> Tab.ASSISTANT; TourTarget.SETTINGS -> Tab.SETTINGS }
                scope.launch { pager.animateScrollToPage(pageFor(tab), animationSpec = spring(dampingRatio = 0.9f, stiffness = 260f)) }
            },
            onShow = { what ->
                // Each example is made once, however the tour is walked.
                // The tour's examples are real items, so the person sees the app do the thing
                // rather than being told about it. They all carry the tour's own id prefix.
                scope.launch {
                    val today = LocalDate.now()
                    when (what) {
                        TourShow.MATRIX_TASKS -> repo.addDemo(tasks = com.quadrant.core.data.TourDemo.tasks(today))
                        TourShow.QUICK_TASK -> repo.addDemo(tasks = listOf(com.quadrant.core.data.TourDemo.quickAdd()))
                        TourShow.EVENTS -> repo.addDemo(events = com.quadrant.core.data.TourDemo.events(today))
                        TourShow.NOTE -> repo.addDemo(notes = listOf(com.quadrant.core.data.TourDemo.note()))
                        TourShow.NOTHING -> {}
                    }
                    Sfx.play(Sound.ADD)
                }
            },
            // The practice step: the person asks in Quado's own box; the card counts and suggests.
            tries = tourTries,
            onPractice = { tourPracticing = it },
            onFill = { quadoFill = it },
            onPracticeInset = { tourInset = it },
            onClearExamples = {
                tourTries = 0
                scope.launch {
                    val ids = com.quadrant.core.data.TourDemo.ids()
                    repo.deleteTasksForever(ids)
                    repo.deleteEventsForever(ids)
                    repo.deleteNotesForever(ids)
                }
                // What the practice asks made goes too; an answer still on its way is tidied when it lands.
                if (tourAwaiting > 0) tourTidyLate = true
                tidyTour()
            },
            onDone = {
                scope.launch {
                    repo.setSeenTutorial(true)
                    pager.animateScrollToPage(pageFor(Tab.MATRIX))
                }
            },
        )
        // Free's ceiling: the repository refuses, and this is where the person hears about it.
        // A card above the tab bar, never a dialog: nothing dims and nothing is blocked.
        val refusedAt by repo.quotaRefusedAt.collectAsStateWithLifecycle()
        var quotaSeen by remember { mutableStateOf(0L) }
        val roomState = if (refusedAt > 0L && refusedAt != quotaSeen && nudge == null) remember(refusedAt) {
            com.quadrant.core.data.Quota.of(settings)
        } else null
        // A card belongs to the page it came up on: swiping to another tab puts it away, the same
        // as Not now (6.36.1). A card raised on the way to a page (Lecture from a shortcut)
        // belongs to the page being headed for, so it stays.
        val upsellUp = nudge != null || roomState != null
        var upsellPage by remember { mutableStateOf(-1) }
        LaunchedEffect(upsellUp) { upsellPage = if (upsellUp) pager.targetPage else -1 }
        LaunchedEffect(upsellPage) {
            if (upsellPage < 0) return@LaunchedEffect
            androidx.compose.runtime.snapshotFlow { pager.currentPage != upsellPage && pager.targetPage != upsellPage }
                .collect { away -> if (away) { nudge = null; if (refusedAt > 0L) quotaSeen = refusedAt } }
        }
        RoomUpsell(
            state = roomState,
            onNotNow = { quotaSeen = refusedAt },
            onSee = {
                quotaSeen = refusedAt
                settingsJump = "plans"
                scope.launch { pager.animateScrollToPage(pageFor(Tab.SETTINGS)) }
            },
        )
        // Plus or Ultra just came on (7.3.0): the celebration, once, over everything.
        val planNow = keyPlan
        var planBefore by remember { mutableStateOf<com.quadrant.core.data.Plan?>(null) }
        var celebrating by remember { mutableStateOf<com.quadrant.core.data.Plan?>(null) }
        LaunchedEffect(planNow) {
            if (com.quadrant.core.data.Unlocked.isStepUp(planBefore, planNow)) { nudge = null; celebrating = planNow }
            planBefore = planNow
        }
        FeatureUpsell(
            feature = nudge,
            onNotNow = { nudge = null },
            onSee = { nudge = null; settingsJump = "plans"; scope.launch { pager.animateScrollToPage(pageFor(Tab.SETTINGS)) } },
        )
        UnlockCelebration(celebrating, onDone = { celebrating = null })
        // Accounts (7.9): check ins, links the camera opened, the QR and restore dialogs.
        com.quadrant.app.account.AccountPhone.Host(say = { say(it) })

        // What's new (7.5.7): once after an update, never during onboarding, the tour or the lock.
        val behind = settings.onboarded && settings.seenTutorial && !appLocked && com.quadrant.core.data.WhatsNew.shouldShow(settings.seenVersion)
        var whatsNew by remember { mutableStateOf<List<com.quadrant.core.data.WhatsNew.Release>>(emptyList()) }
        var whatsNewOpen by remember { mutableStateOf(false) }
        var changelogOpen by remember { mutableStateOf(false) }
        LaunchedEffect(behind) {
            if (!behind) return@LaunchedEffect
            kotlinx.coroutines.delay(900)
            whatsNew = com.quadrant.core.data.WhatsNew.since(settings.seenVersion)
            whatsNewOpen = whatsNew.isNotEmpty()
        }
        fun seen() { whatsNewOpen = false; scope.launch { repo.setSeenVersion(com.quadrant.core.data.WhatsNew.current) } }
        com.quadrant.ui.WhatsNewSheet(whatsNewOpen, whatsNew, onGotIt = { seen() }, onChangelog = { seen(); changelogOpen = true })
        if (changelogOpen) com.quadrant.ui.ChangelogDialog(onClose = { changelogOpen = false })
    }
    }
}


