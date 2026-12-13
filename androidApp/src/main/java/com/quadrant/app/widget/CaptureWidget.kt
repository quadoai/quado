package com.quadrant.app.widget

import com.quadrant.ui.*

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.TextStyle
import com.quadrant.app.data.Repository

class CaptureWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CaptureWidget()
}

/**
 * Quick capture on the home screen (7.2.0): a bar to tap, and a microphone to speak. Either
 * opens the one line sheet over the home screen; the app itself never opens.
 */
class CaptureWidget : GlanceAppWidget() {
    override val sizeMode: androidx.glance.appwidget.SizeMode = androidx.glance.appwidget.SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = Repository(context)
        val settings = repo.settingsNow()
        val palette = WidgetPalette.from(context, settings)
        val locked = !widgetsUnlocked(settings)
        val font = com.quadrant.core.data.AppFont.fromKey(settings.font)
        provideContent {
            GlanceTheme {
                CompositionLocalProvider(LocalWidgetPalette provides palette, LocalWidgetFont provides font) {
                    if (locked) LockedWidget("Quick capture") else CaptureContent()
                }
            }
        }
    }
}

@Composable
private fun CaptureContent() {
    val context = LocalContext.current
    fun capture(listen: Boolean) = actionStartActivity(
        Intent(context, QuickCaptureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(QuickCaptureActivity.EXTRA_LISTEN, listen)
            // Two different intents, so the two buttons don't share one pending intent.
            .setData(android.net.Uri.parse("quado://capture/" + if (listen) "speak" else "type")),
    )
    QuadoFrame(padding = 8.dp) {
        Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = GlanceModifier.defaultWeight().background(WidgetColors.surface2).cornerRadiusCompat(999).padding(horizontal = 12.dp, vertical = 10.dp).clickable(capture(false)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MiniMark(cell = 5.dp)
                Spacer(GlanceModifier.width(8.dp))
                TextWidth(androidx.glance.LocalSize.current.width - 110.dp) {
                    Text("Capture a thought", maxLines = 1, style = TextStyle(color = WidgetColors.textMuted, fontSize = 12.sp))
                }
            }
            Spacer(GlanceModifier.width(6.dp))
            Text(
                " Speak ",
                style = TextStyle(color = WidgetColors.onAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier.background(WidgetColors.accent).cornerRadiusCompat(999).padding(horizontal = 8.dp, vertical = 9.dp).clickable(capture(true)),
            )
        }
    }
}
