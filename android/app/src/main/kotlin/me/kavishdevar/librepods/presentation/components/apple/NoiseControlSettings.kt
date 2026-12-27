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

package me.kavishdevar.librepods.presentation.components.apple

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import me.kavishdevar.librepods.core.devices.NoiseControlMode

/** The listening mode. Without [showLabels] there are only the buttons, which fill the height that they're given. */
@Composable
fun NoiseControlSettings(
    modifier: Modifier = Modifier,
    showOffListeningMode: Boolean,
    noiseControlModeValue: Int,
    onNoiseControlModeChanged: (Int) -> Unit,
    showLabels: Boolean = true
) {
    val selected = noiseControlModeOf(noiseControlModeValue)
    val onSelected: (NoiseControlMode) -> Unit = { onNoiseControlModeChanged(it.ordinal + 1) }

    if (showLabels) {
        ListeningModeSection(
            selected = selected,
            onSelected = onSelected,
            showOff = showOffListeningMode,
            modifier = modifier
        )
    } else {
        ListeningModeSelector(
            selected = selected,
            onSelected = onSelected,
            showOff = showOffListeningMode,
            modifier = modifier,
            showLabels = false,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    }
}
