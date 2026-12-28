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

package me.kavishdevar.librepods.presentation.screens.settings

import androidx.graphics.shapes.RoundedPolygon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.key
import androidx.annotation.StringRes
import me.kavishdevar.librepods.presentation.screens.apple.hasHearingPage
import me.kavishdevar.librepods.presentation.navigation.worksWithoutConnection
import me.kavishdevar.librepods.presentation.navigation.DeviceScreen
import me.kavishdevar.librepods.presentation.components.apple.ChoiceGroup
import me.kavishdevar.librepods.presentation.icons.iconOf
import me.kavishdevar.librepods.core.devices.AirPodsSpecs
import me.kavishdevar.librepods.presentation.navigation.Screen
import me.kavishdevar.librepods.presentation.components.primitives.StyledInputField
import me.kavishdevar.librepods.presentation.components.apple.shapedLeadingIcon
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.core.devices.AppleDevice
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.Modifier
import androidx.compose.runtime.remember
import androidx.compose.material3.Text
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import me.kavishdevar.librepods.BuildConfig
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.leadingShapedIcon
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.icons.SettingsIcons
import me.kavishdevar.librepods.presentation.screens.music.MusicIcons
import me.kavishdevar.librepods.presentation.viewmodel.AppSettingsViewModel

/** Everything that can be changed: what the AirPods do, the app itself, and a search. */
@Composable
fun AppSettingsScreen(
    viewModel: AppSettingsViewModel = viewModel(),
    navigateBack: (() -> Unit)?,
    devices: List<AppleDevice>,
    navigate: (Screen) -> Unit,
    navigateToAppearance: () -> Unit,
    navigateToHelp: () -> Unit,
    navigateToExternalControl: () -> Unit,
    navigateToAdvanced: () -> Unit,
    navigateToOpenSourceLicenses: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()

    var isSleepStopOpen by rememberSaveable { mutableStateOf(false) }
    if (isSleepStopOpen) SleepStopDialog(
        minutes = state.settings.sleepStopMinutes,
        onChanged = { minutes -> viewModel.updateSettings { it.copy(sleepStopMinutes = minutes) } },
        onDismiss = { isSleepStopOpen = false }
    )

    // those that are there, unless other ones are chosen
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val connected = devices.find { device -> key(device.macAddress) { device.connectionState.collectAsState().value } == ConnectionState.CONNECTED }
    val device = devices.find { it.macAddress.value == chosen } ?: connected ?: devices.firstOrNull()
    val isConnected = device != null && device.connectionState.collectAsState().value == ConnectionState.CONNECTED
    val query = rememberTextFieldState()
    val settings = rememberSettings(device?.macAddress, isConnected)
    val results = remember(settings, query.text.toString()) { searchSettings(settings, query.text.toString()) }

    SettingsPage(
        title = stringResource(R.string.settings),
        navigateBack = navigateBack
    ) {
        StyledInputField(inputState = query, focusRequester = remember { FocusRequester() }, placeholder = stringResource(R.string.search_settings))

        if (query.text.isNotBlank()) {
            if (results.isEmpty()) Text(
                text = stringResource(R.string.no_settings_found),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(32.dp)
            ) else StyledList {
                results.forEach { result ->
                    styledListItem(
                        contentText = result.title,
                        supportingText = if (result.isAvailable) result.description else stringResource(R.string.once_connected),
                        enabled = result.isAvailable,
                        onClick = { navigate(result.screen) }
                    )
                }
            }
            return@SettingsPage
        }

        if (device != null) {
            if (devices.size > 1) ChoiceGroup(
                title = stringResource(R.string.airpods),
                options = devices.associate { it.macAddress to key(it.macAddress) { it.metadata.collectAsState().value.name } },
                selected = device.macAddress,
                onSelected = { chosen = it.value }
            )
            DeviceSettings(device, isConnected, state.vendorIdHook, navigate)
        }

        StyledList(title = stringResource(R.string.the_app)) {
            if (state.state.hasConnectedToAACP) {
                styledListItem(
                    contentText = stringResource(R.string.appearance),
                    supportingText = stringResource(R.string.appearance_summary),
                    onClick = navigateToAppearance,
                    leadingContent = leadingShapedIcon(
                        imageVector = SettingsIcons.Palette,
                        polygon = MaterialShapes.Cookie9Sided,
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                )
            }
            styledListItem(
                contentText = stringResource(R.string.sleep_stop),
                supportingText = sleepStopSummary(state.settings.sleepStopMinutes),
                onClick = { isSleepStopOpen = true },
                leadingContent = leadingShapedIcon(
                    imageVector = MusicIcons.Sleep,
                    polygon = MaterialShapes.Cookie7Sided
                )
            )
            styledListItem(
                contentText = stringResource(R.string.help_and_contact),
                supportingText = stringResource(R.string.help_and_contact_summary),
                onClick = navigateToHelp,
                leadingContent = leadingShapedIcon(
                    imageVector = SettingsIcons.Forum,
                    polygon = MaterialShapes.Clover4Leaf,
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer
                )
            )
            styledListItem(
                contentText = stringResource(R.string.external_control),
                supportingText = stringResource(R.string.external_control_summary),
                onClick = navigateToExternalControl,
                leadingContent = leadingShapedIcon(
                    imageVector = SettingsIcons.Sparkle,
                    polygon = MaterialShapes.Cookie7Sided
                )
            )
            styledListItem(
                contentText = stringResource(R.string.advanced_options),
                supportingText = stringResource(R.string.advanced_options_summary),
                onClick = navigateToAdvanced,
                leadingContent = leadingShapedIcon(
                    imageVector = SettingsIcons.Tune,
                    polygon = MaterialShapes.Cookie6Sided
                )
            )
        }

        StyledList(title = stringResource(R.string.about)) {
            styledListItem(
                contentText = stringResource(R.string.version),
                supportingText = BuildConfig.VERSION_NAME
            )
            styledListItem(
                contentText = stringResource(R.string.open_source_licenses),
                onClick = navigateToOpenSourceLicenses
            )
        }
    }
}

/** One line per page: the settings themselves are there. */
@Composable
private fun DeviceSettings(device: AppleDevice, isConnected: Boolean, isVendorIdHooked: Boolean, navigate: (Screen) -> Unit) {
    val metadata by device.metadata.collectAsState()
    val spec = AirPodsSpecs.getSpec(metadata.model)

    StyledList(title = metadata.name) {
        @Composable
        fun page(@StringRes title: Int, @StringRes summary: Int, icon: ImageVector, shape: RoundedPolygon, screen: DeviceScreen) {
            val isAvailable = isConnected || screen.worksWithoutConnection
            styledListItem(
                contentText = stringResource(title),
                supportingText = stringResource(if (isAvailable) summary else R.string.once_connected),
                enabled = isAvailable,
                onClick = { navigate(screen) },
                leadingContent = shapedLeadingIcon(icon, shape)
            )
        }

        page(R.string.sound, R.string.sound_summary, ExpressiveIcons.GraphicEq, MaterialShapes.Cookie6Sided, Screen.Sound(device.macAddress))
        page(R.string.controls, R.string.controls_summary, ExpressiveIcons.TouchApp, MaterialShapes.Cookie9Sided, Screen.Controls(device.macAddress))
        if (hasHearingPage(spec.baseCapabilities, isVendorIdHooked)) {
            page(R.string.hearing, R.string.hearing_summary, ExpressiveIcons.Hearing, MaterialShapes.Sunny, Screen.HearingProtection(device.macAddress))
        }
        page(R.string.tools, R.string.tools_summary, ExpressiveIcons.Apps, MaterialShapes.Clover4Leaf, Screen.Tools(device.macAddress))
        page(R.string.airpods, R.string.airpods_summary, iconOf(spec), MaterialShapes.Cookie7Sided, Screen.DeviceMore(device.macAddress))
    }
}
