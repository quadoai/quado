package com.quadrant.core.sync

/**
 * What a newly linked device brings in (2026-11-28, the user: like Signal, "transfer everything,
 * select things or nothing"). The shared file always keeps everything; this only decides what lands
 * on this device (Settings.syncKinds, Settings.syncSince) and whether what it already held joins the
 * account or stays here (Content.keepLocal).
 */
object Transfer {
    /** The kinds a device can choose, as Settings.syncKinds stores them, with the words people see. */
    val KINDS: List<Pair<String, String>> = listOf(
        "tasks" to "Tasks", "events" to "Events", "notes" to "Notes", "calendars" to "Calendars", "habits" to "Habits and templates",
    )

    const val TITLE = "What should this device bring in?"
    const val EVERYTHING = "Bring everything"
    const val EVERYTHING_LINE = "Every task, event, note and habit on your account."
    const val CHOOSE = "Choose what"
    const val CHOOSE_LINE = "Only the kinds you pick. You can change it later in Settings, Sync."
    const val FRESH = "Start fresh"
    const val FRESH_LINE = "Nothing from before. Only what you make from now on, on any device."
    const val HERE_TITLE = "What's already on this device"
    const val HERE_JOIN = "Add it to the account"
    const val HERE_KEEP = "Keep it on this device only"

    /** Settings.syncKinds for a choice: blank means everything. */
    fun kinds(picked: Set<String>): String = if (picked.isEmpty() || picked.size == KINDS.size) "" else KINDS.map { it.first }.filter { it in picked }.joinToString(",")
}
