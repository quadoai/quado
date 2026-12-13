package com.quadrant.core.data

import com.quadrant.core.json.JSONArray
import com.quadrant.core.json.JSONObject
import com.quadrant.core.time.*

enum class Quadrant(val id: String, val title: String, val sub: String, val tag: String) {
    DO("do", "Do first", "Urgent & important", "Do"),
    SCHEDULE("schedule", "Schedule", "Important, not urgent", "Sch"),
    DELEGATE("delegate", "Delegate", "Urgent, not important", "Del"),
    ELIMINATE("eliminate", "Eliminate", "Neither", "Eli");

    companion object {
        fun fromId(id: String): Quadrant = entries.firstOrNull { it.id == id } ?: DO
    }
}

/**
 * The plain to do list's own place. A task kept here is in no box of the matrix until the
 * person places it in one; the matrix's four boxes never show it.
 */
const val TODO_LIST = "todo"

/** True when the task sits in one of the matrix's four boxes. */
val Task.inMatrix: Boolean get() = quadrant != TODO_LIST

/** Where a task lives, said plainly: "Schedule", or "the to do list". */
fun boxName(id: String): String = if (id == TODO_LIST) "To do list" else Quadrant.fromId(id).title
/** Where a task sits, as said in a sentence: "in Do first", "on your to do list". */
fun inBoxPhrase(id: String): String = if (id == TODO_LIST) "on your to do list" else "in " + Quadrant.fromId(id).title

/**
 * Optional task / event colour. Stored by key so the palette can be tuned later
 * without touching saved data. "" means "no colour" (the quadrant's tint is used).
 */
/**
 * Named colours for tasks, events, notes and calendars. Keys are persisted — never rename
 * or remove one, only add. Ordered as a spectrum so the picker reads as a gradient.
 */
enum class TaskColor(val key: String, val label: String, val argb: Long) {
    NONE("", "None", 0x00000000),
    ROSE("rose", "Rose", 0xFFD07A73),
    CORAL("coral", "Coral", 0xFFE4715A),
    TANGERINE("tangerine", "Tangerine", 0xFFE08A3C),
    AMBER("amber", "Amber", 0xFFD1A85E),
    OLIVE("olive", "Olive", 0xFF9BA85A),
    SAGE("sage", "Sage", 0xFF86AE7E),
    MINT("mint", "Mint", 0xFF5EC49A),
    TEAL("teal", "Teal", 0xFF4FA8A0),
    OCEAN("ocean", "Ocean", 0xFF3F9BC7),
    SKY("sky", "Sky", 0xFF5B8DBF),
    INDIGO("indigo", "Indigo", 0xFF6672D0),
    LAVENDER("lavender", "Lavender", 0xFF978DCC),
    PLUM("plum", "Plum", 0xFFA56AB8),
    BERRY("berry", "Berry", 0xFFC7588E),
    MOCHA("mocha", "Mocha", 0xFF9C7A62),
    SLATE("slate", "Slate", 0xFF8D939C);

    companion object {
        fun fromKey(key: String?): TaskColor = entries.firstOrNull { it.key == key } ?: NONE
    }
}

/** Minutes before a task / event to fire a notification. -1 = no reminder. */
object Reminder {
    const val NONE = -1

    /**
     * The presets offered as chips. Deliberately short — anything else is reachable
     * through "Custom", which keeps the editors from turning into a wall of options.
     */
    val options: List<Pair<Int, String>> = listOf(
        NONE to "None",
        0 to "At time",
        10 to "10 min before",
        30 to "30 min before",
        60 to "1 hour before",
        1440 to "1 day before",
    )

    /** True when [min] is a real offset that isn't one of the presets. */
    fun isCustom(min: Int): Boolean = min != NONE && options.none { it.first == min }

    fun label(min: Int): String = when {
        min == NONE -> "None"
        min == 0 -> "At time"
        else -> "${offsetLabel(min)} before"
    }

    /** "45 min", "1 hour 30 min", "2 days" — also used for offsets the user typed. */
    fun offsetLabel(min: Int): String = when {
        min < 60 -> "$min min"
        min % 1440 == 0 -> (min / 1440).let { if (it == 1) "1 day" else "$it days" }
        min % 60 == 0 -> (min / 60).let { if (it == 1) "1 hour" else "$it hours" }
        else -> "${min / 60} hr ${min % 60} min"
    }
}

/** Which bottom bar the user prefers. Chosen during onboarding, changeable in Preferences. */
/**
 * The faces the app can be set in. "OG" is the one Quadrant wore before it had a face of its
 * own — whatever the device calls its plain sans — and is kept because some people simply
 * prefer it. The rest are bundled, so they look the same on every device and on the desktop.
 */
enum class AppFont(val key: String, val label: String, val blurb: String) {
    QUADRANT("quadrant", "Quado", "Space Grotesk. The app's own: a grotesque with a bit of character in its a, g and y."),
    OG("og", "OG", "The plain sans the device came with. What Quado used before it had a face."),
    GEOMETRIC("geometric", "Geometric", "Outfit. Even, circular, quiet. The closest to a drawn grid."),
    ROUNDED("rounded", "Rounded", "Nunito. Softer corners and a wider eye; easiest on a long note."),
    SERIF("serif", "Serif", "Lora. Reads like a page rather than a screen."),
    MONO("mono", "Mono", "Space Mono. Fixed width, for lists and anything that should line up.");

    /** Free keeps the app's own face and the plain one; the rest come with [Feature.FONTS]. */
    val free: Boolean get() = this == QUADRANT || this == OG

    fun allowedOn(plan: Plan): Boolean = free || plan.has(Feature.FONTS)

    companion object {
        fun fromKey(key: String?): AppFont = entries.firstOrNull { it.key == key } ?: QUADRANT
    }
}

/**
 * The tabs a person can arrange along the bottom bar. Settings is not one of them: the bar's
 * style decides where that lives, so it can never be hidden by accident.
 */
enum class NavTab(val key: String, val label: String) {
    MATRIX("matrix", "Matrix"),
    QUADO("quado", "Quado"),
    NOTES("notes", "Notes"),
    CALENDAR("calendar", "Calendar");

    companion object {
        fun fromKey(key: String?): NavTab? = entries.firstOrNull { it.key == key }

        /** The order stored in [Settings.navOrder], cleaned up: known tabs, no repeats, at least two. */
        fun order(stored: String): List<NavTab> {
            val picked = stored.split(',').mapNotNull { fromKey(it.trim()) }.distinct()
            return if (picked.size >= 2) picked else entries.toList()
        }

        fun encode(tabs: List<NavTab>): String = tabs.joinToString(",") { it.key }
    }
}

/**
 * Which edge of the desktop window the sections sit on. The phone's bar is always at the
 * bottom; a computer screen is wide, tall or split, and people put their docks everywhere.
 */
enum class DesktopNav(val key: String, val label: String) {
    LEFT("left", "Left"),
    RIGHT("right", "Right"),
    TOP("top", "Top"),
    BOTTOM("bottom", "Bottom");

    /** Along the top or the bottom: the sections lie in a row rather than a column. */
    val horizontal: Boolean get() = this == TOP || this == BOTTOM

    companion object {
        fun fromKey(key: String?): DesktopNav = entries.firstOrNull { it.key == key } ?: LEFT
    }
}

/**
 * How the desktop app is laid out (7.7.7, the user: "the desktop version looks basically like the
 * mobile version but on a desktop"). Workspace: a sidebar of pages and spaces with tabs along the
 * top, the way note apps for desk work are laid out. Windows: the look of a Windows 11 app, a
 * navigation rail and a search box in the title area. Classic: the layout from before 7.7.7.
 */
enum class DesktopStyle(val key: String, val label: String, val blurb: String) {
    WORKSPACE("workspace", "Workspace", "A sidebar of pages and spaces, with tabs along the top"),
    WINDOWS("windows", "Windows", "Looks like a Windows 11 app: a navigation rail and a search box up top"),
    CLASSIC("classic", "Classic", "The sections in a bar, the way it was before");

    companion object {
        fun fromKey(key: String?): DesktopStyle = entries.firstOrNull { it.key == key } ?: WORKSPACE
    }
}

/** The desktop's parts that can be switched off in Settings → Plugins, the way a note app's core plugins can (7.7.7). */
enum class CorePlugin(val key: String, val label: String, val blurb: String, val group: String) {
    BACKLINKS("backlinks", "Backlinks", "Every note that links to the one you're reading", "Linked notes"),
    OUTLINE("outline", "Outline", "The headings of a note, to jump between", "Linked notes"),
    TAGS("tags", "Tags", "Every #tag, with how many notes use it", "Linked notes"),
    PROPERTIES("properties", "Properties", "Fields at the top of a note, like status or source", "Writing"),
    DAILY("daily", "Daily notes", "One note for each day, opened with Ctrl D", "Writing"),
    WORDS("words", "Word count", "Words and reading time under each note", "Writing"),
    INK("ink", "Ink pages", "Pages to write and draw on with a pen, finger or mouse, on their own or inside a note", "Writing"),
    BOARD("board", "Task board", "Your tasks as columns you drag between", "Planning"),
    PALETTE("palette", "Command palette", "Every action in one search box, Ctrl P", "Getting around"),
    SWITCHER("switcher", "Quick switcher", "Open any note by typing part of its name, Ctrl O", "Getting around");

    companion object {
        fun on(s: Settings, p: CorePlugin): Boolean = p.key !in s.pluginsOff.split(',')
    }
}

/** How much motion the app uses. */
enum class AnimationLevel(val key: String, val label: String, val blurb: String) {
    FULL("full", "Full", "Every transition animates"),
    MINIMAL("minimal", "Minimal", "Keeps the small, useful motion; drops the flourishes"),
    NONE("none", "Off", "No animation anywhere");

    companion object {
        fun fromKey(key: String?): AnimationLevel = entries.firstOrNull { it.key == key } ?: FULL
    }
}

enum class Repeat(val key: String, val label: String) {
    NONE("none", "Never"),
    DAILY("daily", "Daily"),
    WEEKDAYS("weekdays", "Weekdays"),
    WEEKLY("weekly", "Weekly"),
    MONTHLY("monthly", "Monthly"),
    YEARLY("yearly", "Yearly");

    companion object {
        fun fromKey(key: String?): Repeat = entries.firstOrNull { it.key == key } ?: NONE
    }
}

data class Task(
    val id: String = com.quadrant.core.newId(),
    val text: String,
    val quadrant: String,
    val done: Boolean = false,
    val description: String = "",
    /** [TaskColor.key]; empty for none. */
    val color: String = "",
    /** ISO date yyyy-MM-dd, or empty. */
    val dueDate: String = "",
    /** 24h time HH:mm, or empty for "any time that day". */
    val dueTime: String = "",
    /** The whole day rather than any time in it (7.6.5); [dueTime] is empty then. On the calendar it's an all day event. */
    val allDay: Boolean = false,
    /** How long the task is expected to take. 0 = not set. */
    val durationMin: Int = 0,
    /** Focus minutes spent on it (7.21.0): the focus timer adds them; learned pace compares them with [durationMin]. */
    val spentMin: Int = 0,
    /** The [Goal] it serves (7.21.0), or empty. */
    val goalId: String = "",
    /** Minutes before the due time to notify; [Reminder.NONE] for none. */
    val reminderMin: Int = Reminder.NONE,
    /** Id of the calendar event mirroring this task, or empty. */
    val linkedEventId: String = "",
    val createdAt: Long = nowMillis(),
    val completedAt: Long = 0L,
    /** Epoch millis when the task went to the trash; 0 = not trashed. */
    val trashedAt: Long = 0L,
    /** Last change to this task, on whichever device made it. Sync compares these. */
    val updatedAt: Long = createdAt,
    /** Steps inside the task, ticked off one by one. */
    val subtasks: List<Subtask> = emptyList(),
    /**
     * Where it happens, as the person wrote it ("Library", "12 High St"), the same as an
     * event's location. Just words: Quado never asks where the phone is.
     */
    val location: String = "",
    /**
     * The hard "due by" date (7.2.0), apart from [dueDate], the day it's planned for. "Finish the
     * essay by Friday" is due by Friday whatever day it is done on. ISO, or empty.
     */
    val deadline: String = "",
    /** Voice notes recorded on the task (7.2.0): kept under attachments/task-<id>, played in its view. */
    val recordings: List<Attachment> = emptyList(),
    /** How many times its day was pushed later (Stuck, 7.9.0): counted where every edit is stamped. */
    val moves: Int = 0,
    /** [moves] when the person last said "keep it", so the same rescue isn't offered again until it moves again. */
    val movesSeen: Int = 0,
    /** For a step of a planned out task (BackPlan, 7.9.0): the id of the task it leads up to. */
    val planFor: String = "",
) {
    val inTrash: Boolean get() = trashedAt > 0L

    /** Where a task's own files live, beside notes' attachments so one backup carries both. */
    val filesKey: String get() = "task-$id"

    /** "2/5" — how far through its steps the task is, or null when it has none. */
    val stepsLine: String? get() = if (subtasks.isEmpty()) null else "${subtasks.count { it.done }}/${subtasks.size}"

    /** Time used for reminders when the user didn't pick one. */
    val effectiveTime: String get() = dueTime.ifBlank { "09:00" }
    /** All day only while it has no time of its own: giving it a time (a drag, Quado) ends that (7.6.9). */
    val allDayNow: Boolean get() = allDay && dueTime.isBlank()

    /**
     * This task as the matrix copy of [event] (7.6.9), the same on both platforms. With [before]
     * (the event as it was), only what the event change actually changed comes across (7.6.10): an
     * "any time" task keeps no time when its event is renamed, and a place on the task survives.
     * Without it (a task made from the event) everything comes across. A repeating event's day and
     * time never move the task: one task stands for the whole series.
     */
    fun mirroring(event: Event, before: Event? = null): Task {
        fun <T> pick(now: T, was: T?, mine: T): T = if (before == null || now != was) now else mine
        val series = Repeat.fromKey(event.repeat) != Repeat.NONE && before != null
        val allDayChanged = !series && (before == null || event.allDay != before.allDay)
        val timeChanged = !series && (allDayChanged || event.time != before?.time)
        return copy(
            text = pick(event.title, before?.title, text),
            dueDate = if (series) dueDate else pick(event.date, before?.date, dueDate),
            dueTime = if (timeChanged) (if (event.allDay) "" else event.time) else dueTime,
            allDay = if (allDayChanged) event.allDay else allDay,
            durationMin = if (!series && (allDayChanged || event.durationMin != before?.durationMin)) (if (event.allDay) 0 else event.durationMin) else durationMin,
            reminderMin = pick(event.reminderMin, before?.reminderMin, reminderMin),
            color = pick(event.color, before?.color, color),
            location = pick(event.location, before?.location, location),
            description = pick(event.notes, before?.notes, description),
            linkedEventId = event.id,
        )
    }
}

/** One step inside a task. */
data class Subtask(val id: String = com.quadrant.core.newId(), val text: String, val done: Boolean = false)

/** Places written on tasks and events, most recent first, without repeats: what to offer next time. */
fun recentPlaces(tasks: List<Task>, events: List<Event>, limit: Int = 6): List<String> =
    (tasks.filter { it.location.isNotBlank() }.map { it.location.trim() to it.updatedAt } +
        events.filter { it.location.isNotBlank() && !it.isGenerated }.map { it.location.trim() to it.updatedAt })
        .sortedByDescending { it.second }.map { it.first }
        .distinctBy { it.lowercase() }.take(limit)

data class Event(
    val id: String = com.quadrant.core.newId(),
    val title: String,
    /** ISO date, yyyy-MM-dd */
    val date: String,
    /** 24h time, HH:mm */
    val time: String,
    val durationMin: Int = 30,
    val location: String = "",
    val notes: String = "",
    /** [TaskColor.key]; empty for the accent colour. */
    val color: String = "",
    val reminderMin: Int = Reminder.NONE,
    /** [Repeat.key] — the base frequency. The fields below refine it. */
    val repeat: String = Repeat.NONE.key,
    /** Repeat every N units of [repeat] (every 2 weeks, every 3 months). 1 = each. */
    val repeatEvery: Int = 1,
    /** For weekly: ISO day-of-week numbers, comma-separated ("1,3,5" = Mon Wed Fri). Empty = the start day. */
    val repeatDays: String = "",
    /** ISO date the series stops on (inclusive), or empty for never. */
    val repeatUntil: String = "",
    /** Stop after this many occurrences; 0 = no limit. */
    val repeatCount: Int = 0,
    /** ISO dates of occurrences removed from the series, comma-separated ("delete just this one"). */
    val skipDates: String = "",
    /** Id of the matrix task mirroring this event, or empty. */
    val linkedTaskId: String = "",
    /** "" for the user's own events; otherwise a generated-calendar key (holidays etc.). */
    val category: String = "",
    val allDay: Boolean = false,
    /** [UserCalendar.id] this event belongs to; empty = the default calendar. */
    val calendarId: String = "",
    /** Epoch millis when the event went to the trash; 0 = not trashed. */
    val trashedAt: Long = 0L,
    /**
     * The UID of the calendar file this came in from, when it came from one (7.1.0): opening the
     * same invite again finds this event, and a rescheduled one moves it ([com.quadrant.core.ics.IcsMerge]).
     */
    val sourceUid: String = "",
    /** Last change to this event, on whichever device made it. Sync compares these. */
    val updatedAt: Long = nowMillis(),
) {
    val inTrash: Boolean get() = trashedAt > 0L
    val isGenerated: Boolean get() = category.isNotBlank()
    val endTime: String get() = com.quadrant.core.time.Dates.addMinutes(time, durationMin)

    val skipSet: Set<String> get() = skipDates.split(',').map { it.trim() }.filter { it.isNotBlank() }.toSet()

    /** ISO day numbers from [repeatDays], in order. */
    val repeatDayNumbers: List<Int> get() = repeatDays.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }.distinct().sorted()

    /** True when the series uses anything beyond the plain preset. */
    val hasCustomRepeat: Boolean get() = repeatEvery > 1 || repeatDays.isNotBlank() || repeatUntil.isNotBlank() || repeatCount > 0
}

/**
 * A user-created calendar (School, Work, Gym…). Events inherit its colour unless they set
 * their own. The default calendar has id "" and draws in the accent colour.
 */
data class UserCalendar(
    val id: String = com.quadrant.core.newId(),
    val name: String,
    /** [TaskColor.key]; "" = accent. */
    val color: String,
    val visible: Boolean = true,
)

data class Note(
    val id: String = com.quadrant.core.newId(),
    val title: String,
    val body: String,
    val updatedAt: Long = nowMillis(),
    val pinned: Boolean = false,
    /** [TaskColor.key]; empty for plain. */
    val color: String = "",
    /**
     * Manual position, lowest first. Every note defaults to 0, in which case the list
     * falls back to newest-first; dragging one assigns real indices to the whole list.
     */
    val sortIndex: Int = 0,
    /** Folder name; empty = no folder. Folders are just labels, created by naming one. */
    val folder: String = "",
    /** Archived notes leave the main list but stay searchable under Archived. */
    val archived: Boolean = false,
    /** Epoch millis when the note went to the trash; 0 = not trashed. */
    val trashedAt: Long = 0L,
    /** Images and PDFs kept with the note; see [Attachments]. */
    val attachments: List<Attachment> = emptyList(),
    /** [NoteLock.CODE] or [NoteLock.DEVICE] when the note is locked; empty when it isn't. */
    val lock: String = "",
    /** The sealed words of a locked note ([NoteLock]); its [body] is empty while it is. */
    val sealed: String = "",
) {
    val inTrash: Boolean get() = trashedAt > 0L

    val isLocked: Boolean get() = lock.isNotEmpty()

    /** Lines that are checklist items: "[ ] text" or "[x] text". */
    val hasChecklist: Boolean get() = CHECK_LINE.containsMatchIn(body)

    companion object {
        val CHECK_LINE = Regex("""^\[( |x|X)\] """, RegexOption.MULTILINE)
    }
}

/**
 * Lifetime counters for the analytics screen. Kept separately from the task
 * list so deleting finished tasks doesn't erase the user's history.
 */
data class Stats(
    val tasksCreated: Int = 0,
    val tasksCompleted: Int = 0,
    val completedByQuadrant: Map<String, Int> = emptyMap(),
    val eventsCreated: Int = 0,
    val notesCreated: Int = 0,
    /** ISO dates (yyyy-MM-dd) on which the user did something. */
    val activeDays: List<String> = emptyList(),
    val firstUseAt: Long = 0L,
    val focusSessions: Int = 0,
    val focusMinutes: Int = 0,
)

enum class ThemeMode(val key: String, val label: String, /** One line under the theme picker (7.5.5). */ val blurb: String) {
    SYSTEM("system", "System", "Light or dark, whichever your device is set to."),
    LIGHT("light", "Light", "Soft and bright, easy to read in daylight."),
    DARK("dark", "Dark", "Calm greys that are easy on the eyes at night."),
    /** True black, for the screens where an unlit pixel costs nothing. */
    BLACK("black", "Black", "True black. On OLED screens the background then uses no power."),
    /**
     * Black and white (7.0.0; true black with white ink since 7.7.6, the user: "black and white
     * mode, black and silver mode, as distinct themes"): no colour anywhere, the boxes in greys.
     */
    MONO("mono", "Black and white", "True black with white. No colour at all, so there's no accent to pick."),
    /** Black and silver (7.7.6): true black with cool silver in place of an accent. */
    SILVER("silver", "Black and silver", "True black with cool silver. No colour, so there's no accent to pick.");

    /** These themes draw in their own ink, so the accent picker is off while they're on. */
    val fixedAccent: Boolean get() = this == MONO || this == SILVER

    /** What the accent picker says while it's off, or null when it's on. */
    val accentNote: String? get() = when (this) {
        MONO -> "Black and white draws in white, so accents are off. Your accent comes back with any other theme."
        SILVER -> "Black and silver draws in silver, so accents are off. Your accent comes back with any other theme."
        else -> null
    }

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

/** Accent palettes. The layout never changes — only the highlight colour. */
enum class AppPalette(val key: String, val label: String, val darkAccent: Long, val lightAccent: Long) {
    /** The brand (Evergreen, 2026-11-23): spruce on light, its bright twin on dark. The default. */
    EVERGREEN("evergreen", "Evergreen", 0xFF65D2D2, 0xFF00696A),
    SLATE("slate", "Slate", 0xFFD5DAE0, 0xFF2B2F36),
    OCEAN("ocean", "Ocean", 0xFF6FA3D8, 0xFF2F6FAE),
    SAGE("sage", "Sage", 0xFF8FBB86, 0xFF4E8A48),
    ROSE("rose", "Rose", 0xFFE08A83, 0xFFB8544C),
    AMBER("amber", "Amber", 0xFFE0B66A, 0xFFB0812C),
    LAVENDER("lavender", "Lavender", 0xFFA79DDD, 0xFF6F63B5),
    TEAL("teal", "Teal", 0xFF5FBDB4, 0xFF2E8A82),
    /** Ink on warm stone with a clay accent (2026-12-01): its own surfaces, not just an accent (ui stonePalette). */
    STONE("stone", "Stone", 0xFFD7835A, 0xFFA4532E);

    companion object {
        fun fromKey(key: String?): AppPalette = entries.firstOrNull { it.key == key } ?: EVERGREEN
    }
}

/** One thing the person asked Quado, kept so it can be asked again or edited. */
data class QuadoQuery(val text: String, val at: Long) {
    companion object {
        const val MAX = 60
        fun decodeList(raw: String?): List<QuadoQuery> = runCatching {
            val arr = JSONArray(raw ?: "[]")
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let { o -> QuadoQuery(o.optString("text"), o.optLong("at")) } }
        }.getOrDefault(emptyList())
        fun encodeList(list: List<QuadoQuery>): String =
            JSONArray().apply { list.forEach { put(JSONObject().put("text", it.text).put("at", it.at)) } }.toString()
    }
}

/** A Search query the person chose to keep: "#uni with attachments, newest first". */
data class SavedFilter(
    val name: String,
    val query: String = "",
    val folder: String = "",
    val tag: String = "",
    val attachments: Boolean = false,
    val checklists: Boolean = false,
    val sort: String = "EDITED",
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name); put("query", query); put("folder", folder); put("tag", tag)
        put("attachments", attachments); put("checklists", checklists); put("sort", sort)
    }

    companion object {
        fun fromJson(o: JSONObject) = SavedFilter(
            o.optString("name"), o.optString("query"), o.optString("folder"), o.optString("tag"),
            o.optBoolean("attachments"), o.optBoolean("checklists"), o.optString("sort", "EDITED"),
        )
        fun decodeList(raw: String?): List<SavedFilter> = runCatching {
            val arr = JSONArray(raw ?: "[]"); (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(::fromJson) }
        }.getOrDefault(emptyList())
        fun encodeList(list: List<SavedFilter>): String = JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()
    }
}

/**
 * What the person mostly uses Quadrant for. Each purpose is a bundle: an accent, a calendar
 * view and a notes view that suit that kind of week, applied in one tap and adjustable
 * afterwards like any other setting.
 */
/**
 * How the phone's Quick Settings tiles are drawn (7.0.9, the user: "make the tile icons appear more
 * like they come from Quado. Keep the current way they look as a setting in appearance").
 */
enum class TileLook(val key: String, val label: String, val blurb: String) {
    QUADO("quado", "Quado Tile Look", "Each tile is a cell of Quado's mark with its sign cut out of it."),
    SIMPLE("simple", "Simple Tile Look", "Plain outlines, like the phone's own tiles.");

    companion object {
        fun fromKey(key: String?): TileLook = entries.firstOrNull { it.key == key } ?: QUADO
    }
}

enum class Purpose(val key: String, val label: String, val blurb: String, val palette: AppPalette, val calendarView: String, val notesView: String, val matrixMode: String) {
    STUDY("study", "Study", "Classes and deadlines: a week grid, notes in boxes, a calm lavender.", AppPalette.LAVENDER, "detailed", "boxes", "list"),
    WORK("work", "Work", "Meetings and projects: the agenda, compact notes, ocean blue.", AppPalette.OCEAN, "agenda", "compact", "matrix"),
    HOME("home", "Home and family", "Errands and plans: a stacked month, detailed notes, warm sage.", AppPalette.SAGE, "stacked", "detailed", "list"),
    CREATIVE("creative", "Creative work", "Ideas and drafts: a compact month, big note cards, rose.", AppPalette.ROSE, "compact", "boxes", "matrix"),
    GENERAL("general", "A bit of everything", "The defaults: agenda, boxes, evergreen.", AppPalette.EVERGREEN, "agenda", "boxes", "matrix");

    companion object {
        fun fromKey(key: String?): Purpose = entries.firstOrNull { it.key == key } ?: GENERAL
    }
}

enum class CalendarView(val key: String, val label: String, val short: String) {
    AGENDA("agenda", "Agenda", "List"),
    STACKED("stacked", "Stacked", "Stack"),
    COMPACT("compact", "Compact", "Grid"),
    DETAILED("detailed", "Detailed", "Week");

    companion object {
        fun fromKey(key: String?): CalendarView = entries.firstOrNull { it.key == key } ?: AGENDA
    }
}

/** The ways notes are shown, in the order they are offered. List was removed in 6.34.0 (the user). */
enum class NotesView(val key: String, val label: String) {
    BOXES("boxes", "Boxes"),
    STACKED("stacked", "Stacked"),
    COMPACT("compact", "Compact"),
    DETAILED("detailed", "Detailed");

    companion object {
        /** A stored "list" (before 6.34.0) becomes Compact, the nearest look. */
        fun fromKey(key: String?): NotesView = if (key == "list") COMPACT else entries.firstOrNull { it.key == key } ?: BOXES
    }
}

data class Settings(
    /** Anonymous, locally generated identifier for this install; tells devices apart in sync. */
    val deviceId: String = "",
    /**
     * The person's User ID ([com.quadrant.core.sync.Identity]): the same on every device they
     * join, typed in with the sync passcode to join one. Made up here; the server only sees a hash of it with the passcode (Account.id).
     */
    val userId: String = "",
    /** Ask before a swipe-to-delete removes a task. */
    val confirmDelete: Boolean = true,
    /** The in-app guide has been dismissed at least once. */
    val seenGuide: Boolean = false,
    /** The first-launch welcome has been completed. */
    val onboarded: Boolean = false,
    /** First name — what Quado calls the person. Required at onboarding. */
    val userName: String = "",
    /** Optional; used where a full name reads better (a key's holder, exports). */
    val userLastName: String = "",
    val themeMode: String = ThemeMode.SYSTEM.key,
    val palette: String = AppPalette.EVERGREEN.key,
    val calendarView: String = CalendarView.AGENDA.key,
    val widgetCalendarView: String = CalendarView.AGENDA.key,
    val notesView: String = NotesView.BOXES.key,
    /** Explain what an invitation keeps and what it can't, before adding one opened from a file (7.1.0). */
    val icsNotice: Boolean = true,
    /** "HH:mm" for the evening "Plan tomorrow" moment (7.2.0), or blank when it's off. */
    val planTomorrowAt: String = "",
    /** Offer to move planned blocks when the day's events change under them (7.2.0, Ultra). */
    val replanWatch: Boolean = true,
    /** The day's brief at the top of Quado until something is asked (7.2.0). */
    val briefCard: Boolean = true,
    /** Helpers turned off, by key ([Helper]); empty means all on (7.9.0). */
    val helpersOff: String = "",
    /** Promises the person said weren't promises ([com.quadrant.core.assist.Promises]), by key, comma separated. */
    val promisesSeen: String = "",
    /** Easy days (7.21.0, kind accounting): ISO dates the person took it easy, comma separated. Habit streaks pause on them, and the Brief keeps to three things. */
    val restDays: String = "",
    /** The day the carry over card was answered (7.21.0), so it asks once a day at most. */
    val carryAskedOn: String = "",
    /** [com.quadrant.core.account.Account.keyTag] of the typed key once the server confirmed it for this device (7.21.2). Device only. */
    val keyVerified: String = "",
    /** A typed key set aside until it can be confirmed online (7.21.2): it comes back by itself. Device only. */
    val pendingKey: String = "",
    /** Today's focus count (7.21.0): "yyyy-MM-dd|sessions", for the comeback line. */
    val focusDay: String = "",
    /** How the phone's Quick Settings tiles are drawn ([TileLook]). */
    val tileLook: String = TileLook.QUADO.key,
    /** The newest release whose "What's new" this device has shown ([WhatsNew]); blank before 7.5.7. */
    val seenVersion: String = "",
    /** Keys of generated calendars (holidays, observances…) shown alongside the user's events. */
    val holidayRegions: Set<String> = emptySet(),
    /** Reminder offset preselected in the editors. */
    val defaultReminderMin: Int = Reminder.NONE,
    val notificationsEnabled: Boolean = true,
    /** Short tones on the things you do: adding, finishing, deleting, the timer. */
    val soundEnabled: Boolean = true,
    val focusLengthMin: Int = 25,
    val breakLengthMin: Int = 5,
    /** Epoch millis when the running focus session ends; 0 when idle. */
    val focusEndAt: Long = 0L,
    val focusTaskId: String = "",
    /** ISO date the widget calendar has selected (grid views). */
    val widgetSelectedDate: String = "",
    val widgetMonthOffset: Int = 0,
    /** UI scale multiplier, 1.0–3.0. */
    val uiScale: Float = 1f,
    /** [AppFont.key] — the face the whole app is set in. */
    val font: String = AppFont.QUADRANT.key,
    /** The face notes are written and read in. Blank means whatever the rest of the app uses. */
    val noteFont: String = "",
    /**
     * The tabs in the bottom bar, in order, as a comma-separated list of [NavTab] keys.
     * Settings is not in here — the bar's style decides where that sits. Empty means the
     * four of them in the order they were designed in.
     */
    val navOrder: String = "",
    /** [AnimationLevel.key] — how much motion the app uses. */
    val animations: String = AnimationLevel.FULL.key,
    /** The post-onboarding tutorial has been finished or skipped. */
    val seenTutorial: Boolean = false,

    // ---- Notes editor ----
    /** Save while typing and on leaving; off means only the Save button and leaving write. */
    val notesAutosave: Boolean = true,
    /** Open existing notes in read mode (checklists tappable); tap Edit to change text. */
    val notesOpenPreview: Boolean = true,
    /** New notes focus the body rather than the title. */
    val notesCursorInBody: Boolean = true,
    /** Unchecking a checklist item scrolls back to the top. */
    val notesScrollTopOnUncheck: Boolean = false,
    /**
     * Let the phone's own speech service turn speech into words when the phone can't do it
     * on the device. Off by default: that service may send the sound away to be recognised.
     */
    val allowSpeechService: Boolean = false,
    /** [TaskColor.key] applied to new notes; empty = plain. */
    val notesDefaultColor: String = "",
    /** Days a note stays in the trash before it is removed for good. */
    val trashKeepDays: Int = 30,
    /** [ImageMode.key] applied when an image is put into a note. */
    val imageMode: String = ImageMode.COMPRESSED.key,
    /** "matrix" or "list": how the first tab shows tasks. */
    val matrixMode: String = "matrix",
    /** [Purpose.key]: what the app is mostly used for. */
    val purpose: String = Purpose.GENERAL.key,
    /** [Plan.key]. Everything is open while there is no store; the store decides later. */
    /**
     * The tier a stored key grants, kept as a setting only so the rest of the app can read it
     * cheaply. The key itself is the truth; see [licenceKey].
     */
    val plan: String = "free",
    /** Which edge of the desktop window carries the sections (the Classic layout only). The phone ignores it. */
    val desktopNav: String = DesktopNav.LEFT.key,
    /** [DesktopStyle.key]: how the desktop app is laid out (7.7.7). The phone ignores it. */
    val desktopStyle: String = DesktopStyle.WORKSPACE.key,
    /** Desktop core plugins switched off, as [CorePlugin.key]s joined by commas (7.7.7). */
    val pluginsOff: String = "",
    /** Bigger targets and finger friendly spacing on a touch screen (desktop, 7.7.7). */
    val touchMode: Boolean = false,
    /**
     * Claude on this computer may use Quado's tools (desktop, 7.7.7, off until the person turns it
     * on in Connections). Only this computer can reach it, with a secret kept in Quado's folder.
     */
    val claudeLink: Boolean = false,
    /** Phone: read notifications for Found for you (2026-11-29); needs the system's notification access too. */
    val readNotifications: Boolean = false,
    /** Android: show the phone's own calendars, read only ([LinkedCalendars], 7.19.0). Needs READ_CALENDAR. */
    val phoneCalendars: Boolean = false,
    /** The browser extension may add to Quado and read today's plan, through `Quado --native-host` (2026-11-23). */
    val browserLink: Boolean = false,
    /** The key the person pasted in, exactly as they pasted it. Proved on the device. */
    val licenceKey: String = "",
    /**
     * Folders the person has made, whether or not anything is in one yet.
     *
     * Folders used to be inferred from the notes that mentioned them, which meant a new
     * folder vanished the moment you left it and reappeared only once something was filed —
     * a filing cabinet that refuses to admit a drawer exists until you put paper in it.
     */
    val folders: List<String> = emptyList(),
    /** When the current window began; 0 before anything has been made. See [Quota]. */
    val freeWindowStart: Long = 0L,
    /** How large this window's allowance is; 0 before the first thing is made. */
    val freeAllowance: Int = 0,
    /** The key of the plan the count was made under, so a change of plan starts afresh. */
    val quotaPlan: String = "",
    /** How much of it has been used. */
    val freeUsed: Int = 0,
    /** Search filters the person saved. */
    val savedFilters: List<SavedFilter> = emptyList(),
    /** What the person told Quado about themselves and why they use the app. Goes into every prompt. */
    val quadoProfile: String = "",
    /** Past Quado requests, newest first (Plus and up). */
    val quadoHistory: List<QuadoQuery> = emptyList(),
    /**
     * The person said yes to Quado learning from how they use the app to set it up for them
     * (`assist/Tailor.kt`). Off until asked; nothing it reads leaves the device.
     */
    val tailorAllowed: Boolean = false,
    /** The working day Plan my day fits things into, HH:mm. */
    val dayStart: String = "08:00",
    val dayEnd: String = "21:00",

    // ---- Sync ----
    /** Retired 2026-11-28 (WiFi sync is gone); kept so older settings still read. Unused. */
    val lanEnabled: Boolean = false,
    /**
     * The sync passcode (7.0.0): made up by the app, shown on the Sync page, typed with the User
     * ID on a device that joins. With [userId] it seals Wi-Fi and server sync. Never backed up.
     */
    val lanCode: String = "",
    /**
     * The sync password (2026-11-28, Signal's PIN): blank for none. When set it is part of the account's
     * secret ([com.quadrant.core.sync.Identity.secret]), so the User ID and passcode alone open nothing.
     * Kept on the device like the passcode, never in a backup, never sent anywhere except sealed in a QR link.
     */
    val lanPin: String = "",
    /** Devices allowed to sync with this one, by the id they announce. Approved once, kept. */
    val lanTrusted: Set<String> = emptySet(),
    /** What this device calls itself to the others. */
    val deviceName: String = "",
    /** Off by default, and off means the app opens no connections at all. */
    val syncEnabled: Boolean = false,
    /**
     * What this device takes in from the account (2026-11-28, linking's "choose what"): blank for
     * everything, else a comma list of tasks, events, notes, calendars, habits. The shared file
     * always keeps everything; this only decides what lands here.
     */
    val syncKinds: String = "",
    /** Linking's "start fresh": things last changed before this time (ms) stay off this device. 0 for none. */
    val syncSince: Long = 0L,
    /**
     * Where server rounds go (7.9): true is Quado's own server (sealed, Plus), false the person's
     * WebDAV below (Ultra). Settings saved before 7.9 read as false when they had an address.
     */
    val syncCloud: Boolean = true,
    /** The WebDAV address of the person's own storage, e.g. https://cloud.example.com/remote.php/dav/files/me */
    val syncUrl: String = "",
    val syncUser: String = "",
    val syncPassword: String = "",
    /** The folder to keep the shared file in. */
    val syncFolder: String = "quadrant",
    /** How long to wait on a server before calling it unreachable. */
    val syncTimeoutSeconds: Int = 8,
    /** Sync when the app opens. */
    val syncOnStart: Boolean = true,
    /** Sync a moment after something changes. */
    val syncOnChange: Boolean = true,
    /** Only over Wi-Fi, for people who pay for their data. */
    val syncWifiOnly: Boolean = false,
    /** Minutes between background rounds; 0 for none. */
    val syncEveryMinutes: Int = 0,

    // ---- Backup ----
    val backupEncrypt: Boolean = false,
    val backupIncludeSettings: Boolean = true,

    // ---- Security ----
    /** Ask for fingerprint, face or the device PIN before showing anything. */
    val appLock: Boolean = false,

    // ---- Auto Brief (the morning summary until 7.7.6; AutoBrief.kt) ----
    /** One quiet notification with the day ahead, at [morningSummaryTime] on [autoBriefDays]. */
    val morningSummary: Boolean = true,
    /** When it arrives, HH:mm. */
    val morningSummaryTime: String = "07:30",
    /** The days it comes on, ISO day numbers ("1,2,3,4,5"); blank is every day. */
    val autoBriefDays: String = "",
    /** The week ahead too, on the first brief of the week. */
    val autoBriefWeek: Boolean = true,
    /** More briefs beside the first (7.18.1, [AutoBrief.Slot]): "HH:mm|days|cover" joined by ";", blank for none. */
    val moreBriefs: String = "",
)

// ---- JSON encoding (org.json keeps the build free of extra plugins) ----

object Json {

    fun encodeTasks(tasks: List<Task>): String {
        val arr = JSONArray()
        tasks.forEach { t ->
            arr.put(JSONObject().apply {
                put("id", t.id)
                put("text", t.text)
                put("quadrant", t.quadrant)
                put("done", t.done)
                put("description", t.description)
                put("color", t.color)
                put("dueDate", t.dueDate)
                put("dueTime", t.dueTime)
                if (t.allDay) put("allDay", true)
                put("durationMin", t.durationMin)
                if (t.spentMin > 0) put("spentMin", t.spentMin)
                if (t.goalId.isNotBlank()) put("goalId", t.goalId)
                put("reminderMin", t.reminderMin)
                put("linkedEventId", t.linkedEventId)
                put("createdAt", t.createdAt)
                put("completedAt", t.completedAt)
                put("trashedAt", t.trashedAt)
                put("updatedAt", t.updatedAt)
                if (t.subtasks.isNotEmpty()) put("subtasks", JSONArray().apply {
                    t.subtasks.forEach { s -> put(JSONObject().put("id", s.id).put("text", s.text).put("done", s.done)) }
                })
                if (t.location.isNotBlank()) put("location", t.location)
                if (t.deadline.isNotBlank()) put("deadline", t.deadline)
                if (t.moves > 0) put("moves", t.moves)
                if (t.movesSeen > 0) put("movesSeen", t.movesSeen)
                if (t.planFor.isNotBlank()) put("planFor", t.planFor)
                if (t.recordings.isNotEmpty()) put("recordings", attachmentsJson(t.recordings))
            })
        }
        return arr.toString()
    }

    fun decodeTasks(raw: String?): List<Task> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Task(
                    id = o.optString("id", com.quadrant.core.newId()),
                    text = o.optString("text"),
                    quadrant = o.optString("quadrant", Quadrant.DO.id),
                    done = o.optBoolean("done", false),
                    description = o.optString("description", ""),
                    color = o.optString("color", ""),
                    dueDate = o.optString("dueDate", ""),
                    dueTime = o.optString("dueTime", ""),
                    allDay = o.optBoolean("allDay", false),
                    durationMin = o.optInt("durationMin", 0),
                    spentMin = o.optInt("spentMin", 0),
                    goalId = o.optString("goalId", ""),
                    reminderMin = o.optInt("reminderMin", Reminder.NONE),
                    linkedEventId = o.optString("linkedEventId", ""),
                    createdAt = o.optLong("createdAt", 0L),
                    completedAt = o.optLong("completedAt", 0L),
                    trashedAt = o.optLong("trashedAt", 0L),
                    updatedAt = o.optLong("updatedAt", o.optLong("createdAt", 0L)),
                    subtasks = o.optJSONArray("subtasks")?.let { a ->
                        (0 until a.length()).mapNotNull { k -> a.optJSONObject(k)?.let { s -> Subtask(s.optString("id", com.quadrant.core.newId()), s.optString("text"), s.optBoolean("done")) } }
                    }.orEmpty(),
                    // Older tasks kept a saved spot ("place"); its name is what carries over.
                    location = o.optString("location", "").ifBlank { o.optJSONObject("place")?.optString("name").orEmpty() },
                    deadline = o.optString("deadline", ""),
                    moves = o.optInt("moves", 0),
                    movesSeen = o.optInt("movesSeen", 0),
                    planFor = o.optString("planFor", ""),
                    recordings = o.optJSONArray("recordings")?.let(::attachmentsOf).orEmpty(),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun attachmentsJson(list: List<Attachment>) = JSONArray().apply {
        list.forEach { a ->
            put(JSONObject().apply {
                put("name", a.name); put("kind", a.kind); put("bytes", a.bytes)
                put("addedAt", a.addedAt); put("label", a.label); put("caption", a.caption); put("size", a.size)
            })
        }
    }

    private fun attachmentsOf(arr: JSONArray): List<Attachment> = (0 until arr.length()).mapNotNull { k ->
        arr.optJSONObject(k)?.let { a ->
            Attachment(
                name = a.optString("name"), kind = a.optString("kind", "audio"), bytes = a.optLong("bytes", 0L),
                addedAt = a.optLong("addedAt", 0L), label = a.optString("label", ""), caption = a.optString("caption", ""), size = a.optInt("size", 2),
            )
        }
    }

    fun encodeEvents(events: List<Event>): String {
        val arr = JSONArray()
        events.forEach { e ->
            arr.put(JSONObject().apply {
                put("id", e.id)
                put("title", e.title)
                put("date", e.date)
                put("time", e.time)
                put("durationMin", e.durationMin)
                put("location", e.location)
                put("notes", e.notes)
                put("color", e.color)
                put("reminderMin", e.reminderMin)
                put("repeat", e.repeat)
                put("repeatEvery", e.repeatEvery)
                put("repeatDays", e.repeatDays)
                put("repeatUntil", e.repeatUntil)
                put("repeatCount", e.repeatCount)
                put("skipDates", e.skipDates)
                put("linkedTaskId", e.linkedTaskId)
                put("category", e.category)
                put("allDay", e.allDay)
                put("calendarId", e.calendarId)
                if (e.sourceUid.isNotBlank()) put("sourceUid", e.sourceUid)
                put("trashedAt", e.trashedAt)
                put("updatedAt", e.updatedAt)
            })
        }
        return arr.toString()
    }

    fun decodeEvents(raw: String?): List<Event> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Event(
                    id = o.optString("id", com.quadrant.core.newId()),
                    title = o.optString("title"),
                    date = o.optString("date"),
                    time = o.optString("time", "09:00"),
                    durationMin = o.optInt("durationMin", 30),
                    location = o.optString("location", ""),
                    notes = o.optString("notes", ""),
                    color = o.optString("color", ""),
                    reminderMin = o.optInt("reminderMin", Reminder.NONE),
                    repeat = o.optString("repeat", Repeat.NONE.key),
                    repeatEvery = o.optInt("repeatEvery", 1).coerceIn(1, 99),
                    repeatDays = o.optString("repeatDays", ""),
                    repeatUntil = o.optString("repeatUntil", ""),
                    repeatCount = o.optInt("repeatCount", 0).coerceAtLeast(0),
                    skipDates = o.optString("skipDates", ""),
                    linkedTaskId = o.optString("linkedTaskId", ""),
                    category = o.optString("category", ""),
                    allDay = o.optBoolean("allDay", false),
                    calendarId = o.optString("calendarId", ""),
                    sourceUid = o.optString("sourceUid", ""),
                    trashedAt = o.optLong("trashedAt", 0L),
                    updatedAt = o.optLong("updatedAt", 0L),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun encodeCalendars(list: List<UserCalendar>): String {
        val arr = JSONArray()
        list.forEach { c ->
            arr.put(JSONObject().apply {
                put("id", c.id); put("name", c.name); put("color", c.color); put("visible", c.visible)
            })
        }
        return arr.toString()
    }

    fun decodeCalendars(raw: String?): List<UserCalendar> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                UserCalendar(
                    id = o.optString("id", com.quadrant.core.newId()),
                    name = o.optString("name"),
                    color = o.optString("color", ""),
                    visible = o.optBoolean("visible", true),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun encodeFiles(files: List<StoredFile>): String {
        val arr = JSONArray()
        files.forEach { f ->
            arr.put(
                JSONObject().apply {
                    put("id", f.id); put("name", f.name); put("label", f.label); put("kind", f.kind)
                    put("bytes", f.bytes); put("folder", f.folder); put("addedAt", f.addedAt)
                    put("updatedAt", f.updatedAt); put("trashedAt", f.trashedAt)
                },
            )
        }
        return arr.toString()
    }

    fun decodeFiles(raw: String?): List<StoredFile> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                StoredFile(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    label = o.optString("label", o.optString("name")),
                    kind = o.optString("kind", "file"),
                    bytes = o.optLong("bytes"),
                    folder = o.optString("folder"),
                    addedAt = o.optLong("addedAt"),
                    updatedAt = o.optLong("updatedAt", o.optLong("addedAt")),
                    trashedAt = o.optLong("trashedAt"),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun encodeNotes(notes: List<Note>): String {
        val arr = JSONArray()
        notes.forEach { n ->
            arr.put(JSONObject().apply {
                put("id", n.id)
                put("title", n.title)
                put("body", n.body)
                put("updatedAt", n.updatedAt)
                put("pinned", n.pinned)
                put("color", n.color)
                put("sortIndex", n.sortIndex)
                put("folder", n.folder)
                put("archived", n.archived)
                put("trashedAt", n.trashedAt)
                if (n.lock.isNotEmpty()) { put("lock", n.lock); put("sealed", n.sealed) }
                put("attachments", JSONArray().apply {
                    n.attachments.forEach { a ->
                        put(
                            JSONObject().apply {
                                put("name", a.name); put("kind", a.kind); put("bytes", a.bytes)
                                put("addedAt", a.addedAt); put("label", a.label)
                                put("caption", a.caption); put("size", a.size)
                            },
                        )
                    }
                })
            })
        }
        return arr.toString()
    }

    fun decodeNotes(raw: String?): List<Note> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Note(
                    id = o.optString("id", com.quadrant.core.newId()),
                    title = o.optString("title"),
                    body = o.optString("body"),
                    updatedAt = o.optLong("updatedAt", 0L),
                    pinned = o.optBoolean("pinned", false),
                    color = o.optString("color", ""),
                    sortIndex = o.optInt("sortIndex", 0),
                    folder = o.optString("folder", ""),
                    archived = o.optBoolean("archived", false),
                    trashedAt = o.optLong("trashedAt", 0L),
                    lock = o.optString("lock", ""),
                    sealed = o.optString("sealed", ""),
                    attachments = o.optJSONArray("attachments")?.let { arr ->
                        (0 until arr.length()).mapNotNull { k ->
                            arr.optJSONObject(k)?.let { a ->
                                Attachment(
                                    name = a.optString("name"),
                                    kind = a.optString("kind", "image"),
                                    bytes = a.optLong("bytes", 0L),
                                    addedAt = a.optLong("addedAt", 0L),
                                    label = a.optString("label", ""),
                                    caption = a.optString("caption", ""),
                                    size = a.optInt("size", 2),
                                )
                            }
                        }
                    } ?: emptyList(),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun encodeStats(s: Stats): String = JSONObject().apply {
        put("tasksCreated", s.tasksCreated)
        put("tasksCompleted", s.tasksCompleted)
        put("completedByQuadrant", JSONObject(s.completedByQuadrant))
        put("eventsCreated", s.eventsCreated)
        put("notesCreated", s.notesCreated)
        put("activeDays", JSONArray(s.activeDays))
        put("firstUseAt", s.firstUseAt)
        put("focusSessions", s.focusSessions)
        put("focusMinutes", s.focusMinutes)
    }.toString()

    fun decodeStats(raw: String?): Stats {
        if (raw.isNullOrBlank()) return Stats()
        return runCatching {
            val o = JSONObject(raw)
            val byQ = o.optJSONObject("completedByQuadrant")
            val map = buildMap {
                byQ?.keys()?.forEach { k -> put(k, byQ.optInt(k, 0)) }
            }
            val days = o.optJSONArray("activeDays")
            Stats(
                tasksCreated = o.optInt("tasksCreated", 0),
                tasksCompleted = o.optInt("tasksCompleted", 0),
                completedByQuadrant = map,
                eventsCreated = o.optInt("eventsCreated", 0),
                notesCreated = o.optInt("notesCreated", 0),
                activeDays = days?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty(),
                firstUseAt = o.optLong("firstUseAt", 0L),
                focusSessions = o.optInt("focusSessions", 0),
                focusMinutes = o.optInt("focusMinutes", 0),
            )
        }.getOrDefault(Stats())
    }
}

/**
 * How many days in a row end today (or yesterday, if today has not been used yet).
 *
 * Shared so the phone and the desktop count the same way: a streak that disagrees between
 * two devices looking at the same data would be worse than no streak at all.
 */
fun currentStreak(activeDays: List<String>, today: kotlinx.datetime.LocalDate = kotlinx.datetime.LocalDate.now()): Int {
    val set = activeDays.toSet()
    var day = today
    if (day.toString() !in set) day = day.minusDays(1)
    var n = 0
    while (day.toString() in set) { n++; day = day.minusDays(1) }
    return n
}

/**
 * The start of a long text, for previews: a card shows a few lines, but laying out text means
 * measuring all of it, and a note holding megabytes (a PDF read as text, once) froze the app
 * for seconds on every frame. Previews measure at most this much.
 */
fun String.preview(chars: Int = 600, lines: Int = 12): String {
    if (length <= chars && count { it == '\n' } < lines) return this
    val cut = take(chars)
    val lineCut = cut.lineSequence().take(lines).joinToString("\n")
    return if (lineCut.length < length) "$lineCut…" else lineCut
}


/** The focus timer's lengths: the chips both apps offer, and the range a custom length may take. */
object FocusLengths {
    val PRESETS = listOf(15, 25, 45, 60, 90)
    const val MIN = 1
    const val MAX = 240
    fun valid(minutes: Int) = minutes in MIN..MAX
}

/** How notes are listed everywhere (7.6.10): pinned first, then the order the person dragged them into, then newest. */
val NotesOrder: Comparator<Note> = compareByDescending<Note> { it.pinned }.thenBy { it.sortIndex }.thenByDescending { it.updatedAt }
