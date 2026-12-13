package com.quadrant.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily

/**
 * The iPhone's fonts come with the iosApp in Phase C (the font files go into the app bundle and
 * are read with skiko's Font(identity, bytes)). Until then the iPhone draws in its own sans.
 */
internal actual object Faces {
    actual val app: FontFamily = FontFamily.Default
    actual val geometric: FontFamily = FontFamily.Default
    actual val rounded: FontFamily = FontFamily.Default
    actual val serif: FontFamily = FontFamily.Serif
    actual val mono: FontFamily = FontFamily.Monospace
}

/** The status bar style is set by the iPhone app's own view controller (Phase C). */
@Composable
internal actual fun SystemBars(dark: Boolean) {}
