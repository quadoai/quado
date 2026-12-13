package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.WhatsNew
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * What's new on the desktop (7.5.7, as on the phone): once after an update, the releases since the
 * one this computer last showed. View changelog turns the same panel into the whole list.
 */
@Composable
fun WhatsNewOverlay(releases: List<WhatsNew.Release>, onGotIt: () -> Unit) {
    var all by remember { mutableStateOf(false) }
    Overlay(onGotIt, width = 520) {
        Column {
            Text(
                if (all) "Changelog" else "What's new", color = Accent, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
            )
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                var start = 0
                (if (all) WhatsNew.releases else releases).forEach { r ->
                    ReleaseBlock(r, first = if (all) 0 else start)
                    start += r.points.size + 1
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                if (!all) Chip("View changelog") { all = true }
                Btn("Got it") { onGotIt() }
            }
        }
    }
}

/** Every release, newest first, for Settings → Help & about. */
@Composable
fun ChangelogList() {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { WhatsNew.releases.forEach { ReleaseBlock(it) } }
}

@Composable
private fun ReleaseBlock(r: WhatsNew.Release, first: Int = 0) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            QuadoMark(spread = 0f, size = 15.dp)
            Spacer(Modifier.width(8.dp))
            Text(r.version, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Text("  ·  ${r.name}", color = TextSecondary, fontSize = 14.sp)
        }
        Spacer(Modifier.height(6.dp))
        r.points.forEachIndexed { i, p -> ArrivingPoint(p, first + i + 1) }
    }
}

/** A point that springs in after the ones before it; still when motion is off. */
@Composable
private fun ArrivingPoint(text: String, order: Int) {
    val moving = Motion.essential
    val slide = Motion.decorative
    val a = remember { Animatable(if (moving) 0f else 1f) }
    LaunchedEffect(moving) {
        if (!moving) { a.snapTo(1f); return@LaunchedEffect }
        delay(140L + 90L * minOf(order, 8))
        launch { a.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 320f)) }
    }
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier.padding(vertical = 2.dp).graphicsLayer {
            alpha = a.value.coerceIn(0f, 1f)
            if (slide) translationY = (1f - a.value) * 10.dp.toPx()
        },
    ) {
        Box(Modifier.padding(top = 6.dp).size(5.dp).graphicsLayer { scaleX = a.value; scaleY = a.value }.background(Accent, CircleShape))
        Spacer(Modifier.width(9.dp))
        Text(text, color = TextSecondary, fontSize = 13.sp, lineHeight = 18.sp)
    }
}
