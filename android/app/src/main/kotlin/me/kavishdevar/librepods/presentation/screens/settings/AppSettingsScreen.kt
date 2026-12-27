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

import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import me.kavishdevar.librepods.BuildConfig
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItemOrientation
import me.kavishdevar.librepods.presentation.components.primitives.leadingShapedIcon
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.design.LocalDesign
import me.kavishdevar.librepods.presentation.icons.SettingsIcons
import me.kavishdevar.librepods.presentation.viewmodel.AppSettingsViewModel

/** The app itself. What the AirPods do is on their own page. */
@Composable
fun AppSettingsScreen(
    viewModel: AppSettingsViewModel = viewModel(),
    navigateBack: (() -> Unit)?,
    navigateToAppearance: () -> Unit,
    navigateToHelp: () -> Unit,
    navigateToExternalControl: () -> Unit,
    navigateToAdvanced: () -> Unit,
    navigateToOpenSourceLicenses: () -> Unit
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()
    val m3eEnabled = LocalDesign.current.system == DesignSystem.Material

    SettingsPage(
        title = stringResource(R.string.settings),
        navigateBack = navigateBack
    ) {
        StyledList {
            if (state.state.hasConnectedToAACP) {
                styledListItem(
                    contentText = stringResource(R.string.appearance),
                    supportingText = stringResource(R.string.appearance_summary),
                    orientation = StyledListItemOrientation.Vertical,
                    onClick = navigateToAppearance,
                    leadingContent = leadingShapedIcon(
                        imageVector = SettingsIcons.Palette,
                        polygon = MaterialShapes.Cookie9Sided,
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                )
            }
            styledListItem(
                contentText = stringResource(R.string.help_and_contact),
                supportingText = stringResource(R.string.help_and_contact_summary),
                orientation = StyledListItemOrientation.Vertical,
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
                orientation = StyledListItemOrientation.Vertical,
                onClick = navigateToExternalControl,
                leadingContent = leadingShapedIcon(
                    imageVector = SettingsIcons.Sparkle,
                    polygon = MaterialShapes.Cookie7Sided
                )
            )
            styledListItem(
                contentText = stringResource(R.string.advanced_options),
                supportingText = stringResource(R.string.advanced_options_summary),
                orientation = StyledListItemOrientation.Vertical,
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
