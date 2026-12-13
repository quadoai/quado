package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * The lock screen. The phone asks for a fingerprint, a face or the device PIN; a desktop has
 * none of those to ask for, so this asks for the password the person set — checked by
 * opening something sealed with it, never by keeping the password itself.
 */
@Composable
fun LockScreen(state: AppState, onUnlocked: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }

    fun tryIt() {
        state.scope.launch {
            if (state.content.unlocks(password)) { wrong = false; NoteLocks.unlockedWith(password); onUnlocked() } else { wrong = true; password = "" }
        }
    }

    Box(Modifier.fillMaxSize().background(AppBg), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            QuadrantLogo(56.dp)
            Spacer(Modifier.height(16.dp))
            Text("Quado is locked", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(14.dp))
            Field(password, { password = it; wrong = false }, placeholder = "Password", modifier = Modifier.width(280.dp), onEnter = { tryIt() }, secret = true)
            if (wrong) {
                Spacer(Modifier.height(8.dp))
                Text("That isn't it.", color = Danger, fontSize = 12.sp)
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("Open", enabled = password.isNotBlank()) { tryIt() }
            }
        }
    }
}
