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
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Prepares the voice of who wears the AirPods for the speaker of the phone. When both are close, the AirPods hear the
 * speaker, which plays that again, and so on. That is avoided in two ways: what's much quieter than the voice isn't played,
 * and the volume goes down as soon as the sound repeats itself or never pauses, which voices don't do.
 */
class TalkProcessor(private val sampleRate: Int) {
    /** Whether the AirPods hear the speaker. */
    @Volatile
    var isLooping = false
        private set

    private val highPass = exp(-2 * PI.toFloat() * 130 / sampleRate)
    private var lastInput = 0f
    private var filtered = 0f

    private val attack = 1 - exp(-1f / (0.004f * sampleRate))
    private val release = 1 - exp(-1f / (0.1f * sampleRate))
    private val forget = 1 - exp(-1f / (8f * sampleRate))
    private val smoothing = 1 - exp(-1f / (0.006f * sampleRate))

    private var envelope = 0f
    private var voice = QUIETEST_VOICE
    private var gain = 0f

    // how loud what was played is, every 10 ms
    private val step = sampleRate / 100
    private val history = FloatArray(HISTORY)
    private var steps = 0
    private var peak = 0f
    private var inStep = 0

    private var reduction = 0f // dB
    private var reductionGain = 1f
    private var calmChecks = 0

    /** @return the loudest sample of the result */
    fun process(samples: FloatArray, count: Int): Float {
        var loudest = 0f
        for (i in 0 until count) {
            filtered = highPass * (filtered + samples[i] - lastInput)
            lastInput = samples[i]

            val level = abs(filtered)
            envelope += (level - envelope) * if (level > envelope) attack else release
            if (envelope > voice) voice = envelope else voice += (QUIETEST_VOICE - voice) * forget

            val ratio = envelope / (voice * GATE)
            val gate = if (ratio >= 1) 1f else ratio * ratio
            val target = minOf(TARGET / voice, MAX_GAIN) * gate * reductionGain
            gain += (target - gain) * smoothing

            val out = CEILING * tanh(filtered * gain / CEILING)
            samples[i] = out
            val size = abs(out)
            if (size > loudest) loudest = size
            if (size > peak) peak = size
            if (++inStep == step) {
                history[steps++ % HISTORY] = peak
                peak = 0f
                inStep = 0
                if (steps >= HISTORY && steps % CHECK_INTERVAL == 0) check()
            }
        }
        return loudest
    }

    private fun check() {
        val recent = FloatArray(HISTORY) { history[(steps + it) % HISTORY] }
        // compared to how loud it would be without the reduction
        val audible = AUDIBLE * reductionGain
        isLooping = recent.max() > audible && (neverPauses(recent, audible) || repeatsItself(recent))

        if (isLooping) {
            reduction = (reduction + 9).coerceAtMost(48f)
            calmChecks = 0
        } else if (++calmChecks > CALM_CHECKS) reduction = (reduction - 1.5f).coerceAtLeast(0f)
        reductionGain = 10f.pow(-reduction / 20)
    }

    private fun neverPauses(levels: FloatArray, audible: Float): Boolean {
        val last = levels.copyOfRange(HISTORY - SUSTAINED, HISTORY)
        return last.min() > audible && last.min() > 0.25f * last.max()
    }

    /** The same sounds, again and again after the same delay. */
    private fun repeatsItself(levels: FloatArray): Boolean {
        val length = HISTORY - LONGEST_DELAY
        for (delay in SHORTEST_DELAY..LONGEST_DELAY) {
            var meanA = 0f
            var meanB = 0f
            for (i in 0 until length) {
                meanA += levels[HISTORY - length + i]
                meanB += levels[HISTORY - length + i - delay]
            }
            meanA /= length
            meanB /= length
            var both = 0f
            var a = 0f
            var b = 0f
            for (i in 0 until length) {
                val x = levels[HISTORY - length + i] - meanA
                val y = levels[HISTORY - length + i - delay] - meanB
                both += x * y
                a += x * x
                b += y * y
            }
            if (both > REPEATED * sqrt(a * b) && a > 1e-9f && b > 1e-9f) return true
        }
        return false
    }

    companion object {
        const val CEILING = 0.8f

        private const val TARGET = 0.35f
        private const val MAX_GAIN = 10f
        private const val QUIETEST_VOICE = 0.012f
        private const val GATE = 0.3f
        private const val AUDIBLE = 0.03f

        // all of these are in steps of 10 ms
        private const val HISTORY = 300
        private const val SUSTAINED = 170
        private const val CHECK_INTERVAL = 25
        private const val SHORTEST_DELAY = 8
        private const val LONGEST_DELAY = 90

        private const val REPEATED = 0.88f
        private const val CALM_CHECKS = 16
    }
}
