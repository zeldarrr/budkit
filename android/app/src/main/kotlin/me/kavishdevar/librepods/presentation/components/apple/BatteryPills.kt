package me.kavishdevar.librepods.presentation.components.apple

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.kavishdevar.librepods.core.devices.AirPodsSpec
import me.kavishdevar.librepods.core.devices.Battery
import me.kavishdevar.librepods.presentation.design.corner
import me.kavishdevar.librepods.presentation.design.isCompact
import me.kavishdevar.librepods.presentation.icons.MaterialIcons
import kotlin.math.PI
import kotlin.math.sin

/** The battery of each part in a group, that fills up from the start. The edge is a wave while it charges. */
@Composable
internal fun BatteryPills(battery: Set<Battery>, spec: AirPodsSpec, modifier: Modifier = Modifier) {
    val known = remember(battery) { battery.known() }
    if (known.isEmpty()) return

    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        known.forEachIndexed { index, battery ->
            key(battery.component) {
                BatteryPill(
                    battery, spec, Modifier.weight(1f),
                    start = if (index == 0) corner(24.dp) else 10.dp,
                    end = if (index == known.lastIndex) corner(24.dp) else 10.dp
                )
            }
        }
    }
}

@Composable
private fun BatteryPill(battery: Battery, spec: AirPodsSpec, modifier: Modifier, start: Dp, end: Dp) {
    val texts = battery.texts()
    val colors = MaterialTheme.colorScheme
    val color by animateColorAsState(
        when {
            battery.isCharging -> colors.tertiaryContainer
            battery.level <= LOW_BATTERY -> colors.errorContainer
            else -> colors.primaryContainer
        },
        MaterialTheme.motionScheme.defaultEffectsSpec(), label = "color"
    )
    val onColor by animateColorAsState(
        when {
            battery.isCharging -> colors.onTertiaryContainer
            battery.level <= LOW_BATTERY -> colors.onErrorContainer
            else -> colors.onPrimaryContainer
        },
        MaterialTheme.motionScheme.defaultEffectsSpec(), label = "onColor"
    )

    val level = remember { Animatable(0f) }
    val levelSpec = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
    LaunchedEffect(battery.level) { level.animateTo(battery.level / 100f, levelSpec) }
    val path = remember { Path() }

    Box(
        modifier
            .height(if (isCompact()) 52.dp else 64.dp)
            .alpha(if (battery.isAway) 0.5f else 1f)
            .clip(RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end))
            .background(colors.surfaceContainerHigh)
            .clearAndSetSemantics { contentDescription = texts.description }
    ) {
        PillContent(battery, spec, texts, colors.onSurface)
        // the same one in the colors of what's full, up to the edge
        Box(
            Modifier.matchParentSize().drawWithContent {
                path.fill(size, level.value, if (battery.isCharging) 3.dp.toPx() else 0f, 18.dp.toPx(), layoutDirection)
                clipPath(path) {
                    drawRect(color)
                    this@drawWithContent.drawContent()
                }
            }
        ) { PillContent(battery, spec, texts, onColor) }
    }
}

/** @param depth how far the wave of the edge goes on each side */
private fun Path.fill(size: Size, level: Float, depth: Float, wavelength: Float, direction: LayoutDirection) {
    fun x(fromStart: Float) = if (direction == LayoutDirection.Rtl) size.width - fromStart else fromStart
    rewind()
    moveTo(x(0f), 0f)
    var y = 0f
    while (y < size.height + WAVE_STEP) {
        lineTo(x(size.width * level + depth * sin(y / wavelength * 2 * PI.toFloat())), y)
        y += WAVE_STEP
    }
    lineTo(x(0f), size.height)
    close()
}

@Composable
private fun PillContent(battery: Battery, spec: AirPodsSpec, texts: BatteryTexts, color: Color) {
    Row(
        Modifier.fillMaxSize().padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            Icon(componentIcon(battery.component, spec), contentDescription = null, Modifier.size(26.dp), tint = color)
            if (battery.isCharging) ShapedIcon(
                icon = MaterialIcons.Bolt,
                containerColor = MaterialTheme.colorScheme.tertiary,
                contentColor = MaterialTheme.colorScheme.onTertiary,
                size = 18.dp,
                iconSize = 11.dp,
                modifier = Modifier.align(Alignment.BottomEnd).offset(x = 6.dp, y = 4.dp)
            )
        }
        Column(Modifier.weight(1f, fill = false)) {
            val style = MaterialTheme.typography.titleMediumEmphasized
            Text(
                texts.level, color = color, style = style, maxLines = 1, softWrap = false,
                autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp)
            )
            Text(texts.label, color = color, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private const val WAVE_STEP = 4f
