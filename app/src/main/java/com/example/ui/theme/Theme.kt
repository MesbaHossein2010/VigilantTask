package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Immutable
data class VigilSemanticColors(
    val critical: Color,
    val high: Color,
    val medium: Color,
    val low: Color,
    val success: Color,
    val alarmBanner: Color,
    val alarmAccent: Color,
    val isDark: Boolean,
)

private val LightSemanticColors = VigilSemanticColors(
    critical = PriorityCriticalLight,
    high = PriorityHighLight,
    medium = PriorityMediumLight,
    low = PriorityLowLight,
    success = TealTertiary,
    alarmBanner = Color(0xFF141A24),
    alarmAccent = SignalCoral,
    isDark = false,
)

private val DarkSemanticColors = VigilSemanticColors(
    critical = PriorityCriticalDark,
    high = PriorityHighDark,
    medium = PriorityMediumDark,
    low = PriorityLowDark,
    success = MintTeal,
    alarmBanner = Color(0xFF11161F),
    alarmAccent = SignalCoral,
    isDark = true,
)

val LocalVigilColors = staticCompositionLocalOf { LightSemanticColors }

private val VigilLightColorScheme = lightColorScheme(
    primary = NavyPrimary,
    onPrimary = NavyOnPrimary,
    primaryContainer = NavyPrimaryContainer,
    onPrimaryContainer = NavyOnPrimaryContainer,
    secondary = CoralSecondary,
    onSecondary = CoralOnSecondary,
    secondaryContainer = CoralSecondaryContainer,
    onSecondaryContainer = CoralOnSecondaryContainer,
    tertiary = TealTertiary,
    onTertiary = TealOnTertiary,
    tertiaryContainer = TealTertiaryContainer,
    onTertiaryContainer = TealOnTertiaryContainer,
    background = PaperBackground,
    onBackground = InkOnSurface,
    surface = PaperSurface,
    onSurface = InkOnSurface,
    surfaceVariant = PaperSurfaceHigh,
    onSurfaceVariant = InkOnSurfaceVariant,
    surfaceContainerLowest = PaperSurface,
    surfaceContainerLow = PaperSurfaceLow,
    surfaceContainer = PaperSurface,
    surfaceContainerHigh = PaperSurfaceHigh,
    surfaceContainerHighest = PaperSurfaceHighest,
    outline = PaperOutline,
    outlineVariant = PaperOutlineVariant,
    error = PriorityCriticalLight,
    onError = Color.White,
)

private val VigilDarkColorScheme = darkColorScheme(
    primary = SteelPrimary,
    onPrimary = SteelOnPrimary,
    primaryContainer = SteelPrimaryContainer,
    onPrimaryContainer = SteelOnPrimaryContainer,
    secondary = SignalCoral,
    onSecondary = SignalCoralOn,
    secondaryContainer = SignalCoralContainer,
    onSecondaryContainer = SignalCoralOnContainer,
    tertiary = MintTeal,
    onTertiary = MintTealOn,
    tertiaryContainer = MintTealContainer,
    onTertiaryContainer = MintTealOnContainer,
    background = ObsidianBackground,
    onBackground = IvoryOnSurface,
    surface = ObsidianSurface,
    onSurface = IvoryOnSurface,
    surfaceVariant = ObsidianSurfaceHigh,
    onSurfaceVariant = SlateOnSurfaceVariant,
    surfaceContainerLowest = ObsidianBackground,
    surfaceContainerLow = ObsidianSurfaceLow,
    surfaceContainer = ObsidianSurface,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    surfaceContainerHighest = ObsidianSurfaceHighest,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineVariant,
    error = PriorityCriticalDark,
    onError = Color(0xFF3E0006),
)

val VigilShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun VigilTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> VigilDarkColorScheme
        else -> VigilLightColorScheme
    }
    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalVigilColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = VigilTypography,
            shapes = VigilShapes,
            content = content,
        )
    }
}

object VigilThemeTokens {
    val colors: VigilSemanticColors
        @Composable get() = LocalVigilColors.current
}
