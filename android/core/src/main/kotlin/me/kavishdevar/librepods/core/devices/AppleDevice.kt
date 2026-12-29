package me.kavishdevar.librepods.core.devices

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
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
    currentState: ConnectionState,
    /** For what waits for AirPods. Tests have their own, with a clock that they move forward. */
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val gestureDetector: GestureDetector = GestureDetector()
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
        if (!ready) _isMicrophoneInUse.value = false
    }

    private val microphoneUsers = mutableSetOf<MicrophoneUser>()
    private val _isMicrophoneInUse = MutableStateFlow(false)

    /** Once it isn't anymore, one of the buds can stay silent: the app has to repair that. */
    val isMicrophoneInUse = _isMicrophoneInUse.asStateFlow()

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

    val aacp = AACPManager(this, dispatcher)
    val att = ATTManager(this, dispatcher)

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

        // disconnect() was called before there was something to close
        if (isDisconnectedOnPurpose) aacp.disconnect()

        // it may already be over
        _connectionState.value = if (aacp.isConnected) ConnectionState.CONNECTED else ConnectionState.DISCONNECTED
        // or just when this was written
        if (!aacp.isConnected) _connectionState.value = ConnectionState.DISCONNECTED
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

    fun setControlCommand(identifier: ControlCommandIdentifier, value: ByteArray): Boolean {
        if (!aacp.sendControlCommand(identifier.value, value)) return false
        if (identifier in NEVER_ANNOUNCED) updateSettings { it.copy(chosenControls = it.chosenControls + (identifier to value[0].toInt())) }
        return true
    }

    fun setControlCommand(identifier: ControlCommandIdentifier, value: Byte): Boolean = setControlCommand(identifier, byteArrayOf(value))
    fun setControlCommand(identifier: ControlCommandIdentifier, value: Int): Boolean = setControlCommand(identifier, value.toByte())
    fun setControlCommand(identifier: ControlCommandIdentifier, value: Boolean): Boolean = setControlCommand(identifier, if (value) 0x01 else 0x02)

    /**
     * To be called once they're connected and said what they had to. What another device changed in the meantime comes back to
     * what was chosen here.
     */
    fun restoreChosenControls() {
        val announced = aacp.announcedControls
        val chosen = settings.value.chosenControls.toMutableMap()
        if (BaseCapability.LISTENING_MODE in AirPodsSpecs.getSpec(metadata.value.model).baseCapabilities) {
            chosen[ControlCommandIdentifier.LISTENING_MODE_CONFIGS] = listeningModeCycle
        }
        // off has to be allowed before it's one of the modes
        chosen.filterKeys { it !in announced }.toList().sortedByDescending { it.first == ControlCommandIdentifier.ALLOW_OFF_OPTION }
            .forEach { (identifier, value) -> aacp.sendControlCommand(identifier.value, value) }
    }

    /** What pressing and holding goes through, see [ListeningModeCycle]. */
    val listeningModeCycle: Int
        get() = listeningModeCycleOf(state.value, settings.value)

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
    fun observeATTCharacteristic(handle: ATTHandle): Job = CoroutineScope(dispatcher).launch {
        while (true) {
            readATTCharacteristic(handle)?.let { updateATTState(handle, it) }
            delay(1000.milliseconds)
        }
    }

    suspend fun readATTCharacteristic(handle: ATTHandle): ByteArray? = att.readCharacteristic(handle)

    fun requestMicrophoneStream(user: MicrophoneUser) = synchronized(microphoneUsers) {
        microphoneUsers += user
        _isMicrophoneInUse.value = true
        aacp.requestMicrophoneStream()
    }

    fun endMicrophoneStream(user: MicrophoneUser) = synchronized(microphoneUsers) {
        if (!microphoneUsers.remove(user) || microphoneUsers.isNotEmpty()) return@synchronized
        aacp.endMicrophoneStream()
        _isMicrophoneInUse.value = false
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

    /** @param mode one of [ListeningModeCycle]. @return false when there wouldn't be enough modes left */
    fun toggleListeningMode(mode: Int): Boolean {
        val modes = ListeningModeCycle.toggled(listeningModeCycle, mode) ?: return false
        if (mode == ListeningModeCycle.OFF && modes and mode != 0) allowOffListeningMode()
        setControlCommand(ControlCommandIdentifier.LISTENING_MODE_CONFIGS, modes)
        return true
    }

    fun cycleListeningMode() {
        val current = state.value.controlStates[ControlCommandIdentifier.LISTENING_MODE]?.getOrNull(0)?.toInt()
        setListeningMode(ListeningModeCycle.next(listeningModeCycle, current))
    }

    fun setLongPressAction(side: String, action: StemAction) {
        _settings.update {
            if (side.lowercase() == "left") it.copy(leftLongPressAction = action) else it.copy(rightLongPressAction = action)
        }
    }

    fun renameDevice(newName: String) {
        aacp.sendRename(newName)
    }

    /** What needs the movements of the head now, with the longest interval between two reports that it accepts. */
    private val headTrackingUsers = ConcurrentHashMap<Any, Duration>()

    // 0x810023 for 81.2675..., which is 8.1. Its first digit in base 10 is the same until 0x989680, which starts with 1
    private val firmware: Int
        get() = metadata.value.version3.let { version ->
            version.toIntOrNull()?.shr(20)?.takeIf { it > 0 } ?: version.firstOrNull()?.digitToIntOrNull() ?: 8
        }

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
                // the last one that waits is the one that gets it
                gestureDetector.stopDetection()
                detectHeadGestures(user) { if (continuation.isActive) continuation.resume(it) }
            }
        } finally {
            stopDetectingHeadGestures(user)
            stopHeadTracking(user)
        }
    }

    /** Does nothing when another one detects them by now, like a call that started to ring. */
    fun stopDetectingHeadGestures(user: Any) = gestureDetector.stopDetection(user)

    /** Only one at a time gets them, and [awaitHeadGesture] comes first. The reports have to be on. */
    fun detectHeadGestures(user: Any, callback: (Boolean) -> Unit) {
        val started = gestureDetector.startDetection(user, HeadTracking.motionReport, callback)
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

/** What is known when AirPods don't say it is what was chosen in the app, or the default. */
fun listeningModeCycleOf(state: AppleState, settings: AppleSettings): Int {
    fun value(identifier: ControlCommandIdentifier) = state.controlStates[identifier]?.getOrNull(0)?.toInt() ?: settings.chosenControls[identifier]
    return ListeningModeCycle.of(value(ControlCommandIdentifier.LISTENING_MODE_CONFIGS), isOffAllowed = value(ControlCommandIdentifier.ALLOW_OFF_OPTION) == 1)
}

/** They are sent to AirPods, which never say what they are, not even when connecting. Seen with AirPods Pro 3. */
private val NEVER_ANNOUNCED = setOf(
    ControlCommandIdentifier.LISTENING_MODE_CONFIGS,
    ControlCommandIdentifier.ALLOW_OFF_OPTION,
    ControlCommandIdentifier.MIC_MODE,
    ControlCommandIdentifier.EAR_DETECTION_CONFIG,
    ControlCommandIdentifier.SMART_ROUTING_MODE
)
