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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.materialkolor.material3.rememberDynamicColorScheme
import me.kavishdevar.librepods.data.app.ColorStyle
import me.kavishdevar.librepods.data.app.Corners
import me.kavishdevar.librepods.data.app.MotionStyle
import me.kavishdevar.librepods.database.app.AppSettingsEntity

val ColorScheme.sectionHeader: Color
    get() = onBackground.copy(alpha = 0.6f)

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

@Composable
private fun rememberColorScheme(settings: AppSettingsEntity, darkTheme: Boolean): ColorScheme {
    val colorScheme = when (settings.colorStyle) {
        ColorStyle.Custom -> rememberDynamicColorScheme(
            seedColor = settings.overrideMaterialColor,
            isDark = darkTheme,
            contrastLevel = settings.contrastLevel,
            isAmoled = false,
            style = settings.paletteStyle,
        )
        ColorStyle.Default -> if (darkTheme) DefaultDarkColorScheme else DefaultLightColorScheme
        ColorStyle.Wallpaper -> {
            val context = LocalContext.current
            // the system colors are resources, so they are read again when the configuration changes
            val configuration = LocalConfiguration.current
            remember(context, configuration, darkTheme) {
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }
        }
    }
    val blackBackground = darkTheme && settings.amoledMode

    return remember(colorScheme, blackBackground) {
        if (blackBackground) colorScheme.withBlackBackground() else colorScheme
    }
}

private fun shapes(corners: Corners): Shapes {
    fun shape(size: Dp) = RoundedCornerShape(size * corners.scale)
    return Shapes(
        extraSmall = shape(4.dp),
        small = shape(8.dp),
        medium = shape(12.dp),
        large = shape(16.dp),
        largeIncreased = shape(20.dp),
        extraLarge = shape(28.dp),
        extraLargeIncreased = shape(32.dp),
        extraExtraLarge = shape(48.dp)
    )
}

@Composable
fun LibrePodsTheme(
    settings: AppSettingsEntity = AppSettingsEntity(),
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val look = settings.look
    val isMotionReduced = rememberReducedMotion(look)

    CompositionLocalProvider(
        LocalLook provides look,
        LocalAccessibilitySettings provides settings.accessibilitySettings
    ) {
        MaterialExpressiveTheme(
            colorScheme = rememberColorScheme(settings, darkTheme),
            motionScheme = when {
                isMotionReduced -> ReducedMotionScheme
                look.motion == MotionStyle.Expressive -> MotionScheme.expressive()
                else -> MotionScheme.standard()
            },
            shapes = remember(look.corners) { shapes(look.corners) },
            // only what changes the text matters
            typography = remember(look.font, look.fontRoundness, look.fontWidth, look.titleWeight, look.textScale) {
                typography(look)
            },
            content = content
        )
    }
}
