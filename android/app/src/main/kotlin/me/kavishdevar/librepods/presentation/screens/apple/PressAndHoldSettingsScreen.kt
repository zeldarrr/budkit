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

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.data.StemAction
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.components.apple.ChoiceGroup
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.PageHero
import me.kavishdevar.librepods.presentation.components.apple.ShapedIcon
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItemOrientation
import me.kavishdevar.librepods.presentation.components.primitives.StyledScaffold
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.design.LocalDesign
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel
import kotlin.experimental.and

@Composable
fun LongPress(
    viewModel: AppleViewModel,
    name: String,
    navigateBack: (() -> Unit)?
) {
    val settings by viewModel.uiState.collectMappedAsState { it.settings }

    val modes by viewModel.uiState.collectMappedAsState {
        it.state.controlStates[ControlCommandIdentifier.LISTENING_MODE_CONFIGS]?.get(0)?.toInt() ?: 0
    }
    val offAllowed by viewModel.uiState.collectMappedAsState {
        it.state.controlStates[ControlCommandIdentifier.ALLOW_OFF_OPTION]?.get(0) == 1.toByte()
    }

    val material = LocalDesign.current.system == DesignSystem.Material
    val longPressAction = if (name == stringResource(R.string.left)) settings.leftLongPressAction else settings.rightLongPressAction

    val scrollState = rememberScrollState()

    // ik enum would take like 1 minute to implement, idc
    val side = if (name == stringResource(R.string.left)) "left" else "right"

    StyledScaffold(
        title = name,
        navigateBack = navigateBack
    ) { topPadding, bottomPadding ->
        Column (
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(top = 8.dp)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(topPadding))

            if (material) {
                PageHero(icon = ExpressiveIcons.TouchApp)
            }

            ChoiceGroup(
                title = stringResource(R.string.press_and_hold),
                options = mapOf(
                    StemAction.CYCLE_listening_mode_MODES to stringResource(R.string.listening_mode),
                    StemAction.DIGITAL_ASSISTANT to stringResource(R.string.digital_assistant),
                    StemAction.PLAY_PAUSE to stringResource(R.string.play_pause),
                    StemAction.NEXT_TRACK to stringResource(R.string.next_track),
                    StemAction.PREVIOUS_TRACK to stringResource(R.string.previous_track)
                ),
                selected = longPressAction,
                onSelected = { viewModel.setLongPressAction(side, it) }
            )

            if (longPressAction == StemAction.CYCLE_listening_mode_MODES) {
                Spacer(modifier = Modifier.height(if (material) 24.dp else 32.dp))

                StyledList(
                    title = stringResource(R.string.listening_mode),
                    description = stringResource(R.string.press_and_hold_listening_mode_description)
                ) {
                    if (offAllowed) {
                        styledListItem(
                            contentText = stringResource(R.string.off),
                            supportingText = stringResource(R.string.listening_mode_off_description),
                            selected = (modes and 0x01) != 0,
                            onClick = {
                                viewModel.toggleListeningMode(0x01)
                            },
                            orientation = StyledListItemOrientation.Vertical,
                            leadingContent = {
                                ModeIcon(
                                    painter = if (material) rememberVectorPainter(ExpressiveIcons.NoiseControlOff) else painterResource(R.drawable.ic_noise_cancellation),
                                    selected = (modes and 0x01) != 0
                                )
                            }
                        )
                    }

                    styledListItem(
                        contentText = stringResource(R.string.transparency),
                        supportingText = stringResource(R.string.listening_mode_transparency_description),
                        selected = (modes and 0x04) != 0,
                        onClick = {
                            viewModel.toggleListeningMode(0x04)
                        },
                        orientation = StyledListItemOrientation.Vertical,
                        leadingContent = {
                            ModeIcon(
                                painter = painterResource(R.drawable.ic_transparency),
                                selected = (modes and 0x04) != 0
                            )
                        }
                    )

                    styledListItem(
                        contentText = stringResource(R.string.adaptive),
                        supportingText = stringResource(R.string.listening_mode_adaptive_description),
                        selected = (modes and 0x08) != 0,
                        onClick = {
                            viewModel.toggleListeningMode(0x08)
                        },
                        orientation = StyledListItemOrientation.Vertical,
                        leadingContent = {
                            ModeIcon(
                                painter = painterResource(R.drawable.ic_adaptive),
                                selected = (modes and 0x08) != 0
                            )
                        }
                    )

                    styledListItem(
                        contentText = stringResource(R.string.noise_cancellation),
                        supportingText = stringResource(R.string.listening_mode_noise_cancellation_description),
                        selected = (modes and 0x02) != 0,
                        onClick = {
                            viewModel.toggleListeningMode(0x02)
                        },
                        orientation = StyledListItemOrientation.Vertical,
                        leadingContent = {
                            ModeIcon(
                                painter = painterResource(R.drawable.ic_noise_cancellation),
                                selected = (modes and 0x02) != 0
                            )
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(if (material) 16.dp else 32.dp))
            PressActionList(
                title = stringResource(R.string.press_twice),
                action = if (side == "left") settings.leftDoublePressAction else settings.rightDoublePressAction,
                onActionChanged = { action ->
                    viewModel.updateSettings {
                        if (side == "left") it.copy(leftDoublePressAction = action) else it.copy(rightDoublePressAction = action)
                    }
                }
            )

            Spacer(modifier = Modifier.height(if (material) 16.dp else 32.dp))
            PressActionList(
                title = stringResource(R.string.press_three_times),
                description = stringResource(R.string.press_actions_description),
                action = if (side == "left") settings.leftTriplePressAction else settings.rightTriplePressAction,
                onActionChanged = { action ->
                    viewModel.updateSettings {
                        if (side == "left") it.copy(leftTriplePressAction = action) else it.copy(rightTriplePressAction = action)
                    }
                }
            )

            Spacer(modifier = Modifier.height(bottomPadding))
        }
    }
}

@Composable
private fun PressActionList(
    title: String,
    description: String? = null,
    action: StemAction,
    onActionChanged: (StemAction) -> Unit
) {
    val labels = mapOf(
        StemAction.NEXT_TRACK to stringResource(R.string.next_track),
        StemAction.PREVIOUS_TRACK to stringResource(R.string.previous_track),
        StemAction.PLAY_PAUSE to stringResource(R.string.play_pause),
        StemAction.CYCLE_listening_mode_MODES to stringResource(R.string.listening_mode),
        StemAction.DIGITAL_ASSISTANT to stringResource(R.string.digital_assistant)
    )

    ChoiceGroup(
        title = title,
        description = description,
        options = labels,
        selected = action,
        onSelected = onActionChanged
    )
}

@Composable
private fun ModeIcon(painter: Painter, selected: Boolean) {
    val colors = MaterialTheme.colorScheme

    if (LocalDesign.current.system == DesignSystem.Material) {
        ShapedIcon(
            painter = painter,
            shape = if (selected) MaterialShapes.Cookie9Sided else MaterialShapes.Circle,
            size = 48.dp,
            iconSize = 32.dp,
            containerColor = if (selected) colors.primary else colors.secondaryContainer,
            contentColor = if (selected) colors.onPrimary else colors.onSecondaryContainer
        )
    } else {
        Icon(
            painter = painter,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier
                .height(42.dp)
                .wrapContentWidth()
        )
    }
}
