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

import android.annotation.SuppressLint
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.PageButton
import me.kavishdevar.librepods.presentation.components.apple.PageHero
import me.kavishdevar.librepods.presentation.components.apple.PageText
import me.kavishdevar.librepods.presentation.components.apple.SetupNotice
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.apple.shapedLeadingIcon
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoice
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoiceGroup
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItemOrientation
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.design.LocalDesign
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel
import me.kavishdevar.librepods.tools.HeadMouse
import me.kavishdevar.librepods.tools.MouseReport
import me.kavishdevar.librepods.tools.ToolService

@SuppressLint("MissingPermission") // the app can't do anything without it
@Composable
fun HeadMouseRoute(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mouse by HeadMouse.current.collectAsState(null)
    val state = mouse?.state?.collectAsState()?.value
    val speed by viewModel.uiState.collectMappedAsState { it.settings.headMouseSpeed }

    var hosts by remember { mutableStateOf(HeadMouse.hosts(context)) }
    LifecycleResumeEffect(Unit) {
        // one can be paired in the settings of the phone
        hosts = HeadMouse.hosts(context)
        onPauseOrDispose {}
    }

    HeadMouseScreen(
        state = state,
        hosts = hosts.map { it.alias ?: it.name ?: it.address },
        speed = speed,
        onSpeedChanged = { value -> viewModel.updateSettings { it.copy(headMouseSpeed = value) } },
        start = { index -> viewModel.startHeadMouse(context, hosts[index]) },
        stop = { ToolService.stop(context) },
        togglePause = { mouse?.togglePause() },
        press = { button, isDown -> scope.launch { mouse?.press(button, isDown) } },
        openBluetooth = { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
        navigateBack = navigateBack
    )
}

/** @param state null when it isn't running */
@Composable
fun HeadMouseScreen(
    state: HeadMouse.State?,
    hosts: List<String>,
    speed: Float,
    onSpeedChanged: (Float) -> Unit,
    start: (Int) -> Unit,
    stop: () -> Unit,
    togglePause: () -> Unit,
    press: (button: Int, isDown: Boolean) -> Unit,
    openBluetooth: () -> Unit,
    navigateBack: (() -> Unit)?
) {
    SettingsPage(
        title = stringResource(R.string.head_mouse),
        navigateBack = navigateBack
    ) {
        if (state == null) {
            if (LocalDesign.current.system == DesignSystem.Material) PageHero(icon = ExpressiveIcons.Mouse)
            PageText(text = stringResource(R.string.head_mouse_description))

            if (hosts.isEmpty()) {
                SetupNotice(
                    title = stringResource(R.string.head_mouse_no_computer),
                    text = stringResource(R.string.head_mouse_no_computer_description),
                    important = true,
                    actionLabel = stringResource(R.string.open_settings),
                    onAction = openBluetooth
                )
            } else {
                StyledList(title = stringResource(R.string.head_mouse_choose)) {
                    hosts.forEachIndexed { index, name ->
                        styledListItem(
                            contentText = name,
                            onClick = { start(index) },
                            leadingContent = shapedLeadingIcon(ExpressiveIcons.Mouse, MaterialShapes.Clover4Leaf)
                        )
                    }
                }
            }
        } else {
            PageText(
                title = stringResource(
                    when (state) {
                        HeadMouse.State.CONNECTING -> R.string.head_mouse_connecting
                        HeadMouse.State.ACTIVE -> R.string.head_mouse_active
                        HeadMouse.State.PAUSED -> R.string.head_mouse_paused
                        HeadMouse.State.UNSUPPORTED -> R.string.head_mouse_unsupported
                        HeadMouse.State.REFUSED -> R.string.head_mouse_refused
                    }
                ),
                text = stringResource(
                    when (state) {
                        HeadMouse.State.REFUSED -> R.string.head_mouse_refused_description
                        HeadMouse.State.UNSUPPORTED -> R.string.head_mouse_unsupported_description
                        HeadMouse.State.CONNECTING -> R.string.head_mouse_connecting_description
                        else -> R.string.head_mouse_active_description
                    }
                )
            )

            if (state == HeadMouse.State.ACTIVE || state == HeadMouse.State.PAUSED) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MouseButton(stringResource(R.string.left_click), Modifier.weight(1f)) { press(MouseReport.LEFT, it) }
                    MouseButton(stringResource(R.string.right_click), Modifier.weight(1f)) { press(MouseReport.RIGHT, it) }
                }
                PageButton(
                    stringResource(if (state == HeadMouse.State.PAUSED) R.string.head_mouse_resume else R.string.head_mouse_pause),
                    togglePause,
                    isMain = false
                )
            }
            PageButton(stringResource(R.string.tool_stop), stop, isMain = false)
        }

        StyledList(title = stringResource(R.string.head_mouse_how)) {
            styledListItem(contentText = stringResource(R.string.head_mouse_turn), supportingText = stringResource(R.string.head_mouse_turn_action), orientation = StyledListItemOrientation.Vertical)
            styledListItem(contentText = stringResource(R.string.head_mouse_lean), supportingText = stringResource(R.string.head_mouse_lean_action), orientation = StyledListItemOrientation.Vertical)
            styledListItem(contentText = stringResource(R.string.head_mouse_press), supportingText = stringResource(R.string.head_mouse_press_action), orientation = StyledListItemOrientation.Vertical)
            styledListItem(contentText = stringResource(R.string.head_mouse_hold), supportingText = stringResource(R.string.head_mouse_hold_action), orientation = StyledListItemOrientation.Vertical)
        }

        StyledChoiceGroup(
            title = stringResource(R.string.head_mouse_speed),
            choices = listOf(
                StyledChoice(0.65f, stringResource(R.string.head_mouse_slow)),
                StyledChoice(1f, stringResource(R.string.head_mouse_normal)),
                StyledChoice(1.5f, stringResource(R.string.head_mouse_fast))
            ),
            selected = speed,
            onSelected = onSpeedChanged
        )
    }
}

/** Stays pressed for as long as the finger, to drag things. */
@Composable
private fun MouseButton(text: String, modifier: Modifier = Modifier, onPress: (Boolean) -> Unit) {
    val currentOnPress by rememberUpdatedState(onPress)
    var isDown by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    Box(
        modifier = modifier
            .heightIn(min = 112.dp)
            .clip(MaterialTheme.shapes.extraLarge)
            .background(if (isDown) colors.primary else colors.primaryContainer)
            .semantics {
                role = Role.Button
                onClick {
                    currentOnPress(true)
                    currentOnPress(false)
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    isDown = true
                    currentOnPress(true)
                    try {
                        waitForUpOrCancellation()
                    } finally {
                        isDown = false
                        currentOnPress(false)
                    }
                }
            }
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            color = if (isDown) colors.onPrimary else colors.onPrimaryContainer,
            textAlign = TextAlign.Center
        )
    }
}
