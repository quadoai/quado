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
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.quadrant.core.data.Note
import com.quadrant.core.data.preview
import com.quadrant.app.data.Repository
import com.quadrant.core.data.TaskColor
import com.quadrant.core.time.Dates

class NotesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NotesWidget()
}

/** Notes at a glance: pinned first, most recent next. Tap to open, + to jot a new one. */
class NotesWidget : GlanceAppWidget() {
    // The real size, so the text drawn in the app's face knows how wide it may be.
    override val sizeMode: androidx.glance.appwidget.SizeMode = androidx.glance.appwidget.SizeMode.Exact


    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = Repository(context)
        // What the Notes tab shows: nothing from the trash or the archive.
        val notes = repo.notesNow().filter { !it.inTrash && !it.archived }
            .sortedWith(com.quadrant.core.data.NotesOrder)
        val settings = repo.settingsNow()
        val palette = WidgetPalette.from(context, settings)
        // Widgets come with a key; without one the widget says so rather than vanishing.
        val locked = !widgetsUnlocked(repo.settingsNow())
        val font = com.quadrant.core.data.AppFont.fromKey(repo.settingsNow().font)
        val last = WidgetFeedback.latest(context, Widgets.NOTES)
        provideContent {
            GlanceTheme {
                CompositionLocalProvider(LocalWidgetPalette provides palette, LocalWidgetFont provides font) {
                    if (locked) LockedWidget("Notes") else NotesWidgetContent(notes, last)
                }
            }
        }
    }
}

@Composable
private fun NotesWidgetContent(notes: List<Note>, last: WidgetFeedback.Line?) {
    val context = LocalContext.current
    val rowText = androidx.glance.LocalSize.current.width - 60.dp
    QuadoFrame(padding = 12.dp) {
    Column(modifier = GlanceModifier.fillMaxSize()) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            MiniMark(cell = 6.dp)
            Spacer(GlanceModifier.width(8.dp))
            Column(modifier = GlanceModifier.defaultWeight().clickable(openApp(context, 2))) { TextWidth(androidx.glance.LocalSize.current.width - 96.dp) {
                Label("${notes.size} ${if (notes.size == 1) "note" else "notes"}", size = 8.5f)
                Text("Notes", style = TextStyle(color = WidgetColors.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold))
            } }
            Text(
                " + ",
                style = TextStyle(color = WidgetColors.onAccent, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier
                    .background(WidgetColors.accent)
                    .cornerRadiusCompat(12)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
                    .clickable(actionStartActivity(quickNoteIntent(context))),
            )
        }

        if (last != null) {
            Spacer(GlanceModifier.height(6.dp))
            FeedbackPill(last)
        }
        Spacer(GlanceModifier.height(8.dp))

        if (notes.isEmpty()) {
            Text(
                "No notes yet. Tap + to write one.",
                style = TextStyle(color = WidgetColors.textMuted, fontSize = 11.sp),
                modifier = GlanceModifier.clickable(actionStartActivity(quickNoteIntent(context))),
            )
        } else {
            LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                items(notes.size) { i -> TextWidth(rowText) { NoteLine(notes[i]) } }
            }
        }
    }
    }
}

@Composable
private fun NoteLine(note: Note) {
    val context = LocalContext.current
    val tint = TaskColor.fromKey(note.color).takeIf { it != TaskColor.NONE }?.let { ColorProvider(androidx.compose.ui.graphics.Color(it.argb)) }
    // A locked note shows only that it is locked; its words never reach the home screen.
    // Lines as they read: no quote or heading marks. An untitled note goes by its first line, as in the app.
    val lines = if (note.isLocked) emptyList() else note.body.preview().lineSequence().map { it.trim().trimStart('>', '#', ' ').trim() }.filter { it.isNotBlank() }.toList()
    val title = com.quadrant.core.data.NoteLock.shownTitle(note).ifBlank { lines.firstOrNull().orEmpty() }.ifBlank { "Untitled" }
    val preview = if (note.isLocked) "\uD83D\uDD12 Locked" else lines.drop(if (note.title.isBlank()) 1 else 0).firstOrNull().orEmpty()
    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 3.dp)
            .background(WidgetColors.surface1)
            .cornerRadiusCompat(12)
            .padding(9.dp)
            .clickable(openNote(context, note.id)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (tint != null) {
            Box(modifier = GlanceModifier.width(3.dp).height(26.dp).background(tint).cornerRadiusCompat(2)) {}
            Spacer(GlanceModifier.width(8.dp))
        }
        Column(modifier = GlanceModifier.defaultWeight()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    maxLines = 1,
                    style = TextStyle(color = WidgetColors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                    modifier = GlanceModifier.defaultWeight(),
                )
                if (note.pinned) {
                    Label("Pinned", size = 7.5f)
                }
            }
            if (preview.isNotBlank()) {
                Text(preview, maxLines = 1, style = TextStyle(color = WidgetColors.textSecondary, fontSize = 10.sp))
            }
            Text(Dates.relative(note.updatedAt), maxLines = 1, style = TextStyle(color = WidgetColors.textMuted, fontSize = 8.5.sp))
        }
    }
}

fun quickNoteIntent(context: Context): Intent =
    Intent(context, QuickNoteActivity::class.java)
        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
