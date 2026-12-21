package com.example.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.example.data.local.AppPalette

internal object AppPalettes {

    fun colorScheme(palette: AppPalette, darkTheme: Boolean): ColorScheme = when (palette) {
        AppPalette.CLASSIC -> if (darkTheme) ClassicDark else ClassicLight
        AppPalette.OCEAN -> if (darkTheme) OceanDark else OceanLight
        AppPalette.FOREST -> if (darkTheme) ForestDark else ForestLight
        AppPalette.SUNSET -> if (darkTheme) SunsetDark else SunsetLight
        AppPalette.PLUM -> if (darkTheme) PlumDark else PlumLight
        AppPalette.MONO -> if (darkTheme) MonoDark else MonoLight
    }

    fun semanticColors(palette: AppPalette, darkTheme: Boolean): VigilSemanticColors {
        val alarmBanner = when (palette) {
            AppPalette.CLASSIC -> if (darkTheme) Color(0xFF11161F) else Color(0xFF14213D)
            AppPalette.OCEAN -> if (darkTheme) Color(0xFF0E1B28) else Color(0xFF0B4F6C)
            AppPalette.FOREST -> if (darkTheme) Color(0xFF111F19) else Color(0xFF1B4332)
            AppPalette.SUNSET -> if (darkTheme) Color(0xFF211510) else Color(0xFF4A2511)
            AppPalette.PLUM -> if (darkTheme) Color(0xFF191225) else Color(0xFF3B1E6E)
            AppPalette.MONO -> if (darkTheme) Color(0xFF14161A) else Color(0xFF171A1F)
        }
        val alarmAccent = when (palette) {
            AppPalette.CLASSIC -> SignalCoral
            AppPalette.OCEAN -> Color(0xFFFF8C61)
            AppPalette.FOREST -> Color(0xFFF4B942)
            AppPalette.SUNSET -> Color(0xFFFF7B54)
            AppPalette.PLUM -> Color(0xFFFF6B9E)
            AppPalette.MONO -> Color(0xFFFF6B4A)
        }
        return if (darkTheme) {
            VigilSemanticColors(
                critical = PriorityCriticalDark, // Unmistakable Crimson Red (#FF5A5F) in every palette
                high = PriorityHighDark,         // Distinct Warm Coral-Orange (#FF7A59)
                medium = PriorityMediumDark,     // Distinct Amber (#FFB547)
                low = Color(0xFF7B93B2),         // Calm Muted Slate-Blue (never competes with warnings)
                success = Color(0xFF34D399),     // True Emerald Green (never blue!)
                alarmBanner = alarmBanner,
                alarmAccent = alarmAccent,
                isDark = true,
            )
        } else {
            VigilSemanticColors(
                critical = PriorityCriticalLight, // Unmistakable Crimson Red (#C82828) in every palette
                high = PriorityHighLight,         // Distinct Warm Coral-Orange (#D94E28)
                medium = PriorityMediumLight,     // Distinct Amber (#C98216)
                low = Color(0xFF4A667E),          // Calm Muted Slate-Blue
                success = Color(0xFF15803D),      // True Emerald Green (never blue!)
                alarmBanner = alarmBanner,
                alarmAccent = alarmAccent,
                isDark = false,
            )
        }
    }

    // 1. Vigil Classic (signature warm paper & tactical navy / coral)
    private val ClassicLight = lightColorScheme(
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
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
    )

    private val ClassicDark = darkColorScheme(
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
        errorContainer = Color(0xFF5C1519),
        onErrorContainer = Color(0xFFFFDAD6),
    )

    // 2. Ocean Slate (cool mist & deep cobalt with warm coral accent so alerts still pop)
    private val OceanLight = lightColorScheme(
        primary = Color(0xFF0B4F6C),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFCDE9F6),
        onPrimaryContainer = Color(0xFF052B3B),
        secondary = Color(0xFFD95D39),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFFFE1D8),
        onSecondaryContainer = Color(0xFF471506),
        tertiary = Color(0xFF15803D),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFD1F2DC),
        onTertiaryContainer = Color(0xFF053318),
        background = Color(0xFFF2F6FA),
        onBackground = Color(0xFF10202C),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF10202C),
        surfaceVariant = Color(0xFFE3ECF4),
        onSurfaceVariant = Color(0xFF475B6B),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF7FAFD),
        surfaceContainer = Color(0xFFFFFFFF),
        surfaceContainerHigh = Color(0xFFE5EEF5),
        surfaceContainerHighest = Color(0xFFD8E4EE),
        outline = Color(0xFFC3D2DF),
        outlineVariant = Color(0xFFDCE6EE),
        error = PriorityCriticalLight,
        onError = Color.White,
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
    )

    private val OceanDark = darkColorScheme(
        primary = Color(0xFF7EC8F2),
        onPrimary = Color(0xFF062640),
        primaryContainer = Color(0xFF143C5E),
        onPrimaryContainer = Color(0xFFD6ECFF),
        secondary = Color(0xFFFF8C61),
        onSecondary = Color(0xFF431203),
        secondaryContainer = Color(0xFF5C2412),
        onSecondaryContainer = Color(0xFFFFDBCF),
        tertiary = Color(0xFF34D399),
        onTertiary = Color(0xFF023823),
        tertiaryContainer = Color(0xFF0C4A33),
        onTertiaryContainer = Color(0xFFBDF5DF),
        background = Color(0xFF09131C),
        onBackground = Color(0xFFEBF3FA),
        surface = Color(0xFF111E2B),
        onSurface = Color(0xFFEBF3FA),
        surfaceVariant = Color(0xFF192B3C),
        onSurfaceVariant = Color(0xFF96AEBE),
        surfaceContainerLowest = Color(0xFF09131C),
        surfaceContainerLow = Color(0xFF0D1924),
        surfaceContainer = Color(0xFF111E2B),
        surfaceContainerHigh = Color(0xFF192B3C),
        surfaceContainerHighest = Color(0xFF22374C),
        outline = Color(0xFF2D445A),
        outlineVariant = Color(0xFF1F3346),
        error = PriorityCriticalDark,
        onError = Color(0xFF3E0006),
        errorContainer = Color(0xFF5C1519),
        onErrorContainer = Color(0xFFFFDAD6),
    )

    // 3. Forest Sage (botanical pine, alabaster & warm ochre)
    private val ForestLight = lightColorScheme(
        primary = Color(0xFF1B4332),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFCDE9DA),
        onPrimaryContainer = Color(0xFF092419),
        secondary = Color(0xFFC97A16),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFFDE6C2),
        onSecondaryContainer = Color(0xFF422500),
        tertiary = Color(0xFF2D6A4F),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFD0ECDE),
        onTertiaryContainer = Color(0xFF0B2E1E),
        background = Color(0xFFF3F6F1),
        onBackground = Color(0xFF142119),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF142119),
        surfaceVariant = Color(0xFFE4ECE0),
        onSurfaceVariant = Color(0xFF4B5C50),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF7FAF5),
        surfaceContainer = Color(0xFFFFFFFF),
        surfaceContainerHigh = Color(0xFFE5EDE1),
        surfaceContainerHighest = Color(0xFFD9E3D4),
        outline = Color(0xFFC6D2C0),
        outlineVariant = Color(0xFFDDE5D8),
        error = PriorityCriticalLight,
        onError = Color.White,
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
    )

    private val ForestDark = darkColorScheme(
        primary = Color(0xFF74C69D),
        onPrimary = Color(0xFF08291A),
        primaryContainer = Color(0xFF1A4331),
        onPrimaryContainer = Color(0xFFCEF4DF),
        secondary = Color(0xFFF4B942),
        onSecondary = Color(0xFF3A2500),
        secondaryContainer = Color(0xFF52380B),
        onSecondaryContainer = Color(0xFFFFE7BA),
        tertiary = Color(0xFF52B788),
        onTertiary = Color(0xFF052B1B),
        tertiaryContainer = Color(0xFF163D2C),
        onTertiaryContainer = Color(0xFFC3F0D9),
        background = Color(0xFF0B1410),
        onBackground = Color(0xFFEBF3EE),
        surface = Color(0xFF13211B),
        onSurface = Color(0xFFEBF3EE),
        surfaceVariant = Color(0xFF1C2E26),
        onSurfaceVariant = Color(0xFF99B0A2),
        surfaceContainerLowest = Color(0xFF0B1410),
        surfaceContainerLow = Color(0xFF0F1B16),
        surfaceContainer = Color(0xFF13211B),
        surfaceContainerHigh = Color(0xFF1C2E26),
        surfaceContainerHighest = Color(0xFF253B31),
        outline = Color(0xFF31493E),
        outlineVariant = Color(0xFF22362D),
        error = PriorityCriticalDark,
        onError = Color(0xFF3E0006),
        errorContainer = Color(0xFF5C1519),
        onErrorContainer = Color(0xFFFFDAD6),
    )

    // 4. Sunset Amber (warm espresso, sand & terracotta)
    private val SunsetLight = lightColorScheme(
        primary = Color(0xFF4A2511),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFF5D8C7),
        onPrimaryContainer = Color(0xFF2C1204),
        secondary = Color(0xFFC84B24),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFFFDED4),
        onSecondaryContainer = Color(0xFF451203),
        tertiary = Color(0xFF5C7A4D),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFDCEBD4),
        onTertiaryContainer = Color(0xFF1A2B12),
        background = Color(0xFFFBF5EE),
        onBackground = Color(0xFF241710),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF241710),
        surfaceVariant = Color(0xFFF2E6DA),
        onSurfaceVariant = Color(0xFF635044),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFDF9F4),
        surfaceContainer = Color(0xFFFFFFFF),
        surfaceContainerHigh = Color(0xFFF1E6DA),
        surfaceContainerHighest = Color(0xFFE7D9CA),
        outline = Color(0xFFD8C6B6),
        outlineVariant = Color(0xFFE9DDD1),
        error = PriorityCriticalLight,
        onError = Color.White,
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
    )

    private val SunsetDark = darkColorScheme(
        primary = Color(0xFFF2B880),
        onPrimary = Color(0xFF3E1E04),
        primaryContainer = Color(0xFF52301A),
        onPrimaryContainer = Color(0xFFFFE5CC),
        secondary = Color(0xFFFF7B54),
        onSecondary = Color(0xFF3D0E02),
        secondaryContainer = Color(0xFF572213),
        onSecondaryContainer = Color(0xFFFFDBD0),
        tertiary = Color(0xFF8FB37C),
        onTertiary = Color(0xFF15290C),
        tertiaryContainer = Color(0xFF293F1E),
        onTertiaryContainer = Color(0xFFD6ECCB),
        background = Color(0xFF16100D),
        onBackground = Color(0xFFF7EFE8),
        surface = Color(0xFF221915),
        onSurface = Color(0xFFF7EFE8),
        surfaceVariant = Color(0xFF2F231E),
        onSurfaceVariant = Color(0xFFBBA698),
        surfaceContainerLowest = Color(0xFF16100D),
        surfaceContainerLow = Color(0xFF1B1411),
        surfaceContainer = Color(0xFF221915),
        surfaceContainerHigh = Color(0xFF2F231E),
        surfaceContainerHighest = Color(0xFF3B2D26),
        outline = Color(0xFF4D3C34),
        outlineVariant = Color(0xFF382A24),
        error = PriorityCriticalDark,
        onError = Color(0xFF3E0006),
        errorContainer = Color(0xFF5C1519),
        onErrorContainer = Color(0xFFFFDAD6),
    )

    // 5. Royal Plum (deep indigo plum, pearl & rose)
    private val PlumLight = lightColorScheme(
        primary = Color(0xFF3B1E6E),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFE7DCFA),
        onPrimaryContainer = Color(0xFF200A42),
        secondary = Color(0xFFC23B68),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFFFD9E5),
        onSecondaryContainer = Color(0xFF42081E),
        tertiary = Color(0xFF148F8A),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFCBF0EE),
        onTertiaryContainer = Color(0xFF033331),
        background = Color(0xFFF7F4FA),
        onBackground = Color(0xFF1D1626),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF1D1626),
        surfaceVariant = Color(0xFFECE5F3),
        onSurfaceVariant = Color(0xFF5A4E69),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFAF8FC),
        surfaceContainer = Color(0xFFFFFFFF),
        surfaceContainerHigh = Color(0xFFECE4F3),
        surfaceContainerHighest = Color(0xFFE2D8EC),
        outline = Color(0xFFD0C4DC),
        outlineVariant = Color(0xFFE5DCEB),
        error = PriorityCriticalLight,
        onError = Color.White,
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
    )

    private val PlumDark = darkColorScheme(
        primary = Color(0xFFC4B0F0),
        onPrimary = Color(0xFF27114D),
        primaryContainer = Color(0xFF3A2464),
        onPrimaryContainer = Color(0xFFECE4FF),
        secondary = Color(0xFFFF6B9E),
        onSecondary = Color(0xFF40031C),
        secondaryContainer = Color(0xFF591933),
        onSecondaryContainer = Color(0xFFFFDAE7),
        tertiary = Color(0xFF36CFC9),
        onTertiary = Color(0xFF003735),
        tertiaryContainer = Color(0xFF0C4845),
        onTertiaryContainer = Color(0xFFBDF5F2),
        background = Color(0xFF120D1A),
        onBackground = Color(0xFFF4EFFA),
        surface = Color(0xFF1C1528),
        onSurface = Color(0xFFF4EFFA),
        surfaceVariant = Color(0xFF271E36),
        onSurfaceVariant = Color(0xFFAE9FC2),
        surfaceContainerLowest = Color(0xFF120D1A),
        surfaceContainerLow = Color(0xFF171121),
        surfaceContainer = Color(0xFF1C1528),
        surfaceContainerHigh = Color(0xFF271E36),
        surfaceContainerHighest = Color(0xFF332746),
        outline = Color(0xFF433658),
        outlineVariant = Color(0xFF302442),
        error = PriorityCriticalDark,
        onError = Color(0xFF3E0006),
        errorContainer = Color(0xFF5C1519),
        onErrorContainer = Color(0xFFFFDAD6),
    )

    // 6. Mono Ink (architectural graphite, crisp silver & signal coral-red for unmistakable urgency)
    private val MonoLight = lightColorScheme(
        primary = Color(0xFF171A1F),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFE1E4E9),
        onPrimaryContainer = Color(0xFF111317),
        secondary = Color(0xFFD94E28),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFFFE1D8),
        onSecondaryContainer = Color(0xFF471203),
        tertiary = Color(0xFF15803D),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFD1F2DC),
        onTertiaryContainer = Color(0xFF053318),
        background = Color(0xFFF4F5F6),
        onBackground = Color(0xFF141619),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF141619),
        surfaceVariant = Color(0xFFE8EAED),
        onSurfaceVariant = Color(0xFF51565E),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF8F9FA),
        surfaceContainer = Color(0xFFFFFFFF),
        surfaceContainerHigh = Color(0xFFE9EBEE),
        surfaceContainerHighest = Color(0xFFDFE2E6),
        outline = Color(0xFFC8CCD2),
        outlineVariant = Color(0xFFE0E2E6),
        error = PriorityCriticalLight,
        onError = Color.White,
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
    )

    private val MonoDark = darkColorScheme(
        primary = Color(0xFFE2E7EE),
        onPrimary = Color(0xFF121519),
        primaryContainer = Color(0xFF2C313A),
        onPrimaryContainer = Color(0xFFEDF1F6),
        secondary = Color(0xFFFF6B4A),
        onSecondary = Color(0xFF3A0C02),
        secondaryContainer = Color(0xFF531E12),
        onSecondaryContainer = Color(0xFFFFDAD0),
        tertiary = Color(0xFF34D399),
        onTertiary = Color(0xFF023823),
        tertiaryContainer = Color(0xFF0C4A33),
        onTertiaryContainer = Color(0xFFBDF5DF),
        background = Color(0xFF0D0E10),
        onBackground = Color(0xFFF0F2F5),
        surface = Color(0xFF17191D),
        onSurface = Color(0xFFF0F2F5),
        surfaceVariant = Color(0xFF21242A),
        onSurfaceVariant = Color(0xFF9CA3AF),
        surfaceContainerLowest = Color(0xFF0D0E10),
        surfaceContainerLow = Color(0xFF121417),
        surfaceContainer = Color(0xFF17191D),
        surfaceContainerHigh = Color(0xFF21242A),
        surfaceContainerHighest = Color(0xFF2B2F37),
        outline = Color(0xFF393E48),
        outlineVariant = Color(0xFF292D35),
        error = PriorityCriticalDark,
        onError = Color(0xFF3E0006),
        errorContainer = Color(0xFF5C1519),
        onErrorContainer = Color(0xFFFFDAD6),
    )
}
