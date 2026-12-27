/*
    LibrePods - AirPods liberated from Apple’s ecosystem
    Copyright (C) 2025 LibrePods contributors

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>.
*/

package me.kavishdevar.librepods.presentation.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.materialkolor.material3.rememberDynamicColorScheme
import dev.chrisbanes.haze.HazePerformanceMode
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.LocalHazePerformanceMode
import dev.chrisbanes.haze.blur.HazeBlurDefaults
import dev.chrisbanes.haze.blur.LocalHazeBlurStyle
import dev.chrisbanes.haze.blur.materials.HazeMaterials
import dev.chrisbanes.haze.glass.GlassAccessibilitySettings
import dev.chrisbanes.haze.glass.LocalGlassAccessibilitySettings
import me.kavishdevar.librepods.data.app.AccessibilitySettings
import me.kavishdevar.librepods.data.app.ColorStyle
import me.kavishdevar.librepods.data.app.Design
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.data.app.FontFamilyOption
import me.kavishdevar.librepods.data.app.FontSettings
import me.kavishdevar.librepods.data.app.IconStyle
import me.kavishdevar.librepods.data.app.LibrePodsHazeBlurStyle
import me.kavishdevar.librepods.presentation.design.typography.InterTypography
import me.kavishdevar.librepods.presentation.design.typography.RobotoFlexExpressiveTypography
import me.kavishdevar.librepods.presentation.design.typography.RobotoFlexTypography
import me.kavishdevar.librepods.presentation.icons.AppleIcons
import me.kavishdevar.librepods.presentation.icons.LocalIcons
import me.kavishdevar.librepods.presentation.icons.MaterialIcons

val ColorScheme.sectionHeader: Color
    get() = onBackground.copy(alpha = 0.6f)

internal val AppleDarkColorScheme = darkColorScheme(
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF000000),
    surfaceContainer = Color(0xFF000000),
    onSurface = Color(0xFFFFFFFF),
    surfaceDim = Color(0x40888888),
    primary = Color(0xFF0091FF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF003258),
    onPrimaryContainer = Color(0xFFB3D9FF),
    secondaryContainer = Color(0xFF366AA8),
    onSecondaryContainer = Color(0xFFF2F0E8),
    tertiary = Color(0xFFEA7B00),
    scrim = Color(0x8C000000),
    surfaceContainerLow = Color(0xFF2C2C2E),
    surfaceContainerHigh = Color(0xFF1C1C1E),
    surfaceContainerHighest = Color(0xFF545454)
)

private val AppleLightColorScheme = lightColorScheme(
    background = Color(0xFFF2F2F7),
    onBackground = Color(0xFF000000),
    surface = Color(0xFFF2F2F7),
    surfaceContainer = Color(0xFFF2F2F7),
    onSurface = Color(0xFF000000),
    surfaceDim = Color(0x40D9D9D9),
    primary = Color(0xFF0088FF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB3D9FF),
    onPrimaryContainer = Color(0xFF003258),
    secondaryContainer = Color(0xFF6BC0FF),
    onSecondaryContainer = Color(0xFF183B56),
    tertiary = Color(0xFFEA7B00),
    scrim = Color(0xD9F2F2F7),
    surfaceContainerLow = Color(0xFFE7E7E7),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFF8D8D8D)
)

// Tonal palettes generated from the brand blue (0xFF007AFF) with the "vibrant" Material variant
private val DefaultDarkColorScheme = darkColorScheme(
    primary = Color(0xFFADC6FF),
    onPrimary = Color(0xFF002E69),
    primaryContainer = Color(0xFF004493),
    onPrimaryContainer = Color(0xFFD8E2FF),
    inversePrimary = Color(0xFF005BC1),
    secondary = Color(0xFFC1C4EB),
    onSecondary = Color(0xFF2A2E4D),
    secondaryContainer = Color(0xFF414465),
    onSecondaryContainer = Color(0xFFDFE0FF),
    tertiary = Color(0xFFCBBFF8),
    onTertiary = Color(0xFF332958),
    tertiaryContainer = Color(0xFF4A4070),
    onTertiaryContainer = Color(0xFFE7DEFF),
    background = Color(0xFF0F131C),
    onBackground = Color(0xFFDFE2EF),
    surface = Color(0xFF0F131C),
    onSurface = Color(0xFFDFE2EF),
    surfaceVariant = Color(0xFF424753),
    onSurfaceVariant = Color(0xFFC2C6D6),
    surfaceTint = Color(0xFFADC6FF),
    inverseSurface = Color(0xFFDFE2EF),
    inverseOnSurface = Color(0xFF2C303A),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF8C909F),
    outlineVariant = Color(0xFF424753),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF353943),
    surfaceContainer = Color(0xFF1C2029),
    surfaceContainerHigh = Color(0xFF262A33),
    surfaceContainerHighest = Color(0xFF31353F),
    surfaceContainerLow = Color(0xFF181C25),
    surfaceContainerLowest = Color(0xFF0A0E17),
    surfaceDim = Color(0xFF0F131C),
    primaryFixed = Color(0xFFD8E2FF),
    primaryFixedDim = Color(0xFFADC6FF),
    onPrimaryFixed = Color(0xFF001A41),
    onPrimaryFixedVariant = Color(0xFF004493),
    secondaryFixed = Color(0xFFDFE0FF),
    secondaryFixedDim = Color(0xFFC1C4EB),
    onSecondaryFixed = Color(0xFF151937),
    onSecondaryFixedVariant = Color(0xFF414465),
    tertiaryFixed = Color(0xFFE7DEFF),
    tertiaryFixedDim = Color(0xFFCBBFF8),
    onTertiaryFixed = Color(0xFF1E1341),
    onTertiaryFixedVariant = Color(0xFF4A4070)
)

private val DefaultLightColorScheme = lightColorScheme(
    primary = Color(0xFF005BC1),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD8E2FF),
    onPrimaryContainer = Color(0xFF004493),
    inversePrimary = Color(0xFFADC6FF),
    secondary = Color(0xFF595C7E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDFE0FF),
    onSecondaryContainer = Color(0xFF414465),
    tertiary = Color(0xFF625789),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE7DEFF),
    onTertiaryContainer = Color(0xFF4A4070),
    background = Color(0xFFF9F9FF),
    onBackground = Color(0xFF181C25),
    surface = Color(0xFFF9F9FF),
    onSurface = Color(0xFF181C25),
    surfaceVariant = Color(0xFFDEE2F2),
    onSurfaceVariant = Color(0xFF424753),
    surfaceTint = Color(0xFF005BC1),
    inverseSurface = Color(0xFF2C303A),
    inverseOnSurface = Color(0xFFEEF0FD),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF93000A),
    outline = Color(0xFF727785),
    outlineVariant = Color(0xFFC2C6D6),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFF9F9FF),
    surfaceContainer = Color(0xFFEBEDFA),
    surfaceContainerHigh = Color(0xFFE5E8F5),
    surfaceContainerHighest = Color(0xFFDFE2EF),
    surfaceContainerLow = Color(0xFFF1F3FF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFD7D9E6),
    primaryFixed = Color(0xFFD8E2FF),
    primaryFixedDim = Color(0xFFADC6FF),
    onPrimaryFixed = Color(0xFF001A41),
    onPrimaryFixedVariant = Color(0xFF004493),
    secondaryFixed = Color(0xFFDFE0FF),
    secondaryFixedDim = Color(0xFFC1C4EB),
    onSecondaryFixed = Color(0xFF151937),
    onSecondaryFixedVariant = Color(0xFF414465),
    tertiaryFixed = Color(0xFFE7DEFF),
    tertiaryFixedDim = Color(0xFFCBBFF8),
    onTertiaryFixed = Color(0xFF1E1341),
    onTertiaryFixedVariant = Color(0xFF4A4070)
)

/** Black background for OLED screens. The containers are darkened as well, but stay distinguishable. */
private fun ColorScheme.withBlackBackground(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = lerp(surfaceContainerLow, Color.Black, 0.5f),
    surfaceContainer = lerp(surfaceContainer, Color.Black, 0.4f),
    surfaceContainerHigh = lerp(surfaceContainerHigh, Color.Black, 0.35f),
    surfaceContainerHighest = lerp(surfaceContainerHighest, Color.Black, 0.3f),
)

private val SystemTypography = Typography()

@Composable
private fun rememberColorScheme(design: Design, darkTheme: Boolean): ColorScheme {
    val colorScheme = when (design.colorStyle) {
        ColorStyle.Custom -> rememberDynamicColorScheme(
            seedColor = design.overrideMaterialColor,
            isDark = darkTheme,
            contrastLevel = design.contrastLevel,
            isAmoled = false,
            style = design.paletteStyle,
        )

        ColorStyle.Default -> when (design.system) {
            DesignSystem.Apple -> if (darkTheme) AppleDarkColorScheme else AppleLightColorScheme
            DesignSystem.Material -> if (darkTheme) DefaultDarkColorScheme else DefaultLightColorScheme
        }

        ColorStyle.Wallpaper -> {
            val context = LocalContext.current
            // the system colors are resources, so they are read again when the configuration changes
            val configuration = LocalConfiguration.current
            remember(context, configuration, darkTheme) {
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }
        }
    }

    val blackBackground = darkTheme && design.amoledMode
    return remember(colorScheme, blackBackground) {
        if (blackBackground) colorScheme.withBlackBackground() else colorScheme
    }
}

@Composable
fun LibrePodsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    design: Design = Design(),
    accessibilitySettings: AccessibilitySettings = AccessibilitySettings(),
    fontSettings: FontSettings = FontSettings(),
    content: @Composable () -> Unit
) {
    val typography = when(fontSettings.fontFamilyOption) {
        FontFamilyOption.SystemDefault -> SystemTypography
        FontFamilyOption.RobotoFlex -> RobotoFlexTypography
        FontFamilyOption.RobotoFlexExpressive -> RobotoFlexExpressiveTypography
        FontFamilyOption.Inter -> InterTypography
    }

    CompositionLocalProvider(
        LocalDesign provides design,
        LocalAccessibilitySettings provides accessibilitySettings,
        LocalIcons provides when (design.iconStyle) {
            IconStyle.Material -> MaterialIcons
            IconStyle.Apple -> AppleIcons
        },
        LocalGlassAccessibilitySettings provides GlassAccessibilitySettings(
            reduceTransparency = accessibilitySettings.reduceTransparency,
            increaseContrast = accessibilitySettings.increaseContrast,
            showBorders = accessibilitySettings.showBorders,
        ),
        LocalHazePerformanceMode provides HazePerformanceMode.Fixed(design.hazePerformanceMode),
    ) {
        MaterialExpressiveTheme(
            colorScheme = rememberColorScheme(design, darkTheme),
            motionScheme = MotionScheme.expressive(),
            typography = typography
        ) {
            val containerColor = MaterialTheme.colorScheme.surface.copy(0.3f)

            val baseBlurStyle = when(design.hazeBlurStyle) {
                LibrePodsHazeBlurStyle.UltraThin -> HazeMaterials.ultraThin(containerColor)
                LibrePodsHazeBlurStyle.Thin -> HazeMaterials.thin(containerColor)
                LibrePodsHazeBlurStyle.Regular -> HazeMaterials.regular(containerColor)
                LibrePodsHazeBlurStyle.Thick -> HazeMaterials.thick(containerColor)
                LibrePodsHazeBlurStyle.UltraThick -> HazeMaterials.ultraThick(containerColor)
                LibrePodsHazeBlurStyle.Custom -> HazeBlurDefaults.style.then {
                    backgroundColor(containerColor)
                    blurRadius(design.hazeBlurRadius)
                    noiseFactor(design.hazeNoiseFactor)
                    alpha(design.alpha)
                }
            }
            val hazeBlurStyle = baseBlurStyle.then {
                progressive(if (design.progressiveBlurEnabled) HazeProgressive.verticalGradient(startIntensity = 1f, endIntensity = 0f) else null)
            }

            CompositionLocalProvider(
                LocalHazeBlurStyle provides hazeBlurStyle,
            ) {
                content()
            }
        }
    }
}
