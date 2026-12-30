package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.example.model.S40ThemePreset

@Composable
fun MyApplicationTheme(
    activeTheme: S40ThemePreset = S40ThemePreset.NOKIA_BLUE,
    content: @Composable () -> Unit
) {
    val colorScheme = darkColorScheme(
        primary = activeTheme.accent,
        onPrimary = Color.White,
        secondary = activeTheme.highlightTop,
        background = StudioBackdropBottom,
        surface = StudioBackdropTop,
        onBackground = Color.White,
        onSurface = Color.White
    )
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
