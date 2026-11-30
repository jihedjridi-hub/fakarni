package com.fakarni.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Brand: a deep blue for "your place" and a warm coral for saved reminders.
val Brand = Color(0xFF2563EB)
val Coral = Color(0xFFFF6B4A)

private val Light = lightColorScheme(
    primary = Brand, onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE6FF), onPrimaryContainer = Color(0xFF0A2A6B),
    secondary = Color(0xFF4B5C7A), secondaryContainer = Color(0xFFE3E9F5),
    tertiary = Coral, onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE1D9), onTertiaryContainer = Color(0xFF5C1A0B),
    background = Color(0xFFF7F8FC), surface = Color.White,
    surfaceVariant = Color(0xFFEEF1F7), onSurfaceVariant = Color(0xFF5A6273),
    surfaceContainerLow = Color(0xFFF7F8FC), surfaceContainer = Color(0xFFF2F4F9),
    surfaceContainerHigh = Color(0xFFEDF0F6),
    error = Color(0xFFD32F2F), errorContainer = Color(0xFFFFE3E1), onErrorContainer = Color(0xFF5F0B07),
    outlineVariant = Color(0xFFDCE0E8),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF9DB8FF), onPrimary = Color(0xFF0A2A6B),
    primaryContainer = Color(0xFF1C3F94), onPrimaryContainer = Color(0xFFDCE6FF),
    tertiary = Color(0xFFFF9A80), tertiaryContainer = Color(0xFF7A2A17), onTertiaryContainer = Color(0xFFFFE1D9),
    background = Color(0xFF0F1217), surface = Color(0xFF161A21),
    surfaceVariant = Color(0xFF232833), onSurfaceVariant = Color(0xFFB4BBC9),
    surfaceContainer = Color(0xFF1B2028), surfaceContainerHigh = Color(0xFF222833),
    errorContainer = Color(0xFF5F1A16),
)

val FakarniShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

@Composable
fun FakarniTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        shapes = FakarniShapes,
        content = content,
    )
}
