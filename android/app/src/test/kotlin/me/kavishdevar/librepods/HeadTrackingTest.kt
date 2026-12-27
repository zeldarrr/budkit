package me.kavishdevar.librepods

import me.kavishdevar.librepods.core.devices.DeviceComponent
import me.kavishdevar.librepods.core.utils.HeadFrame
import me.kavishdevar.librepods.core.utils.HeadTracking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadTrackingTest {
    private fun payload(version: Int, flags: Int = 0) = ByteArray(9 + if (version == 3) 49 else 47).apply {
        fun put16(offset: Int, value: Int) {
            this[9 + offset] = value.toByte()
            this[9 + offset + 1] = (value shr 8).toByte()
        }

        this[9] = version.toByte()
        put16(1, flags)
        put16(3, 1234)
        put16(13, 32767)
        put16(17, -512)
        put16(21, 256)
        put16(23, 8192)
        put16(26, 127)
        put16(35, 1024)
        put16(39, -2048)
        put16(45, 42)
    }

    @Test
    fun parsesReport() {
        assertTrue(HeadTracking.updateFromPayload(payload(version = 5, flags = 0x4200), DeviceComponent.LEFT))

        val report = HeadTracking.motionReport.value!!
        assertEquals(1234uL, report.sensorTimestampUs)
        assertEquals(42, report.sequence)
        assertEquals(listOf(0f, 1f, 0f, 0f), report.quaternion)
        assertEquals(listOf(-1f, 0f, 0.5f), report.rotationRate)
        assertEquals(listOf(1f, 0f, -2f), report.filteredAcceleration)
        assertEquals(List(3) { 8192f / 8388608f }, report.biasCovariance)
        assertEquals(listOf(1f, 0f, 0f), report.gyroBias)
        assertEquals(1, report.quiescentMode)
        assertNull(report.auxiliaryStatus)
    }

    @Test
    fun gyroBiasNeedsItsFlag() {
        assertTrue(HeadTracking.updateFromPayload(payload(version = 5), DeviceComponent.LEFT))
        assertNull(HeadTracking.motionReport.value!!.gyroBias)
    }

    @Test
    fun ignoresDroppedAndUnknownReports() {
        assertFalse(HeadTracking.updateFromPayload(payload(version = 5, flags = 0x0080), DeviceComponent.LEFT))
        assertFalse(HeadTracking.updateFromPayload(payload(version = 3).copyOf(56), DeviceComponent.LEFT))
        assertFalse(HeadTracking.updateFromPayload(ByteArray(9), DeviceComponent.LEFT))
        assertFalse(HeadTracking.updateFromPayload(ByteArray(3), DeviceComponent.LEFT))
    }

    @Test
    fun followsThePrimaryBud() {
        assertTrue(HeadTracking.updateFromPayload(payload(version = 5), DeviceComponent.LEFT))
        assertEquals(HeadFrame.LEFT, HeadTracking.motionReport.value!!.headFrame)
        assertTrue(HeadTracking.updateFromPayload(payload(version = 5), DeviceComponent.RIGHT))
        assertEquals(HeadFrame.RIGHT, HeadTracking.motionReport.value!!.headFrame)
    }
}
