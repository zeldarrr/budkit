package me.kavishdevar.librepods.simulation

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import me.kavishdevar.librepods.core.bluetooth.att.ATTHandle
import me.kavishdevar.librepods.core.devices.ConnectionState
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** The settings that go through another connection, which AirPods don't like to be kept open. */
class AttTest {
    @get:Rule
    val phone = SimulatedPhone()

    private val scope by lazy { CoroutineScope(phone.time + Job()) }

    private fun <T> run(during: Duration = 1.seconds, block: suspend () -> T): T? {
        val result = scope.async { runCatching { block() } }
        phone.time.settle()
        phone.advance(during)
        assertTrue("still not over after $during", result.isCompleted)
        @Suppress("OPT_IN_USAGE")
        return result.getCompleted().getOrThrow()
    }

    private fun connected() = phone.airPods().also { it.connect() }

    @Test
    fun `everything is read, and the connection is closed`() {
        val airPods = connected()
        airPods.attValues += mapOf(0x18 to bytes(1, 2, 3), 0x1B to bytes(1), 0x2A to bytes(9))
        run { airPods.app.loadATTCharacteristics() }
        val state = airPods.app.state.value
        assertArrayEquals(bytes(1, 2, 3), state.transparencyData)
        assertArrayEquals(bytes(9), state.hearingAidData)
        assertEquals(true, state.loudSoundReductionEnabled)
        assertEquals(1, airPods.openChannels)
    }

    @Test
    fun `one that they refuse doesn't prevent the others`() {
        val airPods = connected()
        airPods.attValues[0x2A] = bytes(9)
        run { airPods.app.loadATTCharacteristics() }
        assertArrayEquals(bytes(9), airPods.app.state.value.hearingAidData)
        assertEquals(1, airPods.openChannels)
    }

    @Test
    fun `an empty value`() {
        val airPods = connected()
        airPods.attValues += mapOf(0x18 to bytes(), 0x1B to bytes(), 0x2A to bytes())
        run { airPods.app.loadATTCharacteristics() }
        assertFalse(airPods.app.state.value.loudSoundReductionEnabled == true)
    }

    @Test
    fun `AirPods that don't answer are only waited for 5 seconds`() {
        val airPods = connected()
        airPods.isAttMute = true
        val read = scope.async { airPods.app.readATTCharacteristic(ATTHandle.HEARING_AID) }
        phone.time.settle()
        phone.advance(4.seconds)
        assertFalse(read.isCompleted)
        assertEquals(2, airPods.openChannels)
        phone.advance(2.seconds)
        @Suppress("OPT_IN_USAGE")
        assertNull(read.getCompleted())
        assertEquals(1, airPods.openChannels)
        assertEquals(ConnectionState.CONNECTED, airPods.app.connectionState.value)
        // the next one doesn't wait for the previous one
        airPods.isAttMute = false
        airPods.attValues[0x2A] = bytes(4)
        assertArrayEquals(bytes(4), run { airPods.app.readATTCharacteristic(ATTHandle.HEARING_AID) })
    }

    @Test
    fun `whoever waited for it leaves`() {
        val airPods = connected()
        airPods.isAttMute = true
        val job = scope.launch { airPods.app.loadATTCharacteristics() }
        phone.time.settle()
        assertEquals(2, airPods.openChannels)
        job.cancel()
        phone.time.settle()
        assertEquals(1, airPods.openChannels)
        assertTrue(job.isCompleted)
    }

    @Test
    fun `a value that is written is read again`() {
        val airPods = connected()
        assertEquals(true, run { airPods.app.writeATTCharacteristic(ATTHandle.LOUD_SOUND_REDUCTION, bytes(1)) })
        assertEquals(true, airPods.app.state.value.loudSoundReductionEnabled)
        assertArrayEquals(bytes(1), airPods.attValues[0x1B])
    }

    @Test
    fun `a value that they accept and ignore isn't shown`() {
        val airPods = connected()
        airPods.attValues[0x1B] = bytes(0)
        airPods.ignoresAttWrites = true
        assertEquals(false, run { airPods.app.writeATTCharacteristic(ATTHandle.LOUD_SOUND_REDUCTION, bytes(1)) })
        assertEquals(false, airPods.app.state.value.loudSoundReductionEnabled)
    }

    @Test
    fun `AirPods that aren't there`() {
        val airPods = phone.airPods { refusesConnections = true }
        assertEquals(false, run { airPods.app.writeATTCharacteristic(ATTHandle.LOUD_SOUND_REDUCTION, bytes(1)) })
        assertNull(run { airPods.app.readATTCharacteristic(ATTHandle.TRANSPARENCY) })
        assertNull(airPods.app.state.value.loudSoundReductionEnabled?.takeIf { it })
    }

    @Test
    fun `ten at once wait for each other`() {
        val airPods = connected()
        airPods.attValues[0x18] = bytes(5)
        val reads = List(10) { scope.async { airPods.app.readATTCharacteristic(ATTHandle.TRANSPARENCY) } }
        phone.time.settle()
        phone.advance(1.seconds)
        @Suppress("OPT_IN_USAGE")
        reads.forEach { assertArrayEquals(bytes(5), it.getCompleted()) }
        assertEquals(1, airPods.mostChannels - 1)
    }

    @Test
    fun `a screen that stays open follows the value, and lets go of it when it's closed`() {
        val airPods = connected()
        val job = airPods.app.observeATTCharacteristic(ATTHandle.HEARING_AID)
        for (value in 1..5) {
            airPods.attValues[0x2A] = bytes(value)
            phone.advance(1100.milliseconds)
            assertArrayEquals(bytes(value), airPods.app.state.value.hearingAidData)
        }
        job.cancel()
        phone.time.settle()
        airPods.attValues[0x2A] = bytes(99)
        phone.advance(10.seconds)
        assertArrayEquals(bytes(5), airPods.app.state.value.hearingAidData)
        assertEquals(1, airPods.openChannels)
    }
}
