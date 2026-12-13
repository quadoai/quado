package com.quadrant.core.assist

import com.quadrant.core.data.Event
import com.quadrant.core.data.Task
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import com.quadrant.core.time.*

/**
 * Deadline back planning (7.9.0). A task with a deadline a few days off is worked backwards into
 * steps spread over the days before it, each a task of its own ("Essay: First draft", due on its
 * day, Task.planFor = the essay's id), on days with room ([Capacity]). When a step slips (not done
 * by its day), [respread] moves what's left evenly over the days still before the deadline.
 */
object BackPlan {
    /** At least this many days before the deadline to be worth planning out. */
    const val MIN_DAYS = 3

    const val OFFER = "Plan it out"

    private val WANTS = Regex("""(?i)\b(?:plan (?:it|this|that) out|plan out|work backwards?|back ?plan|spread (?:it|this|that) out|schedule (?:the )?steps|make (?:me )?a plan for)\b""")
    private val SLIP = Regex("""(?i)\b(?:re ?plan|re ?spread|catch up on|i(?:'m| am) behind on|fell behind on)\b""")
    fun wants(text: String): Boolean = WANTS.containsMatchIn(text)
    fun catchUp(text: String): Boolean = SLIP.containsMatchIn(text)

    /** Steps for kinds of work where people get stuck at the start, else Breakdown's rules. */
    private val KINDS = listOf(
        Regex("""(?i)\b(?:essay|paper|report|thesis|article|cover letter|write|writing|draft)\b""") to listOf("Outline", "First draft", "Revise", "Final read through"),
        Regex("""(?i)\b(?:exam|test|quiz|midterm|final)\b""") to listOf("Gather notes", "Review key topics", "Practice questions", "Mock test", "Light review"),
        Regex("""(?i)\b(?:presentation|slides|talk|pitch|deck)\b""") to listOf("Outline the story", "Make the slides", "Rehearse", "Final run through"),
        Regex("""(?i)\b(?:taxes|application|apply|forms?|visa|passport)\b""") to listOf("Gather documents", "Fill it in", "Check everything", "Submit"),
        Regex("""(?i)\b(?:move|moving|party|wedding|trip|event)\b""") to listOf("Make the list", "Book what's needed", "Prepare", "Final checks"),
        Regex("""(?i)\b(?:project|build|app|website|code)\b""") to listOf("Plan the work", "Build the first part", "Build the rest", "Test and fix", "Finish"),
    )

    fun stepsFor(task: Task): List<String> =
        task.subtasks.filter { !it.done }.map { it.text }.takeIf { it.size >= 2 }
            ?: KINDS.firstOrNull { it.first.containsMatchIn(task.text) }?.second
            ?: Breakdown.rules(task.text).take(4)

    /** The day it must be done by: the deadline, else the due day. */
    fun endOf(task: Task): LocalDate? = (task.deadline.ifBlank { task.dueDate }).takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    fun canPlan(task: Task, today: LocalDate): Boolean {
        val end = endOf(task) ?: return false
        return !task.done && task.planFor.isBlank() && today.daysUntil(end) >= MIN_DAYS
    }

    /** Spreads [n] steps over the days from [from] to the day before [end], each on the roomiest day in its stretch. */
    fun days(n: Int, from: LocalDate, end: LocalDate, tasks: List<Task>, events: List<Event>, dayStart: String, dayEnd: String): List<LocalDate> {
        val span = from.daysUntil(end) // days available: from .. end-1
        if (n <= 0 || span <= 0) return emptyList()
        return (0 until n).map { i ->
            // Stretch i of n, as days from [from]; the last step lands on the last day before the deadline.
            val a = (i.toLong() * span / n).toInt()
            val b = (((i + 1).toLong() * span / n).toInt() - 1).coerceAtLeast(a)
            (a..b).map { from.plusDays(it.toLong()) }.minByOrNull { d -> Capacity.load(d, tasks, events, dayStart, dayEnd).minutes }!!
        }
    }

    /** The steps as new tasks, in the task's box, each leading up to it. */
    fun plan(task: Task, today: LocalDate, tasks: List<Task>, events: List<Event>, dayStart: String, dayEnd: String): List<Task> {
        val end = endOf(task) ?: return emptyList()
        val steps = stepsFor(task)
        val days = days(steps.size, today, end, tasks, events, dayStart, dayEnd)
        val name = shortName(task.text)
        return steps.zip(days).map { (s, d) -> Task(text = "$name: $s", quadrant = task.quadrant, dueDate = d.toString(), planFor = task.id) }
    }

    /** "Hand in the history essay" → "History essay" for the steps' names. */
    fun shortName(title: String): String =
        title.replace(Regex("""(?i)^(?:hand in|finish|submit|write|do|complete|prepare for|prep for|study for|get ready for|work on|start)\s+(?:the\s+|my\s+)?"""), "")
            .replaceFirstChar { it.uppercase() }.ifBlank { title }

    /** Steps of [parent] that slipped: open and due before today. */
    fun slipped(parent: Task, tasks: List<Task>, today: LocalDate): List<Task> =
        tasks.filter { it.planFor == parent.id && !it.done && !it.inTrash && it.dueDate.isNotBlank() && it.dueDate < today.toString() }

    /** Planned tasks with a slipped step and days still left before their deadline. */
    fun behind(tasks: List<Task>, today: LocalDate): List<Task> =
        tasks.filter { p -> !p.done && !p.inTrash && p.planFor.isBlank() && slipped(p, tasks, today).isNotEmpty() && endOf(p)?.let { today < it } == true }

    /** What's left of [parent]'s steps, moved evenly over the days still before its deadline: the new due days by id. */
    fun respread(parent: Task, tasks: List<Task>, events: List<Event>, today: LocalDate, dayStart: String, dayEnd: String): Map<String, LocalDate> {
        val end = endOf(parent) ?: return emptyMap()
        val left = tasks.filter { it.planFor == parent.id && !it.done && !it.inTrash }.sortedBy { it.dueDate }
        val days = days(left.size, today, end, tasks, events, dayStart, dayEnd)
        return left.zip(days).associate { (t, d) -> t.id to d }
    }

    fun planReply(parent: Task, steps: List<Task>, today: LocalDate): String =
        "Here's “${parent.text}” worked back from ${Capacity.dayWord(endOf(parent)!!, today)}, on the days with the most room:\n" +
            steps.joinToString("\n") { "- ${it.text.substringAfter(": ")}: ${Capacity.dayWord(LocalDate.parse(it.dueDate), today)}" } +
            "\nIf a step slips, I'll offer to spread the rest over the days left."

    fun behindLine(parent: Task, slipped: List<Task>): String =
        "“${slipped.first().text.substringAfter(": ")}” for “${parent.text}” slipped. Spread what's left over the days before the deadline?"
}
