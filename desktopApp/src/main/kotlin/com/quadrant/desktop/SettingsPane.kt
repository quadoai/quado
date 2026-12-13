package com.quadrant.desktop

import kotlinx.coroutines.launch
import com.quadrant.core.data.helper
import com.quadrant.core.data.withHelper

import com.quadrant.ui.*
import androidx.compose.foundation.layout.widthIn

import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.AnimationLevel
import com.quadrant.core.data.BackupCrypto
import com.quadrant.core.data.Feature
import com.quadrant.core.data.AppPalette
import com.quadrant.core.data.CalendarView
import com.quadrant.core.data.Holidays
import com.quadrant.core.data.ImageMode
import com.quadrant.core.data.NotesView
import com.quadrant.core.data.Plan
import com.quadrant.core.data.Purpose
import com.quadrant.core.data.Reminder
import com.quadrant.core.data.Settings
import com.quadrant.core.data.TaskColor
import com.quadrant.core.data.ThemeMode
import com.quadrant.core.ics.Ics
import com.quadrant.core.time.*

/**
 * Everything the phone lets a person change, in one scrolling column. The desktop adds the
 * things only a desktop has: where the file lives, and importing or exporting by file.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsPane(state: AppState, settings: Settings, model: LocalServerBrain.Server?, onStartModel: () -> Unit) {
    val scroll = rememberScrollState()
    val plan = com.quadrant.core.licence.Keys.planOf(settings.licenceKey)
    val licence = remember(settings.licenceKey) { com.quadrant.core.licence.Keys.licenceOf(settings.licenceKey) }
    val gate = rememberGate()
    var askPassword by remember { mutableStateOf<String?>(null) }
    var lockPrompt by remember { mutableStateOf(false) }
    // The current password first, before the lock comes off or is changed: anyone at an open computer could flip it otherwise.
    var provePrompt by remember { mutableStateOf<String?>(null) }
    val nudge = LocalNudge.current
    var encrypted by remember { mutableStateOf("") }
    var encryptedFrom by remember { mutableStateOf<java.io.File?>(null) }
    val tasks by state.content.tasks.collectAsState(emptyList())
    val events by state.content.events.collectAsState(emptyList())
    val notes by state.content.notes.collectAsState(emptyList())
    fun set(block: (Settings) -> Settings) = state.run { state.content.editSettings(block) }

    val page = state.settingsPage
    var query by remember { mutableStateOf("") }
    // "See plans" from anywhere lands on the Plan card.
    LaunchedEffect(state.settingsJump) {
        if (state.settingsJump == "plans") { state.settingsPage = "account"; state.settingsJump = null }
        else if (state.settingsJump != null && com.quadrant.core.data.SettingsCategories.of(state.settingsJump) != null) { state.settingsPage = state.settingsJump!!; state.settingsJump = null }
    }
    LaunchedEffect(page) { scroll.scrollTo(0); sectionCount = 0 }

    Column(Modifier.fillMaxSize().padding(20.dp)) {
        PaneHeader("Settings", "${tasks.size} tasks · ${events.size} events · ${notes.size} notes")
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        SettingsIndex(settings, page, query, { query = it }, { state.settingsPage = it }, Modifier.width(240.dp).fillMaxHeight())
        // Each page's cards arrive in turn when it opens, as the tour's points do (7.6.0).
        CompositionLocalProvider(LocalSettingsPage provides page, LocalArrival provides remember(page) { Arrival(nowMillis(), 70L, 60L) }) {
        Column(Modifier.weight(1f).fillMaxHeight().enterOn(page).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(12.dp)) {

            Section("Plugins", page = "plugins") {
                Text("Switch parts of Quado on or off. Everything is on to start; turning one off only hides it, nothing is deleted.", color = TextSecondary, fontSize = 12.5.sp)
                Spacer(Modifier.height(6.dp))
                com.quadrant.core.data.CorePlugin.entries.groupBy { it.group }.forEach { (group, plugins) ->
                  Text(group, color = TextMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                  plugins.forEach { p ->
                    Toggle(p.label, p.blurb, com.quadrant.core.data.CorePlugin.on(settings, p)) { on ->
                        set { s ->
                            val off = s.pluginsOff.split(',').filter { it.isNotBlank() }.toMutableSet()
                            if (on) off.remove(p.key) else off.add(p.key)
                            s.copy(pluginsOff = off.sorted().joinToString(","))
                        }
                    }
                  }
                }
            }
            Section("Connections", page = "plugins") {
                Toggle("Let Claude use Quado", "Claude on this computer can add tasks, events and notes and read what's here, once you set it up.", settings.claudeLink) { on -> set { it.copy(claudeLink = on) } }
                Chip("Set it up") { state.ws.open(Page(PageKind.CONNECT)) }
            }
            Section("Look", page = "appearance") {
                Labelled("Theme") {
                    ThemePicker(ThemeMode.fromKey(settings.themeMode), AppPalette.fromKey(settings.palette), { m -> set { it.copy(themeMode = m.key) } }, modifier = Modifier.fillMaxWidth().widthIn(max = 470.dp))
                }
                // Black and white and black and silver draw in their own ink (7.7.6): no accent to pick.
                val ink = ThemeMode.fromKey(settings.themeMode)
                Labelled("Accent", ink.accentNote.orEmpty()) {
                    FlowRow(Modifier.alpha(if (ink.fixedAccent) 0.3f else 1f).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        AppPalette.entries.forEach { p ->
                            val c = Color(if (IsDarkTheme) p.darkAccent else p.lightAccent)
                            Box(
                                Modifier.chosenMark(settings.palette == p.key, c).size(26.dp).drawnOutline(settings.palette == p.key, CircleShape, c, outset = 3.5.dp).clip(CircleShape).background(c)
                                    .border(1.dp, BorderColor, CircleShape)
                                    .clickable(enabled = !ink.fixedAccent) { set { it.copy(palette = p.key) } },
                            )
                        }
                    }
                }
                Labelled("Typeface") {
                    // Each part is set in the face it names; faces past the free two are Plus.
                    val faces = com.quadrant.core.data.AppFont.entries
                    SegmentedBar(
                        faces.map { Seg(it.label, font = fontFamilyFor(it), locked = !it.free && locked(Feature.FONTS)) },
                        faces.indexOfFirst { it.key == settings.font },
                        { i -> val face = faces[i]; if (face.allowedOn(plan) || gate(com.quadrant.core.data.Feature.FONTS)) set { it.copy(font = face.key) } },
                        scroll = true,
                    )
                    if (!plan.has(com.quadrant.core.data.Feature.FONTS)) { Spacer(Modifier.height(6.dp)); PremiumBadge("Plus") }
                }
                Labelled("Size", "Everything scales together: ${"%.2f".format(settings.uiScale)}×") {
                    val sizes = listOf(0.9f, 1f, 1.15f, 1.3f, 1.5f, 1.75f, 2f)
                    SegmentedBar(sizes.map { Seg("${(it * 100).toInt()}%") }, sizes.indexOfFirst { kotlin.math.abs(settings.uiScale - it) < 0.01f }, { i -> set { it.copy(uiScale = sizes[i]) } }, scroll = false)
                }
                Folded("Writing typeface, motion, calendar and notes views, touch mode") {
                Labelled("Writing typeface", "What notes are set in. \"Same as app\" follows the choice above.") {
                    val faces = com.quadrant.core.data.AppFont.entries
                    SegmentedBar(
                        listOf(Seg("Same as app")) + faces.map { Seg(it.label, font = fontFamilyFor(it), locked = !it.free && locked(Feature.FONTS)) },
                        if (settings.noteFont.isBlank()) 0 else 1 + faces.indexOfFirst { it.key == settings.noteFont },
                        { i -> if (i == 0) set { it.copy(noteFont = "") } else { val face = faces[i - 1]; if (face.allowedOn(plan) || gate(com.quadrant.core.data.Feature.FONTS)) set { it.copy(noteFont = face.key) } } },
                        scroll = true,
                    )
                }
                Labelled("Motion") {
                    SegmentedBar(AnimationLevel.entries.map { Seg(it.label) }, AnimationLevel.entries.indexOfFirst { it.key == settings.animations }, { i -> set { it.copy(animations = AnimationLevel.entries[i].key) } })
                }
                Labelled("Calendar") {
                    SegmentedBar(CalendarView.entries.map { Seg(it.label) }, CalendarView.entries.indexOfFirst { it.key == settings.calendarView }, { i -> set { it.copy(calendarView = CalendarView.entries[i].key) } })
                }
                Labelled("Notes") {
                    SegmentedBar(NotesView.entries.map { Seg(it.label) }, NotesView.entries.indexOf(NotesView.fromKey(settings.notesView)), { i -> set { it.copy(notesView = NotesView.entries[i].key) } })
                }
                    Toggle("Touch mode", "Bigger rows and buttons for fingers on a touch screen.", settings.touchMode) { on -> set { it.copy(touchMode = on) } }
                }
            }

            Section("Your day", page = "calendar") {
                Labelled("Starts and ends", "Plan my day fits your tasks between these times. 24 hour, like 08:00 and 21:00.") {
                    var a by remember(settings.dayStart) { mutableStateOf(settings.dayStart) }
                    var b by remember(settings.dayEnd) { mutableStateOf(settings.dayEnd) }
                    fun ok(v: String) = runCatching { kotlinx.datetime.LocalTime.parse(v.trim().padStart(5, '0')) }.isSuccess
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Field(a, { a = it.take(5); if (ok(it)) set { s -> s.copy(dayStart = it.trim().padStart(5, '0')) } }, placeholder = "08:00", modifier = Modifier.width(110.dp))
                        Text("  to  ", color = TextMuted, fontSize = 12.sp)
                        Field(b, { b = it.take(5); if (ok(it)) set { s -> s.copy(dayEnd = it.trim().padStart(5, '0')) } }, placeholder = "21:00", modifier = Modifier.width(110.dp))
                    }
                }
            }

            Section("Invitations", page = "calendar") {
                Toggle(com.quadrant.core.ics.IcsMerge.SETTING, com.quadrant.core.ics.IcsMerge.SETTING_LINE, settings.icsNotice) { v -> set { it.copy(icsNotice = v) } }
            }

            Section("Connected calendars", page = "calendar") {
                val links by LinkedDesk.links.collectAsState()
                val linkScope = androidx.compose.runtime.rememberCoroutineScope()
                com.quadrant.ui.LinkedCalendarsCard(links, null, {}, { url, done -> linkScope.launch { done(LinkedDesk.add(url)) } }, { url -> linkScope.launch { LinkedDesk.remove(url) } }, titled = false)
            }

            Section("Calendars", page = "calendar") {
                Text("Holidays and observances are worked out on this computer, not downloaded.", color = TextMuted, fontSize = 11.sp)
                Spacer(Modifier.height(6.dp))
                val regionsOn = Holidays.regions.filter { it.key in settings.holidayRegions }.map { it.label }
                Folded(if (regionsOn.isEmpty()) "Holidays: none shown" else "Holidays: " + regionsOn.joinToString(", ")) {
                // Grouped, because there are three dozen of them now.
                Holidays.groups.forEach { group ->
                    val inGroup = Holidays.regions.filter { it.group == group }
                    if (inGroup.isEmpty()) return@forEach
                    Spacer(Modifier.height(8.dp))
                    Marker(group + "  ·  " + inGroup.count { it.key in settings.holidayRegions } + " on", size = 9)
                    Spacer(Modifier.height(5.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        inGroup.forEach { r ->
                            Chip(r.label, selected = r.key in settings.holidayRegions) {
                                set { s -> s.copy(holidayRegions = if (r.key in s.holidayRegions) s.holidayRegions - r.key else s.holidayRegions + r.key) }
                            }
                        }
                    }
                }
                }
                Spacer(Modifier.height(10.dp))
                // One button that asks which way (7.3.0).
                var calendarWay by remember { mutableStateOf(false) }
                Chip("Import or export a calendar") { calendarWay = true }
                if (calendarWay) ChoiceOverlay("Import or export a calendar", listOf(
                    Choice("Import", "Bring in an .ics file. Bringing the same file in twice changes nothing.") {
                        val files = Attachments.choose("Import a calendar", listOf("ics"))
                        // The same merge as a file opened with Quado.
                        if (files.isNotEmpty()) state.pickedIcs = files.joinToString("\n") { f -> runCatching { f.readText() }.getOrDefault("") }
                    },
                    Choice("Export", "Every event, repeats included, as one .ics file any calendar can read.") {
                        val target = Attachments.chooseSave("Export the calendar", "quado.ics")
                        if (target != null) state.run {
                            target.writeText(Ics.export(state.content.eventsNow()))
                            state.say("Calendar written to ${target.name}")
                        }
                    },
                )) { calendarWay = false }
            }

            Section("Notes", page = "notes") {
                Toggle("Save while typing", "Off means only Done writes the note.", settings.notesAutosave) { v -> set { it.copy(notesAutosave = v) } }
                Toggle("Open in read mode", "Checklists are tappable; tap Edit to change the text.", settings.notesOpenPreview) { v -> set { it.copy(notesOpenPreview = v) } }
                Labelled("Colour for new notes") { ColorRow(settings.notesDefaultColor) { c -> set { it.copy(notesDefaultColor = c) } } }
                Folded("Pictures and how long deleted things stay") {
                Labelled("Images", ImageMode.fromKey(settings.imageMode).blurb) {
                    SegmentedBar(ImageMode.entries.map { Seg(it.label) }, ImageMode.entries.indexOfFirst { it.key == settings.imageMode }, { i -> set { it.copy(imageMode = ImageMode.entries[i].key) } })
                }
                Labelled("Keep deleted things for") {
                    val keeps = listOf(7, 14, 30, 60, 90)
                    SegmentedBar(keeps.map { Seg("$it days") }, keeps.indexOf(settings.trashKeepDays), { i -> set { it.copy(trashKeepDays = keeps[i]) } })
                }
                }
            }

            Section("Reminders", page = "alerts") {
                Toggle("Notify me", "Reminders appear while Quado is open.", settings.notificationsEnabled) { v -> set { it.copy(notificationsEnabled = v) } }
                Labelled("Reminder to start with") {
                    DefaultReminderChoice(settings.defaultReminderMin) { v -> set { it.copy(defaultReminderMin = v) } }
                }
                Toggle("Ask before deleting", "", settings.confirmDelete) { v -> set { it.copy(confirmDelete = v) } }
                Toggle(
                    "Sounds",
                    "Soft, low tones when you add something, finish it or delete it. The phone plays the same ones.",
                    settings.soundEnabled,
                ) { v -> set { it.copy(soundEnabled = v) } }
                // Auto Brief (7.7.6; the morning summary before), as on the phone.
                val habitsNow by state.content.habits.collectAsState(emptyList())
                val brief = remember(settings, tasks, events, habitsNow) { com.quadrant.core.data.AutoBrief.build(settings, tasks, events, habitsNow, force = true) }
                AutoBriefSettings(settings, brief, ::set) {
                    state.run { if (!Reminders.brief(state.content, state.content.settingsNow(), force = true)) state.say("Nothing to brief today") }
                }
                // The evening ritual (7.2.0).
                Toggle(
                    "Plan tomorrow",
                    if (settings.planTomorrowAt.isBlank()) "An evening nudge to sort what's left and pick tomorrow's top three. While Quado is open on this computer."
                    else "A nudge at ${com.quadrant.core.time.Dates.timeShort(settings.planTomorrowAt)} to sort what's left and pick tomorrow's top three. While Quado is open on this computer.",
                    settings.planTomorrowAt.isNotBlank(),
                ) { v -> set { it.copy(planTomorrowAt = if (v) "20:30" else "") } }
                if (settings.planTomorrowAt.isNotBlank()) {
                    val times = listOf("18:00", "19:00", "20:00", "20:30", "21:00", "22:00")
                    SegmentedBar(times.map { Seg(com.quadrant.core.time.Dates.timeShort(it)) }, times.indexOf(settings.planTomorrowAt), { i -> set { it.copy(planTomorrowAt = times[i]) } }, scroll = false)
                }
                Toggle(
                    "Your day at a glance",
                    "Quado's page opens on what's on, what's due and your longest free stretch, until you ask something.",
                    settings.briefCard,
                ) { v -> set { it.copy(briefCard = v) } }
                Toggle(
                    "Say when my day changes",
                    "When an event lands on a task you gave a time, Quado offers to move the task to the next free time.",
                    settings.replanWatch,
                ) { v -> set { it.copy(replanWatch = v) } }
            }

            Section("Quado", page = "quado") {
                if (model != null) {
                    Text("Quado is thinking on this computer.", color = TextSecondary, fontSize = 12.5.sp)
                } else {
                    Text(
                        "Quado is reading your words only. It still reads dates, times, repeats and the rest. " +
                            "Waking it up adds judgement for anything vaguer.",
                        color = TextSecondary, fontSize = 12.5.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Chip("Wake it up", onClick = onStartModel)
                }
                Spacer(Modifier.height(10.dp))
                Labelled("What it knows about you") {
                    var about by remember(settings.quadoProfile) { mutableStateOf(settings.quadoProfile) }
                    Column {
                        Field(about, { about = it }, placeholder = "Anything worth knowing", singleLine = false, modifier = Modifier.fillMaxWidth().height(70.dp))
                        Spacer(Modifier.height(6.dp))
                        Chip("Save") { set { it.copy(quadoProfile = about.trim()) }; state.say("Saved") }
                    }
                }
                // Tailoring (7.0.0, Plus): only with a yes, and only from what is on this computer.
                Toggle(
                    "Let Quado set the app up for you",
                    "Quado looks at what you ask it, the words in your tasks, events and notes, and when you make things, then sets the views, reminders and your day to suit. It all stays on this computer, and every change has an Undo.",
                    settings.tailorAllowed, premium = Feature.TAILOR,
                ) { v -> if (!v || gate(Feature.TAILOR)) set { it.copy(tailorAllowed = v) } }
                if (settings.tailorAllowed) Chip("Set it up now") { if (gate(Feature.TAILOR)) { state.quadoPending = "Set the app up for me"; state.pane = Pane.QUADO } }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Forget what I've asked") {
                        set { it.copy(quadoHistory = emptyList()) }
                        state.say("History cleared")
                    }
                }
            }

            // The helpers that aren't core (7.9.0): each on its own switch.
            Section("Helpers", page = "quado") {
                val helpersOn = com.quadrant.core.data.Helper.entries.count { with(com.quadrant.core.data.Helper) { settings.helper(it) } }
                Folded("$helpersOn of ${com.quadrant.core.data.Helper.entries.size} on. Each is its own switch.") {
                com.quadrant.core.data.Helper.entries.forEach { h ->
                    Toggle(h.title, h.blurb, with(com.quadrant.core.data.Helper) { settings.helper(h) }, premium = h.feature) { v -> set { it.copy(helpersOff = with(com.quadrant.core.data.Helper) { it.withHelper(h, v) }) } }
                }
                }
            }

            Section("Plan", page = "account", id = "plans") {
                // The same key as the phone: bought on a web page, proved on this computer.
                var draft by remember(settings.licenceKey) { mutableStateOf("") }
                var problem by remember { mutableStateOf("") }
                val fromAccount = licence != null && com.quadrant.core.account.Account.isLease(settings.licenceKey)
                if (fromAccount) {
                    // A pass from the account (7.9): renews by itself, nothing to copy or type.
                    Text("${licence!!.tier.label} · from your Quado account", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("On every device you link. It renews by itself while your plan runs.", color = TextMuted, fontSize = 11.sp)
                } else if (licence != null) {
                    Text("${licence.tier.label} key · ${licence.id}", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("${licence.validity()} · ${licence.id}", color = TextMuted, fontSize = 11.sp)
                    if (licence.endingSoon()) {
                        Text(
                            "This key runs out in ${licence.daysLeft()} days. The next month or year is a new key. Type it in below when it arrives.",
                            color = Danger, fontSize = 11.sp,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Chip("Copy key") {
                        java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(settings.licenceKey.trim()), null)
                        state.say("Key copied. Keep it somewhere safe.")
                    }
                    Chip("Remove key") { set { it.copy(licenceKey = "") }; state.say("Key removed") }
                }
                // What Free has left, in the same words the phone uses.
                val quota = com.quadrant.core.data.Quota.of(settings)
                if (!quota.unlimited) {
                    Spacer(Modifier.height(8.dp))
                    RoomMeter(quota)
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field(draft, { draft = it; problem = "" }, placeholder = "QD1.…", modifier = Modifier.weight(1f))
                    Chip("Apply") {
                        when (val r = com.quadrant.core.licence.Keys.check(draft)) {
                            is com.quadrant.core.licence.KeyResult.Good -> {
                                set { it.copy(licenceKey = draft.filterNot { c -> c.isWhitespace() }) }
                                problem = ""
                                state.say("${r.licence.tier.label} unlocked")
                                AccountDesk.keyTyped(state)
                            }
                            is com.quadrant.core.licence.KeyResult.Bad -> problem = r.reason
                            com.quadrant.core.licence.KeyResult.Empty -> problem = "Paste the key from your receipt."
                        }
                    }
                }
                if (problem.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(problem, color = Danger, fontSize = 11.sp)
                }
                Spacer(Modifier.height(12.dp))
                var pickedPlan by remember { mutableStateOf<Plan?>(null) }
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Plan.entries.forEach { p ->
                        PlanCard(p, plan, picked = p == (pickedPlan ?: plan), modifier = Modifier.weight(1f).fillMaxHeight().chosenMark(p == (pickedPlan ?: plan), Accent)) {
                            pickedPlan = if (p == plan) null else p
                        }
                    }
                }
                pickedPlan?.takeIf { it != Plan.FREE && it != plan }?.let { p ->
                    Spacer(Modifier.height(10.dp))
                    BuyButtons(state, p, Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(10.dp))
                Text(Plan.PROMISE, color = TextSecondary, fontSize = 11.sp)
                Text(Plan.WEB_WHY, color = TextMuted, fontSize = 10.5.sp)
                Spacer(Modifier.height(6.dp))
                Text("Paid plans follow your Quado account to every device you link. A key from the website goes in the box above, once.", color = TextMuted, fontSize = 10.5.sp)
                Spacer(Modifier.height(8.dp))
                Chip("Restore a purchase") { state.restoreOpen = true }
            }

            Section("You", page = "account") {
                Labelled("Your name", "Quado calls you by your first name. The last name is optional.") {
                    var name by remember(settings.userName) { mutableStateOf(settings.userName) }
                    var last by remember(settings.userLastName) { mutableStateOf(settings.userLastName) }
                    fun save() { if (name.isNotBlank()) set { it.copy(userName = name.trim(), userLastName = last.trim()) } }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Field(name, { name = it.take(40) }, placeholder = "First name", modifier = Modifier.width(180.dp), onEnter = { save() })
                        Spacer(Modifier.width(8.dp))
                        Field(last, { last = it.take(40) }, placeholder = "Last name (optional)", modifier = Modifier.width(200.dp), onEnter = { save() })
                        Spacer(Modifier.width(8.dp))
                        Chip("Save", enabled = name.isNotBlank()) { save() }
                    }
                }
            }

            // ---- Sync (2026-11-28, redone: the switch, your devices, the sync PIN, then More options) ----
            val W = com.quadrant.core.sync.SyncWords
            val sid = com.quadrant.core.sync.Identity
            Section("Sync", page = "sync") {
                val lastSync by state.content.syncState.collectAsState(null)
                val syncFeature = com.quadrant.core.sync.Cloud.feature(settings)
                Toggle(
                    "Sync",
                    W.status(settings, lastSync?.let { (ok, m, at) -> Triple(ok, m, at) }, "computer") { com.quadrant.core.time.Dates.relative(it) },
                    settings.syncEnabled,
                    premium = syncFeature,
                ) { v ->
                    if (v && !gate(syncFeature)) return@Toggle
                    set { it.copy(syncEnabled = v) }
                }
                if (settings.syncEnabled) {
                    Spacer(Modifier.height(8.dp))
                    Btn("Sync now") { state.run { state.syncNow(settings) } }
                }
            }

            Section("Your devices", page = "sync") {
                Text(W.DEVICES_LINE + ". Linking switches sync on for both.", color = TextMuted, fontSize = 11.5.sp)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Btn(W.SHOW) { state.linkShown = true }
                    Chip(W.JOIN) { state.linkShown = false }
                    Chip(W.DEVICES_TITLE) { state.devicesOpen = true }
                }
                Spacer(Modifier.height(6.dp))
                Text("Show a code for a new phone or computer. Join my other device puts this computer on the account you already use.", color = TextMuted, fontSize = 10.5.sp)
            }

            Section("Security", page = "sync") {
                var pinning by remember { mutableStateOf(false) }
                var letters by remember { mutableStateOf(settings.lanPin.isNotBlank() && W.pinKind(settings.lanPin) == "letters") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(W.PIN_TITLE, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(W.pinLine(settings), color = TextMuted, fontSize = 11.5.sp)
                    }
                    Chip(if (settings.lanPin.isBlank()) "Set a PIN" else "Change it") { pinning = !pinning }
                }
                if (pinning) {
                    var a by remember { mutableStateOf("") }
                    var b by remember { mutableStateOf("") }
                    fun save(pin: String) {
                        state.run {
                            val old = state.content.settingsNow()
                            state.content.editSettings { it.copy(lanPin = pin) }
                            AccountDesk.rekey(state, old, state.content.settingsNow())
                        }
                        pinning = false
                        state.say(W.pinSaved(pin))
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(W.pinRule(letters) + " " + W.PIN_ABOUT, color = TextMuted, fontSize = 11.5.sp)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Field(a, { a = if (letters) it else it.filter(Char::isDigit) }, placeholder = W.PIN_TITLE, secret = true, modifier = Modifier.width(180.dp))
                        Field(b, { b = if (letters) it else it.filter(Char::isDigit) }, placeholder = "The same again", secret = true, modifier = Modifier.width(180.dp))
                        Btn("Save", enabled = W.pinOk(a, letters) && a == b) { save(a.trim()) }
                    }
                    if (b.isNotEmpty() && a != b) Text("They don't match yet.", color = Danger, fontSize = 11.sp)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip(if (letters) W.PIN_DIGITS else W.PIN_LETTERS) { letters = !letters; a = ""; b = "" }
                        if (settings.lanPin.isNotBlank()) Chip(W.PIN_REMOVE) { save("") }
                    }
                }
            }

            Section(W.MORE, page = "sync") {
                Folded(W.MORE_LINE) {
                    var show by remember { mutableStateOf(false) }
                    var joining by remember { mutableStateOf(false) }
                    Labelled("User ID") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(sid.pretty(settings.userId).ifBlank { "Making one…" }, color = TextPrimary, fontSize = 15.sp, fontFamily = Mono, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                            Spacer(Modifier.width(10.dp))
                            Chip("Copy") { copyText(sid.pretty(settings.userId)); state.say("User ID copied") }
                        }
                    }
                    Labelled("Sync passcode", W.CODES_ABOUT) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (settings.lanCode.isBlank()) "None yet" else if (show) sid.pretty(settings.lanCode) else "•••• •••• ••••", color = TextPrimary, fontSize = 15.sp, fontFamily = Mono, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                            Chip(if (show) "Hide" else "Show") { show = !show }
                            Chip("Copy") { copyText(sid.pretty(settings.lanCode)); state.say("Passcode copied") }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip(W.TYPE_CODES) { joining = !joining }
                        Chip(if (settings.lanCode.isBlank()) "Make a passcode" else "Make a new passcode") {
                            if (settings.lanCode.isBlank()) set { it.copy(lanCode = sid.newPasscode()) }
                            else state.ask(ConfirmSpec("Make a new passcode?", "Your other devices stop syncing with this one until they link again.", "Make a new one") {
                                state.run {
                                    val old = state.content.settingsNow()
                                    state.content.editSettings { it.copy(lanCode = sid.newPasscode()) }
                                    AccountDesk.rekey(state, old, state.content.settingsNow())
                                }
                                show = true
                                state.say("New passcode made. Link your other devices again.")
                            })
                        }
                    }
                    if (joining) {
                        var user by remember { mutableStateOf("") }
                        var pass by remember { mutableStateOf("") }
                        var pin by remember { mutableStateOf("") }
                        Spacer(Modifier.height(8.dp))
                        Text("On the other device, open Settings, Sync, More options and type what it shows. This computer then joins its account and syncs.", color = TextMuted, fontSize = 11.5.sp)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Field(user, { user = it.uppercase() }, placeholder = "User ID, like 7KXM 2QPA 9RTE", modifier = Modifier.width(240.dp))
                            Field(pass, { pass = it.uppercase() }, placeholder = "Sync passcode", modifier = Modifier.width(180.dp))
                            Field(pin, { pin = it }, placeholder = "Sync PIN, if set", secret = true, modifier = Modifier.width(150.dp))
                            Btn("Join", enabled = sid.valid(user) && sid.valid(pass)) {
                                val u = sid.normalise(user); val p = sid.normalise(pass)
                                state.run { AccountDesk.join(state, u, p, forgetTrusted = false, pin = pin) }
                                joining = false
                            }
                        }
                        if ((user.isNotBlank() && !sid.valid(user)) || (pass.isNotBlank() && !sid.valid(pass))) Text("Each is twelve letters and numbers. Spaces don't matter.", color = Danger, fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Labelled("Where your devices meet") {
                        SegmentedBar(
                            listOf(Seg("Through Quado", locked = locked(Feature.SYNC_CLOUD)), Seg("Your own server", locked = locked(Feature.SYNC_REMOTE))),
                            if (settings.syncCloud) 0 else 1,
                            { i -> val cloud = i == 0; if (gate(if (cloud) Feature.SYNC_CLOUD else Feature.SYNC_REMOTE)) set { it.copy(syncCloud = cloud) } },
                            scroll = false,
                        )
                    }
                    Text(
                        if (settings.syncCloud) "Sealed on your devices with your codes before it leaves, so the copy we keep is one we can't read."
                        else "Every device points at the same folder on your own WebDAV storage, such as Nextcloud.",
                        color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(vertical = 4.dp),
                    )
                    if (!settings.syncCloud) {
                        Labelled("Server address") {
                            var url by remember(settings.syncUrl) { mutableStateOf(settings.syncUrl) }
                            Field(url, { url = it; set { s -> s.copy(syncUrl = it.trim()) } }, placeholder = "https://cloud.example.com/remote.php/dav/files/me", modifier = Modifier.fillMaxWidth())
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            var user by remember(settings.syncUser) { mutableStateOf(settings.syncUser) }
                            var secret by remember(settings.syncPassword) { mutableStateOf(settings.syncPassword) }
                            Field(user, { user = it; set { s -> s.copy(syncUser = it.trim()) } }, placeholder = "Username", modifier = Modifier.weight(1f))
                            Field(secret, { secret = it; set { s -> s.copy(syncPassword = it) } }, placeholder = "App password", secret = true, modifier = Modifier.weight(1f))
                        }
                        Labelled("Folder") {
                            var folder by remember(settings.syncFolder) { mutableStateOf(settings.syncFolder) }
                            Field(folder, { folder = it; set { s -> s.copy(syncFolder = it.trim().trim('/').ifBlank { "quadrant" }) } }, placeholder = "quadrant", modifier = Modifier.width(220.dp))
                        }
                        Chip("Test connection") { state.run { state.testSync(settings) } }
                    }
                    if (!settings.syncEnabled && settings.syncCloud && com.quadrant.core.sync.Cloud.blocked(settings) == null) {
                        Spacer(Modifier.height(8.dp))
                        Chip("Remove the copy on the server") { state.run { state.forgetCloud(settings) } }
                    }
                    if (settings.userId.isNotBlank() && settings.lanCode.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        Labelled(W.DELETE, W.DELETE_LINE) {
                            Chip(W.DELETE_YES) { state.ask(ConfirmSpec(W.DELETE_ASK, W.DELETE_BODY, W.DELETE_YES) { AccountDesk.deleteAccount(state) }) }
                        }
                    }
                }
            }

            Section("Bring things in", page = "privacy") {
                Text("Tasks and notes from another app's export, a screenshot, or a photo of a list or a page. Read on this computer, and nothing is added until you say.", color = TextMuted, fontSize = 11.5.sp)
                Spacer(Modifier.height(8.dp))
                Chip("Import tasks and notes") { state.importOpen = true }
            }

            Section("Your data", page = "privacy") {
                Text("Everything lives in one file on this computer: ${FileStore.defaultLocation().path}", color = TextMuted, fontSize = 11.sp)
                Spacer(Modifier.height(10.dp))
                Toggle("Put settings in the backup", "", settings.backupIncludeSettings) { v -> set { it.copy(backupIncludeSettings = v) } }
                Spacer(Modifier.height(8.dp))
                Toggle("Protect the backup with a password", "PBKDF2 and AES-GCM, the same envelope the phone writes.", settings.backupEncrypt, premium = Feature.ENCRYPTED_BACKUP) { v ->
                    if (!v || gate(Feature.ENCRYPTED_BACKUP)) set { it.copy(backupEncrypt = v) }
                }
                Spacer(Modifier.height(8.dp))
                var backupWay by remember { mutableStateOf(false) }
                Chip("Back up or restore") { backupWay = true }
                if (backupWay) ChoiceOverlay("Back up or restore", listOfNotNull(
                    Choice("Create a backup", "Everything in Quado saved to one file you keep" + if (settings.backupEncrypt) ", locked with a password." else ".") {
                        if (settings.backupEncrypt) askPassword = "create" else state.run { writeBackup(state, settings, null) }
                    },
                    Choice("Restore from a file", "Bring a backup back. What's here now is kept as a safety copy first.") {
                        val file = Attachments.choose("Open a backup", listOf("zip", "json")).firstOrNull()
                        if (file != null) {
                            val text = Backups.read(file)
                            when {
                                text == null -> state.say("That file could not be read")
                                BackupCrypto.isEncrypted(text) -> { encrypted = text; encryptedFrom = file; askPassword = "restore" }
                                else -> state.ask(
                                    ConfirmSpec("Restore from ${file.name}?", "What is here now will be replaced. A copy of it is kept first.", "Restore", danger = false) {
                                        state.run { restore(state, text, from = file) }
                                    },
                                )
                            }
                        }
                    },
                    Backups.latestSafety()?.let { safety ->
                        Choice("Undo the last restore", "Put back what was here before it, from ${com.quadrant.core.time.Dates.relative(safety.lastModified())}.") {
                            state.ask(ConfirmSpec("Put back the copy from before?", com.quadrant.core.time.Dates.relative(safety.lastModified()), "Put it back", danger = false) {
                                state.run { restore(state, safety.readText(), safetyFirst = false) }
                            })
                        }
                    },
                )) { backupWay = false }

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Empty the trash") {
                        state.ask(ConfirmSpec("Empty the trash?", "Everything in it goes for good.", "Empty") {
                            state.run { state.content.emptyTrash() }
                            state.say("Trash emptied")
                        })
                    }
                    Chip("Delete everything") {
                        state.ask(ConfirmSpec("Delete every task, event and note?", "Settings and calendars stay. This cannot be undone.", "Delete everything") {
                            state.run {
                                state.content.notesNow().forEach { Attachments.deleteAll(it.id) }
                                state.content.deleteAllContent()
                                com.quadrant.core.assist.QuadoChatStore.clear(java.io.File(FileStore.defaultLocation().parentFile, "quado-chats.json"))
                            }
                            state.say("Everything cleared")
                        })
                    }
                }
            }

            Section("Performance", page = "performance") {
                val stats by state.content.stats.collectAsState(com.quadrant.core.data.Stats())
                val rate = if (stats.tasksCreated == 0) 0 else (stats.tasksCompleted * 100 / stats.tasksCreated).coerceIn(0, 100)
                val streak = com.quadrant.core.data.currentStreak(stats.activeDays)
                val openNow = tasks.count { !it.done }
                // The same figures the phone shows, in the same order, so one head holds both.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RateRing(rate)
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text("$rate%", color = TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        Text("of tasks completed", color = TextSecondary, fontSize = 12.sp)
                        Text("${stats.tasksCompleted} done · ${stats.tasksCreated} created", color = TextMuted, fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Figure("$openNow", "open now")
                    Figure("$streak", if (streak == 1) "day streak" else "day streak")
                    Figure("${stats.activeDays.size}", "days used")
                    Figure("${stats.eventsCreated}", "events")
                    Figure("${stats.notesCreated}", "notes")
                    Figure("${stats.focusSessions}", "focus runs")
                    Figure("${stats.focusMinutes}", "minutes focused")
                }
                Spacer(Modifier.height(16.dp))
                val trashed by state.content.trashedTasks.collectAsState(emptyList())
                val record = tasks + trashed
                FinishedFigures(record) { state.completedOpen = true }
                Spacer(Modifier.height(16.dp))
                var qPeriod by remember { mutableStateOf(com.quadrant.core.data.Completed.Period.ALL) }
                // All time reads the lifetime tally (it outlives the trash); shorter spans count the tasks.
                val byQ = if (qPeriod == com.quadrant.core.data.Completed.Period.ALL) stats.completedByQuadrant
                    else com.quadrant.core.data.Completed.byQuadrant(record, qPeriod)
                val totalQ = byQ.values.sum()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Marker("Completed by quadrant", modifier = Modifier.weight(1f))
                    val periods = com.quadrant.core.data.Completed.Period.entries
                    SegmentedBar(periods.map { Seg(it.label) }, periods.indexOf(qPeriod), { qPeriod = periods[it] }, Modifier.width(380.dp))
                }
                run {
                    Spacer(Modifier.height(8.dp))
                    com.quadrant.core.data.Quadrant.entries.forEach { q ->
                        val n = byQ[q.id] ?: 0
                        val share = if (totalQ > 0) n.toFloat() / totalQ else 0f
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(q.title, color = TextSecondary, fontSize = 11.5.sp, modifier = Modifier.width(96.dp))
                            Box(Modifier.weight(1f).height(7.dp).clip(RoundedCornerShape(4.dp)).background(Surface3)) {
                                Box(Modifier.fillMaxWidth(share).height(7.dp).clip(RoundedCornerShape(4.dp)).background(q.color()))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text("$n", color = TextMuted, fontSize = 11.sp)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Chip("Start the figures again") {
                    state.ask(
                        ConfirmSpec("Reset the figures?", "The tasks, events and notes stay; only the tally goes.", "Reset", danger = false) {
                            state.run { state.content.resetStats() }
                            state.say("Figures reset")
                        },
                    )
                }
            }

            Section("Locking it", page = "privacy") {
                Text(
                    "The phone can ask for a fingerprint. Here it asks for a password, which is never stored. " +
                        "Only something sealed with it is kept, and only the right password opens that.",
                    color = TextMuted, fontSize = 11.5.sp,
                )
                Spacer(Modifier.height(8.dp))
                // Only turning it on needs the plan: a lock that's on can always come off (with its password).
                Toggle("Ask for a password when Quado opens", "", settings.appLock, enabled = plan.has(Feature.APP_LOCK) || settings.appLock, premium = Feature.APP_LOCK) { v ->
                    if (v && !plan.has(Feature.APP_LOCK)) { nudge(Feature.APP_LOCK); return@Toggle }
                    if (v) lockPrompt = true else provePrompt = "off"
                }
                if (settings.appLock) {
                    Spacer(Modifier.height(6.dp))
                    Chip("Change the password") { provePrompt = "change" }
                }
            }

            // ---- How to use ----
            Section("How to use", page = "help") {
                Text("The same guide the phone carries, in the words this machine needs.", color = TextMuted, fontSize = 11.5.sp)
                Spacer(Modifier.height(8.dp))
                Chip("Show the tour again") { state.run { state.content.editSettings { it.copy(seenTutorial = false) } } }
                Spacer(Modifier.height(12.dp))
                com.quadrant.core.data.Guide.forDesktop().forEach { (title, body) ->
                    Text(title, color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                    Text(body, color = TextMuted, fontSize = 11.5.sp)
                }
            }

            Section("About", page = "help") {
                Text(
                    "Quado for the desktop. The same app as the phone, the same file format, nothing sent anywhere.",
                    color = TextMuted, fontSize = 11.5.sp,
                )
                Spacer(Modifier.height(10.dp))
                // The phone, offered once, where people look for what else there is.
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Surface2)
                        .border(1.dp, BorderColor, RoundedCornerShape(12.dp))
                        .clickable {
                            val url = com.quadrant.core.licence.Links.PLAY
                            if (url.isBlank()) state.say("Quado for Android is on its way to Google Play.")
                            else runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(url)) }
                        }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Quado on your phone", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Android. Your plan works there too, and it syncs with this computer once you link them.",
                            color = TextMuted, fontSize = 11.sp,
                        )
                    }
                    Text("›", color = TextSecondary, fontSize = 14.sp)
                }
                Spacer(Modifier.height(10.dp))
                Text("Privacy", color = TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "No sign up, no analytics, no advertising. Your things stay in one file on this computer, and neither Quado nor whoever makes it ever receives them. With a plan or linked devices, our server sees a scrambled account code and what was paid for, nothing more.",
                    color = TextMuted, fontSize = 11.5.sp,
                )
                Spacer(Modifier.height(10.dp))
                var terms by remember { mutableStateOf(false) }
                var licences by remember { mutableStateOf(false) }
                var changelog by remember { mutableStateOf(false) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("What's new", selected = changelog) { changelog = !changelog }
                    Chip(if (terms) "Hide the terms" else "Terms") { terms = !terms }
                    Chip(if (licences) "Hide licences" else "Third party licences") { licences = !licences }
                }
                if (terms) {
                    Spacer(Modifier.height(8.dp))
                    Text(com.quadrant.core.data.Terms.TEXT, color = TextMuted, fontSize = 11.sp)
                }
                if (licences) {
                    Spacer(Modifier.height(8.dp))
                    LicencesList()
                }
                if (changelog) {
                    Spacer(Modifier.height(10.dp))
                    ChangelogList()
                }
            }
            Spacer(Modifier.height(20.dp))
        }
        }
        }
    }

    provePrompt?.let { why ->
        PasswordPrompt("Type the password that opens Quado", { provePrompt = null }) { pw ->
            provePrompt = null
            state.run {
                if (!state.content.unlocks(pw)) { state.say("That isn't the password"); return@run }
                if (why == "change") { lockPrompt = true; return@run }
                // Notes locked with this password would have nothing left to open them.
                val held = NoteLocks.computerLocked(state.content.allNotesNow())
                if (held.isNotEmpty()) { state.say("${held.size} ${if (held.size == 1) "note is" else "notes are"} locked with this password. Take those locks off first."); return@run }
                // No notes need the computer key, so it goes too: a later password makes a fresh one.
                NoteLocks.forgetKey()
                state.content.setLock(null); state.content.editSettings { it.copy(appLock = false) }
            }
        }
    }
    if (lockPrompt) {
        PasswordPrompt("Pick the password that opens Quado", { lockPrompt = false }, confirm = true) { pw ->
            lockPrompt = false
            state.run {
                val held = NoteLocks.computerLocked(state.content.allNotesNow())
                // The computer key goes over to the new password; without it, notes locked with the old one would be stranded.
                if (held.isNotEmpty() && !NoteLocks.passwordChanged(pw)) {
                    state.say("Lock and open Quado once with the current password first, so the locked notes come with it.")
                    return@run
                }
                // Nothing locked needs the old key: when it can't be carried over, start a fresh one with this password.
                if (!NoteLocks.passwordChanged(pw)) NoteLocks.forgetKey()
                state.content.setLock(pw)
                state.content.editSettings { it.copy(appLock = true) }
                state.say("Quado will ask for that next time it opens")
            }
        }
    }

    askPassword?.let { mode ->
        PasswordPrompt(
            title = if (mode == "create") "Pick a password for the backup" else "This backup has a password",
            onDismiss = { askPassword = null },
        ) { pw ->
            askPassword = null
            state.run {
                if (mode == "create") writeBackup(state, settings, pw)
                else {
                    val json = BackupCrypto.decrypt(encrypted, pw.toCharArray())
                    if (json == null) state.say("That password didn't open it") else restore(state, json, from = encryptedFrom)
                }
            }
        }
    }
}

/** The folded rest of a page (2026-11-28, the settings research): a line naming what's inside, then Show and Hide. */
@Composable
private fun Folded(line: String, content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(line, color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Chip(if (open) "Hide" else "Show") { open = !open }
    }
    if (open) { Spacer(Modifier.height(10.dp)); content() }
}

@Composable
private fun PasswordPrompt(title: String, onDismiss: () -> Unit, confirm: Boolean = false, onDone: (String) -> Unit) {
    var pw by remember { mutableStateOf("") }
    // A new password is typed twice (as the vault's is), so a slip can't lock the person out.
    var again by remember { mutableStateOf("") }
    val ready = pw.isNotBlank() && (!confirm || again == pw)
    Overlay(onDismiss, width = 380) {
        Column {
            OverlayHeader(title, onDismiss)
            Spacer(Modifier.height(10.dp))
            Field(pw, { pw = it }, placeholder = "Password", modifier = Modifier.fillMaxWidth(), onEnter = { if (ready) onDone(pw) }, secret = true)
            if (confirm) {
                Spacer(Modifier.height(6.dp))
                Field(again, { again = it }, placeholder = "The same again", modifier = Modifier.fillMaxWidth(), onEnter = { if (ready) onDone(pw) }, secret = true)
                if (again.isNotEmpty() && again != pw) Text("Those two don't match.", color = Danger, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
            }
            Spacer(Modifier.height(6.dp))
            Text("Nothing else can open the file without it, not even us.", color = TextMuted, fontSize = 11.sp)
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.weight(1f))
                Chip("Cancel", onClick = onDismiss)
                Spacer(Modifier.width(8.dp))
                Btn("Continue", enabled = ready) { onDone(pw) }
            }
        }
    }
}

/** Writes the backup, sealed with [password] when there is one. */
private suspend fun writeBackup(state: AppState, settings: com.quadrant.core.data.Settings, password: String?) {
    val target = Attachments.chooseSave("Save the backup", "Quado backup.zip") ?: return
    val json = state.content.exportAll(settings.backupIncludeSettings)
    val payload = if (password.isNullOrBlank()) json else BackupCrypto.encrypt(json, password.toCharArray())
    runCatching { Backups.writeZip(target, payload) }
        .onSuccess { state.say("Backed up to ${target.name}") }
        .onFailure { state.say("That backup could not be written") }
}

/** Puts a backup's contents in place, keeping a copy of what was here first. */
private suspend fun restore(state: AppState, json: String, safetyFirst: Boolean = true, from: java.io.File? = null) {
    if (safetyFirst) runCatching { Backups.writeSafety(state.content.exportAll(true)) }
    val ok = state.content.importAll(json)
    // The backup's files come in only now: after the confirm, the password and the safety copy (D11).
    if (ok && from != null) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Backups.unpackAttachments(from) }
    state.say(if (ok) "Restored" else "That file isn't a Quado backup")
}

/** One number and what it counts. */
/** Finished today / 7 days / 30 days, and a bar for each of the last fourteen days — as on the phone. */
@Composable
private fun FinishedFigures(record: List<com.quadrant.core.data.Task>, onShow: () -> Unit) {
    val c = com.quadrant.core.data.Completed
    val today = kotlinx.datetime.LocalDate.now()
    val days = c.perDay(record, 14, today)
    val peak = (days.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Marker("Finished", modifier = Modifier.weight(1f))
        Chip("See them") { onShow() }
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.Bottom) {
        Figure("${c.count(record, com.quadrant.core.data.Completed.Period.TODAY, today)}", "today")
        Figure("${c.count(record, com.quadrant.core.data.Completed.Period.WEEK, today)}", "last 7 days")
        Figure("${c.count(record, com.quadrant.core.data.Completed.Period.MONTH, today)}", "last 30 days")
        val streak = c.streak(record, today)
        Figure("$streak", if (streak == 1) "day in a row" else "days in a row")
    }
    Spacer(Modifier.height(14.dp))
    Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        days.forEach { (day, n) ->
            val frac by androidx.compose.animation.core.animateFloatAsState(n.toFloat() / peak, motionTween(600))
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                if (n > 0) Text("$n", color = TextMuted, fontSize = 9.5.sp, fontFamily = Mono)
                Box(
                    Modifier.fillMaxWidth().height((4 + 56 * frac).dp).clip(RoundedCornerShape(4.dp))
                        .background(if (n == 0) Surface3 else if (day == today) Accent else Accent.copy(alpha = 0.55f)),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    day.dayOfWeek.letter(),
                    color = if (day == today) TextPrimary else TextMuted, fontSize = 10.sp, fontFamily = Mono,
                )
            }
        }
    }
}

/** What Quado is built from and each one's terms, in full on a click — the phone's page, inline. */
@Composable
private fun LicencesList() {
    val entries = remember { com.quadrant.core.data.Licences.forDesktop() }
    var open by remember { mutableStateOf<String?>(null) }
    Column {
        entries.forEach { e ->
            val showing = open == e.name
            val (source, hovered) = rememberHover()
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                    .background(if (hovered.value || showing) Surface2 else Color.Transparent)
                    .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
                    .clickable(interactionSource = source, indication = null) { open = if (showing) null else e.name }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(e.name, color = TextPrimary, fontSize = 12.5.sp)
                    Text("${e.role} · ${e.licence}", color = TextMuted, fontSize = 10.5.sp)
                }
                Text(if (showing) "⌃" else "›", color = TextSecondary, fontSize = 13.sp)
            }
            if (showing) {
                val body = e.text?.let { remember(it) { com.quadrant.core.data.Licences.text(it) } }
                Text(
                    body ?: "The full terms are at ${e.link}.",
                    color = TextMuted, fontSize = 10.5.sp, fontFamily = Mono,
                    modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun Figure(value: String, label: String) {
    Column {
        Text(value, color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Text(label, color = TextMuted, fontSize = 10.5.sp)
    }
}

private val LocalSettingsPage = androidx.compose.runtime.compositionLocalOf { "" }

/**
 * The column beside the settings page: a search box and the ten categories under their four
 * headings, each with a line about what is set in it now. The same list the phone opens with.
 */
@Composable
private fun SettingsIndex(settings: Settings, page: String, query: String, onQuery: (String) -> Unit, onOpen: (String) -> Unit, modifier: Modifier) {
    val shown = com.quadrant.core.data.SettingsCategories.search(query, onDesktop = true)
    fun summary(key: String): String = when (key) {
        "account" -> com.quadrant.core.licence.Keys.planOf(settings.licenceKey).label
        "appearance" -> "${ThemeMode.fromKey(settings.themeMode).label} · ${com.quadrant.core.data.AppFont.fromKey(settings.font).label}"
        "notes" -> if (settings.notesAutosave) "Saves as you type" else "Save button"
        "calendar" -> settings.holidayRegions.size.let { if (it == 0) "No holiday calendars" else "$it holiday calendar${if (it == 1) "" else "s"}" }
        "quado" -> "What it knows · history"
        "alerts" -> if (settings.soundEnabled) "Sounds on" else "Sounds off"
        "sync" -> if (settings.syncEnabled) (if (settings.syncCloud) "On, through Quado" else "On, your own server") else "Off"
        "performance" -> "Rate, streak, what you finished"
        "privacy" -> "Lock, backups, start over"
        "plugins" -> "Plugins, Claude, your browser"
        else -> "Guide, terms, version"
    }
    Card(modifier, padding = 12) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Field(query, onQuery, placeholder = "Search settings", modifier = Modifier.fillMaxWidth())
            if (shown.isEmpty()) Text("Nothing called “$query”.", color = TextMuted, fontSize = 11.5.sp, modifier = Modifier.padding(top = 10.dp))
            // A search that lands on one category opens it.
            LaunchedEffect(shown.map { it.key }) { if (query.isNotBlank() && shown.size == 1) onOpen(shown[0].key) }
            shown.groupBy { it.group }.forEach { (group, list) ->
                Spacer(Modifier.height(12.dp))
                Marker(group, modifier = Modifier.padding(start = 6.dp, bottom = 4.dp))
                list.forEach { c ->
                    val on = c.key == page
                    val (source, hovered) = rememberHover()
                    val fill by androidx.compose.animation.animateColorAsState(
                        when { on -> Accent.copy(alpha = 0.16f); hovered.value -> Surface2; else -> Color.Transparent }, motionTween(150),
                    )
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(fill)
                            .pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon.Hand)
                            .clickable(interactionSource = source, indication = null) { onOpen(c.key) }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    ) {
                        Text(c.title, color = if (on) TextPrimary else TextSecondary, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                        Text(summary(c.key), color = TextMuted, fontSize = 10.5.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, page: String, id: String = "", content: @Composable () -> Unit) {
    // Only the open category's cards are drawn.
    if (LocalSettingsPage.current != page) return
    // Each card counts itself in, so the page assembles rather than appearing.
    val order = remember { sectionCount++ }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { sectionCount = 0 } }
    Stagger(order) {
        Card(Modifier.fillMaxWidth()) {
            Column {
                // The emblem header the answer boxes wear (7.4.0).
                EmblemHeader(sectionEmblem(title), title, Accent)
                Spacer(Modifier.height(10.dp))
                content()
            }
        }
    }
}

private var sectionCount = 0

/** The completion ring: the one figure worth drawing rather than printing. */
@Composable
private fun RateRing(percent: Int) {
    val sweep by androidx.compose.animation.core.animateFloatAsState(
        percent / 100f, androidx.compose.animation.core.tween(700), label = "rate",
    )
    val track = Surface3
    val ink = Accent
    androidx.compose.foundation.Canvas(Modifier.size(74.dp)) {
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
            width = 9f, cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawArc(track, 0f, 360f, false, style = stroke)
        drawArc(ink, -90f, 360f * sweep, false, style = stroke)
    }
}



/** Puts words on the system clipboard. */
private fun copyText(text: String) {
    runCatching { java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(text), null) }
}

/** Each settings card's emblem, by its title. */
private fun sectionEmblem(title: String): androidx.compose.ui.graphics.vector.ImageVector = when (title.lowercase()) {
    "you" -> QIcons.Person
    "look" -> QIcons.Palette
    "your day" -> QIcons.Sun
    "invitations", "calendars" -> QIcons.Event
    "notes" -> QIcons.Note
    "reminders" -> QIcons.Bell
    "quado", "plan" -> QIcons.Quado
    "your devices" -> QIcons.Person
    "security" -> QIcons.Lock
    "sync", "more options" -> QIcons.SwapVert
    "bring things in" -> QIcons.Download
    "your data" -> QIcons.Backup
    "performance" -> QIcons.Check
    "locking it" -> QIcons.Lock
    "how to use", "about" -> QIcons.Help
    else -> QIcons.Settings
}


/** The three layouts as cards with a small drawing of each (7.7.7). */
