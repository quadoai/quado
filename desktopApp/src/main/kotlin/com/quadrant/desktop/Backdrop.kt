package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

/**
 * What the app sits on (7.0.0): the theme's own background, flat, the same as the phone. The
 * clouds of colour, the dot grid and the darkened corners were the desktop's own look; the user
 * found the mix of colours busy and asked for the phone's clean one.
 */
@Composable
fun Backdrop(modifier: Modifier = Modifier) {
    val bg = AppBg
    Canvas(modifier.fillMaxSize()) { drawRect(bg) }
}

/** The desktop's name for [QuadrantMono] (Space Mono): counts, times, section markers, chips. */
val Mono: FontFamily get() = QuadrantMono
