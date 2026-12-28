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

package me.kavishdevar.librepods.presentation.design

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import kotlinx.coroutines.delay
import me.kavishdevar.librepods.data.app.Look
import kotlin.time.Duration.Companion.seconds

/** True when animations are turned off in the system settings. */
@Composable
fun rememberReducedMotion(look: Look = LocalLook.current): Boolean {
    val context = LocalContext.current
    val isReducedBySystem = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    return isReducedBySystem || look.reducedMotion
}

/** Things go where they have to at once. Only colors and transparency still change progressively. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal object ReducedMotionScheme : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = snap()
    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = tween(150)
    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = tween(100)
    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = tween(200)
}

/**
 * How fast the ring of a battery that charges moves. It only does it when it shows up: a ring that never stops keeps the
 * screen at its highest refresh rate, and half of a core busy.
 */
@Composable
fun rememberWaveSpeed(isMoving: Boolean): Dp {
    var isSettled by remember(isMoving) { mutableStateOf(!isMoving) }
    LaunchedEffect(isMoving) {
        // one wave each second: it's back where it started when it stops
        delay(WAVE_DURATION)
        isSettled = true
    }
    return if (isSettled || rememberReducedMotion()) 0.dp else WavyProgressIndicatorDefaults.CircularWavelength
}

private val WAVE_DURATION = 4.seconds

/** A rotation in degrees that never stops, unless [running] is false or animations are turned off. */
@Composable
fun rememberSlowRotation(running: Boolean, durationMillis: Int = 40_000): State<Float> {
    if (!running || rememberReducedMotion()) return remember { mutableFloatStateOf(0f) }

    return rememberInfiniteTransition(label = "slowRotation").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis, easing = LinearEasing)),
        label = "slowRotation"
    )
}

/**
 * Draws [polygon] behind [content] and morphs into the new shape every time [polygon] changes.
 *
 * The rotation is only applied to the shape, in the draw phase. The path is built again only while
 * a morph is running.
 */
@Composable
fun MorphingShape(
    polygon: RoundedPolygon,
    color: Color,
    modifier: Modifier = Modifier,
    rotation: () -> Float = { 0f },
    content: @Composable BoxScope.() -> Unit = {}
) {
    var morph by remember { mutableStateOf(Morph(polygon, polygon)) }
    val target = remember { mutableStateOf(polygon) }
    val progress = remember { Animatable(1f) }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()

    LaunchedEffect(polygon) {
        if (target.value === polygon) return@LaunchedEffect
        morph = Morph(target.value, polygon)
        target.value = polygon
        progress.snapTo(0f)
        progress.animateTo(1f, spec)
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { rotationZ = rotation() }
                .drawWithCache {
                    val path = Path()
                    val matrix = Matrix().apply { scale(size.width, size.height) }
                    onDrawBehind {
                        morph.toPath(progress.value, path)
                        path.transform(matrix)
                        drawPath(path, color)
                    }
                }
        )
        content()
    }
}
