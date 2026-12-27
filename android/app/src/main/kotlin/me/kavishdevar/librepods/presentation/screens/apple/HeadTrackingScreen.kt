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

package me.kavishdevar.librepods.presentation.screens.apple

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.sample
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.data.apple.BuddyState
import me.kavishdevar.librepods.core.devices.ComponentStatus
import me.kavishdevar.librepods.core.utils.HeadTracking
import me.kavishdevar.librepods.core.utils.PostureTracker
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.components.apple.AngularVelocityPlot
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveButton
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.HeadPoseHero
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.apple.rememberMotionHistory
import me.kavishdevar.librepods.presentation.components.primitives.MaterialButtonStyle
import me.kavishdevar.librepods.presentation.components.primitives.StyledButton
import me.kavishdevar.librepods.presentation.components.primitives.StyledIconButton
import me.kavishdevar.librepods.presentation.components.primitives.StyledScaffold
import me.kavishdevar.librepods.presentation.components.primitives.StyledSlider
import me.kavishdevar.librepods.presentation.components.primitives.StyledToggle
import me.kavishdevar.librepods.presentation.design.LocalDesign
import me.kavishdevar.librepods.presentation.icons.LocalIcons
import me.kavishdevar.librepods.presentation.icons.MaterialIcons
import me.kavishdevar.librepods.presentation.utils.LocalDebugMode
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private enum class GestureTest { IDLE, DETECTING, YES, NO }

@Composable
fun HeadTrackingScreen(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?
) {
    val material = LocalDesign.current.system == DesignSystem.Material
    val debugMode = LocalDebugMode.current

    val headTrackingState by viewModel.uiState.collectMappedAsState { it.state.headTrackingState }
    val settings by viewModel.uiState.collectMappedAsState { it.settings }
    val isWorn by viewModel.uiState.collectMappedAsState { ui -> ui.state.componentState.any { it.status == ComponentStatus.IN_EAR } }

    DisposableEffect(Unit) {
        viewModel.startHeadTracking()
        onDispose {
            viewModel.stopHeadTracking()
        }
    }

    // here so that it survives while the plot is scrolled away
    val motionHistory = rememberMotionHistory()

    val active = headTrackingState == BuddyState.ACTIVE
    val toggleDescription = stringResource(if (active) R.string.stop_head_tracking else R.string.start_head_tracking)

    StyledScaffold(
        title = stringResource(R.string.head_gestures),
        navigateBack = navigateBack,
        liveContent = active,
        actionButtons = listOf(
            { hazeInput ->
                if (material) {
                    FilledTonalIconToggleButton(
                        checked = active,
                        onCheckedChange = { if (it) viewModel.startHeadTracking() else viewModel.stopHeadTracking() },
                        shapes = IconButtonDefaults.toggleableShapes(),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(IconButtonDefaults.mediumContainerSize(IconButtonDefaults.IconButtonWidthOption.Uniform)),
                        enabled = headTrackingState != BuddyState.WAITING
                    ) {
                        Icon(
                            imageVector = if (active) MaterialIcons.Pause else Icons.Default.PlayArrow,
                            contentDescription = toggleDescription,
                            modifier = Modifier.size(IconButtonDefaults.mediumIconSize),
                        )
                    }
                } else {
                    StyledIconButton(
                        onClick = if (active) viewModel::stopHeadTracking else viewModel::startHeadTracking,
                        hazeInput = hazeInput,
                        enabled = headTrackingState != BuddyState.WAITING
                    ) {
                        Icon(
                            imageVector = if (active) LocalIcons.current.Pause else LocalIcons.current.Play,
                            contentDescription = toggleDescription,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }
        )
    ) { topPadding, bottomPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPadding + 8.dp, bottom = bottomPadding + 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (material) 8.dp else 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            fun gestureTest() = item(key = "gestureTest") {
                GestureTestSection(
                    detectGestures = viewModel::detectHeadGestures,
                    recenter = if (material && active) HeadTracking::recenter else null
                )
            }

            fun gestures() = item(key = "gestures") {
                StyledToggle(
                    label = stringResource(R.string.head_gestures),
                    checked = settings.headGesturesEnabled,
                    onCheckedChange = { viewModel.setHeadGesturesEnabled(it) },
                    description = stringResource(R.string.head_gestures_details),
                    header = true
                )
            }

            // there's no switch for the posture alert: nothing uses that setting yet

            if (material) {
                item(key = "head") { HeadPoseHero(state = headTrackingState, isWorn = isWorn) }
                gestureTest()
            }

            gestures()

            item(key = "plot") { AngularVelocityPlot(history = motionHistory) }

            if (!material) gestureTest()

            if (debugMode) {
                item(key = "debug") {
                    HeadTrackingDebug(
                        interval = settings.headTrackingInterval,
                        setInterval = viewModel::setHeadTrackingInterval
                    )
                }
            }
        }
    }
}

/** Asks for a gesture and tells which one it was. */
@Composable
private fun GestureTestSection(
    detectGestures: (callback: (Boolean) -> Unit) -> Unit,
    recenter: (() -> Unit)?
) {
    val material = LocalDesign.current.system == DesignSystem.Material

    var test by remember { mutableStateOf(GestureTest.IDLE) }
    val startTest = {
        test = GestureTest.DETECTING
        detectGestures { yes -> test = if (yes) GestureTest.YES else GestureTest.NO }
    }

    LaunchedEffect(test) {
        if (test == GestureTest.YES || test == GestureTest.NO) {
            delay(3.seconds)
            test = GestureTest.IDLE
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (material) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ExpressiveButton(
                    text = stringResource(R.string.test_head_gestures),
                    icon = ExpressiveIcons.Swipe,
                    onClick = startTest,
                    modifier = Modifier.weight(1f)
                )
                if (recenter != null) {
                    FilledTonalIconButton(
                        onClick = recenter,
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.size(ButtonDefaults.MediumContainerHeight)
                    ) {
                        Icon(
                            imageVector = ExpressiveIcons.MyLocation,
                            contentDescription = stringResource(R.string.recenter)
                        )
                    }
                }
            }
        } else {
            StyledButton(
                onClick = startTest,
                backdrop = rememberLayerBackdrop(),
                modifier = Modifier.fillMaxWidth(),
                maxScale = 0.05f,
                materialButtonStyle = MaterialButtonStyle.Outlined
            ) {
                Text(
                    stringResource(R.string.test_head_gestures),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
        val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
        AnimatedContent(
            targetState = test,
            transitionSpec = {
                slideInVertically(spatialSpec) { it / 2 } + fadeIn(effectsSpec) togetherWith fadeOut(effectsSpec)
            },
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite },
            label = "gesture"
        ) { current ->
            if (current != GestureTest.IDLE) {
                Text(
                    text = stringResource(
                        when (current) {
                            GestureTest.YES -> R.string.yes_gesture_detected
                            GestureTest.NO -> R.string.no_gesture_detected
                            else -> R.string.shake_your_head_or_nod
                        }
                    ),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun HeadTrackingDebug(
    interval: Duration,
    setInterval: (Duration) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        NeckPostureText()

        StyledButton(
            onClick = {
                HeadTracking.motionReport.value?.let{
                    PostureTracker.calibrateUpright(it)
                }
            },
            materialButtonStyle = MaterialButtonStyle.Outlined,
        ) {
            Text(
                text = "recal upright posture",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }

        QuaternionVisualizer()

        val sliderValue = remember { mutableFloatStateOf(interval.inWholeMilliseconds.toFloat()) }

        LaunchedEffect(sliderValue) {
            snapshotFlow { sliderValue.floatValue }
                .debounce(100.milliseconds)
                .collect { value ->
                    setInterval(value.toInt().milliseconds)
                }
        }

        StyledSlider(
            label = "[debug] head tracking interval",
            value = sliderValue.floatValue,
            onValueChange = { sliderValue.floatValue = it },
            valueRange = 10f..200f,
            snapPoints = listOf(40f),
            independent = true,
            description = "how often airpods report sensor information"
        )
    }
}

@Composable
private fun NeckPostureText() {
    val neckPosture by remember { PostureTracker.neckPosture.sample(250.milliseconds) }.collectAsState(null)

    Text(
        text = neckPosture?.toDebugString().orEmpty(),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface
    )
}

@Composable
private fun QuaternionVisualizer() {
    // only read while drawing, except for the text
    val headQ = HeadTracking.headQuaternion.collectAsState()
    val readout by remember { HeadTracking.headQuaternion.sample(250.milliseconds) }.collectAsState(headQ.value)

    val colorX = MaterialTheme.colorScheme.primary
    val colorY = MaterialTheme.colorScheme.secondary
    val colorZ = MaterialTheme.colorScheme.secondaryContainer
    val colorW = MaterialTheme.colorScheme.outline
    val onSurface = MaterialTheme.colorScheme.onSurface

    val design = LocalDesign.current

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(230.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(if (design.system == DesignSystem.Material) 16.dp else 28.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(170.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val radius = size.minDimension * 0.42f
                    val q = headQ.value

                    drawCircle(
                        color = onSurface.copy(alpha = 0.08f),
                        radius = radius,
                        center = Offset(cx, cy),
                        style = Stroke(width = 1.5.dp.toPx())
                    )

                    fun project(x: Float, y: Float, z: Float): Offset {
                        val perspective = 2.8f / (2.8f - z * 0.6f)
                        return Offset(
                            cx + (x * radius * 0.85f * perspective),
                            cy - (y * radius * 0.85f * perspective)
                        )
                    }

                    fun rotate(vx: Float, vy: Float, vz: Float): FloatArray {
                        val (qx, qy, qz, qw) = q
                        val tx = 2f * (qy * vz - qz * vy)
                        val ty = 2f * (qz * vx - qx * vz)
                        val tz = 2f * (qx * vy - qy * vx)
                        return floatArrayOf(
                            vx + qw * tx + (qy * tz - qz * ty),
                            vy + qw * ty + (qz * tx - qx * tz),
                            vz + qw * tz + (qx * ty - qy * tx)
                        )
                    }

                    for (plane in 0..2) {
                        val path = Path()
                        val ringColor = when (plane) {
                            0 -> colorX.copy(alpha = 0.35f)
                            1 -> colorY.copy(alpha = 0.35f)
                            else -> colorZ.copy(alpha = 0.35f)
                        }
                        for (i in 0..36) {
                            val angle = (i / 36f) * (2f * Math.PI.toFloat())
                            val c = cos(angle)
                            val s = sin(angle)
                            val (vx, vy, vz) = when (plane) {
                                0 -> Triple(0f, c, s)
                                1 -> Triple(c, 0f, s)
                                else -> Triple(c, s, 0f)
                            }
                            val rot = rotate(vx, vy, vz)
                            val pt = project(rot[0], rot[1], rot[2])
                            if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                        }
                        drawPath(path = path, color = ringColor, style = Stroke(width = 1.2.dp.toPx()))
                    }

                    val axes = listOf(
                        Triple(rotate(1f, 0f, 0f), colorX, "X"),
                        Triple(rotate(0f, 1f, 0f), colorY, "Y"),
                        Triple(rotate(0f, 0f, 1f), colorZ, "Z")
                    ).sortedBy { it.first[2] }

                    axes.forEach { (vec, axisColor, _) ->
                        val proj = project(vec[0], vec[1], vec[2])
                        val depthAlpha = ((vec[2] + 1.5f) / 2.5f).coerceIn(0.35f, 1f)

                        drawLine(
                            color = axisColor.copy(alpha = depthAlpha),
                            start = Offset(cx, cy),
                            end = proj,
                            strokeWidth = 3.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        drawCircle(
                            color = axisColor.copy(alpha = depthAlpha),
                            radius = if (vec[2] >= 0f) 5.dp.toPx() else 3.5.dp.toPx(),
                            center = proj
                        )
                    }

                    drawCircle(color = onSurface, radius = 3.dp.toPx(), center = Offset(cx, cy))
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                QuaternionBar(label = "X", value = { headQ.value[0] }, readout = readout[0], color = colorX)
                QuaternionBar(label = "Y", value = { headQ.value[1] }, readout = readout[1], color = colorY)
                QuaternionBar(label = "Z", value = { headQ.value[2] }, readout = readout[2], color = colorZ)
                QuaternionBar(label = "W", value = { headQ.value[3] }, readout = readout[3], color = colorW)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recenter",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .clickable { HeadTracking.recenter() }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun QuaternionBar(label: String, value: () -> Float, readout: Float, color: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            color = color,
            fontSize = 12.sp,
            modifier = Modifier.width(14.dp)
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
        ) {
            val midX = size.width / 2f
            val barExtent = (value().coerceIn(-1f, 1f) * midX)
            val startX = minOf(midX, midX + barExtent)
            val endX = maxOf(midX, midX + barExtent)

            drawLine(
                color = color,
                start = Offset(startX, size.height / 2f),
                end = Offset(endX, size.height / 2f),
                strokeWidth = size.height,
                cap = StrokeCap.Round
            )
        }
        Text(
            text = String.format(Locale.US, "%+.2f", readout),
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 11.sp,
            modifier = Modifier.width(40.dp),
            textAlign = TextAlign.End
        )
    }
}
