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

package me.kavishdevar.librepods.presentation.viewmodel

import android.bluetooth.BluetoothDevice
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.core.data.SceneKind
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.bluetooth.att.ATTHandle
import me.kavishdevar.librepods.core.data.StemAction
import me.kavishdevar.librepods.core.data.recording.Recording
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.AppleMetadata
import me.kavishdevar.librepods.core.devices.AppleSettings
import me.kavishdevar.librepods.core.devices.AppleState
import me.kavishdevar.librepods.data.xposed.XposedRemotePrefProvider
import me.kavishdevar.librepods.database.app.AppSettingsEntity
import me.kavishdevar.librepods.database.app.AppStateEntity
import me.kavishdevar.librepods.database.heartrate.HeartRateBucket
import me.kavishdevar.librepods.findmy.LastPlaces
import me.kavishdevar.librepods.repository.AppDataRepository
import me.kavishdevar.librepods.presentation.screens.commandScope
import me.kavishdevar.librepods.repository.HeartRateRepository
import me.kavishdevar.librepods.repository.RecordingRepository
import me.kavishdevar.librepods.tools.HeadMouse
import me.kavishdevar.librepods.tools.Intercom
import me.kavishdevar.librepods.tools.ToolService
import me.kavishdevar.librepods.utils.FindSoundPlayer
import me.kavishdevar.librepods.tools.keepReportingHead
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

data class AppleUiState(
    val state: AppleState = AppleState(),
    val settings: AppleSettings = AppleSettings(),
    val metadata: AppleMetadata = AppleMetadata(),

    val appState: AppStateEntity = AppStateEntity(),
    val appSettings: AppSettingsEntity = AppSettingsEntity(),

    val vendorIdHook: Boolean = false,
    val recordings: List<Recording> = emptyList(),
)

enum class HeartRateRange(
    val duration: Duration,
    val bucket: Duration,
    val refreshInterval: Duration
) {
    HOUR(1.hours, 1.minutes, 5.seconds),
    DAY(1.days, 30.minutes, 1.minutes),
    WEEK(7.days, 3.hours, 5.minutes)
}

data class HeartRateHistory(
    val range: HeartRateRange,
    val start: Instant,
    val end: Instant,
    val buckets: List<HeartRateBucket>
)

class AppleViewModel(
    private val device: AppleDevice,
    private val appDataRepository: AppDataRepository,
    private val recordingRepository: RecordingRepository,
    private val heartRateRepository: HeartRateRepository
) : ViewModel(), DeviceViewModel {
    val events = device.events

    private var attObserveJob: Job? = null

    private val _heartRateRange = MutableStateFlow(HeartRateRange.HOUR)
    val heartRateRange = _heartRateRange.asStateFlow()

    private val heartRateErasures = MutableStateFlow(0)

    val heartRateHistory: StateFlow<HeartRateHistory?> = combine(_heartRateRange, heartRateErasures) { range, _ -> range }
        .transformLatest { range ->
            while (true) {
                emit(loadHeartRateHistory(range))
                delay(range.refreshInterval)
            }
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            null
        )

    private val deviceDetails = combine(
        device.state,
        device.settings,
        device.metadata
    ) { state, settings, metadata ->
        Triple(state, settings, metadata)
    }

    private val appData = combine(
        appDataRepository.state,
        appDataRepository.settings
    ) { appState, appSettings ->
        Pair(appState, appSettings)
    }

    val uiState = combine(
        deviceDetails,
        appData
    ) { (state, settings, metadata), (appState, appSettings) ->
        AppleUiState(
            state = state,
            settings = settings,
            metadata = metadata,
            vendorIdHook = XposedRemotePrefProvider.create().getBoolean(
                "vendor_id_hook",
                false
            ), // TODO: make this a Flow (even if it means polling every few seconds?)
            appState = appState,
            appSettings = appSettings
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        AppleUiState(
            state = device.state.value,
            settings = device.settings.value,
            metadata = device.metadata.value,
            vendorIdHook = XposedRemotePrefProvider.create()
                .getBoolean("vendor_id_hook", false)
        )
    )

    /** Goes on when the page is closed. */
    fun connect() {
        commandScope.launch { device.connect() }
    }

    fun disconnect() = device.disconnect()

    val isPlayingFindSound = FindSoundPlayer.playing
        .map { it == device.macAddress }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val connectionState = device.connectionState
    val signal = device.signal
    val macAddress = device.macAddress

    fun forgetPlace(lastPlaces: LastPlaces) {
        viewModelScope.launch { lastPlaces.forget(device.macAddress) }
    }

    fun startIntercom(context: Context, direction: Intercom.Direction) = ToolService.start(context, Intercom(device, direction))

    fun startHeadMouse(context: Context, host: BluetoothDevice) = ToolService.start(context, HeadMouse(device, host))

    fun toggleFindSound(context: Context) {
        if (isPlayingFindSound.value) FindSoundPlayer.stop() else FindSoundPlayer.play(context, device)
    }

    fun recordings(): List<Recording> = recordingRepository.recordings()

    fun deleteRecording(recording: Recording): Boolean = recordingRepository.delete(recording)

    fun setControlCommand(identifier: ControlCommandIdentifier, value: ByteArray): Boolean =
        device.setControlCommand(identifier, value)

    fun setControlCommand(identifier: ControlCommandIdentifier, value: Byte): Boolean =
        device.setControlCommand(identifier, value)

    fun setControlCommand(identifier: ControlCommandIdentifier, value: Int): Boolean =
        device.setControlCommand(identifier, value)

    fun setControlCommand(identifier: ControlCommandIdentifier, value: Boolean): Boolean =
        device.setControlCommand(identifier, value)

    fun startScene(kind: SceneKind, app: String? = null) = device.startScene(kind, app)
    fun stopScene() = device.stopScene()

    fun setListeningMode(mode: Int): Boolean = device.setListeningMode(mode)

    fun writeATTCharacteristic(handle: ATTHandle, value: ByteArray) {
        viewModelScope.launch {
            device.writeATTCharacteristic(handle, value)
        }
    }

    fun observeATTCharacteristic(handle: ATTHandle) {
            attObserveJob = device.observeATTCharacteristic(handle)
    }
    fun stopObservingATTCharacteristic() {
        attObserveJob?.cancel()
        attObserveJob = null
    }

    fun startRecording() = device.startRecording(recordingRepository.createRecording())
    fun stopRecording() = device.stopRecording()

    fun toggleListeningMode(modeBit: Int) = device.toggleListeningMode(modeBit)

    fun setLongPressAction(side: String, action: StemAction) = device.setLongPressAction(side, action)

    fun renameDevice(newName: String) = device.renameDevice(newName)


    fun startHeadTracking() = device.startHeadTracking(user = this)
    suspend fun keepReportingHead() = device.keepReportingHead()
    fun stopHeadTracking() {
        device.stopDetectingHeadGestures(user = this)
        device.stopHeadTracking(user = this)
    }

    fun setHeadGesturesEnabled(enabled: Boolean) = device.setHeadGesturesEnabled(enabled)

    fun setCustomEqEnabled(enabled: Boolean) = device.setCustomEqEnabled(enabled)
    fun setCustomEq(low: Int, mid: Int, high: Int) = device.setCustomEq(low, mid, high)

    fun detectHeadGestures(callback: (Boolean) -> Unit) {
        startHeadTracking()
        device.detectHeadGestures(user = this, callback)
    }
    fun setHeadTrackingInterval(interval: Duration) = device.setHeadTrackingInterval(interval)

    fun setPostureAlertEnabled(enabled: Boolean) = device.setPostureAlertEnabled(enabled)
    fun setPostureAlertThreshold(threshold: Int) = device.setPostureAlertThreshold(threshold)

    fun startHr() = device.startHr()
    fun stopHr() = device.stopHr()
    fun setHeartRateRange(range: HeartRateRange) {
        _heartRateRange.value = range
    }

    fun clearHeartRateHistory() {
        viewModelScope.launch {
            heartRateRepository.deleteAll()
            heartRateErasures.update { it + 1 }
        }
    }

    private suspend fun loadHeartRateHistory(range: HeartRateRange): HeartRateHistory {
        val bucketMillis = range.bucket.inWholeMilliseconds
        val currentBucket = Clock.System.now().toEpochMilliseconds() / bucketMillis
        val end = Instant.fromEpochMilliseconds((currentBucket + 1) * bucketMillis)
        val start = end - range.duration

        return HeartRateHistory(
            range = range,
            start = start,
            end = end,
            buckets = heartRateRepository.getBuckets(start, end, range.bucket)
        )
    }

    fun updateSettings( transform : (AppleSettings) -> AppleSettings) {
        device.updateSettings(transform)
    }

    fun sendRawPacket(data: ByteArray): Boolean = device.sendRawPacket(data)
}
