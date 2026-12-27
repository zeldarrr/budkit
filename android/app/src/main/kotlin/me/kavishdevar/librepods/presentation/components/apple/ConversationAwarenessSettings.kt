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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledSlider
import me.kavishdevar.librepods.presentation.components.primitives.styledToggle
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

@OptIn(FlowPreview::class)
@Composable
fun ConversationAwarenessSettings(
    isEnabled: Boolean,
    onEnabledChanged: (Boolean) -> Unit,
    volume: Float,
    onVolumeChanged: (Float) -> Unit,
    relativeVolume: Boolean,
    onRelativeVolumeChanged: (Boolean) -> Unit,
    pauseMusic: Boolean,
    onPauseMusicChanged: (Boolean) -> Unit
) {
    // not keyed on volume: saving a value must not reset the slider while it is being dragged
    var sliderValue by remember { mutableFloatStateOf(volume) }
    val currentOnVolumeChanged by rememberUpdatedState(onVolumeChanged)

    LaunchedEffect(Unit) {
        snapshotFlow { sliderValue }
            .drop(1)
            .debounce(300.milliseconds)
            .collect { currentOnVolumeChanged(it) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        StyledList(title = stringResource(R.string.conversations)) {
            styledToggle(
                label = stringResource(R.string.conversation_awareness),
                description = stringResource(R.string.conversation_awareness_description),
                checked = isEnabled,
                onCheckedChange = onEnabledChanged
            )
            if (!isEnabled) return@StyledList

            styledToggle(
                label = stringResource(R.string.conversation_awareness_pause_music),
                description = stringResource(R.string.conversation_awareness_pause_music_description),
                checked = pauseMusic,
                onCheckedChange = onPauseMusicChanged
            )

            styledToggle(
                label = stringResource(R.string.relative_conversation_awareness_volume),
                description = stringResource(R.string.relative_conversation_awareness_volume_description),
                checked = relativeVolume,
                onCheckedChange = onRelativeVolumeChanged
            )
        }

        if (isEnabled) StyledSlider(
            label = stringResource(R.string.conversation_awareness_volume),
            value = sliderValue,
            onValueChange = { sliderValue = it.roundToInt().toFloat() },
            valueRange = 10f..85f,
            snapPoints = listOf(43f),
            startLabel = "10%",
            endLabel = "85%",
            independent = true
        )
    }
}
