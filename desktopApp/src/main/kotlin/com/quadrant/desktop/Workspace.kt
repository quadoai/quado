package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.quadrant.core.data.Note

/**
 * The desktop as a workspace (7.7.7, the user: "the desktop version looks basically like the
 * mobile version but on a desktop which is not what I am going for"). Everything is a page: the
 * home page, the task board, the matrix, the calendar, the notes library, one note, Quado, the
 * graph. Pages open in tabs, each tab keeps its own back and forward, and the sections of the
 * Classic layout ([Pane]) are pages too, so everything that sets `state.pane` still lands.
 */
enum class PageKind(val title: String, val pane: Pane? = null) {
    HOME("Home"),
    BOARD("Task board"),
    MATRIX("Matrix", Pane.MATRIX),
    CALENDAR("Calendar", Pane.CALENDAR),
    NOTES("Notes", Pane.NOTES),
    NOTE("Note"),
    INK("Ink page"),
    QUADO("Quado", Pane.QUADO),
    SEARCH("Search", Pane.SEARCH),
    SETTINGS("Settings", Pane.SETTINGS),
    CONNECT("Connections"),
    FOUND("Found for you");

    companion object {
        fun of(pane: Pane): PageKind = entries.first { it.pane == pane }
    }
}

data class Page(val kind: PageKind, val id: String = "")

class WsTab(first: Page) {
    val key: String = java.util.UUID.randomUUID().toString()
    var history by mutableStateOf(listOf(first))
    var at by mutableStateOf(0)
    val page: Page get() = history[at]
    val canBack: Boolean get() = at > 0
    val canForward: Boolean get() = at < history.lastIndex

    fun go(p: Page) {
        if (p == page) return
        history = history.take(at + 1) + p
        at = history.lastIndex
    }
}

/**
 * How the page area is split, the way a desktop snaps windows (7.7.8, the user: "put tabs side by
 * side and in quarters of a screen"): one page, two side by side or one above the other, one and two,
 * or four quarters. Each pane shows one tab; the pane picked last is the one the tab bar and the
 * sidebar act on.
 */
enum class Split(val label: String, val panes: Int, val keys: String) {
    ONE("One page", 1, "Ctrl Alt 1"), SIDE("Side by side", 2, "Ctrl Alt 2"), STACK("Top and bottom", 2, "Ctrl Alt Down"),
    THREE("One and two", 3, "Ctrl Alt 3"), QUAD("Quarters", 4, "Ctrl Alt 4");

    companion object {
        fun forCount(n: Int): Split = when (n) { 1 -> ONE; 2 -> SIDE; 3 -> THREE; else -> QUAD }
    }
}

class Workspace {
    val tabs = mutableStateListOf(WsTab(Page(PageKind.HOME)))
    private var activeIndex by mutableStateOf(0)
    /** The tab in front, in the pane picked last. Picking a tab shows it there (or goes to the pane already showing it). */
    var active: Int
        get() = activeIndex
        set(v) {
            activeIndex = v
            if (split == Split.ONE) return
            val k = tabs.getOrNull(v)?.key ?: return
            val shownAt = paneKeys.indexOf(k)
            if (shownAt >= 0) focusPane = shownAt else if (focusPane in paneKeys.indices) paneKeys[focusPane] = k
        }
    var split by mutableStateOf(Split.ONE)
        private set
    /** The tab each pane shows, by its key, in reading order (left to right, top to bottom). */
    val paneKeys = mutableStateListOf<String>()
    var focusPane by mutableStateOf(0)
    /** Where the panes divide, as a share of the width and the height. */
    var splitX by mutableStateOf(0.5f)
    var splitY by mutableStateOf(0.5f)

    fun tabOf(key: String?): WsTab? = tabs.firstOrNull { it.key == key }

    /**
     * The open tabs and the split, as a line of JSON (2026-11-29): Quado opens again the way it was
     * left, like a browser or a code editor. Only each tab's current page is kept, not its history.
     */
    fun snapshot(): String = org.json.JSONObject()
        .put("tabs", org.json.JSONArray().apply { tabs.forEach { put(org.json.JSONObject().put("kind", it.page.kind.name).put("id", it.page.id)) } })
        .put("active", activeIndex).put("split", split.name)
        .put("panes", org.json.JSONArray().apply { paneKeys.forEach { k -> put(tabs.indexOfFirst { it.key == k }) } })
        .put("x", splitX.toDouble()).put("y", splitY.toDouble()).toString()

    /** Puts back a [snapshot]; tabs whose page is gone (a deleted note) are left out. */
    fun restore(text: String, exists: (Page) -> Boolean) = runCatching {
        val o = org.json.JSONObject(text)
        val a = o.getJSONArray("tabs")
        val kept = mutableListOf<Int>()
        val restored = (0 until a.length()).mapNotNull { i ->
            val t = a.getJSONObject(i)
            val p = Page(runCatching { PageKind.valueOf(t.getString("kind")) }.getOrNull() ?: return@mapNotNull null, t.optString("id"))
            if (!exists(p)) null else { kept += i; WsTab(p) }
        }
        if (restored.isEmpty()) return@runCatching
        tabs.clear(); tabs.addAll(restored)
        activeIndex = kept.indexOf(o.optInt("active")).takeIf { it >= 0 } ?: 0
        val s = runCatching { Split.valueOf(o.optString("split")) }.getOrDefault(Split.ONE)
        val panes = o.optJSONArray("panes")?.let { p -> (0 until p.length()).mapNotNull { kept.indexOf(p.getInt(it)).takeIf { j -> j >= 0 }?.let { j -> tabs[j].key } } }.orEmpty()
        splitX = o.optDouble("x", 0.5).toFloat().coerceIn(0.2f, 0.8f); splitY = o.optDouble("y", 0.5).toFloat().coerceIn(0.2f, 0.8f)
        if (s != Split.ONE && panes.size == s.panes) { split = s; paneKeys.clear(); paneKeys.addAll(panes); focusPane = 0 }
    }

    /** Splits the page area; new panes take tabs that aren't showing, or a new Home tab. */
    fun useSplit(s: Split) {
        val keep = (if (split == Split.ONE) listOf(tab.key) else paneKeys.toList()).take(s.panes).toMutableList()
        while (keep.size < s.panes) {
            val spare = tabs.firstOrNull { it.key !in keep } ?: WsTab(Page(PageKind.HOME)).also { tabs.add(it) }
            keep += spare.key
        }
        split = s
        paneKeys.clear(); paneKeys.addAll(keep)
        focusPane = focusPane.coerceIn(0, s.panes - 1)
        tabs.indexOfFirst { it.key == paneKeys[focusPane] }.takeIf { it >= 0 }?.let { activeIndex = it }
    }

    fun focus(i: Int) {
        if (i !in paneKeys.indices) return
        focusPane = i
        tabs.indexOfFirst { it.key == paneKeys[i] }.takeIf { it >= 0 }?.let { activeIndex = it }
    }

    /** Opens [p] in a pane beside the one in front, splitting the page area if it is whole. */
    fun openBeside(p: Page) {
        val t = WsTab(p); tabs.add(t)
        if (split == Split.ONE) useSplit(Split.SIDE)
        val other = paneKeys.indices.firstOrNull { it != focusPane } ?: 0
        paneKeys[other] = t.key
        focus(other)
    }

    /** Shows tab [i] in a pane of its own beside (or below) the one in front. */
    fun showBeside(i: Int, below: Boolean = false) {
        val k = tabs.getOrNull(i)?.key ?: return
        if (k in paneKeys && split != Split.ONE) { focus(paneKeys.indexOf(k)); return }
        if (split == Split.ONE) useSplit(if (below) Split.STACK else Split.SIDE)
        else if (paneKeys.size < 4) useSplit(Split.forCount(paneKeys.size + 1))
        val other = paneKeys.indices.lastOrNull { it != focusPane } ?: 0
        paneKeys[other] = k
        focus(other)
    }

    /** One pane fewer: the pane goes, its tab stays open in the tab bar. */
    fun closePane(i: Int) {
        if (i !in paneKeys.indices) return
        paneKeys.removeAt(i)
        val n = paneKeys.size
        if (n <= 1) { val k = paneKeys.firstOrNull(); split = Split.ONE; paneKeys.clear(); tabs.indexOfFirst { it.key == k }.takeIf { it >= 0 }?.let { activeIndex = it }; return }
        split = Split.forCount(n)
        focus(focusPane.coerceIn(0, n - 1))
    }
    var sidebarOpen by mutableStateOf(true)
    /** The panel on the right of a note: backlinks, outline, tags. */
    var sidePanel by mutableStateOf(true)
    var palette by mutableStateOf(false)
    var switcher by mutableStateOf(false)
    /** Sidebar categories closed by the person. */
    val closedSections = mutableStateMapOf<String, Boolean>()
    /** Folders open in the sidebar's notes tree. */
    val openFolders = mutableStateMapOf<String, Boolean>()
    /** New notes not written yet: kept here until they have words, like the old editor did. */
    val drafts = mutableStateMapOf<String, Note>()

    val tab: WsTab get() = tabs[active.coerceIn(0, tabs.lastIndex)]
    val page: Page get() = tab.page

    /** Opens [p] here, or in a new tab (middle click, Ctrl click, or "Open in a new tab"). */
    fun open(p: Page, newTab: Boolean = false) {
        if (newTab) {
            tabs.add(active + 1, WsTab(p)); active += 1
        } else tab.go(p)
    }

    fun back() { if (tab.canBack) tab.at -= 1 }
    fun forward() { if (tab.canForward) tab.at += 1 }

    fun newTab() { tabs.add(WsTab(Page(PageKind.HOME))); active = tabs.lastIndex }

    fun close(i: Int) {
        if (tabs.size == 1) { tabs[0].go(Page(PageKind.HOME)); return }
        val gone = tabs[i].key
        tabs.removeAt(i)
        if (activeIndex >= tabs.size || activeIndex > i) activeIndex = (activeIndex - 1).coerceAtLeast(0)
        // A pane that showed it shows another tab, or goes when every tab is already showing.
        val at = paneKeys.indexOf(gone)
        if (at >= 0) {
            val spare = tabs.firstOrNull { it.key !in paneKeys }
            if (spare != null) paneKeys[at] = spare.key else closePane(at)
            if (split != Split.ONE) focus(focusPane.coerceIn(0, paneKeys.lastIndex))
        }
    }

    /** Every tab showing [id] goes back a step: the note it showed is gone. */
    fun forget(id: String) {
        tabs.forEach { t ->
            if (t.history.any { it.id == id }) {
                val kept = t.history.filter { it.id != id }.ifEmpty { listOf(Page(PageKind.HOME)) }
                t.history = kept; t.at = t.at.coerceAtMost(kept.lastIndex)
            }
        }
    }
}
