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

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay
import me.kavishdevar.librepods.LibrePodsApplication
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.devices.AirPodsSpecs
import me.kavishdevar.librepods.core.devices.AppleSettings
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.data.app.IslandSettings
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.NoticeCard
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.apple.shapedLeadingIcon
import me.kavishdevar.librepods.presentation.components.apple.withoutLiveData
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoice
import me.kavishdevar.librepods.presentation.components.primitives.StyledChoiceGroup
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItem
import me.kavishdevar.librepods.presentation.components.primitives.StyledToggle
import me.kavishdevar.librepods.presentation.components.primitives.styledToggle
import me.kavishdevar.librepods.presentation.overlays.IslandContent
import me.kavishdevar.librepods.presentation.overlays.IslandInfo
import me.kavishdevar.librepods.presentation.overlays.IslandPlacement
import me.kavishdevar.librepods.presentation.overlays.IslandState
import me.kavishdevar.librepods.presentation.viewmodel.AppleUiState
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel
import me.kavishdevar.librepods.presentation.viewmodel.AppSettingsViewModel
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun PopupSettingsRoute(
    viewModel: AppleViewModel,
    appViewModel: AppSettingsViewModel,
    navigateBack: (() -> Unit)?,
    navigateToMoreOptions: () -> Unit
) {
    val context = LocalContext.current
    val application = context.applicationContext as LibrePodsApplication

    val uiState by viewModel.uiState.collectMappedAsState { it.withoutLiveData() }
    val appUiState by appViewModel.uiState.collectAsState()

    var canDrawOverlays by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    LifecycleResumeEffect(Unit) {
        canDrawOverlays = Settings.canDrawOverlays(context)
        onPauseOrDispose {}
    }

    PopupSettingsScreen(
        info = uiState.islandInfo(),
        settings = uiState.settings,
        updateSettings = viewModel::updateSettings,
        islandSettings = appUiState.settings.islandSettings,
        updateIslandSettings = { transform -> appViewModel.updateSettings { it.copy(islandSettings = transform(it.islandSettings)) } },
        isAllowed = canDrawOverlays || appUiState.accessibilityServiceAvailable,
        requestPermission = {
            context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri()))
        },
        tryIsland = {
            application.islandWindow.show(
                info = uiState.islandInfo(),
                openApp = {},
                onListeningModeChanged = { viewModel.setListeningMode(it) }
            )
        },
        tryCard = {
            application.proximityCardWindow.show(
                name = uiState.metadata.name,
                batteries = uiState.state.battery,
                spec = AirPodsSpecs.getSpec(uiState.metadata.model),
                connectionState = ConnectionState.CONNECTED,
                onConnect = {}
            )
        },
        navigateBack = navigateBack,
        navigateToMoreOptions = navigateToMoreOptions
    )
}

private fun AppleUiState.islandInfo(): IslandInfo {
    fun value(id: ControlCommandIdentifier) = state.controlStates[id]?.getOrNull(0)?.toInt()

    return IslandInfo(
        name = metadata.name,
        spec = AirPodsSpecs.getSpec(metadata.model),
        batteries = state.battery,
        listeningMode = value(ControlCommandIdentifier.LISTENING_MODE) ?: 3
    )
}

/** The windows that show above the other apps, all in one place. */
@Composable
fun PopupSettingsScreen(
    info: IslandInfo,
    settings: AppleSettings,
    updateSettings: ((AppleSettings) -> AppleSettings) -> Unit,
    islandSettings: IslandSettings,
    updateIslandSettings: ((IslandSettings) -> IslandSettings) -> Unit,
    isAllowed: Boolean,
    requestPermission: () -> Unit,
    tryIsland: () -> Unit,
    tryCard: () -> Unit,
    navigateBack: (() -> Unit)?,
    navigateToMoreOptions: () -> Unit
) {
    SettingsPage(
        title = stringResource(R.string.popups),
        navigateBack = navigateBack
    ) {
        if (!isAllowed) {
            NoticeCard(
                title = stringResource(R.string.popups_not_allowed),
                text = stringResource(R.string.popups_not_allowed_description),
                important = true,
                actionLabel = stringResource(R.string.allow),
                onAction = requestPermission
            )
        }

        IslandPreview(info = info, settings = islandSettings)

        StyledToggle(
            label = stringResource(R.string.island_popup),
            description = stringResource(R.string.island_popup_description),
            checked = settings.showIslandPopup,
            onCheckedChange = { enabled ->
                updateSettings { it.copy(showIslandPopup = enabled) }
                if (enabled && !isAllowed) requestPermission()
            }
        )

        AnimatedVisibility(visible = settings.showIslandPopup) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                StyledChoiceGroup(
                    choices = listOf(
                        StyledChoice(false, stringResource(R.string.island_small)),
                        StyledChoice(true, stringResource(R.string.island_large))
                    ),
                    selected = islandSettings.enableExpanded,
                    onSelected = { large -> updateIslandSettings { it.copy(enableExpanded = large) } }
                )

                TryItem(onClick = if (isAllowed) tryIsland else requestPermission)
            }
        }

        StyledToggle(
            label = stringResource(R.string.proximity_card),
            description = stringResource(R.string.proximity_card_description),
            checked = settings.showBottomSheetPopup,
            onCheckedChange = { enabled ->
                updateSettings { it.copy(showBottomSheetPopup = enabled) }
                if (enabled && !isAllowed) requestPermission()
            }
        )

        AnimatedVisibility(visible = settings.showBottomSheetPopup) {
            TryItem(onClick = if (isAllowed) tryCard else requestPermission)
        }

        StyledListItem(
            contentText = stringResource(R.string.more_options),
            onClick = navigateToMoreOptions,
            leadingContent = shapedLeadingIcon(ExpressiveIcons.Tune, MaterialShapes.Cookie6Sided)
        )
    }
}

@Composable
private fun TryItem(onClick: () -> Unit) = StyledListItem(contentText = stringResource(R.string.try_it), onClick = onClick)

/** What is chosen once and then forgotten. */
@Composable
fun PopupsMoreScreen(
    viewModel: AppSettingsViewModel,
    navigateBack: (() -> Unit)?
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val islandSettings = uiState.settings.islandSettings
    val cardSettings = uiState.settings.proximityCardSettings
    val isAccessibilityServiceOn = uiState.accessibilityServiceAvailable

    fun updateIsland(transform: (IslandSettings) -> IslandSettings) =
        viewModel.updateSettings { it.copy(islandSettings = transform(it.islandSettings)) }

    SettingsPage(
        title = stringResource(R.string.more_options),
        navigateBack = navigateBack,
        fitKey = "popups"
    ) {
        StyledList(title = stringResource(R.string.island_popup)) {
            styledToggle(
                label = stringResource(R.string.island_listening_modes),
                checked = islandSettings.showListeningModeControl,
                onCheckedChange = { shown -> updateIsland { it.copy(showListeningModeControl = shown) } }
            )
            styledToggle(
                label = stringResource(R.string.island_keep),
                description = stringResource(R.string.island_keep_description),
                checked = islandSettings.keepCompactVisible && isAccessibilityServiceOn,
                onCheckedChange = { kept ->
                    updateIsland { it.copy(keepCompactVisible = kept) }
                    if (kept && !isAccessibilityServiceOn) {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    }
                }
            )
        }

        StyledList(title = stringResource(R.string.proximity_card)) {
            styledToggle(
                label = stringResource(R.string.require_both_buds_in_case),
                checked = cardSettings.requireBothBudsInCase,
                onCheckedChange = { required ->
                    viewModel.updateSettings {
                        it.copy(proximityCardSettings = it.proximityCardSettings.copy(requireBothBudsInCase = required))
                    }
                }
            )
        }
    }
}

/** The actual island on a piece of wallpaper. It plays again when a setting changes, and when it's touched. */
@Composable
private fun IslandPreview(info: IslandInfo, settings: IslandSettings) {
    val colors = MaterialTheme.colorScheme

    var state by remember { mutableStateOf(IslandState.COMPACT) }
    var plays by remember { mutableIntStateOf(0) }

    LaunchedEffect(settings.enableExpanded, plays) {
        state = IslandState.COMPACT
        if (settings.enableExpanded || plays > 0) {
            delay(700.milliseconds)
            state = IslandState.EXPANDED
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (settings.showListeningModeControl) 208.dp else 136.dp)
            .clip(MaterialTheme.shapes.extraLarge)
            .background(Brush.linearGradient(listOf(colors.primaryContainer, colors.tertiaryContainer)))
            .clearAndSetSemantics {},
        contentAlignment = Alignment.TopCenter
    ) {
        val width = maxWidth - 32.dp

        IslandContent(
            state = state,
            info = info,
            placement = IslandPlacement(compactTop = 16.dp, expandedTop = 16.dp, expandedWidth = width),
            showListeningModes = settings.showListeningModeControl,
            onListeningModeChanged = {},
            onExpand = { plays++ },
            onDismiss = { state = IslandState.COMPACT },
            openApp = { state = IslandState.COMPACT }
        )
    }
}
