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

package me.kavishdevar.librepods.guide

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** The sounds of the guide, in mono at [SAMPLE_RATE]. The two of the beacon can't be mistaken for each other. */
object GuideSounds {
    const val SAMPLE_RATE = 48_000

    /** Echoes make sounds natural but harder to locate, and here only the direction matters. */
    const val ROOM = 0.3f

    /** This is the right way: two clear notes that go up. */
    val aligned: FloatArray by lazy { mix(note(784f, 0f) + note(1_175f, 0.11f), length = 0.55f) }

    /** Turn towards this: a single low knock. */
    val turn: FloatArray by lazy { mix(note(392f, 0f, decay = 0.07f), length = 0.3f) }

    val arrived: FloatArray by lazy {
        mix(note(784f, 0f) + note(988f, 0.14f) + note(1_175f, 0.28f) + note(1_568f, 0.42f, decay = 0.3f), length = 1.3f)
    }

    private class Note(val frequency: Float, val start: Float, val decay: Float)

    private fun note(frequency: Float, start: Float, decay: Float = 0.13f) = listOf(Note(frequency, start, decay))

    /** Like a wooden xylophone. The short click at the start makes it easy to tell where it comes from. */
    private fun mix(notes: List<Note>, length: Float): FloatArray {
        val samples = FloatArray((length * SAMPLE_RATE).toInt())
        val random = Random(5)
        for (note in notes) {
            for (i in (note.start * SAMPLE_RATE).toInt() until samples.size) {
                val time = i.toFloat() / SAMPLE_RATE - note.start
                val attack = minOf(1f, time / 0.002f)
                val phase = 2 * PI.toFloat() * note.frequency * time
                samples[i] += attack * (exp(-time / note.decay) * sin(phase) +
                    0.35f * exp(-time / (note.decay * 0.35f)) * sin(phase * 3.93f) +
                    0.3f * exp(-time / 0.006f) * (random.nextFloat() * 2 - 1))
            }
        }
        val peak = samples.maxOf { abs(it) }
        val fade = SAMPLE_RATE / 50
        return FloatArray(samples.size) { samples[it] / peak * 0.3f * minOf(1f, (samples.size - it).toFloat() / fade) }
    }

    /** Reads what the speech engine made: 16 bit, mono, at any rate. */
    fun readWav(file: File): FloatArray {
        val bytes = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        if (bytes.limit() < 44 || bytes.getInt(0) != 0x46464952) throw IOException("not a WAV file")
        var rate = 0
        var channels = 1
        var bits = 16
        var at = 12
        while (at + 8 <= bytes.limit()) {
            val id = bytes.getInt(at)
            val size = bytes.getInt(at + 4)
            if (id == 0x20746D66) { // "fmt "
                channels = bytes.getShort(at + 10).toInt()
                rate = bytes.getInt(at + 12)
                bits = bytes.getShort(at + 22).toInt()
            } else if (id == 0x61746164) { // "data"
                if (rate <= 0 || bits != 16 || channels < 1) throw IOException("unknown format: $bits bits at $rate Hz")
                // some engines leave the size of a file that they were still writing
                val end = if (size <= 0) bytes.limit() else minOf(bytes.limit().toLong(), at + 8L + size).toInt()
                val frames = (end - at - 8) / (2 * channels)
                return resample(FloatArray(frames) { bytes.getShort(at + 8 + it * 2 * channels) / 32768f }, rate)
            }
            at += 8 + size + (size and 1)
            if (size < 0) break
        }
        throw IOException("no sound in this file")
    }

    private fun resample(samples: FloatArray, rate: Int): FloatArray {
        if (rate == SAMPLE_RATE || samples.size < 2) return samples
        val step = rate.toDouble() / SAMPLE_RATE
        return FloatArray(((samples.size - 1) / step).toInt()) {
            val position = it * step
            val index = position.toInt()
            val part = (position - index).toFloat()
            samples[index] * (1 - part) + samples[index + 1] * part
        }
    }
}
