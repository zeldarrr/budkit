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
package me.kavishdevar.librepods.presentation.components.common

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import me.kavishdevar.librepods.presentation.design.LocalLook
import me.kavishdevar.librepods.presentation.design.MorphingShape
import me.kavishdevar.librepods.presentation.design.iconPolygon
import me.kavishdevar.librepods.presentation.design.rememberReducedMotion
import me.kavishdevar.librepods.presentation.design.rememberSlowRotation

private val ArtworkShapes = listOf(
    MaterialShapes.Cookie9Sided,
    MaterialShapes.Clover4Leaf,
    MaterialShapes.SoftBurst,
    MaterialShapes.Cookie6Sided,
    MaterialShapes.Sunny
)

private const val MorphIntervalMillis = 3_500L

/**
 * An icon on a large shape that turns slowly and morphs from time to time, with a few small shapes
 * around it. It is decorative: screen readers ignore it.
 *
 * Nothing moves when [animated] is false or when the user turned such animations off.
 */
@Composable
fun ShapeArtwork(
    imageVector: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 260.dp,
    shapes: List<RoundedPolygon> = ArtworkShapes,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    animated: Boolean = true
) {
    val moving = animated && LocalLook.current.animatedShapes && !rememberReducedMotion()
    val rotation = rememberSlowRotation(running = moving)
    val appearance = remember { Animatable(if (moving) 0.7f else 1f) }
    val appearanceSpec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    var shapeIndex by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    LaunchedEffect(Unit) {
        appearance.animateTo(1f, appearanceSpec)
    }

    LaunchedEffect(moving, shapes) {
        if (!moving || shapes.size < 2) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(MorphIntervalMillis)
                shapeIndex = (shapeIndex + 1) % shapes.size
            }
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = appearance.value
                scaleY = appearance.value
            }
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center
    ) {
        MorphingShape(
            polygon = MaterialShapes.SoftBurst,
            color = MaterialTheme.colorScheme.tertiary,
            rotation = { -rotation.value * 2 },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = -size * 0.02f, y = size * 0.04f)
                .size(size * 0.2f)
        )
        MorphingShape(
            polygon = iconPolygon(shapes[shapeIndex % shapes.size]),
            color = containerColor,
            rotation = { rotation.value },
            modifier = Modifier.size(size * 0.84f)
        ) {
            Icon(
                imageVector = imageVector,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(size * 0.36f)
            )
        }
        MorphingShape(
            polygon = MaterialShapes.Cookie4Sided,
            color = MaterialTheme.colorScheme.secondary,
            rotation = { -rotation.value * 3 },
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = size * 0.03f, y = -size * 0.08f)
                .size(size * 0.15f)
        )
        MorphingShape(
            polygon = MaterialShapes.Circle,
            color = MaterialTheme.colorScheme.tertiaryContainer,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = -size * 0.12f, y = -size * 0.02f)
                .size(size * 0.1f)
        )
    }
}
