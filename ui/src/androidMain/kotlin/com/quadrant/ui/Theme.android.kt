package com.quadrant.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat

/** The phone's fonts are Android resources (ui/src/androidMain/res/font); widgets read them too. */
internal actual object Faces {
    actual val app = FontFamily(
        Font(R.font.quadrant_regular, FontWeight.Normal),
        Font(R.font.quadrant_medium, FontWeight.Medium),
        Font(R.font.quadrant_semibold, FontWeight.SemiBold),
        Font(R.font.quadrant_bold, FontWeight.Bold),
    )
    actual val geometric = FontFamily(
        Font(R.font.outfit_regular, FontWeight.Normal),
        Font(R.font.outfit_medium, FontWeight.Medium),
        Font(R.font.outfit_semibold, FontWeight.SemiBold),
        Font(R.font.outfit_bold, FontWeight.Bold),
    )
    actual val rounded = FontFamily(
        Font(R.font.nunito_regular, FontWeight.Normal),
        Font(R.font.nunito_medium, FontWeight.Medium),
        Font(R.font.nunito_semibold, FontWeight.SemiBold),
        Font(R.font.nunito_bold, FontWeight.Bold),
    )
    actual val serif = FontFamily(
        Font(R.font.lora_regular, FontWeight.Normal),
        Font(R.font.lora_medium, FontWeight.Medium),
        Font(R.font.lora_semibold, FontWeight.SemiBold),
        Font(R.font.lora_bold, FontWeight.Bold),
    )
    actual val mono = FontFamily(
        Font(R.font.quadrant_mono, FontWeight.Normal),
        Font(R.font.quadrant_mono_bold, FontWeight.Bold),
    )
}

/**
 * System bar icons must follow the *app's* palette, not the system dark mode flag.
 * enableEdgeToEdge()'s default does the latter, so a phone in dark mode running the app
 * in light mode kept white status bar icons on a light background: invisible.
 */
@Composable
internal actual fun SystemBars(dark: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = view.context.findActivity()?.window
    LaunchedEffect(window, view, dark) {
        if (window != null) {
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
