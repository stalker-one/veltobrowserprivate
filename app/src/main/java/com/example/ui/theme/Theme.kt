package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.model.FontStyle
import com.example.model.ThemeStyle
import com.example.model.UiCornerStyle

private val VeltoIncognitoColorScheme = darkColorScheme(
    primary = IncognitoAccent,
    onPrimary = Color(0xFF1A0733),
    primaryContainer = Color(0xFF3B1D6E),
    onPrimaryContainer = Color(0xFFF3E8FF),
    secondary = IncognitoAccentGlow,
    onSecondary = Color(0xFF2E1065),
    secondaryContainer = Color(0xFF231942),
    onSecondaryContainer = Color(0xFFEDE9FE),
    tertiary = ShieldEmerald,
    onTertiary = Color(0xFF052E16),
    background = IncognitoBackground,
    onBackground = DarkTextPrimary,
    surface = IncognitoSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = IncognitoSurfaceElevated,
    onSurfaceVariant = IncognitoTextSecondary,
    outline = IncognitoBorder,
    outlineVariant = Color(0xFF4C3A7D),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A)
)

private fun buildLightColorScheme(style: ThemeStyle): ColorScheme {
    val primary = Color(style.primaryHex)
    val secondary = Color(style.secondaryHex)
    val primaryContainer = when (style) {
        ThemeStyle.VELTO_OCEAN -> Color(0xFFDBEAFE)
        ThemeStyle.EMERALD_CYBER -> Color(0xFFD1FAE5)
        ThemeStyle.AMETHYST_DUSK -> Color(0xFFEDE9FE)
        ThemeStyle.SUNSET_CORAL -> Color(0xFFFFE4E6)
        ThemeStyle.MONO_SLATE -> Color(0xFFE2E8F0)
        ThemeStyle.GLASS_GRADIENT -> Color(0xFFE0F2FE)
    }
    val onPrimaryContainer = when (style) {
        ThemeStyle.VELTO_OCEAN -> Color(0xFF1E3A8A)
        ThemeStyle.EMERALD_CYBER -> Color(0xFF064E3B)
        ThemeStyle.AMETHYST_DUSK -> Color(0xFF4C1D95)
        ThemeStyle.SUNSET_CORAL -> Color(0xFF881337)
        ThemeStyle.MONO_SLATE -> Color(0xFF0F172A)
        ThemeStyle.GLASS_GRADIENT -> Color(0xFF0C4A6E)
    }
    val bg = when (style) {
        ThemeStyle.SUNSET_CORAL -> Color(0xFFFFF8F8)
        ThemeStyle.EMERALD_CYBER -> Color(0xFFF2FBF7)
        ThemeStyle.AMETHYST_DUSK -> Color(0xFFF7F5FF)
        ThemeStyle.GLASS_GRADIENT -> Color(0xFFEEF6FF)
        else -> LightBackground
    }
    val surface = if (style == ThemeStyle.GLASS_GRADIENT) Color(0xEBFFFFFF) else LightSurface
    val surfaceVariant = if (style == ThemeStyle.GLASS_GRADIENT) Color(0xDCE6F0FF) else LightSurfaceVariant
    val outline = if (style == ThemeStyle.GLASS_GRADIENT) Color(0xB393C5FD) else LightBorder
    return lightColorScheme(
        primary = primary,
        onPrimary = Color.White,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = Color.White,
        secondaryContainer = primaryContainer.copy(alpha = 0.75f),
        onSecondaryContainer = onPrimaryContainer,
        tertiary = VeltoIndigo,
        onTertiary = Color.White,
        background = bg,
        onBackground = LightTextPrimary,
        surface = surface,
        onSurface = LightTextPrimary,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = LightTextSecondary,
        outline = outline,
        outlineVariant = Color(0xFFCBD5E1),
        error = DangerRose,
        onError = Color.White
    )
}

private fun buildDarkColorScheme(style: ThemeStyle): ColorScheme {
    val primary = when (style) {
        ThemeStyle.VELTO_OCEAN -> VeltoBlueLight
        ThemeStyle.EMERALD_CYBER -> EmeraldLight
        ThemeStyle.AMETHYST_DUSK -> AmethystLight
        ThemeStyle.SUNSET_CORAL -> CoralLight
        ThemeStyle.MONO_SLATE -> SkySecondary
        ThemeStyle.GLASS_GRADIENT -> GlassPrimaryLight
    }
    val secondary = Color(style.secondaryHex)
    val container = when (style) {
        ThemeStyle.VELTO_OCEAN -> Color(0xFF1E3A8A)
        ThemeStyle.EMERALD_CYBER -> Color(0xFF064E3B)
        ThemeStyle.AMETHYST_DUSK -> Color(0xFF3B1D6E)
        ThemeStyle.SUNSET_CORAL -> Color(0xFF881337)
        ThemeStyle.MONO_SLATE -> Color(0xFF1E293B)
        ThemeStyle.GLASS_GRADIENT -> Color(0xFF164E63)
    }
    val bg = when (style) {
        ThemeStyle.MONO_SLATE -> Color(0xFF05070B)
        ThemeStyle.GLASS_GRADIENT -> Color(0xFF070D1F)
        else -> DarkBackground
    }
    val surface = when (style) {
        ThemeStyle.MONO_SLATE -> Color(0xFF0B0F17)
        ThemeStyle.GLASS_GRADIENT -> Color(0xD6111B33)
        else -> DarkSurface
    }
    val surfaceVariant = if (style == ThemeStyle.GLASS_GRADIENT) Color(0xC91C2B4D) else DarkSurfaceVariant
    val outline = if (style == ThemeStyle.GLASS_GRADIENT) Color(0x8C38BDF8) else DarkBorder

    return darkColorScheme(
        primary = primary,
        onPrimary = Color.White,
        primaryContainer = container,
        onPrimaryContainer = Color(0xFFF8FAFC),
        secondary = secondary,
        onSecondary = Color(0xFF082F49),
        secondaryContainer = container.copy(alpha = 0.7f),
        onSecondaryContainer = Color(0xFFE2E8F0),
        tertiary = Color(0xFF818CF8),
        onTertiary = Color(0xFF1E1B4B),
        background = bg,
        onBackground = DarkTextPrimary,
        surface = surface,
        onSurface = DarkTextPrimary,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = DarkTextSecondary,
        outline = outline,
        outlineVariant = Color(0xFF334155),
        error = Color(0xFFF87171),
        onError = Color(0xFF450A0A)
    )
}

private fun shapesFor(cornerStyle: UiCornerStyle): Shapes = Shapes(
    extraSmall = RoundedCornerShape((cornerStyle.buttonCornerDp / 2).coerceAtLeast(3).dp),
    small = RoundedCornerShape(cornerStyle.buttonCornerDp.dp),
    medium = RoundedCornerShape(cornerStyle.cardCornerDp.dp),
    large = RoundedCornerShape((cornerStyle.cardCornerDp + 4).dp),
    extraLarge = RoundedCornerShape(cornerStyle.pillCornerDp.dp)
)

@Composable
fun VeltoBrowserTheme(
    darkTheme: Boolean,
    isIncognito: Boolean = false,
    themeStyle: ThemeStyle = ThemeStyle.VELTO_OCEAN,
    fontStyle: FontStyle = FontStyle.INTER_MODERN,
    cornerStyle: UiCornerStyle = UiCornerStyle.ROUNDED,
    content: @Composable () -> Unit
) {
    val colorScheme = remember(darkTheme, isIncognito, themeStyle) {
        when {
            isIncognito -> VeltoIncognitoColorScheme
            darkTheme -> buildDarkColorScheme(themeStyle)
            else -> buildLightColorScheme(themeStyle)
        }
    }
    val typography = remember(fontStyle) { typographyFor(fontStyle) }
    val shapes = remember(cornerStyle) { shapesFor(cornerStyle) }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        shapes = shapes,
        content = content
    )
}
