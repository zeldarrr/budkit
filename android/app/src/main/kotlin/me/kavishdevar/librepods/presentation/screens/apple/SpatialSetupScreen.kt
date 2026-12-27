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

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.audio.Aim
import me.kavishdevar.librepods.audio.AimPhase
import me.kavishdevar.librepods.audio.SetupQuestion
import me.kavishdevar.librepods.audio.SetupStep
import me.kavishdevar.librepods.audio.SpatialSetup
import me.kavishdevar.librepods.core.data.SpatialProfile
import me.kavishdevar.librepods.core.devices.ComponentStatus
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.PageButton
import me.kavishdevar.librepods.presentation.components.apple.PageHero
import me.kavishdevar.librepods.presentation.components.apple.PageText
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoice
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoiceGroup
import me.kavishdevar.librepods.presentation.design.LocalDesign
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun SpatialSetupRoute(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?
) {
    val context = LocalContext.current
    val setup = remember { SpatialSetup(context.applicationContext) }
    var attempt by remember { mutableIntStateOf(0) }

    val areBothWorn by viewModel.uiState.collectMappedAsState { ui ->
        ui.state.componentState.isNotEmpty() && ui.state.componentState.all { it.status == ComponentStatus.IN_EAR }
    }
    val profile by viewModel.uiState.collectMappedAsState { it.settings.spatialProfile }

    // they stop when nobody wears them
    DisposableEffect(areBothWorn) {
        if (areBothWorn) viewModel.startHeadTracking()
        onDispose { viewModel.stopHeadTracking() }
    }

    // half of the test doesn't tell anything, so it starts again if they are taken out
    LaunchedEffect(attempt, areBothWorn) {
        if (attempt > 0 && areBothWorn) setup.run() else setup.reset()
    }

    val view = LocalView.current
    DisposableEffect(attempt > 0) {
        view.keepScreenOn = attempt > 0
        onDispose { view.keepScreenOn = false }
    }

    SpatialSetupScreen(
        step = setup.step,
        pointed = { setup.pointed },
        aims = setup.aims,
        selected = setup.selected,
        onSelected = { setup.selected = it },
        canStart = areBothWorn,
        isDone = profile != SpatialProfile(),
        start = { attempt++ },
        confirm = setup::confirm,
        save = { result ->
            viewModel.updateSettings { it.copy(spatialProfile = result) }
            attempt = 0
        },
        navigateBack = navigateBack
    )
}

@Composable
fun SpatialSetupScreen(
    step: SetupStep,
    pointed: () -> Float,
    aims: List<Aim>,
    selected: Int,
    onSelected: (Int) -> Unit,
    canStart: Boolean,
    isDone: Boolean,
    start: () -> Unit,
    confirm: () -> Unit,
    save: (SpatialProfile) -> Unit,
    navigateBack: (() -> Unit)?
) {
    SettingsPage(
        title = stringResource(R.string.spatial_setup),
        navigateBack = navigateBack
    ) {
        when (step) {
            SetupStep.Intro -> {
                if (LocalDesign.current.system == DesignSystem.Material) PageHero(icon = ExpressiveIcons.Hearing)
                PageText(
                    title = stringResource(if (isDone) R.string.spatial_setup_done else R.string.spatial_setup_intro_title),
                    text = stringResource(R.string.spatial_setup_intro)
                )
                PageButton(stringResource(if (isDone) R.string.spatial_setup_again else R.string.spatial_setup_start), start, canStart)
                if (!canStart) PageText(text = stringResource(R.string.spatial_setup_wear))
                if (isDone) PageButton(stringResource(R.string.spatial_setup_remove), { save(SpatialProfile()) }, isMain = false)
            }

            is SetupStep.Aiming -> {
                Progress(done = step.round, rounds = step.rounds, part = 0)
                HeadDial(aims = aims, phase = step.phase, pointed = pointed)
                PageText(
                    title = stringResource(
                        when (step.phase) {
                            AimPhase.FACE_PHONE -> R.string.spatial_setup_face
                            AimPhase.LISTEN -> R.string.spatial_setup_listen
                            AimPhase.POINT -> R.string.spatial_setup_point
                        }
                    ),
                    text = stringResource(
                        when (step.phase) {
                            AimPhase.FACE_PHONE -> R.string.spatial_setup_face_description
                            AimPhase.LISTEN -> R.string.spatial_setup_listen_description
                            AimPhase.POINT -> R.string.spatial_setup_point_description
                        }
                    )
                )
                PageButton(stringResource(R.string.spatial_setup_here), confirm, enabled = step.phase != AimPhase.LISTEN, isMain = false)
            }

            is SetupStep.Comparing -> {
                Progress(done = step.round, rounds = step.rounds, part = if (step.question == SetupQuestion.FRONT) 1 else 2)
                PageText(
                    title = stringResource(
                        if (step.question == SetupQuestion.FRONT) R.string.spatial_setup_front else R.string.spatial_setup_room
                    ),
                    text = stringResource(
                        if (step.question == SetupQuestion.FRONT) R.string.spatial_setup_front_description
                        else R.string.spatial_setup_room_description
                    )
                )
                StyledChoiceGroup(
                    title = stringResource(R.string.spatial_setup_listening),
                    choices = listOf(
                        StyledChoice(0, stringResource(R.string.spatial_setup_first)),
                        StyledChoice(1, stringResource(R.string.spatial_setup_second))
                    ),
                    selected = selected,
                    onSelected = onSelected
                )
                PageButton(stringResource(R.string.spatial_setup_keep), confirm)
            }

            is SetupStep.Result -> {
                HeadDial(aims = aims)
                PageText(
                    title = stringResource(R.string.spatial_setup_result),
                    text = stringResource(R.string.spatial_setup_result_description)
                )
                StyledChoiceGroup(
                    title = stringResource(R.string.spatial_setup_listening),
                    choices = listOf(
                        StyledChoice(0, stringResource(R.string.spatial_setup_before)),
                        StyledChoice(1, stringResource(R.string.spatial_setup_after))
                    ),
                    selected = selected,
                    onSelected = onSelected
                )
                PageButton(stringResource(R.string.spatial_setup_save), { save(step.profile) })
                PageButton(stringResource(R.string.spatial_setup_again), start, isMain = false)
            }
        }
    }
}

@Composable
private fun Progress(done: Int, rounds: Int, part: Int) {
    val progress by animateFloatAsState(
        (part + done.toFloat() / rounds) / 3, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "progress"
    )
    val modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
    if (LocalDesign.current.system == DesignSystem.Material) {
        LinearWavyProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = modifier)
    } else {
        LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = modifier)
    }
}

/**
 * The directions around the head, seen from above, with the past answers. Where the sounds really came from is only shown
 * at the end, when there's no [phase]: those who know would correct themselves, and the test measures the mistakes.
 */
@Composable
private fun HeadDial(aims: List<Aim>, phase: AimPhase? = null, pointed: () -> Float = { 0f }) {
    val colors = MaterialTheme.colorScheme

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        Spacer(
            modifier = Modifier
                .widthIn(max = 320.dp)
                .fillMaxWidth()
                .aspectRatio(1.5f)
                .drawBehind {
                    val center = Offset(size.width / 2, size.height * 0.82f)
                    val radius = size.height * 0.68f

                    fun at(degrees: Float, distance: Float): Offset {
                        val angle = degrees * PI.toFloat() / 180
                        return Offset(center.x + sin(angle) * distance, center.y - cos(angle) * distance)
                    }

                    drawArc(
                        color = colors.surfaceContainerHighest,
                        startAngle = 180f,
                        sweepAngle = 180f,
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = Size(radius * 2, radius * 2),
                        style = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
                    )
                    // the phone
                    drawCircle(colors.outline, radius = 4.dp.toPx(), center = at(0f, radius))

                    for (aim in aims) {
                        if (phase == null) drawCircle(colors.tertiary, radius = 6.dp.toPx(), center = at(aim.target, radius))
                        drawCircle(colors.primary, radius = 6.dp.toPx(), center = at(aim.pointed.coerceIn(-90f, 90f), radius - 24.dp.toPx()))
                    }

                    if (phase == null) {
                        drawCircle(colors.primary, radius = 26.dp.toPx(), center = center)
                        return@drawBehind
                    }

                    val nose = pointed().coerceIn(-100f, 100f)
                    val color = if (phase == AimPhase.LISTEN) colors.outlineVariant else colors.primary
                    drawLine(
                        color = color,
                        start = center,
                        end = at(nose, radius * 0.62f),
                        strokeWidth = 8.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawCircle(color, radius = 26.dp.toPx(), center = center)
                }
        )
    }
}
