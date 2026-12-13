// Offscreen render of the desktop app with sample data, one PNG per section (7.7.7).
// Copy to desktopApp/src/main/kotlin/com/quadrant/desktop/Probe.kt, then:
//   OUT=/some/dir PANES=MATRIX,NOTES THEME=light W=1440 H=900 ./gradlew :desktopApp:probe -q
// STYLE=workspace|windows|classic picks the layout; PAGES=HOME,BOARD,NOTE,GRAPH,CARDS,INK,CONNECT
// renders workspace pages instead of PANES (NOTE opens the first sample note).
// and delete the copy afterwards. Nothing touches the real data: the store is a temp file.
package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.quadrant.core.data.*
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlinx.datetime.LocalDate
import com.quadrant.core.time.*

fun main() {
    val out = File(System.getenv("OUT") ?: "/tmp/quado-render").apply { mkdirs() }
    val w = System.getenv("W")?.toInt() ?: 1440
    val h = System.getenv("H")?.toInt() ?: 900
    val theme = System.getenv("THEME") ?: "light"
    val panes = (System.getenv("PANES") ?: Pane.entries.joinToString(",") { it.name }).split(",").map { Pane.valueOf(it.trim()) }
    val dir = kotlin.io.path.createTempDirectory("quado-render").toFile()
    val store = FileStore(File(dir, "quado.json"))
    val content = Content(store)
    val today = LocalDate.now()
    runBlocking {
        content.editSettings { it.copy(onboarded = true, seenTutorial = true, seenVersion = WhatsNew.current, themeMode = theme, userName = "Nova", uiScale = 1f, desktopStyle = System.getenv("STYLE") ?: "classic", touchMode = System.getenv("TOUCH") == "1") }
        listOf(
            Task(text = "Finish the history essay", quadrant = "do", dueDate = today.toString()),
            Task(text = "Email Professor Kim about the lab", quadrant = "do"),
            Task(text = "Plan the product launch", quadrant = "schedule", dueDate = today.plusDays(3).toString()),
            Task(text = "Read chapter 4", quadrant = "schedule"),
            Task(text = "Book the dentist", quadrant = "delegate"),
            Task(text = "Sort old photos", quadrant = "eliminate"),
        ).forEach { content.addTask(it) }
        listOf(
            Event(title = "Design weekly", date = today.toString(), time = "10:00", durationMin = 60),
            Event(title = "Biology lecture", date = today.toString(), time = "12:00", durationMin = 90),
            Event(title = "Gym", date = today.plusDays(1).toString(), time = "18:00", durationMin = 60),
        ).forEach { content.addEvent(it) }
        listOf(
            Note(title = "Interview with the mayor", body = "Met at city hall. Key quotes below.\n\n- Budget is up 4%\n- [[Housing plan]] is the priority\n\n#journalism #sources", folder = "Work"),
            Note(title = "Housing plan", body = "Notes on the council's housing plan. See [[Interview with the mayor]].\n\n#policy", folder = "Work"),
            Note(title = "Biology: cell division", body = "Mitosis has four stages: prophase, metaphase, anaphase, telophase.\n\n#biology #exam", folder = "School"),
            Note(title = "Daily note", body = "[ ] Call mom\n[x] Gym\n[ ] Read chapter 4"),
            Note(title = "Budget office", body = "Ask about the [[Housing plan]] numbers. What is the city budget :: 1.2 billion", folder = "Work", pinned = true),
        ).forEach { content.addNote(it) }
    }
    val state = AppState(content, LocalServerBrain(), kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default))
    // SPLIT=SIDE|STACK|THREE|QUAD: four tabs (Home, the board, a note, the graph) laid out that way.
    System.getenv("SPLIT")?.let { sp ->
        val notes = runBlocking { content.notesNow() }
        state.ws.open(Page(PageKind.HOME))
        state.ws.open(Page(PageKind.BOARD), newTab = true)
        state.ws.open(Page(PageKind.NOTE, notes.first { it.title.startsWith("Interview") }.id), newTab = true)
        state.ws.open(Page(PageKind.CALENDAR), newTab = true)
        state.ws.active = 0
        state.ws.useSplit(Split.valueOf(sp))
        shoot(state, content, w, h, File(out, "split-${sp.lowercase()}-$theme.png"))
        dir.deleteRecursively(); kotlin.system.exitProcess(0)
    }
    // INKNOTE: the sample interview note with handwriting under its words.
    if (System.getenv("INKNOTE") == "1") {
        val n = runBlocking { content.notesNow() }.first { it.title.startsWith("Interview") }
        Attachments.root = dir
        val lines = (0 until 3).map { row -> InkStore.Line(false, 0xFF2F6FAE, 3f, (0..90).map { i -> InkStore.Pt(80f + i * 10f, 90f + row * 70f + kotlin.math.sin(i / 3.5).toFloat() * 12f, 2.6f) }) }
        InkStore.save(n.id, InkStore.Doc(lines))
        runBlocking { content.updateNote(n.copy(attachments = listOfNotNull(InkStore.picture(n.id, InkStore.Doc(lines))))) }
        state.ws.open(Page(PageKind.NOTE, n.id))
        shoot(state, content, w, h, File(out, "inknote-$theme.png"))
        dir.deleteRecursively(); kotlin.system.exitProcess(0)
    }
    val pages = System.getenv("PAGES")?.split(",")?.map { PageKind.valueOf(it.trim()) }
    if (pages != null) {
        val notes = runBlocking { content.notesNow() }
        for (kind in pages) {
            val id = when (kind) {
                PageKind.NOTE -> notes.first { it.title.startsWith("Interview") }.id
                PageKind.INK -> {
                    // A page of sample handwriting: a few wavy lines and a highlight.
                    val n = Note(title = "Lecture sketch", body = "")
                    Attachments.root = dir
                    val lines = (0 until 5).map { row -> InkStore.Line(false, 0xFF1B1D22, 3f, (0..120).map { i -> InkStore.Pt(80f + i * 9f, 120f + row * 80f + kotlin.math.sin(i / 4.0).toFloat() * 14f, 2.4f + (i % 9) / 6f) }) } +
                        InkStore.Line(true, 0xFFF5D547, 12f, (0..60).map { i -> InkStore.Pt(80f + i * 10f, 200f, 12f) })
                    InkStore.save(n.id, InkStore.Doc(lines))
                    runBlocking { content.addNote(n.copy(attachments = listOfNotNull(InkStore.picture(n.id, InkStore.Doc(lines))))) }
                    n.id
                }
                else -> ""
            }
            // SPAGE=sync opens that Settings page. One page per run: changing it between shots deadlocks the scene.
            if (kind == PageKind.SETTINGS) System.getenv("SPAGE")?.let { state.settingsPage = it }
            state.ws.open(Page(kind, id))
            if (kind == PageKind.NOTE) state.ws.sidePanel = true
            shoot(state, content, w, h, File(out, "${kind.name.lowercase()}${System.getenv("SPAGE")?.let { "-$it" } ?: ""}-${System.getenv("STYLE") ?: "classic"}-$theme.png"))
        }
        dir.deleteRecursively()
        kotlin.system.exitProcess(0)
    }
    for (pane in panes) {
        state.pane = pane
        val scene = ImageComposeScene(w, h, Density(1f), content = { RenderRoot(content, state) })
        var t = 0L
        repeat(30) { Snapshot.sendApplyNotifications(); scene.render(t); t += 50_000_000L; Thread.sleep(20) }
        val img = scene.render(t)
        File(out, "${pane.name.lowercase()}-$theme.png").writeBytes(img.encodeToData()!!.bytes)
        scene.close()
        println("rendered ${pane.name}")
    }
    dir.deleteRecursively()
    kotlin.system.exitProcess(0)
}

@androidx.compose.runtime.Composable
private fun RenderRoot(content: Content, state: AppState) {
    val first = androidx.compose.runtime.remember { runBlocking { content.settingsNow() } }
    val settings by content.settings.collectAsState(first)
    com.quadrant.ui.QuadrantTheme(
        mode = ThemeMode.fromKey(settings.themeMode), palette = AppPalette.fromKey(settings.palette),
        font = AppFont.fromKey(settings.font), noteFont = null, uiScale = settings.uiScale,
        animations = AnimationLevel.fromKey("off"),
    ) { com.quadrant.desktop.QuadrantApp(state, settings, null) {} }
}

private fun shoot(state: AppState, content: Content, w: Int, h: Int, file: File) {
    val scene = ImageComposeScene(w, h, Density(1f), content = { RenderRoot(content, state) })
    var t = 0L
    repeat(40) { Snapshot.sendApplyNotifications(); scene.render(t); t += 50_000_000L; Thread.sleep(25) }
    file.writeBytes(scene.render(t).encodeToData()!!.bytes)
    scene.close()
    println("rendered ${file.name}")
}
