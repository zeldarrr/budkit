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

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.devices.AppleState
import me.kavishdevar.librepods.presentation.components.apple.ConversationAwarenessSettings
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.apple.withoutLiveData
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledToggle
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel

internal val AppleState.isConversationAware: Boolean
    get() = controlStates[ControlCommandIdentifier.CONVERSATION_DETECT_CONFIG]?.getOrNull(0) == 1.toByte()

/**
 * All of what happens when the user speaks. Together, because AirPods turn transparency on by themselves: turning off what the
 * phone does at the same time, like pausing the music, isn't enough to get rid of it.
 */
@Composable
fun ConversationScreen(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?
) {
    val uiState by viewModel.uiState.collectMappedAsState { it.withoutLiveData() }
    val settings = uiState.settings
    val isOn = uiState.state.isConversationAware

    SettingsPage(
        title = stringResource(R.string.conversation_awareness),
        navigateBack = navigateBack
    ) {
        StyledToggle(
            label = stringResource(R.string.conversation_awareness),
            description = stringResource(R.string.conversation_awareness_description),
            checked = isOn,
            onCheckedChange = { viewModel.setControlCommand(ControlCommandIdentifier.CONVERSATION_DETECT_CONFIG, it) }
        )

        AnimatedVisibility(visible = isOn) {
            ConversationAwarenessSettings(
                volume = settings.conversationAwarenessVolume,
                onVolumeChanged = { volume -> viewModel.updateSettings { it.copy(conversationAwarenessVolume = volume) } },
                relativeVolume = settings.relativeConversationAwarenessVolumeEnabled,
                onRelativeVolumeChanged = { enabled -> viewModel.updateSettings { it.copy(relativeConversationAwarenessVolumeEnabled = enabled) } },
                pauseMusic = settings.conversationAwarenessPauseMusicEnabled,
                onPauseMusicChanged = { enabled -> viewModel.updateSettings { it.copy(conversationAwarenessPauseMusicEnabled = enabled) } }
            )
        }
    }
}
