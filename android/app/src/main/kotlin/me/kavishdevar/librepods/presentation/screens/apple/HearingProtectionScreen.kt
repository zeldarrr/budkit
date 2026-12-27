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
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.bluetooth.att.ATTHandle
import me.kavishdevar.librepods.core.devices.AirPodsSpecs
import me.kavishdevar.librepods.core.devices.BaseCapability
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.PageHero
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.apple.shapedLeadingIcon
import me.kavishdevar.librepods.presentation.components.apple.withoutLiveData
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.components.primitives.styledToggle
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel

/** Whether there's something to show in [HearingProtectionScreen]. */
internal fun hasHearingPage(capabilities: Set<BaseCapability>, isVendorIdHooked: Boolean): Boolean =
    BaseCapability.PPE in capabilities ||
        (isVendorIdHooked && (BaseCapability.LOUD_SOUND_REDUCTION in capabilities || BaseCapability.HEARING_AID in capabilities))

/** What protects the ears, and what helps them. */
@Composable
fun HearingProtectionScreen(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?,
    navigateToHearingAid: () -> Unit
) {
    val uiState by viewModel.uiState.collectMappedAsState { it.withoutLiveData() }

    val state = uiState.state
    val isVendorIdHooked = uiState.vendorIdHook
    val capabilities = AirPodsSpecs.getSpec(uiState.metadata.model).baseCapabilities

    SettingsPage(
        title = stringResource(R.string.hearing),
        navigateBack = navigateBack
    ) {
        PageHero(icon = ExpressiveIcons.HealthAndSafety)

        StyledList {
            if (BaseCapability.LOUD_SOUND_REDUCTION in capabilities && isVendorIdHooked) {
                styledToggle(
                    label = stringResource(R.string.loud_sound_reduction),
                    description = stringResource(R.string.loud_sound_reduction_description),
                    checked = state.loudSoundReductionEnabled,
                    onCheckedChange = {
                        viewModel.writeATTCharacteristic(
                            ATTHandle.LOUD_SOUND_REDUCTION,
                            byteArrayOf(if (it) 1.toByte() else 0.toByte())
                        )
                    }
                )
            }
            if (BaseCapability.PPE in capabilities) {
                styledToggle(
                    label = stringResource(R.string.ppe),
                    description = stringResource(R.string.workspace_use_description),
                    checked = state.controlStates[ControlCommandIdentifier.PPE_TOGGLE_CONFIG]?.getOrNull(0)?.toInt() == 1,
                    onCheckedChange = { viewModel.setControlCommand(ControlCommandIdentifier.PPE_TOGGLE_CONFIG, it) }
                )
            }
            if (BaseCapability.HEARING_AID in capabilities && isVendorIdHooked) {
                styledListItem(
                    contentText = stringResource(R.string.hearing_aid),
                    onClick = navigateToHearingAid,
                    leadingContent = shapedLeadingIcon(ExpressiveIcons.Hearing, MaterialShapes.Sunny)
                )
            }
        }
    }
}
