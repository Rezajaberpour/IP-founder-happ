package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = CyanElectric,
    onPrimary = AbyssBackground,
    primaryContainer = CyanMuted,
    onPrimaryContainer = CyanElectric,
    secondary = EmeraldSignal,
    onSecondary = AbyssBackground,
    secondaryContainer = EmeraldMuted,
    onSecondaryContainer = EmeraldSignal,
    tertiary = VioletProtocol,
    onTertiary = AbyssBackground,
    background = AbyssBackground,
    onBackground = TextPrimaryDark,
    surface = ObsidianSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainer = ObsidianSurface,
    surfaceContainerHigh = ObsidianSurfaceVariant,
    surfaceContainerHighest = ObsidianElevated,
    outline = SlateBorder,
    outlineVariant = SlateBorder.copy(alpha = 0.6f),
    error = CoralBlocked,
    onError = AbyssBackground,
    errorContainer = CoralMuted,
    onErrorContainer = CoralBlocked
)

private val LightColorScheme = lightColorScheme(
    primary = CyanDeep,
    onPrimary = DaylightSurface,
    primaryContainer = CyanDeep.copy(alpha = 0.12f),
    onPrimaryContainer = CyanDeep,
    secondary = EmeraldDeep,
    onSecondary = DaylightSurface,
    secondaryContainer = EmeraldDeep.copy(alpha = 0.12f),
    onSecondaryContainer = EmeraldDeep,
    tertiary = VioletProtocol,
    background = DaylightBackground,
    onBackground = TextPrimaryLight,
    surface = DaylightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = DaylightSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    outline = TextSecondaryLight.copy(alpha = 0.35f),
    error = CoralBlocked
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun IpFounderTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
