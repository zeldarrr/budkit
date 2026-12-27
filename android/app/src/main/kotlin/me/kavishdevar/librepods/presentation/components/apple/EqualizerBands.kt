package me.kavishdevar.librepods.presentation.components.apple

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalSlider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.bluetooth.aacp.types.CustomEq
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import me.kavishdevar.librepods.presentation.design.LocalBuzz
import me.kavishdevar.librepods.presentation.design.corner
import me.kavishdevar.librepods.presentation.design.isCompact
import me.kavishdevar.librepods.presentation.design.rememberSliderNotches
import me.kavishdevar.librepods.presentation.design.roundedShape

private const val NEUTRAL = 50f

private val BandThumbSize = DpSize(width = 72.dp, height = 4.dp)
private val BandHeight = 248.dp
private val CompactBandHeight = 160.dp

/** The three bands of the equalizer, on top of the curve that they make. */
@Composable
internal fun EqualizerBands(
    customEq: CustomEq,
    setCustomEq: (low: Int, mid: Int, high: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val bands = remember {
        listOf(customEq.low, customEq.mid, customEq.high).map {
            SliderState(value = it.toFloat(), trackRange = 0f..100f)
        }
    }

    // the device repeats what it receives, which would move the bands back while they're dragged
    var editing by remember { mutableStateOf(false) }

    LaunchedEffect(customEq.low, customEq.mid, customEq.high) {
        if (!editing) {
            bands[0].value = customEq.low.toFloat()
            bands[1].value = customEq.mid.toFloat()
            bands[2].value = customEq.high.toFloat()
        }
    }

    val currentCustomEq by rememberUpdatedState(customEq)
    val currentSetCustomEq by rememberUpdatedState(setCustomEq)

    LaunchedEffect(bands) {
        snapshotFlow { bands.map { it.value.roundToInt().coerceIn(0, 100) } }
            .drop(1)
            .debounce(100.milliseconds)
            .collect { (low, mid, high) ->
                val current = currentCustomEq
                if (low != current.low || mid != current.mid || high != current.high) currentSetCustomEq(low, mid, high)
            }
    }

    val scope = rememberCoroutineScope()
    val resetSpec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    val changed by remember { derivedStateOf { bands.any { it.value.roundToInt() != NEUTRAL.toInt() } } }

    val compact = isCompact()
    val bandHeight = if (compact) CompactBandHeight else BandHeight
    val spacing = if (compact) 8.dp else 12.dp

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, roundedShape(28.dp))
                .padding(vertical = if (compact) 12.dp else 20.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                bands.forEach { BandValue(state = it, modifier = Modifier.weight(1f)) }
            }

            Spacer(modifier = Modifier.height(spacing))

            val labels = listOf(
                stringResource(R.string.eq_low),
                stringResource(R.string.eq_mid),
                stringResource(R.string.eq_high)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(bandHeight)
                    .equalizerCurve(bands)
            ) {
                bands.forEachIndexed { index, state ->
                    Band(
                        state = state,
                        label = labels[index],
                        height = bandHeight,
                        onValueChange = {
                            editing = true
                            state.value = it
                        },
                        onValueChangeFinished = {
                            scope.launch {
                                delay(300.milliseconds)
                                editing = false
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(spacing))

            Row(modifier = Modifier.fillMaxWidth()) {
                labels.forEach { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clearAndSetSemantics {}
                    )
                }
            }
        }

        ExpressiveButton(
            text = stringResource(R.string.reset),
            icon = ExpressiveIcons.RestartAlt,
            onClick = {
                bands.forEach { band ->
                    scope.launch {
                        Animatable(band.value).animateTo(NEUTRAL, resetSpec) { band.value = value }
                    }
                }
            },
            enabled = changed,
            colors = ButtonDefaults.filledTonalButtonColors(),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun Band(
    state: SliderState,
    label: String,
    height: Dp,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val value by rememberBandText(state)
    val buzz = LocalBuzz.current
    val notches = rememberSliderNotches(0f..100f)

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        VerticalSlider(
            state = state,
            onValueChange = {
                notches.feel(from = state.value, to = it)?.let(buzz)
                onValueChange(it)
            },
            onValueChangeFinished = {
                notches.reset()
                onValueChangeFinished()
            },
            topToBottom = false,
            interactionSource = interactionSource,
            modifier = Modifier
                .height(height)
                .semantics {
                    contentDescription = label
                    stateDescription = value
                },
            thumb = {
                SliderDefaults.Thumb(
                    interactionSource = interactionSource,
                    isVertical = true,
                    thumbSize = BandThumbSize
                )
            },
            track = {
                SliderDefaults.CenteredTrack(
                    sliderState = it,
                    modifier = Modifier.width(56.dp),
                    trackCornerSize = corner(20.dp)
                )
            }
        )
    }
}

@Composable
private fun BandValue(state: SliderState, modifier: Modifier = Modifier) {
    val value by rememberBandText(state)

    Text(
        text = value,
        style = MaterialTheme.typography.headlineSmallEmphasized,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
        maxLines = 1,
        // the slider already says it
        modifier = modifier.clearAndSetSemantics {}
    )
}

/** How far the band is from the middle, which changes nothing to the sound. */
@Composable
private fun rememberBandText(state: SliderState) = LocalLocale.current.platformLocale.let { locale ->
    remember(state, locale) { derivedStateOf { bandText(state.value.roundToInt() - NEUTRAL.toInt(), locale) } }
}

private fun bandText(value: Int, locale: Locale): String =
    if (value == 0) "0" else String.format(locale, "%+d", value)

/** The curve goes through the thumbs. It's only drawn again when a band moves. */
@Composable
private fun Modifier.equalizerCurve(bands: List<SliderState>): Modifier {
    val color = MaterialTheme.colorScheme.tertiary
    val neutralColor = MaterialTheme.colorScheme.outlineVariant

    return drawWithCache {
        val line = Path()
        val area = Path()
        val stroke = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
        val fill = Brush.verticalGradient(listOf(color.copy(alpha = 0.32f), color.copy(alpha = 0f)))

        // the thumbs stay inside of the track
        val margin = BandThumbSize.height.toPx() / 2f
        val range = size.height - 2f * margin
        val step = size.width / bands.size

        fun y(index: Int): Float = margin + range * (1f - (bands[index].value / 100f).coerceIn(0f, 1f))

        onDrawBehind {
            line.rewind()
            line.moveTo(0f, y(0))
            line.lineTo(step / 2f, y(0))
            for (i in 1 until bands.size) {
                val startX = step * (i - 0.5f)
                val endX = startX + step
                line.cubicTo(startX + step * 0.5f, y(i - 1), endX - step * 0.5f, y(i), endX, y(i))
            }
            line.lineTo(size.width, y(bands.size - 1))

            area.rewind()
            area.addPath(line)
            area.lineTo(size.width, size.height)
            area.lineTo(0f, size.height)
            area.close()

            drawLine(
                color = neutralColor,
                start = center.copy(x = 0f),
                end = center.copy(x = size.width),
                strokeWidth = 1.dp.toPx()
            )
            drawPath(area, fill)
            drawPath(line, color, style = stroke)
        }
    }
}
