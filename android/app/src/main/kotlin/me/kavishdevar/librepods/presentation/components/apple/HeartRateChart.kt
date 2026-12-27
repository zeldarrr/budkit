package me.kavishdevar.librepods.presentation.components.apple

import android.text.format.DateFormat
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.database.heartrate.HeartRateBucket
import me.kavishdevar.librepods.presentation.design.LocalDesign
import me.kavishdevar.librepods.presentation.design.sectionHeader
import me.kavishdevar.librepods.presentation.viewmodel.HeartRateHistory
import me.kavishdevar.librepods.presentation.viewmodel.HeartRateRange
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Instant
import kotlin.time.toJavaInstant

@Composable
fun HeartRateHistorySection(
    range: HeartRateRange,
    onRangeChange: (HeartRateRange) -> Unit,
    history: HeartRateHistory?
) {
    val design = LocalDesign.current
    val m3eEnabled = design.system == DesignSystem.Material

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.heart_rate_history),
            color = if (m3eEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.sectionHeader,
            style = MaterialTheme.typography.labelMediumEmphasized,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = if (m3eEnabled) 12.dp else 4.dp)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
        ) {
            HeartRateRange.entries.forEachIndexed { index, option ->
                ToggleButton(
                    checked = range == option,
                    onCheckedChange = { if (it) onRangeChange(option) },
                    shapes = when (index) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        HeartRateRange.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    colors = ToggleButtonDefaults.colors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .semantics { role = Role.RadioButton }
                ) {
                    Text(
                        text = stringResource(
                            when (option) {
                                HeartRateRange.HOUR -> R.string.heart_rate_range_hour
                                HeartRateRange.DAY -> R.string.heart_rate_range_day
                                HeartRateRange.WEEK -> R.string.heart_rate_range_week
                            }
                        ),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            shape = RoundedCornerShape(28.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 320.dp)
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                when {
                    history == null -> {}
                    history.buckets.isEmpty() -> Text(
                        text = stringResource(R.string.no_heart_rate_data),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    else -> HeartRateChart(history = history)
                }
            }
        }
    }
}

@Composable
private fun HeartRateChart(history: HeartRateHistory) {
    val locale = LocalLocale.current.platformLocale
    val zone = remember { ZoneId.systemDefault() }

    val minBpm = remember(history) { history.buckets.minOf { it.minBpm } }
    val maxBpm = remember(history) { history.buckets.maxOf { it.maxBpm } }
    val averageBpm = remember(history) {
        (
            history.buckets.sumOf { it.averageBpm * it.sampleCount } /
                history.buckets.sumOf { it.sampleCount }
            ).roundToInt()
    }

    var selectedStart by remember(history.range) { mutableStateOf<Instant?>(null) }
    val selectedBucket = remember(history) {
        derivedStateOf { history.buckets.find { it.startTime == selectedStart } }
    }
    val selected by selectedBucket

    val periodFormatter = remember(history.range, locale) {
        localizedFormatter(locale, if (history.range == HeartRateRange.HOUR) "jm" else "EEEjm")
    }
    val periodStart = selected?.startTime ?: history.start
    val periodEnd = selected?.let { it.startTime + history.range.bucket } ?: history.end
    val periodText = stringResource(
        R.string.heart_rate_period,
        periodFormatter.format(periodStart.toZonedDateTime(zone)),
        periodFormatter.format(periodEnd.toZonedDateTime(zone))
    )

    val chartDescription = stringResource(
        R.string.heart_rate_chart_description,
        minBpm,
        averageBpm,
        maxBpm
    )

    val material = LocalDesign.current.system == DesignSystem.Material

    Column(modifier = Modifier.fillMaxWidth()) {
        // of the bucket under the finger, or of everything
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (material) 4.dp else 0.dp)
        ) {
            HeartRateStat(
                label = stringResource(R.string.minimum),
                bpm = selected?.minBpm ?: minBpm,
                position = StatPosition.START,
                modifier = Modifier.weight(1f)
            )
            HeartRateStat(
                label = stringResource(R.string.average),
                bpm = selected?.averageBpm?.roundToInt() ?: averageBpm,
                position = StatPosition.MIDDLE,
                modifier = Modifier.weight(1f)
            )
            HeartRateStat(
                label = stringResource(R.string.maximum),
                bpm = selected?.maxBpm ?: maxBpm,
                position = StatPosition.END,
                modifier = Modifier.weight(1f)
            )
        }

        Text(
            text = periodText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = if (material) 12.dp else 4.dp, bottom = 12.dp)
        )

        HeartRatePlot(
            history = history,
            minBpm = minBpm,
            maxBpm = maxBpm,
            selected = selectedBucket,
            onSelect = { selectedStart = it },
            zone = zone,
            locale = locale,
            modifier = Modifier
                .fillMaxWidth()
                .height(216.dp)
                .semantics { contentDescription = chartDescription }
        )

        Text(
            text = stringResource(R.string.heart_rate_chart_legend),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

private enum class StatPosition { START, MIDDLE, END }

@Composable
private fun HeartRateStat(
    label: String,
    bpm: Int,
    position: StatPosition,
    modifier: Modifier = Modifier
) {
    if (LocalDesign.current.system != DesignSystem.Material) {
        Column(modifier = modifier.semantics(mergeDescendants = true) {}) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = stringResource(R.string.heart_rate_bpm, bpm),
                style = MaterialTheme.typography.titleMediumEmphasized
            )
        }
        return
    }

    val average = position == StatPosition.MIDDLE
    val contentColor = if (average) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer
    val description = stringResource(R.string.heart_rate_bpm, bpm)

    Column(
        modifier = modifier
            .background(
                color = if (average) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                shape = when (position) {
                    StatPosition.START -> RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = 6.dp, bottomEnd = 6.dp)
                    StatPosition.MIDDLE -> RoundedCornerShape(6.dp)
                    StatPosition.END -> RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 20.dp, bottomEnd = 20.dp)
                }
            )
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .clearAndSetSemantics { contentDescription = "$label, $description" }
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = bpm.toString(),
            style = MaterialTheme.typography.headlineLargeEmphasized,
            color = contentColor,
            autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 32.sp),
            maxLines = 1
        )
    }
}

@Composable
private fun HeartRatePlot(
    history: HeartRateHistory,
    minBpm: Int,
    maxBpm: Int,
    selected: State<HeartRateBucket?>,
    onSelect: (Instant?) -> Unit,
    zone: ZoneId,
    locale: Locale,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    val seriesColor = MaterialTheme.colorScheme.primary
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val crosshairColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)

    val bpmTicks = remember(minBpm, maxBpm) { createBpmTicks(minBpm, maxBpm) }
    val bpmLabels = remember(bpmTicks, labelStyle, textMeasurer) {
        bpmTicks.map { it to textMeasurer.measure(it.toString(), labelStyle) }
    }
    val timeLabels = remember(history.range, history.start, zone, locale, labelStyle, textMeasurer) {
        val formatter = localizedFormatter(
            locale,
            if (history.range == HeartRateRange.WEEK) "EEE" else "jm"
        )
        createTimeTicks(history, zone).map {
            it.toInstant().toEpochMilli() to textMeasurer.measure(formatter.format(it), labelStyle)
        }
    }

    val bpmLabelWidth = bpmLabels.maxOf { (_, layout) -> layout.size.width }
    val labelHeight = bpmLabels.maxOf { (_, layout) -> layout.size.height }

    val startMillis = history.start.toEpochMilliseconds()
    val durationMillis = history.range.duration.inWholeMilliseconds.toFloat()
    val bucketMillis = history.range.bucket.inWholeMilliseconds

    fun fractionOf(epochMillis: Long): Float = (epochMillis - startMillis) / durationMillis
    fun centerFraction(bucket: HeartRateBucket): Float =
        fractionOf(bucket.startTime.toEpochMilliseconds() + bucketMillis / 2)

    val currentOnSelect by rememberUpdatedState(onSelect)
    val nearestBucket by rememberUpdatedState({ x: Float, plotWidth: Float ->
        history.buckets.minBy { abs(centerFraction(it) * plotWidth - x) }.startTime
    })

    // the line is drawn from left to right when the period changes
    val reveal = remember(history.range) { Animatable(0f) }
    val revealSpec = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
    LaunchedEffect(reveal) { reveal.animateTo(1f, revealSpec) }

    Spacer(
        modifier = modifier
            .pointerInput(bpmLabelWidth, selected) {
                val plotWidth = size.width - bpmLabelWidth - 8.dp.toPx()
                detectTapGestures { position ->
                    val nearest = nearestBucket(position.x, plotWidth)
                    currentOnSelect(nearest.takeIf { it != selected.value?.startTime })
                }
            }
            .pointerInput(bpmLabelWidth) {
                val plotWidth = size.width - bpmLabelWidth - 8.dp.toPx()
                detectHorizontalDragGestures(
                    onDragStart = { currentOnSelect(nearestBucket(it.x, plotWidth)) }
                ) { change, _ ->
                    change.consume()
                    currentOnSelect(nearestBucket(change.position.x, plotWidth))
                }
            }
            .drawWithCache {
                val plotWidth = size.width - bpmLabelWidth - 8.dp.toPx()
                val plotTop = labelHeight / 2f
                val plotBottom = size.height - labelHeight - 8.dp.toPx()

                fun yOf(bpm: Float): Float =
                    plotBottom - (bpm - bpmTicks.first) / (bpmTicks.last - bpmTicks.first) * (plotBottom - plotTop)

                // everything that depends on the data, so that moving the crosshair only draws
                val bands = Path()
                val averages = Path()
                val lonelyBuckets = mutableListOf<Offset>()

                contiguousRuns(history.buckets, bucketMillis).forEach { run ->
                    if (run.size == 1) {
                        val bucket = run.single()
                        val x = centerFraction(bucket) * plotWidth
                        val bandWidth = bucketMillis / durationMillis * plotWidth
                        bands.addRect(
                            Rect(
                                left = x - bandWidth / 2f,
                                top = yOf(bucket.maxBpm.toFloat()),
                                right = x + bandWidth / 2f,
                                bottom = yOf(bucket.minBpm.toFloat())
                            )
                        )
                        lonelyBuckets += Offset(x, yOf(bucket.averageBpm.toFloat()))
                    } else {
                        run.forEachIndexed { index, bucket ->
                            val x = centerFraction(bucket) * plotWidth
                            val yMax = yOf(bucket.maxBpm.toFloat())
                            val yAverage = yOf(bucket.averageBpm.toFloat())
                            if (index == 0) {
                                bands.moveTo(x, yMax)
                                averages.moveTo(x, yAverage)
                            } else {
                                bands.lineTo(x, yMax)
                                averages.lineTo(x, yAverage)
                            }
                        }
                        run.asReversed().forEach { bucket ->
                            bands.lineTo(centerFraction(bucket) * plotWidth, yOf(bucket.minBpm.toFloat()))
                        }
                        bands.close()
                    }
                }

                val averageStroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val bandColor = seriesColor.copy(alpha = 0.15f)

                onDrawBehind {
                    bpmLabels.forEach { (bpm, layout) ->
                        val y = yOf(bpm.toFloat())
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(plotWidth, y),
                            strokeWidth = 1.dp.toPx()
                        )
                        drawText(
                            textLayoutResult = layout,
                            topLeft = Offset(size.width - layout.size.width, y - layout.size.height / 2f)
                        )
                    }

                    timeLabels.forEach { (epochMillis, layout) ->
                        val x = fractionOf(epochMillis) * plotWidth
                        drawLine(
                            color = gridColor,
                            start = Offset(x, plotTop),
                            end = Offset(x, size.height),
                            strokeWidth = 1.dp.toPx()
                        )
                        val labelStart = x + 4.dp.toPx()
                        if (labelStart + layout.size.width <= plotWidth) {
                            drawText(
                                textLayoutResult = layout,
                                topLeft = Offset(labelStart, size.height - layout.size.height)
                            )
                        }
                    }

                    clipRect(right = size.width * reveal.value) {
                        drawPath(path = bands, color = bandColor)
                        drawPath(path = averages, color = seriesColor, style = averageStroke)
                        lonelyBuckets.forEach { drawCircle(color = seriesColor, radius = 4.dp.toPx(), center = it) }
                    }

                    selected.value?.let { bucket ->
                        val x = centerFraction(bucket) * plotWidth
                        val center = Offset(x, yOf(bucket.averageBpm.toFloat()))
                        drawLine(
                            color = crosshairColor,
                            start = Offset(x, plotTop),
                            end = Offset(x, plotBottom),
                            strokeWidth = 1.dp.toPx()
                        )
                        drawCircle(color = surfaceColor, radius = 7.dp.toPx(), center = center)
                        drawCircle(color = seriesColor, radius = 5.dp.toPx(), center = center)
                    }
                }
            }
    )
}

private fun contiguousRuns(
    buckets: List<HeartRateBucket>,
    bucketMillis: Long
): List<List<HeartRateBucket>> {
    val runs = mutableListOf<MutableList<HeartRateBucket>>()
    buckets.forEach { bucket ->
        val previous = runs.lastOrNull()?.last()
        if (previous != null && (bucket.startTime - previous.startTime).inWholeMilliseconds == bucketMillis) {
            runs.last().add(bucket)
        } else {
            runs.add(mutableListOf(bucket))
        }
    }
    return runs
}

private fun createBpmTicks(minBpm: Int, maxBpm: Int): IntProgression {
    val interval = when (maxBpm - minBpm) {
        in 0..30 -> 10
        in 31..80 -> 20
        else -> 50
    }
    val lowest = minBpm / interval * interval
    val highest = (maxBpm / interval + 1) * interval
    return lowest..highest step interval
}

private fun createTimeTicks(history: HeartRateHistory, zone: ZoneId): List<ZonedDateTime> {
    val start = history.start.toZonedDateTime(zone)
    val end = history.end.toZonedDateTime(zone)

    val ticks = when (history.range) {
        HeartRateRange.HOUR -> generateSequence(start.truncatedTo(ChronoUnit.HOURS)) { it.plusMinutes(15) }
        HeartRateRange.DAY -> generateSequence(start.truncatedTo(ChronoUnit.DAYS)) { it.plusHours(6) }
        HeartRateRange.WEEK -> generateSequence(start.truncatedTo(ChronoUnit.DAYS)) { it.plusDays(1) }
    }
    return ticks
        .dropWhile { it < start }
        .takeWhile { it < end }
        .toList()
}

private fun Instant.toZonedDateTime(zone: ZoneId): ZonedDateTime = toJavaInstant().atZone(zone)

private fun localizedFormatter(locale: Locale, skeleton: String): DateTimeFormatter =
    DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
