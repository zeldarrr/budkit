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

import android.media.AudioManager
import android.os.RemoteException
import android.util.Log
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withContext
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.audio.HeadInRoom
import me.kavishdevar.librepods.audio.SceneView
import me.kavishdevar.librepods.audio.SoundLevels
import me.kavishdevar.librepods.core.data.SpatialProfile
import me.kavishdevar.librepods.core.devices.ComponentStatus
import me.kavishdevar.librepods.core.utils.HeadTracking
import me.kavishdevar.librepods.music.PlayerSound
import me.kavishdevar.librepods.presentation.components.ShizukuToggle
import me.kavishdevar.librepods.presentation.components.apple.ChoiceGroup
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.PageText
import me.kavishdevar.librepods.presentation.components.apple.SpatialStage
import me.kavishdevar.librepods.presentation.components.apple.SpatialStageState
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.apple.shapedLeadingIcon
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.design.rememberReducedMotion
import me.kavishdevar.librepods.presentation.design.LibrePodsTheme
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel
import me.kavishdevar.librepods.services.SpatialAudioController
import me.kavishdevar.librepods.shizuku.ShizukuManager
import me.kavishdevar.librepods.utils.HeadPoseTracker
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val TAG = "SpatialView"

// a quiet room is quieter
private const val HEARD = 1e-4f

/** What can be shown, and why it isn't more. */
enum class SpatialViewStatus { NOT_WORN, OFF, SILENT, ELSEWHERE, PLAYING, PLAYING_HERE, PLAYING_WITH_ANDROID }

@Composable
fun SpatialViewRoute(viewModel: AppleViewModel, navigateBack: (() -> Unit)?, navigateToSetup: () -> Unit) {
    val isWorn by viewModel.uiState.collectMappedAsState { ui -> ui.state.componentState.any { it.status == ComponentStatus.IN_EAR } }
    val isBudKitOn by viewModel.uiState.collectMappedAsState { it.settings.mediaSpatializerEnabled }
    // it does the videos in 5.1
    val isAndroidInCharge by SpatialAudioController.isAndroidInCharge.collectAsState()
    val isExact = isBudKitOn && !isAndroidInCharge
    val isOn = isBudKitOn
    val isSetUp by viewModel.uiState.collectMappedAsState { it.settings.spatialProfile != SpatialProfile() }

    val stage = remember { SpatialStageState() }
    var isPlaying by remember { mutableStateOf(false) }
    // on the speaker, or on a computer that shows the screen of the phone
    var isElsewhere by remember { mutableStateOf(false) }
    var channels by remember { mutableIntStateOf(0) }
    val moves = !rememberReducedMotion()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current

    LaunchedEffect(isWorn, isOn, moves) {
        stage.scene.setDemo(!isWorn && moves)
        stage.scene.isDemoSound = (!isWorn || !isOn) && moves
        stage.wake()
    }

    // the player of BudKit does everything by itself, so there's nothing to ask to anyone
    val isPlayerOn by PlayerSound.isPlaying.collectAsState()

    if (isOn) LaunchedEffect(isPlayerOn) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (isPlayerOn) {
                isElsewhere = false
                while (true) {
                    channels = PlayerSound.channels
                    stage.scene.setChannels(channels)
                    stage.wake()
                    delay(1.seconds)
                }
            }
            ShizukuManager.service.collectLatest { service ->
                while (service != null) {
                    channels = try {
                        withContext(Dispatchers.IO) { service.playedChannels }
                    } catch (e: RemoteException) {
                        Log.d(TAG, "the privileged service died", e)
                        break
                    }
                    stage.scene.setChannels(channels)
                    stage.wake()
                    // twice in a row, it takes a moment until the first sounds are heard
                    val wasSilent = !isPlaying
                    delay(1.seconds)
                    isElsewhere = channels > 0 && wasSilent && !isPlaying
                }
            }
        }
    }

    if (isWorn) {
        LaunchedEffect(isOn) {
            // the spatial audio already asks for them
            if (!isOn) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.keepReportingHead() }
        }
        LaunchedEffect(Unit) {
            val tracker = HeadPoseTracker()
            var discontinuityCount = tracker.discontinuityCount
            // the first one can be hours old
            HeadTracking.motionReport.drop(1).filterNotNull().collect { report ->
                val pose = tracker.update(report) ?: return@collect
                val isDiscontinuity = tracker.discontinuityCount != discontinuityCount
                discontinuityCount = tracker.discontinuityCount
                stage.scene.onPose(pose.copyOf(3), pose.copyOfRange(3, 6), isDiscontinuity)
                stage.wake()
            }
        }
        if (isOn) LaunchedEffect(isExact, isPlayerOn) {
            val audioManager = context.getSystemService(AudioManager::class.java)
            fun show(loudness: FloatArray) {
                isPlaying = loudness.any { it > HEARD }
                stage.scene.setLoudness(loudness)
                if (isPlaying) stage.wake()
            }
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                if (isPlayerOn) while (true) {
                    show(PlayerSound.levels.read(System.nanoTime(), PlayerSound.latency ?: HeadInRoom.DEFAULT_LATENCY))
                    delay(33.milliseconds)
                } else if (isExact) ShizukuManager.service.collectLatest { service ->
                    while (service != null) {
                        val levels = try {
                            withContext(Dispatchers.IO) { service.soundLevels }
                        } catch (e: RemoteException) {
                            Log.d(TAG, "the privileged service died", e)
                            break
                        }
                        show(levels)
                        delay(if (isPlaying) 33.milliseconds else 200.milliseconds)
                    }
                    show(FloatArray(SoundLevels.CHANNELS))
                } else {
                    // Android doesn't tell how loud it is
                    while (true) {
                        val isActive = withContext(Dispatchers.IO) { audioManager.isMusicActive }
                        show(FloatArray(SoundLevels.CHANNELS) { if (isActive) 0.03f else 0f })
                        delay(500.milliseconds)
                    }
                }
            }
        }
    }

    SpatialViewScreen(
        stage = stage,
        status = when {
            !isWorn -> SpatialViewStatus.NOT_WORN
            !isOn -> SpatialViewStatus.OFF
            !isPlaying && isElsewhere -> SpatialViewStatus.ELSEWHERE
            !isPlaying -> SpatialViewStatus.SILENT
            isPlayerOn -> SpatialViewStatus.PLAYING_HERE
            isExact -> SpatialViewStatus.PLAYING
            else -> SpatialViewStatus.PLAYING_WITH_ANDROID
        },
        format = when {
            channels >= 8 -> "7.1"
            channels >= 5 -> "5.1"
            else -> null
        },
        isSurroundOn = isOn,
        onSurroundChange = { on -> viewModel.updateSettings { it.copy(mediaSpatializerEnabled = on) } },
        isSetUp = isSetUp,
        navigateToSetup = navigateToSetup,
        navigateBack = navigateBack
    )
}

@Composable
fun SpatialViewScreen(
    stage: SpatialStageState,
    status: SpatialViewStatus,
    format: String?,
    isSurroundOn: Boolean,
    onSurroundChange: (Boolean) -> Unit,
    isSetUp: Boolean,
    navigateToSetup: () -> Unit,
    navigateBack: (() -> Unit)?
) {
    var view by rememberSaveable { mutableStateOf(SceneView.BEHIND) }

    SettingsPage(title = stringResource(R.string.media_spatializer), navigateBack = navigateBack) {
        SpatialStage(
            state = stage,
            view = view,
            spins = !rememberReducedMotion(),
            description = stringResource(R.string.spatial_view_scene),
            modifier = Modifier.fillMaxWidth().aspectRatio(1.15f)
        )

        PageText(
            text = if (format != null && status == SpatialViewStatus.PLAYING_HERE) stringResource(R.string.spatial_view_surround_here, format)
            else if (format != null && status == SpatialViewStatus.PLAYING) stringResource(R.string.spatial_view_surround, format)
            else if (format != null && status == SpatialViewStatus.PLAYING_WITH_ANDROID) stringResource(R.string.spatial_view_surround_android, format)
            else stringResource(
                when (status) {
                    SpatialViewStatus.NOT_WORN -> R.string.spatial_view_not_worn
                    SpatialViewStatus.OFF -> R.string.spatial_view_off
                    SpatialViewStatus.SILENT -> R.string.spatial_view_silent
                    SpatialViewStatus.ELSEWHERE -> R.string.spatial_view_elsewhere
                    SpatialViewStatus.PLAYING, SpatialViewStatus.PLAYING_HERE -> R.string.spatial_view_playing
                    SpatialViewStatus.PLAYING_WITH_ANDROID -> R.string.spatial_view_android
                }
            )
        )

        ShizukuToggle(
            label = stringResource(R.string.media_spatializer),
            description = stringResource(R.string.media_spatializer_description),
            checked = isSurroundOn,
            onCheckedChange = onSurroundChange
        )

        ChoiceGroup(
            title = stringResource(R.string.spatial_view_from),
            options = mapOf(
                SceneView.BEHIND to stringResource(R.string.spatial_view_behind),
                SceneView.FRONT to stringResource(R.string.spatial_view_front),
                SceneView.HEAD to stringResource(R.string.spatial_view_head)
            ),
            selected = view,
            onSelected = { view = it }
        )

        if (isSurroundOn) {
            StyledList {
                styledListItem(
                    contentText = stringResource(R.string.spatial_setup),
                    supportingText = stringResource(if (isSetUp) R.string.spatial_setup_done else R.string.spatial_setup_description),
                    onClick = navigateToSetup,
                    leadingContent = shapedLeadingIcon(ExpressiveIcons.Hearing)
                )
            }
        }
    }
}

@Preview
@Composable
private fun SpatialViewScreenPreview() {
    LibrePodsTheme {
        SpatialViewScreen(
            stage = remember { SpatialStageState() },
            status = SpatialViewStatus.SILENT,
            format = null,
            isSurroundOn = true,
            onSurroundChange = {},
            isSetUp = false,
            navigateToSetup = {},
            navigateBack = {}
        )
    }
}
