package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.data.local.AppPalette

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

private val DefaultLightSemanticColors = AppPalettes.semanticColors(AppPalette.CLASSIC, darkTheme = false)

val LocalVigilColors = staticCompositionLocalOf { DefaultLightSemanticColors }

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
    appPalette: AppPalette = AppPalette.CLASSIC,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        AppPalettes.colorScheme(appPalette, darkTheme)
    }
    val semanticColors = AppPalettes.semanticColors(appPalette, darkTheme)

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
