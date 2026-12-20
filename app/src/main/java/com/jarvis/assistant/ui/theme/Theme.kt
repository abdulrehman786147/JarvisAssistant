package com.jarvis.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val JarvisColorScheme = darkColorScheme(
    primary = Color(0xFF22D3EE),
    onPrimary = Color(0xFF04212B),
    primaryContainer = Color(0xFF0E3A52),
    onPrimaryContainer = Color(0xFFA5F3FC),
    secondary = Color(0xFFA855F7),
    onSecondary = Color(0xFFF5F3FF),
    secondaryContainer = Color(0xFF2E1065),
    onSecondaryContainer = Color(0xFFDDD6FE),
    tertiary = Color(0xFFF472B6),
    background = Color(0xFF050816),
    onBackground = Color(0xFFE2E8F0),
    surface = Color(0xFF0E1830),
    onSurface = Color(0xFFE2E8F0),
    surfaceVariant = Color(0xFF16213E),
    onSurfaceVariant = Color(0xFFB6C4DA),
    outline = Color(0xFF2A3B63),
    error = Color(0xFFF87171),
    onError = Color(0xFF2A0000)
)

@Composable
fun JarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = JarvisColorScheme,
        content = content
    )
}
