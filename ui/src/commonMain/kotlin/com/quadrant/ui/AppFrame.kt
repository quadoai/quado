package com.quadrant.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.absoluteValue

/**
 * The app's frame (Phase B): the pages a person swipes between and the bar under them, the same on
 * the phone and (Phase C) the iPhone. The host decides which pages there are ([Tab], with Settings
 * past either end) and draws each page; everything about moving between them lives here.
 */
enum class Tab(val label: String, val icon: ImageVector, val iconSelected: ImageVector) {
    MATRIX("Matrix", QIcons.Matrix, QIcons.Matrix),
    CALENDAR("Calendar", QIcons.Calendar, QIcons.Calendar),
    NOTES("Notes", QIcons.Note, QIcons.Note),
    ASSISTANT("Quado", QIcons.Quado, QIcons.Quado),
    SETTINGS("Settings", QIcons.Settings, QIcons.Settings);

    /** The tab's colour in the bar, or null for Quado (its own mark) and Settings (plain). */
    @Composable
    fun hue(): Color? = when (this) {
        MATRIX -> navHue(com.quadrant.core.data.NavTab.MATRIX)
        CALENDAR -> navHue(com.quadrant.core.data.NavTab.CALENDAR)
        NOTES -> navHue(com.quadrant.core.data.NavTab.NOTES)
        else -> null
    }
}

/**
 * The pages, swiped sideways. The page leaving dims and shrinks a touch (no parallax, no turn);
 * neighbours stay composed, and only the page on screen may take Back ([LocalPageShown]).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppPages(
    pager: PagerState,
    userScrollEnabled: Boolean,
    key: (Int) -> Any,
    modifier: Modifier = Modifier,
    page: @Composable (Int) -> Unit,
) {
    HorizontalPager(
        state = pager,
        modifier = modifier.fillMaxSize(),
        userScrollEnabled = userScrollEnabled,
        beyondViewportPageCount = 1,
        key = key,
        flingBehavior = PagerDefaults.flingBehavior(
            state = pager,
            snapAnimationSpec = spring(dampingRatio = 0.9f, stiffness = 320f),
        ),
    ) { index ->
        // Read the offset inside the layer block so scrolling doesn't recompose the page.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val offset = ((pager.currentPage - index) + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
                    alpha = 1f - 0.25f * offset
                    val s = 1f - 0.03f * offset
                    scaleX = s; scaleY = s
                },
        ) {
            CompositionLocalProvider(LocalPageShown provides (pager.currentPage == index)) { page(index) }
        }
    }
}

/**
 * Custom nav bar: a pill slides under the active tab and icons swap to their filled variant.
 *
 * [slots] are indices into [pages]: the pages that get a button (Settings, at both ends of the
 * pager, has none; it is a swipe past either end).
 */
@Composable
fun AppBottomBar(
    pages: List<Tab>,
    slots: List<Int>,
    currentPage: Int,
    showLabels: Boolean,
    onSelect: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, AppBg)))
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 8.dp),
    ) {
        // Each tab owns a slot and slides to its new one when the order changes, so
        // rearranging the bar in Settings is something you watch happen at the bottom of the
        // screen rather than something that moves you somewhere else.
        androidx.compose.foundation.layout.BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .tutorialAnchor("nav.bar")
                .clip(RoundedCornerShape(26.dp))
                // Modern pass (7.9.0): the bar floats, see through, with a hairline.
                .background(Surface1.copy(alpha = 0.88f))
                .border(1.dp, BorderColor.copy(alpha = 0.7f), RoundedCornerShape(26.dp))
                .padding(4.dp),
        ) {
            val slotWidth = maxWidth / slots.size.coerceAtLeast(1)
            val shown = slots.map { pages[it] }
            Column {
            Box(modifier = Modifier.fillMaxWidth()) {
                slots.forEachIndexed { slotIndex, page ->
                    val tab = pages[page]
                    androidx.compose.runtime.key(tab) {
                        val x by androidx.compose.animation.core.animateDpAsState(
                            slotWidth * slotIndex,
                            spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
                            label = "navSlot",
                        )
                        // A tab that has just been switched on grows in rather than blinking on.
                        var arrived by remember { mutableStateOf(false) }
                        LaunchedEffect(Unit) { arrived = true }
                        val grow by animateFloatAsState(if (arrived) 1f else 0.6f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow), label = "navGrow")
                        val selected = currentPage == page
                        // Matrix, Calendar and Notes each wear a cell of the mark (7.5.2); Quado wears all four.
                        val hue = tab.hue()
                        val bg by animateColorAsState(if (selected) hue?.copy(alpha = 0.16f) ?: Surface3 else Color.Transparent, label = "navBg")
                        val fg by animateColorAsState(if (selected) TextPrimary else TextMuted, label = "navFg")
                        val ink by animateColorAsState(if (hue == null) fg else hue.copy(alpha = if (selected) 1f else 0.75f), label = "navInk")
                        val scale by animateFloatAsState(if (selected) 1f else 0.94f, spring(stiffness = Spring.StiffnessMediumLow), label = "navScale")
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .offset(x = x)
                                .width(slotWidth)
                                .graphicsLayer { scaleX = grow; scaleY = grow; alpha = grow.coerceIn(0f, 1f) }
                                .clip(RoundedCornerShape(14.dp))
                                .background(bg)
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(page) }
                                .padding(vertical = 6.dp)
                                .scale(scale),
                        ) {
                            if (tab == Tab.ASSISTANT) {
                                // Quado's own mark: the logo, which splits to the corners while you're on its tab.
                                val spread by animateFloatAsState(if (selected) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = 180f), label = "quadoSpread")
                                QuadoMark(spread = spread, size = 22.dp, alpha = if (selected) 1f else 0.75f)
                            } else {
                                Icon(if (selected) tab.iconSelected else tab.icon, contentDescription = tab.label, tint = ink, modifier = Modifier.size(20.dp))
                            }
                            if (showLabels) {
                                Spacer(Modifier.height(2.dp))
                                Text(tab.label, color = fg, fontSize = 10.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
                            }
                        }
                    }
                }
                // Holds the bar's height: the slots above are positioned, not laid out in a row.
                Spacer(Modifier.height(if (showLabels) 50.dp else 34.dp).width(1.dp))
            }
            // The mark under the open tab (7.6.8), in that tab's own colour.
            val at = slots.indexOf(currentPage)
            val px = with(androidx.compose.ui.platform.LocalDensity.current) { (slotWidth * (at + 0.5f)).toPx() }
            StretchMark(if (at >= 0) px else null, Modifier.padding(top = 3.dp, bottom = 1.dp), tint = pages.getOrNull(currentPage)?.hue() ?: Accent)
            }
        }
    }
}
