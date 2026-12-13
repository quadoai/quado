package com.quadrant.app.widget

import com.quadrant.ui.*

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.height
import androidx.glance.text.FontWeight
import androidx.glance.text.TextStyle
import com.quadrant.core.data.Feature
import com.quadrant.core.data.Settings
import com.quadrant.core.licence.Keys

/** True when this phone's key covers the home-screen widgets. */
fun widgetsUnlocked(settings: Settings): Boolean = Keys.planOf(settings.licenceKey).has(Feature.WIDGETS)

/**
 * What a widget shows without a key.
 *
 * It stays a Quadrant widget rather than going blank or disappearing — the person put it
 * there on purpose — and tapping it lands on the page that explains why.
 */
@Composable
fun LockedWidget(what: String) {
    val context = LocalContext.current
    QuadoFrame(modifier = GlanceModifier.clickable(openApp(context, 4)), padding = 16.dp) {
        Column(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            MiniMark()
            androidx.glance.layout.Spacer(GlanceModifier.height(8.dp))
            Text("$what comes with Plus", maxLines = 2, style = TextStyle(color = WidgetColors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = androidx.glance.text.TextAlign.Center))
            Text("Tap to see the plans", style = TextStyle(color = WidgetColors.accent, fontSize = 11.sp, fontWeight = FontWeight.Medium))
        }
    }
}
