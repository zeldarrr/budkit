package me.kavishdevar.librepods

import me.kavishdevar.librepods.shizuku.HeadTrackerHid
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class HeadTrackerHidTest {
    @Test
    fun descriptorIsComplete() = assertEquals(170, HeadTrackerHid.descriptor.size)

    @Test
    fun eventHasTheSizeOfTheKernelStruct() = assertEquals(4376, HeadTrackerHid.createEvent("AA:BB:CC:DD:EE:FF").size)

    @Test
    fun identityReport() {
        val report = HeadTrackerHid.identityReport(byteArrayOf(1, 2, 3, 4, 5, 6))
        assertEquals(40, report.size)
        assertEquals("#AndroidHeadTracker#1.0", String(report, 1, 23))
        assertArrayEquals(
            byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0x42, 0x54, 1, 2, 3, 4, 5, 6),
            report.copyOfRange(24, 40)
        )
    }

    @Test
    fun inputEvent() {
        assertArrayEquals(
            byteArrayOf(12, 0, 0, 0, 14, 0, 1, 1, 0, -1, -1, 0, 1, 2, 0, 3, 0, 4, 0, 127),
            HeadTrackerHid.inputEvent(intArrayOf(1, -1, 256, 2, 3, 4), 200)
        )
    }
}
