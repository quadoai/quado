package com.quadrant.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime

/** The iPhone's swipe from the edge, through Compose Multiplatform's back handling. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) =
    androidx.compose.ui.backhandler.BackHandler(enabled, onBack)

/** Dialogs here draw no shade of their own to take away. */
@Composable
actual fun NoDialogShade() {}

@Composable
actual fun imeVisible(): Boolean =
    WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
