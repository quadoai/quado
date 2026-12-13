package com.quadrant.core.assist

import com.quadrant.core.data.Event
import com.quadrant.core.data.Note
import com.quadrant.core.data.Task
import com.quadrant.core.time.*

/**
 * The hard line around Quado. Before anything reaches the model, the request has to show
 * some sign of being about the person's planning: their tasks, events, notes or schedule.
 * If it doesn't, Quado declines with one fixed sentence and the model never runs. The
 * model is told the same rule and the same sentence, so both layers agree.
 */
object Scope {
    const val REFUSAL = "Apologies, I cannot assist with matters that pertain outside of the app."

    private val signals = listOf(
        // things in the app
        "task", "tasks", "todo", "to-do", "to do", "event", "events", "meeting", "appointment", "appt", "class", "lecture", "call",
        "note", "notes", "checklist", "reminder", "remind", "schedule", "calendar", "agenda", "matrix", "quadrant", "quado", "folder", "tag",
        "school", "class", "classes", "lecture", "exam", "shift", "archive", "folder",
        // planning words
        "plan", "due", "deadline", "overdue", "today", "tonight", "tomorrow", "yesterday", "week", "weekend", "month", "morning",
        "afternoon", "evening", "next", "this", "later", "soon", "free", "busy", "urgent", "important", "priority",
        // actions on them
        "add", "create", "make", "new", "put", "set", "book", "block", "done", "finish", "finished", "complete", "completed",
        "delete", "remove", "cancel", "clear", "move", "reschedule", "push", "shift", "edit", "change", "rename", "update",
        "tick", "tick off", "check off", "cross off", "mark", "postpone", "delay", "drop", "bring forward",
        "what", "when", "which", "show", "list", "any", "do i have", "what's on", "whats on", "how many",
        // quadrants
        "do first", "delegate", "eliminate",
        // The everyday chores people type with no date and no app word at all: "buy milk",
        // "pay the rent", "email Sam". Without these the app refused its own bread and butter.
        "buy", "pay", "email", "text", "phone", "ring", "book", "order", "collect", "pick up", "drop off",
        "post", "send", "print", "renew", "refill", "wash", "clean", "tidy", "cook", "water", "feed",
        "fix", "repair", "return", "submit", "apply", "register", "revise", "study", "read", "write",
        "practice", "practise", "train", "run", "walk", "gym", "shop", "shopping", "groceries", "chores",
    )
    private val signalRegex = Regex("\\b(?:" + signals.joinToString("|") { Regex.escape(it) } + ")s?\\b", RegexOption.IGNORE_CASE)

    /** Words that are about *their* things. "What" and "show" are how people ask, not what about. */
    private val generic = setOf("what", "when", "which", "show", "list", "any", "next", "this", "later", "soon", "new", "make", "set", "put", "add", "create", "change", "edit", "update", "move", "check", "clear", "do i have", "what's on", "whats on", "how many")
    private val appRegex = Regex("\\b(?:" + signals.filterNot { it in generic }.joinToString("|") { Regex.escape(it) } + ")s?\\b", RegexOption.IGNORE_CASE)
    /** "in 3 days", "in a fortnight", "next week" — a when, without a weekday or a number date. */
    private val relativeDate = Regex("""\bin\s+(?:a|an|one|two|three|four|five|six|seven|\d+)\s+(?:day|days|week|weeks|month|months|hour|hours|min|mins|minutes)\b|\b(?:\d+|an?|one|two|three|five|ten|fifteen|twenty|thirty|forty[- ]five|half an?)\s+(?:hours?|hrs?|minutes?|mins?)\s+from now\b|\bin\s+(?:half an?|a few|a couple of|fifteen|twenty|thirty|forty[- ]five|ninety)\s+(?:hours?|hrs?|minutes?|mins?)\b|\b(?:next|this|last)\s+(?:week|month|year|weekend)\b""", RegexOption.IGNORE_CASE)
    private val dateLike = Regex("""\b(\d{1,2}(:\d{2})?\s*(am|pm)|\d{1,2}[/.-]\d{1,2}|\d{1,2}(st|nd|rd|th)|mon|tue|wed|thu|fri|sat|sun)[a-z]*\b""", RegexOption.IGNORE_CASE)
    private val monthLike = Regex("""\b(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\b""", RegexOption.IGNORE_CASE)

    /** Keys mashed rather than words ("asdfghjkl"): one run of letters with six consonants in a row ("strengths" has five). */
    fun mashed(text: String): Boolean {
        val t = text.trim().lowercase()
        return t.length >= 5 && t.all { it in 'a'..'z' } && Regex("[bcdfghjklmnpqrstvwxz]{6,}").containsMatchIn(t)
    }
    const val MASHED = "I didn't catch that. Try something like “dentist Friday at 3”, or ask what I can do."

    /** True when the words themselves are about the person's own planning, not the world. */
    fun aboutTheApp(text: String, tasks: List<Task>, events: List<Event>, notes: List<Note>): Boolean {
        val t = text.lowercase().trim()
        if (appRegex.containsMatchIn(t) || dateLike.containsMatchIn(t) || monthLike.containsMatchIn(t)) return true
        if (Refine.mentionsPlannerThing(text)) return true
        return namesSomethingOfTheirs(t, tasks, events, notes)
    }

    /**
     * Does the request name one of their own items? The title has to be a real part of the
     * request, not a two-letter coincidence — and not simply the whole request, which is what
     * happens when an earlier mistake saved the off-topic sentence itself as a note.
     */
    private fun namesSomethingOfTheirs(lower: String, tasks: List<Task>, events: List<Event>, notes: List<Note>): Boolean {
        val titles = tasks.map { it.text } + events.map { it.title } + notes.map { it.title }
        return titles.any { title ->
            val x = title.lowercase().trim()
            x.length >= 6 && lower.contains(x) && x.length * 10 <= lower.length * 9
        }
    }

    /** Writing or telling something for the person: outside what Quado does. */
    private val ASKED_TO_MAKE = Regex(
        """^(?:(?:hey |hi )?(?:quado[,:]?\s+)?(?:can you |could you |would you |will you |please |pls )*)(?:write|compose|tell|sing|make up|come up with|generate|create|draft|give)\s+(?:me|us)\s+(?:a |an |some |another |one more )?(?:short |long |funny |little |quick |nice |good |cute |sad |happy )*(?:poem|haiku|story|stories|joke|jokes|song|lyrics|rap|limerick|riddle|essay|speech|letter|fun fact|fact|quote|recipe|pickup line|tweet|caption|paragraph|summary of (?:the|a) (?:book|movie|film|news))s?\b""",
        RegexOption.IGNORE_CASE,
    )

    fun inScope(text: String, tasks: List<Task>, events: List<Event>, notes: List<Note>): Boolean {
        val t = text.lowercase().trim()
        if (t.isBlank()) return false
        // Asked to write, tell or make something for the person rather than plan it: "write me a
        // poem", "tell me a joke", "make up a story". Not a task to write a poem; a request to Quado.
        if (ASKED_TO_MAKE.containsMatchIn(t)) return false
        // A question has to be about something of theirs: "what" alone is how people ask
        // anything at all ("what's the capital of France?"), not a sign it's about the app.
        if (Refine.isQuestion(text)) {
            return appRegex.containsMatchIn(t) || Answers.FIRST.containsMatchIn(t) || relativeDate.containsMatchIn(t) || dateLike.containsMatchIn(t) ||
                monthLike.containsMatchIn(t) || namesSomethingOfTheirs(t, tasks, events, notes)
        }
        if (signalRegex.containsMatchIn(t)) return true
        // A statement with a time, a day, a repeat or a reminder in it is something to plan.
        if (!Refine.isQuestion(text)) Slots.read(text, kotlinx.datetime.LocalDate.now()).let { r ->
            if ((r.start != null || r.date != null || r.repeat != null || r.reminderMin != null) && r.title.isNotBlank()) return true
        }
        if (Refine.looksLikeCreate(text) || Refine.isActionRequest(text) || Refine.wantsNote(text)) return true
        if (Refine.mentionsPlannerThing(text) || relativeDate.containsMatchIn(t)) return true
        if (dateLike.containsMatchIn(t) || monthLike.containsMatchIn(t)) return true
        // Naming something that already exists is always in scope.
        return namesSomethingOfTheirs(t, tasks, events, notes)
    }
}
