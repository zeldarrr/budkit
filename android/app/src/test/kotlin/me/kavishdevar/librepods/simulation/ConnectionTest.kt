package me.kavishdevar.librepods.simulation

import me.kavishdevar.librepods.core.bluetooth.aacp.types.ControlCommandIdentifier.LISTENING_MODE
import me.kavishdevar.librepods.core.bluetooth.aacp.types.MagicKeyType
import me.kavishdevar.librepods.core.devices.AirPodsModel
import me.kavishdevar.librepods.core.devices.BatteryStatus
import me.kavishdevar.librepods.core.devices.ConnectionState
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class ConnectionTest {
    @get:Rule
    val phone = SimulatedPhone()

    private fun assertConnected(airPods: SimulatedAirPods) {
        assertEquals(ConnectionState.CONNECTED, airPods.app.connectionState.value)
        assertTrue(airPods.app.aacpReady.value)
        assertEquals(1, airPods.openChannels)
        assertEquals(3, airPods.app.state.value.battery.size)
        assertEquals(2, airPods.app.state.value.componentState.size)
        assertEquals(2, airPods.app.state.value.controlStates[LISTENING_MODE]?.get(0)?.toInt())
    }

    private fun assertDisconnected(airPods: SimulatedAirPods) {
        assertEquals(ConnectionState.DISCONNECTED, airPods.app.connectionState.value)
        assertFalse(airPods.app.aacpReady.value)
        assertFalse(airPods.app.aacp.isConnected)
        assertEquals(0, airPods.openChannels)
        assertTrue(airPods.app.state.value.controlStates.isEmpty())
        assertTrue(airPods.app.state.value.battery.all { it.status == BatteryStatus.DISCONNECTED })
    }

    @Test
    fun `everything AirPods say when they connect is known`() {
        val airPods = phone.airPods { name = "Mes AirPods \uD83C\uDFA7" }
        assertTrue(airPods.connect())
        assertConnected(airPods)
        assertEquals("Mes AirPods \uD83C\uDFA7", airPods.app.metadata.value.name)
        assertEquals(AirPodsModel.AIRPODS_PRO_3, airPods.app.metadata.value.model)
        assertEquals("SERIALLEFT", airPods.app.metadata.value.leftSerialNumber)
        assertArrayEquals(airPods.encryptionKey, airPods.app.state.value.magicKeys[MagicKeyType.ENC_KEY])
    }

    @Test
    fun `cut after each packet of the handshake, and connected again right after`() {
        for (count in 0..6) {
            val airPods = phone.airPods { disappearsAfter = count }
            airPods.connect(then = 20.seconds)
            // the app sends 5 packets, and nothing more by itself
            if (count <= 5) assertDisconnected(airPods) else assertConnected(airPods)
            airPods.disappearsAfter = Int.MAX_VALUE
            assertTrue("after $count", airPods.connect())
            assertConnected(airPods)
        }
    }

    @Test
    fun `AirPods that wake up slowly`() {
        val airPods = phone.airPods { ignoredRequests = 3 }
        airPods.connect(then = 20.seconds)
        assertConnected(airPods)
        assertEquals(4, airPods.packets.count { it[0] == 0x00.toByte() })
        // it goes on where it is, it doesn't start again
        phone.advance(60.seconds)
        assertEquals(4, airPods.packets.count { it[0] == 0x00.toByte() })
    }

    @Test
    fun `AirPods that refuse at first`() {
        val airPods = phone.airPods { connectionStatus = 0x0104 }
        airPods.connect(then = 5.seconds)
        assertFalse(airPods.app.aacpReady.value)
        airPods.connectionStatus = 0
        phone.advance(5.seconds)
        assertConnected(airPods)
    }

    @Test
    fun `AirPods that never say anything aren't kept`() {
        val airPods = phone.airPods { isMute = true }
        assertTrue(airPods.connect())
        // nothing works yet, and nothing says that it does
        assertFalse(airPods.app.aacpReady.value)
        phone.advance(60.seconds)
        assertDisconnected(airPods)
        assertEquals(5, airPods.packets.count { it[0] == 0x00.toByte() })

        airPods.isMute = false
        airPods.connect()
        assertConnected(airPods)
    }

    @Test
    fun `AirPods that refuse the connection, then don't`() {
        val airPods = phone.airPods { refusesConnections = true }
        repeat(3) {
            assertFalse(airPods.connect())
            assertDisconnected(airPods)
        }
        assertEquals(0, airPods.packets.size)
        airPods.refusesConnections = false
        assertTrue(airPods.connect())
        assertConnected(airPods)
    }

    @Test
    fun `a connection that never ends to be made is given up`() {
        val airPods = phone.airPods { neverFinishesConnecting = true }
        airPods.connect(then = 14.seconds)
        assertEquals(ConnectionState.CONNECTING, airPods.app.connectionState.value)
        phone.advance(2.seconds)
        assertDisconnected(airPods)

        airPods.neverFinishesConnecting = false
        assertTrue(airPods.connect())
        // nothing is left that would close this one
        phone.advance(60.seconds)
        assertConnected(airPods)
    }

    @Test
    fun `disconnect while it connects`() {
        val airPods = phone.airPods { neverFinishesConnecting = true }
        airPods.connect(then = 2.seconds)
        airPods.app.disconnect()
        phone.time.settle()
        assertDisconnected(airPods)
        assertTrue(airPods.app.isDisconnectedOnPurpose)
        phone.advance(30.seconds)
        assertDisconnected(airPods)
    }

    @Test
    fun `disconnect just before it connects`() {
        val airPods = phone.airPods()
        airPods.whenOpening = {
            airPods.whenOpening = {}
            airPods.app.disconnect()
        }
        assertFalse(airPods.connect())
        assertDisconnected(airPods)
        assertTrue(airPods.app.isDisconnectedOnPurpose)
    }

    @Test
    fun `disconnect at any moment of the handshake`() {
        for (step in 0..12) {
            val airPods = phone.airPods { ignoredRequests = 1 }
            airPods.connect(then = 150.milliseconds * step)
            airPods.app.disconnect()
            phone.time.settle()
            assertDisconnected(airPods)
            val sent = airPods.packets.size
            phone.advance(30.seconds)
            assertDisconnected(airPods)
            assertEquals("step $step", sent, airPods.packets.size)
        }
    }

    @Test
    fun `lost as soon as it's there`() {
        val airPods = phone.airPods()
        // just after the app looked whether it's connected, and before it writes that it is
        val looks = AtomicInteger()
        airPods.whenAskedIfConnected = {
            if (looks.incrementAndGet() == 2) {
                airPods.whenAskedIfConnected = {}
                phone.time.whileSettling { airPods.loseNow() }
            }
        }
        airPods.connect()
        assertDisconnected(airPods)
    }

    @Test
    fun `two connections at once are only one`() {
        val airPods = phone.airPods { neverFinishesConnecting = true }
        airPods.connect(then = 1.seconds)
        val results = mutableListOf<Boolean>()
        val second = thread { results += airPods.app.connect() }
        while (second.state != Thread.State.BLOCKED) Thread.onSpinWait()

        airPods.finishConnecting()
        second.join()
        phone.advance(1.seconds)
        assertEquals(listOf(true), results)
        assertEquals(1, airPods.connectionCount)
        assertConnected(airPods)
    }

    @Test
    fun `200 connections, ended in every way`() {
        val airPods = phone.airPods()
        repeat(200) { index ->
            airPods.isMute = index % 7 == 3
            airPods.disappearsAfter = if (index % 11 == 5) index % 5 else Int.MAX_VALUE
            airPods.connect(then = 100.milliseconds * (index % 10))
            when (index % 4) {
                0 -> airPods.app.disconnect()
                1 -> airPods.disappear()
                2 -> airPods.disappear(isEndOfStream = true)
                3 -> airPods.app.onConnectionLost()
            }
            phone.time.settle()
            assertDisconnected(airPods)
        }
        airPods.isMute = false
        airPods.disappearsAfter = Int.MAX_VALUE
        airPods.connect()
        // none of the previous ones comes back to end this one
        phone.advance(60.seconds)
        assertConnected(airPods)
        assertEquals(1, airPods.packets.takeLast(5).count { it[0] == 0x00.toByte() })
    }

    @Test
    fun `AirPods that say goodbye`() {
        val airPods = phone.airPods()
        airPods.connect()
        airPods.send(bytes(0x02, 0x00, 0x04, 0x00, 0x00, 0x00))
        assertDisconnected(airPods)
        assertFalse(airPods.app.isDisconnectedOnPurpose)
    }

    @Test
    fun `lost in the middle of a command`() {
        val airPods = phone.airPods()
        airPods.connect()
        airPods.disappearsAfter = airPods.packets.size + 1
        // it left the phone, nobody knows whether it arrived
        airPods.app.setListeningMode(3)
        phone.time.settle()
        assertDisconnected(airPods)
        assertFalse(airPods.app.setListeningMode(4))
        assertTrue(airPods.app.state.value.controlStates.isEmpty())
        assertEquals(null, airPods.app.listeningMode)

        airPods.disappearsAfter = Int.MAX_VALUE
        airPods.connect()
        assertConnected(airPods)
    }

    @Test
    fun `two AirPods at once don't mix`() {
        val first = phone.airPods { name = "First" }
        val second = phone.airPods {
            name = "Second"
            modelNumber = "A2084"
            controls[LISTENING_MODE] = 3
        }
        first.connect()
        second.connect()
        first.sendPlaces(IN_EAR, IN_CASE)
        second.sendPlaces(OUT_OF_EAR, OUT_OF_EAR)
        first.app.setListeningMode(4)
        phone.advance(2.seconds)

        assertEquals("First" to AirPodsModel.AIRPODS_PRO_3, first.app.metadata.value.let { it.name to it.model })
        assertEquals("Second" to AirPodsModel.AIRPODS_PRO_1, second.app.metadata.value.let { it.name to it.model })
        assertEquals(4, first.app.state.value.controlStates[LISTENING_MODE]?.get(0)?.toInt())
        assertEquals(3, second.app.state.value.controlStates[LISTENING_MODE]?.get(0)?.toInt())
        assertEquals(emptyList<Int>(), second.sentValues(LISTENING_MODE))

        first.disappear()
        assertDisconnected(first)
        assertEquals(ConnectionState.CONNECTED, second.app.connectionState.value)
        assertTrue(second.app.aacpReady.value)
        assertEquals(3, second.app.state.value.battery.count { it.status != BatteryStatus.CHARGING })
    }

    @Test
    fun `connecting again what is connected changes nothing`() {
        val airPods = phone.airPods()
        repeat(5) { assertTrue(airPods.connect()) }
        assertEquals(1, airPods.connectionCount)
        assertConnected(airPods)
    }

    @Test
    fun `what an old connection still had to say doesn't end the new one`() {
        val airPods = phone.airPods { ignoredRequests = 100 }
        airPods.connect()
        airPods.app.onConnectionLost()
        airPods.ignoredRequests = 0
        // the attempts of the first one were going on
        airPods.connect(then = 100.milliseconds)
        phone.advance(30.seconds)
        assertConnected(airPods)
        assertEquals(2, airPods.connectionCount)
    }
}
