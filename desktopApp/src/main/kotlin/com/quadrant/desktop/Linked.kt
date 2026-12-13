package com.quadrant.desktop

import com.quadrant.core.data.CalendarLinks
import com.quadrant.core.data.Event
import com.quadrant.core.data.LinkedCalendars
import com.quadrant.core.data.Note
import com.quadrant.core.time.nowMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Connected calendars on the computer (7.19.0): private calendar links, fetched every 30 minutes while Quado runs. */
object LinkedDesk {
    private val store by lazy { CalendarLinks(FileStore.defaultLocation().parentFile) }
    val events = MutableStateFlow(emptyList<Event>())
    val links = MutableStateFlow(emptyList<LinkedCalendars.Link>())
    private var running = false

    private fun reload() { links.value = store.load(); events.value = store.events() }

    fun watch(scope: CoroutineScope) {
        if (running) return
        running = true
        scope.launch(Dispatchers.IO) {
            runCatching { reload() }
            while (true) {
                runCatching { if (store.load().any { nowMillis() - it.fetched > 30 * 60_000L }) { store.refresh(); reload() } }
                delay(5 * 60_000L)
            }
        }
    }

    /** Null when it worked, or what went wrong. */
    suspend fun add(url: String): String? = withContext(Dispatchers.IO) {
        store.add(url).also { reload() }.exceptionOrNull()?.let { it.message ?: "Couldn't reach that calendar" }
    }

    suspend fun remove(url: String) = withContext(Dispatchers.IO) { store.remove(url); reload() }
}

/** Take notes for a linked event: a note named after it, opened at once. */
fun takeNotes(state: AppState, e: Event) {
    state.run {
        val notes = state.content.notesNow()
        // Clicking the same meeting again opens its note rather than making another.
        val old = LinkedCalendars.existingNote(notes, e)
        // Meeting memory (Plus): a new note starts with what was left open last time.
        val memory = com.quadrant.core.licence.Keys.planOf(state.content.settingsNow().licenceKey).has(com.quadrant.core.data.Feature.MEETING_MEMORY)
        val n = Note(title = LinkedCalendars.noteTitle(e), body = LinkedCalendars.noteBody(e, if (memory) LinkedCalendars.lastTime(notes, e) else null))
        when {
            old != null -> state.openNote(old)
            state.content.addNote(n) -> state.openNote(n)
            else -> state.roomSpent()
        }
    }
}
