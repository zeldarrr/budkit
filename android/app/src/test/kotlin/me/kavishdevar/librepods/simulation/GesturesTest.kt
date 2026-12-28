package me.kavishdevar.librepods.simulation

import com.google.protobuf.ByteString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import me.kavishdevar.librepods.core.bluetooth.aacp.rtbuddy.proto.SensorCommand
import me.kavishdevar.librepods.core.bluetooth.aacp.rtbuddy.proto.SensorDataWX
import me.kavishdevar.librepods.core.bluetooth.aacp.rtbuddy.proto.SensorServiceType
import me.kavishdevar.librepods.core.data.apple.AppleMotionReport
import me.kavishdevar.librepods.core.data.apple.BuddyState
import me.kavishdevar.librepods.core.devices.DeviceComponent
import me.kavishdevar.librepods.core.utils.GestureDetector
import me.kavishdevar.librepods.core.utils.GestureFeedback
import me.kavishdevar.librepods.core.utils.HeadFrame
import me.kavishdevar.librepods.core.utils.HeadTracking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.sin
import kotlin.random.Random

/** Yes and no with the head, to answer a call. Without the sounds, that need Android. */
class GesturesTest {
    @get:Rule
    val phone = SimulatedPhone()

    private val detector = GestureDetector(phone.time, phone.time)
    private val process = GestureDetector::class.java.getDeclaredMethod("processReport", AppleMotionReport::class.java).apply { isAccessible = true }

    init {
        // as if they were already loaded, and then they aren't played because they aren't
        GestureFeedback::class.java.getDeclaredField("soundId").apply { isAccessible = true }.set(GestureFeedback, 1)
        detector.startDetection("test", MutableStateFlow(null)) {}
    }

    @After
    fun reset() = HeadTracking.reset()

    /** @param velocity around the axis of the ears, and around the neck, in rad/s */
    private fun report(atMillis: Long, nod: Float, turn: Float): Boolean? {
        // the frame only swaps axes and signs
        val axes = List(3) { axis -> HeadFrame.LEFT.toHead(List(3) { if (it == axis) 1f else 0f }) }
        val rate = List(3) { axes[it][0] * nod + axes[it][2] * turn }
        return process.invoke(
            detector, AppleMotionReport(
                version = 5, flags = 0, sensorTimestampUs = (atMillis * 1000).toULong(), quaternion = listOf(0.1f, 0f, 0f, 0.995f), rotationRate = rate,
                biasCovariance = listOf(0f, 0f, 0f), auxiliaryStatus = null, gyroBias = null, userAcceleration = listOf(0f, 0f, 0f),
                filteredAcceleration = listOf(0f, 0f, 0f), quiescentNoise = 0f, quiescentMode = 0, sequence = 0, pitchDegrees = 0f, yawDegrees = 0f,
                dropped = false, headFrame = HeadFrame.LEFT
            )
        ) as Boolean?
    }

    /** Twice a second, for [duration] ms. Slow enough for no sound to be played. */
    private fun move(from: Long, duration: Long = 2_500, nod: Float = 0f, turn: Float = 0f): Boolean? {
        for (time in 0..duration step 20) {
            val velocity = sin(time / 1000f * 2 * Math.PI * 2).toFloat()
            report(from + time, nod * velocity, turn * velocity)?.let { return it }
        }
        return null
    }

    @Test
    fun `yes and no`() {
        assertEquals(true, move(from = 1_000, nod = 1.1f))
        assertNull(move(from = 60_000, duration = 200, nod = 1.1f))
        assertEquals(false, move(from = 120_000, turn = 1.1f))
    }

    @Test
    fun `walking, looking around once and holding still answer nothing`() {
        assertNull(move(from = 1_000, duration = 60_000, nod = 0.5f, turn = 0.4f))
        assertNull(move(from = 70_000, duration = 60_000))
        assertNull(move(from = 140_000, duration = 400, turn = 1.1f))
        // both directions at once are neither yes nor no
        assertNull(move(from = 150_000, duration = 60_000, nod = 1.1f, turn = 1.1f))
    }

    @Test
    fun `the other bud takes over, with a clock that is hours behind`() {
        // the beginning of a gesture, seen by the first bud
        assertNull(move(from = 36_000_000, duration = 400, nod = 1.1f))
        assertEquals(true, move(from = 1_000, nod = 1.1f))
    }

    /** The same as [move], through the connection. */
    private fun SimulatedAirPods.nod() {
        for (time in 0..2_500 step 20) {
            val velocity = 1.1f * sin(time / 1000f * 2 * Math.PI * 2).toFloat()
            val report = ByteArray(9 + 47)
            fun put16(offset: Int, value: Int) {
                report[9 + offset] = value.toByte()
                report[9 + offset + 1] = (value shr 8).toByte()
            }
            val timestamp = (1_000 + time) * 1000
            report[9] = 5
            put16(3, timestamp)
            put16(5, timestamp shr 16)
            put16(11, 3_000)
            val axes = List(3) { axis -> HeadFrame.LEFT.toHead(List(3) { if (it == axis) 1f else 0f }) }
            axes.forEachIndexed { axis, (nod) -> put16(17 + 2 * axis, (velocity * nod * 512).toInt()) }
            val command = SensorCommand.newBuilder().setService(SensorServiceType.DEVMOTION6).setPayload(ByteString.copyFrom(report))
            send(sensorPacket(SensorDataWX.newBuilder().setCommand(command).build()))
        }
    }

    @Test
    fun `leaving the page of the gestures while a call rings doesn't prevent answering it`() {
        val airPods = phone.airPods()
        airPods.connect()
        val page = Any()
        var pageAnswer: Boolean? = null
        airPods.app.startHeadTracking(page)
        airPods.app.detectHeadGestures(page) { pageAnswer = it }

        val scope = CoroutineScope(phone.time + Job())
        val answer = scope.async { airPods.app.awaitHeadGesture() }
        phone.time.settle()
        airPods.app.stopDetectingHeadGestures(page)
        airPods.app.stopHeadTracking(page)
        airPods.nod()
        assertTrue(answer.isCompleted)
        @Suppress("OPT_IN_USAGE")
        assertEquals(true, answer.getCompleted())
        assertNull(pageAnswer)
        assertEquals(BuddyState.INACTIVE, airPods.app.state.value.headTrackingState)

        // and nobody is left waiting
        airPods.app.startHeadTracking(page)
        airPods.app.detectHeadGestures(page) { pageAnswer = it }
        airPods.nod()
        assertEquals(true, pageAnswer)
    }

    @Test
    fun `a call that stops ringing doesn't stop what waits after it`() {
        val airPods = phone.airPods()
        airPods.connect()
        val scope = CoroutineScope(phone.time + Job())
        val first = scope.async { airPods.app.awaitHeadGesture() }
        phone.time.settle()
        val second = scope.async { airPods.app.awaitHeadGesture() }
        phone.time.settle()
        first.cancel()
        phone.time.settle()
        airPods.nod()
        assertTrue(second.isCompleted)
    }

    @Test
    fun `reports of any kind, from one bud or the other`() {
        val random = Random(9)
        repeat(20_000) {
            val payload = random.nextBytes(if (random.nextInt(4) == 0) random.nextInt(0, 80) else 9 + 47)
            if (payload.size > 9) payload[9] = random.nextInt(3, 7).toByte()
            HeadTracking.updateFromPayload(payload, DeviceComponent.entries.random(random))
            HeadTracking.motionReport.value?.let { report ->
                assertFalse(report.toDebugString(), (report.quaternion + report.rotationRate + report.pitchDegrees + report.yawDegrees).any { it.isNaN() })
            }
            assertFalse(HeadTracking.headQuaternion.value.any { it.isNaN() })
        }
    }
}
