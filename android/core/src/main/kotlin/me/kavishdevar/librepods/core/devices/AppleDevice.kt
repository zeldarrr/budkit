package me.kavishdevar.librepods.core.devices

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import me.kavishdevar.librepods.core.data.SceneKind
import me.kavishdevar.librepods.core.bluetooth.MacAddress
import me.kavishdevar.librepods.core.bluetooth.aacp.AACPManager
import me.kavishdevar.librepods.core.bluetooth.aacp.rtbuddy.proto.SensorServiceType
import me.kavishdevar.librepods.core.bluetooth.aacp.types.AppleEvent
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.bluetooth.att.ATTHandle
import me.kavishdevar.librepods.core.bluetooth.att.ATTManager
import me.kavishdevar.librepods.core.data.StemAction
import me.kavishdevar.librepods.core.data.apple.BuddyState
import me.kavishdevar.librepods.core.data.audio.MicrophoneFrame
import me.kavishdevar.librepods.core.data.audio.MicrophoneState
import me.kavishdevar.librepods.core.data.recording.Recording
import me.kavishdevar.librepods.core.data.recording.RecordingState
import me.kavishdevar.librepods.core.utils.GestureDetector
import me.kavishdevar.librepods.core.utils.HeadTracking
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val TAG = "AppleDevice"

@SuppressLint("MissingPermission")
class AppleDevice(
    override val context: Context,
    override val bluetoothAdapter: BluetoothAdapter,
    override val bluetoothDevice: BluetoothDevice,
    currentState: ConnectionState
) : Device<AppleState, AppleSettings, AppleMetadata> {
    override val macAddress = MacAddress(bluetoothDevice.address)
    private val _state = MutableStateFlow(AppleState())
    override val state = _state.asStateFlow()

    private val _settings = MutableStateFlow(AppleSettings())
    override val settings = _settings.asStateFlow()

    private val _metadata = MutableStateFlow(AppleMetadata())
    override val metadata = _metadata.asStateFlow()

    private val _connectionState = MutableStateFlow(currentState)
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _events = MutableSharedFlow<AppleEvent>()
    val events = _events.asSharedFlow()

    private val _microphoneFrames = MutableSharedFlow<MicrophoneFrame>(
        extraBufferCapacity = 64
    )
    val microphoneFrames = _microphoneFrames.asSharedFlow()

    private val _signal = MutableStateFlow<Signal?>(null)
    /** How strong the last advertisement was. They're sent whether the buds are connected or not. */
    val signal = _signal.asStateFlow()

    internal fun updateSignal(rssi: Int) {
        _signal.value = Signal(rssi, SystemClock.elapsedRealtime())
    }

    /** @param receivedAt from [SystemClock.elapsedRealtime] */
    data class Signal(val rssi: Int, val receivedAt: Long)

    private val _connectionNumber = MutableStateFlow(0)
    override val connectionNumber = _connectionNumber.asStateFlow()

    // true once the init sequence is done; AirPods ignore anything sent before that
    private val _aacpReady = MutableStateFlow(false)
    val aacpReady = _aacpReady.asStateFlow()

    internal fun updateAacpReady(ready: Boolean) {
        // AirPods stop the stream when disconnecting
        if (!ready) synchronized(microphoneUsers) { microphoneUsers.clear() }
        _aacpReady.value = ready
    }

    private val microphoneUsers = mutableSetOf<MicrophoneUser>()

    fun loadInitialState(state: AppleState, settings: AppleSettings, metadata: AppleMetadata) {
        _state.value = state
        _settings.value = settings
        _metadata.value = metadata
    }

    // exists because audio processing is done by Service and other parts use Device as source of truth for microphone state and I didn't want to make whole updateState public
    fun updateMicrophoneState(
        transform: (MicrophoneState) -> MicrophoneState
    ) {
        _state.update {
            it.copy(
                microphoneState = transform(it.microphoneState)
            )
        }
    }

    // should use applestate.state which gives the actual state from proximity instead of creating our own ConnectionSTate.AVAILABLE... well
    internal fun updateConnectionState(
        connectionState: ConnectionState
    ) = _connectionState.update { connectionState }

    internal inline fun updateState(
        transform: (AppleState) -> AppleState
    ) {
        _state.update(transform)
    }

    internal inline fun updateMetadata(
        transform: (AppleMetadata) -> AppleMetadata
    ) {
        _metadata.update(transform)
    }

    fun updateSettings(
        transform: (AppleSettings) -> AppleSettings
    ) {
        _settings.update(transform)
    }

    internal suspend fun emitEvent(event: AppleEvent) {
        _events.emit(event)
    }

    internal fun emitMicrophoneFrame(frame: MicrophoneFrame) {
        if (!_microphoneFrames.tryEmit(frame)) Log.w("AppleDevice", "mic frame buffer full, dropped ts=${frame.timestamp}")
    }

    val aacp = AACPManager(this)
    val att = ATTManager(this)


    // ik, probably wrong place. TODO
    private val gestureDetector by lazy {
        GestureDetector()
    }

    init {
        updateMetadata {
            it.copy(
                name = bluetoothDevice.alias ?: bluetoothDevice.name ?: "Unknown"
            )
        }
    }

    /** Until they connect again, whether that's asked for or because they were put in the ears. */
    @Volatile
    var isDisconnectedOnPurpose = false
        private set

    override fun connect(): Boolean {
        isDisconnectedOnPurpose = false
        if (!aacp.isConnected) _connectionState.value = ConnectionState.CONNECTING

        aacp.connect() // && att.connect()

        // it may already be over
        _connectionState.value = if (aacp.isConnected) ConnectionState.CONNECTED else ConnectionState.DISCONNECTED
        _connectionNumber.update {
            it + 1
        }

        return aacp.isConnected
    }

    /** Disconnects from the phone, and stays disconnected. */
    override fun disconnect() {
        isDisconnectedOnPurpose = true
        _connectionState.value = ConnectionState.DISCONNECTING
        close()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) {
            try {
                bluetoothDevice.disconnect()
            } catch (e: Exception) {
                Log.e(TAG, "couldn't disconnect bluetooth device", e)
            }
        }

        _connectionState.value = ConnectionState.DISCONNECTED
    }

    /** For when it already happened. Unlike [disconnect], this leaves alone what may be connected again by now. */
    override fun onConnectionLost() {
        close()
        _connectionState.value = ConnectionState.DISCONNECTED
    }

    private fun close() {
        _state.update {
            it.copy(
                lastDisconnected = System.currentTimeMillis()
            )
        }
        aacp.disconnect()
//        att.disconnect()
        gestureDetector.stopDetection()
    }

    val allowsOffListeningMode: Boolean
        get() = state.value.controlStates[ControlCommandIdentifier.ALLOW_OFF_OPTION]?.getOrNull(0) == 0x01.toByte()

    /** @param mode the value of [ControlCommandIdentifier.LISTENING_MODE], see [NoiseControlMode] */
    fun setListeningMode(mode: Int): Boolean {
        // recent AirPods ignore it otherwise
        if (mode == NoiseControlMode.OFF.ordinal + 1) allowOffListeningMode()
        return setControlCommand(ControlCommandIdentifier.LISTENING_MODE, mode)
    }

    val listeningMode: NoiseControlMode?
        get() = if (connectionState.value != ConnectionState.CONNECTED) null
        else state.value.controlStates[ControlCommandIdentifier.LISTENING_MODE]?.getOrNull(0)?.let { NoiseControlMode.entries.getOrNull(it - 1) }

    /** @param app the one that starts it, null for the user */
    fun startScene(kind: SceneKind, app: String? = null) {
        val mode = listeningMode
        val modes = AirPodsSpecs.getSpec(metadata.value.model).listeningModes
        updateSettings { it.startingScene(kind, app, mode, modes) }
        settings.value.activeScene?.set?.listeningMode?.let { if (mode != null && it != mode) setListeningMode(it.ordinal + 1) }
    }

    fun stopScene() {
        val mode = listeningMode
        val previous = settings.value.stoppingScene(mode).second
        updateSettings { it.stoppingScene(mode).first }
        if (mode != null && previous != null && previous != mode) setListeningMode(previous.ordinal + 1)
    }

    // always, what is known about it may come from a previous connection
    private fun allowOffListeningMode() {
        setControlCommand(ControlCommandIdentifier.ALLOW_OFF_OPTION, true)
    }

    fun setControlCommand(identifier: ControlCommandIdentifier, value: ByteArray): Boolean = aacp.sendControlCommand(identifier.value, value)
    fun setControlCommand(identifier: ControlCommandIdentifier, value: Byte): Boolean = aacp.sendControlCommand(identifier.value, value)
    fun setControlCommand(identifier: ControlCommandIdentifier, value: Int): Boolean = aacp.sendControlCommand(identifier.value, value)
    fun setControlCommand(identifier: ControlCommandIdentifier, value: Boolean): Boolean = aacp.sendControlCommand(identifier.value, value)

    // AirPods only answer these to hosts that identify as Apple devices
    suspend fun loadATTCharacteristics() = att.readCharacteristics(*ATTHandle.entries.toTypedArray())
        .forEach { (handle, value) -> updateATTState(handle, value) }

    suspend fun writeATTCharacteristic(handle: ATTHandle, value: ByteArray): Boolean {
        if (!att.writeCharacteristic(handle, value)) return false

        // AirPods also acknowledge writes from hosts that don't identify as Apple devices, but ignore them. And the old
        // value can still be there for a moment after a write that worked
        var actual = readATTCharacteristic(handle) ?: value
        var attempts = 1
        while (!actual.contentEquals(value) && attempts++ < 4) {
            delay(150.milliseconds)
            actual = readATTCharacteristic(handle) ?: value
        }
        updateATTState(handle, actual)
        return actual.contentEquals(value)
    }

    private fun updateATTState(handle: ATTHandle, value: ByteArray) = _state.update {
        when (handle) {
            ATTHandle.LOUD_SOUND_REDUCTION -> it.copy(loudSoundReductionEnabled = value.getOrNull(0)?.toInt() == 1)
            ATTHandle.TRANSPARENCY -> it.copy(transparencyData = value)
            ATTHandle.HEARING_AID -> it.copy(hearingAidData = value)
        }
    }

    // can't use att notifications; keeping ATT connected causes airpods to disconnect every few seconds for some reason
    // we will poll the characteristic every 1 seconds instead.
    fun observeATTCharacteristic(handle: ATTHandle): Job = CoroutineScope(Dispatchers.IO).launch {
        while (true) {
            readATTCharacteristic(handle)?.let { updateATTState(handle, it) }
            delay(1000.milliseconds)
        }
    }

    suspend fun readATTCharacteristic(handle: ATTHandle): ByteArray? = att.readCharacteristic(handle)

    fun requestMicrophoneStream(user: MicrophoneUser) = synchronized(microphoneUsers) {
        microphoneUsers += user
        aacp.requestMicrophoneStream()
    }

    fun endMicrophoneStream(user: MicrophoneUser) {
        synchronized(microphoneUsers) {
            if (!microphoneUsers.remove(user) || microphoneUsers.isNotEmpty()) return
            aacp.endMicrophoneStream()
        }
        // interrupts what is playing, so not every time another app stops recording
        if (user == MicrophoneUser.RECORDING) reconnectA2dp()
    }

    fun startRecording(recording: Recording) {
        requestMicrophoneStream(MicrophoneUser.RECORDING)
        updateState {
            it.copy(
                recordingState = RecordingState(
                    isRecording = true,
                    recording = recording
                )
            )
        }
    }
    fun stopRecording() {
        endMicrophoneStream(MicrophoneUser.RECORDING)
        updateState {
            it.copy(
                recordingState = RecordingState(
                    isRecording = false,
                    recording = null
                ),
                microphoneState = MicrophoneState(),
            )
        }
    }

    fun toggleListeningMode(modeBit: Int) {
        val currentByte = state.value.controlStates[ControlCommandIdentifier.LISTENING_MODE_CONFIGS]?.get(0)?.toInt() ?: 0
        val newValue = if ((currentByte and modeBit) != 0) {
            val temp = currentByte and modeBit.inv()
            if (countEnabledModes(temp) >= 2) temp else currentByte
        } else {
            if (modeBit == 0x01) allowOffListeningMode()
            currentByte or modeBit
        }
        setControlCommand(ControlCommandIdentifier.LISTENING_MODE_CONFIGS, newValue)
    }

    fun cycleListeningMode() {
        val controlStates = state.value.controlStates
        val configs = controlStates[ControlCommandIdentifier.LISTENING_MODE_CONFIGS]?.getOrNull(0)?.toInt() ?: return
        val currentMode = controlStates[ControlCommandIdentifier.LISTENING_MODE]?.getOrNull(0)?.toInt()

        val enabledModes = buildList {
            if ((configs and 0x01) != 0 && allowsOffListeningMode) add(1)
            if ((configs and 0x04) != 0) add(3)
            if ((configs and 0x08) != 0) add(4)
            if ((configs and 0x02) != 0) add(2)
        }
        if (enabledModes.isEmpty()) return

        // indexOf is -1 when the current mode isn't part of the cycle, which correctly starts at the first one
        val nextMode = enabledModes[(enabledModes.indexOf(currentMode) + 1) % enabledModes.size]
        setListeningMode(nextMode)
    }

    fun setLongPressAction(side: String, action: StemAction) {
        _settings.update {
            if (side.lowercase() == "left") it.copy(leftLongPressAction = action) else it.copy(rightLongPressAction = action)
        }
    }

    fun renameDevice(newName: String) {
        aacp.sendRename(newName)
        _metadata.update {
            it.copy(name = newName)
        }
    }

    /** What needs the movements of the head now, with the longest interval between two reports that it accepts. */
    private val headTrackingUsers = ConcurrentHashMap<Any, Duration>()

    private val firmware: Int
        get() = metadata.value.version3.firstOrNull()?.digitToIntOrNull() ?: 8

    private val headTrackingService: SensorServiceType
        get() = when (metadata.value.model) {
            AirPodsModel.AIRPODS_5,
            AirPodsModel.AIRPODS_5_WCC -> SensorServiceType.CMA_COMMAND
            else -> if (firmware >= 8) SensorServiceType.DEVMOTION6 else SensorServiceType.ACTIVITY
        }

    /**
     * @param user the reports go on until each one stopped them
     * @param maxInterval when [AppleSettings.headTrackingInterval] could be too long
     */
    fun startHeadTracking(user: Any, maxInterval: Duration = Duration.INFINITE) {
        headTrackingUsers[user] = maxInterval
        requestHeadReports()
    }

    private fun requestHeadReports() {
        val maxInterval = headTrackingUsers.values.minOrNull() ?: return
        val success = aacp.setSensorServiceReportInterval(
            sensorServiceType = headTrackingService,
            interval = settings.value.headTrackingInterval.coerceAtMost(maxInterval)
        )
        if (success) _state.update {
            it.copy(
                headTrackingState = BuddyState.WAITING
            )
        }
    }

    fun stopHeadTracking(user: Any) {
        if (headTrackingUsers.remove(user) == null || headTrackingUsers.isNotEmpty()) return
        // they stop by themselves when they disconnect
        if (aacpReady.value) aacp.setSensorServiceReportInterval(
            sensorServiceType = headTrackingService,
            interval = Duration.ZERO
        )
        _state.update {
            it.copy(
                headTrackingState = BuddyState.INACTIVE,
            )
        }
    }

    /** Waits for the user to nod or to shake their head, for as long as it isn't cancelled. */
    suspend fun awaitHeadGesture(): Boolean {
        val user = Any()
        startHeadTracking(user)
        return try {
            suspendCancellableCoroutine { continuation ->
                gestureDetector.stopDetection()
                detectHeadGestures { if (continuation.isActive) continuation.resume(it) }
            }
        } finally {
            gestureDetector.stopDetection()
            stopHeadTracking(user)
        }
    }

    fun stopDetectingHeadGestures() = gestureDetector.stopDetection()

    /** Only the last one that asks gets them. The reports have to be on. */
    fun detectHeadGestures(callback: (Boolean) -> Unit) {
        val started = gestureDetector.startDetection(HeadTracking.motionReport, callback)
        if (!started) {
            Log.w(TAG, "Failed to start gesture detection, probably because already running.")
        }
    }

    fun setHeadGesturesEnabled(enabled: Boolean) {
        _settings.update {
            it.copy(headGesturesEnabled = enabled)
        }
    }

    fun setHeadTrackingInterval(interval: Duration) {
        _settings.update {
            it.copy(headTrackingInterval = interval)
        }
        requestHeadReports()
    }

    fun setPostureAlertEnabled(enabled: Boolean) {
        _settings.update {
            it.copy(postureAlertEnabled = enabled)
        }
    }

    fun setPostureAlertThreshold(threshold: Int) {
        _settings.update {
            it.copy(postureAlertThreshold = threshold)
        }
    }

    fun setCustomEqEnabled(enabled: Boolean) {
        aacp.setCustomEq(_state.value.customEq.copy(state = if(enabled) 2 else 1))
    }

    fun setCustomEq(low: Int, mid: Int, high: Int) {
        require(low in 0..100)
        require(mid in 0..100)
        require(high in 0..100)
        aacp.setCustomEq(_state.value.customEq.copy(low = low, mid = mid, high = high))
    }

    // AACPManager sets hrmActive true when a valid reading is received
    fun startHr(): Boolean {
        val success = aacp.setSensorServiceReportInterval(
            sensorServiceType = if (firmware >= 9) SensorServiceType.HEARTRATE_COMMAND else SensorServiceType.HEARTRATE,
            interval = 1.seconds
        )
        if (success) {
            _state.update {
                it.copy(
                    hrmState = BuddyState.WAITING
                )
            }
        }
        return success
    }
    fun stopHr(): Boolean {
        val success = aacp.setSensorServiceReportInterval(
            sensorServiceType = if (firmware >= 9) SensorServiceType.HEARTRATE_COMMAND else SensorServiceType.HEARTRATE,
            interval = Duration.ZERO
        )
        if (state.value.hrmState != BuddyState.INACTIVE && success) _state.update {
            it.copy(
                hrmState = BuddyState.INACTIVE,
                currentHeartRate = null
            )
        }
        return success
    }

    fun sendRawPacket(data: ByteArray): Boolean = aacp.sendRawPacket(data)
}

enum class MicrophoneUser {
    RECORDING,
    OTHER_APPS,
    INTERCOM
}

private fun countEnabledModes(byteValue: Int): Int {
    var count = 0
    if ((byteValue and 0x01) != 0) count++
    if ((byteValue and 0x02) != 0) count++
    if ((byteValue and 0x04) != 0) count++
    if ((byteValue and 0x08) != 0) count++
    return count
}
