package me.kavishdevar.librepods.presentation.components.apple

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastMapIndexed
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.devices.NoiseControlMode
import kotlin.math.roundToInt
import me.kavishdevar.librepods.presentation.design.isCompact

// the labels don't fit in the buttons with a bigger font
private const val MAX_LABEL_FONT_SCALE = 1.3f

private const val SELECTED_WEIGHT = 1.2f

/** The current listening mode in big, and [ListeningModeSelector]. */
@Composable
internal fun ListeningModeSection(
    selected: NoiseControlMode,
    onSelected: (NoiseControlMode) -> Unit,
    showOff: Boolean,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = stringResource(R.string.listening_mode),
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .semantics { heading() }
        )

        val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
        val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
        AnimatedContent(
            targetState = selected,
            transitionSpec = {
                slideInVertically(spatialSpec) { it / 2 } + fadeIn(effectsSpec) togetherWith
                    slideOutVertically(spatialSpec) { -it / 2 } + fadeOut(effectsSpec)
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            label = "listeningMode"
        ) { mode ->
            Column {
                Text(
                    text = stringResource(mode.label),
                    style = MaterialTheme.typography.headlineMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(mode.description),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        ListeningModeSelector(
            selected = selected,
            onSelected = onSelected,
            showOff = showOff
        )
    }
}

/**
 * A connected button group with the listening modes. The shape of the buttons morphs, and the selected one gets
 * wider. Without [showLabels], the buttons fill the height that they're given.
 */
@Composable
internal fun ListeningModeSelector(
    selected: NoiseControlMode,
    onSelected: (NoiseControlMode) -> Unit,
    showOff: Boolean,
    modifier: Modifier = Modifier,
    showLabels: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh
) {
    val haptics = LocalHapticFeedback.current
    val labelsFit = LocalDensity.current.fontScale <= MAX_LABEL_FONT_SCALE

    val modes = remember(showOff) {
        listOfNotNull(
            NoiseControlMode.OFF.takeIf { showOff },
            NoiseControlMode.TRANSPARENCY,
            NoiseControlMode.ADAPTIVE,
            NoiseControlMode.NOISE_CANCELLATION
        )
    }

    val labelWidth = remember { IntArray(1) }

    ExpandingRow(
        spacing = ButtonGroupDefaults.ConnectedSpaceBetween,
        height = if (!showLabels) 56.dp else if (isCompact()) 72.dp else 88.dp,
        fillHeight = !showLabels,
        labelWidth = labelWidth,
        modifier = modifier.selectableGroup()
    ) {
        modes.forEachIndexed { index, mode ->
            key(mode) {
                val label = stringResource(mode.label)
                val interactionSource = remember { MutableInteractionSource() }
                val pressed by interactionSource.collectIsPressedAsState()

                val weight = animateFloatAsState(
                    targetValue = (if (selected == mode) SELECTED_WEIGHT else 1f) + (if (pressed) 0.12f else 0f),
                    animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                    label = "weight"
                )

                ToggleButton(
                    checked = selected == mode,
                    onCheckedChange = {
                        if (it) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            onSelected(mode)
                        }
                    },
                    modifier = Modifier
                        .then(remember(weight) { AnimatedWeight { weight.value } })
                        .semantics {
                            role = Role.RadioButton
                            contentDescription = label
                        },
                    shapes = when (index) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        modes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    colors = ToggleButtonDefaults.colors(
                        containerColor = containerColor,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    interactionSource = interactionSource
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            painter = mode.icon(),
                            contentDescription = null,
                            modifier = Modifier.size(36.dp)
                        )
                        if (showLabels && labelsFit) {
                            Text(
                                text = label,
                                modifier = Modifier.layout { measurable, _ ->
                                    val placeable = measurable.measure(
                                        Constraints(maxWidth = (labelWidth[0] - 8.dp.roundToPx()).coerceAtLeast(0))
                                    )
                                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                                },
                                style = MaterialTheme.typography.labelMedium.copy(lineHeight = 1.1.em),
                                color = LocalContentColor.current,
                                autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 12.sp, stepSize = 0.5.sp),
                                textAlign = TextAlign.Center,
                                // so that a long word gets smaller instead of being cut in two
                                maxLines = if (' ' in label) 2 else 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@get:StringRes
internal val NoiseControlMode.label: Int
    get() = when (this) {
        NoiseControlMode.OFF -> R.string.off
        NoiseControlMode.TRANSPARENCY -> R.string.transparency
        NoiseControlMode.ADAPTIVE -> R.string.adaptive
        NoiseControlMode.NOISE_CANCELLATION -> R.string.noise_cancellation
    }

@get:StringRes
private val NoiseControlMode.description: Int
    get() = when (this) {
        NoiseControlMode.OFF -> R.string.listening_mode_off_summary
        NoiseControlMode.TRANSPARENCY -> R.string.listening_mode_transparency_summary
        NoiseControlMode.ADAPTIVE -> R.string.listening_mode_adaptive_summary
        NoiseControlMode.NOISE_CANCELLATION -> R.string.listening_mode_noise_cancellation_summary
    }

@Composable
private fun NoiseControlMode.icon(): Painter = when (this) {
    NoiseControlMode.OFF -> rememberVectorPainter(ExpressiveIcons.NoiseControlOff)
    NoiseControlMode.TRANSPARENCY -> painterResource(R.drawable.ic_transparency)
    NoiseControlMode.ADAPTIVE -> painterResource(R.drawable.ic_adaptive)
    NoiseControlMode.NOISE_CANCELLATION -> painterResource(R.drawable.ic_noise_cancellation)
}

/** The mode for the value of the control command, the closest one if it's unknown. */
internal fun noiseControlModeOf(value: Int): NoiseControlMode =
    NoiseControlMode.entries[(value - 1).coerceIn(0, NoiseControlMode.entries.lastIndex)]

private class AnimatedWeight(val value: () -> Float) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?) = this@AnimatedWeight
}

/**
 * A row where the selected item is wider. The weights are only read while measuring, and [labelWidth] gets the width
 * of the others, so that the labels don't have to be laid out again for every frame of the animation.
 */
@Composable
private fun ExpandingRow(
    spacing: Dp,
    height: Dp,
    fillHeight: Boolean,
    labelWidth: IntArray,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val spacingPx = spacing.roundToPx()
        val heightPx = if (fillHeight && constraints.hasBoundedHeight) constraints.maxHeight else constraints.constrainHeight(height.roundToPx())
        val available = (constraints.maxWidth - spacingPx * (measurables.size - 1)).coerceAtLeast(0)
        labelWidth[0] = (available / (measurables.size - 1 + SELECTED_WEIGHT)).toInt()

        var total = 0f
        measurables.fastForEach { total += it.weight }

        // the last one takes what's left by rounding, so that the end of the row doesn't move
        var used = 0
        val placeables = measurables.fastMapIndexed { index, measurable ->
            val width = if (index == measurables.lastIndex) available - used else (available * measurable.weight / total).roundToInt()
            used += width
            measurable.measure(Constraints.fixed(width.coerceAtLeast(0), heightPx))
        }

        layout(constraints.maxWidth, heightPx) {
            var x = 0
            placeables.fastForEach {
                it.placeRelative(x, 0)
                x += it.width + spacingPx
            }
        }
    }
}

private val Measurable.weight: Float
    get() = (parentData as? AnimatedWeight)?.value?.invoke() ?: 1f
