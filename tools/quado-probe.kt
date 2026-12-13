// Runs tools/quado-cases.txt through Quado's real pipeline with no model (the words alone).
// Copy to desktopApp/src/main/kotlin/com/quadrant/desktop/Probe.kt, then:
//   PROBE_FILE=tools/quado-cases.txt ./gradlew :desktopApp:probe -q
// and delete the copy afterwards. Results depend on today's date (relative days).
package com.quadrant.desktop

import com.quadrant.core.assist.Quado
import com.quadrant.core.assist.Suggestion
import com.quadrant.core.data.Event
import com.quadrant.core.data.Note
import com.quadrant.core.data.Task
import kotlinx.coroutines.runBlocking

fun main() { runBlocking { probe() } }

private fun show(p: Quado.Proposal): String = when (val s = p.suggestion) {
    is Suggestion.NewTask -> "TASK  '${s.task.text}' q=${s.task.quadrant} due=${s.task.dueDate} ${s.task.dueTime} rem=${s.task.reminderMin}"
    is Suggestion.NewEvent -> "EVENT '${s.event.title}' ${s.event.date} ${s.event.time} dur=${s.event.durationMin} rem=${s.event.reminderMin} rep=${s.event.repeat}"
    is Suggestion.NewNote -> "NOTE  '${s.note.title}' body='${s.note.body.take(60)}'"
    else -> "${s::class.simpleName} '${s.title}' ${p.details}"
}

private suspend fun probe() {
    val file = System.getenv("PROBE_FILE") ?: return
    java.io.File(file).readText().lines().filterNot { it.startsWith("#") }.joinToString("\n")
        .split("\n\n").map { it.trim() }.filter { it.isNotEmpty() }.forEach { block ->
            val tasks = mutableListOf<Task>(); val events = mutableListOf<Event>(); val notes = mutableListOf<Note>()
            val turns = mutableListOf<Quado.Turn>()
            println("════════")
            for (line in block.lines().filter { it.isNotBlank() }.map { it.replace("\\n", "\n") }) {
                val a = Quado.plan(null, line, emptyList(), 15, tasks, events, notes, Quado.Profile(name = "Test"), turns.takeLast(2))
                println("» $line")
                a.items.forEach { println("    ${show(it)}") }
                println("    ↳ ${a.reply}${if (a.options.isNotEmpty()) "  options=${a.options}" else ""}${if (a.failed) "  [FAILED]" else ""}")
                a.items.forEach { p -> when (val s = p.suggestion) {
                    is Suggestion.NewTask -> tasks += s.task; is Suggestion.NewEvent -> events += s.event; is Suggestion.NewNote -> notes += s.note; else -> {} } }
                turns += Quado.Turn(line, a.reply.orEmpty(), a.asks, a.items.mapNotNull { p -> when (val s = p.suggestion) {
                    is Suggestion.NewTask -> Quado.Made("task", s.task.id, s.task.text)
                    is Suggestion.NewEvent -> Quado.Made("event", s.event.id, s.event.title)
                    is Suggestion.NewNote -> Quado.Made("note", s.note.id, s.note.title); else -> null } })
            }
        }
    kotlin.system.exitProcess(0)
}
