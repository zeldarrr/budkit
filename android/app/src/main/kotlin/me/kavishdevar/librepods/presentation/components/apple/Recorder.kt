package me.kavishdevar.librepods.presentation.components.apple

import android.text.format.DateUtils
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import me.kavishdevar.librepods.R
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import me.kavishdevar.librepods.presentation.design.Feel
import me.kavishdevar.librepods.presentation.design.buzzing

private const val MAX_LEVELS = 240

private val IdleShapes = listOf(MaterialShapes.Cookie12Sided)
private val RecordingShapes = listOf(MaterialShapes.Square)
private val LevelShapes = listOf(MaterialShapes.Circle)

/** The last levels of the microphone, in a ring buffer that's only read while drawing. */
@Stable
internal class LevelHistory {
    private val levels = FloatArray(MAX_LEVELS)
    private var start = 0
    private var version by mutableIntStateOf(0)

    var size = 0
        private set

    val last: Float
        get() = if (size == 0) 0f else this[size - 1]

    operator fun get(index: Int) = levels[(start + index) % MAX_LEVELS]

    /** Has to be called while drawing, to draw again after each level. */
    fun observe() = version

    fun add(level: Float) {
        levels[(start + size) % MAX_LEVELS] = level.coerceIn(0f, 1f)
        if (size < MAX_LEVELS) size++ else start = (start + 1) % MAX_LEVELS
        version++
    }

    fun clear() {
        if (size == 0) return
        size = 0
        start = 0
        version++
    }

    companion object {
        val Saver = Saver<LevelHistory, FloatArray>(
            save = { history -> FloatArray(history.size) { history[it] } },
            restore = { levels -> LevelHistory().apply { levels.forEach(::add) } }
        )
    }
}

/** The newest level is at the end. */
@Composable
internal fun Waveform(history: LevelHistory, color: Color, modifier: Modifier = Modifier) {
    Spacer(
        modifier = modifier.drawBehind {
            history.observe()

            val spacing = 2.dp.toPx()
            val width = 3.dp.toPx()
            val minHeight = 6.dp.toPx()
            val radius = CornerRadius(width / 2f)

            var x = size.width - width
            var index = history.size - 1
            while (index >= 0 && x >= 0f) {
                val height = minHeight + history[index] * (size.height * 0.45f)
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x, center.y - height),
                    size = Size(width, height * 2f),
                    cornerRadius = radius
                )
                x -= width + spacing
                index--
            }
        }
    )
}

/** Starts and stops the recording. While it records, the circle around it follows the voice. */
@Composable
internal fun RecordButton(
    recording: Boolean,
    history: LevelHistory,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale = animateFloatAsState(
        targetValue = if (pressed) 0.9f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "pressScale"
    )
    val shapeScale = animateFloatAsState(
        targetValue = if (recording) 0.8f else 1f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "shapeScale"
    )

    Box(modifier = modifier.size(152.dp), contentAlignment = Alignment.Center) {
        if (recording) {
            MorphingBlob(
                shapes = LevelShapes,
                color = colors.errorContainer,
                animated = false,
                modifier = Modifier
                    .size(104.dp)
                    .graphicsLayer {
                        history.observe()
                        val scale = 1f + 0.45f * history.last
                        scaleX = scale
                        scaleY = scale
                    }
            )
        }

        Box(
            modifier = Modifier
                .size(104.dp)
                .graphicsLayer {
                    scaleX = pressScale.value
                    scaleY = pressScale.value
                }
                .clip(CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(),
                    role = Role.Button,
                    onClick = buzzing(Feel.CONFIRM, onClick)
                ),
            contentAlignment = Alignment.Center
        ) {
            MorphingBlob(
                shapes = if (recording) RecordingShapes else IdleShapes,
                color = if (recording) colors.error else colors.primary,
                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = shapeScale.value
                        scaleY = shapeScale.value
                    }
            )
            Icon(
                imageVector = if (recording) ExpressiveIcons.Stop else ExpressiveIcons.Mic,
                contentDescription = stringResource(if (recording) R.string.stop_recording else R.string.start_recording),
                modifier = Modifier.size(44.dp),
                tint = if (recording) colors.onError else colors.onPrimary
            )
        }
    }
}

/** How long it's been since [start]. */
@Composable
internal fun ElapsedTime(start: Instant, modifier: Modifier = Modifier) {
    var seconds by remember(start) { mutableLongStateOf((Clock.System.now() - start).inWholeSeconds.coerceAtLeast(0)) }

    LaunchedEffect(start) {
        while (true) {
            val elapsed = Clock.System.now() - start
            seconds = elapsed.inWholeSeconds.coerceAtLeast(0)
            // until the next second
            delay((1000 - elapsed.inWholeMilliseconds.mod(1000L)).milliseconds)
        }
    }

    Text(
        text = remember(seconds) { DateUtils.formatElapsedTime(seconds) },
        style = MaterialTheme.typography.displayLargeEmphasized.copy(fontFeatureSettings = "tnum"),
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        modifier = modifier
    )
}
