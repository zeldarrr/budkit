package me.kavishdevar.librepods.simulation

import android.bluetooth.BluetoothDevice
import android.bluetooth.SimulatedChannel
import me.kavishdevar.librepods.core.bluetooth.ah
import me.kavishdevar.librepods.core.bluetooth.aacp.rtbuddy.proto.SensorDataWX
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier.ALLOW_OFF_OPTION
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier.CONVERSATION_DETECT_CONFIG
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier.EAR_DETECTION_CONFIG
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier.LISTENING_MODE
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier.LISTENING_MODE_CONFIGS
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier.MIC_MODE
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier.SMART_ROUTING_MODE
import me.kavishdevar.librepods.core.devices.AppleDevice
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.core.utils.GestureDetector
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

const val IN_EAR = 0
const val OUT_OF_EAR = 1
const val IN_CASE = 2
const val GONE = 3

private const val PSM_AACP = 4097
private const val PSM_ATT = 31

/** What AirPods Pro 3 never say when they connect, and forget. */
val SILENT_CONTROLS = setOf(LISTENING_MODE_CONFIGS, ALLOW_OFF_OPTION, MIC_MODE, EAR_DETECTION_CONFIG, SMART_ROUTING_MODE)

fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

fun hex(text: String) = text.split(" ").filter { it.isNotEmpty() }.map { it.toInt(16).toByte() }.toByteArray()

/** A message of AACP, see `docs/AAP Definitions.md`. */
fun message(opcode: Int, payload: ByteArray) = bytes(0x04, 0x00, 0x04, 0x00, opcode, 0x00) + payload

fun message(opcode: Int, vararg payload: Int) = message(opcode, bytes(*payload))

data class SimulatedBattery(val component: Int, val level: Int, val status: Int) {
    companion object {
        const val RIGHT = 2
        const val LEFT = 4
        const val CASE = 8
        const val HEADSET = 1

        const val CHARGING = 1
        const val NOT_CHARGING = 2
        const val DISCONNECTED = 4
    }
}

/**
 * AirPods Pro 3, unless told otherwise, at the other end of the Bluetooth connections of the app. They answer like the real
 * ones: nothing before the handshake, everything they know after it, and the listening mode a bit late.
 */
class SimulatedAirPods(phone: SimulatedPhone, val address: String) {
    private val time = phone.time

    var name = "AirPods"
    var modelNumber = "A3063"
    var firmware = "8454371"

    /** Without them, there's no information packet. */
    var saysWhoTheyAre = true

    val controls = mutableMapOf(LISTENING_MODE to 2, CONVERSATION_DETECT_CONFIG to 2)
    var silentControls = SILENT_CONTROLS
    var batteries = listOf(
        SimulatedBattery(SimulatedBattery.RIGHT, 80, SimulatedBattery.NOT_CHARGING),
        SimulatedBattery(SimulatedBattery.LEFT, 90, SimulatedBattery.NOT_CHARGING),
        SimulatedBattery(SimulatedBattery.CASE, 0, SimulatedBattery.DISCONNECTED)
    )
    var isLeftPrimary = true
    var left = IN_EAR
    var right = IN_EAR
    var capabilities = bytes(0x00)
    var irk = ByteArray(16) { it.toByte() }
    var encryptionKey = ByteArray(16) { (it * 7).toByte() }

    // what can go wrong

    /** Connected, but nothing ever comes from them. */
    var isMute = false
    var refusesConnections = false
    var neverFinishesConnecting = false

    /** The answer to the connection request. */
    var connectionStatus = 0

    /** How many connection requests they ignore, like when they wake up. */
    var ignoredRequests = 0

    /** They disappear right after this many packets of a connection. */
    var disappearsAfter = Int.MAX_VALUE
    var modeChangeDuration = 900.milliseconds
    val attValues = mutableMapOf<Int, ByteArray>()
    var isAttMute = false

    /** Like they do for phones that aren't from Apple: the answer is that it worked. */
    var ignoresAttWrites = false

    // for what happens between two instructions of the app

    @Volatile
    var whenOpening: () -> Unit = {}

    @Volatile
    var whenAskedIfConnected: () -> Unit = {}

    /** What the app knows about them. */
    val app: AppleDevice = AppleDevice(
        context = phone.context,
        bluetoothAdapter = phone.bluetooth,
        bluetoothDevice = BluetoothDevice(address, name = "Bluetooth name", alias = null) { psm ->
            whenOpening()
            Channel(psm)
        },
        currentState = ConnectionState.DISCONNECTED,
        dispatcher = time,
        gestureDetector = GestureDetector(time, time)
    )

    private val channels = mutableListOf<Channel>()
    private val received = mutableListOf<ByteArray>()

    /** Every AACP packet that came from the phone. */
    val packets: List<ByteArray>
        get() = synchronized(this) { received.toList() }

    val connectionCount: Int
        get() = synchronized(this) { channels.count { it.psm == PSM_AACP && it.wasOpened } }

    val openChannels: Int
        get() = synchronized(this) { channels.count { it.isOpen } }

    /** How many were open at the same time. */
    var mostChannels = 0
        private set

    fun packetsOf(opcode: Int) = packets.filter { it[0] == 0x04.toByte() && it[4] == opcode.toByte() }

    /** The values that the phone sent for it, oldest first. */
    fun sentValues(identifier: ControlCommandIdentifier) = packetsOf(0x09).filter { it[6] == identifier.value }.map { it[7].toInt() }

    fun forgetPackets() = synchronized(this) { received.clear() }

    /** The app connects, and gets what there is to say. */
    fun connect(then: Duration = 1.seconds): Boolean {
        var result = false
        time.start { result = app.connect() }
        time.advance(then)
        return result
    }

    /** Sends each of them at once, and waits for the app to be done with them. */
    fun send(vararg packets: ByteArray) {
        val channel = synchronized(this) { channels.lastOrNull { it.psm == PSM_AACP && it.isOpen } } ?: throw IOException("not connected")
        packets.forEach { channel.deliver(it) }
        time.settle()
    }

    fun sendControl(identifier: ControlCommandIdentifier, value: Int) {
        synchronized(this) { controls[identifier] = value }
        send(controlPacket(identifier, value))
    }

    fun sendPlaces(left: Int, right: Int) {
        this.left = left
        this.right = right
        send(earPacket())
    }

    fun sendBatteries(vararg batteries: SimulatedBattery) {
        this.batteries = batteries.toList()
        send(batteryPacket())
    }

    /** Out of range, or the battery is empty: the phone finds out by itself. */
    fun disappear(isEndOfStream: Boolean = false) {
        loseNow(isEndOfStream)
        time.settle()
    }

    fun loseNow(isEndOfStream: Boolean = false) =
        synchronized(this) { channels.filter { it.isOpen } }.forEach { it.lose(isEndOfStream) }

    /** After [neverFinishesConnecting]. */
    fun finishConnecting() {
        neverFinishesConnecting = false
        synchronized(this) { channels.last() }.finish()
        time.settle()
    }

    fun controlPacket(identifier: ControlCommandIdentifier, value: Int) = message(0x09, identifier.value.toInt(), value, 0, 0, 0)

    fun batteryPacket() = message(0x04, bytes(batteries.size) + batteries.map { bytes(it.component, 1, it.level, it.status, 1) }.fold(bytes()) { a, b -> a + b })

    fun earPacket() = if (isLeftPrimary) message(0x06, left, right) else message(0x06, right, left)

    fun rolePacket() = message(0x08, if (isLeftPrimary) 1 else 2, 0, 0)

    fun informationPacket(): ByteArray {
        val strings = listOf(
            name, modelNumber, "Apple Inc.", "SERIAL", "81.2675000075000000.7000", "81.2675000075000000.7000", "1.0.0",
            "com.apple.accessory.updater.app.71", "SERIALLEFT", "SERIALRIGHT", firmware
        ).fold(bytes()) { all, string -> all + string.toByteArray() + 0 }
        val content = bytes(0x04, 0x00) + strings + bytes(0x89, 0x31, 0x2A)
        return message(0x1D, bytes(0x02, content.size, content.size shr 8) + content)
    }

    fun keysPacket() = message(0x31, bytes(2, 0x01, 0, irk.size, 0) + irk + bytes(0x04, 0, encryptionKey.size, 0) + encryptionKey)

    fun capabilitiesPacket() = message(0x02, capabilities)

    /** Where they are on the radio, which changes every few minutes. Only those who know the [irk] can tell that it's them. */
    fun privateAddress(random: Int = 0x123456): String {
        val prand = bytes(random, random shr 8, random shr 16 and 0x3F or 0x40)
        return (prand.reversed() + ah(irk, prand).reversed()).joinToString(":") { "%02X".format(it) }
    }

    /** What the buds say to everyone nearby. The levels are encrypted, null for the ones that they don't know. */
    fun budsAdvertisement(
        leftLevel: Int? = 90, rightLevel: Int? = 80, caseLevel: Int? = 50, isLidOpen: Boolean = true, state: Int = 0x00, key: ByteArray = encryptionKey
    ): ByteArray {
        val primary = if (isLeftPrimary) left else right
        val other = if (isLeftPrimary) right else left
        // the bits of the ears are swapped when the primary bud is in the case
        val (primaryEar, otherEar) = if (primary == IN_CASE) 0x02 to 0x08 else 0x08 to 0x02
        var status = if (isLeftPrimary) 0x21 else 0x01
        if (primary == IN_CASE) status = status or 0x40
        if (primary == IN_CASE || other == IN_CASE) status = status or 0x10
        if (primary == IN_CASE && other == IN_CASE) status = status or 0x04
        if (primary == IN_EAR) status = status or primaryEar
        if (other == IN_EAR) status = status or otherEar

        fun level(value: Int?, place: Int) = if (value == null) 0xFF else if (place == IN_CASE) value or 0x80 else value
        val levels = bytes(0, level(if (isLeftPrimary) leftLevel else rightLevel, primary), level(if (isLeftPrimary) rightLevel else leftLevel, other), level(caseLevel, 0)) + ByteArray(12)
        return bytes(0x07, 0x19, 0x01, 0x27, 0x20, status, 0x99, 0x8F, if (isLidOpen) 0x31 else 0x39, 0x00, state) + encrypt(levels, key)
    }

    /** The case also has its own ones. */
    fun caseAdvertisement(leftLevel: Int = 90, rightLevel: Int = 80, caseLevel: Int = 50, key: ByteArray = encryptionKey) =
        bytes(0x07, 0x11, 0x06) + encrypt(bytes(0, 0x20, 0, caseLevel, leftLevel, rightLevel) + ByteArray(10), key)

    private fun encrypt(plain: ByteArray, key: ByteArray): ByteArray =
        Cipher.getInstance("AES/ECB/NoPadding").run {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
            doFinal(plain)
        }

    fun sensorPacket(data: SensorDataWX): ByteArray {
        val content = data.toByteArray()
        return message(0x17, bytes(0x00, 0x00, 0x10, 0x00, content.size, content.size shr 8) + content)
    }

    private fun onPacket(channel: Channel, packet: ByteArray): List<ByteArray> {
        if (packet[0] == 0x00.toByte()) {
            if (ignoredRequests > 0) {
                ignoredRequests--
                return emptyList()
            }
            channel.isIntroduced = connectionStatus == 0
            return listOf(bytes(0x01, 0x00, 0x04, 0x00, connectionStatus, connectionStatus shr 8, 0x02, 0x00))
        }
        // like the real ones, they only listen after that
        if (!channel.isIntroduced) return emptyList()
        return when (packet[4].toInt()) {
            0x0F -> listOfNotNull(
                if (saysWhoTheyAre) informationPacket() else null, capabilitiesPacket(), rolePacket(), batteryPacket(), earPacket()
            ) + controls.filterKeys { it !in silentControls }.map { (identifier, value) -> controlPacket(identifier, value) }
            0x30 -> listOf(keysPacket())
            0x09 -> onControl(channel, packet)
            0x1A -> {
                name = packet.copyOfRange(9, packet.size).decodeToString()
                listOf(informationPacket())
            }
            else -> emptyList()
        }
    }

    private fun onControl(channel: Channel, packet: ByteArray): List<ByteArray> {
        val identifier = ControlCommandIdentifier.fromByte(packet[6]) ?: return emptyList()
        val value = packet[7].toInt()
        if (identifier != LISTENING_MODE) {
            controls[identifier] = value
            return listOf(packet)
        }
        val previous = controls[LISTENING_MODE] ?: 2
        // off isn't one of the modes until it's allowed
        if (value == 1 && controls[ALLOW_OFF_OPTION] != 1) return listOf(controlPacket(LISTENING_MODE, previous))
        time.schedule(modeChangeDuration) {
            synchronized(this) { controls[LISTENING_MODE] = value }
            channel.deliver(controlPacket(LISTENING_MODE, value))
        }
        return listOf(controlPacket(LISTENING_MODE, previous))
    }

    private fun onAttRequest(request: ByteArray): List<ByteArray> {
        if (isAttMute) return emptyList()
        val handle = request[1].toInt()
        return when (request[0].toInt()) {
            0x0A -> listOf(attValues[handle]?.let { bytes(0x0B) + it } ?: bytes(0x01, 0x0A, handle, 0x00, 0x0A))
            0x12 -> {
                if (!ignoresAttWrites) attValues[handle] = request.copyOfRange(3, request.size)
                listOf(bytes(0x13))
            }
            else -> emptyList()
        }
    }

    /** Each packet is received whole, by one read, or by several when the buffer is too small: that's how L2CAP is on Android. */
    private inner class Channel(val psm: Int) : SimulatedChannel {
        private val inbox = time.Inbox<Any>()
        private val connected = time.Inbox<Any>()
        private var rest = ByteArray(0)
        private var packetCount = 0
        var isIntroduced = false

        @Volatile
        var wasOpened = false
            private set

        /** On the side of the phone, which only knows that the other one is gone when it tries to use it. */
        override val isConnected: Boolean
            get() = isOpened.also { if (it) whenAskedIfConnected() }

        @Volatile
        private var isOpened = false

        @Volatile
        private var isClosed = false

        @Volatile
        private var isLost = false

        val isOpen: Boolean
            get() = isOpened && !isLost

        init {
            synchronized(this@SimulatedAirPods) { channels += this }
        }

        override fun connect() {
            if (isClosed) throw IOException("bt socket closed")
            if (neverFinishesConnecting) connected.take()
            if (isClosed || refusesConnections) throw IOException("read failed, socket might closed or timeout, read ret: -1")
            synchronized(this@SimulatedAirPods) {
                controls -= silentControls
                wasOpened = true
                isOpened = true
                mostChannels = maxOf(mostChannels, channels.count { it.isOpen })
            }
            if (disappearsAfter == 0) lose()
        }

        override fun close() {
            isClosed = true
            isOpened = false
            connected.put(Unit)
            inbox.put(IOException("bt socket closed, read return: -1"))
        }

        fun finish() = connected.put(Unit)

        fun lose(isEndOfStream: Boolean = false) {
            isLost = true
            inbox.put(if (isEndOfStream) Unit else IOException("Software caused connection abort"))
        }

        fun deliver(packet: ByteArray) {
            if (isOpen) inbox.put(packet)
        }

        override val inputStream = object : InputStream() {
            override fun read(): Int = throw UnsupportedOperationException("the app reads whole packets")

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (rest.isEmpty()) {
                    if (isClosed) throw IOException("bt socket closed, read return: -1")
                    when (val item = inbox.take()) {
                        is IOException -> throw item
                        is ByteArray -> rest = item
                        else -> return -1
                    }
                }
                val count = rest.size.coerceAtMost(length)
                rest.copyInto(buffer, offset, 0, count)
                rest = rest.copyOfRange(count, rest.size)
                return count
            }
        }

        override val outputStream = object : OutputStream() {
            override fun write(byte: Int) = throw UnsupportedOperationException("the app sends whole packets")

            override fun write(packet: ByteArray) {
                if (!isOpen) throw IOException("Broken pipe")
                val answers = synchronized(this@SimulatedAirPods) {
                    if (psm == PSM_ATT) onAttRequest(packet)
                    else {
                        received += packet
                        packetCount++
                        if (isMute) emptyList() else onPacket(this@Channel, packet)
                    }
                }
                answers.forEach { deliver(it) }
                if (psm == PSM_AACP && packetCount >= disappearsAfter) lose()
            }
        }
    }
}
