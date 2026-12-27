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

package me.kavishdevar.librepods.presentation.overlays

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.absoluteValue
import me.kavishdevar.librepods.core.devices.Battery
import me.kavishdevar.librepods.core.devices.BatteryComponent
import me.kavishdevar.librepods.core.devices.BatteryStatus
import me.kavishdevar.librepods.presentation.components.apple.LOW_BATTERY

internal val Battery.isCharging: Boolean
    get() = status == BatteryStatus.CHARGING || status == BatteryStatus.OPTIMIZED_CHARGING

/** The batteries of what's worn: a single one when both buds have about the same level. */
internal fun Set<Battery>.worn(): List<Battery> {
    fun find(component: BatteryComponent) = find { it.component == component && it.level > 0 }

    find(BatteryComponent.HEADSET)?.let { return listOf(it) }

    val left = find(BatteryComponent.LEFT)
    val right = find(BatteryComponent.RIGHT)
    if (left != null && right != null && left.isCharging == right.isCharging && (left.level - right.level).absoluteValue <= SAME_LEVEL) {
        return listOf(if (left.level <= right.level) left else right)
    }
    return listOfNotNull(left, right)
}

private const val SAME_LEVEL = 3

/** Like iOS: green, or red when it's low. */
internal fun appleBatteryColor(battery: Battery): Color =
    if (battery.level <= LOW_BATTERY && !battery.isCharging) Color(0xFFFC4244) else Color(0xFF2ED158)

/** The level as a ring around [content]. It's wavy while charging. */
@Composable
internal fun OverlayBatteryRing(
    battery: Battery,
    color: Color,
    trackColor: Color,
    strokeWidth: Dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {}
) {
    val progress = remember { Animatable(0f) }
    val progressSpec = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
    LaunchedEffect(battery.level) { progress.animateTo(battery.level / 100f, progressSpec) }

    val density = LocalDensity.current
    val stroke = remember(density, strokeWidth) { with(density) { Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round) } }
    val charging = battery.isCharging

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        CircularWavyProgressIndicator(
            progress = { progress.value },
            modifier = Modifier.fillMaxSize(),
            color = color,
            trackColor = trackColor,
            stroke = stroke,
            trackStroke = stroke,
            gapSize = strokeWidth,
            amplitude = { if (charging) 1f else 0f },
            waveSpeed = if (charging) WavyProgressIndicatorDefaults.CircularWavelength else 0.dp
        )
        content()
    }
}
