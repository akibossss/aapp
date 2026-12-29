package com.streamline.iptv.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Colors = darkColorScheme(
    primary = Color(0xFFFFB547),
    onPrimary = Color(0xFF2A1800),
    secondaryContainer = Color(0xFF33405F),
    onSecondaryContainer = Color(0xFFF1F4FF),
    background = Color(0xFF0C1220),
    onBackground = Color(0xFFE8ECF6),
    surface = Color(0xFF0C1220),
    onSurface = Color(0xFFE8ECF6),
    surfaceVariant = Color(0xFF18223A),
    onSurfaceVariant = Color(0xFFA9B4CC),
    surfaceContainer = Color(0xFF121A2D),
)

@Composable
fun StreamlineTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = Colors, content = content)
