package com.quadrant.app.ui

import com.quadrant.ui.*
import com.quadrant.ui.TextButton
import com.quadrant.ui.AlertDialog

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape

/** What sits over the app until the biometric prompt (or the device PIN) succeeds. */
@Composable
fun LockScreen(onUnlock: () -> Unit) {
    PageBackground {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(1f))
            QuadrantLogo(size = 96.dp)
            Spacer(Modifier.height(28.dp))
            Text("Quado is locked", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(6.dp))
            Text("Fingerprint, face or your device PIN.", color = TextSecondary, fontSize = 14.sp)
            Spacer(Modifier.weight(1f))
            QButton("Unlock", onClick = onUnlock, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(40.dp))
        }
    }
}

/**
 * Asks for a backup password. With [confirm] it asks twice (creating a backup);
 * without, once (restoring one). [error] shows under the field after a wrong guess.
 */
@Composable
fun PasswordDialog(
    title: String,
    confirm: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    /** The line under the field; null keeps the backup's own. */
    hint: String? = null,
    /** The confirm button's word; null keeps Create / Unlock. */
    action: String? = null,
    onDone: (String) -> Unit,
) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    val ok = a.length >= 4 && (!confirm || a == b)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface1, tonalElevation = 0.dp, shape = RoundedCornerShape(22.dp),
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column {
                QField(a, { a = it }, "Password", fontSize = 15, minHeight = 46, keyboardType = KeyboardType.Password, imeAction = if (confirm) ImeAction.Next else ImeAction.Done, modifier = Modifier.fillMaxWidth(), autoFocus = true, onSubmit = { if (ok) onDone(a) })
                if (confirm) {
                    Spacer(Modifier.height(8.dp))
                    QField(b, { b = it }, "Again, to be sure", fontSize = 15, minHeight = 46, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done, modifier = Modifier.fillMaxWidth(), onSubmit = { if (ok) onDone(a) })
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    error ?: hint ?: if (confirm) "At least four characters. There is no way to recover a forgotten password." else "The password the backup was made with.",
                    color = if (error != null) Danger else TextMuted, fontSize = 12.sp, lineHeight = 16.sp,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = ok, onClick = { onDone(a) }) { Text(action ?: if (confirm) "Create" else "Unlock", color = if (ok) Accent else TextMuted, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } },
    )
}
