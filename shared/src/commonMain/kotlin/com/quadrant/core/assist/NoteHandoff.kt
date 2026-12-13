package com.quadrant.core.assist

import com.quadrant.core.data.Note
import com.quadrant.core.data.Reminder
import com.quadrant.core.data.UserCalendar
import com.quadrant.core.time.Dates
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * A note handed to Quado from Notes. Quado doesn't guess what to do with it: it asks, with the
 * few things that make sense for that note as taps, and then does the one picked. Every
 * platform sends [token] as the message; the chat shows [userLine] and Quado's [ask].
 */
object NoteHandoff {
    /** What a platform sends to hand a note over; never typed by a person. */
    private const val MARK = "\u2063note:"

    const val TASKS = "Make tasks from it"
    const val CALENDAR = "Put its dates on my calendar"
    const val SUMMARY = "Summarise it"
    const val CHECKLIST = "Turn it into a checklist"
    const val SAVE_SUMMARY = "Save the summary as a note"
    const val PIN = "Pin it"

    private const val ASKING = "What would you like me to do with \u201c"
    private const val GIST = "Here's the gist of \u201c"

    fun token(note: Note): String = MARK + note.id

    /** The note a [token] names, or null when the text isn't one. */
    fun noteOf(text: String, notes: List<Note>): Note? =
        if (!text.startsWith(MARK)) null else text.removePrefix(MARK).trim().let { id -> notes.firstOrNull { it.id == id } }

    fun isToken(text: String) = text.startsWith(MARK)

    internal fun nameOf(note: Note) = note.title.ifBlank { note.body.lineSequence().firstOrNull { it.isNotBlank() }?.take(40) ?: "this note" }

    /** What the chat shows as the person's message. */
    fun userLine(note: Note) = "Here's my note \u201c${nameOf(note)}\u201d"

    /** The note's lines as plain items: no checklist marks, bullets, headings or quotes. */
    internal fun lines(note: Note): List<String> = note.body.lines()
        .map { it.trim().removePrefix("[ ] ").removePrefix("[x] ").removePrefix("[X] ").removePrefix("- ").removePrefix("• ").removePrefix("* ").trim() }
        .filter { it.isNotBlank() && !it.startsWith("#") && !it.startsWith(">") }

    private fun dated(note: Note, today: LocalDate): List<String> = lines(note).filter { l ->
        val r = Slots.read(l, today)
        r.date != null || r.start != null
    }

    internal fun isChecklist(note: Note) = note.body.lines().filter { it.isNotBlank() }.let { ls -> ls.isNotEmpty() && ls.all { Note.CHECK_LINE.containsMatchIn(it) } }

    /** The choices that make sense for this note. */
    fun options(note: Note, today: LocalDate = LocalDate.now()): List<String> = buildList {
        val ls = lines(note)
        if (ls.isNotEmpty()) add(TASKS)
        if (dated(note, today).isNotEmpty()) add(CALENDAR)
        if (note.body.length > 80 || ls.size > 2) add(SUMMARY)
        if (ls.size >= 2 && !isChecklist(note)) add(CHECKLIST)
    }

    /** Quado's question, with the choices as taps. */
    fun ask(note: Note): Quado.Answer {
        // A locked note's words are sealed, from Quado too.
        if (note.isLocked) return Quado.Answer(emptyList(), reply = "\u201c${com.quadrant.core.data.NoteLock.shownTitle(note)}\u201d is locked, so its words stay sealed, even from me. Take the lock off in its ⋮ menu if you'd like my help with it.")
        val opts = options(note)
        if (opts.isEmpty()) return Quado.Answer(emptyList(), reply = "\u201c${nameOf(note)}\u201d is empty. Tell me what to add to it, or what to call it.", focus = Focus.of(note))
        return Quado.Answer(emptyList(), reply = "$ASKING${nameOf(note)}\u201d? Tap one, or tell me in your own words.", options = opts + PIN.takeIf { !note.pinned }.let(::listOfNotNull), focus = Focus.of(note))
    }

    /** The note named in Quado's last line, if that line was one of ours. */
    private fun named(last: Quado.Turn?, notes: List<Note>, lead: String): Note? {
        val said = last?.quado ?: return null
        if (!said.startsWith(lead)) return null
        val title = said.removePrefix(lead).substringBefore('\u201d')
        return notes.filter { !it.inTrash }.filter { nameOf(it) == title }.maxByOrNull { it.updatedAt }
    }

    internal fun pick(text: String): String? {
        val t = text.lowercase().trim()
        return when {
            t == TASKS.lowercase() || Regex("""\btasks?\b|\bto ?dos?\b|\bmatrix\b""").containsMatchIn(t) -> TASKS
            t == CALENDAR.lowercase() || Regex("""\bcalendar\b|\bdates?\b|\bschedule\b|\bevents?\b""").containsMatchIn(t) -> CALENDAR
            t == SUMMARY.lowercase() || Regex("""\bsummar|\bgist\b|\bshort(?:er|en)?\b|\btl ?;? ?dr\b|\bsum (?:it )?up\b""").containsMatchIn(t) -> SUMMARY
            t == CHECKLIST.lowercase() || Regex("""\bcheck ?list\b|\btick\b""").containsMatchIn(t) -> CHECKLIST
            else -> null
        }
    }

    /**
     * Quado's answer when the person is answering the note question (or asking to save a
     * summary); null when the message is about something else.
     */
    suspend fun answer(
        text: String, last: Quado.Turn?, notes: List<Note>, brain: Brain?,
        calendars: List<UserCalendar>, defaultReminder: Int, today: LocalDate = LocalDate.now(),
    ): Quado.Answer? {
        named(last, notes, GIST)?.let { note ->
            if (text.trim().equals(SAVE_SUMMARY, true) || Regex("""\bsave\b|\bkeep\b""", RegexOption.IGNORE_CASE).containsMatchIn(text)) {
                val gist = last!!.quado.substringAfter('\n', "").trim()
                if (gist.isBlank()) return null
                val made = Note(title = "Summary of ${nameOf(note)}", body = gist)
                val p = Quado.Proposal(Suggestion.NewNote(made, "Notes"), "A new note")
                return Quado.Answer(listOf(p), reply = "Saved. \u201c${made.title}\u201d is in Notes.")
            }
            return null
        }
        val note = named(last, notes, ASKING) ?: return null
        val choice = pick(text) ?: return null
        return run(choice, note, brain, calendars, defaultReminder, today)
    }

    /** Does one of the note choices to [note]. The answer keeps the note as what's being talked about. */
    internal suspend fun run(
        choice: String, note: Note, brain: Brain?,
        calendars: List<UserCalendar>, defaultReminder: Int, today: LocalDate = LocalDate.now(),
    ): Quado.Answer {
        val out = when (choice) {
            TASKS -> {
                val items = lines(note).take(40).mapNotNull { Quado.quick(it, today, "task", calendars, defaultReminder) }
                if (items.isEmpty()) Quado.Answer(emptyList(), reply = "I couldn't find anything in \u201c${nameOf(note)}\u201d to make into a task.")
                else Quado.Answer(items, reply = Quado.spokenList(items, "From \u201c${nameOf(note)}\u201d"))
            }
            CALENDAR -> {
                // A line with a day but no time ("by next Monday") is an all day event on that day, not today.
                val items = dated(note, today).take(40).mapNotNull { l ->
                    val p = Quado.quick(l, today, "event", calendars, defaultReminder) ?: return@mapNotNull null
                    val day = Slots.read(l, today).date
                    val s = p.suggestion
                    if (s is Suggestion.NewEvent && day != null && s.event.date != day.toString()) {
                        val e = s.event.copy(date = day.toString())
                        p.copy(suggestion = s.copy(event = e), details = Dates.prettyIso(day.toString()) + " · " + p.details)
                    } else if (s is Suggestion.NewEvent && s.event.allDay && !p.details.contains(Dates.prettyIso(s.event.date))) {
                        // "All day" alone doesn't say which day.
                        p.copy(details = Dates.prettyIso(s.event.date) + " · " + p.details)
                    } else p
                }
                if (items.isEmpty()) Quado.Answer(emptyList(), reply = "\u201c${nameOf(note)}\u201d doesn't mention a day or a time I can put on the calendar.")
                else Quado.Answer(items, reply = Quado.spokenList(items, "On the calendar from \u201c${nameOf(note)}\u201d"))
            }
            CHECKLIST -> {
                val body = note.body.lines().joinToString("\n") { line ->
                    val t = line.trimStart().removePrefix("- ").removePrefix("* ").removePrefix("• ")
                    if (t.isBlank() || t.startsWith("#") || t.startsWith(">") || Note.CHECK_LINE.containsMatchIn(t)) t else "[ ] $t"
                }
                val p = Quado.Proposal(Suggestion.UpdateNote(note, note.copy(body = body), "Notes"), "is a checklist now")
                Quado.Answer(listOf(p), reply = "\u201c${nameOf(note)}\u201d is a checklist now, one item a line. Undo puts it back as it was.")
            }
            else -> {
                val points = summary(note, brain)
                if (points.isEmpty()) Quado.Answer(emptyList(), reply = "There isn't enough in \u201c${nameOf(note)}\u201d to sum up yet.")
                else Quado.Answer(emptyList(), reply = "$GIST${nameOf(note)}\u201d:\n" + points.joinToString("\n") { "- $it" }, options = listOf(SAVE_SUMMARY))
            }
        }
        return out.copy(focus = Focus.of(note))
    }

    /**
     * Three or four points. The model writes them when it is there, from the note alone;
     * otherwise they are the note's own most telling lines: headings first, then the lines
     * that carry a date, a number or a strong verb, then the opening lines.
     */
    private suspend fun summary(note: Note, brain: Brain?): List<String> {
        val text = note.body.take(3000)
        if (brain != null && brain.ready) {
            runCatching {
                val prompt = """
                    Summarise this note in at most four short points. Use only what the note says.
                    Write each point on its own line starting with "- ". Do not use dashes inside the points.

                    Title: ${note.title}
                    Note:
                    $text
                """.trimIndent()
                val raw = withTimeout(90_000) { brain.answer(prompt) }
                val pts = raw.lines().map { it.trim() }.filter { it.startsWith("- ") || it.startsWith("* ") || it.startsWith("• ") }
                    .map { AppThinking.tidy(it.drop(2)) }.filter { it.length in 3..220 }.take(4)
                if (pts.size >= 2) return pts
            }
        }
        val ls = lines(note)
        val headings = note.body.lines().filter { it.startsWith("#") }.map { it.trimStart('#', ' ') }
        val telling = ls.filter { l -> Regex("""\d|\b(?:must|need|due|deadline|remember|important|decided|agreed|buy|call|send|finish|book|pay)\b""", RegexOption.IGNORE_CASE).containsMatchIn(l) }
        return (headings + telling + ls).map { it.trimEnd('.').take(140) }.distinct().take(4)
    }

    /** Words for the day a dated line lands on, used by the platforms' previews. */
    fun whenOf(line: String, today: LocalDate = LocalDate.now()): String? = Slots.read(line, today).date?.let { Dates.prettyIso(it.toString()) }
}
