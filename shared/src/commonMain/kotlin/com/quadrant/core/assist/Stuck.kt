package com.quadrant.core.assist

import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Task

/**
 * Stuck task rescue (7.9.0, the user picked it as a reason to choose Quado). A task whose day has
 * been pushed later three times is stuck: planners let it rot, Quado steps in and offers the three
 * honest ways out (break it into steps, hand it off, let it go) or keeping it as it is.
 *
 * Moves are counted in one place on each platform, where every edit to a task is stamped
 * ([counted]): the phone's Repository.edit and the shared Content.editTasks.
 */
object Stuck {
    const val LIMIT = 3

    const val BREAK = "Break it into steps"
    const val HAND_OFF = "Hand it off"
    const val LET_GO = "Let it go"
    const val KEEP = "Keep it as it is"

    /**
     * [after] with one more move when its day went later than [before]'s (a day added where there was none isn't a move).
     * Steps of a planned out task ([Task.planFor]) are moved by Quado when it spreads them, so they never count.
     */
    fun counted(before: Task, after: Task): Task =
        if (before.planFor.isBlank() && before.dueDate.isNotBlank() && after.dueDate.isNotBlank() && after.dueDate > before.dueDate && after.moves == before.moves)
            after.copy(moves = before.moves + 1) else after

    /** Open tasks moved [LIMIT] times or more since the person last chose to keep them, most moved first. */
    fun of(tasks: List<Task>): List<Task> =
        tasks.filter {
            !it.done && !it.inTrash && it.moves >= LIMIT && it.moves > it.movesSeen && it.planFor.isBlank() &&
                it.quadrant != Quadrant.ELIMINATE.id && it.quadrant != Quadrant.DELEGATE.id && it.subtasks.isEmpty()
        }
            .sortedByDescending { it.moves }

    fun line(t: Task): String =
        "“${t.text}” has moved ${t.moves} times. Something is in the way. Break it into steps, hand it off, or let it go?"

    /** What each answer does, as a message Quado already understands (sent with the task picked by @). */
    fun said(choice: String): String = when (choice) {
        BREAK -> "break it into steps"
        HAND_OFF -> "delegate it"
        LET_GO -> "move it to eliminate"
        else -> ""
    }

    /** The clause Quado adds when a move it just made is the third (or later). */
    fun clause(after: Task): String? =
        if (after.moves >= LIMIT && after.moves > after.movesSeen) "That's move ${after.moves}. If something is in the way, I can break it into steps or you can hand it off." else null
}
