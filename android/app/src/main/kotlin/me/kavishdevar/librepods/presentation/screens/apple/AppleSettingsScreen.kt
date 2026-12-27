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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.graphics.shapes.RoundedPolygon
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.data.apple.BuddyState
import me.kavishdevar.librepods.core.devices.AirPodsSpec
import me.kavishdevar.librepods.core.devices.AirPodsSpecs
import me.kavishdevar.librepods.core.devices.AppleSettings
import me.kavishdevar.librepods.core.devices.BaseCapability
import me.kavishdevar.librepods.core.devices.Battery
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.core.devices.DeviceComponentState
import me.kavishdevar.librepods.core.devices.format
import me.kavishdevar.librepods.data.app.Design
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.components.apple.ActionTile
import me.kavishdevar.librepods.presentation.components.apple.BatteryRings
import me.kavishdevar.librepods.presentation.components.apple.BatteryView
import me.kavishdevar.librepods.presentation.components.apple.DeviceArtwork
import me.kavishdevar.librepods.presentation.components.apple.DeviceName
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveButton
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.NoiseControlSettings
import me.kavishdevar.librepods.presentation.components.apple.WearChip
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.apple.shapedLeadingIcon
import me.kavishdevar.librepods.presentation.components.apple.withoutLiveData
import me.kavishdevar.librepods.presentation.components.primitives.StyledButton
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItem
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItemOrientation
import me.kavishdevar.librepods.presentation.components.primitives.StyledScaffold
import me.kavishdevar.librepods.presentation.components.primitives.StyledSlider
import me.kavishdevar.librepods.presentation.components.primitives.StyledToggle
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.design.LibrePodsTheme
import me.kavishdevar.librepods.presentation.design.LocalDesign
import me.kavishdevar.librepods.presentation.icons.LocalIcons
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
    navigateToConnection: () -> Unit,
    navigateToPopups: () -> Unit,
    navigateToFind: () -> Unit,
    navigateToTools: () -> Unit,
    navigateToAbout: () -> Unit,
    navigateToHearingProtection: () -> Unit,
    navigateToHearingAid: () -> Unit,
    navigateToRecordingScreen: () -> Unit,
    navigateToDebugScreen: () -> Unit,
    navigateToHeartRateScreen: () -> Unit
) {
    val debugMode = LocalDebugMode.current

    // the state changes with every packet and every heartbeat, which this screen only shows in debug mode
    val uiState by viewModel.uiState.collectMappedAsState(key = debugMode) {
        if (debugMode) it else it.withoutLiveData()
    }
    val heartRate = viewModel.uiState.collectMappedAsState { it.state.currentHeartRate?.bpm }

    AppleSettingsScreen(
        uiState = uiState,
        heartRate = { heartRate.value },

        setControlCommandInt = { id, value -> viewModel.setControlCommand(id, value) },

        updateSettings = viewModel::updateSettings,

        disconnect = viewModel::disconnect,

        navigateBack = navigateBack,
        navigateToRename = navigateToRename,
        navigateToSound = navigateToSound,
        navigateToControls = navigateToControls,
        navigateToConnection = navigateToConnection,
        navigateToPopups = navigateToPopups,
        navigateToFind = navigateToFind,
        navigateToTools = navigateToTools,
        navigateToAbout = navigateToAbout,
        navigateToHearingProtection = navigateToHearingProtection,
        navigateToHearingAid = navigateToHearingAid,
        navigateToRecordingScreen = navigateToRecordingScreen,
        navigateToHeartRateScreen = navigateToHeartRateScreen,
        navigateToDebugScreen = navigateToDebugScreen
    )
}

@SuppressLint("MissingPermission", "UnspecifiedRegisterReceiverFlag")
@Composable
fun AppleSettingsScreen(
    uiState: AppleUiState,
    heartRate: () -> Int?,

    setControlCommandInt: (ControlCommandIdentifier, Int) -> Unit,

    updateSettings: (transform: (AppleSettings) -> AppleSettings) -> Unit,

    disconnect: () -> Unit,

    navigateBack: (() -> Unit)?,
    navigateToRename: () -> Unit,
    navigateToSound: () -> Unit,
    navigateToControls: () -> Unit,
    navigateToConnection: () -> Unit,
    navigateToPopups: () -> Unit,
    navigateToFind: () -> Unit,
    navigateToTools: () -> Unit,
    navigateToAbout: () -> Unit,
    navigateToHearingProtection: () -> Unit,
    navigateToHearingAid: () -> Unit,
    navigateToRecordingScreen: () -> Unit,
    navigateToHeartRateScreen: () -> Unit,
    navigateToDebugScreen: () -> Unit
) {
    val state = uiState.state
    val settings = uiState.settings
    val metadata = uiState.metadata

    val spec = AirPodsSpecs.getSpec(metadata.model)

    val baseCapabilities = spec.baseCapabilities

    val material = LocalDesign.current.system == DesignSystem.Material
    val debugMode = LocalDebugMode.current

    StyledScaffold(
        // the header already has the name in big with the Material design
        title = if (material) metadata.modelName.ifBlank { metadata.name } else metadata.name,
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
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPadding, bottom = bottomPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            fun section(key: String, spacing: Dp = 16.dp, content: @Composable () -> Unit) {
                item(key = key, contentType = key) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(modifier = Modifier.height(spacing))
                        content()
                    }
                }
            }

            fun name() = section("name") {
                StyledListItem(
                    contentText = stringResource(R.string.name),
                    supportingText = metadata.name,
                    onClick = navigateToRename,
                )
            }

            fun listeningMode(spacing: Dp) {
                if (!baseCapabilities.contains(BaseCapability.LISTENING_MODE)) return

                section("listening_mode", spacing) {
                    NoiseControlSettings(
                        modifier = if (material) Modifier else Modifier.height(100.dp),
                        showOffListeningMode = state.controlStates[ControlCommandIdentifier.ALLOW_OFF_OPTION]?.getOrNull(0)?.toInt() == 1,
                        noiseControlModeValue = state.controlStates[ControlCommandIdentifier.LISTENING_MODE]?.getOrNull(0)?.toInt() ?: 3,
                        onNoiseControlModeChanged = {
                            setControlCommandInt(
                                ControlCommandIdentifier.LISTENING_MODE, it
                            )
                        },
                        adaptiveStrength = state.controlStates[ControlCommandIdentifier.AUTO_ANC_STRENGTH]?.getOrNull(0)?.toInt() ?: 50,
                        onAdaptiveStrengthChanged = {
                            setControlCommandInt(
                                ControlCommandIdentifier.AUTO_ANC_STRENGTH, it
                            )
                        }
                    )

                    // the selector of the Apple design has it
                    if (material && baseCapabilities.contains(BaseCapability.ADAPTIVE_AUDIO)) {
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

            val hasRecorder = metadata.version3.isNotBlank() && metadata.version3.first().digitToInt() >= 8
            val hasHeartRate = baseCapabilities.contains(BaseCapability.HRM)
            val showAlertDisabledMessage = state.hrmState != BuddyState.ACTIVE && settings.hrmAlertEnabled

            fun recorderItem() {
                if (hasRecorder) section("recording") {
                    StyledListItem(
                        contentText = stringResource(R.string.recorder),
                        supportingText = stringResource(R.string.recorder_description),
                        onClick = navigateToRecordingScreen,
                        orientation = StyledListItemOrientation.Vertical
                    )
                }
            }

            fun heartRateItem() {
                if (hasHeartRate) section("heart_rate") {
                    StyledListItem(
                        contentText = stringResource(R.string.heart_rate),
                        onClick = navigateToHeartRateScreen,
                        supportingText = if (showAlertDisabledMessage) stringResource(R.string.heart_rate_alerts_disabled_warning) else heartRate()?.let { stringResource(R.string.heart_rate_bpm, it) },
                        orientation = if (showAlertDisabledMessage) StyledListItemOrientation.Vertical else StyledListItemOrientation.Horizontal
                    )
                }
            }

            fun tiles() {
                if (hasRecorder || hasHeartRate) section("tiles", 24.dp) {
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
                    fun category(title: Int, summary: String?, icon: ImageVector, shape: RoundedPolygon, onClick: () -> Unit) = styledListItem(
                        contentText = stringResource(title),
                        supportingText = summary,
                        orientation = StyledListItemOrientation.Vertical,
                        onClick = onClick,
                        leadingContent = shapedLeadingIcon(icon, shape)
                    )

                    category(R.string.sound, stringResource(R.string.sound_summary), ExpressiveIcons.GraphicEq, MaterialShapes.Cookie6Sided, navigateToSound)
                    category(R.string.controls, stringResource(R.string.controls_summary), ExpressiveIcons.TouchApp, MaterialShapes.Cookie9Sided, navigateToControls)
                    if (BaseCapability.PPE in baseCapabilities) {
                        category(R.string.hearing_protection, stringResource(R.string.hearing_protection_summary), ExpressiveIcons.HealthAndSafety, MaterialShapes.Clover4Leaf, navigateToHearingProtection)
                    }
                    if (BaseCapability.HEARING_AID in baseCapabilities && uiState.vendorIdHook) {
                        category(R.string.hearing_aid, null, ExpressiveIcons.Hearing, MaterialShapes.Sunny, navigateToHearingAid)
                    }
                    category(R.string.connection_and_battery, stringResource(R.string.connection_and_battery_summary), LocalIcons.current.Bluetooth, MaterialShapes.Cookie7Sided, navigateToConnection)
                    category(R.string.popups, stringResource(R.string.popups_summary), ExpressiveIcons.Layers, MaterialShapes.Cookie4Sided, navigateToPopups)
                    category(R.string.tools, stringResource(R.string.tools_summary), ExpressiveIcons.Apps, MaterialShapes.Clover4Leaf, navigateToTools)
                    category(R.string.find, stringResource(R.string.find_summary), ExpressiveIcons.MyLocation, MaterialShapes.SoftBurst, navigateToFind)
                    category(R.string.about, metadata.modelName.ifBlank { null }, LocalIcons.current.Headphones, MaterialShapes.Cookie12Sided, navigateToAbout)
                }
            }

            fun debug() {
                if (!debugMode) return

                section("show_cached_battery") {
                    StyledToggle(
                        label = "show cached battery",
                        checked = settings.cacheDisconnectedComponentBattery,
                        onCheckedChange = { enabled ->
                            updateSettings { it.copy(cacheDisconnectedComponentBattery = enabled) }
                        }
                    )
                }
                section("debug_button", 0.dp) {
                    StyledListItem(
                        contentText = "debug",
                        onClick = navigateToDebugScreen
                    )
                }
            }

            if (material) {
                section("header", 8.dp) {
                    DeviceHeader(
                        name = metadata.name,
                        spec = spec,
                        battery = state.battery,
                        componentState = state.componentState,
                        navigateToRename = navigateToRename
                    )
                }

                listeningMode(32.dp)
                tiles()
                categories(24.dp)

                section("disconnect_button", 32.dp) {
                    ExpressiveButton(
                        text = stringResource(R.string.disconnect),
                        icon = ExpressiveIcons.LinkOff,
                        onClick = disconnect,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    )
                }

                debug()
            } else {
                section("battery") {
                    BatteryView(
                        batteryList = state.battery,
                        primaryImageRes = spec.primaryImageRes,
                        caseImageRes = spec.caseImageRes
                    )
                }

                name()
                listeningMode(16.dp)
                heartRateItem()
                recorderItem()
                categories(24.dp)

                section("disconnect_button", 28.dp) {
                    StyledButton(
                        onClick = disconnect,
                        backdrop = rememberLayerBackdrop(),
                        isInteractive = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.disconnect),
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Start,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                debug()
            }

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
    componentState: Set<DeviceComponentState>,
    navigateToRename: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        DeviceArtwork(spec = spec, connectionState = ConnectionState.CONNECTED)
        Spacer(modifier = Modifier.height(16.dp))
        DeviceName(name = name, modifier = Modifier.semantics { heading() })
        Spacer(modifier = Modifier.height(8.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            WearChip(componentState = componentState)
            FilledTonalButton(
                onClick = navigateToRename,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight, hasStartIcon = true)
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.IconSize)
                )
                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                Text(text = stringResource(R.string.rename))
            }
        }

        if (battery.any { it.level > 0 }) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp),
                shape = MaterialTheme.shapes.extraLargeIncreased,
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                BatteryRings(battery = battery, spec = spec, modifier = Modifier.padding(20.dp))
            }
        }
    }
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
            icon = LocalIcons.current.VitalSigns,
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
    if (hasHeartRate && hasRecorder && !showAlertDisabledMessage && LocalDensity.current.fontScale <= 1.3f) {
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
            startImageVector = LocalIcons.current.SpeakerMin,
            endImageVector = LocalIcons.current.SpeakerMax,
            independent = true,
            description = stringResource(R.string.adaptive_audio_description)
        )
    }
}

@Preview(name = "Apple")
@Composable
fun AppleSettingsScreenPreviewApple() {
    LibrePodsTheme(
        design = Design(
            system = DesignSystem.Apple,
        )
    ) {
        AppleSettingsScreen(
            uiState = AppleUiState(),
            heartRate = { 72 },

            setControlCommandInt = { _, _ -> },

            updateSettings = { _ -> },

            disconnect = {},

            navigateBack = null,
            navigateToRename = {},
            navigateToSound = {},
            navigateToControls = {},
            navigateToConnection = {},
            navigateToPopups = {},
            navigateToFind = {},
            navigateToTools = {},
            navigateToAbout = {},
            navigateToHearingProtection = {},
            navigateToHearingAid = {},
            navigateToRecordingScreen = {},
            navigateToHeartRateScreen = {},
            navigateToDebugScreen = {}
        )
    }
}

@Preview(name = "Material")
@Composable
fun AppleSettingsScreenPreviewMaterial() {
    LibrePodsTheme(
        design = Design(
            system = DesignSystem.Material,
        )
    ) {
        AppleSettingsScreen(
            uiState = AppleUiState(),
            heartRate = { 72 },

            setControlCommandInt = { _, _ -> },

            updateSettings = { _ -> },

            disconnect = {},

            navigateBack = null,
            navigateToRename = {},
            navigateToSound = {},
            navigateToControls = {},
            navigateToConnection = {},
            navigateToPopups = {},
            navigateToFind = {},
            navigateToTools = {},
            navigateToAbout = {},
            navigateToHearingProtection = {},
            navigateToHearingAid = {},
            navigateToRecordingScreen = {},
            navigateToHeartRateScreen = {},
            navigateToDebugScreen = {}
        )
    }
}
