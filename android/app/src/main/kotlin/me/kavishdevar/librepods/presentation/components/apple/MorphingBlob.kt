package me.kavishdevar.librepods.presentation.components.apple

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.presentation.design.rememberReducedMotion
import me.kavishdevar.librepods.presentation.navigation.LocalIsCurrentEntry
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** What [MorphingBlob] cycles through. They have to stay the same instances, a new list restarts the blob. */
internal object BlobShapes {
    val Connected = listOf(
        MaterialShapes.Cookie9Sided,
        MaterialShapes.SoftBurst,
        MaterialShapes.Clover8Leaf,
        MaterialShapes.Cookie7Sided,
        MaterialShapes.Sunny
    )
    val Connecting = listOf(
        MaterialShapes.Cookie4Sided,
        MaterialShapes.SoftBurst,
        MaterialShapes.Cookie9Sided,
        MaterialShapes.Pentagon,
        MaterialShapes.Pill,
        MaterialShapes.Sunny,
        MaterialShapes.Oval
    )
    val Available = listOf(MaterialShapes.Cookie12Sided)
    val Disconnecting = listOf(MaterialShapes.Cookie4Sided)
    val Disconnected = listOf(MaterialShapes.Circle)

    val Accent = listOf(
        MaterialShapes.Cookie4Sided,
        MaterialShapes.Clover4Leaf,
        MaterialShapes.Cookie6Sided
    )
}

/** Whether the system removes animations. Loops that never end have to stop then, instead of spinning. */
internal suspend fun animationsRemoved(): Boolean =
    currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f

/**
 * A shape that goes to the next one of [shapes] every [interval] while [animated], and springs to the first one
 * when they change. It rests in between, and for good after a few of them when it's only there to look nice: a screen that
 * stays open doesn't draw anything then.
 *
 * The morph and the color are only read while drawing and the rotation only by the layer: nothing recomposes.
 */
@Composable
internal fun MorphingBlob(
    shapes: List<RoundedPolygon>,
    color: Color,
    modifier: Modifier = Modifier,
    animated: Boolean = LocalIsCurrentEntry.current,
    interval: Duration = 5.seconds,
    rotationStep: Float = 40f,
    animationSpec: FiniteAnimationSpec<Float> = MaterialTheme.motionScheme.slowSpatialSpec()
) {
    val state = remember { BlobState(shapes.first()) }
    val cycles = animated && !rememberReducedMotion()
    val animatedColor = animateColorAsState(color, MaterialTheme.motionScheme.slowEffectsSpec(), label = "blobColor")

    LaunchedEffect(shapes, cycles, interval) {
        var index = 0
        // a shape that stays has to be upright
        if (shapes.size == 1) launch { state.rotation.animateTo((state.rotation.value / 360f).roundToInt() * 360f, animationSpec) }
        state.morphTo(shapes[index], animationSpec)

        // the fast ones say that something is going on, they last as long as it does
        var remaining = if (interval >= DECORATIVE_INTERVAL) DECORATIVE_ROUNDS else Int.MAX_VALUE
        while (cycles && shapes.size > 1 && remaining-- > 0 && !animationsRemoved()) {
            delay(interval)
            index = (index + 1) % shapes.size
            launch { state.rotation.animateTo(state.rotation.targetValue + rotationStep, animationSpec) }
            state.morphTo(shapes[index], animationSpec)
        }
    }

    Spacer(
        modifier = modifier
            .graphicsLayer { rotationZ = state.rotation.value }
            .drawBehind { drawPath(state.path(size), animatedColor.value) }
    )
}

private val DECORATIVE_INTERVAL = 5.seconds
private const val DECORATIVE_ROUNDS = 3

internal class BlobState(private var target: RoundedPolygon) {
    val rotation = Animatable(0f)

    private var morph by mutableStateOf(Morph(target, target))
    private val progress = Animatable(1f)

    private val path = Path()
    private val matrix = Matrix()

    suspend fun morphTo(shape: RoundedPolygon, animationSpec: FiniteAnimationSpec<Float>) {
        if (shape != target) {
            morph = Morph(target, shape)
            target = shape
            progress.snapTo(0f)
        }
        progress.animateTo(1f, animationSpec)
    }

    // the shapes are normalized: they fill a square of 1x1
    fun path(size: Size): Path {
        morph.toPath(progress.value, path)
        matrix.reset()
        matrix.scale(size.width, size.height)
        path.transform(matrix)
        return path
    }
}
