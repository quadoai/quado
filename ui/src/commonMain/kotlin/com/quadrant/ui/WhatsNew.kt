package com.quadrant.ui

import com.quadrant.ui.BottomSheet
import com.quadrant.ui.TextButton
import com.quadrant.ui.AlertDialog

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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
 * What's new (7.5.7, the user's screenshot: "Add this feature in"). Rises once after an update
 * with what changed since the release this phone last showed ([WhatsNew.since]); Got it, a swipe
 * down or View changelog all mark it seen. The points arrive one after another, as the tour's do.
 */
@Composable
fun WhatsNewSheet(visible: Boolean, releases: List<WhatsNew.Release>, onGotIt: () -> Unit, onChangelog: () -> Unit) {
    BottomSheet(visible = visible, onDismiss = onGotIt) {
        Text(
            "What's new", style = MaterialTheme.typography.headlineSmall, color = Accent, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 14.dp),
        )
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            var start = 0
            releases.forEach { r ->
                ReleaseBlock(r, on = visible, first = start)
                start += r.points.size + 1
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QButton("View changelog", onClick = onChangelog, primary = false, modifier = Modifier.weight(1f))
            QButton("Got it", onClick = onGotIt, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
    }
}

/** One release: its number and name, then its points. [first] staggers it after the ones above. */
@Composable
private fun ReleaseBlock(r: WhatsNew.Release, on: Boolean = true, first: Int = 0) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            QuadoMark(spread = 0f, size = 16.dp)
            Spacer(Modifier.width(8.dp))
            Text(r.version, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text("  ·  ${r.name}", color = TextSecondary, fontSize = 15.sp)
        }
        Spacer(Modifier.height(8.dp))
        r.points.forEachIndexed { i, p -> ArrivingPoint(p, on, first + i + 1) }
    }
}

/** A point that springs in after the ones before it (140 ms, then 90 ms apart); still when motion is off. */
@Composable
private fun ArrivingPoint(text: String, on: Boolean, order: Int) {
    val moving = Motion.essential
    val slide = Motion.decorative
    val a = remember { Animatable(if (moving) 0f else 1f) }
    LaunchedEffect(on, moving) {
        if (!moving) { a.snapTo(1f); return@LaunchedEffect }
        if (!on) return@LaunchedEffect
        delay(140L + 90L * minOf(order, 8))
        launch { a.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 320f)) }
    }
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier.padding(vertical = 3.dp).graphicsLayer {
            alpha = a.value.coerceIn(0f, 1f)
            if (slide) translationY = (1f - a.value) * 12.dp.toPx()
        },
    ) {
        Box(Modifier.padding(top = 7.dp).size(6.dp).graphicsLayer { scaleX = a.value; scaleY = a.value }.background(Accent, CircleShape))
        Spacer(Modifier.width(10.dp))
        Text(text, color = TextSecondary, fontSize = 14.sp, lineHeight = 20.sp)
    }
}

/** Every release, newest first: Settings → About → What's new, and View changelog. */
@Composable
fun ChangelogDialog(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Changelog", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                WhatsNew.releases.forEach { ReleaseBlock(it) }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}
