package me.kavishdevar.librepods

import me.kavishdevar.librepods.audio.BinauralRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class BinauralRendererTest {
    private val forward = heading(0f)

    @Test
    fun monoInFrontIsBalanced() {
        val (left, right) = levels(render(noise(left = true, right = true), forward))
        assertEquals(0f, left - right, 0.7f)
    }

    /** Facing left, what is in front of the room is on the right. */
    @Test
    fun soundStaysInPlaceWhenTheHeadTurns() {
        val (left, right) = levels(render(noise(left = true, right = true, bright = true), heading(90f)))
        println("turned by 90: ${right - left} dB")
        assertTrue("left $left, right $right", right - left > 6f)

        val (left2, right2) = levels(render(noise(left = true, right = true, bright = true), heading(-90f)))
        assertTrue("left $left2, right $right2", left2 - right2 > 6f)
    }

    @Test
    fun leftAndRightKeepTheirSide() {
        val (left, right) = levels(render(noise(left = true, right = false, bright = true), forward))
        println("left only: ${left - right} dB")
        assertTrue("left $left, right $right", left - right > 5f)

        val (left2, right2) = levels(render(noise(left = false, right = true, bright = true), forward))
        assertTrue("left $left2, right $right2", right2 - left2 > 5f)
    }

    @Test
    fun speakerIsCenteredWhenFacingIt() {
        val (left, right) = levels(render(noise(left = true, right = false), heading(35f)))
        println("facing the left speaker: ${left - right} dB")
        assertEquals(0f, left - right, 1.5f)
    }

    @Test
    fun soundReachesTheNearestEarFirst() {
        val output = render(noise(left = true, right = true), heading(90f))
        // samples by which the left ear is late
        val lag = (-60..60).maxBy { lag ->
            var sum = 0.0
            for (i in 10_000 until 40_000) sum += output[2 * (i + lag)].toDouble() * output[2 * i + 1]
            sum
        }
        assertTrue("lag $lag", lag in 20..40)
    }

    @Test
    fun isNotLouderThanTheOriginal() {
        listOf(true to true, true to false, false to true).forEach { (l, r) ->
            val input = noise(l, r)
            listOf(0f, 45f, 90f, 180f).forEach { angle ->
                val gain = level(render(input, heading(angle))) - level(input)
                println("left $l right $r at $angle: $gain dB")
                assertTrue("$gain dB", gain in -5f..0.5f)
            }
        }
    }

    @Test
    fun neverClips() {
        val input = ShortArray(48_000 * 2) { if ((it / 2 / 40) % 2 == 0) 32767 else -32768 }
        val output = render(input, heading(30f))
        assertTrue(output.maxOf { abs(it.toInt()) } <= 32767 * 0.9)
    }

    @Test
    fun silenceStaysSilent() {
        assertTrue(render(ShortArray(9600), forward).all { it == 0.toShort() })
    }

    /** Turning quickly must not add clicks to a pure tone. */
    @Test
    fun turningDoesNotClick() {
        val renderer = BinauralRenderer()
        val input = ShortArray(48_000 * 2) { (sin(2 * PI * 300 * (it / 2) / 48_000) * 8000).toInt().toShort() }
        val output = ShortArray(input.size)
        val block = ShortArray(960)
        for (n in 0 until 100) {
            input.copyInto(block, 0, n * 960, (n + 1) * 960)
            renderer.process(block, block, 480, heading(n * 3f))
            block.copyInto(output, n * 960)
        }
        val biggestStep = (9600 until output.size - 2).maxOf { abs(output[it + 2] - output[it]) }
        assertTrue("step $biggestStep", biggestStep < 900)
    }

    /** What the first version made from a click, where each filter was calculated separately. This must not change by accident. */
    @Test
    fun clickSoundsTheSame() {
        val input = ShortArray(2400).also { it[0] = 20000; it[1] = 20000 }
        val output = render(input, floatArrayOf(0f, 0f, sin(0.2f), cos(0.2f)))
        val expected = mapOf(
            // directly from the speakers
            9 to listOf(-339 to -417, 3082 to -398, 7841 to -343, -700 to -296, 17 to -254, 12 to -288, 9 to 596, 7 to 5240),
            1 to listOf(0 to -115, 0 to 1505, 0 to 15070, 0 to -1172, 0 to -527, 0 to -560, 0 to -546, 0 to -465),
            // from the floor
            219 to listOf(31 to 722, 977 to 705, 507 to 366, 263 to 190, 139 to 99, 74 to 51),
            // from what surrounds the listener
            528 to listOf(-18 to 0, 4627 to 0, 919 to 0, 361 to 0, 64 to 0, -88 to 0, -160 to 0)
        )
        expected.forEach { (start, frames) ->
            frames.forEachIndexed { index, (left, right) ->
                val at = start + index
                assertEquals("left at $at", left.toFloat(), output[2 * at].toFloat(), 1f)
                assertEquals("right at $at", right.toFloat(), output[2 * at + 1].toFloat(), 1f)
            }
        }
    }

    /** These are calculated in two different ways. */
    @Test
    fun movingSoundsLikeStayingStill() {
        val input = noise(left = true, right = true)
        val still = render(input, heading(40f))
        // just enough to not be ignored
        val moving = render(input) { heading(if (it % 2 == 0) 39.93f else 40.07f) }
        val difference = ShortArray(input.size) { (still[it] - moving[it]).toShort() }
        println("difference: ${level(difference) - level(still)} dB")
        assertTrue(level(difference) - level(still) < -40)
    }

    @Test
    fun keepsTrackOfTheHeadDuringSilence() {
        val input = ShortArray(48_000 * 2).also { it[90_000] = 20000; it[90_001] = 8000 }
        val still = render(input, heading(80f))
        val turned = render(input) { heading(if (it < 20) 0f else 80f) }
        still.indices.forEach { assertEquals(still[it].toFloat(), turned[it].toFloat(), 1f) }
    }

    private fun heading(degrees: Float): FloatArray {
        val half = degrees * PI.toFloat() / 360
        return floatArrayOf(0f, 0f, sin(half), cos(half))
    }

    /** Heads barely block low frequencies, so telling the sides apart needs [bright] noise. */
    private fun noise(left: Boolean, right: Boolean, bright: Boolean = false): ShortArray {
        val random = Random(1)
        val memory = if (bright) 0.0 else 0.9
        var pink = 0.0
        return ShortArray(48_000 * 2).also { samples ->
            for (i in 0 until 48_000) {
                pink = pink * memory + random.nextDouble(-1.0, 1.0) * 1500
                if (left) samples[2 * i] = pink.toInt().toShort()
                if (right) samples[2 * i + 1] = pink.toInt().toShort()
            }
        }
    }

    private fun render(input: ShortArray, head: FloatArray) =
        ShortArray(input.size).also { BinauralRenderer().process(input, it, input.size / 2, head) }

    /** @param head orientation for each block of 5 ms */
    private fun render(input: ShortArray, head: (block: Int) -> FloatArray): ShortArray {
        val renderer = BinauralRenderer()
        return ShortArray(input.size).also { output ->
            for (start in 0 until input.size / 2 step 240) renderer.process(input, output, 240, head(start / 240), start)
        }
    }

    private fun levels(samples: ShortArray) = List(2) { channel ->
        decibels((channel until samples.size step 2).sumOf { samples[it].toDouble() * samples[it] } / (samples.size / 2))
    }

    private fun level(samples: ShortArray) = decibels(samples.sumOf { it.toDouble() * it } / samples.size)

    private fun decibels(power: Double) = (20 * log10(sqrt(power))).toFloat()
}
