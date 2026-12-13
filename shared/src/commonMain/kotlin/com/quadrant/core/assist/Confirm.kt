package com.quadrant.core.assist

/**
 * One short line saying what a request just did, for places that have no conversation to show
 * it in: the home screen widgets on the phone, the tray's quick add on a computer.
 */
object Confirm {
    private fun q(s: String) = "“" + s.trim().take(40) + "”"

    fun of(s: Suggestion): String = when (s) {
        is Suggestion.NewTask -> "Added ${q(s.task.text)}"
        is Suggestion.NewEvent -> "${q(s.event.title)} is on the calendar"
        is Suggestion.NewNote -> "Saved ${q(s.note.title.ifBlank { "a note" })} to Notes"
        is Suggestion.DeleteNote -> "Moved ${q(s.note.title.ifBlank { "the note" })} to the trash"
        is Suggestion.CompleteTask -> "Ticked off ${q(s.task.text)}"
        is Suggestion.DeleteTask -> "Removed ${q(s.task.text)}"
        is Suggestion.DeleteEvent -> "Removed ${q(s.event.title)}"
        is Suggestion.MoveTask -> "Moved ${q(s.task.text)} to ${s.quadrant.title}"
        is Suggestion.RescheduleTask -> "Moved ${q(s.task.text)}"
        is Suggestion.RescheduleEvent -> "Moved ${q(s.event.title)}"
        is Suggestion.UpdateTask -> "Changed ${q(s.after.text)}"
        is Suggestion.UpdateEvent -> "Changed ${q(s.after.title)}"
        is Suggestion.UpdateNote -> "Changed ${q(s.after.title.ifBlank { "the note" })}"
        is Suggestion.NewHabit -> "Started the habit ${q(s.habit.title)}"
        is Suggestion.NewGoal -> "Set the goal ${q(s.goal.title)}"
        is Suggestion.TickHabit -> "Ticked ${q(s.habit.title)} for the day"
        else -> "Done"
    }

    /** Several things at once: the first, and how many more. */
    fun of(list: List<Suggestion>): String? = when (list.size) {
        0 -> null
        1 -> of(list[0])
        else -> of(list[0]) + ", and ${list.size - 1} more"
    }
}
