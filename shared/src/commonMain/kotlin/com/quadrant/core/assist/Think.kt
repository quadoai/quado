package com.quadrant.core.assist

import com.quadrant.core.Log
import com.quadrant.core.data.Event
import com.quadrant.core.data.Note
import com.quadrant.core.data.Task
import kotlinx.coroutines.withTimeout
import com.quadrant.core.json.JSONObject
import com.quadrant.core.time.*

/**
 * Quado thinks it over (7.7.6, the user: "Allow Quado using the built in model to think about what
 * the user is asking and what they want. Use the model more often"). The words are still read first,
 * because days, times and repeats have one right answer and the reading gets them right; the model
 * then looks over the two places where the reading guesses and a guess shows:
 *
 * - **Names.** A name that looks like leftovers ("School hand", "School to Thursday", "Hand", one
 *   ending on "to") is asked about: what is this thing called? Only an answer made of the person's
 *   own words, with no day or time in it, is taken.
 * - **What a message is about.** A message that would make something new, said right after something
 *   was made and sounding like a correction of it ("no, the name is…", "that's wrong, it's…"), is
 *   asked about: is this changing the thing just made, and how? The answer is one of the changes
 *   Quado already knows how to make, said the way it reads them, so the change itself is still made
 *   by the words.
 *
 * Without the model (the desktop with no local server, the phone while it unpacks) nothing here
 * runs and the answer is the reading's own. Every call is bounded in time.
 */
internal object Think {
    private const val TAG = "Think"
    private const val WAIT_MS = 45_000L

    private fun r(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    // ---- names ----

    private val DAYS = r("""\b(?:mon|tue|tues|wed|thu|thur|thurs|fri|sat|sun)(?:day)?s?\b|\b(?:today|tonight|tomorrow|weekdays?|weekends?|daily|weekly)\b|\b(?:jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\s+\d""")
    private val CLOCK = r("""\b\d{1,2}(?::\d{2})?\s*(?:am|pm)\b|\b\d{1,2}:\d{2}\b""")
    private val DANGLING = r("""\b(?:to|and|or|in|at|on|for|with|of|the|a|an|from|until|till|by|not|then|but)$""")
    /** A chore said after the first word: a second job glued onto the name. */
    private val SECOND_JOB = r("""^\S+(?:\s+\S+)?\s+(?:hand in|turn in|submit|finish|buy|pay|clean|pick up|drop off|email|text|return|renew|wash|fix|cook|order|print|send|book|call|bring)\b""")
    /** Names that are only a verb or a joining word: the thing itself was lost. */
    private val BARE = r("""^(?:hand|turn|not|to|and|go|get|do|make|have|need|want|pick|drop|take|put|send|call|it|this|that|thing|stuff|event|task|note)$""")

    /** True when a name reads like leftovers of the sentence rather than a name. */
    fun doubtful(title: String, said: String): Boolean {
        val t = title.trim()
        if (t.isBlank()) return false
        val words = t.split(Regex("""\s+"""))
        return BARE.matches(t) || DANGLING.containsMatchIn(t) || DAYS.containsMatchIn(t) || CLOCK.containsMatchIn(t) ||
            SECOND_JOB.containsMatchIn(t) || words.size > 6 ||
            // Most of the sentence came through as the name: the reading took almost nothing out.
            words.size >= 4 && words.size >= said.trim().split(Regex("""\s+""")).size - 1
    }

    /** The model's name for the thing in [said], or null when it has none worth taking. */
    suspend fun name(brain: Brain, said: String, kind: String, now: String): String? = runCatching {
        val prompt = """A person typed this into their planner: "${said.replace("\"", "'")}"
It makes one $kind. Its name is currently "$now", which may be wrong. What is the $kind's short name?
Rules: use only words from the message, 1 to 5 words, no days, dates or times, no "I" or "my".
Answer only with JSON like {"name": "Dentist"}."""
        val raw = withTimeout(WAIT_MS) { brain.answer(prompt) }
        val name = firstJson(raw)?.optString("name")?.trim()?.trim('"', '.', ' ').orEmpty()
        name.takeIf { ownWords(it, said) && !doubtful(it, said) && it.split(Regex("""\s+""")).size <= 5 }
            ?.replaceFirstChar { it.uppercase() }
    }.onFailure { Log.w(TAG, "name failed: ${it.message}") }.getOrNull()

    /** Every word of [name] is one the person wrote. */
    private fun ownWords(name: String, said: String): Boolean {
        val source = Regex("""[a-z0-9']+""").findAll(said.lowercase()).map { it.value }.toSet()
        val words = Regex("""[a-z0-9']+""").findAll(name.lowercase()).map { it.value }.toList()
        return words.isNotEmpty() && words.all { it in source }
    }

    /**
     * The answer with any doubtful names put right by the model. Quado's reply quotes each name,
     * so the quoted old name is swapped for the new one and what it says matches what it made.
     */
    suspend fun names(brain: Brain?, said: String, answer: Quado.Answer): Quado.Answer {
        if (brain == null || !brain.ready) return answer
        var reply = answer.reply
        val items = answer.items.map { p ->
            val (old, kind) = when (val s = p.suggestion) {
                is Suggestion.NewEvent -> s.event.title to "event"
                is Suggestion.NewTask -> s.task.text to "task"
                else -> return@map p
            }
            if (!doubtful(old, said)) return@map p
            val n = name(brain, said, kind, old) ?: return@map p
            reply = reply?.replace("“$old”", "“$n”")
            when (val s = p.suggestion) {
                is Suggestion.NewEvent -> p.copy(suggestion = s.copy(event = s.event.copy(title = n)))
                is Suggestion.NewTask -> p.copy(suggestion = s.copy(task = s.task.copy(text = n)))
                else -> p
            }
        }
        return if (reply == answer.reply && items == answer.items) answer else answer.copy(items = items, reply = reply)
    }

    // ---- what a message is about ----

    /** Sounds like it puts right what was just made, rather than asking for something new. */
    private val CORRECTION = r("""\b(?:not|wrong|meant|mean|supposed to|should be|should have|instead|called|named|name|title|actually|no wait|that'?s not|it'?s not|isn'?t|change|fix|correct)\b""")

    /**
     * When [answer] makes something new from a message that sounds like a correction of the thing
     * just made, the model is asked which it is. Returns the message said as a change Quado reads
     * ("rename it to School", "move it to Thursday"), or null to keep the answer.
     */
    suspend fun aboutLast(
        brain: Brain?, said: String, answer: Quado.Answer,
        turns: List<Quado.Turn>, tasks: List<Task>, events: List<Event>, notes: List<Note>,
    ): Pair<Quado.Made, String>? {
        if (brain == null || !brain.ready) return null
        if (answer.items.none { it.suggestion is Suggestion.NewTask || it.suggestion is Suggestion.NewEvent || it.suggestion is Suggestion.NewNote } && answer.options.isEmpty()) return null
        if (!CORRECTION.containsMatchIn(said)) return null
        val last = turns.lastOrNull() ?: return null
        val subject = Understand.subject(turns, tasks, events, notes)
            ?: last.made.lastOrNull() ?: return null
        return runCatching {
            val prompt = """In a planner app, the assistant just made a ${subject.kind} called "${subject.title.replace("\"", "'")}" from: "${last.user.replace("\"", "'")}"
Then the person said: "${said.replace("\"", "'")}"
Is the person correcting that ${subject.kind}, or asking for something new?
If correcting, say what to change: "rename" (with the new name), "move" (with the new day or time), "length", "reminder", "place", or "delete".
Answer only with JSON like {"about": "it", "change": "rename", "value": "School"} or {"about": "new"}."""
            val raw = withTimeout(WAIT_MS) { brain.answer(prompt) }
            val o = firstJson(raw) ?: return@runCatching null
            if (!o.optString("about").equals("it", true)) return@runCatching null
            val value = o.optString("value").trim().trim('"', '.', ' ')
            // The new value must come from what the person said, or it's a guess.
            if (value.isNotBlank() && !ownWords(value, said)) return@runCatching null
            val line = when (o.optString("change").lowercase()) {
                "rename" -> value.takeIf { it.isNotBlank() && !doubtful(it, said) }?.let { "rename it to $it" }
                "move" -> value.takeIf { it.isNotBlank() }?.let { "move it to $it" }
                "length" -> value.takeIf { it.isNotBlank() }?.let { "make it $it long" }
                "reminder" -> value.takeIf { it.isNotBlank() }?.let { "remind me $it before" }
                "place" -> value.takeIf { it.isNotBlank() }?.let { "the place is $it" }
                "delete" -> "delete it"
                else -> null
            } ?: return@runCatching null
            subject to line
        }.onFailure { Log.w(TAG, "aboutLast failed: ${it.message}") }.getOrNull()
    }

    private fun firstJson(raw: String): JSONObject? {
        val start = raw.indexOf('{'); if (start < 0) return null
        var depth = 0
        for (i in start until raw.length) {
            when (raw[i]) { '{' -> depth++; '}' -> { depth--; if (depth == 0) return runCatching { JSONObject(raw.substring(start, i + 1)) }.getOrNull() } }
        }
        return null
    }

    /** A Schedule it row's doubtful name, put right by the model (both apps call it after reading). */
    suspend fun row(brain: Brain?, row: ScheduleIt.Row): ScheduleIt.Row {
        if (brain == null || !brain.ready) return row
        val p = row.proposal ?: return row
        val fixed = names(brain, row.line, Quado.Answer(listOf(p))).items.firstOrNull() ?: return row
        return if (fixed === p) row else row.copy(proposal = fixed)
    }
}
