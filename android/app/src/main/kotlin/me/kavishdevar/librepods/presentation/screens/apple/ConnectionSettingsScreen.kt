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

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.roundToInt
import me.kavishdevar.librepods.LibrePodsApplication
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.devices.AirPodsSpecs
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.AppleState
import me.kavishdevar.librepods.core.devices.BaseCapability
import me.kavishdevar.librepods.core.devices.ComponentStatus
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.findmy.LastPlace
import me.kavishdevar.librepods.findmy.LocationAccess
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.SetupNotice
import me.kavishdevar.librepods.presentation.components.apple.SignalRadar
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.apple.shapedLeadingIcon
import me.kavishdevar.librepods.presentation.components.apple.withoutLiveData
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItemOrientation
import me.kavishdevar.librepods.presentation.components.primitives.StyledToggle
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.components.primitives.styledToggle
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel
import me.kavishdevar.librepods.utils.FindSoundPlayer

/** What the AirPods do by themselves: connecting, noticing that they're worn, charging. */
@Composable
fun ConnectionSettingsScreen(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?,
    navigateToProxConnectSettings: () -> Unit
) {
    val uiState by viewModel.uiState.collectMappedAsState { it.withoutLiveData() }
    val settings = uiState.settings
    val capabilities = AirPodsSpecs.getSpec(uiState.metadata.model).baseCapabilities

    fun isOn(id: ControlCommandIdentifier) = uiState.state.controlStates[id]?.getOrNull(0)?.toInt() == 1

    SettingsPage(
        title = stringResource(R.string.connection_and_battery),
        navigateBack = navigateBack
    ) {
        StyledList(title = stringResource(R.string.connection)) {
            val id = ControlCommandIdentifier.SMART_ROUTING_MODE
            styledToggle(
                label = stringResource(R.string.automatically_connect),
                description = stringResource(R.string.automatically_connect_description),
                checked = isOn(id),
                onCheckedChange = { viewModel.setControlCommand(id, it) }
            )
            styledListItem(
                contentText = stringResource(R.string.prox_connect_settings),
                onClick = navigateToProxConnectSettings
            )
        }

        StyledList(title = stringResource(R.string.when_worn)) {
            styledToggle(
                label = stringResource(R.string.ear_detection),
                checked = isOn(ControlCommandIdentifier.EAR_DETECTION_CONFIG) || settings.earDetectionEnabled,
                onCheckedChange = { enabled ->
                    viewModel.setControlCommand(ControlCommandIdentifier.EAR_DETECTION_CONFIG, enabled)
                    viewModel.updateSettings { it.copy(earDetectionEnabled = enabled) }
                }
            )
            styledToggle(
                label = stringResource(R.string.disconnect_when_not_wearing),
                description = stringResource(R.string.disconnect_when_not_wearing_description),
                checked = settings.disconnectWhenNotWearing,
                onCheckedChange = { enabled -> viewModel.updateSettings { it.copy(disconnectWhenNotWearing = enabled) } }
            )
            if (BaseCapability.SLEEP_DETECTION in capabilities) {
                styledToggle(
                    label = stringResource(R.string.sleep_detection),
                    checked = isOn(ControlCommandIdentifier.SLEEP_DETECTION_CONFIG),
                    onCheckedChange = { viewModel.setControlCommand(ControlCommandIdentifier.SLEEP_DETECTION_CONFIG, it) }
                )
            }
        }

        StyledToggle(
            title = stringResource(R.string.battery),
            label = stringResource(R.string.optimized_charging),
            description = stringResource(R.string.optimized_charging_description),
            checked = isOn(ControlCommandIdentifier.DYNAMIC_END_OF_CHARGE),
            onCheckedChange = { viewModel.setControlCommand(ControlCommandIdentifier.DYNAMIC_END_OF_CHARGE, it) }
        )
    }
}

@Composable
fun FindScreen(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectMappedAsState { it.withoutLiveData() }
    val isPlaying by viewModel.isPlayingFindSound.collectAsState()
    val connectionState by viewModel.connectionState.collectAsState()

    val lastPlaces = remember(context) { (context.applicationContext as LibrePodsApplication).lastPlaces }
    val places by lastPlaces.places.collectAsState()
    var locationAccess by remember { mutableStateOf(lastPlaces.access()) }
    LifecycleResumeEffect(Unit) {
        // it's changed in the settings of the phone
        locationAccess = lastPlaces.access()
        onPauseOrDispose {}
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        locationAccess = lastPlaces.access()
    }

    FindScreen(
        signal = viewModel.signal.collectAsState().value,
        state = uiState.state,
        isConnected = connectionState == ConnectionState.CONNECTED,
        isPlaying = isPlaying,
        toggleSound = { viewModel.toggleFindSound(context) },
        leftBehindAlertEnabled = uiState.settings.leftBehindAlertEnabled,
        onLeftBehindAlertChanged = { enabled -> viewModel.updateSettings { it.copy(leftBehindAlertEnabled = enabled) } },
        lostBudAlertEnabled = uiState.settings.lostBudAlertEnabled,
        onLostBudAlertChanged = { enabled ->
            viewModel.updateSettings { it.copy(lostBudAlertEnabled = enabled) }
            if (!enabled) viewModel.forgetPlace(lastPlaces)
        },
        locationAccess = locationAccess,
        onGiveLocation = {
            when (locationAccess) {
                // Android only gives them one after the other
                LocationAccess.DENIED -> permissions.launch(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                )
                LocationAccess.ONLY_WHILE_USED -> permissions.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                LocationAccess.TURNED_OFF -> context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                LocationAccess.GRANTED, LocationAccess.UNSUPPORTED -> {}
            }
        },
        lastPlace = places[viewModel.macAddress.value],
        openMap = { place ->
            try {
                context.startActivity(place.mapIntent(uiState.metadata.name))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, R.string.no_map_app, Toast.LENGTH_LONG).show()
            }
        },
        navigateBack = navigateBack
    )
}

@Composable
fun FindScreen(
    signal: AppleDevice.Signal?,
    state: AppleState,
    isConnected: Boolean,
    isPlaying: Boolean,
    toggleSound: () -> Unit,
    leftBehindAlertEnabled: Boolean,
    onLeftBehindAlertChanged: (Boolean) -> Unit,
    lostBudAlertEnabled: Boolean,
    onLostBudAlertChanged: (Boolean) -> Unit,
    locationAccess: LocationAccess,
    onGiveLocation: () -> Unit,
    lastPlace: LastPlace?,
    openMap: (LastPlace) -> Unit,
    navigateBack: (() -> Unit)?
) {
    val canPlay = isConnected && FindSoundPlayer.canPlay(state)

    SettingsPage(
        title = stringResource(R.string.find),
        navigateBack = navigateBack
    ) {
        SignalRadar(signal = signal)

        val isAvailable = isPlaying || canPlay

        StyledList(
            // a greyed out button has to tell why, and that can't be greyed out too
            description = if (isAvailable) null else stringResource(
                when {
                    !isConnected -> R.string.play_sound_not_connected
                    state.componentState.any { it.status == ComponentStatus.IN_EAR } -> R.string.play_sound_worn
                    else -> R.string.play_sound_in_case
                }
            )
        ) {
            styledListItem(
                contentText = stringResource(if (isPlaying) R.string.stop_sound else R.string.play_sound),
                supportingText = if (isAvailable) stringResource(R.string.play_sound_description) else null,
                orientation = StyledListItemOrientation.Vertical,
                enabled = isAvailable,
                onClick = toggleSound,
                leadingContent = shapedLeadingIcon(
                    icon = if (isPlaying) ExpressiveIcons.Stop else ExpressiveIcons.MyLocation,
                    shape = MaterialShapes.SoftBurst
                )
            )
        }

        if (lastPlace != null) {
            StyledList {
                styledListItem(
                    contentText = stringResource(R.string.last_place),
                    supportingText = stringResource(
                        R.string.last_place_description,
                        DateUtils.getRelativeTimeSpanString(lastPlace.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(),
                        lastPlace.accuracy.roundToInt()
                    ),
                    orientation = StyledListItemOrientation.Vertical,
                    onClick = { openMap(lastPlace) },
                    leadingContent = shapedLeadingIcon(icon = ExpressiveIcons.MyLocation, shape = MaterialShapes.Cookie6Sided)
                )
            }
        }

        StyledToggle(
            label = stringResource(R.string.lost_bud_alert),
            description = stringResource(R.string.lost_bud_alert_description),
            checked = lostBudAlertEnabled,
            onCheckedChange = onLostBudAlertChanged
        )

        if (lostBudAlertEnabled && locationAccess != LocationAccess.GRANTED && locationAccess != LocationAccess.UNSUPPORTED) {
            SetupNotice(
                title = stringResource(R.string.lost_bud_location),
                text = stringResource(
                    when (locationAccess) {
                        LocationAccess.ONLY_WHILE_USED -> R.string.lost_bud_location_always
                        LocationAccess.TURNED_OFF -> R.string.lost_bud_location_off
                        else -> R.string.lost_bud_location_description
                    }
                ),
                important = false,
                actionLabel = stringResource(
                    if (locationAccess == LocationAccess.TURNED_OFF) R.string.open_settings else R.string.allow
                ),
                onAction = onGiveLocation
            )
        }

        StyledToggle(
            label = stringResource(R.string.left_behind_alert),
            description = stringResource(R.string.left_behind_alert_description),
            checked = leftBehindAlertEnabled,
            onCheckedChange = onLeftBehindAlertChanged
        )
    }
}
