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

import me.kavishdevar.librepods.presentation.screens.ConnectionActions
import me.kavishdevar.librepods.presentation.components.apple.ConnectionChip
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.delay
import androidx.compose.ui.text.style.TextAlign
import android.text.format.DateUtils
import androidx.compose.runtime.produceState
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import android.annotation.SuppressLint
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.graphics.shapes.RoundedPolygon
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.data.SceneKind
import me.kavishdevar.librepods.core.data.apple.BuddyState
import me.kavishdevar.librepods.core.devices.AirPodsSpec
import me.kavishdevar.librepods.core.devices.AirPodsSpecs
import me.kavishdevar.librepods.core.devices.AppleSettings
import me.kavishdevar.librepods.core.devices.BaseCapability
import me.kavishdevar.librepods.core.devices.Battery
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.core.devices.DeviceComponentState
import me.kavishdevar.librepods.core.devices.format
import me.kavishdevar.librepods.core.devices.listeningModes
import me.kavishdevar.librepods.presentation.components.apple.ActionTile
import me.kavishdevar.librepods.presentation.components.apple.BatteryRings
import me.kavishdevar.librepods.presentation.components.apple.DeviceArtwork
import me.kavishdevar.librepods.presentation.components.apple.DeviceName
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveButton
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.NoiseControlSettings
import me.kavishdevar.librepods.presentation.components.apple.NoticeCard
import me.kavishdevar.librepods.presentation.components.apple.ScenesRow
import me.kavishdevar.librepods.presentation.components.apple.WearChip
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.apple.shapedLeadingIcon
import me.kavishdevar.librepods.presentation.components.apple.withoutLiveData
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItem
import me.kavishdevar.librepods.presentation.components.primitives.StyledScaffold
import me.kavishdevar.librepods.presentation.components.primitives.StyledSlider
import me.kavishdevar.librepods.presentation.components.primitives.StyledToggle
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.components.rememberBreakdown
import me.kavishdevar.librepods.presentation.design.Feel
import me.kavishdevar.librepods.presentation.design.LibrePodsTheme
import me.kavishdevar.librepods.presentation.design.LocalLook
import me.kavishdevar.librepods.presentation.design.buzzing
import me.kavishdevar.librepods.presentation.design.isCompact
import me.kavishdevar.librepods.presentation.icons.MaterialIcons
import me.kavishdevar.librepods.presentation.utils.LocalDebugMode
import me.kavishdevar.librepods.presentation.viewmodel.AppleUiState
import me.kavishdevar.librepods.presentation.viewmodel.AppleViewModel
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun AppleSettingsRoute(
    viewModel: AppleViewModel,
    navigateBack: (() -> Unit)?,
    navigateToRename: () -> Unit,
    navigateToSound: () -> Unit,
    navigateToControls: () -> Unit,
    navigateToDeviceMore: () -> Unit,
    navigateToTools: () -> Unit,
    navigateToFind: () -> Unit,
    navigateToHearing: () -> Unit,
    navigateToRecordingScreen: () -> Unit,
    navigateToDebugScreen: () -> Unit,
    navigateToHeartRateScreen: () -> Unit
) {
    val debugMode = LocalDebugMode.current
    val connectionState by viewModel.connectionState.collectAsState()
    val batteryTime = viewModel.uiState.collectMappedAsState { uiState -> uiState.state.battery.maxOfOrNull { it.timestamp } }

    // the state changes with every packet and every heartbeat, which this screen only shows in debug mode
    val uiState by viewModel.uiState.collectMappedAsState(key = debugMode) {
        if (debugMode) it else it.withoutLiveData()
    }
    val heartRate = viewModel.uiState.collectMappedAsState { it.state.currentHeartRate?.bpm }

    AppleSettingsScreen(
        uiState = uiState,
        connectionState = connectionState,
        batteryTime = { batteryTime.value },
        heartRate = { heartRate.value },

        setControlCommandInt = { id, value -> viewModel.setControlCommand(id, value) },
        setListeningMode = { viewModel.setListeningMode(it) },

        setScene = { if (it == null) viewModel.stopScene() else viewModel.startScene(it) },

        updateSettings = viewModel::updateSettings,

        connect = viewModel::connect,
        disconnect = viewModel::disconnect,

        navigateBack = navigateBack,
        navigateToRename = navigateToRename,
        navigateToSound = navigateToSound,
        navigateToControls = navigateToControls,
        navigateToDeviceMore = navigateToDeviceMore,
        navigateToTools = navigateToTools,
        navigateToFind = navigateToFind,
        navigateToHearing = navigateToHearing,
        navigateToRecordingScreen = navigateToRecordingScreen,
        navigateToHeartRateScreen = navigateToHeartRateScreen,
        navigateToDebugScreen = navigateToDebugScreen
    )
}

@SuppressLint("MissingPermission", "UnspecifiedRegisterReceiverFlag")
@Composable
fun AppleSettingsScreen(
    uiState: AppleUiState,
    connectionState: ConnectionState,
    batteryTime: () -> Long?,
    heartRate: () -> Int?,

    setControlCommandInt: (ControlCommandIdentifier, Int) -> Unit,
    setListeningMode: (Int) -> Unit,
    setScene: (SceneKind?) -> Unit,

    updateSettings: (transform: (AppleSettings) -> AppleSettings) -> Unit,

    connect: () -> Unit,
    disconnect: () -> Unit,

    navigateBack: (() -> Unit)?,
    navigateToRename: () -> Unit,
    navigateToSound: () -> Unit,
    navigateToControls: () -> Unit,
    navigateToDeviceMore: () -> Unit,
    navigateToTools: () -> Unit,
    navigateToFind: () -> Unit,
    navigateToHearing: () -> Unit,
    navigateToRecordingScreen: () -> Unit,
    navigateToHeartRateScreen: () -> Unit,
    navigateToDebugScreen: () -> Unit
) {
    val isConnected = connectionState == ConnectionState.CONNECTED
    val state = uiState.state
    val settings = uiState.settings
    val metadata = uiState.metadata

    val spec = AirPodsSpecs.getSpec(metadata.model)

    val baseCapabilities = spec.baseCapabilities

    val debugMode = LocalDebugMode.current

    val breakdown = rememberBreakdown(settings)
    val listState = rememberLazyListState()
    val isNameVisible by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }

    StyledScaffold(
        // the name is already in big at the top of the page
        title = if (isNameVisible) "" else metadata.name,
        // the first page of the app doesn't need one
        showTopBar = navigateBack != null,
        navigateBack = navigateBack
    ) { topPadding, bottomPadding ->
        if (debugMode) {
            var offset by remember { mutableStateOf(Offset.Zero) }
            // only a label until it's touched, it would hide the settings
            var isDebugOpen by remember { mutableStateOf(false) }

            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .then(if (isDebugOpen) Modifier.fillMaxWidth(0.35f) else Modifier)
                    .zIndex(999f)
                    .offset {
                        IntOffset(offset.x.roundToInt(), offset.y.roundToInt())
                    }
                    .background(MaterialTheme.colorScheme.surfaceDim.copy(if (isDebugOpen) 0.9f else 0.6f))
                    .clickable { isDebugOpen = !isDebugOpen }
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            offset += dragAmount
                        }
                    }
            ) {
                Text(
                    text = if (!isDebugOpen) "[debug]" else "[debug]" +
                        "\n${state.aacpPackets.size} aacp packets" +
                        "\nstate: ${state.state}" +
                        "\ncase lid: ${state.caseLidOpen}" +
                        "\nbattery: ${state.battery.format()}" +
                        "\nconnectedDevices: ${state.connectedDevices.joinToString(separator = ",") { it.macAddress.value }}" +
                        "\naudioSource: ${state.audioSource.mac} (${state.audioSource.type})" +
                        "\nprimary: ${state.primaryComponent}",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 8.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .padding(8.dp)
                )
            }
        }

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPadding, bottom = bottomPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            fun section(key: String, spacing: Dp = 16.dp, content: @Composable () -> Unit) {
                item(key = key, contentType = key) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(modifier = Modifier.height(if (isCompact()) spacing / 2 else spacing))
                        content()
                    }
                }
            }

            fun listeningMode(spacing: Dp) {
                if (!isConnected || !baseCapabilities.contains(BaseCapability.LISTENING_MODE)) return

                section("listening_mode", spacing) {
                    NoiseControlSettings(
                        modes = AirPodsSpecs.getSpec(metadata.model).listeningModes,
                        noiseControlModeValue = state.controlStates[ControlCommandIdentifier.LISTENING_MODE]?.getOrNull(0)?.toInt() ?: 3,
                        onNoiseControlModeChanged = setListeningMode
                    )

                    if (baseCapabilities.contains(BaseCapability.ADAPTIVE_AUDIO)) {
                        AnimatedVisibility(
                            visible = state.controlStates[ControlCommandIdentifier.LISTENING_MODE]?.getOrNull(0)?.toInt() == 4,
                            enter = fadeIn() + expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
                            exit = fadeOut() + shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec())
                        ) {
                            AdaptiveStrengthSlider(
                                strength = state.controlStates[ControlCommandIdentifier.AUTO_ANC_STRENGTH]?.getOrNull(0)?.toInt() ?: 50,
                                onStrengthChange = { setControlCommandInt(ControlCommandIdentifier.AUTO_ANC_STRENGTH, it) },
                                modifier = Modifier.padding(top = 16.dp)
                            )
                        }
                    }
                }
            }

            val hasRecorder = isConnected && metadata.version3.isNotBlank() && metadata.version3.first().digitToInt() >= 8
            val hasHeartRate = baseCapabilities.contains(BaseCapability.HRM)
            val showAlertDisabledMessage = isConnected && state.hrmState != BuddyState.ACTIVE && settings.hrmAlertEnabled

            fun tiles() {
                if (hasRecorder || hasHeartRate) section("tiles", 16.dp) {
                    DeviceTiles(
                        hasHeartRate = hasHeartRate,
                        heartRate = heartRate,
                        showAlertDisabledMessage = showAlertDisabledMessage,
                        navigateToHeartRateScreen = navigateToHeartRateScreen,
                        hasRecorder = hasRecorder,
                        navigateToRecordingScreen = navigateToRecordingScreen
                    )
                }
            }

            /** One line per page: the settings themselves are there, not here. */
            fun categories(spacing: Dp) = section("categories", spacing) {
                StyledList {
                    @Composable
                    fun category(
                        title: Int, summary: String?, icon: ImageVector, shape: RoundedPolygon, onClick: () -> Unit, isAvailable: Boolean = true
                    ) = styledListItem(
                        contentText = stringResource(title),
                        supportingText = if (isAvailable) summary else stringResource(R.string.once_connected),
                        enabled = isAvailable,
                        onClick = onClick,
                        leadingContent = shapedLeadingIcon(icon, shape)
                    )

                    category(R.string.sound, stringResource(R.string.sound_summary), ExpressiveIcons.GraphicEq, MaterialShapes.Cookie6Sided, navigateToSound)
                    category(R.string.controls, stringResource(R.string.controls_summary), ExpressiveIcons.TouchApp, MaterialShapes.Cookie9Sided, navigateToControls, isConnected)
                    if (hasHearingPage(baseCapabilities, uiState.vendorIdHook)) {
                        category(R.string.hearing, stringResource(R.string.hearing_summary), ExpressiveIcons.Hearing, MaterialShapes.Sunny, navigateToHearing, isConnected)
                    }
                    category(R.string.tools, stringResource(R.string.tools_summary), ExpressiveIcons.Apps, MaterialShapes.Clover4Leaf, navigateToTools)
                    category(R.string.airpods, stringResource(R.string.airpods_summary), MaterialIcons.Headphones, MaterialShapes.Cookie7Sided, navigateToDeviceMore)
                }
            }

            fun debug() {
                if (!debugMode) return

                section("show_cached_battery") {
                    StyledToggle(
                        label = stringResource(R.string.keep_last_battery),
                        checked = settings.cacheDisconnectedComponentBattery,
                        onCheckedChange = { enabled ->
                            updateSettings { it.copy(cacheDisconnectedComponentBattery = enabled) }
                        }
                    )
                }
                section("debug_button", 0.dp) {
                    StyledListItem(
                        contentText = stringResource(R.string.received_packets),
                        onClick = navigateToDebugScreen
                    )
                }
            }

            section("header", 8.dp) {
                DeviceHeader(
                    name = metadata.name,
                    spec = spec,
                    battery = state.battery,
                    batteryTime = batteryTime,
                    connectionState = connectionState,
                    componentState = state.componentState,
                    disconnect = disconnect,
                    navigateToRename = navigateToRename
                )
            }

            if (!isConnected) section("connect", 16.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ConnectionActions(connectionState = connectionState, onConnect = connect)
                    ExpressiveButton(
                        text = stringResource(R.string.find),
                        icon = ExpressiveIcons.MyLocation,
                        onClick = navigateToFind,
                        colors = ButtonDefaults.filledTonalButtonColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (isConnected && breakdown != null) section("breakdown") {
                NoticeCard(
                    title = stringResource(R.string.repair_missing),
                    text = breakdown.text,
                    actionLabel = breakdown.action,
                    onAction = breakdown.repair,
                    onIgnore = breakdown.ignore
                )
            }

            listeningMode(16.dp)
            if (isConnected) section("scenes") { ScenesRow(active = settings.activeScene, onChanged = setScene) }
            tiles()
            categories(16.dp)

            debug()

            item(key = "bottom_spacer") { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

/** The artwork, the name, how the buds are worn, and the battery. */
@Composable
private fun DeviceHeader(
    name: String,
    spec: AirPodsSpec,
    battery: Set<Battery>,
    batteryTime: () -> Long?,
    connectionState: ConnectionState,
    componentState: Set<DeviceComponentState>,
    disconnect: () -> Unit,
    navigateToRename: () -> Unit
) {
    val isConnected = connectionState == ConnectionState.CONNECTED
    val compact = isCompact()

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // what's under it is what the page is for
        DeviceArtwork(spec = spec, connectionState = connectionState, isSmall = true)
        Spacer(modifier = Modifier.height(8.dp))
        DeviceName(name = name, modifier = Modifier.semantics { heading() })
        Spacer(modifier = Modifier.height(8.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            if (!isConnected) ConnectionChip(connectionState = connectionState)
            else {
                WearChip(componentState = componentState)
                FilledTonalIconButton(onClick = buzzing(onClick = navigateToRename), shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Default.Edit, stringResource(R.string.rename), Modifier.size(20.dp))
                }
                FilledTonalIconButton(onClick = buzzing(Feel.CONFIRM, disconnect), shapes = IconButtonDefaults.shapes()) {
                    Icon(ExpressiveIcons.LinkOff, stringResource(R.string.disconnect), Modifier.size(20.dp))
                }
            }
        }

        if (battery.any { it.level > 0 }) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                shape = MaterialTheme.shapes.extraLargeIncreased,
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Column(Modifier.padding(if (compact) 12.dp else 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    BatteryRings(battery = battery, spec = spec)
                    if (!isConnected) batteryTime()?.let { LastSeen(it) }
                }
            }
        }
    }
}

@Composable
private fun LastSeen(time: Long) {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1.minutes)
        }
    }
    if (time <= 0) return
    Text(
        text = if (now - time < DateUtils.MINUTE_IN_MILLIS) stringResource(R.string.last_seen_now) else stringResource(
            R.string.last_seen,
            // it starts with a capital in some languages
            DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS).toString().replaceFirstChar(Char::lowercase)
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 8.dp)
    )
}

@Composable
private fun DeviceTiles(
    hasHeartRate: Boolean,
    heartRate: () -> Int?,
    showAlertDisabledMessage: Boolean,
    navigateToHeartRateScreen: () -> Unit,
    hasRecorder: Boolean,
    navigateToRecordingScreen: () -> Unit
) {
    val heartRateTile = @Composable { modifier: Modifier ->
        ActionTile(
            icon = MaterialIcons.VitalSigns,
            iconShape = MaterialShapes.Heart,
            label = stringResource(R.string.heart_rate),
            onClick = navigateToHeartRateScreen,
            modifier = modifier
        ) {
            if (showAlertDisabledMessage) {
                Text(
                    text = stringResource(R.string.heart_rate_alerts_disabled_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            } else heartRate()?.let {
                Text(
                    text = stringResource(R.string.heart_rate_bpm, it),
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
    val recorderTile = @Composable { modifier: Modifier ->
        ActionTile(
            icon = ExpressiveIcons.GraphicEq,
            iconShape = MaterialShapes.Cookie6Sided,
            label = stringResource(R.string.recorder),
            onClick = navigateToRecordingScreen,
            modifier = modifier
        ) {
            Text(
                text = stringResource(R.string.recorder_description),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    // long texts need the whole width
    if (hasHeartRate && hasRecorder && !showAlertDisabledMessage && LocalDensity.current.fontScale * LocalLook.current.textScale <= 1.3f) {
        Row(
            modifier = Modifier.height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
            heartRateTile(modifier)
            recorderTile(modifier)
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (hasHeartRate) heartRateTile(Modifier.fillMaxWidth())
            if (hasRecorder) recorderTile(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun AdaptiveStrengthSlider(
    strength: Int,
    onStrengthChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val sliderValue = remember { mutableFloatStateOf(100f - strength) }
    val currentOnStrengthChange by rememberUpdatedState(onStrengthChange)

    LaunchedEffect(sliderValue) {
        snapshotFlow { sliderValue.floatValue }
            // opening the screen isn't a change
            .drop(1)
            .debounce(100.milliseconds)
            .collect { value -> currentOnStrengthChange((100 - value).toInt()) }
    }

    Box(modifier = modifier) {
        StyledSlider(
            value = sliderValue.floatValue,
            onValueChange = { sliderValue.floatValue = it },
            valueRange = 0f..100f,
            snapPoints = listOf(0f, 50f, 100f),
            startImageVector = MaterialIcons.SpeakerMin,
            endImageVector = MaterialIcons.SpeakerMax,
            description = stringResource(R.string.adaptive_audio_description)
        )
    }
}

@Preview
@Composable
fun AppleSettingsScreenPreview() {
    LibrePodsTheme {
        AppleSettingsScreen(
            uiState = AppleUiState(),
            connectionState = ConnectionState.CONNECTED,
            batteryTime = { null },
            heartRate = { 72 },

            setControlCommandInt = { _, _ -> },
            setListeningMode = {},
            setScene = {},

            updateSettings = { _ -> },

            connect = {},
            disconnect = {},

            navigateBack = null,
            navigateToRename = {},
            navigateToSound = {},
            navigateToControls = {},
            navigateToDeviceMore = {},
            navigateToTools = {},
            navigateToFind = {},
            navigateToHearing = {},
            navigateToRecordingScreen = {},
            navigateToHeartRateScreen = {},
            navigateToDebugScreen = {}
        )
    }
}
