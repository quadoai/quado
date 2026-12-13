package com.quadrant.ui

import com.quadrant.core.data.helper
import com.quadrant.core.data.withHelper

import com.quadrant.ui.TextButton
import com.quadrant.ui.AlertDialog

import com.quadrant.core.data.SettingsCategories

import com.quadrant.core.data.NavTab
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import com.quadrant.core.time.Dates
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.animateColorAsState
import androidx.compose.material3.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.AppPalette
import com.quadrant.core.data.Holidays
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Reminder
import com.quadrant.core.data.ThemeMode
import com.quadrant.core.data.Settings
import com.quadrant.core.data.Stats
import com.quadrant.core.data.Task
import com.quadrant.core.data.TaskColor
import com.quadrant.core.data.AnimationLevel
import com.quadrant.core.data.UserCalendar
import kotlinx.datetime.LocalDate
import kotlinx.coroutines.launch
import com.quadrant.core.time.*

class SettingsActions(
    val onName: (String) -> Unit,
    val onLastName: (String) -> Unit = {},
    /** Opens "Bring things in" — tasks and notes from other apps or pictures. */
    val onBringIn: () -> Unit = {},
    val onTheme: (ThemeMode) -> Unit,
    val onPalette: (AppPalette) -> Unit,
    val onConfirmDeleteChange: (Boolean) -> Unit,
    val onNotifications: (Boolean) -> Unit,
    val onSound: (Boolean) -> Unit,
    val onDefaultReminder: (Int) -> Unit,
    /** Auto Brief (the morning summary until 7.7.6): on or off, and when. */
    val onMorningSummary: (Boolean, String?) -> Unit = { _, _ -> },
    /** Auto Brief's days ("" every day) and the week ahead. */
    val onAutoBriefDays: (String) -> Unit = {},
    val onAutoBriefWeek: (Boolean) -> Unit = {},
    /** The briefs beside the first, as [com.quadrant.core.data.AutoBrief.moreKey] (7.18.1). */
    val onMoreBriefs: (String) -> Unit = {},
    /** Sends today's brief now. */
    val onBriefNow: () -> Unit = {},
    /** Today's brief as it would come, for the preview. */
    val briefPreview: () -> com.quadrant.core.data.AutoBrief.Brief? = { null },
    val onHolidayRegion: (String, Boolean) -> Unit,
    /** Connected calendars (7.19.0): the links kept on this device, and the phone's own (null where there are none). */
    val calendarLinks: List<com.quadrant.core.data.LinkedCalendars.Link> = emptyList(),
    val phoneCalendars: Boolean? = null,
    val onPhoneCalendars: (Boolean) -> Unit = {},
    val onAddCalendarLink: (String, (String?) -> Unit) -> Unit = { _, done -> done("Not available here") },
    val onRemoveCalendarLink: (String) -> Unit = {},
    /** Re-run the post-onboarding tour from How to use. */
    val onReplayTutorial: () -> Unit,
    val onNewCalendar: () -> Unit,
    val onEditCalendar: (UserCalendar) -> Unit,
    val onCalendarVisible: (UserCalendar, Boolean) -> Unit,
    val onDeleteCalendar: (UserCalendar) -> Unit,
    val onUiScale: (Float) -> Unit,
    val onNavOrder: (List<NavTab>) -> Unit,
    val onFont: (com.quadrant.core.data.AppFont) -> Unit,
    /** Null means notes read in the app's face. */
    val onNoteFont: (com.quadrant.core.data.AppFont?) -> Unit,
    val onSyncField: (SyncField) -> Unit,
    val onSyncNow: () -> Unit,
    val onSyncTest: () -> Unit,
    /** Takes the sealed file off Quado's server (7.9); the phone keeps everything. */
    val onSyncForget: () -> Unit = {},
    val onLanField: (LanField) -> Unit,
    val onAnimations: (AnimationLevel) -> Unit,
    /** Found for you (2026-11-29): the switch, and whether the system has given notification access. */
    val onReadNotifications: (Boolean) -> Unit = {},
    val notificationAccess: Boolean = false,
    val onOpenFound: () -> Unit = {},
    val onTileLook: (com.quadrant.core.data.TileLook) -> Unit = {},
    val onIcsNotice: (Boolean) -> Unit = {},
    val onExportBackup: () -> Unit,
    val onImportBackup: () -> Unit,
    val onBackupEncrypt: (Boolean) -> Unit,
    val onBackupIncludeSettings: (Boolean) -> Unit,
    /** Restore the safety copy written before the last restore. */
    val onRestoreSafety: () -> Unit,
    val onAppLock: (Boolean) -> Unit,
    val onNotesAutosave: (Boolean) -> Unit,
    val onNotesOpenPreview: (Boolean) -> Unit,
    val onNotesCursorInBody: (Boolean) -> Unit,
    val onNotesScrollTop: (Boolean) -> Unit,
    val onAllowSpeechService: (Boolean) -> Unit,
    val onNotesDefaultColor: (TaskColor) -> Unit,
    val onTrashDays: (Int) -> Unit,
    val onImageMode: (com.quadrant.core.data.ImageMode) -> Unit,
    val onPlan: (com.quadrant.core.data.Plan) -> Unit,
    /** Stores a pasted key; blank removes it. */
    val onLicenceKey: (String) -> Unit = {},
    /** Opens the page where keys are sold. */
    val onBuyKey: (com.quadrant.core.data.Plan, String) -> Unit = { _, _ -> },
    /** Opens one of the Quadrant page's links; a blank one says what is coming instead. */
    val onOpenLink: (url: String, comingSoon: String) -> Unit = { _, _ -> },
    /** Reads a key out of a file the person saved — an email attachment, usually. */
    val onOpenKeyFile: () -> Unit = {},
    val onResetStats: () -> Unit,
    /** Removes every task, event and note. Settings stay. */
    val onDeleteAllContent: () -> Unit = {},
    val onCopied: () -> Unit,
    val onQuadoProfile: (String) -> Unit = {},
    /** Quado may look at how the app is used to set it up (7.0.0). */
    val onTailorAllowed: (Boolean) -> Unit = {},
    /** Asks Quado to set the app up now, in the Quado tab, where every change has an Undo. */
    val onTailorNow: () -> Unit = {},
    /** The working day Plan my day fits things into. */
    val onWorkingDay: (start: String?, end: String?) -> Unit = { _, _ -> },
    /** The evening Plan tomorrow nudge's time, blank for off (7.2.0). */
    val onPlanTomorrowAt: (String) -> Unit = {},
    /** Quado says when the day changes under a plan (7.2.0). */
    val onReplanWatch: (Boolean) -> Unit = {},
    /** The day in one look at the top of Quado (7.2.0). */
    val onBriefCard: (Boolean) -> Unit = {},
    /** A helper on or off (7.9.0, [com.quadrant.core.data.Helper]). */
    val onHelper: (com.quadrant.core.data.Helper, Boolean) -> Unit = { _, _ -> },
    val onClearQuadoHistory: () -> Unit = {},
    /** Frees the engine's cache; the callback reports how many bytes went. */
    val onClearQuadoCache: ((Long) -> Unit) -> Unit = {},
)

@Composable
fun SettingsScreen(
    settings: Settings,
    stats: Stats,
    tasks: List<Task>,
    /** Tasks in the trash — finished ones there still count on the Performance page. */
    trashedTasks: List<Task> = emptyList(),
    /** Opens the Completed list from the Performance page. */
    onShowCompleted: () -> Unit = {},
    eventCount: Int,
    noteCount: Int,
    calendars: List<UserCalendar>,
    notificationsGranted: Boolean,
    /** When the safety copy from the last restore was written, or null. */
    safetyBackupAt: Long?,
    quadoReady: Boolean,
    /** What the last sync did: whether it worked, what it said, and when. */
    lastSync: Triple<Boolean, String, Long>? = null,
    actions: SettingsActions,
    /** A section to scroll to on arrival ("plans"), consumed through [onJumped]. */
    jumpTo: String? = null,
    onJumped: () -> Unit = {},
) {
    val clipboard = LocalClipboardManager.current
    val platform = LocalPlatform.current
    val version = remember { platform.appVersion() ?: "1.0" }
    var showLicense by remember { mutableStateOf(false) }
    var showLicences by remember { mutableStateOf(false) }
    var showChangelog by remember { mutableStateOf(false) }
    var showReset by remember { mutableStateOf(false) }
    var showWipe by remember { mutableStateOf(false) }
    var editName by remember { mutableStateOf(false) }

    val scroll = rememberScrollState()
    var plansY by remember { mutableStateOf<Int?>(null) }
    // Which category is open; null is the list of categories.
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    // "See plans" from anywhere opens Account and scrolls to the plan.
    LaunchedEffect(jumpTo) {
        when {
            jumpTo == "plans" -> page = "account"
            jumpTo != null && SettingsCategories.of(jumpTo) != null -> { page = jumpTo; onJumped() }
        }
    }
    LaunchedEffect(jumpTo, plansY, page) {
        if (jumpTo == "plans" && page == "account" && plansY != null) { scroll.animateScrollTo(plansY!!); onJumped() }
    }
    // A category starts at its top, not wherever the last one was scrolled to.
    LaunchedEffect(page) { if (jumpTo != "plans") scroll.scrollTo(0) }
    BackHandler(enabled = page != null && LocalPageShown.current) { page = null }
    val homeQuota = com.quadrant.core.data.Quota.of(settings)
    // Each page's cards arrive in turn when it opens, as the tour's points do (7.6.0).
    ArrivalScope(page) {
    Column(modifier = Modifier.fillMaxSize()) {
        val open = SETTINGS_PAGES.firstOrNull { it.key == page }
        if (open == null) {
            PageHeader(title = "Settings", eyebrow = "Quado")
        } else {
            // Inside a category: its name, and the way back to the list.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
            ) {
                IconChip(QIcons.ArrowBack, "All settings", onClick = { page = null })
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("SETTINGS", style = MaterialTheme.typography.labelSmall)
                    Text(open.title, style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .enterOn(page)
                .verticalScroll(scroll)
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Settings opens on a list of categories, each one page. Six tabs of mixed cards
            // made people hunt; a category says what is inside before you open it.
            if (page == null) {
                SettingsHome(settings = settings, lastSync = lastSync, quota = homeQuota, query = query, onQuery = { query = it }, onOpen = { page = it; query = "" })
            }
            if (page == "account") {
            // ---- Profile ----
            Column {
                SectionLabel("Profile")
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier.size(44.dp).background(Accent.copy(alpha = 0.18f), CircleShape).border(1.dp, Accent.copy(alpha = 0.4f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(settings.userName.trim().take(1).uppercase().ifBlank { "Q" }, color = Accent, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(listOf(settings.userName, settings.userLastName).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Add your name" }, color = if (settings.userName.isBlank()) TextMuted else TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                stats.firstUseAt.takeIf { it > 0 }?.let { "Using Quado since ${Dates.prettyIsoLong(Dates.isoFromMillis(it))}" } ?: "Welcome",
                                color = TextMuted, fontSize = 12.sp,
                            )
                        }
                        IconChip(QIcons.Edit, "Edit name", onClick = { editName = true })
                    }

                }
            }
            // ---- Plan ----
            Column(modifier = Modifier.onGloballyPositioned { plansY = it.positionInParent().y.toInt() }) {
                SectionLabel("Plan")
                SectionCard {
                    PlanPanel(
                        licenceKey = settings.licenceKey,
                        pendingKey = settings.pendingKey,
                        onApply = actions.onLicenceKey,
                        onRemove = { actions.onLicenceKey("") },
                        onBuy = actions.onBuyKey,
                        onOpenFile = actions.onOpenKeyFile,
                        quota = com.quadrant.core.data.Quota.of(settings),
                    )
                    // A purchase belongs with the plan (2026-11-28: moved here from Sync).
                    Spacer(Modifier.height(10.dp))
                    QButton("Restore a purchase", onClick = { platform.restorePurchase() }, primary = false, modifier = Modifier.fillMaxWidth())
                }
            }
            }
            if (page == "appearance") {
            // ---- Appearance ----
            Column {
                SectionLabel("Appearance")
                SectionCard {
                    Text("Appearance", color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(8.dp))
                    ThemePicker(ThemeMode.fromKey(settings.themeMode), com.quadrant.core.data.AppPalette.fromKey(settings.palette), { actions.onTheme(it) }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(16.dp))
                    Text("Accent", color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(8.dp))
                    // Black and white and black and silver draw in their own ink: the accent waits for a colour theme.
                    val ink = ThemeMode.fromKey(settings.themeMode)
                    PaletteRow(selected = AppPalette.fromKey(settings.palette), onSelect = actions.onPalette, enabled = !ink.fixedAccent)
                    ink.accentNote?.let { Text(it, color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 6.dp)) }
                    Spacer(Modifier.height(16.dp))
                    // Every face is shown in itself: the only honest way to choose a typeface.
                    val face = com.quadrant.core.data.AppFont.fromKey(settings.font)
                    Text("Typeface", color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(2.dp))
                    Text(face.blurb, color = TextMuted, fontSize = 12.sp)
                    Spacer(Modifier.height(10.dp))
                    FontRow(selected = face, onSelect = { f -> f?.let(actions.onFont) })
                }
            }
            // ---- Size ----
            Column {
                SectionLabel("Size")
                SectionCard(padding = 0) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        UiScaleControl(uiScale = settings.uiScale, onScale = actions.onUiScale)
                    }
                }
            }
            // 2026-11-28 settings pass: set once and left alone, so folded and named.
            CollapsibleSection(label = "More options", summary = "Bottom bar tabs, animation, Quick Settings tiles") {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text("Bottom bar", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(2.dp))
                        Text("Settings is one swipe past either end, so the tabs are always one swipe apart.", color = TextMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(12.dp))
                        NavBarEditor(
                            order = NavTab.order(settings.navOrder),
                            onChange = actions.onNavOrder,
                        )
                    }
                    Divider()
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text("Animation", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(2.dp))
                        Text(AnimationLevel.fromKey(settings.animations).blurb, color = TextMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
                        SegmentedBar(AnimationLevel.entries.map { Seg(it.label) }, AnimationLevel.entries.indexOfFirst { it.key == settings.animations }, { actions.onAnimations(AnimationLevel.entries[it]) })
                    }
                    Divider()
                    // The Quick Settings tiles in the pull down shade (7.0.9).
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        val look = com.quadrant.core.data.TileLook.fromKey(settings.tileLook)
                        Text("Quick Settings tiles", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(2.dp))
                        Text(look.blurb, color = TextMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
                        val looks = com.quadrant.core.data.TileLook.entries
                        SegmentedBar(looks.map { Seg(it.label) }, looks.indexOf(look), { actions.onTileLook(looks[it]) })
                    }
            }
            }
            if (page == "notes") {
            // ---- Notes ----
            Column {
                SectionLabel("Notes")
                SectionCard(padding = 0) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        val noteFace = settings.noteFont.takeIf { it.isNotBlank() }?.let { com.quadrant.core.data.AppFont.fromKey(it) }
                        Text("Writing typeface", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            noteFace?.blurb ?: "Notes read in the same face as the rest of the app.",
                            color = TextMuted, fontSize = 12.sp,
                        )
                        Spacer(Modifier.height(10.dp))
                        FontRow(
                            selected = noteFace, sameAsApp = true,
                            onSelect = { actions.onNoteFont(it) },
                        )
                    }
                    Divider()
                    ToggleRow(
                        title = "Autosave",
                        subtitle = "Saves as you type and when you leave the editor. Off means the Save button and leaving.",
                        checked = settings.notesAutosave,
                        onChange = actions.onNotesAutosave,
                    )
                    Divider()
                    ToggleRow(
                        title = "Open in read mode",
                        subtitle = "Existing notes open as text you can read and tick off. Tap Edit to change the words.",
                        checked = settings.notesOpenPreview,
                        onChange = actions.onNotesOpenPreview,
                    )
                    Divider()
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text("Default note colour", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(2.dp))
                        Text(TaskColor.fromKey(settings.notesDefaultColor).let { if (it == TaskColor.NONE) "None" else it.label }, color = TextMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.horizontalScroll(rememberScrollState()).padding(5.dp)) {
                            TaskColor.entries.forEach { c ->
                                val on = settings.notesDefaultColor == c.key
                                Box(
                                    modifier = Modifier.chosenMark(on, if (c == TaskColor.NONE) TextPrimary else c.color()).size(26.dp).drawnOutline(on, CircleShape, TextPrimary, outset = 3.dp).clip(CircleShape)
                                        .background(if (c == TaskColor.NONE) Surface3 else c.color())
                                        .border(1.dp, BorderAccent, CircleShape)
                                        .clickable { actions.onNotesDefaultColor(c) },
                                )
                            }
                        }
                    }
                }
            }
            // The rest, folded (2026-11-28 settings pass: the most used first, the rare ones named here).
            CollapsibleSection(label = "More options", summary = "Where the cursor starts, checklists, pictures, how long the trash keeps things") {
                    ToggleRow(
                        title = "Start writing in the body",
                        subtitle = "New notes put the cursor in the body rather than the title.",
                        checked = settings.notesCursorInBody,
                        onChange = actions.onNotesCursorInBody,
                    )
                    Divider()
                    ToggleRow(
                        title = "Scroll to top when unticking",
                        subtitle = "Unticking a checklist item scrolls back to the top of the note.",
                        checked = settings.notesScrollTopOnUncheck,
                        onChange = actions.onNotesScrollTop,
                    )
                    Divider()
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text("Pictures put into notes", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(10.dp))
                        // One choice: a segmented bar, not radio rows (2026-11-28 settings pass).
                        val modes = com.quadrant.core.data.ImageMode.entries
                        val mode = modes.firstOrNull { it.key == settings.imageMode } ?: com.quadrant.core.data.ImageMode.COMPRESSED
                        SegmentedBar(modes.map { Seg(it.label) }, modes.indexOf(mode), { actions.onImageMode(modes[it]) })
                        Spacer(Modifier.height(8.dp))
                        Text(mode.blurb + " Applies to new pictures and scans.", color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp)
                    }
                    Divider()
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text("Keep deleted things for", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(2.dp))
                        Text("Deleted notes, events and tasks wait in the trash this long before they are removed for good.", color = TextMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
                        val keeps = listOf(7, 14, 30, 90)
                        SegmentedBar(keeps.map { Seg("$it days") }, keeps.indexOf(settings.trashKeepDays), { actions.onTrashDays(keeps[it]) })
                    }
            }
            }
            if (page == "calendar") {
            // ---- Your day (Plan my day fits things into it) ----
            Column {
                SectionLabel("Your day")
                SectionCard(padding = 0) {
                    var pickStart by remember { mutableStateOf(false) }
                    var pickEnd by remember { mutableStateOf(false) }
                    fun t(v: String) = runCatching { kotlinx.datetime.LocalTime.parse(v) }.getOrNull()
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("Starts and ends", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text("Plan my day fits your tasks between these times.", color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp)
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        QButton(Dates.time12(settings.dayStart), onClick = { pickStart = true }, primary = false, modifier = Modifier.weight(1f))
                        QButton(Dates.time12(settings.dayEnd), onClick = { pickEnd = true }, primary = false, modifier = Modifier.weight(1f))
                    }
                    if (pickStart) QTimePickerDialog("Your day starts at", t(settings.dayStart) ?: kotlinx.datetime.LocalTime.of(8, 0), onDismiss = { pickStart = false }) { actions.onWorkingDay(it.toString().take(5), null); pickStart = false }
                    if (pickEnd) QTimePickerDialog("Your day ends at", t(settings.dayEnd) ?: kotlinx.datetime.LocalTime.of(21, 0), onDismiss = { pickEnd = false }) { actions.onWorkingDay(null, it.toString().take(5)); pickEnd = false }
                    Divider()
                    ToggleRow(
                        title = "Your day at a glance",
                        subtitle = "Quado's page opens on what's on, what's due and your longest free stretch, until you ask something.",
                        checked = settings.briefCard,
                        onChange = actions.onBriefCard,
                    )
                    Divider()
                    ToggleRow(
                        title = "Say when my day changes",
                        subtitle = "When an event lands on a task you gave a time, Quado offers to move the task to the next free time.",
                        checked = settings.replanWatch,
                        onChange = actions.onReplanWatch,
                    )
                    Divider()
                    var pickTomorrow by remember { mutableStateOf(false) }
                    ToggleRow(
                        title = "Plan tomorrow",
                        subtitle = if (settings.planTomorrowAt.isBlank()) "An evening nudge to sort what's left and pick tomorrow's top three."
                            else "A nudge at ${Dates.timeShort(settings.planTomorrowAt)} to sort what's left and pick tomorrow's top three.",
                        checked = settings.planTomorrowAt.isNotBlank(),
                        onChange = { on -> if (on) pickTomorrow = true else actions.onPlanTomorrowAt("") },
                    )
                    if (settings.planTomorrowAt.isNotBlank()) {
                        Text(
                            "Change the time", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(start = 16.dp, bottom = 12.dp).clip(RoundedCornerShape(8.dp)).clickable { pickTomorrow = true }.padding(4.dp),
                        )
                    }
                    if (pickTomorrow) QTimePickerDialog("Plan tomorrow at", t(settings.planTomorrowAt) ?: kotlinx.datetime.LocalTime.of(20, 30), onDismiss = { pickTomorrow = false }) {
                        actions.onPlanTomorrowAt(it.toString().take(5)); pickTomorrow = false
                    }
                }
            }
            // ---- Calendar files from email (7.1.0) ----
            Column {
                SectionLabel("Invitations")
                SectionCard(padding = 0) {
                    ToggleRow(
                        com.quadrant.core.ics.IcsMerge.SETTING,
                        com.quadrant.core.ics.IcsMerge.SETTING_LINE,
                        settings.icsNotice, actions.onIcsNotice,
                    )
                }
            }
            // ---- Connected calendars ----
            LinkedCalendarsCard(actions.calendarLinks, actions.phoneCalendars, actions.onPhoneCalendars, actions.onAddCalendarLink, actions.onRemoveCalendarLink)
            // ---- Calendars ----
            Column {
                SectionLabel("My calendars")
                SectionCard(padding = 0) {
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(Accent, CircleShape))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Personal", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text("Default · uses your accent colour", color = TextMuted, fontSize = 12.sp)
                        }
                    }
                    calendars.forEach { c ->
                        Divider()
                        val tint = TaskColor.fromKey(c.color).takeIf { it != TaskColor.NONE }?.color() ?: Accent
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { actions.onEditCalendar(c) }.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(10.dp).background(tint, CircleShape))
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(c.name, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                Text(if (c.visible) "Shown · tap to edit" else "Hidden · tap to edit", color = TextMuted, fontSize = 12.sp)
                            }
                            QSwitch(c.visible) { actions.onCalendarVisible(c, it) }
                            Spacer(Modifier.width(8.dp))
                            IconChip(QIcons.Trash, "Delete calendar") { actions.onDeleteCalendar(c) }
                        }
                    }
                    Divider()
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable(onClick = actions.onNewCalendar).padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(QIcons.Add, contentDescription = null, tint = Accent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("New calendar", color = Accent, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Give School, Work or anything else its own colour. Events pick it up automatically; you can still override a single event.", color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(horizontal = 4.dp))
            }
            // ---- Holiday calendars ----
            CollapsibleSection(
                label = "Holiday calendars",
                summary = settings.holidayRegions.size.let { n ->
                    if (n == 0) "None switched on" else "$n switched on"
                },
            ) {
                Text(
                    "Every one of these is worked out on your phone for whatever year you are looking at. The Hijri and Hebrew years included. Nothing is downloaded. Switch one on and it appears in every calendar view and in the widget.",
                    color = TextMuted, fontSize = 12.5.sp, lineHeight = 17.sp,
                    modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp),
                )
                // Thirty-odd calendars is a list nobody reads. They open by group instead, and
                // a group says how many of its own are on.
                Holidays.groups.forEach { group ->
                    val inGroup = Holidays.regions.filter { it.group == group }
                    if (inGroup.isEmpty()) return@forEach
                    val on = inGroup.count { it.key in settings.holidayRegions }
                    var open by rememberSaveable("cal-$group") { mutableStateOf(false) }
                    Divider()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { open = !open }
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(group, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(
                                if (on == 0) "${inGroup.size} calendars" else "$on of ${inGroup.size} on",
                                color = if (on == 0) TextMuted else Accent, fontSize = 12.sp,
                            )
                        }
                        val turn by animateFloatAsState(if (open) 180f else 0f, label = "calChevron")
                        Icon(
                            QIcons.ExpandMore, contentDescription = null, tint = TextMuted,
                            modifier = Modifier.size(20.dp).rotate(turn),
                        )
                    }
                    androidx.compose.animation.AnimatedVisibility(visible = open) {
                        Column {
                            inGroup.forEach { r ->
                                ToggleRow(
                                    title = r.label,
                                    subtitle = r.description,
                                    checked = r.key in settings.holidayRegions,
                                    onChange = { actions.onHolidayRegion(r.key, it) },
                                )
                            }
                        }
                    }
                }
            }
            }
            if (page == "quado") {
            // ---- Quado ----
            Column {
                SectionLabel(com.quadrant.core.assist.Quado.NAME)
                SectionCard(padding = 0) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Box(Modifier.size(8.dp).background(if (quadoReady) Accent else TextMuted, CircleShape))
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(if (quadoReady) "${com.quadrant.core.assist.Quado.NAME} is ready" else "${com.quadrant.core.assist.Quado.NAME} is getting ready", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                if (quadoReady) "Your assistant lives on this phone. Nothing you say to ${com.quadrant.core.assist.Quado.NAME} leaves it" + (if (settings.allowSpeechService) ", apart from speech you let the phone's speech service hear." else ".")
                                else "Setting up on this phone for the first time. This takes a moment.",
                                color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp,
                            )
                        }
                    }
                    Divider()
                    // Who they are and why they use the app: goes into every request so Quado plans in context.
                    var about by remember(settings.quadoProfile) { mutableStateOf(settings.quadoProfile) }
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text("About you", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Tell ${com.quadrant.core.assist.Quado.NAME} who you are and what you use it for, so tasks and events come out the way you'd make them.",
                            color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp,
                        )
                        Spacer(Modifier.height(10.dp))
                        QField(
                            value = about, onValueChange = { about = it.take(600) },
                            placeholder = "For example: second year physics student, barista on Thursdays, gym in the mornings.",
                            singleLine = false, minHeight = 64, fontSize = 14, modifier = Modifier.fillMaxWidth(),
                        )
                        if (about.trim() != settings.quadoProfile) {
                            Spacer(Modifier.height(8.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                QButton(text = "Save", onClick = { actions.onQuadoProfile(about.trim()) })
                            }
                        }
                    }
                    Divider()
                    // Tailoring (7.0.0, Plus): only with a yes, and only from what is on this phone.
                    val tailorGate = rememberGate()
                    ToggleRow(
                        title = "Let ${com.quadrant.core.assist.Quado.NAME} set the app up for you",
                        subtitle = "${com.quadrant.core.assist.Quado.NAME} looks at what you ask it, the words in your tasks, events and notes, and when you make things, then sets the views, reminders and your day to suit. It all stays on this phone, and every change has an Undo.",
                        checked = settings.tailorAllowed,
                        onChange = { v -> if (!v || tailorGate(com.quadrant.core.data.Feature.TAILOR)) actions.onTailorAllowed(v) },
                        premium = com.quadrant.core.data.Feature.TAILOR,
                    )
                    if (settings.tailorAllowed) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable { if (tailorGate(com.quadrant.core.data.Feature.TAILOR)) actions.onTailorNow() }.padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Set it up now", color = Accent, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                Text("Opens ${com.quadrant.core.assist.Quado.NAME} with what it would change.", color = TextMuted, fontSize = 12.sp)
                            }
                            Icon(QIcons.ChevronRight, contentDescription = null, tint = TextMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
            // 2026-11-28 settings pass: Quado itself first, the helpers folded with a count, the rare rest last.
            val helpersOn = com.quadrant.core.data.Helper.entries.count { h -> with(com.quadrant.core.data.Helper) { settings.helper(h) } }
            // Found for you (2026-11-29): Quado reads notifications, on the phone, with the person's yes.
            SectionCard(padding = 0) {
                ToggleRow(
                    title = "Read my notifications",
                    subtitle = if (settings.readNotifications && !actions.notificationAccess) "Waiting for notification access. Tap to allow it in the phone's settings."
                        else "Quado reads new notifications, like mail and messages, on this phone and offers the appointments and deadlines it finds in Found for you. Nothing is added without your yes, and nothing leaves the phone.",
                    checked = settings.readNotifications && actions.notificationAccess,
                    onChange = { on -> actions.onReadNotifications(on) },
                )
                if (settings.readNotifications && actions.notificationAccess) {
                    Divider()
                    Text("Open Found for you", color = Accent, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.fillMaxWidth().clickable { actions.onOpenFound() }.padding(horizontal = 16.dp, vertical = 14.dp))
                }
            }
            CollapsibleSection(label = "Helpers", summary = "$helpersOn of ${com.quadrant.core.data.Helper.entries.size} on: promises, stuck tasks, full days, deadlines, your rhythm, focus buddy") {
                    com.quadrant.core.data.Helper.entries.forEachIndexed { i, h ->
                        if (i > 0) Divider()
                        ToggleRow(title = h.title, subtitle = h.blurb, checked = with(com.quadrant.core.data.Helper) { settings.helper(h) }, onChange = { on -> actions.onHelper(h, on) }, premium = h.feature)
                    }
            }
            CollapsibleSection(label = "More options", summary = "Speech, history and the cache") {
                    // Looked at again whenever the person comes back, so a speech app installed meanwhile shows up.
                    val speech = platform.speechSupport()
                    ToggleRow(
                        title = "Use the phone's speech service",
                        subtitle = when {
                            !speech.onDevice && speech.ownEars -> "Quado listens in English with its own speech recognition, here on the phone, so nothing is sent anywhere and no other app is needed. Switch this on to let the speech recognition app your phone uses handle other languages. Depending on the app, it may send the sound away to be recognised."
                            speech.onDevice -> "This phone turns speech into words by itself, so Quado does that first. Switch this on to let a speech app on the phone step in when it can't, for example in another language. Depending on the app, it may send the sound away to be recognised."
                            speech.anyService -> "This phone can't turn speech into words by itself, but the speech recognition app it uses can. Switch this on to let it. It belongs to your phone, not to Quado, and depending on the app it may send the sound away to be recognised."
                            else -> "This phone has no speech recognition yet. Install a speech recognition app (one that works offline keeps your words on the phone), then switch this on."
                        },
                        checked = settings.allowSpeechService,
                        onChange = actions.onAllowSpeechService,
                    )
                    Divider()
                    val gate = rememberGate()
                    val plan = LocalPlan.current
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().then(if (locked(com.quadrant.core.data.Feature.QUADO_HISTORY)) Modifier.premiumRow() else Modifier).clickable { if (gate(com.quadrant.core.data.Feature.QUADO_HISTORY)) actions.onClearQuadoHistory() }.padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Clear history", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(
                                if (plan.has(com.quadrant.core.data.Feature.QUADO_HISTORY)) "${settings.quadoHistory.size} past ${if (settings.quadoHistory.size == 1) "request" else "requests"} kept on this phone."
                                else "History comes with Plus.",
                                color = TextMuted, fontSize = 12.sp,
                            )
                        }
                    }
                    Divider()
                    var cacheBytes by remember { mutableStateOf<Long?>(null) }
                    LaunchedEffect(Unit) { cacheBytes = platform.quadoCacheBytes() }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { actions.onClearQuadoCache { cacheBytes = 0L } }.padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Clear ${com.quadrant.core.assist.Quado.NAME}'s cache", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(
                                "Working files the assistant builds up over time. " + (cacheBytes?.let { if (it < 1_000_000) "Under 1 MB now." else "${it / 1_048_576} MB now." } ?: ""),
                                color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp,
                            )
                        }
                    }
            }
            }
            if (page == "alerts") {
            // ---- Behaviour ----
            Column {
                SectionLabel("Asking and alerting")
                SectionCard(padding = 0) {
                    ToggleRow(
                        title = "Confirm before deleting",
                        subtitle = "Ask when a task is swiped left. Turn this back on if you chose “don't ask again”.",
                        checked = settings.confirmDelete,
                        onChange = actions.onConfirmDeleteChange,
                    )
                    Divider()
                    ToggleRow(
                        title = "Reminders",
                        subtitle = if (notificationsGranted || !settings.notificationsEnabled) "Notify before tasks and events that have a reminder set."
                        else "Notifications are blocked for Quado. Allow them in Android settings.",
                        checked = settings.notificationsEnabled,
                        onChange = actions.onNotifications,
                    )
                    Divider()
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text("Default reminder", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(2.dp))
                        Text("Preselected when you create a task or event.", color = TextMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(10.dp))
                        ReminderChips(value = settings.defaultReminderMin, onChange = actions.onDefaultReminder)
                    }
                    Divider()
                    ToggleRow(
                        title = "Sounds",
                        subtitle = "Soft, low tones when you add something, finish it, delete it, or the timer runs out.",
                        checked = settings.soundEnabled,
                        onChange = actions.onSound,
                    )
                    Divider()
                    // Auto Brief (7.7.6): when, which days, the week ahead, and today's brief as it would come.
                    val brief = remember(settings) { actions.briefPreview() }
                    AutoBriefSettings(
                        settings = settings,
                        preview = brief,
                        onOn = actions.onMorningSummary,
                        onDays = actions.onAutoBriefDays,
                        onWeek = actions.onAutoBriefWeek,
                        onNow = actions.onBriefNow,
                        onMore = actions.onMoreBriefs,
                    )
                }
            }
            }
            if (page == "sync") {
                SyncPage(settings, lastSync, actions, onCopy = { text -> clipboard.setText(AnnotatedString(text)); actions.onCopied() })
            }
            if (page == "performance") {
            // ---- Analytics ----
            Column {
                SectionLabel("Performance")
                AnalyticsCard(stats, tasks, tasks + trashedTasks, eventCount, noteCount, onReset = { showReset = true }, onShowCompleted = onShowCompleted)
            }
            }
            if (page == "privacy") {
            // ---- Security ----
            Column {
                SectionLabel("Security")
                SectionCard(padding = 0) {
                    val gateLock = rememberGate()
                    ToggleRow(
                        title = "Biometric unlock",
                        subtitle = "Ask for fingerprint, face or the device PIN before showing anything. Also locks after the app has been in the background for a while.",
                        checked = settings.appLock,
                        onChange = { v -> if (!v || gateLock(com.quadrant.core.data.Feature.APP_LOCK)) actions.onAppLock(v) },
                        premium = com.quadrant.core.data.Feature.APP_LOCK,
                    )
                }
            }
            // ---- Bringing things in ----
            Column {
                SectionLabel("Bring things in")
                SectionCard(padding = 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable(onClick = actions.onBringIn).padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Import tasks and notes", color = TextPrimary, fontSize = 14.sp)
                            Text("From another app's export, a screenshot, or a photo of a list or a page", color = TextMuted, fontSize = 12.sp)
                        }
                        Text("Open  ›", color = TextSecondary, fontSize = 13.sp)
                    }
                    Divider()
                    var guides by remember { mutableStateOf(false) }
                    if (guides) MoveGuidesDialog(onDismiss = { guides = false }, onImport = { actions.onBringIn() })
                    NavRow("How to move from another app", "Todoist, TickTick, Notion, Evernote, Google, Outlook and more") { guides = true }
                }
            }
            // ---- Backup & Restore ----
            Column {
                SectionLabel("Backup and restore")
                SectionCard(padding = 0) {
                    Text(
                        "A safety copy is written on this phone before every restore, so a bad file can always be undone.",
                        color = TextMuted, fontSize = 12.5.sp, lineHeight = 17.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                    Divider()
                    val gateBackup = rememberGate()
                    ToggleRow(
                        title = "Encrypt backup",
                        subtitle = "Protect the file with a password. You will need it to restore.",
                        checked = settings.backupEncrypt,
                        onChange = { v -> if (!v || gateBackup(com.quadrant.core.data.Feature.ENCRYPTED_BACKUP)) actions.onBackupEncrypt(v) },
                        premium = com.quadrant.core.data.Feature.ENCRYPTED_BACKUP,
                    )
                    Divider()
                    ToggleRow(
                        title = "Include app settings",
                        subtitle = "Also back up theme, bottom bar, reminders and the other preferences.",
                        checked = settings.backupIncludeSettings,
                        onChange = actions.onBackupIncludeSettings,
                    )
                    Divider()
                    // One button that asks which way (7.3.0).
                    var backupWay by remember { mutableStateOf(false) }
                    Column(modifier = Modifier.padding(16.dp)) {
                        QButton("Back up or restore", onClick = { backupWay = true }, modifier = Modifier.fillMaxWidth())
                    }
                    if (backupWay) ChoiceDialog(
                        title = "Back up or restore",
                        options = listOfNotNull(
                            TransferExtra(QIcons.Download, "Create a backup", "Everything in Quado saved to one file you keep" + if (settings.backupEncrypt) ", locked with a password" else "", actions.onExportBackup),
                            TransferExtra(QIcons.Upload, "Restore from a file", "Bring a backup back. What's here now is kept as a safety copy first", actions.onImportBackup),
                            safetyBackupAt?.let { at -> TransferExtra(QIcons.Restore, "Restore the safety copy", "Put back what was here before the last restore, from ${Dates.relative(at)}", actions.onRestoreSafety) },
                        ),
                        onDismiss = { backupWay = false },
                    )
                }
            }
            // ---- Starting over ----
            Column {
                SectionLabel("Starting over")
                SectionCard(padding = 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { showWipe = true }.padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Delete everything", color = Danger, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(
                                "Clears all tasks, events and notes, with their attachments. Settings and calendars stay.",
                                color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp,
                            )
                        }
                    }
                }
            }
            }
            if (page == "help") {
            // ---- Guide ----
            CollapsibleSection(label = "How to use", summary = "The guide, and the tour again") {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable(onClick = actions.onReplayTutorial).padding(horizontal = 16.dp).padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Show the tour again", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("Replays the short walkthrough from first launch.", color = TextMuted, fontSize = 12.sp)
                    }
                    Text("›", color = TextSecondary, fontSize = 16.sp)
                }
                Column {
                    com.quadrant.core.data.Guide.forPhone().forEachIndexed { i, (title, body) ->
                        if (i > 0) Divider()
                        GuideItem(title, body)
                    }
                }
            }
            // ---- About ----
            CollapsibleSection(label = "About", summary = "Version $version · private by design") {
                Column {
                    DesktopPromo(onOpen = { actions.onOpenLink(com.quadrant.core.licence.Links.DOWNLOADS, "The desktop version is on its way. It will be on the Quado page.") })
                    Divider()
                    InfoRow("Version", version)
                    Divider()
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { showChangelog = true }.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("What's new", color = TextPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text("Read  ›", color = TextSecondary, fontSize = 13.sp)
                    }
                    Divider()
                    InfoRow("Privacy", "No sign up, no ads, no tracking. Your things stay on your devices")
                    Divider()
                    InfoRow("Data we receive", "None of your things. With a plan or linked devices, a scrambled account code and what was paid for")
                    Divider()
                    InfoRow("Built with", "Kotlin · Jetpack Compose · Glance")
                    Divider()
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { showLicense = true }.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Terms", color = TextPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text("Read  ›", color = TextSecondary, fontSize = 13.sp)
                    }
                    Divider()
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { showLicences = true }.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Third party licences", color = TextPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text("Read  ›", color = TextSecondary, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "Quado is made by one person. Simple on purpose, private on principle.",
                    color = TextMuted, fontSize = 12.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                )
            }
            }

        }
    }
    }

    if (editName) {
        var draft by remember { mutableStateOf(settings.userName) }
        var lastDraft by remember { mutableStateOf(settings.userLastName) }
        fun save() { if (draft.isNotBlank()) { actions.onName(draft); actions.onLastName(lastDraft); editName = false } }
        AlertDialog(
            onDismissRequest = { editName = false },
            containerColor = Surface1,
        tonalElevation = 0.dp,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Your name", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column {
                    QField(value = draft, onValueChange = { draft = it.take(40) }, placeholder = "First name", fontSize = 16, minHeight = 50, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    QField(value = lastDraft, onValueChange = { lastDraft = it.take(40) }, placeholder = "Last name (optional)", fontSize = 16, minHeight = 50, modifier = Modifier.fillMaxWidth(), onSubmit = { save() })
                }
            },
            confirmButton = { TextButton(onClick = { save() }, enabled = draft.isNotBlank()) { Text("Save", color = if (draft.isNotBlank()) Accent else TextMuted, fontWeight = FontWeight.SemiBold) } },
            dismissButton = { TextButton(onClick = { editName = false }) { Text("Cancel", color = TextSecondary) } },
        )
    }

    if (showLicences) LicencesDialog(onClose = { showLicences = false })
    if (showChangelog) ChangelogDialog(onClose = { showChangelog = false })

    if (showLicense) {
        AlertDialog(
            onDismissRequest = { showLicense = false },
            containerColor = Surface1,
        tonalElevation = 0.dp,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Terms and privacy", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    TERMS,
                    color = TextSecondary, fontSize = 12.5.sp, lineHeight = 18.sp,
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = { TextButton(onClick = { showLicense = false }) { Text("Close", color = Accent) } },
        )
    }

    if (showReset) {
        AlertDialog(
            onDismissRequest = { showReset = false },
            containerColor = Surface1,
        tonalElevation = 0.dp,
            shape = RoundedCornerShape(22.dp),
            title = { Text("Reset analytics?", style = MaterialTheme.typography.titleLarge) },
            text = { Text("Your lifetime counters and streak go back to zero. Tasks, events and notes are untouched.", color = TextSecondary, fontSize = 14.sp) },
            confirmButton = { TextButton(onClick = { actions.onResetStats(); showReset = false }) { Text("Reset", color = Danger, fontWeight = FontWeight.SemiBold) } },
            dismissButton = { TextButton(onClick = { showReset = false }) { Text("Cancel", color = TextSecondary) } },
        )
    }
    if (showWipe) {
        AlertDialog(
            onDismissRequest = { showWipe = false },
            containerColor = Surface1, tonalElevation = 0.dp, shape = RoundedCornerShape(22.dp),
            title = { Text("Delete everything?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    "Every task, event and note goes, along with anything attached to them. " +
                        "Your settings, calendars and plan stay as they are. This cannot be undone, so export a backup first if you might want it back.",
                    color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp,
                )
            },
            confirmButton = { TextButton(onClick = { showWipe = false; actions.onDeleteAllContent() }) { Text("Delete everything", color = Danger, fontWeight = FontWeight.SemiBold) } },
            dismissButton = { TextButton(onClick = { showWipe = false }) { Text("Keep", color = TextSecondary) } },
        )
    }
}

/**
 * Arranging the bottom bar: which tabs are in it, and in what order. The preview above the
 * list is the bar itself, drawn the same way, so the effect of a move is visible before the
 * bar underneath your thumb changes. Two is the floor — a bar of one is a button.
 */
@Composable
fun NavBarEditor(order: List<NavTab>, onChange: (List<NavTab>) -> Unit) {
    val sfx = com.quadrant.ui.LocalSfx.current
    val all = NavTab.entries
    val icons: Map<NavTab, androidx.compose.ui.graphics.vector.ImageVector> = mapOf(
        NavTab.MATRIX to QIcons.Matrix,
        NavTab.QUADO to QIcons.Quado,
        NavTab.NOTES to QIcons.Note,
        NavTab.CALENDAR to QIcons.Calendar,
    )

    Text("What's in it", color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
    Spacer(Modifier.height(8.dp))

    // The preview: the bar as it will be.
    val preview: List<NavTab> = order
    // The tabs slide to their new places when one moves (7.5.2), as the real bar does.
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Surface2)
            .border(1.dp, BorderColor, RoundedCornerShape(16.dp))
            .padding(vertical = 8.dp),
    ) {
        val slot = maxWidth / preview.size.coerceAtLeast(1)
        Box(Modifier.fillMaxWidth()) {
            preview.forEachIndexed { i, tab ->
                androidx.compose.runtime.key(tab) {
                    val x by androidx.compose.animation.core.animateDpAsState(slot * i, androidx.compose.animation.core.spring(dampingRatio = 0.82f, stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow), label = "editorSlot")
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.offset(x = x).width(slot)) {
                        if (tab == NavTab.QUADO) QuadoMark(spread = 0f, size = 18.dp)
                        else Icon(icons.getValue(tab), contentDescription = null, tint = navHue(tab), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.height(3.dp))
                        Text(tab.label, color = TextMuted, fontSize = 9.sp, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(36.dp).width(1.dp))
        }
    }
    Spacer(Modifier.height(12.dp))

    all.forEach { tab ->
        val index = order.indexOf(tab)
        val shown = index >= 0
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        ) {
            if (tab == NavTab.QUADO) QuadoMark(spread = 0f, size = 18.dp, alpha = if (shown) 1f else 0.5f)
            else Icon(icons.getValue(tab), contentDescription = null, tint = if (shown) navHue(tab) else TextMuted, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(12.dp))
            Text(
                tab.label,
                color = if (shown) TextPrimary else TextMuted,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f),
            )
            if (shown) {
                // Moving one along is two taps at most, and the arrows stop at the ends.
                IconChip(QIcons.ChevronLeft, "Move ${tab.label} earlier") {
                    if (index > 0) {
                        sfx(com.quadrant.ui.Sound.TAP)
                        onChange(order.toMutableList().apply { add(index - 1, removeAt(index)) })
                    }
                }
                Spacer(Modifier.width(6.dp))
                IconChip(QIcons.ChevronRight, "Move ${tab.label} later") {
                    if (index < order.lastIndex) {
                        sfx(com.quadrant.ui.Sound.TAP)
                        onChange(order.toMutableList().apply { add(index + 1, removeAt(index)) })
                    }
                }
                Spacer(Modifier.width(10.dp))
            }
            // Two tabs at least: the last two can't be switched off (the switch just stays on).
            QSwitch(shown) { on ->
                if (!on && order.size <= 2) return@QSwitch
                sfx(com.quadrant.ui.Sound.TAP)
                onChange(if (on) order + tab else order - tab)
            }
        }
    }
    Text(
        "Settings is always reachable: one swipe past either end of the bar.",
        color = TextMuted, fontSize = 11.5.sp, lineHeight = 16.sp,
        modifier = Modifier.padding(top = 4.dp),
    )
}

/** One field of the Wi-Fi setup. */
sealed interface LanField {
    data class Code(val value: String) : LanField
    /** Join another device's account: its User ID and sync passcode replace this one's. */
    data class Join(val userId: String, val passcode: String, val pin: String = "") : LanField
    /** Sets the sync password ("" removes it); the plan moves to the account it makes. */
    data class SetPin(val pin: String) : LanField
    /** A fresh passcode; every other device must join again. */
    data object NewPasscode : LanField
}

/** A row that opens something: a title, its state beneath, and a chevron. */
@Composable
private fun NavRow(title: String, subtitle: String?, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            if (subtitle != null) { Spacer(Modifier.height(2.dp)); Text(subtitle, color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp) }
        }
        Spacer(Modifier.width(12.dp))
        Icon(QIcons.ChevronRight, contentDescription = null, tint = TextMuted, modifier = Modifier.size(16.dp))
    }
}

/**
 * Settings, Sync (2026-11-28, redone: the user found it cluttered). Research led order: the one
 * switch and its state, your devices, the sync PIN, then everything rarely used under More options
 * (core.sync.SyncWords holds the words, shared with the computer). Linking switches sync on by itself.
 */
@Composable
private fun SyncPage(settings: Settings, lastSync: Triple<Boolean, String, Long>?, actions: SettingsActions, onCopy: (String) -> Unit) {
    val platformActions = LocalPlatform.current
    val id = com.quadrant.core.sync.Identity
    val W = com.quadrant.core.sync.SyncWords
    val onField = actions.onLanField
    val gate = rememberGate()
    val feature = com.quadrant.core.sync.Cloud.feature(settings)
    var linking by remember { mutableStateOf(false) }
    var pinning by remember { mutableStateOf(false) }
    var joining by remember { mutableStateOf(false) }
    var renew by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var show by remember { mutableStateOf(false) }

    // ---- the switch, and how the last round went ----
    SectionCard(padding = 0) {
        ToggleRow(
            title = "Sync",
            subtitle = W.status(settings, lastSync, "phone") { Dates.relative(it) },
            checked = settings.syncEnabled,
            onChange = { v -> if (!v || gate(feature)) actions.onSyncField(SyncField.Enabled(v)) },
        )
        if (settings.syncEnabled) {
            Divider()
            Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                QButton("Sync now", onClick = actions.onSyncNow, primary = false, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    // ---- your devices ----
    Column {
        SectionLabel("Your devices")
        SectionCard(padding = 0) {
            NavRow(W.DEVICES_TITLE, W.DEVICES_LINE) { platformActions.linkedDevices() }
            Divider()
            Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                QButton(W.LINK, onClick = { linking = true }, modifier = Modifier.fillMaxWidth())
            }
        }
    }

    // ---- security ----
    Column {
        SectionLabel("Security")
        SectionCard(padding = 0) {
            NavRow(W.PIN_TITLE, W.pinLine(settings)) { pinning = true }
        }
    }

    // ---- the rest, folded away ----
    CollapsibleSection(label = W.MORE, summary = W.MORE_LINE) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
            Text("User ID", color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(id.pretty(settings.userId).ifBlank { "Making one…" }, fontFamily = FontFamily.Monospace, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
                IconChip(QIcons.Copy, "Copy User ID") { onCopy(id.pretty(settings.userId)) }
            }
            Spacer(Modifier.height(10.dp))
            Text("Sync passcode", color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (settings.lanCode.isBlank()) "None yet" else if (show) id.pretty(settings.lanCode) else "•••• •••• ••••",
                    fontFamily = FontFamily.Monospace, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, letterSpacing = 1.sp, modifier = Modifier.weight(1f),
                )
                IconChip(QIcons.Eye, if (show) "Hide passcode" else "Show passcode", filled = show) { show = !show }
                Spacer(Modifier.width(6.dp))
                IconChip(QIcons.Copy, "Copy passcode") { onCopy(id.pretty(settings.lanCode)) }
            }
            Spacer(Modifier.height(6.dp))
            Text(W.CODES_ABOUT, color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Divider()
        NavRow(W.TYPE_CODES, W.TYPE_CODES_LINE) { joining = true }
        Divider()
        NavRow(if (settings.lanCode.isBlank()) "Make a passcode" else "Make a new passcode", W.NEW_PASSCODE_LINE) {
            if (settings.lanCode.isBlank()) onField(LanField.NewPasscode) else renew = true
        }
        Divider()
        ToggleRow(
            title = "Only on WiFi",
            subtitle = "Leaves mobile data alone.",
            checked = settings.syncWifiOnly,
            onChange = { actions.onSyncField(SyncField.WifiOnly(it)) },
        )
        Divider()
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("Where your devices meet", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            SegmentedBar(
                listOf(Seg("Through Quado", locked = locked(com.quadrant.core.data.Feature.SYNC_CLOUD)), Seg("Your own server", locked = locked(com.quadrant.core.data.Feature.SYNC_REMOTE))),
                if (settings.syncCloud) 0 else 1,
                { i ->
                    val cloud = i == 0
                    if (gate(if (cloud) com.quadrant.core.data.Feature.SYNC_CLOUD else com.quadrant.core.data.Feature.SYNC_REMOTE)) actions.onSyncField(SyncField.Cloud(cloud))
                },
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (settings.syncCloud) "Sealed on your devices with your codes before it leaves, so the copy we keep is one we can't read."
                else "Every device points at the same folder on your own WebDAV storage, such as Nextcloud.",
                color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp,
            )
            if (!settings.syncCloud) {
                Spacer(Modifier.height(10.dp))
                var url by remember(settings.syncUrl) { mutableStateOf(settings.syncUrl) }
                QField(value = url, onValueChange = { url = it; actions.onSyncField(SyncField.Url(it)) }, placeholder = "https://cloud.example.com/remote.php/dav/files/me", fontSize = 14, minHeight = 46, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                var user by remember(settings.syncUser) { mutableStateOf(settings.syncUser) }
                QField(value = user, onValueChange = { user = it; actions.onSyncField(SyncField.User(it)) }, placeholder = "Username", fontSize = 14, minHeight = 46, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                var secret by remember(settings.syncPassword) { mutableStateOf(settings.syncPassword) }
                QField(value = secret, onValueChange = { secret = it; actions.onSyncField(SyncField.Password(it)) }, placeholder = "App password", fontSize = 14, minHeight = 46, keyboardType = androidx.compose.ui.text.input.KeyboardType.Password, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                var folder by remember(settings.syncFolder) { mutableStateOf(settings.syncFolder) }
                QField(value = folder, onValueChange = { folder = it; actions.onSyncField(SyncField.Folder(it)) }, placeholder = "Folder (quadrant)", fontSize = 14, minHeight = 46, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                QButton("Test connection", onClick = actions.onSyncTest, primary = false, modifier = Modifier.fillMaxWidth())
            }
        }
        if (!settings.syncEnabled && settings.syncCloud && com.quadrant.core.sync.Cloud.blocked(settings) == null) {
            Divider()
            NavRow("Remove the copy on the server", "Every device keeps what it has.") { actions.onSyncForget() }
        }
        if (settings.userId.isNotBlank() && settings.lanCode.isNotBlank()) {
            Divider()
            NavRow(W.DELETE, W.DELETE_LINE) { deleting = true }
        }
    }

    // ---- dialogs ----
    if (linking) AlertDialog(
        onDismissRequest = { linking = false },
        title = { Text(W.LINK_TITLE) },
        text = {
            Column {
                @Composable fun Choice(title: String, line: String, go: () -> Unit) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { linking = false; go() }.padding(vertical = 10.dp, horizontal = 4.dp)) {
                        Text(title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(line, color = TextMuted, fontSize = 12.5.sp, lineHeight = 17.sp)
                    }
                }
                if (platformActions.canScan()) Choice(W.SCAN, W.SCAN_LINE) { platformActions.scanLinkCode() }
                Choice(W.SHOW, W.SHOW_LINE) { platformActions.showLinkCode() }
                Choice(W.JOIN, W.JOIN_LINE) { platformActions.joinByLinkCode() }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { linking = false }) { Text("Cancel") } },
    )
    if (pinning) {
        var letters by remember { mutableStateOf(settings.lanPin.isNotBlank() && W.pinKind(settings.lanPin) == "letters") }
        var a by remember { mutableStateOf("") }
        var b by remember { mutableStateOf("") }
        val ok = W.pinOk(a, letters) && a == b
        val kb = if (letters) androidx.compose.ui.text.input.KeyboardType.Password else androidx.compose.ui.text.input.KeyboardType.NumberPassword
        AlertDialog(
            onDismissRequest = { pinning = false },
            title = { Text(if (settings.lanPin.isBlank()) "Set a sync PIN" else "Change the sync PIN") },
            text = {
                Column {
                    Text(W.pinRule(letters) + " " + W.PIN_ABOUT, lineHeight = 19.sp)
                    Spacer(Modifier.height(12.dp))
                    QField(value = a, onValueChange = { a = if (letters) it else it.filter(Char::isDigit) }, placeholder = W.PIN_TITLE, keyboardType = kb, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    QField(value = b, onValueChange = { b = if (letters) it else it.filter(Char::isDigit) }, placeholder = "The same again", keyboardType = kb, modifier = Modifier.fillMaxWidth())
                    if (b.isNotEmpty() && a != b) { Spacer(Modifier.height(6.dp)); Text("They don't match yet.", color = Danger, fontSize = 12.sp) }
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = { letters = !letters; a = ""; b = "" }) { Text(if (letters) W.PIN_DIGITS else W.PIN_LETTERS) }
                    if (settings.lanPin.isNotBlank()) TextButton(onClick = { pinning = false; onField(LanField.SetPin("")) }) { Text(W.PIN_REMOVE) }
                }
            },
            confirmButton = { TextButton(onClick = { if (ok) { pinning = false; onField(LanField.SetPin(a.trim())) } }, enabled = ok) { Text("Save") } },
            dismissButton = { TextButton(onClick = { pinning = false }) { Text("Cancel") } },
        )
    }
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(W.DELETE_ASK) },
        text = { Text(W.DELETE_BODY) },
        confirmButton = { TextButton(onClick = { deleting = false; platformActions.deleteAccount() }) { Text(W.DELETE_YES, color = Danger) } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Keep it") } },
    )
    if (renew) AlertDialog(
        onDismissRequest = { renew = false },
        title = { Text("Make a new passcode?") },
        text = { Text("Your other devices stop syncing with this one until they link again.") },
        confirmButton = { TextButton(onClick = { renew = false; show = true; onField(LanField.NewPasscode) }) { Text("Make a new one") } },
        dismissButton = { TextButton(onClick = { renew = false }) { Text("Keep this one") } },
    )
    if (joining) {
        var user by remember { mutableStateOf("") }
        var pass by remember { mutableStateOf("") }
        var pin by remember { mutableStateOf("") }
        val ok = id.valid(user) && id.valid(pass)
        AlertDialog(
            onDismissRequest = { joining = false },
            title = { Text(W.TYPE_CODES) },
            text = {
                Column {
                    Text("On the other device, open Settings, Sync, More options and type what it shows. This phone then joins its account and syncs.", lineHeight = 19.sp)
                    Spacer(Modifier.height(12.dp))
                    QField(value = user, onValueChange = { user = it.uppercase() }, placeholder = "User ID, like 7KXM 2QPA 9RTE", modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    QField(value = pass, onValueChange = { pass = it.uppercase() }, placeholder = "Sync passcode", modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    QField(value = pin, onValueChange = { pin = it }, placeholder = "Sync PIN, if the account has one", keyboardType = androidx.compose.ui.text.input.KeyboardType.Password, modifier = Modifier.fillMaxWidth())
                    if ((user.isNotBlank() && !id.valid(user)) || (pass.isNotBlank() && !id.valid(pass))) {
                        Spacer(Modifier.height(6.dp))
                        Text("Each is twelve letters and numbers. Spaces don't matter.", color = Danger, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { if (ok) { joining = false; onField(LanField.Join(user, pass, pin.trim())) } }, enabled = ok) { Text("Join") } },
            dismissButton = { TextButton(onClick = { joining = false }) { Text("Cancel") } },
        )
    }
}

/** One field of the sync setup, so the screen hands back a change rather than ten callbacks. */
sealed interface SyncField {
    data class Enabled(val value: Boolean) : SyncField
    /** True: through Quado. False: the person's own WebDAV server. */
    data class Cloud(val value: Boolean) : SyncField
    data class Url(val value: String) : SyncField
    data class User(val value: String) : SyncField
    data class Password(val value: String) : SyncField
    data class Folder(val value: String) : SyncField
    data class Timeout(val value: Int) : SyncField
    data class OnStart(val value: Boolean) : SyncField
    data class OnChange(val value: Boolean) : SyncField
    data class WifiOnly(val value: Boolean) : SyncField
    data class Every(val value: Int) : SyncField
}

/** The six groups of Settings, and the icon each one goes by. */
/** One category of Settings: what it is called, what it holds, and words people search for. */
/** The phone's face on the shared categories: the same words, with an icon each. */
private class SettingsPage(val key: String, val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val section: String)

private val SETTINGS_ICONS = mapOf(
    "account" to QIcons.Person, "appearance" to QIcons.Palette, "notes" to QIcons.Note, "calendar" to QIcons.Calendar,
    "quado" to QIcons.Quado, "alerts" to QIcons.Bell, "sync" to QIcons.SwapVert, "performance" to QIcons.Check,
    "privacy" to QIcons.Backup, "help" to QIcons.Help,
)

private fun pageOf(c: com.quadrant.core.data.SettingsCategories.Category) =
    SettingsPage(c.key, c.title, SETTINGS_ICONS[c.key] ?: QIcons.Help, c.group)

private val SETTINGS_PAGES = com.quadrant.core.data.SettingsCategories.all.map(::pageOf)

/**
 * The front of Settings: every category with a line about what is inside it now, and a
 * search box for when you know the word but not the place.
 */
@Composable
private fun SettingsHome(
    settings: Settings,
    lastSync: Triple<Boolean, String, Long>?,
    quota: com.quadrant.core.data.Quota.State,
    query: String,
    onQuery: (String) -> Unit,
    onOpen: (String) -> Unit,
) {
    val plan = com.quadrant.core.licence.Keys.planOf(settings.licenceKey)
    fun summary(key: String): String = when (key) {
        "account" -> listOfNotNull(
            settings.userName.takeIf { it.isNotBlank() },
            plan.label,
            quota.summary(nowMillis()).takeIf { !quota.unlimited },
        ).joinToString(" · ")
        "appearance" -> "${ThemeMode.fromKey(settings.themeMode).label} · ${com.quadrant.core.data.AppFont.fromKey(settings.font).label} · bottom bar and size"
        "notes" -> if (settings.notesAutosave) "Saves as you type · typeface, pictures, trash" else "Save button · typeface, pictures, trash"
        "calendar" -> settings.holidayRegions.size.let { if (it == 0) "Your calendars · no holiday calendars" else "Your calendars · $it holiday calendar${if (it == 1) "" else "s"}" }
        "quado" -> if (settings.quadoProfile.isNotBlank()) "Knows a little about you · history" else "What it knows about you · history"
        "alerts" -> listOf(
            if (settings.notificationsEnabled) "Reminders on" else "Reminders off",
            if (settings.soundEnabled) "sounds on" else "sounds off",
        ).joinToString(" · ")
        "sync" -> com.quadrant.core.sync.SyncWords.summary(settings, lastSync) { Dates.relative(it) }
        "performance" -> "Completion rate, streak and what you finished"
        "privacy" -> listOf(if (settings.appLock) "Locked" else "No lock", "backups", "start over").joinToString(" · ")
        else -> "The guide, the tour, terms and version"
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        QField(
            value = query,
            onValueChange = onQuery,
            placeholder = "Search settings",
            fontSize = 15, minHeight = 48,
            modifier = Modifier.fillMaxWidth(),
        )
        val q = query.trim().lowercase()
        val shown = com.quadrant.core.data.SettingsCategories.search(q).map(::pageOf)
        if (shown.isEmpty()) {
            Text("Nothing called “$query”. Try a word like theme, sync or backup.", color = TextMuted, fontSize = 13.sp)
        }
        shown.groupBy { it.section }.forEach { (section, list) ->
            Column {
                SectionLabel(section)
                SectionCard(padding = 0) {
                    list.forEachIndexed { i, p ->
                        if (i > 0) Divider()
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpen(p.key) }
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                        ) {
                            Box(
                                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(Accent.copy(alpha = 0.13f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (p.key == "quado") QuadoMark(spread = 0f, size = 18.dp)
                                else Icon(p.icon, contentDescription = null, tint = Accent, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(13.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                Text(summary(p.key), color = TextMuted, fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                            Icon(QIcons.ChevronRight, contentDescription = null, tint = TextMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

/** Finished today / 7 days / 30 days, and a bar for each of the last fourteen days. */
@Composable
private fun FinishedFigures(tasks: List<Task>, onShowCompleted: () -> Unit) {
    val today = kotlinx.datetime.LocalDate.now()
    val c = com.quadrant.core.data.Completed
    val days = remember(tasks, today) { c.perDay(tasks, 14, today) }
    val peak = (days.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Finished", color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Text(
            "See them", color = Accent, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onShowCompleted).padding(horizontal = 6.dp, vertical = 4.dp),
        )
    }
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatTile("Today", "${c.count(tasks, com.quadrant.core.data.Completed.Period.TODAY, today)}", Modifier.weight(1f))
        StatTile("7 days", "${c.count(tasks, com.quadrant.core.data.Completed.Period.WEEK, today)}", Modifier.weight(1f))
        StatTile("30 days", "${c.count(tasks, com.quadrant.core.data.Completed.Period.MONTH, today)}", Modifier.weight(1f))
    }
    Spacer(Modifier.height(14.dp))
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.fillMaxWidth().height(86.dp),
    ) {
        days.forEach { (day, n) ->
            val frac by animateFloatAsState(n.toFloat() / peak, tween(600), label = "day$day")
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                if (n > 0) Text("$n", color = TextMuted, fontSize = 9.sp)
                Box(
                    Modifier.fillMaxWidth().height((4 + 52 * frac).dp).clip(RoundedCornerShape(4.dp))
                        .background(if (n == 0) Surface3 else if (day == today) Accent else Accent.copy(alpha = 0.55f)),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    day.dayOfWeek.letter(),
                    color = if (day == today) TextPrimary else TextMuted, fontSize = 10.sp,
                )
            }
        }
    }
    val best = c.streak(tasks, today)
    if (best > 1) {
        Spacer(Modifier.height(6.dp))
        Text("$best days in a row with something finished", color = TextMuted, fontSize = 12.sp)
    }
}

@Composable
private fun AnalyticsCard(stats: Stats, tasks: List<Task>, record: List<Task>, eventCount: Int, noteCount: Int, onReset: () -> Unit, onShowCompleted: () -> Unit = {}) {
    val open = tasks.count { !it.done }
    val rate = if (stats.tasksCreated == 0) 0 else (stats.tasksCompleted * 100 / stats.tasksCreated).coerceIn(0, 100)
    val streak = remember(stats.activeDays) { currentStreak(stats.activeDays) }
    var qPeriod by remember { mutableStateOf(com.quadrant.core.data.Completed.Period.ALL) }
    // All time reads the lifetime tally (it outlives the trash); shorter spans count the tasks.
    val byQ = remember(stats, record, qPeriod) {
        if (qPeriod == com.quadrant.core.data.Completed.Period.ALL) stats.completedByQuadrant
        else com.quadrant.core.data.Completed.byQuadrant(record, qPeriod)
    }
    val maxQ = (byQ.values.maxOrNull() ?: 0).coerceAtLeast(1)

    SectionCard {
        // Hero: completion rate ring + headline numbers
        Row(verticalAlignment = Alignment.CenterVertically) {
            RateRing(rate)
            Spacer(Modifier.width(18.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("$rate%", style = MaterialTheme.typography.displaySmall)
                Text("of tasks completed", color = TextSecondary, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    "${stats.tasksCompleted} done · ${stats.tasksCreated} created",
                    color = TextMuted, fontSize = 12.sp,
                )
            }
        }

        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("Open now", "$open", Modifier.weight(1f))
            StatTile("Streak", "$streak${if (streak == 1) " day" else " days"}", Modifier.weight(1f))
            StatTile("Active days", "${stats.activeDays.size}", Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("Events", "$eventCount", Modifier.weight(1f))
            StatTile("Notes", "$noteCount", Modifier.weight(1f))
            StatTile("Focus", "${stats.focusSessions}${if (stats.focusSessions == 1) " session" else " sessions"}", Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("Focused time", Dates.durationLabel(stats.focusMinutes).ifBlank { "0m" }, Modifier.weight(1f))
            StatTile("Scheduled", "${tasks.count { !it.done && it.dueDate.isNotBlank() }}", Modifier.weight(1f))
            StatTile("On calendar", "${tasks.count { !it.done && it.linkedEventId.isNotBlank() }}", Modifier.weight(1f))
        }

        Spacer(Modifier.height(18.dp))
        FinishedFigures(record, onShowCompleted)

        Spacer(Modifier.height(18.dp))
        Text("Completed by quadrant", color = TextSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        val periods = com.quadrant.core.data.Completed.Period.entries
        SegmentedBar(periods.map { Seg(it.label) }, periods.indexOf(qPeriod), { qPeriod = periods[it] })
        Spacer(Modifier.height(8.dp))
        Quadrant.entries.forEach { q ->
            val n = byQ[q.id] ?: 0
            val target = n.toFloat() / maxQ
            val frac by animateFloatAsState(target, tween(600), label = "bar${q.id}")
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                Box(Modifier.size(8.dp).background(q.color(), CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(q.title, color = TextPrimary, fontSize = 13.sp, modifier = Modifier.width(84.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Surface3),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(frac.coerceIn(0f, 1f))
                            .background(Brush.horizontalGradient(listOf(q.color().copy(alpha = 0.7f), q.color())), RoundedCornerShape(4.dp)),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text("$n", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(26.dp))
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            "Reset analytics",
            color = TextMuted, fontSize = 12.sp,
            modifier = Modifier
                .align(Alignment.End)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onReset)
                .padding(horizontal = 6.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun RateRing(rate: Int) {
    val sweep by animateFloatAsState(rate / 100f, tween(700), label = "ring")
    Box(modifier = Modifier.size(76.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(
            progress = { 1f },
            modifier = Modifier.fillMaxSize(),
            color = Surface3,
            strokeWidth = 7.dp,
            trackColor = Color.Transparent,
        )
        CircularProgressIndicator(
            progress = { sweep },
            modifier = Modifier.fillMaxSize(),
            color = Accent,
            strokeWidth = 7.dp,
            trackColor = Color.Transparent,
            strokeCap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        Box(Modifier.size(52.dp).background(Brush.radialGradient(listOf(Accent.copy(alpha = 0.12f), Color.Transparent)), CircleShape))
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(Surface2, RoundedCornerShape(14.dp))
            .border(1.dp, BorderColor, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(value, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(label, color = TextMuted, fontSize = 11.sp, maxLines = 1)
    }
}

@Composable
private fun GuideItem(title: String, body: String) {
    var open by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(if (open) 180f else 0f, label = "chevron")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { open = !open }
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .animateContentSize(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Icon(QIcons.ExpandMore, contentDescription = null, tint = TextMuted, modifier = Modifier.size(20.dp).rotate(rotation))
        }
        AnimatedVisibility(visible = open) {
            Text(body, color = TextSecondary, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 8.dp, end = 12.dp))
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = TextPrimary, fontSize = 14.sp, modifier = Modifier.width(90.dp))
        Text(value, color = TextSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
internal fun Divider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(BorderColor))
}

/** Gemini Nano availability with a download button, for Settings. */

/** Consecutive active days ending today (or yesterday, so an early-morning open doesn't show 0). */
/** Kept as a name the screens already use; the counting itself is shared. */
fun currentStreak(activeDays: List<String>): Int = com.quadrant.core.data.currentStreak(activeDays)

/** The terms live in shared so both apps promise exactly the same thing. */
private val TERMS = com.quadrant.core.data.Terms.TEXT

/**
 * The faces, each drawn in itself. `sameAsApp` adds the option of not choosing: notes that
 * simply follow the app, which is what most people want until they don't.
 */
@Composable
private fun FontRow(
    selected: com.quadrant.core.data.AppFont?,
    sameAsApp: Boolean = false,
    onSelect: (com.quadrant.core.data.AppFont?) -> Unit,
) {
    val plan = LocalPlan.current
    val gate = rememberGate()
    // Faces past the free two are Plus: shown, set in themselves, a small badge, and a tap explains.
    val lead = if (sameAsApp) 1 else 0
    SegmentedBar(
        (if (sameAsApp) listOf(Seg("Same as app")) else emptyList()) + com.quadrant.core.data.AppFont.entries.map { f -> Seg(f.label, font = fontFamilyFor(f), locked = !f.allowedOn(plan)) },
        if (selected == null) (if (sameAsApp) 0 else -1) else lead + com.quadrant.core.data.AppFont.entries.indexOf(selected),
        { i ->
            if (i < lead) onSelect(null)
            else { val f = com.quadrant.core.data.AppFont.entries[i - lead]; if (f.allowedOn(plan) || gate(com.quadrant.core.data.Feature.FONTS)) onSelect(f) }
        },
        scroll = true,
    )
    if (!plan.has(com.quadrant.core.data.Feature.FONTS)) { Spacer(Modifier.height(6.dp)); PremiumBadge("Plus") }
}

/**
 * The desktop app, offered once, in About — where people go looking for what else there is.
 *
 * Not a banner, not a pop-up: a quiet row that says what it is and why it is worth having.
 * The same key and the same backups work on both, and the two keep each other in step.
 */
@Composable
private fun DesktopPromo(onOpen: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Box(
            modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(Accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) { Icon(QIcons.Matrix, contentDescription = null, tint = Accent, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("Quado on your computer", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(
                "Windows, Mac and Linux. The same app with the room of a big screen. Your plan works there too, and it syncs with this phone once you link them.",
                color = TextMuted, fontSize = 12.sp, lineHeight = 16.sp,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text("›", color = TextSecondary, fontSize = 16.sp)
    }
}
