package com.quadrant.ui

import androidx.compose.runtime.Composable

/** A computer has no back gesture; the desktop app closes things with Escape itself. */
@Composable
actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) {}

/** Dialogs here draw no shade of their own to take away. */
@Composable
actual fun NoDialogShade() {}

/** A computer types on a real keyboard. */
@Composable
actual fun imeVisible(): Boolean = false
