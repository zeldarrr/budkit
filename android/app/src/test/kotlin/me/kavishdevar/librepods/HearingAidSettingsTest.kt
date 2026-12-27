package me.kavishdevar.librepods

import me.kavishdevar.librepods.core.bluetooth.att.types.leftAmplification
import me.kavishdevar.librepods.core.bluetooth.att.types.parseHearingAidSettingsResponse
import me.kavishdevar.librepods.core.bluetooth.att.types.rightAmplification
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class HearingAidSettingsTest {
    // sending back what was read must never change the amplification, or it would keep growing
    @Test
    fun readingAndWritingKeepsTheAmplification() {
        for ((left, right) in listOf(0f to 0f, 0.4f to 0.2f, -0.3f to 0.5f, 1f to 1f)) {
            val settings = parseHearingAidSettingsResponse(data(left, right))!!
            assertEquals(left, leftAmplification(settings.netAmplification, settings.balance), 1e-6f)
            assertEquals(right, rightAmplification(settings.netAmplification, settings.balance), 1e-6f)
        }
    }

    private fun data(left: Float, right: Float): ByteArray =
        ByteBuffer.allocate(104).order(ByteOrder.LITTLE_ENDIAN).putFloat(36, left).putFloat(84, right).array()
}
