package me.kavishdevar.librepods

import me.kavishdevar.librepods.audio.WavWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WavWriterTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun File.sizeInHeader(offset: Int) = ByteBuffer.wrap(readBytes()).order(ByteOrder.LITTLE_ENDIAN).getInt(offset)

    @Test
    fun `the header has the size of the audio`() {
        val file = folder.newFile()
        val pcm = ByteArray(1000) { it.toByte() }
        WavWriter(file).use { it.write(pcm) }

        assertEquals(1036, file.sizeInHeader(4))
        assertEquals(1000, file.sizeInHeader(40))
        assertArrayEquals(pcm, file.readBytes().drop(44).toByteArray())
    }

    @Test
    fun `a recording that was never closed can be read`() {
        val file = folder.newFile()
        val writer = WavWriter(file)
        // a second and a half
        val pcm = ByteArray(192_000) { (it / 7).toByte() }
        pcm.toList().chunked(960).forEach { writer.write(it.toByteArray()) }

        assertEquals(128_640, file.sizeInHeader(40))
        assertArrayEquals(pcm, file.readBytes().drop(44).toByteArray())
        assertEquals(1500L, WavWriter.durationOf(file))
        writer.close()
    }

    @Test
    fun `what comes after the end is ignored`() {
        val file = folder.newFile()
        val writer = WavWriter(file)
        writer.write(ByteArray(100))
        writer.close()
        writer.write(ByteArray(100))
        writer.close()

        assertEquals(144L, file.length())
        assertEquals(100, file.sizeInHeader(40))
    }
}
