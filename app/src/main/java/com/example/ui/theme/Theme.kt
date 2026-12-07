package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = NavyPrimary,
    onPrimary = Color.White,
    primaryContainer = NavyContainer,
    onPrimaryContainer = Color.White,
    secondary = TealAcoustic,
    onSecondary = Color.White,
    secondaryContainer = TealContainer,
    onSecondaryContainer = NavyDeep,
    tertiary = AmberBeacon,
    onTertiary = NavyDeep,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = NavyDeep,
    error = CrimsonSos,
    onError = Color.White,
    errorContainer = CrimsonContainer,
    onErrorContainer = CrimsonSos,
    background = AlabasterSurface,
    onBackground = InkPrimary,
    surface = SlateCard,
    onSurface = InkPrimary,
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = InkSecondary,
    outline = SlateOutline
)

private val DarkColors = darkColorScheme(
    primary = AmberBright,
    onPrimary = NavyDeep,
    primaryContainer = NavyContainer,
    onPrimaryContainer = Color.White,
    secondary = TealBright,
    onSecondary = NavyDeep,
    secondaryContainer = Color(0xFF134E4A),
    onSecondaryContainer = TealContainer,
    tertiary = AmberBeacon,
    onTertiary = NavyDeep,
    error = Color(0xFFF87171),
    onError = NavyDeep,
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2),
    background = StudentDarkBg,
    onBackground = Color.White,
    surface = StudentDarkCard,
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1E3A5F),
    onSurfaceVariant = Color(0xFFCBD5E1),
    outline = Color(0xFF334155)
)

val SightShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun SightTheme(
    highContrastStudentMode: Boolean = false,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (highContrastStudentMode || darkTheme) DarkColors else LightColors
    MaterialTheme(
        colorScheme = colorScheme,
        typography = SightTypography,
        shapes = SightShapes,
        content = content
    )
}
