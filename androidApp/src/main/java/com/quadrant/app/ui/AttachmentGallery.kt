package com.quadrant.app.ui

import com.quadrant.ui.*
import com.quadrant.ui.TextButton
import com.quadrant.ui.AlertDialog

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.app.data.Attachments
import com.quadrant.core.data.Attachment

/**
 * What a note's pictures look like inside it.
 *
 * A row of identical thumbnails is fine for filing and useless for reading: a photograph of
 * a whiteboard wants the width of the page, a receipt wants a corner. Each one carries its
 * own size — small, medium, the full width — and a line underneath in the person's words,
 * which is the bit that makes a note of photographs worth keeping a year later.
 */
@Composable
fun AttachmentGallery(
    noteId: String,
    attachments: List<Attachment>,
    editable: Boolean,
    onOpenPdf: (Attachment) -> Unit,
    onRemove: (Attachment) -> Unit,
    onCaption: (Attachment, String) -> Unit,
    onSize: (Attachment, Int) -> Unit,
    onView: (Attachment) -> Unit,
) {
    if (attachments.isEmpty()) return
    // Removing a file deletes it from the phone: one tap on a small X shouldn't do that unasked.
    var asking by remember { mutableStateOf<Attachment?>(null) }
    val removeAsked = onRemove
    @Suppress("NAME_SHADOWING") val onRemove: (Attachment) -> Unit = { asking = it }
    asking?.let { att ->
        AlertDialog(
            onDismissRequest = { asking = null },
            containerColor = Surface1,
            title = { Text(if (att.isAudio) "Remove this recording?" else if (att.isImage) "Remove this picture?" else "Remove this file?", color = TextPrimary) },
            text = { Text("It's deleted from this phone and can't be brought back.", color = TextSecondary, fontSize = 14.sp) },
            confirmButton = { TextButton(onClick = { asking = null; removeAsked(att) }) { Text("Remove", color = Danger) } },
            dismissButton = { TextButton(onClick = { asking = null }) { Text("Keep", color = TextSecondary) } },
        )
    }
    val images = attachments.filter { it.isImage }
    val files = attachments.filter { !it.isImage }
    var editingCaption by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Small pictures sit together in a row; anything bigger gets the page to itself.
        val small = images.filter { it.size <= 1 }
        if (small.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                small.take(3).forEach { att ->
                    Column(modifier = Modifier.weight(1f)) {
                        PictureBlock(noteId, att, 104.dp, editable, onView, onRemove, onSize)
                        Caption(att, editable, editingCaption == att.name, { editingCaption = if (editingCaption == att.name) null else att.name }, onCaption)
                    }
                }
            }
            if (small.size > 3) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    small.drop(3).take(3).forEach { att ->
                        Column(modifier = Modifier.weight(1f)) {
                            PictureBlock(noteId, att, 104.dp, editable, onView, onRemove, onSize)
                            Caption(att, editable, editingCaption == att.name, { editingCaption = if (editingCaption == att.name) null else att.name }, onCaption)
                        }
                    }
                }
            }
        }
        images.filter { it.size >= 2 }.forEach { att ->
            Column(modifier = Modifier.fillMaxWidth()) {
                PictureBlock(noteId, att, if (att.size >= 3) 340.dp else 190.dp, editable, onView, onRemove, onSize)
                Caption(att, editable, editingCaption == att.name, { editingCaption = if (editingCaption == att.name) null else att.name }, onCaption)
            }
        }
        files.filter { it.isAudio }.forEach { att -> AudioRow(noteId, att, editable, onRemove) }
        files.filter { !it.isAudio }.forEach { att ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Surface2)
                    .border(1.dp, BorderColor, RoundedCornerShape(14.dp))
                    .clickable { onOpenPdf(att) }
                    .padding(12.dp),
            ) {
                Icon(QIcons.Pdf, contentDescription = null, tint = Danger, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(att.label.ifBlank { "PDF" }, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    Text(Attachments.sizeLabel(att.bytes), color = TextMuted, fontSize = 11.sp)
                }
                if (editable) {
                    IconChip(QIcons.Close, "Remove", onClick = { onRemove(att) })
                }
            }
        }
    }
}

@Composable
private fun PictureBlock(
    noteId: String,
    att: Attachment,
    height: androidx.compose.ui.unit.Dp,
    editable: Boolean,
    onView: (Attachment) -> Unit,
    onRemove: (Attachment) -> Unit,
    onSize: (Attachment, Int) -> Unit,
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        Thumbnail(
            noteId, att,
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(14.dp))
                .clickable { onView(att) },
            scale = ContentScale.Crop,
        )
        if (editable) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
            ) {
                // Bigger and smaller, right on the picture — the two things anybody wants here.
                if (att.size > 1) PictureButton(QIcons.ChevronLeft, "Smaller") { onSize(att, att.size - 1) }
                if (att.size < 3) PictureButton(QIcons.ChevronRight, "Larger") { onSize(att, att.size + 1) }
                PictureButton(QIcons.Close, "Remove") { onRemove(att) }
            }
        }
    }
}

@Composable
private fun PictureButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(14.dp)) }
}

@Composable
private fun Caption(
    att: Attachment,
    editable: Boolean,
    editing: Boolean,
    onToggle: () -> Unit,
    onCaption: (Attachment, String) -> Unit,
) {
    if (editing && editable) {
        var draft by remember(att.name) { mutableStateOf(att.caption) }
        Spacer(Modifier.height(6.dp))
        QField(
            value = draft,
            onValueChange = { draft = it; onCaption(att, it) },
            placeholder = "Say what this is",
            fontSize = 13, minHeight = 40,
            modifier = Modifier.fillMaxWidth(),
            onSubmit = onToggle,
        )
        return
    }
    if (att.caption.isBlank() && !editable) return
    Spacer(Modifier.height(5.dp))
    Text(
        att.caption.ifBlank { "Add a caption" },
        color = if (att.caption.isBlank()) TextMuted else TextSecondary,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .then(if (editable) Modifier.clickable { onToggle() } else Modifier)
            .padding(vertical = 3.dp, horizontal = 6.dp),
    )
}

/** A recording in a note: play and pause, how far along, and how long it is. */
@Composable
internal fun AudioRow(noteId: String, att: Attachment, editable: Boolean, onRemove: (Attachment) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var player by remember { mutableStateOf<android.media.MediaPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    // A recording made here is 16 kHz, 16 bit mono: two bytes a sample. One brought in is read for its length.
    val seconds = remember(att.name) {
        if (att.name.endsWith(".wav", ignoreCase = true)) ((att.bytes - 44).coerceAtLeast(0) / 32000).toInt()
        else com.quadrant.app.assist.AudioImport.seconds(Attachments.file(context, noteId, att.name)) ?: 0
    }
    // Out of the app (7.0.7): share it, or save a copy wherever the person likes.
    val ext = att.name.substringAfterLast('.', "wav")
    val fileName = att.label.ifBlank { "Recording" }.replace(Regex("""[/\\:*?"<>|]"""), "_") + "." + ext
    val saveCopy = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument(Attachments.audioMime(att.name)),
    ) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.openOutputStream(uri)!!.use { o -> Attachments.file(context, noteId, att.name).inputStream().use { it.copyTo(o) } }
        }
    }
    // Under the recording's name, not the one it was saved with (7.7.6).
    fun share() { Attachments.shareNamed(context, Attachments.file(context, noteId, att.name), fileName, Attachments.audioMime(att.name), "Share the recording") }
    var menu by remember { mutableStateOf(false) }
    androidx.compose.runtime.DisposableEffect(att.name) { onDispose { runCatching { player?.release() }; player = null } }
    androidx.compose.runtime.LaunchedEffect(playing) {
        while (playing) {
            player?.let { p -> progress = if (p.duration > 0) p.currentPosition.toFloat() / p.duration else 0f }
            kotlinx.coroutines.delay(200)
        }
    }
    fun toggle() {
        val p = player ?: runCatching {
            android.media.MediaPlayer().apply {
                setDataSource(Attachments.file(context, noteId, att.name).path)
                prepare()
                setOnCompletionListener { playing = false; progress = 0f }
            }
        }.getOrNull()?.also { player = it } ?: return
        if (playing) { p.pause(); playing = false } else { p.start(); playing = true }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Surface2)
            .border(1.dp, BorderColor, RoundedCornerShape(14.dp)).padding(10.dp),
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(18.dp)).background(Accent).clickable { toggle() },
            contentAlignment = Alignment.Center,
        ) {
            if (playing) Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Box(Modifier.size(width = 3.dp, height = 12.dp).background(OnAccent)); Box(Modifier.size(width = 3.dp, height = 12.dp).background(OnAccent))
            } else Icon(QIcons.ChevronRight, contentDescription = "Play", tint = OnAccent, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(att.label.ifBlank { "Recording" }, color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(5.dp))
            androidx.compose.material3.LinearProgressIndicator(
                progress = { progress }, modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                color = Accent, trackColor = Surface4,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60) else "%d:%02d".format(seconds / 60, seconds % 60), color = TextMuted, fontSize = 11.5.sp)
        Spacer(Modifier.width(4.dp))
        Box {
            Box(
                Modifier.size(32.dp).clip(RoundedCornerShape(16.dp)).clickable { menu = true },
                contentAlignment = Alignment.Center,
            ) { Icon(QIcons.More, contentDescription = "Share or save the recording", tint = TextSecondary, modifier = Modifier.size(17.dp)) }
            QMenu(expanded = menu, onDismissRequest = { menu = false }) {
                QMenuItem("Share", icon = QIcons.Upload, onClick = { menu = false; share() })
                QMenuItem("Save a copy", icon = QIcons.Download, onClick = { menu = false; saveCopy.launch(fileName) })
            }
        }
        if (editable) { Spacer(Modifier.width(6.dp)); IconChip(QIcons.Close, "Remove", onClick = { onRemove(att) }) }
    }
}

/** A recording from elsewhere being heard (7.0.7): its name, how far Quado has got, and Stop. */
@Composable
fun HearingCard(name: String, progress: Float, onCancel: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Surface1)
            .border(1.dp, BorderColor, RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(QIcons.Wave, contentDescription = null, tint = Accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Listening to “$name”", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(if (progress <= 0f) "Getting it ready, on this phone" else "${(progress * 100).toInt()}%, on this phone", color = TextMuted, fontSize = 12.sp)
            }
            Spacer(Modifier.width(8.dp))
            Text(
                "Stop", color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onCancel).padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        androidx.compose.material3.LinearProgressIndicator(
            progress = { progress }, modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
            color = Accent, trackColor = Surface3,
        )
    }
}
