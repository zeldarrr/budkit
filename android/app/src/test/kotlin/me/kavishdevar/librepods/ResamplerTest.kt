package me.kavishdevar.librepods

import me.kavishdevar.librepods.audio.Resampler
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class ResamplerTest {
    @Test
    fun convertsFramesTo48kHz() {
        val resampler = Resampler()
        repeat(10) { assertEquals(360 * 2, resampler.process(ByteArray(480 * 2)).size) }
    }

    @Test
    fun keepsSpeechFrequencies() {
        for (frequency in listOf(100, 1_000, 8_000, 16_000)) {
            assertEquals("$frequency Hz", 1.0, gain(frequency), 0.03)
        }
    }

    @Test
    fun removesWhatWouldAlias() {
        for (frequency in listOf(28_000, 31_000)) {
            assertTrue("$frequency Hz: ${gain(frequency)}", gain(frequency) < 0.01)
        }
    }

    @Test
    fun outputDoesNotDependOnChunkSize() {
        val input = sine(1_000, 4_800)
        val whole = Resampler().process(input)
        val resampler = Resampler()
        val chunks = input.asIterable().chunked(2 * 77).map { resampler.process(it.toByteArray()) }
        assertArrayEquals(whole, chunks.reduce(ByteArray::plus))
    }

    private fun gain(frequency: Int): Double {
        val input = sine(frequency, 6_400)
        return rms(Resampler().process(input)) / rms(input)
    }

    private fun sine(frequency: Int, count: Int): ByteArray =
        ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            repeat(count) { putShort((10_000 * sin(2 * PI * frequency * it / 64_000)).toInt().toShort()) }
        }.array()

    private fun rms(pcm: ByteArray): Double {
        val samples = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        // skip the start, where the filter has no history yet
        val steady = (200 until samples.limit()).map { samples[it].toDouble() }
        return sqrt(steady.sumOf { it * it } / steady.size)
    }
}
