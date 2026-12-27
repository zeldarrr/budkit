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

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Converts a stream of 16-bit mono PCM from the 64 kHz of the AirPods microphone to 48 kHz, which every app can record.
 */
class Resampler {
    // last samples of the previous call, for the filter to be continuous
    private var history = ShortArray(TAPS_PER_PHASE)

    // position of the next output sample in the upsampled signal, relative to the start of the next input
    private var position = 0

    fun process(pcm: ByteArray): ByteArray {
        val inputSize = pcm.size / Short.SIZE_BYTES
        val samples = history.copyOf(history.size + inputSize)
        ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples, history.size, inputSize)

        val end = inputSize * UP
        val outputSize = (end - position + DOWN - 1) / DOWN
        val output = ByteBuffer.allocate(outputSize * Short.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        repeat(outputSize) {
            val phase = position % UP
            val newest = history.size + position / UP
            var sum = 0f
            for (tap in 0 until TAPS_PER_PHASE) {
                sum += samples[newest - tap] * FILTER[tap * UP + phase]
            }
            output.putShort(sum.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
            position += DOWN
        }

        position -= end
        history = samples.copyOfRange(inputSize, samples.size)
        return output.array()
    }

    private companion object {
        const val UP = 3
        const val DOWN = 4
        const val TAPS_PER_PHASE = 32

        // relative to the upsampled 192 kHz, just below the 24 kHz that the output can represent
        const val CUTOFF = 22_000.0 / 192_000.0

        // windowed sinc low-pass
        val FILTER = FloatArray(TAPS_PER_PHASE * UP) { i ->
            val last = TAPS_PER_PHASE * UP - 1
            val x = i - last / 2.0
            val window = 0.42 - 0.5 * cos(2 * PI * i / last) + 0.08 * cos(4 * PI * i / last)
            (UP * window * sin(2 * PI * CUTOFF * x) / (PI * x)).toFloat()
        }
    }
}
