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

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.graphics.shapes.Morph
import kotlinx.coroutines.channels.Channel
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.audio.SceneCamera
import me.kavishdevar.librepods.audio.SceneView
import me.kavishdevar.librepods.audio.SoundLevels
import me.kavishdevar.librepods.audio.SpatialScene
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private const val HEAD_RADIUS = 0.36f
/** Where the head is, from the top. What is closer takes more space, so that's above the middle. */
private const val CENTER = 0.37f
private const val FLOOR = -0.52f
private const val FLOOR_RADIUS = 1.9f
private const val SHADOW = 0.28f
private const val MAX_FRAME_TIME = 0.1f // s

private const val GAZE_POINTS = 13
private const val GAZE_ANGLE = 0.5f
private const val GAZE_DISTANCE = 1.25f
private const val SMILE_POINTS = 9

/** Draws a [SpatialScene] again only when something in it moves. */
@Stable
class SpatialStageState {
    val scene = SpatialScene()

    private var version by mutableIntStateOf(0)
    private val news = Channel<Unit>(Channel.CONFLATED)

    /** Something is about to move. */
    fun wake() {
        news.trySend(Unit)
    }

    /** Has to be called while drawing. */
    internal fun observe() = version

    internal suspend fun animate() {
        var last = withFrameNanos { it }
        while (true) {
            var isMoving = false
            withFrameNanos { now ->
                isMoving = scene.advance(((now - last) / 1e9f).coerceIn(0f, MAX_FRAME_TIME))
                last = now
                if (isMoving) version++
            }
            if (!isMoving) news.receive()
        }
    }
}

/**
 * The listener in the middle of the sounds, with the waves that go to them. It can be turned with a finger.
 *
 * The sounds are shapes that get spikes with the music, and the AirPods grow with what their ear gets.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SpatialStage(state: SpatialStageState, view: SceneView, spins: Boolean, description: String, modifier: Modifier = Modifier) {
    // the first letters of the center, the left and the right
    val names = listOf(R.string.spatial_view_center, R.string.left, R.string.right).map { stringResource(it).take(1) }
    val measurer = rememberTextMeasurer()
    val letterStyle = MaterialTheme.typography.titleLargeEmphasized
    LaunchedEffect(state) { state.animate() }
    LaunchedEffect(state, view) {
        state.scene.lookFrom(view)
        state.wake()
    }

    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .semantics { contentDescription = description }
            .pointerInput(state) {
                detectHorizontalDragGestures(
                    onDragEnd = { state.scene.release(); state.wake() },
                    onDragCancel = { state.scene.release(); state.wake() }
                ) { change, amount ->
                    change.consume()
                    state.scene.drag(-amount / size.width * PI.toFloat())
                    state.wake()
                }
            }
    ) {
        // Circles around the head look the same from everywhere, so they never have to be drawn again.
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer()
                .drawBehind {
                    val camera = SceneCamera()
                    drawFloorCircle(camera, 0f, 0f, FLOOR_RADIUS, colors.surfaceContainerHigh)
                    drawFloorCircle(camera, 0f, 0f, SpatialScene.DISTANCE, colors.surfaceContainerHighest)
                    drawFloorCircle(camera, 0f, 0f, 0.95f, colors.surfaceContainerHigh)
                }
        )

        Spacer(
            modifier = Modifier
                .fillMaxSize()
                // AirPods send 50 poses per second, a faster screen has nothing more to show
                .preferredFrameRate(60f)
                .graphicsLayer()
                .drawWithCache {
                    val letters = names.map { measurer.measure(it, letterStyle) }
                    val letterColors = listOf(colors.onPrimary, colors.onSecondary, colors.onTertiary)
                    val painter = StagePainter(state.scene, spins)
                    val floor = floorEdge(size)
                    val shapeColors = listOf(colors.primary, colors.secondary, colors.tertiary)
                    val waveStroke = Stroke(width = size.minDimension * 0.011f)
                    val gazeStroke = Stroke(width = size.minDimension * 0.03f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    val smileStroke = Stroke(width = size.minDimension * 0.012f, cap = StrokeCap.Round, join = StrokeJoin.Round)

                    onDrawBehind {
                        state.observe()
                        with(painter) {
                            start()
                            drawBass(colors.primary, waveStroke)
                            clipPath(floor) { drawWaves(shapeColors, waveStroke) }
                            drawGaze(colors.primary, gazeStroke)
                            drawShadows(colors.scrim)
                            drawSounds(shapeColors, letters, letterColors, isBehindHead = true)
                            drawHead(colors.primaryContainer, colors.onPrimaryContainer, colors.primary, smileStroke)
                            drawSounds(shapeColors, letters, letterColors, isBehindHead = false)
                        }
                    }
                }
        )
    }
}

/** A circle that lies on the floor. */
private fun DrawScope.drawFloorCircle(
    camera: SceneCamera, x: Float, y: Float, radius: Float, color: Color, alpha: Float = 1f, stroke: Stroke? = null
) {
    camera.project(x, y, FLOOR)
    val centerX = size.width / 2 + camera.x * size.width
    val halfWidth = radius * camera.scale * size.width
    // the points that are the furthest and the closest, for the camera
    val (top, bottom) = camera.floorBounds(x, y, radius, FLOOR)
    val origin = size.height * CENTER
    val topLeft = Offset(centerX - halfWidth, origin + top * size.width)
    val ovalSize = Size(halfWidth * 2, (bottom - top) * size.width)
    if (stroke == null) drawOval(color, topLeft, ovalSize, alpha) else drawOval(color, topLeft, ovalSize, alpha, stroke)
}

/** The edge of the floor, which the waves don't leave. */
private fun floorEdge(size: Size) = Path().apply {
    val camera = SceneCamera()
    camera.project(0f, 0f, FLOOR)
    val halfWidth = FLOOR_RADIUS * camera.scale * size.width
    val (top, bottom) = camera.floorBounds(0f, 0f, FLOOR_RADIUS, FLOOR)
    val origin = size.height * CENTER
    addOval(Rect(size.width / 2 - halfWidth, origin + top * size.width, size.width / 2 + halfWidth, origin + bottom * size.width))
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private class StagePainter(private val scene: SpatialScene, private val spins: Boolean) {
    private val camera = SceneCamera()

    // one for each level: calm, then loud
    private val morphs = listOf(
        Morph(MaterialShapes.Cookie9Sided, MaterialShapes.SoftBurst),
        Morph(MaterialShapes.Clover4Leaf, MaterialShapes.Clover8Leaf),
        Morph(MaterialShapes.Cookie4Sided, MaterialShapes.Sunny)
    )
    // for each sound, there are at most as many as levels
    private val shapes = List(SoundLevels.CHANNELS) { Path() }
    private val shownLevels = FloatArray(SoundLevels.CHANNELS) { -1f }
    private val shownColors = IntArray(SoundLevels.CHANNELS) { -1 }

    private val headShape = Morph(MaterialShapes.Cookie12Sided, MaterialShapes.Cookie12Sided).toPath(0f)
    private val gaze = Path()
    private val smile = Path()

    fun start() {
        camera.turn(scene.cameraHeading)
        scene.sounds.forEachIndexed { i, sound ->
            val level = scene.levels[sound.level]
            // a smaller change can't be seen, and this is what takes the longest
            if (sound.color == shownColors[i] && abs(level - shownLevels[i]) < 0.03f) return@forEachIndexed
            shownLevels[i] = level
            shownColors[i] = sound.color
            morphs[sound.color].toPath(level, shapes[i])
        }
    }

    private fun DrawScope.toX() = size.width / 2 + camera.x * size.width
    private fun DrawScope.toY() = size.height * CENTER + camera.y * size.width

    /** Under the listener, for the beat. */
    fun DrawScope.drawBass(color: Color, stroke: Stroke) {
        val level = scene.bass
        if (level <= 0f) return
        val radius = 0.42f + 0.52f * level
        drawFloorCircle(camera, 0f, 0f, radius, color, 0.10f + 0.25f * level)
        drawFloorCircle(camera, 0f, 0f, radius, color, 0.6f * level, stroke)
    }

    fun DrawScope.drawWaves(colors: List<Color>, stroke: Stroke) {
        for (sound in scene.sounds) {
            for (i in 0 until SpatialScene.WAVES) {
                val wave = sound.waves[i]
                if (wave <= 0f) continue
                val progress = scene.wavePhase + i.toFloat() / SpatialScene.WAVES
                // only a hint, the shapes above are what matters
                val alpha = 0.28f * wave * (1 - progress) * (1 - progress)
                drawFloorCircle(camera, sound.x, sound.y, 0.14f + 0.5f * progress, colors[sound.color], alpha, stroke)
            }
        }
    }

    /** Where the listener faces, on the floor. */
    fun DrawScope.drawGaze(color: Color, stroke: Stroke) {
        gaze.rewind()
        val (x, y, z, w) = scene.head
        // the front of the head in the room
        val frontX = 2 * (x * y - z * w)
        val frontY = 1 - 2 * (x * x + z * z)
        for (i in 0 until GAZE_POINTS) {
            val angle = (i / (GAZE_POINTS - 1f) * 2 - 1) * GAZE_ANGLE
            val directionX = frontX * cos(angle) + frontY * sin(angle)
            val directionY = -frontX * sin(angle) + frontY * cos(angle)
            camera.project(directionX * GAZE_DISTANCE, directionY * GAZE_DISTANCE, FLOOR)
            if (i == 0) gaze.moveTo(toX(), toY()) else gaze.lineTo(toX(), toY())
        }
        drawPath(gaze, color, style = stroke)
        camera.project(0f, 0f, FLOOR)
        gaze.lineTo(toX(), toY())
        gaze.close()
        drawPath(gaze, color, alpha = 0.18f)
    }

    fun DrawScope.drawShadows(color: Color) {
        for (sound in scene.sounds) drawFloorCircle(camera, sound.x, sound.y, 0.17f, color, SHADOW)
        drawFloorCircle(camera, 0f, 0f, HEAD_RADIUS * 0.8f, color, SHADOW)
    }

    fun DrawScope.drawSounds(colors: List<Color>, letters: List<TextLayoutResult>, letterColors: List<Color>, isBehindHead: Boolean) {
        scene.sounds.forEachIndexed { index, sound ->
            camera.project(sound.x, sound.y, 0f)
            if (camera.depth > 0f != isBehindHead) return@forEachIndexed
            val level = scene.levels[sound.level]
            val isAmbience = sound.gain < 0.5f
            // the ambience is quieter
            val width = (if (isAmbience) 0.36f else if (sound.gain < 1f) 0.44f else 0.56f) * (0.72f + 0.88f * level) * camera.scale * size.width
            val x = toX()
            val y = toY()
            val turn = if (spins) (scene.time * 24f) % 360f * (if (sound.color == 1) -1 else 1) else 0f
            withTransform({
                translate(x, y)
                rotate(turn, Offset.Zero)
                scale(width, width, Offset.Zero)
                translate(-0.5f, -0.5f)
            }) {
                drawPath(shapes[index], colors[sound.color], alpha = if (isAmbience) 0.55f else 1f)
            }
            // upright, unlike the shape
            val letter = letters[sound.speaker.ordinal]
            val zoom = width * 0.42f / letter.size.height
            withTransform({
                translate(x, y)
                scale(zoom, zoom, Offset.Zero)
            }) {
                drawText(letter, letterColors[sound.color], Offset(-letter.size.width / 2f, -letter.size.height / 2f))
            }
        }
    }

    fun DrawScope.drawHead(skin: Color, face: Color, buds: Color, smileStroke: Stroke) {
        val head = scene.head
        camera.project(0f, 0f, 0f)
        val centerX = toX()
        val centerY = toY()
        val radius = HEAD_RADIUS * camera.scale * size.width

        drawBuds(head, buds, areBehind = true)

        withTransform({
            translate(centerX, centerY)
            scale(radius * 2.1f, radius * 2.1f, Offset.Zero)
            translate(-0.5f, -0.5f)
        }) { drawPath(headShape, skin) }

        // the face, when it's on this side
        for (side in -1..1 step 2) {
            camera.projectHead(head, side * 0.34f * HEAD_RADIUS, 0.92f * HEAD_RADIUS, 0.14f * HEAD_RADIUS)
            val facing = -camera.depth / HEAD_RADIUS
            if (facing <= 0.05f) continue
            val eye = Size(radius * 0.17f * (0.35f + 0.65f * facing), radius * 0.34f)
            drawRoundRect(
                face, Offset(toX() - eye.width / 2, toY() - eye.height / 2), eye,
                CornerRadius(eye.width / 2), alpha = (facing * 6).coerceAtMost(1f)
            )
        }
        smile.rewind()
        var started = false
        for (i in 0 until SMILE_POINTS) {
            val t = i / (SMILE_POINTS - 1f) * 2 - 1
            val angle = t * 0.42f
            camera.projectHead(
                head, sin(angle) * HEAD_RADIUS, cos(angle) * 0.92f * HEAD_RADIUS, (-0.4f + 0.13f * t * t) * HEAD_RADIUS
            )
            if (camera.depth >= -0.05f * HEAD_RADIUS) continue
            if (started) smile.lineTo(toX(), toY()) else smile.moveTo(toX(), toY())
            started = true
        }
        if (started) drawPath(smile, face, style = smileStroke)

        drawBuds(head, buds, areBehind = false)
    }

    /** They grow with what their ear gets. */
    private fun DrawScope.drawBuds(head: FloatArray, color: Color, areBehind: Boolean) {
        for (ear in 0..1) {
            val side = if (ear == 0) -1 else 1
            camera.projectHead(head, side * HEAD_RADIUS * 1.04f, 0f, 0f)
            if (camera.depth > HEAD_RADIUS * 0.3f != areBehind) continue
            val level = scene.ears[ear]
            val unit = HEAD_RADIUS * camera.scale * size.width * (1 + 0.35f * level)
            val x = toX()
            val y = toY()
            if (level > 0f) drawCircle(color, unit * (0.3f + 0.5f * level), Offset(x, y), alpha = 0.3f * level)
            val bud = Size(unit * 0.26f, unit * 0.44f)
            drawRoundRect(color, Offset(x - bud.width / 2, y - bud.width / 2), bud, CornerRadius(bud.width / 2))
        }
    }
}
