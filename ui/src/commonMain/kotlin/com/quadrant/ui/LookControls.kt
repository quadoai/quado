package com.quadrant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.core.data.AppPalette
import com.quadrant.core.time.fixed

// The look controls Settings → Appearance and onboarding's Look step both use (out of the phone's
// Onboarding.kt, Phase B).

/**
 * UI scale steps offered in onboarding and Settings. Capped at 1.5×: past that the matrix
 * panels and editors get cramped on a phone, so the range is tight and the steps are even.
 */
val UiScaleSteps = listOf(1f, 1.1f, 1.2f, 1.3f, 1.4f, 1.5f)

/** Slider over [UiScaleSteps] with the current multiplier and a preview row. Shared with Settings. */
@Composable
fun UiScaleControl(uiScale: Float, onScale: (Float) -> Unit) {
    val index = UiScaleSteps.indexOfFirst { it >= uiScale - 0.01f }.coerceAtLeast(0)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Size", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text("${uiScale.toDouble().fixed(2).trimEnd('0').trimEnd('.')}×", color = Accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = index.toFloat(),
            onValueChange = { onScale(UiScaleSteps[it.toInt().coerceIn(0, UiScaleSteps.lastIndex)]) },
            valueRange = 0f..UiScaleSteps.lastIndex.toFloat(),
            steps = UiScaleSteps.size - 2,
            colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent, inactiveTrackColor = Surface3, activeTickColor = OnAccent.copy(alpha = 0.4f), inactiveTickColor = BorderAccent),
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Default", color = TextMuted, fontSize = 11.sp)
            Text("Largest", color = TextMuted, fontSize = 11.sp)
        }
        Spacer(Modifier.height(16.dp))
        // A sample row so the change is visible even before the rest of the app is.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Surface2).border(1.dp, BorderColor, RoundedCornerShape(12.dp)).padding(12.dp),
        ) {
            RoundCheck(checked = true, tint = LogoColors[0], onToggle = {}, size = 22)
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Sample task", color = TextPrimary, fontSize = 13.5.sp)
                Text("This is how text will look", color = TextMuted, fontSize = 11.sp)
            }
        }
    }
}

/** Accent swatches, shared by onboarding and Settings → Profile. */
@Composable
fun PaletteRow(selected: AppPalette, onSelect: (AppPalette) -> Unit, enabled: Boolean = true) {
    val dark = IsDarkTheme
    val track = rememberMarkTrack()
    val dim by androidx.compose.animation.core.animateFloatAsState(if (enabled) 1f else 0.3f, motionTween(220), label = "accentsOff")
    Column(Modifier.alpha(dim).semantics { if (!enabled) disabled() }) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(5.dp),
    ) {
        AppPalette.entries.forEach { p ->
            val swatch = Color(if (dark) p.darkAccent else p.lightAccent)
            val isSelected = p == selected
            Box(
                modifier = Modifier
                    .markChoice(track, p)
                    .size(34.dp)
                    .drawnOutline(isSelected, CircleShape, swatch, outset = 3.5.dp)
                    .clip(CircleShape)
                    .background(swatch)
                    .border(1.dp, BorderAccent, CircleShape)
                    .clickable(enabled = enabled) { onSelect(p) },
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected) Icon(QIcons.Check, contentDescription = p.label, tint = contrastOn(swatch), modifier = Modifier.size(16.dp))
            }
        }
    }
    // The mark under the chosen accent (7.6.8), as under the chosen theme.
    MarkUnder(track, selected, Modifier.padding(top = 2.dp))
    }
}
