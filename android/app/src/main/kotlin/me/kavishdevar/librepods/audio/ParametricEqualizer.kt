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

import me.kavishdevar.librepods.core.data.EqBand
import me.kavishdevar.librepods.core.data.EqBandType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** The filter of one band, as in the "Audio EQ Cookbook" of Robert Bristow-Johnson, which other equalizers use too. */
class EqFilter(band: EqBand, private val sampleRate: Int) {
    val b0: Double
    val b1: Double
    val b2: Double
    val a1: Double
    val a2: Double

    init {
        val amplitude = 10.0.pow(band.gain / 40.0)
        // above half of the sample rate there is nothing to filter
        val angle = 2 * PI * minOf(band.frequency.toDouble(), sampleRate * 0.49) / sampleRate
        val cos = cos(angle)
        val alpha = sin(angle) / (2 * band.q)
        val a0: Double
        if (band.type == EqBandType.PEAK) {
            a0 = 1 + alpha / amplitude
            b0 = (1 + alpha * amplitude) / a0
            b1 = -2 * cos / a0
            b2 = (1 - alpha * amplitude) / a0
            a1 = b1
            a2 = (1 - alpha / amplitude) / a0
        } else {
            // a high shelf is a mirrored low shelf
            val c = if (band.type == EqBandType.LOW_SHELF) cos else -cos
            val side = if (band.type == EqBandType.LOW_SHELF) 1 else -1
            val slope = 2 * sqrt(amplitude) * alpha
            a0 = (amplitude + 1) + (amplitude - 1) * c + slope
            b0 = amplitude * ((amplitude + 1) - (amplitude - 1) * c + slope) / a0
            b1 = side * 2 * amplitude * ((amplitude - 1) - (amplitude + 1) * c) / a0
            b2 = amplitude * ((amplitude + 1) - (amplitude - 1) * c - slope) / a0
            a1 = side * -2 * ((amplitude - 1) + (amplitude + 1) * c) / a0
            a2 = ((amplitude + 1) + (amplitude - 1) * c - slope) / a0
        }
    }

    /** What it does to a frequency, in decibels. */
    fun gainAt(frequency: Float): Float {
        val angle = 2 * PI * frequency / sampleRate
        val cos1 = cos(angle)
        val cos2 = cos(2 * angle)
        val above = b0 * b0 + b1 * b1 + b2 * b2 + 2 * (b0 * b1 + b1 * b2) * cos1 + 2 * b0 * b2 * cos2
        val below = 1 + a1 * a1 + a2 * a2 + 2 * (a1 + a1 * a2) * cos1 + 2 * a2 * cos2
        return (10 * log10(above.coerceAtLeast(1e-12) / below.coerceAtLeast(1e-12))).toFloat()
    }
}

/** What all bands do together. */
class EqCurve(bands: List<EqBand>, sampleRate: Int = SAMPLE_RATE) {
    val filters = bands.filter { it.gain != 0f }.map { EqFilter(it.coerced(), sampleRate) }

    fun gainAt(frequency: Float): Float = filters.fold(0f) { sum, filter -> sum + filter.gainAt(frequency) }

    private val peaks = bands.map { it.coerced().frequency }

    /** In decibels, never above 0. With it, no frequency gets louder than without the equalizer, so nothing can distort. */
    val preamp: Float by lazy { -(FREQUENCIES + peaks).maxOf { gainAt(it) }.coerceAtLeast(0f) }

    companion object {
        const val SAMPLE_RATE = 48_000

        /** All that can be heard, as close as needed to not miss the top of the narrowest band. */
        private val FREQUENCIES = List(500) { 20f * 1_000f.pow(it / 499f) }
    }
}

/**
 * The closest that [android.media.audiofx.DynamicsProcessing] can get to a curve. It only has constant gains between some
 * frequencies, and each of its two equalizers loses what comes after 32 bands. Added together, they have twice as many
 * steps, which are placed where the curve changes the most.
 */
class EqSteps(curve: EqCurve) {
    /** Up to [cutoff], in Hz, the sound is changed by [gain], in decibels. */
    class Step(val cutoff: Float, val gain: Float)

    val first: List<Step>
    val second: List<Step>

    init {
        val gains = FloatArray((MAX_CUTOFF / BIN_WIDTH).toInt()) { bin ->
            val start = maxOf((bin - 0.5f) * BIN_WIDTH, EqBand.MIN_FREQUENCY)
            val end = (bin + 0.5f) * BIN_WIDTH
            (0..8).map { curve.gainAt(start + (end - start) * it / 8) }.average().toFloat()
        }
        var change = 0f
        val changes = FloatArray(gains.size) { if (it > 0) change += abs(gains[it] - gains[it - 1]); change }

        // the frequencies between two cuts all have the same gain, so the curve has to change as much between all of them
        val cuts = mutableListOf<Int>()
        val stepSize = (change / (2 * BANDS - 1)).coerceAtLeast(MIN_STEP)
        for (i in 1 until gains.size) if (changes[i] - changes[cuts.lastOrNull() ?: 0] >= stepSize && cuts.size < 2 * BANDS - 2) cuts += i

        val levels = (listOf(0) + cuts).zip(cuts + gains.size) { start, end ->
            var low = gains[start]
            var high = low
            for (i in start until end) {
                low = minOf(low, gains[i])
                high = maxOf(high, gains[i])
            }
            (low + high) / 2
        }

        // each cut changes the gain of only one of the two equalizers
        val stages = List(2) { mutableListOf<Step>() }
        val current = floatArrayOf(levels[0], 0f)
        cuts.forEachIndexed { index, cut ->
            val stage = index % 2
            stages[stage] += Step((cut - 0.5f) * BIN_WIDTH, current[stage])
            current[stage] += levels[index + 1] - levels[index]
        }
        stages.forEachIndexed { stage, steps ->
            // all bands have to be used, in ascending order
            while (steps.size < BANDS) steps += Step(MAX_CUTOFF + 10 * steps.size, current[stage])
        }
        first = stages[0]
        second = stages[1]
    }

    fun gainAt(frequency: Float): Float = listOf(first, second).sumOf { steps ->
        (steps.firstOrNull { frequency <= it.cutoff } ?: steps.last()).gain.toDouble()
    }.toFloat()

    companion object {
        const val BANDS = 32

        /**
         * The effect can't tell closer frequencies apart. It works on 512 samples at once: more would be better, but it
         * uses 10 ms whatever duration it is asked for.
         */
        const val BIN_WIDTH = EqCurve.SAMPLE_RATE / 512f

        private const val MAX_CUTOFF = 20_500f

        /** Smaller differences can't be heard. */
        private const val MIN_STEP = 0.05f
    }
}

/** Applies the bands exactly. Not thread safe. */
class EqProcessor {
    private var filters = emptyList<EqFilter>()
    private var gain = 1.0

    // two values for each filter and ear
    private var memory = DoubleArray(0)

    /** Keeps what is being played, so that changing a band can be heard without clicks. */
    fun setBands(bands: List<EqBand>) {
        val curve = EqCurve(bands)
        filters = curve.filters
        gain = 10.0.pow(curve.preamp / 20.0)
        memory = memory.copyOf(filters.size * 4)
    }

    /** @param samples stereo, changed in place */
    fun process(samples: ShortArray, start: Int, frames: Int) {
        if (filters.isEmpty()) return
        for (i in 2 * start until 2 * (start + frames)) {
            var x = samples[i] * gain
            for (index in filters.indices) {
                val filter = filters[index]
                val at = index * 4 + (i and 1) * 2
                val y = filter.b0 * x + memory[at]
                memory[at] = filter.b1 * x - filter.a1 * y + memory[at + 1]
                memory[at + 1] = filter.b2 * x - filter.a2 * y
                x = y
            }
            samples[i] = x.roundToInt().coerceIn(-32768, 32767).toShort()
        }
        for (i in memory.indices) if (abs(memory[i]) < 1e-10) memory[i] = 0.0
    }
}

/** The text format of AutoEQ and Equalizer APO, which most sites with settings for headphones can export. */
object EqText {
    private val FILTER = Regex(
        """^\s*Filter\s*\d*\s*:\s*ON\s+(PK|PEQ|LSC?|LSQ|HSC?|HSQ)\b.*?Fc\s+([\d.,]+)\s*(k?)Hz\s+Gain\s+([-+−]?[\d.,]+)\s*dB(?:.*?\bQ\s+([\d.,]+))?""",
        RegexOption.IGNORE_CASE
    )

    /** @return nothing if there isn't any band in it */
    fun parse(text: String): List<EqBand>? = text.lineSequence().mapNotNull { line ->
        val (type, frequency, kilo, gain, q) = FILTER.find(line)?.destructured ?: return@mapNotNull null
        EqBand(
            type = when (type.uppercase().take(2)) {
                "LS" -> EqBandType.LOW_SHELF
                "HS" -> EqBandType.HIGH_SHELF
                else -> EqBandType.PEAK
            },
            frequency = (number(frequency) ?: return@mapNotNull null) * if (kilo.isEmpty()) 1 else 1_000,
            gain = number(gain) ?: return@mapNotNull null,
            q = if (q.isEmpty()) 0.71f else number(q) ?: return@mapNotNull null
        ).coerced()
    }.toList().takeIf { it.isNotEmpty() }

    private fun number(text: String) = text.replace(',', '.').replace('−', '-').toFloatOrNull()

    fun format(bands: List<EqBand>): String = buildString {
        append("Preamp: ${round(EqCurve(bands).preamp, 10)} dB\n")
        bands.forEachIndexed { index, band ->
            val type = when (band.type) {
                EqBandType.PEAK -> "PK"
                EqBandType.LOW_SHELF -> "LSC"
                EqBandType.HIGH_SHELF -> "HSC"
            }
            append("Filter ${index + 1}: ON $type Fc ${band.frequency.roundToInt()} Hz ")
            append("Gain ${round(band.gain, 10)} dB Q ${round(band.q, 100)}\n")
        }
    }

    // always with a dot, whatever the language
    private fun round(value: Float, precision: Int) = ((value * precision).roundToInt() / precision.toDouble()).toString()
}
