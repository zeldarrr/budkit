package me.kavishdevar.librepods.core.bluetooth.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.core.bluetooth.MacAddress
import me.kavishdevar.librepods.core.bluetooth.verifyRPA
import me.kavishdevar.librepods.core.data.apple.AccessoryState
import me.kavishdevar.librepods.core.data.apple.DeviceColor
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.Battery
import me.kavishdevar.librepods.core.devices.BatteryComponent
import me.kavishdevar.librepods.core.devices.BatterySource
import me.kavishdevar.librepods.core.devices.BatteryStatus
import me.kavishdevar.librepods.core.devices.ComponentStatus
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.core.devices.Device
import me.kavishdevar.librepods.core.devices.DeviceComponent
import me.kavishdevar.librepods.core.devices.DeviceComponentState
import me.kavishdevar.librepods.core.devices.format
import me.kavishdevar.librepods.core.devices.hasSameState
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@SuppressLint("MissingPermission")
class BLEManager(
    private val context: Context,
    private val scope: CoroutineScope,

    scanMode: Int,
    reportDelay: Long,

    private val devices: StateFlow<Map<MacAddress, Device<*, *, *>>>,

    irkMap: Map<MacAddress, ByteArray>,
    encKeyMap: Map<MacAddress, ByteArray>,

    /** For reading the advertisements. Tests have their own, see [AppleDevice]. */
    dispatcher: CoroutineDispatcher = Dispatchers.Default
) {
    companion object {
        private const val TAG = "BLEManager"
        private const val MAX_REJECTED_ADDRESSES = 1000
        private val BATTERY_TIMESTAMP_PRECISION = 10.seconds
        private val LID_TIMEOUT = 6.seconds
        private val SCAN_RETRY_DELAY = 30.seconds
        private const val MAX_KNOWN_ADDRESSES = 50
        private val MIN_TIMEOUT = 5.seconds
        private val SCREEN_OFF_DELAY = 10.seconds
        private val SLOW_SCAN_DURATION = 5.minutes
    }

    private val bluetoothAdapter: BluetoothAdapter? by lazy {
        context.getSystemService(BluetoothManager::class.java)?.adapter
    }

    // the scan callbacks are called on the main thread, but each advertisement needs several AES operations
    private val advertisementDispatcher = dispatcher.limitedParallelism(1)

    // copies, the maps received are modified by the service
    @Volatile
    private var irkMap = irkMap.toMap()
    private val encKeys = MutableStateFlow(encKeyMap.toMap())

    private val isBluetoothOn = MutableStateFlow(false)
    private val isScreenOn = MutableStateFlow(true)

    private val rpasByPublicMac = mutableMapOf<MacAddress, MutableSet<MacAddress>>()
    private val caseAddressByPublicMac = mutableMapOf<MacAddress, MutableSet<MacAddress>>()
    private val rejectedRandomMac: MutableSet<MacAddress> = ConcurrentHashMap.newKeySet()

    /** @param attempt changes to start again with the same settings */
    private data class ScanConfig(val scanMode: Int, val reportDelay: Long, val attempt: Int = 0)

    private val scanConfig = MutableStateFlow(ScanConfig(scanMode, reportDelay))
    private var scanJob: Job? = null

    // SystemClock.elapsedRealtime() timestamps
    private val lastSeenMap = ConcurrentHashMap<MacAddress, Long>()
    private val caseLastSeenMap = ConcurrentHashMap<MacAddress, Long>()
    private var connectionTimeoutJob: Job? = null

    // only used by the advertisement dispatcher
    private val lidJobs = mutableMapOf<MacAddress, Job>()

    @Volatile
    private var timeoutDuration = MIN_TIMEOUT

    /** Null while nothing is listened to: the silence is then the one of this phone. */
    @Volatile
    private var lidTimeout: Duration? = LID_TIMEOUT

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> isScreenOn.value = true
                Intent.ACTION_SCREEN_OFF -> isScreenOn.value = false
                BluetoothAdapter.ACTION_STATE_CHANGED -> isBluetoothOn.value =
                    intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR) == BluetoothAdapter.STATE_ON
            }
        }
    }

    private fun startTimeoutChecker() {
        connectionTimeoutJob = scope.launch {
            // the only state that times out
            devices.flatMapLatest { devices ->
                if (devices.isEmpty()) flowOf(false)
                else combine(devices.values.map { it.connectionState }) { states ->
                    ConnectionState.AVAILABLE in states
                }
            }.distinctUntilChanged().collectLatest { isAnyAvailable ->
                while (isAnyAvailable) {
                    delay(timeoutDuration / 2)
                    disconnectTimedOutDevices()
                }
            }
        }
    }

    private fun disconnectTimedOutDevices() {
        val currentTime = SystemClock.elapsedRealtime()

        devices.value.values.forEach { device ->
            val lastSeen = lastSeenMap[device.macAddress] ?: 0L
            if (lastSeen > 0 && currentTime - lastSeen > timeoutDuration.inWholeMilliseconds) {
                when (device) {
                    is AppleDevice -> {
                        if (device.connectionState.value == ConnectionState.AVAILABLE) {
                            Log.i(
                                TAG,
                                "Device ${device.macAddress.toRedactedString()} timed out (no packets received). setting to DISCONNECTED"
                            )
                            device.updateConnectionState(ConnectionState.DISCONNECTED)
                        }
                    }
                }
            }
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            scope.launch(advertisementDispatcher) { processScanResult(result) }
        }

        override fun onScanFailed(errorCode: Int) {
            Log.e(TAG, "scanning failed: $errorCode")
            if (errorCode == SCAN_FAILED_ALREADY_STARTED) return
            scope.launch {
                delay(SCAN_RETRY_DELAY)
                scanConfig.update { it.copy(attempt = it.attempt + 1) }
            }
        }

        override fun onBatchScanResults(results: List<ScanResult?>?) {
            if (results.isNullOrEmpty()) return
            scope.launch(advertisementDispatcher) {
                results.filterNotNull().forEach { processScanResult(it) }
            }
        }
    }

    fun start() {
        isScreenOn.value = context.getSystemService(PowerManager::class.java).isInteractive
        isBluetoothOn.value = bluetoothAdapter?.isEnabled == true
        context.registerReceiver(
            systemReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            },
            Context.RECEIVER_EXPORTED
        )

        startTimeoutChecker()
        startScanning()
    }

    fun stop() {
        context.unregisterReceiver(systemReceiver)
        connectionTimeoutJob?.cancel()
        scanJob?.cancel()
    }

    private fun startScanning() {
        scanJob = scope.launch {
            // without a key, nothing in the advertisements can be read
            val canScan = combine(isBluetoothOn, encKeys) { isBluetoothOn, encKeys -> isBluetoothOn && encKeys.isNotEmpty() }
            combine(canScan, scanConfig, scanPace().onEach(::updateLidTimeout)) { canScan, scanConfig, pace ->
                timeoutDuration = MIN_TIMEOUT + pace.reportDelay
                when {
                    !canScan || pace == ScanPace.NONE -> null
                    pace == ScanPace.FULL -> scanConfig
                    else -> scanConfig.copy(
                        scanMode = ScanSettings.SCAN_MODE_LOW_POWER, reportDelay = pace.reportDelay.inWholeMilliseconds
                    )
                }
            }.distinctUntilChanged().collectLatest { scanConfig ->
                if (scanConfig != null) scan(scanConfig)
            }
        }
    }

    /** Someone who turns the screen on wants to see how the AirPods are now. Otherwise, each result wakes up the phone. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun scanPace(): Flow<ScanPace> {
        val areAllConnected = appleDevices().flatMapLatest { appleDevices ->
            if (appleDevices.isEmpty()) flowOf(false)
            else combine(appleDevices.map { it.connectionState }) { states -> states.all { it == ConnectionState.CONNECTED } }
        }.distinctUntilChanged()
        return combine(isScreenOn, areAllConnected) { isScreenOn, areAllConnected -> isScreenOn to areAllConnected }
            .distinctUntilChanged()
            .transformLatest { (isScreenOn, areAllConnected) ->
                // the connection tells everything else, only the case speaks by itself
                if (isScreenOn) return@transformLatest emit(if (areAllConnected) ScanPace.CONNECTED else ScanPace.FULL)
                // it's often turned on again right away, and Android only lets apps start a few scans in a row
                delay(SCREEN_OFF_DELAY)
                // the connection tells everything
                if (areAllConnected) return@transformLatest emit(ScanPace.NONE)
                // they may have been left behind, or be about to be worn again
                emit(ScanPace.SLOW)
                delay(SLOW_SCAN_DURATION)
                emit(ScanPace.RARE)
            }
            .onStart { emit(ScanPace.FULL) }
            .distinctUntilChanged()
    }

    private fun updateLidTimeout(pace: ScanPace) {
        lidTimeout = if (pace == ScanPace.NONE) null else LID_TIMEOUT + pace.reportDelay
        // from now on, they have this long to say that it's still open
        scope.launch(advertisementDispatcher) {
            devices.value.values.filterIsInstance<AppleDevice>().forEach { closeLidWhenSilent(it, it.state.value.caseLidOpen == true) }
        }
    }

    private enum class ScanPace(val reportDelay: Duration) {
        FULL(Duration.ZERO), CONNECTED(2.seconds), SLOW(10.seconds), RARE(1.minutes), NONE(Duration.ZERO)
    }

    private fun appleDevices(): Flow<List<AppleDevice>> = combine(encKeys, devices) { encKeys, devices ->
        devices.values.filterIsInstance<AppleDevice>().filter { it.macAddress in encKeys }
    }.distinctUntilChanged()

    private suspend fun scan(config: ScanConfig) {
        while (!startScan(config)) delay(5.seconds)

        try {
            // the system only delivers the results every 5 seconds, unless they are asked for
            needsFastResults().distinctUntilChanged().collectLatest { needsFastResults ->
                while (needsFastResults) {
                    flushScanResults()
                    delay(config.reportDelay.milliseconds)
                }
            }
        } finally {
            stopScan()
        }
    }

    /**
     * While all the buds are worn and connected to this phone, their state comes from the connection. The
     * advertisements then only add the battery of the case, which can wait a few seconds.
     */
    private fun needsFastResults(): Flow<Boolean> {
        val areAllWorn = appleDevices().flatMapLatest { appleDevices ->
            if (appleDevices.isEmpty()) flowOf(true)
            else combine(appleDevices.map { it.isWornAndConnected() }) { flags -> flags.all { it } }
        }
        return combine(areAllWorn, isScreenOn) { areAllWorn, isScreenOn -> isScreenOn && !areAllWorn }
    }

    private fun AppleDevice.isWornAndConnected(): Flow<Boolean> = combine(connectionState, state) { connectionState, state ->
        connectionState == ConnectionState.CONNECTED &&
            state.componentState.isNotEmpty() && state.componentState.all { it.status == ComponentStatus.IN_EAR }
    }.distinctUntilChanged()

    /** Returns false when it has to be tried again later. */
    private fun startScan(config: ScanConfig): Boolean {
        val bleScanner = bluetoothAdapter?.bluetoothLeScanner
        if (bleScanner == null) {
            Log.w(TAG, "error starting BLE scanner: not available")
            return true
        }

        val scanSettings = ScanSettings.Builder()
            .setScanMode(config.scanMode)
            .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT)
            .setReportDelay(config.reportDelay)
            .build()

        val budsFilter = ScanFilter.Builder()
            .setManufacturerData(
                0x004C,
                byteArrayOf(0x07, 0x00, 0x01),
                byteArrayOf(0xFF.toByte(), 0x00, 0xFF.toByte())
            )
            .build()

        val chargingCaseFilter = ScanFilter.Builder()
            .setManufacturerData(
                0x004C,
                byteArrayOf(0x07, 0x00, 0x06),
                byteArrayOf(0xFF.toByte(), 0x00, 0xFF.toByte())
            )
            .build()

        try {
            bleScanner.startScan(listOf(budsFilter, chargingCaseFilter), scanSettings, scanCallback)
            Log.i(TAG, "started BLE scan: mode=${config.scanMode}, delay=${config.reportDelay}")
        } catch (e: Exception) {
            if (e.message?.contains("too frequently") == true) return false
            Log.e(TAG, "error starting BLE scan", e)
        }
        return true
    }

    private fun flushScanResults() {
        try {
            bluetoothAdapter?.bluetoothLeScanner?.flushPendingScanResults(scanCallback)
        } catch (e: Exception) {
            Log.e(TAG, "error flushing pending scan results", e)
        }
    }

    private fun stopScan() {
        val bleScanner = bluetoothAdapter?.bluetoothLeScanner ?: return
        try {
            bleScanner.stopScan(scanCallback)
            Log.i(TAG, "stopped BLE scan")
        } catch (e: Exception) {
            Log.e(TAG, "error stopping BLE scan", e)
        }
    }

    fun updateIrkMap(irkMap: Map<MacAddress, ByteArray>) {
        this.irkMap = irkMap.toMap()
        rejectedRandomMac.clear()
    }

    fun updateEncKeyMap(encKeyMap: Map<MacAddress, ByteArray>) {
        encKeys.value = encKeyMap.toMap()
        rejectedRandomMac.clear()
    }

    fun updateScanMode(scanMode: Int) = scanConfig.update { it.copy(scanMode = scanMode) }

    fun updateReportDelay(reportDelay: Long) = scanConfig.update { it.copy(reportDelay = reportDelay) }

    private fun processScanResult(result: ScanResult) {
        val macAddress = MacAddress(result.device.address)

        if (rejectedRandomMac.contains(macAddress)) return

        val manufacturerData = result.scanRecord?.getManufacturerSpecificData(0x004C)?: return


        if (handleAppleCaseAdvertisement(macAddress, manufacturerData)) {
            return
        }

        val deviceMac = resolveDeviceMac(macAddress)
        if (deviceMac != null) {
            (devices.value[deviceMac] as? AppleDevice)?.updateSignal(result.rssi)
            handleResolvedAppleBudsAdvertisement(deviceMac, manufacturerData)
            return
        }

        reject(macAddress)
    }

    // the addresses of other people's devices change every few minutes
    private fun reject(macAddress: MacAddress) {
        if (rejectedRandomMac.size >= MAX_REJECTED_ADDRESSES) rejectedRandomMac.clear()
        rejectedRandomMac.add(macAddress)
    }

    /**
     * Keeps the entries of [previous] that say the same thing, so that repeated advertisements don't count as a change
     * of the state and wake up everything that observes it.
     */
    private fun Set<Battery>.reuseUnchanged(previous: Set<Battery>): List<Battery> = map { battery ->
        previous.find {
            it.component == battery.component && it.level == battery.level && it.status == battery.status &&
                battery.timestamp - it.timestamp in 0..BATTERY_TIMESTAMP_PRECISION.inWholeMilliseconds
        } ?: battery
    }

    // from the state at the time of the change: the connection can give newer levels in the meantime
    private fun Set<Battery>.updatedWith(batteries: Set<Battery>): Set<Battery> {
        val updates = batteries.reuseUnchanged(this).associateBy { it.component }
        return (filterNot { it.component in updates } + updates.values).toSet()
    }

    private fun resolveDeviceMac(bleMac: MacAddress): MacAddress? {
        val devices = devices.value
        var deviceMac: MacAddress? = devices[bleMac]?.macAddress

        if (deviceMac == null) {
            rpasByPublicMac.forEach { (address, addresses) ->
                if (addresses.contains(bleMac)) deviceMac = address
            }
        }

        if (deviceMac == null) {
            irkMap.forEach { (macAddress, irk) ->
                if (verifyRPA(bleMac.value, irk)) {
                    Log.i(TAG, "new RPA verified for device ${macAddress.toRedactedString()}")
                    deviceMac = macAddress
                    val addresses = rpasByPublicMac.getOrPut(macAddress) { mutableSetOf() }
                    // they get a new one every few minutes
                    if (addresses.size >= MAX_KNOWN_ADDRESSES) addresses.clear()
                    addresses.add(bleMac)
                }
            }
        }

        if (deviceMac == null) {
            reject(bleMac)
        }

        return devices[deviceMac]?.macAddress
    }

    @Suppress("unused", "UnusedVariable")
    private fun handleResolvedAppleBudsAdvertisement(
        publicMac: MacAddress,
        data: ByteArray
    ) {
        // the header, the state of the buds, and 16 encrypted bytes
        if (data.size < 27) return
        lastSeenMap[publicMac] = SystemClock.elapsedRealtime()
        val encrypted = data.copyOfRange(data.size - 16, data.size)

        val plaintext = try {
            @SuppressLint("GetInstance")
            val cipher = Cipher.getInstance("AES/ECB/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(encKeys.value[publicMac], "AES"))
            cipher.doFinal(encrypted)
        } catch (_: Exception) {
            Log.e(TAG, "error decrypting data for device ${publicMac.toRedactedString()}")
            return
        }

        if (plaintext == null) {
            Log.e(TAG, "decrypted data is null for device ${publicMac.toRedactedString()}")
        }

        val paired = data[2].toInt() == 1
        val modelId = ((data[3].toInt() and 0xFF) shl 8) or (data[4].toInt() and 0xFF)

        val status = data[5].toInt() and 0xFF
        val lid = data[8].toInt() and 0xFF
        val color = DeviceColor.fromProximity(data[9])
        val state = AccessoryState.fromProximity(data[10])

        val placement = BudsPlacement(status = status, lid = lid)
        val primaryLeft = placement.isPrimaryLeft
        val isLeftInEar = placement.isLeftInEar
        val isRightInEar = placement.isRightInEar

        val isFlipped = !primaryLeft

        val leftByteIndex = if (isFlipped) 2 else 1
        val rightByteIndex = if (isFlipped) 1 else 2

        val batteries = buildSet {
            for ((component, index) in listOf(
                BatteryComponent.CASE to 3,
                BatteryComponent.LEFT to leftByteIndex,
                BatteryComponent.RIGHT to rightByteIndex
            )) {
                val raw = plaintext[index].toInt() and 0xFF
                // also what a key that isn't the right one anymore gives
                if (raw and 0x7F > 100) continue
                val charging = raw and 0x80 != 0
                add(
                    Battery(
                        component = component,
                        level = raw and 0x7F,
                        status = if (charging) BatteryStatus.CHARGING else BatteryStatus.NOT_CHARGING,
                        source = BatterySource.BUDS_ADVERT,
                        timestamp = System.currentTimeMillis()
                    )
                )
            }
        }

        // a bud that is full doesn't charge anymore, so the battery alone doesn't tell whether it's in the case
        val isLeftInCase = placement.isLeftInCase
        val isRightInCase = placement.isRightInCase
        val lidOpen = placement.isLidOpen

        val device = (devices.value[publicMac] as? AppleDevice)

        if (device != null) {
            val previousState = device.state.value

            val budInCase = batteries.find { it.component == BatteryComponent.LEFT }?.status != BatteryStatus.CHARGING ||
                    batteries.find { it.component == BatteryComponent.LEFT }?.status != BatteryStatus.OPTIMIZED_CHARGING ||
                    batteries.find { it.component == BatteryComponent.RIGHT }?.status != BatteryStatus.CHARGING ||
                    batteries.find { it.component == BatteryComponent.RIGHT }?.status != BatteryStatus.OPTIMIZED_CHARGING

            device.updateState { state -> state.copy(battery = state.battery.updatedWith(batteries)) }

            if (!previousState.battery.hasSameState(device.state.value.battery)) {
                Log.d(
                    TAG,
                    "battery changed for ${device.macAddress.toRedactedString()}: ${device.state.value.battery.format()}"
                )
            }

            if ((previousState.primaryComponent != if (primaryLeft) DeviceComponent.LEFT else DeviceComponent.RIGHT) && !budInCase) {
                device.updateState { state ->
                    state.copy(
                        primaryComponent = if (primaryLeft) DeviceComponent.LEFT else DeviceComponent.RIGHT
                    )
                }
                Log.d(TAG, "primary component changed for ${device.macAddress.toRedactedString()}: ${if (primaryLeft) DeviceComponent.LEFT else DeviceComponent.RIGHT}")
            }

            if (previousState.state != state) {
                device.updateState { appleState ->
                    appleState.copy(
                        state = state
                    )
                }
                Log.d(TAG, "state changed for ${device.macAddress.toRedactedString()}: $state")
            }


            if (device.metadata.value.color != color) {
                device.updateMetadata {
                    it.copy(
                        color = color
                    )
                }
            }

            if (device.connectionState.value == ConnectionState.DISCONNECTED) {
                device.updateConnectionState(ConnectionState.AVAILABLE)
            }

            if (device.connectionState.value != ConnectionState.CONNECTED) {
                device.updateState {
                    it.copy(
                        componentState = setOf(
                            DeviceComponentState(
                                component = DeviceComponent.LEFT,
                                status = if (isLeftInEar) ComponentStatus.IN_EAR else if (isLeftInCase) ComponentStatus.IN_CASE else ComponentStatus.OUT_OF_EAR
                            ),
                            DeviceComponentState(
                                component = DeviceComponent.RIGHT,
                                status = if (isRightInEar) ComponentStatus.IN_EAR else if (isRightInCase) ComponentStatus.IN_CASE else ComponentStatus.OUT_OF_EAR
                            )
                        )
                    )
                }
            }

            // last, those who wait for this also look at where the buds are
            if (previousState.caseLidOpen != lidOpen) {
                Log.i(TAG, "case lid of ${device.macAddress.toRedactedString()}: ${if (lidOpen) "open" else "closed"} " +
                    "(status=${status.toString(2)}, lid=${lid.toString(2)}, in case: left=$isLeftInCase right=$isRightInCase)")
                device.updateState { it.copy(caseLidOpen = lidOpen) }
            }
            closeLidWhenSilent(device, lidOpen)
        } else {
            Log.w(
                TAG,
                "that's weird! (device is not apple but has magic keys?)"
            )
            Log.d(
                TAG,
                "received advertisement from ${publicMac.toRedactedString()}: " +
                    "lidOpen=$lidOpen, state=${if (state == AccessoryState.Unknown) data[10].toHexString() else state}, " +
                    "isLeftInEar=$isLeftInEar, isRightInEar=$isRightInEar" + ", batteries=$batteries"
            )
        }
    }

    /**
     * The buds go silent soon after the lid is closed: what they say about it is easily missed, and then opening it again
     * wouldn't be a change.
     */
    private fun closeLidWhenSilent(device: AppleDevice, isOpen: Boolean) {
        lidJobs.remove(device.macAddress)?.cancel()
        val timeout = lidTimeout
        if (!isOpen || timeout == null) return
        lidJobs[device.macAddress] = scope.launch(advertisementDispatcher) {
            delay(timeout)
            Log.i(TAG, "case lid of ${device.macAddress.toRedactedString()}: nothing heard anymore, closed")
            device.updateState { it.copy(caseLidOpen = false) }
        }
    }

    private fun handleAppleCaseAdvertisement(caseMac: MacAddress, data: ByteArray): Boolean {
        var offset = 0
        while (offset + 2 <= data.size) {
            val kind = data[offset].toInt() and 0xFF
            val rawLength = data[offset + 1].toInt() and 0xFF
            val length = rawLength and 0x1F
            val payloadStart = offset + 2
            val payloadEnd = payloadStart + length

            if (payloadEnd > data.size) break

            if (kind == 0x07 && length >= 17 && data[payloadStart] == 0x06.toByte()) {
                val encrypted = data.copyOfRange(payloadStart + 1, payloadStart + 17)

                for ((publicMac, key) in encKeys.value) {
                    val plaintext = try {
                        @SuppressLint("GetInstance")
                        val cipher = Cipher.getInstance("AES/ECB/NoPadding")
                        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"))
                        cipher.doFinal(encrypted)
                    } catch (_: Exception) {
                        continue
                    }

                    if (!isValidCasePlaintext(plaintext)) continue

                    val oldCaseMac = caseAddressByPublicMac[publicMac]?.firstOrNull()
                    if (oldCaseMac != caseMac) {
                        caseAddressByPublicMac[publicMac] = mutableSetOf(caseMac)
                        if (oldCaseMac != null) {
                            caseAddressByPublicMac[publicMac]?.add(oldCaseMac)
                        }
                    }

                    rejectedRandomMac.remove(caseMac)
                    caseLastSeenMap[publicMac] = SystemClock.elapsedRealtime()

                    val batteries = buildSet {
                        for ((component, index) in listOf(
                            BatteryComponent.CASE to 3,
                            BatteryComponent.LEFT to 4,
                            BatteryComponent.RIGHT to 5
                        )) {
                            val raw = plaintext[index].toInt() and 0xFF
                            if (raw == 0xFF) continue
                            val charging = raw and 0x80 != 0
                            add(
                                Battery(
                                    component,
                                    raw and 0x7F,
                                    if (charging) BatteryStatus.CHARGING else BatteryStatus.NOT_CHARGING,
                                    BatterySource.CASE_ADVERT,
                                    System.currentTimeMillis()
                                )
                            )
                        }
                    }

                    if (batteries.isNotEmpty()) {
                        val device = (devices.value[publicMac] as? AppleDevice) ?: continue
                        val previousState = device.state.value

                        device.updateState { state -> state.copy(battery = state.battery.updatedWith(batteries)) }

                        if (!previousState.battery.hasSameState(device.state.value.battery)) {
                            Log.d(
                                TAG,
                                "battery changed for ${device.macAddress.toRedactedString()} from case: ${device.state.value.battery.format()}"
                            )
                        }
                    }

                    return true
                }
            }
            offset = payloadEnd
        }
        return false
    }

    private fun isValidCasePlaintext(pt: ByteArray): Boolean {
        if (pt.size != 16) return false
        if (pt[1] != 0x20.toByte() || pt[15] != 0.toByte()) return false
        return (3..5).all { index ->
            val battery = pt[index].toInt() and 0xFF
            battery == 0xFF || (battery and 0x7F) <= 100
        }
    }

    // without the keys, advertisements can't be told apart from those of other people's devices
    fun canDetect(macAddress: MacAddress): Boolean =
        bluetoothAdapter?.isEnabled == true && macAddress in irkMap && macAddress in encKeys.value

    // includes the case, which advertises separately. timestamp is from SystemClock.elapsedRealtime()
    fun lastSeen(macAddress: MacAddress): Long? =
        listOfNotNull(lastSeenMap[macAddress], caseLastSeenMap[macAddress]).maxOrNull()

    fun getCandidateDevicesForProxConnect(): List<Pair<AppleDevice, AccessoryState>> {
        val now = SystemClock.elapsedRealtime()
        return devices.value.values
            .filterIsInstance<AppleDevice>()
            .mapNotNull { device ->
                val lastSeen = lastSeenMap[device.macAddress] ?: return@mapNotNull null
                val accState = device.state.value.state

                val isFresh = (now - lastSeen) <= timeoutDuration.inWholeMilliseconds
                val isNotConnectedLocally = device.connectionState.value != ConnectionState.CONNECTED &&
                    device.connectionState.value != ConnectionState.CONNECTING
                val hasBudInEar = device.state.value.componentState.any { it.status == ComponentStatus.IN_EAR }

                if (isFresh && isNotConnectedLocally && hasBudInEar) {
                    device to accState
                } else {
                    null
                }
            }
    }
}
