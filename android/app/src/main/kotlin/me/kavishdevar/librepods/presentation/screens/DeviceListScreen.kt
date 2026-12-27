package me.kavishdevar.librepods.presentation.screens

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.time.Duration.Companion.milliseconds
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
import me.kavishdevar.librepods.core.devices.listeningModes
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
import me.kavishdevar.librepods.presentation.components.apple.ToggleTile
import me.kavishdevar.librepods.presentation.components.apple.collectMappedAsState
import me.kavishdevar.librepods.presentation.components.apple.noiseControlModeOf
import me.kavishdevar.librepods.presentation.components.apple.springyCorners
import me.kavishdevar.librepods.presentation.components.apple.withoutTimestamps
import me.kavishdevar.librepods.presentation.components.primitives.SettingsPage
import me.kavishdevar.librepods.presentation.components.primitives.StyledScaffold
import me.kavishdevar.librepods.presentation.design.isCompact
import me.kavishdevar.librepods.presentation.icons.MaterialIcons

// commands have to reach the device even if the screen goes away
private val commandScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

// more than that has to scroll anyway
private const val MAX_DEVICES_ON_ONE_PAGE = 2

@Composable
fun DeviceListScreen(
    devices: Map<MacAddress, Device<*, *, *>>,
    navigateToAppSettings: () -> Unit,
    navigateToDevice: (MacAddress) -> Unit,
    navigateToHeartRateScreen: (MacAddress) -> Unit
) {
    val title = stringResource(R.string.app_name)

    val deviceItem: @Composable (MacAddress, Device<*, *, *>) -> Unit = { macAddress, device ->
        when (device) {
            is AppleDevice -> DeviceCard(
                device = device,
                // the page has no top bar to put this in
                navigateToAppSettings = navigateToAppSettings.takeIf { macAddress == devices.keys.first() },
                navigateToDevice = { navigateToDevice(macAddress) },
                navigateToHeartRateScreen = { navigateToHeartRateScreen(macAddress) }
            )
        }
    }

    if (devices.size in 1..MAX_DEVICES_ON_ONE_PAGE) {
        // a card is much taller once its device is connected
        val connected = devices.map { (macAddress, device) ->
            key(macAddress) { device.connectionState.collectAsState().value == ConnectionState.CONNECTED }
        }

        SettingsPage(title = title, navigateBack = null, showTopBar = false, fitKey = connected) {
            devices.forEach { (macAddress, device) ->
                key(macAddress) { deviceItem(macAddress, device) }
            }
        }
        return
    }

    StyledScaffold(title = title, navigateBack = null, showTopBar = false) { topPadding, bottomPadding ->
        if (devices.isEmpty()) {
            // the devices take a moment to load
            var waited by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                delay(700.milliseconds)
                waited = true
            }
            AnimatedVisibility(visible = waited, enter = fadeIn(), exit = ExitTransition.None) {
                NoDevices(topPadding = topPadding, bottomPadding = bottomPadding)
            }
            SettingsButton(
                onClick = navigateToAppSettings,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = topPadding + 8.dp, end = 16.dp)
            )
        } else {
            val devicesByAddress = remember(devices) { devices.entries.toList() }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = topPadding + 8.dp,
                    bottom = bottomPadding + 32.dp
                ),
                verticalArrangement = Arrangement.spacedBy(if (isCompact()) 16.dp else 32.dp)
            ) {
                items(devicesByAddress, key = { it.key.value }) { (macAddress, device) -> deviceItem(macAddress, device) }
            }
        }
    }
}

@Composable
private fun SettingsButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    FilledTonalIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        modifier = modifier.size(48.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.Settings,
            contentDescription = stringResource(R.string.app_settings)
        )
    }
}

@Composable
private fun DeviceCard(
    device: AppleDevice,
    navigateToAppSettings: (() -> Unit)?,
    navigateToDevice: () -> Unit,
    navigateToHeartRateScreen: () -> Unit
) {
    val connectionState by device.connectionState.collectAsState()
    val metadata by device.metadata.collectAsState()
    val spec = remember(metadata.model) { AirPodsSpecs.getSpec(metadata.model) }

    val connected = connectionState == ConnectionState.CONNECTED

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val compact = isCompact()
    val gap = if (compact) 8.dp else 12.dp
    // between what's in the card
    val space = if (compact) 12.dp else 24.dp

    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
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
                .padding(if (compact) 16.dp else 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box {
                DeviceArtwork(spec = spec, connectionState = connectionState)
                navigateToAppSettings?.let {
                    SettingsButton(onClick = it, modifier = Modifier.align(Alignment.TopEnd))
                }
            }
            Spacer(modifier = Modifier.height(if (compact) 8.dp else 16.dp))
            DeviceName(name = metadata.name)
            Spacer(modifier = Modifier.height(gap))
            ConnectionChip(connectionState = connectionState)

            DeviceBattery(device = device, spec = spec, modifier = Modifier.padding(top = space))

            when (connectionState) {
                ConnectionState.CONNECTED -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = space),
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
                    icon = MaterialIcons.Bluetooth,
                    onClick = { commandScope.launch { device.connect() } },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = space)
                )

                ConnectionState.DISCONNECTED -> {
                    val isBluetoothOn by rememberIsBluetoothOn()
                    Text(
                        text = stringResource(if (isBluetoothOn) R.string.open_case_to_connect else R.string.bluetooth_is_off),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = gap)
                    )
                    if (!isBluetoothOn) TurnBluetoothOnButton(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = space)
                    )
                }

                ConnectionState.CONNECTING, ConnectionState.DISCONNECTING -> {}
            }
        }

        if (connected) {
            QuickActions(
                device = device,
                spec = spec,
                navigateToHeartRateScreen = navigateToHeartRateScreen
            )
        }
    }
}

@Composable
private fun DeviceBattery(device: AppleDevice, spec: AirPodsSpec, modifier: Modifier = Modifier) {
    val battery by device.state.collectMappedAsState { it.battery.withoutTimestamps() }

    if (battery.any { it.level > 0 }) {
        BatteryRings(battery = battery, spec = spec, modifier = modifier)
    }
}

@Composable
private fun QuickActions(
    device: AppleDevice,
    spec: AirPodsSpec,
    navigateToHeartRateScreen: () -> Unit
) {
    val capabilities = spec.baseCapabilities

    if (capabilities.contains(BaseCapability.LISTENING_MODE)) {
        val mode by device.state.collectMappedAsState { it.listeningMode }

        ListeningModeSelector(
            selected = noiseControlModeOf(mode),
            onSelected = {
                commandScope.launch {
                    device.setListeningMode(it.ordinal + 1)
                }
            },
            modes = spec.listeningModes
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
                icon = MaterialIcons.VitalSigns,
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
    // the paired devices can't be known without it
    val isBluetoothOn by rememberIsBluetoothOn()

    // a list, so that it scrolls when a big font doesn't leave enough space
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 32.dp, end = 32.dp, top = topPadding, bottom = bottomPadding + 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item { NoDevicesArtwork(size = if (isCompact()) 168.dp else 280.dp) }
        item {
            Text(
                text = stringResource(if (isBluetoothOn) R.string.no_devices_title else R.string.bluetooth_is_off),
                style = MaterialTheme.typography.displaySmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 24.dp)
            )
        }
        item {
            Text(
                text = stringResource(if (isBluetoothOn) R.string.no_devices_description else R.string.bluetooth_is_off_description),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 12.dp, bottom = 32.dp)
            )
        }
        item {
            if (!isBluetoothOn) TurnBluetoothOnButton()
            else ExpressiveButton(
                text = stringResource(R.string.open_bluetooth_settings),
                icon = MaterialIcons.Bluetooth,
                onClick = {
                    context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            )
        }
    }
}

/** The system asks for a confirmation. */
@Composable
private fun TurnBluetoothOnButton(modifier: Modifier = Modifier) {
    val request = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}

    ExpressiveButton(
        text = stringResource(R.string.turn_bluetooth_on),
        icon = MaterialIcons.Bluetooth,
        onClick = { request.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) },
        modifier = modifier
    )
}

@Composable
private fun rememberIsBluetoothOn(): State<Boolean> {
    val context = LocalContext.current

    return produceState(initialValue = context.isBluetoothOn(), context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context, intent: Intent) {
                value = context.isBluetoothOn()
            }
        }
        context.registerReceiver(receiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
        value = context.isBluetoothOn()
        awaitDispose { context.unregisterReceiver(receiver) }
    }
}

private fun Context.isBluetoothOn() = getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true

@Composable
private fun NoDevicesArtwork(size: Dp) {
    val accentOffset = size * 0.33f

    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        MorphingBlob(
            shapes = BlobShapes.Connected,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(size * 0.86f)
        )
        MorphingBlob(
            shapes = BlobShapes.Accent,
            color = MaterialTheme.colorScheme.tertiaryContainer,
            rotationStep = -45f,
            modifier = Modifier
                .offset(x = accentOffset, y = -accentOffset * 0.91f)
                .size(size * 0.3f)
        )
        Icon(
            imageVector = MaterialIcons.AirPodsPro3,
            contentDescription = null,
            modifier = Modifier.size(size * 0.4f),
            tint = MaterialTheme.colorScheme.onPrimaryContainer
        )
        Icon(
            imageVector = MaterialIcons.Bluetooth,
            contentDescription = null,
            modifier = Modifier
                .offset(x = accentOffset, y = -accentOffset * 0.91f)
                .size(size * 0.115f),
            tint = MaterialTheme.colorScheme.onTertiaryContainer
        )
    }
}
