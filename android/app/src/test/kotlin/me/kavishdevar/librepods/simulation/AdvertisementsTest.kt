package me.kavishdevar.librepods.simulation

import android.bluetooth.BluetoothDevice
import android.bluetooth.le.ScanRecord
import android.bluetooth.le.ScanResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import me.kavishdevar.librepods.core.bluetooth.MacAddress
import me.kavishdevar.librepods.core.bluetooth.ble.BLEManager
import me.kavishdevar.librepods.core.bluetooth.verifyRPA
import me.kavishdevar.librepods.core.data.apple.AccessoryState
import me.kavishdevar.librepods.core.devices.BatteryComponent
import me.kavishdevar.librepods.core.devices.BatteryStatus
import me.kavishdevar.librepods.core.devices.ComponentStatus
import me.kavishdevar.librepods.core.devices.ConnectionState
import me.kavishdevar.librepods.core.devices.Device
import me.kavishdevar.librepods.core.devices.DeviceComponent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.random.Random
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** What AirPods say to everyone nearby, received while the phone does something else. */
class AdvertisementsTest {
    @get:Rule
    val phone = SimulatedPhone()

    private val scope by lazy { CoroutineScope(phone.time + SupervisorJob()) }
    private val scanner get() = phone.bluetooth.bluetoothLeScanner

    private fun listen(vararg airPods: SimulatedAirPods, areKeysKnown: Boolean = true): BLEManager {
        val devices: Map<MacAddress, Device<*, *, *>> = airPods.associate { it.app.macAddress to it.app }
        return BLEManager(
            context = phone.context, scope = scope, scanMode = 2, reportDelay = 500, devices = MutableStateFlow(devices),
            irkMap = if (areKeysKnown) airPods.associate { it.app.macAddress to it.irk } else emptyMap(),
            encKeyMap = if (areKeysKnown) airPods.associate { it.app.macAddress to it.encryptionKey } else emptyMap(),
            dispatcher = phone.time
        ).also {
            it.start()
            phone.time.settle()
        }
    }

    @After
    fun stop() = scope.cancel()

    private fun receive(vararg advertisements: Pair<String, ByteArray?>, rssi: Int = -50, isDelivered: Boolean = true) {
        scanner.receive(*advertisements.map { (address, data) ->
            ScanResult(BluetoothDevice(address, null, null) { throw IllegalStateException() }, ScanRecord(data), rssi)
        }.toTypedArray())
        // Android gives them before the end of the delay when it has no room left
        if (isDelivered) scanner.deliver()
        phone.time.settle()
    }

    private fun SimulatedAirPods.advertise(data: ByteArray = budsAdvertisement(), isDelivered: Boolean = true) =
        receive(privateAddress() to data, isDelivered = isDelivered)

    private fun SimulatedAirPods.places() = app.state.value.componentState.associate { it.component to it.status }

    private fun SimulatedAirPods.levels() = app.state.value.battery.associate { it.component to it.level }

    @Test
    fun `the example of the Bluetooth specification`() {
        val irk = hex("ec 02 34 a3 57 c8 ad 05 34 10 10 a6 0a 39 7d 9b").reversedArray()
        assertTrue(verifyRPA("70:81:94:0D:FB:AA", irk))
        assertFalse(verifyRPA("70:81:94:0D:FB:AB", irk))
        assertFalse(verifyRPA("70:81:94:0D:FB:AA", irk.reversedArray()))
    }

    @Test
    fun `where the buds are, for every place and both primary buds`() {
        val airPods = phone.airPods()
        listen(airPods)
        val names = mapOf(IN_EAR to ComponentStatus.IN_EAR, OUT_OF_EAR to ComponentStatus.OUT_OF_EAR, IN_CASE to ComponentStatus.IN_CASE)
        for (isLeftPrimary in listOf(true, false)) for (left in names.keys) for (right in names.keys) {
            airPods.isLeftPrimary = isLeftPrimary
            airPods.left = left
            airPods.right = right
            airPods.advertise()
            assertEquals("$isLeftPrimary", mapOf(DeviceComponent.LEFT to names[left], DeviceComponent.RIGHT to names[right]), airPods.places())
            assertEquals(mapOf(BatteryComponent.CASE to 50, BatteryComponent.LEFT to 90, BatteryComponent.RIGHT to 80), airPods.levels())
            // the lid is only known in the case
            assertEquals(left == IN_CASE || right == IN_CASE, airPods.app.state.value.caseLidOpen)
        }
        assertEquals(ConnectionState.AVAILABLE, airPods.app.connectionState.value)
        assertEquals(AccessoryState.Disconnected, airPods.app.state.value.state)
        assertEquals(-50, airPods.app.signal.value?.rssi)
    }

    @Test
    fun `advertisements that are cut, random or empty`() {
        val airPods = phone.airPods()
        listen(airPods)
        val random = Random(7)
        val good = airPods.budsAdvertisement()
        val case = airPods.caseAdvertisement()
        for (length in 0..good.size) airPods.advertise(good.copyOf(length))
        for (length in 0..case.size) airPods.advertise(case.copyOf(length))
        receive(airPods.privateAddress() to null)
        repeat(3_000) {
            val data = when (random.nextInt(3)) {
                0 -> random.nextBytes(random.nextInt(0, 40))
                // only the levels, which then mean nothing
                1 -> good.copyOf(11) + random.nextBytes(16)
                else -> (if (random.nextBoolean()) good else case).copyOf().also { it[random.nextInt(it.size)] = random.nextInt().toByte() }
            }
            airPods.advertise(data)
            assertTrue("${data.toHexString()}: ${airPods.levels()}", airPods.levels().values.all { it in 0..100 })
        }
        airPods.advertise(airPods.budsAdvertisement(leftLevel = 12))
        assertEquals(12, airPods.levels()[BatteryComponent.LEFT])
    }

    @Test
    fun `the wrong key never gives levels that can't be`() {
        val airPods = phone.airPods()
        listen(airPods)
        airPods.advertise(airPods.budsAdvertisement(leftLevel = 42))
        for (seed in 1..200) {
            airPods.advertise(airPods.budsAdvertisement(key = Random(seed).nextBytes(16)))
            airPods.advertise(airPods.caseAdvertisement(key = Random(seed).nextBytes(16)))
            assertTrue("$seed: ${airPods.levels()}", airPods.levels().values.all { it in 0..100 })
        }
    }

    @Test
    fun `the AirPods of someone else change nothing`() {
        val airPods = phone.airPods()
        val stranger = phone.airPods {
            irk = ByteArray(16) { 99 }
            encryptionKey = ByteArray(16) { 98 }
        }
        listen(airPods)
        val before = airPods.app.state.value
        repeat(3_000) { index ->
            receive(stranger.privateAddress(index * 7919) to if (index % 2 == 0) stranger.budsAdvertisement(leftLevel = 1) else stranger.caseAdvertisement(leftLevel = 1))
        }
        assertSame(before, airPods.app.state.value)
        assertEquals(ConnectionState.DISCONNECTED, airPods.app.connectionState.value)
        assertNull(airPods.app.signal.value)
        // still heard among thousands of others
        airPods.advertise()
        assertEquals(ConnectionState.AVAILABLE, airPods.app.connectionState.value)
    }

    @Test
    fun `an address that was someone else's until the keys are known`() {
        val airPods = phone.airPods()
        val manager = listen(airPods, areKeysKnown = false)
        // nothing could be read, so nothing is listened to
        assertNull(scanner.settings)
        manager.updateEncKeyMap(mapOf(airPods.app.macAddress to airPods.encryptionKey))
        phone.time.settle()
        assertNotNull(scanner.settings)
        airPods.advertise()
        assertTrue(airPods.app.state.value.battery.isEmpty())

        manager.updateIrkMap(mapOf(airPods.app.macAddress to airPods.irk))
        airPods.advertise()
        assertEquals(90, airPods.levels()[BatteryComponent.LEFT])
    }

    @Test
    fun `a bad key of one doesn't hide the other ones`() {
        val broken = phone.airPods {
            irk = ByteArray(3)
            encryptionKey = ByteArray(0)
        }
        val airPods = phone.airPods { irk = ByteArray(16) { 55 } }
        listen(broken, airPods)
        airPods.advertise(airPods.budsAdvertisement(leftLevel = 61))
        assertEquals(61, airPods.levels()[BatteryComponent.LEFT])
        airPods.advertise(airPods.caseAdvertisement(caseLevel = 62))
        assertEquals(62, airPods.levels()[BatteryComponent.CASE])
    }

    @Test
    fun `the case alone gives its level, and doesn't say that the buds are there`() {
        val airPods = phone.airPods()
        val manager = listen(airPods)
        receive("11:22:33:44:55:66" to airPods.caseAdvertisement(leftLevel = 90, caseLevel = 33))
        assertEquals(33, airPods.levels()[BatteryComponent.CASE])
        assertEquals(ConnectionState.DISCONNECTED, airPods.app.connectionState.value)
        assertEquals(phone.time.now.inWholeMilliseconds, manager.lastSeen(airPods.app.macAddress))
        assertTrue(manager.getCandidateDevicesForProxConnect().isEmpty())
    }

    @Test
    fun `hearing the same thing again isn't a change`() {
        val airPods = phone.airPods()
        listen(airPods)
        airPods.advertise()
        val before = airPods.app.state.value
        repeat(50) { airPods.advertise() }
        assertEquals(before, airPods.app.state.value)
        assertTrue(before.battery.zip(airPods.app.state.value.battery).all { (old, new) -> old === new })
    }

    @Test
    fun `the lid opens, closes, and closes in silence`() {
        val airPods = phone.airPods {
            left = IN_CASE
            right = IN_CASE
        }
        listen(airPods)
        fun isOpen() = airPods.app.state.value.caseLidOpen

        airPods.advertise()
        assertTrue(isOpen())
        airPods.advertise(airPods.budsAdvertisement(isLidOpen = false))
        assertFalse(isOpen())

        airPods.advertise()
        // they go on saying it
        repeat(10) {
            phone.advance(4.seconds)
            airPods.advertise()
            assertTrue(isOpen())
        }
        phone.advance(5.seconds)
        assertTrue(isOpen())
        phone.advance(2.seconds)
        assertFalse(isOpen())
        // opening it again is a change
        airPods.advertise()
        assertTrue(isOpen())
        // taken out of the case, which is still open
        airPods.left = IN_EAR
        airPods.right = IN_EAR
        airPods.advertise()
        assertFalse(isOpen())
    }

    @Test
    fun `with the screen on, what is heard is known right away`() {
        val airPods = phone.airPods()
        listen(airPods)
        airPods.advertise(isDelivered = false)
        assertEquals(ConnectionState.DISCONNECTED, airPods.app.connectionState.value)
        phone.advance(1.seconds)
        assertEquals(ConnectionState.AVAILABLE, airPods.app.connectionState.value)
    }

    @Test
    fun `gone when nothing is heard anymore`() {
        val airPods = phone.airPods()
        val manager = listen(airPods)
        airPods.advertise()
        assertEquals(1, manager.getCandidateDevicesForProxConnect().size)
        phone.advance(4.seconds)
        assertEquals(ConnectionState.AVAILABLE, airPods.app.connectionState.value)
        phone.advance(6.seconds)
        assertEquals(ConnectionState.DISCONNECTED, airPods.app.connectionState.value)
        assertTrue(manager.getCandidateDevicesForProxConnect().isEmpty())
        airPods.advertise()
        assertEquals(ConnectionState.AVAILABLE, airPods.app.connectionState.value)
    }

    @Test
    fun `while they are connected, only the connection says where they are`() {
        val airPods = phone.airPods()
        val manager = listen(airPods)
        airPods.connect()
        airPods.sendPlaces(IN_EAR, IN_EAR)
        // an old one, or the other bud that says something else
        airPods.left = IN_CASE
        airPods.right = OUT_OF_EAR
        airPods.advertise()
        assertEquals(setOf(ComponentStatus.IN_EAR), airPods.places().values.toSet())
        assertEquals(ConnectionState.CONNECTED, airPods.app.connectionState.value)
        assertTrue(manager.getCandidateDevicesForProxConnect().isEmpty())
        // but the case can only speak for itself
        assertEquals(50, airPods.levels()[BatteryComponent.CASE])
    }

    @Test
    fun `two AirPods nearby`() {
        val first = phone.airPods()
        val second = phone.airPods {
            irk = ByteArray(16) { 77 }
            encryptionKey = ByteArray(16) { 78 }
            left = OUT_OF_EAR
            right = OUT_OF_EAR
        }
        val manager = listen(first, second)
        first.advertise(first.budsAdvertisement(leftLevel = 11))
        second.advertise(second.budsAdvertisement(leftLevel = 22))
        assertEquals(listOf(11, 22), listOf(first, second).map { it.levels()[BatteryComponent.LEFT] })
        // nobody wears the second ones
        assertEquals(listOf(first.app), manager.getCandidateDevicesForProxConnect().map { it.first })
    }

    @Test
    fun `nothing is listened to while the screen is off and they are connected`() {
        val airPods = phone.airPods()
        listen(airPods)
        assertNotNull(scanner.settings)
        airPods.connect()
        phone.turnScreen(false)
        phone.advance(9.seconds)
        assertNotNull(scanner.settings)
        phone.advance(2.seconds)
        assertNull(scanner.settings)
        // not even hours later
        phone.advance(300.minutes)
        assertNull(scanner.settings)
        phone.turnScreen(true)
        assertNotNull(scanner.settings)
    }

    @Test
    fun `less and less often while the screen is off and they aren't there`() {
        listen(phone.airPods())
        val delays = mutableListOf(scanner.settings?.reportDelay)
        phone.turnScreen(false)
        phone.advance(11.seconds)
        delays += scanner.settings?.reportDelay
        phone.advance(5.minutes)
        delays += scanner.settings?.reportDelay
        phone.turnScreen(true)
        delays += scanner.settings?.reportDelay
        assertEquals(listOf<Long?>(500, 10_000, 60_000, 500), delays)
        // turning it on and off changes nothing by itself
        val starts = scanner.startCount
        repeat(20) {
            phone.turnScreen(false)
            phone.advance(1.seconds)
            phone.turnScreen(true)
        }
        assertEquals(starts, scanner.startCount)
    }

    @Test
    fun `with the screen off, they aren't gone between two results`() {
        val airPods = phone.airPods()
        listen(airPods)
        phone.turnScreen(false)
        phone.advance(6.minutes)
        repeat(5) {
            airPods.advertise(isDelivered = false)
            phone.advance(60.seconds)
            assertEquals(ConnectionState.AVAILABLE, airPods.app.connectionState.value)
        }
        phone.advance(3.minutes)
        assertEquals(ConnectionState.DISCONNECTED, airPods.app.connectionState.value)
    }

    @Test
    fun `Android refuses to listen, stops, and Bluetooth goes off and on`() {
        val airPods = phone.airPods()
        scanner.refusals += IllegalStateException("App is scanning too frequently")
        scanner.refusals += IllegalStateException("App is scanning too frequently")
        listen(airPods)
        assertNull(scanner.settings)
        phone.advance(11.seconds)
        assertNotNull(scanner.settings)

        scanner.fail(errorCode = 2)
        phone.advance(29.seconds)
        assertNull(scanner.settings)
        phone.advance(2.seconds)
        assertNotNull(scanner.settings)

        repeat(3) {
            phone.turnBluetooth(false)
            assertNull(scanner.settings)
            phone.turnBluetooth(true)
            assertNotNull(scanner.settings)
        }
        airPods.advertise()
        assertEquals(ConnectionState.AVAILABLE, airPods.app.connectionState.value)
    }

    @Test
    fun `a bud that is charging, then full in the case`() {
        val airPods = phone.airPods {
            left = IN_CASE
            right = IN_CASE
        }
        listen(airPods)
        airPods.advertise(airPods.budsAdvertisement(leftLevel = 100, rightLevel = null, caseLevel = null))
        val left = airPods.app.state.value.battery.single()
        assertEquals(100 to BatteryStatus.CHARGING, left.level to left.status)
    }

    @Test
    fun `hundreds of addresses, one after the other`() {
        val airPods = phone.airPods()
        listen(airPods)
        for (random in 1..500) {
            receive(airPods.privateAddress(random * 104729) to airPods.budsAdvertisement(leftLevel = random % 100))
            assertEquals(random % 100, airPods.levels()[BatteryComponent.LEFT])
        }
    }
}
