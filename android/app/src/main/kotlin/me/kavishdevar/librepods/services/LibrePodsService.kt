package me.kavishdevar.librepods.services

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.appwidget.AppWidgetManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.LocaleList
import android.os.Looper
import android.os.ParcelUuid
import android.os.RemoteException
import android.os.SystemClock
import android.provider.Settings
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import android.view.KeyEvent
import android.widget.Toast
import androidx.core.app.NotificationCompat
import java.io.IOException
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import me.kavishdevar.librepods.BuildConfig
import me.kavishdevar.librepods.LibrePodsApplication
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.audio.EldDecoder
import me.kavishdevar.librepods.audio.WavWriter
import me.kavishdevar.librepods.core.bluetooth.MacAddress
import me.kavishdevar.librepods.core.bluetooth.aacp.types.AppleEvent
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.bluetooth.aacp.types.MagicKeyType
import me.kavishdevar.librepods.core.bluetooth.ble.BLEManager
import me.kavishdevar.librepods.core.data.StemAction
import me.kavishdevar.librepods.core.data.StemPressBud
import me.kavishdevar.librepods.core.data.StemPressType
import me.kavishdevar.librepods.core.data.apple.AccessoryState
import me.kavishdevar.librepods.core.data.apple.AppleCache
import me.kavishdevar.librepods.core.data.apple.BuddyState
import me.kavishdevar.librepods.core.data.recording.Recording
import me.kavishdevar.librepods.core.devices.AirPodsSpecs
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.AppleSettings
import me.kavishdevar.librepods.core.devices.AppleState
import me.kavishdevar.librepods.core.devices.Battery
import kotlin.time.Duration
import me.kavishdevar.librepods.core.devices.BatteryComponent
import me.kavishdevar.librepods.core.devices.BatteryStatus
import me.kavishdevar.librepods.core.devices.ComponentStatus
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.core.devices.Device
import me.kavishdevar.librepods.core.devices.DeviceComponent
import me.kavishdevar.librepods.core.devices.DeviceComponentState
import me.kavishdevar.librepods.core.devices.NoiseControlMode
import me.kavishdevar.librepods.core.devices.format
import me.kavishdevar.librepods.core.devices.hasSameState
import me.kavishdevar.librepods.core.devices.listeningModes
import me.kavishdevar.librepods.core.utils.debugLog
import me.kavishdevar.librepods.core.utils.redactMac
import me.kavishdevar.librepods.data.app.LibrePodsIntents
import me.kavishdevar.librepods.data.xposed.XposedRemotePrefProvider
import me.kavishdevar.librepods.database.app.AppSettingsEntity
import me.kavishdevar.librepods.findmy.LostBudMonitor
import me.kavishdevar.librepods.guide.MapGuide
import me.kavishdevar.librepods.guide.NavigationListener
import me.kavishdevar.librepods.appfunctions.openAppIntent
import me.kavishdevar.librepods.presentation.components.apple.label
import me.kavishdevar.librepods.presentation.overlays.IslandInfo
import me.kavishdevar.librepods.presentation.overlays.IslandType
import me.kavishdevar.librepods.presentation.overlays.IslandWindow
import me.kavishdevar.librepods.presentation.overlays.ProximityCardWindow
import me.kavishdevar.librepods.repository.saveChanges
import me.kavishdevar.librepods.sleep.SleepGuard
import me.kavishdevar.librepods.link.LinkPublisher
import me.kavishdevar.librepods.repair.Need
import me.kavishdevar.librepods.repair.Repairs
import me.kavishdevar.librepods.repair.ShizukuWatcher
import me.kavishdevar.librepods.scenes.SceneAutomation
import me.kavishdevar.librepods.presentation.widgets.BatteryWidget
import me.kavishdevar.librepods.presentation.widgets.BatteryWidgetContent
import me.kavishdevar.librepods.presentation.widgets.BatteryWidgetLevel
import me.kavishdevar.librepods.presentation.widgets.NoiseControlWidget
import me.kavishdevar.librepods.shizuku.ShizukuManager
import me.kavishdevar.librepods.shizuku.ShizukuStatus
import me.kavishdevar.librepods.tools.Intercom
import me.kavishdevar.librepods.tools.ToolService
import me.kavishdevar.librepods.tools.headTurns
import me.kavishdevar.librepods.utils.MediaController
import me.kavishdevar.librepods.utils.calculateLevel
import me.kavishdevar.librepods.utils.isInCall
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.collections.getOrNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.runningFold
import me.kavishdevar.librepods.utils.delayEvenAsleep

private const val TAG = "LibrePodsService"
private val NOT_WEARING_DELAY = 10.seconds
private val MAX_AUDIO_CONNECTION_TIME = 30.seconds

private const val PCM_BYTES_PER_MS = 64 * Short.SIZE_BYTES // 64 kHz mono, see EldDecoder
private const val HRM_ALERT_NOTIFICATION_ID = 999
private const val LEFT_BEHIND_NOTIFICATION_TAG = "left_behind"
private const val SLEEP_NOTIFICATION_TAG = "sleep"
private val LEFT_BEHIND_ALERT_DELAY = 90.seconds

private val BATTERY_SAVE_INTERVAL = 10.minutes

private fun Set<Battery>.newest(): Duration = (maxOfOrNull { it.timestamp } ?: 0L).milliseconds
private val END_OF_SPEECH_DELAY = 6.seconds
private val SLEEP_PAUSE_COOLDOWN = 5.minutes
private val SLEEP_PAUSE_DELAY = 2.seconds
private val CACHE_SAVE_DELAY = 500.milliseconds

@SuppressLint("MissingPermission")
class LibrePodsService: Service() {
    inner class LocalBinder : Binder() {
        fun getService(): LibrePodsService = this@LibrePodsService
    }

    private val binder = LocalBinder()

    private val _devices = MutableStateFlow<Map<MacAddress, Device<*, *, *>>>(emptyMap())
    val devices = _devices.asStateFlow()

    // an unexpected error in one feature must not take the others down
    private val serviceCoroutineScope = CoroutineScope(
        Dispatchers.IO + SupervisorJob() + CoroutineExceptionHandler { _, e -> Log.e(TAG, "unexpected error", e) }
    )

    private fun keepRunning(block: suspend CoroutineScope.() -> Unit) = serviceCoroutineScope.keepRunning(block)

    val irkMap = ConcurrentHashMap<MacAddress, ByteArray>()
    val encKeyMap = ConcurrentHashMap<MacAddress, ByteArray>()

    private val eldDecoder = EldDecoder()

    private val wavWriters = ConcurrentHashMap<Recording, WavWriter>()

    private val appleRepository by lazy {
        (application as LibrePodsApplication).appleRepository
    }

    private val appDataRepository by lazy {
        (application as LibrePodsApplication).appDataRepository
    }

    private val widgetConfigRepository by lazy {
        (application as LibrePodsApplication).widgetConfigRepository
    }

    private val heartRateRepository by lazy {
        (application as LibrePodsApplication).heartRateRepository
    }


    private val bleManager by lazy {
        BLEManager(
            context = this,
            scope = serviceCoroutineScope,

            scanMode = appDataRepository.settings.value.bleScanMode,
            reportDelay = appDataRepository.settings.value.bleReportDelay
                .takeIf { it != AppSettingsEntity().bleReportDelay } ?: 500L,

            devices = devices,

            irkMap = irkMap,
            encKeyMap = encKeyMap
        )
    }

    @Suppress("unused")
    private val recordingRepository by lazy {
        (application as LibrePodsApplication).recordingRepository
    }

    private val healthConnectExporter by lazy {
        HealthConnectExporter(
            context = this,
            repository = heartRateRepository,
            getClient = { (application as LibrePodsApplication).healthConnectClient }
        )
    }

    private val islandWindow: IslandWindow by lazy {
        (application as LibrePodsApplication).islandWindow
    }

    private val proximityCardWindow: ProximityCardWindow by lazy {
        (application as LibrePodsApplication).proximityCardWindow
    }

    private val sleepGuard by lazy {
        SleepGuard(
            context = this,
            scope = serviceCoroutineScope,
            card = (application as LibrePodsApplication).sleepCardWindow,
            headphones = { devices.value.keys.mapTo(mutableSetOf()) { it.value } },
            headTurns = { connectedAppleDevice?.headTurns() ?: emptyFlow() }
        )
    }

    private val sceneAutomation by lazy { SceneAutomation(this, serviceCoroutineScope) }

    private val lostBudMonitor by lazy {
        LostBudMonitor(this, serviceCoroutineScope, (application as LibrePodsApplication).lastPlaces)
    }

    private val smartRouting by lazy {
        SmartRouting(
            context = this,
            scope = serviceCoroutineScope,
            showIsland = ::showIsland
        )
    }

    private val equalizerController by lazy { EqualizerController(this, serviceCoroutineScope) }
    private val stemShortcuts by lazy { StemShortcuts(this) }
    private val shizukuWatcher by lazy { ShizukuWatcher(this, serviceCoroutineScope) }
    private val spatialAudioController by lazy { SpatialAudioController(this, serviceCoroutineScope) }
    private val cameraRemote by lazy { CameraRemote(this, serviceCoroutineScope) }
    private val virtualMicrophoneController by lazy { VirtualMicrophoneController(this, serviceCoroutineScope) }
    private val soundAfterMicrophone by lazy { SoundAfterMicrophone(this, serviceCoroutineScope) }

    private val connectionDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val connectionMutex = Mutex()

    // connecting blocks, so not on the main thread, but each event is still only handled once the previous one is
    private fun onConnectionEvent(block: suspend () -> Unit) {
        serviceCoroutineScope.launch(connectionDispatcher) {
            connectionMutex.withLock { block() }
        }
    }

    /** Blocks until it succeeds or fails, once the connection events that are already there are handled. */
    suspend fun connect(device: Device<*, *, *>): Boolean = withContext(connectionDispatcher) {
        connectionMutex.withLock { device.connect() }
    }

    private val connectedAppleDevice: AppleDevice?
        get() = devices.value.values.filterIsInstance<AppleDevice>()
            .firstOrNull { it.connectionState.value == ConnectionState.CONNECTED }

    /** The ones that are connected, or that were last. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val activeDevice: Flow<AppleDevice> by lazy {
        devices.flatMapLatest { devices ->
            val appleDevices = devices.values.filterIsInstance<AppleDevice>()
            if (appleDevices.isEmpty()) flowOf(null)
            else combine(appleDevices.map { it.connectionState }) { states ->
                appleDevices.getOrNull(states.indexOf(ConnectionState.CONNECTED))
                    ?: appleDevices.maxBy { it.state.value.lastDisconnected }
            }
        }.filterNotNull().distinctUntilChanged()
    }

    private var ringing: Job? = null
    private var isObservingCalls = false

    private fun observeCalls() {
        if (
            isObservingCalls ||
            checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED
        ) return
        try {
            getSystemService(TelephonyManager::class.java).registerTelephonyCallback(mainExecutor, telephonyCallback)
            isObservingCalls = true
        } catch (e: Exception) {
            Log.w(TAG, "couldn't observe the calls", e)
        }
    }

    private val telephonyCallback = object: TelephonyCallback(), TelephonyCallback.CallStateListener {
        override fun onCallStateChanged(state: Int) {
            // also called again for the same state
            if (state != TelephonyManager.CALL_STATE_RINGING) {
                ringing?.cancel()
                ringing = null
            } else if (ringing == null) {
                connectedAppleDevice?.let { smartRouting.takeOver(it, resumeMusic = false) } ?: attemptConnect("phone")
                ringing = serviceCoroutineScope.launch { answerWithHeadGesture() }
            }
        }
    }

    /** Until the call stops ringing. The AirPods may only connect, or be put in the ears, in the meantime. */
    private suspend fun answerWithHeadGesture() {
        var device: AppleDevice? = null
        while (device == null) {
            device = connectedAppleDevice?.takeIf { candidate ->
                candidate.aacpReady.value && candidate.settings.value.headGesturesEnabled &&
                    candidate.state.value.componentState.any { it.status == ComponentStatus.IN_EAR }
            }
            if (device == null) delay(300.milliseconds)
        }

        val accept = device.awaitHeadGesture()
        try {
            val telecomManager = getSystemService(TelecomManager::class.java)
            @Suppress("DEPRECATION")
            if (accept) telecomManager.acceptRingingCall(VideoProfile.STATE_AUDIO_ONLY) else telecomManager.endCall()
        } catch (e: Exception) {
            Log.e(TAG, "Error answering the call", e)
            return
        }
        withContext(Dispatchers.Main) {
            Toast.makeText(
                this@LibrePodsService,
                if (accept) R.string.call_accepted else R.string.call_rejected,
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private val isAttemptingConnection = AtomicBoolean(false)

    // connecting blocks until it succeeds or times out
    private fun attemptConnect(trigger: String) {
        if (!isAttemptingConnection.compareAndSet(false, true)) return
        serviceCoroutineScope.launch {
            try {
                connectToCandidate(trigger)
            } finally {
                isAttemptingConnection.set(false)
            }
        }
    }

    private suspend fun connectToCandidate(trigger: String) {
        val candidates = bleManager.getCandidateDevicesForProxConnect()
        if (candidates.isEmpty()) {
            Log.d(TAG, "No valid BLE candidates found for $trigger takeover")
            return
        }

        for ((device, accessoryState) in candidates) {
            val settings = device.settings.value

            val shouldConnect = when (trigger) {
                "phone" -> when (accessoryState) {
                    AccessoryState.Disconnected -> settings.connectOnPhoneWhenAccessoryDisconnected
                    AccessoryState.Idle -> settings.connectOnPhoneWhenAccessoryIdle
                    AccessoryState.Music -> settings.connectOnPhoneWhenAccessoryMusic
                    else -> false
                }
                "media" -> when (accessoryState) {
                    AccessoryState.Disconnected -> settings.connectOnMediaWhenAccessoryDisconnected
                    AccessoryState.Idle -> settings.connectOnMediaWhenAccessoryIdle
                    AccessoryState.Music -> settings.connectOnMediaWhenAccessoryMusic
                    else -> false
                } else -> false
            }

            if (shouldConnect) {
                Log.i(
                    TAG,
                    "Connecting to ${device.macAddress.toRedactedString()} (state state: $accessoryState) for $trigger"
                )
                connect(device)
                break
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        // first, Android only waits a few seconds for it
        startForegroundNotification()

        observeAppSettings()
        sleepGuard.observeTrials()
        sleepGuard.observe(appDataRepository.settings.map { settings -> settings.sleepStopMinutes.takeIf { it > 0 }?.minutes })

        registerBluetoothReceivers()

        loadDevices()
        spatialAudioController.observeActive(activeDevice)
        LinkPublisher(this, serviceCoroutineScope).observe(devices.map { it.values.filterIsInstance<AppleDevice>() }.distinctUntilChanged())

        bleManager.start()

        MediaController.initialize(
            audioManager = getSystemService(AudioManager::class.java),
            preferences = getSharedPreferences("media", MODE_PRIVATE),
            musicPlayed = {
                connectedAppleDevice?.let { smartRouting.takeOver(it, resumeMusic = true) } ?: attemptConnect("media")
            },
            playbackChanged = { isActive ->
                connectedAppleDevice?.let { smartRouting.onPlaybackChanged(it, isActive) }
            }
        )

        observeCalls()

        followMapApps()

        keepRunning {
            while (true) {
                // not while the app starts
                delay(1.minutes)
                heartRateRepository.compact(Clock.System.now())
                delay(1.days)
            }
        }
    }

    /** Starts the sound guide when a map app does, see [NavigationListener]. */
    private fun followMapApps() {
        keepRunning {
            var last: String? = null
            NavigationListener.navigation.collect { navigation ->
                if (navigation == null) {
                    last = null
                    return@collect
                }
                // only once for the whole way, the user may have stopped it
                if (navigation.id == last || navigation.step.distance == null || ToolService.current.value != null) return@collect
                val device = connectedAppleDevice ?: return@collect
                if (device.state.value.componentState.none { it.status == ComponentStatus.IN_EAR }) return@collect

                last = navigation.id
                try {
                    ToolService.start(this@LibrePodsService, MapGuide(device, (application as LibrePodsApplication).guideStore))
                } catch (e: IllegalStateException) {
                    Log.w(TAG, "not allowed to start the guide from the background", e)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // it isn't allowed when another app needed the service first, without opening this one
        if (!isInForeground) startForegroundNotification()
        // the permissions may have been given since the last time
        observeCalls()

        if (intent != null) {
            when (intent.action) {
                LibrePodsIntents.ACTION_CONNECT -> {
                    val macAddress = intent.macAddress
                    val device = devices.value[macAddress]
                    onConnectionEvent { device?.connect() }
                }
                LibrePodsIntents.ACTION_SET_ANC_MODE -> {
                    val appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1)
                    val macAddress = intent.macAddress

                    val ancMode = intent.getIntExtra(LibrePodsIntents.Extras.ANC_MODE, -1)
                    val device = deviceForWidget(appWidgetId) ?: devices.value[macAddress] ?: connectedAppleDevice

                    if (device != null && ancMode in 1..NoiseControlMode.entries.size) {
                        Log.i(
                            TAG,
                            "Setting ANC mode to $ancMode for device ${device.macAddress.toRedactedString()}"
                        )
                        when (device) {
                            is AppleDevice -> serviceCoroutineScope.launch { device.setListeningMode(ancMode) }
                        }
                    } else {
                        Log.w(TAG, "No connected Apple device found or invalid ANC mode: $ancMode")
                    }
                }
            }
        }

        return super.onStartCommand(intent, flags, startId)
    }

    private val Intent.macAddress: MacAddress?
        get() = getStringExtra(LibrePodsIntents.Extras.MAC_ADDRESS)?.let { address ->
            // other apps can send anything
            try {
                MacAddress(address)
            } catch (_: IllegalArgumentException) {
                null
            }
        }

    override fun onDestroy() {
        unregisterBluetoothReceivers()
        bleManager.stop()
        serviceCoroutineScope.cancel("Service stopped")
        if (isObservingCalls) getSystemService(TelephonyManager::class.java).unregisterTelephonyCallback(telephonyCallback)
        // the next service, in the same process, couldn't connect while this one still is
        devices.value.values.forEach { it.onConnectionLost() }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder = binder

    private suspend fun onDeviceConnected(bluetoothDevice: BluetoothDevice) {
        val device = devices.value[MacAddress(bluetoothDevice.address)] ?: addDevice(bluetoothDevice)?.also { rememberDevices() }
        if (device == null) {
            Log.d(TAG, "Unsupported device connected: ${bluetoothDevice.address.redactMac()}")
            return
        }
        prepare(device)

        // these events can come late, or for something else than a connection
        if (!device.isLinkUp) return
        retrySchedules[device.macAddress]?.reset()
        device.connect()
        Log.i(
            TAG,
            "Device connected: ${device.macAddress.toRedactedString()} (${device.javaClass.simpleName})"
        )
    }

    private suspend fun onDeviceDisconnected(mac: MacAddress) {
        val device = devices.value[mac]?: return
        // this can come late, once it's connected again
        if (device.isLinkUp) {
            delay(1.seconds)
            if (device.isLinkUp) return
        }
        Log.i(TAG, "Device disconnected: ${mac.toRedactedString()}")
        if (device is AppleDevice) {
            scheduleLeftBehindAlert(device)
            lostBudMonitor.onDisconnected(device)
        }
        device.onConnectionLost()
        if (device is AppleDevice) smartRouting.onDisconnected(device)
        updateDeviceNotification(device = device)
    }

    /** Android doesn't always tell that each device disconnected. */
    private fun onBluetoothOff() {
        devices.value.values.forEach { device ->
            if (device.connectionState.value == ConnectionState.DISCONNECTED) return@forEach
            device.onConnectionLost()
            if (device is AppleDevice) smartRouting.onDisconnected(device)
        }
    }

    // Kept because everything that observes them does so for as long as the service runs. They may be paired again.
    private val unpairedDevices = ConcurrentHashMap<MacAddress, Device<*, *, *>>()

    private fun onDeviceUnpaired(mac: MacAddress) {
        val device = devices.value[mac] ?: return
        Log.i(TAG, "Device unpaired: ${mac.toRedactedString()}")
        device.onConnectionLost()
        unpairedDevices[mac] = device
        _devices.update { it - mac }
        rememberDevices()
        irkMap.remove(mac)
        encKeyMap.remove(mac)
        bleManager.updateIrkMap(irkMap)
        bleManager.updateEncKeyMap(encKeyMap)
        if (device is AppleDevice) clearLeftBehindAlert(device)
        updateDeviceNotification(device = device)
        updateWidgets()
        updateNoiseControlWidgets()
    }

    private val retrySchedules = ConcurrentHashMap<MacAddress, RetrySchedule>()

    private fun uptime() = SystemClock.elapsedRealtime().milliseconds

    private fun AppleDevice.shouldConnectFromNearby() =
        settings.value.alwaysConnectWhenAccessoryDisconnected &&
            connectionState.value == ConnectionState.AVAILABLE && state.value.state == AccessoryState.Disconnected

    /**
     * Connects again when the connection fails or is lost although Android is still connected, and when they are nearby
     * without being connected to anything.
     */
    private fun keepConnected(device: AppleDevice) = keepRunning {
        val schedule = retrySchedules.getOrPut(device.macAddress) { RetrySchedule() }
        var attempts = device.connectionNumber.value
        var wasConnected = false

        // someone who takes them out of the case, or puts them in their ears, doesn't want to wait for the next attempt
        val timesTaken = device.state.map { state -> state.componentState.filter { it.status != ComponentStatus.IN_CASE }.toSet() }
            .distinctUntilChanged()
            .runningFold(emptySet<DeviceComponentState>() to 0) { (previous, times), places ->
                places to if ((places - previous).isEmpty()) times else times + 1
            }
            .map { (_, times) -> times }
            .distinctUntilChanged()
            .onEach { if (device.connectionState.value != ConnectionState.CONNECTED) schedule.reset() }

        combine(
            device.connectionState,
            device.connectionNumber,
            device.state.map { it.state }.distinctUntilChanged(),
            timesTaken
        ) { state, number, _, _ -> state to number }.collectLatest { (state, number) ->
            val isNewAttempt = number != attempts
            attempts = number
            when (state) {
                ConnectionState.CONNECTED -> {
                    wasConnected = true
                    schedule.onConnected(uptime())
                }

                ConnectionState.DISCONNECTED, ConnectionState.AVAILABLE -> {
                    if (wasConnected || isNewAttempt) schedule.onDisconnected(uptime())
                    wasConnected = false

                    while (true) {
                        delay((schedule.nextAttemptAt - uptime()).coerceAtLeast(1.seconds))
                        if (device.isDisconnectedOnPurpose || device.macAddress !in devices.value) return@collectLatest
                        val isWanted = device.isLinkUp || device.shouldConnectFromNearby() &&
                            // the clock of the phone can also go back
                            System.currentTimeMillis() - device.state.value.lastDisconnected !in 0..5_000
                        // the next change tells when there's something to do
                        if (isWanted || !device.shouldConnectFromNearby()) {
                            if (isWanted) {
                                Log.i(TAG, "${device.macAddress.toRedactedString()} isn't connected, trying again")
                                // not here, this is cancelled as soon as its state changes
                                serviceCoroutineScope.launch { connect(device) }
                            }
                            return@collectLatest
                        }
                    }
                }

                ConnectionState.CONNECTING, ConnectionState.DISCONNECTING -> {}
            }
        }
    }

    private val leftBehindJobs = ConcurrentHashMap<MacAddress, Job>()

    private fun scheduleLeftBehindAlert(device: AppleDevice) {
        leftBehindJobs.remove(device.macAddress)?.cancel()

        if (!device.settings.value.leftBehindAlertEnabled || !bleManager.canDetect(device.macAddress)) return

        // a closed case stops advertising, so it can't be told apart from one that is out of range
        val storedAway = device.state.value.componentState.let { components ->
            components.isEmpty() || components.all { it.status == ComponentStatus.IN_CASE }
        }
        if (storedAway) return

        val disconnectedAt = SystemClock.elapsedRealtime()
        leftBehindJobs[device.macAddress] = serviceCoroutineScope.launch {
            delayEvenAsleep(LEFT_BEHIND_ALERT_DELAY)

            if (device.connectionState.value == ConnectionState.CONNECTED || !bleManager.canDetect(device.macAddress)) return@launch

            // they may still be in range for a few moments when walking away
            val lastSeen = bleManager.lastSeen(device.macAddress)
            if (lastSeen != null && lastSeen > disconnectedAt + LEFT_BEHIND_ALERT_DELAY.inWholeMilliseconds / 2) return@launch

            val storedSince = device.state.value.componentState.all { it.status == ComponentStatus.IN_CASE }
            if (storedSince) return@launch

            Log.i(TAG, "${device.macAddress.toRedactedString()} may have been left behind")
            showLeftBehindNotification(device)
        }
    }

    private fun showLeftBehindNotification(device: AppleDevice) {
        val notification = NotificationCompat.Builder(this, "left_behind_alert")
            .setSmallIcon(R.drawable.ic_airpods)
            .setContentTitle(getString(R.string.left_behind_notification_title, device.metadata.value.name))
            .setContentText(getString(R.string.left_behind_notification_text))
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    openAppIntent(this),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .build()

        getSystemService(NotificationManager::class.java)
            .notify(LEFT_BEHIND_NOTIFICATION_TAG, device.macAddress.toNotificationId(), notification)
    }

    private fun clearLeftBehindAlert(device: AppleDevice) {
        leftBehindJobs.remove(device.macAddress)?.cancel()
        getSystemService(NotificationManager::class.java)
            .cancel(LEFT_BEHIND_NOTIFICATION_TAG, device.macAddress.toNotificationId())
    }

    private fun createNotificationChannel(device: Device<*, *, *>) =
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                "device_${device.macAddress}",
                "Device ${device.metadata.value.name}",
                NotificationManager.IMPORTANCE_LOW
            )
        )

    private val pairedDevices by lazy { PairedDevices(getSharedPreferences("paired_devices", MODE_PRIVATE)) }

    /** Those that were shown while Bluetooth was off. They may not be paired anymore. */
    private val rememberedDevices: MutableSet<MacAddress> = ConcurrentHashMap.newKeySet()

    private fun rememberDevices() =
        pairedDevices.save(devices.value.filterValues { it is AppleDevice }.mapValues { (_, device) -> device.metadata.value.name })

    /** Shows the paired devices at once. The rest needs the database, and to connect. */
    private fun loadDevices() {
        val newDevices = try {
            val adapter = getSystemService(BluetoothManager::class.java).adapter ?: return
            if (adapter.isEnabled) {
                val bondedDevices = adapter.bondedDevices ?: return
                val paired = bondedDevices.map { MacAddress(it.address) }
                rememberedDevices.filter { it !in paired }.forEach { mac -> onConnectionEvent { onDeviceUnpaired(mac) } }
                rememberedDevices.clear()
                bondedDevices.filter { MacAddress(it.address) !in devices.value }.mapNotNull { addDevice(it) }
                    .also { rememberDevices() }
            } else {
                pairedDevices.load().filterKeys { it !in devices.value }.map { (mac, name) ->
                    rememberedDevices += mac
                    val device = createAppleDevice(adapter.getRemoteDevice(mac.value))
                    device.loadInitialState(device.state.value, device.settings.value, device.metadata.value.copy(name = name))
                    addDevice(device)
                }
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "not allowed to use Bluetooth", e)
            return
        }

        // Connecting can take long. What the user changes before their settings are there would be replaced.
        newDevices.forEach { device -> onConnectionEvent { prepare(device) } }
        newDevices.forEach { device -> onConnectionEvent { if (device.isLinkUp) device.connect() } }
    }

    private fun addDevice(bluetoothDevice: BluetoothDevice): Device<*, *, *>? {
        val mac = MacAddress(bluetoothDevice.address)
        return addDevice(unpairedDevices.remove(mac) ?: createDevice(bluetoothDevice) ?: return null)
    }

    private fun addDevice(device: Device<*, *, *>): Device<*, *, *> {
        createNotificationChannel(device)
        _devices.update { it + (device.macAddress to device) }
        return device
    }

    private val bluetoothReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context?, intent: Intent) {
            if (intent.action == BluetoothAdapter.ACTION_STATE_CHANGED) {
                // those that were paired or unpaired are unknown while Bluetooth is off, which it may have been when the service started
                val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                when (state) {
                    BluetoothAdapter.STATE_ON -> loadDevices()
                    BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> onConnectionEvent { onBluetoothOff() }
                }
                return
            }

            val bluetoothDevice = intent.getParcelableExtra(
                "android.bluetooth.device.extra.DEVICE",
                BluetoothDevice::class.java
            )
            val action = intent.action

            // AirPods are only used through Bluetooth Classic, a Low Energy connection to them can come and go
            val transport = intent.getIntExtra(BluetoothDevice.EXTRA_TRANSPORT, BluetoothDevice.TRANSPORT_AUTO)

            if (bluetoothDevice != null && transport != BluetoothDevice.TRANSPORT_LE) {
                when (action) {
                    BluetoothDevice.ACTION_ACL_CONNECTED -> {
                        if (bluetoothDevice.uuids == null) {
                            bluetoothDevice.fetchUuidsWithSdp()
                        } else {
                            onConnectionEvent { onDeviceConnected(bluetoothDevice) }
                        }
                    }

                    BluetoothDevice.ACTION_ACL_DISCONNECTED -> onConnectionEvent {
                        onDeviceDisconnected(MacAddress(bluetoothDevice.address))
                    }

                    BluetoothDevice.ACTION_UUID -> onConnectionEvent {
                        onDeviceConnected(bluetoothDevice)
                    }

                    BluetoothDevice.ACTION_BOND_STATE_CHANGED ->
                        when (intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)) {
                            BluetoothDevice.BOND_BONDED -> onConnectionEvent { onDeviceConnected(bluetoothDevice) }
                            BluetoothDevice.BOND_NONE -> onConnectionEvent {
                                onDeviceUnpaired(MacAddress(bluetoothDevice.address))
                            }
                        }
                }
            }
        }
    }

    fun registerBluetoothReceivers() {
        val intentFilter = IntentFilter().apply {
            addAction("android.bluetooth.device.action.ACL_CONNECTED")
            addAction("android.bluetooth.device.action.ACL_DISCONNECTED")
            addAction("android.bluetooth.device.action.UUID")
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }

        registerReceiver(bluetoothReceiver, intentFilter, RECEIVER_EXPORTED)
    }

    fun unregisterBluetoothReceivers() {
        unregisterReceiver(bluetoothReceiver)
    }

    private fun createDevice(
        bluetoothDevice: BluetoothDevice
    ): Device<*, *, *>? {

        val aacpUuid = ParcelUuid.fromString("74ec2172-0bad-4d01-8f77-997b2be0722a")

        return when {
            bluetoothDevice.uuids?.contains(aacpUuid) == true -> {
                Log.i(TAG, "Apple device detected: ${bluetoothDevice.address.redactMac()}")
                createAppleDevice(bluetoothDevice)
            }

            else -> null
        }
    }

    private fun createAppleDevice(bluetoothDevice: BluetoothDevice) = AppleDevice(
        context = this,
        bluetoothAdapter = getSystemService(BluetoothManager::class.java).adapter,
        bluetoothDevice = bluetoothDevice,
        currentState = ConnectionState.DISCONNECTED
    )

    private val preparedDevices = ConcurrentHashMap.newKeySet<MacAddress>()

    /** Restores what is known about it, and starts to observe it. Before connecting, which gives newer values. */
    private suspend fun prepare(device: Device<*, *, *>) {
        if (!preparedDevices.add(device.macAddress)) return

        when (device) {
            is AppleDevice -> {
                Log.i(TAG, "Loading device ${device.macAddress.toRedactedString()} from db")
                val entity = try {
                    appleRepository.load(device.macAddress)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "couldn't load ${device.macAddress.toRedactedString()}, starting from scratch", e)
                    null
                }

                entity?.let {
                    val cache = entity.cache
                    Log.i(
                        TAG,
                        "Loaded cached state for device ${device.macAddress.toRedactedString()}"
                    )
                    val settings = entity.settings
                    Log.i(
                        TAG,
                        "Loaded settings for device ${device.macAddress.toRedactedString()}"
                    )
                    val metadata = entity.metadata

                    device.loadInitialState(
                        state = AppleState().copy(
                            capabilities = cache.capabilities,
                            magicKeys = cache.magicKeys,
                            controlStates = cache.controlStates,
                            battery = cache.battery,
                        ),
                        settings = settings,
                        metadata = metadata.copy(name = metadata.name.ifBlank { device.metadata.value.name })
                    )
                }

                observeKeys(device)
                observeEarDetection(device)
                observeAppleState(device)
                observeAppleCache(device)
                observeAppleSettings(device)
                observeAppleMetadata(device)
                observeAppleMicrophoneFrames(device)
                observeAppleReady(device)
                observeHeartRate(device)
                observeStemGestures(device)
                observeSleepDetection(device)
                smartRouting.observe(device)
                lostBudMonitor.observe(device)
                spatialAudioController.observe(device)
                equalizerController.observe(device)
                sceneAutomation.observe(device)
                shizukuWatcher.observe(device)
                cameraRemote.observe(device)
                virtualMicrophoneController.observe(device)
                soundAfterMicrophone.observe(device)
                observeConnectionState(device)
                keepConnected(device)
            }
        }
    }

    /** What the advertisements are read with. They only change when pairing again. */
    private fun observeKeys(device: AppleDevice) = keepRunning {
        combine(device.state.map { it.magicKeys }.distinctUntilChanged(), devices) { keys, devices ->
            keys.takeIf { device.macAddress in devices }
        }.distinctUntilChanged().filterNotNull().collect { keys ->
            keys[MagicKeyType.IRK]?.let {
                irkMap[device.macAddress] = it
                bleManager.updateIrkMap(irkMap)
            }
            keys[MagicKeyType.ENC_KEY]?.let {
                encKeyMap[device.macAddress] = it
                bleManager.updateEncKeyMap(encKeyMap)
            }
        }
    }

    private fun observeConnectionState(device: AppleDevice) = keepRunning {
        device.connectionState.collect { state ->
            if (proximityCardWindow.isVisible) proximityCardWindow.updateConnectionState(state)
            updateNoiseControlWidgets()
            updateDeviceNotification(device)

            if (state == ConnectionState.CONNECTED) clearLeftBehindAlert(device)
        }
    }

    fun observeAppSettings(): Job {
        var oldAppSettings: AppSettingsEntity = appDataRepository.settings.value

        return serviceCoroutineScope.launch {
            appDataRepository.settings.collect { settings ->
                if (oldAppSettings.bleReportDelay != settings.bleReportDelay) {
                    bleManager.updateReportDelay(settings.bleReportDelay)
                }
                if (oldAppSettings.bleScanMode != settings.bleScanMode) {
                    bleManager.updateScanMode(settings.bleScanMode)
                }

                oldAppSettings = settings
            }
        }
    }

    /**
     * Only while they are connected to this phone. The advertisements tell where the buds are too, but someone may be
     * listening to another device with them.
     */
    private fun observeEarDetection(device: AppleDevice) = keepRunning {
        var previous = EarPresence.NONE

        combine(device.connectionState, device.state.map { it.componentState }.distinctUntilChanged()) { connectionState, components ->
            components.takeIf { connectionState == ConnectionState.CONNECTED }
        }.distinctUntilChanged().collect { components ->
            if (components == null) {
                // Android already paused what they were playing
                pendingResume?.cancel()
                pendingDisconnection?.cancel()
                islandWindow.close()
                previous = EarPresence.NONE
                return@collect
            }

            val current = earPresenceOf(components)
            val isEnabled = device.settings.value.earDetectionEnabled ||
                device.state.value.controlStates[ControlCommandIdentifier.EAR_DETECTION_CONFIG]?.getOrNull(0) == 0x01.toByte()
            if (current != previous && isEnabled) onEarPresenceChanged(device, previous, current)
            previous = current
        }
    }

    fun observeAppleState(device: AppleDevice) {
        keepRunning {
            var previousState = device.state.value
            var endOfSpeech: Job? = null
            var isCardWanted = false

            device.state.collect { state ->
                val deviceSettings = device.settings.value

                // a packet was sent or received
                if (state.aacpPackets !== previousState.aacpPackets) {
                    if (!appDataRepository.state.value.hasConnectedToAACP) {
                        appDataRepository.updateState { it.copy(hasConnectedToAACP = true) }
                    }
                    if (appDataRepository.state.value.firstSuccessfulConnectionTime == null) {
                        appDataRepository.updateState { it.copy(firstSuccessfulConnectionTime = System.currentTimeMillis()) }
                    }
                }

                // state is conflated, several of these can change in a single emission
                if (state.state != previousState.state) {
                    if (MediaController.getMusicActive()) {
                        attemptConnect("media")
                    }
                }

                // where the buds are can be known a bit later than the lid
                val showCard = state.caseLidOpen && deviceSettings.showBottomSheetPopup &&
                    (!appDataRepository.settings.value.proximityCardSettings.requireBothBudsInCase || state.areBothBudsInCase())
                if (showCard != isCardWanted) {
                    isCardWanted = showCard
                    if (showCard) {
                        proximityCardWindow.show(
                            name = device.metadata.value.name,
                            batteries = state.battery,
                            spec = AirPodsSpecs.getSpec(device.metadata.value.model),
                            connectionState = device.connectionState.value,
                            onConnect = { onConnectionEvent { device.connect() } }
                        )
                    } else proximityCardWindow.close()
                }
                if (state.capabilities != previousState.capabilities) {
                    Log.i(
                        TAG,
                        "capabilities changed for device ${device.macAddress.toRedactedString()}"
                    )
                    Log.d(TAG, "capabilities: ${state.capabilities}")
                }

                if (state.controlStates !== previousState.controlStates && islandWindow.isVisible) {
                    islandWindow.updateListeningMode(state.listeningMode)
                }

                if (!state.battery.hasSameState(previousState.battery)) {
                    Log.i(
                        TAG,
                        "battery state changed for device ${device.macAddress.toRedactedString()}"
                    )
                    Log.d(TAG, "battery state: ${state.battery.format()}. prev: ${previousState.battery.format()}")

                    Log.d(TAG, "updating widgets")
                    updateWidgets()

                    if (islandWindow.isVisible) islandWindow.updateBatteries(state.battery)

                    if (proximityCardWindow.isVisible) proximityCardWindow.updateBatteries(state.battery)

                    updateDeviceNotification(device = device)

                    // TODO:Shizuku
                    /* Log.d(TAG, "updating bluetooth metadata")
                    shizuku.setMetadata(
                        device.macAddress.value,
                        BluetoothMetadata.METADATA_UNTETHERED_CASE_BATTERY,
                        state.battery.find { it.component == BatteryComponent.CASE }?.level.toString()
                            .toByteArray()
                    )
                    shizuku.setMetadata(
                        device.macAddress.value,
                        BluetoothMetadata.METADATA_UNTETHERED_CASE_CHARGING,
                        (if (state.battery.find { it.component == BatteryComponent.CASE }?.status == BatteryStatus.CHARGING
                            || state.battery.find { it.component == BatteryComponent.CASE }?.status == BatteryStatus.OPTIMIZED_CHARGING
                        ) "1" else "0").toByteArray()
                    )
                    shizuku.setMetadata(
                        device.macAddress.value,
                        BluetoothMetadata.METADATA_UNTETHERED_LEFT_BATTERY,
                        state.battery.find { it.component == BatteryComponent.LEFT }?.level.toString()
                            .toByteArray()
                    )
                    shizuku.setMetadata(
                        device.macAddress.value,
                        BluetoothMetadata.METADATA_UNTETHERED_LEFT_CHARGING,
                        (if (state.battery.find { it.component == BatteryComponent.LEFT }?.status == BatteryStatus.CHARGING
                            || state.battery.find { it.component == BatteryComponent.LEFT }?.status == BatteryStatus.OPTIMIZED_CHARGING
                        ) "1" else "0").toByteArray()
                    )
                    shizuku.setMetadata(
                        device.macAddress.value,
                        BluetoothMetadata.METADATA_UNTETHERED_RIGHT_BATTERY,
                        state.battery.find { it.component == BatteryComponent.RIGHT }?.level.toString()
                            .toByteArray()
                    )
                    shizuku.setMetadata(
                        device.macAddress.value,
                        BluetoothMetadata.METADATA_UNTETHERED_RIGHT_CHARGING,
                        (if (state.battery.find { it.component == BatteryComponent.RIGHT }?.status == BatteryStatus.CHARGING
                            || state.battery.find { it.component == BatteryComponent.RIGHT }?.status == BatteryStatus.OPTIMIZED_CHARGING
                        ) "1" else "0").toByteArray()
                    ) */
                }

                if (state.componentState != previousState.componentState) {
                    Log.i(
                        TAG,
                        "component state changed for device ${device.macAddress.toRedactedString()}"
                    )
                    Log.d(TAG, "component state: ${state.componentState}")

                    Log.d(TAG, "updating notification")
                    updateDeviceNotification(device = device)
                }

                if (state.controlStates != previousState.controlStates) {
                    Log.i(
                        TAG,
                        "control states changed for device ${device.macAddress.toRedactedString()}"
                    )
                    Log.d(TAG, "control states: ${state.controlStates}")

                    updateNoiseControlWidgets()

                    Log.d(TAG, "updating notification")
                    updateDeviceNotification(device = device)
                }

                if (state.conversationAwarenessState != previousState.conversationAwarenessState) {
                    Log.i(
                        TAG,
                        "conversation awareness state changed for device ${device.macAddress.toRedactedString()}"
                    )
                    Log.d(
                        TAG,
                        "conversation awareness state: ${state.conversationAwarenessState}"
                    )

                    endOfSpeech?.cancel()

                    when (state.conversationAwarenessState) {
                        1 -> MediaController.startSpeaking(
                            volumePercent = deviceSettings.conversationAwarenessVolume.toInt(),
                            relative = deviceSettings.relativeConversationAwarenessVolumeEnabled,
                            pauseMusic = deviceSettings.conversationAwarenessPauseMusicEnabled
                        )

                        // 5: started speaking again after a pause
                        2, 5 -> MediaController.setSpeakingVolume(
                            volumePercent = deviceSettings.conversationAwarenessReducedVolume.toInt(),
                            relative = deviceSettings.relativeConversationAwarenessVolumeEnabled
                        )

                        3 -> MediaController.setSpeakingVolume(
                            volumePercent = deviceSettings.conversationAwarenessVolume.toInt(),
                            relative = deviceSettings.relativeConversationAwarenessVolumeEnabled
                        )

                        6, 7, 8, 9 -> MediaController.stopSpeaking(
                            resumeMusic = deviceSettings.conversationAwarenessPauseMusicEnabled
                        )
                    }

                    // With a single bud in, AirPods stop here and never send that the conversation ended
                    if (state.conversationAwarenessState !in listOf(1, 2, 5, 6, 7, 8, 9)) {
                        endOfSpeech = launch {
                            delay(END_OF_SPEECH_DELAY)
                            Log.d(TAG, "conversation didn't resume, considering it ended")
                            MediaController.stopSpeaking(
                                resumeMusic = deviceSettings.conversationAwarenessPauseMusicEnabled
                            )
                        }
                    }
                }

                if (state.recordingState != previousState.recordingState) {
                    Log.i(
                        TAG,
                        "recording state changed for device ${device.macAddress.toRedactedString()}"
                    )
                    Log.d(TAG, "recording state: ${state.recordingState}")
                    if (previousState.recordingState.isRecording && !state.recordingState.isRecording) {
                        previousState.recordingState.recording?.let { recording ->
                            try {
                                wavWriters.remove(recording)?.close()
                            } catch (e: IOException) {
                                Log.e(TAG, "couldn't finish ${recording.file}", e)
                            }
                        }
                    } else if (!previousState.recordingState.isRecording && state.recordingState.isRecording) {
                        state.recordingState.recording?.let { recording ->
                            try {
                                val wavWriter = WavWriter(recording.file)
                                wavWriters[recording] = wavWriter
                            } catch (e: Exception) {
                                Log.e(TAG, "Failed to create WavWriter for recording: ${recording.file}", e)
                                stopFailedRecording(device)
                            }
                        }
                    } else {
                        Log.w(TAG, "Recording state changed but no action taken. previous: ${previousState.recordingState}, current: ${state.recordingState}")
                    }
                }
                previousState = state
            }
        }
    }

    // separate from the rest, which has to react to the buds without waiting for the database
    private fun observeAppleCache(device: AppleDevice) {
        keepRunning {
            var controlStates = device.state.value.controlStates
            var battery = device.state.value.battery

            device.state.map { state ->
                // cleared when disconnecting
                if (state.controlStates.isNotEmpty()) controlStates = state.controlStates
                // not each time that they say the same thing again
                if (state.battery.isNotEmpty() && (!state.battery.hasSameState(battery) || state.battery.newest() - battery.newest() > BATTERY_SAVE_INTERVAL)) {
                    battery = state.battery
                }
                AppleCache(
                    capabilities = state.capabilities,
                    magicKeys = state.magicKeys,
                    controlStates = controlStates,
                    battery = battery
                )
            }.distinctUntilChanged()
                .filter { it.capabilities.isNotEmpty() || it.controlStates.isNotEmpty() }
                // AirPods send dozens of these when connecting
                .debounce(CACHE_SAVE_DELAY)
                .collect { cache -> appleRepository.saveCache(device.macAddress, cache) }
        }
    }

    private fun observeAppleReady(device: AppleDevice) {
        keepRunning {
            device.aacpReady.collect { ready ->
                if (!ready) {
                    MediaController.resetSpeaking()
                    return@collect
                }

                launch {
                    // what they say by themselves comes in the first moments
                    delay(1.seconds)
                    device.restoreChosenControls()
                }
                launch { restoreInterruptedVolume() }

                if (device.settings.value.hrmAlertEnabled) device.startHr()

                if (XposedRemotePrefProvider.create().getBoolean("vendor_id_hook", false)) {
                    device.loadATTCharacteristics()
                }
            }
        }
    }

    // audio connects on its own, usually a bit after
    private suspend fun restoreInterruptedVolume() {
        repeat(15) {
            if (MediaController.restoreInterruptedVolume()) return
            delay(1.seconds)
        }
    }

    private fun observeHeartRate(device: AppleDevice) {
        keepRunning {
            device.state.map { it.currentHeartRate }.distinctUntilChanged().filterNotNull()
                // saving a sample must not hide the next one, the state only has the last
                .buffer(Channel.UNLIMITED)
                .collect { sample ->
                    debugLog(TAG) { "heart rate: ${sample.bpm} bpm, timestamp: ${sample.timestamp}" }

                    val settings = device.settings.value
                    updateHeartRateAlert(
                        bpm = sample.bpm,
                        alertThreshold = settings.hrmAlertThreshold.takeIf { settings.hrmAlertEnabled }
                    )

                    heartRateRepository.insert(sample)
                    launch { healthConnectExporter.onSampleSaved(sample, device.state.value.heartRateInterval) }
                }
        }

        keepRunning {
            device.state.map { it.hrmState }.distinctUntilChanged().collect { hrmState ->
                if (hrmState == BuddyState.INACTIVE) {
                    getSystemService(NotificationManager::class.java).cancel(HRM_ALERT_NOTIFICATION_ID)
                    healthConnectExporter.export(device.state.value.heartRateInterval)
                }
            }
        }
    }

    // AirPods handle stem presses themselves, and only report the types enabled here to the phone
    private data class RawGestures(
        val singlePress: Boolean,
        val doublePress: Boolean,
        val triplePress: Boolean,
        val longPress: Boolean
    )

    private fun observeStemGestures(device: AppleDevice) {
        keepRunning {
            combine(
                device.aacpReady,
                device.settings,
                cameraRemote.isActive,
                getSystemService(AudioManager::class.java).isInCall,
                ToolService.current
            ) { ready, settings, isCameraRemoteActive, isInCall, tool ->
                val toolPresses = if (isInCall) emptySet() else tool?.stemPresses.orEmpty()
                val cameraAction = settings.cameraAction.takeIf { isCameraRemoteActive }

                fun isCustomized(type: StemPressType) = StemPressBud.entries.any { bud ->
                    settings.stemAction(bud, type) != StemAction.defaultActions[type]
                }

                if (ready) RawGestures(
                    singlePress = StemPressType.SINGLE_PRESS in toolPresses || cameraAction == StemPressType.SINGLE_PRESS,
                    // AirPods use these to mute and hang up
                    doublePress = StemPressType.DOUBLE_PRESS in toolPresses || isCustomized(StemPressType.DOUBLE_PRESS) && !isInCall,
                    triplePress = StemPressType.TRIPLE_PRESS in toolPresses || isCustomized(StemPressType.TRIPLE_PRESS) && !isInCall,
                    longPress = StemPressType.LONG_PRESS in toolPresses || cameraAction == StemPressType.LONG_PRESS ||
                        isCustomized(StemPressType.LONG_PRESS)
                ) else null
            }.distinctUntilChanged().filterNotNull().collect { gestures ->
                device.aacp.sendRawGesturesConfig(
                    singlePressCustomized = gestures.singlePress,
                    doublePressCustomized = gestures.doublePress,
                    triplePressCustomized = gestures.triplePress,
                    longPressCustomized = gestures.longPress
                )
            }
        }

        keepRunning {
            device.events.filterIsInstance<AppleEvent.StemPress>().collect { event ->
                Log.d(TAG, "stem press: ${event.pressType} on ${event.bud}")
                val settings = device.settings.value

                ToolService.current.value?.takeIf { event.pressType in it.stemPresses }?.let { tool ->
                    tool.onStemPress(event.pressType)
                    return@collect
                }

                // AirPods only report the presses that they don't handle themselves. This is for both buds, so the
                // default action of the other one has to be done here too.
                if (cameraRemote.isActive.value && event.pressType == settings.cameraAction) {
                    cameraRemote.pressShutter()
                } else if (event.pressType != StemPressType.SINGLE_PRESS) {
                    executeStemAction(device, settings, event)
                }
            }
        }
    }

    private fun observeSleepDetection(device: AppleDevice) {
        keepRunning {
            var lastPause: TimeMark? = null

            // the check takes a while, and the other events, like a press on the stem, must not wait for it
            device.events.filterIsInstance<AppleEvent.SleepDetected>().conflate().collect {
                // the user started playing again, they aren't sleeping
                if (lastPause?.let { it.elapsedNow() < SLEEP_PAUSE_COOLDOWN } == true) return@collect

                val isEnabled = device.state.value.controlStates[ControlCommandIdentifier.SLEEP_DETECTION_CONFIG]
                    ?.getOrNull(0) == 0x01.toByte()

                if (!isEnabled) return@collect
                // AirPods usually pause by themselves
                delay(SLEEP_PAUSE_DELAY)
                if (!MediaController.getMusicActive()) return@collect
                val turnsScreenOff = appDataRepository.settings.value.sleepStopMinutes > 0
                if (sleepGuard.onSleepDetected(turnsScreenOff)) {
                    lastPause = TimeSource.Monotonic.markNow()
                    Log.i(TAG, "paused the media, ${device.macAddress.toRedactedString()} detected sleep")
                    showSleepNotification(device)
                }
            }
        }
    }

    private fun showSleepNotification(device: AppleDevice) {
        val notification = NotificationCompat.Builder(this, "sleep_detection")
            .setSmallIcon(R.drawable.ic_airpods)
            .setContentTitle(getString(R.string.sleep_notification_title))
            .setContentText(getString(R.string.sleep_notification_text, device.metadata.value.name))
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    openAppIntent(this),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)
            .build()

        getSystemService(NotificationManager::class.java)
            .notify(SLEEP_NOTIFICATION_TAG, device.macAddress.toNotificationId(), notification)
    }

    private fun executeStemAction(device: AppleDevice, settings: AppleSettings, press: AppleEvent.StemPress) {
        when (settings.stemAction(press.bud, press.pressType)) {
            StemAction.PLAY_PAUSE -> MediaController.togglePlayback()
            StemAction.PREVIOUS_TRACK -> MediaController.sendPreviousTrack()
            StemAction.NEXT_TRACK -> MediaController.sendNextTrack()
            StemAction.CYCLE_listening_mode_MODES -> device.cycleListeningMode()
            StemAction.DIGITAL_ASSISTANT -> serviceCoroutineScope.launch { openAssistant() }
            StemAction.SPATIAL_AUDIO -> serviceCoroutineScope.launch { stemShortcuts.toggleSpatialAudio(device) }
            StemAction.EQUALIZER -> serviceCoroutineScope.launch { stemShortcuts.toggleEqualizer(device) }
            StemAction.FLASHLIGHT -> serviceCoroutineScope.launch { stemShortcuts.toggleFlashlight() }
            StemAction.NEXT_SCENE -> serviceCoroutineScope.launch { stemShortcuts.nextScene(device) }
            StemAction.OPEN_APP -> serviceCoroutineScope.launch {
                stemShortcuts.openApp(settings.stemApp(press.bud, press.pressType))
            }
        }
    }

    /** Most assistants aren't an activity that apps can start: pressing the assistant key opens the one picked by the user. */
    private suspend fun openAssistant() {
        if (ShizukuManager.status.value == ShizukuStatus.READY) {
            try {
                val service = withTimeoutOrNull(3.seconds) { ShizukuManager.service.filterNotNull().first() }
                if (service?.pressKey(KeyEvent.KEYCODE_ASSIST) == true) return
            } catch (e: RemoteException) {
                Log.w(TAG, "the privileged service died", e)
            }
        }

        for (action in listOf(Intent.ACTION_VOICE_COMMAND, Intent.ACTION_ASSIST)) {
            try {
                startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {
                Log.d(TAG, "no activity for $action")
            }
        }

        // without Shizuku, nobody knows if there is one
        if (ShizukuManager.status.value == ShizukuStatus.READY) Repairs.ask(this, Need.ASSISTANT)
        else Repairs.ask(this, Need.SHIZUKU, listOf(R.string.digital_assistant))
        withContext(Dispatchers.Main) {
            Toast.makeText(this@LibrePodsService, R.string.no_digital_assistant, Toast.LENGTH_LONG).show()
        }
    }

    fun observeAppleSettings(device: AppleDevice) {
        keepRunning {
            device.settings.saveChanges { settings ->
                Log.i(TAG, "settings changed for device ${device.macAddress.toRedactedString()}")
                appleRepository.saveSettings(device.macAddress, settings)
            }
        }
    }

    fun observeAppleMetadata(device: AppleDevice) {
        keepRunning {
            device.metadata.saveChanges { metadata ->
                Log.i(TAG, "metadata changed for device ${device.macAddress.toRedactedString()}")
                appleRepository.saveMetadata(device.macAddress, metadata)

                setAppleBluetoothMetadata(device)

                // renames it
                createNotificationChannel(device)
            }
        }
    }

    /** What was recorded until then stays. */
    private fun stopFailedRecording(device: AppleDevice) {
        device.stopRecording()
        Handler(Looper.getMainLooper()).post { Toast.makeText(this, R.string.recording_failed, Toast.LENGTH_LONG).show() }
    }

    fun observeAppleMicrophoneFrames(device: AppleDevice) {
        keepRunning {
            device.microphoneFrames.collect { frame ->
                val isStreaming = virtualMicrophoneController.isStreaming(device)
                val recordingState = device.state.value.recordingState
                val intercom = (ToolService.current.value as? Intercom)?.takeIf { it.wantsAudio(device) }
                if (!recordingState.isRecording && !isStreaming && intercom == null) return@collect

                eldDecoder.decode(accessUnit = frame.accessUnit) { pcm ->
                    if (isStreaming) virtualMicrophoneController.onAudio(pcm)
                    intercom?.onAudio(pcm)

                    if (recordingState.isRecording) {
                        try {
                            wavWriters[recordingState.recording]?.write(pcm)
                        } catch (e: IOException) {
                            Log.e(TAG, "couldn't go on with ${recordingState.recording?.file}", e)
                            stopFailedRecording(device)
                            return@decode
                        }

                        device.updateMicrophoneState {
                            val packetsReceived = it.packetsReceived + 1
                            it.copy(
                                isActive = true,
                                packetsReceived = packetsReceived,
                                durationMs = packetsReceived * pcm.size / PCM_BYTES_PER_MS,
                                level = calculateLevel(pcm)
                            )
                        }
                    }
                }
            }
        }
    }

    fun showIsland(
        device: Device<*, *, *>,
        type: IslandType = IslandType.CONNECTED,
        reversed: Boolean = false,
        otherDeviceName: String? = null
    ) {
        Log.d(TAG, "Showing island window")

        val state = device.state.value
        val settings = device.settings.value

        when (state) {
            is AppleState -> {
                val device = device as AppleDevice
                val state = device.state.value
                val settings = settings as AppleSettings
                val metadata = device.metadata.value

                if (state.componentState.isEmpty()) {
                    Log.w(TAG, "No component state available, can't show island")
                    return
                }

                if (settings.showIslandPopup) {
                    Log.i(TAG, "Showing island for device ${device.macAddress.toRedactedString()}")

                    islandWindow.show(
                        info = IslandInfo(
                            name = metadata.name,
                            spec = AirPodsSpecs.getSpec(metadata.model),
                            batteries = state.battery,
                            type = type,
                            reversed = reversed,
                            otherDeviceName = otherDeviceName,
                            listeningMode = state.listeningMode
                        ),
                        openApp = {
                            startActivity(openAppIntent(this).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        },
                        onListeningModeChanged = { device.setListeningMode(it) }
                    )
                }
            }

            else -> {
                Log.d(
                    TAG,
                    "Unsupported device state: ${device.state.value.javaClass.simpleName}, not showing island"
                )
                return
            }
        }
    }

    private data class DeviceNotification(
        val connectionState: ConnectionState,
        val title: String,
        val text: String,
        val otherModes: List<NoiseControlMode>,
        val locales: LocaleList
    )

    private val shownDeviceNotifications = ConcurrentHashMap<MacAddress, DeviceNotification>()

    fun updateDeviceNotification(
        device: Device<*, *, *>
    ) {
        val notificationManager = getSystemService(NotificationManager::class.java)

        val notificationId = device.macAddress.toNotificationId()

        if (device.connectionState.value == ConnectionState.CONNECTED || device.connectionState.value == ConnectionState.AVAILABLE) {
            when (device) {
                is AppleDevice -> {
                    val content = DeviceNotification(
                        connectionState = device.connectionState.value,
                        title = device.metadata.value.name,
                        text = device.state.value.battery.joinToString(" ") { "${it.component.name[0]}: ${it.level}%" },
                        // Android only shows 3 buttons, and the current mode doesn't need one
                        otherModes = AirPodsSpecs.getSpec(device.metadata.value.model).listeningModes
                            .filter { it.ordinal + 1 != device.state.value.listeningMode },
                        locales = resources.configuration.locales
                    )

                    // called for changes that aren't shown here too. The user may have dismissed it, it is then shown again.
                    if (
                        shownDeviceNotifications[device.macAddress] == content &&
                        notificationManager.activeNotifications.any { it.id == notificationId && it.tag == null }
                    ) return

                    Log.d(
                        TAG,
                        "Updating notification for Apple device ${device.macAddress.toRedactedString()}"
                    )

                    val pendingIntent = PendingIntent.getActivity(
                        this,
                        0,
                        openAppIntent(this),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )

                    val updatedNotificationBuilder =
                        NotificationCompat.Builder(this, "device_${device.macAddress}")
                            .setSmallIcon(R.drawable.ic_airpods)
                            .setContentTitle(content.title)
                            .setContentText(content.text)
                            .setContentIntent(pendingIntent)
                            .setCategory(Notification.CATEGORY_STATUS)
                            .setPriority(NotificationCompat.PRIORITY_LOW)
                            .setOngoing(true)
                    if (content.connectionState == ConnectionState.CONNECTED) {
                        content.otherModes.forEach { mode ->
                            val value = mode.ordinal + 1
                            updatedNotificationBuilder.addAction(
                                0, // not shown since Android 7
                                getString(mode.label),
                                PendingIntent.getService(
                                    this,
                                    notificationId + value,
                                    Intent(this, LibrePodsService::class.java).apply {
                                        action = LibrePodsIntents.ACTION_SET_ANC_MODE
                                        putExtra(LibrePodsIntents.Extras.MAC_ADDRESS, device.macAddress.toString())
                                        putExtra(LibrePodsIntents.Extras.ANC_MODE, value)
                                    },
                                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                                )
                            )
                        }
                    } else {
                        updatedNotificationBuilder.addAction(
                            R.drawable.ic_power,
                            getString(R.string.connect),
                            PendingIntent.getService(
                                this,
                                notificationId + 5,
                                Intent(this, LibrePodsService::class.java).apply {
                                    action = LibrePodsIntents.ACTION_CONNECT
                                    putExtra(LibrePodsIntents.Extras.MAC_ADDRESS, device.macAddress.toString())
                                },
                                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                            )
                        )
                    }

                    val updatedNotification = updatedNotificationBuilder.build()

                    notificationManager.notify(notificationId, updatedNotification)
                    shownDeviceNotifications[device.macAddress] = content
                }
            }

        } else {
            notificationManager.cancel(notificationId)
            shownDeviceNotifications.remove(device.macAddress)
        }
    }

    private var isInForeground = false

    fun startForegroundNotification() {
        val disconnectedNotificationChannel = NotificationChannel(
            "foreground_service_status",
            getString(R.string.foreground_service_status),
            NotificationManager.IMPORTANCE_NONE
        )

        val hrmAlertChannel = NotificationChannel(
            "hrm_alert",
            getString(R.string.heart_rate_alert),
            NotificationManager.IMPORTANCE_HIGH
        )

        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.createNotificationChannel(disconnectedNotificationChannel)
        notificationManager.createNotificationChannel(hrmAlertChannel)
        notificationManager.createNotificationChannel(
            NotificationChannel(
                "left_behind_alert",
                getString(R.string.left_behind_alert),
                NotificationManager.IMPORTANCE_HIGH
            )
        )
        notificationManager.createNotificationChannel(
            NotificationChannel(
                LostBudMonitor.CHANNEL_ID,
                getString(R.string.lost_bud_alert),
                NotificationManager.IMPORTANCE_HIGH
            )
        )
        // without a sound, nothing is urgent there
        notificationManager.createNotificationChannel(
            NotificationChannel(Repairs.CHANNEL_ID, getString(R.string.repair_channel), NotificationManager.IMPORTANCE_LOW)
        )
        notificationManager.createNotificationChannel(
            NotificationChannel(
                "sleep_detection",
                getString(R.string.sleep_detection),
                NotificationManager.IMPORTANCE_LOW
            )
        )

        val notificationSettingsIntent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            putExtra(Settings.EXTRA_CHANNEL_ID, "foreground_service_status")
        }

        val pendingIntentNotifDisable = PendingIntent.getActivity(
            this,
            0,
            notificationSettingsIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, "foreground_service_status")
            .setSmallIcon(R.drawable.ic_airpods).setContentTitle(getString(R.string.service_running))
            .setContentText(getString(R.string.foreground_notification_description))
            .setContentIntent(pendingIntentNotifDisable).setCategory(Notification.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW).setOngoing(true).build()

        try {
            startForeground(1, notification)
            isInForeground = true
        } catch (e: IllegalStateException) {
            // it goes on for as long as the other app needs it
            Log.w(TAG, "not allowed to stay in the background yet", e)
        } catch (e: SecurityException) {
            // Without the permission to use Bluetooth, there's nothing to do. Android would close the app if this stayed
            Log.e(TAG, "couldn't start", e)
            stopSelf()
        }
    }

    fun updateWidgets() {
        // TODO: Room
        val widgetMobileBatteryEnabled = getSharedPreferences(
            "settings",
            MODE_PRIVATE
        ).getBoolean("show_phone_battery_in_widget", false)

        // TODO: device-specific widgets
        val device =
            devices.value.values.firstOrNull { it is AppleDevice && it.state.value.battery.any { it.level > 0 } } as? AppleDevice

        Log.d(TAG, "picked device: ${device?.macAddress?.toRedactedString()} for widget update")

        fun levelOf(component: BatteryComponent) =
            device?.state?.value?.battery?.find { it.component == component }?.let {
                BatteryWidgetLevel(
                    level = it.level,
                    isCharging = it.status == BatteryStatus.CHARGING || it.status == BatteryStatus.OPTIMIZED_CHARGING
                )
            }

        BatteryWidget.update(
            context = this,
            content = BatteryWidgetContent(
                left = levelOf(BatteryComponent.LEFT),
                right = levelOf(BatteryComponent.RIGHT),
                case = levelOf(BatteryComponent.CASE),
                phone = if (widgetMobileBatteryEnabled) {
                    val batteryManager = getSystemService(BatteryManager::class.java)
                    BatteryWidgetLevel(
                        level = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY),
                        isCharging = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_STATUS) == BatteryManager.BATTERY_STATUS_CHARGING
                    )
                } else null
            )
        )
    }

    private fun deviceForWidget(appWidgetId: Int): Device<*, *, *>? =
        widgetConfigRepository.widgetConfigs.value.find { it.appWidgetId == appWidgetId }
            ?.let { devices.value[it.macAddress] }

    fun updateNoiseControlWidgets() {
        val appWidgetManager = AppWidgetManager.getInstance(this)

        appWidgetManager.getAppWidgetIds(ComponentName(this, NoiseControlWidget::class.java)).forEach { appWidgetId ->
            val device = (deviceForWidget(appWidgetId) ?: connectedAppleDevice) as? AppleDevice
            val controlStates = device?.state?.value?.controlStates.orEmpty()

            NoiseControlWidget.update(
                context = this,
                appWidgetManager = appWidgetManager,
                appWidgetId = appWidgetId,
                listeningMode = controlStates[ControlCommandIdentifier.LISTENING_MODE]?.getOrNull(0)?.toInt()
            )
        }
    }

    private fun onEarPresenceChanged(device: AppleDevice, old: EarPresence, new: EarPresence) {
        Log.d(TAG, "earPresence: $old -> $new")

        // new != NONE because old!=new
        if (old == EarPresence.NONE) {
            showIsland(
                device = device,
                type = IslandType.CONNECTED
            )
            Log.i(TAG, "User put in at least one component, showing island.")
        }

        if (new == EarPresence.NONE) {
            islandWindow.close()
        }

        when {
            old == EarPresence.NONE -> {
                pendingDisconnection?.cancel()
                if (!device.isAudioOutput()) {
                    Log.d(TAG, "connecting the audio of ${device.macAddress.toRedactedString()}, it's worn again")
                    device.enableAudio()
                    device.connectAudio()
                }
                if (MediaController.getMusicActive()) MediaController.userPlayedTheMedia = true
                resumeOn(device)
            }

            new == EarPresence.NONE -> {
                pendingResume?.cancel()
                if (!MediaController.isPlayingElsewhere(device.macAddress.value)) MediaController.sendPause(force = true)
                if (device.settings.value.disconnectWhenNotWearing) disconnectSoon(device)
            }

            new == EarPresence.FULL -> {
                MediaController.userPlayedTheMedia = false
                resumeOn(device)
            }

            else -> {
                pendingResume?.cancel()
                MediaController.userPlayedTheMedia = false
                if (!MediaController.isPlayingElsewhere(device.macAddress.value)) MediaController.sendPause()
            }
        }
    }

    private var pendingResume: Job? = null
    private var pendingDisconnection: Job? = null

    private fun Device<*, *, *>.isAudioOutput() =
        getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { isAudioOutput(it) }

    private fun Device<*, *, *>.isAudioOutput(output: AudioDeviceInfo) =
        output.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP && output.address.equals(macAddress.value, ignoreCase = true)

    /** Plays again what ear detection paused, but never on the speaker of the phone: connecting the audio takes a few seconds. */
    private fun resumeOn(device: Device<*, *, *>) {
        pendingResume?.cancel()
        pendingResume = serviceCoroutineScope.launch {
            if (!device.isAudioOutput()) {
                Log.d(TAG, "waiting for the audio of ${device.macAddress.toRedactedString()}")
                withTimeoutOrNull(MAX_AUDIO_CONNECTION_TIME) { awaitAudioOutput(device) } ?: return@launch
            }
            // they may have been put on to answer a call
            if (MediaController.isWaitingToResume) {
                getSystemService(AudioManager::class.java).isInCall.first { !it }
                MediaController.sendPlay()
            }
            MediaController.iPausedTheMedia = false
        }
    }

    private suspend fun awaitAudioOutput(device: Device<*, *, *>) {
        val audioManager = getSystemService(AudioManager::class.java)
        suspendCancellableCoroutine { continuation ->
            val callback = object : AudioDeviceCallback() {
                // also called right away with the ones that are already there
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                    if (addedDevices.none { device.isAudioOutput(it) }) return
                    audioManager.unregisterAudioDeviceCallback(this)
                    if (continuation.isActive) continuation.resume(Unit)
                }
            }
            continuation.invokeOnCancellation { audioManager.unregisterAudioDeviceCallback(callback) }
            audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        }
    }

    /** Not at once: connecting again takes a while, and buds are often moved around or put back right away. */
    private fun disconnectSoon(device: Device<*, *, *>) {
        pendingDisconnection?.cancel()
        pendingDisconnection = serviceCoroutineScope.launch {
            delayEvenAsleep(NOT_WEARING_DELAY)
            Log.d(TAG, "disconnecting the audio of ${device.macAddress.toRedactedString()}, it isn't worn")
            device.disableAudio()
            device.disconnectAudio()
        }
    }

    // it may still be there from before the service was restarted
    @Volatile
    private var isHeartRateAlertShown = true

    private fun updateHeartRateAlert(bpm: Int, alertThreshold: Int?) {
        val notificationManager = getSystemService(NotificationManager::class.java)

        if (alertThreshold != null && bpm > alertThreshold) {
            val notification = NotificationCompat.Builder(this, "hrm_alert")
                .setSmallIcon(R.drawable.ic_pulse_alert)
                .setContentTitle(getString(R.string.high_heart_rate))
                .setContentText(getString(R.string.high_heart_rate_notification_text, bpm))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build()

            notificationManager.notify(HRM_ALERT_NOTIFICATION_ID, notification)
            isHeartRateAlertShown = true
        } else if (isHeartRateAlertShown) {
            notificationManager.cancel(HRM_ALERT_NOTIFICATION_ID)
            isHeartRateAlertShown = false
        }
    }

    // TODO: Shizuku
    private fun setAppleBluetoothMetadata(
        @Suppress("unused") device: AppleDevice
    ) {
        /* val macAddress = device.macAddress.value
        val metadata = device.metadata.value
        val spec = AirPodsSpecs.getSpec(metadata.model)

        shizuku.setMetadata(
            macAddress,
            BluetoothMetadata.METADATA_MAIN_ICON,
            resToUri(spec.primaryImageRes).toString().toByteArray()
        )
        shizuku.setMetadata(
            macAddress, BluetoothMetadata.METADATA_MODEL_NAME, metadata.modelNumber.toByteArray()
        )
        shizuku.setMetadata(
            macAddress,
            BluetoothMetadata.METADATA_DEVICE_TYPE,
            BluetoothMetadata.DEVICE_TYPE_UNTETHERED_HEADSET.toByteArray()
        )
        spec.caseImageRes?.let {
            shizuku.setMetadata(
                macAddress,
                BluetoothMetadata.METADATA_UNTETHERED_CASE_ICON,
                resToUri(it).toString().toByteArray()
            )
        }
//        shizuku.setMetadata(
//            macAddress,
//            BluetoothMetadata.METADATA_UNTETHERED_RIGHT_ICON,
//            resToUri(spec.components.find { it.type == DeviceComponent.RIGHT }.imageRes).toString().toByteArray()
//        )
//        shizuku.setMetadata(
//            macAddress,
//            BluetoothMetadata.METADATA_UNTETHERED_LEFT_ICON,
//            resToUri(spec.components.find { it.type == DeviceComponent.LEFT }.imageRes).toString().toByteArray()
//        )
        shizuku.setMetadata(
            macAddress,
            BluetoothMetadata.METADATA_MANUFACTURER_NAME,
            metadata.manufacturer.toByteArray()
        )
        shizuku.setMetadata(
            macAddress, BluetoothMetadata.METADATA_COMPANION_APP, BuildConfig.APPLICATION_ID.toByteArray()
        )
        shizuku.setMetadata(
            macAddress,
            BluetoothMetadata.METADATA_UNTETHERED_CASE_LOW_BATTERY_THRESHOLD,
            "20".toByteArray()
        )
        shizuku.setMetadata(
            macAddress,
            BluetoothMetadata.METADATA_UNTETHERED_LEFT_LOW_BATTERY_THRESHOLD,
            "20".toByteArray()
        )
        shizuku.setMetadata(
            macAddress,
            BluetoothMetadata.METADATA_UNTETHERED_RIGHT_LOW_BATTERY_THRESHOLD,
            "20".toByteArray()
        )
        Log.d(TAG, "Metadata set for apple device ${device.macAddress.toRedactedString()}")
     */
    }
}

// TODO: move out of this file
private enum class EarPresence { NONE, PARTIAL, FULL }

private val AppleState.listeningMode: Int
    get() = controlStates[ControlCommandIdentifier.LISTENING_MODE]?.getOrNull(0)?.toInt() ?: 3

private fun AppleState.areBothBudsInCase(): Boolean {
    fun isInCase(component: DeviceComponent, batteryComponent: BatteryComponent): Boolean {
        val battery = battery.find { it.component == batteryComponent }?.status
        return componentState.find { it.component == component }?.status == ComponentStatus.IN_CASE ||
            battery == BatteryStatus.CHARGING || battery == BatteryStatus.OPTIMIZED_CHARGING
    }

    return componentState.all { it.status == ComponentStatus.IN_CASE } ||
        isInCase(DeviceComponent.LEFT, BatteryComponent.LEFT) && isInCase(DeviceComponent.RIGHT, BatteryComponent.RIGHT)
}

private fun earPresenceOf(components: Set<DeviceComponentState>): EarPresence {
    if (components.isEmpty()) return EarPresence.NONE
    val inEarCount = components.count { it.status == ComponentStatus.IN_EAR }
    return when (inEarCount) {
        0 -> EarPresence.NONE
        components.size -> EarPresence.FULL
        else -> EarPresence.PARTIAL
    }
}
