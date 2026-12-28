package me.kavishdevar.librepods.presentation.screens.intro

import android.content.res.Resources
import android.util.Log
import android.view.Surface
import androidx.compose.foundation.AndroidEmbeddedExternalSurface
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import me.kavishdevar.librepods.presentation.design.LocalBuzz
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.time.Duration.Companion.seconds

private const val TAG = "IntroStage"

/** The AirPods in three dimensions, in front of a shape that changes. A finger can turn them, and a tap makes them hurry. */
@Composable
internal fun IntroStage(state: IntroState, modifier: Modifier = Modifier) {
    val theme = MaterialTheme.colorScheme
    val colors = remember(theme) {
        // the inverse one is dark if the primary one is pale, and the other way around
        IntroColors(theme.primary, theme.inversePrimary, theme.tertiary, isDark = theme.surface.luminance() < 0.5f)
    }
    val resources = LocalResources.current
    val buzz by rememberUpdatedState(LocalBuzz.current)
    val scope = rememberCoroutineScope()
    val maxUnit = with(LocalDensity.current) { MAX_WIDTH.toPx() } / IntroTimeline.WIDTH
    val frames = remember { MutableStateFlow<IntroFrame?>(null) }

    LaunchedEffect(state.isReady, state.isPlaying) {
        if (state.isReady) state.play { buzz(it) }
    }
    LaunchedEffect(state) {
        // the texts wait for the scene: they can't do it forever
        withTimeoutOrNull(PATIENCE) { snapshotFlow { state.isReady }.first { it } } ?: state.fail()
    }
    LaunchedEffect(state, colors, maxUnit) {
        snapshotFlow { state.frame(colors, maxUnit) }.collect { frames.value = it }
    }

    Box(
        modifier = modifier
            .pointerInput(state) { detectTapGestures { state.hurry() } }
            .pointerInput(state) {
                detectDragGestures(
                    onDragEnd = { scope.launch { state.release() } },
                    onDragCancel = { scope.launch { state.release() } }
                ) { change, amount ->
                    change.consume()
                    // half a turn would take the whole width
                    val perPixel = PI.toFloat() / size.width
                    scope.launch { state.drag(Offset(amount.x, amount.y) * perPixel) }
                }
            }
            .backdrop(state, maxUnit, theme.primaryContainer, theme.primary, theme.tertiary)
            .clearAndSetSemantics { }
    ) {
        AndroidEmbeddedExternalSurface(modifier = Modifier.fillMaxSize(), isOpaque = false) {
            onSurface { surface, width, height ->
                state.window = IntSize(width, height)
                surface.onChanged { newWidth, newHeight -> state.window = IntSize(newWidth, newHeight) }
                // OpenGL belongs to one thread, and must not make the rest of the page wait
                val thread = Executors.newSingleThreadExecutor { Thread(it, TAG) }.asCoroutineDispatcher()
                try {
                    withContext(thread) { drawOn(surface, resources, frames) { state.isReady = true } }
                    // still there, but it can't be drawn on anymore
                    if (surface.isValid) state.fail()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: RuntimeException) {
                    Log.w(TAG, "can't show the introduction", e)
                    state.fail()
                } finally {
                    state.isReady = false
                    thread.close()
                }
            }
        }
    }
}

/** Until the surface goes away. */
private suspend fun drawOn(surface: Surface, resources: Resources, frames: Flow<IntroFrame?>, onShown: () -> Unit) =
    EglWindow(surface).use { window ->
        val renderer = IntroRenderer(resources)
        var isShown = false
        frames.filterNotNull().takeWhile { frame ->
            renderer.draw(frame)
            window.show()
        }.collect {
            if (!isShown) onShown()
            isShown = true
        }
    }

/** Null as long as it isn't known where to draw. */
private fun IntroState.frame(colors: IntroColors, maxUnit: Float): IntroFrame? {
    val size = window
    if (size.width == 0 || size.height == 0 || freeHeight <= 0) return null
    val turned = turn.value
    val unit = unit(size.width.toFloat(), maxUnit)
    return IntroFrame(time, turned.x, turned.y, size.width, size.height, middle(unit), unit, colors)
}

/** How many pixels one centimeter of the scene takes. */
private fun IntroState.unit(width: Float, maxUnit: Float) = minOf(width / IntroTimeline.WIDTH, freeHeight / IntroTimeline.HEIGHT, maxUnit)

/** What's shown at the end is in the middle of the free part, so where the case lands is a bit higher. */
private fun IntroState.middle(unit: Float) = freeTop + freeHeight / 2 + IntroTimeline.MIDDLE * unit

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val BackdropMorphs by lazy(LazyThreadSafetyMode.NONE) {
    listOf(MaterialShapes.Circle, MaterialShapes.Cookie4Sided, MaterialShapes.Cookie9Sided, MaterialShapes.Cookie12Sided)
        .zipWithNext { from, to -> Morph(from, to) }
}

/** The big shape, and the rings that go away from it. */
private fun Modifier.backdrop(state: IntroState, maxUnit: Float, color: Color, waveColor: Color, lastWaveColor: Color): Modifier {
    val path = Path()
    val matrix = Matrix()
    return drawBehind {
        if (state.freeHeight <= 0 || state.hasFailed) return@drawBehind
        val unit = state.unit(size.width, maxUnit)
        val middle = Offset(size.width / 2, state.middle(unit))
        // half of the width of the scene
        val half = IntroTimeline.WIDTH / 2 * unit
        val backdrop = IntroTimeline.backdrop(state.time)

        val shape = min(backdrop.morph.coerceAtLeast(0f).toInt(), BackdropMorphs.lastIndex)
        BackdropMorphs[shape].toPath(backdrop.morph - shape, path)
        val radius = backdrop.size * half
        matrix.reset()
        matrix.translate(middle.x, middle.y)
        matrix.rotateZ(backdrop.turn * 180 / PI.toFloat())
        // the shapes fill a square from 0 to 1
        matrix.scale(2 * radius, 2 * radius)
        matrix.translate(-0.5f, -0.5f)
        path.transform(matrix)
        drawPath(path, color)

        for (wave in backdrop.waves) {
            if (wave.strength > 0.01f) drawWave(wave, path, middle, half, if (wave.isTertiary) lastWaveColor else waveColor)
        }
    }
}

private fun DrawScope.drawWave(wave: Wave, path: Path, middle: Offset, half: Float, color: Color) {
    path.rewind()
    for (i in 0 until WAVE_POINTS) {
        val angle = i * 2 * PI.toFloat() / WAVE_POINTS
        val radius = wave.size * half * (1 + 0.025f * cos(wave.petals * angle + wave.size * 3))
        val x = middle.x + cos(angle) * radius
        val y = middle.y + sin(angle) * radius
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color, alpha = (wave.strength * 1.4f).coerceAtMost(1f), style = Stroke(half * 0.044f * wave.strength))
}

private const val WAVE_POINTS = 300
private val MAX_WIDTH = 560.dp
private val PATIENCE = 4.seconds
