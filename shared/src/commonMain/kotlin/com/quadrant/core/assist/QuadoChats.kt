package com.quadrant.core.assist

import com.quadrant.core.json.JSONArray
import com.quadrant.core.json.JSONObject
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import com.quadrant.core.time.*

/**
 * Quado's conversations, kept on the device (7.6.6, the user: past asks "should be a drop down that
 * rolls up or a side panel that opens and takes you to each chat individually", with a new chat
 * button and "a list of old chats the user can go back to, search"). Each chat keeps what was asked,
 * what Quado said and what it did, enough to show it again and to carry on from it ("move it to
 * Friday" still knows what "it" is). What Quado put in the app is shown, not redone: reopening a
 * chat never adds anything twice.
 */
object QuadoChats {
    /** Something an answer did, as it was shown: its kind for the icon, its name, the line under it, and whether it went in. */
    data class Item(val kind: String, val title: String, val details: String, val done: Boolean)

    /** One exchange: what was asked and what came back. */
    data class Entry(
        val user: String,
        val reply: String = "",
        val options: List<String> = emptyList(),
        val optionHeads: Map<Int, String> = emptyMap(),
        val look: String? = null,
        val demo: String? = null,
        val failed: Boolean = false,
        val items: List<Item> = emptyList(),
        val made: List<Quado.Made> = emptyList(),
        val focus: Quado.Made? = null,
        /** The options were an offer, not a question (Answer.soft): the next message is new, not an answer. */
        val soft: Boolean = false,
    ) {
        /** For Quado's next answer in this chat. */
        val turn: Quado.Turn get() = Quado.Turn(user, reply, options.isNotEmpty() && !soft, made, focus)
    }

    data class Chat(
        val id: String, val title: String, val createdAt: Long, val updatedAt: Long, val entries: List<Entry>,
        /** Named by Quado, not by the person: Quado may name it better once its model has thought it over (7.7.6). */
        val auto: Boolean = true,
    ) {
        /** The look of the answer that did the most, for the chat's mark in the list. */
        val look: String? get() = entries.lastOrNull { it.look != null && it.items.isNotEmpty() }?.look ?: entries.lastOrNull { it.look != null }?.look
        val lastLine: String get() = entries.lastOrNull()?.reply?.lineSequence()?.firstOrNull { it.isNotBlank() }?.removePrefix("## ")?.removePrefix("- ")?.trim().orEmpty()
    }

    /** Kept at most: the newest ones. */
    const val MAX = 100

    /**
     * A chat's name in a few words, the way a person would label it (7.7.6, the user: "The chat names
     * in the chat history should seriously be summarized in a few words based on what the user asked.
     * similar to how Claude names its chats"). Read from what the first exchange did when it did
     * something ("School schedule", "Dentist and essay", "Today's brief", "Dark mode"), else from the
     * question itself with the asking words taken off ("Free time on Sunday", "How to add a widget").
     * The model may then give a better one ([think]).
     */
    fun name(first: Entry): String {
        val made = first.items.filter { it.kind in setOf("task", "event", "note", "habit") }
        val user = first.user.trim()
        // A note or task handed over: what it was about.
        Regex("""^Here'?s my (?:note|task|event) [“"](.+?)[”"]""").find(user)?.let { return clip("About " + it.groupValues[1]) }
        when (first.look) {
            ReplyCard.Emblem.TODAY.name -> return if (Regex("""(?i)\bweek\b""").containsMatchIn(user)) "Week ahead" else if (Regex("""(?i)\bmonth\b""").containsMatchIn(user)) "Month ahead" else "Today's brief"
            ReplyCard.Emblem.WEEK.name -> return "Week in review"
            ReplyCard.Emblem.DAY.name -> if (made.isEmpty()) return "Plan for the day"
            ReplyCard.Emblem.EMAIL.name -> return "To dos from an email"
            ReplyCard.Emblem.GUIDE.name -> if (made.isEmpty() && Regex("""(?i)^\W*(?:show me |give me |any )?(?:your |some )?(?:tips|help)\W*$""").matches(user)) return "Tips and help"
        }
        val settings = first.items.filter { it.kind == "settings" }
        if (made.isEmpty() && settings.size == 1) return clip(settings[0].title)
        if (made.isEmpty() && settings.size > 1) return "App settings"
        val verb = Regex("""(?i)^\W*(?:(?:please|can you|could you|would you|hey quado|quado)[,\s]+)*(rename|call|move|reschedule|push|delete|remove|cancel|finish|complete|mark|tick|pin|archive|remind)""").find(user)?.groupValues?.get(1)?.lowercase()
        val acted = first.items.filter { it.kind != "settings" }
        // "Remind me to feed the cat" makes "Feed the cat": named by the thing, not "Reminder for…" (7.7.7).
        if (verb != null && verb != "remind" && acted.isNotEmpty()) {
            val word = when (verb) {
                "rename", "call" -> "Renaming"; "move", "reschedule", "push" -> "Moving"; "delete", "remove", "cancel" -> "Removing"
                "finish", "complete", "mark", "tick" -> "Finishing"; "pin" -> "Pinning"; "archive" -> "Archiving"; else -> "Reminder for"
            }
            return clip("$word ${short(acted[0].title)}")
        }
        if (made.size == 1) {
            val m = made[0]
            val repeats = Regex("""(?i)\b(?:every|weekly|daily|weekdays|to (?:mon|tue|wed|thu|fri|sat|sun))""").containsMatchIn(m.details + " " + user)
            return clip(short(m.title) + when (m.kind) { "event" -> if (repeats) " schedule" else ""; "note" -> " note"; "habit" -> " habit"; else -> "" })
        }
        if (made.size == 2) return clip("${short(made[0].title)} and ${short(made[1].title).replaceFirstChar { it.lowercase() }}")
        if (made.size > 2) return clip("${short(made[0].title)}, ${short(made[1].title).replaceFirstChar { it.lowercase() }} and more")
        return asked(user).ifBlank { title(user) }
    }

    /** A thing's name, at most four words. */
    private fun short(t: String): String = t.trim().trimEnd('.').split(Regex("""\s+""")).take(4).joinToString(" ").replaceFirstChar { it.uppercase() }

    private fun clip(t: String): String = if (t.length <= 40) t else t.take(38).trimEnd().substringBeforeLast(' ', t.take(38)) + "…"

    /** A question in a few words: the asking words off, the subject kept. */
    private fun asked(user: String): String {
        var t = user.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty().trimEnd('?', '.', '!', ' ')
        t = t.replace(Regex("""(?i)^(?:(?:hey|hi|ok|okay|so|um|uh)[,\s]+)*(?:quado[,:\s]+)?(?:(?:can|could|would|will) you\s+(?:please\s+)?(?:tell me\s+)?|please\s+|i (?:want|need|would like) to know\s+|tell me\s+|i was wondering\s+)"""), "")
        Regex("""(?i)^how (?:do|can|would|should) i\s+(.+)$""").matchEntire(t)?.let { return clip("How to " + it.groupValues[1]) }
        Regex("""(?i)^(?:am i|are we) free\s+(.+)$""").matchEntire(t)?.let { return clip("Free time " + it.groupValues[1]) }
        Regex("""(?i)^what(?:'s| is) (?:on |happening )?(.+)$""").matchEntire(t)?.let { return clip("What's on " + it.groupValues[1].removePrefix("on ")) }
        // "help me organise my essay deadlines" → "Organising essay deadlines", the way chat apps name a chat (7.7.7).
        Regex("""(?i)^(?:(?:can you |could you |please )?help me(?: to)?|i (?:need|want|have|would like|'d like) to|i need help(?: with)?|let'?s|lets|i'?m trying to|i am trying to)\s+([a-z]+)\s+(.+)$""").matchEntire(t)?.let {
            return clip(ing(it.groupValues[1]) + " " + bare(it.groupValues[2]))
        }
        Regex("""(?i)^what should i\s+([a-z]+)\s*(.*)$""").matchEntire(t)?.let { return clip("What to ${it.groupValues[1].lowercase()} ${bare(it.groupValues[2])}".trim()) }
        Regex("""(?i)^(?:should i|do i need to|is it (?:a )?good (?:idea )?to)\s+(.+)$""").matchEntire(t)?.let { return clip("Whether to " + bare(it.groupValues[1])) }
        val words = t.split(Regex("""\s+""")).filter { it.isNotBlank() }
        if (words.size <= 6) return clip(bare(t).ifBlank { t }.replaceFirstChar { it.uppercase() })
        return clip(bare(t).replaceFirstChar { it.uppercase() })
    }

    private val FILLER = setOf("a", "an", "the", "my", "our", "some", "please", "just", "really", "basically", "kind", "sort", "actually")
    private val LOOSE_END = setOf("to", "of", "for", "and", "or", "in", "on", "at", "with", "about", "is", "it", "that", "this", "be", "do", "i", "me", "you", "your", "can", "could", "would", "will", "should", "what", "when", "how", "there", "next", "so")

    /** The words that carry the meaning: no "my", "the" or "please", at most six, not ending on a joining word. */
    private fun bare(t: String): String {
        val words = t.trim().trimEnd('?', '.', '!').split(Regex("""\s+""")).filter { it.isNotBlank() && it.lowercase().trim(',', '.') !in FILLER }.toMutableList()
        while (words.size > 6) words.removeAt(words.indexOfLast { it.lowercase().trim(',', '.') in LOOSE_END }.takeIf { it >= 0 } ?: words.lastIndex)
        while (words.size > 1 && words.last().lowercase().trim(',', '.') in LOOSE_END) words.removeAt(words.lastIndex)
        return words.joinToString(" ").trim(',', '.')
    }

    /** A doing word as its "ing" form, capitalised: organise → Organising, plan → Planning, study → Studying. */
    private fun ing(verb: String): String {
        val v = verb.lowercase()
        val doubled = setOf("plan", "stop", "get", "set", "put", "run", "shop", "jot", "map", "chat", "swap", "drop", "prep", "skip", "split", "plot", "sit", "begin", "cut")
        val w = when {
            v.endsWith("ing") -> v
            v.endsWith("ie") -> v.dropLast(2) + "ying"
            v in doubled -> v + v.last() + "ing"
            v.endsWith("e") && !v.endsWith("ee") && !v.endsWith("ye") && !v.endsWith("oe") && v.length > 2 -> v.dropLast(1) + "ing"
            else -> v + "ing"
        }
        return w.replaceFirstChar { it.uppercase() }
    }

    /**
     * The model's name for a chat, two to five words, or null. Kept only if it reads like a name:
     * short, no quotes or dashes, no supplier, nothing it made up out of nowhere ([name] stands then).
     */
    suspend fun think(brain: Brain?, first: Entry): String? {
        if (brain == null || !brain.ready || first.user.isBlank()) return null
        // Briefs, reviews, tips and emails already have the right name; the model only renames them badly.
        if (first.look in FIXED) return null
        // A chat that made or changed something is named by it ("Water the plants", "Dentist and essay");
        // the small model only made those worse ("20 minutes water plants"). It names questions (7.7.7).
        if (first.items.isNotEmpty()) return null
        return runCatching {
            val did = first.items.joinToString("; ") { "${it.kind}: ${it.title}" }.ifBlank { first.reply.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(160) }
            // No example name in the prompt: the small model copied the old one ("Dentist on Friday") into every chat (7.7.7).
            val prompt = """Give this conversation a short title, like a chat app does: 2 to 5 words that say what it is about, using the person's own words where you can, no quotes.
The person asked: "${first.user.take(300).replace("\"", "'")}"
The planner app answered: "${did.replace("\"", "'")}"
Answer only with JSON: {"title": "<the title>"}."""
            val raw = kotlinx.coroutines.withTimeout(40_000) { brain.answer(prompt) }
            val start = raw.indexOf('{'); val end = raw.lastIndexOf('}')
            val t = com.quadrant.core.json.JSONObject(raw.substring(start, end + 1)).optString("title").trim().trim('"', '\'', '.', ' ')
            val words = t.split(Regex("""\s+""")).filter { it.isNotBlank() }
            t.takeIf {
                words.size in 2..6 && it.length <= 40 && !Regex("""[-–—"“”:;{}\[\]<>]""").containsMatchIn(it) &&
                    !Regex("""(?i)\b(?:google|gemma|gemini|mediapipe|openai|chatgpt|claude|title|conversation|chat)\b""").containsMatchIn(it) &&
                    grounded(it, first)
            }?.replaceFirstChar { it.uppercase() }
        }.getOrNull()
    }

    /** Looks whose chats keep the name [name] gives them. */
    private val FIXED = setOf(ReplyCard.Emblem.TODAY.name, ReplyCard.Emblem.WEEK.name, ReplyCard.Emblem.EMAIL.name, ReplyCard.Emblem.GUIDE.name)

    /** Words a name may use though nobody said them: they say what kind of chat it is. */
    private val LABELS = setOf(
        "a", "an", "the", "and", "or", "of", "on", "in", "at", "to", "for", "from", "with", "about", "my", "your", "next", "this",
        "plan", "planning", "schedule", "brief", "briefing", "overview", "tips", "help", "ideas", "review", "reminder", "reminders",
        "today", "today's", "tomorrow", "week", "weekly", "month", "monthly", "day", "daily", "ahead", "setup", "settings", "question",
        "note", "notes", "task", "tasks", "event", "events", "habit", "habits", "list", "update", "change", "changes", "new",
        "moving", "renaming", "removing", "finishing", "how", "what's", "free", "time", "app", "dos", "email",
    )

    private fun stem(w: String): String = w.lowercase().removeSuffix("'s").let { x ->
        listOf("ing", "ed", "es", "s").firstOrNull { x.length > it.length + 3 && x.endsWith(it) }?.let { x.dropLast(it.length) } ?: x
    }

    /**
     * True when every word of [name] that isn't a label word was said in the chat, by the person or
     * by Quado, or names something it did. A name made of words from nowhere is the model guessing.
     */
    fun grounded(name: String, first: Entry): Boolean {
        val said = (first.user + "\n" + first.reply + "\n" + first.items.joinToString("\n") { it.title + " " + it.details })
        val source = Regex("""[\p{L}0-9']+""").findAll(said).map { stem(it.value) }.toSet()
        val words = Regex("""[\p{L}0-9']+""").findAll(name).map { it.value.lowercase() }.filter { it !in LABELS }.toList()
        return words.all { w -> val s = stem(w); s in source || source.any { it.length >= 5 && s.length >= 5 && (it.startsWith(s.take(5)) && s.startsWith(it.take(5))) } }
    }

    /** The old way of naming: its first request, short (kept to recognise chats named before 7.7.6). */
    fun title(firstAsk: String): String {
        val one = firstAsk.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        val t = one.replaceFirstChar { it.uppercase() }
        return if (t.length <= 44) t.ifBlank { "New chat" } else t.take(42).trimEnd().substringBeforeLast(' ', t.take(42)) + "…"
    }

    /** Newest first, under Today, Yesterday, Previous 7 days, Previous 30 days, then by month. */
    fun groups(chats: List<Chat>, today: LocalDate = LocalDate.now(), zone: TimeZone = kotlinx.datetime.TimeZone.currentSystemDefault()): List<Pair<String, List<Chat>>> =
        chats.sortedByDescending { it.updatedAt }.groupBy { c ->
            val d = dateOfMillis(c.updatedAt, zone)
            when {
                !d.isBefore(today) -> "Today"
                d == today.minusDays(1) -> "Yesterday"
                d.isAfter(today.minusDays(7)) -> "Previous 7 days"
                d.isAfter(today.minusDays(30)) -> "Previous 30 days"
                d.year == today.year -> d.month.fullName()
                else -> "${d.month.fullName()} ${d.year}"
            }
        }.toList()

    /** Chats whose name, or anything said in them, has every word of [query]. */
    fun search(chats: List<Chat>, query: String): List<Chat> {
        val words = query.lowercase().split(Regex("""\s+""")).filter { it.isNotBlank() }
        if (words.isEmpty()) return chats
        return chats.filter { c ->
            val hay = (c.title + "\n" + c.entries.joinToString("\n") { it.user + "\n" + it.reply + "\n" + it.items.joinToString(" ") { i -> i.title } }).lowercase()
            words.all { it in hay }
        }
    }

    /** [chat] put first in [all], replacing an older copy, the list kept to [MAX]. */
    fun upsert(all: List<Chat>, chat: Chat): List<Chat> = (listOf(chat) + all.filter { it.id != chat.id }).sortedByDescending { it.updatedAt }.take(MAX)

    // ---- stored as JSON ----

    private fun made(m: Quado.Made) = JSONObject().put("k", m.kind).put("i", m.id).put("t", m.title)
    private fun made(o: JSONObject?) = o?.let { Quado.Made(it.optString("k"), it.optString("i"), it.optString("t")) }

    fun toJson(chats: List<Chat>): String = JSONArray().apply {
        chats.forEach { c ->
            put(JSONObject().put("id", c.id).put("title", c.title).put("a", c.auto).put("created", c.createdAt).put("updated", c.updatedAt).put("entries", JSONArray().apply {
                c.entries.forEach { e ->
                    put(JSONObject().apply {
                        put("u", e.user); put("r", e.reply)
                        if (e.options.isNotEmpty()) put("o", JSONArray(e.options))
                        if (e.optionHeads.isNotEmpty()) put("oh", JSONObject().apply { e.optionHeads.forEach { (i, h) -> put(i.toString(), h) } })
                        e.look?.let { put("l", it) }; e.demo?.let { put("d", it) }
                        if (e.failed) put("f", true)
                        if (e.items.isNotEmpty()) put("it", JSONArray().apply { e.items.forEach { i -> put(JSONObject().put("k", i.kind).put("t", i.title).put("d", i.details).put("x", i.done)) } })
                        if (e.made.isNotEmpty()) put("m", JSONArray().apply { e.made.forEach { put(made(it)) } })
                        e.focus?.let { put("fo", made(it)) }
                        if (e.soft) put("s", true)
                    })
                }
            }))
        }
    }.toString()

    fun fromJson(json: String): List<Chat> = runCatching {
        val a = JSONArray(json)
        (0 until a.length()).mapNotNull { n ->
            val o = a.optJSONObject(n) ?: return@mapNotNull null
            val es = o.optJSONArray("entries") ?: JSONArray()
            Chat(
                id = o.optString("id"), title = o.optString("title"), createdAt = o.optLong("created"), updatedAt = o.optLong("updated"),
                auto = o.optBoolean("a", true),
                entries = (0 until es.length()).mapNotNull { j ->
                    val e = es.optJSONObject(j) ?: return@mapNotNull null
                    Entry(
                        user = e.optString("u"), reply = e.optString("r"),
                        options = e.optJSONArray("o")?.let { arr -> (0 until arr.length()).map { arr.optString(it) } }.orEmpty(),
                        optionHeads = e.optJSONObject("oh")?.let { h -> h.keys().asSequence().mapNotNull { k -> k.toIntOrNull()?.let { it to h.optString(k) } }.toMap() }.orEmpty(),
                        look = e.optString("l").ifBlank { null }, demo = e.optString("d").ifBlank { null }, failed = e.optBoolean("f"),
                        items = e.optJSONArray("it")?.let { arr -> (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.map { i -> Item(i.optString("k"), i.optString("t"), i.optString("d"), i.optBoolean("x")) } }.orEmpty(),
                        made = e.optJSONArray("m")?.let { arr -> (0 until arr.length()).mapNotNull { made(arr.optJSONObject(it)) } }.orEmpty(),
                        focus = made(e.optJSONObject("fo")),
                        soft = e.optBoolean("s"),
                    )
                },
            )
        }.filter { it.id.isNotBlank() && it.entries.isNotEmpty() }
            // Chats named the old way (their first request, cut short) get a name in a few words (7.7.6).
            // Chats the model named with words from nowhere (every chat was "Dentist on Friday" in 7.7.6) are named again (7.7.7).
            .map { c -> c.entries.firstOrNull { it.user.isNotBlank() }?.takeIf { c.auto && (c.title == title(it.user) || !grounded(c.title, it)) }?.let { c.copy(title = name(it)) } ?: c }
    }.getOrDefault(emptyList())

    /** The kind of thing a suggestion is about, for its icon in a saved chat. */
    fun kindOf(s: Suggestion): String = when (s) {
        is Suggestion.NewTask, is Suggestion.UpdateTask, is Suggestion.MoveTask, is Suggestion.RescheduleTask, is Suggestion.CompleteTask, is Suggestion.DeleteTask, is Suggestion.LinkTaskToCalendar -> "task"
        is Suggestion.NewEvent, is Suggestion.UpdateEvent, is Suggestion.RescheduleEvent, is Suggestion.DeleteEvent, is Suggestion.LinkEventToMatrix -> "event"
        is Suggestion.NewNote, is Suggestion.UpdateNote, is Suggestion.DeleteNote -> "note"
        is Suggestion.ChangeSetting -> "settings"
        is Suggestion.NewHabit -> "habit"
        is Suggestion.NewGoal -> "goal"
        else -> "other"
    }
}
