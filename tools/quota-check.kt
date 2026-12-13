// Checks Quota's rule: no plan caps how many tasks, events and notes people make (2026-12-05).
// Copy to desktopApp/src/main/kotlin/com/quadrant/desktop/Probe.kt, run ./gradlew :desktopApp:probe -q, delete it.
package com.quadrant.desktop

import com.quadrant.core.data.Plan
import com.quadrant.core.data.Quota

private var fails = 0
private fun check(name: String, got: Any?, want: Any?) {
    if (got != want) { fails++; println("FAIL $name: got $got, want $want") } else println("ok   $name")
}

fun main() {
    val day = 86_400_000L
    val t0 = 1_800_000_000_000L
    val w = Quota.WINDOW_MS
    // Since 2026-12-05 no plan caps people's own things (plans sell abilities, not room): every plan,
    // fresh or carrying counts from older versions, is unlimited and never refuses.
    for (p in Plan.entries) {
        val s = Quota.state(p, "free", t0, 150, 150, t0 + day)
        check("${p.label} unlimited", s.unlimited, true)
        check("${p.label} never full", s.full, false)
    }
    check("old free count no longer limits", Quota.state(Plan.FREE, "", t0, 30, 30, t0 + day).unlimited, true)
    check("plus to free keeps no limit", Quota.state(Plan.FREE, "student", t0, 500, 499, t0 + day).unlimited, true)
    println(if (fails == 0) "ALL PASS" else "$fails FAILED")
}
