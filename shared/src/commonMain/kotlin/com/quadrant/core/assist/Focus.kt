package com.quadrant.core.assist

import com.quadrant.core.data.Event
import com.quadrant.core.data.Note
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Reminder
import com.quadrant.core.data.Repeat
import com.quadrant.core.data.Subtask
import com.quadrant.core.data.Task
import com.quadrant.core.data.TaskColor
import com.quadrant.core.data.UserCalendar
import com.quadrant.core.time.Dates
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import com.quadrant.core.time.*

/**
 * The one thing a conversation is about. A note, task or event handed to Quado (the Ask Quado
 * button, or a long press), or the one thing Quado just made, stays the subject until the person
 * talks about something else: "pin it", "rename it to Packing", "move it to Friday", "add eggs to
 * it", "what's in it?" all land on it. Before this, a short instruction after a note was handed
 * over was glued to the hand over line and saved as a task (the user's screenshot, 6.26.0).
 *
 * Everything here is read from the words and the item itself. The model is only asked an open
 * question about the item, and only answers from the item's own words.
 */
object Focus {

    private const val MARK = "⁣item:"

    fun token(task: Task): String = "${MARK}task:${task.id}"
    fun token(event: Event): String = "${MARK}event:${event.id}"
    fun isToken(text: String): Boolean = text.startsWith(MARK)

    /** A rescue card's answer for a stuck task (Stuck, 7.9.0). */
    fun stuckToken(task: Task, choice: String): String = "${MARK}stuck:$choice:${task.id}"
    /** A behind card's "spread what's left" for a planned out task (BackPlan, 7.9.0). */
    fun spreadToken(task: Task): String = "${MARK}spread:${task.id}"
    /** A promise card's answer (Promises, 7.9.0): "add" or "skip", with the promise's key. */
    fun promiseToken(key: String, add: Boolean): String = "${MARK}promise:${if (add) "add" else "skip"}:$key"
    fun promise(text: String): Pair<Boolean, String>? =
        if (!text.startsWith(MARK + "promise:")) null else text.removePrefix(MARK + "promise:").let { (it.substringBefore(':') == "add") to it.substringAfter(':') }

    /** (choice, task) for a [stuckToken], else null. */
    fun stuck(text: String, tasks: List<Task>): Pair<String, Task>? {
        if (!text.startsWith(MARK + "stuck:")) return null
        val rest = text.removePrefix(MARK + "stuck:")
        val id = rest.substringAfterLast(':'); val choice = rest.substringBeforeLast(':')
        return tasks.firstOrNull { it.id == id }?.let { choice to it }
    }
    fun spread(text: String, tasks: List<Task>): Task? =
        if (!text.startsWith(MARK + "spread:")) null else tasks.firstOrNull { it.id == text.removePrefix(MARK + "spread:").trim() }

    fun of(note: Note) = Quado.Made("note", note.id, NoteHandoff.nameOf(note))
    fun of(task: Task) = Quado.Made("task", task.id, task.text)
    fun of(event: Event) = Quado.Made("event", event.id, event.title)

    /** The task or event a [token] names. */
    fun handed(text: String, tasks: List<Task>, events: List<Event>): Quado.Made? {
        if (!isToken(text)) return null
        val kind = text.removePrefix(MARK).substringBefore(':')
        val id = text.removePrefix(MARK).substringAfter(':').trim()
        return when (kind) {
            "task" -> tasks.firstOrNull { it.id == id }?.let(::of)
            "event" -> events.firstOrNull { it.id == id }?.let(::of)
            else -> null
        }
    }

    /** What the chat shows as the person's message for a hand over; null for anything typed. */
    fun userLine(text: String, tasks: List<Task>, events: List<Event>, notes: List<Note>): String? =
        NoteHandoff.noteOf(text, notes)?.let(NoteHandoff::userLine)
            ?: stuck(text, tasks)?.let { (c, t) -> "$c: “${t.text}”" }
            ?: spread(text, tasks)?.let { "Spread out what's left of “${it.text}”" }
            ?: promise(text)?.let { (add, _) -> if (add) "Make that promise a task" else "That wasn't a promise" }
            ?: handed(text, tasks, events)?.let { "Here's my ${it.kind} “${it.title}”" }

    /** Quado's first word on a handed over task or event: what it is, and the likely things to do. */
    /** The option that breaks a handed over task into steps ([Breakdown]). */
    const val BREAK_IT = "Break it into steps"

    fun ask(f: Quado.Made, tasks: List<Task>, events: List<Event>, today: LocalDate = LocalDate.now()): Quado.Answer {
        val lead = "What would you like me to do with “${f.title}”? Tap one, or tell me in your own words."
        tasks.firstOrNull { it.id == f.id }?.let { t ->
            val opts = buildList {
                if (!t.done) add("Mark it done") else add("Mark it not done")
                add(if (t.dueDate == today.plusDays(1).toString()) "Move it to the weekend" else "Move it to tomorrow")
                if (t.reminderMin == Reminder.NONE) add("Remind me an hour before")
                if (t.linkedEventId.isBlank() && t.dueDate.isNotBlank()) add("Put it on the calendar")
                if (t.quadrant != Quadrant.DO.id) add("Move it to Do first") else add("Move it to Schedule")
            }.let { if (!t.done && t.subtasks.isEmpty()) listOf(BREAK_IT) + it else it }
            return Quado.Answer(emptyList(), reply = "$lead\n${describe(t, today)}", options = opts.take(4), focus = of(t))
        }
        events.firstOrNull { it.id == f.id }?.let { e ->
            val opts = buildList {
                add(if (e.date == today.plusDays(1).toString()) "Move it to the weekend" else "Move it to tomorrow")
                if (e.reminderMin == Reminder.NONE) add("Remind me 30 minutes before")
                if (e.linkedTaskId.isBlank()) add("Add it to the matrix")
                if (Repeat.fromKey(e.repeat) == Repeat.NONE) add("Repeat it every week")
                add("Make it an hour long")
            }
            return Quado.Answer(emptyList(), reply = "$lead\n${describe(e)}", options = opts.take(4), focus = of(e))
        }
        return Quado.Answer(emptyList(), reply = "I couldn't find that just now. Open it again and ask me from there.")
    }

    /**
     * The thing this message is about: the last answer's subject, or the one thing it made when the
     * message points back at it ("pin it"). Null when it was deleted since, or there is none.
     */
    fun current(text: String, last: Quado.Turn?, tasks: List<Task>, events: List<Event>, notes: List<Note>): Quado.Made? {
        last ?: return null
        val f = last.focus ?: last.made.singleOrNull()?.takeIf { POINTS.containsMatchIn(text) } ?: return null
        return find(f, tasks, events, notes)
    }

    /**
     * The same, looking back past an answer that did nothing (a refusal, a "couldn't"), so one
     * misread line doesn't make Quado forget what was being talked about.
     */
    fun current(text: String, turns: List<Quado.Turn>, tasks: List<Task>, events: List<Event>, notes: List<Note>): Quado.Made? {
        val last = turns.lastOrNull() ?: return null
        // "Remind me to call mom in 10 minutes" asks for something new unless it points back ("remind me to do it"):
        // after the dentist, it changed the dentist's reminder (7.18.3 play test).
        NEW_REMINDER.find(text)?.let { m -> if (!BACK.containsMatchIn(text.substring(m.range.last))) return null }
        current(text, last, tasks, events, notes)?.let { return it }
        // A short follow up ("how many are left?") or one that says "it" may reach back past a
        // couple of answers that did nothing.
        if (!POINTS.containsMatchIn(text) && text.trim().split(Regex("""\s+""")).size > 5) return null
        for (turn in turns.reversed()) {
            if (turn.focus != null) return find(turn.focus, tasks, events, notes)
            val idle = turn.made.isEmpty() && (turn.quado == Scope.REFUSAL || IDLE.any { turn.quado.startsWith(it) })
            if (!idle) return null
        }
        return null
    }
    private val NEW_REMINDER = r("""^\s*(?:(?:please|can you|could you|quado,?)\s+)*remind me\s+(?:in\s+.+?\s+)?(?:to|that)\s+(?=\S)""")
    /** Pointing back inside what's to be remembered: "remind me to do it", never "remind me that the car needs oil". */
    private val BACK = r("""\b(?:it|its|it's|this|them)\b""")
    private val IDLE = listOf("I couldn't", "I can't", "I could only", "Quado couldn't", "I didn't catch")

    private fun find(f: Quado.Made, tasks: List<Task>, events: List<Event>, notes: List<Note>): Quado.Made? {
        return when (f.kind) {
            "note" -> notes.firstOrNull { it.id == f.id && !it.inTrash && !it.isLocked }?.let(::of)
            "task" -> tasks.firstOrNull { it.id == f.id && !it.inTrash }?.let(::of)
            "event" -> events.firstOrNull { it.id == f.id && !it.inTrash }?.let(::of)
            else -> null
        }
    }

    private fun r(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    /** "it", "this", "the note": the message is about the thing in focus. */
    private val POINTS = r("""\b(?:it|its|it's|this|that|this one|the (?:note|task|event|list|checklist|meeting|appointment|title|name))\b""")
    private const val IT = """(?:it|this|that|this one|the (?:note|task|event|list|checklist|whole thing|meeting|appointment))"""
    private val LEAD = r("""^(?:(?:hey|ok|okay|so|um|and|also|now|then|actually|oh|got it|alright|all right|right|yep|yes|great|cool|nice|perfect)[,\s]+)*(?:quado[,:]?\s+)?(?:(?:can|could|would|will) you\s+)?(?:please\s+)?(?:just\s+)?(?:go ahead and\s+)?""")
    private val ASKING = r("""^(?:what|what's|whats|how|when|where|which|who|why|is|are|does|do|did|has|have|was|were|tell me|show me|read|list)\b""")

    private fun clean(text: String): String = LEAD.replace(
        // A mention read as "it" at the very front, before the polite words: "it hey quado, …".
        text.trim().replace(r("""^(?:it|this)\s*,?\s+(?=(?:hey|ok|okay|um|actually|oh|quado|please|just|go ahead|(?:can|could|would|will) you)\b)"""), ""), "",
    ).trim().trimEnd('.', '!', '?', ' ')
        .replace(r("""[,\s]+(?:please|pls|thanks|thank you|thx|ty|cheers)[.!]*$"""), "").trim().trimEnd('.', '!', '?', ',', ' ')
        .replace('\u2019', '\'')
        // Typed in a hurry: "whats in it", "wheres it", "dont remind me".
        .replace(r("""\b(what|where|when|how|that|who)s\b"""), "$1's")
        .replace(r("""\b(don|doesn|isn|can|won|didn)t\b"""), "$1't")

    /** Quotes and a trailing "for me" off a name the person gave. */
    private fun bare(s: String): String = s.trim().trim('"', '“', '”', '\'', '‘', '’').replace(r("""\s+(?:for me|please|instead)$"""), "").trim().trim('"', '“', '”')

    private fun q(s: String) = "“${s.trim()}”"

    /**
     * Quado's answer when [text] is about [f]; null when it is a fresh request that should be read
     * as usual (a new task, a question about the week, a setting).
     */
    suspend fun act(
        text: String, f: Quado.Made, tasks: List<Task>, events: List<Event>, notes: List<Note>,
        brain: Brain?, calendars: List<UserCalendar>, defaultReminder: Int, today: LocalDate = LocalDate.now(),
    ): Quado.Answer? {
        val t = canon(clean(text))
        if (t.isBlank()) return null
        // Two changes in one breath: "move it to Monday and remind me an hour before" (7.6.3).
        // Each half is done in turn, the second on the thing as the first left it, as one change.
        TWO.find(t)?.let { m ->
            val first = t.substring(0, m.range.first).trim(); val second = t.substring(m.range.last + 1).trim()
            val did = act(first, f, tasks, events, notes, brain, calendars, defaultReminder, today)
            val one = did?.items?.singleOrNull()?.suggestion
            taskAfter(one)?.let { (before, mid) ->
                val then = act(second, f, tasks.map { if (it.id == mid.id) mid else it }, events, notes, brain, calendars, defaultReminder, today)
                val p = then?.items?.singleOrNull() ?: return@let
                val after = taskAfter(p.suggestion)?.second ?: return@let
                return Quado.Answer(listOf(Quado.Proposal(Suggestion.UpdateTask(before, after, "Updated"), p.details)), reply = "${did?.reply.orEmpty()} ${then.reply.orEmpty()}".trim(), focus = f.copy(title = after.text))
            }
            eventAfter(one)?.let { (before, mid) ->
                val then = act(second, f, tasks, events.map { if (it.id == mid.id) mid else it }, notes, brain, calendars, defaultReminder, today)
                val p = then?.items?.singleOrNull() ?: return@let
                val after = eventAfter(p.suggestion)?.second ?: return@let
                return Quado.Answer(listOf(Quado.Proposal(Suggestion.UpdateEvent(before, after, "Updated"), p.details)), reply = "${did?.reply.orEmpty()} ${then.reply.orEmpty()}".trim(), focus = f.copy(title = after.title))
            }
        }
        // "Change the duration" with nothing to change it to: ask for it rather than read the words
        // as something new (7.6.3, the user's "@Yea change the duration of the task").
        bareChange(t, f, tasks, events)?.let { return it }
        val asking = ASKING.containsMatchIn(t) || (text.trim().endsWith("?") && !r("""^(?:(?:can|could|would|will) you)\b""").containsMatchIn(text.trim()))
        val out = longerShorter(t, f, tasks, events) ?: when (f.kind) {
            "note" -> notes.firstOrNull { it.id == f.id }?.let { note(text, t, asking, it, notes, brain, calendars, defaultReminder, today) }
            "task" -> tasks.firstOrNull { it.id == f.id }?.let { task(text, t, asking, it, brain, today) }
            "event" -> events.firstOrNull { it.id == f.id }?.let { event(text, t, asking, it, brain, today) }
            else -> null
        } ?: return null
        // Gone to the trash: nothing is in focus any more.
        if (out.items.any { it.suggestion is Suggestion.DeleteNote || it.suggestion is Suggestion.DeleteTask || it.suggestion is Suggestion.DeleteEvent }) return out
        if (out.focus != null) return out
        val title = out.items.firstNotNullOfOrNull { p ->
            when (val s = p.suggestion) {
                is Suggestion.UpdateNote -> NoteHandoff.nameOf(s.after)
                is Suggestion.UpdateTask -> s.after.text
                is Suggestion.UpdateEvent -> s.after.title
                else -> null
            }
        } ?: f.title
        return out.copy(focus = f.copy(title = title))
    }

    // ---- one change, said every way ----

    /**
     * The many ways people ask for one change, put into the few the readers below know (7.6.3, the
     * user: "Change the duration to 5 hours" after handing a task over made a new task instead).
     * Only ever applied to a message already known to be about the thing in focus.
     */
    private val CANON: List<Pair<Regex, String>> = listOf(
        // A mention read as "it" at the front: "it change the duration…" is "change the duration…",
        // "it the place is the office" is "the place is the office".
        r("""^(?:it|this|that)\s+(?=(?:change|set|make|move|push|pull|rename|call|mark|delete|remove|add|put|give|colou?r|tick|reschedule|archive|pin|repeat|remind|update|edit|shift|bump|start|drop|cancel|scrap|delegate|schedule|file|finish|complete|do|the|its|duration|length|due|place|location|title|name|reminder|note|notes|details?)\b)""") to "",
        // Said of a mention read as "it": "it it's done", "it I finished it".
        r("""^(?:it|this|that)\s*,?\s+(?=(?:it|it'?s|it is|this|i|i'?ve|i'?m|we|that'?s)\b)""") to "",
        // Its box, said as what it is (7.6.3): "this is really urgent now", "it's not important anymore".
        r("""^(?:it'?s|it is|this is|that'?s|that is)\s+(?:really\s+|very\s+|super\s+|quite\s+)?(?:urgent|a priority|top priority)(?:\s+(?:now|today|right now))?$""") to "move it to do first",
        r("""^(?:it'?s|it is|this is|that'?s|that is)?\s*(?:really\s+)?not\s+(?:that\s+|very\s+|really\s+)?important(?:\s+(?:at all|anymore|any more|now))?$""") to "move it to delegate",
        r("""^(?:it'?s|it is|this is|that'?s|that is)?\s*(?:really\s+)?not\s+(?:that\s+|very\s+|really\s+)?urgent(?:\s+(?:at all|anymore|any more|now))?$""") to "move it to schedule",
        r("""^(?:make|mark|set)\s+(?:it|this)\s+(?:as\s+)?(?:urgent|a priority|high priority|top priority|urgent and important)$""") to "move it to do first",
        r("""^(delegate|schedule|eliminate)\s+(?:it|this|that)$""") to "move it to $1",
        // A note's folder: "file it under Work".
        r("""^file\s+(?:it|this)\s+(?:under|in|into|with)\s+(?:the\s+)?(.+?)(?:\s+folder)?$""") to "move it to the $1 folder",
        r("""^(?:it'?s|it is|this is|make it|mark it(?: as)?)?\s*(?:important|important for me)\s+(?:but|and)\s+not\s+urgent$""") to "move it to schedule",
        r("""^(?:it'?s|it is|this is|make it|mark it(?: as)?)?\s*urgent\s+(?:but|and)\s+not\s+important$""") to "move it to delegate",
        r("""^(?:it'?s|it is|this is|make it|mark it(?: as)?)?\s*(?:not urgent (?:and|or|nor) not important|neither urgent nor important|not important (?:and|or|nor) not urgent)$""") to "move it to eliminate",
        r("""^(?:it'?s|it is|this is|make it|mark it(?: as)?)?\s*(?:urgent and important|important and urgent)$""") to "move it to do first",
        // Taking something off: "take the reminder off", "no due date", "it doesn't repeat".
        r("""^take\s+(?:the\s+|its\s+)?(reminder|alert|location|place|venue|address|date|due date|day|deadline|colou?r|details|notes|description|time)\s+off(?:\s+(?:it|this))?$""") to "remove the $1",
        r("""^take\s+off\s+(?:the\s+|its\s+)?(reminder|alert|location|place|venue|address|date|due date|day|deadline|colou?r|details|notes|description|time)$""") to "remove the $1",
        r("""^no\s+(?:more\s+)?(due date|date|day|deadline|location|place|venue|colou?r|time)$""") to "remove the $1",
        r("""^(?:it\s+)?(?:doesn'?t|does not|shouldn'?t|should not|won'?t|will not|isn'?t going to)\s+repeat(?:\s+any ?more)?$""") to "stop repeating it",
        r("""^(?:don'?t|do not)\s+pin\s+(?:it|this)$""") to "unpin it",
        // Length.
        r("""^(?:change|set|update|make|adjust|edit|switch)\s+(?:the\s+|its\s+|it'?s\s+)?(?:duration|length|estimate|time it takes|time needed|how long it (?:takes|lasts|will take))(?:\s+of\s+(?:it|this|that|the \w+))?\s+(?:to|at|as|for|into)\s+(.+)$""") to "make it $1 long",
        r("""^(?:the\s+|its\s+)?(?:duration|length|estimate)\s*(?:is|should be|will be|=|:|of)?\s*(.+)$""") to "make it $1 long",
        r("""^change how long (?:it|this) (?:takes|lasts|will take) to\s+(.+)$""") to "make it $1 long",
        r("""^(?:give|allow|allot|budget|block out|set aside)\s+(?:it|this|that)\s+(?:about\s+|around\s+)?(?!another\b|an extra\b|one more\b|extra\b)(.+?)(?<!\bmore|\bextra)$""") to "make it $1 long",
        r("""^(?:it'?ll|it will|it should|it'?s going to|this will|it might)\s+(?:take|last|need)\s+(?:about\s+|around\s+|roughly\s+)?(.+)$""") to "it takes $1",
        r("""^(?:it|this)\s+(?:runs|goes on for|goes for)\s+(.+)$""") to "it lasts $1",
        r("""^make it take\s+(.+)$""") to "it takes $1",
        // Day and time.
        r("""^(?:change|set|update|move|make|switch|edit)\s+(?:the\s+|its\s+)?(?:due date|due day|date|day|due)(?:\s+(?:of|for|on)\s+(?:it|this|that))?\s+(?:to|for|as|on)\s+(.+)$""") to "move it to $1",
        r("""^(?:change|set|update|move|make|switch|edit)\s+(?:the\s+|its\s+)?(?:time|start time|start|due time)(?:\s+(?:of|for|on)\s+(?:it|this|that))?\s+(?:to|for|as|at)\s+(.+)$""") to "move it to $1",
        r("""^(?:make it|it'?s|it is|now it'?s)\s+due\s+(.+?)(?:\s+now)?$""") to "move it to $1",
        r("""^due\s+(.+)$""") to "move it to $1",
        r("""^do (?:it|this) (.+?)(?:\s+instead)?$""") to "move it to $1",
        r("""^make it (?:start|begin) (?:at\s+)?(.+)$""") to "move it to $1",
        r("""^(?:start|begin) (?:it|this) (?:at\s+)?(.+)$""") to "move it to $1",
        r("""^set (?:it|this) (?:for|to)\s+(.+)$""") to "move it to $1",
        // "Make it 2 hours instead" is a length and "make it red instead" a colour; only a when moves it.
        r("""^make it ((?:.*\s)?(?:minutes?|mins?|hours?|hrs?|long|longer|shorter|red|orange|yellow|green|blue|purple|pink|grey|gray|teal|navy|black|white|colou?r)) instead$""") to "make it $1",
        r("""^make it (.+?) instead$""") to "move it to $1",
        // Reminders.
        r("""^(?:change|set|update|make|move|switch)\s+(?:the\s+|its\s+|my\s+)?(?:reminder|alert|notification)(?:\s+(?:of|for|on)\s+(?:it|this|that))?\s+(?:to|for|at)\s+(.+)$""") to "remind me $1",
        r("""^(?:give|send|set|add)\s+(?:me\s+)?(?:a\s+|an\s+)?(?:reminder|alert|notification)\s+(?:for\s+)?(.+?)$""") to "remind me $1",
        // Colour.
        r("""^(?:change|set|update|switch|make)\s+(?:the\s+|its\s+)?colou?r\s+(?:to\s+)?(.+)$""") to "make it $1",
        r("""^colou?r (?:it|this)\s+(.+)$""") to "make it $1",
        // Place.
        r("""^(?:the\s+)?(?:place|location|venue|address)\s+(?:is|will be|should be)\s+(.+)$""") to "location $1",
        r("""^(?:add|set|put)\s+(?:the\s+|a\s+)?(?:place|location|venue|address)\s*(?:to|as|of)?\s*(.+)$""") to "location $1",
        r("""^(?:change|update|switch)\s+(?:the\s+|its\s+)?(?:place|location|venue|address)\s+(?:to\s+)?(.+)$""") to "location $1",
        r("""^(?:it|this)\s+(?:happens|is happening|takes place|will be)\s+(?:at|in)\s+(.+)$""") to "location $1",
        // Notes and details.
        r("""^(?:add|put|write)\s+(?:some\s+)?(?:details?|notes?|a note|a comment|comments?|a description)\s*(?:on it|to it)?\s*(?:saying|that|:)?\s+(.+)$""") to "add note $1",
        r("""^(?:note|notes|details?)\s+(?:on it|for it)?\s*:\s*(.+)$""") to "add note $1",
        // All day.
        r("""^(?:it'?s|it is|make it)\s+(?:an?\s+)?all day(?:\s+(?:thing|event))?$""") to "make it all day",
        // Repeats.
        r("""^repeat (?:it|this)\s+(every\s+.+)$""") to "make it $1",
    )

    /** Just a length: "2 hours", "an hour and a half", "90 minutes". */
    /** A single change to a task as before and after, so a second change can follow it. */
    private fun taskAfter(s: Suggestion?): Pair<Task, Task>? = when (s) {
        is Suggestion.UpdateTask -> s.before to s.after
        is Suggestion.RescheduleTask -> s.task to s.task.copy(dueDate = s.date.toString(), dueTime = s.time?.toString()?.take(5) ?: s.task.dueTime)
        is Suggestion.MoveTask -> s.task to s.task.copy(quadrant = s.quadrant.id)
        else -> null
    }

    private fun eventAfter(s: Suggestion?): Pair<Event, Event>? = when (s) {
        is Suggestion.UpdateEvent -> s.before to s.after
        is Suggestion.RescheduleEvent -> s.event to s.event.copy(date = s.date.toString(), time = s.time?.toString()?.take(5) ?: s.event.time)
        else -> null
    }

    /** Where a second change starts: "…, and remind me…", "… then make it red". */
    private val TWO = r("""\s*,?\s+(?:and\s+(?:also\s+|then\s+)?|then\s+|also\s+|plus\s+)(?=(?:remind me|move it|make it|set it|set the|set a|change the|change it|put it|rename it|call it|give it|mark it|colou?r it|push it|pull it|repeat it|pin it|add a reminder|add the location|the place is)\b)|\s*,\s+(?=(?:remind me|move it|make it|set it|change the|put it|rename it|call it|give it|mark it|colou?r it|push it|repeat it)\b)""")

    private val ONLY_LENGTH = r("""^(?:about\s+|around\s+|roughly\s+)?(?:\d+(?:\.\d+)?|a|an|one|two|three|four|five|six|half an?)\s*(?:minutes?|mins?|hours?|hrs?|h)(?:\s+and a half)?$""")

    private fun canon(t: String): String {
        var out = t
        for ((re, to) in CANON) {
            val m = re.find(out) ?: continue
            out = re.replace(out, to).replace(Regex("""\s{2,}"""), " ").trim()
            if (m.range.first > 0 || to.isEmpty()) continue
        }
        return out
    }

    /**
     * Longer or shorter by so much (7.6.3): "make it 30 minutes longer", "add an hour to it", "give
     * it another hour", "take 30 minutes off it". Signed minutes, or null.
     */
    private fun lengthBy(t: String): Int? {
        val amount = """(.+?)"""
        val more = listOf(
            r("""^(?:make|have)\s+(?:it|this)\s+$amount\s+(?:longer|more)$"""),
            r("""^(?:add|put)\s+(?:another\s+|an extra\s+|one more\s+)?$amount\s+(?:to|on|onto)\s+(?:it|this|the length|the duration)$"""),
            r("""^(?:give|allow)\s+(?:it|this)\s+(?:another|an extra|one more)\s+$amount$"""),
            r("""^(?:give|allow)\s+(?:it|this)\s+$amount\s+(?:more|extra)$"""),
            r("""^(?:extend|lengthen|stretch)\s+(?:it|this)\s+by\s+$amount$"""),
            r("""^(?:it'?ll|it will|it)\s+(?:take|need|takes|needs)\s+$amount\s+(?:longer|more)$"""),
        )
        val less = listOf(
            r("""^(?:make|have)\s+(?:it|this)\s+$amount\s+(?:shorter|less)$"""),
            r("""^(?:take|cut|knock|shave|trim)\s+$amount\s+off(?:\s+(?:it|this|the length|the duration))?$"""),
            r("""^(?:shorten|cut|reduce|trim)\s+(?:it|this|the length|the duration)\s+by\s+$amount$"""),
            r("""^(?:it'?ll|it will|it)\s+(?:take|need|takes|needs)\s+$amount\s+less$"""),
        )
        for ((list, sign) in listOf(more to 1, less to -1)) for (re in list) {
            val m = re.matchEntire(t) ?: continue
            val said = m.groupValues[1].replace(r("""^(?:another|an extra|one more)\s+"""), "an ")
            val min = spokenLength(said) ?: spokenLength("an $said") ?: continue
            return sign * min
        }
        return null
    }

    private fun longerShorter(t: String, f: Quado.Made, tasks: List<Task>, events: List<Event>): Quado.Answer? {
        val by = lengthBy(t) ?: return null
        val word = if (by > 0) "longer" else "shorter"
        when (f.kind) {
            "task" -> tasks.firstOrNull { it.id == f.id }?.let { k ->
                val len = (k.durationMin + by).coerceIn(5, 24 * 60)
                if (k.durationMin <= 0 && by < 0) return Quado.Answer(emptyList(), reply = "${q(k.text)} has no length yet. Say how long it takes, like “make it 2 hours long”.")
                return upd(k, k.copy(durationMin = len), "${lengthWords(len)} long", "${q(k.text)} takes ${lengthWords(len)} now, ${lengthWords(kotlin.math.abs(by))} $word.")
            }
            "event" -> events.firstOrNull { it.id == f.id }?.let { e ->
                val now = if (e.durationMin > 0) e.durationMin else 60
                val len = (now + by).coerceIn(5, 24 * 60)
                return upd(e, e.copy(durationMin = len, allDay = false), "${lengthWords(len)} long", "${q(e.title)} runs ${Dates.timeShort(e.time)} to ${Dates.timeShort(Dates.addMinutes(e.time, len))} now.")
            }
        }
        return null
    }

    /** "Change the duration", "rename it", "move it": the change is clear, the new value isn't. */
    private fun bareChange(t: String, f: Quado.Made, tasks: List<Task>, events: List<Event>): Quado.Answer? {
        val m = r("""^(?:change|set|update|edit|adjust|fix)\s+(?:the\s+|its\s+)?(duration|length|time|date|due date|day|reminder|name|title|place|location|colou?r|box|deadline)(?:\s+of\s+(?:it|this|that|the \w+))?$|^(rename|move|reschedule|recolou?r)(?:\s+(?:it|this|that))?$""").matchEntire(t) ?: return null
        val what = m.groupValues.drop(1).first { it.isNotBlank() }.lowercase()
        val name = q(f.title)
        val (ask, options) = when {
            what in setOf("duration", "length") -> "How long should $name take?" to listOf("Make it 30 minutes long", "Make it 1 hour long", "Make it 2 hours long")
            what == "time" -> "What time should $name be?" to listOf("Move it to 9am", "Move it to noon", "Move it to 5pm")
            what in setOf("date", "due date", "day", "move", "reschedule") -> "When should $name be?" to listOf("Move it to today", "Move it to tomorrow", "Move it to next week")
            what == "reminder" -> "When should I remind you about $name?" to listOf("Remind me 10 minutes before", "Remind me an hour before", "Remind me a day before")
            what in setOf("name", "title", "rename") -> "What should $name be called? Say “call it” and the new name." to emptyList()
            what in setOf("place", "location") -> "Where is $name? Say “the place is” and where." to emptyList()
            what.startsWith("colo") || what.startsWith("recolo") -> "What colour should $name be?" to listOf("Make it red", "Make it blue", "Make it green")
            what == "box" -> "Which box should $name go in?" to listOf("Move it to Do first", "Move it to Schedule", "Move it to Delegate", "Move it to Eliminate")
            what == "deadline" -> "When does $name have to be done by?" to listOf("The deadline is Friday", "The deadline is next week")
            else -> return null
        }
        // Kept on the same thing, so whichever is picked (or a plain "2 hours") changes it.
        return Quado.Answer(emptyList(), reply = ask, options = options, focus = f)
    }

    // ---- shared pieces ----

    private val DELETE = r("""^(?:delete|remove|trash|bin|scrap|get rid of|throw away|throw out|ditch|erase|cancel)(?:\s+$IT)?(?:\s+(?:for good|now|entirely|completely))?$""")
    private val RENAME = r("""^(?:rename|retitle|re title|title|call|name)\s+(?:$IT\s+)?(?:to\s+|as\s+)?(.+)$|^(?:change|set|make|update)\s+(?:the |its )?(?:title|name)\s+(?:to\s+|as\s+)?(.+)$|^(?:the |its )?(?:title|name) (?:should be|is)\s+(.+)$""")
    private val OPENS = r("""^(?:open|show|show me|go to|take me to|pull up|bring up)\s+$IT$""")
    private val LOCK = r("""\b(?:lock|password|passcode|fingerprint|encrypt|hide)\b""")
    private val SHARE = r("""\b(?:share|send|export|print|pdf|email|text it)\b""")

    // "call it school not school hand" keeps only the new name, and a name starts with a capital
    // the way every other name Quado writes does (7.7.6).
    private fun renameTo(t: String): String? = RENAME.find(t)?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }
        ?.replace(r(""",?\s+(?:not|instead of|rather than)\s+.+$"""), "")?.let(::bare)
        ?.replaceFirstChar { it.uppercase() }?.takeIf { it.isNotBlank() && it.length <= 120 }

    /** "red", "dark blue", "no colour" → the closest of the app's colours. */
    private fun colour(t: String): TaskColor? {
        if (!r("""\b(?:colou?r|make it|turn it|paint|tint|mark it)\b""").containsMatchIn(t)) return null
        if (r("""\b(?:no|remove the|clear the|take off the|without(?: a)?|plain|default)\s*colou?r\b|\bplain\b|\buncolou?r""").containsMatchIn(t)) return TaskColor.NONE
        TaskColor.entries.firstOrNull { it != TaskColor.NONE && r("""\b${it.label}\b""").containsMatchIn(t) }?.let { return it }
        return when {
            r("""\b(?:light|sky|baby) blue\b""").containsMatchIn(t) -> TaskColor.SKY
            r("""\b(?:navy|dark blue)\b""").containsMatchIn(t) -> TaskColor.INDIGO
            r("""\bred\b""").containsMatchIn(t) -> TaskColor.CORAL
            r("""\borange\b""").containsMatchIn(t) -> TaskColor.TANGERINE
            r("""\b(?:yellow|gold|golden)\b""").containsMatchIn(t) -> TaskColor.AMBER
            r("""\bgreen\b""").containsMatchIn(t) -> TaskColor.SAGE
            r("""\bblue\b""").containsMatchIn(t) -> TaskColor.OCEAN
            r("""\b(?:purple|violet)\b""").containsMatchIn(t) -> TaskColor.PLUM
            r("""\b(?:pink|magenta)\b""").containsMatchIn(t) -> TaskColor.BERRY
            r("""\bbrown\b""").containsMatchIn(t) -> TaskColor.MOCHA
            r("""\b(?:grey|gray|silver)\b""").containsMatchIn(t) -> TaskColor.SLATE
            else -> null
        }
    }

    private fun colourWord(c: TaskColor) = if (c == TaskColor.NONE) "no colour" else c.label.lowercase()

    /** "eggs, milk and bread" → three items. */
    private fun items(s: String): List<String> = s.split(Regex("""\s*,\s*(?:and\s+)?|\s+and\s+|\s*;\s*|\n""", RegexOption.IGNORE_CASE))
        .map(::bare).filter { it.isNotBlank() }

    private fun matches(line: String, what: String): Boolean {
        val a = line.lowercase().removePrefix("[ ] ").removePrefix("[x] ").trim()
        val b = what.lowercase().trim().replace(ARTICLE, "").trim()
        return b.isNotBlank() && (a == b || a.contains(b) || (a.length >= 3 && b.contains(a)))
    }
    private val ARTICLE = r("""^(?:the|a|an|any|my|some|anything about|something about)\s+""")

    /** A search that a single shared word can satisfy: "the budget" finds "Budget is 400 dollars". */
    private fun mentions(line: String, what: String): Boolean {
        if (matches(line, what)) return true
        val words = what.lowercase().replace(ARTICLE, "").split(Regex("""[^\p{L}\p{N}]+""")).filter { it.length >= 3 && it !in setOf("the", "and", "about", "any", "with") }
        val l = line.lowercase()
        return words.isNotEmpty() && words.all { w -> Regex("""\b${Regex.escape(w.removeSuffix("s"))}""").containsMatchIn(l) }
    }

    /** “a”, “b” and “c”. */
    private fun names(xs: List<String>): String = xs.map(::q).let { if (it.size <= 1) it.joinToString() else it.dropLast(1).joinToString(", ") + " and " + it.last() }

    /** "a day", "two weeks", "30 minutes" → minutes, for pushing something along. */
    private fun shiftMinutes(t: String): Long? {
        val m = r("""\b(?:push|move|delay|postpone|bump|shift|put)\b.*?\b(back|forward|later|earlier|out|ahead|up)?\s*(?:by\s+)?(a|an|one|two|three|four|five|six|half an?|\d+)\s+(minutes?|mins?|hours?|hrs?|days?|weeks?)\b\s*(later|earlier|back|forward|sooner)?""").find(t) ?: return null
        val n = when (val w = m.groupValues[2].lowercase()) {
            "a", "an", "one" -> 1.0; "two" -> 2.0; "three" -> 3.0; "four" -> 4.0; "five" -> 5.0; "six" -> 6.0
            else -> if (w.startsWith("half")) 0.5 else w.toDoubleOrNull() ?: return null
        }
        val unit = m.groupValues[3].lowercase()
        val mins = n * when { unit.startsWith("min") -> 1; unit.startsWith("h") -> 60; unit.startsWith("d") -> 1440; else -> 10080 }
        val dir = (m.groupValues[1] + " " + m.groupValues[4]).lowercase()
        val sign = if (r("""\b(?:forward|earlier|up|sooner)\b""").containsMatchIn(dir) && !r("""\bback\b""").containsMatchIn(dir)) -1 else 1
        return (mins * sign).toLong()
    }

    /**
     * A bare weekday said of something already ahead ("change it to Friday" for next Thursday's
     * dinner) is that weekday in the thing's own week, not the nearest one to today (which on a
     * Friday is today itself). If that day has already passed, the next one.
     */
    private fun weekdayNear(t: String, current: LocalDate?, today: LocalDate, s: Refine.Signals): Refine.Signals {
        if (current == null || !current.isAfter(today) || s.date == null) return s
        val m = r("""\b(mon|tue|tues|wed|wednes|thu|thur|thurs|fri|sat|satur|sun)(?:day)?\b""").find(t) ?: return s
        if (r("""\b(?:this|next|last|coming)\s+${m.value}\b""").containsMatchIn(t)) return s
        val dow = when (m.groupValues[1].lowercase().take(3)) {
            "mon" -> kotlinx.datetime.DayOfWeek.MONDAY; "tue" -> kotlinx.datetime.DayOfWeek.TUESDAY; "wed" -> kotlinx.datetime.DayOfWeek.WEDNESDAY
            "thu" -> kotlinx.datetime.DayOfWeek.THURSDAY; "fri" -> kotlinx.datetime.DayOfWeek.FRIDAY; "sat" -> kotlinx.datetime.DayOfWeek.SATURDAY
            else -> kotlinx.datetime.DayOfWeek.SUNDAY
        }
        val inItsWeek = current.previousOrSame(kotlinx.datetime.DayOfWeek.MONDAY).plusDays(dow.value - 1L)
        return s.copy(date = if (inItsWeek.isBefore(today)) today.nextOrSame(dow) else inItsWeek)
    }

    /**
     * "Push it to next week" said of something already in next week means a week later, the same
     * weekday; said of something this week (or with no date) it means next Monday, as before.
     */
    private fun nextWeekOf(t: String, current: LocalDate?, today: LocalDate, s: Refine.Signals): Refine.Signals {
        if (current == null || !r("""\bnext week\b""").containsMatchIn(t)) return s
        if (r("""\b(?:mon|tues?|wed(?:nes)?|thu(?:rs)?|fri|sat(?:ur)?|sun)(?:day)?\b""").containsMatchIn(t)) return s
        val nextMonday = today.next(kotlinx.datetime.DayOfWeek.MONDAY)
        return if (!current.isBefore(nextMonday)) s.copy(date = current.plusWeeks(1)) else s
    }

    /** A move with a day or a time in it, or a message that is only a "when" ("Friday at 3"). */
    private val MOVES = r("""\b(?:move|moving|push|reschedule|change|shift|postpone|delay|bump|due)\b|\b(?:make|set|put|do|have|need|want) (?:it|this|that)\b|\b(?:it|this|that)(?:'s| is)? (?:on|at|for|to)\b""")
    private fun onlyWhen(t: String, today: LocalDate): Boolean = Slots.read(t, today).let { (it.date != null || it.start != null) && it.title.isBlank() } ||
        (looseDay(t, today) != null && r("""^(?:(?:on|for|to|at|by)\s+)?(?:the |this |next )?(?:weekend|week|month)$""").matches(t))

    /** "The weekend", "next week", "next month": days the slot reader leaves for a whole request to settle. */
    private fun looseDay(t: String, today: LocalDate): LocalDate? = when {
        r("""\b(?:the|this) weekend\b|\bweekend\b""").containsMatchIn(t) && !r("""\bnext weekend\b""").containsMatchIn(t) ->
            if (today.dayOfWeek == kotlinx.datetime.DayOfWeek.SUNDAY) today else today.nextOrSame(kotlinx.datetime.DayOfWeek.SATURDAY)
        r("""\bnext weekend\b""").containsMatchIn(t) -> today.next(kotlinx.datetime.DayOfWeek.SATURDAY).plusWeeks(if (today.dayOfWeek.value >= 6) 0 else 1)
        r("""\bnext week\b""").containsMatchIn(t) -> today.next(kotlinx.datetime.DayOfWeek.MONDAY)
        r("""\bnext month\b""").containsMatchIn(t) -> today.plusMonths(1).withDayOfMonth(1)
        else -> null
    }

    /** "30 minutes", "1 hour", "1 hour 30 minutes". */
    private fun lengthWords(min: Int): String {
        val h = min / 60; val m = min % 60
        val hp = if (h == 1) "1 hour" else "$h hours"
        return when { h == 0 -> "$m minutes"; m == 0 -> hp; else -> "$hp $m minutes" }
    }

    private fun describe(t: Task, today: LocalDate): String = buildList {
        add(com.quadrant.core.data.boxName(t.quadrant))
        if (t.done) add("done")
        if (t.dueDate.isNotBlank()) add("due " + whenWords(t.dueDate, t.dueTime, today))
        t.stepsLine?.let { add("$it steps") }
        if (t.location.isNotBlank()) add("at ${t.location}")
    }.joinToString(" · ")

    private fun describe(e: Event): String = buildList {
        add(Dates.prettyIsoLong(e.date) + if (e.allDay) ", all day" else ", ${Dates.timeShort(e.time)} to ${Dates.timeShort(e.endTime)}")
        if (Repeat.fromKey(e.repeat) != Repeat.NONE) add(Dates.repeatSummary(e).lowercase())
        if (e.location.isNotBlank()) add("at ${e.location}")
    }.joinToString(" · ")

    private fun whenWords(date: String, time: String, today: LocalDate): String {
        val d = when (Dates.parseIso(date)) {
            today -> "today"
            today.plusDays(1) -> "tomorrow"
            else -> Dates.prettyIsoLong(date)
        }
        return if (time.isBlank()) d else "$d at ${Dates.timeShort(time)}"
    }

    /** An open question about the item, answered by the model from the item's own words. */
    private suspend fun think(brain: Brain?, kind: String, facts: String, question: String): String? {
        if (brain == null || !brain.ready) return null
        return runCatching {
            val prompt = buildString {
                appendLine("You are Quado, the assistant inside a planner app. Answer the person's question about their $kind, using only what is written below.")
                appendLine("If it isn't there, say plainly that the $kind doesn't say. Answer in one to three short sentences, in plain words.")
                appendLine()
                appendLine(facts.take(3000))
                appendLine()
                appendLine("Question: $question")
                append("Answer:")
            }
            val raw = withTimeout(90_000) { brain.answer(prompt) }
            AppThinking.tidy(raw.substringAfter("Answer:").lines().filter { it.isNotBlank() }.joinToString(" ").trim().trim('"'))
                // A facts line read back ("Done: false", Stage D) is no answer; the code's own one follows.
                .takeIf { it.length >= 4 && !it.trimStart().startsWith("{") && !Regex("""^(?:Task|Box|Due|Done|Steps|Notes|Place|Event|When|Title|Note):""").containsMatchIn(it.trimStart()) }?.take(600)
        }.getOrNull()
    }

    private fun upd(n: Note, after: Note, details: String, reply: String) =
        Quado.Answer(listOf(Quado.Proposal(Suggestion.UpdateNote(n, after, "Notes"), details)), reply = reply)

    private fun upd(t: Task, after: Task, details: String, reply: String) =
        Quado.Answer(listOf(Quado.Proposal(Suggestion.UpdateTask(t, after, "Updated"), details)), reply = reply)

    private fun upd(e: Event, after: Event, details: String, reply: String) =
        Quado.Answer(listOf(Quado.Proposal(Suggestion.UpdateEvent(e, after, "Updated"), details)), reply = reply)

    private fun one(p: Quado.Proposal) = Quado.Answer(listOf(p), reply = Quado.spoken(listOf(p)))

    // ---- notes ----

    private suspend fun note(
        original: String, t: String, asking: Boolean, n: Note, notes: List<Note>, brain: Brain?,
        calendars: List<UserCalendar>, defaultReminder: Int, today: LocalDate,
    ): Quado.Answer? {
        val name = NoteHandoff.nameOf(n)
        val lines = n.body.lines()
        val checks = lines.filter { Note.CHECK_LINE.containsMatchIn(it) }
        val list = NoteHandoff.isChecklist(n) || checks.isNotEmpty()
        val points = POINTS.containsMatchIn(t)

        if (asking) {
            // How much is in it.
            if (r("""\bhow many\b.*\b(?:ticked|done|checked|finished|left|remaining|to go|unticked|open)\b|\bhow (?:far|much) (?:along|done|left)\b""").containsMatchIn(t) && list) {
                val done = checks.count { it.startsWith("[x]", true) }
                return Quado.Answer(emptyList(), reply = "${checks.size} items in ${q(name)}: $done ticked, ${checks.size - done} to go.")
            }
            if (r("""\bhow many\b.*\b(?:items?|lines?|things|entries|points|bullets|tasks?|steps?)\b""").containsMatchIn(t)) {
                val ls = NoteHandoff.lines(n)
                return Quado.Answer(emptyList(), reply = if (list) "${checks.size} items, ${checks.count { it.startsWith("[x]", true) }} of them ticked." else "${ls.size} line${if (ls.size == 1) "" else "s"} in ${q(name)}.")
            }
            if (r("""\bhow many words\b|\bhow long is\b|\bhow big is\b""").containsMatchIn(t)) {
                val words = n.body.split(Regex("""\s+""")).count { it.any(Char::isLetterOrDigit) }
                return Quado.Answer(emptyList(), reply = "${q(name)} has $words word${if (words == 1) "" else "s"} over ${lines.count { it.isNotBlank() }} lines${if (n.attachments.isNotEmpty()) ", and ${n.attachments.size} attachment${if (n.attachments.size == 1) "" else "s"}" else ""}.")
            }
            if (r("""\bwhen\b.*\b(?:edit|edited|change|changed|update|updated|write|wrote|written|made|make|create|created|touch|touched|save|saved)\b""").containsMatchIn(t)) {
                return Quado.Answer(emptyList(), reply = "${q(name)} was last changed ${Dates.relative(n.updatedAt).lowercase()}.")
            }
            if (r("""\b(?:is it|it's|its|is this|is the note)\s+pinned\b""").containsMatchIn(t)) return Quado.Answer(emptyList(), reply = if (n.pinned) "Yes, ${q(name)} is pinned to the top." else "No, it isn't pinned. Say “pin it” and it will be.")
            if (r("""\b(?:which|what) folder\b|\bwhere(?:'s| is) (?:it|this|the note)\b|\bis it (?:in a|filed)\b""").containsMatchIn(t)) return Quado.Answer(emptyList(), reply = if (n.folder.isBlank()) "${q(name)} isn't in a folder. Say “move it to Work” to file it." else "${q(name)} is in the ${n.folder} folder.")
            if (r("""\bis it archived\b""").containsMatchIn(t)) return Quado.Answer(emptyList(), reply = if (n.archived) "Yes, it's archived." else "No, it isn't archived.")
            if (r("""\b(?:what colou?r|which colou?r)\b""").containsMatchIn(t)) return Quado.Answer(emptyList(), reply = "${q(name)} is ${colourWord(TaskColor.fromKey(n.color))}.")
            // What it says.
            if (r("""^(?:what(?:'s| is| does)?\s+(?:in|on)\s+$IT|what does $IT say|read (?:me )?$IT|read it out|show me $IT|what's on the list|what(?:'s| is) left|what do i (?:still )?(?:need|have) to)\b""").containsMatchIn(t) || r("""^(?:what(?:'s| is) (?:in|on) it|what does it say)$""").matches(t)) {
                val show = if (r("""\b(?:left|still|need|have to)\b""").containsMatchIn(t) && list) checks.filter { it.startsWith("[ ]") } else lines.filter { it.isNotBlank() }
                if (show.isEmpty()) return Quado.Answer(emptyList(), reply = if (list) "Nothing left on ${q(name)}. Every item is ticked." else "${q(name)} is empty.")
                val clean = show.map { it.removePrefix("[ ] ").removePrefix("[x] ").removePrefix("[X] ").removePrefix("- ").removePrefix("• ").trimStart('#', ' ') }
                return Quado.Answer(emptyList(), reply = "${q(name)}:\n" + clean.take(12).joinToString("\n") { "- $it" } + (if (clean.size > 12) "\n- and ${clean.size - 12} more" else ""))
            }
            // "Is milk on it?", "does it mention the budget?"
            r("""^(?:is|are|was|were)\s+(?:there\s+)?(?:any\s+)?(.+?)\s+(?:in|on)\s+$IT$|^(?:does|did)\s+$IT\s+(?:mention|say|include|have|contain|talk about)\s+(?:anything about\s+)?(.+)$|^did i (?:add|write|put|include)\s+(.+?)(?:\s+(?:in|on|to)\s+$IT)?$""").find(t)?.let { m ->
                val what = bare(m.groupValues.drop(1).first { it.isNotBlank() })
                val hits = NoteHandoff.lines(n).filter { mentions(it, what) }
                return Quado.Answer(emptyList(), reply = if (hits.isEmpty()) "${q(name)} doesn't mention ${q(what)}." else "Yes:\n" + hits.take(6).joinToString("\n") { "- $it" })
            }
            // Anything else asked about it: thought over from the note's own words.
            if (points) {
                think(brain, "note", "Title: ${n.title}\nNote:\n${n.body}", original)?.let { return Quado.Answer(emptyList(), reply = it) }
                return null
            }
            return null
        }

        // The hand over's own choices, said any way.
        NoteHandoff.pick(t)?.takeIf { !r("""^(?:add|put|write|jot|remove|delete|take|tick|check|move|file|rename|call)\b""").containsMatchIn(t) }?.let { choice ->
            return NoteHandoff.run(choice, n, brain, calendars, defaultReminder, today)
        }
        if (DELETE.matches(t)) return one(Quado.Proposal(Suggestion.DeleteNote(n, "Notes"), "Moves to the trash"))
        if (OPENS.matches(t)) return Quado.Answer(emptyList(), reply = "${q(name)} is in Notes${if (n.folder.isNotBlank()) ", in ${n.folder}" else ""}. Tap it there to open it.")

        if (r("""^(?:un ?pin|take (?:the )?pin off|remove (?:the )?pin)\b|\bunpin\b""").containsMatchIn(t)) {
            if (!n.pinned) return Quado.Answer(emptyList(), reply = "${q(name)} isn't pinned.")
            return upd(n, n.copy(pinned = false), "unpinned", "${q(name)} isn't pinned any more.")
        }
        if (r("""^(?:pin|stick|keep)\b.*\b(?:top|pin|pinned)\b|^pin\b""").containsMatchIn(t)) {
            if (n.pinned) return Quado.Answer(emptyList(), reply = "${q(name)} is already pinned to the top.")
            return upd(n, n.copy(pinned = true, archived = false), "pinned", "Pinned. ${q(name)} sits at the top of Notes now.")
        }
        if (r("""^(?:un ?archive|restore|bring (?:it )?back)\b""").containsMatchIn(t)) {
            if (!n.archived) return Quado.Answer(emptyList(), reply = "${q(name)} isn't archived.")
            return upd(n, n.copy(archived = false), "back from the archive", "${q(name)} is back with your notes.")
        }
        if (r("""^archive\b|\b(?:put|move|send) (?:it|this) (?:in|into|to) (?:the )?archive\b""").containsMatchIn(t)) {
            if (n.archived) return Quado.Answer(emptyList(), reply = "${q(name)} is already archived.")
            return upd(n, n.copy(archived = true, pinned = false), "archived", "Archived. ${q(name)} is out of the way, in Archive.")
        }
        renameTo(t)?.let { title -> return upd(n, n.copy(title = title), "renamed", "Renamed. It's ${q(title)} now.") }
        colour(t)?.let { c -> return upd(n, n.copy(color = c.key), colourWord(c), if (c == TaskColor.NONE) "${q(name)} has no colour now." else "${q(name)} is ${colourWord(c)} now.") }

        // Folders.
        r("""^(?:move|put|file|add|send|place|keep)\s+(?:$IT\s+)?(?:in|into|to|under)\s+(?:the\s+|my\s+)?(.+?)(?:\s+folder)?$|^(?:folder|file it under)\s*:?\s+(.+)$""").find(t)?.let { m ->
            val raw = bare(m.groupValues.drop(1).first { it.isNotBlank() })
            val known = notes.map { it.folder }.filter { it.isNotBlank() }.distinct()
            val folder = known.firstOrNull { it.equals(raw, true) } ?: raw.replaceFirstChar { it.uppercase() }
            val saysFolder = r("""\bfolder\b""").containsMatchIn(t) || known.any { it.equals(raw, true) }
            if (r("""^(?:no|none|nowhere|out of (?:the |its )?folder)$""").matches(raw)) return upd(n, n.copy(folder = ""), "out of its folder", "${q(name)} isn't in a folder now.")
            if (saysFolder && !r("""\b(?:archive|trash|bin|top|calendar|matrix|tasks?)\b""").containsMatchIn(raw) && raw.length <= 40) {
                if (n.folder.equals(folder, true)) return Quado.Answer(emptyList(), reply = "${q(name)} is already in $folder.")
                val isNew = known.none { it.equals(raw, true) }
                return upd(n, n.copy(folder = folder), "in $folder", "Filed. ${q(name)} is in ${if (isNew) "a new folder, " else ""}$folder.")
            }
        }
        if (r("""^(?:take|remove|move) (?:it |this )?out of (?:the |its )?folder|^unfile\b""").containsMatchIn(t)) return upd(n, n.copy(folder = ""), "out of its folder", "${q(name)} isn't in a folder now.")

        // Ticking a checklist.
        if (list) {
            if (r("""^(?:un ?tick|un ?check|reset|clear the ticks)\b.*\b(?:all|everything|every item|them|the list)\b|^reset (?:it|the list)$|^start (?:it|the list) (?:over|again)$""").containsMatchIn(t)) {
                val body = lines.joinToString("\n") { it.replace(Regex("""^\[[xX]\] """), "[ ] ") }
                return upd(n, n.copy(body = body), "all unticked", "Every item on ${q(name)} is unticked again.")
            }
            if (r("""^(?:tick|check|cross|mark)\s+(?:off\s+)?(?:all|everything|every item|them all|the lot)\b""").containsMatchIn(t)) {
                val body = lines.joinToString("\n") { it.replace(Regex("""^\[ \] """), "[x] ") }
                return upd(n, n.copy(body = body), "all ticked", "Everything on ${q(name)} is ticked.")
            }
            if (r("""^(?:remove|clear|delete|drop|take off)\s+(?:the\s+|all (?:the )?)?(?:ticked|done|checked|finished|completed)(?:\s+(?:items|ones|lines|things))?\b""").containsMatchIn(t)) {
                val gone = checks.count { it.startsWith("[x]", true) }
                if (gone == 0) return Quado.Answer(emptyList(), reply = "Nothing on ${q(name)} is ticked yet.")
                return upd(n, n.copy(body = lines.filterNot { it.startsWith("[x]", true) }.joinToString("\n")), "ticked items cleared", "Cleared $gone ticked item${if (gone == 1) "" else "s"} from ${q(name)}.")
            }
            r("""^(?:un ?tick|un ?check|unmark)\s+(.+)$""").find(t)?.let { m ->
                val what = items(m.groupValues[1])
                val hit = lines.indices.filter { i -> lines[i].startsWith("[x]", true) && what.any { matches(lines[i], it) } }
                if (hit.isNotEmpty()) {
                    val body = lines.mapIndexed { i, l -> if (i in hit) "[ ] " + l.drop(4) else l }.joinToString("\n")
                    return upd(n, n.copy(body = body), "unticked", "Unticked ${hit.joinToString(" and ") { q(lines[it].drop(4)) }}.")
                }
            }
            r("""^(?:tick|check|cross|mark)\s+(?:off\s+)?(.+?)(?:\s+(?:off|as done|done|as bought|bought))?$|^(?:i (?:got|bought|did|have|finished)|got|bought|done with)\s+(.+)$""").find(t)?.let { m ->
                val what = items(m.groupValues.drop(1).first { it.isNotBlank() }).filterNot { POINTS.matches(it) }
                val hit = lines.indices.filter { i -> lines[i].startsWith("[ ]") && what.any { matches(lines[i], it) } }
                if (hit.isNotEmpty()) {
                    val body = lines.mapIndexed { i, l -> if (i in hit) "[x] " + l.drop(4) else l }.joinToString("\n")
                    val left = checks.count { it.startsWith("[ ]") } - hit.size
                    return upd(n, n.copy(body = body), "ticked", "Ticked ${hit.joinToString(" and ") { q(lines[it].drop(4)) }}. ${if (left == 0) "That's the lot." else "$left to go."}")
                }
            }
        }

        // Taking lines out: "remove cheese from it", or, with the note in focus, "take cheese off",
        // "delete the cheese line".
        (r("""^(?:remove|delete|take out|take off|cross out|drop|strike|get rid of|scratch)\s+(.+?)\s+(?:from|off|out of)\s+$IT$""").find(t)
            ?: r("""^(?:remove|delete|take out|take off|drop|strike|get rid of|scratch)\s+(?!it$|this$|that$|the (?:note|pin|colou?r|folder)$)(?:the\s+)?(.+?)(?:\s+(?:line|item|bit|entry))?$|^take\s+(?:the\s+)?(.+?)(?:\s+(?:line|item))?\s+(?:off|out)$""").find(t))?.let { m ->
            val what = items(m.groupValues.drop(1).first { it.isNotBlank() }).map { it.replace(r("""^(?:the|a)\s+"""), "").replace(r("""\s+(?:line|item|bit|entry)$"""), "") }
            val keep = lines.filterNot { l -> l.isNotBlank() && what.any { matches(l, it) } }
            if (keep.size == lines.size) return Quado.Answer(emptyList(), reply = "${q(name)} doesn't have ${names(what).replace(" and ", " or ")} in it.")
            return upd(n, n.copy(body = keep.joinToString("\n")), "${lines.size - keep.size} removed", "Took ${names(what)} out of ${q(name)}.")
        }
        // Putting lines in: "add eggs and milk to it", or just "add eggs" on a list.
        val adding = r("""^(?:add|append|put|write|jot|include|stick|pop|throw)\s+(?:down\s+)?(.+?)\s+(?:to|on|in|onto|into|at the end of|at the bottom of|under)\s+$IT$""").find(t)
            ?: if (list) r("""^(?:add|also|plus|and)\s+(.+)$""").find(t)?.takeIf { Slots.read(it.groupValues[1], today).let { s -> s.date == null && s.start == null } } else null
            // Any note in focus: "add a line: call the hotel", "add cheese and butter" (7.6.3).
            ?: r("""^(?:add|append|jot down|write down)\s+(?!(?:a |an )?(?:task|event|reminder|note|step|subtask|folder|tag)s?\b)(.+)$""").find(t)?.takeIf { Slots.read(it.groupValues[1], today).let { s -> s.date == null && s.start == null } }
        adding?.let { m ->
            val raw = m.groupValues[1].replace(r("""^(?:a |another |one more )?(?:line|item|bullet|point)s?\s*:?\s*"""), "").ifBlank { m.groupValues[1] }
            val new = if (list || r("""\b(?:list|items?)\b""").containsMatchIn(t) || raw.contains(',')) items(raw) else listOf(bare(raw))
            if (new.isEmpty()) return null
            val add = new.map { it.replaceFirstChar { c -> c.uppercase() } }.map { if (list) "[ ] $it" else it }
            val body = (n.body.trimEnd() + (if (n.body.isBlank()) "" else "\n") + add.joinToString("\n"))
            return upd(n, n.copy(body = body), "${new.size} added", "Added ${names(new)} to ${q(name)}.")
        }
        // "Replace Tuesday with Wednesday."
        r("""^(?:replace|swap|change)\s+(.+?)\s+(?:with|for|to|into)\s+(.+)$""").find(t)?.let { m ->
            val from = bare(m.groupValues[1]); val to = bare(m.groupValues[2])
            if (from.isNotBlank() && n.body.contains(from, true) && !r("""^(?:the |its )?(?:title|name|colou?r|folder)$""").matches(from)) {
                val count = Regex(Regex.escape(from), RegexOption.IGNORE_CASE).findAll(n.body).count()
                return upd(n, n.copy(body = n.body.replace(from, to, ignoreCase = true)), "$count changed", "Changed ${q(from)} to ${q(to)}${if (count > 1) ", $count times" else ""}.")
            }
        }
        if (r("""\bsort\b|\balphabeti[sz]e\b|\bin (?:alphabetical|abc|a to z) order\b|\bput (?:it|them|the list) in order\b""").containsMatchIn(t)) {
            val head = lines.takeWhile { it.startsWith("#") }
            val rest = lines.drop(head.size).filter { it.isNotBlank() }
            val sorted = rest.sortedWith(compareBy({ it.startsWith("[x]", true) }, { it.removePrefix("[ ] ").removePrefix("[x] ").removePrefix("[X] ").lowercase() }))
            return upd(n, n.copy(body = (head + sorted).joinToString("\n")), "sorted", "Sorted ${q(name)} from A to Z${if (list) ", with ticked items at the bottom" else ""}.")
        }
        if (r("""^(?:clear|empty|wipe|blank)\s+$IT$|^(?:delete|remove|clear) everything (?:in|on) $IT$""").matches(t)) {
            return upd(n, n.copy(body = ""), "emptied", "${q(name)} is empty now. Undo brings its words back.")
        }
        if (r("""^(?:duplicate|copy|clone)(?:\s+$IT)?$|\bmake a copy\b""").containsMatchIn(t)) {
            val copy = Note(title = "Copy of $name", body = n.body, color = n.color, folder = n.folder)
            return Quado.Answer(listOf(Quado.Proposal(Suggestion.NewNote(copy, "Notes"), "A copy")), reply = "Made a copy, ${q(copy.title)}.")
        }
        if (LOCK.containsMatchIn(t) && points) return Quado.Answer(emptyList(), reply = "Only you can lock a note, so the passcode or fingerprint stays yours: open ${q(name)}, then ⋮ → Lock this note. Locked notes come with Plus.")
        if (SHARE.containsMatchIn(t) && points) return Quado.Answer(emptyList(), reply = "Open ${q(name)} and use its ⋮ menu: Share, Print, or Save as PDF.")
        if (r("""\btemplate\b""").containsMatchIn(t) && points) return Quado.Answer(emptyList(), reply = "Open ${q(name)}, then ⋮ → Save as template.")
        // Something about it that isn't one of these.
        if (points && r("""^(?:make|turn|change|set|give|do|fix|edit|update|put|add|remove|move)\b""").containsMatchIn(t)) {
            return Quado.Answer(emptyList(), reply = "I can't do that to ${q(name)} yet. With a note I can pin, rename, colour, file or archive it, add or remove lines, tick items, sort it, make tasks or events from it, sum it up, or answer questions about it.")
        }
        return null
    }

    // ---- tasks ----

    private suspend fun task(original: String, t: String, asking: Boolean, k: Task, brain: Brain?, today: LocalDate): Quado.Answer? {
        val name = k.text
        val points = POINTS.containsMatchIn(t)
        val sg = nextWeekOf(t, Dates.parseIso(k.dueDate), today, weekdayNear(t, Dates.parseIso(k.dueDate), today, Refine.read(t, today)).let { s -> if (s.date == null) looseDay(t, today)?.let { s.copy(date = it) } ?: s else s }
            // "The day before" and the like, which the slot reader knows and the older reading doesn't.
            .let { s -> if (s.reminderMin == null) Slots.read(t, today).reminderMin?.let { m -> s.copy(reminderMin = if (m == Slots.NO_REMINDER) Reminder.NONE else m) } ?: s else s })

        // "Break it down" (7.2.0): steps from the model, or from what kind of task it is.
        if (Breakdown.asks(t) || Breakdown.asks(original)) {
            if (k.done) return Quado.Answer(emptyList(), reply = "${q(name)} is already done.")
            val steps = Breakdown.steps(k, brain).filter { s -> k.subtasks.none { it.text.equals(s, true) } }
            if (steps.isEmpty()) return Quado.Answer(emptyList(), reply = "${q(name)} already has those steps.")
            return upd(k, k.copy(subtasks = k.subtasks + steps.map { Subtask(text = it) }), "${steps.size} steps added",
                "Here's ${q(name)} in ${steps.size} steps. Tick them off one at a time.\n" + steps.joinToString("\n") { "- $it" })
        }
        // The hard deadline (7.2.0), apart from the day it's planned for.
        if (r("""\bdeadline\b""").containsMatchIn(t)) {
            if (asking || r("""^(?:what(?:'s| is)|when(?:'s| is))\b""").containsMatchIn(t))
                return Quado.Answer(emptyList(), reply = if (k.deadline.isBlank()) "${q(name)} has no deadline. Say “the deadline is Friday” to give it one." else "${q(name)} has to be done by ${whenWords(k.deadline, "", today)}.")
            if (r("""\b(?:no|remove the|clear the|drop the|delete the)\s+deadline\b""").containsMatchIn(t))
                return upd(k, k.copy(deadline = ""), "no deadline", "${q(name)} has no deadline now.")
            val d = sg.date ?: looseDay(t, today)
            if (d != null) return upd(k, k.copy(deadline = d.toString()), "due by ${Dates.prettyIso(d.toString())}", "${q(name)} has to be done by ${whenWords(d.toString(), "", today)}.")
        }

        if (asking) {
            if (r("""\b(?:when|what day|what time)\b""").containsMatchIn(t) && (points || r("""\bdue\b""").containsMatchIn(t)))
                return Quado.Answer(emptyList(), reply = if (k.dueDate.isBlank()) "${q(name)} has no date yet. Say “Friday” and I'll give it one." else "${q(name)} is due ${whenWords(k.dueDate, k.dueTime, today)}.")
            if (r("""\b(?:which|what) (?:box|quadrant)\b|\bwhere is (?:it|this)\b""").containsMatchIn(t))
                return Quado.Answer(emptyList(), reply = "${q(name)} is ${com.quadrant.core.data.inBoxPhrase(k.quadrant)}.")
            if (r("""\b(?:is it|is this|it's|have i)\s+(?:done|finished|complete|completed|ticked)\b|\b(?:did|have) i (?:finish|finished|do|done|complete|completed|tick|ticked)(?: off)? (?:it|this|that)\b""").containsMatchIn(t))
                return Quado.Answer(emptyList(), reply = if (k.done) "Yes, ${q(name)} is done." else "Not yet. Say “done” when it is.")
            if (r("""\bsteps?\b|\bsubtasks?\b""").containsMatchIn(t))
                return Quado.Answer(emptyList(), reply = if (k.subtasks.isEmpty()) "${q(name)} has no steps. Say “add steps pack, book, pay” to give it some." else
                    "${k.subtasks.count { it.done }} of ${k.subtasks.size} steps done:\n" + k.subtasks.joinToString("\n") { "- ${if (it.done) "✓ " else ""}${it.text}" })
            if (r("""\bremind|\breminder\b""").containsMatchIn(t))
                return Quado.Answer(emptyList(), reply = if (k.reminderMin == Reminder.NONE) "${q(name)} has no reminder." else "I'll remind you ${Reminder.label(k.reminderMin).lowercase()}.")
            if (r("""\bwhere\b""").containsMatchIn(t))
                return Quado.Answer(emptyList(), reply = if (k.location.isBlank()) "${q(name)} has no place set." else "${q(name)} is at ${k.location}.")
            if (points) {
                think(brain, "task", "Task: ${k.text}\nBox: ${com.quadrant.core.data.boxName(k.quadrant)}\nDue: ${k.dueDate} ${k.dueTime}\nDone: ${k.done}\nSteps: ${k.subtasks.joinToString { it.text }}\nNotes: ${k.description}\nPlace: ${k.location}", original)
                    ?.let { return Quado.Answer(emptyList(), reply = it) }
                return Quado.Answer(emptyList(), reply = "${q(name)}: ${describe(k, today)}.")
            }
            return null
        }

        if (DELETE.matches(t)) return one(Quado.Proposal(Suggestion.DeleteTask(k, "Matrix"), "Moves to the trash"))
        if (OPENS.matches(t)) return Quado.Answer(emptyList(), reply = "${q(name)} is ${com.quadrant.core.data.inBoxPhrase(k.quadrant)}. Tap it there to open it.")
        if (r("""\b(?:not done|undone|un ?done|reopen|re open|un ?tick|un ?check|not finished|mark (?:it |this )?(?:as )?(?:not done|incomplete|undone|open))\b""").containsMatchIn(t)) {
            if (!k.done) return Quado.Answer(emptyList(), reply = "${q(name)} isn't done yet.")
            return upd(k, k.copy(done = false, completedAt = 0L), "not done", "${q(name)} is back in ${com.quadrant.core.data.boxName(k.quadrant)}, not done.")
        }
        if (r("""^(?:mark\s+)?(?:$IT\s+)?(?:as\s+)?(?:done|finished|complete|completed)$|^(?:tick|check|cross)\s+(?:$IT\s+)?off$|^(?:i\s+)?(?:did|finished|completed|done)(?:\s+$IT)?$|^(?:complete|finish)(?:\s+$IT)?$|^(?:it's|it is|that's) (?:done|finished)$""").matches(t)) {
            if (k.done) return Quado.Answer(emptyList(), reply = "${q(name)} is already done.")
            return one(Quado.Proposal(Suggestion.CompleteTask(k, "Done"), "Done"))
        }
        renameTo(t)?.let { title -> return upd(k, k.copy(text = title), "renamed", "Renamed. It's ${q(title)} now.") }
        // Its box.
        val box = Refine.quadrantMention(t) ?: r("""\b(?:urgent and important|important and urgent)\b""").find(t)?.let { Quadrant.DO }
        if (box != null && !r("""\bschedule (?:it|this) (?:for|on|at)\b""").containsMatchIn(t)) {
            if (k.quadrant == box.id) return Quado.Answer(emptyList(), reply = "${q(name)} is already in ${box.title}.")
            return one(Quado.Proposal(Suggestion.MoveTask(k, box, "Matrix"), box.title))
        }
        if (Context.mentionsCalendar(t)) {
            if (k.linkedEventId.isNotBlank()) return Quado.Answer(emptyList(), reply = "${q(name)} is already on the calendar.")
            if (k.dueDate.isBlank() && sg.date == null) return Quado.Answer(emptyList(), reply = "What day should ${q(name)} be on the calendar?", options = listOf("Today", "Tomorrow", "This weekend"))
            val task = if (sg.date != null) k.copy(dueDate = sg.date.toString(), dueTime = sg.start?.toString()?.take(5) ?: k.dueTime) else k
            return one(Quado.Proposal(Suggestion.LinkTaskToCalendar(task, "On the calendar too"), "${Dates.prettyIso(task.dueDate)} · ${task.effectiveTime}"))
        }
        // A step taken off: "remove the step print", "drop the print step" (7.6.3).
        r("""^(?:remove|delete|drop|take off|take out|scrap|get rid of|cut)\s+(?:the\s+)?(?:step|subtask)\s*:?\s+(.+)$|^(?:remove|delete|drop|take off|take out|scrap|get rid of|cut)\s+(?:the\s+)?(.+?)\s+(?:step|subtask)$|^take\s+(?:the\s+)?(?:step\s+)?(.+?)\s+(?:step\s+)?off$""").find(t)?.let { m ->
            val what = items(m.groupValues.drop(1).first { it.isNotBlank() }).filterNot { POINTS.matches(it) }
            val gone = k.subtasks.filter { s -> what.any { matches(s.text, it) } }
            if (gone.isNotEmpty()) return upd(k, k.copy(subtasks = k.subtasks - gone.toSet()), "${gone.size} step${if (gone.size == 1) "" else "s"} removed", "Took ${names(gone.map { it.text })} off ${q(name)}.")
            if (k.subtasks.isNotEmpty() && r("""\b(?:step|subtask)\b""").containsMatchIn(t)) return Quado.Answer(emptyList(), reply = "${q(name)} has no step called ${names(what)}. Its steps are ${names(k.subtasks.map { it.text })}.")
        }
        // Steps.
        r("""^(?:add|with|give it|include)\s+(?:a\s+|the\s+|some\s+)?(?:steps?|subtasks?|sub tasks?)\s*:?\s*(.+)$|^add\s+(.+?)\s+as\s+(?:a\s+)?(?:steps?|subtasks?)$""").find(t)?.let { m ->
            val new = items(m.groupValues.drop(1).first { it.isNotBlank() })
            if (new.isEmpty()) return null
            return upd(k, k.copy(subtasks = k.subtasks + new.map { Subtask(text = it.replaceFirstChar { c -> c.uppercase() }) }), "${new.size} step${if (new.size == 1) "" else "s"} added",
                "Added ${new.size} step${if (new.size == 1) "" else "s"} to ${q(name)}: ${new.joinToString(", ")}.")
        }
        r("""^(?:tick|check|finish|cross)\s+(?:off\s+)?(?:the\s+)?(?:step|subtask)?\s*(.+?)(?:\s+off)?$|^(?:done with|finished)\s+(?:the\s+)?(?:step|subtask)?\s*(.+)$""").find(t)?.let { m ->
            val what = items(m.groupValues.drop(1).first { it.isNotBlank() }).filterNot { POINTS.matches(it) }
            val hit = k.subtasks.filter { s -> !s.done && what.any { matches(s.text, it) } }
            if (hit.isNotEmpty()) {
                val ids = hit.map { it.id }.toSet()
                val after = k.copy(subtasks = k.subtasks.map { if (it.id in ids) it.copy(done = true) else it })
                return upd(k, after, "${after.subtasks.count { it.done }}/${after.subtasks.size} steps", "Ticked ${hit.joinToString(" and ") { q(it.text) }}. ${after.subtasks.count { !it.done }.let { if (it == 0) "Every step is done." else "$it to go." }}")
            }
        }
        colour(t)?.let { c -> return upd(k, k.copy(color = c.key), colourWord(c), if (c == TaskColor.NONE) "${q(name)} has no colour now." else "${q(name)} is ${colourWord(c)} now.") }
        // A note on it.
        r("""^(?:add\s+(?:a\s+)?(?:note|description|details?|comment)|note)\s*(?:that|saying|:)?\s+(.+)$""").find(t)?.let { m ->
            val add = bare(m.groupValues[1])
            return upd(k, k.copy(description = (k.description.trimEnd() + (if (k.description.isBlank()) "" else "\n") + add)), "note added", "Added that to ${q(name)}'s notes.")
        }
        // Reminders.
        if (r("""\b(?:no|remove the|clear the|cancel the|turn off the|stop the|delete the) reminders?\b|\bdon'?t remind me\b|\bstop reminding\b""").containsMatchIn(t))
            return upd(k, k.copy(reminderMin = Reminder.NONE), "no reminder", "No reminder for ${q(name)} now.")
        // "Remind me at 5": the task is due then, and the reminder comes at that time.
        r("""^remind me (?:at|around|by)\s+(\d{1,2}:\d{2})$""").matchEntire(t)?.let { m ->
            val date = k.dueDate.ifBlank { today.toString() }
            val after = k.copy(dueDate = date, dueTime = m.groupValues[1], reminderMin = 0)
            return upd(k, after, "remind ${whenWords(date, m.groupValues[1], today)}", "I'll remind you ${whenWords(date, m.groupValues[1], today)}.")
        }
        // A task doesn't repeat; an event does. Say so rather than making something new of it.
        if (r("""\b(?:every|repeat|repeats|recurring|weekly|daily|monthly|fortnightly|each week)\b""").containsMatchIn(t) && sg.date == null && sg.start == null)
            return Quado.Answer(emptyList(), reply = "A task can't repeat, but an event can. Say “${k.text} every ${if (r("""\bother\b|fortnight""").containsMatchIn(t)) "other " else ""}${Dates.parseIso(k.dueDate)?.dayOfWeek?.fullName() ?: "Monday"}” and I'll put it on the calendar that way.")
        // "Remind me in 2 hours to check the oven" names its own thing: a new reminder, not a change to this one (7.20).
        if (sg.reminderMin != null && r("""\bremind|\breminder|\balert|\bnotify|\bping\b|\bnudge""").containsMatchIn(t) && ownTitle(t, today, name)) return null
        if (sg.reminderMin != null && r("""\bremind|\breminder|\balert|\bnotify|\bping\b|\bnudge""").containsMatchIn(t)) {
            val min = sg.reminderMin
            // "Remind me to buy milk in 10 minutes" / "at 5": the time said is when it's due (7.18.3 play test:
            // the time was dropped, so the reminder had no date and never came).
            // The older reading misses "in 10 minutes"; the slot reader has it.
            val sl = if (sg.date == null && sg.start == null) Slots.read(t, today) else null
            val saidDate = sg.date ?: sl?.date
            val saidStart = sg.start ?: sl?.start
            if (min != Reminder.NONE && (saidDate != null || saidStart != null)) {
                val date = (saidDate ?: today).toString()
                val time = saidStart?.toString()?.take(5) ?: k.dueTime
                val after = k.copy(dueDate = date, dueTime = time, reminderMin = min)
                val words = if (time.isBlank()) Dates.prettyIso(date) else whenWords(date, time, today)
                return upd(k, after, "remind ${Reminder.label(min).lowercase()} · $words", "I'll remind you about ${q(name)} ${if (min == 0) "" else Reminder.label(min).lowercase() + ", "}$words.".replace("  ", " "))
            }
            val due = if (k.dueDate.isBlank()) " It has no date yet, so tell me when it's due and the reminder will follow." else ""
            return upd(k, k.copy(reminderMin = min), if (min == Reminder.NONE) "no reminder" else "remind ${Reminder.label(min).lowercase()}",
                (if (min == Reminder.NONE) "No reminder for ${q(name)} now." else "I'll remind you ${Reminder.label(min).lowercase()}.") + due)
        }
        // How long it takes ("2 hours" on its own, answering "how long should it take?", too).
        val length = sg.durationMin ?: spokenLength(t)
        if (length != null && (r("""\b(?:takes?|long|lasts?|length|make it|for|needs?)\b""").containsMatchIn(t) || ONLY_LENGTH.matches(t)) && sg.date == null && sg.start == null)
            return upd(k, k.copy(durationMin = length), "${lengthWords(length)} long", "${q(name)} takes ${lengthWords(length)} now.")
        // Its place.
        place(t)?.let { p -> return upd(k, k.copy(location = p), "at $p", if (p.isBlank()) "${q(name)} has no place now." else "${q(name)} happens at $p now.") }
        // Its day and time.
        if (r("""\b(?:no|remove the|clear the|take off the|drop the|without a) (?:date|due date|deadline|day)\b|\bundate\b|\bsomeday\b""").containsMatchIn(t))
            return upd(k, k.copy(dueDate = "", dueTime = ""), "no date", "${q(name)} has no date now.")
        shiftMinutes(t)?.let { mins ->
            val base = Dates.parseIso(k.dueDate)?.atTime(LocalTime.parse(k.effectiveTime)) ?: today.atTime(9, 0)
            val at = base.plusMinutes(mins)
            val keepsTime = k.dueTime.isNotBlank() || kotlin.math.abs(mins) < 1440
            val after = k.copy(dueDate = at.toLocalDate().toString(), dueTime = if (keepsTime) at.toLocalTime().toString().take(5) else "")
            return upd(k, after, "due ${whenWords(after.dueDate, after.dueTime, today)}", "Moved. ${q(name)} is due ${whenWords(after.dueDate, after.dueTime, today)}.")
        }
        if ((sg.date != null || sg.start != null) && (MOVES.containsMatchIn(t) || onlyWhen(t, today))) {
            val date = sg.date ?: Dates.parseIso(k.dueDate) ?: today
            val after = k.copy(dueDate = date.toString(), dueTime = sg.start?.toString()?.take(5) ?: k.dueTime)
            return Quado.Answer(listOf(Quado.Proposal(Suggestion.RescheduleTask(k, date, sg.start, "Moved"), "due ${whenWords(after.dueDate, after.dueTime, today)}")),
                reply = "Moved. ${q(name)} is due ${whenWords(after.dueDate, after.dueTime, today)}.")
        }
        if (LOCK.containsMatchIn(t) && points) return Quado.Answer(emptyList(), reply = "Tasks can't be locked; notes can. Lock the app itself in Settings if you'd like everything behind your fingerprint.")
        if (points && r("""^(?:make|turn|change|set|give|do|fix|edit|update|put|add|remove|move)\b""").containsMatchIn(t)) {
            return Quado.Answer(emptyList(), reply = "I can't do that to ${q(name)} yet. With a task I can tick it off, move it to another box or day, rename or colour it, set a reminder, a length or a place, add steps or a note, or put it on the calendar.")
        }
        return null
    }

    /** Words left in a name that still name nothing new: the request, "it", this thing's own name, a length. */
    private val NOT_OWN = setOf("remind", "reminder", "alert", "notify", "ping", "nudge", "me", "us", "set", "add", "a", "an", "the", "my", "about", "of", "for", "to", "it", "this", "that", "them", "again",
        "move", "change", "make", "put", "push", "minutes", "minute", "mins", "min", "hours", "hour", "hrs", "before", "early", "ahead")
    private fun ownTitle(t: String, today: LocalDate, name: String) = Regex("""[\p{L}']+""").findAll(Slots.read(t, today).title.lowercase())
        .any { it.value !in NOT_OWN && it.value !in name.lowercase().split(Regex("""\W+""")) }

    /** "takes 30 minutes", "an hour and a half", "2 hours long". */
    private fun spokenLength(t: String): Int? {
        val m = r("""\b(\d+(?:\.\d+)?|a|an|one|two|three|four|half an?)\s*(minutes?|mins?|hours?|hrs?|h)\b(\s+and a half)?""").find(t) ?: return null
        val n = when (val w = m.groupValues[1].lowercase()) { "a", "an", "one" -> 1.0; "two" -> 2.0; "three" -> 3.0; "four" -> 4.0; else -> if (w.startsWith("half")) 0.5 else w.toDoubleOrNull() ?: return null }
        val hours = m.groupValues[2].lowercase().startsWith("h")
        val mins = (n + if (m.groupValues[3].isNotBlank()) 0.5 else 0.0) * if (hours) 60 else 1
        return mins.toInt().takeIf { it in 5..(24 * 60) }
    }

    /** "It's at the library", "set the place to 12 High St", "no place". Blank means take it off. */
    private fun place(t: String): String? {
        if (r("""\b(?:no|remove the|clear the) (?:place|location|address)\b""").containsMatchIn(t)) return ""
        val m = r("""^(?:it'?s\s+at|it is at|it'?s\s+in|at|place|location|address|where)\s*:?\s+(.+)$|^(?:change|set|make|update)\s+(?:the |its )?(?:place|location|address)\s+(?:to\s+)?(.+)$""").find(t) ?: return null
        val p = bare(m.groupValues.drop(1).first { it.isNotBlank() })
        // "At 3pm" is a time, not a place.
        if (p.isBlank()) return null
        // "12 High St" is an address; "3pm", "3:30" and "half past 4" are times.
        val street = r("""^\d{1,5}[a-z]?\s+(?!(?:am|pm|o'?clock|minutes?|mins?|hours?)\b)\p{L}{2,}""").containsMatchIn(p)
        if (!street && (Slots.read("at $p", LocalDate.now()).start != null || r("""^\d""").containsMatchIn(p))) return null
        // "the library" stays as said; "library" or "12 high st" gets a capital.
        return (if (r("""^(?:the|a|an|my|our|their|his|her)\s""").containsMatchIn(p)) p else p.replaceFirstChar { it.uppercase() }).take(80)
    }

    // ---- events ----

    private suspend fun event(original: String, t: String, asking: Boolean, e: Event, brain: Brain?, today: LocalDate): Quado.Answer? {
        val name = e.title
        // Said to be over ("I finished the dentist"): an event has nothing to tick, so say that and change nothing.
        if (r("""^(?:done|finished|it'?s done|it'?s over|over)$""").matches(t))
            return Quado.Answer(emptyList(), reply = "Good. ${q(name)} is an event, so there's nothing to tick off. It stays on your calendar as it was.")
        val points = POINTS.containsMatchIn(t)
        val sg = nextWeekOf(t, Dates.parseIso(e.date), today, weekdayNear(t, Dates.parseIso(e.date), today, Refine.read(t, today)).let { s -> if (s.date == null) looseDay(t, today)?.let { s.copy(date = it) } ?: s else s }
            // "The day before" and the like, which the slot reader knows and the older reading doesn't.
            .let { s -> if (s.reminderMin == null) Slots.read(t, today).reminderMin?.let { m -> s.copy(reminderMin = if (m == Slots.NO_REMINDER) Reminder.NONE else m) } ?: s else s })

        if (asking) {
            if (r("""\b(?:when|what day|what time)\b.*\b(?:end|finish|over|done)\b|\bhow long\b""").containsMatchIn(t))
                return Quado.Answer(emptyList(), reply = if (e.allDay) "${q(name)} is all day." else "${q(name)} runs ${Dates.timeShort(e.time)} to ${Dates.timeShort(e.endTime)}, ${lengthWords(e.durationMin)}.")
            if (r("""\b(?:when|what day|what time)\b""").containsMatchIn(t)) {
                val next = Dates.nextOccurrence(e, today)
                return Quado.Answer(emptyList(), reply = "${q(name)}: ${describe(e)}" + (if (next != null && next.date != e.date) ". Next on ${Dates.prettyIsoLong(next.date)}." else "."))
            }
            if (r("""\bwhere\b""").containsMatchIn(t))
                return Quado.Answer(emptyList(), reply = if (e.location.isBlank()) "${q(name)} has no place set." else "${q(name)} is at ${e.location}.")
            if (r("""\brepeat|\brecur|\bevery\b""").containsMatchIn(t))
                return Quado.Answer(emptyList(), reply = if (Repeat.fromKey(e.repeat) == Repeat.NONE) "${q(name)} happens once." else "${q(name)} repeats ${Dates.repeatSummary(e).lowercase()}.")
            if (r("""\bremind|\breminder\b""").containsMatchIn(t))
                return Quado.Answer(emptyList(), reply = if (e.reminderMin == Reminder.NONE) "${q(name)} has no reminder." else "I'll remind you ${Reminder.label(e.reminderMin).lowercase()}.")
            if (points) {
                // Stage D (29 Nov): "and the gym?" got "The event doesn't say."; its own when line says more.
                think(brain, "event", "Event: ${e.title}\nWhen: ${describe(e)}\nNotes: ${e.notes}", original)
                    ?.takeUnless { it.contains("doesn't say", true) }?.let { return Quado.Answer(emptyList(), reply = it) }
                return Quado.Answer(emptyList(), reply = "${q(name)}: ${describe(e)}.")
            }
            return null
        }

        if (DELETE.matches(t)) return one(Quado.Proposal(Suggestion.DeleteEvent(e, "Calendar"), "Moves to the trash"))
        if (OPENS.matches(t)) return Quado.Answer(emptyList(), reply = "${q(name)} is on the calendar on ${Dates.prettyIsoLong(e.date)}. Tap it there to open it.")
        renameTo(t)?.let { title -> return upd(e, e.copy(title = title), "renamed", "Renamed. It's ${q(title)} now.") }
        if (r("""\b(?:matrix|quadrant|as a task|to my tasks|do first|delegate|eliminate)\b""").containsMatchIn(t) && r("""\b(?:add|put|link|make|turn|move|in|into|to)\b""").containsMatchIn(t)) {
            if (e.linkedTaskId.isNotBlank()) return Quado.Answer(emptyList(), reply = "${q(name)} is already in the matrix.")
            val box = Refine.quadrantMention(t) ?: Quadrant.SCHEDULE
            return one(Quado.Proposal(Suggestion.LinkEventToMatrix(e, box, "In ${box.title}"), box.title))
        }
        colour(t)?.let { c -> return upd(e, e.copy(color = c.key), colourWord(c), if (c == TaskColor.NONE) "${q(name)} has no colour now." else "${q(name)} is ${colourWord(c)} now.") }
        r("""^(?:add\s+(?:a\s+)?(?:note|description|details?|comment)|note)\s*(?:that|saying|:)?\s+(.+)$""").find(t)?.let { m ->
            val add = bare(m.groupValues[1])
            return upd(e, e.copy(notes = (e.notes.trimEnd() + (if (e.notes.isBlank()) "" else "\n") + add)), "note added", "Added that to ${q(name)}'s notes.")
        }
        if (r("""\b(?:no|remove the|clear the|cancel the|turn off the|stop the|delete the) reminders?\b|\bdon'?t remind me\b|\bstop reminding\b""").containsMatchIn(t))
            return upd(e, e.copy(reminderMin = Reminder.NONE), "no reminder", "No reminder for ${q(name)} now.")
        r("""^remind me (?:at|around)\s+(\d{1,2}):(\d{2})$""").matchEntire(t)?.takeIf { !e.allDay }?.let { m ->
            val at = m.groupValues[1].toInt() * 60 + m.groupValues[2].toInt()
            val starts = (e.time.take(2).toIntOrNull() ?: 0) * 60 + (e.time.substring(3, 5).toIntOrNull() ?: 0)
            val before = starts - at
            if (before >= 0) return upd(e, e.copy(reminderMin = before), "remind ${Reminder.label(before).lowercase()}", "I'll remind you at ${Dates.time12(m.groupValues[1] + ":" + m.groupValues[2])}, ${Reminder.label(before).lowercase()}.")
        }
        // "Remind me in 2 hours to check the oven" names its own thing: a new reminder, not a change to this one (7.20).
        if (sg.reminderMin != null && r("""\bremind|\breminder|\balert|\bnotify|\bping\b|\bnudge""").containsMatchIn(t) && ownTitle(t, today, name)) return null
        if (sg.reminderMin != null && r("""\bremind|\breminder|\balert|\bnotify|\bping\b|\bnudge""").containsMatchIn(t)) {
            val min = sg.reminderMin
            return upd(e, e.copy(reminderMin = min), if (min == Reminder.NONE) "no reminder" else "remind ${Reminder.label(min).lowercase()}",
                if (min == Reminder.NONE) "No reminder for ${q(name)} now." else "I'll remind you ${Reminder.label(min).lowercase()}.")
        }
        // Repeats.
        repeatOf(t)?.let { (rep, every) ->
            if (rep == Repeat.NONE) {
                if (Repeat.fromKey(e.repeat) == Repeat.NONE) return Quado.Answer(emptyList(), reply = "${q(name)} already happens just once.")
                return upd(e, e.copy(repeat = Repeat.NONE.key, repeatEvery = 1, repeatDays = "", repeatUntil = "", repeatCount = 0), "once", "${q(name)} happens just once now.")
            }
            val after = e.copy(repeat = rep.key, repeatEvery = every, repeatDays = if (rep == Repeat.WEEKLY) sg.days.joinToString(",") { it.value.toString() }.takeIf { sg.days.size > 1 } ?: "" else "")
            return upd(e, after, Dates.repeatSummary(after).lowercase(), "${q(name)} repeats ${Dates.repeatSummary(after).lowercase()} now.")
        }
        if (sg.allDay || r("""\ball day\b""").containsMatchIn(t)) {
            val day = sg.date?.toString() ?: e.date
            if (e.allDay && day == e.date) return Quado.Answer(emptyList(), reply = "${q(name)} is already all day.")
            return upd(e, e.copy(allDay = true, date = day), "all day", "${q(name)} is all day ${whenWords(day, "", today)} now.")
        }
        // Length: "make it two hours", "an hour longer", "until 5".
        r("""\b(a|an|one|half an?|\d+|two|three)\s+(minutes?|mins?|hours?|hrs?)\s+(longer|shorter|more|less)\b""").find(t)?.let { m ->
            val n = when (val w = m.groupValues[1].lowercase()) { "a", "an", "one" -> 1.0; "two" -> 2.0; "three" -> 3.0; else -> if (w.startsWith("half")) 0.5 else w.toDouble() }
            val mins = (n * if (m.groupValues[2].lowercase().startsWith("h")) 60 else 1).toInt() * if (m.groupValues[3].lowercase() in setOf("shorter", "less")) -1 else 1
            val len = (e.durationMin + mins).coerceAtLeast(5)
            return upd(e, e.copy(durationMin = len, allDay = false), "${lengthWords(len)} long", "${q(name)} runs ${Dates.timeShort(e.time)} to ${Dates.timeShort(Dates.addMinutes(e.time, len))} now.")
        }
        r("""\b(?:until|till|ends? at|finish(?:es)? at|to)\s+(\d{1,2}(?::\d{2})?\s*(?:am|pm)?)$""").find(t)?.takeIf { sg.date == null && !r("""^(?:move|push|pull|bump|shift|reschedule|change it|switch it|set it|bring it|put it|make it at)""").containsMatchIn(t) }?.let { m ->
            Slots.read("at ${m.groupValues[1]}", today).start?.let { end ->
                val start = LocalTime.parse(e.time.ifBlank { "09:00" })
                var len = minutesBetween(start, end).toInt()
                if (len <= 0 && !m.groupValues[1].contains(Regex("am|pm", RegexOption.IGNORE_CASE))) len += 12 * 60
                if (len > 0) return upd(e, e.copy(durationMin = len, allDay = false), "${lengthWords(len)} long", "${q(name)} runs ${Dates.timeShort(e.time)} to ${Dates.timeShort(end.toString().take(5))} now.")
            }
        }
        val length = sg.durationMin ?: spokenLength(t)
        if (length != null && sg.start == null && sg.date == null && (r("""\b(?:long|lasts?|length|make it|for|takes?)\b""").containsMatchIn(t) || ONLY_LENGTH.matches(t)))
            return upd(e, e.copy(durationMin = length, allDay = false), "${lengthWords(length)} long", "${q(name)} runs ${Dates.timeShort(e.time)} to ${Dates.timeShort(Dates.addMinutes(e.time, length))} now.")
        place(t)?.let { p -> return upd(e, e.copy(location = p), "at $p", if (p.isBlank()) "${q(name)} has no place now." else "${q(name)} is at $p now.") }
        // Its day and time.
        shiftMinutes(t)?.let { mins ->
            val at = (Dates.parseIso(e.date) ?: today).atTime(LocalTime.parse(e.time.ifBlank { "09:00" })).plusMinutes(mins)
            val after = e.copy(date = at.toLocalDate().toString(), time = at.toLocalTime().toString().take(5))
            return upd(e, after, whenWords(after.date, if (e.allDay) "" else after.time, today), "Moved. ${q(name)} is ${whenWords(after.date, if (e.allDay) "" else after.time, today)}.")
        }
        if ((sg.date != null || sg.start != null) && (MOVES.containsMatchIn(t) || onlyWhen(t, today))) {
            val date = sg.date ?: Dates.parseIso(e.date) ?: today
            val after = e.copy(
                date = date.toString(), time = sg.start?.toString()?.take(5) ?: e.time,
                durationMin = sg.durationMin ?: if (sg.start != null && sg.end != null) minutesBetween(sg.start, sg.end).toInt().takeIf { it > 0 } ?: e.durationMin else e.durationMin,
                allDay = if (sg.start != null) false else e.allDay,
            )
            return upd(e, after, whenWords(after.date, if (after.allDay) "" else after.time, today), "Moved. ${q(name)} is ${whenWords(after.date, if (after.allDay) "" else after.time, today)}" +
                (if (!after.allDay && after.durationMin != e.durationMin) ", until ${Dates.timeShort(after.endTime)}." else "."))
        }
        if (LOCK.containsMatchIn(t) && points) return Quado.Answer(emptyList(), reply = "Events can't be locked; notes can. Lock the app itself in Settings if you'd like everything behind your fingerprint.")
        if (points && r("""^(?:make|turn|change|set|give|do|fix|edit|update|put|add|remove|move)\b""").containsMatchIn(t)) {
            return Quado.Answer(emptyList(), reply = "I can't do that to ${q(name)} yet. With an event I can move it, change its length or end time, rename or colour it, set a reminder, a place or a repeat, make it all day, add a note, or put it in the matrix.")
        }
        return null
    }

    /** "every week", "daily", "every other Monday", "stop repeating". */
    private fun repeatOf(t: String): Pair<Repeat, Int>? {
        if (r("""\b(?:stop|don'?t|no longer|never)(?: it| this| that| them)? repeat|\bno repeat|\bjust (?:this )?once\b|\bone ?off\b|\bonly once\b|\bnot repeating\b""").containsMatchIn(t)) return Repeat.NONE to 1
        if (!r("""\brepeat|\brecur|\bevery\b|\bdaily\b|\bweekly\b|\bmonthly\b|\byearly\b|\bannually\b|\bfortnightly\b""").containsMatchIn(t)) return null
        val other = r("""\bevery other\b|\bfortnightly\b|\bevery (?:two|2) weeks\b""").containsMatchIn(t)
        return when {
            r("""\bweekdays?\b|\bevery weekday\b|\bmonday to friday\b""").containsMatchIn(t) -> Repeat.WEEKDAYS to 1
            r("""\bdaily\b|\bevery ?day\b""").containsMatchIn(t) -> Repeat.DAILY to 1
            r("""\bmonthly\b|\bevery month\b""").containsMatchIn(t) -> Repeat.MONTHLY to 1
            r("""\byearly\b|\bannually\b|\bevery year\b""").containsMatchIn(t) -> Repeat.YEARLY to 1
            r("""\bweekly\b|\bevery (?:other )?(?:week|mon|tue|wed|thu|fri|sat|sun)|\bfortnightly\b|\bevery (?:two|2) weeks\b""").containsMatchIn(t) -> Repeat.WEEKLY to (if (other) 2 else 1)
            else -> null
        }
    }
}
