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

package me.kavishdevar.librepods.presentation.components.apple

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.audio.EqCurve
import me.kavishdevar.librepods.core.data.EqBand
import me.kavishdevar.librepods.presentation.design.Feel
import me.kavishdevar.librepods.presentation.design.LocalBuzz
import me.kavishdevar.librepods.presentation.design.rememberSliderNotches
import me.kavishdevar.librepods.presentation.design.roundedShape
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

private const val OCTAVES_RATIO = EqBand.MAX_FREQUENCY / EqBand.MIN_FREQUENCY

// a bit more than one band can do
private const val SHOWN_GAIN = 18f

/** Where a frequency is between the lowest and the highest one, as it is heard: each octave is as wide. */
internal fun frequencyToPosition(frequency: Float): Float = ln(frequency / EqBand.MIN_FREQUENCY) / ln(OCTAVES_RATIO)

internal fun positionToFrequency(position: Float): Float =
    (EqBand.MIN_FREQUENCY * OCTAVES_RATIO.pow(position)).coerceIn(EqBand.MIN_FREQUENCY, EqBand.MAX_FREQUENCY)

/** The curve of all [bands], with a point for each of them that can be dragged. */
@Composable
internal fun EqualizerGraph(
    bands: List<EqBand>,
    selected: Int,
    onSelected: (Int) -> Unit,
    onBandChange: (index: Int, frequency: Float, gain: Float) -> Unit,
    enabled: Boolean,
    editable: Boolean,
    height: Dp,
    description: String,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val color = if (enabled) colors.primary else colors.outline
    val curve = remember(bands) { EqCurve(bands) }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // the size of the text of the system would make the labels overlap
    val labelStyle = MaterialTheme.typography.labelSmall.copy(
        color = colors.onSurfaceVariant,
        fontSize = with(density) { 11.dp.toSp() },
        lineHeight = with(density) { 14.dp.toSp() }
    )

    val buzz = LocalBuzz.current
    val notches = rememberSliderNotches(-EqBand.MAX_GAIN..EqBand.MAX_GAIN, listOf(0f))
    val currentBands by rememberUpdatedState(bands)
    val currentOnSelected by rememberUpdatedState(onSelected)
    val currentOnBandChange by rememberUpdatedState(onBandChange)

    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surfaceContainerHigh, roundedShape(28.dp))
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .height(height)
            .semantics { contentDescription = description }
            .pointerInput(editable, buzz) {
                if (!editable) return@pointerInput
                val plotHeight = { size.height - LabelHeight.toPx() }
                fun pointOf(band: EqBand) =
                    Offset(frequencyToPosition(band.frequency) * size.width, plotHeight() * (0.5f - band.gain / SHOWN_GAIN / 2))

                awaitEachGesture {
                    val down = awaitFirstDown()
                    val (index, distance) = currentBands
                        .mapIndexed { index, band -> index to (pointOf(band) - down.position).getDistance() }
                        .minByOrNull { it.second } ?: return@awaitEachGesture
                    // elsewhere, the page scrolls
                    if (distance > TouchRadius.toPx()) return@awaitEachGesture
                    down.consume()
                    currentOnSelected(index)
                    buzz(Feel.TAP)
                    notches.reset()

                    // the point doesn't jump under the finger
                    val offset = pointOf(currentBands[index]) - down.position
                    drag(down.id) { change ->
                        change.consume()
                        val point = change.position + offset
                        val gain = (((0.5f - point.y / plotHeight()) * 2 * SHOWN_GAIN) * 10).roundToInt() / 10f
                        notches.feel(from = currentBands[index].gain, to = gain)?.let(buzz)
                        currentOnBandChange(
                            index,
                            positionToFrequency((point.x / size.width).coerceIn(0f, 1f)),
                            gain
                        )
                    }
                }
            }
            .drawWithCache {
                val plot = Size(size.width, size.height - LabelHeight.toPx())
                fun x(frequency: Float) = frequencyToPosition(frequency) * plot.width
                fun y(gain: Float) = plot.height * (0.5f - gain.coerceIn(-SHOWN_GAIN, SHOWN_GAIN) / SHOWN_GAIN / 2)

                val line = Path()
                val steps = (plot.width / 3.dp.toPx()).roundToInt().coerceAtLeast(2)
                for (i in 0..steps) {
                    val position = i / steps.toFloat()
                    val at = y(curve.gainAt(positionToFrequency(position)))
                    if (i == 0) line.moveTo(0f, at) else line.lineTo(position * plot.width, at)
                }
                val area = Path().apply {
                    addPath(line)
                    lineTo(plot.width, plot.height)
                    lineTo(0f, plot.height)
                    close()
                }
                val fill = Brush.verticalGradient(listOf(color.copy(alpha = 0.3f), color.copy(alpha = 0f)), endY = plot.height)
                val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val labels = LABELS.map { (frequency, text) -> x(frequency) to measurer.measure(text, labelStyle) }
                val numbers = bands.indices.map {
                    val style: TextStyle = labelStyle.copy(color = if (it == selected) colors.onPrimary else colors.onSurface)
                    measurer.measure("${it + 1}", style)
                }

                onDrawBehind {
                    for (gain in listOf(-12f, -6f, 6f, 12f)) {
                        drawLine(colors.outlineVariant.copy(alpha = 0.4f), Offset(0f, y(gain)), Offset(plot.width, y(gain)), 1.dp.toPx())
                    }
                    drawLine(colors.outlineVariant, Offset(0f, y(0f)), Offset(plot.width, y(0f)), 1.5.dp.toPx())
                    for ((x, label) in labels) {
                        drawLine(colors.outlineVariant.copy(alpha = 0.4f), Offset(x, 0f), Offset(x, plot.height), 1.dp.toPx())
                        drawText(label, topLeft = Offset(x - label.size.width / 2f, size.height - label.size.height))
                    }
                    drawPath(area, fill)
                    drawPath(line, color, style = stroke)

                    if (!editable) return@onDrawBehind
                    // the selected one above the others
                    for (index in bands.indices.sortedBy { it == selected }) {
                        val band = bands[index]
                        val center = Offset(x(band.frequency), y(band.gain))
                        val isSelected = index == selected
                        val radius = (if (isSelected) 13.dp else 10.dp).toPx()
                        drawCircle(if (isSelected) color else colors.surfaceContainerHighest, radius, center)
                        if (!isSelected) drawCircle(color, radius, center, style = Stroke(2.dp.toPx()))
                        val number = numbers[index]
                        drawText(number, topLeft = center - Offset(number.size.width / 2f, number.size.height / 2f))
                    }
                }
            }
    )
}

private val LabelHeight = 20.dp
private val TouchRadius = 32.dp

private val LABELS = listOf(50f to "50", 100f to "100", 500f to "500", 1_000f to "1k", 5_000f to "5k", 10_000f to "10k")
