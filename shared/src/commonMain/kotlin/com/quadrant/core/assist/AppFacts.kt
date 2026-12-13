package com.quadrant.core.assist

import kotlin.math.roundToInt
import com.quadrant.core.data.AnimationLevel
import com.quadrant.core.data.AppFont
import com.quadrant.core.data.AppPalette
import com.quadrant.core.data.CalendarView
import com.quadrant.core.data.DesktopNav
import com.quadrant.core.data.Event
import com.quadrant.core.data.Note
import com.quadrant.core.data.NotesView
import com.quadrant.core.data.PdfGroup
import com.quadrant.core.data.PdfTool
import com.quadrant.core.data.Purpose
import com.quadrant.core.data.Quadrant
import com.quadrant.core.data.Reminder
import com.quadrant.core.data.Repeat
import com.quadrant.core.data.Settings
import com.quadrant.core.data.Task
import com.quadrant.core.data.TaskColor
import com.quadrant.core.data.ThemeMode

/**
 * What the app itself is made of, answered exactly: "how many fonts are there?", "which themes
 * can I pick?", "what font am I using?", "is dark mode on?", "how many notes do I have?". These
 * used to fall through to the refusal (the user's screenshot, 6.26.0) because the guide talks
 * about fonts but never lists them. Every answer is read from the app's own lists and the
 * person's own settings, so it is never out of date.
 */
internal object AppFacts {

    private fun r(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    /** How people ask about what's there. "Can you…" is an instruction, not a question. */
    private val ASKING = r("""^(?:(?:hey|ok|okay|so|um)[,\s]+)*(?:quado[,:]?\s+)?(?:how many|how much|what|what's|whats|which|list|name|tell me|show me|are there|is there|is my|is the|are my|are the|is it|do i have|does (?:the app|it|quado) have|can i (?:choose|pick|change|use|have|get|set|make)|how (?:do|can) i (?:change|choose|pick|set)|what are|what is)\b""")
    private val ABOUT_MINE = r("""\b(?:my|mine|current|currently|am i|i'?m using|i have|set to|right now|is the app|using now|chosen|picked)\b""")

    fun answer(text: String, settings: Settings?, desktop: Boolean, tasks: List<Task>, events: List<Event>, notes: List<Note>, habits: Int, templates: Int): String? {
        val t = text.trim().trimEnd('?', '.', '!', ' ')
        val l = t.lowercase()
        // "Where is Settings?" (7.7.0): it isn't a tab on the phone, so say where it is.
        if (r("""\bwhere(?:'s| is| are| do i find| can i find)?\s+(?:the\s+|my\s+)?settings?\b|\bhow (?:do|can) i (?:get|go|get back) (?:in)?to (?:the\s+)?settings\b|\b(?:can't|cannot|can not) find (?:the\s+)?settings\b|\bwhere did (?:the\s+)?settings go\b""").containsMatchIn(l)) {
            return if (desktop) "Settings is a section of its own in the sidebar, beside Matrix, Calendar, Notes and Quado. You can also say “open settings”." else AppControl.NAV_SETTINGS
        }
        // "What's in Settings?" (7.7.0): its pages, rather than the first guide entry that says "settings".
        if (r("""\bwhat(?:'s| is| are| can i (?:change|do|set))? (?:in|inside|on) (?:the\s+)?settings\b|\bsettings (?:tab|page|pages)\b|\bwhat(?:'s| is) settings\b""").containsMatchIn(l)) {
            val pages = com.quadrant.core.data.SettingsCategories.all.map { it.title }
            return "Settings has ${pages.size} pages: ${pages.dropLast(1).joinToString(", ")} and ${pages.last()}. Its search box finds any setting by name, and you can say “open Sync” to go straight to one." +
                if (desktop) "" else " " + AppControl.NAV_SETTINGS.substringBefore(",") + "."
        }
        if (!ASKING.containsMatchIn(t) && !text.trim().endsWith("?")) return null
        if (r("""^(?:(?:can|could|would|will) you)\b""").containsMatchIn(t)) return null
        val mine = ABOUT_MINE.containsMatchIn(l)
        val s = settings

        // ---- what changed (7.5.7) ----
        if (r("""\bwhat'?s new\b|\bwhat is new\b|\bwhat (?:has )?changed\b|\b(?:latest|last|new|recent) (?:update|version|release)\b|\bchange ?log\b|\bwhat version\b|\bwhich version\b""").containsMatchIn(l) &&
            // "What's new on my calendar today?" is about their day.
            !r("""\b(?:calendar|schedule|today|tonight|tomorrow|week|tasks?|events?|notes?|matrix|boxe?s?|inbox|to ?do|folders?)\b""").containsMatchIn(l)) {
            val r0 = com.quadrant.core.data.WhatsNew.releases.first()
            return "You're on Quado ${r0.version}. What it brought (${r0.name}):\n" + r0.points.joinToString("\n") { "- $it" } +
                "\nEvery release is listed in Settings → Help & about → What's new."
        }

        // ---- the look ----
        if (r("""\b(?:fonts?|typefaces?|type ?faces?|lettering|letters style)\b""").containsMatchIn(l)) {
            val app = AppFont.fromKey(s?.font)
            val note = s?.noteFont?.takeIf { it.isNotBlank() }?.let(AppFont::fromKey)
            if (mine && s != null && !r("""\bhow many\b|\bwhich (?:fonts|ones)\b|\bwhat fonts\b|\boptions\b""").containsMatchIn(l)) {
                return "You're using ${app.label} (${family(app)})" + (if (note != null && note != app) ", and notes are in ${note.label}." else ".") +
                    " There are ${AppFont.entries.size} to choose from; say “use the Serif font” to switch."
            }
            return "There are ${AppFont.entries.size} fonts:\n" + AppFont.entries.joinToString("\n") { f ->
                "- ${f.label} (${family(f)})" + (if (s != null && f == app) ", the one you're using" else "") + (if (note == f && f != app) ", used for your notes" else "")
            } + "\nNotes can have a font of their own. Say “use the Rounded font” or “notes in Serif”, or pick one in Settings → Appearance."
        }
        if (r("""\b(?:accents?|accent colou?rs?|palettes?|app colou?rs?|colou?r schemes?|theme colou?rs?)\b""").containsMatchIn(l)) {
            val now = AppPalette.fromKey(s?.palette)
            if (mine && s != null && !r("""\bhow many\b|\bwhich\b|\bwhat (?:are|colou?rs)\b|\boptions\b""").containsMatchIn(l)) return "Your accent is ${now.label}. Say “use the Ocean accent” to change it."
            return "There are ${AppPalette.entries.size} accents: ${AppPalette.entries.joinToString(", ") { it.label }}." + (if (s != null) " Yours is ${now.label}." else "") + " Say “use the Sage accent” to switch."
        }
        if (r("""\b(?:themes?|dark mode|light mode|black mode|night mode|appearance)\b""").containsMatchIn(l)) {
            val now = ThemeMode.fromKey(s?.themeMode)
            if (r("""\bis (?:dark|light|black|night) mode on\b|\bam i (?:in|on|using) (?:dark|light|black)""").containsMatchIn(l) && s != null) {
                val asked = when { l.contains("dark") || l.contains("night") -> ThemeMode.DARK; l.contains("black") -> ThemeMode.BLACK; else -> ThemeMode.LIGHT }
                return if (now == asked) "Yes, the app is on the ${now.label} theme." else "No, it's on the ${now.label} theme${if (now == ThemeMode.SYSTEM) ", which follows your ${if (desktop) "computer" else "phone"}" else ""}. Say “${asked.label.lowercase()} mode” to switch."
            }
            if (mine && s != null && !r("""\bhow many\b|\bwhich\b|\boptions\b|\bwhat themes\b""").containsMatchIn(l)) return "You're on the ${now.label} theme. Say “dark mode” or “light mode” to change it."
            return "There are ${ThemeMode.entries.size} themes: System (follows your ${if (desktop) "computer" else "phone"}), Light, Dark, Black (true black for OLED screens), Black and white (true black with white) and Black and silver (true black with silver)." +
                (if (s != null) " You're on ${now.label}." else "") + " The first four wear one of ${AppPalette.entries.size} accents; the last two draw in their own ink."
        }
        if (r("""\bcolou?rs?\b""").containsMatchIn(l) && r("""\b(?:notes?|tasks?|events?|items?|things?|how many|which|what colou?rs)\b""").containsMatchIn(l)) {
            val picks = TaskColor.entries.filter { it != TaskColor.NONE }
            return "Tasks, events and notes can wear any of ${picks.size} colours: ${picks.joinToString(", ") { it.label }}, or none. Ask me “make it blue” about any of them."
        }
        if (r("""\b(?:text|font|ui|app) size\b|\bhow (?:big|large|small) can\b|\btext (?:bigger|smaller)\b|\bzoom\b|\bscale\b""").containsMatchIn(l)) {
            val max = if (desktop) 200 else 150
            return "Text and everything with it can go from 100% to $max%" + (s?.let { ", and it's at ${(it.uiScale * 100).roundToInt()}% now" } ?: "") + ". Say “make the text bigger” or “text size 120%”."
        }
        if (r("""\banimations?\b|\bmotion\b""").containsMatchIn(l)) {
            val now = AnimationLevel.fromKey(s?.animations)
            return "Animation has three levels:\n" + AnimationLevel.entries.joinToString("\n") { "- ${it.label}: ${it.blurb}" + if (s != null && it == now) " (yours)" else "" }
        }

        // ---- how things are shown ----
        if (r("""\bcalendar\b""").containsMatchIn(l) && r("""\b(?:views?|layouts?|ways|modes?|looks?|styles?)\b""").containsMatchIn(l)) {
            val now = CalendarView.fromKey(s?.calendarView)
            return "The calendar has ${CalendarView.entries.size} views:\n- Agenda: a scrolling list of days\n- Stacked: a month with event bars in each day\n- Compact: a month of dots with the chosen day underneath\n- Detailed: a week on a time grid" +
                (if (s != null) "\nYou're using ${now.label}." else "") + " Say “calendar as a week” to switch."
        }
        if (r("""\bnotes?\b""").containsMatchIn(l) && r("""\b(?:views?|layouts?|ways to see|modes?|looks?|styles?)\b""").containsMatchIn(l)) {
            val now = NotesView.fromKey(s?.notesView)
            return "Notes can be shown ${NotesView.entries.size} ways: ${NotesView.entries.joinToString(", ") { it.label }}." + (if (s != null) " Yours is ${now.label}." else "") + " Say “show notes as boxes” to switch."
        }
        if (r("""\b(?:purposes?|set ?ups?|purpose themes?|modes? for)\b""").containsMatchIn(l)) {
            return "Quado no longer has themes for study, work or home. Tell it about you in Settings, Quado, and it fits its answers to that."
        }
        if (!desktop && r("""\b(?:bottom bar|nav(?:igation)? bar|tab bar|tabs)\b""").containsMatchIn(l)) {
            return AppControl.NAV_SETTINGS + " Which tabs the bar holds, and their order, is up to you in Settings → Appearance."
        }
        if (desktop && r("""\b(?:sidebar|side bar|sections)\b""").containsMatchIn(l)) {
            return "The sidebar sits on the left. The button at its top folds it away when you want the room."
        }

        // ---- what the app is made of ----
        if (r("""\b(?:boxes|quadrants|four boxes)\b""").containsMatchIn(l) && r("""\b(?:how many|what|which|name|list|explain)\b""").containsMatchIn(l) && !r("""\bin (?:do first|schedule|delegate|eliminate)\b""").containsMatchIn(l)) {
            return "The matrix has four boxes:\n" + Quadrant.entries.joinToString("\n") { "- ${it.title}: ${it.sub.lowercase()}" } + "\nThe to do list sits beside them for anything not placed in a box yet."
        }
        if (r("""\brepeat\b|\brepeating\b|\brecurr""").containsMatchIn(l) && r("""\b(?:options|ways|how often|can|what|which)\b""").containsMatchIn(l)) {
            return "An event can repeat ${Repeat.entries.filter { it != Repeat.NONE }.joinToString(", ") { it.label.lowercase() }}, every few weeks, on chosen days, until a date, or a set number of times. Say “gym every other Monday at 7”."
        }
        if (r("""\breminders?\b""").containsMatchIn(l) && r("""\b(?:options|choices|when can|how early|which|what)\b""").containsMatchIn(l) && !r("""\bdefault\b""").containsMatchIn(l)) {
            return "Reminders can be ${Reminder.options.filter { it.first != Reminder.NONE }.joinToString(", ") { it.second.lowercase() }}, or any time you choose. Say “remind me 2 hours before”."
        }
        if (r("""\bwidgets?\b|\bquick settings\b|\btiles?\b""").containsMatchIn(l)) {
            if (desktop) return "A computer has no home screen, so there are no widgets here. Quick add stands in for them: Ctrl+Shift+A from anywhere."
            return "There are eight widgets: Quado, the matrix, your to do list, the calendar, notes, Today, Capture and Scan. Each shows the last thing you did from it, in the app's font. Widgets are on every plan. There are ten Quick Settings tiles too (Ask Quado, Quado listens, Matrix, Calendar, Notes, Add a task, Add an event, New note, Quick capture, Quick scan): edit the tiles in your pull down shade to add them."
        }
        if (r("""\bpdf tools?\b|\bwhat can (?:i|you) do with (?:a )?pdfs?\b""").containsMatchIn(l)) {
            return "There are ${PdfTool.entries.size} PDF tools in ${PdfGroup.entries.size} groups:\n" + PdfGroup.entries.joinToString("\n") { g -> "- ${g.title}: ${PdfTool.entries.filter { it.group == g }.joinToString(", ") { it.title.lowercase() }}" }
        }
        if (r("""\bholiday calendars?\b""").containsMatchIn(l) && r("""\bhow many|which|what\b""").containsMatchIn(l)) {
            return "About 35 holiday calendars, grouped by faith and by country. Turn them on in Settings → Content → Holiday calendars."
        }

        // ---- this person's own app ----
        if (s != null) {
            if (r("""\b(?:what|which) plan\b|\bmy plan\b|\bplan am i\b|\bam i on (?:plus|ultra|free)\b""").containsMatchIn(l)) {
                val p = com.quadrant.core.licence.Keys.planOf(s.licenceKey)
                return "You're on ${p.label}. ${p.blurb}"
            }
            if (r("""\bwhat(?:'s| is) my name\b|\bwhat do you call me\b|\bwho am i\b""").containsMatchIn(l))
                return if (s.userName.isBlank()) "You haven't told me your name yet. Say “call me Sam”." else "You're ${s.userName}. Say “call me …” if you'd like another name."
            if (r("""\bare (?:the )?sounds? on\b|\bis (?:the )?sound on\b""").containsMatchIn(l)) return if (s.soundEnabled) "Yes, sounds are on. Say “sounds off” to quiet them." else "No, sounds are off. Say “sounds on”."
            if (r("""\bare (?:the )?notifications? on\b""").containsMatchIn(l)) return if (s.notificationsEnabled) "Yes, notifications are on." else "No, notifications are off. Say “notifications on”."
            if (r("""\bdefault reminder\b""").containsMatchIn(l)) return if (s.defaultReminderMin == Reminder.NONE) "New things have no reminder by default. Say “default reminder 30 minutes” to set one." else "New things remind you ${Reminder.label(s.defaultReminderMin).lowercase()} by default."
            if (r("""\bfocus (?:sessions?|length|timer)\b|\bhow long (?:is|are) (?:my )?(?:focus|breaks?)\b|\bbreak length\b""").containsMatchIn(l)) return "Focus sessions are ${s.focusLengthMin} minutes with ${s.breakLengthMin} minute breaks. Say “focus for 45 minutes” to change it."
            if (r("""\btrash\b|\bbin\b""").containsMatchIn(l) && r("""\bhow long\b|\bkeep\b""").containsMatchIn(l)) return "The trash keeps things for ${s.trashKeepDays} days, then lets them go for good."
            if (r("""\b(?:morning summary|auto ?brief)\b""").containsMatchIn(l) && r("""\bis\b|\bwhen\b|\bwhat time\b|\bwhich days\b""").containsMatchIn(l)) return if (s.morningSummary) "Your Auto Brief comes ${com.quadrant.core.data.AutoBrief.whenLine(s).replaceFirstChar { it.lowercase() }}." else "Auto Brief is off. Say “Auto Brief at 7am” or “Auto Brief on weekdays”."
            if (r("""\b(?:is the )?app lock(?:ed)? on\b|\bis (?:the )?app locked\b""").containsMatchIn(l)) return if (s.appLock) "Yes, the app is locked behind ${if (desktop) "your password" else "your fingerprint or screen lock"}." else "No, the app lock is off."
        }
        if (r("""\bhow many\b""").containsMatchIn(l) || r("""\bwhat folders\b|\bwhich folders\b|\bmy folders\b""").containsMatchIn(l)) {
            val live = notes.filter { !it.inTrash }
            when {
                r("""\bfolders?\b""").containsMatchIn(l) -> {
                    val fs = (live.map { it.folder } + (s?.folders ?: emptyList())).filter { it.isNotBlank() }.distinct().sorted()
                    return if (fs.isEmpty()) "You have no folders yet. Say “move it to Work” about a note, or make one in Notes." else "${fs.size} folder${if (fs.size == 1) "" else "s"}: ${fs.joinToString(", ")}."
                }
                r("""\bpinned\b""").containsMatchIn(l) -> return live.count { it.pinned }.let { "$it pinned note${if (it == 1) "" else "s"}." }
                r("""\barchived\b""").containsMatchIn(l) -> return live.count { it.archived }.let { "$it archived note${if (it == 1) "" else "s"}." }
                r("""\blocked\b""").containsMatchIn(l) -> return live.count { it.isLocked }.let { "$it locked note${if (it == 1) "" else "s"}." }
                r("""\bhabits?\b""").containsMatchIn(l) -> return "$habits habit${if (habits == 1) "" else "s"}."
                r("""\btemplates?\b""").containsMatchIn(l) -> return "$templates template${if (templates == 1) "" else "s"}."
                r("""\bnotes?\b""").containsMatchIn(l) && !r("""\b(?:today|tomorrow|this week)\b""").containsMatchIn(l) ->
                    return "You have ${live.count { !it.archived }} note${if (live.count { !it.archived } == 1) "" else "s"}" + (live.count { it.archived }.let { if (it > 0) ", and $it archived" else "" }) + "."
                r("""\b(?:tasks?|to ?dos?)\b""").containsMatchIn(l) && !r("""\b(?:today|tomorrow|this week|overdue|due|in (?:do first|schedule|delegate|eliminate))\b""").containsMatchIn(l) -> {
                    val open = tasks.filter { !it.done && !it.inTrash }
                    return "${open.size} open task${if (open.size == 1) "" else "s"}:\n" + Quadrant.entries.joinToString("\n") { q -> "- ${q.title}: ${open.count { it.quadrant == q.id }}" } +
                        open.count { it.quadrant == com.quadrant.core.data.TODO_LIST }.let { if (it > 0) "\n- To do list: $it" else "" }
                }
                r("""\bevents?\b""").containsMatchIn(l) && !r("""\b(?:today|tomorrow|this week|next week|on)\b""").containsMatchIn(l) ->
                    return events.count { !it.inTrash && !it.isGenerated }.let { "$it event${if (it == 1) "" else "s"} on your calendar." }
            }
        }
        // ---- what Quado can do with things ----
        if (r("""\bwhat (?:can|else can) you do (?:with|to) (?:a |my )?(notes?|tasks?|events?)\b""").find(l) != null) {
            val kind = r("""\b(notes?|tasks?|events?)\b""").find(l)!!.groupValues[1].trimEnd('s')
            return abilities(kind)
        }
        return null
    }

    /** What Quado can do with one kind of thing, for "what can you do with a note?". */
    fun abilities(kind: String): String = when (kind) {
        "note" -> "With a note I can:\n- pin, rename, colour, file or archive it\n- add lines, take them out, tick items off, sort it\n- turn it into a checklist, tasks, or events on the calendar\n- sum it up, and answer questions about what it says\nHold a note and pick Ask Quado, or tap the Quado button inside it."
        "task" -> "With a task I can:\n- tick it off, or bring it back\n- move it to another box or day, or push it back\n- rename or colour it\n- set a reminder, a length or a place\n- add steps or a note, or put it on the calendar\nHold a task and pick Ask Quado."
        else -> "With an event I can:\n- move it or push it back\n- change its length or when it ends\n- rename or colour it\n- set a reminder, a place or a repeat\n- make it all day, add a note, or put it in the matrix\nHold an event and pick Ask Quado."
    }

    /** "Space Grotesk", "your phone's own sans": the face behind each choice. */
    private fun family(f: AppFont): String = if (f == AppFont.OG) "the device's own" else f.blurb.substringBefore('.')

    /** The app's options in a few lines, for the model to think over. */
    fun map(desktop: Boolean): String = buildString {
        appendLine("Fonts (${AppFont.entries.size}): ${AppFont.entries.joinToString(", ") { it.label }}")
        appendLine("Themes: ${ThemeMode.entries.joinToString(", ") { it.label }}; accents (${AppPalette.entries.size}): ${AppPalette.entries.joinToString(", ") { it.label }}")
        appendLine("Calendar views: ${CalendarView.entries.joinToString(", ") { it.label }}; notes views: ${NotesView.entries.joinToString(", ") { it.label }}")
        appendLine("Matrix boxes: ${Quadrant.entries.joinToString(", ") { it.title }}, plus a to do list")
        appendLine("Item colours: ${TaskColor.entries.size - 1}; repeats: ${Repeat.entries.joinToString(", ") { it.label }}")
        appendLine("Plans: Free, Plus, Ultra; PDF tools: ${PdfTool.entries.size}; ${if (desktop) "no widgets (quick add instead)" else "eight home screen widgets and ten Quick Settings tiles"}")
        append("Places: Matrix, Calendar, Notes, Quado, Settings, Completed, Performance, Habits, Templates, the vault, PDF tools, the focus timer, listening mode, the weekly review")
    }
}
