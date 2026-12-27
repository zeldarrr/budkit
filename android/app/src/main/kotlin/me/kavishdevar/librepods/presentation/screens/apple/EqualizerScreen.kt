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
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.bluetooth.aacp.types.CustomEq
import me.kavishdevar.librepods.presentation.components.apple.EqualizerBands
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.design.LibrePodsTheme
import me.kavishdevar.librepods.presentation.viewmodel.AppleUiState
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel

@Composable
fun EqualizerRoute(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?
) {
    val customEq by viewModel.uiState.collectMappedAsState { it.state.customEq }

    EqualizerScreen(
        customEq = customEq,
        navigateBack = navigateBack,
        setCustomEqEnabled = viewModel::setCustomEqEnabled,
        setCustomEq = viewModel::setCustomEq
    )
}

@Composable
fun EqualizerScreen(
    customEq: CustomEq,
    navigateBack: (() -> Unit)?,
    setCustomEqEnabled: (Boolean) -> Unit,
    setCustomEq: (Int, Int, Int) -> Unit
) {
    val enabled = customEq.isEnabled()

    SettingsPage(
        title = stringResource(R.string.equalizer_airpods),
        navigateBack = navigateBack
    ) {
        StyledList {
            styledListItem(
                contentText = stringResource(R.string.recommended),
                selected = !enabled,
                onClick = { setCustomEqEnabled(false) }
            )

            styledListItem(
                contentText = stringResource(R.string.custom),
                selected = enabled,
                onClick = { setCustomEqEnabled(true) }
            )
        }

        val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
        val effectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

        AnimatedVisibility(
            visible = enabled,
            enter = scaleIn(spatialSpec, initialScale = 0.9f) + fadeIn(effectsSpec),
            exit = scaleOut(spatialSpec, targetScale = 0.9f) + fadeOut(effectsSpec)
        ) {
            EqualizerBands(customEq = customEq, setCustomEq = setCustomEq)
        }
    }
}

@Preview
@Composable
fun EqualizerScreenPreview() {
    LibrePodsTheme {
        val customEq = remember { mutableStateOf(AppleUiState().state.customEq) }

        EqualizerScreen(
            customEq = customEq.value,
            navigateBack = null,
            setCustomEqEnabled = { customEq.value = customEq.value.copy(state = if (it) 2 else 1) },
            setCustomEq = { low, mid, high -> customEq.value = customEq.value.copy(low = low, mid = mid, high = high) }
        )
    }
}
