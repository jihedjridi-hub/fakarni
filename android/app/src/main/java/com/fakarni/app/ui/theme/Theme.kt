package com.fakarni.app.ui.theme

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Brand: black and yellow, like the logo. Yellow is never used for text on light
// backgrounds; in light mode it only appears as soft tints and map circles.
val Yellow = Color(0xFFF5C518)
val Ink = Color(0xFF111111)

/** Map colours for the reminder circles, picked for each theme. */
data class MapColors(val saved: Color, val savedFill: Color, val draft: Color, val draftFill: Color, val off: Color)

private val LightMap = MapColors(saved = Color(0xFFD9A400), savedFill = Yellow.copy(alpha = 0.28f),
    draft = Ink, draftFill = Yellow.copy(alpha = 0.30f), off = Color(0xFF8E8E8E))
private val DarkMap = MapColors(saved = Yellow, savedFill = Yellow.copy(alpha = 0.22f),
    draft = Color(0xFFFFF4C2), draftFill = Yellow.copy(alpha = 0.25f), off = Color(0xFF9A9A9A))

private val Light = lightColorScheme(
    primary = Color(0xFF1C1B17), onPrimary = Color(0xFFFFE27A),          // black buttons, warm yellow label
    primaryContainer = Color(0xFFFFEFB0), onPrimaryContainer = Color(0xFF3A2E00),
    secondary = Color(0xFF5C5646), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFF3C8), onSecondaryContainer = Color(0xFF3A2E00),
    tertiary = Color(0xFF7A5C00), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFF0C2), onTertiaryContainer = Color(0xFF3A2E00),
    background = Color(0xFFFAF8F2), onBackground = Color(0xFF1C1B17),
    surface = Color.White, onSurface = Color(0xFF1C1B17),
    surfaceVariant = Color(0xFFF1EDE2), onSurfaceVariant = Color(0xFF575246),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFAF8F2),
    surfaceContainer = Color(0xFFF5F2EA), surfaceContainerHigh = Color(0xFFF0ECE2), surfaceContainerHighest = Color(0xFFEAE6DB),
    outline = Color(0xFF8A8474), outlineVariant = Color(0xFFDDD8CB),
    error = Color(0xFFC62828), errorContainer = Color(0xFFFFE3E1), onErrorContainer = Color(0xFF5F0B07),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFF2C94C), onPrimary = Color(0xFF1A1500),          // softened yellow, near-black label
    primaryContainer = Color(0xFF3B3110), onPrimaryContainer = Color(0xFFFFE699),
    secondary = Color(0xFFD6CDB4), onSecondary = Color(0xFF2B261A),
    secondaryContainer = Color(0xFF3A3524), onSecondaryContainer = Color(0xFFF2E8C9),
    tertiary = Color(0xFFF2C94C), onTertiary = Color(0xFF1A1500),
    tertiaryContainer = Color(0xFF3B3110), onTertiaryContainer = Color(0xFFFFE699),
    background = Color(0xFF121212), onBackground = Color(0xFFE8E6E1),
    surface = Color(0xFF1A1A1A), onSurface = Color(0xFFE8E6E1),         // off-white text, not pure white
    surfaceVariant = Color(0xFF2A2924), onSurfaceVariant = Color(0xFFC4BFB2),
    surfaceContainerLowest = Color(0xFF0E0E0E), surfaceContainerLow = Color(0xFF171717),
    surfaceContainer = Color(0xFF1E1E1C), surfaceContainerHigh = Color(0xFF262624), surfaceContainerHighest = Color(0xFF30302D),
    outline = Color(0xFF8F8A7D), outlineVariant = Color(0xFF3D3B35),
    error = Color(0xFFFF8A80), errorContainer = Color(0xFF5F1A16), onErrorContainer = Color(0xFFFFDAD6),
)

val FakarniShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

@Composable
@ReadOnlyComposable
fun isDark(): Boolean = isSystemInDarkTheme()

@Composable
@ReadOnlyComposable
fun mapColors(): MapColors = if (isDark()) DarkMap else LightMap

@Composable
fun FakarniTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isDark()) Dark else Light,
        shapes = FakarniShapes,
        content = content,
    )
}

/** Night mode: "system" (follow the phone), "light" or "dark". Remembered across launches. */
object ThemeMode {
    private const val PREFS = "settings"
    fun get(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("theme", "system") ?: "system"

    fun apply(mode: String) = AppCompatDelegate.setDefaultNightMode(
        when (mode) {
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            "dark" -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
    )

    fun set(context: Context, mode: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("theme", mode).apply()
        apply(mode)
    }
}
