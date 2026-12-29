package me.kavishdevar.librepods.simulation

import com.google.protobuf.ByteString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import me.kavishdevar.librepods.core.bluetooth.aacp.rtbuddy.proto.SensorDataWX
import me.kavishdevar.librepods.core.bluetooth.aacp.rtbuddy.proto.SensorCommand
import me.kavishdevar.librepods.core.bluetooth.aacp.rtbuddy.proto.SensorServiceType
import me.kavishdevar.librepods.core.bluetooth.aacp.types.AppleEvent
import me.kavishdevar.librepods.core.data.StemPressBud
import me.kavishdevar.librepods.core.data.StemPressType
import me.kavishdevar.librepods.core.data.apple.BuddyState
import me.kavishdevar.librepods.core.devices.MicrophoneUser
import me.kavishdevar.librepods.tools.headTurns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Head tracking, the heart rate, presses and the microphone. */
class SensorsTest {
    @get:Rule
    val phone = SimulatedPhone()

    private fun sensor(service: SensorServiceType, payload: ByteArray): SensorDataWX = SensorDataWX.newBuilder()
        .setCommand(SensorCommand.newBuilder().setService(service).setPayload(ByteString.copyFrom(payload))).build()

    /** The service and the interval in microseconds of each request. */
    private fun SimulatedAirPods.requests() = packetsOf(0x17).map { packet ->
        val settings = SensorDataWX.parseFrom(packet.copyOfRange(12, packet.size)).serviceSettings
        val interval = settings.configuration.toByteArray().drop(1).foldRight(0) { byte, all -> (all shl 8) or (byte.toInt() and 0xFF) }
        settings.service to interval
    }

    /** @param turning in rad/s */
    private fun motion(version: Int = 5, turning: Int = 0) = ByteArray(9 + 47).also {
        it[9] = version.toByte()
        it[9 + 13] = 100
        it[9 + 18] = (turning * 2).toByte()
    }

    private fun heartRate(bpm: Int, isInvalid: Boolean = false) = ByteArray(18).also {
        it[1] = bpm.toByte()
        it[17] = if (isInvalid) 1 else 0
    }

    @Test
    fun `reports go on until everyone who needs them stopped`() {
        val airPods = phone.airPods()
        airPods.connect()
        airPods.app.startHeadTracking("guide", maxInterval = 20.milliseconds)
        airPods.app.startHeadTracking("screen")
        assertEquals(BuddyState.WAITING, airPods.app.state.value.headTrackingState)
        airPods.send(airPods.sensorPacket(sensor(SensorServiceType.DEVMOTION6, motion())))
        assertEquals(BuddyState.ACTIVE, airPods.app.state.value.headTrackingState)

        airPods.app.stopHeadTracking("screen")
        airPods.app.stopHeadTracking("screen")
        airPods.app.stopHeadTracking("someone who never started")
        assertEquals(BuddyState.ACTIVE, airPods.app.state.value.headTrackingState)
        airPods.app.stopHeadTracking("guide")
        assertEquals(BuddyState.INACTIVE, airPods.app.state.value.headTrackingState)
        // the one who needs them the most often decides
        assertEquals(listOf(20_000, 20_000, 0), airPods.requests().map { it.second })
    }

    @Test
    fun `the gyroscope is only on while something looks at whether the head turns`() {
        val airPods = phone.airPods()
        airPods.connect()
        airPods.sendPlaces(left = IN_EAR, right = IN_EAR)
        assertEquals(emptyList<Int>(), airPods.requests().map { it.second })

        var turns = 0
        val looking = Job()
        airPods.app.headTurns().onEach { turns++ }.launchIn(CoroutineScope(phone.time + looking))
        phone.advance(100.milliseconds)
        airPods.send(airPods.sensorPacket(sensor(SensorServiceType.DEVMOTION6, motion())))
        assertEquals(0, turns)
        airPods.send(airPods.sensorPacket(sensor(SensorServiceType.DEVMOTION6, motion(turning = 2))))
        phone.advance(100.milliseconds)
        assertEquals(1, turns)

        looking.cancel()
        phone.advance(100.milliseconds)
        assertEquals(0, airPods.requests().last().second)
        assertEquals(BuddyState.INACTIVE, airPods.app.state.value.headTrackingState)
    }

    @Test
    fun `a report that was still on its way when they were stopped`() {
        val airPods = phone.airPods()
        airPods.connect()
        val report = airPods.sensorPacket(sensor(SensorServiceType.DEVMOTION6, motion()))
        repeat(3) {
            airPods.app.startHeadTracking("screen")
            airPods.send(report)
            assertEquals(BuddyState.ACTIVE, airPods.app.state.value.headTrackingState)
            airPods.app.stopHeadTracking("screen")
            airPods.send(report)
            assertEquals(BuddyState.INACTIVE, airPods.app.state.value.headTrackingState)
        }
    }

    @Test
    fun `reports that make no sense don't count as reports`() {
        val airPods = phone.airPods()
        airPods.connect()
        airPods.app.startHeadTracking("screen")
        airPods.send(
            airPods.sensorPacket(sensor(SensorServiceType.DEVMOTION6, ByteArray(0))),
            airPods.sensorPacket(sensor(SensorServiceType.DEVMOTION6, ByteArray(56))),
            airPods.sensorPacket(sensor(SensorServiceType.DEVMOTION6, motion().copyOf(40))),
            airPods.sensorPacket(SensorDataWX.getDefaultInstance())
        )
        assertEquals(BuddyState.WAITING, airPods.app.state.value.headTrackingState)
    }

    @Test
    fun `each firmware has its own way to be asked`() {
        fun servicesOf(firmware: String): List<SensorServiceType> {
            val airPods = phone.airPods { this.firmware = firmware }
            airPods.connect()
            airPods.app.startHeadTracking("screen")
            airPods.app.startHr()
            return airPods.requests().map { it.first }
        }

        val old = listOf(SensorServiceType.ACTIVITY, SensorServiceType.HEARTRATE)
        val recent = listOf(SensorServiceType.DEVMOTION6, SensorServiceType.HEARTRATE)
        val newest = listOf(SensorServiceType.DEVMOTION6, SensorServiceType.HEARTRATE_COMMAND)
        // 0x610220, 0x810023, 0x91...
        assertEquals(old, servicesOf("6357536"))
        assertEquals(recent, servicesOf("8454371"))
        assertEquals(newest, servicesOf("${0x910012}"))
        assertEquals(newest, servicesOf("${0x9A0012}"))
        // the next one, that starts with a 1
        assertEquals(newest, servicesOf("${0xA10012}"))
        assertEquals(recent, servicesOf("what is this"))
        assertEquals(recent, servicesOf(""))
    }

    @Test
    fun `a heart rate, and what isn't one`() {
        val airPods = phone.airPods()
        airPods.connect()
        assertTrue(airPods.app.startHr())
        airPods.send(airPods.sensorPacket(sensor(SensorServiceType.HEARTRATE, heartRate(200))))
        assertEquals(200, airPods.app.state.value.currentHeartRate?.bpm)
        assertEquals(BuddyState.ACTIVE, airPods.app.state.value.hrmState)
        airPods.send(
            airPods.sensorPacket(sensor(SensorServiceType.HEARTRATE, heartRate(90, isInvalid = true))),
            airPods.sensorPacket(sensor(SensorServiceType.HEARTRATE, ByteArray(17) { 80 })),
            airPods.sensorPacket(sensor(SensorServiceType.HEARTRATE, ByteArray(0)))
        )
        assertEquals(200, airPods.app.state.value.currentHeartRate?.bpm)

        // the sensor doesn't touch the skin anymore
        airPods.disappear()
        assertNull(airPods.app.state.value.currentHeartRate)
        assertEquals(BuddyState.INACTIVE, airPods.app.state.value.hrmState)
        assertFalse(airPods.app.startHr())
        assertEquals(BuddyState.INACTIVE, airPods.app.state.value.hrmState)
    }

    @Test
    fun `a heart rate of 0 isn't one`() {
        val airPods = phone.airPods()
        airPods.connect()
        airPods.app.startHr()
        airPods.send(airPods.sensorPacket(sensor(SensorServiceType.HEARTRATE, heartRate(0))))
        assertNull(airPods.app.state.value.currentHeartRate)
    }

    @Test
    fun `presses, and presses that don't exist`() {
        val airPods = phone.airPods()
        airPods.connect()
        val events = mutableListOf<AppleEvent>()
        val scope = CoroutineScope(phone.time + Job())
        airPods.app.events.onEach { events += it }.launchIn(scope)
        phone.time.settle()

        airPods.send(message(0x19, 0x05, 0x01))
        airPods.send(message(0x19, 0x08, 0x02))
        airPods.send(message(0x19, 0x09, 0x01), message(0x19, 0x05, 0x03), message(0x19, 0x05), message(0x19, 0x05, 0x01, 0x00))
        assertEquals(
            listOf(AppleEvent.StemPress(StemPressType.SINGLE_PRESS, StemPressBud.LEFT), AppleEvent.StemPress(StemPressType.LONG_PRESS, StemPressBud.RIGHT)),
            events
        )
    }

    @Test
    fun `the microphone stays on for the last one that uses it`() {
        val airPods = phone.airPods()
        airPods.connect()
        fun requests() = airPods.packetsOf(0x58).map { if (it[10] == 0.toByte()) "on" else "off" }

        airPods.app.requestMicrophoneStream(MicrophoneUser.INTERCOM)
        airPods.app.requestMicrophoneStream(MicrophoneUser.OTHER_APPS)
        airPods.app.endMicrophoneStream(MicrophoneUser.OTHER_APPS)
        airPods.app.endMicrophoneStream(MicrophoneUser.OTHER_APPS)
        assertEquals(listOf("on", "on"), requests())
        assertTrue(airPods.app.isMicrophoneInUse.value)
        airPods.app.endMicrophoneStream(MicrophoneUser.INTERCOM)
        assertEquals(listOf("on", "on", "off"), requests())
        // this is when the sound has to be repaired
        assertFalse(airPods.app.isMicrophoneInUse.value)

        // whoever used it before the connection was lost has to ask again
        airPods.app.requestMicrophoneStream(MicrophoneUser.INTERCOM)
        airPods.disappear()
        assertFalse(airPods.app.isMicrophoneInUse.value)
        airPods.connect(then = 2.seconds)
        airPods.forgetPackets()
        airPods.app.endMicrophoneStream(MicrophoneUser.INTERCOM)
        assertEquals(emptyList<String>(), requests())
    }
}
