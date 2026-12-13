package com.quadrant.app.widget

import com.quadrant.ui.*

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.TextStyle
import com.quadrant.app.R
import com.quadrant.app.data.Repository

class ScanWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ScanWidget()
}

/**
 * Quick scan on the home screen (7.5.0): one tap and the camera is up; the scan lands in
 * Files as a PDF and the widget says when the last one was saved. The app itself never opens.
 */
class ScanWidget : GlanceAppWidget() {
    override val sizeMode: androidx.glance.appwidget.SizeMode = androidx.glance.appwidget.SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = Repository(context)
        val settings = repo.settingsNow()
        val palette = WidgetPalette.from(context, settings)
        val locked = !widgetsUnlocked(settings)
        val font = com.quadrant.core.data.AppFont.fromKey(settings.font)
        val last = WidgetFeedback.latest(context, Widgets.SCAN)
        provideContent {
            GlanceTheme {
                CompositionLocalProvider(LocalWidgetPalette provides palette, LocalWidgetFont provides font) {
                    if (locked) LockedWidget("Quick scan") else ScanContent(last)
                }
            }
        }
    }
}

@Composable
private fun ScanContent(last: WidgetFeedback.Line?) {
    val context = LocalContext.current
    val open = actionStartActivity(Intent(context, QuickScanActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    val roomy = LocalSize.current.height >= 100.dp
    QuadoFrame(padding = 10.dp, modifier = GlanceModifier.clickable(open)) {
        Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = GlanceModifier.size(if (roomy) 44.dp else 34.dp).background(WidgetColors.accent).cornerRadiusCompat(999),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    ImageProvider(R.drawable.ic_tile_scan), contentDescription = null,
                    colorFilter = ColorFilter.tint(WidgetColors.onAccent),
                    modifier = GlanceModifier.size(if (roomy) 22.dp else 18.dp),
                )
            }
            Spacer(GlanceModifier.width(10.dp))
            TextWidth(LocalSize.current.width - (if (roomy) 90 else 80).dp) {
                Column {
                    Text("Quick scan", maxLines = 1, style = TextStyle(color = WidgetColors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold))
                    if (last != null && roomy) {
                        Spacer(GlanceModifier.height(6.dp))
                        FeedbackPill(last)
                    } else {
                        val sub = last?.let { "Saved " + WidgetFeedback.time(context, it.at) } ?: "Camera to PDF"
                        Text(sub, maxLines = 1, style = TextStyle(color = WidgetColors.textMuted, fontSize = 11.sp))
                    }
                }
            }
        }
    }
}
