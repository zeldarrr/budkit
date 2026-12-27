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

import me.kavishdevar.librepods.core.devices.ConnectionState
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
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
import me.kavishdevar.librepods.presentation.components.primitives.StyledSlider
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.components.primitives.styledToggle
import me.kavishdevar.librepods.presentation.icons.MaterialIcons
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel
import kotlin.time.Duration.Companion.milliseconds

/** Everything about what's heard. */
@Composable
fun SoundSettingsScreen(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?,
    navigateToSurround: () -> Unit,
    navigateToEqualizer: () -> Unit,
    navigateToScenes: () -> Unit,
    navigateToMoreOptions: () -> Unit
) {
    val uiState by viewModel.uiState.collectMappedAsState { it.withoutLiveData() }
    val state = uiState.state
    val settings = uiState.settings
    val capabilities = AirPodsSpecs.getSpec(uiState.metadata.model).baseCapabilities
    // what the phone does can be changed without them, unlike what they do by themselves
    val isConnected = viewModel.connectionState.collectAsState().value == ConnectionState.CONNECTED

    SettingsPage(
        title = stringResource(R.string.sound),
        navigateBack = navigateBack
    ) {
        // it follows the head, with the same sensors as the gestures
        val hasSurround = BaseCapability.HEAD_GESTURES in capabilities
        if (hasSurround) {
            ShizukuToggle(
                label = stringResource(R.string.media_spatializer),
                description = stringResource(R.string.surround_summary),
                checked = settings.mediaSpatializerEnabled,
                onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(mediaSpatializerEnabled = enabled) } }
            )
        }

        StyledList {
            if (hasSurround) {
                styledListItem(
                    contentText = stringResource(R.string.spatial_view),
                    supportingText = stringResource(R.string.spatial_view_description),
                    onClick = navigateToSurround,
                    leadingContent = shapedLeadingIcon(ExpressiveIcons.Hearing, MaterialShapes.Sunny)
                )
            }
            styledListItem(
                contentText = stringResource(R.string.equalizer),
                supportingText = stringResource(if (settings.parametricEq.isEnabled) R.string.on else R.string.parametric_eq_description),
                onClick = navigateToEqualizer,
                leadingContent = shapedLeadingIcon(ExpressiveIcons.GraphicEq)
            )
            styledListItem(
                contentText = stringResource(R.string.scenes),
                supportingText = stringResource(R.string.scenes_summary),
                onClick = navigateToScenes,
                leadingContent = shapedLeadingIcon(ExpressiveIcons.Movie, MaterialShapes.Cookie4Sided)
            )
            if (BaseCapability.CONVERSATION_AWARENESS in capabilities) {
                val id = ControlCommandIdentifier.CONVERSATION_DETECT_CONFIG
                styledToggle(
                    label = stringResource(R.string.conversation_awareness),
                    description = stringResource(if (isConnected) R.string.conversation_awareness_description else R.string.once_connected),
                    checked = state.controlStates[id]?.getOrNull(0)?.toInt() == 1,
                    enabled = isConnected,
                    onCheckedChange = { viewModel.setControlCommand(id, it) }
                )
            }
            styledListItem(
                contentText = stringResource(R.string.more_options),
                supportingText = stringResource(if (isConnected) R.string.sound_more_summary else R.string.once_connected),
                enabled = isConnected,
                onClick = navigateToMoreOptions,
                leadingContent = shapedLeadingIcon(ExpressiveIcons.Tune, MaterialShapes.Cookie6Sided)
            )
        }
    }
}

/** What is chosen once and then forgotten. */
@Composable
fun SoundMoreScreen(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?,
    navigateToTransparency: () -> Unit
) {
    val uiState by viewModel.uiState.collectMappedAsState { it.withoutLiveData() }
    val state = uiState.state
    val settings = uiState.settings
    val isVendorIdHooked = uiState.vendorIdHook
    val capabilities = AirPodsSpecs.getSpec(uiState.metadata.model).baseCapabilities

    fun value(id: ControlCommandIdentifier, index: Int = 0): Int? = state.controlStates[id]?.getOrNull(index)?.toInt()
    fun isOn(id: ControlCommandIdentifier) = value(id) == 1

    SettingsPage(
        title = stringResource(R.string.more_options),
        navigateBack = navigateBack,
        fitKey = "sound"
    ) {
        StyledList {
            if (BaseCapability.ADAPTIVE_VOLUME in capabilities) {
                val id = ControlCommandIdentifier.ADAPTIVE_VOLUME_CONFIG
                styledToggle(
                    label = stringResource(R.string.personalized_volume),
                    description = stringResource(R.string.personalized_volume_description),
                    checked = isOn(id),
                    onCheckedChange = { viewModel.setControlCommand(id, it) }
                )
            }

            if (BaseCapability.LISTENING_MODE in capabilities) {
                val id = ControlCommandIdentifier.ONE_BUD_ANC_MODE
                styledToggle(
                    label = stringResource(R.string.noise_cancellation_single_airpod),
                    description = stringResource(R.string.noise_cancellation_single_airpod_description),
                    checked = isOn(id),
                    onCheckedChange = { viewModel.setControlCommand(id, it) }
                )

                val isHearingAidOn = isOn(ControlCommandIdentifier.HEARING_AID) && value(ControlCommandIdentifier.HEARING_AID, 1) == 1
                if (isVendorIdHooked && !isHearingAidOn) {
                    styledListItem(
                        contentText = stringResource(R.string.customize_transparency_mode),
                        onClick = navigateToTransparency
                    )
                }
            }
        }

        if (BaseCapability.CONVERSATION_AWARENESS in capabilities && isOn(ControlCommandIdentifier.CONVERSATION_DETECT_CONFIG)) {
            ConversationAwarenessSettings(
                volume = settings.conversationAwarenessVolume,
                onVolumeChanged = { volume -> viewModel.updateSettings { it.copy(conversationAwarenessVolume = volume) } },
                relativeVolume = settings.relativeConversationAwarenessVolumeEnabled,
                onRelativeVolumeChanged = { enabled -> viewModel.updateSettings { it.copy(relativeConversationAwarenessVolumeEnabled = enabled) } },
                pauseMusic = settings.conversationAwarenessPauseMusicEnabled,
                onPauseMusicChanged = { enabled -> viewModel.updateSettings { it.copy(conversationAwarenessPauseMusicEnabled = enabled) } }
            )
        }

        ToneVolumeSlider(
            volume = value(ControlCommandIdentifier.CHIME_VOLUME)?.toFloat() ?: 75f,
            onVolumeChanged = { viewModel.setControlCommand(ControlCommandIdentifier.CHIME_VOLUME, byteArrayOf(it.toInt().toByte(), 0x50)) }
        )
    }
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
        startImageVector = MaterialIcons.SpeakerMin,
        endImageVector = MaterialIcons.SpeakerMax
    )
}
