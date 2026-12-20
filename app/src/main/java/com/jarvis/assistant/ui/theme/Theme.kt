package com.jarvis.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val JarvisColorScheme = darkColorScheme(
    primary = Color(0xFF00E5FF),
    onPrimary = Color(0xFF001317),
    primaryContainer = Color(0xFF00363D),
    onPrimaryContainer = Color(0xFF9EF0FF),
    secondary = Color(0xFF7DD3FC),
    onSecondary = Color(0xFF00202A),
    background = Color(0xFF0A0F14),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF111821),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF1A2430),
    onSurfaceVariant = Color(0xFFB8C7D9),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2A0000)
)

@Composable
fun JarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = JarvisColorScheme,
        content = content
    )
}
