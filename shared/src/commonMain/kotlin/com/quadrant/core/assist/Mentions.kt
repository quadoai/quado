package com.quadrant.core.assist

import com.quadrant.core.data.Event
import com.quadrant.core.data.Note
import com.quadrant.core.data.Task

/**
 * The @ system (7.2.0, the user: "use the @ system to specifically talk about a certain task, note,
 * event", the way @ works on Twitter, Instagram or Snapchat). Typing "@" in Quado's box lists the
 * person's tasks, events and notes; more letters narrow the list; picking one writes "@Title" into
 * the message. Quado then takes "@Title" as that exact thing: "change the colour of @Dentist to red"
 * is "change its colour to red" with the dentist in focus.
 *
 * Both apps draw the list from [candidates] and hand the picks to [Quado.plan] as `mentions`, so a
 * title shared by two things still means the one that was picked.
 */
object Mentions {

    /** One thing that can be mentioned: what it is, its id, its name, and a line under it. */
    data class Candidate(
        val kind: String, val id: String, val title: String, val detail: String, val updatedAt: Long,
        /** Its own colour key ([com.quadrant.core.data.TaskColor]), blank for none; and a task's box. */
        val color: String = "", val quadrant: String = "",
    ) {
        val made: Quado.Made get() = Quado.Made(kind, id, title)
    }

    /** A mention as it sits in a message: where, and what it names (for drawing it as a chip). */
    data class Chip(val start: Int, val end: Int, val candidate: Candidate)

    /**
     * The mentions in [text] to draw as chips (7.3.1, the user: "the @ should be in a box … in the
     * colour of what the note is", with notes, tasks and events told apart): each "@Title" that is
     * one of [picked], or the whole title of something here, longest first.
     */
    /**
     * Quado's own words with each thing it names in quotes ("“Dentist” is at 3 PM") written as a
     * mention, "@Dentist is at 3 PM", so the reply shows it as a chip (7.6.3, the user: "when Quado
     * references a task, event, note, etc. Let it be in the @ format"). Quoted words that aren't
     * the whole title of something here stay as they are.
     */
    fun inReply(text: String, everything: List<Candidate>): String {
        if ('“' !in text || everything.isEmpty()) return text
        val byTitle = everything.groupBy { it.title.trim().lowercase() }
        return Regex("""“([^”\n]{1,120})”""").replace(text) { m ->
            byTitle[m.groupValues[1].trim().lowercase()]?.firstOrNull()?.let { "@" + it.title } ?: m.value
        }
    }

    fun chips(text: String, picked: List<Candidate>, everything: List<Candidate>): List<Chip> {
        if ('@' !in text) return emptyList()
        // The latest pick first: a task and its calendar event can share a name, and the one just
        // picked is the one meant (7.4.0, the user: picking the other "sometimes does nothing").
        val picks = picked.reversed()
        val rest = everything.filter { e -> picked.none { it.id == e.id } }
        val out = mutableListOf<Chip>()
        var i = text.indexOf('@')
        while (i >= 0) {
            val hit = longestAt(text, i, picks, ignoreCase = false) { it.title } ?: longestAt(text, i, rest, ignoreCase = false) { it.title }
            if (hit != null) { out += Chip(i, i + 1 + hit.title.length, hit); i = text.indexOf('@', i + 1 + hit.title.length) } else i = text.indexOf('@', i + 1)
        }
        return out
    }

    /**
     * The longest of [pool] whose whole title follows the "@" at [at] (the first such on a tie, so
     * order decides between namesakes). Picks are tried on their own before everything else
     * (7.5.3, the user: deleting "attached to the previous word"). "@Call" picked, then "mum"
     * typed, read as "@Call mum", an event's whole title, so the chip grew over the typed word and
     * one delete took both. A pick keeps the length it was picked with.
     */
    private fun <T> longestAt(text: String, at: Int, pool: List<T>, ignoreCase: Boolean, title: (T) -> String): T? =
        pool.filter { c ->
            val t = title(c)
            val end = at + 1 + t.length
            t.isNotEmpty() && text.startsWith(t, at + 1, ignoreCase) && (end == text.length || !text[end].isLetterOrDigit())
        }.maxByOrNull { title(it).length }

    /**
     * The "@…" being typed just before the cursor, or null when there is none: the text after the
     * last "@" that starts a word, while it still reads as a name (no new line, under 40 letters).
     * Returns where the "@" is and what follows it.
     */
    fun active(text: String, cursor: Int = text.length): Pair<Int, String>? {
        val upTo = text.substring(0, cursor.coerceIn(0, text.length))
        val at = upTo.lastIndexOf('@')
        if (at < 0) return null
        if (at > 0 && !upTo[at - 1].isWhitespace() && upTo[at - 1] !in "([\"“'") return null
        val query = upTo.substring(at + 1)
        if (query.length > 40 || '\n' in query || query.startsWith(" ")) return null
        return at to query
    }

    /** The "@…" still being typed: like [active], but not once a whole name has been written and a space follows it. */
    fun typing(text: String, cursor: Int, all: List<Candidate>, chips: List<Chip> = emptyList()): Pair<Int, String>? {
        // Right after a chip that's already made (just picked or swapped), nothing is being typed.
        if (chips.any { cursor > it.start && cursor <= it.end }) return null
        val a = active(text, cursor) ?: return null
        // Words typed after a chip belong to the message, not to a new name.
        if (chips.any { it.start == a.first }) return null
        if (a.second.endsWith(" ") && all.any { it.title.equals(a.second.trimEnd(), ignoreCase = true) }) return null
        return a
    }

    /** Everything that can be mentioned, newest first. Locked notes show no title, so they stay out. */
    fun all(tasks: List<Task>, events: List<Event>, notes: List<Note>): List<Candidate> = buildList {
        tasks.filter { !it.inTrash && !it.done && it.text.isNotBlank() }.forEach { t ->
            add(Candidate("task", t.id, t.text.trim(), listOfNotNull(com.quadrant.core.data.boxName(t.quadrant), t.dueDate.takeIf { it.isNotBlank() }?.let { com.quadrant.core.time.Dates.prettyIso(it) }).joinToString(" · "), t.updatedAt, t.color, t.quadrant))
        }
        events.filter { !it.inTrash && !it.isGenerated && it.title.isNotBlank() }.forEach { e ->
            add(Candidate("event", e.id, e.title.trim(), com.quadrant.core.time.Dates.prettyIso(e.date) + if (e.allDay) "" else " · " + com.quadrant.core.time.Dates.time12(e.time), e.updatedAt, e.color))
        }
        notes.filter { !it.inTrash && !it.isLocked && it.title.isNotBlank() }.forEach { n ->
            add(Candidate("note", n.id, n.title.trim(), if (n.folder.isBlank()) "Note" else "Note · ${n.folder}", n.updatedAt, n.color))
        }
    }.sortedByDescending { it.updatedAt }

    /**
     * What fits what's been typed after "@": names that start with it first, then names with a word
     * that starts with it, then names that hold it anywhere. An empty query lists everything.
     */
    fun candidates(query: String, all: List<Candidate>, limit: Int = 60): List<Candidate> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return all.take(limit)
        val starts = all.filter { it.title.lowercase().startsWith(q) }
        val word = all.filter { c -> c !in starts && c.title.lowercase().split(Regex("""[\s,.:;/()\-]+""")).any { it.startsWith(q) } }
        val inside = all.filter { c -> c !in starts && c !in word && q in c.title.lowercase() }
        return (starts + word + inside).take(limit)
    }

    /** The message with a pick written in: "@que" becomes "@Quarterly report " (and the cursor after it). */
    fun insert(text: String, at: Int, cursor: Int, title: String): Pair<String, Int> {
        val before = text.substring(0, at)
        val after = text.substring(cursor.coerceIn(at, text.length))
        val token = "@$title "
        val glued = before + token + after.trimStart()
        return glued to (before.length + token.length)
    }

    /**
     * The things mentioned in [text], each with where it sits: picks first ([chosen], exact titles
     * the person took from the list), then any "@Name" that is a whole title of something here.
     * The longest title wins where one name starts another ("@Gym" and "@Gym bag").
     */
    fun found(text: String, chosen: List<Quado.Made>, tasks: List<Task>, events: List<Event>, notes: List<Note>): List<Pair<IntRange, Quado.Made>> {
        val others = all(tasks, events, notes).map { it.made }.filter { m -> chosen.none { it.id == m.id } }
        val out = mutableListOf<Pair<IntRange, Quado.Made>>()
        var i = text.indexOf('@')
        while (i >= 0) {
            val hit = longestAt(text, i, chosen.reversed(), ignoreCase = true) { it.title } ?: longestAt(text, i, others, ignoreCase = true) { it.title }
            if (hit != null) out += (i until i + 1 + hit.title.length) to hit
            i = text.indexOf('@', i + 1)
        }
        return out
    }

    /**
     * The message read with its mentions: one mention becomes "it" with that thing in focus, so
     * everything Quado can do to a thing works on it; several become "the <name>" so "move @Gym and
     * @Dentist to Friday" reads as it would said aloud.
     */
    fun read(text: String, found: List<Pair<IntRange, Quado.Made>>): Pair<String, Quado.Made?> {
        if (found.isEmpty()) return text to null
        val distinct = found.map { it.second.id }.distinct()
        val sb = StringBuilder(text)
        found.sortedByDescending { it.first.first }.forEach { (r, m) ->
            val word = if (distinct.size == 1) "it" else "the ${m.title}"
            sb.setRange(r.first, r.last + 1, word)
        }
        val read = sb.toString().replace(Regex("""\s+"""), " ").trim()
        return read to if (distinct.size == 1) found.first().second else null
    }

    // ---- A chip is one thing (7.4.0) ----
    // The user: deleting a chip "shouldn't turn it into text that slowly deletes it, it should
    // delete the whole thing", and tapping one should let it be swapped for another.

    /** How a chip is drawn: its "@" becomes two spaces for the kind's mark, and a thin space ends it. */
    const val MARK = "\u2007\u2007"
    const val END = "\u2009"

    /** The text as drawn, chips widened for their mark and end. */
    fun shownText(text: String, chips: List<Chip>): String {
        if (chips.isEmpty()) return text
        val b = StringBuilder()
        var at = 0
        chips.sortedBy { it.start }.forEach { c ->
            if (c.start < at || c.end > text.length) return@forEach
            b.append(text, at, c.start).append(MARK).append(text, c.start + 1, c.end).append(END)
            at = c.end
        }
        return b.append(text, at, text.length).toString()
    }

    /** Where each chip sits in [shownText]: start and end. */
    fun shownRanges(chips: List<Chip>): List<Pair<Int, Int>> =
        chips.sortedBy { it.start }.mapIndexed { i, c -> (c.start + 2 * i) to (c.end + 2 * i + 2) }

    /** An offset in the text, as an offset in [shownText]. */
    fun toShown(o: Int, chips: List<Chip>): Int {
        var shift = 0
        for (c in chips.sortedBy { it.start }) {
            if (o >= c.end) shift += 2
            else if (o > c.start) return o + shift + 1
            else break
        }
        return o + shift
    }

    /** An offset in [shownText], back in the text. */
    fun toText(t: Int, chips: List<Chip>): Int {
        var shift = 0
        for (c in chips.sortedBy { it.start }) {
            val ts = c.start + shift
            val te = c.end + shift + 2
            if (t >= te) shift += 2
            else if (t > ts) return when {
                t <= ts + 2 -> c.start
                t >= te - 1 -> c.end
                else -> t - shift - 1
            }
            else break
        }
        return t - shift
    }

    /** What an edit becomes once chips are whole: the text, the selection, and a chip tapped to swap. */
    data class Edit(val text: String, val start: Int, val end: Int, val swap: Chip? = null)

    /**
     * An edit from [old] to [new] (with the new selection) read with chips as whole things: a delete
     * that touches a chip takes the whole chip; typing inside one goes after it; a cursor put inside
     * one moves to its end and offers it for swapping. Null when the edit stands as it is.
     */
    fun edit(old: String, new: String, selStart: Int, selEnd: Int, chips: List<Chip>): Edit? {
        if (chips.isEmpty()) return null
        if (new == old) {
            if (selStart != selEnd) return null
            val c = chips.firstOrNull { selStart > it.start && selStart < it.end } ?: return null
            return Edit(old, c.end, c.end, swap = c)
        }
        var p = 0
        while (p < old.length && p < new.length && old[p] == new[p]) p++
        var q = 0
        while (q < old.length - p && q < new.length - p && old[old.length - 1 - q] == new[new.length - 1 - q]) q++
        val goneFrom = p
        val goneTo = old.length - q
        val added = new.substring(p, new.length - q)
        if (goneTo > goneFrom) {
            // Something went: a chip it touches goes whole.
            val hit = chips.filter { goneFrom < it.end && goneTo > it.start }
            if (hit.isEmpty()) return null
            val from = minOf(goneFrom, hit.minOf { it.start })
            val to = maxOf(goneTo, hit.maxOf { it.end })
            val text = old.substring(0, from) + added + old.substring(to)
            val cur = from + added.length
            return Edit(text, cur, cur)
        }
        // Only something added: inside a chip, it goes after the chip instead.
        val inside = chips.firstOrNull { p > it.start && p < it.end } ?: return null
        val text = old.substring(0, inside.end) + added + old.substring(inside.end)
        val cur = inside.end + added.length
        return Edit(text, cur, cur)
    }

    /** The message with [chip] swapped for [to]: "@Old" becomes "@New", the cursor after it. */
    fun swap(text: String, chip: Chip, to: Candidate): Pair<String, Int> {
        val token = "@" + to.title
        return (text.substring(0, chip.start) + token + text.substring(chip.end)) to (chip.start + token.length)
    }

    /** What to offer when a chip is tapped: things with its name first, then everything else. */
    fun swapChoices(chip: Chip, all: List<Candidate>): List<Candidate> {
        val same = all.filter { it.title.equals(chip.candidate.title, ignoreCase = true) }
        return same + all.filter { it !in same }
    }
}
