package me.kavishdevar.librepods

import me.kavishdevar.librepods.core.bluetooth.aacp.types.isAsleep
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepDetectionTest {
    private fun payload(hex: String) = hex.split(" ").map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun `a state for both AirPods means asleep`() {
        assertTrue(isAsleep(payload("07 00 02 02 02 50 48 32 32")))
    }

    @Test
    fun `no state isn't sleep`() {
        assertFalse(isAsleep(payload("07 00 02 00 00 50 48 00 00")))
    }

    @Test
    fun `one AirPod is enough`() {
        assertTrue(isAsleep(payload("07 00 02 00 02 50 48 00 32")))
    }

    @Test
    fun `an unknown format is ignored`() {
        assertFalse(isAsleep(byteArrayOf()))
        assertFalse(isAsleep(payload("07 00")))
        assertFalse(isAsleep(payload("07 00 02 02")))
        assertFalse(isAsleep(payload("07 00 50 02 02 02")))
    }
}
