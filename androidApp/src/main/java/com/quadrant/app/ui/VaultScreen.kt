package com.quadrant.app.ui

import com.quadrant.ui.*
import com.quadrant.ui.TextButton
import com.quadrant.ui.AlertDialog

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quadrant.app.data.Attachments
import com.quadrant.app.data.Vault
import com.quadrant.core.data.VaultItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The vault (Ultra): a locked folder for documents — passports, contracts, records.
 * It opens only after a fingerprint, face or PIN, every time, and closes when you leave.
 */
@Composable
fun VaultScreen(
    visible: Boolean,
    unlock: (onOk: () -> Unit, onFail: (String) -> Unit) -> Unit,
    onViewPdf: (java.io.File, String) -> Unit,
    onSay: (String) -> Unit,
    onClose: () -> Unit,
) {
    AnimatedVisibility(visible = visible, enter = fadeIn(tween(200)), exit = fadeOut(tween(180))) {
        val context = LocalContext.current
        val vault = remember { Vault(context) }
        val scope = rememberCoroutineScope()
        var open by remember { mutableStateOf(false) }
        var problem by remember { mutableStateOf<String?>(null) }
        var items by remember { mutableStateOf(emptyList<VaultItem>()) }
        var busy by remember { mutableStateOf(false) }
        var confirm by remember { mutableStateOf<VaultItem?>(null) }
        fun refresh() {
            scope.launch {
                withContext(Dispatchers.IO) { runCatching { vault.items() } }
                    .onSuccess { items = it }
                    .onFailure { problem = "The vault's list couldn't be read, so nothing will be written over it. Your sealed files are still on this phone." }
            }
        }
        LaunchedEffect(Unit) { unlock({ open = true; refresh() }, { problem = it }) }
        DisposableEffect(Unit) { onDispose { vault.clearOpened() } }
        BackHandler(onBack = onClose)
        val pick = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isEmpty()) return@rememberLauncherForActivityResult
            busy = true
            scope.launch {
                val added = withContext(Dispatchers.IO) { uris.mapNotNull { vault.add(it) } }
                busy = false
                refresh()
                onSay(if (added.size == 1) "Sealed in the vault" else "${added.size} sealed in the vault")
            }
        }
        Box(
            Modifier.fillMaxSize().background(AppBg)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        ) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp)) {
                ToolHeader("Notes", "Vault", onClose, subtitle = "Encrypted on this phone · never synced or backed up", icon = QIcons.Lock) {
                    if (open) IconChip(QIcons.Add, "Add documents", onClick = { pick.launch(arrayOf("*/*")) })
                }
                if (!open) {
                    Spacer(Modifier.weight(1f))
                    Icon(QIcons.Lock, contentDescription = null, tint = Accent, modifier = Modifier.size(48.dp).align(Alignment.CenterHorizontally))
                    Spacer(Modifier.height(12.dp))
                    Text(problem ?: "Unlock to open the vault", color = if (problem != null) Danger else TextSecondary, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(16.dp))
                    QButton("Unlock", onClick = { problem = null; unlock({ open = true; refresh() }, { problem = it }) }, modifier = Modifier.align(Alignment.CenterHorizontally))
                    Spacer(Modifier.weight(1.3f))
                } else {
                    if (busy) Text("Sealing…", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
                    if (items.isEmpty()) {
                        Spacer(Modifier.weight(1f))
                        Text("Nothing here yet.", color = TextPrimary, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                        Text("Add a passport scan, a contract, a medical record, anything you'd rather keep behind a lock.", color = TextMuted, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp))
                        Spacer(Modifier.height(12.dp))
                        QButton("Add documents", onClick = { pick.launch(arrayOf("*/*")) }, modifier = Modifier.align(Alignment.CenterHorizontally))
                        Spacer(Modifier.weight(1.3f))
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                            items(items, key = { it.id }) { item -> Glide {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Surface1)
                                        .border(1.dp, BorderColor, RoundedCornerShape(14.dp))
                                        .clickable {
                                            scope.launch {
                                                val f = withContext(Dispatchers.IO) { runCatching { vault.open(item) }.getOrNull() }
                                                when {
                                                    f == null -> onSay("That document couldn't be opened")
                                                    item.mime == "application/pdf" || item.name.endsWith(".pdf", true) -> onViewPdf(f, item.name)
                                                    else -> {
                                                        val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", f)
                                                        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri, item.mime)
                                                            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                        runCatching { context.startActivity(android.content.Intent.createChooser(intent, "Open ${item.name}")) }
                                                    }
                                                }
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                ) {
                                    Icon(if (item.mime.startsWith("image/")) QIcons.Image else if (item.mime == "application/pdf") QIcons.Pdf else QIcons.Note, contentDescription = null, tint = Accent, modifier = Modifier.size(20.dp))
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(item.name, color = TextPrimary, fontSize = 14.5.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                        Text("${Attachments.sizeLabel(item.bytes)} · added ${com.quadrant.core.time.Dates.relative(item.addedAt)}", color = TextMuted, fontSize = 11.5.sp)
                                    }
                                    Icon(QIcons.Trash, contentDescription = "Delete", tint = TextMuted, modifier = Modifier.size(18.dp).clip(CircleShape).clickable { confirm = item })
                                }
                            } }
                        }
                    }
                }
            }
        }
        confirm?.let { item ->
            AlertDialog(
                onDismissRequest = { confirm = null },
                containerColor = Surface1,
                title = { Text("Delete “${item.name}”?", color = TextPrimary) },
                text = { Text("It's removed from the vault for good. There's no trash for sealed documents.", color = TextSecondary) },
                confirmButton = { TextButton(onClick = { val id = item.id; confirm = null; scope.launch { withContext(Dispatchers.IO) { vault.delete(id) }; refresh() } }) { Text("Delete", color = Danger) } },
                dismissButton = { TextButton(onClick = { confirm = null }) { Text("Keep", color = TextSecondary) } },
            )
        }
    }
}
