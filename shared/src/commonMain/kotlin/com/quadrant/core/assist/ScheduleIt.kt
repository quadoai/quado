package com.quadrant.core.assist

import com.quadrant.core.time.pad2
import com.quadrant.core.data.Event
import com.quadrant.core.data.Note
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Task
import com.quadrant.core.data.UserCalendar
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * Schedule it (7.7.0, the user: "a user migrating over from another scheduling app and being able
 * to literally put their entire schedule onto the app"). A whole schedule is typed or pasted as a
 * bulleted list, Quado reads every line the way it reads a list sent to it, and nothing is added
 * until the person has checked what Quado made ([Row]s, each one kept or not, its words editable).
 *
 * Days can be headings ("Monday:", "Every Tuesday", "Nov 3"): the lines under one that name no day
 * of their own take it. A "Notes:" or "Ideas:" heading makes the lines under it notes. Files from
 * other apps (tasks, calendar files, notes) join the same check over as rows of their own.
 *
 * Every word both apps show for it lives here, so the phone and the desktop say the same.
 */
object ScheduleIt {
    const val TITLE = "Schedule it"
    const val HINT = "Type or paste everything you have coming up, one thing per line. Days can be headings, like “Monday:”. Nothing is added until you check it."
    const val HINT_PHONE = "Type or paste everything you have coming up, one thing per line, or tap Speak it and say it all. Days can be headings, like \u201cMonday:\u201d. Nothing is added until you check it."
    const val PLACEHOLDER = "Monday:\nMath class 9 to 10am\nGym at 6pm\nFinish the essay by Friday\nDentist Thursday at 3pm\nNotes:\nLocker code is 2417"
    const val SEND = "Send to Quado"
    const val CHECK_TITLE = "Check it over"
    const val CHECK_HINT = "Untick anything that's wrong, or tap it to change the words. Bring in a file if something lives in another app."
    const val READING = "Reading your schedule"
    const val BACK = "Back to my list"
    const val IMPORT = "Import"
    const val EXPORT = "Export"
    const val EMPTY = "Nothing in the list yet."

    const val NO_TIME = "No time given, so it's all day. Tap to add one."
    const val NO_DAY = "No day given, so it's a task for now. Tap to add a day."
    const val UNREAD = "I couldn't read this one. Tap to change the words."

    /** The import menu: label to its line underneath. */
    val IMPORTS = listOf(
        "tasks" to ("Tasks from a file" to "Todoist, Google Tasks, Microsoft To Do, a spreadsheet or a list"),
        "events" to ("Events from a calendar file" to "An .ics file from Google Calendar, Outlook or Apple"),
        "notes" to ("Notes from files" to "Markdown, text, Keep or Evernote"),
    )

    /** The same words for the computer, where things are clicked. */
    fun forComputer(words: String): String = words.replace("Tap ", "Click ").replace("tap ", "click ")

    /** A line as typed, without a bullet or number pasted in front of it. */
    fun unbullet(line: String): String = line.trim().replace(BULLET, "").trim()

    /** A line ending in ":" is a heading (a day, or Notes:), drawn without a bullet. */
    fun isHeading(line: String): Boolean = line.isNotBlank() && line.trimEnd().endsWith(":")

    /** How many lines make a message a schedule to check over rather than a request answered at once. */
    const val LINES = 4

    /** One thing Quado made from the list, or a line it couldn't make anything of. */
    data class Row(
        val key: String,
        /** The words it came from, as Quado read them (a heading's day already joined on). */
        val line: String,
        val proposal: Quado.Proposal?,
        /** What Quado assumed or couldn't do, said to the person. */
        val note: String? = null,
        val keep: Boolean = proposal != null,
        /** The day a heading or the line before gave it, kept so an edit is read the same way. */
        val dateHint: LocalDate? = null,
        /** The file's name when it came from an import. */
        val file: String? = null,
    ) {
        val kind: String get() = when (proposal?.suggestion) {
            is Suggestion.NewEvent -> "event"
            is Suggestion.NewTask -> "task"
            is Suggestion.NewNote -> "note"
            null -> "none"
            else -> "change"
        }
    }

    /** True when [text] is a schedule: several lines, or one long message holding many things. */
    fun wants(text: String): Boolean {
        val t = text.trim()
        if (t.isBlank() || NoteHandoff.isToken(t) || Focus.isToken(t) || ActionItems.looksLikeEmail(t)) return false
        if (t.lines().count { it.isNotBlank() } >= LINES) return true
        return (Batch.split(t, LocalDate.now())?.size ?: 0) >= LINES + 1
    }

    private var counter = 0L
    private fun key(): String = "s" + (++counter)

    /** Every line of [text] read into rows, in the order they were written. */
    fun read(
        text: String,
        calendars: List<UserCalendar> = emptyList(),
        defaultReminder: Int = com.quadrant.core.data.Reminder.NONE,
        tasks: List<Task> = emptyList(),
        events: List<Event> = emptyList(),
        notes: List<Note> = emptyList(),
        today: LocalDate = LocalDate.now(),
    ): List<Row> {
        val prepared = prepare(text, today)
        if (prepared.isEmpty()) return emptyList()
        val joined = prepared.joinToString("\n")
        val items = Batch.split(joined, today) ?: listOf(Batch.Item(joined, null))
        return items.flatMap { item ->
            val (made, note) = Quado.scheduleLine(item.text, item.inheritedDate, calendars, defaultReminder, tasks, events, notes)
            if (made.isEmpty()) listOf(Row(key(), item.text, null, note ?: UNREAD, keep = false, dateHint = item.inheritedDate))
            else made.map { p -> Row(key(), item.text, tidy(p), note, dateHint = item.inheritedDate) }
        }
    }

    /**
     * Quado thinks a row over (7.7.6): a name that reads like leftovers is put right by the model, from
     * the row's own words. Both apps show the rows first and call this for each one after, so nothing
     * waits on the model. Without one the row comes back as it was.
     */
    suspend fun thinkOver(row: Row, brain: Brain?): Row = Think.row(brain, row)

    /** The row read again after its words were changed in the check over. */
    fun reread(
        row: Row, line: String,
        calendars: List<UserCalendar> = emptyList(), defaultReminder: Int = com.quadrant.core.data.Reminder.NONE,
        tasks: List<Task> = emptyList(), events: List<Event> = emptyList(), notes: List<Note> = emptyList(),
    ): Row {
        val t = Refine.normalise(line.trim().removePrefix("•").trim())
        if (t.isBlank()) return row.copy(line = "", proposal = null, note = UNREAD, keep = false)
        val (made, note) = Quado.scheduleLine(t, row.dateHint, calendars, defaultReminder, tasks, events, notes)
        val p = made.firstOrNull()?.let(::tidy)
        return row.copy(line = t, proposal = p, note = if (p == null) note ?: UNREAD else note, keep = p != null, file = null)
    }

    /** A note made from one line has no body yet: say where it goes rather than "Empty note". */
    private fun tidy(p: Quado.Proposal): Quado.Proposal =
        if (p.suggestion is Suggestion.NewNote && p.details == "Empty note") p.copy(details = "In Notes") else p

    /**
     * Headings folded into the lines under them; bullets, numbers and empty lines gone. A day
     * heading is said after a line that names no day ("Gym at 6pm" under "Mondays:" is "Gym at 6pm
     * Mondays"), so each line is then read exactly as if it had been typed that way.
     */
    internal fun prepare(text: String, today: LocalDate): List<String> {
        var day: String? = null
        var asNotes = false
        val out = mutableListOf<String>()
        text.lines().forEach { raw ->
            val line = raw.trim().replace(BULLET, "").trim()
            if (line.isBlank()) return@forEach
            val bare = line.trimEnd(':').trim()
            val heading = headingDay(bare, today)
            when {
                heading != null -> { day = heading; asNotes = false }
                line.endsWith(":") && bare.split(Regex("""\s+""")).size <= 4 && !Regex("""\d""").containsMatchIn(bare) -> {
                    // A section with no day ("Work:", "Notes:"): only notes and ideas change how lines are read.
                    asNotes = NOTES_HEADING.matches(bare)
                }
                asNotes -> out += if (Refine.wantsNote(line)) line else "Note: $line"
                day != null && !namesDay(line, today) -> out += "$line $day"
                else -> out += line
            }
        }
        return out
    }

    /** The heading's day words, or null when [bare] is not a day on its own. */
    private fun headingDay(bare: String, today: LocalDate): String? {
        if (bare.isBlank() || bare.split(Regex("""\s+""")).size > 5) return null
        if (!namesDay(bare, today)) return null
        val sg = Refine.readAll(bare, today)
        if (sg.start != null) return null
        // Nothing but when words: no title is left once the day has taken its words.
        val left = Refine.slotTitle(bare, today).trim()
        return if (left.isBlank() || DAY_ONLY.matches(left)) bare else null
    }

    private fun namesDay(line: String, today: LocalDate): Boolean {
        val sg = Refine.readAll(line, today)
        return sg.date != null || sg.days.isNotEmpty() || sg.dayMention != null || sg.daily || sg.weekdays || sg.monthly || sg.yearly
    }

    /** "12 events, 9 tasks and 2 notes". */
    fun counts(rows: List<Row>): String {
        val kept = rows.filter { it.keep && it.proposal != null }
        val parts = listOf("event" to "events", "task" to "tasks", "note" to "notes", "change" to "changes").mapNotNull { (k, plural) ->
            val n = kept.count { it.kind == k }
            if (n == 0) null else "$n ${if (n == 1) k else plural}"
        }
        return when (parts.size) {
            0 -> "nothing"
            1 -> parts[0]
            else -> parts.dropLast(1).joinToString(", ") + " and " + parts.last()
        }
    }

    /** The line at the top of the check over. */
    fun summary(rows: List<Row>): String {
        val made = rows.count { it.proposal != null }
        val look = rows.count { it.note != null }
        val lead = if (made == 0) "I couldn't make anything from that yet." else "I made ${counts(rows.map { it.copy(keep = it.proposal != null) })} from your list."
        return lead + if (look > 0) " ${if (look == 1) "One needs" else "$look need"} a look." else ""
    }

    /** The main button: how many will go in. */
    fun addLabel(rows: List<Row>): String {
        val n = rows.count { it.keep && it.proposal != null }
        return when (n) { 0 -> "Nothing to add"; 1 -> "Add 1"; else -> "Add all $n" }
    }

    /** What Quado says in the chat once the schedule is in. */
    fun reply(added: List<Row>, left: Int): String =
        "Your schedule is in: ${counts(added)}." + if (left > 0) " $left wait${if (left == 1) "s" else ""} for room on your plan." else ""

    /** The person's side of the chat: the list as it was sent, shortened. */
    fun asked(text: String): String {
        val lines = text.lines().map { it.trim() }.filter { it.isNotBlank() }
        val shown = lines.take(6).joinToString("\n") { if (it.startsWith("•") || isHeading(it)) it else "• $it" }
        return "$TITLE\n$shown" + if (lines.size > 6) "\n…and ${lines.size - 6} more" else ""
    }

    // ---- Said out loud ----

    const val SPEAK = "Speak it"
    const val LISTENING = "Listening. Say everything, in any order."
    const val STOP = "Done talking"
    const val SORTING = "Sorting what you said"
    /** The computer's way to the same sorting: words pasted or typed as one long paragraph. */
    const val SORT = "Sort into a list"

    /** What Quado says once what was said is in the list. */
    fun sorted(lines: List<String>, spoken: Boolean = true): String {
        val n = lines.count { !it.trimEnd().endsWith(":") }
        return when {
            n == 0 && spoken -> "I didn't catch anything to add. Try again a little slower."
            n == 0 -> "I couldn't find anything to add in those words. Try one thing per line."
            else -> "I sorted ${if (spoken) "what you said" else "your words"} into $n line${if (n == 1) "" else "s"}. Change anything, then send it to me."
        }
    }

    /**
     * What was said, as a list (7.7.1, the user: "Quado organizes and categorizes the raw input
     * coming from the user into a bullet point format"). The words are cut into things the way a
     * brain dump is ([LectureNotes.sentences] for speech with no punctuation, then [Batch]); a
     * thing that took its day from the one before says that day itself, so each line still means
     * the same on its own. Lines come back under Events:, Tasks: and Notes: headings, in the
     * person's own words, ready to change before [read] makes anything of them.
     */
    fun organise(
        spoken: String,
        tasks: List<Task> = emptyList(), events: List<Event> = emptyList(), notes: List<Note> = emptyList(),
        today: LocalDate = LocalDate.now(),
    ): List<String> {
        val words = digitsTogether(Refine.normalise(SpokenNumbers.tidy(spoken.replace(Regex("""\s+"""), " ").trim())))
        if (words.isBlank()) return emptyList()
        // Cut into sentences first (speech often has no punctuation), then each new thing is cut at
        // "and", "then" and "also" by Batch, which also carries a day on to the things after it.
        val sentences = LectureNotes.sentences(words).map { it.trim().trimEnd('.', '!', ',') }.filter { it.isNotBlank() }
        val items = Batch.split(sentences.joinToString(". "), today)
            ?: sentences.flatMap { one -> Batch.split(one, today) ?: listOf(Batch.Item(one, null)) }
        val pieces = mend(items, today)
        val dated = mutableListOf<String>()
        val todo = mutableListOf<String>()
        val kept = mutableListOf<String>()
        pieces.forEach { (said, day) ->
            var line = said.trim().trimEnd('.', ',', '!').replace(FILLER_START, "")
            if (line.split(' ').count { it.isNotBlank() } < 2) return@forEach
            // "Remember my locker code is 2417", "the wifi password is sunshine": something to keep, not to do.
            NOTE_SAID.find(line)?.let { m -> kept += m.groupValues[1].replaceFirstChar { it.uppercase() }; return@forEach }
            if (FACT.matches(line) && !Refine.choreVerb(line) && !namesDay(line, today) && !Regex("""\d{1,2}(?::\d{2})?\s*(?:am|pm)\b""", RegexOption.IGNORE_CASE).containsMatchIn(line)) {
                kept += line.replaceFirstChar { it.uppercase() }; return@forEach
            }
            if (day != null && !namesDay(line, today)) line = "$line ${dayWords(day, today)}"
            val (made, _) = Quado.scheduleLine(line, null, emptyList(), com.quadrant.core.data.Reminder.NONE, tasks, events, notes)
            val first = made.firstOrNull()?.suggestion
            val clean = first?.let { tidyLine(it, line, tasks, events, notes, today) } ?: Refine.stripLead(line).replaceFirstChar { it.uppercase() }
            when (first) {
                is Suggestion.NewEvent -> dated += clean
                is Suggestion.NewNote -> kept += line.replace(Regex("""^(?:note(?: that)?|remember(?: that)?)\s*:?\s*""", RegexOption.IGNORE_CASE), "").replaceFirstChar { it.uppercase() }
                else -> todo += clean
            }
        }
        return buildList {
            if (dated.isNotEmpty()) { add("Events:"); addAll(dated.distinct()) }
            if (todo.isNotEmpty()) { add("Tasks:"); addAll(todo.distinct()) }
            if (kept.isNotEmpty()) { add("Notes:"); addAll(kept.distinct()) }
        }
    }

    /**
     * Pieces put right before they become lines: a piece that is only a day ("every Tuesday and
     * Thursday") is the day of the one after it, and one that ends on "and remember" hands those
     * words on to the next ("…and remember" / "my locker code is 2417").
     */
    private fun mend(items: List<Batch.Item>, today: LocalDate): List<Pair<String, LocalDate?>> {
        val out = mutableListOf<Pair<String, LocalDate?>>()
        var carry = ""
        items.forEach { item ->
            // "Every Tuesday" then "Thursday I have lab": the days go back together with their "and".
            val joiner = if (carry.isNotBlank() && WEEKDAY_END.containsMatchIn(carry) && WEEKDAY_START.containsMatchIn(item.text)) " and " else " "
            var text = (carry + joiner + item.text).trim()
            carry = ""
            DANGLING.find(text)?.let { m -> carry = m.groupValues[1].replaceFirstChar { it.uppercase() }; text = text.substring(0, m.range.first).trim() }
            // "…about the project and on Friday" / "there's a party at 8": the day belongs to what comes next.
            DANGLING_DAY.find(text)?.let { m -> carry = (m.groupValues[1] + " " + carry).trim(); text = text.substring(0, m.range.first).trim() }
            // "This week I've got a quiz on Wednesday": the weekday says which day, "this week" only confuses it.
            THIS_WEEK.find(text)?.let { m -> val rest = text.substring(m.range.last + 1); if (namesDay(rest, today)) text = rest.trim() }
            if (text.isBlank()) return@forEach
            val onlyDay = namesDay(text, today) && Refine.slotTitle(text, today).isBlank() && Refine.readAll(text, today).start == null
            if (onlyDay) { carry = (carry + " " + text).trim(); return@forEach }
            out += text to item.inheritedDate
        }
        if (carry.isNotBlank()) out += carry to null
        return out
    }

    /**
     * The thing said again in plain list form ("Math class Monday at 9am", "Finish the essay by
     * Friday"), but only when Quado reads that line back as exactly the same thing; anything it
     * can't say that simply (places, reminders, counted repeats) keeps the person's own words.
     */
    private fun tidyLine(s: Suggestion, said: String, tasks: List<Task>, events: List<Event>, notes: List<Note>, today: LocalDate): String {
        val own = Refine.stripLead(said).replaceFirstChar { it.uppercase() }
        val candidate = when (s) {
            is Suggestion.NewEvent -> s.event.let { e ->
                if (e.location.isNotBlank() || e.reminderMin != com.quadrant.core.data.Reminder.NONE || e.repeatUntil.isNotBlank() || e.repeatEvery != 1) return own
                val dayCount = e.repeatDays.split(',').count { it.isNotBlank() }.coerceAtLeast(1)
                // A count said as weeks ("for 8 weeks"), the way people say it; any other count keeps their words.
                val weeks = if (e.repeatCount > 0) {
                    if (e.repeat == com.quadrant.core.data.Repeat.WEEKLY.key && e.repeatCount % dayCount == 0) e.repeatCount / dayCount else return own
                } else 0
                val repeat = when (com.quadrant.core.data.Repeat.fromKey(e.repeat)) {
                    com.quadrant.core.data.Repeat.NONE -> ""
                    com.quadrant.core.data.Repeat.DAILY -> "every day"
                    com.quadrant.core.data.Repeat.WEEKDAYS -> "every weekday"
                    com.quadrant.core.data.Repeat.WEEKLY -> e.repeatDays.split(',').mapNotNull { it.trim().toIntOrNull()?.let { d -> dayOfWeekOf(d).fullName() } }
                        .takeIf { it.isNotEmpty() }?.let { "every " + it.joinToString(" and ") } ?: return own
                    else -> return own
                }
                val date = runCatching { LocalDate.parse(e.date) }.getOrNull() ?: return own
                val day = if (repeat.isNotEmpty()) "" else dayWords(date, today)
                val time = when {
                    e.allDay -> "all day"
                    e.durationMin == 60 -> "at " + clock(e.time)
                    else -> "from " + clock(e.time) + " to " + clock(com.quadrant.core.time.Dates.addMinutes(e.time, e.durationMin))
                }
                listOf(Refine.stripLead(e.title).replaceFirstChar { it.uppercase() }, day, repeat, time, if (weeks > 0) "for $weeks weeks" else "").filter { it.isNotBlank() }.joinToString(" ")
            }
            is Suggestion.NewTask -> s.task.let { t ->
                if (t.location.isNotBlank() || t.durationMin > 0 || t.quadrant != com.quadrant.core.data.TODO_LIST || t.subtasks.isNotEmpty()) return own
                if (t.deadline.isNotBlank() && t.deadline != t.dueDate) return own
                val due = runCatching { LocalDate.parse(t.dueDate) }.getOrNull()
                val day = when {
                    due == null -> ""
                    t.deadline.isNotBlank() -> "by " + dayWords(due, today).removePrefix("on ")
                    else -> dayWords(due, today)
                }
                listOf(Refine.stripLead(t.text).replaceFirstChar { it.uppercase() }, day, t.dueTime.takeIf { it.isNotBlank() }?.let { "at " + clock(it) }.orEmpty()).filter { it.isNotBlank() }.joinToString(" ")
            }
            else -> return own
        }
        val back = Quado.scheduleLine(candidate, null, emptyList(), com.quadrant.core.data.Reminder.NONE, tasks, events, notes).first.firstOrNull()?.suggestion
        return if (back != null && same(s, back)) candidate else own
    }

    private fun same(a: Suggestion, b: Suggestion): Boolean = when {
        a is Suggestion.NewEvent && b is Suggestion.NewEvent -> a.event.let { x -> b.event.let { y ->
            sameTitle(x.title, y.title) && x.date == y.date && x.time == y.time && x.durationMin == y.durationMin && x.allDay == y.allDay &&
                x.repeat == y.repeat && x.repeatDays == y.repeatDays && x.repeatCount == y.repeatCount
        } }
        a is Suggestion.NewTask && b is Suggestion.NewTask -> a.task.let { x -> b.task.let { y ->
            sameTitle(x.text, y.text) && x.dueDate == y.dueDate && x.dueTime == y.dueTime && x.quadrant == y.quadrant && x.deadline == y.deadline
        } }
        else -> false
    }

    /** The same name, or the clean line's name is the first one less words that leaked into it ("I have …", "…for the next 8 weeks"). */
    private fun sameTitle(said: String, back: String): Boolean =
        said.equals(back, true) || (back.length >= 3 && said.contains(back, ignoreCase = true))

    /** "09:00" as "9am", "14:30" as "2:30pm". */
    private fun clock(hhmm: String): String {
        val (h, m) = hhmm.split(':').let { (it.getOrNull(0)?.toIntOrNull() ?: 0) to (it.getOrNull(1)?.toIntOrNull() ?: 0) }
        val h12 = if (h % 12 == 0) 12 else h % 12
        return "$h12" + (if (m == 0) "" else ":" + m.pad2()) + if (h < 12) "am" else "pm"
    }

    /** Digits said one at a time, read back as one number: "2 4 one 7" is 2417. */
    private fun digitsTogether(text: String): String =
        Regex("""\b(?:\d|one)(?:\s+(?:\d|one)){2,}\b""", RegexOption.IGNORE_CASE).replace(text) { m -> m.value.split(Regex("""\s+""")).joinToString("") { if (it.equals("one", true)) "1" else it } }

    private val WEEKDAY_END = Regex("""(?:mon|tues|wednes|thurs|fri|satur|sun)days?$""", RegexOption.IGNORE_CASE)
    private val WEEKDAY_START = Regex("""^(?:mon|tues|wednes|thurs|fri|satur|sun)day""", RegexOption.IGNORE_CASE)
    private val DANGLING_DAY = Regex("""\s+and\s+((?:on|this|next)\s+(?:mon|tues|wednes|thurs|fri|satur|sun)day)$""", RegexOption.IGNORE_CASE)
    private val THIS_WEEK = Regex("""^(?:so\s+)?this week,?\s+""", RegexOption.IGNORE_CASE)
    private val FILLER_START = Regex("""^(?:(?:and|then|also|so|plus|oh|okay|ok|um|uh)\s+)+""", RegexOption.IGNORE_CASE)
    private val DANGLING = Regex("""(?:\s+|^)(?:(?:oh|and|also|so)\s+)*(remember(?: that)?|note(?: that)?|don'?t forget)\s*$""", RegexOption.IGNORE_CASE)
    private val NOTE_SAID = Regex("""^(?:remember(?: that)?|note(?: that)?|note:|don'?t forget(?: that)?)\s+((?:my|the|our|your)\s+.+\s(?:is|are)\s+.+)$""", RegexOption.IGNORE_CASE)
    private val FACT = Regex("""^(?:my|the|our)\s+[\w' ]{2,40}\s(?:is|are)\s+[\w@.#'\- ]{1,40}$""", RegexOption.IGNORE_CASE)

    /**
     * Sorted lines put into a list that may already have them (7.7.2, the user's screenshot: speaking
     * twice gave two "Events:" headings): each group goes under its heading where the list already
     * has one, after that heading's last line; a group the list hasn't got goes at the end.
     */
    fun merge(existing: List<String>, sorted: List<String>): List<String> {
        val out = existing.toMutableList().apply { while (isNotEmpty() && last().isBlank()) removeAt(lastIndex) }
        var heading: String? = null
        val groups = linkedMapOf<String?, MutableList<String>>()
        sorted.forEach { l -> if (isHeading(l)) { heading = l.trim(); groups.getOrPut(heading) { mutableListOf() } } else groups.getOrPut(heading) { mutableListOf() }.add(l) }
        groups.forEach { (h, items) ->
            if (h == null) { out.addAll(items); return@forEach }
            val at = out.indexOfFirst { it.trim().equals(h, ignoreCase = true) }
            if (at < 0) { out.add(h); out.addAll(items); return@forEach }
            var end = at + 1
            while (end < out.size && !isHeading(out[end])) end++
            out.addAll(end, items)
        }
        return out
    }

    /**
     * A day said so that it reads back as that day: "today", "on Thursday", "on Nov 12". Not
     * "tomorrow": a list sent after midnight would move everything a day.
     */
    private fun dayWords(day: LocalDate, today: LocalDate): String = when {
        day == today -> "today"
        !day.isBefore(today) && day.isBefore(today.plusDays(7)) -> "on " + day.dayOfWeek.fullName()
        else -> "on " + day.month.shortName() + " " + day.dayOfMonth
    }

    // ---- Files from other apps ----

    fun fromTasks(tasks: List<Task>, file: String): List<Row> = tasks.filter { !it.done }.map { t ->
        val q = Quadrant.entries.firstOrNull { it.id == t.quadrant }
        Row(key(), t.text, Quado.Proposal(Suggestion.NewTask(t, "From $file"), Quado.taskDetails(t, q, false)), file = file)
    }

    fun fromEvents(events: List<Event>, file: String): List<Row> = events.map { e ->
        Row(key(), e.title, Quado.Proposal(Suggestion.NewEvent(e, "From $file"), Quado.eventDetails(e, emptyList(), null)), file = file)
    }

    fun fromNotes(notes: List<Note>, file: String): List<Row> = notes.map { n ->
        Row(key(), n.title, Quado.Proposal(Suggestion.NewNote(n, "From $file"), n.body.lineSequence().firstOrNull()?.take(60)?.ifBlank { "In Notes" } ?: "In Notes"), file = file)
    }

    // ---- Out to files ----

    /** The export menu: what it saves, for the kinds in the list. */
    fun exports(rows: List<Row>): List<Pair<String, String>> = buildList {
        val kept = rows.filter { it.proposal != null }
        if (kept.any { it.kind == "event" }) add("events" to "Events as a calendar file")
        if (kept.any { it.kind == "task" }) add("tasks" to "Tasks as a spreadsheet")
        if (kept.any { it.kind == "note" }) add("notes" to "Notes as Markdown")
        add("text" to "The whole list as text")
    }

    fun eventsOf(rows: List<Row>): List<Event> = rows.mapNotNull { (it.proposal?.suggestion as? Suggestion.NewEvent)?.event }
    fun tasksOf(rows: List<Row>): List<Task> = rows.mapNotNull { (it.proposal?.suggestion as? Suggestion.NewTask)?.task }
    fun notesOf(rows: List<Row>): List<Note> = rows.mapNotNull { (it.proposal?.suggestion as? Suggestion.NewNote)?.note }

    /** A spreadsheet Quado's own task import reads back (title, due date, time, box, notes). */
    fun tasksCsv(tasks: List<Task>): String = buildString {
        append("Title,Due date,Due time,Priority,Notes\n")
        tasks.forEach { t ->
            val priority = when (t.quadrant) { Quadrant.DO.id -> "high"; Quadrant.SCHEDULE.id -> "medium"; Quadrant.DELEGATE.id -> "low"; else -> "" }
            append(listOf(t.text, t.dueDate, t.dueTime, priority, t.description).joinToString(",") { csvCell(it) }).append('\n')
        }
    }

    /** The list as the person would type it again, one line per thing with its when. */
    fun asText(rows: List<Row>): String = rows.filter { it.proposal != null }.joinToString("\n") { r ->
        "• " + r.proposal!!.suggestion.title + r.proposal.details.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
    }

    /** Suggested file names for the export, dated so a second export doesn't overwrite the first. */
    fun fileName(kind: String, today: LocalDate = LocalDate.now()): String {
        val stamp = today.toString()
        return when (kind) {
            "events" -> "Quado schedule $stamp.ics"
            "tasks" -> "Quado tasks $stamp.csv"
            "notes" -> "Quado notes $stamp.md"
            else -> "Quado schedule $stamp.txt"
        }
    }

    private fun csvCell(s: String): String =
        if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    private val BULLET = Regex("""^(?:[•●◦‣⁃*·-]+\s*|\[[ xX]?]\s*|\d{1,3}[.)]\s+)""")
    private val NOTES_HEADING = Regex("""(?i)^(?:my\s+)?(?:notes?|ideas?|thoughts|reminders to self|notes to self|misc)$""")
    private val DAY_ONLY = Regex("""(?i)^(?:on|every|each|the|this|next|week of|for)$""")
}
