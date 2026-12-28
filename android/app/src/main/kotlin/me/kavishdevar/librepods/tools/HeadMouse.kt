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

package me.kavishdevar.librepods.tools

import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import me.kavishdevar.librepods.R
import me.kavishdevar.librepods.appfunctions.AppPage
import me.kavishdevar.librepods.core.bluetooth.MacAddress
import me.kavishdevar.librepods.core.data.StemPressType
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.utils.HeadTracking
import me.kavishdevar.librepods.utils.HeadPose
import me.kavishdevar.librepods.utils.HeadPoseTracker
import kotlin.math.PI
import kotlin.math.asin
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val TAG = "HeadMouse"

/**
 * Moves the pointer of a computer with the head. The phone presents itself as a Bluetooth mouse, so there's nothing to
 * install on the computer.
 *
 * @param host has to be paired with the phone
 */
@SuppressLint("MissingPermission") // the app can't do anything without it
class HeadMouse(private val device: AppleDevice, private val host: BluetoothDevice) : Tool {
    enum class State {
        CONNECTING,
        ACTIVE,
        PAUSED,

        /** This phone can't be a mouse. */
        UNSUPPORTED,

        /** The computer didn't accept it. */
        REFUSED
    }

    override val title = R.string.head_mouse
    override val serviceType = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
    override val page = AppPage.HEAD_MOUSE
    override val macAddress: MacAddress get() = device.macAddress

    private val _state = MutableStateFlow(State.CONNECTING)
    val state = _state.asStateFlow()

    private val pointer = HeadPointer()

    private var profile: BluetoothHidDevice? = null

    /** The state of the connection with [host]. */
    private val connection = MutableStateFlow(BluetoothProfile.STATE_DISCONNECTED)
    private val isRegistered = MutableStateFlow(false)

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            Log.i(TAG, "registered: $registered")
            isRegistered.value = registered
        }

        override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
            Log.i(TAG, "connection state: $state")
            if (device == host) connection.value = state
        }

        override fun onGetReport(device: BluetoothDevice?, type: Byte, id: Byte, bufferSize: Int) {
            profile?.replyReport(device, type, id, MouseReport.of(0))
        }
    }

    override suspend fun run(context: Context, describe: (String) -> Unit) {
        val adapter = context.getSystemService(BluetoothManager::class.java).adapter
        val hid = adapter.proxy(context, BluetoothProfile.HID_DEVICE) { isRegistered.value = false } as? BluetoothHidDevice
        if (hid == null) {
            _state.value = State.UNSUPPORTED
            return stayOnError()
        }
        // the user may have chosen to hear the phone there
        val a2dp = adapter.proxy(context, BluetoothProfile.A2DP)?.takeIf { it.getConnectionState(host) != BluetoothProfile.STATE_CONNECTED }
        profile = hid

        try {
            val settings = BluetoothHidDeviceAppSdpSettings(
                "BudKit", "Mouse", "BudKit", BluetoothHidDevice.SUBCLASS1_MOUSE, MouseReport.DESCRIPTOR
            )
            hid.registerApp(settings, null, null, context.mainExecutor, callback)
            if (withTimeoutOrNull(5.seconds) { isRegistered.first { it } } == null) {
                _state.value = State.UNSUPPORTED
                return stayOnError()
            }

            // Without it, when Bluetooth is turned off for example, there's nothing left to move
            whileRegistered {
                if (a2dp != null) launch { keepSoundHere(context, a2dp) }
                launch { stayConnected(hid) }
                launch { device.keepReportingHead(20.milliseconds) }
                launch { device.settings.map { it.headMouseSpeed }.collect { pointer.speed = it } }
                launch { listen() }
                launch { move(hid) }
                launch {
                    state.collectLatest { state ->
                        describe(
                            context.getString(
                                when (state) {
                                    State.CONNECTING -> R.string.head_mouse_connecting
                                    State.ACTIVE -> R.string.head_mouse_active
                                    State.PAUSED -> R.string.head_mouse_paused
                                    State.UNSUPPORTED -> R.string.head_mouse_unsupported
                                    State.REFUSED -> R.string.head_mouse_refused
                                }
                            )
                        )
                    }
                }
            }
        } finally {
            hid.sendReport(host, MouseReport.ID, MouseReport.of(0))
            hid.disconnect(host)
            hid.unregisterApp()
            adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid)
            if (a2dp != null) adapter.closeProfileProxy(BluetoothProfile.A2DP, a2dp)
        }
    }

    private suspend fun whileRegistered(block: suspend CoroutineScope.() -> Unit) = coroutineScope {
        val work = launch(block = block)
        isRegistered.first { !it }
        Log.i(TAG, "the phone isn't a mouse anymore")
        work.cancel()
    }

    private suspend fun BluetoothAdapter.proxy(context: Context, profile: Int, onLost: () -> Unit = {}): BluetoothProfile? {
        val proxy = CompletableDeferred<BluetoothProfile>()
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, service: BluetoothProfile) {
                proxy.complete(service)
            }

            override fun onServiceDisconnected(profile: Int) = onLost()
        }
        if (!getProfileProxy(context, listener, profile)) return null
        return withTimeoutOrNull(5.seconds) { proxy.await() }
    }

    /**
     * Linux computers also play the sound of phones, and connect for that as soon as the mouse does. The phone then stops
     * playing in the AirPods.
     */
    private suspend fun keepSoundHere(context: Context, a2dp: BluetoothProfile) {
        callbackFlow {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    if (device == host) trySend(intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1))
                }
            }
            context.registerReceiver(
                receiver, IntentFilter(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED), Context.RECEIVER_EXPORTED
            )
            awaitClose { context.unregisterReceiver(receiver) }
        }.filter { it == BluetoothProfile.STATE_CONNECTED }.collect {
            try {
                val isDone = a2dp.javaClass.getMethod("disconnect", BluetoothDevice::class.java).invoke(a2dp, host)
                Log.i(TAG, "the computer wanted to play the sound of the phone, disconnected: $isDone")
            } catch (e: ReflectiveOperationException) {
                Log.w(TAG, "couldn't keep the sound", e)
            }
        }
    }

    /** So that the page can tell what happened. */
    private suspend fun stayOnError() = delay(15.seconds)

    private suspend fun stayConnected(hid: BluetoothHidDevice) {
        var failures = 0
        while (true) {
            _state.value = State.CONNECTING
            // the computer can also be the one that connects
            if (connection.value != BluetoothProfile.STATE_CONNECTED) hid.connect(host)
            val isConnected = withTimeoutOrNull(8.seconds) { connection.first { it == BluetoothProfile.STATE_CONNECTED } } != null
            if (isConnected) {
                failures = 0
                pointer.reset()
                _state.value = State.ACTIVE
                connection.first { it != BluetoothProfile.STATE_CONNECTED }
            } else if (++failures >= 2) {
                _state.value = State.REFUSED
                connection.first { it == BluetoothProfile.STATE_CONNECTED }
            }
            delay(1.seconds)
        }
    }

    private suspend fun listen() {
        val head = HeadPoseTracker()
        var lastTime = 0UL
        HeadTracking.motionReport.filterNotNull().collect { report ->
            val elapsed = (report.sensorTimestampUs - lastTime).toLong() / 1e6f
            lastTime = report.sensorTimestampUs
            // there was a pause, nobody knows what happened in between
            if (elapsed !in 0.001f..0.15f || state.value != State.ACTIVE) return@collect
            val pose = head.update(report) ?: return@collect
            val rates = report.headRotationRate()
            pointer.add(up = rates[0], left = rates[2], tilt = tiltToTheRight(pose), elapsed = elapsed)
        }
    }

    private suspend fun move(hid: BluetoothHidDevice) {
        while (true) {
            state.first { it == State.ACTIVE }
            val (right, down, wheel) = pointer.take()
            if (right != 0 || down != 0 || wheel != 0) {
                hid.sendReport(host, MouseReport.ID, MouseReport.of(buttons, right, down, wheel))
            }
            delay(10)
        }
    }

    @Volatile
    private var buttons = 0

    /** @param button one of those of [MouseReport] */
    fun press(button: Int, isDown: Boolean) {
        buttons = if (isDown) buttons or button else buttons and button.inv()
        profile?.sendReport(host, MouseReport.ID, MouseReport.of(buttons))
    }

    suspend fun click(button: Int) {
        press(button, isDown = true)
        delay(60)
        press(button, isDown = false)
    }

    fun togglePause() {
        when (_state.value) {
            State.ACTIVE -> _state.value = State.PAUSED
            State.PAUSED -> {
                pointer.reset()
                _state.value = State.ACTIVE
            }
            else -> {}
        }
    }

    override val stemPresses = setOf(StemPressType.SINGLE_PRESS, StemPressType.DOUBLE_PRESS, StemPressType.LONG_PRESS)

    override suspend fun onStemPress(type: StemPressType) {
        when (type) {
            StemPressType.SINGLE_PRESS -> if (state.value == State.ACTIVE) click(MouseReport.LEFT)
            StemPressType.DOUBLE_PRESS -> if (state.value == State.ACTIVE) click(MouseReport.RIGHT)
            StemPressType.LONG_PRESS -> togglePause()
            StemPressType.TRIPLE_PRESS -> {}
        }
    }

    companion object {
        /** The one that is running, if any. */
        val current = ToolService.current.map { it as? HeadMouse }

        fun hosts(context: Context): List<BluetoothDevice> =
            context.getSystemService(BluetoothManager::class.java).adapter?.bondedDevices.orEmpty()
                .filter { it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.COMPUTER }
                .sortedBy { it.alias ?: it.name }

        /** How much the head leans to the right, in degrees. @param pose see [HeadPose.convert] */
        internal fun tiltToTheRight(pose: FloatArray): Float {
            val angle = HeadPose.angle(pose)
            if (angle < 1e-6f) return 0f
            val scale = kotlin.math.sin(angle / 2) / angle
            val w = kotlin.math.cos(angle / 2)
            val (x, y, z) = pose.map { it * scale }
            // how high the right ear is
            val height = 2 * (x * z - w * y)
            return -asin(height.coerceIn(-1f, 1f)) * 180 / PI.toFloat()
        }
    }
}
