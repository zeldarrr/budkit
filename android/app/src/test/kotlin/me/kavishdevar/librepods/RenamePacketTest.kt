package me.kavishdevar.librepods

import me.kavishdevar.librepods.core.bluetooth.aacp.packet.RenamePacket
import org.junit.Assert.assertArrayEquals
import org.junit.Test

class RenamePacketTest {
    @Test
    fun matchesTheDocumentedFormat() {
        assertArrayEquals(
            byteArrayOf(0x04, 0x00, 0x04, 0x00, 0x1A, 0x00, 0x01, 0x03, 0x00) + "Pro".toByteArray(),
            RenamePacket.create("Pro").rawPacket
        )
    }

    @Test
    fun countsBytesInsteadOfCharacters() {
        val name = "\u00e9t\u00e9"
        assertArrayEquals(
            byteArrayOf(0x01, 0x05, 0x00) + name.toByteArray(),
            RenamePacket.create(name).payload
        )
    }
}
