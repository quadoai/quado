package com.quadrant.app.notify

import com.quadrant.ui.*

import kotlinx.coroutines.sync.withLock
import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.quadrant.app.MainActivity
import com.quadrant.app.R
import com.quadrant.core.data.Reminder
import com.quadrant.app.data.Repository
import com.quadrant.core.time.Dates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * Local reminders. Every schedule-affecting write re-arms the next batch of alarms
 * with AlarmManager; the receiver posts the notification. Nothing leaves the device.
 */
object Reminders {

    const val CHANNEL = "reminders"
    const val FOCUS_CHANNEL = "focus"
    const val ACTION_FIRE = "com.quadrant.app.REMINDER"
    const val ACTION_DONE = "com.quadrant.app.REMINDER_DONE"
    const val ACTION_FOCUS_END = "com.quadrant.app.FOCUS_END"
    /** The focus buddy's halfway check in (7.21.0, Ultra). */
    const val ACTION_FOCUS_HALF = "com.quadrant.app.FOCUS_HALF"
    const val EXTRA_KIND = "kind"
    const val EXTRA_ID = "id"
    const val EXTRA_TITLE = "title"
    const val EXTRA_BODY = "body"
    const val EXTRA_DATE = "date"
    /** When the thing itself is (not the reminder), so the header can count down to it live. */
    const val EXTRA_DUE = "due"
    /** The small line in the header: the box a task is in, "Event", "Habit". */
    const val EXTRA_SUB = "sub"
    const val EXTRA_COLOR = "color"
    /** The rows under a reminder when it's opened out ("When|6:00 PM", "Where|Cafe Rio"), 7.7.6. */
    const val EXTRA_LINES = "lines"
    /** A habit ticked off from its nudge (7.7.6). */
    const val ACTION_HABIT_DONE = "com.quadrant.app.HABIT_DONE"
    /** Habit nudges and the evening plan have channels of their own (7.7.6), so each can be quiet or not. */
    const val HABIT_CHANNEL = "habits"
    const val TOMORROW_CHANNEL = "tomorrow"
    private const val GROUP_REMINDERS = "quado.reminders"
    private const val GROUP_BRIEFS = "quado.briefs"
    private const val GROUP_FOCUS = "quado.focus"
    const val ACTION_SNOOZE = "com.quadrant.app.REMINDER_SNOOZE"
    private const val GROUP = "com.quado.reminders"
    private const val SUMMARY_ID = 7_000_003
    private const val SNOOZE_MIN = 10
    const val FOCUS_REQUEST = 7_000_001
    const val FOCUS_HALF_REQUEST = 7_000_002
    const val ACTION_MORNING = "com.quadrant.app.MORNING"
    /** Which brief an Auto Brief alarm is for: -1 the first, 0 up one of the more briefs (7.18.1). */
    const val EXTRA_SLOT = "quado.brief_slot"
    const val MORNING_REQUEST = 7_000_002
    private const val MORE_BRIEF_REQUEST = 7_000_200
    /** The evening Plan tomorrow nudge (7.2.0). */
    const val ACTION_TOMORROW = "com.quadrant.app.PLAN_TOMORROW"
    /** Just after midnight: widgets that say "today" or "tomorrow" move on a day (7.6.10). */
    const val ACTION_NEW_DAY = "com.quadrant.app.NEW_DAY"
    const val NEW_DAY_REQUEST = 7_000_005
    const val TOMORROW_REQUEST = 7_000_004
    const val SUMMARY_CHANNEL = "summary"

    private const val MAX_ARMED = 60
    private const val HORIZON_DAYS = 45L

    /**
     * Quado's notifications in Android's settings, sorted (7.7.6, the user: "organize … the
     * notifications"): Reminders (tasks and events, habit nudges), Briefs (Auto Brief, Plan
     * tomorrow) and Focus, each channel saying in one line what it brings.
     */
    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannelGroups(listOf(
            android.app.NotificationChannelGroup(GROUP_REMINDERS, "Reminders"),
            android.app.NotificationChannelGroup(GROUP_BRIEFS, "Briefs"),
            android.app.NotificationChannelGroup(GROUP_FOCUS, "Focus"),
        ))
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Tasks and events", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "A reminder before each task or event, with Done and Snooze"
                group = GROUP_REMINDERS
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(HABIT_CHANNEL, "Habit nudges", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "A nudge at a habit's time, with Done for today"
                group = GROUP_REMINDERS
            }
        )
        // Quiet on purpose: a brief should be there when you look, not buzz for attention.
        nm.createNotificationChannel(
            NotificationChannel(SUMMARY_CHANNEL, "Auto Brief", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Your day in rows, on the days and at the time you pick"
                setSound(null, null)
                group = GROUP_BRIEFS
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(TOMORROW_CHANNEL, "Plan tomorrow", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "What's left today and what's on tomorrow, in the evening"
                setSound(null, null)
                group = GROUP_BRIEFS
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(FOCUS_CHANNEL, "Focus timer", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "When a focus session ends"
                group = GROUP_FOCUS
            }
        )
    }

    // ---- how a notification reads ----

    /** One row: the label in bold, a dot in [hue] before it when there is one, then the thing. */
    private fun row(label: String, text: String, hue: Int = 0): CharSequence = SpannableStringBuilder().apply {
        if (hue != 0) {
            append("●  ")
            setSpan(ForegroundColorSpan(hue), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val start = length
        append(label)
        setSpan(StyleSpan(Typeface.BOLD), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        append("   ")
        append(text)
    }

    /** Rows stored as "label|text" in an alarm's extras. */
    private fun rows(lines: List<String>): List<CharSequence> = lines.mapNotNull { l ->
        val label = l.substringBefore('|', ""); val text = l.substringAfter('|', l)
        if (text.isBlank()) null else if (label.isBlank()) text else row(label, text)
    }

    /** The app's accent as the person has it, so Quado's own notifications wear the app's colour. */
    private fun accent(context: Context, s: com.quadrant.core.data.Settings): Int {
        val dark = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val p = com.quadrant.ui.paletteFor(com.quadrant.core.data.ThemeMode.fromKey(s.themeMode), com.quadrant.core.data.AppPalette.fromKey(s.palette), dark)
        return android.graphics.Color.argb((p.accent.alpha * 255).toInt(), (p.accent.red * 255).toInt(), (p.accent.green * 255).toInt(), (p.accent.blue * 255).toInt())
    }

    /** A colour for a brief row: its box, an event's own colour, or the habit orange; greys in black and white. */
    private fun hue(key: String, s: com.quadrant.core.data.Settings): Int {
        val ink = com.quadrant.core.data.ThemeMode.fromKey(s.themeMode).fixedAccent
        val c = BOX_COLORS[key] ?: when (key) {
            "event" -> BOX_COLORS["schedule"]!!
            "habit" -> 0xFFE08A3C.toInt()
            com.quadrant.core.data.TODO_LIST -> 0xFF8FA3BF.toInt()
            else -> com.quadrant.core.data.TaskColor.fromKey(key).takeIf { it != com.quadrant.core.data.TaskColor.NONE }?.argb?.toInt() ?: BOX_COLORS["schedule"]!!
        }
        if (!ink) return c
        val l = (0.2126f * android.graphics.Color.red(c) + 0.7152f * android.graphics.Color.green(c) + 0.0722f * android.graphics.Color.blue(c)).toInt().coerceIn(0, 255)
        return android.graphics.Color.rgb(l, l, l)
    }

    private fun openApp(context: Context, code: Int, fill: Intent.() -> Unit): PendingIntent = PendingIntent.getActivity(
        context, code,
        Intent(context, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP).apply(fill),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** One pending reminder, ready to be handed to AlarmManager. */
    data class Armed(
        val requestCode: Int, val at: Long, val kind: String, val id: String, val title: String, val body: String, val date: String = "",
        val due: Long = 0L, val sub: String = "", val color: Int = 0,
        val lines: List<String> = emptyList(),
    ) {
        /** Time and wording together: a renamed task has to be re-armed, not left as it was. */
        val stamp: String get() = "$at:${(title + '\u0000' + body + '\u0000' + sub + '\u0000' + due + '\u0000' + lines.joinToString("\u0001")).hashCode()}"
    }

    /**
     * Computes the upcoming reminders from the current tasks and events and
     * re-arms them. Safe to call often; it cancels what it armed last time first.
     *
     * [force] arms everything again, not only what changed: after a reboot, a clock or time
     * zone change, or at launch, Android may have dropped alarms the record says are set.
     */
    private val rescheduling = kotlinx.coroutines.sync.Mutex()

    /** Off the main thread and one at a time (7.6.10): it walks every task and series, and two at once raced on the armed set. */
    suspend fun reschedule(context: Context, repo: Repository, force: Boolean = false) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        rescheduling.withLock {
            rescheduleNow(context, repo, force)
            runCatching { scheduleNewDay(context) }
        }
    }

    private suspend fun rescheduleNow(context: Context, repo: Repository, force: Boolean) {
        val settings = repo.settingsNow()
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)

        // What was armed last time, as "code@stamp" where the stamp covers the time *and* the
        // words, so a renamed task re-arms instead of firing with its old title.
        val before = prefs.getStringSet("armed", emptySet()).orEmpty().mapNotNull { s ->
            val code = s.substringBefore('@').toIntOrNull() ?: return@mapNotNull null
            code to s.substringAfter('@', "")
        }.toMap()
        fun cancel(code: Int) = am.cancel(pending(context, code, Intent(context, ReminderReceiver::class.java).setAction(ACTION_FIRE)))

        if (!settings.notificationsEnabled) {
            before.keys.forEach(::cancel)
            prefs.edit().putStringSet("armed", emptySet()).apply()
            // Their own alarms clear themselves when notifications are off.
            scheduleMorning(context, settings)
            scheduleTomorrow(context, settings)
            return
        }

        val now = nowMillis()
        val today = LocalDate.now()
        val armed = mutableListOf<Armed>()

        val tasks = repo.tasksNow()
        // A task on the calendar reminds once, as the task, but only when it really covers its
        // event: it has a day, and the event doesn't repeat (a weekly class in the matrix still
        // reminds every week through its event).
        val coveredEvents = tasks.filter { !it.done && it.reminderMin != Reminder.NONE && it.linkedEventId.isNotBlank() && it.dueDate.isNotBlank() }.map { it.linkedEventId }.toSet()
        tasks.forEach { t ->
            if (t.done || t.reminderMin == Reminder.NONE || t.dueDate.isBlank()) return@forEach
            val due = Dates.millisOf(t.dueDate, t.effectiveTime) ?: return@forEach
            val at = due - t.reminderMin * 60_000L
            if (at > now) armed += Armed(
                requestCode = ("task:" + t.id).hashCode(),
                at = at, kind = "task", id = t.id, title = t.text,
                body = "Due " + whenLabel(t.dueDate, t.dueTime.ifBlank { null }).let { w -> if (w.startsWith("Today") || w.startsWith("Tomorrow")) w.replaceFirstChar { it.lowercase() } else w } + place(t.location),
                due = due, sub = com.quadrant.core.data.boxName(t.quadrant), color = BOX_COLORS[t.quadrant] ?: 0xFF8FA3BF.toInt(),
                lines = listOfNotNull(
                    "Due|" + whenLabel(t.dueDate, t.dueTime.ifBlank { null }),
                    t.location.takeIf { it.isNotBlank() }?.let { "Where|${it.trim()}" },
                    t.subtasks.takeIf { it.isNotEmpty() }?.let { st -> "Steps|${st.count { it.done }} of ${st.size} done" + (st.firstOrNull { !it.done }?.let { " · next: ${it.text}" } ?: "") },
                    t.deadline.takeIf { it.isNotBlank() && it != t.dueDate }?.let { "Deadline|" + whenLabel(it, null) },
                    t.description.lineSequence().firstOrNull { it.isNotBlank() }?.let { "Note|" + it.trim().take(90) },
                ),
            )
        }
        repo.eventsNow().forEach { ev ->
            if (ev.reminderMin == Reminder.NONE || ev.isGenerated) return@forEach
            if (ev.id in coveredEvents && com.quadrant.core.data.Repeat.fromKey(ev.repeat) == com.quadrant.core.data.Repeat.NONE) return@forEach
            // The first occurrence whose reminder is still ahead: today's may already have fired.
            var from = today
            var next: com.quadrant.core.data.Event? = null
            var at = 0L
            // Stops at the first one ahead (it used to look twelve times whatever it found).
            for (step in 0 until 12) {
                val occ = Dates.nextOccurrence(ev, from) ?: break
                val t = (Dates.millisOf(occ.date, occ.time) ?: break) - ev.reminderMin * 60_000L
                if (t > now) { next = occ; at = t; break }
                from = (Dates.parseIso(occ.date) ?: break).plusDays(1)
            }
            val occ = next ?: return@forEach
            if (at > now) armed += Armed(
                requestCode = ("event:" + ev.id).hashCode(),
                at = at, kind = "event", id = ev.id, title = ev.title,
                body = whenLabel(occ.date, if (occ.allDay) null else occ.time, if (occ.allDay) 0 else occ.durationMin) + place(ev.location),
                date = occ.date,
                due = at + ev.reminderMin * 60_000L, sub = "Event", color = BOX_COLORS["schedule"]!!,
                lines = listOfNotNull(
                    "When|" + whenLabel(occ.date, if (occ.allDay) null else occ.time, if (occ.allDay) 0 else occ.durationMin),
                    ev.location.takeIf { it.isNotBlank() }?.let { "Where|${it.trim()}" },
                    com.quadrant.core.data.Repeat.fromKey(ev.repeat).takeIf { it != com.quadrant.core.data.Repeat.NONE }?.let { "Repeats|" + Dates.repeatSummary(ev) },
                    ev.notes.lineSequence().firstOrNull { it.isNotBlank() }?.let { "Note|" + it.trim().take(90) },
                ),
            )
        }

        // Up next (7.19.0): connected calendars tap five minutes before each timed event of the next day,
        // with Take notes. Their events live outside Quado's data, so they re-arm whenever this runs (each opening, boot, a new day).
        val lead = com.quadrant.core.data.LinkedCalendars.UP_NEXT_MIN
        val memoryNotes = if (com.quadrant.core.licence.Keys.planOf(settings.licenceKey).has(com.quadrant.core.data.Feature.MEETING_MEMORY)) repo.notesNow() else null
        Dates.occurrencesBetween(com.quadrant.app.calendar.PhoneCalendars.events(context, settings.phoneCalendars, java.time.LocalDate.now(), java.time.LocalDate.now().plusDays(2)), today, today.plusDays(1))
            .filter { !it.allDay }
            .mapNotNull { occ -> Dates.millisOf(occ.date, occ.time)?.let { occ to it } }
            .filter { (_, start) -> start - lead * 60_000L > now && start - now < 26 * 3_600_000L }
            .sortedBy { it.second }
            .take(12)
            .forEach { (occ, start) ->
                armed += Armed(
                    requestCode = ("linked:" + occ.id + ":" + occ.date).hashCode(),
                    at = start - lead * 60_000L, kind = "event", id = occ.id, title = occ.title,
                    body = whenLabel(occ.date, occ.time, occ.durationMin) + place(occ.location),
                    date = occ.date, due = start, sub = "Up next", color = BOX_COLORS["schedule"]!!,
                    lines = listOfNotNull(
                        "When|" + whenLabel(occ.date, occ.time, occ.durationMin),
                        occ.location.takeIf { it.isNotBlank() }?.let { "Where|${it.trim()}" },
                        "Calendar|" + com.quadrant.core.data.LinkedCalendars.name(occ.category),
                        // Meeting memory (Plus): what was left open last time, so the meeting starts where it stopped.
                        memoryNotes?.let { com.quadrant.core.data.LinkedCalendars.lastTime(it, occ) }?.let { com.quadrant.core.data.LinkedCalendars.leftOpen(it) }?.takeIf { it.isNotEmpty() }
                            ?.let { open -> "Left open|" + open.first() + if (open.size > 1) " and ${open.size - 1} more" else "" },
                    ),
                )
            }

        // Habit nudges: today's, or tomorrow's once today's time has gone — not once ticked.
        repo.habitsNow().forEach { h ->
            if (h.remindAt.isBlank()) return@forEach
            val day = listOf(today, today.plusDays(1)).firstOrNull { d ->
                h.isFor(d) && !h.doneOn(d) && (Dates.millisOf(d.toString(), h.remindAt) ?: 0L) > now
            } ?: return@forEach
            armed += Armed(
                requestCode = ("habit:" + h.id).hashCode(), at = Dates.millisOf(day.toString(), h.remindAt)!!,
                kind = "habit", id = h.id, title = h.title,
                body = h.streak(today).let { if (it > 0) "Keep your $it day streak going" else "Tick it off to start a streak" },
                sub = "Habit", color = 0xFFE08A3C.toInt(),
                date = day.toString(),
            )
        }

        val horizon = now + HORIZON_DAYS * 24 * 3600_000L
        val batch = armed.filter { it.at <= horizon }.sortedBy { it.at }.take(MAX_ARMED)
        val wanted = batch.associateBy { it.requestCode }
        // Gone: cancel. New or moved: (re)arm. Unchanged: leave alone — with hundreds of
        // reminders, re-arming everything on every edit was the slowest thing in a save.
        before.keys.filter { it !in wanted }.forEach(::cancel)
        batch.filter { force || before[it.requestCode] != it.stamp }.forEach { a ->
            val intent = Intent(context, ReminderReceiver::class.java).setAction(ACTION_FIRE)
                .putExtra(EXTRA_KIND, a.kind).putExtra(EXTRA_ID, a.id).putExtra(EXTRA_TITLE, a.title).putExtra(EXTRA_BODY, a.body).putExtra(EXTRA_DATE, a.date)
                .putExtra(EXTRA_DUE, a.due).putExtra(EXTRA_SUB, a.sub).putExtra(EXTRA_COLOR, a.color)
                .putStringArrayListExtra(EXTRA_LINES, ArrayList(a.lines))
            setAlarm(am, a.at, pending(context, a.requestCode, intent))
        }
        prefs.edit().putStringSet("armed", batch.map { "${it.requestCode}@${it.stamp}" }.toSet()).apply()

        scheduleMorning(context, settings)
        scheduleTomorrow(context, settings)
        if (force && settings.focusEndAt > now) scheduleFocusEnd(context, settings.focusEndAt, repo.tasksNow().firstOrNull { it.id == settings.focusTaskId }?.text.orEmpty())
        Places.retire(context)
    }

    /** The next Auto Brief, on the next day it's picked for, or none when it's off (7.7.6). */
    fun scheduleMorning(context: Context, settings: com.quadrant.core.data.Settings, fired: Int? = null) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        // One alarm per brief (7.18.3): with one shared alarm, a second brief at the same minute, or one a late
        // alarm slept past, never came. Each carries which brief it is; a slot that's gone gets its alarm cancelled.
        val due = if (settings.notificationsEnabled) com.quadrant.core.data.AutoBrief.nextAll(settings).toMap() else emptyMap()
        val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val edit = prefs.edit()
        val more = com.quadrant.core.data.AutoBrief.more(settings)
        (-1 until com.quadrant.core.data.AutoBrief.MAX_MORE).forEach { slot ->
            val base = Intent(context, ReminderReceiver::class.java).setAction(ACTION_MORNING)
            // Asked before pending() makes one: a reboot or force stop wipes every alarm.
            val stillSet = PendingIntent.getBroadcast(context, briefCode(slot), base, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) != null
            val pi = pending(context, briefCode(slot), base.putExtra(EXTRA_SLOT, slot))
            val at = due[slot]?.toEpochMillis()
            // What this slot is, so an edit or a removal that shifts the list re-arms it rather than waiting on an old alarm.
            val sig = if (slot < 0) "${settings.morningSummaryTime}|${settings.autoBriefDays}" else more.getOrNull(slot)?.let { "${it.time}|${it.days}|${it.cover.key}" }.orEmpty()
            val armed = prefs.getLong("brief_at_$slot", 0L)
            // Its time has passed but Android is still holding it (Doze): leave it to arrive, unless it just did.
            val late = slot != fired && stillSet && armed in (now - 6 * 3600_000L)..now && prefs.getString("brief_sig_$slot", null) == sig
            when {
                at == null -> { am.cancel(pi); pi.cancel(); edit.remove("brief_at_$slot").remove("brief_sig_$slot") }
                !late -> { setAlarm(am, at, pi); edit.putLong("brief_at_$slot", at).putString("brief_sig_$slot", sig) }
            }
        }
        edit.apply()
    }

    /** The first brief keeps its old alarm and notification number; the more briefs get their own. */
    private fun briefCode(slot: Int) = if (slot < 0) MORNING_REQUEST else MORE_BRIEF_REQUEST + slot

    /**
     * Auto Brief (7.7.6): the day in rows, each event at its time and each task with its box's dot,
     * in the app's accent, with Open today and Brief me. Nothing at all on a day with nothing in it,
     * unless [force] (Settings → Show me now).
     */
    suspend fun postMorning(context: Context, repo: Repository, force: Boolean = false, slot: Int = -1): Boolean {
        if (!hasPermission(context)) return false
        ensureChannels(context)
        val s = repo.settingsNow()
        // Notifications off: no brief from an alarm still on its way (Show me now is the person asking).
        if (!s.notificationsEnabled && !force) return false
        val today = LocalDate.now()
        val brief = com.quadrant.core.data.AutoBrief.buildFor(s, slot, repo.tasksNow(), repo.eventsNow(), repo.habitsNow(), today, force = force) ?: return false
        // The day the brief is about: tomorrow for an evening brief, so its picture shows that day.
        val shown = if (com.quadrant.core.data.AutoBrief.more(s).getOrNull(slot)?.cover == com.quadrant.core.data.AutoBrief.Cover.TOMORROW) today.plusDays(1) else today
        // The day itself, to read: the same list the calendar shows for a tapped day.
        val open = openApp(context, briefCode(slot)) { putExtra(MainActivity.EXTRA_DAY, shown.toString()) }
        val ask = openApp(context, briefCode(slot) + 100) { putExtra(MainActivity.EXTRA_BRIEF, true) }
        var builderStyle: android.widget.RemoteViews? = null
        val inbox = NotificationCompat.InboxStyle().setBigContentTitle(brief.title)
        brief.lines.forEach { l -> inbox.addLine(row(l.label, l.text, hue(l.hue, s))) }
        if (brief.lines.isEmpty()) inbox.addLine(brief.headline)
        brief.week.take(if (brief.lines.isEmpty()) 6 else 3).forEachIndexed { i, w -> inbox.addLine(if (i == 0) row("This week", w) else w) }
        // The header names what this is; which days it comes on belongs in Settings (7.7.7).
        inbox.setSummaryText(if (brief.more > 0) "Auto Brief · and ${brief.more} more" else "Auto Brief")
        // The day as a picture, with the brief listed under it as text (7.18.3, the user: a picture "to scale" in the
        // app's colours, and the brief below it "in case the phone can't load the image"). Not for a week ahead brief,
        // which is all words; if the picture can't be made, the rows above stand alone.
        val weekBrief = com.quadrant.core.data.AutoBrief.more(s).getOrNull(slot)?.cover == com.quadrant.core.data.AutoBrief.Cover.WEEK
        val onDay = Dates.occurrencesBetween(repo.eventsNow().filter { !it.inTrash && !it.isGenerated }, shown, shown)
        val dark = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val picture = if (weekBrief) null else runCatching {
            BriefPicture.draw(context, s, brief, shown, repo.tasksNow(), onDay, dark, accent(context, s)) { hue(it, s) }
        }.getOrNull()
        val style: NotificationCompat.Style = if (picture == null) inbox else {
            val lines = brief.lines.map { l -> row(l.label, l.text, hue(l.hue, s)) } +
                brief.week.take(2).mapIndexed { i, w -> if (i == 0) row("This week", w) else w }
            // Android gives a custom expanded notification 256dp: title, picture and four lines of text fit.
            val shownLines = lines.take(if (lines.size > 4) 3 else 4)
            val more = lines.size - shownLines.size + brief.more
            val text = android.text.SpannableStringBuilder().apply {
                (if (shownLines.isEmpty()) listOf<CharSequence>(brief.headline) else shownLines).forEachIndexed { i, l -> if (i > 0) append("\n"); append(l) }
                if (more > 0) append("\nand $more more in Quado")
            }
            val views = android.widget.RemoteViews(context.packageName, R.layout.notification_brief).apply {
                setImageViewBitmap(R.id.brief_picture, picture)
                setTextViewText(R.id.brief_title, brief.title)
                setTextViewText(R.id.brief_rows, text)
            }
            builderStyle = views
            NotificationCompat.DecoratedCustomViewStyle()
        }
        val n = NotificationCompat.Builder(context, SUMMARY_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(brief.title)
            .setContentText(brief.headline)
            .setStyle(style)
            .apply { builderStyle?.let { setCustomBigContentView(it) } }
            .setColor(accent(context, s))
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setSilent(true)
            .setAutoCancel(true)
            .setContentIntent(open)
            .addAction(0, if (shown == today) "Open today" else "Open tomorrow", open)
            .addAction(0, "Brief me", ask)
            .build()
        return runCatching { NotificationManagerCompat.from(context).notify(briefCode(slot), n) }.isSuccess
    }

    /** Just after midnight, one inexact wake that moves the widgets on a day (7.6.10; their own 30 minute timers are off). */
    fun scheduleNewDay(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(context, NEW_DAY_REQUEST, Intent(context, ReminderReceiver::class.java).setAction(ACTION_NEW_DAY))
        val at = kotlinx.datetime.LocalDate.now().plusDays(1).atTime(0, 1).toEpochMillis()
        am.setAndAllowWhileIdle(AlarmManager.RTC, at, pi)
    }

    /** The next Plan tomorrow nudge, at the time picked in Settings, or none when it's off (7.2.0). */
    fun scheduleTomorrow(context: Context, settings: com.quadrant.core.data.Settings) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(context, TOMORROW_REQUEST, Intent(context, ReminderReceiver::class.java).setAction(ACTION_TOMORROW))
        if (settings.planTomorrowAt.isBlank() || !settings.notificationsEnabled) { am.cancel(pi); return }
        val now = nowMillis()
        val today = LocalDate.now()
        val at = listOf(today, today.plusDays(1)).mapNotNull { Dates.millisOf(it.toString(), settings.planTomorrowAt) }.firstOrNull { it > now } ?: return
        setAlarm(am, at, pi)
    }

    /** The evening nudge: what's left and what's on tomorrow, opening the Plan tomorrow sheet. */
    suspend fun postTomorrow(context: Context, repo: Repository) {
        if (!hasPermission(context) || !repo.settingsNow().notificationsEnabled) return
        ensureChannels(context)
        val open = PendingIntent.getActivity(
            context, TOMORROW_REQUEST,
            Intent(context, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_TOMORROW, true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val s = repo.settingsNow()
        val today = LocalDate.now()
        val tasks = repo.tasksNow(); val events = repo.eventsNow()
        val body = com.quadrant.core.assist.Tomorrow.nudge(today, tasks, events)
        // Rows, not a sentence (7.7.6): what's left, then tomorrow's first things at their times.
        val left = com.quadrant.core.assist.Tomorrow.leftovers(today, tasks)
        val on = com.quadrant.core.assist.Tomorrow.events(today, events)
        val inbox = NotificationCompat.InboxStyle().setBigContentTitle("Plan tomorrow")
        inbox.addLine(row("Left today", if (left.isEmpty()) "Nothing, nicely done" else "${left.size} " + (if (left.size == 1) "task" else "tasks") + ": " + left.take(2).joinToString(", ") { it.text }))
        if (on.isEmpty()) inbox.addLine(row("Tomorrow", "Nothing on the calendar yet"))
        on.take(4).forEach { e -> inbox.addLine(row(if (e.allDay) "All day" else Dates.timeShort(e.time), e.title, hue("event", s))) }
        if (on.size > 4) inbox.setSummaryText("and ${on.size - 4} more tomorrow")
        val n = NotificationCompat.Builder(context, TOMORROW_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Plan tomorrow")
            .setContentText(body)
            .setStyle(inbox)
            .setColor(accent(context, s))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setSilent(true)
            .setAutoCancel(true)
            .setContentIntent(open)
            .addAction(0, "Pick top three", open)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(TOMORROW_REQUEST, n) }
    }

    /** Arms (or clears) the "focus session over" alarm. */
    fun scheduleFocusEnd(context: Context, endAt: Long, taskTitle: String, halfAt: Long = 0L) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, ReminderReceiver::class.java).setAction(ACTION_FOCUS_END).putExtra(EXTRA_TITLE, taskTitle)
        val pi = pending(context, FOCUS_REQUEST, intent)
        if (endAt <= 0L) am.cancel(pi) else setAlarm(am, endAt, pi)
        // The focus buddy's halfway check in, when it's on; a stopped session cancels it too.
        val half = pending(context, FOCUS_HALF_REQUEST, Intent(context, ReminderReceiver::class.java).setAction(ACTION_FOCUS_HALF).putExtra(EXTRA_TITLE, taskTitle))
        if (endAt <= 0L || halfAt <= 0L) am.cancel(half) else setAlarm(am, halfAt, half)
    }

    /** The focus buddy (7.21.0): a quiet, warm line halfway through, or the debrief at the end. */
    fun postFocusBuddy(context: Context, text: String) {
        if (!hasPermission(context)) return
        ensureChannels(context)
        val open = PendingIntent.getActivity(
            context, FOCUS_HALF_REQUEST,
            Intent(context, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, FOCUS_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Focus buddy")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setSubText("Focus")
            .setColor(BOX_COLORS["do"]!!)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(FOCUS_HALF_REQUEST, n) }
    }

    private fun setAlarm(am: AlarmManager, at: Long, pi: PendingIntent) {
        val exactAllowed = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (exactAllowed) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    private fun pending(context: Context, code: Int, intent: Intent): PendingIntent =
        PendingIntent.getBroadcast(context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    /** The box colours, as the notification's accent (the app's own hues, not the theme's). */
    private val BOX_COLORS = mapOf(
        "do" to 0xFFE0603F.toInt(), "schedule" to 0xFF1A93A8.toInt(), "delegate" to 0xFFC7772A.toInt(), "eliminate" to 0xFF6A8BA0.toInt(),
    )

    private fun place(location: String) = if (location.isBlank()) "" else " · ${location.trim()}"

    /**
     * When, as briefly as it can be said (7.0.8, the user: "make the notifications look better and
     * more concise"): "6:00 PM", "Tomorrow 9:00 AM", "Oct 14", "6:00 to 7:00 PM". How long is left
     * is not written here: it went stale as soon as the notification sat for a minute, so the header
     * counts down to [EXTRA_DUE] live instead.
     */
    private fun whenLabel(date: String, time: String?, durationMin: Int = 0): String {
        val day = when (Dates.daysUntil(date)) {
            0L -> ""
            1L -> "Tomorrow"
            else -> Dates.prettyIso(date)
        }
        val clock = time?.let { start ->
            if (durationMin <= 0) Dates.time12(start)
            else {
                val end = runCatching { kotlinx.datetime.LocalTime.parse(start.take(5)).plusMinutes(durationMin.toLong()).toString().take(5) }.getOrNull()
                val a = Dates.time12(start); val b = end?.let { Dates.time12(it) }
                when {
                    b == null -> a
                    // "6:00 to 7:00 PM" when both share the half of the day.
                    a.takeLast(2) == b.takeLast(2) -> a.dropLast(3) + " to " + b
                    else -> "$a to $b"
                }
            }
        }
        return listOf(day, clock.orEmpty()).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Today" }
    }

    fun post(
        context: Context, kind: String, id: String, title: String, body: String, date: String = "",
        due: Long = 0L, sub: String = "", color: Int = 0, lines: List<String> = emptyList(),
    ) {
        if (!hasPermission(context)) return
        ensureChannels(context)
        // A tap opens the thing to read, as a note opens; editing is one more tap from there.
        val open = PendingIntent.getActivity(
            context, ("open:$kind:$id").hashCode(),
            Intent(context, MainActivity::class.java)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .apply {
                    when (kind) {
                        "task" -> putExtra(MainActivity.EXTRA_TASK, id).putExtra(MainActivity.EXTRA_VIEW, true)
                        "event" -> putExtra(MainActivity.EXTRA_EVENT, id).putExtra(MainActivity.EXTRA_VIEW, true).putExtra(MainActivity.EXTRA_DATE, date)
                        "habit" -> putExtra(MainActivity.EXTRA_HABITS, true)
                    }
                },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // One line under the title, a tint from the box, and the header saying which box and how
        // long is left ("Quado · Delegate · in 10m"), kept true as time passes.
        val builder = NotificationCompat.Builder(context, if (kind == "habit") HABIT_CHANNEL else CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title.trim().trimEnd('.'))
            .setContentText(body)
            .setPriority(if (kind == "habit") NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_HIGH)
            .setCategory(if (kind == "event") NotificationCompat.CATEGORY_EVENT else NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            // Grouped from the start: moving one into a group later left Android's own empty group row behind.
            // Habit nudges have their own channel and group, so they never fold under "N reminders".
            .setGroup(if (kind == "habit") "$GROUP.habits" else GROUP)
        if (sub.isNotBlank()) builder.setSubText(sub)
        if (color != 0) builder.setColor(color)
        // Opened out, the details are rows (7.7.6, the user: notifications "isn't just one big block of
        // text"): when, where, the steps, the note, each with its label.
        val shown = rows(lines)
        if (shown.size >= 2 || shown.size == 1 && lines.none { it.startsWith("Due|") || it.startsWith("When|") }) {
            val inbox = NotificationCompat.InboxStyle().setBigContentTitle(title.trim().trimEnd('.'))
            shown.forEach { inbox.addLine(it) }
            builder.setStyle(inbox)
        }
        if (due > 0L) builder.setWhen(due).setShowWhen(true) else builder.setShowWhen(false)
        val code = ("$kind:$id").hashCode()
        if (kind == "task") {
            val done = PendingIntent.getBroadcast(
                context, ("done:$id").hashCode(),
                Intent(context, ReminderReceiver::class.java).setAction(ACTION_DONE).putExtra(EXTRA_ID, id),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "Done", done)
        }
        if (kind == "habit") {
            // Ticked off from the nudge itself (7.7.6).
            val done = PendingIntent.getBroadcast(
                context, ("habitdone:$id").hashCode(),
                Intent(context, ReminderReceiver::class.java).setAction(ACTION_HABIT_DONE).putExtra(EXTRA_ID, id).putExtra(EXTRA_DATE, date),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "Done for today", done)
        }
        if (kind == "event") {
            // One tap from "it's starting" to notes for it, the way the website's What's next panel shows (7.19.0).
            builder.addAction(0, "Take notes", openApp(context, ("notes:$id").hashCode()) { putExtra(MainActivity.EXTRA_NOTES, true) })
        }
        if (kind != "habit") {
            // The same reminder again in ten minutes, words and all.
            val again = Intent(context, ReminderReceiver::class.java).setAction(ACTION_SNOOZE)
                .putExtra(EXTRA_KIND, kind).putExtra(EXTRA_ID, id).putExtra(EXTRA_TITLE, title).putExtra(EXTRA_BODY, body)
                .putExtra(EXTRA_DATE, date).putExtra(EXTRA_DUE, due).putExtra(EXTRA_SUB, sub).putExtra(EXTRA_COLOR, color)
                .putStringArrayListExtra(EXTRA_LINES, ArrayList(lines))
            builder.addAction(0, "Snooze $SNOOZE_MIN min", PendingIntent.getBroadcast(context, ("snooze:$kind:$id").hashCode(), again, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        }
        runCatching { NotificationManagerCompat.from(context).notify(code, builder.build()) }
        summarise(context)
    }

    /** Puts a reminder back up in [SNOOZE_MIN] minutes, as it was. */
    fun snooze(context: Context, intent: Intent) {
        val kind = intent.getStringExtra(EXTRA_KIND) ?: return
        val id = intent.getStringExtra(EXTRA_ID) ?: return
        NotificationManagerCompat.from(context).cancel(("$kind:$id").hashCode())
        summarise(context, gone = ("$kind:$id").hashCode())
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val fire = Intent(intent).setAction(ACTION_FIRE).setComponent(android.content.ComponentName(context, ReminderReceiver::class.java))
        setAlarm(am, nowMillis() + SNOOZE_MIN * 60_000L, pending(context, ("snoozed:$kind:$id").hashCode(), fire))
    }

    /**
     * Two or more reminders up at once fold under one line, "2 reminders", with each one's title
     * beneath it; one on its own stands alone. Called after anything is posted or taken down.
     */
    fun summarise(context: Context, gone: Int? = null) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val active = runCatching { nm.activeNotifications.toList() }.getOrDefault(emptyList())
        // [gone] was just taken down; the list may not know yet.
        val mine = active.filter { it.notification.channelId == CHANNEL && it.id != SUMMARY_ID && it.id != gone }
        // Taking a summary down takes everything grouped under it, so it only goes once nothing is
        // left; with one left, Android shows that one on its own anyway.
        if (mine.isEmpty()) { nm.cancel(SUMMARY_ID); return }
        // One left under a summary: the summary stops counting, so the header doesn't say "2 reminders".
        if (mine.size < 2 && active.none { it.id == SUMMARY_ID }) return
        val inbox = NotificationCompat.InboxStyle()
        mine.sortedBy { it.notification.`when` }.take(6).forEach { sbn ->
            val ex = sbn.notification.extras
            val t = ex.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString().orEmpty()
            val b = ex.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString().orEmpty()
            inbox.addLine(if (b.isBlank()) t else row(t, b))
        }
        if (mine.size > 1) inbox.setSummaryText("${mine.size} reminders")
        val summary = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (mine.size > 1) "${mine.size} reminders" else "1 reminder")
            .setContentText(mine.mapNotNull { it.notification.extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString() }.joinToString(", "))
            .setStyle(inbox)
            .setGroup(GROUP)
            .setGroupSummary(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setColor(0xFF00696A.toInt())
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
        runCatching { NotificationManagerCompat.from(context).notify(SUMMARY_ID, summary.build()) }
    }

    fun postFocusDone(context: Context, taskTitle: String) {
        if (!hasPermission(context)) return
        ensureChannels(context)
        val open = PendingIntent.getActivity(
            context, FOCUS_REQUEST,
            Intent(context, MainActivity::class.java).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, FOCUS_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Focus session complete")
            .setContentText(if (taskTitle.isBlank()) "Time for a break." else "$taskTitle · time for a break")
            .setSubText("Focus")
            .setColor(BOX_COLORS["do"]!!)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(FOCUS_REQUEST, n) }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Reminders.ACTION_FIRE -> {
                val kind = intent.getStringExtra(Reminders.EXTRA_KIND) ?: "task"
                val id = intent.getStringExtra(Reminders.EXTRA_ID).orEmpty()
                val date = intent.getStringExtra(Reminders.EXTRA_DATE).orEmpty()
                val result = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    val repo = Repository(context)
                    // A snooze outlives a tick, a delete or notifications going off: check before it shows.
                    val waiting = runCatching {
                        repo.settingsNow().notificationsEnabled && when (kind) {
                            "task" -> repo.tasksNow().any { it.id == id && !it.done && !it.inTrash }
                            "habit" -> repo.habitsNow().any { h -> h.id == id && !h.doneOn(com.quadrant.core.time.Dates.parseIso(date) ?: LocalDate.now()) }
                            // Connected calendars' events live outside Quado's data.
                            else -> id.startsWith("ph:") || id.startsWith("lk:") || repo.eventsNow().any { it.id == id && !it.inTrash }
                        }
                    }.getOrDefault(true)
                    if (waiting) Reminders.post(
                        context, kind = kind, id = id,
                        title = intent.getStringExtra(Reminders.EXTRA_TITLE) ?: "Reminder",
                        body = intent.getStringExtra(Reminders.EXTRA_BODY).orEmpty(),
                        date = date,
                        due = intent.getLongExtra(Reminders.EXTRA_DUE, 0L),
                        sub = intent.getStringExtra(Reminders.EXTRA_SUB).orEmpty(),
                        color = intent.getIntExtra(Reminders.EXTRA_COLOR, 0),
                        lines = intent.getStringArrayListExtra(Reminders.EXTRA_LINES).orEmpty(),
                    )
                    // Repeating events need their next occurrence armed.
                    runCatching { Reminders.reschedule(context, repo) }
                    result.finish()
                }
            }
            Reminders.ACTION_MORNING -> {
                val result = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    val repo = Repository(context)
                    // Delivered: from here it's no longer waiting late, whatever happens below.
                    context.getSharedPreferences("reminders", Context.MODE_PRIVATE).edit().remove("brief_at_${intent.getIntExtra(Reminders.EXTRA_SLOT, -1)}").apply()
                    runCatching { Reminders.postMorning(context, repo, slot = intent.getIntExtra(Reminders.EXTRA_SLOT, -1)) }
                    runCatching { Reminders.scheduleMorning(context, repo.settingsNow(), fired = intent.getIntExtra(Reminders.EXTRA_SLOT, -1)) }
                    result.finish()
                }
            }
            Reminders.ACTION_NEW_DAY -> {
                val result = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    runCatching { com.quadrant.app.widget.refreshWidgets(context) }
                    // Up next only looks a day ahead, so each new day arms the next one's meetings.
                    runCatching { Reminders.reschedule(context, Repository(context)) }
                    runCatching { Reminders.scheduleNewDay(context) }
                    result.finish()
                }
            }
            Reminders.ACTION_TOMORROW -> {
                val result = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    val repo = Repository(context)
                    runCatching { Reminders.postTomorrow(context, repo) }
                    runCatching { Reminders.scheduleTomorrow(context, repo.settingsNow()) }
                    result.finish()
                }
            }
            Reminders.ACTION_DONE -> {
                val id = intent.getStringExtra(Reminders.EXTRA_ID) ?: return
                NotificationManagerCompat.from(context).cancel(("task:$id").hashCode())
                Reminders.summarise(context, gone = ("task:$id").hashCode())
                val result = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    Repository(context).toggleTask(id, to = true)
                    result.finish()
                }
            }
            Reminders.ACTION_SNOOZE -> Reminders.snooze(context, intent)
            Reminders.ACTION_HABIT_DONE -> {
                val id = intent.getStringExtra(Reminders.EXTRA_ID) ?: return
                NotificationManagerCompat.from(context).cancel(("habit:$id").hashCode())
                Reminders.summarise(context, gone = ("habit:$id").hashCode())
                val day = intent.getStringExtra(Reminders.EXTRA_DATE)?.let { com.quadrant.core.time.Dates.parseIso(it) } ?: LocalDate.now()
                val result = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    // Only ever ticks: a second tap, or one after the app ticked it, never unticks.
                    Repository(context).setHabitDone(id, day)
                    result.finish()
                }
            }
            Reminders.ACTION_FOCUS_HALF -> {
                val result = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    val s = Repository(context).settingsNow()
                    if (s.focusEndAt > System.currentTimeMillis() && s.notificationsEnabled) Reminders.postFocusBuddy(context, com.quadrant.core.data.FocusBuddy.halfway(intent.getStringExtra(Reminders.EXTRA_TITLE).orEmpty(), (s.focusEndAt / 60_000L).toInt()))
                    result.finish()
                }
            }
            Reminders.ACTION_FOCUS_END -> {
                val title = intent.getStringExtra(Reminders.EXTRA_TITLE).orEmpty()
                val result = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    val repo = Repository(context)
                    val s = repo.settingsNow()
                    // With the focus buddy on, the end asks for the next small step (7.21.0).
                    if (com.quadrant.core.data.FocusBuddy.on(s, s.focusLengthMin)) Reminders.postFocusBuddy(context, com.quadrant.core.data.FocusBuddy.debrief(title, s.focusLengthMin))
                    else Reminders.postFocusDone(context, title)
                    if (s.focusEndAt > 0L) repo.stopFocus(completed = true, minutes = s.focusLengthMin)
                    result.finish()
                }
            }
        }
    }
}

/**
 * Alarms don't survive a reboot, and a clock or time zone change leaves them at the old time:
 * arm everything again whenever one of those happens.
 */
class BootReceiver : BroadcastReceiver() {
    private val actions = setOf(
        Intent.ACTION_BOOT_COMPLETED, "android.intent.action.MY_PACKAGE_REPLACED",
        Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
        "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
    )
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in actions) return
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { Reminders.reschedule(context, Repository(context), force = true) }
            // Content trigger jobs don't survive a restart.
            runCatching { com.quadrant.app.calendar.CalendarChangeJob.watch(context, Repository(context).settingsNow().phoneCalendars) }
            result.finish()
        }
    }
}

/**
 * Place reminders used to be the phone's proximity alerts. Places are words now, so this only
 * takes down any alert an older version left armed, once.
 */
object Places {
    fun retire(context: Context) {
        val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
        val before = prefs.getStringSet("places", emptySet()).orEmpty()
        if (before.isEmpty()) return
        before.forEach { id ->
            PendingIntent.getBroadcast(
                context, ("place:$id").hashCode(),
                Intent(context, ReminderReceiver::class.java).setAction("com.quadrant.app.PLACE").putExtra(Reminders.EXTRA_ID, id),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_MUTABLE,
            )?.cancel()
        }
        prefs.edit().remove("places").apply()
    }
}
