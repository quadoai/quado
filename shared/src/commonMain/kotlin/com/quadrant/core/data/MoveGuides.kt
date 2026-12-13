package com.quadrant.core.data

/**
 * How to move in from the big apps (7.21.2, the user: make moving over as seamless as possible). Each guide is the
 * other app's own export, in its own words, then the Quado door that reads the file. [source] is the import it opens:
 * "task-file", "task-picture", "note-file", "calendar", "schedule" or "linked" (Settings, Calendar, Connected calendars).
 * Menu names in other apps change now and then; the steps say where to look rather than promise exact labels.
 */
object MoveGuides {
    data class Guide(val app: String, val what: String, val steps: List<String>, val source: String, val button: String)

    val all: List<Guide> = listOf(
        Guide("Todoist", "Tasks", listOf(
            "On todoist.com, open a project, then its three dot menu, then Export as CSV. Do this for each project you want.",
            "Or, for everything at once: Settings, Backups, download the latest backup, then unzip it.",
            "Here: Tasks, From an app, and pick the .csv files. Priorities become boxes.",
        ), "task-file", "Pick the Todoist files"),
        Guide("TickTick", "Tasks", listOf(
            "On ticktick.com: Settings, Account, Backup and Restore, Generate backup. You get one .csv file.",
            "Here: Tasks, From an app, and pick it.",
        ), "task-file", "Pick the TickTick file"),
        Guide("Google Tasks", "Tasks", listOf(
            "Go to takeout.google.com, choose Deselect all, then tick only Tasks, and export.",
            "Download the zip Google emails you and unzip it.",
            "Here: Tasks, From an app, and pick Tasks.json.",
        ), "task-file", "Pick Tasks.json"),
        Guide("Microsoft To Do", "Tasks", listOf(
            "To Do has no export file. Open each list and take a screenshot (scroll for long lists).",
            "Here: Tasks, Picture, and pick the screenshots. Quado reads the words on this device and shows them before adding.",
        ), "task-picture", "Pick screenshots"),
        Guide("Apple Reminders", "Tasks", listOf(
            "Open a list and take a screenshot, or select the reminders, copy them and paste them into Explain your schedule.",
            "Here: Tasks, Picture for screenshots, or Explain your schedule for pasted text.",
        ), "task-picture", "Pick screenshots"),
        Guide("Notion", "Notes and tasks", listOf(
            "Open the page or database, then its three dot menu, Export, Markdown and CSV, and include subpages. Unzip the download.",
            "Pages are .md files: here, Notes, Files, and pick them.",
            "A task database is a .csv file: Tasks, From an app.",
        ), "note-file", "Pick the Notion files"),
        Guide("Evernote", "Notes", listOf(
            "In the Evernote desktop app, select the notes (or a notebook), open the three dot menu, Export, and choose ENEX.",
            "Here: Notes, Files, and pick the .enex file. Checklists stay checklists.",
        ), "note-file", "Pick the .enex file"),
        Guide("Google Keep", "Notes", listOf(
            "Go to takeout.google.com, choose Deselect all, tick only Keep, and export. Unzip the download.",
            "Here: Notes, Files, and pick the .json files inside the Keep folder.",
        ), "note-file", "Pick the Keep files"),
        Guide("Obsidian or Markdown", "Notes", listOf(
            "Your notes are already .md files in your vault folder.",
            "Here: Notes, Files, and pick them.",
        ), "note-file", "Pick .md files"),
        Guide("Google Calendar", "Calendar", listOf(
            "To keep it in step: on calendar.google.com, open Settings, pick the calendar, and copy Secret address in iCal format. Paste it in Settings, Calendar, Connected calendars.",
            "To copy it in once instead: Settings, Import and export, Export. Unzip it and pick the .ics files here.",
        ), "calendar", "Pick the .ics files"),
        Guide("Outlook", "Calendar", listOf(
            "To keep it in step: on outlook.com, Settings, Calendar, Shared calendars, Publish a calendar, and copy the ICS link. Paste it in Settings, Calendar, Connected calendars.",
            "In the Outlook desktop app you can also save a calendar as an .ics file and pick it here.",
        ), "calendar", "Pick the .ics file"),
        Guide("Apple Calendar", "Calendar", listOf(
            "On a Mac: Calendar, select a calendar, File, Export, Export. Pick the .ics file here.",
            "To keep an iCloud calendar in step, share it as a public calendar and paste the link in Settings, Calendar, Connected calendars.",
        ), "calendar", "Pick the .ics file"),
        Guide("A paper planner, or anything else", "Anything", listOf(
            "Take a photo of the page, or just type how your week goes.",
            "Here: Picture or Camera for photos, or Explain your schedule for typing. Nothing is added until you say yes.",
        ), "schedule", "Explain my schedule"),
    )
}
