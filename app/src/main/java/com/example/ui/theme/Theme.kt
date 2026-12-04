package com.example.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import com.example.data.preferences.AccentPalette
import com.example.data.preferences.ThemeMode

private val LightColorScheme = lightColorScheme(
    primary = InkPrimary,
    onPrimary = InkOnPrimary,
    primaryContainer = InkPrimaryContainer,
    onPrimaryContainer = InkOnPrimaryContainer,
    secondary = TealAccent,
    onSecondary = TealOnSecondary,
    secondaryContainer = TealContainer,
    onSecondaryContainer = TealOnContainer,
    tertiary = AmberTertiary,
    onTertiary = InkOnPrimary,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = AmberOnContainer,
    background = PaperBackground,
    onBackground = InkText,
    surface = PaperSurface,
    onSurface = InkText,
    surfaceVariant = PaperSurfaceVariant,
    onSurfaceVariant = InkTextMuted,
    surfaceContainerLowest = PaperSurfaceLowest,
    surfaceContainerLow = PaperSurfaceLow,
    surfaceContainer = PaperSurfaceContainer,
    surfaceContainerHigh = PaperSurfaceContainerHigh,
    surfaceContainerHighest = PaperSurfaceVariant,
    outline = HairlineOutline,
    outlineVariant = HairlineOutlineVariant,
    error = ErrorRed,
    errorContainer = ErrorContainerLight
)

private val DarkColorScheme = darkColorScheme(
    primary = SkyPrimary,
    onPrimary = SkyOnPrimary,
    primaryContainer = SkyPrimaryContainer,
    onPrimaryContainer = SkyOnPrimaryContainer,
    secondary = MintSecondary,
    onSecondary = MintOnSecondary,
    secondaryContainer = MintContainer,
    onSecondaryContainer = MintOnContainer,
    tertiary = AmberDarkTertiary,
    onTertiary = SkyOnPrimary,
    tertiaryContainer = AmberDarkContainer,
    onTertiaryContainer = AmberDarkOnContainer,
    background = ObsidianBackground,
    onBackground = ObsidianText,
    surface = ObsidianSurface,
    onSurface = ObsidianText,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = ObsidianTextMuted,
    surfaceContainerLowest = ObsidianSurfaceLowest,
    surfaceContainerLow = ObsidianSurfaceLow,
    surfaceContainer = ObsidianSurfaceContainer,
    surfaceContainerHigh = ObsidianSurfaceContainerHigh,
    surfaceContainerHighest = ObsidianSurfaceVariant,
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineVariant,
    error = ErrorDarkRed,
    errorContainer = ErrorContainerDark
)

private val AmoledColorScheme = darkColorScheme(
    primary = SkyPrimary,
    onPrimary = SkyOnPrimary,
    primaryContainer = SkyPrimaryContainer,
    onPrimaryContainer = SkyOnPrimaryContainer,
    secondary = MintSecondary,
    onSecondary = MintOnSecondary,
    secondaryContainer = MintContainer,
    onSecondaryContainer = MintOnContainer,
    tertiary = AmberDarkTertiary,
    onTertiary = SkyOnPrimary,
    tertiaryContainer = AmberDarkContainer,
    onTertiaryContainer = AmberDarkOnContainer,
    background = AmoledBackground,
    onBackground = AmoledText,
    surface = AmoledSurface,
    onSurface = AmoledText,
    surfaceVariant = AmoledSurfaceVariant,
    onSurfaceVariant = AmoledTextMuted,
    surfaceContainerLowest = AmoledSurfaceLowest,
    surfaceContainerLow = AmoledSurfaceLow,
    surfaceContainer = AmoledSurfaceContainer,
    surfaceContainerHigh = AmoledSurfaceContainerHigh,
    surfaceContainerHighest = AmoledSurfaceVariant,
    surfaceTint = Color.Transparent,
    outline = AmoledOutline,
    outlineVariant = AmoledOutlineVariant,
    error = ErrorDarkRed,
    errorContainer = ErrorContainerDark
)

private fun applyAmoledSurfaces(base: ColorScheme): ColorScheme = base.copy(
    background = AmoledBackground,
    onBackground = AmoledText,
    surface = AmoledSurface,
    onSurface = AmoledText,
    surfaceVariant = AmoledSurfaceVariant,
    onSurfaceVariant = AmoledTextMuted,
    surfaceContainerLowest = AmoledSurfaceLowest,
    surfaceContainerLow = AmoledSurfaceLow,
    surfaceContainer = AmoledSurfaceContainer,
    surfaceContainerHigh = AmoledSurfaceContainerHigh,
    surfaceContainerHighest = AmoledSurfaceVariant,
    surfaceTint = Color.Transparent,
    outline = AmoledOutline,
    outlineVariant = AmoledOutlineVariant,
    scrim = Color.Black
)

private fun applyAccentPalette(
    base: ColorScheme,
    palette: AccentPalette,
    darkTheme: Boolean,
    customAccentColorArgb: Long = 0xFF4CAF50L
): ColorScheme {
    return when (palette) {
        AccentPalette.MONET_DYNAMIC, AccentPalette.INDIGO -> base
        AccentPalette.TEAL -> if (darkTheme) {
            base.copy(
                primary = Color(0xFF5EEAD4),
                onPrimary = Color(0xFF003731),
                primaryContainer = Color(0xFF0F5C54),
                onPrimaryContainer = Color(0xFFCCFBF1),
                secondary = Color(0xFF93C5FD),
                onSecondary = Color(0xFF0A2447),
                secondaryContainer = Color(0xFF1E3A63),
                onSecondaryContainer = Color(0xFFD8E6FF)
            )
        } else {
            base.copy(
                primary = Color(0xFF0F766E),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFCCFBF1),
                onPrimaryContainer = Color(0xFF042F2E),
                secondary = Color(0xFF1A4B8C),
                onSecondary = Color(0xFFFFFFFF),
                secondaryContainer = Color(0xFFD8E6FF),
                onSecondaryContainer = Color(0xFF0A2447)
            )
        }
        AccentPalette.ROSE -> if (darkTheme) {
            base.copy(
                primary = Color(0xFFFDA4AF),
                onPrimary = Color(0xFF4C0519),
                primaryContainer = Color(0xFF881337),
                onPrimaryContainer = Color(0xFFFFE4E6),
                secondary = Color(0xFFFDBA74),
                onSecondary = Color(0xFF431407),
                secondaryContainer = Color(0xFF7C2D12),
                onSecondaryContainer = Color(0xFFFFEDD5)
            )
        } else {
            base.copy(
                primary = Color(0xFFBE123C),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFFFE4E6),
                onPrimaryContainer = Color(0xFF4C0519),
                secondary = Color(0xFFC2410C),
                onSecondary = Color(0xFFFFFFFF),
                secondaryContainer = Color(0xFFFFEDD5),
                onSecondaryContainer = Color(0xFF431407)
            )
        }
        AccentPalette.AMBER -> if (darkTheme) {
            base.copy(
                primary = Color(0xFFFCD34D),
                onPrimary = Color(0xFF422006),
                primaryContainer = Color(0xFF78350F),
                onPrimaryContainer = Color(0xFFFEF3C7),
                secondary = Color(0xFF5EEAD4),
                onSecondary = Color(0xFF042F2E),
                secondaryContainer = Color(0xFF115E59),
                onSecondaryContainer = Color(0xFFCCFBF1)
            )
        } else {
            base.copy(
                primary = Color(0xFFB45309),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFFEF3C7),
                onPrimaryContainer = Color(0xFF451A03),
                secondary = Color(0xFF0F766E),
                onSecondary = Color(0xFFFFFFFF),
                secondaryContainer = Color(0xFFCCFBF1),
                onSecondaryContainer = Color(0xFF042F2E)
            )
        }
        AccentPalette.CUSTOM -> {
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(customAccentColorArgb.toInt(), hsl)
            val hue = hsl[0]
            val sat = hsl[1].coerceIn(0.35f, 0.85f)
            if (darkTheme) {
                val primaryColor = Color(ColorUtils.HSLToColor(floatArrayOf(hue, sat, 0.72f)))
                val onPrimaryColor = Color(ColorUtils.HSLToColor(floatArrayOf(hue, sat, 0.14f)))
                val containerColor = Color(ColorUtils.HSLToColor(floatArrayOf(hue, sat * 0.85f, 0.24f)))
                val onContainerColor = Color(ColorUtils.HSLToColor(floatArrayOf(hue, sat, 0.90f)))
                base.copy(
                    primary = primaryColor,
                    onPrimary = onPrimaryColor,
                    primaryContainer = containerColor,
                    onPrimaryContainer = onContainerColor
                )
            } else {
                val primaryColor = Color(ColorUtils.HSLToColor(floatArrayOf(hue, sat, 0.36f)))
                val containerColor = Color(ColorUtils.HSLToColor(floatArrayOf(hue, sat * 0.85f, 0.90f)))
                val onContainerColor = Color(ColorUtils.HSLToColor(floatArrayOf(hue, sat, 0.14f)))
                base.copy(
                    primary = primaryColor,
                    onPrimary = Color.White,
                    primaryContainer = containerColor,
                    onPrimaryContainer = onContainerColor
                )
            }
        }
    }
}

val EdgeDocShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun EdgeDocTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    dynamicColor: Boolean = true,
    accentPalette: AccentPalette = AccentPalette.MONET_DYNAMIC,
    customAccentColorArgb: Long = 0xFF4CAF50L,
    animationsEnabled: Boolean = true,
    reducedMotion: Boolean = false,
    content: @Composable () -> Unit
) {
    val isDarkAppearance = themeMode != ThemeMode.LIGHT
    val isAmoled = themeMode == ThemeMode.AMOLED

    val useDynamic = dynamicColor &&
        accentPalette == AccentPalette.MONET_DYNAMIC &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val colorScheme = when {
        useDynamic -> {
            val context = LocalContext.current
            val dynamicScheme = if (isDarkAppearance) {
                dynamicDarkColorScheme(context)
            } else {
                dynamicLightColorScheme(context)
            }
            if (isAmoled) applyAmoledSurfaces(dynamicScheme) else dynamicScheme
        }
        else -> {
            val base = when (themeMode) {
                ThemeMode.LIGHT -> LightColorScheme
                ThemeMode.DARK -> DarkColorScheme
                ThemeMode.AMOLED -> AmoledColorScheme
            }
            applyAccentPalette(base, accentPalette, isDarkAppearance, customAccentColorArgb)
        }
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !isDarkAppearance
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !isDarkAppearance
            }
        }
    }

    val effectiveReduceMotion = isReducedMotionEffective(
        animationsEnabled = animationsEnabled,
        userReducedMotion = reducedMotion
    )

    CompositionLocalProvider(LocalReduceMotion provides effectiveReduceMotion) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = EdgeDocTypography,
            shapes = EdgeDocShapes,
            content = content
        )
    }
}
