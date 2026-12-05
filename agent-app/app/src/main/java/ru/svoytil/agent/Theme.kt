package ru.svoytil.agent

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** Фирменный синий «Свой тыл». */
val BrandBlue = Color(0xFF2574A6)

/** Настройка темы (переживает перезапуск). */
object ThemePrefs {
    private const val PREFS = "app_prefs"
    private const val KEY_DARK = "dark_theme"

    fun isDark(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_DARK, false)

    fun setDark(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_DARK, value).apply()
    }
}

/** Реактивное состояние темы (обновляет всё приложение при переключении). */
object ThemeState {
    var dark by mutableStateOf(false)
}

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

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9CC7E4),
    onPrimary = Color(0xFF0D2B3E),
    primaryContainer = Color(0xFF15516F),
    onPrimaryContainer = Color(0xFFDCE7E8),
    secondary = Color(0xFFA5C8DD),
    onSecondary = Color(0xFF0D2B3E),
    secondaryContainer = Color(0xFF2A4A5E),
    onSecondaryContainer = Color(0xFFD5E4EC),
    tertiary = Color(0xFFA5C8DD),
    onTertiary = Color(0xFF0D2B3E),
    background = Color(0xFF121214),
    onBackground = Color(0xFFE6E1E5),
    surface = Color(0xFF1C1B1F),
    onSurface = Color(0xFFE6E1E5),
    surfaceVariant = Color(0xFF2A2733),
    onSurfaceVariant = Color(0xFFC9C4CC),
    surfaceContainerLowest = Color(0xFF0E0E10),
    surfaceContainerLow = Color(0xFF1C1B1F),
    surfaceContainer = Color(0xFF24222A),
    surfaceContainerHigh = Color(0xFF2A2733),
    surfaceContainerHighest = Color(0xFF35323E),
    outline = Color(0xFF938F99),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (ThemeState.dark) DarkColors else LightColors, content = content)
}
