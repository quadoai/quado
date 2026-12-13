package com.quadrant.core.data

/**
 * How Settings is sorted, on both apps: ten categories under four headings, each with the
 * words a person might search for to find something inside it. The phone draws these as a
 * list that opens into pages; the desktop as a column beside the page.
 */
object SettingsCategories {

    class Category(val key: String, val title: String, val group: String, val keywords: String)

    val all = listOf(
        Category("account", "Account", "You", "name profile plan key licence purpose study work home creative upgrade plus ultra pay subscription manage cancel google play"),
        Category("appearance", "Appearance", "Everyday", "theme dark light black accent colour color typeface font size scale bottom bar tabs order sidebar edge animation motion quick settings tiles tile look"),
        Category("notes", "Notes", "Everyday", "notes writing typeface font autosave pictures images quality trash checklist folders"),
        Category("calendar", "Calendar", "Everyday", "calendars holidays religious national colours events connected google outlook icloud ical link meetings up next"),
        Category("quado", "Quado", "Everyday", "assistant quado profile history memory cache helpers rhythm stuck week check full day plan out deadlines focus buddy body double check in pace goals easy day"),
        Category("alerts", "Notifications & sounds", "Everyday", "reminders notifications alerts sounds confirm delete auto brief briefing morning summary habits helpers rhythm stuck week check full day plan out deadlines"),
        Category("sync", "Sync", "Devices & data", "sync wifi WiFi computer desktop phone server webdav nextcloud devices delete account remove account user id passcode"),
        Category("performance", "Performance", "Devices & data", "performance stats statistics streak completed finished focus progress pace comebacks goals"),
        Category("privacy", "Privacy & data", "Devices & data", "lock password biometric fingerprint backup restore export import bring todoist keep evernote screenshot photo delete everything reset privacy"),
        Category("help", "Help & about", "Help", "help guide tour how to about version terms privacy licence licences open source notices"),
    )

    /** Only on the computer (7.7.7): the parts of the workspace that switch on and off, and Claude. */
    val desktop = listOf(
        Category("plugins", "Plugins & connections", "Desktop", "plugins core backlinks daily notes outline tags command palette quick switcher word count ink pen stylus canvas board properties link preview claude connection connections mcp layout touch screen"),
    )

    fun of(key: String?): Category? = (all + desktop).firstOrNull { it.key == key }

    /** Categories whose name or keywords answer [query]; all of them for a blank one. */
    fun search(query: String, onDesktop: Boolean = false): List<Category> {
        val q = query.trim().lowercase()
        val all = if (onDesktop) all + desktop else all
        if (q.isEmpty()) return all
        val words = q.split(' ').filter { it.isNotBlank() }
        return all.filter { c ->
            c.title.lowercase().contains(q) ||
                words.all { w -> c.title.lowercase().contains(w) || c.keywords.split(' ').any { it.startsWith(w) } }
        }
    }
}
