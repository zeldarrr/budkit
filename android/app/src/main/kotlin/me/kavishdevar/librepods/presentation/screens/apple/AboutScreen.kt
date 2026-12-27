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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel

/** What the AirPods are: model, serial numbers and firmware. */
@Composable
fun AboutScreen(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?
) {
    val metadata by viewModel.uiState.collectMappedAsState { it.metadata }

    SettingsPage(
        title = stringResource(R.string.about),
        navigateBack = navigateBack
    ) {
        @Composable
        fun Group(title: String?, items: List<Pair<String, String>>) {
            // some are only known once connected
            val known = items.filter { (_, value) -> value.isNotBlank() }
            if (known.isEmpty()) return

            StyledList(title = title) {
                known.forEach { (label, value) -> styledListItem(contentText = label, supportingText = value) }
            }
        }

        Group(
            title = null,
            items = listOf(
                stringResource(R.string.model_name) to metadata.modelName,
                stringResource(R.string.model_number) to metadata.modelNumber
            )
        )
        Group(
            title = stringResource(R.string.serial_number),
            items = listOf(
                stringResource(R.string.case_alt) to metadata.serialNumber,
                stringResource(R.string.left) to metadata.leftSerialNumber,
                stringResource(R.string.right) to metadata.rightSerialNumber
            )
        )

        val version = stringResource(R.string.version)
        Group(
            title = version,
            items = listOf(
                "$version 1" to metadata.version1,
                "$version 2" to metadata.version2,
                "$version 3" to metadata.version3
            )
        )
    }
}
