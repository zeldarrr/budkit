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

package me.kavishdevar.librepods.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** Sounds for the listening test, made on the spot. Interleaved stereo at [SAMPLE_RATE]. */
object DemoSounds {
    const val SAMPLE_RATE = 48_000

    /** A plucked string, a shaker and a wood block, which repeat without a gap. Short sounds are the easiest to locate. */
    val loop: ShortArray by lazy {
        val frames = SAMPLE_RATE * 4
        val left = FloatArray(frames)
        val right = FloatArray(frames)
        val random = Random(7)

        fun add(at: Float, samples: FloatArray, pan: Float) {
            val start = (at * SAMPLE_RATE).toInt()
            // what is longer than the loop goes on at its start
            for (i in samples.indices) {
                val frame = (start + i) % frames
                left[frame] += samples[i] * (1 - pan) / 2
                right[frame] += samples[i] * (1 + pan) / 2
            }
        }

        listOf(57, 64, 69, 72, 67, 64, 60, 64).forEachIndexed { index, note ->
            add(index * 0.5f, pluck(note, random), pan = if (index % 2 == 0) -0.35f else 0.35f)
        }
        repeat(16) { add(it * 0.25f, shake(random, gain = if (it % 4 == 2) 0.5f else 0.22f), pan = 0f) }
        listOf(0.75f, 1.75f, 2.75f, 3.5f).forEach { add(it, knock(), pan = 0f) }

        interleave(left, right)
    }

    /** Two bursts of noise from the front. */
    val bursts: ShortArray by lazy {
        val random = Random(3)
        val burst = (0.22f * SAMPLE_RATE).toInt()
        val gap = (0.1f * SAMPLE_RATE).toInt()
        val fade = 0.01f * SAMPLE_RATE
        val samples = FloatArray(2 * (burst + gap) + SAMPLE_RATE / 4)
        repeat(2) { n ->
            var low = 0f
            for (i in 0 until burst) {
                val white = random.nextFloat() * 2 - 1
                low += (white - low) * 0.12f
                val envelope = minOf(1f, i / fade, (burst - i) / fade)
                samples[n * (burst + gap) + i] = (low * 1.6f + white * 0.35f) * envelope
            }
        }
        interleave(samples, samples)
    }

    // Karplus-Strong: noise that goes around in a loop as long as the period, and gets duller each time
    private fun pluck(note: Int, random: Random): FloatArray {
        val period = SAMPLE_RATE / (440f * 2f.pow((note - 69) / 12f))
        val line = FloatArray(period.toInt()) { random.nextFloat() * 2 - 1 }
        return FloatArray(SAMPLE_RATE * 3 / 2) { i ->
            val at = i % line.size
            val sample = line[at]
            line[at] = 0.996f * (0.6f * sample + 0.4f * line[(at + 1) % line.size])
            sample * 0.5f * minOf(1f, (SAMPLE_RATE * 1.5f - i) / 4800f)
        }
    }

    private fun shake(random: Random, gain: Float): FloatArray {
        var previous = 0f
        return FloatArray(SAMPLE_RATE / 12) { i ->
            val white = random.nextFloat() * 2 - 1
            val sample = white - previous
            previous = white
            val time = i.toFloat() / SAMPLE_RATE
            sample * gain * minOf(1f, time / 0.006f) * exp(-time / 0.02f)
        }
    }

    private fun knock() = FloatArray(SAMPLE_RATE / 10) { i ->
        val time = i.toFloat() / SAMPLE_RATE
        (sin(2 * PI.toFloat() * 1_150 * time) + 0.5f * sin(2 * PI.toFloat() * 2_730 * time)) * 0.5f *
            minOf(1f, time / 0.001f) * exp(-time / 0.018f)
    }

    /** Well below the maximum: the volume is the one of the music. */
    private fun interleave(left: FloatArray, right: FloatArray): ShortArray {
        val peak = maxOf(left.maxOf { kotlin.math.abs(it) }, right.maxOf { kotlin.math.abs(it) })
        val gain = 0.35f * 32767 / peak
        return ShortArray(left.size * 2) { ((if (it % 2 == 0) left[it / 2] else right[it / 2]) * gain).toInt().toShort() }
    }
}
