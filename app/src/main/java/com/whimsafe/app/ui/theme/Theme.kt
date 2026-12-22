// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF0891B2),            // Deep Cyan
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFFAFE),   // Soft Cyan
    onPrimaryContainer = Color(0xFF0A1628),
    secondary = Color(0xFF0B1F3F),          // Deep Blue
    error = CoralDanger,
    background = SlateSurface,              // Brushed Silver
    surface = SlateCard,
    onBackground = SlateTextPrimary,
    onSurface = SlateTextPrimary,
    surfaceVariant = Color(0xFFE2E8F0),     // Silver surface
    onSurfaceVariant = SlateTextMuted
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF22D3EE),            // Electric Cyan
    onPrimary = Color(0xFF0A1628),
    primaryContainer = Color(0xFF13325E),   // Deep Blue container
    onPrimaryContainer = Color(0xFFCFFAFE),
    secondary = Color(0xFFCBD5E1),          // Brushed Silver
    error = Color(0xFFFB7185),
    background = DarkBackground,
    surface = DarkSurface,
    onBackground = Color(0xFFF1F5F9),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = DarkCard,
    onSurfaceVariant = Color(0xFFCBD5E1)    // Silver muted text
)

@Composable
fun WhimSafeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = WhimSafeTypography,
        content = content
    )
}
