package com.quadrant.core.assist

/**
 * Every answer from Quado drawn as a box (7.3.1, the user, of the Today card: "make all responses
 * from Quado be in that box format and not in one big block of text"). An emblem and a small
 * label say what kind of answer it is; a lead line says the gist; the rest is short bullets under
 * headings. A long paragraph is broken into its sentences, one bullet each. Both apps draw it.
 */
object ReplyCard {

    /** The kind of answer, each with its own emblem in the apps. */
    enum class Emblem(val label: String) {
        TODAY("Today"), DAY("Your day"), WEEK("Your week"), CALENDAR("Calendar"), TASKS("Tasks"),
        STEPS("Steps"), NOTES("Notes"), SETTINGS("Settings"), PLACE("Opening"), HABITS("Habits"),
        TEMPLATE("Template"), EMAIL("From an email"), GUIDE("How it works"), ASKS("Quado asks"),
        MISS("Not this time"), QUADO("Quado"),
    }

    /** A heading (or none) and its bullets. */
    data class Section(val heading: String?, val bullets: List<String>)

    data class Card(val emblem: Emblem, val lead: String, val sections: List<Section>) {
        val label: String get() = emblem.label
    }

    /** The box for [a]. */
    fun of(a: Quado.Answer): Card = shape(a.reply.orEmpty(), emblemOf(a))

    fun emblemOf(a: Quado.Answer): Emblem {
        a.look?.let { return it }
        if (a.options.isNotEmpty()) return Emblem.ASKS
        if (a.failed) return Emblem.MISS
        val kinds = a.items.map { it.suggestion }
        return when {
            kinds.isEmpty() -> if (a.focus?.kind == "event") Emblem.CALENDAR else if (a.focus?.kind == "note") Emblem.NOTES else if (a.focus?.kind == "task") Emblem.TASKS else Emblem.QUADO
            kinds.any { it is Suggestion.UpdateTask && it.after.subtasks.size > it.before.subtasks.size } -> Emblem.STEPS
            kinds.any { it is Suggestion.BlockTask } -> Emblem.DAY
            kinds.all { it is Suggestion.ChangeSetting } -> Emblem.SETTINGS
            kinds.all { it is Suggestion.OpenPlace || it is Suggestion.ChangeSetting } -> Emblem.PLACE
            kinds.any { it is Suggestion.NewHabit || it is Suggestion.TickHabit } -> Emblem.HABITS
            kinds.any { it is Suggestion.UseTemplate } -> Emblem.TEMPLATE
            kinds.all { it is Suggestion.NewEvent || it is Suggestion.UpdateEvent || it is Suggestion.RescheduleEvent || it is Suggestion.DeleteEvent || it is Suggestion.LinkEventToMatrix } -> Emblem.CALENDAR
            kinds.all { it is Suggestion.NewNote || it is Suggestion.UpdateNote || it is Suggestion.DeleteNote } -> Emblem.NOTES
            else -> Emblem.TASKS
        }
    }

    /** [text] as a lead and bulleted sections. */
    fun shape(text: String, emblem: Emblem): Card {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        var lead = ""
        val sections = mutableListOf<Section>()
        var heading: String? = null
        var bullets = mutableListOf<String>()
        fun close() { if (heading != null || bullets.isNotEmpty()) sections += Section(heading, bullets.toList()); heading = null; bullets = mutableListOf() }
        lines.forEach { l ->
            when {
                l.startsWith("## ") -> { close(); heading = l.removePrefix("## ").trim() }
                l.startsWith("- ") || l.startsWith("• ") -> bullets += l.drop(2).trim()
                lead.isEmpty() && sections.isEmpty() && bullets.isEmpty() && heading == null -> lead = l
                else -> bullets += sentences(l)
            }
        }
        close()
        // A lead that runs on: its first sentence leads, the rest become bullets above the others.
        val parts = sentences(lead)
        if (lead.length > 160 && parts.size >= 3) {
            lead = parts.first()
            sections.add(0, Section(null, parts.drop(1)))
        }
        return Card(emblem, lead, sections.filter { it.bullets.isNotEmpty() || it.heading != null })
    }

    /** Sentences, without breaking "3.30", "e.g." or a time. */
    fun sentences(t: String): List<String> =
        t.split(Regex("""(?<=[.!?])\s+(?=[A-Z“"(])""")).map { it.trim() }.filter { it.isNotEmpty() }
}
