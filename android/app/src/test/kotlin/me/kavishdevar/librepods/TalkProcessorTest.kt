/*
    LibrePods - AirPods liberated from Apple’s ecosystem
    Copyright (C) 2025 LibrePods contributors

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>.
*/

package me.kavishdevar.librepods

import me.kavishdevar.librepods.audio.TalkProcessor
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import kotlin.random.Random

class TalkProcessorTest {
    private val rate = 16_000

    /** Syllables of random lengths and pitches, with the pauses between words and sentences. */
    private fun speech(seconds: Int, seed: Int, amplitude: Float = 0.15f): FloatArray {
        val random = Random(seed)
        val samples = FloatArray(seconds * rate)
        var at = 0
        while (at < samples.size) {
            repeat(random.nextInt(3, 9)) {
                val length = (random.nextDouble(0.08, 0.26) * rate).toInt()
                val pitch = random.nextDouble(110.0, 240.0)
                val loudness = amplitude * random.nextDouble(0.35, 1.0)
                for (i in 0 until length) {
                    if (at + i >= samples.size) break
                    val shape = sin(PI * i / length)
                    samples[at + i] = (loudness * shape * (1..8).sumOf { sin(2 * PI * pitch * it * i / rate) / it }).toFloat()
                }
                at += length + (random.nextDouble(0.01, 0.12) * rate).toInt()
            }
            at += (random.nextDouble(0.25, 0.9) * rate).toInt()
        }
        val noise = Random(seed + 1)
        for (i in samples.indices) samples[i] += (noise.nextFloat() - 0.5f) * 0.0006f
        return samples
    }

    /** @param coupling how loud the speaker is for the AirPods, 1 when it's as loud as what it plays */
    private fun loop(voice: FloatArray, coupling: Float, delay: Float, processor: TalkProcessor = TalkProcessor(rate)): FloatArray {
        val offset = (delay * rate).toInt()
        val played = FloatArray(voice.size)
        val block = FloatArray(80)
        val reverberation = Random(7).let { random -> List(12) { random.nextInt(0, rate / 12) to 0.75f - it * 0.06f } }
        for (start in voice.indices step block.size) {
            for (i in block.indices) {
                var echo = 0f
                for ((late, level) in reverberation) if (start + i - offset - late >= 0) echo += played[start + i - offset - late] * level
                block[i] = voice[start + i] + coupling * echo / 2
            }
            processor.process(block, block.size)
            block.copyInto(played, start)
        }
        return played
    }

    private fun level(samples: FloatArray, from: Int, to: Int): Float =
        (10 * log10((from * rate until to * rate).sumOf { (samples[it] * samples[it]).toDouble() } / ((to - from) * rate) + 1e-12)).toFloat()

    @Test
    fun voicesAreLeftAlone() {
        for (seed in 1..12) {
            val processor = TalkProcessor(rate)
            val voice = speech(40, seed)
            val block = FloatArray(80)
            var looping = 0
            val played = FloatArray(voice.size)
            for (start in voice.indices step 80) {
                voice.copyInto(block, 0, start, start + 80)
                processor.process(block, 80)
                block.copyInto(played, start)
                if (processor.isLooping) looping++
            }
            val share = looping / (voice.size / 80f)
            println("TALK voice $seed: ${level(played, 5, 40)} dB, looping $share")
            assertTrue("$share", share < 0.03f)
            assertTrue(level(played, 5, 40) > -24)
        }
    }

    @Test
    fun quietVoicesAreHeardToo() {
        val played = loop(speech(20, 3, amplitude = 0.03f), coupling = 0f, delay = 0.3f)
        assertTrue("${level(played, 5, 20)}", level(played, 5, 20) > -28)
    }

    @Test
    fun loopsStop() {
        for (coupling in listOf(0.03f, 0.1f, 0.3f, 1f)) for (delay in listOf(0.15f, 0.25f, 0.4f)) for (seed in 1..3) {
            // talks for 12 seconds, then listens to what remains
            val voice = speech(32, seed).also { voice -> for (i in 12 * rate until voice.size) voice[i] *= 0.004f }
            val played = loop(voice, coupling, delay)
            val levels = listOf(level(played, 6, 12), level(played, 14, 17), level(played, 20, 24), level(played, 26, 32))
            println("TALK coupling $coupling, delay $delay: $levels")
            assertTrue("$coupling $delay: $levels", levels[2] < -40 && levels[3] < -40)
            assertTrue(played.all { it in -TalkProcessor.CEILING..TalkProcessor.CEILING })
        }
    }

    @Test
    fun aSingleClapStops() {
        for (coupling in listOf(0.3f, 1f)) {
            val voice = FloatArray(20 * rate)
            for (i in 0 until rate / 50) voice[rate + i] = 0.5f * sin(i * 0.7f)
            val played = loop(voice, coupling, 0.3f)
            println("TALK clap, coupling $coupling: ${level(played, 1, 3)}, ${level(played, 12, 20)}")
            assertTrue(level(played, 12, 20) < -40)
        }
    }

    @Test
    fun itsBackAfterwards() {
        val processor = TalkProcessor(rate)
        loop(speech(12, 5), coupling = 1f, delay = 0.25f, processor = processor)
        val played = loop(speech(50, 6), coupling = 0f, delay = 0.25f, processor = processor)
        assertFalse(processor.isLooping)
        assertTrue("${level(played, 40, 50)}", level(played, 40, 50) > -26)
    }
}
