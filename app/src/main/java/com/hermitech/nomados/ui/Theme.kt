package com.hermitech.nomados.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Cyberpunk palette: deep navy surfaces with high-contrast cyan and magenta signals.
val Ink = Color(0xFF070A12)
val PanelBg = Color(0xFF101827)
val PanelHigh = Color(0xFF1A2940)
val Accent = Color(0xFF58E6FF)
val NeonPink = Color(0xFFFF4FD8)
val Muted = Color(0xFFB8C7DA)
val Good = Color(0xFF8CFFB0)
val Warn = Color(0xFFFFD166)
val Bad = Color(0xFFFF7B8B)

@Composable
fun NomadTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            onPrimary = Ink,
            secondary = NeonPink,
            onSecondary = Ink,
            tertiary = Good,
            background = Ink,
            surface = PanelBg,
            surfaceVariant = PanelHigh,
            onBackground = Color(0xFFF5F8FF),
            onSurface = Color(0xFFF5F8FF),
            onSurfaceVariant = Muted,
            error = Bad
        ),
        content = content
    )
}
