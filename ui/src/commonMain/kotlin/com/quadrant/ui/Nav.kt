package com.quadrant.ui

import androidx.compose.ui.graphics.Color
import com.quadrant.core.data.NavTab

/**
 * The mark's four cells, in reading order (Evergreen, 2026-11-23, the same as quadoai.com's icon):
 * coral, spruce, peach and mist. On dark, the spruce cell is its bright twin so it doesn't sink
 * into the night background.
 */
val LogoHues = listOf(Color(0xFFF99377), Color(0xFF00696A), Color(0xFFFFCD9F), Color(0xFFC6DFEC))
private val LogoHuesDark = listOf(Color(0xFFF99377), Color(0xFF65D2D2), Color(0xFFFFCD9F), Color(0xFFC6DFEC))

/** The mark's four colours; in black and white, four greys from light to dark (7.0.0). */
val LogoColors: List<Color> get() = if (!BlackAndWhite.on) (if (BlackAndWhite.dark) LogoHuesDark else LogoHues) else if (BlackAndWhite.silver)
    listOf(Color(0xFFE6EAF0), Color(0xFFBCC3CD), Color(0xFF939BA7), Color(0xFF6C7480))
else if (BlackAndWhite.dark)
    listOf(Color(0xFFEDEDED), Color(0xFFBDBDBD), Color(0xFF959595), Color(0xFF6E6E6E))
else listOf(Color(0xFF1C1C1C), Color(0xFF4C4C4C), Color(0xFF777777), Color(0xFFA2A2A2))

/**
 * The mark's own colours (2026-11-24): Do first in coral, the other three cells in spruce at three
 * strengths (bright spruce on dark). [LogoColors] stays the four hues the tabs and animations use.
 */
val MarkColors: List<Color> get() = if (BlackAndWhite.on) LogoColors else {
    val s = if (BlackAndWhite.dark) Color(0xFF3FB3B3) else Color(0xFF00696A)
    listOf(Color(0xFFF99377), s, s.copy(alpha = if (BlackAndWhite.dark) 0.6f else 0.55f), s.copy(alpha = if (BlackAndWhite.dark) 0.35f else 0.3f))
}
/** The spark in the middle of the mark: tangerine, the colour of a call to action. */
val SparkColor: Color get() = if (BlackAndWhite.on) LogoColors[0] else Color(0xFFFF7A45)

/**
 * Each tab's own colour (7.5.2, the user: "give notes, calendar and matrix some kind of distinct
 * colour … instead of just Quado being the only coloured one"). Three cells of the mark, so the bar
 * reads as the logo taken apart: Matrix the coral cell, Calendar the blue, Notes the teal; Quado
 * wears all four. Black and white turns them grey with the rest ([LogoColors]).
 */
fun navHue(tab: NavTab): Color {
    // On warm white the peach and mist cells are too pale for an icon: the same hues, deepened.
    val hues = if (!BlackAndWhite.on && !BlackAndWhite.dark) NavHuesOnLight else LogoColors
    return when (tab) {
        NavTab.MATRIX -> hues[0]
        NavTab.CALENDAR -> hues[1]
        NavTab.NOTES -> hues[2]
        NavTab.QUADO -> hues[3]
    }
}
private val NavHuesOnLight = listOf(Color(0xFFE0603F), Color(0xFF00696A), Color(0xFFC7772A), Color(0xFF6A8BA0))

/**
 * Where a person can be in the app, the same on every system: the tabs they keep in the bar (or
 * the sidebar, on a computer), in their order, with Settings always reachable. The phone parks a
 * copy of Settings at both ends of its pager, so swiping out from either end lands there; a
 * computer lists it last. [NavTab.order] cleans up whatever order was stored.
 */
class NavModel(stored: String) {
    val tabs: List<NavTab> = NavTab.order(stored)

    /** The phone's pager pages: Settings, the tabs, Settings again. Null stands for Settings. */
    val pages: List<NavTab?> = listOf<NavTab?>(null) + tabs + listOf<NavTab?>(null)

    /** The pager page that shows [tab] (null for Settings, the first copy). */
    fun pageOf(tab: NavTab?): Int = pages.indexOf(tab).coerceAtLeast(0)
}
