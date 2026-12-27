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

import android.os.Process
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlin.system.exitProcess
import me.kavishdevar.librepods.LibrePodsApplication
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledConfirmationDialog
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItem
import me.kavishdevar.librepods.presentation.components.primitives.leadingShapedIcon
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.components.primitives.styledToggle
import me.kavishdevar.librepods.presentation.icons.MaterialIcons
import me.kavishdevar.librepods.presentation.icons.SettingsIcons
import me.kavishdevar.librepods.presentation.viewmodel.AppSettingsViewModel
import me.kavishdevar.librepods.utils.XposedState

/** What only a few people change, and what only helps when something doesn't work. */
@Composable
fun AdvancedSettingsScreen(
    viewModel: AppSettingsViewModel,
    navigateBack: (() -> Unit)?,
    navigateToBleSettings: () -> Unit
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()
    val settings = state.settings
    val isVendorIdHooked = state.vendorIdHook

    SettingsPage(
        title = stringResource(R.string.advanced_options),
        navigateBack = navigateBack
    ) {
        StyledList {
            styledToggle(
                label = stringResource(R.string.swipe_anywhere_to_go_back),
                checked = settings.swipeAnywhereForBack,
                onCheckedChange = { checked -> viewModel.updateSettings { it.copy(swipeAnywhereForBack = checked) } }
            )
            styledToggle(
                label = stringResource(R.string.differentiate_without_color),
                description = stringResource(R.string.differentiate_without_color_description),
                checked = settings.accessibilitySettings.differentiateWithoutColor,
                onCheckedChange = { checked ->
                    viewModel.updateSettings {
                        it.copy(accessibilitySettings = it.accessibilitySettings.copy(differentiateWithoutColor = checked))
                    }
                }
            )
        }

        StyledList(description = if (settings.debugMode) stringResource(R.string.do_not_change) else null) {
            if (XposedState.isAvailable && XposedState.bluetoothScopeEnabled) {
                val restartBluetoothText =
                    stringResource(R.string.found_offset_restart_bluetooth)
                styledToggle(
                    label = stringResource(R.string.act_as_an_apple_device) + " (${
                        stringResource(
                            R.string.requires_xposed
                        )
                    })",
                    description = stringResource(R.string.act_as_an_apple_device_description),
                    checked = isVendorIdHooked,
                    onCheckedChange = { checked ->
                        Toast.makeText(context, restartBluetoothText, Toast.LENGTH_SHORT).show()
                        viewModel.setVendorIdHook(checked)
                    },
                    leadingContent = leadingShapedIcon(
                        imageVector = MaterialIcons.Headphones,
                        polygon = MaterialShapes.Cookie7Sided
                    )
                )
            }

            styledToggle(
                label = stringResource(R.string.enable_debug_mode),
                description = stringResource(R.string.debug_mode_description),
                checked = settings.debugMode,
                onCheckedChange = { checked ->
                    viewModel.updateSettings {
                        it.copy(debugMode = checked)
                    }
                },
                leadingContent = leadingShapedIcon(
                    imageVector = SettingsIcons.Bug,
                    polygon = MaterialShapes.Cookie12Sided
                )
            )

            if (settings.debugMode) styledListItem(
                contentText = stringResource(R.string.ble_settings),
                onClick = navigateToBleSettings,
                leadingContent = leadingShapedIcon(
                    imageVector = MaterialIcons.Bluetooth,
                    polygon = MaterialShapes.Sunny
                )
            )
        }

        if (settings.debugMode) AppInfo()

        StyledListItem(
            contentText = stringResource(R.string.reset_app_settings),
            onClick = viewModel::showResetDialog,
            leadingContent = leadingShapedIcon(
                imageVector = Icons.Default.Refresh,
                polygon = MaterialShapes.SoftBurst,
                containerColor = MaterialTheme.colorScheme.errorContainer
            )
        )
    }

    val showResetDialog = remember(state.showResetDialog) { mutableStateOf(state.showResetDialog) }

    StyledConfirmationDialog(
        showDialog = showResetDialog,
        title = stringResource(R.string.reset_app_settings),
        message = stringResource(R.string.reset_app_settings_description),
        confirmText = stringResource(R.string.reset),
        dismissText = stringResource(R.string.cancel),
        onConfirm = {
            (context.applicationContext as LibrePodsApplication).externalControlRepository.reset()
            viewModel.resetAppSettings {
                Process.killProcess(Process.myPid())
                exitProcess(0)
            }
        },
        onDismiss = viewModel::resetDialogDismissed
    )
}
