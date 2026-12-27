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

import me.kavishdevar.librepods.audio.Aim
import me.kavishdevar.librepods.audio.BinauralRenderer
import me.kavishdevar.librepods.audio.DemoSounds
import me.kavishdevar.librepods.audio.StillnessDetector
import me.kavishdevar.librepods.audio.Tournament
import me.kavishdevar.librepods.audio.aimTargets
import me.kavishdevar.librepods.audio.earCandidates
import me.kavishdevar.librepods.audio.headSizeFrom
import me.kavishdevar.librepods.audio.roomCandidates
import me.kavishdevar.librepods.core.data.SpatialProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

class ListeningTestTest {
    private val targets = listOf(28f, -42f, 58f, -28f, 42f, -58f)

    @Test
    fun averageHead() {
        assertEquals(1f, headSizeFrom(targets.map { Aim(it, it * 0.93f) }), 0.01f)
    }

    @Test
    fun sideOfTheError() {
        // everything seems closer to the front: the head is larger than the simulated one
        assertTrue(headSizeFrom(targets.map { Aim(it, it * 0.8f) }) > 1.05f)
        assertTrue(headSizeFrom(targets.map { Aim(it, it * 1.1f) }) < 0.95f)
        // never further than what exists
        assertEquals(1.16f, headSizeFrom(targets.map { Aim(it, it * 0.4f) }), 0.001f)
    }

    @Test
    fun mistakesAreIgnored() {
        val aims = targets.map { Aim(it, it * 0.93f) }
        assertEquals(headSizeFrom(aims), headSizeFrom(aims + Aim(42f, -40f) + Aim(28f, 2f)), 0.001f)
        // guessing at random says nothing
        assertEquals(1f, headSizeFrom(targets.map { Aim(it, -it) }), 0f)
    }

    @Test
    fun targetsChangeSides() {
        repeat(50) { seed ->
            val list = aimTargets(Random(seed))
            assertEquals(6, list.toSet().size)
            assertFalse(list.windowed(3).any { three -> three.all { it.sign == three[0].sign } })
        }
    }

    @Test
    fun bestCandidateWins() {
        repeat(20) { seed ->
            val tournament = Tournament(listOf(3, 9, 1, 7, 5), Random(seed))
            var rounds = 0
            while (true) {
                val (first, second) = tournament.pair ?: break
                assertNull(tournament.winner)
                assertEquals(rounds, tournament.round)
                tournament.pick(first = first > second)
                rounds++
            }
            assertEquals(4, rounds)
            assertEquals(9, tournament.winner)
        }
    }

    @Test
    fun stillness() {
        val detector = StillnessDetector(duration = 1f, tolerance = 2f)
        assertFalse(detector.add(0f, 0f))
        assertFalse(detector.add(20f, 0.5f))
        assertFalse(detector.add(21f, 1.2f))
        assertTrue(detector.add(19.5f, 1.5f))
        assertFalse(detector.add(30f, 1.6f))
    }

    /** The other ear hears it later with a larger head. */
    @Test
    fun largerHeadsDelayMore() {
        val lags = listOf(0.86f, 1f, 1.16f).map { lag(render(SpatialProfile(headSize = it), heading = 90f)) }
        println("lags: $lags")
        assertTrue("$lags", lags[0] < lags[1] && lags[1] < lags[2])
    }

    @Test
    fun outerEarsRemoveTheirNotch() {
        // the reflections come from other directions, where ears don't remove the same frequencies
        val plain = render(SpatialProfile(room = 0f), 0f)
        for (notch in listOf(6_200f, 10_000f)) {
            val ears = render(SpatialProfile(earNotch = notch, room = 0f), 0f)
            val change = decibels(power(ears, notch) / power(plain, notch))
            val away = decibels(power(ears, 1_000f) / power(plain, 1_000f))
            println("notch at $notch: $change dB, 1 kHz: $away dB")
            assertTrue("$change dB at $notch", change < -8)
            assertTrue("$away dB at 1 kHz", abs(away) < 1.5)
        }
    }

    @Test
    fun candidatesIncludeTheDefault() {
        assertTrue(SpatialProfile() in earCandidates(SpatialProfile()))
        assertTrue(SpatialProfile() in roomCandidates(SpatialProfile()))
    }

    @Test
    fun demoSoundsAreNotLoud() {
        for (sound in listOf(DemoSounds.loop, DemoSounds.bursts)) {
            assertTrue(sound.maxOf { abs(it.toInt()) } in 8_000..11_500)
        }
    }

    private fun render(profile: SpatialProfile, heading: Float): ShortArray {
        val random = Random(1)
        val input = ShortArray(48_000 * 2)
        for (i in 0 until 48_000) {
            val sample = random.nextInt(-3000, 3000).toShort()
            input[2 * i] = sample
            input[2 * i + 1] = sample
        }
        val half = heading * PI.toFloat() / 360
        return ShortArray(input.size).also {
            BinauralRenderer(48_000, profile).process(input, it, 48_000, floatArrayOf(0f, 0f, sin(half), cos(half)))
        }
    }

    /** Samples by which the left ear is late. */
    private fun lag(output: ShortArray) = (0..80).maxBy { lag ->
        var sum = 0.0
        for (i in 10_000 until 40_000) sum += output[2 * (i + lag)].toDouble() * output[2 * i + 1]
        sum
    }

    /** Average power around a [frequency], in short windows since it's noise. */
    private fun power(output: ShortArray, frequency: Float): Double {
        val size = 960
        return (10 until 45).sumOf { window ->
            var re = 0.0
            var im = 0.0
            for (i in 0 until size) {
                val angle = 2 * PI * frequency * i / 48_000
                val sample = output[2 * (window * size + i)] * (0.5 - 0.5 * cos(2 * PI * i / size))
                re += sample * cos(angle)
                im += sample * sin(angle)
            }
            re * re + im * im
        }
    }

    private fun decibels(ratio: Double) = 10 * log10(ratio)
}
