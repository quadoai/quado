// Checks how chips are read in Quado's box (7.5.3: a pick keeps its length, so a word typed after
// "@Call" never joins it as "@Call mum"). Copy to desktopApp/src/main/kotlin/com/quadrant/desktop/Probe.kt,
// run ./gradlew :desktopApp:probe -q, delete it.
package com.quadrant.desktop

import com.quadrant.core.assist.Mentions
import com.quadrant.core.assist.Quado

private var fails = 0
private fun check(name: String, got: Any?, want: Any?) {
    if (got != want) { fails++; println("FAIL $name: got $got, want $want") } else println("ok   $name")
}

fun main() {
    val call = Mentions.Candidate("task", "t1", "Call", "", 3)
    val callMum = Mentions.Candidate("event", "e1", "Call mum", "", 2)
    val dentistTask = Mentions.Candidate("task", "t2", "Dentist", "", 1)
    val dentistEvent = Mentions.Candidate("event", "e2", "Dentist", "", 1)
    val all = listOf(call, callMum, dentistTask, dentistEvent)
    fun chips(t: String, picked: List<Mentions.Candidate>) = Mentions.chips(t, picked, all).map { Triple(it.start, it.end, it.candidate.id) }

    // The user's bug: a word typed after a pick joined it.
    check("pick keeps its length", chips("@Call mum", listOf(call)), listOf(Triple(0, 5, "t1")))
    check("pick then more words", chips("@Call mum tomorrow", listOf(call)), listOf(Triple(0, 5, "t1")))
    // Typed by hand, the whole title still makes a chip.
    check("whole title typed", chips("@Call mum", emptyList()), listOf(Triple(0, 9, "e1")))
    check("picked longer title", chips("@Call mum", listOf(callMum)), listOf(Triple(0, 9, "e1")))
    // Namesakes: the latest pick is meant.
    check("namesake: event picked", chips("move @Dentist", listOf(dentistEvent)), listOf(Triple(5, 13, "e2")))
    check("namesake: both, latest wins", chips("move @Dentist", listOf(dentistEvent, dentistTask)), listOf(Triple(5, 13, "t2")))
    check("two chips", chips("@Call and @Dentist", listOf(call, dentistTask)), listOf(Triple(0, 5, "t1"), Triple(10, 18, "t2")))
    check("not a whole word", chips("@Callum", listOf(call)), emptyList<Any>())

    // What Quado is handed when sending.
    val found = Mentions.found("@Call mum tomorrow", listOf(Quado.Made("task", "t1", "Call")), emptyList(), emptyList(), emptyList())
    check("sent pick keeps its length", found.map { it.first to it.second.id }, listOf((0..4) to "t1"))

    // The @ list stays shut while words follow a chip, and opens for a new "@".
    val c = Mentions.chips("@Call mum", listOf(call), all)
    check("no list after a chip", Mentions.typing("@Call mum", 9, all, c), null)
    check("list for a new @", Mentions.typing("@Cal", 4, all, emptyList()), 0 to "Cal")
    val c2 = Mentions.chips("@Call and @De", listOf(call), all)
    check("list for a second @", Mentions.typing("@Call and @De", 13, all, c2), 10 to "De")

    // Deleting: letters after a chip go one by one; touching the chip takes it whole.
    check("delete a typed letter", Mentions.edit("@Call mu", "@Call m", 7, 7, Mentions.chips("@Call mu", listOf(call), all)), null)
    check("delete the space", Mentions.edit("@Call ", "@Call", 5, 5, Mentions.chips("@Call ", listOf(call), all)), null)
    check("delete into the chip", Mentions.edit("@Call", "@Cal", 4, 4, Mentions.chips("@Call", listOf(call), all))?.text, "")
    check("delete into the chip, words kept", Mentions.edit("@Call mum", "@Cal mum", 4, 4, Mentions.chips("@Call mum", listOf(call), all))?.text, " mum")

    println(if (fails == 0) "all passed" else "$fails failed")
}
