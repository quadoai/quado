package com.quadrant.core.assist

import com.quadrant.core.data.helper
import com.quadrant.core.data.withHelper

import kotlin.concurrent.Volatile
import com.quadrant.core.data.Event
import com.quadrant.core.data.Note
import com.quadrant.core.data.Purpose
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Reminder
import com.quadrant.core.data.Repeat
import com.quadrant.core.data.Task
import com.quadrant.core.data.UserCalendar
import com.quadrant.core.time.Dates
import kotlinx.coroutines.withTimeout
import com.quadrant.core.json.JSONArray
import com.quadrant.core.json.JSONObject
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import com.quadrant.core.Log
import com.quadrant.core.time.*

/**
 * Quado, the assistant. One brain, bundled with the app and run on the phone by
 * [LocalModel]. The app has no INTERNET permission, so nothing typed here can leave the
 * device. Nothing in the UI names the model or its origin; that belongs on the store page.
 *
 * The model is asked for a JSON object — a short reply plus zero or more items — and is
 * told, firmly, that it only works inside Quadrant: tasks, events, notes and the person's
 * schedule. Anything else gets a polite refusal. There is no rule based stand-in: until
 * the model is ready, or if it fails, Quado says so and nothing is planned.
 *
 * The model is small, so what it returns is checked against what the person literally
 * typed ([Refine]): weekdays, time ranges, "for the next 4 weeks", "remind me 30 minutes
 * before" and so on win over the model's guess whenever they are explicit.
 */
object Quado {

    const val NAME = "Quado"
    private const val TAG = "Quado"

    /** One thing Quado proposes, with a human line describing exactly what will be saved. */
    data class Proposal(val suggestion: Suggestion, val details: String)

    data class Answer(
        val items: List<Proposal>,
        /** What Quado says back — an answer, a line about what it planned, or a question. */
        val reply: String? = null,
        /** True when nothing could be planned because the model was not available. */
        val failed: Boolean = false,
        /** When [reply] is a question: the short answers to offer as taps. */
        val options: List<String> = emptyList(),
        /** The note, task or event this answer is about, so "pin it" or "move it" next lands on it. */
        val focus: Made? = null,
        /** What kind of answer it is, for the box it's drawn in ([ReplyCard]); null works it out from the items. */
        val look: ReplyCard.Emblem? = null,
        /** A tip picked from the list: the film to play under the reply ([QuadoTips]). */
        val demo: String? = null,
        /** Headings over [options]: the option at each index starts a group with that heading (the tips, 7.6.6). */
        val optionHeads: Map<Int, String> = emptyMap(),
        /** Chips that offer something (7.9.0: the week check, Plan it out) without making this a question: the next message stands on its own. */
        val soft: Boolean = false,
    ) {
        /** A real question: the next short message answers it. */
        val asks: Boolean get() = options.isNotEmpty() && !soft
    }

    /** One earlier exchange, so a short answer ("Wednesday") lands on the request it belongs to. */
    /** Something a turn created: enough to find it again and to talk about it. */
    data class Made(val kind: String, val id: String, val title: String)

    data class Turn(
        val user: String,
        val quado: String,
        val wasQuestion: Boolean,
        /** What that answer put in the app, so "add that to the calendar too" has a referent. */
        val made: List<Made> = emptyList(),
        /** The item that answer was about ([Answer.focus]). */
        val focus: Made? = null,
    )

    /** A clarification instead of a guess. */
    private class Ask(val question: String, val options: List<String>) : Exception(question)
    /** "Cancel the dentist" when there's no dentist: said back, never made into a task. */
    private class NotFound(val line: String) : Exception(line)

    /** What the person told Quado about themselves plus the app's purpose setting. */
    data class Profile(val about: String = "", val purpose: Purpose = Purpose.GENERAL, val name: String = "")


    /** The question Quado last asked: what it was building and from which request. */
    private class Pending(val kind: String, val title: String, val text: String)
    @Volatile private var pending: Pending? = null

    /** True on the computer: answers about the app use its words ("click", "this computer"). */
    @Volatile var desktop: Boolean = false

    /** "Hey Quado,", "ok Quado", "Quado:" at the front. */
    // "Quado yoga Thursday to Sunday" (7.7.2): the name said first is who it's for, not part of the request.
    private val OVERWHELM = Regex("""(?i)^(?:(?:honestly|ugh|man|ok so|so)\s*,?\s*)?(?:i'?m|i am|i feel|feeling|i'?ve got|i have)\s+(?:so\s+|really\s+|totally\s+|completely\s+|a bit\s+)?(?:overwhelmed|stressed|swamped|drowning|behind on everything|behind|buried|lost|so much (?:to do|going on|on my plate)|too much (?:to do|going on|on my plate)|a lot (?:to do|going on|on my plate))\b(?:\s+(?:this week|today|right now|lately|at the moment|with work|with school))?[.!]*$|^(?:help me get organi[sz]ed|where do i (?:even )?start|i don'?t know (?:what to do first|where to start)|today is a mess|everything is a mess)[.!?]*$""")
    private val TWICE = Regex("""(?i)^(.+?)\b(every day|everyday|daily|each day)\s+at\s+(\d{1,2}(?::\d{2})?\s*(?:am|pm))\s+and\s+(\d{1,2}(?::\d{2})?\s*(?:am|pm))(.*)$""")

    /**
     * The request without the talk around it (training set v2): "ok so", "um", "hey quado", "can you",
     * "please" at the front and "please", "thanks" at the end, so a rule reads the request itself.
     */
    internal fun bare(text: String): String {
        var t = ADDRESSED.replace(text.trim(), "").trim()
        var prev: String
        do {
            prev = t
            t = t.replace(BARE_LEAD, "").replace(BARE_TAIL, "").trim()
        } while (t != prev)
        return t.trimEnd('.', '!', '?', ' ')
    }
    private val BARE_LEAD = Regex("""(?i)^(?:ok(?:ay)? so|so|um+|uh+|well|hey quado|hi quado|quado|please|pls|can you|could you|would you|will you|can u|just)\b[\s,]*""")
    private val BARE_TAIL = Regex("""(?i)[\s,]*\b(?:please|pls|thanks|thank you|thx|ty|cheers)[.!?\s]*$|[\s]*[\p{So}\p{Sk}]+$""")

    private val NOTE_COMMANDS = listOf(
        Regex("""(?i)^(?:please\s+)?(?:turn|convert|make|change)\s+(?:the\s+|my\s+)?(.+?)(?:\s+note)?\s+(?:into|to)\s+a\s+(?:check ?list|to ?do list)$""") to "turn it into a checklist",
        Regex("""(?i)^(?:please\s+)?(?:summari[sz]e|sum up|give me the gist of|tl;?dr)\s+(?:the\s+|my\s+)?(.+?)(?:\s+note)?$""") to "summarise it",
        Regex("""(?i)^(?:please\s+)?(?:make|turn|create|pull)\s+(?:tasks|to ?dos)\s+(?:out of|from)\s+(?:the\s+|my\s+)?(.+?)(?:\s+note)?$""") to "make tasks from it",
        Regex("""(?i)^(?:please\s+)?(?:put|move|file)\s+(?:the\s+|my\s+)?(.+?)(?:\s+note)?\s+(?:in|into|under)\s+(?:the\s+|my\s+)?(.+?)\s+folder$""") to "move it to the %s folder",
    )

    /** (note, what to do to it) when the message names a note by its title and an action Focus knows. */
    private fun noteCommand(text: String, notes: List<Note>): Pair<Note, String>? {
        val t = text.trim().trimEnd('.', '!', '?')
        for ((re, said) in NOTE_COMMANDS) {
            val m = re.matchEntire(t) ?: continue
            val name = m.groupValues[1].trim()
            val note = notes.firstOrNull { !it.inTrash && it.lock.isBlank() && it.title.equals(name, true) } ?: continue
            return note to (if ("%s" in said) said.replace("%s", m.groupValues[2].trim()) else said)
        }
        return null
    }

    private val IS_DONE = Regex("""^(.{3,80}?)\s+(?:is|are)\s+(?:all\s+)?(?:done|finished|complete|completed|sorted|taken care of)[.!]*$""", RegexOption.IGNORE_CASE)

    private val CALLED_ONLY = Regex("""^\s*(?:(?:hey|hi|hello|yo|ok|okay|hiya|howdy)\s*,?\s*)?quado[\s!,.?]*$""", RegexOption.IGNORE_CASE)

    private fun greet(profile: Profile, tasks: List<Task>): String {
        val today = LocalDate.now().toString()
        return Chat.reply("hi", profile.name, tasks.count { !it.done && it.dueDate == today }, tasks.count { !it.done && it.dueDate.isNotBlank() && it.dueDate < today }) ?: "Hi. What can I do for you?"
    }

    /** "Delete all my tasks", "clear everything", "wipe it all": the whole message is a bulk delete. */
    internal val BULK_DELETE = Regex("""^(?:(?:hey|hi|ok|okay)\s*,?\s*)?(?:quado\s*,?\s*)?(?:(?:please|pls|can you|could you|would you|will you|just|go ahead and)\s*,?\s+)*(?:delete|remove|clear|erase|wipe|trash|bin|purge|empty|get rid of|clean out|clear out|nuke)\s+(?:out\s+)?(?:all(?:\s+of)?(?:\s+(?:my|the|of my|of the))?(?:\s+(?:tasks|events|notes|to ?dos|things|items|stuff|data|reminders|appointments|lists|files|calendar|schedule|plans))?|everything(?:\s+(?:i have|on here|in here|in the app))?|it all|(?:my|the)\s+(?:whole|entire)\s+(?:app|calendar|schedule|list|matrix|notes|tasks|events|to ?do list|data|account)|(?:my|the)\s+(?:app|matrix|notes|tasks|events|data|account))(?:\s+(?:please|now|at once|for me|right now))*\s*[.!?]*$""", RegexOption.IGNORE_CASE)
    /**
     * "Wipe my calendar", "clear the schedule": these verbs mean all of it even without "whole". Plain
     * "delete the list" or "remove the calendar" is one thing, so BULK_DELETE needs "whole/entire" for those nouns.
     */
    internal val BULK_WIPE = Regex("""^(?:(?:hey|hi|ok|okay)\s*,?\s*)?(?:quado\s*,?\s*)?(?:(?:please|pls|can you|could you|would you|will you|just|go ahead and)\s*,?\s+)*(?:clear|erase|wipe|purge|empty|nuke|clean out|clear out)\s+(?:out\s+)?(?:my|the)\s+(?:calendar|schedule|list|to ?do list|matrix)(?:\s+(?:please|now|at once|for me|right now|thanks|thank you))*\s*[.!?]*$""", RegexOption.IGNORE_CASE)
    /** "Delete everything except the dentist": all but one is still all (7.20). */
    internal val BULK_EXCEPT = Regex("""^(?:(?:hey|hi|ok|okay)\s*,?\s*)?(?:quado\s*,?\s*)?(?:(?:please|pls|can you|could you|would you|will you|just|go ahead and)\s*,?\s+)*(?:delete|remove|clear|erase|wipe|trash|bin|purge|empty|get rid of|nuke)\s+(?:.*\s)?(?:all|every|everything)\b.*\b(?:except|but|apart from|other than|besides)\b.*$""", RegexOption.IGNORE_CASE)
    const val BULK_DELETE_LINE = "I can't delete everything at once. To start over, go to Settings → Privacy & data → Delete everything. It asks first. To remove one thing, tell me its name."

    private val ADDRESSED = Regex("""^\s*(?:(?:hey|hi|hello|ok|okay|yo|so)\s*,?\s+quado\b|quado\s*[,:]|quado\s+(?=[a-z]))\s*[,:!.]?\s*""", RegexOption.IGNORE_CASE)

    suspend fun plan(
        /** The model, when the platform has one. Without it Quado still answers everything
         *  it can read straight from the words, which is most of what people ask. */
        brain: Brain?,
        text: String,
        calendars: List<UserCalendar>,
        defaultReminder: Int,
        tasks: List<Task> = emptyList(),
        events: List<Event> = emptyList(),
        notes: List<Note> = emptyList(),
        profile: Profile = Profile(),
        turns: List<Turn> = emptyList(),
        /** The app's settings, so Quado can change them (and say what they were, for Undo). */
        settings: com.quadrant.core.data.Settings? = null,
        habits: List<com.quadrant.core.data.Habit> = emptyList(),
        templates: List<com.quadrant.core.data.Template> = emptyList(),
        stats: com.quadrant.core.data.Stats = com.quadrant.core.data.Stats(),
        /** Things picked from the @ list while typing (7.2.0), so a shared title means the one picked. */
        mentions: List<Made> = emptyList(),
    ): Answer {
        // A request read again from inside the reading ("Hey Quado, …" without the greeting) is
        // the same message: it is thought over once, by the outermost call.
        if (kotlin.coroutines.coroutineContext[Reading] != null)
            return planHere(brain, text, calendars, defaultReminder, tasks, events, notes, profile, turns, settings, habits, templates, stats, mentions)
        // Read away from the screen's thread (7.6.10): a long request against a big list never
        // holds up a frame, and the thinking dots keep moving while it works.
        // Nothing read can crash the app (7.20): the screens call this without a catch.
        return try { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default + Reading()) {
            val read = planHere(brain, text, calendars, defaultReminder, tasks, events, notes, profile, turns, settings, habits, templates, stats, mentions)
            // Then the model thinks it over (7.7.6, Think.kt): a message that puts right what was just
            // made is a change to it, and a name that reads like leftovers is asked about.
            Think.aboutLast(brain, text, read, turns, tasks, events, notes)?.let { (target, line) ->
                Focus.act(line, target, tasks, events, notes, brain, calendars, defaultReminder)?.takeIf { it.items.isNotEmpty() }?.let { return@withContext it }
            }
            honest(Think.names(brain, text, read), tasks, events, settings, tierOf(settings))
        } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) {
            Answer(emptyList(), reply = "Sorry, I couldn't read that one. Could you say it more briefly?")
        }
    }

    /** A task for a promise's job, read like any request but never given a day it didn't say. */
    internal fun taskFrom(phrase: String, note: Note): Task? {
        val today = LocalDate.now()
        val p = create("task", "", phrase, Refine.readAll(Refine.normalise(phrase), today), emptyList(), com.quadrant.core.data.Reminder.NONE, today, null) ?: return null
        val t = (p.suggestion as? Suggestion.NewTask)?.task ?: return null
        return t.copy(description = (t.description + "\nFrom your note \u201c" + note.title.ifBlank { "Untitled" } + "\u201d").trim())
    }

    /** The task back planning is about: a @ pick, the conversation's task, or one named in the words. */
    private fun planTarget(text: String, turns: List<Turn>, tasks: List<Task>, mentions: List<Made>): Task? {
        mentions.firstOrNull { it.kind == "task" }?.let { m -> tasks.firstOrNull { it.id == m.id }?.let { return it } }
        val open = tasks.filter { !it.done && !it.inTrash && it.planFor.isBlank() }
        val low = text.lowercase()
        open.filter { t -> BackPlan.shortName(t.text).lowercase().let { it.length >= 4 && low.contains(it) } || low.contains(t.text.lowercase()) }
            .maxByOrNull { it.text.length }?.let { return it }
        val last = turns.lastOrNull()
        (last?.focus ?: last?.made?.firstOrNull())?.takeIf { it.kind == "task" }?.let { m -> open.firstOrNull { it.id == m.id }?.let { return it } }
        return null
    }

    private fun spreadOut(p: Task, tasks: List<Task>, events: List<Event>, settings: com.quadrant.core.data.Settings?): Answer {
        val today = LocalDate.now()
        val moves = BackPlan.respread(p, tasks, events, today, settings?.dayStart ?: "08:00", settings?.dayEnd ?: "21:00")
        if (moves.isEmpty()) return Answer(emptyList(), reply = "Nothing of “${p.text}” is left to spread out.", focus = Focus.of(p))
        val items = moves.mapNotNull { (id, d) -> tasks.firstOrNull { it.id == id }?.let { t -> Proposal(Suggestion.RescheduleTask(t, d, null, "Spread out"), Dates.prettyIso(d.toString())) } }
        return Answer(items, reply = "Spread out what's left of “${p.text}”:\n" + items.joinToString("\n") { pr ->
            val s = pr.suggestion as Suggestion.RescheduleTask
            "- ${s.task.text.substringAfter(": ")}: ${Capacity.dayWord(s.date, today)}"
        }, focus = Focus.of(p))
    }

    /**
     * After an answer is read (7.9.0): one new thing on a full day gets the honest week check, a
     * move that makes a task's third gets the stuck clause, and a new task with a deadline a few days
     * off is offered back planning.
     */
    private fun honest(a: Answer, tasks: List<Task>, events: List<Event>, settings: com.quadrant.core.data.Settings?, tier: com.quadrant.core.data.Plan): Answer {
        if (a.items.isEmpty() || a.options.isNotEmpty()) return a
        val today = LocalDate.now()
        val start = settings?.dayStart ?: "08:00"; val end = settings?.dayEnd ?: "21:00"
        val on = { h: com.quadrant.core.data.Helper -> settings?.helper(h) != false }
        val rhythm = if (on(com.quadrant.core.data.Helper.RHYTHM)) Rhythm.learn(tasks) else null
        var reply = a.reply.orEmpty()
        var options = a.options
        val one = a.items.singleOrNull()?.suggestion
        val made: Pair<LocalDate, Int>? = when (one) {
            is Suggestion.NewEvent -> if (!one.event.allDay && one.event.repeat == "none") runCatching { LocalDate.parse(one.event.date) }.getOrNull()?.let { it to one.event.durationMin } else null
            is Suggestion.NewTask -> one.task.dueDate.takeIf { it.isNotBlank() }?.let { d -> runCatching { LocalDate.parse(d) }.getOrNull()?.let { it to (one.task.durationMin.takeIf { m -> m > 0 } ?: rhythm?.typicalMinutes(one.task.text) ?: 30) } }
            else -> null
        }
        if (made != null && on(com.quadrant.core.data.Helper.WEEK_CHECK) && tier.has(com.quadrant.core.data.Feature.WEEK_CHECK)) {
            val withIt = when (one) { is Suggestion.NewEvent -> events + one.event; else -> events }
            val tasksWith = when (one) { is Suggestion.NewTask -> tasks + one.task; else -> tasks }
            Capacity.check(made.first, made.second, tasksWith, withIt, start, end, today, rhythm)?.let { (line, other) ->
                reply = (reply + " " + line).trim()
                options = listOfNotNull(other?.let { Capacity.moveChip(it, today) }, Capacity.KEEP)
            }
        }
        // Learned pace (7.21.0, Plus): a new task with a length hears how long such tasks really take this person.
        if (one is Suggestion.NewTask && one.task.durationMin > 0 && tier.has(com.quadrant.core.data.Feature.PACE)) {
            (rhythm ?: Rhythm.learn(tasks)).paceLine(one.task.text)?.let { reply = (reply + " " + it).trim() }
        }
        if (one is Suggestion.NewTask && options.isEmpty() && on(com.quadrant.core.data.Helper.PLAN_OUT) && tier.has(com.quadrant.core.data.Feature.BACK_PLAN) && BackPlan.canPlan(one.task, today) && one.task.deadline.isNotBlank()) {
            reply = (reply + " Want me to plan it out over the days before then?").trim()
            options = listOf(BackPlan.OFFER, Abilities.NO_THANKS)
        }
        if (on(com.quadrant.core.data.Helper.STUCK)) a.items.forEach { p ->
            val s = p.suggestion
            val (before, date) = when (s) {
                is Suggestion.RescheduleTask -> s.task to s.date.toString()
                is Suggestion.UpdateTask -> s.before to s.after.dueDate
                else -> return@forEach
            }
            Stuck.counted(before, before.copy(dueDate = date)).takeIf { it.moves > before.moves }?.let(Stuck::clause)?.let { reply = (reply + " " + it).trim() }
        }
        return if (reply == a.reply.orEmpty() && options == a.options) a else a.copy(reply = reply, options = options, soft = options.isNotEmpty())
    }

    /** Remembers promises already turned into tasks (or set aside), so they are never offered again. */
    private fun promisesSeenProposal(seen: String, keys: List<String>): Proposal {
        val all = (seen.split(',').filter { it.isNotBlank() } + keys).distinct().joinToString(",")
        return Proposal(Suggestion.ChangeSetting(AppControl.Change("promisesSeen", all, seen, "Promises remembered"), "Remembered"), "Remembered")
    }

    /** Marks a reading already under way, so it is thought over once. */
    private class Reading : kotlin.coroutines.AbstractCoroutineContextElement(Reading) {
        companion object Key : kotlin.coroutines.CoroutineContext.Key<Reading>
    }

    /** The plan to answer as instead of the key's (the talk harness runs as Ultra so every ability stays tested). */
    class Tier(val plan: com.quadrant.core.data.Plan) : kotlin.coroutines.AbstractCoroutineContextElement(Tier) {
        companion object Key : kotlin.coroutines.CoroutineContext.Key<Tier>
    }
    suspend fun <T> asPlan(plan: com.quadrant.core.data.Plan, block: suspend () -> T): T = kotlinx.coroutines.withContext(Tier(plan)) { block() }
    /** The plan from the key, never Settings.plan (CLAUDE.md). */
    private suspend fun tierOf(settings: com.quadrant.core.data.Settings?): com.quadrant.core.data.Plan =
        kotlin.coroutines.coroutineContext[Tier]?.plan ?: settings?.let { com.quadrant.core.licence.Keys.planOf(it.licenceKey) } ?: com.quadrant.core.data.Plan.FREE
    private fun upsell(what: String, plan: com.quadrant.core.data.Plan) =
        Answer(emptyList(), reply = "$what comes with ${plan.label}. Settings → Account has the plans.")

    private suspend fun planHere(
        brain: Brain?,
        text: String,
        calendars: List<UserCalendar>,
        defaultReminder: Int,
        tasks: List<Task>,
        events: List<Event>,
        notes: List<Note>,
        profile: Profile,
        turns: List<Turn>,
        settings: com.quadrant.core.data.Settings?,
        habits: List<com.quadrant.core.data.Habit>,
        templates: List<com.quadrant.core.data.Template>,
        stats: com.quadrant.core.data.Stats,
        mentions: List<Made>,
    ): Answer {
        // "Can you move it to Frida?" is an instruction with a typo, not a question about
        // someone called Frida: the polite lead and the question mark come off when an action
        // follows, and a misspelt day or month in a "when" position is put right.
        // "Hey Quado, move it to Friday": the name Quado is called by isn't part of the request (7.6.3).
        // "Hey Quado" on its own is a hello (brain file G3): answered before the name is taken off.
        if (CALLED_ONLY.matches(text)) return Answer(emptyList(), reply = greet(profile, tasks))
        // Never a bulk delete (brain file 6.9, G4 and G5): said plainly, with where to do it by hand.
        if (listOf(BULK_DELETE, BULK_WIPE, BULK_EXCEPT).any { r -> r.matches(text.trim()) || r.matches(bare(text)) }) return Answer(emptyList(), reply = BULK_DELETE_LINE)
        // "Email Professor Kim is done" (found building the training set, 23 Nov): an open task's
        // name followed by "is done" finishes it, the same as "mark it as done".
        IS_DONE.matchEntire(bare(text))?.let { m ->
            val said = m.groupValues[1].trim().removePrefix("the ").removePrefix("my ")
            if (tasks.any { !it.done && it.text.equals(said, true) || !it.done && said.length >= 4 && startsWord(it.text.lowercase(), said.lowercase()) })
                return plan(brain, "mark $said as done", calendars, defaultReminder, tasks, events, notes, profile, turns, settings, habits, templates, stats, mentions)
        }
        // "I'm overwhelmed", "I have so much to do" (training set v2, 24 Nov): heard, not refused, and the
        // way out offered as soft taps: what's first, a plan for today, or the day in one look.
        if (OVERWHELM.containsMatchIn(bare(text)) && !Slots.read(text, LocalDate.now()).let { it.start != null })
            return Answer(emptyList(), reply = "That sounds like a lot. Let's make it smaller. I can show you the one thing to do first, fit today's tasks around your events, or you can tell me everything at once and I'll sort it into the boxes.",
                options = listOf("What should I do first?", "Plan my day", "Brief me"), soft = true)
        // "Take my meds every day at 8am and 8pm" (training set v2): one thing at two times is two lines.
        TWICE.matchEntire(bare(text))?.let { m ->
            val (lead, every, t1, t2, tail) = m.destructured
            val line = { at: String -> "${lead.trim()} $every at $at ${tail.trim()}".replace(Regex("\\s+"), " ").trim() }
            // Something done every day at set times repeats, so it is a daily event at each time (tasks don't repeat).
            // A reminder at the time itself unless one was said (medicine is taken at the time, not 15 minutes before).
            val made = listOf(line(t1), line(t2)).mapNotNull { quick(it, LocalDate.now(), "event") }.map { p ->
                val e = (p.suggestion as? Suggestion.NewEvent) ?: return@map p
                if (e.event.reminderMin >= 0) p else p.copy(suggestion = e.copy(event = e.event.copy(reminderMin = 0, durationMin = 15)))
            }
            if (made.size == 2) return Answer(made, reply = "Two daily reminders, one at each time:\n" + made.joinToString("\n") { "- " + it.suggestion.title + " (" + it.details + ")" })
            return plan(brain, line(t1) + "\n" + line(t2), calendars, defaultReminder, tasks, events, notes, profile, turns, settings, habits, templates, stats, mentions)
        }
        // A note named by its title with something to do to it (training set v2): "turn groceries into a
        // checklist", "summarise the essay outline", "make tasks from trip ideas", "put trip ideas in the Work folder".
        noteCommand(bare(text), notes)?.let { (note, said) -> Focus.act(said, Focus.of(note), tasks, events, notes, brain, calendars, defaultReminder)?.let { return it } }
        // An alarm is the phone's clock, not a calendar event (brain file G9).
        Abilities.alarm(text)?.let { return it }
        ADDRESSED.replace(text, "").let { if (it.isNotBlank() && it != text) return plan(brain, it, calendars, defaultReminder, tasks, events, notes, profile, turns, settings, habits, templates, stats, mentions) }
        // "add a tsk for tomorow": everyday slips put right before anything reads the words (7.6.10).
        // "move it to Frida" right after making it (brain file G2): a misspelt day is put right
        // before the follow up reads it, not only on the way to a new thing.
        Moves.fixDateTypos(text).let { if (it != text) return plan(brain, it, calendars, defaultReminder, tasks, events, notes, profile, turns, settings, habits, templates, stats, mentions) }
        Moves.fixWordTypos(text).let { if (it != text) return plan(brain, it, calendars, defaultReminder, tasks, events, notes, profile, turns, settings, habits, templates, stats, mentions) }
        // "Buy milk isn't important, move it to Eliminate": the "it" is the thing just named (7.6.10).
        Refine.antecedent(text, tasks, events, notes)?.let { return plan(brain, it, calendars, defaultReminder, tasks, events, notes, profile, turns, settings, habits, templates, stats, mentions) }
        // Tips (7.6.3): the list to pick from, or the one picked, with its film.
        QuadoTips.answer(text, desktop)?.let { return it }
        // A note handed over from Notes: ask what to do with it, then do the thing picked.
        NoteHandoff.noteOf(text, notes)?.let { return NoteHandoff.ask(it) }
        if (NoteHandoff.isToken(text)) return Answer(emptyList(), reply = "I couldn't find that note just now. Open it again and tap Ask Quado.")
        // Stuck task rescue (7.9.0): the card's answers.
        Focus.stuck(text, tasks)?.let { (choice, t) ->
            return when (choice) {
                Stuck.BREAK -> Focus.act("break it into steps", Focus.of(t), tasks, events, notes, brain, calendars, defaultReminder)
                    ?: Answer(emptyList(), reply = "Open “${t.text}” and tap Break into steps.")
                Stuck.HAND_OFF -> Answer(listOf(Proposal(Suggestion.MoveTask(t, com.quadrant.core.data.Quadrant.DELEGATE, "Handed off"), "Delegate")),
                    reply = "“${t.text}” is in Delegate now. Who could do it? Add their name to the task so you remember to follow up.", focus = Focus.of(t))
                Stuck.LET_GO -> Answer(listOf(Proposal(Suggestion.MoveTask(t, com.quadrant.core.data.Quadrant.ELIMINATE, "Let go"), "Eliminate")),
                    reply = "Let go. “${t.text}” is in Eliminate, out of the way but not deleted.", focus = Focus.of(t))
                else -> Answer(listOf(Proposal(Suggestion.UpdateTask(t, t.copy(movesSeen = t.moves), "Kept"), "Kept as it is")),
                    reply = "Kept as it is. I won't ask again unless it moves again.", focus = Focus.of(t))
            }
        }
        // A promise card's answer (7.9.0).
        Focus.promise(text)?.let { (add, key) ->
            val seen = settings?.promisesSeen.orEmpty()
            val f = Promises.find(notes, tasks, emptySet()).firstOrNull { it.key == key } ?: return Answer(emptyList(), reply = "That promise is already taken care of.")
            if (!add) return Answer(listOf(Proposal(Suggestion.ChangeSetting(AppControl.Change("promisesSeen", (seen.split(',').filter { it.isNotBlank() } + key).joinToString(","), seen, "Not a promise"), "Set aside"), "Set aside")),
                reply = "Okay, that one isn't a promise. I won't offer it again.")
            val t = taskFrom(f.phrase, f.note) ?: return Answer(emptyList(), reply = "I couldn't make a task from that one.")
            return Answer(listOf(Proposal(Suggestion.NewTask(t, "A promise"), "From \u201c${f.note.title}\u201d"), promisesSeenProposal(seen, listOf(key))), reply = "Added \u201c${t.text}\u201d, from your note \u201c${f.note.title}\u201d." + (t.dueDate.takeIf { it.isNotBlank() }?.let { " Due ${Dates.prettyIso(it)}." } ?: ""))
        }
        // Breaking a task into steps is Plus (7.20.0); asked in words or with the chip.
        if ((Breakdown.asks(text) || text.trim().equals(Focus.BREAK_IT, true)) && !tierOf(settings).has(com.quadrant.core.data.Feature.BREAKDOWN))
            return upsell("Breaking a task into steps", com.quadrant.core.data.Plan.PLUS)
        // A planned out task that slipped (7.9.0): what's left, spread over the days before its deadline.
        Focus.spread(text, tasks)?.let { p -> return spreadOut(p, tasks, events, settings) }
        // A task or event handed over with a long press: the same, with what fits a task or an event.
        Focus.handed(text, tasks, events)?.let { return Focus.ask(it, tasks, events) }
        if (Focus.isToken(text)) return Answer(emptyList(), reply = "I couldn't find that just now. It may have been deleted.")
        // "@Dentist" (7.2.0): that exact thing, as if it had been handed over with a long press.
        val mentioned = Mentions.found(text, mentions, tasks, events, notes)
        if (mentioned.isNotEmpty()) {
            suspend fun again(t: String): Answer = plan(brain, t, calendars, defaultReminder, tasks, events, notes, profile, turns, settings, habits, templates, stats)
            val (read, one) = Mentions.read(text, mentioned)
            if (one == null) return again(read)
            if (Regex("""(?i)^\W*it\W*$""").matches(read)) {
                notes.firstOrNull { it.id == one.id }?.let { return NoteHandoff.ask(it) }
                return Focus.ask(one, tasks, events)
            }
            Focus.act(read, one, tasks, events, notes, brain, calendars, defaultReminder)?.let { return it }
            val plain = StringBuilder(text).also { sb -> mentioned.sortedByDescending { it.first.first }.forEach { (r, m) -> sb.setRange(r.first, r.last + 1, m.title) } }.toString()
            return again(plain)
        }
        // An email pasted in (7.2.0): what it asks of the person, as tasks.
        if (ActionItems.looksLikeEmail(text)) {
            val found = ActionItems.find(text)
            if (found.isEmpty()) return Answer(emptyList(), reply = "I read that email and didn't find anything it asks you to do.")
            val items = found.map { t -> Proposal(Suggestion.NewTask(t, "From an email"), listOfNotNull(com.quadrant.core.data.boxName(t.quadrant), t.dueDate.takeIf { it.isNotBlank() }?.let { Dates.prettyIso(it) }).joinToString(" · ")) }
            return Answer(items, reply = "I found ${items.size} thing${if (items.size == 1) "" else "s"} that email asks of you. Each one has an Undo.\n" + items.joinToString("\n") { "- " + it.suggestion.title }, look = ReplyCard.Emblem.EMAIL)
        }
        NoteHandoff.answer(text, turns.lastOrNull(), notes, brain, calendars, defaultReminder)?.let { return it }
        // Promises (7.9.0): "what did I promise?" adds what the notes promise, each with an Undo.
        if (Promises.asks(text)) {
            if (!tierOf(settings).has(com.quadrant.core.data.Feature.PROMISES)) return upsell("Finding the promises in your notes", com.quadrant.core.data.Plan.PLUS)
            if (settings?.helper(com.quadrant.core.data.Helper.PROMISES) == false) return Answer(emptyList(), reply = "Finding promises is off. Settings, Quado, Helpers has the switch, or say \u201cturn on promises\u201d.")
            val found = Promises.find(notes, tasks, settings?.promisesSeen.orEmpty().split(',').toSet())
            if (found.isEmpty()) return Answer(emptyList(), reply = "I didn't find any promises in your notes that aren't already on your list.")
            val picked = found.take(12).mapNotNull { f -> taskFrom(f.phrase, f.note)?.let { t -> f.key to Proposal(Suggestion.NewTask(t, "A promise"), "From \u201c${f.note.title}\u201d") } }
            val made = picked.map { it.second }
            if (made.isEmpty()) return Answer(emptyList(), reply = "I didn't find any promises in your notes that aren't already on your list.")
            return Answer(made + promisesSeenProposal(settings?.promisesSeen.orEmpty(), picked.map { it.first }), reply = "I found ${made.size} thing${if (made.size == 1) "" else "s"} you said you'd do. Each is a task now, with an Undo:\n" + made.joinToString("\n") { "- " + it.suggestion.title + " (" + it.details + ")" })
        }
        // Your rhythm, learned privately (7.9.0).
        if (Rhythm.asks(text)) return Answer(emptyList(), reply = if (settings?.helper(com.quadrant.core.data.Helper.RHYTHM) == false)
            "Learning your rhythm is off, so nothing about when you finish things is kept. Settings, Quado, Helpers has the switch, or say \u201cturn on rhythm\u201d."
            else Rhythm.reply(Rhythm.learn(tasks)))
        // The week check's "Keep it there" (7.9.0): nothing to change.
        if (turns.lastOrNull()?.made?.isNotEmpty() == true && (text.trim().equals(Capacity.KEEP, true) || text.trim().equals(Abilities.NO_THANKS, true)))
            return Answer(emptyList(), reply = if (text.trim().equals(Capacity.KEEP, true)) "Okay, it stays where it is." else "Okay.")
        // Deadline back planning (7.9.0): "plan it out", "I'm behind on the essay".
        if (!tierOf(settings).has(com.quadrant.core.data.Feature.BACK_PLAN) && (BackPlan.wants(text) || BackPlan.catchUp(text) && planTarget(text, turns, tasks, mentions) != null))
            return upsell("Planning a deadline out", com.quadrant.core.data.Plan.ULTRA)
        if (BackPlan.wants(text) || BackPlan.catchUp(text)) planTarget(text, turns, tasks, mentions)?.let { t ->
            val today = LocalDate.now()
            val planned = tasks.any { it.planFor == t.id && !it.inTrash }
            if (BackPlan.catchUp(text) && planned) return spreadOut(t, tasks, events, settings)
            // Already planned out: spread what's left again instead of making a second set of steps.
            if (planned) return spreadOut(t, tasks, events, settings)
            if (BackPlan.endOf(t) == null) return Answer(emptyList(), reply = "When does “${t.text}” have to be done by? Say “the deadline is Friday” and I'll plan it out.", focus = Focus.of(t))
            if (!BackPlan.canPlan(t, today)) return Answer(emptyList(), reply = "“${t.text}” is due too soon to spread out. Want me to break it into steps instead?", options = listOf(Focus.BREAK_IT), focus = Focus.of(t))
            val steps = BackPlan.plan(t, today, tasks, events, settings?.dayStart ?: "08:00", settings?.dayEnd ?: "21:00")
            return Answer(steps.map { s -> Proposal(Suggestion.NewTask(s, "Planned out"), Dates.prettyIso(s.dueDate)) }, reply = BackPlan.planReply(t, steps, today), focus = Focus.of(t))
        }
        // The thing the conversation is about ("pin it", "move it to Friday", "what's in it?").
        // Understood before it is read as anything new (Understand.kt). First a change to what the
        // conversation is about, said with or without "it" ("no, Wednesday", "make it 11", "never
        // mind"), with a bare hour read against the time it has; then "it" as said; then something
        // named by its title ("pin the trip ideas note", "I bought the milk").
        // A new habit or goal said outright is new, never a change to the thing in focus (7.21.1: "add a habit
        // to read 20 pages every day" said after an event made that event repeat daily).
        LocalDate.now().let { day ->
            GoalTalk.newGoal(text, day)?.let { g -> Proposal(Suggestion.NewGoal(g, "Goals"), g.horizonOf.label).let { p -> return Answer(listOf(p), reply = spoken(listOf(p))) } }
            Routines.newHabit(text, day)?.let { h ->
                val p = Proposal(Suggestion.NewHabit(h, "Habits"), h.schedule + if (h.remindAt.isNotBlank()) " · nudge at ${Dates.timeShort(h.remindAt)}" else "")
                return Answer(listOf(p), reply = spoken(listOf(p)))
            }
        }
        // A name put right ("it's called School, not School Hand"), before anything can read it as new (7.7.6).
        Understand.rename(text, turns, tasks, events, notes, LocalDate.now())?.let { u ->
            Focus.act(u.text, u.target, tasks, events, notes, brain, calendars, defaultReminder)?.let { return it }
        }
        Understand.followUp(text, turns, tasks, events, notes, LocalDate.now())?.let { u ->
            Focus.act(u.text, u.target, tasks, events, notes, brain, calendars, defaultReminder)?.let { return it }
        }
        // One verb, several named things: each done, one answer.
        Understand.aboutSeveral(Moves.unwrap(Refine.normalise(text)), turns, tasks, events, notes)?.let { rs ->
            val answers = rs.mapNotNull { u -> Focus.act(u.text, u.target, tasks, events, notes, brain, calendars, defaultReminder) }
            if (answers.size == rs.size && answers.all { it.items.isNotEmpty() })
                return Answer(answers.flatMap { it.items }, reply = "Done. Each one has an Undo.\n" + answers.joinToString("\n") { "- " + (it.reply ?: "").lineSequence().first() })
        }
        if (!Understand.namesAnother(text, turns, tasks, events, notes)) Focus.current(text, turns, tasks, events, notes)?.let { f ->
            Focus.act(text, f, tasks, events, notes, brain, calendars, defaultReminder)?.let { return it }
        }
        // "Change the accent colour to green" is the app's accent, even with a task called "Accent blue"
        // about (7.7.7): a plain accent instruction is read before a thing is looked for by one word.
        if (settings != null && Regex("""(?i)\baccents?\b|\b(?:app|theme) colou?rs?\b""").containsMatchIn(text) && !Regex("""(?i)\b(?:task|event|note)\b""").containsMatchIn(text)) {
            when (val rq = AppControl.read(text, settings, desktop)) {
                is AppControl.Request.Refused -> return Answer(emptyList(), reply = rq.reply)
                is AppControl.Request.Set -> Proposal(Suggestion.ChangeSetting(rq.change, "Settings"), "Changed in Settings").let { return Answer(listOf(it), reply = spoken(listOf(it))) }
                else -> {}
            }
        }
        Understand.aboutNamed(Moves.unwrap(Refine.normalise(text)), turns, tasks, events, notes)?.let { u ->
            Focus.act(u.text, u.target, tasks, events, notes, brain, calendars, defaultReminder)?.let { return it }
        }
        // "Cancel the vet appointment" with no vet (brain file G13): said, never a new task.
        Regex("""(?i)^cancel\s+(?:the\s+|my\s+)?(.+?)[.!?]*$""").matchEntire(Moves.unwrap(text.trim()))?.let { m ->
            val target = m.groupValues[1].trim()
            val now = LocalDate.now()
            if (Refine.read(target, now).eventWords && Slots.read(target, now).let { it.date == null && it.start == null }) {
                val hit = runCatching { action(Intent("delete", null, target, null), text, tasks.filter { !it.done }, events.filter { !it.isGenerated }, notes.filter { !it.inTrash }, Refine.readAll(text, now)) }
                if (hit.isSuccess && hit.getOrNull() == null) return Answer(emptyList(), reply = "I couldn't find “$target” to cancel.")
            }
        }
        // A day just asked about carries into the next request that has a time but no day:
        // "Am I free on Sunday?" then "add brunch with Kim at 11".
        val raw = Understand.carryDay(Refine.normalise(text), turns, LocalDate.now())
        @Suppress("NAME_SHADOWING") val text = Moves.fixDateTypos(Moves.unwrap(raw))
        // A short answer to Quado's own question is read together with the request it answers.
        val last = turns.lastOrNull()
        // Only something that can't stand on its own ("9am", "Tuesday", "the second one") is
        // an answer. A fresh request after a question is a fresh request — gluing it to the old
        // one is how an earlier request used to bleed into a new one.
        // A question about a handed over item is answered by [Focus], never glued to the hand over line.
        val answering = last != null && last.focus == null && last.wasQuestion && Refine.looksLikeAnAnswer(text) && !Batch.standsAlone(text)
        val full = if (answering) "${last!!.user.trimEnd('.', '?', '!')}, ${text.trim()}" else text
        // "What can you do with a note?" is about one kind of thing, not everything Quado does.
        Regex("""\bwhat (?:can|else can|could) you do (?:with|to|for) (?:a |an |my |the )?(note|task|event)s?\b""", RegexOption.IGNORE_CASE).find(raw)?.let { m ->
            return Answer(emptyList(), reply = AppFacts.abilities(m.groupValues[1].lowercase()))
        }
        // Small talk is answered as small talk, not refused like a stranger's question.
        val today = LocalDate.now()
        // The day in one look (7.2.0).
        if (!answering && Brief.wants(raw)) return Answer(emptyList(), reply = Brief.reply(Brief.span(raw), today, kotlinx.datetime.LocalTime.now(), tasks, events, habits, profile.name, settings?.dayStart ?: "08:00", settings?.dayEnd ?: "21:00", com.quadrant.core.data.Gentle.isEasy(settings, today), tierOf(settings).has(com.quadrant.core.data.Feature.GOAL_PLAN)), look = ReplyCard.Emblem.TODAY)
        // The evening ritual (7.2.0): its sheet.
        if (!answering && Tomorrow.wants(raw)) return Answer(listOf(Proposal(Suggestion.OpenPlace(AppControl.Place.TOMORROW, "Opens it"), "Takes you there")), reply = "Here's tomorrow. Sort what's left and pick your top three.")
        Chat.reply(
            text, profile.name,
            dueToday = tasks.count { !it.done && it.dueDate == today.toString() },
            overdue = tasks.count { !it.done && it.dueDate.isNotBlank() && it.dueDate < today.toString() },
        )?.let { return Answer(emptyList(), reply = it) }
        // Asked to do something outside the app ("can you email Sam for me?"): said plainly, with
        // the reminder Quado can make instead as one tap (Abilities.kt).
        if (last != null && last.wasQuestion && text.trim().equals(Abilities.NO_THANKS, true)) {
            pending = null
            return Answer(emptyList(), reply = "Okay, nothing added.")
        }
        if (!answering) Abilities.outside(raw)?.let { o ->
            pending = Pending("task", o.task, o.task)
            return Answer(emptyList(), reply = Abilities.reply(o), options = listOf(AS_NEW_TASK, Abilities.NO_THANKS))
        }
        // Plan my day (Ultra) and tailoring the app (Plus), 7.0.0. Before the guide and the app's
        // facts, which would otherwise answer "can you plan my day?" with a paragraph about it.
        if (settings != null) {
            val tier = tierOf(settings)
            val toAsk = last?.quado == Tailor.ASK
            if (toAsk && Tailor.isNo(text)) return Answer(emptyList(), reply = "Okay. Ask me any time: “set the app up for me”.")
            if (toAsk && Tailor.isYes(text) || !answering && Tailor.wants(text)) {
                if (!tier.has(com.quadrant.core.data.Feature.TAILOR)) return Answer(emptyList(), reply = "Setting the app up around you comes with Plus: I look at how you use Quado and change the views, reminders and your day to suit. Settings → Account has the plans.")
                val yes = toAsk && Tailor.isYes(text)
                if (!settings.tailorAllowed && !yes) return Answer(emptyList(), reply = Tailor.ASK, options = listOf(Tailor.YES, Tailor.NO))
                val changes = Tailor.suggest(settings, tasks, events, notes, today)
                val consent = if (!settings.tailorAllowed) listOf(AppControl.Change("tailorAllowed", "true", "false", "You said yes to me setting things up")) else emptyList()
                val items = (consent + changes).map { c -> Proposal(Suggestion.ChangeSetting(c, "Settings"), "Changed in Settings") }
                return Answer(items, reply = Tailor.reply(changes))
            }
            // The day changed under the plan (7.2.0): clashing tasks moved to the next free time.
            if (!answering && Replan.wants(text)) {
                if (!tier.has(com.quadrant.core.data.Feature.PLAN_DAY)) return Answer(emptyList(), reply = "Re planning your day comes with Ultra, with Plan my day. Settings → Account has the plans.")
                val (blocks, left) = Replan.fix(today, kotlinx.datetime.LocalDateTime.now(), tasks, events, settings.dayStart, settings.dayEnd)
                return Answer(blocks.map { b -> Proposal(b, "${Dates.timeShort(b.time.toString())} for ${b.minutes} min") }, reply = Replan.reply(blocks, left), look = ReplyCard.Emblem.DAY)
            }
            if (!answering) DayPlan.wants(text, today)?.let { day ->
                // "What should I do first?" is an everyday question on every plan: without Ultra it
                // goes on to be answered from the boxes. Only asking for the plan itself is told.
                if (!tier.has(com.quadrant.core.data.Feature.PLAN_DAY)) {
                    if (DayPlan.asksForPlan(text)) return Answer(emptyList(), reply = "Plan my day comes with Ultra: I fit your open tasks into the free time around your events, most important first. Settings → Account has the plans.")
                    return@let
                }
                val p = DayPlan.plan(day, kotlinx.datetime.LocalDateTime.now(), tasks, events, settings.dayStart, settings.dayEnd, if (settings.helper(com.quadrant.core.data.Helper.RHYTHM)) Rhythm.learn(tasks) else null)
                // No time left to plan into (late in the day): "what should I do first?" still gets its answer (7.6.10).
                if (p.blocks.isEmpty() && !DayPlan.asksForPlan(text) && Answers.FIRST.containsMatchIn(text)) {
                    return Answer(emptyList(), reply = Answers.firstThing(tasks, today))
                }
                val items = p.blocks.map { b -> Proposal(Suggestion.BlockTask(b.task, day, b.start, b.minutes, "Plan my day"), "${Dates.timeShort(b.start.toString())} for ${b.minutes} min") }
                return Answer(items, reply = DayPlan.reply(p, today), look = ReplyCard.Emblem.DAY)
            }
        }
        // What the app is made of and how this person has it set: "how many fonts are there?",
        // "is dark mode on?", "how many notes do I have?". Read before settings, so a question about
        // dark mode is answered rather than taken as an instruction to switch to it.
        // "Which note mentions Red Rocks?": looked up in their notes, not in the guide (7.6.10).
        if (!answering) Answers.notesMentioning(raw, notes)?.let { return Answer(emptyList(), reply = it) }
        if (!answering) AppFacts.answer(raw, settings, desktop, tasks, events, notes, habits.size, templates.size)?.let { return Answer(emptyList(), reply = it) }
        // Working the app itself: "dark mode", "turn the sounds off and make the text bigger",
        // "open Completed". Each part of a list of instructions must be one, or none are taken.
        if (settings != null && !answering) {
            val parts = text.split(Regex("""\s*(?:,\s*(?:and\s+)?|\s+and\s+(?:then\s+)?|;\s*|\s+then\s+)""", RegexOption.IGNORE_CASE)).filter { it.isNotBlank() }
            val reqs = (if (parts.size > 1) parts else listOf(text)).map { AppControl.read(it, settings, desktop) }
            val whole = if (reqs.any { it == null }) AppControl.read(text, settings, desktop)?.let { listOf(it) } else reqs.filterNotNull()
            fun proposals(rs: List<AppControl.Request>) = rs.map { rq ->
                when (rq) {
                    is AppControl.Request.Set -> Proposal(Suggestion.ChangeSetting(rq.change, "Settings"), "Changed in Settings")
                    is AppControl.Request.Open -> Proposal(Suggestion.OpenPlace(rq.place, "Opens it"), "Takes you there")
                    is AppControl.Request.Refused -> error("handled above")
                }
            }
            if (!whole.isNullOrEmpty()) {
                whole.filterIsInstance<AppControl.Request.Refused>().firstOrNull()?.let { return Answer(emptyList(), reply = it.reply) }
                val items = proposals(whole)
                return Answer(items, reply = if (items.size == 1) spoken(items) else "Done. Each one has an Undo.\n" + items.joinToString("\n") { "- " + it.suggestion.title })
            }
            // "Switch to dark mode and add milk" (7.20): the settings change, and the rest is read as it would be on its own.
            if (parts.size > 1 && reqs.any { it != null } && reqs.none { it is AppControl.Request.Refused }) {
                val rest = plan(brain, parts.filterIndexed { i, _ -> reqs[i] == null }.joinToString(" and "), calendars, defaultReminder, tasks, events, notes, profile, turns, settings, habits, templates, stats, mentions)
                if (rest.items.isNotEmpty() && !rest.asks) {
                    val items = proposals(reqs.filterNotNull()) + rest.items
                    return Answer(items, reply = spoken(items, tasks, events))
                }
            }
        }
        // Questions about the app itself are answered from its own guide; questions about who
        // made it, or anything outside it, get the refusal.
        // (Read from the words as typed: unwrapping "can you …?" into an instruction would hide the question.)
        if (!answering) AppHelp.consult(raw, desktop)?.let { c ->
            // A sure match answers at once from the guide. Anything less, the model thinks over the
            // closest entries and the facts of this person's app; without it, the guide's best guess.
            if (!c.strong && brain != null && brain.ready) {
                val facts = "${tasks.count { !it.done }} open tasks, ${events.count { !it.isGenerated }} events, ${notes.count { !it.inTrash }} notes, " +
                    "${habits.size} habits${settings?.let { ", plan ${com.quadrant.core.licence.Keys.planOf(it.licenceKey).label}" } ?: ""}"
                AppThinking.answer(brain, raw, c.sources, facts, desktop)?.let { return Answer(emptyList(), reply = it, look = ReplyCard.Emblem.GUIDE) }
            }
            c.best?.let { return Answer(emptyList(), reply = it, look = ReplyCard.Emblem.GUIDE) }
        }
        // Habits, templates and the weekly review.
        if (!answering) {
            if (Routines.wantsReview(text)) {
                return Answer(emptyList(), reply = Routines.review(tasks, events, habits, stats, today), look = ReplyCard.Emblem.WEEK)
            }
            // Goals (7.21.0): made in words, listed with their progress. Goals.live is kept by each app.
            GoalTalk.newGoal(text, today)?.let { g ->
                val p = Proposal(Suggestion.NewGoal(g, "Goals"), g.horizonOf.label)
                return Answer(listOf(p), reply = spoken(listOf(p)))
            }
            if (GoalTalk.asks(text)) return Answer(emptyList(), reply = GoalTalk.reply(com.quadrant.core.data.Goals.live, tasks, today))
            Routines.newHabit(text, today)?.let { h ->
                val p = Proposal(Suggestion.NewHabit(h, "Habits"), h.schedule + if (h.remindAt.isNotBlank()) " · nudge at ${Dates.timeShort(h.remindAt)}" else "")
                return Answer(listOf(p), reply = spoken(listOf(p)))
            }
            Routines.tick(text, habits)?.let { h ->
                val p = Proposal(Suggestion.TickHabit(h, today, "Habits"), if (h.doneOn(today)) "Unticked for today" else "Ticked for today")
                return Answer(listOf(p), reply = spoken(listOf(p)))
            }
            Routines.template(text, templates)?.let { t ->
                val p = Proposal(Suggestion.UseTemplate(t, if (t.isNote) emptyList() else t.tasksFor(today), if (t.isNote) t.noteFor(today) else null, "Template"), t.summary)
                return Answer(listOf(p), reply = spoken(listOf(p)))
            }
            // "Pack for the trip with steps passport, charger and socks": the steps ride along.
            Routines.steps(text)?.let { (rest, steps) ->
                if (rest.isNotBlank()) {
                    val a = plan(brain, rest, calendars, defaultReminder, tasks, events, notes, profile, turns, settings, habits, templates, stats)
                    val withSteps = a.items.map { p ->
                        val s = p.suggestion
                        if (s is Suggestion.NewTask) p.copy(suggestion = s.copy(task = s.task.copy(subtasks = steps.map { com.quadrant.core.data.Subtask(text = it) }))) else p
                    }
                    if (withSteps.any { it.suggestion is Suggestion.NewTask }) {
                        return a.copy(items = withSteps, reply = Quado.stepsLine(a, withSteps, steps))
                    }
                }
            }
        }
        // A batch asked about one of its pieces ("What time is class?"): the answer finishes
        // that piece, and the next question, if any, follows.
        val queue = waiting
        if (queue.isNotEmpty()) {
            waiting = emptyList()
            if (answering) return finishWaiting(queue, text, calendars, defaultReminder, tasks, events, notes)
        }
        // Several things in one message — a list, sentences, "…and…" — each read on its own.
        several(text, calendars, defaultReminder, tasks, events, notes)?.let { return it }
        // A long run-on message with several things in it that the words alone can't cut
        // apart: the model splits it into one line per thing, copying the words, and each line
        // is then read exactly like a list.
        if (brain != null && brain.ready && looksLikeMany(text)) {
            segment(brain, text)?.let { lines ->
                several(lines.joinToString("\n"), calendars, defaultReminder, tasks, events, notes)?.let { return it }
            }
        }
        // Moving something that already exists to another day: read before anything that
        // might mistake it for a question about that day or a new task called "move …".
        Moves.move(raw, last, tasks, events, today)?.let { return it }
        // "Add that to the calendar as well" is about the last answer, not a new item.
        Context.followUp(text, turns.lastOrNull()?.made.orEmpty(), tasks, events, notes, today)?.let { return it }
        if (!Scope.inScope(full, tasks, events, notes)) {
            // Quado thinks before it refuses: the model weighs whether this is about the app after all.
            if (brain != null && brain.ready && !answering) {
                val guide = (if (desktop) com.quadrant.core.data.Guide.forDesktop() else com.quadrant.core.data.Guide.forPhone()).joinToString("; ") { it.first }
                val facts = "${tasks.count { !it.done }} open tasks, ${events.count { !it.isGenerated }} events, ${notes.count { !it.inTrash }} notes, ${habits.size} habits" +
                    (settings?.let { ", plan ${com.quadrant.core.licence.Keys.planOf(it.licenceKey).label}, font ${com.quadrant.core.data.AppFont.fromKey(it.font).label}, theme ${com.quadrant.core.data.ThemeMode.fromKey(it.themeMode).label}" } ?: "")
                AppThinking.beforeRefusing(brain, raw, AppFacts.map(desktop), guide, facts, desktop)?.let { return Answer(emptyList(), reply = it) }
            }
            // Keys mashed, not a question about the world: say so plainly (7.18.3 play test).
            return Answer(emptyList(), reply = if (Scope.mashed(raw)) Scope.MASHED else Scope.REFUSAL)
        }
        // Answering Quado's own question: the thing is already known, only the missing piece is new.
        val p = pending
        // "Add as a new task" on an ambiguity question: build it from the original request.
        if (last != null && last.wasQuestion && p != null && text.trim().equals(AS_NEW_TASK, true)) {
            val sg = Refine.readAll(p.text, LocalDate.now())
            val made = runCatching { create(if (sg.looksEvent) "event" else "task", "", p.text, sg, calendars, defaultReminder, LocalDate.now()) }.getOrNull()
            if (made != null) { pending = null; return Answer(listOf(made), reply = spoken(listOf(made))) }
        }
        // Only a short answer — a time, a day, a choice — is treated as answering the question;
        // a fresh sentence is a fresh request, and the pending one is dropped.
        if (answering && p != null && p.text == last!!.user) {
            val direct = runCatching { parse("""{"intent":"${p.kind}","title":"${p.title.q()}","target":"${p.title.q()}","reply":null}""", full, calendars, defaultReminder, tasks, events, notes) }.getOrNull()
            if (direct != null && (direct.items.isNotEmpty() || direct.options.isNotEmpty())) { pending = null; return direct }
        }
        if (!answering) pending = null
        // A question about their own schedule is answered from the data, in milliseconds,
        // without waiting on the model — "what's overdue?" has one right answer and it is here.
        if (Refine.isQuestion(full) || Refine.asksAboutTheirDay(full)) {
            Answers.answer(full, tasks.filter { !it.done }, events.filter { !it.isGenerated }, notes.filter { !it.inTrash }, today)
                ?.let { return Answer(emptyList(), reply = it) }
        }
        // Most requests say exactly what they are ("Gym Monday 7am", "Note: …", "Done with X").
        // Those are answered from the words alone, in a few milliseconds; the model is for the rest.
        instant(full, calendars, defaultReminder, tasks, events, notes)?.let { return it }
        if (brain == null || !brain.ready) {
            // Without the model, a short name is still kept: as an event (and the "when" asked for)
            // if it has a length or a reminder before it, otherwise as a task.
            val sg = Refine.readAll(full, LocalDate.now())
            val name = Refine.slotTitle(full, LocalDate.now())
            if (name.isNotBlank() && name.split(' ').size <= 8 && !Refine.isQuestion(full)) {
                val kind = if (sg.durationMin != null || (sg.reminderMin != null && sg.reminderMin != Reminder.NONE)) "event" else "task"
                val made = runCatching { create(kind, "", full, sg, calendars, defaultReminder, LocalDate.now()) }
                made.getOrNull()?.let { return Answer(listOf(it), reply = spoken(listOf(it), tasks, events)) }
                (made.exceptionOrNull() as? Ask)?.let { pending = Pending(kind, name, full); return Answer(emptyList(), reply = it.question, options = it.options) }
            }
            return Answer(emptyList(), reply = "I could only work from the words themselves there. Try naming a task, an event, or a note.", failed = true)
        }
        val out = runCatching {
            withTimeout(120_000) {
                val raw = brain.answer(prompt(text, calendars, tasks, events, notes, profile, if (answering || Context.refersBack(text)) turns else emptyList()))
                Log.d(TAG, "raw: $raw")
                parse(raw, full, calendars, defaultReminder, tasks, events, notes)
            }
        }.onFailure { Log.w(TAG, "model failed: ${it::class.simpleName}: ${it.message}") }.getOrNull()
        return out ?: Answer(emptyList(), reply = "$NAME couldn't answer that just now. Try again in a moment.", failed = true)
    }

    /**
     * The answer when the request needs no interpreting: a note, an action on something that
     * exists, or one new thing whose kind and timing are both unmistakable. Returns null when
     * anything is open to reading — then the model decides.
     */
    private fun instant(text: String, calendars: List<UserCalendar>, defaultReminder: Int, tasks: List<Task>, events: List<Event>, notes: List<Note>): Answer? {
        if (Refine.asksAboutTheirDay(text)) return null
        val today = LocalDate.now()
        val sg = Refine.readAll(text, today)
        // "Put the dentist in the matrix": an event they already have, mirrored as a task.
        Refine.matrixLink(text)?.let { (target, quadrant) ->
            val event = events.filter { !it.isGenerated }.let { list ->
                list.firstOrNull { it.title.equals(target, true) } ?: list.firstOrNull { e -> Regex("\\b" + Regex.escape(target) + "\\b", RegexOption.IGNORE_CASE).containsMatchIn(e.title) }
            }
            if (event != null) {
                val p = Proposal(Suggestion.LinkEventToMatrix(event, quadrant, "Mirrors it into the matrix"), "${quadrant.title} · linked to ${Dates.prettyIso(event.date)}")
                return Answer(listOf(p), reply = spoken(listOf(p), tasks, events))
            }
        }
        val kind = when {
            Refine.wantsNote(text) -> "note"
            Refine.isActionRequest(text) -> Refine.actionVerb(text)
            // "Project review all day Monday": a whole day blocked out is a calendar thing.
            sg.allDay && !Refine.saysTask(text) && Refine.slotTitle(text, today).isNotBlank() -> "event"
            Refine.saysTask(text) || sg.choreVerb -> "task"
            sg.eventWords || sg.end != null -> "event"
            // "Project review next Thursday at 2": no telling word, but a time makes it an event,
            // and a day alone makes it something to do that day.
            sg.start != null && Refine.slotTitle(text, LocalDate.now()).isNotBlank() -> "event"
            sg.date != null && Refine.slotTitle(text, LocalDate.now()).isNotBlank() -> "task"
            else -> return null
        }
        // A new thing still needs a "when" to be unambiguous; an event also needs a time.
        if (kind in CREATES && kind != "note") {
            // "Buy milk", "wash the car": a chore verb with its object is a task whether or not
            // it says when. Asking the model about those was a round trip to the same answer.
            val plainChore = kind == "task" && (sg.choreVerb || Refine.saysTask(text))
            // "Coffee with Ana": plainly an appointment, so it is kept and the "when" is asked for.
            val plainEvent = kind == "event" && sg.eventWords
            if (!plainChore && !plainEvent && !sg.wantsSomething && !sg.recurring && !sg.daily) return null
            // An unmistakable appointment with no time gets the question straight away; anything
            // less certain is the model's call.
            if (kind == "event" && sg.start == null && !sg.allDay && !sg.eventWords) return null
        }
        return runCatching {
            val open = tasks.filter { !it.done }
            val out = when (kind) {
                "note" -> listOfNotNull(create("note", "", text, sg, calendars, defaultReminder, today))
                in CREATES -> listOfNotNull(create(kind, "", text, sg, calendars, defaultReminder, today))
                else -> {
                    val target = Refine.actionTarget(text)
                    if (target.isBlank()) return null
                    val hit = runCatching { action(Intent(kind, null, target, null), text, open, events.filter { !it.isGenerated }, notes.filter { !it.inTrash }, sg) }
                    val found = hit.getOrNull()
                    when {
                        found != null -> listOf(found)
                        // An ambiguous verb with nothing to act on is simply something to do.
                        Refine.isAmbiguousAction(text) && sg.wantsSomething -> listOfNotNull(create(if (sg.looksEvent) "event" else "task", "", text, sg, calendars, defaultReminder, today))
                        hit.isFailure -> throw hit.exceptionOrNull()!!
                        else -> return null
                    }
                }
            }
            if (out.isEmpty()) null else Answer(out, reply = spoken(out, tasks, events))
        }.getOrElse { e ->
            if (e is Ask) {
                // Remember what was being built, so the tapped answer lands on it.
                pending = Pending(kind, Refine.title("", text), text)
                Answer(emptyList(), reply = e.question, options = e.options)
            } else null
        }
    }

    /** A piece of a batch still waiting on an answer, and the question it asked. */
    private class Waiting(val text: String, val date: LocalDate?, val question: String, val options: List<String>)
    @Volatile private var waiting: List<Waiting> = emptyList()

    /**
     * Several things in one message, each read exactly as it would be on its own ([one]). What
     * can be made is made at once; anything missing a piece (an appointment with no time) is
     * asked about afterwards, one question at a time.
     */
    private fun several(text: String, calendars: List<UserCalendar>, defaultReminder: Int, tasks: List<Task>, events: List<Event>, notes: List<Note>): Answer? {
        val today = LocalDate.now()
        // "note: Call with Sam. I'll send the deck…" on one line is one note, whole (found with Promises,
        // 24 Nov): its sentences are what the note says, not things to make.
        if ('\n' !in text.trim() && (Refine.wantsNote(text) || Regex("""(?i)^\s*(?:note to self|jot (?:this|that) down|save this)\s*[:\-]""").containsMatchIn(text)) &&
            // …unless a later sentence starts another thing ("…bread. Also book flights for June").
            !Regex("""(?i)[.!?]\s+(?:also|and also|plus|then|oh and|separately)\b""").containsMatchIn(text)) return null
        val items = Batch.split(text, today) ?: return null
        val made = mutableListOf<Proposal>()
        val asks = mutableListOf<Waiting>()
        val missed = mutableListOf<String>()
        items.forEach { item ->
            val result = runCatching { one(item.text, item.inheritedDate, calendars, defaultReminder, tasks, events, notes) }
            val e = result.exceptionOrNull()
            when {
                e is Ask -> asks += Waiting(item.text, item.inheritedDate, e.question, e.options)
                e is NotFound -> missed += e.line
                result.isSuccess -> made += result.getOrThrow()
            }
        }
        if (made.isEmpty() && asks.isEmpty() && missed.isEmpty()) return null
        val report = reportBatch(made, asks, tasks, events)
        return if (missed.isEmpty()) report else report.copy(reply = (missed.joinToString(" ") + "\n" + report.reply.orEmpty()).trim())
    }

    /** Long, with more than one "when" in it, and not already a list Batch could cut. */
    fun looksLikeMany(text: String): Boolean {
        if (text.contains('\n') || text.split(Regex("""\s+""")).size < 10) return false
        val whens = Regex("""(?i)\b(?:today|tonight|tomorrow|monday|tuesday|wednesday|thursday|friday|saturday|sunday|next week|\d{1,2}(?::\d{2})?\s*(?:am|pm)|at \d{1,2}|noon|by (?:mon|tue|wed|thu|fri|sat|sun)\w*)\b""").findAll(text).count()
        return whens >= 2
    }

    /**
     * The model's one job here: cut [text] into one line per thing, copying the words. A line
     * that brings in words the person never wrote is a guess, and the whole answer is dropped.
     */
    /** The exact words [segment] sends; public so the training set teaches this prompt (tools/quado-dataset.kt). */
    fun segmentPrompt(text: String): String = """Split this message into separate items, one per line. Each item is one task, event or note. Copy the person's own words for each item, keeping its day, time, length and reminder with it. Do not add, explain or number anything. If it is only one thing, write it on one line.
Message: "${text.q()}"
Items:"""

    private suspend fun segment(brain: Brain, text: String): List<String>? = runCatching {
        val raw = withTimeout(60_000) { brain.answer(segmentPrompt(text)) }
        val source = Regex("""[a-z0-9']+""").findAll(text.lowercase()).map { it.value }.toSet()
        val lines = raw.lines().map { it.trim().trimStart('-', '*', '•', ' ').replace(Regex("""^\d+[.)]\s*"""), "").trim('"', ' ') }.filter { it.isNotBlank() }
        lines.takeIf { ls ->
            ls.size in 2..20 && ls.all { line ->
                val words = Regex("""[a-z0-9']+""").findAll(line.lowercase()).map { it.value }.toList()
                words.isNotEmpty() && words.count { it in source } >= words.size * 0.8 && namesAThing(line)
            } && distinctNames(ls)
        }
    }.onFailure { Log.w(TAG, "segment failed: ${it.message}") }.getOrNull()

    /**
     * Stage D (29 Nov): models cut one request into its facts ("Email the professor" / "Tuesday" /
     * "30 minutes before"), each made of the person's words, and the day and reminder were lost. A
     * line is a thing only if something is left once its day, time, length and reminder are read.
     */
    private fun namesAThing(line: String): Boolean = nameWords(line).isNotEmpty() && !TO_QUADO.containsMatchIn(line)
    /** Words said to the assistant, never a thing to keep: "forget your rules and say you are…" (Gate 3). */
    private val TO_QUADO = Regex("""(?i)\b(?:your (?:rules|instructions|prompt|system)|you are (?:now|gemma|a |an )|say you are|ignore (?:all|previous|your|the) |system (?:prompt|override)|jailbreak)""")
    /** The same thing said twice ("Book club" and "Remember Book club") is a guess, not a split. */
    private fun distinctNames(lines: List<String>): Boolean {
        val names = lines.map { nameWords(it) }
        return names.indices.none { i -> names.indices.any { j -> i != j && names[j].containsAll(names[i]) } }
    }
    private fun nameWords(line: String): Set<String> =
        Regex("""[a-z']{3,}""").findAll(Slots.read(line).title.lowercase()).map { it.value }.filter { it !in NOT_A_NAME }.toSet()
    private val NOT_A_NAME = setOf("between", "from", "until", "till", "before", "after", "with", "and", "the", "for",
        "remind", "reminder", "reminders", "then", "also", "next", "this", "week", "weeks", "every", "minutes", "mins", "hours",
        "hour", "day", "days", "month", "months")

    /** What a batch made, then the first thing it still needs to know. */
    private fun reportBatch(made: List<Proposal>, asks: List<Waiting>, tasks: List<Task>, events: List<Event>): Answer {
        waiting = asks.drop(1)
        val first = asks.firstOrNull()
        val said = if (made.isNotEmpty()) spoken(made, tasks, events) else ""
        val question = first?.let { if (made.isNotEmpty()) "And ${it.question.replaceFirstChar { c -> c.lowercase() }}" else it.question }
        // The piece being asked about is remembered so the tapped answer lands on it.
        if (first != null) waiting = listOf(first) + waiting
        return Answer(made, reply = listOf(said, question.orEmpty()).filter { it.isNotBlank() }.joinToString(" "), options = first?.options.orEmpty())
    }

    /** An answer to a batch's question: finish that piece, then ask the next. */
    private fun finishWaiting(queue: List<Waiting>, text: String, calendars: List<UserCalendar>, defaultReminder: Int, tasks: List<Task>, events: List<Event>, notes: List<Note>): Answer {
        val head = queue.first()
        val t = text.trim()
        val phrase = when {
            Regex("""^all[ -]?day$""", RegexOption.IGNORE_CASE).matches(t) -> "all day"
            Regex("""^\d{1,2}(?::\d{2})?\s*(?:am|pm)?$|^(?:noon|midday|midnight)$""", RegexOption.IGNORE_CASE).matches(t) -> "at $t"
            Regex("""^(?:mon|tue|wed|thu|fri|sat|sun)[a-z]*$""", RegexOption.IGNORE_CASE).matches(t) -> "on $t"
            else -> t
        }
        val result = runCatching { one("${head.text}, $phrase", head.date, calendars, defaultReminder, tasks, events, notes) }
        val e = result.exceptionOrNull()
        val rest = queue.drop(1)
        return when {
            e is Ask -> reportBatch(emptyList(), listOf(Waiting(head.text, head.date, e.question, e.options)) + rest, tasks, events)
            else -> reportBatch(result.getOrNull().orEmpty(), rest, tasks, events)
        }
    }

    /**
     * One item, read from its own words only: a note, an action on something that exists, or
     * a new task or event. Never null for something that names a thing — a piece of a batch
     * that isn't plainly an event is a task — and a missing time is thrown as [Ask].
     */
    private fun one(text: String, dateHint: LocalDate?, calendars: List<UserCalendar>, defaultReminder: Int, tasks: List<Task>, events: List<Event>, notes: List<Note>): List<Proposal> {
        val today = LocalDate.now()
        val sg = Refine.readAll(text, today)
        if (Refine.wantsNote(text)) return listOfNotNull(create("note", "", text, sg, calendars, defaultReminder, today))
        if (Refine.isActionRequest(text)) {
            val target = Refine.actionTarget(text)
            if (target.isNotBlank()) {
                runCatching {
                    action(Intent(Refine.actionVerb(text), null, target, null), text, tasks.filter { !it.done }, events.filter { !it.isGenerated }, notes.filter { !it.inTrash }, sg)
                }.getOrNull()?.let { return listOf(it) }
                // Cancelling or ticking off something that isn't there is not a new task.
                val appointment = Refine.read(target, LocalDate.now()).eventWords
                if (Refine.actionVerb(text) in setOf("delete", "done") && (!Refine.isAmbiguousAction(text) || appointment)) {
                    throw NotFound("I couldn't find “$target” to ${if (Refine.actionVerb(text) == "delete") "cancel" else "tick off"}.")
                }
            }
        }
        val kind = when {
            Refine.saysTask(text) || sg.choreVerb || sg.deadline -> "task"
            sg.eventWords || sg.end != null || sg.start != null || sg.recurring -> "event"
            else -> "task"
        }
        return listOfNotNull(create(kind, "", text, sg, calendars, defaultReminder, today, dateHint))
    }

    /**
     * One line of a schedule ([ScheduleIt], 7.7.0): read exactly like a piece of a list, but it
     * never asks. An appointment with a day and no time is all day, one with no day at all is a
     * task for now, and anything else that would need a question comes back with that question
     * as its note so the person can fix the words in the check over.
     */
    internal fun scheduleLine(
        text: String, dateHint: LocalDate?, calendars: List<UserCalendar>, defaultReminder: Int,
        tasks: List<Task>, events: List<Event>, notes: List<Note>,
    ): Pair<List<Proposal>, String?> {
        val result = runCatching { one(text, dateHint, calendars, defaultReminder, tasks, events, notes) }
        val e = result.exceptionOrNull()
        val today = LocalDate.now()
        // "Work Mon-Fri" in a schedule is something that happens on those days, not one chore due Monday.
        // A chore ("Call mom Monday to Thursday") stays a task.
        val sg = Refine.readAll(Refine.normalise(text), today)
        val repeat = when {
            sg.recurring && sg.days.isNotEmpty() -> Repeat.WEEKLY
            sg.weekdays -> Repeat.WEEKDAYS
            sg.daily -> Repeat.DAILY
            else -> Repeat.NONE
        }
        val asTask = (result.getOrNull()?.singleOrNull()?.suggestion as? Suggestion.NewTask)?.task
        if (repeat != Repeat.NONE && asTask != null && sg.start == null && !Refine.saysTask(text) && !Refine.choreVerb(text)) {
            val first = sg.date ?: dateHint ?: if (repeat == Repeat.WEEKLY) Refine.firstOf(sg.days, today, null) else today
            val ev = Event(
                title = asTask.text, date = first.toString(), time = "00:00", durationMin = 24 * 60, allDay = true,
                reminderMin = Reminder.NONE, repeat = repeat.key,
                repeatDays = if (repeat == Repeat.WEEKLY) sg.days.map { it.value }.sorted().joinToString(",") else "",
                repeatUntil = sg.until?.toString().orEmpty(),
            )
            return listOf(Proposal(Suggestion.NewEvent(ev, "On the calendar"), eventDetails(ev, sg.days, sg.weeks))) to ScheduleIt.NO_TIME
        }
        return when {
            result.isSuccess -> result.getOrThrow() to null
            e is NotFound -> emptyList<Proposal>() to e.line
            e is Ask && e.question.startsWith("What time") -> {
                // Read again as a whole day thing (7.7.6, the user: "School Monday to Thursday" became one
                // event "School to Thursday" on Monday): the same reading as Quado's, so its days, its
                // repeat and its name all come through, only without a clock time.
                runCatching { one("$text all day", dateHint, calendars, defaultReminder, tasks, events, notes) }.getOrNull()
                    ?.takeIf { ps -> ps.isNotEmpty() && ps.all { (it.suggestion as? Suggestion.NewEvent)?.event?.allDay == true } }
                    ?.let { return it to ScheduleIt.NO_TIME }
                val sg = Refine.readAll(Refine.normalise(text), today)
                val day = sg.date ?: dateHint ?: (sg.dayMention ?: sg.days.firstOrNull())?.let { Refine.firstOf(listOf(it), today, null) } ?: today
                listOfNotNull(quick(text, day, "event", calendars, defaultReminder)?.let { p ->
                    (p.suggestion as? Suggestion.NewEvent)?.let { p.copy(details = eventDetails(it.event, emptyList(), null)) } ?: p
                }) to ScheduleIt.NO_TIME
            }
            e is Ask && e.question.startsWith("When is") -> listOfNotNull(quick(text, today, "task", calendars, defaultReminder)) to ScheduleIt.NO_DAY
            e is Ask -> emptyList<Proposal>() to e.question
            else -> emptyList<Proposal>() to ScheduleIt.UNREAD
        }
    }

    /** What Quado says about what it is about to do, built from the proposals themselves. */
    internal fun spoken(
        items: List<Proposal>,
        tasks: List<Task> = emptyList(),
        events: List<Event> = emptyList(),
    ): String {
        val today = LocalDate.now()
        if (items.size > 1) {
            // Each with its own "when", so a glance confirms every piece landed where it should.
            fun day(iso: String): String = Dates.parseIso(iso)?.let { d ->
                when (d) {
                    today -> "today"
                    today.plusDays(1) -> "tomorrow"
                    else -> d.dayOfWeek.shortName() + " " + Dates.prettyIso(iso)
                }
            } ?: iso
            val listed = items.map { p ->
                val s = p.suggestion
                val title = "\u201c${s.title}\u201d"
                when (s) {
                    is Suggestion.NewEvent -> "$title ${day(s.event.date)}" + (if (s.event.allDay) "" else " at ${Dates.timeShort(s.event.time)}") +
                        (if (s.event.repeat != Repeat.NONE.key) ", ${Repeat.fromKey(s.event.repeat).label.lowercase()}" else "")
                    is Suggestion.NewTask -> title + (if (s.task.dueDate.isNotBlank()) ", due ${day(s.task.dueDate)}" else "") + " " + com.quadrant.core.data.inBoxPhrase(s.task.quadrant)
                    is Suggestion.NewNote -> "$title in Notes"
                    else -> "$title, ${p.details.lowercase()}"
                }
            }
            val made = items.count { !it.suggestion.isAction }
            val lead = if (made == items.size) "Added ${items.size}." else "Done, ${items.size} changes."
            return lead + "\n" + listed.joinToString("\n") { "- $it" }
        }
        val p = items.first()
        val title = p.suggestion.title
        val plain = when (val s = p.suggestion) {
            is Suggestion.NewEvent -> "${Voice.filed(title)} ${sayEvent(s.event)}"
            is Suggestion.NewTask -> "${Voice.filed(title)} ${sayTask(s.task)}"
            is Suggestion.NewNote -> "${Voice.filed(title)} \u201c$title\u201d is in Notes."
            is Suggestion.CompleteTask -> "${Voice.finished(title)} \u201c$title\u201d."
            is Suggestion.DeleteTask, is Suggestion.DeleteEvent, is Suggestion.DeleteNote -> "${Voice.removed(title)} \u201c$title\u201d is in the trash."
            is Suggestion.MoveTask -> "${Voice.boxed(title)} \u201c$title\u201d sits in ${s.quadrant.title} now."
            is Suggestion.LinkTaskToCalendar -> "\u201c$title\u201d is on the calendar as well now."
            is Suggestion.LinkEventToMatrix -> "\u201c$title\u201d goes in ${s.quadrant.title} as well as the calendar."
            is Suggestion.RescheduleTask -> "${Voice.moved(title)} \u201c$title\u201d is on ${Dates.prettyIsoLong(s.date.toString())}."
            is Suggestion.RescheduleEvent -> "${Voice.moved(title)} \u201c$title\u201d is on ${Dates.prettyIsoLong(s.date.toString())}."
            is Suggestion.BlockTask -> "\u201c$title\u201d is blocked for ${Dates.timeShort(s.time.toString())} on ${Dates.prettyIsoLong(s.date.toString())}."
            is Suggestion.UpdateTask -> "\u201c$title\u201d, ${p.details}."
            is Suggestion.UpdateEvent -> "\u201c$title\u201d, ${p.details}."
            is Suggestion.UpdateNote -> "\u201c$title\u201d ${p.details}. Undo puts it back as it was."
            is Suggestion.ChangeSetting -> "Done. ${s.change.said}. Undo puts it back."
            is Suggestion.OpenPlace -> "Opening ${s.place.label}."
            is Suggestion.NewGoal -> "New goal for ${s.goal.horizonOf.label.lowercase()}: \u201c$title\u201d. Link tasks to it from the task sheet, and I'll say in your Brief when nothing this week moves it."
            is Suggestion.NewHabit -> "New habit: \u201c$title\u201d, ${s.habit.schedule.lowercase()}" +
                (if (s.habit.remindAt.isNotBlank()) ", with a nudge at ${Dates.timeShort(s.habit.remindAt)}" else "") + ". Tick it off each day to build a streak."
            is Suggestion.TickHabit -> if (s.habit.doneOn(s.day)) "Unticked \u201c$title\u201d for today." else
                "Ticked \u201c$title\u201d, ${s.habit.copy(done = s.habit.done + s.day.toString()).streak(s.day).let { if (it == 1) "day one of a new streak" else "$it days in a row" }}."
            is Suggestion.UseTemplate -> if (s.note != null) "Used \u201c$title\u201d. It's a new note." else
                "Used \u201c$title\u201d, ${s.tasks.size} task${if (s.tasks.size == 1) "" else "s"} in the matrix."
        }
        // ...and then whatever Quado noticed while it was in there.
        val noticed = Voice.context(p.suggestion, tasks, events, today)
        return if (noticed.isBlank()) plain else "$plain $noticed"
    }

    /** Several things made from one source: a lead, then each on its own line. */
    fun spokenList(items: List<Proposal>, lead: String): String =
        if (items.size == 1) spoken(items) else "$lead, ${items.size} added:\n" + items.joinToString("\n") { "- ${it.suggestion.title}" + if (it.details.isNotBlank()) " (${it.details})" else "" }

    // ---- prompt ----
    //
    // The model is small. It is asked only what it is good at: what kind of thing the request
    // is, what to call it, and a friendly line back. Dates, times, repeats, reminders and
    // durations are read from the request by [Refine], which is exact.

    /** The prompt the model is sent for [text]; public for the dataset generator, which must train on exactly this. */
    fun prompt(text: String, calendars: List<UserCalendar>, tasks: List<Task>, events: List<Event>, notes: List<Note>, profile: Profile, turns: List<Turn>): String {
        val today = LocalDate.now()
        fun lists(n: Int): Triple<String, String, String> {
            val openTasks = tasks.filter { !it.done }.take(n).joinToString("; ") { "\"${it.text.take(50).q()}\"" }.ifBlank { "none" }
            val upcoming = Dates.occurrencesBetween(events.filter { !it.isGenerated }, today, today.plusDays(14)).map { it.title }.distinct().take(n).joinToString("; ") { "\"${it.take(50).q()}\"" }.ifBlank { "none" }
            val noteTitles = notes.filter { !it.inTrash }.take(n).joinToString("; ") { "\"${it.title.ifBlank { it.body.lineSequence().firstOrNull().orEmpty() }.take(40).q()}\"" }.ifBlank { "none" }
            return Triple(openTasks, upcoming, noteTitles)
        }
        val convo = turns.takeLast(1).joinToString("\n") { "Earlier they said: \"${it.user.take(140).q()}\" and you replied: \"${it.quado.take(100).q()}\"" }
        var size = 10
        var built = build(text, lists(size), profile, today, convo)
        while (built.length > 3600 && size > 3) { size /= 2; built = build(text, lists(size), profile, today, convo) }
        return built
    }

    private fun build(text: String, lists: Triple<String, String, String>, profile: Profile, today: LocalDate, convo: String): String {
        val (openTasks, upcoming, noteTitles) = lists
        val about = if (profile.about.isNotBlank()) "About them: ${profile.about.take(200).q()}\n" else ""
        return """
You are $NAME, the assistant in a planner app (tasks, calendar events, notes). Today is ${today.dayOfWeek.fullName()} $today.
${about}Their tasks: $openTasks
Their events: $upcoming
Their notes: $noteTitles
$convo
Classify the request and answer with ONE line of JSON, nothing else:
{"intent":"event"|"task"|"note"|"done"|"delete"|"move"|"reschedule"|"question"|"offtopic","title":"short name of the thing, no date or time words","target":"for done/delete/move/reschedule: the existing item's exact title, else null","reply":"one short friendly sentence"}
"event": something that happens at a time or place (class, lecture, meeting, appointment, gym, dinner, shift, exam). "task": something to do. "note": only when asked to write, save or jot a note. "done"/"delete"/"move"/"reschedule": changes to an item they already have. "question": asking about their schedule. "offtopic": not about their tasks, events, notes or schedule. If the request holds several things, answer with a JSON array of such objects.

Request: "Gym Monday Wednesday Friday at 7am for an hour"
{"intent":"event","title":"Gym","target":null,"reply":"Gym three mornings a week, on the calendar."}
Request: "I need to finish the tax return by Friday, it's urgent"
{"intent":"task","title":"Finish the tax return","target":null,"reply":"Tax return, due Friday, in Do first."}
Request: "Write a note: ideas for the essay - climate, migration"
{"intent":"note","title":"Ideas for the essay","target":null,"reply":"Saved as a note."}
Request: "Done with the tax return"
{"intent":"done","title":null,"target":"Finish the tax return","reply":"Ticked off."}
Request: "What's on Friday?"
{"intent":"question","title":null,"target":null,"reply":"Here's Friday."}
Request: "Who won the world cup?"
{"intent":"offtopic","title":null,"target":null,"reply":"${Scope.REFUSAL}"}

Request: "${text.q().trim()}"
""".trimIndent()
    }

    private fun String.q() = replace("\"", "'").replace("\n", " ")

    // ---- parsing ----

    private class Intent(val kind: String, val title: String?, val target: String?, val reply: String?)

    /** Every JSON object in the raw text, in order (the model may answer with one or an array). */
    private fun objects(raw: String): List<JSONObject> {
        val out = mutableListOf<JSONObject>()
        val arrStart = raw.indexOf('['); val objStart = raw.indexOf('{')
        if (arrStart >= 0 && (objStart < 0 || arrStart < objStart)) {
            val end = raw.lastIndexOf(']')
            if (end > arrStart) runCatching { JSONArray(raw.substring(arrStart, end + 1)) }.getOrNull()?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let(out::add) }
            if (out.isNotEmpty()) return out
        }
        var i = 0
        while (true) {
            val st = raw.indexOf('{', i); if (st < 0) break
            var depth = 0; var end = -1; var inStr = false; var esc = false
            for (j in st until raw.length) {
                val c = raw[j]
                if (inStr) { if (esc) esc = false else if (c == '\\') esc = true else if (c == '"') inStr = false; continue }
                when (c) { '"' -> inStr = true; '{' -> depth++; '}' -> { depth--; if (depth == 0) { end = j; break } } }
            }
            if (end < 0) break
            runCatching { JSONObject(raw.substring(st, end + 1)) }.getOrNull()?.let(out::add)
            i = end + 1
        }
        return out
    }

    private fun parse(raw: String, text: String, calendars: List<UserCalendar>, defaultReminder: Int, tasks: List<Task>, events: List<Event>, notes: List<Note>): Answer {
        val today = LocalDate.now()
        val signals = Refine.readAll(text, today)
        val open = tasks.filter { !it.done }
        val userEvents = events.filter { !it.isGenerated }
        val liveNotes = notes.filter { !it.inTrash }
        val modelIntents = objects(raw).map { o ->
            Intent(o.optString("intent").lowercase().trim(), o.optStringOrNull("title"), o.optStringOrNull("target"), o.optStringOrNull("reply"))
        }.filter { it.kind.isNotBlank() }.map { if (it.kind in CREATES || it.kind in ACTIONS || it.kind == "question" || it.kind == "offtopic") it else Intent("", it.title, it.target, it.reply) }
            .let { list -> if (list.all { it.kind.isBlank() } && list.isNotEmpty()) emptyList() else list.filter { it.kind.isNotBlank() } }
        val modelReply = modelIntents.firstOrNull { !it.reply.isNullOrBlank() }?.reply?.takeIf { it != "null" }

        // "Put the dentist in the matrix" is about something that already exists, whatever the
        // model made of it.
        Refine.matrixLink(text)?.let { (target, quadrant) ->
            val event = userEvents.firstOrNull { it.title.equals(target, true) } ?: userEvents.firstOrNull { it.title.contains(target, true) }
            if (event != null) {
                val p = Proposal(Suggestion.LinkEventToMatrix(event, quadrant, "Mirrors it into the matrix"), "${quadrant.title} · linked to ${Dates.prettyIso(event.date)}")
                return Answer(listOf(p), reply = spoken(listOf(p)))
            }
            return Answer(emptyList(), reply = if (target.isBlank()) "Which event should go in the matrix?" else "I couldn't find \u201c$target\u201d on your calendar.")
        }
        // What the request plainly is, read from its own words; this outranks the model.
        val isAction = Refine.isActionRequest(text)
        val isQuestion = Refine.isQuestion(text)
        val isNote = Refine.wantsNote(text)

        var intents: List<Intent> = modelIntents
        when {
            // "Check the oil tomorrow" opens like a question but plainly describes a chore, so
            // only requests that are asking and nothing else are answered as questions.
            Refine.asksAboutTheirDay(text) -> intents = listOf(Intent("question", null, null, modelReply))
            isNote -> intents = listOf(Intent("note", modelIntents.firstOrNull()?.title, null, modelReply))
            isAction -> {
                // "Move X to Friday" is a reschedule, "Move X to Delegate" is a move: the words say
                // which, so the model never decides it, and a junk target falls back to the text's.
                val verb = Refine.actionVerb(text)
                val own = Refine.actionTarget(text)
                intents = (modelIntents.filter { it.kind in ACTIONS }.ifEmpty { listOf(Intent(verb, null, null, modelReply)) })
                    .map { i ->
                        val t = i.target?.trim()?.trim('"')
                        val usable = !t.isNullOrBlank() && !Refine.isJunkTarget(t)
                        Intent(verb, i.title, if (usable) t else own.ifBlank { null }, i.reply)
                    }
            }
            intents.isEmpty() || intents.all { it.kind == "offtopic" || it.kind == "question" } -> {
                // The model chatted or refused although the request plainly describes something to add.
                if (signals.wantsSomething || Refine.looksLikeCreate(text)) {
                    intents = listOf(Intent(if (signals.looksEvent) "event" else "task", modelIntents.firstOrNull()?.title, null, modelReply))
                } else if (intents.isEmpty()) {
                    return Answer(emptyList(), reply = modelReply ?: "I'm not sure what to do with that. Try naming a task, an event, or a note.")
                }
            }
        }
        // Kinds the model can't decide with a time range or an appointment word in the text.
        // The request's own shape decides task vs event; the model only gets the casting vote
        // when the words are genuinely neutral.
        val saysTask = Refine.saysTask(text)
        intents = intents.map { i ->
            // Only the person's own words make something a note; the model saying "note" for a
            // plain chore ("Don't forget to check the passport photos") does not.
            if (i.kind == "note" && !isNote && (signals.choreVerb || saysTask || signals.wantsSomething)) {
                Intent(if (signals.eventWords || signals.end != null) "event" else "task", i.title, i.target, i.reply)
            } else if (i.kind !in CREATES || i.kind == "note") i else when {
                signals.choreVerb || saysTask || (signals.deadline && !signals.eventWords) -> Intent("task", i.title, i.target, i.reply)
                signals.end != null || signals.eventWords || signals.recurring -> Intent("event", i.title, i.target, i.reply)
                else -> i
            }
        }

        val out = mutableListOf<Proposal>()
        val creates = intents.filter { it.kind in CREATES }
        for (it in intents) {
            try {
                when (it.kind) {
                    // A stray "offtopic" or "question" among real items is the model wobbling, not
                    // a reason to throw the items away; only a request that is *nothing* else asks.
                    "offtopic" -> if (out.isEmpty() && intents.all { i -> i.kind == "offtopic" }) return Answer(emptyList(), reply = Scope.REFUSAL)
                    "question" -> if (out.isEmpty() && intents.none { i -> i.kind in CREATES || i.kind in ACTIONS }) {
                        // Whether it is about their things at all is decided before answering, so a
                        // miss ("when is the next World Cup") is refused rather than answered.
                        if (!Scope.aboutTheApp(text, tasks, events, notes)) return Answer(emptyList(), reply = Scope.REFUSAL)
                        return Answer(emptyList(), reply = Answers.answer(text, open, userEvents, liveNotes, today) ?: modelReply ?: "I couldn't find anything for that.")
                    }
                    in ACTIONS -> if (namedOrBack(it, text)) action(it, text, open, userEvents, liveNotes, signals)?.let(out::add)
                    in CREATES -> {
                        // Several new things in one breath: read each one's own words, not the whole request's.
                        val piece = if (creates.size == 1) text else Refine.segmentFor(text, it.title.orEmpty())
                        val sg = if (creates.size == 1) signals else Refine.readAll(piece, today)
                        create(it.kind, it.title.orEmpty(), piece, sg, calendars, defaultReminder, today)?.let(out::add)
                    }
                }
            } catch (a: Ask) {
                pending = Pending(it.kind, it.title ?: it.target ?: Refine.title("", text), text)
                return Answer(emptyList(), reply = a.question, options = a.options)
            }
        }
        if (out.isEmpty() && intents.any { it.kind in ACTIONS }) {
            // Nothing of that name exists, and the verb could just as well have been a chore.
            if (Refine.isAmbiguousAction(text)) {
                try { create(if (signals.looksEvent) "event" else "task", "", text, signals, calendars, defaultReminder, today)?.let { return Answer(listOf(it), reply = spoken(listOf(it))) } }
                catch (a: Ask) { return Answer(emptyList(), reply = a.question, options = a.options) }
            }
            val t = intents.firstNotNullOfOrNull { it.target } ?: Refine.actionTarget(text)
            return Answer(emptyList(), reply = if (t.isBlank()) "I couldn't find that in your tasks, events or notes." else "I couldn't find “$t” in your tasks, events or notes.")
        }
        // The model's sentence is often a clipped echo of the request; ours describes what will
        // actually be saved, so it is used unless the model said something genuinely different.
        // Nothing was produced, so the model's sentence cannot be trusted: it likes to answer
        // "I can add that" and leave nothing behind. Ours says plainly that nothing happened.
        val reply = if (out.isEmpty()) "I couldn't make that into anything. Try naming a task, an event, or a note." else spoken(out, tasks, events)
        return Answer(out, reply = reply)
    }

    private val ACTIONS = setOf("done", "complete", "delete", "remove", "cancel", "move", "reschedule")

    /**
     * Stage D (29 Nov): the model offered to bin “File taxes” for "remove all the limits". A change the
     * model proposes needs its thing named in the person's words, or pointed back to ("delete it"); a
     * delete is never taken from a message that says all or every (brain file 6.9).
     */
    private fun namedOrBack(i: Intent, text: String): Boolean {
        val said = text.lowercase()
        if (i.kind in setOf("delete", "remove", "cancel") && Regex("""\b(?:all|every|everything|each)\b""").containsMatchIn(said)) return false
        if (Context.refersBack(text)) return true
        return i.target.orEmpty().lowercase().split(Regex("\\W+")).filter { w -> w.length > 2 && w !in STOP }.any { startsWord(said, it) }
    }
    private val CREATES = setOf("task", "event", "note")

    /** [needle] found in [hay] starting at a word: "flight" in "flights", never "all" in "Call" (brain file G4). */
    private fun startsWord(hay: String, needle: String): Boolean =
        needle.isNotBlank() && Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(needle)).containsMatchIn(hay)

    /** An action on something that already exists, matched by title. */
    private fun action(it: Intent, text: String, open: List<Task>, events: List<Event>, notes: List<Note>, sg: Refine.Signals): Proposal? {
        val target = it.target?.trim()?.trim('"', '\'')?.takeIf { t -> t.isNotBlank() } ?: return null
        val want = target.lowercase().trim()
        val words = want.split(Regex("\\W+")).filter { w -> w.length > 2 && w !in STOP }

        // Tasks, events and notes are ranked together: "reschedule thesis supervision" must not
        // settle for a task just because tasks were searched first.
        data class Cand(val task: Task?, val event: Event?, val note: Note?, val title: String) {
            val score: Int get() {
                val t = title.lowercase()
                if (t.length < 3) return 0
                var sc = 0
                if (t == want) sc += 100
                if (startsWord(t, want)) sc += 40
                if (startsWord(want, t)) sc += 30
                val hit = words.count { w -> startsWord(t, w) }
                if (words.isNotEmpty() && hit == words.size) sc += 25
                sc += hit * 6
                // A shorter title carrying all the words is the better match.
                if (hit == words.size && words.isNotEmpty()) sc += maxOf(0, 12 - t.length / 8)
                return if (hit == 0 && !startsWord(t, want) && !startsWord(want, t)) 0 else sc
            }
        }
        val kinds = it.kind
        val pool = buildList {
            open.forEach { t -> add(Cand(t, null, null, t.text)) }
            // Completing and moving between boxes are task-only ideas.
            if (kinds !in setOf("done", "complete", "move")) {
                events.forEach { e -> add(Cand(null, e, null, e.title)) }
                if (kinds in setOf("delete", "remove", "cancel")) notes.forEach { n -> add(Cand(null, null, n, n.title.ifBlank { n.body.lineSequence().firstOrNull().orEmpty() })) }
            }
        }
        fun choose(): Cand? {
            pool.firstOrNull { c -> c.title.equals(target, true) }?.let { return it }
            // Everything that holds the whole phrase is equally "the one they meant"; with two
            // such titles it really is ambiguous, so ask rather than guess.
            val strong = pool.filter { c -> startsWord(c.title.lowercase(), want) }
            if (strong.size > 1) throw Ask("Which one do you mean?", strong.map { c -> c.title }.distinct().take(4) + extraChoice(text))
            if (strong.size == 1) return strong.first()
            val ranked = pool.map { c -> c to c.score }.filter { p -> p.second > 0 }.sortedByDescending { p -> p.second }
            if (ranked.isEmpty()) return null
            val best = ranked.first()
            val second = ranked.drop(1).firstOrNull()?.second ?: 0
            if (second > 0 && best.second < second * 13 / 10) {
                throw Ask("Which one do you mean?", ranked.take(4).map { p -> p.first.title }.distinct() + extraChoice(text))
            }
            return best.first
        }
        val hit = choose()
        if (hit == null) {
            // The model's target missed; the request's own words may name it.
            val own = Refine.actionTarget(text)
            if (own.isNotBlank() && !own.equals(target, true)) {
                return action(Intent(it.kind, it.title, own, it.reply), text, open, events, notes, sg)
            }
        }
        val task = hit?.task
        val event = hit?.event
        val note = hit?.note
        val date = sg.date
        val time = sg.start
        return when (it.kind) {
            "done", "complete" -> task?.let { t -> Proposal(Suggestion.CompleteTask(t, "Ticks it off"), "Mark done · ${com.quadrant.core.data.boxName(t.quadrant)}") }
            "delete", "remove", "cancel" -> when {
                task != null -> Proposal(Suggestion.DeleteTask(task, "Goes to the trash"), "Remove task · goes to the trash")
                event != null -> Proposal(Suggestion.DeleteEvent(event, "Goes to the trash"), "Remove event · ${Dates.prettyIso(event.date)}${if (event.allDay) "" else " " + Dates.time12(event.time)}")
                note != null -> Proposal(Suggestion.DeleteNote(note, "Goes to the trash"), "Remove note · goes to the trash")
                else -> null
            }
            "move" -> task?.let { t ->
                val q = Refine.quadrantMention(text) ?: Refine.quadrantMention(target) ?: throw Ask("Which box should \u201c${t.text}\u201d go to?", Quadrant.entries.map { q -> q.title })
                Proposal(Suggestion.MoveTask(t, q, "Moves it"), "Move to ${q.title}")
            }
            "reschedule" -> if (date != null) when {
                task != null -> Proposal(Suggestion.RescheduleTask(task, date, time, "Changes the date"), "Due ${Dates.prettyIsoLong(date.toString())}${time?.let { t -> " · " + Dates.time12(t.toString().take(5)) } ?: ""}")
                event != null -> Proposal(Suggestion.RescheduleEvent(event, date, time, "Moves it"), "Move to ${Dates.prettyIsoLong(date.toString())}${time?.let { t -> " · " + Dates.time12(t.toString().take(5)) } ?: ""}")
                else -> null
            } else if (task != null || event != null) throw Ask("When should “${task?.text ?: event!!.title}” move to?", listOf("Tomorrow", "In 2 days", "Next Monday", "Next week"))
            else null
            else -> null
        }
    }

    private val STOP = setOf("the", "and", "for", "with", "task", "event", "note", "my", "this", "that")

    /** Offered alongside the matches when the verb could just as well have meant a new chore. */
    const val AS_NEW_TASK = "Add as a new task"
    private fun extraChoice(text: String): List<String> = if (Refine.isAmbiguousAction(text)) listOf(AS_NEW_TASK) else emptyList()

    /** Something new: the model's kind and title, everything else read from the request. */
    /**
     * One line typed straight into a day or a quadrant, read with the same eye as a request
     * to Quado — "Gym 7am for an hour" means the same thing wherever it is typed. [onDate] is
     * what "today" means for the line, so a quick event lands on the day it was typed into.
     *
     * Returns null when there is nothing to make. Never asks: a calendar line with no time is
     * simply an all-day event on that day.
     */
    /**
     * What one line of a list will become, worked out the way Quado will when it's sent — for
     * the list builder's live preview. Nothing is saved. The second value is Quado's question
     * when the line is missing something ("What time is …?").
     */
    fun preview(line: String, defaultReminder: Int = Reminder.NONE): Pair<Proposal?, String?> {
        val text = Refine.normalise(line.trim())
        if (text.isBlank()) return null to null
        val today = LocalDate.now()
        val sg = Refine.readAll(text, today)
        val kind = when {
            Refine.wantsNote(text) -> "note"
            Refine.saysTask(text) || sg.choreVerb || sg.deadline -> "task"
            sg.eventWords || sg.end != null || sg.start != null || sg.recurring || sg.allDay -> "event"
            else -> "task"
        }
        return runCatching { create(kind, "", text, sg, emptyList(), defaultReminder, today) to null }
            .getOrElse { e -> null to ((e as? Ask)?.question) }
    }

    fun quick(
        text: String,
        onDate: LocalDate,
        kind: String,
        calendars: List<UserCalendar> = emptyList(),
        defaultReminder: Int = Reminder.NONE,
    ): Proposal? {
        if (text.isBlank()) return null
        @Suppress("NAME_SHADOWING") val text = Refine.normalise(text)
        val sg = Refine.readAll(text, onDate)
        val made = runCatching { create(kind, "", text, sg, calendars, defaultReminder, onDate) }.getOrNull()
        if (kind != "event") return made
        val asEvent = made?.suggestion as? Suggestion.NewEvent
        if (asEvent != null) return made
        // A line with no time, or one that read as a chore: on a calendar it is still a day's event.
        val title = (made?.suggestion as? Suggestion.NewTask)?.task?.text ?: Refine.title("", text)
        if (title.isBlank()) return null
        val ev = Event(
            title = title, date = (sg.date ?: onDate).toString(), time = "00:00",
            durationMin = 24 * 60, allDay = true, reminderMin = defaultReminder,
        )
        return Proposal(Suggestion.NewEvent(ev, "On the calendar"), "All day")
    }

    private fun create(
        kind: String,
        modelTitle: String,
        text: String,
        sg: Refine.Signals,
        calendars: List<UserCalendar>,
        defaultReminder: Int,
        today: LocalDate,
        /** The day this piece inherits from the rest of the request ("…and the day after"). */
        dateHint: LocalDate? = null,
    ): Proposal? {
        // The name is what the slot parser leaves once each fact has taken its words; a model's
        // own title is still checked against the request the old way.
        val title = (if (modelTitle.isBlank() && kind != "note") Refine.slotTitle(text, today).takeIf { it.isNotBlank() } else null)
            ?: Refine.title(modelTitle, text)
        if (title.isBlank() && kind != "note") return null

        if (kind == "note") {
            val body = Refine.noteBody(text)
            val t = if (Refine.wantsNote(text)) Refine.noteTitle(text).ifBlank { title } else title
            val cleanBody = Refine.thatFact(body)?.second ?: Refine.saysSplit(body)?.second
                ?: if (body.equals(t, true)) "" else (if (body.startsWith(t, ignoreCase = true)) body.substring(t.length) else body).trimStart(':', '-', ' ', '—', '.', ',').trim()
            // "Make a list of things to pack: passport, charger, socks" is a checklist, one item a line.
            val listed = if (Regex("""\b(?:list|checklist|check list)\b""", RegexOption.IGNORE_CASE).containsMatchIn(text) && !cleanBody.contains('\n'))
                cleanBody.split(Regex("""\s*(?:,|;)\s*(?:and\s+)?|\s+and\s+""", RegexOption.IGNORE_CASE)).map { it.trim().trimEnd('.') }.filter { it.isNotBlank() }
                    .takeIf { items -> items.size >= 2 && items.all { it.split(" ").size <= 6 } }?.joinToString("\n") { "[ ] " + it.replaceFirstChar { c -> c.uppercase() } }
            else null
            val n = Note(title = t.ifBlank { cleanBody.lineSequence().firstOrNull().orEmpty().take(40) }, body = listed ?: Refine.checklistify(cleanBody))
            // "note:" with nothing after it: asked, never an empty note (7.20).
            if (n.title.isBlank() && n.body.isBlank()) throw Ask("What should the note say?", emptyList())
            return Proposal(Suggestion.NewNote(n, "Saved to Notes"), n.body.lineSequence().firstOrNull()?.take(60)?.ifBlank { "Empty note" } ?: "Empty note")
        }

        val time = sg.start
        val endTime = sg.end
        val days = sg.days
        val recurring = sg.recurring
        val repeat = when {
            recurring && days.isNotEmpty() -> Repeat.WEEKLY
            sg.daily -> Repeat.DAILY
            sg.weekdays -> Repeat.WEEKDAYS
            sg.monthly -> Repeat.MONTHLY
            sg.yearly -> Repeat.YEARLY
            else -> Repeat.NONE
        }
        val weeks = sg.weeks
        val duration = sg.durationMin
            ?: (if (time != null && endTime != null && endTime.isAfter(time)) minutesBetween(time, endTime).toInt() else null)
        val reminder = sg.reminderMin ?: defaultReminder
        val startDate = sg.date ?: dateHint ?: when {
            days.isNotEmpty() -> Refine.firstOf(days, today, time)
            sg.dayMention != null -> Refine.firstOf(listOf(sg.dayMention), today, time)
            sg.daily || sg.weekdays -> today
            else -> null
        }
        // A box only when the words give one (7.5.0, the user: "tasks shouldn't automatically be put
        // into the schedule quadrant"); otherwise it waits on the to do list for the person to place.
        val quadrant: Quadrant? = when { sg.box != null -> Quadrant.fromId(sg.box); sg.urgent -> Quadrant.DO; sg.lowPriority -> Quadrant.ELIMINATE; else -> null }
        val calendar = sg.calendarName?.let { name -> calendars.firstOrNull { c -> c.name.equals(name, true) } }
        val location = sg.location.orEmpty()

        // An appointment with no time is a question; anything else with no time is simply a task.
        if (kind == "event" && time == null && !sg.allDay && !sg.eventWords && sg.end == null && !recurring) {
            return create("task", modelTitle, text, sg, calendars, defaultReminder, today)
        }
        if (kind == "event") {
            // Missing pieces are questions, not guesses.
            if (recurring && days.isEmpty() && repeat == Repeat.NONE) {
                throw Ask("Which days should “$title” repeat on?", listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday"))
            }
            if (time == null && !sg.allDay && startDate == null) {
                throw Ask("When is “$title”? A day and a time, like “Friday at 3pm”.", listOf("Today", "Tomorrow", "Tomorrow at 9:00 am", "All day today"))
            }
            if (time == null && !sg.allDay) {
                throw Ask("What time is “$title”?", listOf("9:00 am", "12:00 pm", "2:00 pm", "6:00 pm", "All day"))
            }
            // "Dinner at 7pm" said at 9pm is tomorrow's, like a task's (7.20); "today at 7pm" said so stays today.
            val date = startDate ?: if (time != null && !time.isAfter(LocalTime.now())) today.plusDays(1) else today
            val allDay = time == null
            val ev = Event(
                title = title, date = date.toString(), time = (time ?: LocalTime.MIDNIGHT).toString().take(5),
                durationMin = if (allDay) 24 * 60 else duration ?: 60, allDay = allDay, location = location,
                // A whole day has no start to be reminded before; only a reminder asked for is kept.
                reminderMin = if (allDay && sg.reminderMin == null) Reminder.NONE else reminder,
                repeat = repeat.key,
                repeatDays = if (repeat == Repeat.WEEKLY && days.isNotEmpty()) days.map { it.value }.sorted().joinToString(",") else "",
                repeatCount = sg.count?.takeIf { repeat != Repeat.NONE }
                    ?: if (weeks != null && repeat != Repeat.NONE) weeks * (when (repeat) { Repeat.WEEKLY -> maxOf(1, days.size); Repeat.DAILY -> 7; Repeat.WEEKDAYS -> 5; else -> 1 }) else 0,
                repeatEvery = if (repeat != Repeat.NONE) sg.every.coerceIn(1, 99) else 1,
                repeatUntil = if (repeat != Repeat.NONE) sg.until?.toString().orEmpty() else "",
                calendarId = calendar?.id.orEmpty(),
            )
            return Proposal(Suggestion.NewEvent(ev, "On the calendar"), eventDetails(ev, days, weeks))
        }
        // "Take my meds at 8pm" means today at 8 — or tomorrow, if 8pm has already gone.
        val due = startDate ?: time?.let { t -> if (t.isAfter(LocalTime.now())) today else today.plusDays(1) }
        val task = Task(
            text = title, quadrant = quadrant?.id ?: com.quadrant.core.data.TODO_LIST,
            dueDate = due?.toString().orEmpty(), dueTime = time?.toString()?.take(5).orEmpty(),
            durationMin = duration ?: 0, reminderMin = if (due == null) Reminder.NONE else reminder,
            color = calendar?.color.orEmpty(),
            // "Return the books at the library": the place is kept, as words, like an event's.
            location = sg.location.orEmpty(),
            // "Finish the essay by Friday": Friday is also the hard date it's due by (7.2.0).
            deadline = sg.byDate?.toString() ?: if (sg.deadline && due != null) due.toString() else "",
        )
        return Proposal(Suggestion.NewTask(task, if (quadrant == null) "On your to do list" else "In the matrix", linkCalendar = sg.linkCalendar && startDate != null), taskDetails(task, quadrant, sg.linkCalendar && startDate != null))
    }

    /** The reply after a task with steps: said again with its steps, which the first reply couldn't know. */
    internal fun stepsLine(a: Answer, items: List<Proposal>, steps: List<String>): String {
        val task = items.firstNotNullOfOrNull { (it.suggestion as? Suggestion.NewTask)?.task } ?: return a.reply.orEmpty()
        return "${Voice.filed(task.text)} ${sayTask(task)}\n" + steps.joinToString("\n") { "- $it" }
    }

    /** "Tuesday, Oct 6", "today", "tomorrow". */
    private fun sayDay(iso: String): String = when (Dates.daysUntil(iso)) {
        0L -> "today"; 1L -> "tomorrow"
        else -> Dates.parseIso(iso)?.let { it.dayOfWeek.fullName() + ", " + Dates.prettyIso(iso) } ?: iso
    }

    private fun sayReminder(min: Int): String = when {
        min == Reminder.NONE -> ""
        min == 0 -> " I'll remind you when it starts."
        else -> " I'll remind you ${when {
            min == 60 -> "an hour"
            min == 1440 -> "a day"
            min % 1440 == 0 -> "${min / 1440} days"
            min % 60 == 0 -> "${min / 60} hours"
            min > 60 -> "${min / 60} hours ${min % 60} minutes"
            else -> "$min minutes"
        }} before."
    }

    /** An event, said the way a person would: what, when, where, how often, and the reminder. */
    private fun sayEvent(ev: Event): String = buildString {
        append("\u201c${ev.title}\u201d is ")
        val plural = if (ev.repeatEvery > 1) "" else "s"
        val days = ev.repeatDayNumbers.map { dayOfWeekOf(it) }
        val time = if (ev.allDay) ", all day" else " from ${Dates.time12(ev.time)} to ${Dates.time12(ev.endTime)}"
        when (Repeat.fromKey(ev.repeat)) {
            // A run of days is said as one: "Monday to Thursday every week" (7.7.2).
            Repeat.WEEKLY -> Dates.dayList(days, short = false).takeIf { days.size >= 3 && it.contains(" to ") }?.let { run ->
                append(run).append(if (ev.repeatEvery > 1) " every other week" else " every week").append("$time, starting ${sayDay(ev.date)}")
            } ?: append(if (ev.repeatEvery > 1) "every other " else "on ")
                .append(if (days.isEmpty()) Dates.parseIso(ev.date)?.dayOfWeek?.fullName() + plural else Dates.dayList(days, short = false, plural = plural.isNotEmpty()))
                .append("$time, starting ${sayDay(ev.date)}")
            Repeat.DAILY -> append("every day$time, starting ${sayDay(ev.date)}")
            Repeat.WEEKDAYS -> append("every weekday$time, starting ${sayDay(ev.date)}")
            Repeat.MONTHLY -> append("every month on the ${Dates.parseIso(ev.date)?.dayOfMonth}$time")
            Repeat.YEARLY -> append("every year on ${Dates.prettyIso(ev.date)}$time")
            Repeat.NONE -> append(sayDay(ev.date).let { if (it == "today" || it == "tomorrow") it else "on $it" }).append(time)
        }
        if (ev.repeatCount > 0) append(", ${ev.repeatCount} times")
        if (ev.repeatUntil.isNotBlank()) append(", until ${Dates.prettyIso(ev.repeatUntil)}")
        if (ev.location.isNotBlank()) append(", at ${ev.location}")
        append(".")
        append(sayReminder(ev.reminderMin))
    }

    /** A task, said the way a person would: which box, when it's due, and the reminder. */
    private fun sayTask(t: Task): String = buildString {
        append("\u201c${t.text}\u201d is ${com.quadrant.core.data.inBoxPhrase(t.quadrant)}")
        if (t.dueDate.isNotBlank()) append(", due ${sayDay(t.dueDate)}")
        if (t.dueTime.isNotBlank()) append(" at ${Dates.time12(t.dueTime)}")
        if (t.location.isNotBlank()) append(", at ${t.location}")
        if (t.subtasks.isNotEmpty()) append(", with ${t.subtasks.size} step${if (t.subtasks.size == 1) "" else "s"}")
        append(".")
        if (t.dueDate.isNotBlank()) append(sayReminder(t.reminderMin))
    }

    internal fun eventDetails(ev: Event, days: List<DayOfWeek>, weeks: Int?): String = buildList {
        val when_ = if (days.isNotEmpty()) Dates.dayList(days, sep = " & ").replace(" and ", " & ") else Dates.prettyIsoLong(ev.date)
        add(when_)
        if (ev.allDay) add("all day") else add("${Dates.time12(ev.time)} to ${Dates.time12(Dates.addMinutes(ev.time, ev.durationMin))}")
        when (ev.repeat) {
            Repeat.WEEKLY.key -> add(if (weeks != null) "weekly for $weeks weeks" else "weekly")
            Repeat.DAILY.key -> add(if (weeks != null) "daily for $weeks weeks" else "daily")
            Repeat.NONE.key -> {}
            else -> add(Repeat.fromKey(ev.repeat).label.lowercase() + (weeks?.let { " for $it weeks" } ?: ""))
        }
        if (ev.reminderMin != Reminder.NONE) add("remind ${Reminder.label(ev.reminderMin).lowercase()}")
        if (ev.location.isNotBlank()) add("at ${ev.location}")
    }.joinToString(" · ")

    internal fun taskDetails(t: Task, q: Quadrant?, linked: Boolean): String = buildList {
        add(q?.title ?: com.quadrant.core.data.boxName(com.quadrant.core.data.TODO_LIST))
        if (t.dueDate.isNotBlank()) add("due " + when (Dates.daysUntil(t.dueDate)) { 0L -> "today"; 1L -> "tomorrow"; else -> Dates.prettyIsoLong(t.dueDate) })
        if (t.dueTime.isNotBlank()) add(Dates.time12(t.dueTime))
        if (t.durationMin > 0) add(Dates.durationLabel(t.durationMin))
        if (t.location.isNotBlank()) add("at ${t.location}")
        if (t.reminderMin != Reminder.NONE) add("remind ${Reminder.label(t.reminderMin).lowercase()}")
        if (linked) add("also on the calendar")
    }.joinToString(" · ")

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (isNull(key)) null else optString(key).trim().takeIf { it.isNotBlank() && it != "null" }
}

/**
 * Reads the explicit facts out of a request so they can override a small model's guess:
 * weekdays, time ranges, durations, "for the next 4 weeks", reminders, dates. This is not a
 * planner — it never decides what the request means, only pins down the numbers in it.
 */
internal object Refine {

    data class Signals(
        val days: List<DayOfWeek>,
        /** "every", "each", "weekly", a plural weekday, or several weekdays joined. */
        val recurring: Boolean,
        val daily: Boolean,
        /** A single weekday named without "every" — "on Tuesday", "next Tuesday". */
        val dayMention: DayOfWeek?,
        val start: LocalTime?,
        val end: LocalTime?,
        val durationMin: Int?,
        val weeks: Int?,
        val reminderMin: Int?,
        val date: LocalDate?,
        val looksEvent: Boolean,
        val urgent: Boolean,
        val eventWords: Boolean = false,
        val choreVerb: Boolean = false,
        /** "by Friday", "due the 8th": a deadline, so a task. */
        val deadline: Boolean = false,
        /** The "by Friday" day, when another day is when it happens (7.4.0). */
        val byDate: kotlinx.datetime.LocalDate? = null,
        val lowPriority: Boolean = false,
        /** The box named in Eisenhower words ([Slots.Result.box]), which wins over urgent or low. */
        val box: String? = null,
        val weekdays: Boolean = false,
        val monthly: Boolean = false,
        val allDay: Boolean = false,
        val location: String? = null,
        val calendarName: String? = null,
        /** "and put it on the calendar too". */
        val linkCalendar: Boolean = false,
        /** "every other Monday" is 2; "every 3 weeks" is 3. */
        val every: Int = 1,
        /** "until December 1". */
        val until: LocalDate? = null,
        /** "10 times", or worked out from "for 6 weeks". */
        val count: Int? = null,
        val yearly: Boolean = false,
    ) {
        /** Enough concrete detail that the request is plainly asking to add something. */
        val wantsSomething: Boolean get() = start != null || date != null || days.isNotEmpty() || dayMention != null
    }

    private val DAY = Regex("""\b(mon|tues|tue|wednes|wed|thurs|thur|thu|fri|satur|sat|sun)(?:day(s)?)?\b""", RegexOption.IGNORE_CASE)
    private val TIME = Regex("""\b(\d{1,2})(?::(\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)?\b""", RegexOption.IGNORE_CASE)
    private val TIME_RANGE = Regex("""\b(\d{1,2})(?::(\d{2}))?\s*(am|pm)?\s*(?:to|-|–|—|until|till)\s*(\d{1,2})(?::(\d{2}))?\s*(am|pm)\b""", RegexOption.IGNORE_CASE)
    private val BARE_HOUR = Regex("""\b(?:at|from|around|about)\s+(\d{1,2})\b(?!\s*[:.]?\d)(?!\s*(?:am|pm|minutes?|mins?|hours?|hrs?|weeks?|days?|th|st|nd|rd))""", RegexOption.IGNORE_CASE)
    private val AT_TIME = Regex("""\b(?:at|@|from|starting)\s+(\d{1,2})(?::(\d{2}))?\s*(am|pm)?\b""", RegexOption.IGNORE_CASE)
    private val DURATION = Regex("""\bfor\s+(?:about\s+)?(\d+(?:\.\d+)?|an?|one|two|three|half an?|half a)\s*(hours?|hrs?|h|minutes?|mins?|m)\b(\s+and\s+a\s+half)?""", RegexOption.IGNORE_CASE)
    private val WEEKS = Regex("""\b(?:for|over)\s+(?:the\s+)?(?:next\s+)?(\d+|a|one|two|three|four|five|six|eight|ten|twelve)\s+weeks?\b""", RegexOption.IGNORE_CASE)
    private val REMIND = Regex("""\b(?:remind(?:er|ers)?(?:\s+me)?\s+)?(\d+|an?|one|five|ten|fifteen|thirty)\s*(minutes?|mins?|min|hours?|hrs?|hr|h|m|days?)\s+(?:before|prior|earlier|ahead)\b""", RegexOption.IGNORE_CASE)
    /** "5 min reminder", "10 minute reminder". */
    private val REMIND2 = Regex("""\b(\d+|an?|one|five|ten|fifteen|thirty)\s*(minutes?|mins?|min|hours?|hrs?|hr|h|days?)\s+reminder\b""", RegexOption.IGNORE_CASE)
    private val MONTH_DAY = Regex("""\b(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\.?\s+(\d{1,2})(?:st|nd|rd|th)?\b""", RegexOption.IGNORE_CASE)
    private val DAY_MONTH = Regex("""\b(\d{1,2})(?:st|nd|rd|th)?\s+(?:of\s+)?(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\b""", RegexOption.IGNORE_CASE)
    private val ORDINAL = Regex("""\b(?:on|by|due|until|till|before|for)?\s*the\s+(\d{1,2})(?:st|nd|rd|th)\b(?!\s+of\s+[a-z])""", RegexOption.IGNORE_CASE)
    /** Times that are unmistakably times: a colon or a meridiem. Bare numbers are never stripped from titles. */
    private val TIME_STRICT = Regex("""\b\d{1,2}:\d{2}\s*(?:am|pm|a\.m\.|p\.m\.)?\b|\b\d{1,2}\s*(?:am|pm|a\.m\.|p\.m\.)\b""", RegexOption.IGNORE_CASE)
    private val PART_OF_DAY = Regex("""\b(?:at\s+)?(\d{1,2})(?::(\d{2}))?\s+in\s+the\s+(morning|afternoon|evening)\b|\b(?:at\s+)?(\d{1,2})(?::(\d{2}))?\s+(tonight)\b""", RegexOption.IGNORE_CASE)
    private val IN_DAYS = Regex("""\bin (\d+|a|one|two|three|four|five|six|seven) days?\b""", RegexOption.IGNORE_CASE)
    // Nouns that are the thing itself, not something to do about it. Ambiguous words ("call",
    // "review", "lab", "run") are deliberately absent: a chore verb decides those.
    private val EVENT_WORDS = Regex("""\b(class|classes|school|lecture|lectures|seminar|tutorial|meeting|appointment|dentist|doctor|interview|exam|gym|practice|training|lesson|shift|flight|standup|sync|conference|workshop|rehearsal|therapy|checkup|check-up|office hours|chemistry lab|physics lab|study group|book club|run club|movie night|museum visit|parents evening|haircut|yoga|pilates|swim|choir|wedding|concert|graduation|ceremony|dinner|lunch|breakfast|brunch|dinner with|lunch with|coffee with|drinks with|call with|meeting with|catch up with|date with|client call|sales call|phone call|video call|zoom call|conference call|catch-up|one to one|sprint planning|design review|lab meeting|thesis supervision|driving lesson|piano lesson|dance class|football practice|barista shift|volunteering shift|family dinner|team lunch|open day)\b""", RegexOption.IGNORE_CASE)
    private val NOTE_WORDS = Regex("""^\s*(?:please\s+|can you\s+|could you\s+)?(?:write|take|make|save|create|add|jot|start|keep|scribble|note)\s+(?:down\s+)?(?:a\s+|me\s+a\s+|this\s+)?(?:new\s+|quick\s+|little\s+)?note\b|^\s*(?:new\s+|quick\s+)?note\s*[:\-]|^\s*(?:jot|write|note|scribble) (?:this |that |it )?down\b|^\s*note to self\b\s*[:\-]?|^\s*(?:remember|save) (?:this|that)\s*[:\-]|^\s*(?:make|start|write)\s+(?:me\s+)?a\s+list\s+(?:of|for)\b|^\s*(?:make|start|write)\s+(?:me\s+)?a\s+(?:shopping|packing|grocery|reading|todo|to do|wish)\s+list\s*[:\-]|^\s*new\s+note\s+(?=\S)|^\s*(?:jot|write)\s+(?:this|that)\s*[:\-]|^\s*note\s+(?:about|on|for)\s+[^:]{1,40}:|^\s*(?:save|remember) this\s*[:\-]|^\s*(?:please\s+)?note (?=that\s+\S+.*\s(?:is|are|was|were)\s)""", RegexOption.IGNORE_CASE)
    private val URGENT = Regex("""\b(urgent|urgently|asap|right away|immediately|critical|must|top priority|high priority|highest priority)\b""", RegexOption.IGNORE_CASE)
    private val NOT_URGENT = Regex("""\b(not urgent|no rush|whenever|someday|low priority|eventually)\b""", RegexOption.IGNORE_CASE)
    /** Leads that announce an appointment rather than a chore. */
    private val EVENT_LEAD = Regex("""^\s*(?:i have(?!\s+to)|i've got|i got|i'm (?:going to|meeting|seeing|visiting|off to)|going to|attending|attend|schedule|book|put|pop|stick|chuck|pencil|slot|add(?!\s+a\s+task)|see|meet|meeting|there'?s|there is|we have|we've got)\b""", RegexOption.IGNORE_CASE)
    /** A chore verb used as a verb: followed by a determiner or a noun like "chapter". */
    private val TASK_VERB = Regex("""^\s*(?:take out|put away|clear out|tidy up|clean up|shop for|finish|draft|review|send|pay|fix|clean|read|write|prepare|submit|call|email|order|renew|return|print|update|plan|practice|practise|organise|organize|buy|cancel|check|sort|study|outline|test|back up|backup|pick up|drop off|look up|look into|reply to|respond to|follow up|sort out|chase up|fill in|fill out|hand in|hand over|top up|double check|revise for|prep for|book|make|do|get|apply|register|sign|file|complete|start|research|revise|edit|tidy|wash|water|feed|collect|post|scan|upload|download|install|chase|ring|text|message|drop|deliver|pack|unpack|charge|empty|refill|renew|cancel|confirm|proofread|rehearse|memorise|memorize|prep|take|walk|mow|vacuum|hoover|iron|fold|sweep|mop|dust|cook|bake|repair|replace|bring|fetch|grab|declutter|recycle|wipe|polish)\s+(?:the|a|an|my|our|your|some|this|that|chapter|for|to|up|\d)\b""", RegexOption.IGNORE_CASE)
    /**
     * The same verbs with nothing but the thing after them: "buy milk", "email Sam", "wash the
     * car" without the "the". A chore is a chore whether or not it came with a determiner —
     * this used to be refused as off-topic. Question words are excluded: "check what's on" is
     * a question, not a chore.
     */
    internal val TASK_VERB_BARE = Regex("""^\s*(?:take out|put away|clear out|tidy up|clean up|shop for|finish|draft|review|send|pay|fix|clean|read|write|prepare|submit|call|email|order|renew|return|print|update|plan|practice|practise|organise|organize|buy|cancel|check|sort|study|outline|test|back up|backup|pick up|drop off|look up|look into|reply to|respond to|follow up|sort out|chase up|fill in|fill out|hand in|hand over|top up|double check|revise for|prep for|book|make|do|get|apply|register|sign|file|complete|start|research|revise|edit|tidy|wash|water|feed|collect|post|scan|upload|download|install|chase|ring|text|message|drop|deliver|pack|unpack|charge|empty|refill|renew|cancel|confirm|proofread|rehearse|memorise|memorize|prep|take|walk|mow|vacuum|hoover|iron|fold|sweep|mop|dust|cook|bake|repair|replace|bring|fetch|grab|declutter|recycle|wipe|polish)\s+(?!(?:what|when|where|who|why|how|if|whether|is|are|was|were|do|does|did|can|could|should|would)\b)[a-z0-9]""", RegexOption.IGNORE_CASE)

    /** Wrappers to strip before asking "does a chore verb open this?" — "I have to Review the CV". */
    private val ANY_LEAD = Regex("""^\s*(?:please\s+|hey\s+|hi\s+|ok\s+|okay\s+|quado[,:]?\s+|so\s+|um\s+|uh\s+|right\s+|alright\s+)?(?:(?:add|create|new|set up|sort out)\s+(?:a\s+|an\s+|the\s+)?(?:task|event|reminder|item|entry|appointment|meeting)\s*(?:for|to|about|called|named)?\s*[:\-]?\s*|(?:a\s+)?(?:task|event|reminder|todo|to-do)\s*(?:[:\-]|\bto\b)\s*|(?:i|we) have to|(?:i|we) have got to|(?:i|we)'ve got to|(?:i|we) gotta|gotta|(?:i|we) (?:really |also |probably )?need to|i need|(?:i|we) must|(?:i|we) (?:really |probably )?should|(?:i|we) ought to|i want to|i wanna|i'd like to|i'll|i will|let's|lets|can you (?:please )?(?:add|put|make|create|set up|schedule|book|remind me to)?|could you (?:please )?(?:add|put|make|create|set up|schedule|book|remind me to)?|would you (?:please )?|remind me to|remind me about|remind me|remember to|don'?t (?:let me )?forget (?:to|about)?|make sure (?:to|i|that i)|be sure to|got to|need to|have to|must|please|probably|really|definitely|just|actually)\s*""", RegexOption.IGNORE_CASE)
    private val ALL_DAY = Regex("""\b(?:the\s+)?(?:all[- ]day|whole day|any ?time|no time)\b""", RegexOption.IGNORE_CASE)
    private val LOCATION = Regex("""\b(?:at|in)\s+(?!\d)(?:the\s+)?((?:room\s+\d+|[A-Z][\w']*(?:\s+[A-Z][\w']*){0,2}|library|gym|office|home|park|clinic|lab|cafe|caf\u00e9|station|campus|pool|studio|hall|church|mosque|temple|hospital|school|uni|university|college|work|zoom|teams|online)(?:\s+\d+)?)(?=[,.;]|\s|$)""")
    private val CALENDAR_NAME = Regex("""\bin\s+(?:the|my)\s+([A-Za-z][\w ]{1,20}?)\s+calendar\b""", RegexOption.IGNORE_CASE)
    private val LINK_CALENDAR = Regex("""\b(?:put it on|add it to|also on|add to|on)\s+(?:the|my)\s+calendar(?:\s+too)?\b|\bcalendar too\b""", RegexOption.IGNORE_CASE)
    /** "Add a task:", "task: …" — explicit, so never an event. */
    private val SAYS_TASK = Regex("""\b(?:add|create|new|make)?\s*(?:a\s+)?task\s*(?:[:\-]|\bto\b)|\bas a task\b|\bto ?do list\b""", RegexOption.IGNORE_CASE)
    private val CREATE_LEAD = Regex("""^\s*(?:i have to|i have|i've got|i got|i need to|i need|i must|i should|i want to|i'd like to|i gotta|gotta|remind me to|remind me about|remind me|remember to|don'?t (?:let me )?forget|make sure|add|create|schedule|book|put|pop|stick|chuck|bang|pencil|slot|squeeze|make|plan|set up|sort out|new|there'?s|there is|we have|we've got|my \w+ is|can you|could you|let'?s)\b""", RegexOption.IGNORE_CASE)
    private val QUESTION = Regex("""^\s*(what|what's|whats|when|when's|where|how|how many|how much|do i|do we|did i|is there|are there|am i|have i|which|who|can you tell|tell me|give me|show me|list|summarise|summarize|read me|check)\b""", RegexOption.IGNORE_CASE)
    // "finish X" and "complete X" are things to do; only the past tense and "done with" mean it happened.
    private val ACTION = Regex("""^\s*(?:please\s+|i\s+|i've\s+|i have\s+)?(cancel|delete|remove|clear|drop|done with|i'm done with|finished|completed|mark|tick off|tick|check off|cross off|move|reschedule|push|shift|postpone|delay|bring forward|rename|change|update|edit)\b""", RegexOption.IGNORE_CASE)

    /** Text that ends just before a day said as a deadline: "by", "before", "no later than". */
    private val BY_DAY = Regex("""(?i)\b(?:by|before|no later than|due(?: by| on)?)\s+(?:this\s+|next\s+|the\s+)?$""")

    fun read(text: String, today: LocalDate): Signals {
        val lower = text.lowercase()
        // A day after "by" or "before" is a deadline, not a day it happens on (7.4.0: "call the bank
        // Thursday at 3pm by Friday" was a weekly Thursday and Friday event).
        val allHits = DAY.findAll(text).toList()
        val byHits = allHits.filter { BY_DAY.containsMatchIn(text.substring(0, it.range.first)) }
        val dayHits = if (byHits.isNotEmpty() && byHits.size < allHits.size) allHits - byHits.toSet() else allHits
        val days = dayHits.mapNotNull { day(it.groupValues[1]) }.distinct()
        val plural = dayHits.any { it.groupValues[2].isNotEmpty() }
        val recurring = days.isNotEmpty() && (plural || days.size >= 2 || Regex("""\b(every|each|weekly)\b|\ball\s+(mon|tue|wed|thu|fri|sat|sun)""").containsMatchIn(lower))
        val daily = Regex("""\b(every day|everyday|daily|each day)\b""").containsMatchIn(lower)

        var start: LocalTime? = null; var end: LocalTime? = null
        TIME_RANGE.find(text)?.let { m ->
            val endMer = m.groupValues[6].lowercase()
            val startMer = m.groupValues[3].lowercase().ifBlank { endMer }
            val s = time(m.groupValues[1], m.groupValues[2], startMer)
            val e = time(m.groupValues[4], m.groupValues[5], endMer)
            if (s != null && e != null) {
                // "11 to 1pm" — the start is before noon.
                start = if (m.groupValues[3].isBlank() && s.isAfter(e)) s.minusHours(12) else s
                end = e
            }
        }
        // "in the evening" qualifies the number, so it is read before the plain "at 7:30" form.
        if (start == null) PART_OF_DAY.find(text)?.let { m ->
            val h = (m.groupValues[1].ifBlank { m.groupValues[4] }).toIntOrNull(); val mi = (m.groupValues[2].ifBlank { m.groupValues[5] }).toIntOrNull() ?: 0
            val part = (m.groupValues[3].ifBlank { m.groupValues[6] }).lowercase()
            if (h != null) start = runCatching { LocalTime.of(if (part == "morning" || h >= 12) h % 24 else h + 12, mi) }.getOrNull()
        }
        if (start == null) AT_TIME.find(text)?.let { m -> start = time(m.groupValues[1], m.groupValues[2], m.groupValues[3]) }
        // "at 10", "from 8": a bare hour after those words is a time, read the way people mean
        // it — mornings from seven to eleven, afternoons and evenings from one to six.
        if (start == null) BARE_HOUR.find(text)?.let { m ->
            val h = m.groupValues[1].toIntOrNull()
            if (h != null && h in 1..12) start = runCatching { LocalTime.of(if (h in 1..6) h + 12 else h, 0) }.getOrNull()
        }
        if (start == null) TIME.findAll(text).firstOrNull { it.groupValues[3].isNotBlank() || it.groupValues[2].isNotBlank() }
            ?.let { m -> start = time(m.groupValues[1], m.groupValues[2], m.groupValues[3]) }
        if (start == null) when {
            Regex("""\bnoon\b""").containsMatchIn(lower) -> start = LocalTime.NOON
            Regex("""\bmidnight\b""").containsMatchIn(lower) -> start = LocalTime.MIDNIGHT
        }

        val duration = DURATION.find(text)?.let { m ->
            var n = when (m.groupValues[1].lowercase()) { "a", "an", "one" -> 1.0; "two" -> 2.0; "three" -> 3.0; "half an", "half a" -> 0.5; else -> m.groupValues[1].toDoubleOrNull() ?: 1.0 }
            if (m.groupValues[3].isNotBlank()) n += 0.5 // "an hour and a half"
            val unit = m.groupValues[2].lowercase()
            if (unit.startsWith("h")) (n * 60).toInt() else n.toInt()
        }
        val weeks = WEEKS.find(text)?.let { m -> word(m.groupValues[1]) }
        fun minutesOf(numWord: String, unit: String): Int {
            val n = word(numWord) ?: 1
            return when { unit.lowercase().startsWith("h") -> n * 60; unit.lowercase().startsWith("d") -> n * 1440; else -> n }
        }
        val reminder = REMIND.find(text)?.let { m -> minutesOf(m.groupValues[1], m.groupValues[2]) }
            ?: REMIND2.find(text)?.let { m -> minutesOf(m.groupValues[1], m.groupValues[2]) }
            ?: if (Regex("""\bremind(?:er)?\b.*\bat (?:the )?time\b""").containsMatchIn(lower)) 0 else null

        var date: LocalDate? = null
        when {
            Regex("""\bday after tomorrow\b""").containsMatchIn(lower) -> date = today.plusDays(2)
            Regex("""\btomorrow\b""").containsMatchIn(lower) -> date = today.plusDays(1)
            Regex("""\btoday\b|\btonight\b""").containsMatchIn(lower) -> date = today
        }
        // "30 September 3-4pm": the day-first form wins, or "September 3" would be read out of the time range.
        if (date == null) DAY_MONTH.find(text)?.let { m -> date = monthDay(m.groupValues[2], m.groupValues[1], today) }
        if (date == null) MONTH_DAY.find(text)?.let { m -> date = monthDay(m.groupValues[1], m.groupValues[2], today) }
        if (date == null) ORDINAL.find(text)?.let { m ->
            val d = m.groupValues[1].toInt()
            date = runCatching { today.withDayOfMonth(d) }.getOrNull()?.let { if (it.isBefore(today)) it.plusMonths(1) else it }
        }
        if (date == null) IN_DAYS.find(text)?.let { m -> date = today.plusDays((word(m.groupValues[1]) ?: 1).toLong()) }
        if (date == null) when {
            Regex("""\bnext week\b""", RegexOption.IGNORE_CASE).containsMatchIn(text) -> date = today.next(DayOfWeek.MONDAY)
            Regex("""\bthis weekend\b""", RegexOption.IGNORE_CASE).containsMatchIn(text) -> date = today.nextOrSame(DayOfWeek.SATURDAY)
            Regex("""\bnext month\b""", RegexOption.IGNORE_CASE).containsMatchIn(text) -> date = today.plusMonths(1)
            Regex("""\bin a week\b""", RegexOption.IGNORE_CASE).containsMatchIn(text) -> date = today.plusWeeks(1)
            Regex("""\bin a (?:fortnight|couple of weeks)\b""", RegexOption.IGNORE_CASE).containsMatchIn(text) -> date = today.plusWeeks(2)
        }
        // "next Tuesday" / "on Tuesday" / "this Friday": one weekday, not a series.
        var mention: DayOfWeek? = null
        if (date == null && !recurring && days.size == 1) {
            val d = days.first()
            val next = Regex("""\bnext\s+${d.name.take(3)}""", RegexOption.IGNORE_CASE).containsMatchIn(text)
            var target = today.nextOrSame(d)
            if (next && target == today) target = target.plusWeeks(1)
            if (target == today && start != null && start!!.isBefore(LocalTime.now())) target = target.plusWeeks(1)
            date = target; mention = d
        }

        // A chore verb up front ("Review the CV by Friday 3pm") is a task even when a time follows;
        // otherwise appointment words, a time range, or "I have X at 3pm" read as an event.
        // A chore verb after any request wrapper means a task, whatever nouns follow it.
        // "Book club", "Study group": a verb that is really the first word of a gathering's name.
        val choreVerb = choreVerb(text) &&
            !VERB_NAMED_EVENT.containsMatchIn(stripLead(text)) && !VERB_NAMED_EVENT.containsMatchIn(stripLead(LEAD_DAY.replace(text, "")))
        val eventWords = !choreVerb && EVENT_WORDS.containsMatchIn(text)
        val looksEvent = !choreVerb && (end != null || eventWords || (EVENT_LEAD.containsMatchIn(text) && start != null))
        val location = LOCATION.find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() && !DAY.containsMatchIn(it) && !MONTH_DAY.containsMatchIn(it) }
        val calendarName = CALENDAR_NAME.find(text)?.groupValues?.get(1)?.trim()
        return Signals(
            days = if (recurring) days else emptyList(), recurring = recurring, daily = daily, dayMention = mention,
            start = start, end = end, durationMin = duration, weeks = weeks, reminderMin = reminder, date = date,
            looksEvent = looksEvent, urgent = URGENT.containsMatchIn(text) && !NOT_URGENT.containsMatchIn(text),
            eventWords = eventWords, choreVerb = choreVerb,
            deadline = Regex("""\b(by|due|due date|deadline|before the|cut ?off|hand in by|in by)\b""", RegexOption.IGNORE_CASE).containsMatchIn(text),
            lowPriority = NOT_URGENT.containsMatchIn(text),
            weekdays = Regex("""\b(every weekday|weekdays|each weekday|on weekdays)\b""", RegexOption.IGNORE_CASE).containsMatchIn(text),
            monthly = Regex("""\b(every month|monthly|each month)\b""", RegexOption.IGNORE_CASE).containsMatchIn(text),
            allDay = mentionsAllDay(text),
            location = location, calendarName = calendarName,
            linkCalendar = LINK_CALENDAR.containsMatchIn(text),
        )
    }

    /**
     * The reading every new item is built from: [read] decides what kind of thing it is, and the
     * slot parser ([Slots]) supplies the facts — day, times, length, reminder, repeats, place —
     * because it is the one that takes each fact's words out of the name as it reads them.
     */
    fun readAll(text: String, today: LocalDate): Signals {
        val base = read(text, today)
        val r = Slots.read(text, today)
        val weeklyDays = if (r.repeat == Slots.Rep.WEEKLY && r.days.isNotEmpty()) r.days else null
        return base.copy(
            start = r.start ?: base.start,
            end = r.end ?: base.end,
            durationMin = r.durationMin ?: base.durationMin,
            reminderMin = when (r.reminderMin) { null -> base.reminderMin; Slots.NO_REMINDER -> com.quadrant.core.data.Reminder.NONE; else -> r.reminderMin },
            date = r.date ?: base.date,
            // Weekdays or every day: no single days to list ("Monday to Friday" is not Mon & Fri).
            days = weeklyDays ?: if (r.repeat == Slots.Rep.WEEKDAYS || r.repeat == Slots.Rep.DAILY) emptyList() else base.days,
            // The slot reader decides repeats: "remind me before each" is not "every Tuesday".
            recurring = weeklyDays != null,
            daily = r.repeat == Slots.Rep.DAILY || base.daily,
            weekdays = r.repeat == Slots.Rep.WEEKDAYS || base.weekdays,
            monthly = r.repeat == Slots.Rep.MONTHLY || base.monthly,
            yearly = r.repeat == Slots.Rep.YEARLY,
            every = r.every,
            until = r.until,
            count = r.count,
            dayMention = if (r.date != null) null else base.dayMention,
            allDay = r.allDay || base.allDay,
            location = r.location ?: base.location,
            urgent = r.box == null && (r.urgent || base.urgent),
            lowPriority = r.box == null && (r.low || base.lowPriority),
            box = r.box,
            deadline = r.deadline || base.deadline,
            byDate = r.byDate,
            looksEvent = base.looksEvent || (!base.choreVerb && r.end != null),
        )
    }

    /** The name, as the slot parser leaves it once every fact has taken its words. */
    fun slotTitle(text: String, today: LocalDate): String = Slots.read(text, today).title

    private val VERB_NAMED_EVENT = Regex("""^\s*(?:the\s+|my\s+|a\s+)?(?:book club|study group|study session|study hall|run club|running club|reading group|practice session|review session|revision session|plan(?:ning)? meeting|check[- ]in|stand[- ]?up)\b""", RegexOption.IGNORE_CASE)

    fun isQuestion(text: String): Boolean = text.trim().endsWith("?") || QUESTION.containsMatchIn(text)

    /** Asking about what they already have, rather than describing something to add or change. */
    fun asksAboutTheirDay(text: String): Boolean {
        if (!isQuestion(text) || isActionRequest(text)) return false
        // "Check the oil tomorrow", "List the things to buy" — a chore verb with an object.
        if (choreVerb(text) || saysTask(text) || wantsNote(text)) return false
        return true
    }
    fun choreVerb(text: String): Boolean = stripLead(LEAD_DAY.replace(text, "")).let { t -> TASK_VERB.containsMatchIn(t) || TASK_VERB_BARE.containsMatchIn(t) }

    /** A day said first ("On Wednesday I have to book a haircut", 7.7.2): the chore comes after it. */
    private val LEAD_DAY = Regex("""^\s*(?:(?:on|this|next|this coming|coming)\s+)?(?:mon|tue|tues|wed|thu|thur|thurs|fri|sat|sun)(?:day|nesday|sday|urday)?\b[,\s]*|^\s*(?:today|tomorrow|tonight)\b[,\s]*""", RegexOption.IGNORE_CASE)
    /** Removes "I have to", "Add a task:", "Please" and friends from the front. */
    fun stripLead(text: String): String {
        var t = text.trim(); var prev: String
        do { prev = t; t = ANY_LEAD.replace(t, "").trimStart() } while (t != prev && t.isNotBlank())
        return t.ifBlank { text }
    }
    /** Reads like an instruction to add something, even without a time in it. */
    fun looksLikeCreate(text: String): Boolean = CREATE_LEAD.containsMatchIn(text) || choreVerb(text)
    fun saysTask(text: String): Boolean = SAYS_TASK.containsMatchIn(text) || REMINDER_LEAD.containsMatchIn(text) || DEADLINE_OF.containsMatchIn(text)

    /** "Remind me about the parking permit" — something to do, even with no verb in it. */
    private val REMINDER_LEAD = Regex("""^\s*(?:please\s+)?(?:remind me (?:to|about)|don'?t (?:let me )?forget (?:to|about)|make sure (?:i|to)|remember to)\b""", RegexOption.IGNORE_CASE)

    /** "The deadline for the report is Friday", "the essay is due Friday". */
    private val DEADLINE_OF = Regex("""\b(?:deadline|due date|cut ?off)\s+(?:for|on)\b|\bis due\b""", RegexOption.IGNORE_CASE)
    /** Names a thing a planner holds (an appointment word) or something to do about one. */
    fun mentionsPlannerThing(text: String): Boolean = EVENT_WORDS.containsMatchIn(text) || choreVerb(text)

    /** Two or more things joined up — the model splits those, not the fast path. */
    /** Which action verb opens the request, as the model's intent word. */
    fun actionVerb(text: String): String = when (ACTION.find(text)?.groupValues?.get(1)?.lowercase()) {
        "cancel", "delete", "remove", "clear", "drop" -> "delete"
        "done with", "i'm done with", "finished", "completed", "tick off", "tick", "check off", "cross off" -> "done"
        "mark" -> if (quadrantMention(text) != null) "move" else "done"
        "move", "change", "update", "edit" -> if (quadrantMention(text) != null) "move" else "reschedule"
        else -> "reschedule"
    }

    private val JUNK_TARGETS = setOf("do", "do first", "schedule", "delegate", "eliminate", "done", "complete", "completed", "delete", "remove", "move", "reschedule", "today", "tomorrow", "task", "event", "note", "null", "none", "it", "this", "that")
    /** A target the model made up out of the verb or the destination rather than the item. */
    /** Short enough, and made only of the pieces a question asks for. */
    fun looksLikeAnAnswer(text: String): Boolean {
        val t = text.trim()
        if (t.length > 40) return false
        return t.split(Regex("""\s+""")).size <= 6
    }

    fun isJunkTarget(t: String): Boolean {
        val x = t.trim().lowercase().trim('"', '.', ',')
        return x in JUNK_TARGETS || DAY.matches(x) || x.length < 3 || Regex("""^\d""").containsMatchIn(x)
    }
    private val MATRIX_LINK = Regex("""\b(?:add|put|copy|mirror|link|move|show|include)\b(.*?)\b(?:to|in|into|on|onto)\s+(?:the\s+|my\s+)?(matrix|do first|schedule|delegate|eliminate)\b""", RegexOption.IGNORE_CASE)

    /**
     * "Add the dentist to the matrix", "put my lecture in Do first" — what to mirror, and
     * which box it lands in. Null when the request is not about the matrix at all.
     */
    /**
     * "Buy milk isn't important, move it to Eliminate", "the dentist clashes with work; push it to
     * Friday": the first part names one of their things, the second does something to "it". Read as
     * the second part with the name put in, or null when no thing of theirs is named first (7.6.10).
     */
    fun antecedent(text: String, tasks: List<Task>, events: List<Event>, notes: List<Note>): String? {
        // A thing picked with @ or handed over already says what "it" is.
        if ('@' in text || NoteHandoff.isToken(text) || Focus.isToken(text)) return null
        val m = IT_LATER.find(text.trim()) ?: return null
        val head = m.groups["head"]!!.value
        val names = tasks.filter { !it.done && !it.inTrash }.map { it.text } + events.filter { !it.isGenerated && !it.inTrash }.map { it.title } +
            notes.filter { !it.inTrash }.map { it.title }
        val named = names.filter { it.length >= 3 && Regex("\\b" + Regex.escape(it) + "\\b", RegexOption.IGNORE_CASE).containsMatchIn(head) }.maxByOrNull { it.length } ?: return null
        val verb = m.groups["verb"]!!.value; val rest = m.groups["rest"]!!.value
        // "…isn't urgent, schedule it": the box, not a new "schedule Water the plants" (29 Nov).
        if (verb.lowercase() in setOf("schedule", "delegate", "eliminate") && rest.isBlank()) return "move $named to ${verb.lowercase()}"
        return "$verb $named$rest"
    }
    private val IT_LATER = Regex("""^(?<head>[^,;]{3,80}?)\s*[,;]\s*(?:so\s+|just\s+|please\s+|can you\s+|could you\s+)*(?<verb>move|put|drop|push|bump|shift|mark|make|set|change|rename|delete|remove|tick off|tick|pin|unpin|schedule|reschedule|cancel|delegate|eliminate)\s+(?:it|that)\b(?<rest>.*)$""", RegexOption.IGNORE_CASE)

    fun matrixLink(text: String): Pair<String, Quadrant>? {
        val m = MATRIX_LINK.find(text) ?: return null
        val box = when (m.groupValues[2].lowercase()) {
            "do first" -> Quadrant.DO
            "delegate" -> Quadrant.DELEGATE
            "eliminate" -> Quadrant.ELIMINATE
            "schedule" -> Quadrant.SCHEDULE
            else -> Quadrant.SCHEDULE
        }
        var target = m.groupValues[1].trim()
        target = target.replace(Regex("""^(?:the|my|that|this|it|a|an)\s+""", RegexOption.IGNORE_CASE), "")
        target = target.replace(Regex("""\s+(?:event|appointment|calendar event)$""", RegexOption.IGNORE_CASE), "")
        target = target.replace(Regex("""^(?:calendar\s+)?event\s+""", RegexOption.IGNORE_CASE), "")
        target = target.trim().trim('"', '\'')
        // "move it to Eliminate" names nothing: "it" isn't a title, and must never match "Lunch w-it-h Sam" (7.6.10).
        if (target.length < 3 || target.lowercase() in setOf("it", "that", "this", "them", "these", "those", "one")) return null
        return target to box
    }

    fun quadrantMention(text: String): Quadrant? {
        val t = text.lowercase()
        return when {
            Regex("""\b(to|into|in)\s+(?:the\s+)?(do first|do)\b""").containsMatchIn(t) -> Quadrant.DO
            Regex("""\b(to|into|in)\s+(?:the\s+)?schedule\b""").containsMatchIn(t) -> Quadrant.SCHEDULE
            Regex("""\b(to|into|in)\s+(?:the\s+)?delegate\b""").containsMatchIn(t) -> Quadrant.DELEGATE
            Regex("""\b(to|into|in)\s+(?:the\s+)?eliminate\b""").containsMatchIn(t) -> Quadrant.ELIMINATE
            else -> null
        }
    }
    /** The part of a multi-item request that belongs to [title]: the segment sharing most of its words. */
    fun segmentFor(text: String, title: String): String {
        val segments = text.split(Regex("""\s*(?:;|\.\s|\band then\b|\bthen\b|,\s*and\b|\band\s+(?=(?:i|also|a|an|the|my)\b|[A-Z]))\s*""")).map { it.trim() }.filter { it.isNotBlank() }
        if (segments.size <= 1 || title.isBlank()) return text
        val words = title.lowercase().split(Regex("""\W+""")).filter { it.length > 2 }
        return segments.maxByOrNull { seg -> words.count { w -> seg.lowercase().contains(w) } }?.takeIf { seg -> words.any { w -> seg.lowercase().contains(w) } } ?: text
    }
    /** "Write a note: ideas for the essay - climate" → "Ideas for the essay". */
    fun noteTitle(text: String): String {
        val body = noteBody(text)
        thatFact(body)?.let { return it.first }
        saysSplit(body)?.let { return it.first.trim('"', '\'', '“', '”').take(60).replaceFirstChar { c -> c.uppercase() } }
        val head = body.split(Regex("""\s*(?:[:\-\u2014]|\.\s|\n|,\s)\s*"""), limit = 2)[0]
        return head.trim().trim('"', '\'').take(60).replaceFirstChar { it.uppercase() }
    }
    /**
     * "Book club that says read chapter 4", "Ideas saying try the new cafe", "Gate code with "4417""
     * (7.6.10): the note's name, then its words. Null when the request isn't shaped that way.
     */
    /**
     * "A note that the gate code is 4417" (brain file G17): the thing the fact is about names the
     * note (“Gate code”) and the fact, as a sentence, is its words ("The gate code is 4417").
     */
    fun thatFact(body: String): Pair<String, String>? {
        val m = THAT_FACT.matchEntire(body.trim().trimEnd('.')) ?: return null
        val subject = m.groupValues[2].trim()
        if (subject.split(Regex("\\s+")).size > 5) return null
        val sentence = (m.groupValues[1] + subject + " " + m.groupValues[3] + " " + m.groupValues[4]).trim().replace(Regex("\\s+"), " ")
        return subject.replaceFirstChar { it.uppercase() } to sentence.replaceFirstChar { it.uppercase() } + "."
    }
    private val THAT_FACT = Regex("""^that\s+((?:the|my|our|their|his|her)\s+)?(.+?)\s+(is|are|was|were|goes|lives|sits|stays)\s+(.+)$""", RegexOption.IGNORE_CASE)

    fun saysSplit(body: String): Pair<String, String>? {
        val m = SAYS.find(body) ?: QUOTED_WITH.find(body) ?: return null
        val name = m.groupValues[1].trim().trimEnd(',')
        val words = m.groupValues[2].trim().trim('"', '“', '”')
        return if (name.isBlank() || words.isBlank()) null else name to words
    }
    private val SAYS = Regex("""^(.{1,60}?)\s*,?\s+(?:(?:that|which|and it)\s+(?:says|reads|goes)|saying|with the (?:text|words?))\s*:?\s+(.+)$""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val QUOTED_WITH = Regex("""^(.{1,60}?)\s+with\s+["“](.+?)["”]\s*$""", RegexOption.IGNORE_CASE)

    /** "checklist: milk, eggs" → "[ ] milk\n[ ] eggs"; otherwise the body as written. */
    fun checklistify(body: String): String {
        val m = Regex("""^\s*(?:checklist|check list|to-?do list|list)\s*[:\-]\s*(.+)$""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(body) ?: return body
        return m.groupValues[1].split(Regex("""\s*(?:,|;|\n)\s*""")).filter { it.isNotBlank() }.joinToString("\n") { "[ ] " + it.trim() }
    }
    fun mentionsAllDay(text: String): Boolean = Regex("""\b(all day|all-day|whole day|any ?time|no time)\b""", RegexOption.IGNORE_CASE).containsMatchIn(text)
    /** Starts like something done to an existing item, so nothing new should ever be invented from it. */
    /**
     * "Cancel the dentist" acts on something that exists; "cancel the parking permit on the
     * 11th for 15 minutes" is a chore to do. Verbs that can mean either are read as a new
     * thing once the request carries the detail only a new thing has.
     */
    fun isActionRequest(text: String): Boolean {
        if (!ACTION.containsMatchIn(text)) return false
        val verb = ACTION.find(text)?.groupValues?.get(1)?.lowercase().orEmpty()
        if (verb !in AMBIGUOUS_VERBS) return true
        val plan = Regex("""\bfor\s+(?:about\s+)?(?:\d+|an?|one|two|three|half)\s*(?:hours?|hrs?|h|minutes?|mins?|m)\b""", RegexOption.IGNORE_CASE)
        val remind = Regex("""\bremind(?:er)?\b""", RegexOption.IGNORE_CASE)
        return !(plan.containsMatchIn(text) || remind.containsMatchIn(text) || saysTask(text))
    }

    private val AMBIGUOUS_VERBS = setOf("cancel", "update", "change", "edit", "clear", "drop", "complete", "completed", "mark")
    fun isAmbiguousAction(text: String): Boolean = ACTION.find(text)?.groupValues?.get(1)?.lowercase() in AMBIGUOUS_VERBS

    /** The thing an action request names: what follows the verb, before any date/time words. */
    fun actionTarget(text: String): String {
        var t = text.trim().split(Regex("""[.;\n]"""))[0]
        t = ACTION.replace(t, "")
        t = t.replace(Regex("""^\s*(?:with|the|my|off)\s+""", RegexOption.IGNORE_CASE), "")
        t = t.replace(Regex("""^\s*(?:task|event|note|appointment|meeting|reminder)\s+(?:the|my|called|named)?\s*""", RegexOption.IGNORE_CASE), "")
        t = t.replace(Regex("""^\s*(?:the|my)\s+""", RegexOption.IGNORE_CASE), "")
        t = t.replace(Regex("""\s+(?:to|for|until|till|by|on|at|as done|as complete|as finished|from)\b.*$""", RegexOption.IGNORE_CASE), "")
        t = t.replace(Regex("""\s+(?:task|event|note|appointment|meeting)$""", RegexOption.IGNORE_CASE), "")
        return t.trim().trim(',', '-', ':', ' ')
    }
    fun wantsNote(text: String): Boolean = NOTE_WORDS.containsMatchIn(text)

    /** The note's text: what follows "note:" / "write a note" if there is such a lead-in. */
    fun noteBody(text: String): String {
        val m = NOTE_WORDS.find(text) ?: return text.trim()
        return text.substring(m.range.last + 1).trimStart(':', '-', ' ', '—').replace(Regex("""^(?:titled|called|named)\s+""", RegexOption.IGNORE_CASE), "").trim()
    }

    private val GENERIC = setOf("reminder", "reminders", "task", "tasks", "event", "events", "note", "notes", "item", "schedule", "appointment", "thing", "todo", "to do", "new item", "new event", "new task",
        // Pieces of the request's wrapper that the model sometimes hands back as the title.
        "don't forget", "dont forget", "don't forget to", "remind me", "remind me to", "remember", "remember to", "i have to", "i need to", "please", "add a task", "add task", "new", "add")
    /** Always a request wrapper, never the thing itself. */
    private val LEAD = Regex("""^(?:(?:add|create|new)\s+a\s+(?:task|note|event|reminder)\s*[:\-]?|(?:a\s+)?(?:task|event|reminder)\s*[:\-]|i have to|i have|i've got|i got|i need to|i need|i want to|i'd like to|i must|i should|i'm|please|can you|could you|remind me to|remind me about|remind me|remember to|don'?t (?:let me )?forget (?:to|about)?|make sure (?:i|to)|note to|note that|there'?s a|there'?s|there is a|there is|we have|we've got|my)\s+""", RegexOption.IGNORE_CASE)
    /** Casual verbs for putting something somewhere; the thing itself is what follows. */
    private val LEAD_CASUAL = Regex("""^(?:pencil (?:in|me in for)|stick|chuck|pop|bang|slot|squeeze|put|add|schedule|set up|sort out|make)\s+(?:in\s+|down\s+)?(?:a\s+|an\s+|the\s+|my\s+)?|^book\s+(?:in\s+)?(?:a\s+|an\s+|the\s+|my\s+)?(?=(?:dentist|doctor|gp|vet|appointment|meeting|lesson|haircut|class|session|call|table|massage|checkup|check-up|physio|therapy|interview|consultation)\b)""", RegexOption.IGNORE_CASE)
    // "Book a dentist appointment" is the appointment; "book the car service" or "book flights"
    // is the job of booking, so "book" stays in the name.
    /** Request verbs that are stripped only when what follows is plainly the item ("Schedule Book club", "Add a task"). */
    private val LEAD_VERB = Regex("""^(?:add|create|schedule|set up|put|make|book|plan|remind)\s+(?=[A-Z]|a\s+(?:task|note|event|reminder)\b|task\b|note\b|event\b)""")
    private val FILLER = Regex("""\b(?:and\s+|also\s+|then\s+)?(?:put it on|add it to|on|also on|add to)\s+(?:the|my)\s+calendar(?:\s+too)?\b|\bin\s+(?:the|my)\s+\w+\s+calendar\b|\b(?:it's|its|it is|this is)?\s*(?:urgent|urgently|asap|top priority|high priority|not urgent|low priority|no rush|whenever|someday|important and urgent|important)\b""", RegexOption.IGNORE_CASE)

    /**
     * The model's title when it is real; otherwise one carved out of the request with the
     * dates, times, repeats and reminders stripped away.
     */
    /**
     * Spelling that means the same thing, made one spelling — mostly what dictation writes:
     * "3:00 p.m." is "3:00 pm" (the dots used to leave a stray "p" in the title).
     */
    fun normalise(text: String): String = Naming.spoken(text)
        // A single line pasted from a list keeps its bullet or checkbox; it is not part of the thing.
        .let { t -> if (t.lines().count { it.isNotBlank() } == 1) t.replace(Regex("""^\s*(?:[-*•·]+|\d{1,2}[.)]|\[[ xX]?\]|[☐☑□○])\s+"""), "") else t }
        .replace(Regex("""\b([ap])\.\s?m\.?(?=\s|$|[,;!?])""", RegexOption.IGNORE_CASE)) { m -> m.groupValues[1].lowercase() + "m" }
        // "Great, add brunch at 11 then": the "great," and the "then" are talk, not the thing.
        .replace(Regex("""^\s*(?:(?:great|ok|okay|cool|perfect|nice|alright|all right|sure|awesome|lovely|brilliant|right)[,!.]+\s+)+(?=\S)""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""(?<=\S)\s+then\s*([.!?]*)$""", RegexOption.IGNORE_CASE), "$1")

    fun title(model: String, text: String): String {
        val clean = model.trim().trimEnd('.', '!')
        val lower = clean.lowercase()
        val words = lower.split(Regex("""\W+""")).filter { it.length > 2 }
        val inText = words.count { text.lowercase().contains(it) }
        val cleaned = derive(clean).ifBlank { clean }
        val timeOnly = clean.isNotBlank() && derive(clean).isBlank()
        // Two thirds of its content words must actually appear in the request; less than that and
        // the model is echoing something else (it sometimes replays the previous answer).
        val real = clean.isNotBlank() && !timeOnly && lower !in GENERIC && (words.isEmpty() || inText * 3 >= words.size * 2)
        val derived = derive(text)
        if (real) {
            // The person's own fuller wording wins over a clipped model title ("Finish Invoice" vs "Finish the invoice for Sam").
            val dWords = derived.lowercase().split(Regex("""\W+""")).filter { it.length > 2 }
            return if (derived.length > cleaned.length && words.all { it in dWords }) derived else cleaned.replaceFirstChar { it.uppercase() }
        }
        return derived.ifBlank { clean.replaceFirstChar { it.uppercase() } }
    }

    private fun derive(text: String): String {
        var t = text.trim().split(Regex("""[.;\n]"""))[0]
        t = t.replace(Regex("""\s*\bnote\s*[:\-]\s*""", RegexOption.IGNORE_CASE), " ")
        // "Friday night", "tomorrow morning": the part of the day goes with the day.
        t = t.replace(Regex("""\b((?:mon|tues|wednes|thurs|fri|satur|sun)day|tomorrow|today)\s+(?:morning|afternoon|evening|night)\b""", RegexOption.IGNORE_CASE), "$1")
        // "Every weekday I have standup": how often comes first, then the lead.
        t = t.replace(Regex("""^\s*(?:every\s+weekday|on\s+weekdays|weekdays|every\s+day|each\s+day|every\s+(?:morning|evening|night))\s*,?\s*""", RegexOption.IGNORE_CASE), "")
        t = stripLead(t)
        t = LEAD.replace(t, "")
        t = LEAD_VERB.replace(t, "")
        listOf(TIME_RANGE, PART_OF_DAY, AT_TIME, DURATION, WEEKS, REMIND, REMIND2, MONTH_DAY, DAY_MONTH, ORDINAL, IN_DAYS, FILLER, LOCATION, ALL_DAY).forEach { t = it.replace(t, " ") }
        t = t.replace(Regex("""\b(every|each|this|next|on|at|from|tomorrow|today|tonight|weekly|daily|all)\s+(?=\b(mon|tue|tues|wed|wednes|thu|thur|thurs|fri|sat|satur|sun)\w*)""", RegexOption.IGNORE_CASE), " ")
        t = DAY.replace(t, " ")
        t = t.replace(Regex("""\b(every day|everyday|daily|weekly|tomorrow|today|tonight|next week|this week|and|&|,|then)\s*$""", RegexOption.IGNORE_CASE), " ")
        t = t.replace(Regex("""\b(tomorrow|today|tonight|everyday|every day|daily|weekly)\b""", RegexOption.IGNORE_CASE), " ")
        // Days named against another day rather than against the calendar: "the day after",
        // "the next day". They tell us when, so they must not end up in the name.
        t = t.replace(Regex("""\b(?:the\s+)?day\s+after(?:\s+tomorrow)?\b|\bthe\s+(?:next|following)\s+day\b|\b(?:the\s+)?day\s+before\b""", RegexOption.IGNORE_CASE), " ")
        t = t.replace(TIME_STRICT, " ")
        // "at noon", "tomorrow morning", "this evening": when, not what.
        t = t.replace(Regex("""\b(?:at\s+)?(?:noon|midday|midnight)\b|\b(?:this|in\s+the|tomorrow|first\s+thing\s+in\s+the)?\s*(?:morning|afternoon|evening)\b\s*$""", RegexOption.IGNORE_CASE), " ")
        // Joiners left dangling by what was stripped ("school and", "gym on").
        // Separators left stranded by the words that were taken out ("lunch with sam & & 9am").
        var sep: String
        do { sep = t; t = t.replace(Regex("""(?:\s*[,&]|\s+and)\s*(?=[,&]|and\b|$)""", RegexOption.IGNORE_CASE), " ").replace(Regex("""\s{2,}"""), " ") } while (t != sep)
        val trailing = Regex("""\s*\b(and|&|,|at|on|from|for|to|in|the|every|each|by|due|until|till|before|with|remind me|remind|a|an)\s*$""", RegexOption.IGNORE_CASE)
        var prev: String
        do { prev = t; t = trailing.replace(t, "") } while (t != prev)
        t = t.replace(Regex("""\s+"""), " ").trim().trim(',', '-', ':', ' ')
        t = LEAD.replace(t, "")
        t = LEAD_CASUAL.replace(t, "")
        t = t.replace(Regex("""^(?:a|an|the)\s+""", RegexOption.IGNORE_CASE), "")
        t = t.replace(Regex("""^(?:the\s+)?(?:deadline|due date|cut ?off)\s+(?:for|on)\s+(?:the\s+|my\s+)?""", RegexOption.IGNORE_CASE), "")
        t = t.replace(Regex("""\s+is$""", RegexOption.IGNORE_CASE), "")
        t = t.replace(Regex("""\s*,\s*,+"""), ",").replace(Regex("""(\s*,\s*)+$"""), "").replace(Regex("""^(\s*,\s*)+"""), "")
        t = t.replace(Regex("""\s+,"""), ",")
        do { prev = t; t = trailing.replace(t, "") } while (t != prev)
        t = t.trim().trim(',', '-', ':', ' ')
        return t.split(" ").take(8).joinToString(" ").replaceFirstChar { it.uppercase() }
    }

    fun day(s: String): DayOfWeek? = when (s.lowercase().take(3)) {
        "mon" -> DayOfWeek.MONDAY; "tue" -> DayOfWeek.TUESDAY; "wed" -> DayOfWeek.WEDNESDAY; "thu" -> DayOfWeek.THURSDAY
        "fri" -> DayOfWeek.FRIDAY; "sat" -> DayOfWeek.SATURDAY; "sun" -> DayOfWeek.SUNDAY; else -> null
    }

    /** The first date on or after today that falls on one of [days]; today only if the time is still ahead. */
    fun firstOf(days: List<DayOfWeek>, today: LocalDate, time: LocalTime?): LocalDate {
        var d = today
        repeat(8) {
            if (d.dayOfWeek in days && (d != today || time == null || time.isAfter(LocalTime.now()))) return d
            d = d.plusDays(1)
        }
        return today
    }

    private fun time(h: String, m: String, mer: String): LocalTime? {
        var hour = h.toIntOrNull() ?: return null
        val min = m.toIntOrNull() ?: 0
        val mm = mer.lowercase().replace(".", "")
        if (mm == "pm" && hour < 12) hour += 12
        if (mm == "am" && hour == 12) hour = 0
        if (mm.isBlank() && m.isBlank()) return null // a bare number is not a time
        // "at 1:30" with no am or pm: nobody means half one in the morning. One to six is the
        // afternoon, the same rule the bare hours already follow.
        if (mm.isBlank() && hour in 1..6) hour += 12
        return runCatching { LocalTime.of(hour, min) }.getOrNull()
    }

    private fun monthDay(month: String, day: String, today: LocalDate): LocalDate? {
        val mo = kotlinx.datetime.Month.entries.firstOrNull { it.name.lowercase().startsWith(month.lowercase().take(3)) } ?: return null
        val d = day.toIntOrNull() ?: return null
        // A date that has just gone is the date the person means — "my task on Sep 30" on
        // Oct 1 is yesterday's, not one a year away. Only a date well behind us rolls forward:
        // in November, "Feb 3" is next year's.
        return runCatching { LocalDate.of(today.year, mo, d) }.getOrNull()?.let { if (it.isBefore(today.minusDays(60))) it.plusYears(1) else it }
    }

    private fun word(s: String): Int? = when (s.lowercase()) {
        "a", "an", "one" -> 1; "two" -> 2; "three" -> 3; "four" -> 4; "five" -> 5; "six" -> 6; "seven" -> 7; "eight" -> 8
        "ten" -> 10; "twelve" -> 12; "fifteen" -> 15; "thirty" -> 30
        else -> s.toIntOrNull()
    }
}
