package com.quadrant.desktop

import com.quadrant.ui.*

import com.quadrant.core.Log
import com.quadrant.core.data.Content
import com.quadrant.core.data.Reminder
import com.quadrant.core.time.Dates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.TrayState
import com.quadrant.core.time.*

/**
 * Reminders on the desktop. The phone can wake itself with an alarm; a desktop app can only
 * speak while it is running, so this watches the clock every half minute and shows a system
 * notification for anything whose moment has come. Each one fires once per run.
 */
object Reminders {
    /** What a clicked reminder opens: the task or event to read, the habits, or the day. */
    sealed interface Opens {
        data class TaskItem(val id: String) : Opens
        data class EventItem(val id: String, val date: String) : Opens
        data object Habits : Opens
        data object Today : Opens
        /** A day on the calendar (a brief about tomorrow, 7.18.3). */
        data class Day(val date: String) : Opens
        /** The Plan tomorrow overlay (7.2.0). */
        data object Tomorrow : Opens
        /** Up next from a connected calendar (7.19.0): a note for it. */
        data class TakeNotes(val event: com.quadrant.core.data.Event) : Opens
    }

    /** Set by Main: shows the window and opens what the reminder was about. */
    var onOpen: ((Opens) -> Unit)? = null

    /**
     * The tray's notifications can't say which one was clicked, only that the tray was: the last
     * reminder shown, for a few minutes, is what a click on the tray then opens.
     */
    private var lastShown: Pair<Opens, Long>? = null
    fun takeRecent(): Opens? = lastShown?.takeIf { nowMillis() - it.second < 2 * 60_000L }?.first.also { lastShown = null }

    /** notify-send learned --action in libnotify 0.7.10; an older one refuses the whole call. */
    private val notifyActions: Boolean by lazy {
        runCatching {
            val p = ProcessBuilder("notify-send", "--help").redirectErrorStream(true).start()
            val help = p.inputStream.bufferedReader().readText()
            p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)
            "--action" in help
        }.getOrDefault(false)
    }

    private val fired = mutableSetOf<String>()
    private var tray: TrayState? = null
    private var running = false
    /** Where the last tick looked up to: the next one carries on from there, so nothing falls in a gap. */
    private var lastUpTo = 0L

    fun watch(content: Content, scope: CoroutineScope, trayState: TrayState) {
        tray = trayState
        if (running) return
        running = true
        scope.launch {
            while (true) {
                runCatching { tick(content) }.onFailure { Log.w("Reminders", "tick failed: ${it.message}") }
                delay(30_000)
            }
        }
    }

    private suspend fun tick(content: Content) {
        val settings = content.settingsNow()
        if (!settings.notificationsEnabled) return
        val now = nowMillis()
        val soon = now + 30_000
        // Everything due since the last look, up to a few minutes back (a sleeping laptop
        // shouldn't wake up to a pile of yesterday's reminders).
        val from = maxOf(if (lastUpTo == 0L) now else lastUpTo, now - 5 * 60_000L)
        lastUpTo = soon

        val tasks = content.tasksNow()
        // A task on the calendar reminds once, as the task (7.6.9, as on the phone): its event stays quiet.
        // Only when the task really covers it: it has a day, and the event doesn't repeat (as on the phone).
        val covered = tasks.filter { !it.done && it.reminderMin != Reminder.NONE && it.linkedEventId.isNotBlank() && it.dueDate.isNotBlank() }.map { it.linkedEventId }.toSet()
        tasks.filter { !it.done && it.dueDate.isNotBlank() && it.reminderMin != Reminder.NONE }.forEach { t ->
            val at = Dates.millisOf(t.dueDate, t.effectiveTime)?.minus(t.reminderMin * 60_000L) ?: return@forEach
            val stamp = "t:${t.id}:$at:${t.text.hashCode()}"
            if (at in from..soon && stamp !in fired) {
                fired += stamp
                // Lines, not one run of text (7.7.6, as on the phone): when, where, the steps.
                notify(t.text, listOfNotNull(
                    "Due " + whenLine(t.dueDate, t.dueTime),
                    t.location.takeIf { it.isNotBlank() }?.let { "Where: ${it.trim()}" },
                    t.subtasks.takeIf { it.isNotEmpty() }?.let { st -> "Steps: ${st.count { it.done }} of ${st.size} done" },
                ).joinToString("\n"), Opens.TaskItem(t.id))
            }
        }
        val today = Dates.today()
        // Far enough ahead for the longest reminder set ("a week before" from an invite), so it can fire.
        val events = content.eventsNow()
        val ahead = 1L + (events.maxOfOrNull { it.reminderMin.coerceAtLeast(0) } ?: 0) / 1440 + 1
        Dates.occurrencesBetween(events, today, today.plusDays(ahead))
            .filter { it.reminderMin != Reminder.NONE && !(it.id in covered && com.quadrant.core.data.Repeat.fromKey(it.repeat) == com.quadrant.core.data.Repeat.NONE) }
            .forEach { e ->
                val at = Dates.millisOf(e.date, e.time)?.minus(e.reminderMin * 60_000L) ?: return@forEach
                val stamp = "e:${e.id}:$at:${e.title.hashCode()}"
                if (at in from..soon && stamp !in fired) {
                    fired += stamp
                    notify(e.title, listOfNotNull(
                        whenLine(e.date, if (e.allDay) "" else e.time),
                        e.location.takeIf { it.isNotBlank() }?.let { "Where: ${it.trim()}" },
                    ).joinToString("\n"), Opens.EventItem(e.id, e.date))
                }
            }
        // Up next (7.19.0): connected calendars, five minutes before each timed event, opening a note for it.
        val lead = com.quadrant.core.data.LinkedCalendars.UP_NEXT_MIN * 60_000L
        val memoryNotes = if (com.quadrant.core.licence.Keys.planOf(content.settingsNow().licenceKey).has(com.quadrant.core.data.Feature.MEETING_MEMORY)) content.notesNow() else null
        Dates.occurrencesBetween(LinkedDesk.events.value, today, today.plusDays(1)).filter { !it.allDay }
            .forEach { e ->
                val at = (Dates.millisOf(e.date, e.time) ?: return@forEach) - lead
                val stamp = "l:${e.id}:${e.date}:$at"
                if (at in from..soon && stamp !in fired) {
                    fired += stamp
                    notify("Up next: " + e.title, listOfNotNull(
                        whenLine(e.date, e.time),
                        e.location.takeIf { it.isNotBlank() }?.let { "Where: ${it.trim()}" },
                        // Meeting memory (Plus): what was left open last time.
                        memoryNotes?.let { com.quadrant.core.data.LinkedCalendars.lastTime(it, e) }?.let { com.quadrant.core.data.LinkedCalendars.leftOpen(it) }?.takeIf { it.isNotEmpty() }
                            ?.let { open -> "Left open: " + open.first() + if (open.size > 1) " and ${open.size - 1} more" else "" },
                        "Click to take notes",
                    ).joinToString("\n"), Opens.TakeNotes(e))
                }
            }
        // Habit nudges, at their time, unless already ticked today.
        content.habitsNow().filter { it.remindAt.isNotBlank() && it.isFor(today) && !it.doneOn(today) }.forEach { h ->
            val at = Dates.millisOf(today.toString(), h.remindAt) ?: return@forEach
            val stamp = "h:${h.id}:$at"
            if (at in from..soon && stamp !in fired) {
                fired += stamp
                notify(h.title, h.streak(today).let { if (it > 0) "Keep your $it day streak going." else "Tick it off to start a streak." }, Opens.Habits)
            }
        }
        // Auto Brief (7.7.6; the morning summary before), once, at its time, on the days picked.
        if (settings.morningSummary && com.quadrant.core.data.AutoBrief.isDay(settings, today)) {
            val at = Dates.millisOf(today.toString(), settings.morningSummaryTime)
            val stamp = "m:$today"
            if (at != null && at in from..soon && stamp !in fired) {
                fired += stamp
                brief(content, settings, force = false)
            }
        }
        // More briefs (7.18.1): each once a day at its own time, on its own days.
        if (settings.morningSummary) com.quadrant.core.data.AutoBrief.more(settings).forEachIndexed { i, slot ->
            if (!slot.isDay(today)) return@forEachIndexed
            val at = Dates.millisOf(today.toString(), slot.time)
            val stamp = "m$i:$today:${slot.time}:${slot.cover.key}"
            if (at != null && at in from..soon && stamp !in fired) {
                fired += stamp
                brief(content, settings, force = false, slot = i)
            }
        }
        // The evening Plan tomorrow nudge (7.2.0), once, at its time.
        if (settings.planTomorrowAt.isNotBlank()) {
            val at = Dates.millisOf(today.toString(), settings.planTomorrowAt)
            val stamp = "p:$today"
            if (at != null && at in from..soon && stamp !in fired) {
                fired += stamp
                val left = com.quadrant.core.assist.Tomorrow.leftovers(today, content.tasksNow())
                val on = com.quadrant.core.assist.Tomorrow.events(today, content.eventsNow())
                notify("Plan tomorrow", (listOf(if (left.isEmpty()) "Left today: nothing, nicely done" else "Left today: ${left.size} " + (if (left.size == 1) "task" else "tasks")) +
                    (if (on.isEmpty()) listOf("Tomorrow: nothing on the calendar yet") else on.take(4).map { (if (it.allDay) "All day" else Dates.timeShort(it.time)) + "  " + it.title })).joinToString("\n"), Opens.Tomorrow)
            }
        }
    }

    /** Today's Auto Brief as a notification; [force] sends one even on a day with nothing in it (Show me now). */
    suspend fun brief(content: Content, settings: com.quadrant.core.data.Settings, force: Boolean, slot: Int = -1): Boolean {
        val b = com.quadrant.core.data.AutoBrief.buildFor(settings, slot, content.tasksNow(), content.eventsNow(), content.habitsNow(), Dates.today(), force = force) ?: return false
        notify(b.title, (listOf(b.headline) + com.quadrant.core.data.AutoBrief.text(b).lines()).filter { it.isNotBlank() }.joinToString("\n"),
            if (com.quadrant.core.data.AutoBrief.more(settings).getOrNull(slot)?.cover == com.quadrant.core.data.AutoBrief.Cover.TOMORROW) Opens.Day(Dates.today().plusDays(1).toString()) else Opens.Today)
        return true
    }

    private fun whenLine(date: String, time: String): String =
        Dates.prettyIso(date) + if (time.isBlank()) "" else " at ${Dates.timeShort(time)}"

    /** Set by Main: on Linux there is no tray to speak through. */
    var useNotifySend = false

    private fun notify(title: String, body: String, opens: Opens) {
        lastShown = opens to nowMillis()
        // Linux has no tray here, so the desktop's own notifications carry it. Clicking one (or its
        // Open button) opens the thing to read, the way a tapped reminder does on the phone.
        if (useNotifySend) {
            runCatching {
                if (!notifyActions) { ProcessBuilder("notify-send", "--app-name=Quado", "--", title, body).start(); return }
                // With an action notify-send waits for the notification to be clicked or closed, and
                // prints the action picked. It never waits for longer than an hour.
                val p = ProcessBuilder("notify-send", "--app-name=Quado", "--action=default=Open", "--", title, body).start()
                Thread {
                    if (!p.waitFor(1, java.util.concurrent.TimeUnit.HOURS)) { p.destroy(); return@Thread }
                    val picked = runCatching { p.inputStream.bufferedReader().readLine() }.getOrNull()?.trim()
                    if (picked == "default") javax.swing.SwingUtilities.invokeLater { onOpen?.invoke(opens) }
                    else if (p.exitValue() != 0) Log.w("Reminders", "notify-send exited with ${p.exitValue()}")
                }.apply { isDaemon = true }.start()
            }.onFailure { Log.w("Reminders", "notify-send failed: ${it.message}") }
            return
        }
        val state = tray
        if (state == null) { Log.d("Reminders", "$title, $body"); return }
        runCatching { state.sendNotification(Notification(title, body, Notification.Type.Info)) }
            .onFailure { Log.w("Reminders", "could not show a notification: ${it.message}") }
    }
}
