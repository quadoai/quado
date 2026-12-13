package com.quadrant.core.assist

import com.quadrant.core.data.CalendarView
import com.quadrant.core.data.Event
import com.quadrant.core.data.Note
import com.quadrant.core.data.NotesView
import com.quadrant.core.data.Purpose
import com.quadrant.core.data.Settings
import com.quadrant.core.data.TODO_LIST
import com.quadrant.core.data.Task
import com.quadrant.core.data.ThemeMode
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import com.quadrant.core.time.*

/**
 * Quado sets the app up around the person (7.0.0, Plus; the user: "those with themes, and those
 * who type into Quado what they do, should allow Quado, with the permission of the user, to
 * re-create Quado using the information of the users to build the best preference environment").
 *
 * Only with their yes ([Settings.tailorAllowed]), and only from what is already on the device:
 * what they asked Quado ([Settings.quadoHistory]), the words of their tasks, events and notes,
 * when they make things, and the settings they chose. Nothing is sent anywhere; nothing is kept
 * beyond the changes themselves, each an ordinary [Suggestion.ChangeSetting] with an Undo.
 *
 * What it can change, each only when the evidence is clear:
 * - what the app is mostly for ([Purpose]): study, work, home or creative words in what they write;
 * - the calendar view: a busy calendar wants the week, a light one the agenda;
 * - the notes view: checklists and short notes read best compact, long ones detailed;
 * - how tasks show: mostly the plain to do list, or mostly the boxes;
 * - the default reminder: the one they keep asking for;
 * - their working day (for Plan my day) and the morning summary at its start;
 * - dark at night: when most things are made late in the evening;
 * - focus lengths for long tasks;
 * - Quado's own picture of them ([Settings.quadoProfile]), which goes into every request it
 *   thinks about, so it answers in their terms.
 */
object Tailor {

    private val WANTS = Regex(
        """(?i)\b(?:tailor|personali[sz]e|customi[sz]e|set (?:the app|quado|everything|things) up\b|set it up (?:for me|around me|my way|to suit me)|""" +
            """make (?:the app|quado|it) (?:mine|suit me|work for me)|set up the app for me|learn (?:from )?how i use|""" +
            """re-?create quado|build (?:quado|the app) (?:for|around) me|what would you change|suggest (?:some )?settings|yes,? set it up for me)\b""",
    )

    /** "Tailor the app to me", "set Quado up around me". */
    fun wants(text: String): Boolean = WANTS.containsMatchIn(text)

    /** The option a person taps to say yes. */
    @kotlin.native.ObjCName("yesOption") // YES is an Objective-C macro: the iPhone header can't use it
    const val YES = "Yes, set it up for me"

    /** The yes, however the request tidying has left it ("set it up for me", "yes"). */
    fun isYes(text: String): Boolean = Regex("""(?i)^\s*(?:yes|yeah|yep|sure|ok|okay|go ahead|please do|do it)?[,.!\s]*(?:set it up(?: for me)?)?[.!\s]*$""").matches(text) && text.isNotBlank()
    fun isNo(text: String): Boolean = Regex("""(?i)^\s*(?:not now|no|nope|no thanks|not yet|maybe later|later)[.!\s]*$""").matches(text)
    @kotlin.native.ObjCName("noOption") // NO is an Objective-C macro
    const val NO = "Not now"

    /** Asked before anything is read. */
    const val ASK = "I can look at how you use Quado (what you ask me, the words in your tasks, events and notes, and when you make things) and set the app up around you. It all stays on this device, and every change has an Undo. Shall I?"

    private val STUDY = Regex("""(?i)\b(?:exam|exams|lecture|lectures|class|classes|homework|assignment|essay|revision|revise|study|studying|professor|lab|quiz|midterm|final|course|module|semester|tutor|seminar|thesis|chapter)\b""")
    private val WORK = Regex("""(?i)\b(?:meeting|meetings|client|clients|report|deadline|project|standup|invoice|email|emails|team|manager|presentation|proposal|sprint|review|call with|budget|contract|office)\b""")
    private val HOME = Regex("""(?i)\b(?:groceries|laundry|clean|cleaning|kids|school run|bills|dinner|plants|dentist|doctor|vet|chores|garden|shopping|cook|mum|mom|dad|family|rent|car)\b""")
    private val CREATIVE = Regex("""(?i)\b(?:draft|sketch|design|write|writing|song|edit|editing|shoot|photo|paint|painting|ideas?|story|script|music|record|recording|portfolio)\b""")

    /** What Quado would change, with why, most telling first. Empty when nothing is clear. */
    fun suggest(
        settings: Settings,
        tasks: List<Task>,
        events: List<Event>,
        notes: List<Note>,
        today: LocalDate = LocalDate.now(),
        zone: TimeZone = kotlinx.datetime.TimeZone.currentSystemDefault(),
    ): List<AppControl.Change> {
        val out = mutableListOf<AppControl.Change>()
        val asked = settings.quadoHistory.map { it.text }
        val words = asked + tasks.map { it.text + " " + it.description } + events.map { it.title + " " + it.notes } + notes.map { it.title + " " + it.body.take(400) }
        val corpus = words.joinToString("\n")
        fun change(key: String, value: String, previous: String, said: String) {
            if (value != previous && out.none { it.key == key }) out += AppControl.Change(key, value, previous, said)
        }

        // What the app is mostly for: purpose themes were cut on 2026-11-28, so this no longer suggests one.
        if (false && words.size >= 8) {
            val scores = mapOf(
                Purpose.STUDY to STUDY.findAll(corpus).count(),
                Purpose.WORK to WORK.findAll(corpus).count(),
                Purpose.HOME to HOME.findAll(corpus).count(),
                Purpose.CREATIVE to CREATIVE.findAll(corpus).count(),
            )
            val best = scores.maxByOrNull { it.value }
            val second = scores.values.sortedDescending().getOrElse(1) { 0 }
            if (best != null && best.value >= 6 && best.value >= second * 2 && settings.purpose != best.key.key) {
                change("purpose", best.key.key, settings.purpose, "Set up for ${best.key.label.lowercase()}: most of what you write is about ${about(best.key)}")
            }
        }

        // The calendar: a full fortnight wants the week grid; a light one, the agenda.
        val next = events.filter { !it.isGenerated }.let { com.quadrant.core.time.Dates.occurrencesBetween(it, today, today.plusDays(13)) }.filter { !it.allDay }
        val view = CalendarView.fromKey(settings.calendarView)
        if (next.size >= 14 && view != CalendarView.DETAILED && out.none { it.key == "purpose" }) {
            change("calendarView", CalendarView.DETAILED.key, view.key, "Calendar as a week: you have ${next.size} things on in the next two weeks")
        } else if (next.size in 1..4 && view == CalendarView.DETAILED) {
            change("calendarView", CalendarView.AGENDA.key, view.key, "Calendar as a list: your next two weeks are light")
        }

        // Notes: checklists and short notes read best compact; long ones detailed.
        val live = notes.filter { !it.inTrash && !it.archived }
        if (live.size >= 6 && out.none { it.key == "purpose" }) {
            val lists = live.count { n -> n.body.lines().count { it.startsWith("[ ] ") || it.startsWith("[x] ") } >= 3 }
            val long = live.count { it.body.length > 800 }
            val nv = NotesView.fromKey(settings.notesView)
            if (lists * 2 >= live.size && nv != NotesView.COMPACT) change("notesView", NotesView.COMPACT.key, nv.key, "Notes as compact rows: most of your notes are lists")
            else if (long * 2 >= live.size && nv != NotesView.DETAILED) change("notesView", NotesView.DETAILED.key, nv.key, "Notes in detail: most of your notes are long")
        }

        // Tasks: mostly in the plain list, or mostly in the boxes.
        val open = tasks.filter { !it.done && !it.inTrash }
        if (open.size >= 8 && out.none { it.key == "purpose" }) {
            val inList = open.count { it.quadrant == TODO_LIST }
            if (inList * 3 >= open.size * 2 && settings.matrixMode != "list") change("matrixMode", "list", settings.matrixMode, "Tasks as a list: you keep most of them out of the boxes")
            if (inList * 4 <= open.size && settings.matrixMode == "list") change("matrixMode", "matrix", settings.matrixMode, "Tasks in the matrix: nearly all of yours are in a box")
        }

        // The reminder they keep asking for.
        val asks = asked.mapNotNull { Regex("""(?i)remind me (\d{1,3}) ?(min|minutes|hour|hours|hr)""").find(it) }
            .map { m -> m.groupValues[1].toInt() * if (m.groupValues[2].startsWith("h")) 60 else 1 }
        val usual = (asks + events.filter { it.reminderMin > 0 }.map { it.reminderMin } + tasks.filter { it.reminderMin > 0 }.map { it.reminderMin })
            .groupingBy { it }.eachCount().maxByOrNull { it.value }
        if (usual != null && usual.value >= 4 && usual.key != settings.defaultReminderMin) {
            change("defaultReminderMin", usual.key.toString(), settings.defaultReminderMin.toString(), "Reminders ${minutes(usual.key)} before by default: it's the one you pick most")
        }

        // The working day, from when things actually happen.
        val times = (events.filter { !it.allDay && !it.isGenerated }.mapNotNull { e -> parse(e.time)?.let { it to it.plusMinutes(e.durationMin.toLong()) } } +
            tasks.filter { it.dueTime.isNotBlank() }.mapNotNull { t -> parse(t.dueTime)?.let { it to it.plusMinutes((t.durationMin.takeIf { d -> d > 0 } ?: 30).toLong()) } })
        if (times.size >= 8) {
            val starts = times.map { it.first }.sorted()
            val ends = times.map { it.second }.sorted()
            val early = starts[starts.size / 10].let { LocalTime.of(it.hour, 0) }
            val late = ends[(ends.size * 9) / 10].let { if (it.minute > 0) LocalTime.of((it.hour + 1).coerceAtMost(23), 0) else it }
            if (early.toString() != settings.dayStart && early.hour in 5..11) change("dayStart", early.toString(), settings.dayStart, "Your day starts at ${com.quadrant.core.time.Dates.time12(early.toString())}: that's when your first things usually are")
            if (late.toString() != settings.dayEnd && late.hour in 15..23) change("dayEnd", late.toString(), settings.dayEnd, "Your day ends at ${com.quadrant.core.time.Dates.time12(late.toString())}: your last things are usually done by then")
            if (!settings.morningSummary && open.size >= 5) {
                val at = early.minusMinutes(30).toString()
                change("morningSummaryPlan", at, "off", "Auto Brief at ${com.quadrant.core.time.Dates.time12(at)}, half an hour before your day starts")
            }
        }

        // Late nights: when most things are made after nine, dark is easier on the eyes.
        val made = (tasks.map { it.createdAt } + notes.map { it.updatedAt }).filter { it > 0 }
        if (made.size >= 12) {
            val night = made.count { dateTimeOfMillis(it, zone).hour.let { h -> h >= 21 || h < 5 } }
            val mode = ThemeMode.fromKey(settings.themeMode)
            if (night * 2 >= made.size && (mode == ThemeMode.LIGHT || mode == ThemeMode.SYSTEM)) {
                change("themeMode", ThemeMode.DARK.key, mode.key, "Dark theme: you do most of your planning late at night")
            }
        }

        // Long tasks want longer focus.
        val lengths = tasks.filter { it.durationMin > 0 }.map { it.durationMin }
        if (lengths.size >= 5 && lengths.sorted()[lengths.size / 2] >= 60 && settings.focusLengthMin < 45) {
            change("focusLengthMin", "50", settings.focusLengthMin.toString(), "Focus sessions of 50 minutes: your tasks are usually an hour or more")
        }

        // Quado's own picture of them, in their own terms.
        profile(settings, asked, tasks, events, notes, zone)?.let { p ->
            if (p != settings.quadoProfile) change("quadoProfile", p, settings.quadoProfile, "What I know about how you work, so I can answer in your terms")
        }
        return out
    }

    /** The answer Quado gives, as a list of what changed. */
    fun reply(changes: List<AppControl.Change>): String =
        if (changes.isEmpty()) "I looked at how you use Quado and it already suits you. Ask me again once you've used it for a while longer."
        else "Done. I set the app up around how you use it. Each change has an Undo.\n" + changes.joinToString("\n") { "- " + it.said }

    private fun about(p: Purpose) = when (p) {
        Purpose.STUDY -> "classes, exams and coursework"
        Purpose.WORK -> "meetings, projects and deadlines"
        Purpose.HOME -> "the house, errands and family"
        Purpose.CREATIVE -> "drafts and ideas"
        Purpose.GENERAL -> "a bit of everything"
    }

    /**
     * A few plain lines Quado reads before it thinks: what they mostly plan, when, and how they
     * like to ask. Built from the counts, never from quoting what they wrote.
     */
    fun profile(settings: Settings, asked: List<String>, tasks: List<Task>, events: List<Event>, notes: List<Note>, zone: TimeZone = kotlinx.datetime.TimeZone.currentSystemDefault()): String? {
        val corpus = (asked + tasks.map { it.text } + events.map { it.title } + notes.map { it.title }).joinToString("\n")
        if (corpus.length < 200) return null
        val parts = mutableListOf<String>()
        val kinds = listOf("study" to STUDY, "work" to WORK, "home and errands" to HOME, "creative work" to CREATIVE)
            .map { (name, re) -> name to re.findAll(corpus).count() }.filter { it.second >= 3 }.sortedByDescending { it.second }.map { it.first }
        if (kinds.isNotEmpty()) parts += "Mostly plans " + kinds.take(2).joinToString(" and ") + "."
        val hours = tasks.map { dateTimeOfMillis(it.createdAt, zone).hour }
        if (hours.size >= 10) {
            val part = hours.groupingBy { h -> when (h) { in 5..11 -> "in the morning"; in 12..16 -> "in the afternoon"; in 17..20 -> "in the evening"; else -> "late at night" } }.eachCount().maxByOrNull { it.value }?.key
            part?.let { parts += "Usually plans $it." }
        }
        val voice = asked.count { it.split(' ').size <= 6 }
        if (asked.size >= 6) parts += if (voice * 2 >= asked.size) "Asks in a few words; keep answers short." else "Writes full sentences; answers can be fuller."
        val reminders = asked.count { Regex("""(?i)\bremind\b""").containsMatchIn(it) }
        if (asked.size >= 6 && reminders * 3 >= asked.size) parts += "Likes reminders on most things."
        settings.purpose.takeIf { it != Purpose.GENERAL.key }?.let { parts += "Has the app set up for ${Purpose.fromKey(it).label.lowercase()}." }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" ")?.take(600)
    }

    private fun minutes(m: Int) = when {
        m % 1440 == 0 -> if (m == 1440) "a day" else "${m / 1440} days"
        m % 60 == 0 -> if (m == 60) "an hour" else "${m / 60} hours"
        else -> "$m minutes"
    }

    private fun parse(hhmm: String): LocalTime? = runCatching { LocalTime.parse(hhmm.trim()) }.getOrNull()
}
