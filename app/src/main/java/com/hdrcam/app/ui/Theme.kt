package com.hdrcam.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Accent = Color(0xFF9DE3FF)
val Pill = Color.Black.copy(alpha = 0.55f)

@Composable
fun HdrTheme(amoled: Boolean, content: @Composable () -> Unit) {
    val base = if (amoled) Color.Black else Color(0xFF121212)
    val colors = darkColorScheme(
        primary = Accent, onPrimary = Color.Black,
        secondaryContainer = Color(0xFF10374B), onSecondaryContainer = Accent,
        background = base, surface = base,
        surfaceContainerLow = if (amoled) Color.Black else Color(0xFF1A1A1A),
        onBackground = Color.White, onSurface = Color.White
    )
    MaterialTheme(colorScheme = colors) {
        Surface(color = colors.background, contentColor = colors.onBackground, content = content)
    }
}
