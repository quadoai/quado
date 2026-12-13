package com.quadrant.desktop

import com.quadrant.ui.*

import androidx.compose.ui.graphics.toComposeImageBitmap

/**
 * The mark as a painter, for the places that are not composables — the tray icon and the
 * window's own icon. Drawn rather than shipped as a file, so it follows the same code.
 */
val MarkPainter: androidx.compose.ui.graphics.painter.Painter by lazy {
    androidx.compose.ui.graphics.painter.BitmapPainter(markImage(256).toComposeImageBitmap())
}

/**
 * The mark as a transparent image, for the tray and the window's own icon (asked for outside a
 * composition). Since 2026-11-24 a picture of `site/mark.svg` in mid spruce, which reads on light and
 * dark task bars alike: `resources/mark-icon.png`, no plate behind it.
 */
fun markImage(size: Int): java.awt.image.BufferedImage {
    val src = object {}.javaClass.getResourceAsStream("/mark-icon.png")?.use { javax.imageio.ImageIO.read(it) }
        ?: return java.awt.image.BufferedImage(size, size, java.awt.image.BufferedImage.TYPE_INT_ARGB)
    val out = java.awt.image.BufferedImage(size, size, java.awt.image.BufferedImage.TYPE_INT_ARGB)
    val g = out.createGraphics()
    g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC)
    g.drawImage(src, 0, 0, size, size, null); g.dispose()
    return out
}

fun navIcon(tab: com.quadrant.core.data.NavTab): androidx.compose.ui.graphics.vector.ImageVector = when (tab) {
    com.quadrant.core.data.NavTab.MATRIX -> QIcons.Matrix
    com.quadrant.core.data.NavTab.CALENDAR -> QIcons.Calendar
    com.quadrant.core.data.NavTab.NOTES -> QIcons.Notes
    com.quadrant.core.data.NavTab.QUADO -> QIcons.Quado
}
