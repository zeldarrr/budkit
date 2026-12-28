package me.kavishdevar.librepods.presentation.components.apple

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.devices.AirPodsSpec
import me.kavishdevar.librepods.core.devices.Battery
import me.kavishdevar.librepods.core.devices.BatteryComponent
import me.kavishdevar.librepods.core.devices.BatteryStatus
import me.kavishdevar.librepods.core.devices.DeviceComponent
import me.kavishdevar.librepods.presentation.design.isCompact
import me.kavishdevar.librepods.presentation.design.rememberWaveSpeed
import me.kavishdevar.librepods.presentation.icons.MaterialIcons
import me.kavishdevar.librepods.presentation.navigation.LocalIsCurrentEntry

internal const val LOW_BATTERY = 20

/** In the order they are shown in. A level of 0 means that it isn't known. */
internal fun Set<Battery>.known(): List<Battery> = filter { it.level > 0 }.sortedBy {
    when (it.component) {
        BatteryComponent.HEADSET -> 0
        BatteryComponent.LEFT -> 1
        BatteryComponent.RIGHT -> 2
        BatteryComponent.CASE -> 3
    }
}

internal val Battery.isCharging get() = status == BatteryStatus.CHARGING || status == BatteryStatus.OPTIMIZED_CHARGING

/** What it says is what it was when it left. */
internal val Battery.isAway get() = status == BatteryStatus.DISCONNECTED

internal class BatteryTexts(val label: String, val level: String, val description: String)

@Composable
internal fun Battery.texts(): BatteryTexts {
    val label = stringResource(
        when (component) {
            BatteryComponent.LEFT -> R.string.left
            BatteryComponent.RIGHT -> R.string.right
            BatteryComponent.CASE -> R.string.case_alt
            BatteryComponent.HEADSET -> R.string.battery
        }
    )
    val percentage = stringResource(R.string.battery_percentage, level)
    val state = when {
        isCharging -> stringResource(R.string.battery_charging)
        isAway -> stringResource(R.string.not_connected)
        else -> null
    }
    return BatteryTexts(label, percentage, listOfNotNull(label, percentage, state).joinToString())
}

/** The battery of the buds and of the case (or of the headphones), next to each other. */
@Composable
internal fun BatteryRings(
    battery: Set<Battery>,
    spec: AirPodsSpec,
    modifier: Modifier = Modifier
) {
    val known = remember(battery) { battery.known() }
    if (known.isEmpty()) return

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        known.forEach {
            key(it.component) {
                BatteryRing(battery = it, spec = spec, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun BatteryRing(battery: Battery, spec: AirPodsSpec, modifier: Modifier = Modifier) {
    val compact = isCompact()
    val charging = battery.isCharging
    val texts = battery.texts()

    val color by animateColorAsState(
        targetValue = when {
            charging -> MaterialTheme.colorScheme.tertiary
            battery.level <= LOW_BATTERY -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.primary
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "batteryColor"
    )

    val progress = remember { Animatable(0f) }
    val progressSpec = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
    LaunchedEffect(battery.level) { progress.animateTo(battery.level / 100f, progressSpec) }

    val density = LocalDensity.current
    val stroke = remember(density) { with(density) { Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round) } }

    Column(
        modifier = modifier
            .alpha(if (battery.isAway) 0.5f else 1f)
            .clearAndSetSemantics { contentDescription = texts.description },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(contentAlignment = Alignment.Center) {
            CircularWavyProgressIndicator(
                progress = { progress.value },
                modifier = Modifier.size(if (compact) 56.dp else 72.dp),
                color = color,
                trackColor = MaterialTheme.colorScheme.secondaryContainer,
                stroke = stroke,
                trackStroke = stroke,
                amplitude = { if (charging) 1f else 0f },
                waveSpeed = rememberWaveSpeed(charging && LocalIsCurrentEntry.current)
            )
            Icon(
                imageVector = componentIcon(battery.component, spec),
                contentDescription = null,
                modifier = Modifier.size(if (compact) 22.dp else 26.dp),
                tint = MaterialTheme.colorScheme.onSurface
            )
            if (charging) {
                ShapedIcon(
                    icon = MaterialIcons.Bolt,
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary,
                    size = 24.dp,
                    iconSize = 14.dp,
                    modifier = Modifier.align(Alignment.BottomEnd)
                )
            }
        }
        Spacer(modifier = Modifier.height(if (compact) 4.dp else 8.dp))
        Text(
            text = texts.level,
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
        Text(
            text = texts.label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun componentIcon(component: BatteryComponent, spec: AirPodsSpec): ImageVector {
    return remember(component, spec) {
        val type = when (component) {
            BatteryComponent.LEFT -> DeviceComponent.LEFT
            BatteryComponent.RIGHT -> DeviceComponent.RIGHT
            BatteryComponent.CASE -> DeviceComponent.CASE
            BatteryComponent.HEADSET -> DeviceComponent.HEADSET
        }
        spec.components.find { it.type == type }?.let { MaterialIcons.fromName(it.iconName) } ?: MaterialIcons.Headphones
    }
}
