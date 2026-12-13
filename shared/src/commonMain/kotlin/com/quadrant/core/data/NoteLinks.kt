package com.quadrant.core.data

import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

/**
 * Notes that know about each other (7.7.7, the user: "lets make the app more like Obsidian").
 * Everything here is read from a note's own words, so nothing new is stored and the phone keeps
 * syncing the same notes it always has:
 *
 * - **Links.** `[[Housing plan]]` points at the note called Housing plan. `[[Housing plan|the plan]]`
 *   shows "the plan"; `[[Housing plan#Costs]]` points at a heading in it. A link to a name no
 *   note has yet is *unresolved*, and following it makes that note.
 * - **Backlinks.** The notes whose words link to this one, each with the line it was said in.
 * - **Tags.** `#biology`, `#work/clients`: a word after a hash, letters first.
 * - **Outline.** Lines starting `#`, `##` or `###`: the note's headings.
 * - **Properties.** A block at the very top between `---` lines, one `name: value` per line.
 * - **Daily notes.** One note a day, named by its date, kept in the Daily folder.
 */
object NoteLinks {
    data class Link(val target: String, val heading: String?, val shown: String, val range: IntRange)
    data class Backlink(val from: Note, val line: String)
    data class Heading(val level: Int, val text: String, val offset: Int)

    private val LINK = Regex("""\[\[([^\[\]|#\n]+)(?:#([^\[\]|\n]+))?(?:\|([^\[\]\n]+))?]]""")
    private val TAG = Regex("""(?<![\p{L}\p{N}_/&#])#([\p{L}][\p{L}\p{N}_/-]*)""")
    private val HEADING = Regex("""^(#{1,3})\s+(.+?)\s*#*$""", RegexOption.MULTILINE)

    /** A name as notes are matched by it: case and spacing don't count. */
    fun key(title: String): String = title.trim().lowercase().replace(Regex("""\s+"""), " ")

    fun links(body: String): List<Link> = LINK.findAll(body).map { m ->
        val target = m.groupValues[1].trim()
        Link(target, m.groupValues[2].trim().ifBlank { null }, m.groupValues[3].trim().ifBlank { target }, m.range)
    }.toList()

    /** Notes that can be linked to: not trashed, with a name. */
    private fun live(notes: List<Note>) = notes.filter { !it.inTrash && it.title.isNotBlank() }

    /** The note a link points at, if one has that name. */
    fun resolve(target: String, notes: List<Note>): Note? = live(notes).firstOrNull { key(it.title) == key(target) }

    /** Every note linking to [note], with the line that links. Locked notes' words are sealed, so they never show. */
    fun backlinks(note: Note, notes: List<Note>): List<Backlink> {
        val k = key(note.title)
        if (k.isBlank()) return emptyList()
        return live(notes).filter { it.id != note.id && !it.isLocked }.mapNotNull { n ->
            val line = n.body.lineSequence().firstOrNull { l -> links(l).any { key(it.target) == k } } ?: return@mapNotNull null
            Backlink(n, line.trim())
        }
    }

    /**
     * Notes that say this note's name without linking it: offered as "Unlinked mentions" so a link
     * can be made with one click.
     */
    fun mentions(note: Note, notes: List<Note>): List<Backlink> {
        val t = note.title.trim()
        if (t.length < 3) return emptyList()
        val word = Regex("""(?<![\p{L}\p{N}])${Regex.escape(t)}(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE)
        return live(notes).filter { it.id != note.id && !it.isLocked }.mapNotNull { n ->
            val bare = LINK.replace(n.body, " ")
            val line = bare.lineSequence().firstOrNull { word.containsMatchIn(it) } ?: return@mapNotNull null
            Backlink(n, line.trim())
        }
    }

    /** Links in [note] to names no note has yet. */
    fun unresolved(note: Note, notes: List<Note>): List<String> =
        links(note.body).map { it.target }.distinctBy { key(it) }.filter { resolve(it, notes) == null }

    fun tags(body: String): List<String> = TAG.findAll(body).map { it.groupValues[1].trimEnd('-', '/') }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.toList()

    /** Every tag in [notes] with how many notes use it, most used first. */
    fun allTags(notes: List<Note>): List<Pair<String, Int>> =
        live(notes).filter { !it.isLocked }.flatMap { tags(it.body).map { t -> t.lowercase() }.distinct() }
            .groupingBy { it }.eachCount().toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })

    fun outline(body: String): List<Heading> = HEADING.findAll(body).map { Heading(it.groupValues[1].length, it.groupValues[2], it.range.first) }.toList()

    /** Words in [body], not counting markup, and minutes to read at 230 a minute. */
    fun words(body: String): Int = Regex("""[\p{L}\p{N}][\p{L}\p{N}'’-]*""").findAll(stripProperties(body).replace(LINK) { it.groupValues[3].ifBlank { it.groupValues[1] } }).count()
    fun readMinutes(body: String): Int = ((words(body) + 229) / 230).coerceAtLeast(1)

    // ---- properties ----

    private val FRONT = Regex("""\A---[ \t]*\n((?:.*\n)*?)---[ \t]*(?:\n|\z)""")

    /** The `name: value` fields at the top of [body], in order. */
    fun properties(body: String): List<Pair<String, String>> {
        val block = FRONT.find(body)?.groupValues?.get(1) ?: return emptyList()
        return block.lines().mapNotNull { l ->
            val i = l.indexOf(':'); if (i <= 0) null else l.substring(0, i).trim() to l.substring(i + 1).trim()
        }.filter { it.first.isNotBlank() }
    }

    /** [body] without its properties block. */
    fun stripProperties(body: String): String = FRONT.replaceFirst(body, "")

    /** [body] with its properties replaced by [props] (none: the block goes). */
    fun withProperties(body: String, props: List<Pair<String, String>>): String {
        val rest = stripProperties(body)
        val kept = props.filter { it.first.isNotBlank() }
        if (kept.isEmpty()) return rest
        return "---\n" + kept.joinToString("\n") { "${it.first.trim()}: ${it.second.trim()}" } + "\n---\n" + rest
    }

    // ---- renaming ----

    /**
     * Every note's links to [old] pointed at [new] instead, so renaming a note never breaks the
     * links to it. Returns only the notes that changed.
     */
    fun renamed(old: String, new: String, notes: List<Note>): List<Note> {
        val k = key(old)
        if (k.isBlank() || key(new) == k) return emptyList()
        return live(notes).filter { !it.isLocked }.mapNotNull { n ->
            var changed = false
            val body = LINK.replace(n.body) { m ->
                if (key(m.groupValues[1]) != k) m.value else {
                    changed = true
                    "[[" + new.trim() + (m.groupValues[2].takeIf { it.isNotBlank() }?.let { "#$it" } ?: "") + (m.groupValues[3].takeIf { it.isNotBlank() }?.let { "|$it" } ?: "") + "]]"
                }
            }
            if (changed) n.copy(body = body) else null
        }
    }

    // ---- daily notes ----

    const val DAILY_FOLDER = "Daily"

    fun dailyTitle(day: LocalDate): String = day.toString()

    fun daily(day: LocalDate, notes: List<Note>): Note? = resolve(dailyTitle(day), notes)

    /** A new day's note: the day written out, then places for plans and notes. */
    fun newDaily(day: LocalDate): Note = Note(
        title = dailyTitle(day),
        body = "# " + day.format("EEEE d MMMM yyyy") + "\n\n## Plans\n[ ] \n\n## Notes\n\n",
        folder = DAILY_FOLDER,
    )

    /** Names of notes starting with or containing [typed], best first, for the `[[` suggestions. */
    fun suggest(typed: String, notes: List<Note>, limit: Int = 8): List<Note> {
        val k = key(typed)
        val l = live(notes)
        if (k.isBlank()) return l.sortedByDescending { it.updatedAt }.take(limit)
        return l.mapNotNull { n ->
            val t = key(n.title)
            val score = when {
                t == k -> 0
                t.startsWith(k) -> 1
                t.split(' ').any { it.startsWith(k) } -> 2
                t.contains(k) -> 3
                fuzzy(k, t) -> 4
                else -> return@mapNotNull null
            }
            n to score
        }.sortedWith(compareBy<Pair<Note, Int>> { it.second }.thenByDescending { it.first.updatedAt }).take(limit).map { it.first }
    }

    /** Every letter of [typed] appears in [title], in order: "hsplan" finds "Housing plan". */
    fun fuzzy(typed: String, title: String): Boolean {
        var i = 0
        for (c in title) if (i < typed.length && c == typed[i]) i++
        return i == typed.length && typed.isNotEmpty()
    }
}
