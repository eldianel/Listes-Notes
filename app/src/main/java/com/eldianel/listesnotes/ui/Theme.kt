package com.eldianel.listesnotes.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.eldianel.listesnotes.settings.Settings

val LocalSettings = compositionLocalOf { Settings() }

private val Light = lightColorScheme(
    primary = Color(0xFF1F6F78), onPrimary = Color.White,
    primaryContainer = Color(0xFFCFE6E8), onPrimaryContainer = Color(0xFF0B3A40),
    secondaryContainer = Color(0xFFDDE7E8), onSecondaryContainer = Color(0xFF1B2A2C),
    background = Color(0xFFF1F4F4), onBackground = Color(0xFF182022),
    surface = Color(0xFFF1F4F4), onSurface = Color(0xFF182022),
    surfaceVariant = Color(0xFFE0E7E8), onSurfaceVariant = Color(0xFF4C5A5D),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFFAFCFC), surfaceContainerHigh = Color(0xFFFAFCFC),
    surfaceContainerHighest = Color(0xFFE6ECEC),
    outline = Color(0xFF76868A), outlineVariant = Color(0xFFCBD5D7), error = Color(0xFFB3261E),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF7CC7CF), onPrimary = Color(0xFF06343A),
    primaryContainer = Color(0xFF1D5860), onPrimaryContainer = Color(0xFFD3F1F4),
    secondaryContainer = Color(0xFF2B3D40), onSecondaryContainer = Color(0xFFD9E6E8),
    background = Color(0xFF101617), onBackground = Color(0xFFE2E9EA),
    surface = Color(0xFF101617), onSurface = Color(0xFFE2E9EA),
    surfaceVariant = Color(0xFF283335), onSurfaceVariant = Color(0xFFAEBCBF),
    surfaceContainerLowest = Color(0xFF0C1112), surfaceContainerLow = Color(0xFF1A2224),
    surfaceContainer = Color(0xFF1D2628), surfaceContainerHigh = Color(0xFF222C2E),
    surfaceContainerHighest = Color(0xFF2C383A),
    outline = Color(0xFF839397), outlineVariant = Color(0xFF374548), error = Color(0xFFF2B8B5),
)

@Composable
fun isDark(settings: Settings) = settings.dark ?: isSystemInDarkTheme()

@Composable
fun AppTheme(settings: Settings, content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isDark(settings)) Dark else Light, content = content)

/** Noir ou blanc, selon ce qui se lit le mieux sur [background]. */
fun readableOn(background: Color): Color {
    val l = background.luminance()
    return if ((l + 0.05f) / 0.06f > 1.05f / (l + 0.05f)) Color(0xFF14191A) else Color.White
}
