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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Makes a distant voice audible without ever making a close sound loud: quiet sounds get [boost], loud ones get less, and
 * nothing goes over [CEILING].
 */
class ListeningEnhancer(private val sampleRate: Int) {
    /** In decibels, for quiet sounds. */
    @Volatile
    var boost = 32f

    private val b0: Float
    private val b1: Float
    private val a1: Float
    private val a2: Float
    private var s1 = 0f
    private var s2 = 0f

    private var envelope = 0f
    private var smoothGain = 0f // starts silent, so that it fades in

    init {
        // the rumble of a table or of the wind hides voices
        val angle = 2 * PI.toFloat() * 130 / sampleRate
        val alpha = sin(angle) / (2 * 0.707f)
        val a0 = 1 + alpha
        b0 = (1 + cos(angle)) / 2 / a0
        b1 = -(1 + cos(angle)) / a0
        a1 = -2 * cos(angle) / a0
        a2 = (1 - alpha) / a0
    }

    /** @return the loudest sample of the result */
    fun process(samples: FloatArray, count: Int): Float {
        val attack = 1 - exp(-1f / (0.004f * sampleRate))
        val release = 1 - exp(-1f / (0.4f * sampleRate))
        val gainSmoothing = 1 - exp(-1f / (0.012f * sampleRate))
        val fullGain = 10f.pow(boost / 20)
        var peak = 0f

        for (i in 0 until count) {
            val x = samples[i]
            val y = b0 * x + s1
            s1 = b1 * x - a1 * y + s2
            s2 = b0 * x - a2 * y

            val level = abs(y)
            envelope += (level - envelope) * if (level > envelope) attack else release

            // what's quieter than a whisper is the noise of the microphone
            val noiseGain = (envelope / NOISE).coerceAtMost(1f)
            val target = minOf(fullGain, TARGET / envelope.coerceAtLeast(1e-6f)) * noiseGain
            // down at once, up slowly
            smoothGain += (target - smoothGain) * if (target < smoothGain) attack else gainSmoothing * 0.1f

            val out = CEILING * tanh(y * smoothGain / CEILING)
            samples[i] = out
            if (abs(out) > peak) peak = abs(out)
        }
        return peak
    }

    companion object {
        /** About as loud as music at the same volume. */
        const val CEILING = 0.4f
        private const val TARGET = 0.2f

        // Phones record someone who talks at one meter around -52 dB, and a silent room below -80 dB
        private const val NOISE = 0.00012f
    }
}
