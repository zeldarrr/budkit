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

import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import me.kavishdevar.librepods.BuildConfig
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.data.StemAction
import me.kavishdevar.librepods.core.data.StemPressBud
import me.kavishdevar.librepods.core.data.StemPressType
import me.kavishdevar.librepods.core.devices.AirPodsSpecs
import me.kavishdevar.librepods.core.devices.AppleSettings
import me.kavishdevar.librepods.core.devices.BaseCapability
import me.kavishdevar.librepods.presentation.components.apple.ChoiceGroup
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.apple.rememberAppName
import me.kavishdevar.librepods.presentation.components.apple.shapedLeadingIcon
import me.kavishdevar.librepods.presentation.components.apple.withoutLiveData
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledToggle
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel

/** Everything that's done without the phone: with the stems, the head or the voice. */
@Composable
fun ControlsSettingsScreen(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?,
    navigateToLeftLongPress: () -> Unit,
    navigateToRightLongPress: () -> Unit,
    navigateToHeadTracking: () -> Unit,
    navigateToCameraControl: () -> Unit,
    navigateToMoreOptions: () -> Unit
) {
    val uiState by viewModel.uiState.collectMappedAsState { it.withoutLiveData() }
    val state = uiState.state
    val settings = uiState.settings

    val capabilities = AirPodsSpecs.getSpec(uiState.metadata.model).baseCapabilities
    val hasStems = BaseCapability.STEM_CONFIG in capabilities

    SettingsPage(
        title = stringResource(R.string.controls),
        navigateBack = navigateBack
    ) {
        if (hasStems) {
            StyledList(title = stringResource(R.string.press_and_hold)) {
                styledListItem(
                    contentText = stringResource(R.string.left),
                    supportingText = longPressText(settings, StemPressBud.LEFT),
                    onClick = navigateToLeftLongPress
                )
                styledListItem(
                    contentText = stringResource(R.string.right),
                    supportingText = longPressText(settings, StemPressBud.RIGHT),
                    onClick = navigateToRightLongPress
                )
            }
        }

        if (BaseCapability.SWIPE_FOR_VOLUME in capabilities) {
            val id = ControlCommandIdentifier.VOLUME_SWIPE_MODE
            StyledToggle(
                label = stringResource(R.string.volume_control),
                description = stringResource(R.string.volume_control_description),
                checked = state.controlStates[id]?.getOrNull(0)?.toInt() == 1,
                onCheckedChange = { viewModel.setControlCommand(id, it) }
            )
        }

        StyledList {
            if (BaseCapability.HEAD_GESTURES in capabilities) {
                styledListItem(
                    contentText = stringResource(R.string.head_gestures),
                    supportingText = stringResource(if (settings.headGesturesEnabled) R.string.on else R.string.off),
                    onClick = navigateToHeadTracking,
                    leadingContent = shapedLeadingIcon(ExpressiveIcons.Swipe, MaterialShapes.Cookie7Sided)
                )
            }
            if (hasStems && !BuildConfig.PLAY_BUILD) {
                styledListItem(
                    contentText = stringResource(R.string.camera_remote),
                    supportingText = stringResource(
                        when (settings.cameraAction) {
                            StemPressType.SINGLE_PRESS -> R.string.camera_remote_summary_press
                            StemPressType.LONG_PRESS -> R.string.camera_remote_summary_hold
                            else -> R.string.off
                        }
                    ),
                    onClick = navigateToCameraControl,
                    leadingContent = shapedLeadingIcon(ExpressiveIcons.PhotoCamera, MaterialShapes.Sunny)
                )
            }
            styledListItem(
                contentText = stringResource(R.string.more_options),
                supportingText = stringResource(R.string.controls_more_summary),
                onClick = navigateToMoreOptions,
                leadingContent = shapedLeadingIcon(ExpressiveIcons.Tune, MaterialShapes.Cookie6Sided)
            )
        }
    }
}

/** What is chosen once and then forgotten. */
@Composable
fun ControlsMoreScreen(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?,
    navigateToMicrophoneSettings: () -> Unit,
    navigateToGestureSpeed: () -> Unit
) {
    val uiState by viewModel.uiState.collectMappedAsState { it.withoutLiveData() }
    val controlStates = uiState.state.controlStates

    SettingsPage(
        title = stringResource(R.string.more_options),
        navigateBack = navigateBack,
        fitKey = "controls"
    ) {
        ChoiceGroup(
            title = stringResource(R.string.hang_up_during_call),
            description = stringResource(R.string.hang_up_during_call_description),
            options = mapOf(
                HANG_UP_ONE_PRESS to stringResource(R.string.one_press),
                HANG_UP_TWO_PRESSES to stringResource(R.string.two_presses)
            ),
            selected = controlStates[ControlCommandIdentifier.CALL_MANAGEMENT_CONFIG]?.getOrNull(1)
                ?.takeIf { it == HANG_UP_ONE_PRESS } ?: HANG_UP_TWO_PRESSES,
            onSelected = { viewModel.setControlCommand(ControlCommandIdentifier.CALL_MANAGEMENT_CONFIG, byteArrayOf(0x00, it)) }
        )

        StyledList {
            styledListItem(
                contentText = stringResource(R.string.microphone_mode),
                supportingText = stringResource(
                    when (controlStates[ControlCommandIdentifier.MIC_MODE]?.getOrNull(0)?.toInt()) {
                        1 -> R.string.microphone_always_right
                        2 -> R.string.microphone_always_left
                        else -> R.string.microphone_automatic
                    }
                ),
                onClick = navigateToMicrophoneSettings,
                leadingContent = shapedLeadingIcon(ExpressiveIcons.Mic, MaterialShapes.Clover4Leaf)
            )
            styledListItem(
                contentText = stringResource(R.string.gesture_speed),
                supportingText = stringResource(R.string.gesture_speed_summary),
                onClick = navigateToGestureSpeed,
                leadingContent = shapedLeadingIcon(ExpressiveIcons.TouchApp)
            )
        }
    }
}

private const val HANG_UP_ONE_PRESS: Byte = 0x02
private const val HANG_UP_TWO_PRESSES: Byte = 0x03

@Composable
private fun longPressText(settings: AppleSettings, bud: StemPressBud): String {
    val action = settings.stemAction(bud, StemPressType.LONG_PRESS)
    val app = settings.stemApp(bud, StemPressType.LONG_PRESS)?.takeIf { action == StemAction.OPEN_APP }
    return app?.let { rememberAppName(it) } ?: stemActionLabel(action)
}

/** For who finds the gestures too fast. */
@Composable
fun GestureSpeedScreen(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?
) {
    val uiState by viewModel.uiState.collectMappedAsState { it.withoutLiveData() }
    val capabilities = AirPodsSpecs.getSpec(uiState.metadata.model).baseCapabilities

    @Composable
    fun Choice(id: ControlCommandIdentifier, title: Int, description: Int, slower: Int, slowest: Int) {
        val options = mapOf<Byte, String>(
            0.toByte() to stringResource(R.string.default_option),
            1.toByte() to stringResource(slower),
            2.toByte() to stringResource(slowest)
        )
        ChoiceGroup(
            title = stringResource(title),
            description = stringResource(description),
            options = options,
            selected = uiState.state.controlStates[id]?.getOrNull(0)?.takeIf { it in options } ?: 0,
            onSelected = { viewModel.setControlCommand(id, it) }
        )
    }

    SettingsPage(
        title = stringResource(R.string.gesture_speed),
        navigateBack = navigateBack
    ) {
        Choice(
            id = ControlCommandIdentifier.DOUBLE_CLICK_INTERVAL,
            title = R.string.press_speed,
            description = R.string.press_speed_description,
            slower = R.string.slower,
            slowest = R.string.slowest
        )
        Choice(
            id = ControlCommandIdentifier.CLICK_HOLD_INTERVAL,
            title = R.string.press_and_hold_duration,
            description = R.string.press_and_hold_duration_description,
            slower = R.string.slower,
            slowest = R.string.slowest
        )
        if (BaseCapability.SWIPE_FOR_VOLUME in capabilities) {
            Choice(
                id = ControlCommandIdentifier.VOLUME_SWIPE_INTERVAL,
                title = R.string.volume_swipe_speed,
                description = R.string.volume_swipe_speed_description,
                slower = R.string.longer,
                slowest = R.string.longest
            )
        }
    }
}
