package com.hermitech.nomados.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Ink = Color(0xFF0A1020)
val PanelBg = Color(0xFF151F33)
val PanelHigh = Color(0xFF1D2A44)
val Accent = Color(0xFF6CB6FF)
val Muted = Color(0xFFA9B6CC) // 7:1+ contrast on Ink for small text
val Good = Color(0xFF7BD88F)
val Warn = Color(0xFFFFC66D)
val Bad = Color(0xFFFF8A80)

@Composable
fun NomadTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            onPrimary = Ink,
            background = Ink,
            surface = PanelBg,
            surfaceVariant = PanelHigh,
            onBackground = Color.White,
            onSurface = Color.White,
            onSurfaceVariant = Muted,
            error = Bad
        ),
        content = content
    )
}
