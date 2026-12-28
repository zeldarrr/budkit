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

import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.data.StemAction
import me.kavishdevar.librepods.core.data.StemPressBud
import me.kavishdevar.librepods.core.data.StemPressType
import me.kavishdevar.librepods.core.devices.AppleSettings
import me.kavishdevar.librepods.core.devices.ListeningModeCycle
import me.kavishdevar.librepods.core.devices.listeningModeCycleOf
import me.kavishdevar.librepods.presentation.components.apple.AppPicker
import me.kavishdevar.librepods.presentation.components.apple.ChoiceGroup
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.PageHero
import me.kavishdevar.librepods.presentation.components.apple.ShapedIcon
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.apple.rememberAppName
import me.kavishdevar.librepods.presentation.components.apple.rememberAssistantName
import me.kavishdevar.librepods.presentation.components.apple.shapedLeadingIcon
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItem
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.design.Feel
import me.kavishdevar.librepods.presentation.design.LocalBuzz
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel

@Composable
fun LongPress(
    viewModel: AppleViewModel,
    name: String,
    navigateBack: (() -> Unit)?
) {
    val settings by viewModel.uiState.collectMappedAsState { it.settings }

    val modes by viewModel.uiState.collectMappedAsState { listeningModeCycleOf(it.state, it.settings) }
    val context = LocalContext.current
    val buzz = LocalBuzz.current

    fun toggle(mode: Int) {
        if (viewModel.toggleListeningMode(mode)) return
        buzz(Feel.LIMIT)
        Toast.makeText(context, R.string.listening_modes_two_needed, Toast.LENGTH_SHORT).show()
    }

    val bud = if (name == stringResource(R.string.left)) StemPressBud.LEFT else StemPressBud.RIGHT
    val longPressAction = settings.stemAction(bud, StemPressType.LONG_PRESS)

    SettingsPage(
        title = name,
        navigateBack = navigateBack
    ) {
        PageHero(icon = ExpressiveIcons.TouchApp)

        PressActionList(
            title = stringResource(R.string.press_and_hold),
            settings = settings,
            bud = bud,
            type = StemPressType.LONG_PRESS,
            updateSettings = viewModel::updateSettings
        )

        if (longPressAction == StemAction.CYCLE_listening_mode_MODES) {
            StyledList(
                title = stringResource(R.string.listening_mode),
                description = stringResource(R.string.press_and_hold_listening_mode_description)
            ) {
                styledListItem(
                    contentText = stringResource(R.string.off),
                    supportingText = stringResource(R.string.listening_mode_off_description),
                    selected = modes and ListeningModeCycle.OFF != 0,
                    onClick = {
                        toggle(ListeningModeCycle.OFF)
                    },
                    leadingContent = {
                        ModeIcon(
                            painter = rememberVectorPainter(ExpressiveIcons.NoiseControlOff),
                            selected = modes and ListeningModeCycle.OFF != 0
                        )
                    }
                )

                styledListItem(
                    contentText = stringResource(R.string.transparency),
                    supportingText = stringResource(R.string.listening_mode_transparency_description),
                    selected = modes and ListeningModeCycle.TRANSPARENCY != 0,
                    onClick = {
                        toggle(ListeningModeCycle.TRANSPARENCY)
                    },
                    leadingContent = {
                        ModeIcon(
                            painter = painterResource(R.drawable.ic_transparency),
                            selected = modes and ListeningModeCycle.TRANSPARENCY != 0
                        )
                    }
                )

                styledListItem(
                    contentText = stringResource(R.string.adaptive),
                    supportingText = stringResource(R.string.listening_mode_adaptive_description),
                    selected = modes and ListeningModeCycle.ADAPTIVE != 0,
                    onClick = {
                        toggle(ListeningModeCycle.ADAPTIVE)
                    },
                    leadingContent = {
                        ModeIcon(
                            painter = painterResource(R.drawable.ic_adaptive),
                            selected = modes and ListeningModeCycle.ADAPTIVE != 0
                        )
                    }
                )

                styledListItem(
                    contentText = stringResource(R.string.noise_cancellation),
                    supportingText = stringResource(R.string.listening_mode_noise_cancellation_description),
                    selected = modes and ListeningModeCycle.NOISE_CANCELLATION != 0,
                    onClick = {
                        toggle(ListeningModeCycle.NOISE_CANCELLATION)
                    },
                    leadingContent = {
                        ModeIcon(
                            painter = painterResource(R.drawable.ic_noise_cancellation),
                            selected = modes and ListeningModeCycle.NOISE_CANCELLATION != 0
                        )
                    }
                )
            }
        }

        PressActionList(
            title = stringResource(R.string.press_twice),
            settings = settings,
            bud = bud,
            type = StemPressType.DOUBLE_PRESS,
            updateSettings = viewModel::updateSettings
        )

        PressActionList(
            title = stringResource(R.string.press_three_times),
            description = stringResource(R.string.press_actions_description),
            settings = settings,
            bud = bud,
            type = StemPressType.TRIPLE_PRESS,
            updateSettings = viewModel::updateSettings
        )
    }
}

@Composable
private fun PressActionList(
    title: String,
    description: String? = null,
    settings: AppleSettings,
    bud: StemPressBud,
    type: StemPressType,
    updateSettings: ((AppleSettings) -> AppleSettings) -> Unit
) {
    val action = settings.stemAction(bud, type)
    val app = settings.stemApp(bud, type)
    var isChoosingApp by rememberSaveable { mutableStateOf(false) }

    ChoiceGroup(
        title = title,
        description = description,
        options = StemAction.entries
            .sortedBy { it != StemAction.defaultActions[type] }
            .associateWith { stemActionLabel(it) },
        selected = action,
        onSelected = { chosen ->
            if (chosen == StemAction.OPEN_APP && app == null) isChoosingApp = true
            else updateSettings { it.withStemAction(bud, type, chosen) }
        }
    )

    if (action == StemAction.OPEN_APP) {
        StyledListItem(
            contentText = app?.let { rememberAppName(it) } ?: stringResource(R.string.choose_app),
            supportingText = stringResource(R.string.choose_app_description),
            onClick = { isChoosingApp = true },
            leadingContent = shapedLeadingIcon(ExpressiveIcons.Apps)
        )
    }

    if (isChoosingApp) {
        AppPicker(
            onChosen = { packageName -> updateSettings { it.withStemApp(bud, type, packageName) } },
            onDismiss = { isChoosingApp = false }
        )
    }
}

@Composable
internal fun stemActionLabel(action: StemAction): String {
    if (action == StemAction.DIGITAL_ASSISTANT) {
        // which one it is, they are all very different
        rememberAssistantName()?.let { return stringResource(R.string.shortcut_assistant, it) }
    }
    return stringResource(stemActionText(action))
}

@StringRes
private fun stemActionText(action: StemAction): Int =
    when (action) {
        StemAction.PLAY_PAUSE -> R.string.play_pause
        StemAction.PREVIOUS_TRACK -> R.string.previous_track
        StemAction.NEXT_TRACK -> R.string.next_track
        StemAction.DIGITAL_ASSISTANT -> R.string.digital_assistant
        StemAction.CYCLE_listening_mode_MODES -> R.string.listening_mode
        StemAction.SPATIAL_AUDIO -> R.string.shortcut_spatial_audio
        StemAction.EQUALIZER -> R.string.equalizer
        StemAction.FLASHLIGHT -> R.string.shortcut_flashlight
        StemAction.NEXT_SCENE -> R.string.shortcut_next_scene
        StemAction.OPEN_APP -> R.string.shortcut_open_app
    }

@Composable
private fun ModeIcon(painter: Painter, selected: Boolean) {
    val colors = MaterialTheme.colorScheme

    ShapedIcon(
        painter = painter,
        shape = if (selected) MaterialShapes.Cookie9Sided else MaterialShapes.Circle,
        size = 48.dp,
        iconSize = 32.dp,
        containerColor = if (selected) colors.primary else colors.secondaryContainer,
        contentColor = if (selected) colors.onPrimary else colors.onSecondaryContainer
    )
}
