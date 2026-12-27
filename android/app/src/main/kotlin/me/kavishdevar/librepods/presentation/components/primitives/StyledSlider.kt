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

package me.kavishdevar.librepods.presentation.components.primitives

import android.content.res.Configuration
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.presentation.design.LibrePodsTheme
import me.kavishdevar.librepods.presentation.icons.MaterialIcons
import kotlin.math.abs

@Composable
fun StyledSlider(
    label: String? = null,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    snapPoints: List<Float> = emptyList(),
    snapThreshold: Float = 0.05f,
    startImageVector: ImageVector? = null,
    endImageVector: ImageVector? = null,
    startLabel: String? = null,
    endLabel: String? = null,
    description: String? = null,
    enabled: Boolean = true,
    index: Int = 0,
    count: Int = 1,
    colors: ListItemColors = ListItemDefaults.segmentedColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
        selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    )
) {
    Column {
        label?.let { StyledSectionTitle(it) }
        SegmentedListItem(
            shapes = GroupedListDefaults.shapes(index, count),
            enabled = enabled,
            modifier = Modifier.heightIn(min = GroupedListDefaults.MinItemHeight),
            contentPadding = GroupedListDefaults.ContentPadding,
            colors = colors
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                description?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                }

                if (startLabel != null || endLabel != null) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = startLabel.orEmpty(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = endLabel.orEmpty(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    startImageVector?.let {
                        Icon(
                            imageVector = it,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    MaterialSlider(
                        value = value,
                        onValueChange = onValueChange,
                        valueRange = valueRange,
                        snapPoints = snapPoints,
                        snapThreshold = snapThreshold,
                        enabled = enabled,
                        modifier = Modifier.weight(1f)
                    )

                    endImageVector?.let {
                        Icon(
                            imageVector = it,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }

        if (index + 1 != count) GroupedItemSeparator(colors.containerColor)
    }
}

/**
 * Slider with a thick track. The snap points are drawn as stops on the track, and each of them
 * gives a short vibration when the thumb gets there.
 */
@Composable
private fun MaterialSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    snapPoints: List<Float>,
    snapThreshold: Float,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val state = remember(valueRange) { SliderState(value, trackRange = valueRange) }
    state.value = value.coerceIn(valueRange)

    val stopColor = MaterialTheme.colorScheme.primary
    val activeStopColor = MaterialTheme.colorScheme.onPrimary

    Slider(
        state = state,
        modifier = modifier,
        enabled = enabled,
        interactionSource = interactionSource,
        onValueChange = { newValue ->
            val snapped = if (snapPoints.isNotEmpty()) snapIfClose(newValue, snapPoints, snapThreshold) else newValue
            if (snapped != value) {
                if (snapped in snapPoints) {
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                } else if (snapped == valueRange.start || snapped == valueRange.endInclusive) {
                    haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                }
            }
            onValueChange(snapped)
        },
        thumb = {
            SliderDefaults.Thumb(
                interactionSource = interactionSource,
                enabled = enabled,
                thumbSize = DpSize(4.dp, 40.dp)
            )
        },
        track = { sliderState ->
            SliderDefaults.Track(
                sliderState = sliderState,
                trackCornerSize = 12.dp,
                enabled = enabled,
                trackInsideCornerSize = 4.dp,
                modifier = Modifier
                    .height(24.dp)
                    .drawWithContent {
                        drawContent()
                        val span = valueRange.endInclusive - valueRange.start
                        if (!enabled || span <= 0f) return@drawWithContent

                        val thumbFraction = (sliderState.value - valueRange.start) / span
                        val inset = size.height / 2
                        val clearance = 10.dp.toPx()
                        for (i in snapPoints.indices) {
                            val fraction = (snapPoints[i] - valueRange.start) / span
                            // the ends already have a stop indicator, or are covered by the thumb
                            if (fraction <= 0f || fraction >= 1f) continue
                            if (abs(fraction - thumbFraction) * size.width < clearance) continue
                            val x = (fraction * size.width).coerceIn(inset, size.width - inset)
                            drawCircle(
                                color = if (fraction < thumbFraction) activeStopColor else stopColor,
                                radius = 2.dp.toPx(),
                                center = Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - x else x, center.y)
                            )
                        }
                    }
            )
        }
    )
}

private fun snapIfClose(value: Float, points: List<Float>, threshold: Float = 0.05f): Float {
    val nearest = points.minByOrNull { abs(it - value) } ?: value
    return if (abs(nearest - value) <= threshold) nearest else value
}

@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(uiMode = Configuration.UI_MODE_NIGHT_NO)
@Composable
fun StyledSliderPreview() {
    var value by remember { mutableFloatStateOf(0.5f) }
    LibrePodsTheme {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            StyledSlider(
                value = value,
                onValueChange = { value = it },
                valueRange = 0f..2f,
                snapPoints = listOf(1f),
                snapThreshold = 0.1f,
                startImageVector = MaterialIcons.LeftCircleFill,
                endImageVector = MaterialIcons.RightCircleFill,
            )
            StyledSlider(
                label = "Small label",
                description = "This is a somewhat long description",
                value = value,
                onValueChange = { value = it },
                valueRange = 0f..2f,
                snapPoints = listOf(1f),
                snapThreshold = 0.1f,
                startImageVector = MaterialIcons.SpeakerMin,
                endImageVector = MaterialIcons.SpeakerMax,
            )
        }
    }
}
