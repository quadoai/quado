package com.quadrant.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font

/** On a computer the fonts are files on the class path (ui/src/desktopMain/resources/fonts). */
internal actual object Faces {
    private fun family(vararg faces: Pair<String, FontWeight>): FontFamily =
        FontFamily(faces.map { (file, weight) -> Font("fonts/$file.ttf", weight) })

    actual val app = family(
        "quadrant-regular" to FontWeight.Normal, "quadrant-medium" to FontWeight.Medium,
        "quadrant-semibold" to FontWeight.SemiBold, "quadrant-bold" to FontWeight.Bold,
    )
    actual val geometric = family(
        "outfit-regular" to FontWeight.Normal, "outfit-medium" to FontWeight.Medium,
        "outfit-semibold" to FontWeight.SemiBold, "outfit-bold" to FontWeight.Bold,
    )
    actual val rounded = family(
        "nunito-regular" to FontWeight.Normal, "nunito-medium" to FontWeight.Medium,
        "nunito-semibold" to FontWeight.SemiBold, "nunito-bold" to FontWeight.Bold,
    )
    actual val serif = family(
        "lora-regular" to FontWeight.Normal, "lora-medium" to FontWeight.Medium,
        "lora-semibold" to FontWeight.SemiBold, "lora-bold" to FontWeight.Bold,
    )
    actual val mono = family("quadrant-mono" to FontWeight.Normal, "quadrant-mono-bold" to FontWeight.Bold)
}

@Composable
internal actual fun SystemBars(dark: Boolean) {}
