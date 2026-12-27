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

package me.kavishdevar.librepods.services

import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.drawable.Icon
import android.os.IBinder
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.devices.AirPodsSpecs
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.AppleMetadata
import me.kavishdevar.librepods.core.devices.AppleState
import me.kavishdevar.librepods.core.devices.BaseCapability
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.core.devices.NoiseControlMode
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val TAG = "AirPodsQSService"

private val CLICK_TIMEOUT = 3.seconds

class AirPodsQSService : TileService() {

    private data class TileState(
        val device: AppleDevice,
        val name: String,
        val mode: Int?,
        val availableModes: List<Int>
    )

    private val scope = MainScope()
    private var listenJob: Job? = null

    private val librePodsService = MutableStateFlow<LibrePodsService?>(null)

    // null when no device is connected
    private val tileState = MutableStateFlow<TileState?>(null)

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            librePodsService.value = (binder as? LibrePodsService.LocalBinder)?.getService()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            librePodsService.value = null
        }
    }

    override fun onStartListening() {
        super.onStartListening()

        // no BIND_AUTO_CREATE: opening the quick settings panel shouldn't start the service
        bindService(Intent(this, LibrePodsService::class.java), serviceConnection, 0)

        listenJob?.cancel()
        listenJob = scope.launch {
            librePodsService
                .flatMapLatest { service ->
                    if (service != null) {
                        observeTileState(service)
                    } else {
                        // binding takes a moment, don't flash "Not connected" every time the panel is opened
                        flow<TileState?> {
                            delay(500.milliseconds)
                            emit(null)
                        }
                    }
                }
                .distinctUntilChanged()
                .collect { state ->
                    tileState.value = state
                    updateTile(state)
                }
        }
    }

    override fun onStopListening() {
        listenJob?.cancel()
        listenJob = null

        try {
            unbindService(serviceConnection)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "service was not bound", e)
        }
        librePodsService.value = null

        super.onStopListening()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()

        // the click can come right after the tile starts listening, when the state isn't there yet
        scope.launch {
            val state = withTimeoutOrNull(CLICK_TIMEOUT) { tileState.filterNotNull().first() }
            if (state != null) cycleMode(state)
        }
    }

    private fun cycleMode(state: TileState) {
        if (state.availableModes.isEmpty()) return

        // indexOf is -1 when the current mode is unknown, so this starts from the first one
        val nextIndex = (state.availableModes.indexOf(state.mode) + 1) % state.availableModes.size
        val nextMode = state.availableModes[nextIndex]

        Log.d(TAG, "cycling listening mode from ${state.mode} to $nextMode")
        state.device.setControlCommand(ControlCommandIdentifier.LISTENING_MODE, nextMode)
    }

    private fun observeTileState(service: LibrePodsService): Flow<TileState?> =
        observeConnectedDevice(service).flatMapLatest { device ->
            if (device == null) {
                flowOf(null)
            } else {
                combine(device.state, device.metadata) { state, metadata ->
                    TileState(
                        device = device,
                        name = metadata.name,
                        mode = state.controlStates[ControlCommandIdentifier.LISTENING_MODE]?.getOrNull(0)?.toInt(),
                        availableModes = getAvailableModes(state, metadata)
                    )
                }
            }
        }

    private fun observeConnectedDevice(service: LibrePodsService): Flow<AppleDevice?> =
        service.devices
            .map { devices -> devices.values.filterIsInstance<AppleDevice>() }
            .flatMapLatest { devices ->
                if (devices.isEmpty()) {
                    flowOf(null)
                } else {
                    combine(devices.map { it.connectionState }) { connectionStates ->
                        devices.getOrNull(connectionStates.indexOf(ConnectionState.CONNECTED))
                    }
                }
            }
            .distinctUntilChanged()

    private fun getAvailableModes(state: AppleState, metadata: AppleMetadata): List<Int> {
        val capabilities = AirPodsSpecs.getSpec(metadata.model).baseCapabilities
        if (BaseCapability.LISTENING_MODE !in capabilities) return emptyList()

        return buildList {
            if (state.controlStates[ControlCommandIdentifier.ALLOW_OFF_OPTION]?.getOrNull(0) == 0x01.toByte()) {
                add(NoiseControlMode.OFF.ordinal + 1)
            }
            add(NoiseControlMode.TRANSPARENCY.ordinal + 1)
            if (BaseCapability.ADAPTIVE_AUDIO in capabilities) {
                add(NoiseControlMode.ADAPTIVE.ordinal + 1)
            }
            add(NoiseControlMode.NOISE_CANCELLATION.ordinal + 1)
        }
    }

    private fun updateTile(state: TileState?) {
        val tile = qsTile ?: return

        if (state == null) {
            tile.state = Tile.STATE_UNAVAILABLE
            tile.label = getString(R.string.listening_mode)
            tile.subtitle = getString(R.string.not_connected)
            tile.icon = Icon.createWithResource(this, R.drawable.ic_airpods)
        } else {
            tile.state = if (state.availableModes.isEmpty()) Tile.STATE_UNAVAILABLE else Tile.STATE_ACTIVE
            tile.label = getModeLabel(state.mode)
            tile.subtitle = state.name
            tile.icon = Icon.createWithResource(this, getModeIcon(state.mode))
        }

        tile.updateTile()
    }

    private fun getModeLabel(mode: Int?): String = getString(
        when (mode) {
            NoiseControlMode.OFF.ordinal + 1 -> R.string.off
            NoiseControlMode.TRANSPARENCY.ordinal + 1 -> R.string.transparency
            NoiseControlMode.ADAPTIVE.ordinal + 1 -> R.string.adaptive
            NoiseControlMode.NOISE_CANCELLATION.ordinal + 1 -> R.string.noise_cancellation
            else -> R.string.listening_mode
        }
    )

    private fun getModeIcon(mode: Int?): Int = when (mode) {
        NoiseControlMode.OFF.ordinal + 1 -> R.drawable.ic_noise_cancellation
        NoiseControlMode.TRANSPARENCY.ordinal + 1 -> R.drawable.ic_transparency
        NoiseControlMode.ADAPTIVE.ordinal + 1 -> R.drawable.ic_adaptive
        NoiseControlMode.NOISE_CANCELLATION.ordinal + 1 -> R.drawable.ic_noise_cancellation
        else -> R.drawable.ic_airpods
    }
}
