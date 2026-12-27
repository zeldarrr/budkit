package me.kavishdevar.librepods.presentation.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.RoundedPolygon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.bluetooth.MacAddress
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.devices.AirPodsSpec
import me.kavishdevar.librepods.core.devices.AirPodsSpecs
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.AppleState
import me.kavishdevar.librepods.core.devices.BaseCapability
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.core.devices.Device
import me.kavishdevar.librepods.data.app.DesignSystem
import me.kavishdevar.librepods.presentation.components.apple.ActionTile
import me.kavishdevar.librepods.presentation.components.apple.BatteryRings
import me.kavishdevar.librepods.presentation.components.apple.BlobShapes
import me.kavishdevar.librepods.presentation.components.apple.ConnectionChip
import me.kavishdevar.librepods.presentation.components.apple.DeviceArtwork
import me.kavishdevar.librepods.presentation.components.apple.DeviceName
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveButton
import me.kavishdevar.librepods.presentation.components.apple.ExpressiveIcons
import me.kavishdevar.librepods.presentation.components.apple.ListeningModeSelector
import me.kavishdevar.librepods.presentation.components.apple.MorphingBlob
import me.kavishdevar.librepods.presentation.components.apple.NoiseControlSettings
import me.kavishdevar.librepods.presentation.components.apple.ToggleTile
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.apple.noiseControlModeOf
import me.kavishdevar.librepods.presentation.components.apple.springyCorners
import me.kavishdevar.librepods.presentation.components.apple.withoutTimestamps
import me.kavishdevar.librepods.presentation.components.primitives.StyledButton
import me.kavishdevar.librepods.presentation.components.primitives.StyledIconButton
import me.kavishdevar.librepods.presentation.components.primitives.StyledList
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItem
import me.kavishdevar.librepods.presentation.components.primitives.StyledListItemOrientation
import me.kavishdevar.librepods.presentation.components.primitives.StyledScaffold
import me.kavishdevar.librepods.presentation.components.primitives.styledListItem
import me.kavishdevar.librepods.presentation.components.primitives.styledToggle
import me.kavishdevar.librepods.presentation.design.LocalDesign
import me.kavishdevar.librepods.presentation.icons.LocalIcons
import me.kavishdevar.librepods.presentation.utils.LocalDebugMode
import me.kavishdevar.librepods.presentation.utils.createAirPodsBatteryRichText
import kotlin.time.Duration.Companion.milliseconds

// commands have to reach the device even if the screen goes away
private val commandScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

@Composable
fun DeviceListScreen(
    devices: Map<MacAddress, Device<*, *, *>>,
    navigateToAppSettings: () -> Unit,
    navigateToDevice: (MacAddress) -> Unit,
    navigateToHeartRateScreen: (MacAddress) -> Unit
) {
    val material = LocalDesign.current.system == DesignSystem.Material

    StyledScaffold(
        title = stringResource(R.string.app_name),
        navigateBack = null,
        actionButtons = listOf(
            { hazeInput ->
                if (material) {
                    FilledTonalIconButton(
                        onClick = navigateToAppSettings,
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(IconButtonDefaults.mediumContainerSize(IconButtonDefaults.IconButtonWidthOption.Uniform)),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = stringResource(R.string.settings),
                            modifier = Modifier.size(IconButtonDefaults.mediumIconSize),
                        )
                    }
                } else {
                    StyledIconButton(
                        onClick = navigateToAppSettings,
                        hazeInput = hazeInput
                    ) {
                        Icon(
                            imageVector = LocalIcons.current.Settings,
                            contentDescription = stringResource(R.string.settings),
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(IconButtonDefaults.mediumIconSize)
                        )
                    }
                }
            }
        )
    ) { topPadding, bottomPadding ->
        val devicesByAddress = remember(devices) { devices.entries.toList() }

        if (devicesByAddress.isEmpty()) {
            // the devices take a moment to load
            var waited by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                delay(700.milliseconds)
                waited = true
            }
            AnimatedVisibility(visible = waited, enter = fadeIn(), exit = ExitTransition.None) {
                NoDevices(topPadding = topPadding, bottomPadding = bottomPadding)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = topPadding + if (material) 8.dp else 32.dp,
                    bottom = bottomPadding + 32.dp
                ),
                verticalArrangement = Arrangement.spacedBy(32.dp)
            ) {
                items(devicesByAddress, key = { it.key.value }) { (macAddress, device) ->
                    when (device) {
                        is AppleDevice -> if (material) {
                            DeviceCard(
                                device = device,
                                navigateToDevice = { navigateToDevice(macAddress) },
                                navigateToHeartRateScreen = { navigateToHeartRateScreen(macAddress) }
                            )
                        } else {
                            DeviceRow(
                                device = device,
                                navigateToDevice = { navigateToDevice(macAddress) },
                                navigateToHeartRateScreen = { navigateToHeartRateScreen(macAddress) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceCard(
    device: AppleDevice,
    navigateToDevice: () -> Unit,
    navigateToHeartRateScreen: () -> Unit
) {
    val connectionState by device.connectionState.collectAsState()
    val metadata by device.metadata.collectAsState()
    val spec = remember(metadata.model) { AirPodsSpecs.getSpec(metadata.model) }

    val connected = connectionState == ConnectionState.CONNECTED

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .springyCorners(if (pressed) 28.dp else 44.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(),
                    enabled = connected,
                    onClick = navigateToDevice
                )
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            DeviceArtwork(spec = spec, connectionState = connectionState)
            Spacer(modifier = Modifier.height(16.dp))
            DeviceName(name = metadata.name)
            Spacer(modifier = Modifier.height(12.dp))
            ConnectionChip(connectionState = connectionState)

            DeviceBattery(device = device, spec = spec)

            when (connectionState) {
                ConnectionState.CONNECTED -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ExpressiveButton(
                        text = stringResource(R.string.settings),
                        icon = ExpressiveIcons.Tune,
                        onClick = navigateToDevice,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalIconButton(
                        onClick = { commandScope.launch { device.disconnect() } },
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.size(ButtonDefaults.MediumContainerHeight)
                    ) {
                        Icon(
                            imageVector = ExpressiveIcons.LinkOff,
                            contentDescription = stringResource(R.string.disconnect)
                        )
                    }
                }

                ConnectionState.AVAILABLE -> ExpressiveButton(
                    text = stringResource(R.string.connect),
                    icon = LocalIcons.current.Bluetooth,
                    onClick = { commandScope.launch { device.connect() } },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 24.dp)
                )

                ConnectionState.DISCONNECTED -> Text(
                    text = stringResource(R.string.open_case_to_connect),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 16.dp)
                )

                ConnectionState.CONNECTING, ConnectionState.DISCONNECTING -> {}
            }
        }

        if (connected) {
            QuickActions(
                device = device,
                capabilities = spec.baseCapabilities,
                navigateToHeartRateScreen = navigateToHeartRateScreen
            )
        }
    }
}

@Composable
private fun DeviceBattery(device: AppleDevice, spec: AirPodsSpec) {
    val battery by device.state.collectMappedAsState { it.battery.withoutTimestamps() }

    if (battery.any { it.level > 0 }) {
        BatteryRings(battery = battery, spec = spec, modifier = Modifier.padding(top = 24.dp))
    }
}

@Composable
private fun QuickActions(
    device: AppleDevice,
    capabilities: Set<BaseCapability>,
    navigateToHeartRateScreen: () -> Unit
) {
    if (capabilities.contains(BaseCapability.LISTENING_MODE)) {
        val mode by device.state.collectMappedAsState { it.listeningMode }

        ListeningModeSelector(
            selected = noiseControlModeOf(mode),
            onSelected = {
                commandScope.launch {
                    device.setControlCommand(ControlCommandIdentifier.LISTENING_MODE, (it.ordinal + 1).toByte())
                }
            },
            showOff = mode == 1
        )
    }

    val hasConversationAwareness = capabilities.contains(BaseCapability.CONVERSATION_AWARENESS)
    val hasHeartRate = capabilities.contains(BaseCapability.HRM)
    if (!hasConversationAwareness && !hasHeartRate) return

    Row(
        modifier = Modifier.height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (hasConversationAwareness) {
            val checked by device.state.collectMappedAsState { it.conversationAwareness }

            ToggleTile(
                icon = ExpressiveIcons.Hearing,
                label = stringResource(R.string.conversation_awareness),
                checked = checked,
                onCheckedChange = { enabled ->
                    commandScope.launch {
                        device.setControlCommand(ControlCommandIdentifier.CONVERSATION_DETECT_CONFIG, enabled)
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
        }
        if (hasHeartRate) {
            ActionTile(
                icon = LocalIcons.current.VitalSigns,
                label = stringResource(R.string.heart_rate),
                onClick = navigateToHeartRateScreen,
                iconShape = MaterialShapes.Heart,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                val bpm by device.state.collectMappedAsState { it.currentHeartRate?.bpm }
                bpm?.let {
                    Text(
                        text = stringResource(R.string.heart_rate_bpm, it),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

private val AppleState.listeningMode: Int
    get() = controlStates[ControlCommandIdentifier.LISTENING_MODE]?.getOrNull(0)?.toInt() ?: 2

private val AppleState.conversationAwareness: Boolean
    get() = controlStates[ControlCommandIdentifier.CONVERSATION_DETECT_CONFIG]?.getOrNull(0) == 1.toByte()

@Composable
private fun NoDevices(topPadding: Dp, bottomPadding: Dp) {
    val context = LocalContext.current
    val material = LocalDesign.current.system == DesignSystem.Material

    val openBluetoothSettings = {
        context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    // a list, so that it scrolls when a big font doesn't leave enough space
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 32.dp, end = 32.dp, top = topPadding, bottom = bottomPadding + 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            if (material) {
                Box(
                    modifier = Modifier.size(280.dp),
                    contentAlignment = Alignment.Center
                ) {
                    MorphingBlob(
                        shapes = BlobShapes.Connected,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(240.dp)
                    )
                    MorphingBlob(
                        shapes = BlobShapes.Accent,
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        rotationStep = -45f,
                        modifier = Modifier
                            .offset(x = 92.dp, y = (-84).dp)
                            .size(84.dp)
                    )
                    Icon(
                        imageVector = LocalIcons.current.AirPodsPro3,
                        contentDescription = null,
                        modifier = Modifier.size(112.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Icon(
                        imageVector = LocalIcons.current.Bluetooth,
                        contentDescription = null,
                        modifier = Modifier
                            .offset(x = 92.dp, y = (-84).dp)
                            .size(32.dp),
                        tint = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            } else {
                Icon(
                    imageVector = LocalIcons.current.AirPodsPro3,
                    contentDescription = null,
                    modifier = Modifier.size(80.dp),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }
        item {
            Text(
                text = stringResource(R.string.no_devices_title),
                style = if (material) MaterialTheme.typography.displaySmallEmphasized else MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 24.dp)
            )
        }
        item {
            Text(
                text = stringResource(R.string.no_devices_description),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 12.dp, bottom = 32.dp)
            )
        }
        item {
            if (material) {
                ExpressiveButton(
                    text = stringResource(R.string.open_bluetooth_settings),
                    icon = LocalIcons.current.Bluetooth,
                    onClick = openBluetoothSettings
                )
            } else {
                StyledButton(onClick = openBluetoothSettings) {
                    Text(
                        text = stringResource(R.string.open_bluetooth_settings),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

/** The device with the Apple design: a list item, with the shortcuts in a list under it. */
@Composable
private fun DeviceRow(
    device: AppleDevice,
    navigateToDevice: () -> Unit,
    navigateToHeartRateScreen: () -> Unit
) {
    val connectionState by device.connectionState.collectAsState()
    val metadata by device.metadata.collectAsState()
    val spec = remember(metadata.model) { AirPodsSpecs.getSpec(metadata.model) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StyledListItem(
            onClick = if (connectionState == ConnectionState.CONNECTED) navigateToDevice else null,
            content = {
                Text(
                    text = metadata.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            leadingContent = {
                DeviceRowIcon(
                    device = device,
                    connectionState = connectionState,
                    iconName = metadata.iconName
                )
            },
            supportingContent = {
                if (connectionState == ConnectionState.CONNECTING) {
                    Text(
                        text = stringResource(R.string.connecting),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    DeviceRowBattery(device = device, spec = spec)
                }
            },
            orientation = StyledListItemOrientation.Vertical
        )

        val hasConversationAwareness = spec.baseCapabilities.contains(BaseCapability.CONVERSATION_AWARENESS)
        val hasHeartRate = spec.baseCapabilities.contains(BaseCapability.HRM)

        if (connectionState == ConnectionState.CONNECTED && (hasConversationAwareness || hasHeartRate)) {
            val listeningMode by device.state.collectMappedAsState { it.listeningMode }
            val adaptiveStrength by device.state.collectMappedAsState {
                it.controlStates[ControlCommandIdentifier.AUTO_ANC_STRENGTH]?.getOrNull(0)?.toInt() ?: 50
            }
            val conversationAwareness by device.state.collectMappedAsState { it.conversationAwareness }
            val bpm by device.state.collectMappedAsState { it.currentHeartRate?.bpm }

            StyledList {
                if (spec.baseCapabilities.contains(BaseCapability.LISTENING_MODE)) {
                    styledListItem(
                        content = {
                            NoiseControlSettings(
                                modifier = Modifier
                                    .padding(vertical = 8.dp)
                                    .height(64.dp),
                                showOffListeningMode = listeningMode == 1,
                                noiseControlModeValue = listeningMode,
                                onNoiseControlModeChanged = { newMode ->
                                    commandScope.launch {
                                        device.setControlCommand(ControlCommandIdentifier.LISTENING_MODE, newMode.toByte())
                                    }
                                },
                                adaptiveStrength = adaptiveStrength,
                                onAdaptiveStrengthChanged = {
                                    commandScope.launch {
                                        device.setControlCommand(ControlCommandIdentifier.AUTO_ANC_STRENGTH, it)
                                    }
                                },
                                showLabels = false
                            )
                        }
                    )
                }
                if (hasConversationAwareness) {
                    styledToggle(
                        label = stringResource(R.string.conversation_awareness),
                        checked = conversationAwareness,
                        onCheckedChange = { enabled ->
                            commandScope.launch {
                                device.setControlCommand(ControlCommandIdentifier.CONVERSATION_DETECT_CONFIG, enabled)
                            }
                        }
                    )
                }
                if (hasHeartRate) {
                    styledListItem(
                        contentText = stringResource(R.string.heart_rate),
                        supportingText = bpm?.let { stringResource(R.string.heart_rate_bpm, it) },
                        onClick = navigateToHeartRateScreen,
                    )
                }
            }
        }
    }
}

@Composable
private fun DeviceRowIcon(device: AppleDevice, connectionState: ConnectionState, iconName: String) {
    val colors = MaterialTheme.colorScheme
    val containerColor = animateColorAsState(
        targetValue = when (connectionState) {
            ConnectionState.CONNECTED -> colors.primaryContainer
            ConnectionState.AVAILABLE -> colors.secondaryContainer
            else -> colors.surfaceDim
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "iconContainer"
    )
    val iconColor by animateColorAsState(
        targetValue = when (connectionState) {
            ConnectionState.CONNECTED -> colors.onPrimaryContainer
            ConnectionState.AVAILABLE -> colors.onSecondaryContainer
            else -> colors.onSurface
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "icon"
    )

    val density = LocalDensity.current
    val squircle = remember(density) {
        with(density) {
            RoundedPolygon(
                numVertices = 4,
                radius = 38.dp.toPx(),
                rounding = CornerRounding(radius = 12.dp.toPx(), smoothing = 0.8f)
            )
        }
    }.toPath()

    Box(
        modifier = Modifier
            .size(72.dp)
            .pointerInput(connectionState) {
                detectTapGestures {
                    commandScope.launch {
                        when (connectionState) {
                            ConnectionState.CONNECTED -> device.disconnect()
                            ConnectionState.AVAILABLE -> device.connect()
                            else -> {}
                        }
                    }
                }
            }
            .drawBehind {
                translate(center.x, center.y) {
                    rotate(degrees = 45f, pivot = Offset.Zero) {
                        drawPath(path = squircle, color = containerColor.value)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = LocalIcons.current.fromName(iconName) ?: LocalIcons.current.Headphones,
            contentDescription = null,
            modifier = Modifier.size(32.dp),
            tint = iconColor
        )
    }
}

@Composable
private fun DeviceRowBattery(device: AppleDevice, spec: AirPodsSpec) {
    val debugMode = LocalDebugMode.current
    val battery by device.state.collectMappedAsState(key = debugMode) {
        // the debug mode shows how old they are
        if (debugMode) it.battery else it.battery.withoutTimestamps()
    }

    if (battery.isNotEmpty()) {
        val batteryRichText = createAirPodsBatteryRichText(battery = battery, airPodsSpec = spec)

        Text(
            text = batteryRichText.text,
            inlineContent = batteryRichText.inlineContent,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    } else {
        Text(
            text = stringResource(R.string.not_connected),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
