package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun MyApplicationTheme(
    content: @Composable () -> Unit
) {
    val colorScheme = darkColorScheme(
        primary = KeyGlowBlue,
        onPrimary = Color.White,
        secondary = KeyCallGreen,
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
