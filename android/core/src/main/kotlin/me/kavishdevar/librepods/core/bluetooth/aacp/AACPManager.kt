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

package me.kavishdevar.librepods.core.bluetooth.aacp

import android.bluetooth.BluetoothSocket
import android.os.ParcelUuid
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import me.kavishdevar.librepods.core.bluetooth.aacp.packet.AACPPacket
import me.kavishdevar.librepods.core.bluetooth.aacp.packet.AACPPacketType
import me.kavishdevar.librepods.core.bluetooth.aacp.packet.AudioSourcePacket
import me.kavishdevar.librepods.core.bluetooth.aacp.packet.BatteryInfoPacket
import me.kavishdevar.librepods.core.bluetooth.aacp.packet.BudRolePacket
import me.kavishdevar.librepods.core.bluetooth.aacp.packet.ConnectedDevicesPacket
import me.kavishdevar.librepods.core.bluetooth.aacp.packet.ControlCommandPacket
import me.kavishdevar.librepods.core.bluetooth.aacp.packet.CustomEqPacket
import me.kavishdevar.librepods.core.bluetooth.aacp.packet.EarDetectionResponsePacket
import me.kavishdevar.librepods.core.bluetooth.aacp.packet.InformationPacket
import me.kavishdevar.librepods.core.bluetooth.aacp.packet.MagicKeyResponsePacket
import me.kavishdevar.librepods.core.bluetooth.aacp.packet.RTBuddyPacket
import me.kavishdevar.librepods.core.bluetooth.aacp.packet.RenamePacket
import me.kavishdevar.librepods.core.bluetooth.aacp.packet.StemPressPacket
import me.kavishdevar.librepods.core.bluetooth.aacp.rtbuddy.proto.SensorDataWX
import me.kavishdevar.librepods.core.bluetooth.aacp.rtbuddy.proto.SensorServiceType
import me.kavishdevar.librepods.core.bluetooth.aacp.types.AppleEvent
import me.kavishdevar.librepods.core.bluetooth.aacp.types.Capability
import me.kavishdevar.librepods.core.bluetooth.aacp.types.CapabilityEntry
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ConnectOpcode
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommand
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.bluetooth.aacp.types.CustomEq
import me.kavishdevar.librepods.core.bluetooth.aacp.types.MagicKeyType
import me.kavishdevar.librepods.core.bluetooth.aacp.types.MessageOpcode
import me.kavishdevar.librepods.core.bluetooth.aacp.types.RTBuddyDescriptor
import me.kavishdevar.librepods.core.bluetooth.aacp.types.SensorDataWxBuddyPayload
import me.kavishdevar.librepods.core.bluetooth.aacp.types.isAsleep
import me.kavishdevar.librepods.core.data.apple.BuddyState
import me.kavishdevar.librepods.core.data.audio.MicrophoneFrame
import me.kavishdevar.librepods.core.data.audio.MicrophoneState
import me.kavishdevar.librepods.core.data.heartrate.HeartRateSample
import me.kavishdevar.librepods.core.data.recording.RecordingState
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.BatterySource
import me.kavishdevar.librepods.core.devices.BatteryStatus
import me.kavishdevar.librepods.core.devices.DeviceComponent
import me.kavishdevar.librepods.core.utils.redactMac
import me.kavishdevar.librepods.core.utils.HeadTracking
import me.kavishdevar.librepods.core.utils.debugLog
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class AACPManager(private val device: AppleDevice, private val dispatcher: CoroutineDispatcher) {
    private val macParts = device.macAddress.value.split(":")
    private val TAG = "AACPManager[${macParts[0]}:${macParts[1]}:${macParts[2]}]"

    @Volatile
    private var socket: BluetoothSocket? = null

    /** False as soon as AirPods or Android closed the connection, unlike [BluetoothSocket.isConnected]. */
    val isConnected: Boolean
        get() = socket?.isConnected == true

    private val rtBuddyManager = RTBuddyManager(::sendPacket)

    private val connectAnswers = Channel<Int>(Channel.CONFLATED)
    private val hasReceivedData = MutableStateFlow(false)

    @Volatile
    private var initialization: Job? = null

    private val _announcedControls = ConcurrentHashMap.newKeySet<ControlCommandIdentifier>()

    /** What AirPods said during this connection. The state can also have what was saved from an earlier one. */
    val announcedControls: Set<ControlCommandIdentifier>
        get() = _announcedControls

    /**
     * AirPods sometimes ignore or refuse this while they are waking up, and then never send anything, although they are
     * connected. So it's only over once they do.
     */
    private suspend fun initialize(socket: BluetoothSocket) {
        repeat(MAX_INIT_ATTEMPTS) { attempt ->
            if (this.socket !== socket) return
            Log.i(TAG, "initializing connection, attempt ${attempt + 1}")

            connectService4()
            val status = withTimeoutOrNull(CONNECT_ANSWER_TIMEOUT) { connectAnswers.receive() }
            if (status == null) Log.w(TAG, "no answer to the connection request")
            else if (status != 0) Log.w(TAG, "connection request answered with 0x${status.toString(16)}")

            sendSourceFeatureCapabilities()
            delay(INIT_STEP_DELAY)
            sendNotificationRequest()
            delay(INIT_STEP_DELAY)
            sendCountryCode()
            delay(INIT_STEP_DELAY)
            sendRequestMagicKeys((MagicKeyType.IRK.value + MagicKeyType.ENC_KEY.value).toByte())

            if (withTimeoutOrNull(FIRST_DATA_TIMEOUT) { hasReceivedData.first { it } } != null) {
                // a disconnect may have happened in the meantime
                if (this.socket === socket) {
                    Log.i(TAG, "ready")
                    device.updateAacpReady(true)
                }
                return
            }
        }
        Log.w(TAG, "AirPods don't answer, closing the connection")
        onSocketLost(socket)
    }

    // a second caller waits, and then finds that it is already connected
    @Synchronized
    fun connect(): Boolean {
        if (isConnected) {
            Log.i(TAG, "Already connected")
            return true
        }
        val socket = try {
            device.createSocket(ParcelUuid.fromString("74ec2172-0bad-4d01-8f77-997b2be0722a"), 4097)
        } catch (e: Exception) {
            Log.e(TAG, "failed to create socket", e)
            return false
        }
        // now, so that disconnect() can interrupt it
        this.socket = socket
        hasReceivedData.value = false
        _announcedControls.clear()
        connectAnswers.tryReceive()

        // connecting doesn't always time out by itself, and the connections of the other devices wait for this one
        val watchdog = CoroutineScope(dispatcher).launch {
            delay(CONNECT_TIMEOUT)
            Log.w(TAG, "connecting takes too long, giving up")
            closeQuietly(socket)
        }
        try {
            Log.i(TAG, "connecting...")
            socket.connect()
        } catch (e: Exception) {
            Log.e(TAG, "failed to connect", e)
            closeQuietly(socket)
            if (this.socket === socket) this.socket = null
            return false
        } finally {
            watchdog.cancel()
        }
        if (this.socket !== socket || !socket.isConnected) {
            Log.i(TAG, "disconnected while connecting")
            closeQuietly(socket)
            if (this.socket === socket) this.socket = null
            return false
        }
        Log.i(TAG, "connected!")

        CoroutineScope(dispatcher).launch { receive(socket) }
        val initialization = CoroutineScope(dispatcher).launch { initialize(socket) }
        this.initialization = initialization
        // disconnect() was called before it could know about it
        if (this.socket !== socket) initialization.cancel()
        return true
    }

    private fun receive(socket: BluetoothSocket) {
        Log.i(TAG, "starting to read data...")
        val buffer = ByteArray(1024)
        while (this.socket === socket) {
            val bytesRead = try {
                socket.inputStream.read(buffer)
            } catch (e: Exception) {
                // isConnected stays true until the socket is closed on this side, and reading keeps failing
                Log.i(TAG, "Error reading data, we have probably disconnected.", e)
                break
            }
            if (bytesRead == -1) {
                Log.i(TAG, "socket closed (bytesRead = -1)")
                break
            }
            if (bytesRead == 0) continue
            try {
                processPacket(buffer.copyOfRange(0, bytesRead))
            } catch (e: Exception) {
                Log.e(TAG, "Error processing received packet", e)
            }
        }
        onSocketLost(socket)
    }

    /** The other side closed it, or it's unusable. Does nothing when it was closed by [disconnect]. */
    private fun onSocketLost(socket: BluetoothSocket) {
        if (this.socket !== socket) return
        Log.i(TAG, "connection lost")
        device.onConnectionLost()
    }

    private fun closeQuietly(socket: BluetoothSocket) {
        try {
            socket.close()
        } catch (e: Exception) {
            Log.w(TAG, "Error closing socket", e)
        }
    }

    fun sendRawPacket(data: ByteArray): Boolean {
        if (data.size < 6) return false
        val packet = AACPPacket.createUnknownPacket(
            opcode = MessageOpcode.fromByte(data[4]),
            payload = data.copyOfRange(6, data.size),
            type = AACPPacketType.fromByte(data[0]),
            service = data[2]
        )
        return sendPacket(packet)
    }

    private val sendLock = Any()

    fun sendPacket(packet: AACPPacket): Boolean {
        try {
            // some of them have addresses
            debugLog("AACPManager") { "Sending packet: ${packet.rawPacket.joinToString(" ") { "%02X".format(it) }}" }

            val socket = this.socket ?: run {
                Log.e(TAG, "Can't send packet: Socket is null")
                return false
            }

            if (socket.isConnected) {
                synchronized(sendLock) {
                    socket.outputStream?.write(packet.rawPacket)
                    socket.outputStream?.flush()
                }

                device.updateState {
                    it.copy(
                        aacpPackets = it.aacpPackets append packet
                    )
                }

                return true
            } else {
                Log.d(TAG, "Can't send packet: Socket not initialized or connected")
                return false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error sending packet: ${e.message}")
            return false
        }
    }

    @OptIn(ExperimentalStdlibApi::class)
    fun processPacket(packet: ByteArray) {
        if (packet.size >= 6 && packet[0] == AACPPacketType.CONNECT_RESPONSE.value) {
            connectAnswers.trySend((packet[4].toInt() and 0xFF) or ((packet[5].toInt() and 0xFF) shl 8))
            return
        }
        if (packet.isNotEmpty() && packet[0] == AACPPacketType.DISCONNECT.value) {
            Log.w(TAG, "AirPods ended the connection")
            socket?.let { onSocketLost(it) }
            return
        }
        if (packet.size < 4 || packet[0] != 0x04.toByte() || packet[1] != 0x00.toByte() || packet[2] != 0x04.toByte() || packet[3] != 0x00.toByte()) {
            Log.w(
                TAG, "Received packet does not start with expected header: ${
                    packet.joinToString(" ") {
                        "%02X".format(it)
                    }
                }")
            return
        }
        if (packet.size < 6) {
            Log.w(
                TAG, "Received packet too short: ${packet.joinToString(" ") { "%02X".format(it) }}"
            )
            return
        }
        hasReceivedData.value = true
//        Log.d(TAG, "received packet: ${packet.toHexString()}")
        val opcode = packet[4]
        when (MessageOpcode.fromByte(opcode)) {
            MessageOpcode.BUD_ROLE -> {
                val packet = BudRolePacket.parse(packet)

                device.updateState {
                    it.copy(
                        primaryComponent = packet.primary,
                        aacpPackets = it.aacpPackets append packet
                    )
                }
            }
            MessageOpcode.CAPABILITIES -> {
                val payload = packet.copyOfRange(6, packet.size)
                val packet = AACPPacket.createUnknownPacket(
                    opcode = MessageOpcode.CAPABILITIES,
                    payload = payload
                )

                val capabilities = parseCapabilitiesResponse(packet.rawPacket)

                device.updateState { state ->
                    state.copy(
                        capabilities = if (capabilities hasSameContentAs state.capabilities) state.capabilities else capabilities,
                        aacpPackets = state.aacpPackets append packet
                    )
                }
            }

            MessageOpcode.BATTERY_INFO -> {
                val batteryPacket = BatteryInfoPacket.parse(packet)
                val cacheDisconnectedComponentBattery =
                    device.settings.value.cacheDisconnectedComponentBattery

                device.updateState { state ->
                    val previous = state.battery.associateBy { it.component }

                    val updates = batteryPacket.batteries.associate { battery ->
                        val existing = previous[battery.component]

                        battery.component to if (
                            cacheDisconnectedComponentBattery &&
                            battery.status == BatteryStatus.DISCONNECTED &&
                            existing != null &&
                            battery.source == BatterySource.AACP
                        ) {
                            battery.copy(level = existing.level)
                        } else {
                            battery
                        }
                    }

                    val merged = if (cacheDisconnectedComponentBattery) {
                        (state.battery.filterNot { it.component in updates } + updates.values).toSet()
                    } else {
                        updates.values.toSet()
                    }

                    state.copy(
                        battery = merged,
                        aacpPackets = state.aacpPackets append batteryPacket
                    )
                }
            }

            MessageOpcode.CONTROL_COMMAND -> {
                val controlCommandPacket = ControlCommandPacket.parse(packet)
                val controlCommand = controlCommandPacket.controlCommand

                Log.i(TAG, "Received control command: ${controlCommand.identifier}, value: ${controlCommand.value.toHexString()}")

                _announcedControls += controlCommand.identifier

                if (listeningModeRequest.isOutdated(controlCommand)) {
                    Log.d(TAG, "the mode is still the one from before the change")
                } else device.updateState {
                    it.copy(
                        controlStates = it.controlStates.with(controlCommand.identifier, controlCommand.value)
                    )
                }

                if (controlCommand.identifier == ControlCommandIdentifier.OWNS_CONNECTION) {
                    val owns = controlCommand.value[0] == 0x01.toByte()
                    device.updateState {
                        it.copy(
                            owns = owns
                        )
                    }
                    Log.i(TAG, "Owns connection: $owns")
                }

                device.updateState {
                    it.copy(
                        aacpPackets = it.aacpPackets append controlCommandPacket
                    )
                }
            }

            MessageOpcode.EAR_DETECTION -> {
                val earDetectionResponsePacket = EarDetectionResponsePacket.parse(packet, device.state.value.primaryComponent == DeviceComponent.LEFT)

                device.updateState {
                    it.copy(
                        componentState = earDetectionResponsePacket.componentStates,
                        aacpPackets = it.aacpPackets append earDetectionResponsePacket
                    )
                }
            }

            MessageOpcode.CONVERSATION_AWARENESS -> {
                val payload = packet.copyOfRange(6, packet.size)
                val packet = AACPPacket.createUnknownPacket(
                    opcode = MessageOpcode.CONVERSATION_AWARENESS,
                    payload = packet.copyOfRange(6, packet.size)
                )
                device.updateState {
                    it.copy(
                        conversationAwarenessState = payload.getOrElse(3, {0}).toInt(),
                        aacpPackets = it.aacpPackets append packet
                    )
                }
            }

            MessageOpcode.BUDDY_COMMAND -> {
                val packet = RTBuddyPacket.parse(packet)

                val rtBuddyPayload = packet.rtBuddyPayload

                rtBuddyManager.handlePacket(packet)

                when (rtBuddyPayload.descriptor) {
                    RTBuddyDescriptor.SENSOR_DATA_WX -> {
                        val sensorDataWxBuddyPayload = rtBuddyPayload as SensorDataWxBuddyPayload
                        val data = sensorDataWxBuddyPayload.data

                        handleSensorData(data)
                    } else -> {
                        Log.d(TAG, "Unhandled descriptor: ${rtBuddyPayload.descriptor}")
                    }
                }

//                device.updateState {
//                    it.copy(
//                        aacpPackets = it.aacpPackets + packet
//                    )
//                }
            }

            MessageOpcode.MAGIC_KEYS_RESPONSE -> {
                val packet = MagicKeyResponsePacket.parse(packet)

                device.updateState { state ->
                    // an answer without some of them doesn't mean that they changed
                    state.copy(
                        magicKeys = state.magicKeys + packet.magicKeys.mapValues { (type, key) ->
                            state.magicKeys[type]?.takeIf { it.contentEquals(key) } ?: key
                        }
                    )
                }

                device.updateState {
                    it.copy(
                        aacpPackets = it.aacpPackets append packet
                    )
                }
            }

            MessageOpcode.STEM_PRESS -> {
                val packet = StemPressPacket.parse(packet)

                CoroutineScope(dispatcher).launch {
                    device.emitEvent(
                        AppleEvent.StemPress(
                            pressType = packet.stemPressType,
                            bud = packet.stemPressBud
                        )
                    )
                }

                device.updateState {
                    it.copy(
                        aacpPackets = it.aacpPackets append packet
                    )
                }
            }

            MessageOpcode.SLEEP_DETECTION_UPDATE -> {
                val payload = packet.copyOfRange(6, packet.size)
                val asleep = isAsleep(payload)
                Log.i(TAG, "sleep detection update, asleep: $asleep, payload: ${payload.toHexString()}")

                if (asleep) {
                    CoroutineScope(dispatcher).launch {
                        device.emitEvent(AppleEvent.SleepDetected)
                    }
                }

                device.updateState {
                    it.copy(
                        aacpPackets = it.aacpPackets append AACPPacket.createUnknownPacket(
                            opcode = MessageOpcode.SLEEP_DETECTION_UPDATE,
                            payload = payload
                        )
                    )
                }
            }

            MessageOpcode.AUDIO_SOURCE -> {
                try {
                    val packet = AudioSourcePacket.parse(packet)

                    device.updateState {
                        it.copy(
                            audioSource = packet.audioSource,
                            aacpPackets = it.aacpPackets append packet
                        )
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error parsing audio source response: ${e.message}")
                }
            }

            MessageOpcode.CONNECTED_DEVICES -> {
                try {
                    val packet = ConnectedDevicesPacket.parse(packet)

                    device.updateState {
                        it.copy (
                            connectedDevices = packet.connectedDevices.map { connected ->
                                // the type only comes from smart routing messages, keep what we already know
                                connected.copy(type = it.connectedDevices.find { known -> known.macAddress == connected.macAddress }?.type)
                            },
                            aacpPackets = it.aacpPackets append packet
                        )
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error parsing connected devices response: ${e.message}")
                }
            }

            MessageOpcode.SMART_ROUTING_RESPONSE -> {
                val packetString = packet.decodeToString()
                val sender =
                    packet.sliceArray(6..11).reversedArray().joinToString(":") { "%02X".format(it) }

                // if (connectedDevices.find { it.mac == sender }?.type == null && packetString.contains("btName")) {
                //     val nameStartIndex = packetString.indexOf("btName") + 8
                //     val nameEndIndex = if (packetString.contains("other")) (packetString.indexOf("otherDevice") - 1) else (packetString.indexOf("nearbyAudio") - 1)
                //     val name = packet.sliceArray(nameStartIndex..nameEndIndex).decodeToString()
                //     connectedDevices.find { it.mac == sender }?.type = name
                //     Log.d(TAG, "Device $sender is named $name")
                // } // doesn't work, it's different for Mac and iPad. just hardcoding for now
                if ("iPad" in packetString) {
                    device.state.value.connectedDevices.find { it.macAddress.value == sender }?.type = "iPad"
                } else if ("Mac" in packetString) {
                    device.state.value.connectedDevices.find { it.macAddress.value == sender }?.type = "Mac"
                } else if ("iPhone" in packetString) { // not sure if this is it - don't have an iphone
                    device.state.value.connectedDevices.find { it.macAddress.value == sender }?.type = "iPhone"
                } else if ("Linux" in packetString) {
                    device.state.value.connectedDevices.find { it.macAddress.value == sender }?.type = "Linux"
                } else if ("Android" in packetString) {
                    device.state.value.connectedDevices.find { it.macAddress.value == sender }?.type = "Android"
                }
                debugLog("AACPManager") { "Smart Routing Response: $packetString" }
                Log.i(TAG, "Smart Routing Response from ${sender.redactMac()}, type: ${device.state.value.connectedDevices.find { it.macAddress.value == sender }?.type}")
                if (packetString.contains("SetOwnershipToFalse")) {
                    CoroutineScope(dispatcher).launch {
                        device.emitEvent(
                            AppleEvent.OwnershipToFalseRequest(
                                sender = sender,
                                reverseTapped = packetString.contains("ReverseBannerTapped")
                            )
                        )
                    }
                }
                if (packetString.contains("ShowNearbyUI")) {
                    CoroutineScope(dispatcher).launch {
                        device.emitEvent(
                            AppleEvent.ShowNearbyUi(
                                sender = sender
                            )
                        )
                    }
                }

                val packet = AACPPacket.createUnknownPacket(
                    opcode = MessageOpcode.SMART_ROUTING_RESPONSE,
                    payload = packet.copyOfRange(6, packet.size)
                )

                device.updateState {
                    it.copy(
                        aacpPackets = it.aacpPackets append packet
                    )
                }
            }

            MessageOpcode.HEADPHONE_ACCOMMODATION -> {
                if (packet.size != 140) {
                    Log.w(
                        TAG,
                        "Received HEADPHONE_ACCOMMODATION packet of unexpected size: ${packet.size}, expected 140"
                    )
                    return
                }
                if (packet[6] != 0x84.toByte()) {
                    Log.w(
                        TAG,
                        "Received HEADPHONE_ACCOMMODATION packet with unexpected identifier: ${packet[6].toHexString()}, expected 0x84"
                    )
                    return
                }

                val eqOnMedia = (packet[10] == 0x01.toByte())
                val eqOnPhone = (packet[11] == 0x01.toByte())
                // there are 4 eqs. i am not sure what those are for, maybe all 4 listening modes, or maybe phone+media left+right, but then there shouldn't be another flag for phone/media visible. just directly the EQ... weird.
                // the EQs are little endian floats
                val eq1 = ByteBuffer.wrap(packet, 12, 32).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                ByteBuffer.wrap(packet, 44, 32).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                ByteBuffer.wrap(packet, 76, 32).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                ByteBuffer.wrap(packet, 108, 32).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()

                // for now, taking just the first EQ
                val eqData = FloatArray(8) { i -> eq1.get(i) }

                Log.d(
                    TAG,
                    "EQ Data set to: ${eqData.toList()}, eqOnPhone: $eqOnPhone, eqOnMedia: $eqOnMedia"
                )

                val packet = AACPPacket.createUnknownPacket(
                    opcode = MessageOpcode.HEADPHONE_ACCOMMODATION,
                    payload = packet.copyOfRange(6, packet.size)
                )

                device.updateState {
                    it.copy(
                        headphoneAccommodation = eqData,
                        headphoneAccommodationEnabledForMedia = eqOnMedia,
                        headphoneAccommodationEnabledForPhone = eqOnPhone,
                        aacpPackets = it.aacpPackets append packet
                    )
                }
            }

            MessageOpcode.INFORMATION -> {
                val informationPacket = InformationPacket.parse(packet)

                device.updateState {
                    it.copy(
                        aacpPackets = it.aacpPackets append informationPacket
                    )
                }
                device.updateMetadata {
                    // the color comes from the advertisements
                    informationPacket.metadata.copy(
                        name = informationPacket.metadata.name.ifBlank { it.name },
                        color = it.color
                    )
                }
            }

            MessageOpcode.CUSTOM_EQ -> {
                try {
                    val customEqPacket = CustomEqPacket.parse(packet)

                    val customEq = customEqPacket.customEq

                    device.updateState {
                        it.copy(
                            customEq = customEq,
                            aacpPackets = it.aacpPackets append customEqPacket
                        )
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to parse custom EQ packet", e)
                }
            }

            MessageOpcode.MICROPHONE_STREAM -> {
                try {
                    MicrophoneFrame.parsePacket(packet).forEach { frame ->
                        device.emitMicrophoneFrame(frame)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to parse microphoneState packet", e)
                }
            }

            MessageOpcode.MAC_ADDRESS -> {
                try {
                    val macAddress = packet.copyOfRange(6, 12).reversedArray().joinToString(":") { "%02X".format(it) }
                    val extra1 = packet[12]
                    val extra2 = packet[13]
                    Log.i(TAG, "Received MAC address packet: ${macAddress.toString().redactMac()}, extra1: ${extra1.toHexString()}, extra2: ${extra2.toHexString()}")
                    device.updateState {
                        it.copy(
                            aacpPackets = it.aacpPackets append AACPPacket.createUnknownPacket(
                                opcode = MessageOpcode.MAC_ADDRESS,
                                payload = packet.copyOfRange(6, packet.size)
                            )
                        )
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to parse MAC address packet", e)
                }
            }

            else -> {
                val packet = AACPPacket.createUnknownPacket(
                    opcode = MessageOpcode.fromByte(opcode),
                    payload = packet.copyOfRange(6, packet.size)
                )
                device.updateState {
                    it.copy(
                        aacpPackets = it.aacpPackets append packet
                    )
                }
                Log.d(TAG, "Unhandled messageOpcode received: 0x${opcode.toHexString()}")
            }
        }
    }

    /**
     * AirPods answer to a change of the listening mode with the previous one, and only with the new one once they switched,
     * almost a second later. Without this, the selected button would go back and forth.
     */
    private inner class ListeningModeRequest {
        private var requested: ByteArray? = null
        private var timeout: Job? = null
        private var startedAt = -LISTENING_MODE_CHANGE_DURATION.inWholeMilliseconds

        /** They still go through each of the modes requested before, so the first answer with the right one isn't the last one. */
        private var isOneOfSeveral = false

        @Synchronized
        fun start(value: ByteArray) {
            val now = SystemClock.elapsedRealtime()
            isOneOfSeveral = now - startedAt < LISTENING_MODE_CHANGE_DURATION.inWholeMilliseconds
            startedAt = now
            requested = value
            timeout?.cancel()
            timeout = null
        }

        @Synchronized
        fun isOutdated(answer: ControlCommand): Boolean {
            if (answer.identifier != ControlCommandIdentifier.LISTENING_MODE) return false
            val requested = requested ?: return false
            timeout?.cancel()
            val isReached = requested.contentEquals(answer.value)
            if (isReached && !isOneOfSeveral) {
                this.requested = null
                return false
            }
            // unless it's really what they want
            timeout = CoroutineScope(dispatcher).launch {
                delay(LISTENING_MODE_CHANGE_DURATION)
                if (!finish(requested)) return@launch
                device.updateState { it.copy(controlStates = it.controlStates.with(answer.identifier, answer.value)) }
            }
            return !isReached
        }

        /** Nobody is going to answer it. The next connection starts with the mode they have then. */
        @Synchronized
        fun cancel() {
            requested = null
            timeout?.cancel()
        }

        @Synchronized
        private fun finish(request: ByteArray): Boolean = (requested === request).also { if (it) requested = null }
    }

    private val listeningModeRequest = ListeningModeRequest()

    fun sendControlCommand(identifier: Byte, value: ByteArray): Boolean {
        val controlCommandIdentifier = ControlCommandIdentifier.fromByte(identifier) ?: return false
        val controlCommand = ControlCommand(controlCommandIdentifier, value)

        if (controlCommandIdentifier == ControlCommandIdentifier.LISTENING_MODE) listeningModeRequest.start(value)

        // what AirPods didn't get must not be shown, nor saved
        if (!sendPacket(ControlCommandPacket.create(controlCommand))) {
            if (controlCommandIdentifier == ControlCommandIdentifier.LISTENING_MODE) listeningModeRequest.cancel()
            return false
        }

        device.updateState {
            it.copy(
                controlStates = it.controlStates.with(controlCommandIdentifier, value)
            )
        }
        return true
    }

    fun sendControlCommand(identifier: Byte, value: Byte): Boolean = sendControlCommand(identifier, byteArrayOf(value))
    fun sendControlCommand(identifier: Byte, value: Boolean): Boolean = sendControlCommand(identifier, if (value) byteArrayOf(0x01) else byteArrayOf(0x02))
    fun sendControlCommand(identifier: Byte, value: Int): Boolean = sendControlCommand(identifier, byteArrayOf(value.toByte()))

    fun sendRequestMagicKeys(type: Byte): Boolean {
        Log.d(TAG, "Requesting proximity keys of type: ${type.toString(16)}")

        val payload = byteArrayOf(type, 0x00)

        val packet = AACPPacket.createUnknownPacket(
            MessageOpcode.MAGIC_KEYS_REQUEST,
            payload
        )

        return sendPacket(packet)
    }

    fun sendNotificationRequest(): Boolean {
        // note to self #1: third byte is 0xfd when ear detection is disabled
        // note to self #2: this can be sent any time, not just at the start of the aacp connection
        val payload = byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte())
        val packet = AACPPacket.createUnknownPacket(
            MessageOpcode.REQUEST_NOTIFICATIONS,
            payload
        )

        return sendPacket(packet)
    }

    // todo: implement adaptive volume
    fun sendSourceFeatureCapabilities(): Boolean {
        val payload = byteArrayOf(0xd7.toByte(), 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)
        val packet = AACPPacket.createUnknownPacket(
            opcode = MessageOpcode.SOURCE_FEATURE_CAPABILITIES,
            payload
        )
        return sendPacket(packet)
    }

    fun connectService4(): Boolean {
        val payload = byteArrayOf(0x03, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)
        val packet = AACPPacket.createUnknownPacket(
            type = AACPPacketType.CONNECT,
            opcode = ConnectOpcode.SOMETHING,
            payload = payload,
        )

        return sendPacket(packet)
    }

    fun setSensorServiceReportInterval(sensorServiceType: SensorServiceType, interval: Duration): Boolean = rtBuddyManager.setSensorServiceReportInterval(sensorServiceType, interval)

    fun sendRename(name: String): Boolean {
        if (!sendPacket(RenamePacket.create(name))) return false

        device.updateMetadata {
            it.copy(
                name = name
            )
        }
        return true
    }

    fun sendMediaInformationNewDevice(selfMacAddress: String, targetMacAddress: String): Boolean {
        if (selfMacAddress.length != 17 || !selfMacAddress.matches(Regex("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}")) || targetMacAddress.length != 17 || !targetMacAddress.matches(
                Regex("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}")
            )
        ) {
            Log.w(
                TAG,
                "Invalid MAC address format"
            )
            return false
        }

        Log.d(TAG, "SELFMAC: ${selfMacAddress.redactMac()}, TARGETMAC: ${targetMacAddress.redactMac()}")
        Log.d(TAG, "Sending Media Information packet to ${targetMacAddress.redactMac()}")

        val buffer = ByteBuffer.allocate(116)

        buffer.put(
            targetMacAddress.split(":").map { it.toInt(16).toByte() }.toByteArray().reversedArray()
        )
        buffer.put(byteArrayOf(0x6C, 0x00))
        buffer.put(byteArrayOf(0x01, 0xE5.toByte(), 0x4A))
        buffer.put("playingApp".toByteArray())
        buffer.put(0x42)
        buffer.put("NA".toByteArray())
        buffer.put(0x52)
        buffer.put("hostStreamingState".toByteArray())
        buffer.put(0x42)
        buffer.put("NO".toByteArray())
        buffer.put(0x49)
        buffer.put("btAddress".toByteArray())
        buffer.put(0x51)
        buffer.put(selfMacAddress.toByteArray())
        buffer.put(0x46)
        buffer.put("btName".toByteArray())
        buffer.put(0x47)
        buffer.put("Android".toByteArray())
        buffer.put(0x58)
        buffer.put("otherDevice".toByteArray())
        buffer.put("AudioCategory".toByteArray())
        buffer.put(byteArrayOf(0x30, 0x64))

        val packet = AACPPacket.createUnknownPacket(
            opcode = MessageOpcode.SMART_ROUTING,
            payload = buffer.array()
        )

        return sendPacket(packet)
    }

    fun sendHijackRequest(selfMacAddress: String): Boolean {
        if (selfMacAddress.length != 17 || !selfMacAddress.matches(Regex("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}"))) {
            Log.w(TAG, "Invalid MAC address format")
            return false
        }
        var success = false
        for (connectedDevice in device.state.value.connectedDevices) {
            if (connectedDevice.macAddress.value != selfMacAddress) {
                Log.d(TAG, "Sending Hijack Request packet to ${connectedDevice.macAddress.toRedactedString()}")
                success = sendPacket(createHijackRequestPacket(connectedDevice.macAddress.value)) || success
            }
        }
        return success
    }

    fun createHijackRequestPacket(targetMacAddress: String): AACPPacket {
        val buffer = ByteBuffer.allocate(106)
        buffer.put(
            targetMacAddress.split(":").map { it.toInt(16).toByte() }.toByteArray().reversedArray()
        )
        buffer.put(byteArrayOf(0x62, 0x00))
        buffer.put(byteArrayOf(0x01, 0xE5.toByte()))
        buffer.put(0x4A)
        buffer.put("localscore".toByteArray())
        buffer.put(byteArrayOf(0x30, 0x64))
        buffer.put(0x46)
        buffer.put("reason".toByteArray())
        buffer.put(0x48)
        buffer.put("Hijackv2".toByteArray())
        buffer.put(0x51)
        buffer.put("audioRoutingScore".toByteArray())
        buffer.put(byteArrayOf(0x31, 0x2D, 0x01, 0x5F))
        buffer.put("audioRoutingSetOwnershipToFalse".toByteArray())
        buffer.put(0x01)
        buffer.put(0x4B)
        buffer.put("remotescore".toByteArray())
        buffer.put(0xA5.toByte())

        val packet = AACPPacket.createUnknownPacket(
            opcode = MessageOpcode.SMART_ROUTING,
            payload = buffer.array()
        )

        return packet
    }

    fun sendMediaInformataion(selfMacAddress: String, streamingState: Boolean = false): Boolean {
        if (selfMacAddress.length != 17 || !selfMacAddress.matches(Regex("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}"))) {
            // throw IllegalArgumentException("MAC address must be 6 bytes")
            Log.d(TAG, "Invalid MAC address format")
            return false
        }
        Log.d(TAG, "SELFMAC: ${selfMacAddress.redactMac()}")
        val targetMac = device.state.value.connectedDevices.find { it.macAddress.value != selfMacAddress }?.macAddress
        if (targetMac == null) {
            Log.w(TAG, "Cannot send Media Information packet: No connected device found")
            return false
        }
        Log.d(TAG, "Sending Media Information packet to $targetMac")

        val buffer = ByteBuffer.allocate(138)
        buffer.put(
            targetMac.value.split(":").map { it.toInt(16).toByte() }.toByteArray().reversedArray()
        )
        buffer.put(
            byteArrayOf(
                0x82.toByte(), // related to the length
                0x00
            )
        )
        buffer.put(byteArrayOf(0x01, 0xE5.toByte(), 0x4A)) // unknown, constant
        buffer.put("PlayingApp".toByteArray())
        buffer.put(byteArrayOf(0x56)) // 'V', seems like an identifier or a separator
        buffer.put("com.google.ios.youtube".toByteArray()) // package name, hardcoding for now, aforementioned reason
        buffer.put(byteArrayOf(0x52)) // 'R'
        buffer.put("HostStreamingState".toByteArray())
        buffer.put(byteArrayOf(0x42)) // 'B'
        buffer.put((if (streamingState) "YES" else "NO").toByteArray()) // streaming state
        buffer.put(0x49) // 'I'
        buffer.put("btAddress".toByteArray()) // self MAC
        buffer.put(0x51) // 'Q'
        buffer.put(selfMacAddress.toByteArray()) // self MAC
        buffer.put("btName".toByteArray()) // self name
        buffer.put(0x47) // 'D'
        buffer.put("Android".toByteArray()) // if set to iPad, shows "Moved to iPad", but most likely we're running on a phone. setting to anything else of the same length will show iPhone instead.
        buffer.put(0x58) // 'X'
        buffer.put("otherDevice".toByteArray())
        buffer.put("AudioCategory".toByteArray())
        buffer.put(byteArrayOf(0x31, 0x2D, 0x01))

        val packet = AACPPacket.createUnknownPacket(
            opcode = MessageOpcode.SMART_ROUTING,
            payload = buffer.array()
        )

        return sendPacket(packet)
    }

    fun sendSmartRoutingShowUI(selfMacAddress: String): Boolean {
        if (selfMacAddress.length != 17 || !selfMacAddress.matches(Regex("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}"))) {
            // throw IllegalArgumentException("MAC address must be 6 bytes")
            Log.w(TAG, "Invalid MAC address format")
            return false
        }

        val targetMac = device.state.value.connectedDevices.find { it.macAddress.value != selfMacAddress }?.macAddress
        if (targetMac == null) {
            Log.w(TAG, "Cannot send Smart Routing Show UI packet: No connected device found")
            return false
        }
        Log.d(TAG, "Sending Smart Routing Show UI packet to $targetMac")

        val buffer = ByteBuffer.allocate(134)
        buffer.put(
            targetMac.value.split(":").map { it.toInt(16).toByte() }.toByteArray().reversedArray()
        )
        buffer.put(byteArrayOf(0x7E, 0x00))
        buffer.put(byteArrayOf(0x01, 0xE6.toByte(), 0x5B))
        buffer.put("SmartRoutingKeyShowNearbyUI".toByteArray())
        buffer.put(0x01) // separator?
        buffer.put(0x4A)
        buffer.put("localscore".toByteArray())
        buffer.put(0x31, 0x2D)
        buffer.put(0x01)
        buffer.put(0x46)
        buffer.put("reasonHhijackv2".toByteArray())
        buffer.put(0x51.toByte())
        buffer.put("audioRoutingScore".toByteArray())
        buffer.put(0xA2.toByte())
        buffer.put(0x5F)
        buffer.put("audioRoutingSetOwnershipToFalse".toByteArray())
        buffer.put(0x01)
        buffer.put(0x4B)
        buffer.put("remotescore".toByteArray())
        buffer.put(0xA2.toByte())

        val packet = AACPPacket.createUnknownPacket(
            opcode = MessageOpcode.SMART_ROUTING,
            payload = buffer.array()
        )

        return sendPacket(packet)
    }

    fun sendHijackReversed(selfMacAddress: String): Boolean {
        var success = false
        for (connectedDevice in device.state.value.connectedDevices) {
            if (connectedDevice.macAddress.value != selfMacAddress) {
                Log.d(TAG, "Sending Hijack Reversed packet to ${connectedDevice.macAddress.toRedactedString()}")
                success = sendPacket(createHijackReversedPacket(connectedDevice.macAddress.value)) || success
            }
        }
        return success
    }

    fun createHijackReversedPacket(targetMacAddress: String): AACPPacket {
        val buffer = ByteBuffer.allocate(97)
        buffer.put(
            targetMacAddress.split(":").map { it.toInt(16).toByte() }.toByteArray().reversedArray()
        )
        buffer.put(byteArrayOf(0x59, 0x00))
        buffer.put(byteArrayOf(0x01, 0xE3.toByte()))
        buffer.put(0x5F)
        buffer.put("audioRoutingSetOwnershipToFalse".toByteArray())
        buffer.put(0x01)
        buffer.put(0x59)
        buffer.put("audioRoutingShowReverseUI".toByteArray())
        buffer.put(0x01)
        buffer.put(0x46)
        buffer.put("reason".toByteArray())
        buffer.put(0x53)
        buffer.put("ReverseBannerTapped".toByteArray())

        val packet = AACPPacket.createUnknownPacket(
            opcode = MessageOpcode.SMART_ROUTING,
            payload = buffer.array()
        )

        return packet
    }

    fun sendAddTiPiDevice(selfMacAddress: String, targetMacAddress: String): Boolean {
        if (selfMacAddress.length != 17 || !selfMacAddress.matches(Regex("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}")) || targetMacAddress.length != 17 || !targetMacAddress.matches(
                Regex("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}")
            )
        ) {
            // throw IllegalArgumentException("MAC address must be 6 bytes")
            Log.w(
                TAG,
                "Invalid MAC address format"
            )
            return false
        }
        Log.d(TAG, "Sending Add TiPi Device packet to ${targetMacAddress.redactMac()}")

        val buffer = ByteBuffer.allocate(90)
        buffer.put(
            targetMacAddress.split(":").map { it.toInt(16).toByte() }.toByteArray().reversedArray()
        )
        buffer.put(byteArrayOf(0x52, 0x00))
        buffer.put(byteArrayOf(0x01, 0xE5.toByte()))
        buffer.put(0x48) // 'H'
        buffer.put("idleTime".toByteArray())
        buffer.put(byteArrayOf(0x08, 0x47))
        buffer.put("newTipi".toByteArray())
        buffer.put(byteArrayOf(0x01, 0x49))
        buffer.put("btAddress".toByteArray())
        buffer.put(0x51)
        buffer.put(selfMacAddress.toByteArray())
        buffer.put(0x46)
        buffer.put("btName".toByteArray())
        buffer.put(0x47)
        buffer.put("Android".toByteArray())
        buffer.put(0x50)
        buffer.put("nearbyAudioScore".toByteArray())
        buffer.put(byteArrayOf(0x0E))

        val packet = AACPPacket.createUnknownPacket(
            opcode = MessageOpcode.SMART_ROUTING,
            payload = buffer.array()
        )

        return sendPacket(packet)
    }

    fun sendRawGesturesConfig(
        singlePressCustomized: Boolean = false,
        doublePressCustomized: Boolean = false,
        triplePressCustomized: Boolean = false,
        longPressCustomized: Boolean = false
    ): Boolean {
        val value = (
            (if (singlePressCustomized) 0x01 else 0) or
            (if (doublePressCustomized) 0x02 else 0) or
            (if (triplePressCustomized) 0x04 else 0) or
            (if (longPressCustomized) 0x08 else 0)
        ).toByte()

        return sendControlCommand(
            ControlCommandIdentifier.RAW_GESTURES_CONFIG.value, value
        )
    }

    fun sendPhoneMediaEQ(eq: FloatArray, phone: Byte = 0x02.toByte(), media: Byte = 0x02.toByte()) {
        if (eq.size != 8) throw IllegalArgumentException("EQ must be 8 floats")
        val header = byteArrayOf(
            0x84.toByte(),
            0x00.toByte(),
            0x02.toByte(),
            0x02.toByte(),
            phone,
            media
        )
        val buffer = ByteBuffer.allocate(128).order(ByteOrder.LITTLE_ENDIAN)
        for (block in 0..3) {
            for (i in 0..7) {
                buffer.putFloat(eq[i])
            }
        }

        val payload = header + buffer.array()

        val packet = AACPPacket.createUnknownPacket(
            opcode = MessageOpcode.HEADPHONE_ACCOMMODATION,
            payload = payload
        )

        sendPacket(packet)

        device.updateState {
            it.copy(
                headphoneAccommodation = eq.copyOf(),
                headphoneAccommodationEnabledForMedia = media == 0x01.toByte(),
                headphoneAccommodationEnabledForPhone = phone == 0x01.toByte()
            )
        }
    }

    fun sendCountryCode() {
        val payload = byteArrayOf(
            0x00, 0xFF.toByte(),
            0xFF.toByte(), 0xFF.toByte(),
            0xFF.toByte(), 0xFF.toByte(),
            0xFF.toByte(), 0xFF.toByte(),
        )

        val packet = AACPPacket.createUnknownPacket(
            opcode = MessageOpcode.SET_COUNTRY_CODE,
            payload = payload
        )

        sendPacket(packet)
    }

    fun disconnect() {
        val socket = socket
        // first, so that receive() knows that it wasn't lost
        this.socket = null
        // it would go on with the next connection
        initialization?.cancel()
        listeningModeRequest.cancel()
        socket?.let { closeQuietly(it) }
        Log.i(TAG, "disconnected")
        device.updateAacpReady(false)
        device.updateState {
            it.copy(
                battery = it.battery.map { battery ->
                    battery.copy(
                        status = BatteryStatus.DISCONNECTED
                    )
                }.toSet(),
                connectedDevices = emptyList(),
                controlStates = emptyMap(),
                aacpPackets = emptyList(),
                headTrackingState = BuddyState.INACTIVE,
                hrmState = BuddyState.INACTIVE,
                currentHeartRate = null,
                // nothing would end it otherwise
                recordingState = RecordingState(),
                microphoneState = MicrophoneState(),
                conversationAwarenessState = 0
            )
        }
    }

    fun setCustomEq(customEq: CustomEq): Boolean {
        val payload = customEq.toAACPPayload()

        val packet = AACPPacket.createUnknownPacket(
            opcode = MessageOpcode.CUSTOM_EQ,
            payload = payload
        )

        // what AirPods didn't get must not be shown
        if (!sendPacket(packet)) return false

        device.updateState {
            it.copy(
                customEq = customEq
            )
        }
        return true
    }

    fun requestMicrophoneStream(): Boolean {
        val payload = byteArrayOf(
            0x00, 0x00,
            0x09, 0x00, // length
            0x00, 0x01,
            0x82.toByte(), 0x00,
            0x00, 0x00,
            0x04, 0x96.toByte(),
            0x00
        )

        val packet = AACPPacket.createUnknownPacket(
            opcode = MessageOpcode.MICROPHONE_STREAM,
            payload = payload
        )

        return sendPacket(packet)
    }

    fun endMicrophoneStream(): Boolean {
        val payload = byteArrayOf(
            0x00, 0x00,
            0x02, 0x00, // length
            0x03, 0x01
        )

        val packet = AACPPacket.createUnknownPacket(
            opcode = MessageOpcode.MICROPHONE_STREAM,
            payload = payload
        )

        return sendPacket(packet)
    }

    fun parseCapabilitiesResponse(packet: ByteArray): Set<CapabilityEntry> {
        require(packet.size >= 7) { "Packet too short" }
        require(packet[4] == MessageOpcode.CAPABILITIES.value) {
            "Not a capabilities packet"
        }

        var offset = 6
        val capabilityCount = packet[offset++].toInt() and 0xFF

        val capabilities = mutableSetOf<CapabilityEntry>()

        repeat(capabilityCount) {
            if (offset >= packet.size) return capabilities

            val capabilityId = packet[offset++]
            val capability = Capability.fromByte(capabilityId)
            // a newer firmware may have others, whose size is unknown
            if (capability == null || offset + capability.valueSize > packet.size) {
                Log.w(TAG, "Unknown capability 0x%02X, ignoring the rest".format(capabilityId.toInt() and 0xFF))
                return capabilities
            }

            capabilities += CapabilityEntry(
                capability,
                packet.copyOfRange(offset, offset + capability.valueSize)
            )

            offset += capability.valueSize
        }

        for (capability in capabilities) {
            Log.d(
                TAG,
                "Capability: ${capability.capability.name} - ${capability.value.joinToString(" ")}"
            )
        }

        return capabilities
    }

    private fun handleSensorData(data: SensorDataWX) {
        if (data.hasCommand()) {
            when (data.command.service) {
                SensorServiceType.ACTIVITY,
                SensorServiceType.CMA,
                SensorServiceType.DEVMOTION6 -> {
                    val payload = data.command.payload.toByteArray()
                    if (!HeadTracking.updateFromPayload(payload, device.state.value.primaryComponent)) {
                        debugLog("AACPManager") { "Ignoring invalid motion report: ${payload.toHexString()}" }
                        return
                    }

                    // the last ones can come after they were told to stop
                    if (device.state.value.headTrackingState == BuddyState.WAITING) {
                        device.updateState {
                            if (it.headTrackingState == BuddyState.WAITING) it.copy(headTrackingState = BuddyState.ACTIVE) else it
                        }
                    }
                }

                SensorServiceType.HEARTRATE,
                SensorServiceType.HEARTRATEv2 -> {
                    val payload = data.command.payload.toByteArray()
                    val timestamp = Clock.System.now()
                    if (payload.size == 18) {
                        // Health Connect refuses 0, and everything that is sent with it
                        if (payload[17].toInt() != 0 || payload[1].toInt() == 0) {
                            Log.i(
                                TAG,
                                "Skipping payload: ${payload.toHexString()}"
                            )
                            return
                        }

                        val heartRate = payload[1].toInt() and 0xFF

                        if (device.state.value.hrmState != BuddyState.ACTIVE) {
                            device.updateState {
                                it.copy(
                                    hrmState = BuddyState.ACTIVE
                                )
                            }
                        }

                        Log.i(
                            TAG,
                            "hr: $heartRate bpm"
                        )

                        val heartRateSample = HeartRateSample(
                            bpm = heartRate,
                            timestamp = timestamp
                        )

                        device.updateState {
                            it.copy(
                                currentHeartRate = heartRateSample
                            )
                        }

                    } else {
                        Log.w(
                            TAG,
                            "Unexpected payload size for HEARTRATEv2: ${payload.size}, payload: ${payload.toHexString()}"
                        )
                    }
                }

                else -> {
                    val payload = data.command.payload.toByteArray()
                    Log.d(
                        TAG,
                        "Unhandled sensor command service: ${data.command.service}, payload: ${payload.toHexString()}"
                    )
                }
            }
        }
    }
}

// AirPods send everything again on each connection, and arrays are only equal to themselves: keep the ones that didn't
// change, or each repeated value counts as a change of the state
private fun Map<ControlCommandIdentifier, ByteArray>.with(identifier: ControlCommandIdentifier, value: ByteArray) =
    if (this[identifier]?.contentEquals(value) == true) this else this + (identifier to value)

// only for the debug screen, and AirPods can send dozens of these per second
private const val MAX_SAVED_PACKETS = 500

private infix fun List<AACPPacket>.append(packet: AACPPacket) = takeLast(MAX_SAVED_PACKETS - 1) + packet

private infix fun Set<CapabilityEntry>.hasSameContentAs(other: Set<CapabilityEntry>) =
    size == other.size && all { entry ->
        other.any { it.capability == entry.capability && it.value.contentEquals(entry.value) }
    }

private const val MAX_INIT_ATTEMPTS = 5
private val CONNECT_TIMEOUT = 15.seconds
private val CONNECT_ANSWER_TIMEOUT = 1.seconds
private val INIT_STEP_DELAY = 200.milliseconds
private val FIRST_DATA_TIMEOUT = 2.seconds
private val LISTENING_MODE_CHANGE_DURATION = 2.seconds
