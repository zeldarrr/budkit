package me.kavishdevar.librepods.presentation.components.apple

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.data.apple.AppleMotionReport
import me.kavishdevar.librepods.core.utils.HeadTracking
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.design.LocalDesign
import me.kavishdevar.librepods.presentation.design.sectionHeader
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds

private const val MAX_POINTS = 100
private const val MIN_RANGE = 2.5f

/** What the head has to exceed for a gesture. */
private const val GESTURE_THRESHOLD = 0.85f

private val PitchWidth = 3.5.dp
private val YawWidth = 2.dp

/** The last angular velocities, in a ring buffer so that a report doesn't allocate or recompose anything. */
@Stable
internal class MotionHistory {
    private val pitch = FloatArray(MAX_POINTS)
    private val yaw = FloatArray(MAX_POINTS)
    private var start = 0
    private var version by mutableIntStateOf(0)

    var size = 0
        private set
    var range = MIN_RANGE
        private set

    /** What's displayed as text, which nobody can read 50 times per second. */
    var readout by mutableStateOf(Readout(0f, 0f, MIN_RANGE))
        private set

    fun pitchAt(index: Int) = pitch[(start + index) % MAX_POINTS]
    fun yawAt(index: Int) = yaw[(start + index) % MAX_POINTS]

    /** Has to be called while drawing, to draw again after each report. */
    fun observe() = version

    fun add(report: AppleMotionReport) {
        val q = report.quaternion
        // there's no orientation yet
        if (q[0] == 0f && q[1] == 0f && q[2] == 0f && q[3] == 1f) return

        val (nod, _, turn) = report.headRotationRate()
        val index = (start + size) % MAX_POINTS
        pitch[index] = nod
        yaw[index] = -turn
        if (size < MAX_POINTS) size++ else start = (start + 1) % MAX_POINTS

        var max = 0f
        for (i in 0 until size) max = maxOf(max, abs(pitch[i]), abs(yaw[i]))
        // in steps, a scale that follows each movement can't be read
        range = MIN_RANGE
        while (range < max * 1.1f) range *= 2

        version++
    }

    fun updateReadout() {
        if (size > 0) readout = Readout(pitchAt(size - 1), yawAt(size - 1), range)
    }

    data class Readout(val pitch: Float, val yaw: Float, val range: Float)
}

@Composable
internal fun rememberMotionHistory(): MotionHistory {
    val history = remember { MotionHistory() }

    LaunchedEffect(history) {
        launch { HeadTracking.motionReport.filterNotNull().collect(history::add) }
        launch { HeadTracking.motionReport.sample(250.milliseconds).collect { history.updateReadout() } }
    }

    return history
}

/** How fast the head turns, with the speed that a gesture needs. */
@Composable
internal fun AngularVelocityPlot(history: MotionHistory, modifier: Modifier = Modifier) {
    val material = LocalDesign.current.system == DesignSystem.Material
    val colors = MaterialTheme.colorScheme

    val pitchColor = colors.primary
    val yawColor = colors.tertiary
    val gridColor = colors.onSurface.copy(alpha = 0.08f)
    val axisColor = colors.onSurface.copy(alpha = 0.25f)
    val thresholdColor = colors.onSurface.copy(alpha = 0.3f)

    val title = stringResource(R.string.angular_velocity)

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = title,
            color = if (material) colors.primary else colors.sectionHeader,
            style = MaterialTheme.typography.labelMediumEmphasized,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = if (material) 12.dp else 4.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surfaceContainerHigh, RoundedCornerShape(28.dp))
                .padding(16.dp)
        ) {
            Legend(history = history, pitchColor = pitchColor, yawColor = yawColor)

            Spacer(modifier = Modifier.height(12.dp))

            Box {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .semantics { contentDescription = title }
                        .drawWithCache {
                            val zeroY = size.height / 2f
                            val xScale = size.width / (MAX_POINTS - 1)

                            val pitchPath = Path()
                            val yawPath = Path()
                            val pitchStroke = Stroke(width = PitchWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            val yawStroke = Stroke(width = YawWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()), 0f)
                            val hairline = 1.dp.toPx()

                            onDrawBehind {
                                history.observe()
                                val yScale = size.height * 0.45f / history.range

                                for (step in -2..2) {
                                    val y = zeroY - step / 2f * size.height * 0.45f
                                    drawLine(
                                        color = if (step == 0) axisColor else gridColor,
                                        start = Offset(0f, y),
                                        end = Offset(size.width, y),
                                        strokeWidth = hairline
                                    )
                                }
                                for (side in -1..1 step 2) {
                                    val y = zeroY + side * GESTURE_THRESHOLD * yScale
                                    drawLine(
                                        color = thresholdColor,
                                        start = Offset(0f, y),
                                        end = Offset(size.width, y),
                                        strokeWidth = hairline,
                                        pathEffect = dashEffect
                                    )
                                }

                                if (history.size < 2) return@onDrawBehind

                                pitchPath.rewind()
                                yawPath.rewind()
                                for (i in 0 until history.size) {
                                    val x = i * xScale
                                    val pitchY = zeroY - history.pitchAt(i) * yScale
                                    val yawY = zeroY - history.yawAt(i) * yScale
                                    if (i == 0) {
                                        pitchPath.moveTo(x, pitchY)
                                        yawPath.moveTo(x, yawY)
                                    } else {
                                        pitchPath.lineTo(x, pitchY)
                                        yawPath.lineTo(x, yawY)
                                    }
                                }
                                drawPath(path = pitchPath, color = pitchColor, style = pitchStroke)
                                drawPath(path = yawPath, color = yawColor, style = yawStroke)
                            }
                        }
                )
                Text(
                    text = String.format(LocalLocale.current.platformLocale, "±%.1f", history.readout.range),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        // the highest line of the grid is above it
                        .padding(top = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun Legend(history: MotionHistory, pitchColor: Color, yawColor: Color) {
    val locale = LocalLocale.current.platformLocale
    val readout = history.readout

    // each one has its half of the row, so that the numbers can change without moving anything
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // the lines also have different widths, the colors of the wallpaper can be close to each other
        LegendItem(
            color = pitchColor,
            width = PitchWidth,
            label = stringResource(R.string.pitch),
            value = String.format(locale, "%+.2f rad/s", readout.pitch),
            modifier = Modifier.weight(1f)
        )
        LegendItem(
            color = yawColor,
            width = YawWidth,
            label = stringResource(R.string.yaw),
            value = String.format(locale, "%+.2f rad/s", readout.yaw),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun LegendItem(color: Color, width: Dp, label: String, value: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Spacer(
            modifier = Modifier
                .width(16.dp)
                .height(width)
                .background(color, CircleShape)
        )
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}
