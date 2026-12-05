package ru.svoytil.agent

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Фирменный синий «Свой тыл». */
val BrandBlue = Color(0xFF2574A6)

/** Светлая палитра без розово-фиолетовых оттенков Material3 по умолчанию. */
private val LightColors = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE7E8),
    onPrimaryContainer = Color(0xFF1C1B1F),
    secondary = Color(0xFF3E6D8C),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5E4EC),
    onSecondaryContainer = Color(0xFF0D2B3E),
    tertiary = Color(0xFF3E6D8C),
    onTertiary = Color.White,
    background = Color(0xFFF6F7F9),
    onBackground = Color(0xFF1C1B1F),
    surface = Color.White,
    onSurface = Color(0xFF1C1B1F),
    surfaceVariant = Color(0xFFEAEEF1),
    onSurfaceVariant = Color(0xFF44474E),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF6F7F9),
    surfaceContainer = Color(0xFFF0F2F4),
    surfaceContainerHigh = Color(0xFFEAEDF0),
    surfaceContainerHighest = Color(0xFFE4E7EA),
    outline = Color(0xFF74777F),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = LightColors, content = content)
}
