package me.kavishdevar.librepods

import android.media.AudioDeviceInfo
import java.time.LocalTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import me.kavishdevar.librepods.shizuku.UserActivity
import me.kavishdevar.librepods.sleep.MotionDetector
import me.kavishdevar.librepods.sleep.timeUntilNight
import me.kavishdevar.librepods.tools.isTurning
import me.kavishdevar.librepods.utils.MediaController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepGuardTest {
    private val airPods = setOf("AA:BB:CC:DD:EE:FF")

    @Test
    fun `the night goes over midnight`() {
        assertEquals(Duration.ZERO, timeUntilNight(LocalTime.of(22, 0)))
        assertEquals(Duration.ZERO, timeUntilNight(LocalTime.of(23, 59)))
        assertEquals(Duration.ZERO, timeUntilNight(LocalTime.MIDNIGHT))
        assertEquals(Duration.ZERO, timeUntilNight(LocalTime.of(9, 59)))
        assertEquals(12.hours, timeUntilNight(LocalTime.of(10, 0)))
        assertEquals(30.minutes, timeUntilNight(LocalTime.of(21, 30)))
    }

    @Test
    fun `a phone in a bed doesn't move`() {
        val detector = MotionDetector()
        repeat(200) { assertFalse(detector.onSample(floatArrayOf(0.1f * (it % 3), 0.05f, 9.81f + 0.1f * (it % 2)))) }
    }

    @Test
    fun `turning or shaking the phone is moving it`() {
        val turned = MotionDetector()
        assertFalse(turned.onSample(floatArrayOf(0f, 0f, 9.81f)))
        assertTrue(turned.onSample(floatArrayOf(0f, 6f, 7.7f)))

        val carried = MotionDetector()
        assertFalse(carried.onSample(floatArrayOf(0f, 9.5f, 2f)))
        assertTrue(carried.onSample(floatArrayOf(0.5f, 12.5f, 3f)))
    }

    @Test
    fun `someone who turns their head is awake`() {
        assertFalse(isTurning(listOf(0f, 0f, 0f)))
        // breathing, and what the sensor adds
        assertFalse(isTurning(listOf(0.05f, -0.04f, 0.06f)))
        assertTrue(isTurning(listOf(0.1f, -0.9f, 0.2f)))
    }

    @Test
    fun `the last touch is read from what Android tells`() {
        val lines = """
            mLastUserActivityTime(excludingAttention)=11299823
              userActivitySummary=0x1
              lastUserActivityTime=11299823 (221480 ms ago)
              lastUserActivityTimeNoChangeLights=8177761 (3343 ms ago)
        """.trimIndent().lineSequence()
        assertEquals(221_480L, UserActivity.parse(lines))
    }

    @Test
    fun `any of the screens counts`() {
        val lines = sequenceOf("lastUserActivityTime=1 (9000 ms ago)", "lastUserActivityTime=2 (400 ms ago)")
        assertEquals(400L, UserActivity.parse(lines))
    }

    @Test
    fun `nothing is guessed when Android doesn't tell`() {
        assertNull(UserActivity.parse(sequenceOf("Can't find service: power")))
        assertNull(UserActivity.parse(sequenceOf("lastUserActivityTimeNoChangeLights=8177761 (3343 ms ago)")))
    }

    @Test
    fun `the music of others goes on`() {
        fun isPersonal(type: Int, address: String = "") = MediaController.isPersonal(type, address, airPods)
        assertTrue(isPersonal(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
        assertTrue(isPersonal(AudioDeviceInfo.TYPE_USB_HEADSET))
        assertTrue(isPersonal(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "aa:bb:cc:dd:ee:ff"))
        assertFalse(isPersonal(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "11:22:33:44:55:66"))
        assertFalse(isPersonal(AudioDeviceInfo.TYPE_HDMI))
        assertFalse(isPersonal(AudioDeviceInfo.TYPE_BUS, "car"))
    }
}
