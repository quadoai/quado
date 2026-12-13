package com.quadrant.core.assist

import com.quadrant.core.data.Event
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Reminder
import com.quadrant.core.data.Repeat
import com.quadrant.core.data.Task
import com.quadrant.core.data.UserCalendar
import com.quadrant.core.time.Dates
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.Month
import com.quadrant.core.time.*

/** One thing the assistant proposes. The user picks a variant and it's saved as-is. */
sealed interface Suggestion {
    val title: String
    val why: String

    data class NewTask(val task: Task, override val why: String, val linkCalendar: Boolean = false) : Suggestion {
        override val title: String get() = task.text
    }

    data class NewEvent(val event: Event, override val why: String, val quadrant: Quadrant? = null) : Suggestion {
        override val title: String get() = event.title
    }

    data class NewNote(val note: com.quadrant.core.data.Note, override val why: String) : Suggestion {
        override val title: String get() = note.title.ifBlank { note.body.lineSequence().firstOrNull().orEmpty() }
    }

    // ---- actions on things that already exist ----

    data class DeleteNote(val note: com.quadrant.core.data.Note, override val why: String) : Suggestion {
        override val title: String get() = note.title.ifBlank { "Untitled" }
    }

    data class CompleteTask(val task: Task, override val why: String) : Suggestion {
        override val title: String get() = task.text
    }
    data class DeleteTask(val task: Task, override val why: String) : Suggestion {
        override val title: String get() = task.text
    }
    data class DeleteEvent(val event: Event, override val why: String) : Suggestion {
        override val title: String get() = event.title
    }
    /** Puts an event they already have into the matrix as a linked task. */
    /** "Put that on the calendar too": a task gains an event that keeps step with it. */
    data class LinkTaskToCalendar(val task: Task, override val why: String) : Suggestion {
        override val title: String get() = task.text
    }

    data class LinkEventToMatrix(val event: Event, val quadrant: Quadrant, override val why: String) : Suggestion {
        override val title: String get() = event.title
    }

    data class MoveTask(val task: Task, val quadrant: Quadrant, override val why: String) : Suggestion {
        override val title: String get() = task.text
    }
    data class RescheduleTask(val task: Task, val date: LocalDate, val time: LocalTime?, override val why: String) : Suggestion {
        override val title: String get() = task.text
    }
    data class RescheduleEvent(val event: Event, val date: LocalDate, val time: LocalTime?, override val why: String) : Suggestion {
        override val title: String get() = event.title
    }

    /**
     * Plan my day (7.0.0): a task given a day, a time and a length, with a linked event keeping
     * step, exactly as dragging it onto an hour does. [task] is the task as it was, for Undo.
     */
    data class BlockTask(val task: Task, val date: LocalDate, val time: LocalTime, val minutes: Int, override val why: String) : Suggestion {
        override val title: String get() = task.text
    }

    /** A change to a task already made — a reminder, a length — with the task as it was, for Undo. */
    data class UpdateTask(val before: Task, val after: Task, override val why: String) : Suggestion {
        override val title: String get() = after.text
    }
    data class UpdateEvent(val before: Event, val after: Event, override val why: String) : Suggestion {
        override val title: String get() = after.title
    }
    /** A note changed by Quado (made into a checklist), with the note as it was, for Undo. */
    data class UpdateNote(val before: com.quadrant.core.data.Note, val after: com.quadrant.core.data.Note, override val why: String) : Suggestion {
        override val title: String get() = after.title.ifBlank { "Note" }
    }

    // ---- goals (7.21.0) ----

    data class NewGoal(val goal: com.quadrant.core.data.Goal, override val why: String) : Suggestion {
        override val title: String get() = goal.title
    }

    // ---- habits and templates ----

    data class NewHabit(val habit: com.quadrant.core.data.Habit, override val why: String) : Suggestion {
        override val title: String get() = habit.title
    }
    /** Ticks a habit for a day (or unticks it, if it was ticked). */
    data class TickHabit(val habit: com.quadrant.core.data.Habit, val day: LocalDate, override val why: String) : Suggestion {
        override val title: String get() = habit.title
    }
    /** A template used: what it makes is worked out up front, so Undo can take exactly that away. */
    data class UseTemplate(
        val template: com.quadrant.core.data.Template,
        val tasks: List<Task>,
        val note: com.quadrant.core.data.Note?,
        override val why: String,
    ) : Suggestion {
        override val title: String get() = template.name
    }

    // ---- the app itself ----

    /** A setting changed by Quado, with what it was so Undo can put it back. */
    data class ChangeSetting(val change: AppControl.Change, override val why: String) : Suggestion {
        override val title: String get() = change.said
    }
    /** A place in the app Quado opens. The app moves there when it is accepted. */
    data class OpenPlace(val place: AppControl.Place, override val why: String) : Suggestion {
        override val title: String get() = "Open ${place.label}"
    }

    /** True for the action variants — the ones that change something that already exists. */
    val isAction: Boolean get() = this !is NewTask && this !is NewEvent && this !is NewNote
}
