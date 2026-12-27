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
import android.media.Spatializer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.bluetooth.att.ATTHandle
import me.kavishdevar.librepods.core.data.SpatialProfile
import me.kavishdevar.librepods.core.devices.AirPodsSpecs
import me.kavishdevar.librepods.core.devices.AppleSettings
import me.kavishdevar.librepods.core.devices.BaseCapability
import me.kavishdevar.librepods.presentation.components.ShizukuToggle
import me.kavishdevar.librepods.presentation.components.apple.ConversationAwarenessSettings
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.apple.shapedLeadingIcon
import me.kavishdevar.librepods.presentation.components.apple.withoutLiveData
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItemOrientation
import me.kavishdevar.librepods.presentation.components.primitives.StyledSlider
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.components.primitives.styledToggle
import me.kavishdevar.librepods.presentation.icons.LocalIcons
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel
import kotlin.time.Duration.Companion.milliseconds

/** Everything about what's heard. */
@Composable
fun SoundSettingsScreen(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?,
    navigateToEqualizer: () -> Unit,
    navigateToSpatialSetup: () -> Unit,
    navigateToTransparency: () -> Unit
) {
    val uiState by viewModel.uiState.collectMappedAsState { it.withoutLiveData() }
    val state = uiState.state
    val settings = uiState.settings

    val capabilities = AirPodsSpecs.getSpec(uiState.metadata.model).baseCapabilities
    val firmware = uiState.metadata.version3.firstOrNull()?.digitToIntOrNull() ?: 0

    fun value(id: ControlCommandIdentifier, index: Int = 0): Int? = state.controlStates[id]?.getOrNull(index)?.toInt()
    fun isOn(id: ControlCommandIdentifier) = value(id) == 1

    SettingsPage(
        title = stringResource(R.string.sound),
        navigateBack = navigateBack
    ) {
        val hasEqualizer = firmware >= 9
        val hasPersonalizedVolume = BaseCapability.ADAPTIVE_VOLUME in capabilities
        if (hasEqualizer || hasPersonalizedVolume) {
            StyledList {
                if (hasEqualizer) {
                    styledListItem(
                        contentText = stringResource(R.string.equalizer),
                        onClick = navigateToEqualizer,
                        leadingContent = shapedLeadingIcon(ExpressiveIcons.GraphicEq)
                    )
                }
                if (hasPersonalizedVolume) {
                    val id = ControlCommandIdentifier.ADAPTIVE_VOLUME_CONFIG
                    styledToggle(
                        label = stringResource(R.string.personalized_volume),
                        description = stringResource(R.string.personalized_volume_description),
                        checked = isOn(id),
                        onCheckedChange = { viewModel.setControlCommand(id, it) }
                    )
                }
            }
        }

        if (BaseCapability.LISTENING_MODE in capabilities) {
            val hasLoudSoundReduction = BaseCapability.LOUD_SOUND_REDUCTION in capabilities
            val isHearingAidOn = isOn(ControlCommandIdentifier.HEARING_AID) && value(ControlCommandIdentifier.HEARING_AID, 1) == 1

            StyledList(title = stringResource(R.string.listening_mode)) {
                if (hasLoudSoundReduction && firmware >= 8) {
                    val id = ControlCommandIdentifier.ALLOW_OFF_OPTION
                    styledToggle(
                        label = stringResource(R.string.off_listening_mode),
                        description = stringResource(R.string.off_listening_mode_description),
                        checked = isOn(id),
                        onCheckedChange = { viewModel.setControlCommand(id, it) }
                    )
                }

                val id = ControlCommandIdentifier.ONE_BUD_ANC_MODE
                styledToggle(
                    label = stringResource(R.string.noise_cancellation_single_airpod),
                    description = stringResource(R.string.noise_cancellation_single_airpod_description),
                    checked = isOn(id),
                    onCheckedChange = { viewModel.setControlCommand(id, it) }
                )

                if (hasLoudSoundReduction && uiState.vendorIdHook) {
                    styledToggle(
                        label = stringResource(R.string.loud_sound_reduction),
                        description = stringResource(R.string.loud_sound_reduction_description),
                        checked = state.loudSoundReductionEnabled,
                        onCheckedChange = {
                            viewModel.writeATTCharacteristic(ATTHandle.LOUD_SOUND_REDUCTION, byteArrayOf(if (it) 1 else 0))
                        }
                    )
                }

                if (uiState.vendorIdHook && !isHearingAidOn) {
                    styledListItem(
                        contentText = stringResource(R.string.customize_transparency_mode),
                        onClick = navigateToTransparency
                    )
                }
            }
        }

        if (BaseCapability.CONVERSATION_AWARENESS in capabilities) {
            ConversationAwarenessSettings(
                isEnabled = isOn(ControlCommandIdentifier.CONVERSATION_DETECT_CONFIG),
                onEnabledChanged = { viewModel.setControlCommand(ControlCommandIdentifier.CONVERSATION_DETECT_CONFIG, it) },
                volume = settings.conversationAwarenessVolume,
                onVolumeChanged = { volume -> viewModel.updateSettings { it.copy(conversationAwarenessVolume = volume) } },
                relativeVolume = settings.relativeConversationAwarenessVolumeEnabled,
                onRelativeVolumeChanged = { enabled -> viewModel.updateSettings { it.copy(relativeConversationAwarenessVolumeEnabled = enabled) } },
                pauseMusic = settings.conversationAwarenessPauseMusicEnabled,
                onPauseMusicChanged = { enabled -> viewModel.updateSettings { it.copy(conversationAwarenessPauseMusicEnabled = enabled) } }
            )
        }

        // it follows the head, with the same sensors as the gestures
        if (BaseCapability.HEAD_GESTURES in capabilities) {
            SpatialAudioSettings(
                settings = settings,
                updateSettings = viewModel::updateSettings,
                navigateToSetup = navigateToSpatialSetup
            )
        }

        ToneVolumeSlider(
            volume = value(ControlCommandIdentifier.CHIME_VOLUME)?.toFloat() ?: 75f,
            onVolumeChanged = { viewModel.setControlCommand(ControlCommandIdentifier.CHIME_VOLUME, byteArrayOf(it.toInt().toByte(), 0x50)) }
        )
    }
}

@Composable
private fun SpatialAudioSettings(
    settings: AppleSettings,
    updateSettings: ((AppleSettings) -> AppleSettings) -> Unit,
    navigateToSetup: () -> Unit
) {
    ShizukuToggle(
        label = stringResource(R.string.media_spatializer),
        description = stringResource(R.string.media_spatializer_description),
        checked = settings.mediaSpatializerEnabled,
        onCheckedChange = { enabled -> updateSettings { it.copy(mediaSpatializerEnabled = enabled) } }
    )

    if (settings.mediaSpatializerEnabled) {
        StyledList {
            styledListItem(
                contentText = stringResource(R.string.spatial_setup),
                supportingText = stringResource(
                    if (settings.spatialProfile == SpatialProfile()) R.string.spatial_setup_description else R.string.spatial_setup_done
                ),
                orientation = StyledListItemOrientation.Vertical,
                onClick = navigateToSetup,
                leadingContent = shapedLeadingIcon(ExpressiveIcons.Hearing)
            )
        }
        // the one of Android is replaced
        return
    }

    val context = LocalContext.current
    val isSupported = remember {
        context.getSystemService(AudioManager::class.java).spatializer.immersiveAudioLevel !=
            Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE
    }

    if (!isSupported) return

    ShizukuToggle(
        label = stringResource(R.string.spatial_audio_head_tracking),
        description = stringResource(R.string.spatial_audio_head_tracking_description),
        checked = settings.spatialAudioEnabled,
        onCheckedChange = { enabled -> updateSettings { it.copy(spatialAudioEnabled = enabled) } }
    )
}

@Composable
private fun ToneVolumeSlider(
    volume: Float,
    onVolumeChanged: (Float) -> Unit
) {
    val sliderValue = remember { mutableFloatStateOf(volume) }
    val currentOnVolumeChanged by rememberUpdatedState(onVolumeChanged)

    LaunchedEffect(sliderValue) {
        snapshotFlow { sliderValue.floatValue }
            // what the device already has
            .drop(1)
            .debounce(100.milliseconds)
            .collect { currentOnVolumeChanged(it) }
    }

    StyledSlider(
        label = stringResource(R.string.tone_volume),
        description = stringResource(
            if (sliderValue.floatValue > 80f) R.string.tone_volume_above_recommended_description else R.string.tone_volume_description
        ),
        value = sliderValue.floatValue,
        onValueChange = { sliderValue.floatValue = it },
        valueRange = 15f..100f,
        snapPoints = listOf(80f),
        startImageVector = LocalIcons.current.SpeakerMin,
        endImageVector = LocalIcons.current.SpeakerMax,
        independent = true
    )
}
