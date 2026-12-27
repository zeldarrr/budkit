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
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * What a head and its ears do to the sounds from each direction, measured in an anechoic room: subject D1, a Neumann KU 100, of
 * the SADIE II database (University of York, Apache License 2.0).
 *
 * All of them were corrected in the same way for music in 5.1 to keep its tone, which leaves the differences between them as they
 * were. The file only has the filters of the left ear, the right one being its mirror. They have a minimum phase, so they can be mixed
 * with those of the directions around, and the time the sound takes to reach each ear is left to [BinauralRenderer].
 *
 * @param data every 15 degrees of elevation from -60 to 60, then every 5 degrees of azimuth to the right, [FILE_TAPS] samples
 * at 48 kHz
 */
class Hrtf(data: ByteArray, sampleRate: Int) {
    private val source = ShortArray(data.size / 2).also { ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }

    /** A multiple of 4. */
    val taps: Int = if (sampleRate == FILE_RATE) FILE_TAPS else ceil((FILE_TAPS + 2f * LEAD) * sampleRate / FILE_RATE / 4).toInt() * 4
    private val filters: FloatArray

    init {
        require(source.size == ELEVATIONS * AZIMUTHS * FILE_TAPS) { "${data.size} bytes" }
        filters = if (sampleRate == FILE_RATE) FloatArray(source.size) { source[it] / SCALE } else resample(sampleRate)
    }

    private fun resample(sampleRate: Int): FloatArray {
        val step = FILE_RATE.toDouble() / sampleRate
        // nothing above what both can have
        val cutoff = minOf(1.0, 1 / step)
        val weights = Array(taps) { n ->
            FloatArray(FILE_TAPS) { k ->
                val x = n * step - LEAD - k
                if (abs(x) >= SINC_WIDTH) 0f else {
                    val sinc = if (abs(x) < 1e-9) 1.0 else sin(PI * x * cutoff) / (PI * x * cutoff)
                    (sinc * cutoff * step * (0.5 + 0.5 * cos(PI * x / SINC_WIDTH))).toFloat()
                }
            }
        }
        val result = FloatArray(ELEVATIONS * AZIMUTHS * taps)
        for (direction in 0 until ELEVATIONS * AZIMUTHS) for (n in 0 until taps) {
            var sum = 0f
            for (k in 0 until FILE_TAPS) sum += weights[n][k] * source[direction * FILE_TAPS + k]
            result[direction * taps + n] = sum / SCALE
        }
        return result
    }

    /** Puts the filter of an [ear], 0 for the left one, for the direction (x to the right, y forward, z up) in [out]. */
    fun select(x: Float, y: Float, z: Float, ear: Int, out: FloatArray) {
        val azimuth = (atan2(if (ear == 0) x else -x, y) * 180 / PI.toFloat() + 360) / AZIMUTH_STEP
        val elevation = ((asin(z.coerceIn(-1f, 1f)) * 180 / PI.toFloat() + 60) / ELEVATION_STEP).coerceIn(0f, ELEVATIONS - 1f)
        val column = floor(azimuth).toInt()
        val row = elevation.toInt().coerceAtMost(ELEVATIONS - 2)
        val right = azimuth - column
        val up = elevation - row
        val a = at(row, column)
        val b = at(row, column + 1)
        val c = at(row + 1, column)
        val d = at(row + 1, column + 1)
        val gainA = (1 - right) * (1 - up)
        val gainB = right * (1 - up)
        val gainC = (1 - right) * up
        val gainD = right * up
        val filters = filters
        for (i in 0 until taps) out[i] = filters[a + i] * gainA + filters[b + i] * gainB + filters[c + i] * gainC + filters[d + i] * gainD
    }

    private fun at(row: Int, column: Int) = (row * AZIMUTHS + column % AZIMUTHS) * taps

    private companion object {
        const val FILE_RATE = 48_000
        const val FILE_TAPS = 128
        const val SCALE = 8192f
        const val AZIMUTH_STEP = 5f
        const val AZIMUTHS = 72
        const val ELEVATION_STEP = 15f
        const val ELEVATIONS = 9

        /** The filters start at once, and resampling needs a bit of what comes before. */
        const val LEAD = 4
        const val SINC_WIDTH = 8
    }
}
