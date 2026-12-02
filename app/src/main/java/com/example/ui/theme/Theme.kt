package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val VeltoLightColorScheme = lightColorScheme(
    primary = VeltoBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = VeltoCyan,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCFFAFE),
    onSecondaryContainer = Color(0xFF164E63),
    tertiary = VeltoIndigo,
    onTertiary = Color.White,
    background = LightBackground,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    outline = LightBorder,
    outlineVariant = Color(0xFFCBD5E1),
    error = DangerRose,
    onError = Color.White
)

private val VeltoDarkColorScheme = darkColorScheme(
    primary = VeltoBlueLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF1E3A8A),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = VeltoCyanBright,
    onSecondary = Color(0xFF083344),
    secondaryContainer = Color(0xFF164E63),
    onSecondaryContainer = Color(0xFFCFFAFE),
    tertiary = Color(0xFF818CF8),
    onTertiary = Color(0xFF1E1B4B),
    background = DarkBackground,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkTextSecondary,
    outline = DarkBorder,
    outlineVariant = Color(0xFF334155),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A)
)

private val VeltoIncognitoColorScheme = darkColorScheme(
    primary = IncognitoAccent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3B1D6E),
    onPrimaryContainer = Color(0xFFF3E8FF),
    secondary = VeltoCyanBright,
    onSecondary = Color(0xFF083344),
    secondaryContainer = Color(0xFF1E1B4B),
    onSecondaryContainer = Color(0xFFE0E7FF),
    tertiary = Color(0xFFC084FC),
    onTertiary = Color(0xFF2E1065),
    background = IncognitoBackground,
    onBackground = DarkTextPrimary,
    surface = IncognitoSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = IncognitoSurfaceElevated,
    onSurfaceVariant = Color(0xFFC4B5FD),
    outline = IncognitoBorder,
    outlineVariant = Color(0xFF3D3768),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A)
)

@Composable
fun VeltoBrowserTheme(
    darkTheme: Boolean,
    isIncognito: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        isIncognito -> VeltoIncognitoColorScheme
        darkTheme -> VeltoDarkColorScheme
        else -> VeltoLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = VeltoTypography,
        content = content
    )
}
