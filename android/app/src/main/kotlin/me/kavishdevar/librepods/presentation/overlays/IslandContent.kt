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

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.devices.AirPodsModel
import me.kavishdevar.librepods.core.devices.AirPodsSpec
import me.kavishdevar.librepods.core.devices.AirPodsSpecs
import me.kavishdevar.librepods.core.devices.Battery
import me.kavishdevar.librepods.core.devices.BatteryComponent
import me.kavishdevar.librepods.core.devices.BatterySource
import me.kavishdevar.librepods.core.devices.BatteryStatus
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.components.apple.BlobShapes
import me.kavishdevar.librepods.presentation.components.apple.LOW_BATTERY
import me.kavishdevar.librepods.presentation.components.apple.MorphingBlob
import me.kavishdevar.librepods.presentation.components.apple.NoiseControlSettings
import me.kavishdevar.librepods.presentation.components.apple.label
import me.kavishdevar.librepods.presentation.components.apple.noiseControlModeOf
import me.kavishdevar.librepods.presentation.design.LibrePodsTheme
import me.kavishdevar.librepods.presentation.design.LocalDesign
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

/** What the island tells. */
@Immutable
data class IslandInfo(
    val name: String,
    val spec: AirPodsSpec,
    val batteries: Set<Battery>,
    val type: IslandType = IslandType.CONNECTED,
    val reversed: Boolean = false,
    val otherDeviceName: String? = null,

    val showOffListeningMode: Boolean = false,
    val listeningMode: Int = 3,
    val adaptiveStrength: Int = 50
)

/** Where the island is on the screen, all from the top of the window. */
@Immutable
data class IslandPlacement(
    val compactTop: Dp,
    val expandedTop: Dp,
    val expandedWidth: Dp,
    // where it comes from
    val cameraCenter: Dp = compactTop,
    // what's left free in the middle of the pill, when it's around the camera
    val cameraWidth: Dp? = null
)

/**
 * A pill that comes out of the camera and opens into a card.
 *
 * Both contents are always there and [expansion][Animatable] goes from one to the other. It's only read when placing
 * and drawing, so that opening it recomposes and measures nothing. The size of the layout, which the window has, only
 * changes before opening and once closed.
 *
 * @param keepsSize whether the layout always has the size of the card. A window that changes its size also moves, and it
 * isn't at the same time as its content: the pill is seen at the wrong place for a moment.
 * @param onPillPlaced called with the bounds of the pill when it's closed
 */
@Composable
fun IslandContent(
    state: IslandState,
    info: IslandInfo,
    placement: IslandPlacement,
    showListeningModes: Boolean,
    onListeningModeChanged: (Int) -> Unit,
    onAdaptiveStrengthChanged: (Int) -> Unit,
    onExpand: () -> Unit,
    onDismiss: () -> Unit,
    openApp: () -> Unit,
    modifier: Modifier = Modifier,
    onTouch: () -> Unit = {},
    onOpenChanged: (Boolean) -> Unit = {},
    onClosed: () -> Unit = {},
    keepsSize: Boolean = false,
    onPillPlaced: (Rect) -> Unit = {}
) {
    val motion = MaterialTheme.motionScheme
    val colors = MaterialTheme.colorScheme
    val isMaterial = LocalDesign.current.system == DesignSystem.Material
    val scope = rememberCoroutineScope()

    val currentState by rememberUpdatedState(state)
    val currentOnTouch by rememberUpdatedState(onTouch)
    val currentOnExpand by rememberUpdatedState(onExpand)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnClosed by rememberUpdatedState(onClosed)
    val currentOnOpenChanged by rememberUpdatedState(onOpenChanged)

    val appearance = remember { Animatable(0f) }
    val expansion = remember { Animatable(0f) }
    val drag = remember { Animatable(0f) }

    // stays true until it's a pill again, or gone
    var wasOpened by remember { mutableStateOf(false) }

    LaunchedEffect(state) {
        when (state) {
            IslandState.EXPANDED -> {
                wasOpened = true
                launch { drag.animateTo(0f, motion.fastSpatialSpec()) }
                val isNew = appearance.value < 0.5f
                launch { appearance.animateTo(1f, motion.fastSpatialSpec()) }
                // the pill is there for a moment before it opens
                if (isNew) delay(PILL_DURATION)
                expansion.animateTo(1f, motion.defaultSpatialSpec())
            }

            IslandState.COMPACT -> {
                launch { drag.animateTo(0f, motion.fastSpatialSpec()) }
                launch { appearance.animateTo(1f, motion.fastSpatialSpec()) }
                expansion.animateTo(0f, motion.defaultSpatialSpec())
                wasOpened = false
            }

            IslandState.CLOSE -> {
                // nothing to bounce on when it goes back into the camera
                launch { expansion.animateTo(0f, motion.defaultEffectsSpec()) }
                if (expansion.value > 0.5f) delay(PILL_DURATION / 2)
                appearance.animateTo(0f, motion.defaultEffectsSpec())
                currentOnClosed()
            }
        }
    }

    val isOpen by remember { derivedStateOf { currentState == IslandState.EXPANDED || wasOpened } }
    LaunchedEffect(isOpen) { currentOnOpenChanged(isOpen) }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val press = animateFloatAsState(if (isPressed) 1f else 0f, motion.fastSpatialSpec(), label = "press")

    var sizes by remember { mutableStateOf(IslandSizes()) }
    val expandedColor = if (isMaterial) colors.surfaceContainerHigh else Color.Black
    val borderColor = colors.outlineVariant

    fun Density.bounds(width: Float): Rect {
        val progress = expansion.value
        val islandWidth = lerp(sizes.compact.width.toFloat(), sizes.expanded.width.toFloat(), progress)
        val height = lerp(sizes.compact.height.toFloat(), sizes.expanded.height.toFloat(), progress).coerceAtLeast(0f)
        val left = (width - islandWidth) / 2f
        val top = lerp(placement.compactTop.toPx(), placement.expandedTop.toPx(), progress)
        return Rect(left, top, left + islandWidth, top + height)
    }

    fun Density.radius(bounds: Rect): Float =
        lerp(sizes.compact.height / 2f, EXPANDED_RADIUS.toPx(), expansion.value.coerceIn(0f, 1f)).coerceAtMost(bounds.minDimension / 2f)

    Layout(
        contents = listOf(
            {
                CompactIsland(
                    info = info,
                    cameraWidth = placement.cameraWidth,
                    modifier = Modifier.onGloballyPositioned { if (!isOpen) onPillPlaced(it.boundsInWindow(clipBounds = false)) }
                )
            },
            {
                ExpandedIsland(
                    info = info,
                    showListeningModes = showListeningModes,
                    onListeningModeChanged = onListeningModeChanged,
                    onAdaptiveStrengthChanged = onAdaptiveStrengthChanged
                )
            }
        ),
        modifier = modifier
            .graphicsLayer {
                val bounds = bounds(size.width)
                val appeared = appearance.value

                shape = IslandShape(bounds, radius(bounds))
                clip = true
                shadowElevation = 8.dp.toPx() * expansion.value.coerceIn(0f, 1f)

                alpha = (appeared * 2f).coerceIn(0f, 1f)
                transformOrigin = TransformOrigin(0.5f, if (size.height > 0f) bounds.center.y / size.height else 0f)
                val scale = lerp(0.3f, 1f, appeared) * lerp(1f, 0.97f, press.value)
                scaleX = scale
                scaleY = scale
                translationY = (placement.cameraCenter.toPx() - bounds.center.y) * (1f - appeared).coerceIn(0f, 1f) + drag.value
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    currentOnTouch()
                }
            }
            .pointerInput(Unit) {
                val threshold = 20.dp.toPx()
                fun settle() = scope.launch { drag.animateTo(0f, motion.fastSpatialSpec()) }
                detectVerticalDragGestures(
                    onDragEnd = {
                        when {
                            drag.value < -threshold -> currentOnDismiss()
                            drag.value > threshold / 3f && currentState == IslandState.COMPACT -> currentOnExpand()
                        }
                        settle()
                    },
                    onDragCancel = { settle() }
                ) { change, amount ->
                    change.consume()
                    // it only follows the finger upwards
                    val next = drag.value + if (drag.value + amount > 0f) amount / 5f else amount
                    scope.launch { drag.snapTo(next) }
                }
            }
            .clickable(interactionSource = interactionSource, indication = null) {
                if (state == IslandState.EXPANDED) openApp() else onExpand()
            }
            .drawWithContent {
                val progress = expansion.value.coerceIn(0f, 1f)
                // black next to the camera
                drawRect(lerp(Color.Black, expandedColor, progress))
                drawContent()

                val bounds = bounds(size.width)
                drawRoundRect(
                    color = borderColor,
                    topLeft = bounds.topLeft,
                    size = Size(bounds.width, bounds.height),
                    cornerRadius = CornerRadius(radius(bounds)),
                    style = Stroke(1.dp.toPx())
                )
            }
    ) { (compactMeasurables, expandedMeasurables), _ ->
        val expandedWidth = placement.expandedWidth.roundToPx()
        val compact = compactMeasurables.first().measure(Constraints(maxWidth = expandedWidth))
        val expanded = expandedMeasurables.first().measure(Constraints.fixedWidth(expandedWidth))
        sizes = IslandSizes(IntSize(compact.width, compact.height), IntSize(expanded.width, expanded.height))

        // some room for the shadow, and for the spring that goes a bit too far
        val margin = MARGIN.roundToPx()
        val hasCardSize = isOpen || keepsSize
        val width = (if (hasCardSize) expanded.width else compact.width) + 2 * margin
        val height = margin + if (hasCardSize) {
            placement.expandedTop.roundToPx() + expanded.height
        } else {
            placement.compactTop.roundToPx() + compact.height
        }

        layout(width, height) {
            val progress = expansion.value
            val bounds = bounds(width.toFloat())

            // what isn't seen isn't placed, so that it can't be touched either
            if (progress < COMPACT_END) {
                compact.placeWithLayer(
                    x = (width - compact.width) / 2,
                    y = (bounds.center.y - compact.height / 2f).roundToInt()
                ) { alpha = (1f - expansion.value / COMPACT_END).coerceIn(0f, 1f) }
            }
            if (progress > EXPANDED_START) {
                expanded.placeWithLayer(
                    x = (width - expanded.width) / 2,
                    y = bounds.top.roundToInt()
                ) {
                    val visible = ((expansion.value - EXPANDED_START) / (1f - EXPANDED_START)).coerceIn(0f, 1f)
                    alpha = visible
                    scaleX = lerp(0.85f, 1f, visible)
                    scaleY = scaleX
                }
            }
        }
    }
}

private val PILL_DURATION = 350.milliseconds
private val MARGIN = 16.dp
private val EXPANDED_RADIUS = 36.dp
internal val COMPACT_HEIGHT = 40.dp
private const val COMPACT_END = 0.4f
private const val EXPANDED_START = 0.2f

private data class IslandSizes(val compact: IntSize = IntSize.Zero, val expanded: IntSize = IntSize.Zero)

private data class IslandShape(val bounds: Rect, val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(bounds, CornerRadius(radius)))
}

/** The buds and their battery, on each side of the camera if it's in the middle. */
@Composable
private fun CompactIsland(info: IslandInfo, cameraWidth: Dp?, modifier: Modifier = Modifier) {
    val battery = info.batteries.worn().minByOrNull { it.level }
    val description = listOfNotNull(info.name, battery?.let { stringResource(R.string.battery_percentage, it.level) }).joinToString()

    Row(
        modifier = modifier
            .height(COMPACT_HEIGHT)
            .clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically
    ) {
        // the camera is only in the middle if both sides are as wide
        val sideWidth = if (cameraWidth != null) Modifier.width(64.dp) else Modifier

        Box(modifier = sideWidth.padding(start = 8.dp), contentAlignment = Alignment.CenterStart) {
            Image(
                painter = painterResource(info.spec.primaryImageRes),
                contentDescription = null,
                modifier = Modifier.size(28.dp)
            )
        }

        Spacer(modifier = Modifier.width(cameraWidth ?: 12.dp))

        Row(
            modifier = sideWidth.padding(end = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (battery != null) {
                Text(
                    text = battery.level.toString(),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = Color.White,
                    maxLines = 1
                )
                OverlayBatteryRing(
                    battery = battery,
                    color = batteryColor(battery, onDark = true),
                    trackColor = Color.White.copy(alpha = 0.2f),
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun ExpandedIsland(
    info: IslandInfo,
    showListeningModes: Boolean,
    onListeningModeChanged: (Int) -> Unit,
    onAdaptiveStrengthChanged: (Int) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val isMaterial = LocalDesign.current.system == DesignSystem.Material

    // the mode that was just picked, which the icons alone don't tell
    var pickedMode by remember { mutableStateOf<Int?>(null) }
    val status = pickedMode?.let { stringResource(noiseControlModeOf(it).label) } ?: statusText(info)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                if (isMaterial) {
                    MorphingBlob(
                        shapes = BlobShapes.Connected,
                        color = colors.primaryContainer,
                        interval = 1_200.milliseconds,
                        animated = true,
                        modifier = Modifier.size(64.dp)
                    )
                }
                Image(
                    painter = painterResource(info.spec.primaryImageRes),
                    contentDescription = null,
                    modifier = Modifier.size(if (isMaterial) 44.dp else 56.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
                AnimatedContent(
                    targetState = status,
                    transitionSpec = { fadeIn(effectsSpec) togetherWith fadeOut(effectsSpec) },
                    label = "status"
                ) {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = if (isMaterial) colors.primary else Color.White.copy(alpha = 0.6f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = info.name,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = if (isMaterial) colors.onSurface else Color.White,
                    autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 22.sp, stepSize = 1.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val batteries = info.batteries.worn()
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                batteries.forEach { IslandBattery(battery = it, showSide = batteries.size > 1) }
            }
        }

        if (showListeningModes && info.type != IslandType.MOVED_TO_OTHER_DEVICE) {
            NoiseControlSettings(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                showOffListeningMode = info.showOffListeningMode,
                noiseControlModeValue = info.listeningMode,
                onNoiseControlModeChanged = {
                    pickedMode = it
                    onListeningModeChanged(it)
                },
                adaptiveStrength = info.adaptiveStrength,
                onAdaptiveStrengthChanged = onAdaptiveStrengthChanged,
                showLabels = false
            )
        }
    }
}

@Composable
private fun IslandBattery(battery: Battery, showSide: Boolean) {
    val colors = MaterialTheme.colorScheme
    val isMaterial = LocalDesign.current.system == DesignSystem.Material

    val side = when (battery.component) {
        BatteryComponent.LEFT -> stringResource(R.string.left)
        BatteryComponent.RIGHT -> stringResource(R.string.right)
        else -> null
    }.takeIf { showSide }
    val description = listOfNotNull(side, stringResource(R.string.battery_percentage, battery.level)).joinToString()

    Column(
        modifier = Modifier.clearAndSetSemantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        OverlayBatteryRing(
            battery = battery,
            color = batteryColor(battery, onDark = colors.surface.luminance() < 0.5f),
            trackColor = if (isMaterial) colors.secondaryContainer else Color.White.copy(alpha = 0.2f),
            strokeWidth = 4.dp,
            modifier = Modifier.size(if (showSide) 44.dp else 52.dp)
        ) {
            Text(
                text = battery.level.toString(),
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = if (isMaterial) colors.onSurface else Color.White,
                autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 16.sp, stepSize = 1.sp),
                maxLines = 1,
                modifier = Modifier.widthIn(max = 30.dp)
            )
        }
        if (side != null) {
            Text(
                text = side.take(1).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = if (isMaterial) colors.onSurfaceVariant else Color.White.copy(alpha = 0.6f)
            )
        }
    }
}

/** [onDark] is the actual background: the pill is black with a light theme too. */
@Composable
private fun batteryColor(battery: Battery, onDark: Boolean): Color {
    val colors = MaterialTheme.colorScheme
    val isLow = battery.level <= LOW_BATTERY && !battery.isCharging
    if (LocalDesign.current.system == DesignSystem.Apple) return appleBatteryColor(battery)

    val suits = onDark == colors.surface.luminance() < 0.5f
    return if (isLow) {
        if (suits) colors.error else colors.errorContainer
    } else {
        if (suits) colors.primary else colors.inversePrimary
    }
}

@Composable
private fun statusText(info: IslandInfo): String = when (info.type) {
    IslandType.CONNECTED -> stringResource(R.string.island_connected_text)
    IslandType.TAKING_OVER -> stringResource(R.string.island_taking_over_text)
    IslandType.MOVED_TO_REMOTE -> stringResource(R.string.island_moved_to_remote_text)
    IslandType.MOVED_TO_OTHER_DEVICE -> when {
        info.reversed -> stringResource(R.string.island_moved_to_other_device_reversed_text)
        else -> stringResource(R.string.island_moved_to_other_device_text, info.otherDeviceName.orEmpty())
    }
}

/** For the previews, here and in the settings. */
internal val SampleIslandInfo = IslandInfo(
    name = "AirPods Pro",
    spec = AirPodsSpecs.getSpec(AirPodsModel.AIRPODS_PRO_3),
    batteries = setOf(
        Battery(BatteryComponent.LEFT, 82, BatteryStatus.NOT_CHARGING, BatterySource.AACP, 0),
        Battery(BatteryComponent.RIGHT, 81, BatteryStatus.NOT_CHARGING, BatterySource.AACP, 0)
    )
)

@Composable
private fun IslandContentPreview(state: IslandState, darkTheme: Boolean) {
    LibrePodsTheme(darkTheme = darkTheme) {
        IslandContent(
            state = state,
            info = SampleIslandInfo,
            placement = IslandPlacement(compactTop = 8.dp, expandedTop = 8.dp, expandedWidth = 380.dp),
            showListeningModes = true,
            onListeningModeChanged = {},
            onAdaptiveStrengthChanged = {},
            onExpand = {},
            onDismiss = {},
            openApp = {}
        )
    }
}

@Preview
@Composable
fun IslandContentPreview() = IslandContentPreview(state = IslandState.EXPANDED, darkTheme = true)

@Preview
@Composable
fun IslandContentLightPreview() = IslandContentPreview(state = IslandState.EXPANDED, darkTheme = false)

@Preview
@Composable
fun IslandContentCompactPreview() = IslandContentPreview(state = IslandState.COMPACT, darkTheme = false)
