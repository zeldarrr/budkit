package me.kavishdevar.librepods.simulation

import me.kavishdevar.librepods.core.bluetooth.aacp.types.AudioSourceType
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier.CONVERSATION_DETECT_CONFIG
import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier.LISTENING_MODE
import me.kavishdevar.librepods.core.bluetooth.aacp.types.MagicKeyType
import me.kavishdevar.librepods.core.data.apple.AppleCache
import me.kavishdevar.librepods.core.devices.AirPodsModel
import me.kavishdevar.librepods.core.devices.BatteryComponent
import me.kavishdevar.librepods.core.devices.ComponentStatus
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.core.devices.DeviceComponent
import me.kavishdevar.librepods.database.Converters
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.random.Random
import kotlin.time.Duration.Companion.seconds

/** Packets that real AirPods never sent, or not yet. */
class OddPacketsTest {
    @get:Rule
    val phone = SimulatedPhone()

    private fun connected(configure: SimulatedAirPods.() -> Unit = {}) = phone.airPods(configure).also { it.connect() }

    private fun SimulatedAirPods.control(identifier: ControlCommandIdentifier) = app.state.value.controlStates[identifier]?.get(0)?.toInt()

    /** The app still understands them, and what it knows makes sense. */
    private fun assertFine(airPods: SimulatedAirPods, clue: String) {
        assertEquals(clue, ConnectionState.CONNECTED, airPods.app.connectionState.value)
        val state = airPods.app.state.value
        assertTrue("$clue: ${state.battery}", state.battery.all { it.level in 0..100 })
        assertTrue(clue, Integer.bitCount(airPods.app.listeningModeCycle) >= 2)
        assertTrue(clue, state.aacpPackets.size <= 500)
        // it can be saved
        val cache = AppleCache(state.capabilities, state.magicKeys, state.controlStates, state.battery)
        assertEquals(clue, cache.battery, Converters.bytesToAppleCache(Converters.appleCacheToBytes(cache)).battery)

        val level = if (airPods.batteries.first().level == 55) 56 else 55
        airPods.sendBatteries(SimulatedBattery(SimulatedBattery.LEFT, level, SimulatedBattery.NOT_CHARGING))
        assertEquals(clue, level, airPods.app.state.value.battery.first { it.component == BatteryComponent.LEFT }.level)
    }

    @Test
    fun `every message cut at every length`() {
        val airPods = connected()
        val messages = listOf(
            airPods.informationPacket(), airPods.batteryPacket(), airPods.earPacket(), airPods.rolePacket(), airPods.keysPacket(),
            airPods.controlPacket(LISTENING_MODE, 3), message(0x02, 3, 0x01, 1, 0x03, 0, 0, 0, 1, 0x21, 1), message(0x4B, 2, 0, 1, 3),
            message(0x19, 5, 1), message(0x57, hex("07 00 02 02 02 50 48 32 32")), message(0x0E, 1, 2, 3, 4, 5, 6, 2, 0),
            message(0x2E, 0, 0, 2, 1, 2, 3, 4, 5, 6, 0, 0, 7, 8, 9, 10, 11, 12, 0, 0), message(0x11, ByteArray(40) { 65 }),
            message(0x53, bytes(0x84, 0, 2, 2, 1, 1) + ByteArray(128)), message(0x63, 5, 0, 1, 2, 10, 20, 30), message(0x0C, 1, 2, 3, 4, 5, 6, 7, 8),
            message(0x58, bytes(1, 0) + ByteArray(14) + bytes(1, 0, 0, 0, 3, 7, 7, 7)), message(0x17, 0, 0, 0x10, 0, 2, 0, 8, 1),
            bytes(0x01, 0, 4, 0, 0, 0, 2, 0)
        )
        for (whole in messages) for (length in 1..whole.size) airPods.send(whole.copyOf(length))
        assertFine(airPods, "cut messages")
    }

    @Test
    fun `every opcode, with nothing, little, and a lot`() {
        val airPods = connected()
        val random = Random(1)
        for (opcode in 0..255) {
            for (size in listOf(0, 1, 2, 3, 7, 40, 1018)) {
                airPods.send(message(opcode, ByteArray(size)), message(opcode, ByteArray(size) { -1 }), message(opcode, random.nextBytes(size)))
            }
            assertFine(airPods, "opcode $opcode")
        }
    }

    @Test
    fun `thousands of random packets`() {
        for (seed in 1..4) {
            val airPods = connected()
            val random = Random(seed)
            repeat(2_000) { round ->
                val packet = when (random.nextInt(4)) {
                    0 -> random.nextBytes(random.nextInt(1, 60)).also { if (it[0] == 0x02.toByte()) it[0] = 0x05 } // not a goodbye
                    1 -> message(random.nextInt(256), random.nextBytes(random.nextInt(0, 64)))
                    // the ones that the app understands, with something wrong in them
                    2 -> listOf(airPods.informationPacket(), airPods.batteryPacket(), airPods.keysPacket(), airPods.earPacket(), message(0x17, 0, 0, 0x10, 0, 4, 0, 0x42, 2, 8, 1))
                        .random(random).also { it[random.nextInt(4, it.size)] = random.nextInt().toByte() }
                    else -> message(0x09, random.nextInt(256), random.nextInt(256), random.nextInt(256), 0, 0)
                }
                airPods.send(packet)
                if (round % 250 == 0) assertFine(airPods, "seed $seed, round $round")
            }
            assertFine(airPods, "seed $seed")
        }
    }

    @Test
    fun `settings and values of the future`() {
        val airPods = connected()
        val before = airPods.app.state.value.controlStates
        airPods.send(message(0x09, 0x7E, 1, 0, 0, 0), message(0x09, 0xFF, 1, 0, 0, 0), message(0x09))
        assertEquals(before, airPods.app.state.value.controlStates)
        airPods.sendControl(CONVERSATION_DETECT_CONFIG, 1)
        assertEquals(1, airPods.control(CONVERSATION_DETECT_CONFIG))
    }

    @Test
    fun `two packets that come together, and one that comes in two parts`() {
        val airPods = connected()
        // the first one counts, AirPods say the rest again when it changes
        airPods.send(airPods.controlPacket(LISTENING_MODE, 4) + airPods.controlPacket(CONVERSATION_DETECT_CONFIG, 1))
        assertEquals(4, airPods.control(LISTENING_MODE))

        val battery = airPods.batteryPacket()
        val known = airPods.app.state.value.battery
        airPods.send(battery.copyOfRange(0, 9), battery.copyOfRange(9, battery.size))
        assertEquals(known, airPods.app.state.value.battery)
        assertFine(airPods, "parts")
    }

    @Test
    fun `a packet larger than any other`() {
        val airPods = connected()
        airPods.send(message(0x1D, ByteArray(5000) { 65 }), message(0x04, ByteArray(3000) { 4 }))
        assertEquals("AirPods", airPods.app.metadata.value.name)
        assertFine(airPods, "large")
    }

    @Test
    fun `everything said before the handshake, or in the wrong order`() {
        val airPods = phone.airPods()
        airPods.connect(then = 0.seconds)
        // before the role, which it depends on
        airPods.isLeftPrimary = false
        airPods.send(airPods.controlPacket(LISTENING_MODE, 3), airPods.batteryPacket(), airPods.keysPacket(), airPods.rolePacket(), airPods.informationPacket())
        airPods.sendPlaces(left = IN_CASE, right = IN_EAR)
        phone.advance(2.seconds)
        assertTrue(airPods.app.aacpReady.value)
        val places = airPods.app.state.value.componentState.associate { it.component to it.status }
        assertEquals(mapOf(DeviceComponent.LEFT to ComponentStatus.IN_CASE, DeviceComponent.RIGHT to ComponentStatus.IN_EAR), places)
        assertFine(airPods, "wrong order")
    }

    @Test
    fun `the same thing said 100 times isn't a change`() {
        val airPods = connected()
        airPods.send(airPods.keysPacket(), airPods.capabilitiesPacket())
        val before = airPods.app.state.value
        repeat(100) {
            airPods.send(airPods.keysPacket(), airPods.capabilitiesPacket(), airPods.earPacket(), airPods.controlPacket(LISTENING_MODE, 2))
        }
        val after = airPods.app.state.value
        assertEquals(before.magicKeys, after.magicKeys)
        assertEquals(before.controlStates, after.controlStates)
        assertEquals(before.capabilities, after.capabilities)
        assertEquals(before.componentState, after.componentState)
    }

    @Test
    fun `keys of the wrong size aren't keys`() {
        val airPods = connected()
        airPods.send(
            message(0x31, 1, 0x01, 0, 0, 0),
            message(0x31, bytes(1, 0x01, 0, 200, 0) + ByteArray(200)),
            message(0x31, bytes(2, 0x04, 0, 5, 0) + ByteArray(5) + bytes(0x01, 0, 15, 0) + ByteArray(15)),
            message(0x31, bytes(1, 0x02, 0, 16, 0) + ByteArray(16))
        )
        assertArrayEquals(airPods.irk, airPods.app.state.value.magicKeys[MagicKeyType.IRK])
        assertArrayEquals(airPods.encryptionKey, airPods.app.state.value.magicKeys[MagicKeyType.ENC_KEY])
    }

    @Test
    fun `other devices that are connected to them`() {
        val airPods = connected()
        airPods.send(message(0x2E, 0, 0, 2, 0xA, 0xB, 0xC, 0xD, 0xE, 0xF, 1, 0, 1, 2, 3, 4, 5, 6, 0, 0))
        assertEquals(listOf("0A:0B:0C:0D:0E:0F", "01:02:03:04:05:06"), airPods.app.state.value.connectedDevices.map { it.macAddress.value })
        // it says that there are more than it has
        airPods.send(message(0x2E, 0, 0, 200, 0xA, 0xB, 0xC, 0xD, 0xE, 0xF, 1, 0, 1, 2, 3))
        assertEquals(1, airPods.app.state.value.connectedDevices.size)
        // from the first one, its address is the other way round there
        airPods.send(message(0x11, bytes(0xF, 0xE, 0xD, 0xC, 0xB, 0xA) + "btName iPad SetOwnershipToFalse".toByteArray()))
        assertEquals("iPad", airPods.app.state.value.connectedDevices.single().type)
        // from one that nobody knows
        airPods.send(message(0x11, bytes(9, 9, 9, 9, 9, 9) + "iPhone ShowNearbyUI".toByteArray()))
        airPods.send(message(0x0E, 0xA, 0xB, 0xC, 0xD, 0xE, 0xF, 0x33, 0))
        assertEquals(AudioSourceType.UNKNOWN, airPods.app.state.value.audioSource.type)
        airPods.disappear()
        assertTrue(airPods.app.state.value.connectedDevices.isEmpty())
    }

    @Test
    fun `an unknown model has every setting, and an old one few`() {
        val unknown = connected { modelNumber = "A9999" }
        assertEquals(AirPodsModel.UNKNOWN, unknown.app.metadata.value.model)
        assertEquals("A9999", unknown.app.metadata.value.modelNumber)
        assertFine(unknown, "unknown model")

        val old = connected {
            modelNumber = "A1523"
            controls.clear()
        }
        assertEquals(AirPodsModel.AIRPODS_1, old.app.metadata.value.model)
        assertNull(old.app.listeningMode)
        assertFine(old, "old model")
    }

    @Test
    fun `AirPods that never say who they are`() {
        val airPods = connected { saysWhoTheyAre = false }
        assertEquals("Bluetooth name", airPods.app.metadata.value.name)
        assertEquals(AirPodsModel.UNKNOWN, airPods.app.metadata.value.model)
        assertTrue(airPods.app.aacpReady.value)
    }
}
