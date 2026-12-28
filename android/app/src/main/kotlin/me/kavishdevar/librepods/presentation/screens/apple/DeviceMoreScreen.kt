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

import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.collectAsState
import me.kavishdevar.librepods.presentation.icons.iconOf
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.core.devices.AirPodsSpecs
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.apple.shapedLeadingIcon
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.icons.MaterialIcons
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel

/** What is set up once, about the AirPods themselves. */
@Composable
fun DeviceMoreScreen(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?,
    navigateToRename: () -> Unit,
    navigateToConnection: () -> Unit,
    navigateToPopups: () -> Unit,
    navigateToAbout: () -> Unit
) {
    val metadata by viewModel.uiState.collectMappedAsState { it.metadata }
    val modelName = metadata.modelName
    val isConnected = viewModel.connectionState.collectAsState().value == ConnectionState.CONNECTED

    SettingsPage(
        title = stringResource(R.string.airpods),
        navigateBack = navigateBack
    ) {
        StyledList {
            styledListItem(
                contentText = stringResource(R.string.rename),
                supportingText = if (isConnected) metadata.name else stringResource(R.string.once_connected),
                enabled = isConnected,
                onClick = navigateToRename,
                leadingContent = shapedLeadingIcon(Icons.Default.Edit, MaterialShapes.Cookie9Sided)
            )
            styledListItem(
                contentText = stringResource(R.string.connection_and_battery),
                supportingText = stringResource(R.string.connection_and_battery_summary),
                onClick = navigateToConnection,
                leadingContent = shapedLeadingIcon(MaterialIcons.Bluetooth, MaterialShapes.Cookie7Sided)
            )
            styledListItem(
                contentText = stringResource(R.string.popups),
                supportingText = stringResource(R.string.popups_summary),
                onClick = navigateToPopups,
                leadingContent = shapedLeadingIcon(ExpressiveIcons.Layers, MaterialShapes.Cookie4Sided)
            )
            styledListItem(
                contentText = stringResource(R.string.about),
                supportingText = modelName.ifBlank { null },
                onClick = navigateToAbout,
                leadingContent = shapedLeadingIcon(iconOf(AirPodsSpecs.getSpec(metadata.model)), MaterialShapes.Cookie12Sided)
            )
        }
    }
}
