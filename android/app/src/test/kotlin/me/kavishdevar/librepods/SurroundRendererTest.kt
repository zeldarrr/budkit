package me.kavishdevar.librepods

import me.kavishdevar.librepods.audio.BinauralRenderer
import me.kavishdevar.librepods.audio.Hrtf
import me.kavishdevar.librepods.music.mixDown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class SurroundRendererTest {
    private val ears = File("src/main/assets/hrtf.bin").readBytes()

    /** @return how loud each ear is, in dB, while only [channel] plays noise */
    private fun render(channels: Int, channel: Int, turnedLeft: Float = 0f, rate: Int = 48_000, isMeasured: Boolean = false): Pair<Float, Float> {
        val renderer = BinauralRenderer(rate, inputChannels = channels, hrtf = if (isMeasured) Hrtf(ears, rate) else null)
        val random = Random(1)
        val head = floatArrayOf(0f, 0f, sin(turnedLeft / 2), cos(turnedLeft / 2))
        val input = ShortArray(480 * channels)
        val output = ShortArray(480 * 2)
        val sums = DoubleArray(2)
        repeat(100) { block ->
            for (i in 0 until 480) input[i * channels + channel] = random.nextInt(-6000, 6000).toShort()
            renderer.process(input, output, 480, head)
            if (block >= 20) for (i in output.indices) sums[i and 1] += output[i].toDouble() * output[i]
        }
        return level(sums[0]) to level(sums[1])
    }

    private fun level(sum: Double) = (10 * log10(sum / (80 * 480) + 1e-9)).toFloat()

    @Test
    fun `each speaker is on its side`() {
        for (channels in 3..8) for (speaker in BinauralRenderer.speakersOf(channels)) {
            val (left, right) = render(channels, speaker.channel)
            val name = "$channels channels, ${speaker.azimuth}"
            if (speaker.azimuth == 0f || speaker.azimuth == 180f) assertEquals(name, left, right, 1.5f)
            else if (speaker.azimuth < 0) assertTrue("$name: $left $right", left > right + 3)
            else assertTrue("$name: $left $right", right > left + 3)
        }
    }

    @Test
    fun `speakers stay in place when the head turns`() {
        // facing the left one from the back, the front left one is on the right
        val (left, right) = render(6, 0, turnedLeft = 110 * PI.toFloat() / 180)
        assertTrue("$left $right", right > left + 3)
        val (behindLeft, behindRight) = render(6, 4, turnedLeft = 110 * PI.toFloat() / 180)
        assertEquals(behindLeft, behindRight, 1.5f)
    }

    @Test
    fun `high sample rates have room for the delays`() {
        for (rate in listOf(44_100, 88_200, 96_000, 192_000)) {
            val (left, right) = render(6, 1, rate = rate)
            assertTrue("$rate: $left $right", right > left + 3)
        }
    }

    @Test
    fun `about as loud as stereo`() {
        val random = Random(2)
        val noise = Array(6) { FloatArray(48_000) { random.nextFloat() * 2 - 1 } }
        fun loudness(channels: Int, input: ShortArray): Float {
            val output = ShortArray(96_000)
            val renderer = BinauralRenderer(inputChannels = channels)
            renderer.process(input, output, 48_000, floatArrayOf(0f, 0f, 0f, 1f))
            return level(output.sumOf { it.toDouble() * it })
        }
        // the same energy, spread over two speakers and over five
        val stereo = loudness(2, ShortArray(96_000) { (noise[it % 2][it / 2] * 8000).toInt().toShort() })
        val surround = loudness(6, ShortArray(288_000) { if (it % 6 == 3) 0 else (noise[it % 6][it / 6] * 8000 * sqrt(0.4f)).toInt().toShort() })
        assertEquals(stereo, surround, 3f)
    }

    @Test
    fun `mixing down keeps the sides and the voice`() {
        val input = ShortArray(6 * 3)
        input[0] = 1000 // front left
        input[6 + 2] = 1000 // center
        input[12 + 5] = 1000 // back right
        val output = ShortArray(6)
        mixDown(input, output, 3, 6)
        assertEquals(710, output[0].toInt())
        assertEquals(0, output[1].toInt())
        assertEquals(output[2], output[3])
        assertTrue(output[2] > 300)
        assertEquals(0, output[4].toInt())
        assertTrue(output[5] > 300)
    }

    @Test
    fun `measured ears put each speaker on its side`() {
        for (channels in listOf(6, 8)) for (rate in listOf(44_100, 48_000, 96_000)) for (speaker in BinauralRenderer.speakersOf(channels)) {
            val (left, right) = render(channels, speaker.channel, rate = rate, isMeasured = true)
            val name = "$channels channels, $rate Hz, ${speaker.azimuth}: $left $right"
            if (speaker.azimuth == 0f) assertEquals(name, left, right, 1f)
            else if (speaker.azimuth < 0) assertTrue(name, left > right + 4)
            else assertTrue(name, right > left + 4)
        }
        val (left, right) = render(6, 0, turnedLeft = 110 * PI.toFloat() / 180, isMeasured = true)
        assertTrue("$left $right", right > left + 4)
    }

    @Test
    fun `measured ears sound the same at each sample rate`() {
        val expected = render(6, 1, isMeasured = true)
        for (rate in listOf(44_100, 96_000)) {
            // a sound that both rates can have would be needed to be exact
            assertEquals(expected.first - expected.second, render(6, 1, rate = rate, isMeasured = true).run { first - second }, 3f)
        }
    }

    @Test
    fun `turning the head doesn't click with measured ears`() {
        val renderer = BinauralRenderer(inputChannels = 6, hrtf = Hrtf(ears, 48_000))
        val input = ShortArray(240 * 6)
        val output = ShortArray(240 * 2)
        var time = 0
        var previous = 0
        var largestStep = 0
        repeat(400) { block ->
            for (i in 0 until 240) input[i * 6] = (8000 * sin(2 * PI * 300 * time++ / 48_000)).toInt().toShort()
            // 300 degrees per second, as fast as someone can
            val half = (if (block < 100) 0f else (block - 100) * 0.005f * 300) * PI.toFloat() / 360
            renderer.process(input, output, 240, floatArrayOf(0f, 0f, sin(half), cos(half)))
            for (i in 0 until 240) {
                if (block > 20) largestStep = maxOf(largestStep, abs(output[2 * i] - previous))
                previous = output[2 * i].toInt()
            }
        }
        // a sine of this frequency changes by at most 4 % of its height from one sample to the next
        assertTrue("$largestStep", largestStep < 0.06 * 10_000)
    }
}
