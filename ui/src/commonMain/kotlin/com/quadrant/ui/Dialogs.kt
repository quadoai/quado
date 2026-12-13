package com.quadrant.ui


import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.draw.shadow

/**
 * Every dialog in the app, in the app's own clothes (6.31.0). Material's `AlertDialog` looked
 * like any Android app's (the user's screenshot of the room dialog: a grey slab with two bits of
 * text for buttons) while the newer screens are rounded cards with pill buttons. This has the
 * same parameters, so a screen gets the new look by using it instead of Material's: a card on
 * Surface1 with a hairline edge, a bold title, the words in the secondary colour, and the two
 * actions as pills on the right, the dismiss one plain and the confirm one tinted.
 *
 * [TextButton] here is Material's everywhere except inside one of these dialogs, where it draws
 * as a pill in its slot's role.
 */
@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    @Suppress("UNUSED_PARAMETER") shape: Shape = RoundedCornerShape(24.dp),
    @Suppress("UNUSED_PARAMETER") containerColor: Color = Color.Unspecified,
    @Suppress("UNUSED_PARAMETER") iconContentColor: Color = Color.Unspecified,
    @Suppress("UNUSED_PARAMETER") titleContentColor: Color = Color.Unspecified,
    @Suppress("UNUSED_PARAMETER") textContentColor: Color = Color.Unspecified,
    @Suppress("UNUSED_PARAMETER") tonalElevation: Dp = 0.dp,
    properties: DialogProperties = DialogProperties(),
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            dismissOnBackPress = properties.dismissOnBackPress,
            dismissOnClickOutside = properties.dismissOnClickOutside,
            usePlatformDefaultWidth = false,
        ),
    ) {
        val card = RoundedCornerShape(24.dp)
        // No dark shade behind a dialog either (7.5.1): a shadow parts the card from the page.
        NoDialogShade()
        Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
            Column(
                modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
                    .shadow(28.dp, card, ambientColor = Color.Black.copy(alpha = 0.55f), spotColor = Color.Black.copy(alpha = 0.55f))
                    .clip(card)
                    .background(Surface1)
                    .border(1.dp, BorderColor, card)
                    .padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 18.dp),
            ) {
                ArrivalScope(Unit, first = 40L, gap = 50L) {
                icon?.let {
                    Box(Modifier.fillMaxWidth().arrive(), contentAlignment = Alignment.Center) {
                        CompositionLocalProvider(LocalContentColor provides Accent) { it() }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                title?.let {
                    CompositionLocalProvider(LocalContentColor provides TextPrimary) {
                        ProvideTextStyle(MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)) { Box(Modifier.arrive()) { it() } }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                text?.let {
                    CompositionLocalProvider(LocalContentColor provides TextSecondary) {
                        ProvideTextStyle(MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp)) {
                            // A long body scrolls inside the card rather than pushing the buttons off screen.
                            Box(Modifier.heightIn(max = 460.dp).arrive()) { it() }
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                }
                Row(
                    Modifier.fillMaxWidth().arrive(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    dismissButton?.let { CompositionLocalProvider(LocalDialogRole provides DialogRole.DISMISS) { it() } }
                    CompositionLocalProvider(LocalDialogRole provides DialogRole.CONFIRM) { confirmButton() }
                }
                }
            }
        }
    }
}

enum class DialogRole { CONFIRM, DISMISS }

/** Which slot of a dialog a button sits in; null outside a dialog. */
val LocalDialogRole = compositionLocalOf<DialogRole?> { null }

/** For dialogs that aren't [AlertDialog] (the date and time pickers): their buttons as pills too. */
@Composable
fun DialogAction(confirm: Boolean, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalDialogRole provides if (confirm) DialogRole.CONFIRM else DialogRole.DISMISS) { content() }

/**
 * Material's TextButton, except inside [AlertDialog]: there a pill, tinted with the accent in the
 * confirm slot and plain in the dismiss slot. The words keep the colour the caller gave them
 * (red for a delete), so a dangerous choice still reads as one.
 */
@Composable
fun TextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val role = LocalDialogRole.current
    if (role == null) {
        // Outside a dialog's button row: Material's own button (this name called itself before, 2026-11-28).
        androidx.compose.material3.TextButton(onClick = onClick, modifier = modifier, enabled = enabled, content = content)
        return
    }
    val pill = RoundedCornerShape(14.dp)
    Row(
        modifier
            .heightIn(min = 44.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(pill)
            .background(if (role == DialogRole.CONFIRM) Accent.copy(alpha = 0.16f) else Surface3)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides if (role == DialogRole.CONFIRM) Accent else TextPrimary) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold)) { content() }
        }
    }
}

/** Inside any dialog's content: the window behind is not darkened (7.5.1, the user's request). */
@Composable
expect fun NoDialogShade()
