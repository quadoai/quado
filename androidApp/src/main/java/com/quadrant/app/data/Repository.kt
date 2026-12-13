package com.quadrant.app.data

import com.quadrant.ui.*

import com.quadrant.core.data.AnimationLevel
import com.quadrant.core.data.AppPalette
import com.quadrant.core.data.Attachment
import com.quadrant.core.data.CalendarView
import com.quadrant.core.data.Event
import com.quadrant.core.data.ImageMode
import com.quadrant.core.data.Json
import com.quadrant.core.data.Note
import com.quadrant.core.data.NotesView
import com.quadrant.core.data.Purpose
import com.quadrant.core.data.QuadoQuery
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Reminder
import com.quadrant.core.data.Repeat
import com.quadrant.core.data.SavedFilter
import com.quadrant.core.data.Settings
import com.quadrant.core.data.Stats
import com.quadrant.core.data.StoredFile
import com.quadrant.core.data.Task
import com.quadrant.core.data.ThemeMode
import com.quadrant.core.data.UserCalendar
import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.security.SecureRandom
import com.quadrant.app.widget.Widgets
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

private val Context.dataStore by preferencesDataStore(name = "quadrant_store")

/**
 * Single source of truth for the app and the home screen widgets.
 * Everything is stored as JSON in DataStore so the widgets can read the
 * exact same data the app sees, with no separate sync step.
 */
class Repository(private val context: Context) {

    /** Stored lists whose change can move a reminder. */
    private val REMINDER_KEYS = setOf("tasks", "events", com.quadrant.core.data.Store.HABITS)
    /** What a widget shows; a write to anything else (what the last sync did, graves) leaves them be. */
    private val WIDGET_KEYS = setOf("tasks", "events", "notes", "calendars", com.quadrant.core.data.Store.HABITS)
    private val tasksKey = stringPreferencesKey("tasks")
    private val eventsKey = stringPreferencesKey("events")
    private val notesKey = stringPreferencesKey("notes")
    private val filesKey = stringPreferencesKey("files")
    private val foldersKey = stringPreferencesKey("folders")
    private val calendarsKey = stringPreferencesKey("calendars")
    private val statsKey = stringPreferencesKey("stats")
    private val deviceIdKey = stringPreferencesKey("device_id")
    private val confirmDeleteKey = booleanPreferencesKey("confirm_delete")
    private val seenGuideKey = booleanPreferencesKey("seen_guide")
    private val onboardedKey = booleanPreferencesKey("onboarded")
    private val userNameKey = stringPreferencesKey("user_name")
    private val userLastNameKey = stringPreferencesKey("user_last_name")
    private val themeModeKey = stringPreferencesKey("theme_mode")
    private val paletteKey = stringPreferencesKey("palette")
    private val evergreenKey = booleanPreferencesKey("evergreen_adopted")
    private val calendarViewKey = stringPreferencesKey("calendar_view")
    private val widgetCalendarViewKey = stringPreferencesKey("widget_calendar_view")
    private val notesViewKey = stringPreferencesKey("notes_view")
    private val tileLookKey = stringPreferencesKey("tile_look")
    private val seenVersionKey = stringPreferencesKey("seen_version")
    private val icsNoticeKey = booleanPreferencesKey("ics_notice")
    private val planTomorrowAtKey = stringPreferencesKey("plan_tomorrow_at")
    private val replanWatchKey = booleanPreferencesKey("replan_watch")
    private val briefCardKey = booleanPreferencesKey("brief_card")
    private val helpersOffKey = stringPreferencesKey("helpers_off")
    private val promisesSeenKey = stringPreferencesKey("promises_seen")
    private val restDaysKey = stringPreferencesKey("rest_days")
    private val carryAskedOnKey = stringPreferencesKey("carry_asked_on")
    private val focusDayKey = stringPreferencesKey("focus_day")
    private val keyVerifiedKey = stringPreferencesKey("key_verified")
    private val pendingKeyKey = stringPreferencesKey("pending_key")
    private val holidayRegionsKey = stringSetPreferencesKey("holiday_regions")
    private val defaultReminderKey = intPreferencesKey("default_reminder")
    private val notificationsKey = booleanPreferencesKey("notifications_enabled")
    private val soundKey = booleanPreferencesKey("sound_enabled")
    private val focusLengthKey = intPreferencesKey("focus_length")
    private val breakLengthKey = intPreferencesKey("break_length")
    private val focusEndAtKey = longPreferencesKey("focus_end_at")
    private val focusTaskKey = stringPreferencesKey("focus_task")
    private val widgetSelectedDateKey = stringPreferencesKey("widget_selected_date")
    private val widgetMonthOffsetKey = intPreferencesKey("widget_month_offset")
    private val uiScaleKey = androidx.datastore.preferences.core.floatPreferencesKey("ui_scale")
    private val fontKey = stringPreferencesKey("app_font")
    private val noteFontKey = stringPreferencesKey("note_font")
    /** The bar layout setting, gone in 7.7.0 (one bar now); kept only so launch can clear it. */
    private val navStyleKey = stringPreferencesKey("nav_style")
    private val navOrderKey = stringPreferencesKey("nav_order")
    private val animationsKey = stringPreferencesKey("animations")
    private val seenTutorialKey = booleanPreferencesKey("seen_tutorial")
    private val notesAutosaveKey = booleanPreferencesKey("notes_autosave")
    private val notesOpenPreviewKey = booleanPreferencesKey("notes_open_preview")
    private val notesCursorInBodyKey = booleanPreferencesKey("notes_cursor_in_body")
    private val notesScrollTopKey = booleanPreferencesKey("notes_scroll_top_on_uncheck")
    private val speechServiceKey = booleanPreferencesKey("allow_speech_service")
    private val notesDefaultColorKey = stringPreferencesKey("notes_default_color")
    private val trashKeepDaysKey = intPreferencesKey("trash_keep_days")
    private val imageModeKey = stringPreferencesKey("image_mode")
    private val matrixModeKey = stringPreferencesKey("matrix_mode")
    private val purposeKey = stringPreferencesKey("purpose")
    private val planKey = stringPreferencesKey("plan")
    private val licenceKeyPref = stringPreferencesKey("licence_key")
    private val freeWindowStartKey = longPreferencesKey("free_window_start")
    private val freeAllowanceKey = intPreferencesKey("free_allowance")
    private val freeUsedKey = intPreferencesKey("free_used")
    private val quotaPlanKey = stringPreferencesKey("quota_plan")
    private val morningSummaryKey = booleanPreferencesKey("morning_summary")
    private val morningSummaryTimeKey = stringPreferencesKey("morning_summary_time")
    /** Auto Brief's days and the week ahead (7.7.6). */
    private val autoBriefDaysKey = stringPreferencesKey("auto_brief_days")
    private val autoBriefWeekKey = booleanPreferencesKey("auto_brief_week")
    private val moreBriefsKey = stringPreferencesKey("more_briefs")
    private val habitsKey = stringPreferencesKey(com.quadrant.core.data.Store.HABITS)
    private val templatesKey = stringPreferencesKey(com.quadrant.core.data.Store.TEMPLATES)

    /**
     * Ticks over whenever Free's allowance turned something away, so the screen can say so.
     * A timestamp rather than a flag: two refusals in a row are two events.
     */
    val quotaRefusedAt = kotlinx.coroutines.flow.MutableStateFlow(0L)

    /**
     * Spends [n] of the week's allowance, or refuses.
     *
     * This is the one place the ceiling exists — every path that makes a task, an event or a
     * note goes through here, including Quado, the widgets and importing a file, so there is
     * no back door and no call site to forget.
     */
    private fun charge(prefs: MutablePreferences, n: Int): Boolean {
        val plan = com.quadrant.core.licence.Keys.planOf(prefs[licenceKeyPref].orEmpty())
        val state = com.quadrant.core.data.Quota.state(
            plan,
            prefs[quotaPlanKey].orEmpty(),
            prefs[freeWindowStartKey] ?: 0L,
            prefs[freeAllowanceKey] ?: 0,
            prefs[freeUsedKey] ?: 0,
            nowMillis(),
        )
        if (state.unlimited) return true
        if (state.left < n) {
            quotaRefusedAt.value = nowMillis()
            return false
        }
        prefs[freeWindowStartKey] = state.windowStart
        prefs[freeAllowanceKey] = state.allowance
        prefs[freeUsedKey] = state.used + n
        prefs[quotaPlanKey] = state.plan.key
        return true
    }

    /**
     * Hands [n] back to the allowance: only for things the app made and took away itself (the
     * tour's practice asks), never for an ordinary delete, which keeps its cost (see [Quota]).
     */
    suspend fun refund(n: Int) {
        if (n <= 0) return
        context.dataStore.edit { prefs -> prefs[freeUsedKey] = ((prefs[freeUsedKey] ?: 0) - n).coerceAtLeast(0) }
    }

    /**
     * Takes away everything the tour's practice asks made (7.0.3): the items, the calendar or
     * matrix copies they brought, and their cost to the allowance. Read straight from the store,
     * so an answer that only just landed is caught too. Settings they changed go back too (7.0.4).
     */
    suspend fun tidyTourPractice(made: List<com.quadrant.core.assist.Suggestion>) {
        if (made.isEmpty()) return
        com.quadrant.core.data.TourPractice.settingsBack(made).forEach { (key, was) -> applySetting(key, was) }
        val left = com.quadrant.core.data.TourPractice.leftovers(
            made, allTasks.first(), allEvents.first(), notes.first(), habits.first(),
        )
        if (left.isEmpty) return
        if (left.tasks.isNotEmpty()) deleteTasksForever(left.tasks)
        if (left.events.isNotEmpty()) deleteEventsForever(left.events)
        if (left.notes.isNotEmpty()) deleteNotesForever(left.notes)
        left.habits.forEach { deleteHabit(it) }
        refund(left.counted)
    }

    /** How many of a batch will fit, which is how imports take what they can. */
    private fun room(prefs: MutablePreferences, wanted: Int): Int {
        val plan = com.quadrant.core.licence.Keys.planOf(prefs[licenceKeyPref].orEmpty())
        val state = com.quadrant.core.data.Quota.state(
            plan,
            prefs[quotaPlanKey].orEmpty(),
            prefs[freeWindowStartKey] ?: 0L,
            prefs[freeAllowanceKey] ?: 0,
            prefs[freeUsedKey] ?: 0,
            nowMillis(),
        )
        if (state.unlimited) return wanted
        val fits = minOf(wanted, state.left)
        if (fits < wanted) quotaRefusedAt.value = nowMillis()
        if (fits > 0) {
            prefs[freeWindowStartKey] = state.windowStart
            prefs[freeAllowanceKey] = state.allowance
            prefs[freeUsedKey] = state.used + fits
            prefs[quotaPlanKey] = state.plan.key
        }
        return fits
    }

    /**
     * The tour's own props. They are made and unmade inside a minute, so they are written
     * straight past the allowance — being shown how the app works should not cost a week's
     * worth of it.
     */
    suspend fun addDemo(
        tasks: List<Task> = emptyList(),
        events: List<Event> = emptyList(),
        notes: List<Note> = emptyList(),
    ) = edit(Widgets.MATRIX, Widgets.TODO, Widgets.CALENDAR, Widgets.NOTES, Widgets.ASSISTANT) { prefs ->
        // The props carry fixed ids, and a tour step can be shown twice — stepping back and
        // forward, or replaying it — so anything already here is skipped. Two items with one
        // id is not a cosmetic problem: a LazyColumn keyed by id throws and takes the app with
        // it, which is exactly what happened in 6.6.0.
        val haveTasks = Json.decodeTasks(prefs[tasksKey])
        val haveEvents = Json.decodeEvents(prefs[eventsKey])
        val haveNotes = Json.decodeNotes(prefs[notesKey])
        val newTasks = tasks.filter { t -> haveTasks.none { it.id == t.id } }
        val newEvents = events.filter { e -> haveEvents.none { it.id == e.id } }
        val newNotes = notes.filter { n -> haveNotes.none { it.id == n.id } }
        if (newTasks.isNotEmpty()) prefs[tasksKey] = Json.encodeTasks(haveTasks + newTasks)
        if (newEvents.isNotEmpty()) prefs[eventsKey] = Json.encodeEvents(haveEvents + newEvents)
        if (newNotes.isNotEmpty()) prefs[notesKey] = Json.encodeNotes(newNotes + haveNotes)
    }

    /**
     * Throws away any second copy of an id, keeping the first.
     *
     * Compose keys its lists by id and throws if one appears twice, which crashes the app
     * while it draws — before anything can be fixed from inside it. This runs at launch so a
     * store that has somehow acquired a duplicate heals itself instead of bricking the app.
     */
    suspend fun repairDuplicates() {
        context.dataStore.edit { prefs ->
            // Evergreen (2026-11-23): an install still on the old default accent moves to the brand's
            // once. Anyone who picks Slate afterwards keeps it.
            if (prefs[evergreenKey] != true) {
                if ((prefs[paletteKey] ?: AppPalette.SLATE.key) == AppPalette.SLATE.key) prefs[paletteKey] = AppPalette.EVERGREEN.key
                prefs[evergreenKey] = true
            }
            // The old bar layout choice (Settings in the middle) went in 7.7.0: nothing reads it now.
            if (navStyleKey in prefs) prefs.remove(navStyleKey)
            val tasks = Json.decodeTasks(prefs[tasksKey])
            val events = Json.decodeEvents(prefs[eventsKey])
            val notes = Json.decodeNotes(prefs[notesKey])
            val files = Json.decodeFiles(prefs[filesKey])
            val cleanTasks = tasks.distinctBy { it.id }
            val cleanEvents = events.distinctBy { it.id }
            val cleanNotes = notes.distinctBy { it.id }
            val cleanFiles = files.distinctBy { it.id }
            if (cleanTasks.size != tasks.size) prefs[tasksKey] = Json.encodeTasks(cleanTasks)
            if (cleanEvents.size != events.size) prefs[eventsKey] = Json.encodeEvents(cleanEvents)
            if (cleanNotes.size != notes.size) prefs[notesKey] = Json.encodeNotes(cleanNotes)
            if (cleanFiles.size != files.size) prefs[filesKey] = Json.encodeFiles(cleanFiles)
        }
    }

    /** What Free has left right now, for the screens that show it. */
    suspend fun quotaNow(): com.quadrant.core.data.Quota.State {
        return com.quadrant.core.data.Quota.of(settingsNow())
    }
    private val savedFiltersKey = stringPreferencesKey("saved_filters")
    private val quadoProfileKey = stringPreferencesKey("quado_profile")
    private val quadoHistoryKey = stringPreferencesKey("quado_history")
    private val backupEncryptKey = booleanPreferencesKey("backup_encrypt")
    private val backupIncludeSettingsKey = booleanPreferencesKey("backup_include_settings")
    private val appLockKey = booleanPreferencesKey("app_lock")
    private val lanEnabledKey = booleanPreferencesKey("lan_enabled")
    private val lanCodeKey = stringPreferencesKey("lan_code")
    private val lanPinKey = stringPreferencesKey("lan_pin")
    private val userIdKey = stringPreferencesKey("user_id")
    private val tailorAllowedKey = booleanPreferencesKey("tailor_allowed")
    private val dayStartKey = stringPreferencesKey("day_start")
    private val dayEndKey = stringPreferencesKey("day_end")
    private val lanTrustedKey = stringSetPreferencesKey("lan_trusted")
    private val deviceNameKey = stringPreferencesKey("device_name")
    private val syncEnabledKey = booleanPreferencesKey("sync_enabled")
    private val syncUrlKey = stringPreferencesKey("sync_url")
    private val syncCloudKey = booleanPreferencesKey("sync_cloud")
    private val syncKindsKey = stringPreferencesKey("sync_kinds")
    private val syncSinceKey = longPreferencesKey("sync_since")
    private val syncUserKey = stringPreferencesKey("sync_user")
    private val syncPasswordKey = stringPreferencesKey("sync_password")
    private val syncFolderKey = stringPreferencesKey("sync_folder")
    private val syncTimeoutKey = intPreferencesKey("sync_timeout")
    private val syncOnStartKey = booleanPreferencesKey("sync_on_start")
    private val syncOnChangeKey = booleanPreferencesKey("sync_on_change")
    private val syncWifiOnlyKey = booleanPreferencesKey("sync_wifi_only")
    private val readNotificationsKey = booleanPreferencesKey("read_notifications")
    private val phoneCalendarsKey = booleanPreferencesKey("phone_calendars")
    private val syncEveryKey = intPreferencesKey("sync_every_minutes")

    // Live items only. Everything downstream (screens, widgets, reminders, the assistant)
    // reads these, so the trash is invisible everywhere except the trash itself.
    //
    // Each list is parsed once per change of *its own* stored text and shared from there
    // (see [Decoded]). Before that, every flow re-parsed the whole database on every write —
    // with a couple of thousand items that was most of a second of work per keystroke.
    private val allTasks: Flow<List<Task>> = context.dataStore.data.map { it[tasksKey] }.distinctUntilChanged().map { Decoded.tasks(it) }.flowOn(Dispatchers.Default)
    private val allEvents: Flow<List<Event>> = context.dataStore.data.map { it[eventsKey] }.distinctUntilChanged().map { Decoded.events(it) }.flowOn(Dispatchers.Default)
    val tasks: Flow<List<Task>> = allTasks.map { list -> list.filter { t -> !t.inTrash } }
    val events: Flow<List<Event>> = allEvents.map { list -> list.filter { e -> !e.inTrash } }
    val trashedTasks: Flow<List<Task>> = allTasks.map { list -> list.filter { t -> t.inTrash } }
    val trashedEvents: Flow<List<Event>> = allEvents.map { list -> list.filter { e -> e.inTrash } }
    val notes: Flow<List<Note>> = context.dataStore.data.map { it[notesKey] }.distinctUntilChanged().map { Decoded.notes(it) }.flowOn(Dispatchers.Default)
    val calendars: Flow<List<UserCalendar>> = context.dataStore.data.map { it[calendarsKey] }.distinctUntilChanged().map { Decoded.calendars(it) }.flowOn(Dispatchers.Default)
    val stats: Flow<Stats> = context.dataStore.data.map { it[statsKey] }.distinctUntilChanged().map { Json.decodeStats(it) }.flowOn(Dispatchers.Default)
    val settings: Flow<Settings> = context.dataStore.data.map { p ->
        Settings(
            deviceId = p[deviceIdKey].orEmpty(),
            confirmDelete = p[confirmDeleteKey] ?: true,
            readNotifications = p[readNotificationsKey] ?: false,
            phoneCalendars = p[phoneCalendarsKey] ?: false,
            seenGuide = p[seenGuideKey] ?: false,
            onboarded = p[onboardedKey] ?: false,
            userName = p[userNameKey].orEmpty(),
            userLastName = p[userLastNameKey].orEmpty(),
            themeMode = p[themeModeKey] ?: ThemeMode.SYSTEM.key,
            palette = p[paletteKey] ?: AppPalette.EVERGREEN.key,
            calendarView = p[calendarViewKey] ?: CalendarView.AGENDA.key,
            widgetCalendarView = p[widgetCalendarViewKey] ?: CalendarView.AGENDA.key,
            notesView = p[notesViewKey] ?: NotesView.BOXES.key,
            tileLook = p[tileLookKey] ?: com.quadrant.core.data.TileLook.QUADO.key,
            seenVersion = p[seenVersionKey].orEmpty(),
            icsNotice = p[icsNoticeKey] ?: true,
            planTomorrowAt = p[planTomorrowAtKey].orEmpty(),
            replanWatch = p[replanWatchKey] ?: true,
            briefCard = p[briefCardKey] ?: true,
            helpersOff = p[helpersOffKey] ?: "",
            promisesSeen = p[promisesSeenKey] ?: "",
            restDays = p[restDaysKey] ?: "",
            carryAskedOn = p[carryAskedOnKey] ?: "",
            focusDay = p[focusDayKey] ?: "",
            keyVerified = p[keyVerifiedKey] ?: "",
            pendingKey = p[pendingKeyKey] ?: "",
            holidayRegions = p[holidayRegionsKey].orEmpty(),
            defaultReminderMin = p[defaultReminderKey] ?: Reminder.NONE,
            notificationsEnabled = p[notificationsKey] ?: true,
            soundEnabled = p[soundKey] ?: true,
            focusLengthMin = p[focusLengthKey] ?: 25,
            breakLengthMin = p[breakLengthKey] ?: 5,
            focusEndAt = p[focusEndAtKey] ?: 0L,
            focusTaskId = p[focusTaskKey].orEmpty(),
            widgetSelectedDate = p[widgetSelectedDateKey].orEmpty(),
            widgetMonthOffset = p[widgetMonthOffsetKey] ?: 0,
            uiScale = (p[uiScaleKey] ?: 1f).coerceIn(1f, 1.5f),
            font = p[fontKey] ?: com.quadrant.core.data.AppFont.QUADRANT.key,
            noteFont = p[noteFontKey].orEmpty(),
            navOrder = p[navOrderKey].orEmpty(),
            animations = p[animationsKey] ?: AnimationLevel.FULL.key,
            seenTutorial = p[seenTutorialKey] ?: false,
            notesAutosave = p[notesAutosaveKey] ?: true,
            notesOpenPreview = p[notesOpenPreviewKey] ?: true,
            notesCursorInBody = p[notesCursorInBodyKey] ?: true,
            notesScrollTopOnUncheck = p[notesScrollTopKey] ?: false,
            allowSpeechService = p[speechServiceKey] ?: false,
            notesDefaultColor = p[notesDefaultColorKey].orEmpty(),
            trashKeepDays = p[trashKeepDaysKey] ?: 30,
            imageMode = p[imageModeKey] ?: ImageMode.COMPRESSED.key,
            matrixMode = p[matrixModeKey] ?: "matrix",
            purpose = p[purposeKey] ?: Purpose.GENERAL.key,
            // Everything is open while the app is in development; the store decides later.
            plan = com.quadrant.core.licence.Keys.planOf(p[licenceKeyPref].orEmpty()).key,
            licenceKey = p[licenceKeyPref].orEmpty(),
            folders = p[foldersKey].orEmpty().split('\n').map { it.trim() }.filter { it.isNotBlank() },
            freeWindowStart = p[freeWindowStartKey] ?: 0L,
            freeAllowance = p[freeAllowanceKey] ?: 0,
            freeUsed = p[freeUsedKey] ?: 0,
            quotaPlan = p[quotaPlanKey].orEmpty(),
            savedFilters = SavedFilter.decodeList(p[savedFiltersKey]),
            quadoProfile = p[quadoProfileKey] ?: "",
            quadoHistory = QuadoQuery.decodeList(p[quadoHistoryKey]),
            backupEncrypt = p[backupEncryptKey] ?: false,
            backupIncludeSettings = p[backupIncludeSettingsKey] ?: true,
            appLock = p[appLockKey] ?: false,
            lanEnabled = p[lanEnabledKey] ?: false,
            lanCode = p[lanCodeKey].orEmpty(),
            lanPin = p[lanPinKey].orEmpty(),
            userId = p[userIdKey].orEmpty(),
            tailorAllowed = p[tailorAllowedKey] ?: false,
            dayStart = p[dayStartKey] ?: "08:00",
            dayEnd = p[dayEndKey] ?: "21:00",
            lanTrusted = p[lanTrustedKey].orEmpty(),
            deviceName = p[deviceNameKey].orEmpty(),
            syncEnabled = p[syncEnabledKey] ?: false,
            syncUrl = p[syncUrlKey].orEmpty(),
            // Before 7.9 every server round went to the person's own address: keep it there.
            syncCloud = p[syncCloudKey] ?: p[syncUrlKey].isNullOrBlank(),
            syncKinds = p[syncKindsKey].orEmpty(),
            syncSince = p[syncSinceKey] ?: 0L,
            syncUser = p[syncUserKey].orEmpty(),
            syncPassword = p[syncPasswordKey].orEmpty(),
            syncFolder = p[syncFolderKey] ?: "quadrant",
            syncTimeoutSeconds = p[syncTimeoutKey] ?: 8,
            syncOnStart = p[syncOnStartKey] ?: true,
            syncOnChange = p[syncOnChangeKey] ?: true,
            syncWifiOnly = p[syncWifiOnlyKey] ?: false,
            syncEveryMinutes = p[syncEveryKey] ?: 0,
            morningSummary = p[morningSummaryKey] ?: false,
            morningSummaryTime = p[morningSummaryTimeKey] ?: "07:30",
            autoBriefDays = p[autoBriefDaysKey].orEmpty(),
            autoBriefWeek = p[autoBriefWeekKey] ?: true,
            moreBriefs = p[moreBriefsKey].orEmpty(),
        )
    }

    // ---- Habits and templates (kept in the shared shape, so the desktop reads them as-is) ----

    /** The shared view of this store: habits, templates and the rest, the desktop's way. */
    val shared: com.quadrant.core.data.Content by lazy { com.quadrant.core.data.Content(asStore()) }
    val habits: Flow<List<com.quadrant.core.data.Habit>> get() = shared.habits
    suspend fun habitsNow(): List<com.quadrant.core.data.Habit> = shared.habitsNow()
    val templates: Flow<List<com.quadrant.core.data.Template>> get() = shared.templates

    suspend fun saveHabit(h: com.quadrant.core.data.Habit) { shared.saveHabit(h); afterHabits() }
    suspend fun toggleHabit(id: String, day: LocalDate = LocalDate.now()) { shared.toggleHabit(id, day); afterHabits() }
    /** Ticks [id] for [day] in one write, never unticks: a notification's Done tapped twice stays done. */
    suspend fun setHabitDone(id: String, day: LocalDate = LocalDate.now()) {
        val key = day.toString()
        asStore().update(com.quadrant.core.data.Store.HABITS) { raw ->
            com.quadrant.core.data.ExtrasJson.encodeHabits(com.quadrant.core.data.ExtrasJson.decodeHabits(raw).map { h ->
                if (h.id != id || key in h.done) h else h.copy(done = (h.done + key).takeLast(2000), updatedAt = nowMillis())
            })
        }
        afterHabits()
    }
    suspend fun deleteHabit(id: String) { shared.deleteHabit(id); afterHabits() }
    private suspend fun afterHabits() {
        com.quadrant.app.widget.refreshWidgets(context, Widgets.ALL)
        com.quadrant.app.notify.Reminders.reschedule(context, this)
    }

    /** Uses a template the way everything else is made here: counted, stamped, reminded. */
    suspend fun useTemplate(t: com.quadrant.core.data.Template, day: LocalDate = LocalDate.now()): String {
        return if (t.isNote) { addNotes(listOf(t.noteFor(day))); "“${t.name}” is a new note" }
        else { t.tasksFor(day).forEach { addTask(it) }; "${t.tasks.size} task${if (t.tasks.size == 1) "" else "s"} from “${t.name}”" }
    }

    suspend fun setMorningSummary(on: Boolean, time: String? = null) = edit(reminders = true) { p ->
        p[morningSummaryKey] = on
        time?.let { p[morningSummaryTimeKey] = it }
    }

    /** Which days Auto Brief comes on ("" every day); picking days turns it on (7.7.6). */
    suspend fun setAutoBriefDays(days: String) = edit(reminders = true) { p ->
        p[morningSummaryKey] = true
        p[autoBriefDaysKey] = days
    }

    suspend fun setAutoBriefWeek(on: Boolean) = context.dataStore.edit { it[autoBriefWeekKey] = on }

    /** The briefs beside the first ([com.quadrant.core.data.AutoBrief.moreKey]); a new one turns Auto Brief on (7.18.1). */
    suspend fun setMoreBriefs(key: String) = edit(reminders = true) { p ->
        if (key.isNotBlank()) p[morningSummaryKey] = true
        p[moreBriefsKey] = key
    }

    /** One setting by the shared name Quado uses, written through the setter that owns it. */
    suspend fun applySetting(key: String, value: String) {
        when (key) {
            "themeMode" -> setThemeMode(ThemeMode.fromKey(value))
            "palette" -> setPalette(AppPalette.fromKey(value))
            "font" -> setFont(com.quadrant.core.data.AppFont.fromKey(value))
            "noteFont" -> setNoteFont(if (value.isBlank()) null else com.quadrant.core.data.AppFont.fromKey(value))
            "uiScale" -> value.toFloatOrNull()?.let { setUiScale(it) }
            "animations" -> setAnimations(AnimationLevel.fromKey(value))
            "soundEnabled" -> setSoundEnabled(value.toBoolean())
            "notificationsEnabled" -> setNotificationsEnabled(value.toBoolean())
            "defaultReminderMin" -> value.toIntOrNull()?.let { setDefaultReminder(it) }
            "calendarView" -> setCalendarView(CalendarView.fromKey(value))
            "notesView" -> setNotesView(NotesView.fromKey(value))
            "tileLook" -> setTileLook(com.quadrant.core.data.TileLook.fromKey(value))
            "icsNotice" -> setIcsNotice(value.toBoolean())
            "planTomorrowAt" -> setPlanTomorrowAt(value)
            "replanWatch" -> setReplanWatch(value.toBoolean())
            "briefCard" -> setBriefCard(value.toBoolean())
            "helpersOff" -> setHelpersOff(value)
            "promisesSeen" -> context.dataStore.edit { it[promisesSeenKey] = value }
            "restDays" -> context.dataStore.edit { it[restDaysKey] = value }
            "carryAskedOn" -> context.dataStore.edit { it[carryAskedOnKey] = value }
            "focusDay" -> context.dataStore.edit { it[focusDayKey] = value }
            "keyVerified" -> context.dataStore.edit { it[keyVerifiedKey] = value }
            "pendingKey" -> context.dataStore.edit { it[pendingKeyKey] = value }
            "matrixMode" -> setMatrixMode(value)
            "focusLengthMin" -> value.toIntOrNull()?.let { setFocusLengths(it, settingsNow().breakLengthMin) }
            "breakLengthMin" -> value.toIntOrNull()?.let { setFocusLengths(settingsNow().focusLengthMin, it) }
            "confirmDelete" -> setConfirmDelete(value.toBoolean())
            "notesAutosave" -> setNotesAutosave(value.toBoolean())
            "trashKeepDays" -> value.toIntOrNull()?.let { setTrashKeepDays(it) }
            "purpose" -> applyPurpose(Purpose.fromKey(value))
            "userName" -> setUserName(value)
            "appLock" -> setAppLock(value.toBoolean())
            "lanEnabled" -> setLan(enabled = value.toBoolean())
            "backupEncrypt" -> setBackupEncrypt(value.toBoolean())
            "morningSummary" -> setMorningSummary(value.toBoolean())
            "morningSummaryTime" -> setMorningSummary(true, value)
            "autoBriefDays" -> setAutoBriefDays(value)
            "autoBriefWeek" -> setAutoBriefWeek(value.toBoolean())
            "moreBriefs" -> setMoreBriefs(value)
            "morningSummaryPlan" -> if (value == "off") setMorningSummary(false) else setMorningSummary(true, value)
            // Quado's tailoring (7.0.0).
            "quadoProfile" -> setQuadoProfile(value)
            "dayStart" -> setWorkingDay(start = value)
            "dayEnd" -> setWorkingDay(end = value)
            "tailorAllowed" -> setTailorAllowed(value.toBoolean())
        }
    }

    /** Clears every task, event and note (and their attachments). Settings are left alone. */
    suspend fun deleteAllContent() {
        val prefsNow = context.dataStore.data.first()
        val noteIds = Json.decodeNotes(prefsNow[notesKey]).map { it.id }
        // Graves first, or the next sync brings every one of them back.
        bury((noteIds + Json.decodeTasks(prefsNow[tasksKey]).map { it.id } + Json.decodeEvents(prefsNow[eventsKey]).map { it.id }).toSet())
        edit(*Widgets.ALL.toTypedArray(), reminders = true) { prefs ->
            prefs[tasksKey] = "[]"; prefs[eventsKey] = "[]"; prefs[notesKey] = "[]"
        }
        noteIds.forEach { runCatching { Attachments.deleteAll(context, it) } }
        Json.decodeTasks(prefsNow[tasksKey]).forEach { runCatching { Attachments.deleteAll(context, it.filesKey) } }
    }

    suspend fun tasksNow(): List<Task> = tasks.first()
    suspend fun eventsNow(): List<Event> = events.first()
    suspend fun notesNow(): List<Note> = notes.first()
    suspend fun calendarsNow(): List<UserCalendar> = calendars.first()
    suspend fun settingsNow(): Settings = settings.first()

    // ---- Tasks ----

    suspend fun addTask(
        text: String,
        quadrant: String,
        description: String = "",
        color: String = "",
        dueDate: String = "",
    ): Task {
        val task = Task(text = text, quadrant = quadrant, description = description, color = color, dueDate = dueDate)
        addTask(task)
        return task
    }

    /** Adds a fully-formed task (the editor builds these). */
    suspend fun addTask(task: Task) = edit(Widgets.MATRIX, Widgets.TODO, Widgets.CALENDAR, Widgets.ASSISTANT, reminders = true) { prefs ->
        if (!charge(prefs, 1)) return@edit
        prefs[tasksKey] = Json.encodeTasks(Json.decodeTasks(prefs[tasksKey]) + task)
        bumpStats(prefs) { it.copy(tasksCreated = it.tasksCreated + 1) }
    }

    suspend fun updateTask(task: Task) = edit(Widgets.MATRIX, Widgets.TODO, Widgets.CALENDAR, Widgets.ASSISTANT, reminders = true) { prefs ->
        prefs[tasksKey] = Json.encodeTasks(Json.decodeTasks(prefs[tasksKey]).map { if (it.id == task.id) task else it })
        bumpStats(prefs) { it }
    }

    /** Ticks one step of a task inside the one edit, so two quick ticks can't undo each other. */
    suspend fun toggleStep(id: String, index: Int) = edit(Widgets.MATRIX, Widgets.TODO, Widgets.ASSISTANT) { prefs ->
        prefs[tasksKey] = Json.encodeTasks(Json.decodeTasks(prefs[tasksKey]).map { t ->
            if (t.id != id || index !in t.subtasks.indices) t
            else t.copy(subtasks = t.subtasks.mapIndexed { j, s -> if (j == index) s.copy(done = !s.done) else s }, updatedAt = nowMillis())
        })
    }

    /** Flips [id]; with [to], sets it in the same write instead (already there: nothing changes). */
    suspend fun toggleTask(id: String, to: Boolean? = null) = edit(Widgets.MATRIX, Widgets.TODO, Widgets.CALENDAR, Widgets.ASSISTANT, reminders = true) { prefs ->
        val list = Json.decodeTasks(prefs[tasksKey])
        val target = list.firstOrNull { it.id == id } ?: return@edit
        val nowDone = to ?: !target.done
        if (nowDone == target.done) return@edit
        prefs[tasksKey] = Json.encodeTasks(list.map {
            if (it.id == id) it.copy(done = nowDone, completedAt = if (nowDone) nowMillis() else 0L) else it
        })
        // Ticking counts one finish; un-ticking (Undo, Restore) takes it back, so a mis-tap
        // or a restored task never counts twice.
        if (nowDone && target.completedAt == 0L) {
            bumpStats(prefs) { s ->
                val byQ = s.completedByQuadrant.toMutableMap()
                byQ[target.quadrant] = (byQ[target.quadrant] ?: 0) + 1
                s.copy(tasksCompleted = s.tasksCompleted + 1, completedByQuadrant = byQ)
            }
        } else if (!nowDone && target.completedAt > 0L) {
            bumpStats(prefs) { s ->
                val byQ = s.completedByQuadrant.toMutableMap()
                byQ[target.quadrant] = ((byQ[target.quadrant] ?: 0) - 1).coerceAtLeast(0)
                s.copy(tasksCompleted = (s.tasksCompleted - 1).coerceAtLeast(0), completedByQuadrant = byQ)
            }
        } else {
            bumpStats(prefs) { it }
        }
    }

    // ---- Undo ----
    // Each restore puts the item back as it was, minus any link to a partner that may be
    // gone too; a fresh link is one tap away in the editor.

    suspend fun restoreTask(task: Task) {
        val present = notesSafeTasks().any { it.id == task.id }
        if (present) untrashTasks(setOf(task.id))
        else edit(Widgets.MATRIX, Widgets.TODO, Widgets.CALENDAR, Widgets.ASSISTANT, reminders = true) { prefs ->
            prefs[tasksKey] = Json.encodeTasks(Json.decodeTasks(prefs[tasksKey]) + task.copy(linkedEventId = "", trashedAt = 0L))
        }
    }

    suspend fun restoreEvent(event: Event) {
        val present = Json.decodeEvents(context.dataStore.data.first()[eventsKey]).any { it.id == event.id }
        if (present) untrashEvents(setOf(event.id))
        else edit(Widgets.MATRIX, Widgets.TODO, Widgets.CALENDAR, Widgets.ASSISTANT, reminders = true) { prefs ->
            prefs[eventsKey] = Json.encodeEvents(Json.decodeEvents(prefs[eventsKey]) + event.copy(linkedTaskId = "", trashedAt = 0L))
        }
    }

    suspend fun restoreNote(note: Note) = mutateNotes { list ->
        if (list.any { it.id == note.id }) list.map { if (it.id == note.id) it.copy(trashedAt = 0L) else it }
        else list + note.copy(trashedAt = 0L)
    }

    /** Carries out one of the assistant's actions on an existing item. Returns a banner line. */
    suspend fun perform(action: com.quadrant.core.assist.Suggestion): String {
        // Quado must not report success it cannot deliver: if the week's allowance will not
        // cover what this suggestion makes, say so before anything is written.
        val makes = com.quadrant.core.data.Quota.makes(action)
        if (makes > 0) {
            val room = quotaNow()
            if (!room.unlimited && room.left < makes) {
                quotaRefusedAt.value = nowMillis()
                return room.refusal
            }
        }
        return performNow(action)
    }

    private suspend fun performNow(action: com.quadrant.core.assist.Suggestion): String = when (action) {
        is com.quadrant.core.assist.Suggestion.NewTask -> { saveTaskWithCalendar(action.task, action.linkCalendar); "Added to ${com.quadrant.core.data.boxName(action.task.quadrant)}" }
        // "Put that on the calendar too" — the task keeps an event in step with it.
        is com.quadrant.core.assist.Suggestion.LinkTaskToCalendar -> {
            val current = tasks.first().firstOrNull { it.id == action.task.id } ?: action.task
            saveTaskWithCalendar(current, linkToCalendar = true)
            "“${current.text}” is on the calendar too"
        }
        is com.quadrant.core.assist.Suggestion.NewEvent -> { saveEventWithTask(action.event, action.quadrant != null, action.quadrant?.id ?: Quadrant.SCHEDULE.id); "Event added" }
        is com.quadrant.core.assist.Suggestion.CompleteTask -> { if (!action.task.done) toggleTask(action.task.id); "Done: ${action.task.text}" }
        is com.quadrant.core.assist.Suggestion.DeleteTask -> { deleteTask(action.task.id); "Task deleted" }
        is com.quadrant.core.assist.Suggestion.DeleteEvent -> { deleteEvent(action.event.id); "Event deleted" }
        is com.quadrant.core.assist.Suggestion.NewNote -> { addNotes(listOf(action.note)); "Note added" }
        is com.quadrant.core.assist.Suggestion.DeleteNote -> { deleteNote(action.note.id); "Note moved to trash" }
        is com.quadrant.core.assist.Suggestion.MoveTask -> { moveTask(action.task.id, action.quadrant.id); "Moved to ${action.quadrant.title}" }
        is com.quadrant.core.assist.Suggestion.LinkEventToMatrix -> {
            saveEventWithTask(action.event, linkToMatrix = true, quadrant = action.quadrant.id)
            "\u201c${action.event.title}\u201d is in ${action.quadrant.title}"
        }
        is com.quadrant.core.assist.Suggestion.RescheduleTask -> {
            // Through reviseTask, so a task on the calendar takes its event along (7.6.9).
            reviseTask(action.task.copy(dueDate = action.date.toString(), dueTime = action.time?.toString()?.take(5) ?: action.task.dueTime))
            "Rescheduled"
        }
        is com.quadrant.core.assist.Suggestion.RescheduleEvent -> {
            updateEvent(action.event.copy(date = action.date.toString(), time = action.time?.toString()?.take(5) ?: action.event.time))
            "Event moved"
        }
        // Plan my day: the same as dragging the task onto the hour.
        is com.quadrant.core.assist.Suggestion.BlockTask -> {
            val now = tasks.first().firstOrNull { it.id == action.task.id } ?: action.task
            saveTaskWithCalendar(now.copy(dueDate = action.date.toString(), dueTime = action.time.toString().take(5), durationMin = action.minutes), linkToCalendar = true)
            "Blocked for ${com.quadrant.core.time.Dates.timeShort(action.time.toString())}"
        }
        is com.quadrant.core.assist.Suggestion.UpdateTask -> { reviseTask(action.after); "Updated" }
        is com.quadrant.core.assist.Suggestion.UpdateEvent -> { reviseEvent(action.after); "Updated" }
        // The whole note: Quado may pin, file, colour or archive it as well as change its words.
        is com.quadrant.core.assist.Suggestion.UpdateNote -> { putNote(action.after); "Note updated" }
        is com.quadrant.core.assist.Suggestion.ChangeSetting -> { applySetting(action.change.key, action.change.value); action.change.said }
        is com.quadrant.core.assist.Suggestion.OpenPlace -> "Opened ${action.place.label}"
        is com.quadrant.core.assist.Suggestion.NewHabit -> { saveHabit(action.habit); "Habit added" }
        is com.quadrant.core.assist.Suggestion.NewGoal -> { com.quadrant.core.data.Content(asStore()).saveGoal(action.goal); "Goal set" }
        is com.quadrant.core.assist.Suggestion.TickHabit -> { toggleHabit(action.habit.id, action.day); "“${action.habit.title}” ticked" }
        is com.quadrant.core.assist.Suggestion.UseTemplate -> {
            action.note?.let { addNotes(listOf(it)) }
            action.tasks.forEach { addTask(it) }
            "Used “${action.template.name}”"
        }
    }

    // ---- recurring series ----

    /** Drops the given occurrence dates from a series ("delete just this one" / "these"). */
    suspend fun skipOccurrences(id: String, dates: Set<String>) = mutateEvents { list ->
        list.map { if (it.id == id) it.copy(skipDates = (it.skipSet + dates).sorted().joinToString(",")) else it }
    }

    /** Ends a series before [date] ("this and everything after"). Deletes it if nothing would remain. */
    suspend fun endSeriesBefore(id: String, date: String) {
        val ev = events.first().firstOrNull { it.id == id } ?: return
        if (date <= ev.date) { deleteEvent(id); return }
        val last = kotlinx.datetime.LocalDate.parse(date).minusDays(1).toString()
        updateEvent(ev.copy(repeatUntil = last, repeatCount = 0))
    }

    /**
     * Moves one thing later. A one-off task or event simply gets the new date/time; one
     * occurrence of a series is skipped and a single copy is placed at the new date.
     */
    suspend fun delayTask(id: String, date: String, time: String? = null) {
        // One on the calendar takes its event along (7.6.9).
        val t = tasks.first().firstOrNull { it.id == id } ?: return
        reviseTask(t.copy(dueDate = date, dueTime = time ?: t.dueTime))
    }

    suspend fun delayEvent(ev: Event, occurrenceDate: String, date: String, time: String? = null) {
        val stored = events.first().firstOrNull { it.id == ev.id } ?: return
        if (Repeat.fromKey(stored.repeat) == Repeat.NONE) {
            updateEvent(stored.copy(date = date, time = time ?: stored.time))
        } else {
            skipOccurrences(stored.id, setOf(occurrenceDate))
            // Moving one occurrence of a series is not a new thing — the series was already
            // made once — so it is placed rather than added.
            placeEvent(stored.copy(id = java.util.UUID.randomUUID().toString(), date = date, time = time ?: stored.time,
                repeat = Repeat.NONE.key, repeatEvery = 1, repeatDays = "", repeatUntil = "", repeatCount = 0, skipDates = "", linkedTaskId = ""))
        }
    }

    /** A task changed by Quado: its calendar copy, if it has one, keeps step with it. */
    private suspend fun reviseTask(task: Task) =
        if (task.linkedEventId.isNotBlank() && task.dueDate.isNotBlank()) saveTaskWithCalendar(task, linkToCalendar = true) else updateTask(task)

    /** An event changed by Quado: its task in the matrix, if it has one, keeps step with it. */
    private suspend fun reviseEvent(event: Event) =
        if (event.linkedTaskId.isNotBlank()) saveEventWithTask(event, linkToMatrix = true, quadrant = Quadrant.SCHEDULE.id) else updateEvent(event)

    /**
     * Takes back something the assistant added a moment ago. A just-created item leaves no
     * trace — it never belonged in the trash — while an action is reversed in place.
     */
    suspend fun undo(action: com.quadrant.core.assist.Suggestion) {
        when (action) {
            is com.quadrant.core.assist.Suggestion.UpdateNote -> putNote(action.before)
            // By id: the proposal carries the very object that was saved. Matching on the words
            // instead would delete an older namesake the person still wants.
            is com.quadrant.core.assist.Suggestion.NewTask -> {
                val t = tasks.first().firstOrNull { it.id == action.task.id } ?: return
                if (t.linkedEventId.isNotBlank()) deleteEventsForever(setOf(t.linkedEventId))
                deleteTasksForever(setOf(t.id))
            }
            is com.quadrant.core.assist.Suggestion.NewEvent -> {
                val e = events.first().firstOrNull { it.id == action.event.id } ?: return
                if (e.linkedTaskId.isNotBlank()) deleteTasksForever(setOf(e.linkedTaskId))
                deleteEventsForever(setOf(e.id))
            }
            is com.quadrant.core.assist.Suggestion.LinkTaskToCalendar -> {
                val t = tasks.first().firstOrNull { it.id == action.task.id } ?: return
                if (t.linkedEventId.isNotBlank()) deleteEventsForever(setOf(t.linkedEventId))
                updateTask(t.copy(linkedEventId = ""))
            }
            is com.quadrant.core.assist.Suggestion.NewNote -> {
                val n = notes.first().firstOrNull { it.id == action.note.id } ?: return
                deleteNotesForever(setOf(n.id))
            }
            is com.quadrant.core.assist.Suggestion.CompleteTask -> if (tasks.first().firstOrNull { it.id == action.task.id }?.done == true) toggleTask(action.task.id)
            is com.quadrant.core.assist.Suggestion.DeleteTask -> restoreTask(action.task)
            is com.quadrant.core.assist.Suggestion.DeleteEvent -> restoreEvent(action.event)
            is com.quadrant.core.assist.Suggestion.DeleteNote -> restoreNote(action.note)
            is com.quadrant.core.assist.Suggestion.MoveTask -> moveTask(action.task.id, action.task.quadrant)
            is com.quadrant.core.assist.Suggestion.LinkEventToMatrix -> {
                val e = events.first().firstOrNull { it.id == action.event.id } ?: return
                if (e.linkedTaskId.isNotBlank()) deleteTasksForever(setOf(e.linkedTaskId))
                updateEvent(e.copy(linkedTaskId = ""))
            }
            is com.quadrant.core.assist.Suggestion.RescheduleTask -> updateTask(action.task)
            is com.quadrant.core.assist.Suggestion.RescheduleEvent -> updateEvent(action.event)
            is com.quadrant.core.assist.Suggestion.BlockTask -> {
                val t = tasks.first().firstOrNull { it.id == action.task.id } ?: return
                // The event the block made goes; one the task already had keeps step with it.
                if (t.linkedEventId.isNotBlank() && action.task.linkedEventId.isBlank()) deleteEventsForever(setOf(t.linkedEventId))
                if (action.task.linkedEventId.isNotBlank()) saveTaskWithCalendar(action.task, linkToCalendar = true) else updateTask(action.task)
            }
            is com.quadrant.core.assist.Suggestion.UpdateTask -> reviseTask(action.before)
            is com.quadrant.core.assist.Suggestion.UpdateEvent -> reviseEvent(action.before)
            is com.quadrant.core.assist.Suggestion.ChangeSetting -> applySetting(action.change.key, action.change.previous)
            is com.quadrant.core.assist.Suggestion.OpenPlace -> Unit
            is com.quadrant.core.assist.Suggestion.NewHabit -> deleteHabit(action.habit.id)
            is com.quadrant.core.assist.Suggestion.NewGoal -> com.quadrant.core.data.Content(asStore()).trashGoal(action.goal.id)
            is com.quadrant.core.assist.Suggestion.TickHabit -> toggleHabit(action.habit.id, action.day)
            is com.quadrant.core.assist.Suggestion.UseTemplate -> {
                action.note?.let { deleteNotesForever(setOf(it.id)) }
                if (action.tasks.isNotEmpty()) deleteTasksForever(action.tasks.map { it.id }.toSet())
            }
        }
    }

    suspend fun moveTask(id: String, quadrant: String) = mutateTasks { list ->
        list.map { if (it.id == id) it.copy(quadrant = quadrant) else it }
    }

    /** Removes the task and, if it was mirrored to the calendar, the linked event too. */
    /** Deleting sends the task (and its calendar mirror) to the trash. */
    suspend fun deleteTask(id: String) = trashTasks(setOf(id))

    suspend fun trashTasks(ids: Set<String>) = edit(Widgets.MATRIX, Widgets.TODO, Widgets.CALENDAR, Widgets.ASSISTANT, reminders = true) { prefs ->
        val now = nowMillis()
        val list = Json.decodeTasks(prefs[tasksKey])
        val linked = list.filter { it.id in ids }.map { it.linkedEventId }.filter { it.isNotBlank() }.toSet()
        prefs[tasksKey] = Json.encodeTasks(list.map { if (it.id in ids) it.copy(trashedAt = now) else it })
        if (linked.isNotEmpty()) {
            prefs[eventsKey] = Json.encodeEvents(Json.decodeEvents(prefs[eventsKey]).map { if (it.id in linked) it.copy(trashedAt = now) else it })
        }
        bumpStats(prefs) { it }
    }

    suspend fun untrashTasks(ids: Set<String>) = edit(Widgets.MATRIX, Widgets.TODO, Widgets.CALENDAR, Widgets.ASSISTANT, reminders = true) { prefs ->
        val list = Json.decodeTasks(prefs[tasksKey])
        val linked = list.filter { it.id in ids }.map { it.linkedEventId }.filter { it.isNotBlank() }.toSet()
        prefs[tasksKey] = Json.encodeTasks(list.map { if (it.id in ids) it.copy(trashedAt = 0L) else it })
        if (linked.isNotEmpty()) {
            prefs[eventsKey] = Json.encodeEvents(Json.decodeEvents(prefs[eventsKey]).map { if (it.id in linked) it.copy(trashedAt = 0L) else it })
        }
    }

    suspend fun deleteTasksForever(ids: Set<String>) {
        mutateTasks { list -> list.filterNot { it.id in ids } }
        bury(ids)
        // Their voice notes (7.2.0) go with them.
        ids.forEach { runCatching { Attachments.deleteAll(context, "task-$it") } }
    }

    /** Completed tasks go to the trash too, so a slip is one Undo away. */
    suspend fun clearCompleted() {
        val done = notesSafeTasks().filter { it.done && !it.inTrash }.map { it.id }.toSet()
        if (done.isNotEmpty()) trashTasks(done)
    }

    private suspend fun notesSafeTasks(): List<Task> = Json.decodeTasks(context.dataStore.data.first()[tasksKey])

    /**
     * Saves a task together with its calendar mirror. When [linkToCalendar] is on the
     * event is created or updated to match the task; when off any existing mirror is removed.
     */
    suspend fun saveTaskWithCalendar(task: Task, linkToCalendar: Boolean) = edit(Widgets.MATRIX, Widgets.TODO, Widgets.CALENDAR, Widgets.ASSISTANT, reminders = true) { prefs ->
        val tasks = Json.decodeTasks(prefs[tasksKey])
        val events = Json.decodeEvents(prefs[eventsKey]).toMutableList()
        val isNew = tasks.none { it.id == task.id }
        // A task plus the calendar copy it asks for is two things, so charge for both at once.
        val mirrors = linkToCalendar && task.dueDate.isNotBlank() && events.none { it.id == task.linkedEventId }
        val owed = (if (isNew) 1 else 0) + (if (mirrors) 1 else 0)
        if (owed > 0 && !charge(prefs, owed)) return@edit
        var saved = task

        if (linkToCalendar && task.dueDate.isNotBlank()) {
            val existing = events.firstOrNull { it.id == task.linkedEventId }
            // A repeating event keeps its own days: the task names the series, it doesn't move it (7.6.10).
            val series = existing != null && Repeat.fromKey(existing.repeat) != Repeat.NONE
            val mirrored = (existing ?: Event(title = task.text, date = task.dueDate, time = task.effectiveTime)).copy(
                title = task.text, notes = task.description, color = task.color, reminderMin = task.reminderMin,
                location = task.location, linkedTaskId = task.id,
            ).let { e ->
                if (series) e else e.copy(
                    date = task.dueDate, time = task.effectiveTime, allDay = task.allDayNow,
                    durationMin = if (task.allDayNow) 24 * 60 else if (task.durationMin > 0) task.durationMin else 30,
                )
            }
            if (existing == null) {
                events += mirrored
                bumpStats(prefs) { it.copy(eventsCreated = it.eventsCreated + 1) }
            } else {
                events.replaceAll { if (it.id == mirrored.id) mirrored else it }
            }
            saved = task.copy(linkedEventId = mirrored.id)
        } else if (task.linkedEventId.isNotBlank()) {
            events.removeAll { it.id == task.linkedEventId }
            saved = task.copy(linkedEventId = "")
        }

        prefs[tasksKey] = Json.encodeTasks(if (isNew) tasks + saved else tasks.map { if (it.id == saved.id) saved else it })
        prefs[eventsKey] = Json.encodeEvents(events)
        bumpStats(prefs) { if (isNew) it.copy(tasksCreated = it.tasksCreated + 1) else it }
    }

    // ---- Events ----

    suspend fun addEvent(event: Event) = edit(Widgets.MATRIX, Widgets.TODO, Widgets.CALENDAR, Widgets.ASSISTANT, reminders = true) { prefs ->
        if (!charge(prefs, 1)) return@edit
        prefs[eventsKey] = Json.encodeEvents(Json.decodeEvents(prefs[eventsKey]) + event)
        bumpStats(prefs) { it.copy(eventsCreated = it.eventsCreated + 1) }
    }

    /**
     * Writes an event without spending the week's allowance: for the copies a repeating
     * series makes of itself when one of its occurrences is moved or split off. The series
     * was counted once, when it was made.
     */
    private suspend fun placeEvent(event: Event) = edit(Widgets.MATRIX, Widgets.TODO, Widgets.CALENDAR, Widgets.ASSISTANT, reminders = true) { prefs ->
        prefs[eventsKey] = Json.encodeEvents(Json.decodeEvents(prefs[eventsKey]) + event)
    }

    /** Adds what this week has room for (an import takes that rather than failing whole); returns how many. */
    suspend fun addEvents(newEvents: List<Event>): Int {
        var added = 0
        edit(Widgets.MATRIX, Widgets.TODO, Widgets.CALENDAR, Widgets.ASSISTANT, reminders = true) { prefs ->
            val taken = newEvents.take(room(prefs, newEvents.size))
            if (taken.isEmpty()) return@edit
            prefs[eventsKey] = Json.encodeEvents(Json.decodeEvents(prefs[eventsKey]) + taken)
            bumpStats(prefs) { it.copy(eventsCreated = it.eventsCreated + taken.size) }
            added = taken.size
        }
        return added
    }

    suspend fun updateEvent(event: Event) = edit(Widgets.MATRIX, Widgets.TODO, Widgets.CALENDAR, Widgets.ASSISTANT, reminders = true) { prefs ->
        val allEvents = Json.decodeEvents(prefs[eventsKey])
        val before = allEvents.firstOrNull { it.id == event.id }
        prefs[eventsKey] = Json.encodeEvents(allEvents.map { if (it.id == event.id) event else it })
        // Keep a mirrored task in step with its event: what changed, nothing else (7.6.10).
        if (event.linkedTaskId.isNotBlank()) {
            prefs[tasksKey] = Json.encodeTasks(Json.decodeTasks(prefs[tasksKey]).map {
                if (it.id == event.linkedTaskId) it.mirroring(event, before) else it
            })
        }
        bumpStats(prefs) { it }
    }

    /**
     * Saves an event and optionally mirrors it as a matrix task in [quadrant].
     * Returns nothing; the caller re-reads the flows.
     */
    suspend fun saveEventWithTask(event: Event, linkToMatrix: Boolean, quadrant: String) = edit(Widgets.MATRIX, Widgets.TODO, Widgets.CALENDAR, Widgets.ASSISTANT, reminders = true) { prefs ->
        val events = Json.decodeEvents(prefs[eventsKey])
        val tasks = Json.decodeTasks(prefs[tasksKey]).toMutableList()
        val isNew = events.none { it.id == event.id }
        val mirrors = linkToMatrix && tasks.none { it.id == event.linkedTaskId }
        val owed = (if (isNew) 1 else 0) + (if (mirrors) 1 else 0)
        if (owed > 0 && !charge(prefs, owed)) return@edit
        var saved = event

        if (linkToMatrix) {
            val existing = tasks.firstOrNull { it.id == event.linkedTaskId }
            val mirrored = (existing ?: Task(text = event.title, quadrant = quadrant)).mirroring(event, if (existing == null) null else events.firstOrNull { it.id == event.id }).copy(quadrant = existing?.quadrant ?: quadrant)
            if (existing == null) {
                tasks += mirrored
                bumpStats(prefs) { it.copy(tasksCreated = it.tasksCreated + 1) }
            } else {
                tasks.replaceAll { if (it.id == mirrored.id) mirrored else it }
            }
            saved = event.copy(linkedTaskId = mirrored.id)
        } else if (event.linkedTaskId.isNotBlank()) {
            tasks.replaceAll { if (it.id == event.linkedTaskId) it.copy(linkedEventId = "") else it }
            saved = event.copy(linkedTaskId = "")
        }

        prefs[eventsKey] = Json.encodeEvents(if (isNew) events + saved else events.map { if (it.id == saved.id) saved else it })
        prefs[tasksKey] = Json.encodeTasks(tasks)
        bumpStats(prefs) { if (isNew) it.copy(eventsCreated = it.eventsCreated + 1) else it }
    }

    /** Deleting sends the event to the trash; a linked task stays, unlinked. */
    suspend fun deleteEvent(id: String) = trashEvents(setOf(id))

    suspend fun trashEvents(ids: Set<String>) = edit(Widgets.MATRIX, Widgets.TODO, Widgets.CALENDAR, Widgets.ASSISTANT, reminders = true) { prefs ->
        val now = nowMillis()
        val events = Json.decodeEvents(prefs[eventsKey])
        val linkedTasks = events.filter { it.id in ids }.map { it.linkedTaskId }.filter { it.isNotBlank() }.toSet()
        prefs[eventsKey] = Json.encodeEvents(events.map { if (it.id in ids) it.copy(trashedAt = now) else it })
        if (linkedTasks.isNotEmpty()) {
            prefs[tasksKey] = Json.encodeTasks(Json.decodeTasks(prefs[tasksKey]).map { if (it.id in linkedTasks) it.copy(linkedEventId = "") else it })
        }
    }

    suspend fun untrashEvents(ids: Set<String>) = edit(Widgets.MATRIX, Widgets.TODO, Widgets.CALENDAR, Widgets.ASSISTANT, reminders = true) { prefs ->
        prefs[eventsKey] = Json.encodeEvents(Json.decodeEvents(prefs[eventsKey]).map { if (it.id in ids) it.copy(trashedAt = 0L) else it })
    }

    suspend fun deleteEventsForever(ids: Set<String>) {
        bury(ids)
        edit(Widgets.MATRIX, Widgets.TODO, Widgets.CALENDAR, Widgets.ASSISTANT, reminders = true) { prefs ->
            prefs[eventsKey] = Json.encodeEvents(Json.decodeEvents(prefs[eventsKey]).filterNot { it.id in ids })
        }
    }

    suspend fun addCalendar(name: String, color: String): UserCalendar {
        val cal = UserCalendar(name = name.trim(), color = color)
        edit(Widgets.CALENDAR) { prefs -> prefs[calendarsKey] = Json.encodeCalendars(Json.decodeCalendars(prefs[calendarsKey]) + cal) }
        return cal
    }

    suspend fun updateCalendar(cal: UserCalendar) = edit(Widgets.CALENDAR) { prefs ->
        prefs[calendarsKey] = Json.encodeCalendars(Json.decodeCalendars(prefs[calendarsKey]).map { if (it.id == cal.id) cal else it })
    }

    /** Removes the calendar; its events move back to the default calendar. */
    suspend fun deleteCalendar(id: String) = bury(setOf(id)).let { edit(Widgets.CALENDAR) { prefs ->
        prefs[calendarsKey] = Json.encodeCalendars(Json.decodeCalendars(prefs[calendarsKey]).filterNot { it.id == id })
        prefs[eventsKey] = Json.encodeEvents(Json.decodeEvents(prefs[eventsKey]).map { if (it.calendarId == id) it.copy(calendarId = "") else it })
    } }

    // ---- Notes ----

    /**
     * Creates an empty note and returns its id so the editor can open straight away.
     * An empty string means Free's allowance is spent and nothing was made.
     */
    suspend fun addNote(title: String = "", body: String = "", folder: String = ""): String {
        val color = settingsNow().notesDefaultColor
        val note = Note(title = title, body = body, color = color, folder = folder)
        var made = false
        edit(Widgets.NOTES) { prefs ->
            if (!charge(prefs, 1)) return@edit
            made = true
            prefs[notesKey] = Json.encodeNotes(listOf(note) + Json.decodeNotes(prefs[notesKey]))
            bumpStats(prefs) { it.copy(notesCreated = it.notesCreated + 1) }
        }
        return if (made) note.id else ""
    }

    /** Imported tasks, as many as the plan has room for. Returns how many went in. */
    suspend fun addTasks(newTasks: List<Task>): Int {
        var added = 0
        edit(Widgets.MATRIX, Widgets.TODO, Widgets.CALENDAR, Widgets.ASSISTANT, reminders = true) { prefs ->
            val taken = newTasks.take(room(prefs, newTasks.size))
            if (taken.isEmpty()) return@edit
            prefs[tasksKey] = Json.encodeTasks(Json.decodeTasks(prefs[tasksKey]) + taken)
            bumpStats(prefs) { it.copy(tasksCreated = it.tasksCreated + taken.size) }
            added = taken.size
        }
        return added
    }

    /** Adds what there is room for; returns how many. */
    suspend fun addNotes(newNotes: List<Note>): Int {
        var added = 0
        edit(Widgets.NOTES) { prefs ->
            val taken = newNotes.take(room(prefs, newNotes.size))
            if (taken.isEmpty()) return@edit
            prefs[notesKey] = Json.encodeNotes(taken + Json.decodeNotes(prefs[notesKey]))
            bumpStats(prefs) { it.copy(notesCreated = it.notesCreated + taken.size) }
            added = taken.size
        }
        return added
    }

    suspend fun updateNote(id: String, title: String, body: String) = mutateNotes { list ->
        list.map { if (it.id == id) it.copy(title = title, body = body, updatedAt = nowMillis()) else it }
    }

    suspend fun setNotePinned(id: String, pinned: Boolean) = mutateNotes { list ->
        list.map { if (it.id == id) it.copy(pinned = pinned) else it }
    }

    suspend fun setNoteColor(id: String, color: String) = mutateNotes { list ->
        list.map { if (it.id == id) it.copy(color = color) else it }
    }

    /**
     * Stamps an explicit order onto the notes. [orderedIds] is the list as the user
     * arranged it; anything missing keeps its place at the end.
     */
    suspend fun reorderNotes(orderedIds: List<String>) = mutateNotes { list ->
        val rank = orderedIds.withIndex().associate { (i, id) -> id to i }
        list.map { n -> n.copy(sortIndex = rank[n.id] ?: (orderedIds.size + 1)) }
    }

    /** Deleting sends a note to the trash; it is removed for good after [Settings.trashKeepDays]. */
    suspend fun deleteNote(id: String) = trashNotes(setOf(id))

    suspend fun trashNotes(ids: Set<String>) = mutateNotes { list ->
        val now = nowMillis()
        list.map { if (it.id in ids) it.copy(trashedAt = now, pinned = false) else it }
    }

    suspend fun untrashNotes(ids: Set<String>) = mutateNotes { list ->
        list.map { if (it.id in ids) it.copy(trashedAt = 0L) else it }
    }

    suspend fun deleteNotesForever(ids: Set<String>) {
        bury(ids)
        ids.forEach { Attachments.deleteAll(context, it) }
        mutateNotes { list -> list.filterNot { it.id in ids } }
    }

    suspend fun emptyTrash() {
        notesNow().filter { it.inTrash }.forEach { Attachments.deleteAll(context, it.id) }
        notesNow().filter { it.inTrash }.map { it.id }.toSet().let { bury(it) }
        mutateNotes { list -> list.filterNot { it.inTrash } }
        filesNow().filter { it.inTrash }.forEach { deleteFileForever(it.id) }
        deleteTasksForever(notesSafeTasks().filter { it.inTrash }.map { it.id }.toSet())
        deleteEventsForever(Json.decodeEvents(context.dataStore.data.first()[eventsKey]).filter { it.inTrash }.map { it.id }.toSet())
    }

    /** Drops anything that has sat in the trash longer than the keep window. Called on launch. */
    suspend fun purgeTrash() {
        val keepMs = settingsNow().trashKeepDays.toLong() * 24 * 60 * 60 * 1000
        val cutoff = nowMillis() - keepMs
        val staleNotes = notesNow().filter { it.inTrash && it.trashedAt < cutoff }.map { it.id }.toSet()
        if (staleNotes.isNotEmpty()) deleteNotesForever(staleNotes)
        filesNow().filter { it.inTrash && it.trashedAt < cutoff }.forEach { deleteFileForever(it.id) }
        val staleTasks = notesSafeTasks().filter { it.inTrash && it.trashedAt < cutoff }.map { it.id }.toSet()
        if (staleTasks.isNotEmpty()) deleteTasksForever(staleTasks)
        val staleEvents = Json.decodeEvents(context.dataStore.data.first()[eventsKey]).filter { it.inTrash && it.trashedAt < cutoff }.map { it.id }.toSet()
        if (staleEvents.isNotEmpty()) deleteEventsForever(staleEvents)
    }

    suspend fun setNotesPinned(ids: Set<String>, pinned: Boolean) = mutateNotes { list ->
        list.map { if (it.id in ids) it.copy(pinned = pinned) else it }
    }

    suspend fun setNotesColor(ids: Set<String>, color: String) = mutateNotes { list ->
        list.map { if (it.id in ids) it.copy(color = color) else it }
    }

    suspend fun setNotesArchived(ids: Set<String>, archived: Boolean) = mutateNotes { list ->
        list.map { if (it.id in ids) it.copy(archived = archived, pinned = if (archived) false else it.pinned) else it }
    }

    suspend fun setNotesFolder(ids: Set<String>, folder: String) = mutateNotes { list ->
        list.map { if (it.id in ids) it.copy(folder = folder.trim()) else it }
    }

    // ---- Folders ----

    /**
     * Folders are things in their own right, kept whether or not anything is in one.
     *
     * The list is the folders the person made; what a note or a file says its folder is
     * counts too, so nothing filed under a folder that predates this list ever disappears.
     */
    suspend fun addFolder(name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        context.dataStore.edit { prefs ->
            val current = prefs[foldersKey].orEmpty().split('\n').map { it.trim() }.filter { it.isNotBlank() }
            if (current.none { it.equals(clean, ignoreCase = true) }) {
                prefs[foldersKey] = (current + clean).joinToString("\n")
            }
        }
    }

    /**
     * Renames a folder everywhere it is used, the folders inside it with it (7.4.0); an empty new
     * name dissolves it into the top.
     */
    suspend fun renameFolder(from: String, to: String) {
        val clean = to.trim()
        val F = com.quadrant.core.data.Folders
        mutateNotes { list -> list.map { val f = F.renamed(it.folder, from, clean); if (f != it.folder) it.copy(folder = f) else it } }
        mutateFiles { list -> list.map { val f = F.renamed(it.folder, from, clean); if (f != it.folder) it.copy(folder = f, updatedAt = nowMillis()) else it } }
        context.dataStore.edit { prefs ->
            val current = prefs[foldersKey].orEmpty().split('\n').map { it.trim() }.filter { it.isNotBlank() }
            val next = current.map { F.renamed(it, from, clean) }.filter { it.isNotBlank() } + listOfNotNull(clean.takeIf { it.isNotBlank() })
            prefs[foldersKey] = next.distinct().joinToString("\n")
        }
    }

    /** A folder dropped into another (or "" for the top), with all it holds. */
    suspend fun moveFolder(folder: String, into: String) {
        val to = com.quadrant.core.data.Folders.moveInto(folder, into) ?: return
        renameFolder(folder, to)
    }

    /** Takes the folder away; what was in it moves up a level rather than being deleted. */
    suspend fun deleteFolder(name: String) = renameFolder(name, com.quadrant.core.data.Folders.parent(name))

    // ---- Files kept on their own ----

    val files: Flow<List<StoredFile>> = context.dataStore.data
        .map { Json.decodeFiles(it[filesKey]).distinctBy { f -> f.id } }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    suspend fun filesNow(): List<StoredFile> = files.first()

    private suspend fun mutateFiles(block: (List<StoredFile>) -> List<StoredFile>) {
        edit(Widgets.NOTES) { prefs ->
            prefs[filesKey] = Json.encodeFiles(block(Json.decodeFiles(prefs[filesKey])))
        }
    }

    suspend fun addFile(file: StoredFile) = mutateFiles { it + file }

    /** Its bytes were replaced in place (a password put on or taken off, 7.6.7). */
    suspend fun fileChanged(id: String, bytes: Long) = mutateFiles { list ->
        list.map { if (it.id == id) it.copy(bytes = bytes, updatedAt = nowMillis()) else it }
    }

    suspend fun renameFile(id: String, label: String) = mutateFiles { list ->
        list.map { if (it.id == id) it.copy(label = label.trim().ifBlank { it.name }, updatedAt = nowMillis()) else it }
    }

    suspend fun moveFile(id: String, folder: String) = mutateFiles { list ->
        list.map { if (it.id == id) it.copy(folder = folder.trim(), updatedAt = nowMillis()) else it }
    }

    /** To the trash, where it waits with everything else. */
    suspend fun trashFile(id: String) = mutateFiles { list ->
        list.map { if (it.id == id) it.copy(trashedAt = nowMillis(), updatedAt = nowMillis()) else it }
    }

    suspend fun restoreFile(id: String) = mutateFiles { list ->
        list.map { if (it.id == id) it.copy(trashedAt = 0L, updatedAt = nowMillis()) else it }
    }

    /** Gone, bytes and all. */
    suspend fun deleteFileForever(id: String) {
        bury(setOf(id))
        val file = filesNow().firstOrNull { it.id == id }
        mutateFiles { list -> list.filterNot { it.id == id } }
        if (file != null) Attachments.deleteAll(context, "file-" + file.id)
    }

    // ---- Settings ----

    /** Generates the anonymous ID on first launch; a no-op afterwards. */
    suspend fun ensureDeviceId() {
        // A marker outside Android's backup says "this install". Data that arrived by a cloud
        // restore or a phone transfer has no marker: it is another phone's, so it gets its own
        // id and forgets the old phone's trusted devices and sync password (two phones sharing
        // an id confuse sync, and a credential shouldn't silently move with a backup).
        val marker = java.io.File(context.noBackupFilesDir, "install-marker")
        if (!marker.exists()) {
            // Restored means the data is older than this install; an update keeps its install time.
            val prefsNow = context.dataStore.data.first()
            val installedAt = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime }.getOrDefault(0L)
            val firstUse = Json.decodeStats(prefsNow[statsKey]).firstUseAt
            val restored = !prefsNow[deviceIdKey].isNullOrBlank() && firstUse > 0L && installedAt > 0L && firstUse < installedAt - 60_000L
            if (restored) context.dataStore.edit { prefs ->
                prefs[deviceIdKey] = newDeviceId()
                prefs.remove(lanTrustedKey)
                prefs.remove(syncPasswordKey)
            }
            runCatching { marker.writeText(nowMillis().toString()) }
        }
        // The account this phone belongs to (7.0.0): a User ID and a sync passcode, made once.
        if (context.dataStore.data.first()[userIdKey].isNullOrBlank()) {
            // A phone that synced before 7.0.0 keeps its pairing (Identity.carriedOver).
            val carried = com.quadrant.core.sync.Identity.carriedOver(settingsNow())
            context.dataStore.edit { prefs ->
                if (prefs[userIdKey].isNullOrBlank()) {
                    prefs[userIdKey] = carried?.first ?: com.quadrant.core.sync.Identity.newUserId()
                    if (carried != null || prefs[lanCodeKey].isNullOrBlank()) prefs[lanCodeKey] = carried?.second ?: com.quadrant.core.sync.Identity.newPasscode()
                }
            }
        }
        val current = context.dataStore.data.first()[deviceIdKey]
        if (!current.isNullOrBlank()) return
        context.dataStore.edit { prefs ->
            if (prefs[deviceIdKey].isNullOrBlank()) prefs[deviceIdKey] = newDeviceId()
            val s = Json.decodeStats(prefs[statsKey])
            if (s.firstUseAt == 0L) prefs[statsKey] = Json.encodeStats(s.copy(firstUseAt = nowMillis()))
        }
    }

    suspend fun setConfirmDelete(value: Boolean) = context.dataStore.edit { it[confirmDeleteKey] = value }
    suspend fun setReadNotifications(value: Boolean) = context.dataStore.edit { it[readNotificationsKey] = value }
    suspend fun setPhoneCalendars(value: Boolean) = edit(Widgets.CALENDAR) { it[phoneCalendarsKey] = value }

    suspend fun completeOnboarding(
        name: String,
        lastName: String,
        theme: ThemeMode,
        palette: AppPalette,
        uiScale: Float = 1f,
        navOrder: List<com.quadrant.core.data.NavTab> = com.quadrant.core.data.NavTab.entries.toList(),
    ) = edit { prefs ->
        // A new install has nothing to catch up on: What's new waits for the next update.
        prefs[seenVersionKey] = com.quadrant.core.data.WhatsNew.current
        prefs[userNameKey] = name.trim()
        prefs[userLastNameKey] = lastName.trim()
        prefs[themeModeKey] = theme.key
        prefs[paletteKey] = palette.key
        prefs[uiScaleKey] = uiScale.coerceIn(1f, 1.5f)
        prefs[navOrderKey] = com.quadrant.core.data.NavTab.encode(navOrder)
        prefs[onboardedKey] = true
        // A new install starts with the morning summary on (7.6.7); someone who already chose keeps their choice.
        if (prefs[morningSummaryKey] == null) prefs[morningSummaryKey] = true
        // The tutorial runs straight after the welcome, so make sure it is armed.
        prefs[seenTutorialKey] = false
    }

    /** Replays the first-run flow. [tutorialOnly] keeps the user's settings and just re-shows the tour. */
    suspend fun replayIntro(tutorialOnly: Boolean) = edit { prefs ->
        prefs[seenTutorialKey] = false
        if (!tutorialOnly) prefs[onboardedKey] = false
    }

    suspend fun setUserName(value: String) = context.dataStore.edit { it[userNameKey] = value.trim() }
    suspend fun setUserLastName(value: String) = context.dataStore.edit { it[userLastNameKey] = value.trim() }
    suspend fun setUiScale(value: Float) = context.dataStore.edit { it[uiScaleKey] = value.coerceIn(1f, 1.5f) }
    suspend fun setAnimations(value: AnimationLevel) = context.dataStore.edit { it[animationsKey] = value.key }
    suspend fun setSeenTutorial(value: Boolean) = context.dataStore.edit { it[seenTutorialKey] = value }
    suspend fun setNotesAutosave(value: Boolean) = context.dataStore.edit { it[notesAutosaveKey] = value }
    suspend fun setNotesOpenPreview(value: Boolean) = context.dataStore.edit { it[notesOpenPreviewKey] = value }
    suspend fun setNotesCursorInBody(value: Boolean) = context.dataStore.edit { it[notesCursorInBodyKey] = value }
    suspend fun setNotesScrollTopOnUncheck(value: Boolean) = context.dataStore.edit { it[notesScrollTopKey] = value }
    suspend fun setAllowSpeechService(value: Boolean) = context.dataStore.edit { it[speechServiceKey] = value }
    suspend fun setNotesDefaultColor(value: String) = context.dataStore.edit { it[notesDefaultColorKey] = value }
    suspend fun setTrashKeepDays(value: Int) = context.dataStore.edit { it[trashKeepDaysKey] = value.coerceIn(1, 365) }
    suspend fun setImageMode(value: ImageMode) = context.dataStore.edit { it[imageModeKey] = value.key }
    suspend fun setMatrixMode(value: String) = edit(Widgets.MATRIX) { it[matrixModeKey] = value }
    suspend fun setPlan(value: String) = context.dataStore.edit { it[planKey] = value }

    /** Stores a key, or clears it with a blank string. The plan follows from the key. */
    suspend fun setLicenceKey(key: String) = context.dataStore.edit {
        it[licenceKeyPref] = key.filterNot { c -> c.isWhitespace() }
    }

    suspend fun setQuadoProfile(value: String) = context.dataStore.edit { it[quadoProfileKey] = value.trim().take(600) }

    suspend fun addQuadoHistory(text: String) = context.dataStore.edit { prefs ->
        val t = text.trim(); if (t.isBlank()) return@edit
        val list = listOf(QuadoQuery(t, nowMillis())) + QuadoQuery.decodeList(prefs[quadoHistoryKey]).filterNot { it.text.equals(t, true) }
        prefs[quadoHistoryKey] = QuadoQuery.encodeList(list.take(QuadoQuery.MAX))
    }

    suspend fun removeQuadoHistory(text: String) = context.dataStore.edit { prefs ->
        prefs[quadoHistoryKey] = QuadoQuery.encodeList(QuadoQuery.decodeList(prefs[quadoHistoryKey]).filterNot { it.text == text })
    }

    suspend fun clearQuadoHistory() = context.dataStore.edit { it.remove(quadoHistoryKey) }

    suspend fun saveFilter(f: SavedFilter) = context.dataStore.edit { prefs ->
        val list = SavedFilter.decodeList(prefs[savedFiltersKey]).filterNot { it.name.equals(f.name, true) } + f
        prefs[savedFiltersKey] = SavedFilter.encodeList(list)
    }

    suspend fun deleteFilter(name: String) = context.dataStore.edit { prefs ->
        prefs[savedFiltersKey] = SavedFilter.encodeList(SavedFilter.decodeList(prefs[savedFiltersKey]).filterNot { it.name == name })
    }

    /** Applies a purpose bundle: accent, calendar view, notes view and the matrix mode. */
    suspend fun applyPurpose(purpose: Purpose) = edit(Widgets.ALL.first(), *Widgets.ALL.drop(1).toTypedArray()) { prefs ->
        prefs[purposeKey] = purpose.key
        prefs[paletteKey] = purpose.palette.key
        prefs[calendarViewKey] = purpose.calendarView
        prefs[notesViewKey] = purpose.notesView
        prefs[matrixModeKey] = purpose.matrixMode
    }

    suspend fun addAttachment(noteId: String, att: Attachment) {
        mutateNotes { list ->
            list.map { if (it.id == noteId) it.copy(attachments = it.attachments + att, updatedAt = nowMillis()) else it }
        }
        // A file added to an open locked note is sealed into the kept folder straight away.
        NoteLocks.commit(context, noteId)
    }

    /** Returns once every write queued before it has landed. */
    suspend fun settle() { context.dataStore.edit { } }

    /** Puts a note back exactly as given: a note just locked, or one whose lock was taken off. */
    suspend fun putNote(note: Note) = mutateNotes { list -> list.map { if (it.id == note.id) note.copy(updatedAt = nowMillis()) else it } }

    /** The line under a picture, and how big the note draws it. */
    suspend fun setAttachment(noteId: String, name: String, caption: String? = null, size: Int? = null) = mutateNotes { list ->
        list.map { note ->
            if (note.id != noteId) note
            else note.copy(
                attachments = note.attachments.map { a ->
                    if (a.name != name) a else a.copy(caption = caption ?: a.caption, size = size ?: a.size)
                },
            )
        }
    }

    suspend fun removeAttachment(noteId: String, name: String) {
        Attachments.delete(context, noteId, name)
        mutateNotes { list -> list.map { if (it.id == noteId) it.copy(attachments = it.attachments.filterNot { a -> a.name == name }) else it } }
    }
    suspend fun setBackupEncrypt(value: Boolean) = context.dataStore.edit { it[backupEncryptKey] = value }
    suspend fun setBackupIncludeSettings(value: Boolean) = context.dataStore.edit { it[backupIncludeSettingsKey] = value }
    suspend fun setAppLock(value: Boolean) = context.dataStore.edit { it[appLockKey] = value }
    suspend fun setThemeMode(value: ThemeMode) = edit { it[themeModeKey] = value.key }
    suspend fun setPalette(value: AppPalette) = edit { it[paletteKey] = value.key }
    suspend fun setCalendarView(value: CalendarView) = context.dataStore.edit { it[calendarViewKey] = value.key }
    suspend fun setWidgetCalendarView(value: CalendarView) = edit(Widgets.CALENDAR) { it[widgetCalendarViewKey] = value.key }
    suspend fun setNotesView(value: NotesView) = context.dataStore.edit { it[notesViewKey] = value.key }

    suspend fun setIcsNotice(on: Boolean) = context.dataStore.edit { it[icsNoticeKey] = on }
    suspend fun setPlanTomorrowAt(hhmm: String) = edit(reminders = true) { it[planTomorrowAtKey] = hhmm }
    suspend fun setReplanWatch(on: Boolean) = context.dataStore.edit { it[replanWatchKey] = on }
    suspend fun setBriefCard(on: Boolean) = context.dataStore.edit { it[briefCardKey] = on }
    suspend fun setHelpersOff(keys: String) = context.dataStore.edit { it[helpersOffKey] = keys }
    /** What's new has been shown up to this release (device state: not in backups). */
    suspend fun setSeenVersion(v: String) = context.dataStore.edit { it[seenVersionKey] = v }

    /** The tiles read their look without waiting on the store, so it is copied where they can, and they redraw. */
    suspend fun setTileLook(value: com.quadrant.core.data.TileLook) {
        context.dataStore.edit { it[tileLookKey] = value.key }
        com.quadrant.app.widget.QuickTile.setLook(context, value)
    }
    suspend fun setDefaultReminder(value: Int) = context.dataStore.edit { it[defaultReminderKey] = value }
    suspend fun setNotificationsEnabled(value: Boolean) = edit(reminders = true) { it[notificationsKey] = value }

    suspend fun setSoundEnabled(value: Boolean) = context.dataStore.edit { it[soundKey] = value }

    suspend fun setFont(font: com.quadrant.core.data.AppFont) = edit { it[fontKey] = font.key }

    /** Null puts notes back on the app's own face. */
    suspend fun setNoteFont(font: com.quadrant.core.data.AppFont?) = edit { it[noteFontKey] = font?.key.orEmpty() }

    // ---- sync ----

    suspend fun setLan(enabled: Boolean? = null, code: String? = null, name: String? = null) = context.dataStore.edit { p ->
        enabled?.let { p[lanEnabledKey] = it }
        code?.let { p[lanCodeKey] = it.trim() }
        name?.let { p[deviceNameKey] = it.trim() }
    }

    /**
     * Joins the account of another device: its User ID and sync passcode replace this phone's.
     * The devices this phone had approved stay approved; they still need the new passcode.
     */
    /** Linking's transfer choice: what this phone takes in (blank kinds: everything; since 0: everything old too). */
    suspend fun setTransfer(kinds: String, since: Long) = context.dataStore.edit { p -> p[syncKindsKey] = kinds; p[syncSinceKey] = since }

    suspend fun setPin(pin: String) = context.dataStore.edit { p -> if (pin.isBlank()) p.remove(lanPinKey) else p[lanPinKey] = pin.trim() }

    suspend fun joinAccount(userId: String, passcode: String, pin: String = "") = context.dataStore.edit { p ->
        if (pin.isBlank()) p.remove(lanPinKey) else p[lanPinKey] = pin.trim()
        p[userIdKey] = com.quadrant.core.sync.Identity.normalise(userId)
        p[lanCodeKey] = com.quadrant.core.sync.Identity.normalise(passcode)
    }

    /** A new passcode: every other device has to join again with it. */
    suspend fun newPasscode() = context.dataStore.edit { p -> p[lanCodeKey] = com.quadrant.core.sync.Identity.newPasscode() }

    suspend fun setTailorAllowed(on: Boolean) = context.dataStore.edit { it[tailorAllowedKey] = on }

    suspend fun setWorkingDay(start: String? = null, end: String? = null) = edit { p ->
        start?.let { p[dayStartKey] = it }
        end?.let { p[dayEndKey] = it }
    }

    /** Lets a device sync with this one from now on (approved once, kept). */
    suspend fun trustDevice(id: String) = context.dataStore.edit { p -> p[lanTrustedKey] = p[lanTrustedKey].orEmpty() + id }

    suspend fun forgetDevice(id: String) = context.dataStore.edit { p -> p[lanTrustedKey] = p[lanTrustedKey].orEmpty() - id }

    suspend fun setSync(
        enabled: Boolean? = null,
        url: String? = null,
        cloud: Boolean? = null,
        user: String? = null,
        password: String? = null,
        folder: String? = null,
        timeout: Int? = null,
        onStart: Boolean? = null,
        onChange: Boolean? = null,
        wifiOnly: Boolean? = null,
        everyMinutes: Int? = null,
        // No widget shows these, and the address fields write on every key: no widget refresh (7.6.10).
    ) = context.dataStore.edit { p ->
        enabled?.let { p[syncEnabledKey] = it }
        url?.let { p[syncUrlKey] = it.trim() }
        cloud?.let { p[syncCloudKey] = it }
        user?.let { p[syncUserKey] = it.trim() }
        password?.let { p[syncPasswordKey] = it }
        folder?.let { p[syncFolderKey] = it.trim().trim('/').ifBlank { "quadrant" } }
        timeout?.let { p[syncTimeoutKey] = it }
        onStart?.let { p[syncOnStartKey] = it }
        onChange?.let { p[syncOnChangeKey] = it }
        wifiOnly?.let { p[syncWifiOnlyKey] = it }
        everyMinutes?.let { p[syncEveryKey] = it }
    }

    /**
     * The same DataStore, in the shape the shared code expects. Sync reads and writes through
     * this, so a merge lands in the very store the screens and widgets are already watching.
     */
    fun asStore(): com.quadrant.core.data.Store = object : com.quadrant.core.data.Store {
        private fun keyFor(name: String) = stringPreferencesKey(name)
        override fun watch(key: String): Flow<String?> = context.dataStore.data.map { it[keyFor(key)] }
        override suspend fun read(key: String): String? = context.dataStore.data.first()[keyFor(key)]
        override suspend fun write(key: String, value: String?) {
            context.dataStore.edit { prefs -> if (value == null) prefs.remove(keyFor(key)) else prefs[keyFor(key)] = value }
            if (key in WIDGET_KEYS) com.quadrant.app.widget.refreshWidgets(context, Widgets.ALL)
            // Things that arrive by sync come through here: give them their reminders too.
            if (key in REMINDER_KEYS) com.quadrant.app.notify.Reminders.reschedule(context, this@Repository)
        }
        override suspend fun update(key: String, block: (String?) -> String?) {
            context.dataStore.edit { prefs ->
                val next = block(prefs[keyFor(key)])
                if (next == null) prefs.remove(keyFor(key)) else prefs[keyFor(key)] = next
            }
            if (key in REMINDER_KEYS) com.quadrant.app.notify.Reminders.reschedule(context, this@Repository)
        }
    }

    /** Everything that is deleted for good leaves a date behind, so the delete travels. */
    suspend fun bury(ids: Set<String>) {
        if (ids.isEmpty()) return
        context.dataStore.edit { prefs ->
            val key = stringPreferencesKey(com.quadrant.core.data.Store.GRAVES)
            val json = runCatching { org.json.JSONObject(prefs[key] ?: "{}") }.getOrDefault(org.json.JSONObject())
            val now = nowMillis()
            ids.forEach { json.put(it, now) }
            prefs[key] = json.toString()
        }
    }

    suspend fun setNavOrder(tabs: List<com.quadrant.core.data.NavTab>) =
        edit { it[navOrderKey] = com.quadrant.core.data.NavTab.encode(tabs) }
    suspend fun setFocusLengths(focus: Int, brk: Int) = context.dataStore.edit { it[focusLengthKey] = focus; it[breakLengthKey] = brk }

    suspend fun setHolidayRegion(key: String, enabled: Boolean) = edit(Widgets.CALENDAR) { prefs ->
        val current = prefs[holidayRegionsKey].orEmpty()
        prefs[holidayRegionsKey] = if (enabled) current + key else current - key
    }

    // ---- Widget calendar state ----

    suspend fun setWidgetSelectedDate(iso: String) = edit(Widgets.CALENDAR) { it[widgetSelectedDateKey] = iso }
    suspend fun setWidgetMonthOffset(offset: Int) = edit(Widgets.CALENDAR) { it[widgetMonthOffsetKey] = offset.coerceIn(-600, 600) }
    /** Moves the month by [step] inside one write, so two quick taps move it twice. */
    suspend fun stepWidgetMonth(step: Int) = edit(Widgets.CALENDAR) { it[widgetMonthOffsetKey] = ((it[widgetMonthOffsetKey] ?: 0) + step).coerceIn(-600, 600) }

    // ---- Focus timer ----

    suspend fun startFocus(taskId: String, minutes: Int) = edit(Widgets.MATRIX) { prefs ->
        prefs[focusEndAtKey] = nowMillis() + minutes * 60_000L
        prefs[focusTaskKey] = taskId
    }

    /**
     * Ends the session. Every minute focused counts, finished or stopped early (7.21.0, kind accounting),
     * and goes on the attached task's [Task.spentMin] for learned pace. A session counts once it ran five
     * minutes or was finished.
     */
    suspend fun stopFocus(completed: Boolean, minutes: Int) = edit(Widgets.MATRIX) { prefs ->
        val taskId = prefs[focusTaskKey].orEmpty()
        prefs[focusEndAtKey] = 0L
        prefs[focusTaskKey] = ""
        if (minutes <= 0) return@edit
        if (completed || minutes >= 5) prefs[focusDayKey] = com.quadrant.core.data.Gentle.focusDayAfter(prefs[focusDayKey].orEmpty(), LocalDate.now())
        bumpStats(prefs) { it.copy(focusSessions = it.focusSessions + if (completed || minutes >= 5) 1 else 0, focusMinutes = it.focusMinutes + minutes) }
        if (taskId.isNotBlank()) {
            val all = Json.decodeTasks(prefs[tasksKey])
            if (all.any { it.id == taskId }) prefs[tasksKey] = Json.encodeTasks(all.map { if (it.id == taskId) it.copy(spentMin = it.spentMin + minutes) else it })
        }
    }

    suspend fun resetStats() {
        context.dataStore.edit { prefs ->
            val first = Json.decodeStats(prefs[statsKey]).firstUseAt
            prefs[statsKey] = Json.encodeStats(Stats(firstUseAt = first))
        }
    }

    // ---- Backup ----

    /** Everything the user made, as one JSON document (settings included, device id excluded). */
    suspend fun exportAll(includeSettings: Boolean = true): String {
        val p = context.dataStore.data.first()
        return org.json.JSONObject().apply {
            put("app", "quadrant"); put("version", 1); put("exportedAt", nowMillis())
            put("tasks", org.json.JSONArray(p[tasksKey] ?: "[]"))
            put("events", org.json.JSONArray(p[eventsKey] ?: "[]"))
            put("notes", org.json.JSONArray(p[notesKey] ?: "[]"))
            put("calendars", org.json.JSONArray(p[calendarsKey] ?: "[]"))
            // Loose files and the folders they live in travel with the rest; the bytes are
            // already in the zip beside the note attachments.
            put("files", org.json.JSONArray(p[filesKey] ?: "[]"))
            put("folders", org.json.JSONArray(p[foldersKey].orEmpty().split('\n').filter { it.isNotBlank() }))
            put("stats", org.json.JSONObject(p[statsKey] ?: "{}"))
            put("habits", org.json.JSONArray(p[habitsKey] ?: "[]"))
            p[templatesKey]?.let { put("templates", org.json.JSONArray(it)) }
            p[stringPreferencesKey(com.quadrant.core.data.Store.GOALS)]?.let { put("goals", org.json.JSONArray(it)) }
            if (includeSettings) put("settings", org.json.JSONObject().apply {
                put("userName", p[userNameKey].orEmpty()); put("userLastName", p[userLastNameKey].orEmpty()); put("themeMode", p[themeModeKey] ?: ThemeMode.SYSTEM.key)
                put("palette", p[paletteKey] ?: AppPalette.EVERGREEN.key); put("calendarView", p[calendarViewKey] ?: CalendarView.AGENDA.key)
                put("notesView", p[notesViewKey] ?: NotesView.BOXES.key); put("tileLook", p[tileLookKey] ?: com.quadrant.core.data.TileLook.QUADO.key); put("icsNotice", p[icsNoticeKey] ?: true); put("planTomorrowAt", p[planTomorrowAtKey].orEmpty()); put("replanWatch", p[replanWatchKey] ?: true); put("briefCard", p[briefCardKey] ?: true); put("holidayRegions", org.json.JSONArray(p[holidayRegionsKey].orEmpty().toList()))
                put("helpersOff", p[helpersOffKey] ?: "")
                put("promisesSeen", p[promisesSeenKey] ?: "")
                put("restDays", p[restDaysKey] ?: "")
                put("defaultReminder", p[defaultReminderKey] ?: Reminder.NONE); put("confirmDelete", p[confirmDeleteKey] ?: true)
                put("uiScale", (p[uiScaleKey] ?: 1f).toDouble())
                // Whose these are (the passcode never goes in a backup), and Quado's tailoring.
                put("userId", p[userIdKey].orEmpty()); put("tailorAllowed", p[tailorAllowedKey] ?: false)
                put("dayStart", p[dayStartKey] ?: "08:00"); put("dayEnd", p[dayEndKey] ?: "21:00")
            })
        }.toString(2)
    }

    /** Replaces tasks, events, notes, calendars and preferences with the backup's. Returns false if it isn't ours. */
    suspend fun importAll(json: String): Boolean {
        val o = runCatching { org.json.JSONObject(json) }.getOrNull() ?: return false
        if (o.optString("app") != "quadrant") return false
        edit(reminders = true) { prefs ->
            o.optJSONArray("tasks")?.let { prefs[tasksKey] = it.toString() }
            o.optJSONArray("events")?.let { prefs[eventsKey] = it.toString() }
            o.optJSONArray("notes")?.let { prefs[notesKey] = it.toString() }
            o.optJSONArray("calendars")?.let { prefs[calendarsKey] = it.toString() }
            o.optJSONArray("files")?.let { prefs[filesKey] = it.toString() }
            o.optJSONArray("folders")?.let { a -> prefs[foldersKey] = (0 until a.length()).joinToString("\n") { a.optString(it) } }
            o.optJSONObject("stats")?.let { prefs[statsKey] = it.toString() }
            o.optJSONArray("habits")?.let { prefs[habitsKey] = it.toString() }
            o.optJSONArray("templates")?.let { prefs[templatesKey] = it.toString() }
            o.optJSONArray("goals")?.let { prefs[stringPreferencesKey(com.quadrant.core.data.Store.GOALS)] = it.toString() }
            o.optJSONObject("settings")?.let { st ->
                prefs[userNameKey] = st.optString("userName", ""); prefs[userLastNameKey] = st.optString("userLastName", ""); prefs[themeModeKey] = st.optString("themeMode", ThemeMode.SYSTEM.key)
                prefs[paletteKey] = st.optString("palette", AppPalette.EVERGREEN.key); prefs[calendarViewKey] = st.optString("calendarView", CalendarView.AGENDA.key)
                prefs[notesViewKey] = st.optString("notesView", NotesView.BOXES.key)
                prefs[tileLookKey] = st.optString("tileLook", com.quadrant.core.data.TileLook.QUADO.key)
                prefs[icsNoticeKey] = st.optBoolean("icsNotice", true)
                prefs[planTomorrowAtKey] = st.optString("planTomorrowAt", "")
                prefs[replanWatchKey] = st.optBoolean("replanWatch", true)
                prefs[briefCardKey] = st.optBoolean("briefCard", true); prefs[helpersOffKey] = st.optString("helpersOff", ""); prefs[promisesSeenKey] = st.optString("promisesSeen", "")
                prefs[restDaysKey] = st.optString("restDays", "")
                st.optJSONArray("holidayRegions")?.let { a -> prefs[holidayRegionsKey] = (0 until a.length()).map { a.getString(it) }.toSet() }
                prefs[defaultReminderKey] = st.optInt("defaultReminder", Reminder.NONE); prefs[confirmDeleteKey] = st.optBoolean("confirmDelete", true)
                prefs[uiScaleKey] = st.optDouble("uiScale", 1.0).toFloat().coerceIn(1f, 1.5f)
                // A backup carries whose it is; the passcode never travels in one, so joining the
                // other devices again still needs it (7.0.0).
                st.optString("userId", "").takeIf { it.isNotBlank() }?.let { prefs[userIdKey] = it }
                if (st.has("tailorAllowed")) prefs[tailorAllowedKey] = st.optBoolean("tailorAllowed")
                st.optString("dayStart", "").takeIf { it.isNotBlank() }?.let { prefs[dayStartKey] = it }
                st.optString("dayEnd", "").takeIf { it.isNotBlank() }?.let { prefs[dayEndKey] = it }
            }
            prefs[onboardedKey] = true
        }
        return true
    }

    // ---- internals ----

    private fun newDeviceId(): String {
        // 20 chars from an unambiguous alphabet (no 0/O, 1/I/L), grouped for readability.
        val alphabet = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
        val rnd = SecureRandom()
        val raw = (0 until 20).map { alphabet[rnd.nextInt(alphabet.length)] }.joinToString("")
        return raw.chunked(5).joinToString("-")
    }

    private fun bumpStats(prefs: MutablePreferences, block: (Stats) -> Stats) {
        val today = LocalDate.now().toString()
        val current = Json.decodeStats(prefs[statsKey])
        var next = block(current)
        if (today !in next.activeDays) {
            next = next.copy(activeDays = (next.activeDays + today).takeLast(400))
        }
        if (next.firstUseAt == 0L) next = next.copy(firstUseAt = nowMillis())
        prefs[statsKey] = Json.encodeStats(next)
    }

    private suspend fun mutateTasks(block: (List<Task>) -> List<Task>) {
        edit(Widgets.MATRIX, Widgets.TODO, Widgets.CALENDAR, Widgets.ASSISTANT, reminders = true) { prefs ->
            prefs[tasksKey] = Json.encodeTasks(block(Json.decodeTasks(prefs[tasksKey])))
            bumpStats(prefs) { it }
        }
    }

    /**
     * Marks the ones that actually changed with the time they changed. Sync compares these
     * stamps, so a task that nobody touched must keep the stamp it arrived with.
     */
    private fun stampTasks(before: List<Task>, after: List<Task>): List<Task> {
        val old = before.associateBy { it.id }
        val now = nowMillis()
        return after.map { task ->
            val previous = old[task.id]
            // A day pushed later is counted (Stuck, 7.9.0) where every edit is stamped.
            val c = if (previous != null) com.quadrant.core.assist.Stuck.counted(previous, task) else task
            if (previous == null || previous != c) c.copy(updatedAt = now) else c
        }
    }

    private fun stampNotes(before: List<Note>, after: List<Note>): List<Note> {
        val old = before.associateBy { it.id }
        val now = nowMillis()
        return after.map { note ->
            val previous = old[note.id]
            // Compare without the stamp itself, or every write would look like a change.
            if (previous == null || previous.copy(updatedAt = note.updatedAt) != note) note.copy(updatedAt = now) else note
        }
    }

    private fun stampEvents(before: List<Event>, after: List<Event>): List<Event> {
        val old = before.associateBy { it.id }
        val now = nowMillis()
        return after.map { event ->
            val previous = old[event.id]
            if (previous == null || previous != event) event.copy(updatedAt = now) else event
        }
    }

    private suspend fun mutateEvents(block: (List<Event>) -> List<Event>) {
        edit(Widgets.MATRIX, Widgets.TODO, Widgets.CALENDAR, Widgets.ASSISTANT, reminders = true) { prefs ->
            prefs[eventsKey] = Json.encodeEvents(block(Json.decodeEvents(prefs[eventsKey])))
        }
    }

    private suspend fun mutateNotes(block: (List<Note>) -> List<Note>) {
        edit(Widgets.NOTES) { prefs ->
            val before = Json.decodeNotes(prefs[notesKey])
            // A locked note's words go back in sealed, whatever path brought them (see NoteLock).
            prefs[notesKey] = Json.encodeNotes(com.quadrant.core.data.NoteLock.guard(before, block(before)))
            bumpStats(prefs) { it }
        }
    }

    /**
     * Every write refreshes the widgets that show the changed data (all of them by default);
     * writes touching schedules also re-arm reminders. Keeping the refresh set tight is what
     * makes widget taps feel quick — each widget re-render is a WorkManager round trip.
     */
    private suspend fun edit(
        vararg widgets: Widgets,
        reminders: Boolean = false,
        block: (MutablePreferences) -> Unit,
    ) {
        context.dataStore.edit { prefs ->
            // Stamp centrally rather than at forty call sites: whatever the write changed,
            // the changed items carry the time they changed, which is all sync compares.
            // Only a list whose text changed is read back (7.6.10): most writes touch one.
            val tasksRaw = prefs[tasksKey]
            val eventsRaw = prefs[eventsKey]
            val notesRaw = prefs[notesKey]
            block(prefs)
            if (prefs[tasksKey] != tasksRaw) {
                val before = Json.decodeTasks(tasksRaw); val after = Json.decodeTasks(prefs[tasksKey])
                if (after != before) prefs[tasksKey] = Json.encodeTasks(stampTasks(before, after))
            }
            if (prefs[eventsKey] != eventsRaw) {
                val before = Json.decodeEvents(eventsRaw); val after = Json.decodeEvents(prefs[eventsKey])
                if (after != before) prefs[eventsKey] = Json.encodeEvents(stampEvents(before, after))
            }
            if (prefs[notesKey] != notesRaw) {
                val before = Json.decodeNotes(notesRaw); val after = Json.decodeNotes(prefs[notesKey])
                if (after != before) prefs[notesKey] = Json.encodeNotes(stampNotes(before, com.quadrant.core.data.NoteLock.guard(before, after)))
            }
        }
        com.quadrant.app.widget.refreshWidgets(context, if (widgets.isEmpty()) Widgets.ALL else widgets.toSet())
        if (reminders) com.quadrant.app.notify.Reminders.reschedule(context, this)
    }
}

/**
 * One parse per stored value, shared by every collector. DataStore hands out the same text
 * until it changes, so comparing it is enough to know whether a re-parse is needed.
 */
/**
 * Decoding once per raw string, and never handing out a duplicate id.
 *
 * Compose keys its lists by id and throws if it sees one twice, which crashes the app while
 * it draws — before anything inside the app can fix it. So the guarantee is made here, at the
 * only door the screens read through: whatever is in the store, what comes out is unique.
 */
private object Decoded {
    private var tasksRaw: String? = null
    private var tasksValue: List<Task> = emptyList()
    private var eventsRaw: String? = null
    private var eventsValue: List<Event> = emptyList()
    private var notesRaw: String? = null
    private var notesValue: List<Note> = emptyList()
    private var calendarsRaw: String? = null
    private var calendarsValue: List<UserCalendar> = emptyList()

    @Synchronized fun tasks(raw: String?): List<Task> {
        if (raw != tasksRaw) { tasksValue = Json.decodeTasks(raw).distinctBy { it.id }; tasksRaw = raw }
        return tasksValue
    }

    @Synchronized fun events(raw: String?): List<Event> {
        if (raw != eventsRaw) { eventsValue = Json.decodeEvents(raw).distinctBy { it.id }; eventsRaw = raw }
        return eventsValue
    }

    @Synchronized fun notes(raw: String?): List<Note> {
        if (raw != notesRaw) { notesValue = Json.decodeNotes(raw).distinctBy { it.id }; notesRaw = raw }
        return notesValue
    }

    @Synchronized fun calendars(raw: String?): List<UserCalendar> {
        if (raw != calendarsRaw) { calendarsValue = Json.decodeCalendars(raw).distinctBy { it.id }; calendarsRaw = raw }
        return calendarsValue
    }
}
