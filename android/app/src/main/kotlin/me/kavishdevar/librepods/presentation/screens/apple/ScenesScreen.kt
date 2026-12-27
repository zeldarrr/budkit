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

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.data.Scene
import me.kavishdevar.librepods.core.data.SceneKind
import me.kavishdevar.librepods.core.devices.AirPodsSpecs
import me.kavishdevar.librepods.core.devices.BaseCapability
import me.kavishdevar.librepods.core.devices.NoiseControlMode
import me.kavishdevar.librepods.core.devices.listeningModes
import me.kavishdevar.librepods.presentation.components.apple.AppPicker
import me.kavishdevar.librepods.presentation.components.apple.ChoiceGroup
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.NoticeCard
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.apple.icon
import me.kavishdevar.librepods.presentation.components.apple.label
import me.kavishdevar.librepods.presentation.components.apple.rememberAppName
import me.kavishdevar.librepods.presentation.components.apple.shapedLeadingIcon
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.icons.MaterialIcons
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel
import me.kavishdevar.librepods.scenes.label
import me.kavishdevar.librepods.shizuku.ShizukuManager
import me.kavishdevar.librepods.shizuku.ShizukuStatus

/** Settings that go together. They're started from the page of the AirPods, by a press on a stem, or by an app. */
@Composable
fun ScenesScreen(viewModel: AppleViewModel, navigateBack: (() -> Unit)?, navigateToScene: (SceneKind) -> Unit) {
    val settings by viewModel.uiState.collectMappedAsState { it.settings }

    SettingsPage(title = stringResource(R.string.scenes), navigateBack = navigateBack) {
        StyledList(description = stringResource(R.string.scenes_description)) {
            SceneKind.entries.forEach { kind ->
                styledListItem(
                    contentText = stringResource(kind.label),
                    supportingText = summaryOf(settings.scene(kind)),
                    onClick = { navigateToScene(kind) },
                    leadingContent = shapedLeadingIcon(kind.icon)
                )
            }
        }
    }
}

@Composable
private fun summaryOf(scene: Scene): String {
    @Composable
    fun stateOf(label: Int, isOn: Boolean?) = isOn?.let {
        stringResource(if (it) R.string.scene_with else R.string.scene_without, stringResource(label))
    }

    val changes = listOfNotNull(
        scene.listeningMode?.let { stringResource(it.label) },
        stateOf(R.string.media_spatializer, scene.surround),
        stateOf(R.string.equalizer, scene.equalizer)
    ) + scene.apps.mapNotNull { rememberAppName(it) }
    return if (changes.isEmpty()) stringResource(R.string.scene_changes_nothing) else changes.joinToString(" · ")
}

@Composable
fun SceneScreen(viewModel: AppleViewModel, kind: SceneKind, navigateBack: (() -> Unit)?) {
    val uiState by viewModel.uiState.collectMappedAsState { it.settings to it.metadata.model }
    val (settings, model) = uiState
    val spec = AirPodsSpecs.getSpec(model)
    val scene = settings.scene(kind)
    var isChoosingApp by rememberSaveable { mutableStateOf(false) }

    // the one that is on changes at once
    fun change(changed: Scene) {
        viewModel.updateSettings { it.withScene(changed) }
        settings.activeScene?.takeIf { it.kind == kind }?.let { viewModel.startScene(kind, it.app) }
    }

    SettingsPage(title = stringResource(kind.label), navigateBack = navigateBack, fitKey = kind) {
        if (BaseCapability.LISTENING_MODE in spec.baseCapabilities) {
            val modes: List<NoiseControlMode?> = listOf(null) + spec.listeningModes
            ChoiceGroup(
                title = stringResource(R.string.listening_mode),
                options = modes.associateWith { stringResource(it?.label ?: R.string.scene_unchanged) },
                selected = scene.listeningMode,
                onSelected = { change(scene.copy(listeningMode = it)) }
            )
        }
        if (BaseCapability.HEAD_GESTURES in spec.baseCapabilities) {
            SwitchChoice(R.string.media_spatializer, scene.surround) { change(scene.copy(surround = it)) }
        }
        SwitchChoice(R.string.equalizer, scene.equalizer) { change(scene.copy(equalizer = it)) }

        StyledList(title = stringResource(R.string.scene_apps), description = stringResource(R.string.scene_apps_description)) {
            scene.apps.forEach { app ->
                styledListItem(
                    contentText = rememberAppName(app) ?: app,
                    onClick = {},
                    trailingContent = {
                        IconButton(onClick = { change(scene.copy(apps = scene.apps - app)) }) {
                            Icon(MaterialIcons.Close, stringResource(R.string.delete))
                        }
                    }
                )
            }
            styledListItem(
                contentText = stringResource(R.string.scene_add_app),
                onClick = { isChoosingApp = true },
                leadingContent = shapedLeadingIcon(ExpressiveIcons.Add)
            )
        }

        // only the shell is told which app plays
        val shizuku by ShizukuManager.status.collectAsState()
        if (scene.apps.isNotEmpty() && shizuku != ShizukuStatus.READY) NoticeCard(
            text = stringResource(if (shizuku == ShizukuStatus.NOT_RUNNING) R.string.shizuku_not_running else R.string.shizuku_permission_needed),
            important = true,
            actionLabel = if (shizuku == ShizukuStatus.PERMISSION_NEEDED) stringResource(R.string.allow) else null,
            onAction = ShizukuManager::requestPermission
        )
    }

    if (isChoosingApp) AppPicker(
        onChosen = { change(scene.copy(apps = scene.apps + it)) },
        onDismiss = { isChoosingApp = false }
    )
}

@Composable
private fun SwitchChoice(label: Int, isOn: Boolean?, onChanged: (Boolean?) -> Unit) = ChoiceGroup(
    title = stringResource(label),
    options = listOf(null, true, false).associateWith {
        stringResource(when (it) {
            null -> R.string.scene_unchanged
            true -> R.string.on
            false -> R.string.off
        })
    },
    selected = isOn,
    onSelected = onChanged
)
